package com.tingeltangel.videoeditor.engine.android

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.net.Uri
import android.util.Log
import com.tingeltangel.videoeditor.core.model.Clip
import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.engine.api.audio.AudioSourceKey
import com.tingeltangel.videoeditor.engine.api.audio.TimeStretch
import com.tingeltangel.videoeditor.engine.api.audio.ChannelMapping
import com.tingeltangel.videoeditor.engine.api.audio.PcmSource
import com.tingeltangel.videoeditor.engine.api.audio.StereoResampler
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.ShortBuffer
import java.nio.channels.FileChannel
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import android.media.MediaFormat as AndroidMediaFormat

/**
 * Bereitet Audioquellen für den Echtzeit-Mixer auf („Audio-Conform“): Jede Datei wird einmal
 * dekodiert, auf Stereo gebracht, mit Sinc-Interpolation auf die Mixrate umgerechnet und als
 * 16-Bit-PCM im Cache abgelegt. Der Mixer liest daraus per Memory-Mapping – ohne Decoder im
 * Echtzeitpfad, mit samplegenauem Zugriff und ohne Wartezeit beim Springen.
 *
 * Zeitlich exakt: Die dekodierten Blöcke werden anhand ihrer Zeitstempel platziert. So werden
 * Encoder-Vorlauf (Priming bei AAC/MP3) entfernt und Lücken mit Stille gefüllt – der Ton bleibt
 * synchron zum Bild derselben Datei.
 */
class AudioConformer(context: Context, val sampleRate: Int = MIX_SAMPLE_RATE) {

    private val appContext = context.applicationContext
    private val cacheDir = File(appContext.cacheDir, "audio-conform")

    @OptIn(ExperimentalCoroutinesApi::class)
    private val dispatcher = Dispatchers.IO.limitedParallelism(2)
    private val ready = ConcurrentHashMap<String, MappedPcmSource>()
    private val inFlight = ConcurrentHashMap<String, CompletableDeferred<MappedPcmSource?>>()
    private val failed = ConcurrentHashMap.newKeySet<String>()

    private val _progress = MutableStateFlow<Map<String, Float>>(emptyMap())

    /** Fortschritt (0…1) der gerade aufbereiteten Medien. */
    val progress: StateFlow<Map<String, Float>> = _progress.asStateFlow()

    /** Aufbereitete Quelle oder null (noch nicht fertig / kein Ton). Echtzeit-tauglich. */
    fun source(assetId: String): PcmSource? = ready[assetId]

    fun isReady(assetId: String) = ready.containsKey(assetId)

    fun hasFailed(assetId: String) = assetId in failed

    /** Bereitet ein Medium auf (oder liefert die vorhandene Aufbereitung). */
    suspend fun prepare(asset: MediaAsset): PcmSource? {
        ready[asset.id]?.let { return it }
        if (asset.id in failed) return null
        val mine = CompletableDeferred<MappedPcmSource?>()
        val existing = inFlight.putIfAbsent(asset.id, mine)
        if (existing != null) return existing.await()
        val result = try {
            withContext(dispatcher) { load(asset) }
        } catch (e: Exception) {
            Log.w(TAG, "Aufbereitung fehlgeschlagen: ${asset.name}", e)
            null
        }
        if (result != null) ready[asset.id] = result else failed += asset.id
        _progress.update { it - asset.id }
        inFlight.remove(asset.id)
        mine.complete(result)
        return result
    }

    /**
     * Bereitet die Tonquelle eines Clips auf: bei normalem Tempo das Medium selbst, sonst zusätzlich
     * die mit Tempo und Tonhöhen-Modus umgerechnete Fassung ([TimeStretch]), auf der Platte
     * zwischengespeichert. Liefert null, wenn der Ton nicht lesbar ist.
     */
    suspend fun prepare(asset: MediaAsset, clip: Clip): PcmSource? {
        val base = prepare(asset) ?: return null
        if (!AudioSourceKey.isStretched(clip)) return base
        val key = AudioSourceKey.of(clip)
        ready[key]?.let { return it }
        if (key in failed) return null
        val mine = CompletableDeferred<MappedPcmSource?>()
        val existing = inFlight.putIfAbsent(key, mine)
        if (existing != null) return existing.await()
        val result = try {
            withContext(dispatcher) { loadStretched(asset, base, AudioSourceKey.speedMilli(clip), clip.preservePitch, key) }
        } catch (e: kotlinx.coroutines.CancellationException) {
            // Abgebrochen (Tempo weitergezogen): kein Fehler, später neu versuchen
            inFlight.remove(key)
            mine.complete(null)
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Tempo-Fassung fehlgeschlagen: ${asset.name}", e)
            null
        }
        if (result != null) ready[key] = result else failed += key
        _progress.update { it - key }
        inFlight.remove(key)
        mine.complete(result)
        return result
    }

