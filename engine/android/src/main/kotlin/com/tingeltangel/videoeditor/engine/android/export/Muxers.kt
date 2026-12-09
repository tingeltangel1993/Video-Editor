package com.tingeltangel.videoeditor.engine.android.export

import android.media.MediaCodec
import android.media.MediaFormat
import android.media.MediaMuxer
import com.tingeltangel.videoeditor.core.model.VideoContainer
import com.tingeltangel.videoeditor.engine.api.mux.MatroskaWriter
import com.tingeltangel.videoeditor.engine.api.mux.NalUnits
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Schreibt die kodierten Spuren in eine Datei. MP4/MOV und WebM über den Muxer des Systems
 * (MediaMuxer), MKV über den eigenen Matroska-Writer. Wie MediaMuxer: erst alle Spuren anmelden,
 * dann [start], dann Pakete.
 */
internal interface ExportMuxer {
    fun addTrack(format: MediaFormat): Int
    fun start()
    fun write(track: Int, buffer: ByteBuffer, info: MediaCodec.BufferInfo)
    fun stop()
    fun release()

    companion object {
        /** Muxer für [container]; [rotated] = Bild quer kodiert, beim Abspielen 90° drehen (nur MP4/MOV). */
        fun create(container: VideoContainer, file: File, rotated: Boolean, frameDurationNs: Long): ExportMuxer = when (container) {
            VideoContainer.MP4 -> PlatformMuxer(file, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4, rotated, quickTime = false)
            VideoContainer.MOV -> PlatformMuxer(file, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4, rotated, quickTime = true)
            VideoContainer.WEBM -> PlatformMuxer(file, MediaMuxer.OutputFormat.MUXER_OUTPUT_WEBM, false, quickTime = false)
            VideoContainer.MKV -> MatroskaMuxer(file, frameDurationNs)
        }
    }
}

/** MediaMuxer; für MOV wird danach die Dateikennung auf QuickTime gesetzt ([QuickTime.brand]). */
internal class PlatformMuxer(private val file: File, format: Int, rotated: Boolean, private val quickTime: Boolean) : ExportMuxer {
    private val muxer = MediaMuxer(file.path, format).apply { if (rotated) setOrientationHint(90) }

    override fun addTrack(format: MediaFormat) = muxer.addTrack(format)
    override fun start() = muxer.start()
    override fun write(track: Int, buffer: ByteBuffer, info: MediaCodec.BufferInfo) = muxer.writeSampleData(track, buffer, info)

    override fun stop() {
        muxer.stop()
        if (quickTime) QuickTime.brand(file)
    }

    override fun release() = muxer.release()
}

/**
 * Matroska über [MatroskaWriter]: Konfiguration (avcC/hvcC/av1C, AudioSpecificConfig, OpusHead)
 * aus den Codec-Daten des Encoders, H.264/H.265 von Annex B in Längenpräfix umgesetzt.
 */
internal class MatroskaMuxer(file: File, private val frameDurationNs: Long, docType: String = "matroska") : ExportMuxer {
    private val writer = MatroskaWriter(file, docType)
    private val mimes = ArrayList<String>()
    private var lastUs = 0L
    private var scratch = ByteArray(1 shl 16)

    private fun MediaFormat.csd(i: Int): ByteArray? = if (containsKey("csd-$i")) getByteBuffer("csd-$i")?.let { b ->
        val d = b.duplicate()
        d.position(0)
        ByteArray(d.remaining()).also { d.get(it) }
    } else null

