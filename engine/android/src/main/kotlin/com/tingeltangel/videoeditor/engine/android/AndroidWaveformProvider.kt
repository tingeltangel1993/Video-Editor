package com.tingeltangel.videoeditor.engine.android

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.net.Uri
import android.os.SystemClock
import android.util.LruCache
import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.core.model.MediaType
import com.tingeltangel.videoeditor.engine.api.Waveform
import com.tingeltangel.videoeditor.engine.api.WaveformProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.max
import android.media.MediaFormat as AndroidMediaFormat

/**
 * Echte Wellenformen: Die Tonspur wird mit MediaCodec dekodiert (WAV direkt gelesen) und pro
 * Zeitfenster der höchste Pegel gespeichert. Ergebnis wird auf der Festplatte und im
 * Speicher zwischengespeichert; die Dekodierung läuft nacheinander im Hintergrund.
 */
class AndroidWaveformProvider(
    context: Context,
    private val cacheDir: File = File(context.cacheDir, "waveforms"),
    private val peaksPerSecond: Int = DEFAULT_PEAKS_PER_SECOND,
) : WaveformProvider {

    private val context = context.applicationContext

    @OptIn(ExperimentalCoroutinesApi::class)
    private val dispatcher = Dispatchers.Default.limitedParallelism(1)

    private val memory = object : LruCache<String, Waveform>(MEMORY_BYTES) {
        override fun sizeOf(key: String, value: Waveform): Int = value.peaks.size + 64
    }
    private val failed = ConcurrentHashMap.newKeySet<String>()

    override suspend fun waveform(asset: MediaAsset): Waveform? {
        if (asset.type == MediaType.IMAGE || (asset.type == MediaType.VIDEO && !asset.hasAudio)) return null
        val key = key(asset)
        memory.get(key)?.let { return it }
        if (key in failed) return null
        return withContext(dispatcher) {
            memory.get(key)?.let { return@withContext it }
            val file = File(cacheDir, "$key.wf")
            read(file)?.let {
                memory.put(key, it)
                return@withContext it
            }
            val computed = try {
                compute(Uri.parse(asset.uri))
            } catch (e: Exception) {
                null
            }
            if (computed == null || computed.peaks.isEmpty()) {
                failed += key
                null
            } else {
                runCatching { write(file, computed) }
                memory.put(key, computed)
                computed
            }
        }
    }

    private fun compute(uri: Uri): Waveform? {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, uri, null)
            val trackIndex = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(AndroidMediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return null
            val format = extractor.getTrackFormat(trackIndex)
            extractor.selectTrack(trackIndex)
            val mime = format.getString(AndroidMediaFormat.KEY_MIME) ?: return null
            val accumulator = PeakAccumulator(
                peaksPerSecond = peaksPerSecond,
                sampleRate = format.getInteger(AndroidMediaFormat.KEY_SAMPLE_RATE),
                channels = format.getInteger(AndroidMediaFormat.KEY_CHANNEL_COUNT),
            )
            if (mime == AndroidMediaFormat.MIMETYPE_AUDIO_RAW) {
                readRaw(extractor, format, accumulator)
            } else {
                decode(extractor, format, mime, accumulator)
            }
            return Waveform(peaksPerSecond, accumulator.result())
        } finally {
            extractor.release()
        }
    }

    /** WAV: PCM-Daten direkt aus dem Container lesen, ohne Decoder. */
    private fun readRaw(extractor: MediaExtractor, format: AndroidMediaFormat, accumulator: PeakAccumulator) {
        val encoding = format.intOr(AndroidMediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
        val buffer = ByteBuffer.allocate(max(format.intOr(AndroidMediaFormat.KEY_MAX_INPUT_SIZE, 0), 256 * 1024))
        while (true) {
            buffer.clear()
            val size = extractor.readSampleData(buffer, 0)
            if (size < 0) break
            buffer.position(0)
            buffer.limit(size)
            accumulator.add(buffer.order(ByteOrder.LITTLE_ENDIAN), encoding)
            extractor.advance()
        }
    }

    private fun decode(extractor: MediaExtractor, format: AndroidMediaFormat, mime: String, accumulator: PeakAccumulator) {
        val codec = MediaCodec.createDecoderByType(mime)
        try {
            codec.configure(format, null, null, 0)
            codec.start()
            val info = MediaCodec.BufferInfo()
            var encoding = AudioFormat.ENCODING_PCM_16BIT
            var inputDone = false
            var outputDone = false
            val deadline = SystemClock.elapsedRealtime() + DECODE_TIMEOUT_MS
            while (!outputDone && SystemClock.elapsedRealtime() < deadline) {
                if (!inputDone) {
                    val inIndex = codec.dequeueInputBuffer(TIMEOUT_US)
                    if (inIndex >= 0) {
                        val input = codec.getInputBuffer(inIndex)
                        val size = if (input != null) extractor.readSampleData(input, 0) else -1
                        if (size < 0) {
                            codec.queueInputBuffer(inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIndex, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val outIndex = codec.dequeueOutputBuffer(info, TIMEOUT_US)
                if (outIndex >= 0) {
                    val output = codec.getOutputBuffer(outIndex)
                    if (output != null && info.size > 0) {
                        output.position(info.offset)
                        output.limit(info.offset + info.size)
                        accumulator.add(output.slice().order(ByteOrder.LITTLE_ENDIAN), encoding)
                    }
                    codec.releaseOutputBuffer(outIndex, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                } else if (outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val out = codec.outputFormat
                    accumulator.sampleRate = out.intOr(AndroidMediaFormat.KEY_SAMPLE_RATE, accumulator.sampleRate)
                    accumulator.channels = out.intOr(AndroidMediaFormat.KEY_CHANNEL_COUNT, accumulator.channels)
                    encoding = out.intOr(AndroidMediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
                }
            }
        } finally {
            runCatching { codec.stop() }
            codec.release()
        }
    }

    private fun read(file: File): Waveform? {
        if (!file.exists()) return null
        return runCatching {
            DataInputStream(file.inputStream().buffered()).use { input ->
                if (input.readInt() != MAGIC) return null
                val pps = input.readInt()
                val size = input.readInt()
                val peaks = ByteArray(size)
                input.readFully(peaks)
                Waveform(pps, peaks)
            }
        }.getOrNull()
    }

    private fun write(file: File, waveform: Waveform) {
        cacheDir.mkdirs()
        val temp = File(cacheDir, "${file.name}.tmp")
        DataOutputStream(temp.outputStream().buffered()).use { out ->
            out.writeInt(MAGIC)
            out.writeInt(waveform.peaksPerSecond)
            out.writeInt(waveform.peaks.size)
            out.write(waveform.peaks)
        }
        if (!temp.renameTo(file)) {
            temp.copyTo(file, overwrite = true)
            temp.delete()
        }
    }

    private fun key(asset: MediaAsset): String {
        val digest = MessageDigest.getInstance("SHA-1").digest("${asset.uri}|${asset.fileSizeBytes}|$peaksPerSecond".toByteArray())
        return digest.joinToString("") { "%02x".format(it) }.take(24)
    }

    /** Sammelt pro Zeitfenster den höchsten Betrag über alle Kanäle. */
    private class PeakAccumulator(private val peaksPerSecond: Int, var sampleRate: Int, var channels: Int) {
        private var peaks = ByteArray(1024)
        private var count = 0
        private var progress = 0.0
        private var currentMax = 0f

        fun add(buffer: ByteBuffer, encoding: Int) {
            val ch = channels.coerceAtLeast(1)
            val step = peaksPerSecond.toDouble() / sampleRate.coerceAtLeast(1)
            when (encoding) {
                AudioFormat.ENCODING_PCM_FLOAT -> {
                    val floats = buffer.asFloatBuffer()
                    while (floats.remaining() >= ch) {
                        var peak = 0f
                        repeat(ch) { peak = max(peak, abs(floats.get())) }
                        frame(peak.coerceAtMost(1f), step)
                    }
                }
                AudioFormat.ENCODING_PCM_8BIT -> {
                    while (buffer.remaining() >= ch) {
                        var peak = 0f
                        repeat(ch) { peak = max(peak, abs(((buffer.get().toInt() and 0xFF) - 128) / 128f)) }
                        frame(peak, step)
                    }
                }
                else -> {
                    val shorts = buffer.asShortBuffer()
                    while (shorts.remaining() >= ch) {
                        var peak = 0
                        repeat(ch) { peak = max(peak, abs(shorts.get().toInt())) }
                        frame(peak / 32768f, step)
                    }
                }
            }
        }

        private fun frame(peak: Float, step: Double) {
            if (peak > currentMax) currentMax = peak
            progress += step
            if (progress >= 1.0) {
                emit()
                progress -= 1.0
            }
        }

        private fun emit() {
            if (count == peaks.size) peaks = peaks.copyOf(peaks.size * 2)
            peaks[count++] = (currentMax * 255f).toInt().coerceIn(0, 255).toByte()
            currentMax = 0f
        }

        fun result(): ByteArray {
            if (progress > 0.0) emit()
            return peaks.copyOf(count)
        }
    }

    private companion object {
        const val DEFAULT_PEAKS_PER_SECOND = 50
        const val MEMORY_BYTES = 2 * 1024 * 1024
        const val MAGIC = 0x57415645 // "WAVE"
        const val TIMEOUT_US = 10_000L
        const val DECODE_TIMEOUT_MS = 60_000L
    }
}

private fun AndroidMediaFormat.intOr(key: String, fallback: Int): Int =
    if (containsKey(key)) runCatching { getInteger(key) }.getOrDefault(fallback) else fallback