    fun isReady(clip: Clip) = ready.containsKey(AudioSourceKey.of(clip))

    fun hasFailed(clip: Clip) = AudioSourceKey.of(clip) in failed || clip.assetId in failed

    /** Alle Tonquellen (inkl. Tempo-Fassungen) der Clips; Ergebnis: Name des ersten unlesbaren Mediums oder null. */
    suspend fun prepareAll(project: Project, clips: List<Clip>): String? {
        for (clip in clips) {
            val asset = project.asset(clip.assetId) ?: continue
            if (prepare(asset, clip) == null) return asset.name
        }
        return null
    }

    private fun loadStretched(asset: MediaAsset, base: PcmSource, speedMilli: Int, preservePitch: Boolean, key: String): MappedPcmSource? {
        cacheDir.mkdirs()
        val file = File(cacheDir, "${key(asset)}_${speedMilli}${if (preservePitch) "p" else "v"}.pcm")
        MappedPcmSource.open(file, sampleRate)?.let {
            file.setLastModified(System.currentTimeMillis())
            return it
        }
        val started = System.nanoTime()
        val temp = File(file.parentFile, "${file.name}.tmp")
        val writer = PcmWriter(temp, sampleRate)
        val ok = try {
            TimeStretch.process(
                base, speedMilli / 1000.0, preservePitch, sampleRate,
                emit = { buf, n -> writer.write(buf, n) },
                progress = { f -> _progress.update { it + (key to f) } },
            )
        } finally {
            writer.close()
        }
        if (!ok || !temp.renameTo(file)) {
            temp.delete()
            return null
        }
        Log.i(TAG, "Tempo ${speedMilli / 1000.0}× (${if (preservePitch) "Tonhöhe erhalten" else "Varispeed"}): ${asset.name} → ${writer.frames} Frames in ${(System.nanoTime() - started) / 1_000_000} ms")
        trimCache(keep = file)
        return MappedPcmSource.open(file, sampleRate)
    }

    private fun load(asset: MediaAsset): MappedPcmSource? {
        cacheDir.mkdirs()
        val file = File(cacheDir, "${key(asset)}.pcm")
        MappedPcmSource.open(file, sampleRate)?.let {
            file.setLastModified(System.currentTimeMillis()) // zuletzt benutzt (für das Aufräumen)
            return it
        }
        val started = System.nanoTime()
        val frames = decodeTo(asset, file) ?: return null
        Log.i(TAG, "Aufbereitet: ${asset.name} → $frames Frames @ $sampleRate Hz in ${(System.nanoTime() - started) / 1_000_000} ms")
        trimCache(keep = file)
        return MappedPcmSource.open(file, sampleRate)
    }

    /**
     * Cache begrenzen (192 KB je Sekunde Ton): über [MAX_CACHE_BYTES] werden die am längsten
     * unbenutzten Aufbereitungen gelöscht, bis drei Viertel erreicht sind. Gerade gemappte Dateien
     * bleiben lesbar (Android gibt den Speicher erst frei, wenn die Abbildung endet); sie würden
     * beim nächsten Öffnen neu aufbereitet.
     */
    private fun trimCache(keep: File) {
        val files = cacheDir.listFiles { f -> f.isFile && f.name.endsWith(".pcm") }?.toList() ?: return
        var total = files.sumOf { it.length() }
        if (total <= MAX_CACHE_BYTES) return
        val inUse = ready.values.mapNotNullTo(mutableSetOf<String>()) { it.path }
        for (f in files.sortedBy { it.lastModified() }) {
            if (total <= MAX_CACHE_BYTES * 3 / 4) break
            if (f == keep || f.path in inUse) continue
            total -= f.length()
            f.delete()
        }
    }