    override fun addTrack(format: MediaFormat): Int {
        val mime = format.getString(MediaFormat.KEY_MIME) ?: throw IllegalArgumentException("Spur ohne Format")
        val track = when (mime) {
            MediaFormat.MIMETYPE_VIDEO_AVC -> video(format, "V_MPEG4/ISO/AVC", NalUnits.avcFromCsd(*listOfNotNull(format.csd(0), format.csd(1)).toTypedArray()))
            MediaFormat.MIMETYPE_VIDEO_HEVC -> video(format, "V_MPEGH/ISO/HEVC", NalUnits.hevcFromCsd(*listOfNotNull(format.csd(0), format.csd(1), format.csd(2)).toTypedArray()))
            MediaFormat.MIMETYPE_VIDEO_VP9 -> video(format, "V_VP9", null)
            MediaFormat.MIMETYPE_VIDEO_AV1 -> video(format, "V_AV1", format.csd(0)?.let { NalUnits.av1C(it) })
            MediaFormat.MIMETYPE_AUDIO_AAC -> MatroskaWriter.AudioTrack(
                "A_AAC", format.csd(0), format.getInteger(MediaFormat.KEY_SAMPLE_RATE), format.getInteger(MediaFormat.KEY_CHANNEL_COUNT),
            )
            MediaFormat.MIMETYPE_AUDIO_OPUS -> MatroskaWriter.AudioTrack(
                "A_OPUS", format.csd(0), format.getInteger(MediaFormat.KEY_SAMPLE_RATE), format.getInteger(MediaFormat.KEY_CHANNEL_COUNT),
                codecDelayNs = format.csd(1)?.let { le64(it) } ?: 0L, seekPreRollNs = format.csd(2)?.let { le64(it) } ?: 80_000_000L,
            )
            else -> throw IllegalArgumentException("$mime kann nicht in MKV geschrieben werden")
        }
        mimes += mime
        return writer.addTrack(track) - 1
    }

    private fun video(format: MediaFormat, codecId: String, codecPrivate: ByteArray?) = MatroskaWriter.VideoTrack(
        codecId, codecPrivate, format.getInteger(MediaFormat.KEY_WIDTH), format.getInteger(MediaFormat.KEY_HEIGHT), frameDurationNs,
    )

    private fun le64(b: ByteArray): Long = if (b.size >= 8) ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).long else 0L

    override fun start() = writer.start()

    override fun write(track: Int, buffer: ByteBuffer, info: MediaCodec.BufferInfo) {
        val n = buffer.remaining()
        if (scratch.size < n) scratch = ByteArray(n + (n shr 2))
        buffer.get(scratch, 0, n)
        val mime = mimes[track]
        val key = mime.startsWith("audio/") || info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME != 0
        if (mime == MediaFormat.MIMETYPE_VIDEO_AVC || mime == MediaFormat.MIMETYPE_VIDEO_HEVC) {
            val data = NalUnits.toLengthPrefixed(scratch, 0, n)
            writer.writeSample(track + 1, data, 0, data.size, info.presentationTimeUs, key)
        } else {
            writer.writeSample(track + 1, scratch, 0, n, info.presentationTimeUs, key)
        }
        if (mime.startsWith("video/")) lastUs = maxOf(lastUs, info.presentationTimeUs)
    }

    override fun stop() = writer.finish(lastUs + frameDurationNs / 1000)

    override fun release() = writer.close()
}

/**
 * QuickTime (.mov): Boxstruktur wie MP4 (moov/trak/mdia, avc1/hvc1, mp4a) – Kennung im
 * ftyp-Kopf auf „qt  “ gesetzt, wie QuickTime-Dateien von Kameras und Schnittprogrammen.
 * Geändert wird nur der Inhalt des ftyp-Kastens (gleiche Länge), sonst nichts.
 */
internal object QuickTime {
    private val QT = "qt  ".toByteArray(Charsets.ISO_8859_1)

    fun brand(file: File) {
        RandomAccessFile(file, "rw").use { f ->
            val head = ByteArray(8)
            f.readFully(head)
            val size = ByteBuffer.wrap(head, 0, 4).int
            require(String(head, 4, 4, Charsets.ISO_8859_1) == "ftyp" && size >= 16) { "Keine ftyp-Box am Dateianfang" }
            // major_brand, minor_version (QuickTime 2005.03), compatible_brands
            f.seek(8)
            f.write(QT)
            f.write(byteArrayOf(0x20, 0x05, 0x03, 0x00))
            var pos = 16L
            while (pos + 4 <= size) {
                f.seek(pos)
                f.write(QT)
                pos += 4
            }
        }
    }

    fun majorBrand(file: File): String = RandomAccessFile(file, "r").use { f ->
        val head = ByteArray(12)
        f.readFully(head)
        String(head, 8, 4, Charsets.ISO_8859_1)
    }
}