    /** Dekodiert die erste Audiospur der Datei nach [target]. @return Anzahl Frames oder null */
    private fun decodeTo(asset: MediaAsset, target: File): Long? {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(appContext, Uri.parse(asset.uri), null)
            val trackIndex = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(AndroidMediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return null
            val format = extractor.getTrackFormat(trackIndex)
            extractor.selectTrack(trackIndex)
            val mime = format.getString(AndroidMediaFormat.KEY_MIME) ?: return null
            val durationUs = if (format.containsKey(AndroidMediaFormat.KEY_DURATION)) format.getLong(AndroidMediaFormat.KEY_DURATION) else asset.durationUs
            val temp = File(target.parentFile, "${target.name}.tmp")
            val writer = PcmWriter(temp, sampleRate)
            try {
                val sink = AlignedSink(writer, sampleRate)
                sink.configure(format.intOr(AndroidMediaFormat.KEY_SAMPLE_RATE, sampleRate), format.intOr(AndroidMediaFormat.KEY_CHANNEL_COUNT, 2))
                val onProgress = { us: Long ->
                    if (durationUs > 0) _progress.update { it + (asset.id to (us.toFloat() / durationUs).coerceIn(0f, 1f)) }
                }
                if (mime == AndroidMediaFormat.MIMETYPE_AUDIO_RAW) {
                    readRaw(extractor, format, sink, onProgress)
                } else {
                    decode(extractor, format, mime, sink, onProgress)
                }
                sink.finish()
                writer.close()
            } catch (e: Exception) {
                writer.close()
                temp.delete()
                throw e
            }
            if (writer.frames == 0L) {
                temp.delete()
                return null
            }
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
            return writer.frames
        } finally {
            extractor.release()
        }
    }

    /** WAV: PCM direkt aus dem Container. */
    private fun readRaw(extractor: MediaExtractor, format: AndroidMediaFormat, sink: AlignedSink, onProgress: (Long) -> Unit) {
        val encoding = format.intOr(AndroidMediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
        val buffer = ByteBuffer.allocate(maxOf(format.intOr(AndroidMediaFormat.KEY_MAX_INPUT_SIZE, 0), 256 * 1024)).order(ByteOrder.LITTLE_ENDIAN)
        while (true) {
            buffer.clear()
            val size = extractor.readSampleData(buffer, 0)
            if (size < 0) break
            buffer.position(0)
            buffer.limit(size)
            sink.add(buffer, encoding, extractor.sampleTime)
            onProgress(extractor.sampleTime)
            extractor.advance()
        }
    }

    private fun decode(extractor: MediaExtractor, format: AndroidMediaFormat, mime: String, sink: AlignedSink, onProgress: (Long) -> Unit) {
        val codec = MediaCodec.createDecoderByType(mime)
        try {
            codec.configure(format, null, null, 0)
            codec.start()
            val info = MediaCodec.BufferInfo()
            var encoding = AudioFormat.ENCODING_PCM_16BIT
            var inputDone = false
            var outputDone = false
            var idle = 0
            while (!outputDone && idle < 2_000) {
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
                            onProgress(extractor.sampleTime)
                            extractor.advance()
                        }
                    }
                }
                val outIndex = codec.dequeueOutputBuffer(info, TIMEOUT_US)
                when {
                    outIndex >= 0 -> {
                        idle = 0
                        val output = codec.getOutputBuffer(outIndex)
                        if (output != null && info.size > 0) {
                            output.position(info.offset)
                            output.limit(info.offset + info.size)
                            sink.add(output.slice().order(ByteOrder.LITTLE_ENDIAN), encoding, info.presentationTimeUs)
                        }
                        codec.releaseOutputBuffer(outIndex, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                    }
                    outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val out = codec.outputFormat
                        encoding = out.intOr(AndroidMediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
                        sink.configure(out.intOr(AndroidMediaFormat.KEY_SAMPLE_RATE, sink.inputRate), out.intOr(AndroidMediaFormat.KEY_CHANNEL_COUNT, sink.channels))
                    }
                    else -> idle++
                }
            }
        } finally {
            runCatching { codec.stop() }
            codec.release()
        }
    }

    private fun key(asset: MediaAsset): String {
        val digest = MessageDigest.getInstance("SHA-1").digest("${asset.uri}|${asset.fileSizeBytes}|$sampleRate|v1".toByteArray())
        return digest.joinToString("") { "%02x".format(it) }.take(24)
    }

    private fun AndroidMediaFormat.intOr(key: String, fallback: Int) = if (containsKey(key)) getInteger(key) else fallback

    companion object {
        const val MIX_SAMPLE_RATE = 48_000

        /** Obergrenze des Audio-Caches (≈ 1,5 h Ton). */
        const val MAX_CACHE_BYTES = 1024L * 1024 * 1024

        @Volatile
        private var instance: AudioConformer? = null

        /** Eine Aufbereitung pro App: Cache und fertige Quellen gelten für alle Editor-Sitzungen. */
        fun shared(context: Context): AudioConformer =
            instance ?: synchronized(this) { instance ?: AudioConformer(context.applicationContext).also { instance = it } }
        private const val TAG = "AudioConform"
        private const val TIMEOUT_US = 10_000L
    }
}

/**
 * Nimmt dekodierte Blöcke (beliebige Kanalzahl/Rate/Kodierung) entgegen, richtet sie an ihren
 * Zeitstempeln aus (Lücken → Stille, Überlappungen/Priming → verworfen), bringt sie auf Stereo
 * und rechnet sie auf die Mixrate um.
 */
private class AlignedSink(private val writer: PcmWriter, private val outputRate: Int) {
    var inputRate = outputRate
        private set
    var channels = 2
        private set
    private var resampler: StereoResampler? = null
    private var inputPosition = 0L // geschriebene Eingabe-Frames
    private var floats = FloatArray(0)
    private var stereo = FloatArray(0)
    private val emit: (FloatArray, Int) -> Unit = { buf, n -> writer.write(buf, n) }

    fun configure(rate: Int, channelCount: Int) {
        if (resampler != null && (rate != inputRate || channelCount != channels)) {
            // Formatwechsel mitten im Strom (selten): bisherige Ausgabe abschließen
            resampler?.finish(emit)
            resampler = null
        }
        inputRate = rate
        channels = channelCount.coerceAtLeast(1)
    }

    fun add(data: ByteBuffer, encoding: Int, presentationTimeUs: Long) {
        val frames = toFloats(data, encoding)
        if (frames == 0) return
        val resampler = resampler ?: StereoResampler(inputRate, outputRate).also { resampler = it }
        // Ausrichtung am Zeitstempel (Toleranz 2 ms gegen Rundungsrauschen der Container)
        var skip = 0
        if (presentationTimeUs >= 0 || inputPosition == 0L) {
            val expected = (presentationTimeUs * inputRate / 1_000_000.0).roundToLong()
            val diff = expected - inputPosition
            val tolerance = inputRate / 500
            if (diff > tolerance) {
                // Lücke → Stille einfügen
                var gap = diff
                val silence = FloatArray(2 * 1024)
                while (gap > 0) {
                    val n = minOf(1024L, gap).toInt()
                    resampler.process(silence, n, emit)
                    gap -= n
                }
                inputPosition = expected
            } else if (diff < -tolerance) {
                skip = minOf(frames.toLong(), -diff).toInt() // Priming/Überlappung verwerfen
            }
        }
        if (stereo.size < frames * 2) stereo = FloatArray(frames * 2)
        ChannelMapping.toStereo(floats, frames, channels, stereo)
        val used = frames - skip
        if (used > 0) {
            if (skip > 0) System.arraycopy(stereo, skip * 2, stereo, 0, used * 2)
            resampler.process(stereo, used, emit)
        }
        inputPosition += used
    }

    fun finish() {
        resampler?.finish(emit)
    }

    private fun toFloats(data: ByteBuffer, encoding: Int): Int {
        val samples = when (encoding) {
            AudioFormat.ENCODING_PCM_FLOAT -> data.remaining() / 4
            AudioFormat.ENCODING_PCM_8BIT -> data.remaining()
            ENCODING_PCM_24BIT -> data.remaining() / 3
            ENCODING_PCM_32BIT -> data.remaining() / 4
            else -> data.remaining() / 2
        }
        if (floats.size < samples) floats = FloatArray(samples)
        when (encoding) {
            AudioFormat.ENCODING_PCM_FLOAT -> for (i in 0 until samples) floats[i] = data.getFloat()
            AudioFormat.ENCODING_PCM_8BIT -> for (i in 0 until samples) floats[i] = ((data.get().toInt() and 0xFF) - 128) / 128f
            ENCODING_PCM_24BIT -> for (i in 0 until samples) {
                val b0 = data.get().toInt() and 0xFF
                val b1 = data.get().toInt() and 0xFF
                val b2 = data.get().toInt()
                floats[i] = ((b2 shl 16) or (b1 shl 8) or b0) / 8_388_608f
            }
            ENCODING_PCM_32BIT -> for (i in 0 until samples) floats[i] = data.getInt() / 2_147_483_648f
            else -> for (i in 0 until samples) floats[i] = data.getShort() / 32_768f
        }
        return samples / channels
    }

    private companion object {
        const val ENCODING_PCM_24BIT = 21 // AudioFormat.ENCODING_PCM_24BIT_PACKED (API 31)
        const val ENCODING_PCM_32BIT = 22 // AudioFormat.ENCODING_PCM_32BIT (API 31)
    }
}

/** Schreibt 16-Bit-Stereo mit Kopf: "PCM1", Rate, Frames. */
private class PcmWriter(private val file: File, private val sampleRate: Int) {
    private val stream = BufferedOutputStream(FileOutputStream(file), 1 shl 16)
    private val bytes = ByteBuffer.allocate(4096 * 4).order(ByteOrder.LITTLE_ENDIAN)
    var frames = 0L
        private set

    init {
        stream.write(ByteArray(MappedPcmSource.HEADER_BYTES)) // Platzhalter, wird beim Schließen gefüllt
    }

    fun write(samples: FloatArray, count: Int) {
        var i = 0
        while (i < count * 2) {
            bytes.clear()
            val n = minOf(count * 2 - i, bytes.capacity() / 2)
            for (k in 0 until n) {
                val v = (samples[i + k].coerceIn(-1f, 1f) * 32_767f).roundToInt()
                bytes.putShort(v.toShort())
            }
            stream.write(bytes.array(), 0, n * 2)
            i += n
        }
        frames += count
    }

    fun close() {
        stream.close()
        RandomAccessFile(file, "rw").use { raf ->
            raf.seek(0)
            val header = ByteBuffer.allocate(MappedPcmSource.HEADER_BYTES).order(ByteOrder.LITTLE_ENDIAN)
            header.putInt(MappedPcmSource.MAGIC).putInt(sampleRate).putLong(frames)
            raf.write(header.array())
        }
    }
}

/** Aufbereitete Quelle im Speicher abgebildet (Memory-Mapping) – lesbar aus dem Audio-Thread. */
class MappedPcmSource private constructor(private val samples: ShortBuffer, override val frames: Long, val path: String? = null) : PcmSource {

    override fun read(frame: Long, dst: FloatArray, dstFrame: Int, count: Int) {
        var o = dstFrame * 2
        for (i in 0 until count) {
            val f = frame + i
            if (f < 0 || f >= frames) {
                dst[o] = 0f
                dst[o + 1] = 0f
            } else {
                val idx = (f * 2).toInt()
                dst[o] = samples.get(idx) * SCALE
                dst[o + 1] = samples.get(idx + 1) * SCALE
            }
            o += 2
        }
    }

    companion object {
        const val MAGIC = 0x50434D31 // "PCM1"
        const val HEADER_BYTES = 16
        private const val SCALE = 1f / 32_768f

        fun open(file: File, sampleRate: Int): MappedPcmSource? {
            if (!file.exists() || file.length() < HEADER_BYTES) return null
            return runCatching {
                RandomAccessFile(file, "r").use { raf ->
                    val header = ByteBuffer.allocate(HEADER_BYTES).order(ByteOrder.LITTLE_ENDIAN)
                    raf.channel.read(header, 0)
                    header.flip()
                    if (header.getInt() != MAGIC || header.getInt() != sampleRate) return null
                    val frames = header.getLong()
                    if (frames <= 0 || HEADER_BYTES + frames * 4 > file.length()) return null
                    val mapped = raf.channel.map(FileChannel.MapMode.READ_ONLY, HEADER_BYTES.toLong(), frames * 4)
                    mapped.order(ByteOrder.LITTLE_ENDIAN)
                    MappedPcmSource(mapped.asShortBuffer(), frames, file.path)
                }
            }.getOrNull()
        }
    }
}
