package com.tingeltangel.videoeditor.engine.api.mux

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import kotlin.math.roundToLong
import kotlin.random.Random

/**
 * Schreibt Matroska-Dateien (.mkv) bzw. WebM (DocType „webm“): EBML-Kopf, Segment mit SeekHead,
 * Info (Dauer), Tracks, Clustern aus SimpleBlocks und Cues (Sprungmarken an Schlüsselbildern).
 * Ohne Android-Abhängigkeiten – die Daten kommen schon kodiert an (H.264/H.265 als
 * Längen-präfixierte NAL-Einheiten, VP9/AV1/AAC/Opus roh).
 *
 * Zeitbasis: 1 ms (TimecodeScale 1 000 000 ns), wie bei den meisten Matroska-Dateien.
 */
class MatroskaWriter(private val file: File, private val docType: String = "matroska") {

    sealed class Track {
        abstract val codecId: String
        abstract val codecPrivate: ByteArray?
    }

    data class VideoTrack(
        override val codecId: String,
        override val codecPrivate: ByteArray?,
        val width: Int,
        val height: Int,
        /** Bilddauer in ns (0 = unbekannt). */
        val defaultDurationNs: Long = 0,
    ) : Track()

    data class AudioTrack(
        override val codecId: String,
        override val codecPrivate: ByteArray?,
        val sampleRate: Int,
        val channels: Int,
        val codecDelayNs: Long = 0,
        val seekPreRollNs: Long = 0,
    ) : Track()

    private val tracks = ArrayList<Track>()
    private lateinit var out: RandomAccessFile
    private var started = false
    private var segmentSizePos = 0L
    private var segmentDataStart = 0L
    private var seekHeadPos = 0L
    private var durationPos = 0L
    private var infoPos = 0L
    private var tracksPos = 0L
    private val cues = ArrayList<Triple<Long, Int, Long>>() // Zeit (ms), Spur, Cluster-Position
    private var cluster: ByteArrayOutputStream? = null
    private var clusterTimecode = 0L
    private var clusterHasKey = false
    private var lastTimecode = 0L
    private var maxEndMs = 0L
    private val videoTrack: Int get() = tracks.indexOfFirst { it is VideoTrack } + 1

    /** Spur hinzufügen (vor [start]); liefert die Spurnummer (ab 1). */
    fun addTrack(track: Track): Int {
        check(!started)
        tracks += track
        return tracks.size
    }

    fun start() {
        check(!started && tracks.isNotEmpty())
        started = true
        file.delete()
        out = RandomAccessFile(file, "rw")
        out.setLength(0)
        // EBML-Kopf
        write(element(EBML) {
            uint(EBML_VERSION, 1); uint(EBML_READ_VERSION, 1); uint(EBML_MAX_ID_LENGTH, 4); uint(EBML_MAX_SIZE_LENGTH, 8)
            string(DOC_TYPE, docType); uint(DOC_TYPE_VERSION, 4); uint(DOC_TYPE_READ_VERSION, 2)
        })
        // Segment mit später eingetragener Größe
        write(id(SEGMENT))
        segmentSizePos = out.filePointer
        write(byteArrayOf(0x01, 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte()))
        segmentDataStart = out.filePointer
        // Platz für den SeekHead (am Ende eingetragen)
        seekHeadPos = out.filePointer
        write(voidElement(SEEK_HEAD_SPACE))
        // Info
        infoPos = out.filePointer
        val info = Ebml().apply {
            uint(TIMECODE_SCALE, 1_000_000)
            string(MUXING_APP, "VideoEditor")
            string(WRITING_APP, "VideoEditor")
        }
        // Dauer als 8-Byte-Float, Position merken
        val infoBody = ByteArrayOutputStream()
        infoBody.write(info.bytes())
        val durationOffsetInBody = infoBody.size() + id(DURATION).size + 1
        infoBody.write(id(DURATION)); infoBody.write(size(8)); infoBody.write(double(0.0))
        write(id(INFO)); write(size(infoBody.size().toLong()))
        durationPos = out.filePointer + durationOffsetInBody
        write(infoBody.toByteArray())
        // Tracks
        tracksPos = out.filePointer
        write(element(TRACKS) {
            tracks.forEachIndexed { index, track ->
                child(TRACK_ENTRY) {
                    uint(TRACK_NUMBER, (index + 1).toLong())
                    uint(TRACK_UID, Random.nextLong(1, Long.MAX_VALUE))
                    uint(FLAG_LACING, 0)
                    string(CODEC_ID, track.codecId)
                    track.codecPrivate?.let { bytes(CODEC_PRIVATE, it) }
                    when (track) {
                        is VideoTrack -> {
                            uint(TRACK_TYPE, 1)
                            if (track.defaultDurationNs > 0) uint(DEFAULT_DURATION, track.defaultDurationNs)
                            child(VIDEO) {
                                uint(PIXEL_WIDTH, track.width.toLong()); uint(PIXEL_HEIGHT, track.height.toLong())
                                uint(DISPLAY_WIDTH, track.width.toLong()); uint(DISPLAY_HEIGHT, track.height.toLong())
                            }
                        }
                        is AudioTrack -> {
                            uint(TRACK_TYPE, 2)
                            if (track.codecDelayNs > 0) uint(CODEC_DELAY, track.codecDelayNs)
                            if (track.seekPreRollNs > 0) uint(SEEK_PRE_ROLL, track.seekPreRollNs)
                            child(AUDIO) {
                                float(SAMPLING_FREQUENCY, track.sampleRate.toDouble()); uint(CHANNELS, track.channels.toLong())
                            }
                        }
                    }
                }
            }
        })
    }

    /** Ein kodiertes Paket ([ptsUs] = Anzeigezeit). Schlüsselbilder der Videospur beginnen neue Cluster. */
    fun writeSample(track: Int, data: ByteArray, offset: Int, length: Int, ptsUs: Long, keyframe: Boolean, durationUs: Long = 0) {
        check(started)
        val tc = (ptsUs / 1000.0).roundToLong().coerceAtLeast(0)
        val isVideo = track == videoTrack
        val current = cluster
        val needNew = current == null ||
            (isVideo && keyframe && current.size() > 0 && tc != clusterTimecode) ||
            tc - clusterTimecode > 30_000 || tc - clusterTimecode < -30_000 ||
            current.size() > MAX_CLUSTER_BYTES
        if (needNew) {
            flushCluster()
            cluster = ByteArrayOutputStream(1 shl 16)
            clusterTimecode = tc
            clusterHasKey = isVideo && keyframe
        }
        val body = cluster!!
        // SimpleBlock: Spurnummer (vint), relative Zeit (int16), Flags, Daten
        val rel = (tc - clusterTimecode).toInt()
        val header = byteArrayOf((0x80 or track).toByte(), (rel shr 8).toByte(), rel.toByte(), (if (keyframe) 0x80 else 0x00).toByte())
        body.write(id(SIMPLE_BLOCK))
        body.write(size((header.size + length).toLong()))
        body.write(header)
        body.write(data, offset, length)
        lastTimecode = maxOf(lastTimecode, tc)
        maxEndMs = maxOf(maxEndMs, tc + durationUs / 1000)
    }

    private fun flushCluster() {
        val body = cluster ?: return
        cluster = null
        if (body.size() == 0) return
        val pos = out.filePointer - segmentDataStart
        if (clusterHasKey) cues += Triple(clusterTimecode, videoTrack, pos)
        val head = Ebml().apply { uint(CLUSTER_TIMECODE, clusterTimecode) }.bytes()
        write(id(CLUSTER))
        write(size((head.size + body.size()).toLong()))
        write(head)
        body.writeTo(object : java.io.OutputStream() {
            override fun write(b: Int) = out.write(b)
            override fun write(b: ByteArray, off: Int, len: Int) = out.write(b, off, len)
        })
    }

    /** Schließt die Datei: letzter Cluster, Cues, SeekHead, Dauer und Segmentgröße. */
    fun finish(durationUs: Long) {
        if (!started) return
        flushCluster()
        val cuesPos = out.filePointer
        if (cues.isNotEmpty()) {
            write(element(CUES) {
                for ((time, track, pos) in cues) child(CUE_POINT) {
                    uint(CUE_TIME, time)
                    child(CUE_TRACK_POSITIONS) { uint(CUE_TRACK, track.toLong()); uint(CUE_CLUSTER_POSITION, pos) }
                }
            })
        }
        val end = out.filePointer
        // Dauer (ms)
        out.seek(durationPos)
        out.write(double(maxOf(durationUs / 1000.0, maxEndMs.toDouble())))
        // SeekHead in den reservierten Platz
        val seek = element(SEEK_HEAD) {
            fun entry(target: Long, pos: Long) = child(SEEK) { bytes(SEEK_ID, id(target)); uint(SEEK_POSITION, pos - segmentDataStart) }
            entry(INFO, infoPos)
            entry(TRACKS, tracksPos)
            if (cues.isNotEmpty()) entry(CUES, cuesPos)
        }
        out.seek(seekHeadPos)
        write(seek)
        write(voidElement(SEEK_HEAD_SPACE - seek.size))
        // Segmentgröße
        out.seek(segmentSizePos)
        val segmentSize = end - segmentDataStart
        val sizeBytes = ByteArray(8)
        sizeBytes[0] = 0x01
        for (i in 1..7) sizeBytes[i] = (segmentSize shr (8 * (7 - i))).toByte()
        write(sizeBytes)
        out.close()
    }

    /** Nur aufräumen (Abbruch). */
    fun close() {
        if (started) runCatching { out.close() }
    }

    private fun write(bytes: ByteArray) = out.write(bytes)

    /** Platzhalter-Element (Void) mit genau [total] Byte. */
    private fun voidElement(total: Int): ByteArray {
        require(total >= 9)
        val payload = total - 9
        val b = ByteArray(total)
        b[0] = 0xEC.toByte()
        b[1] = 0x01
        for (i in 2..8) b[i] = (payload.toLong() shr (8 * (8 - i))).toByte()
        return b
    }

    /** Kleiner EBML-Baukasten. */
    class Ebml {
        private val buf = ByteArrayOutputStream()
        fun bytes(): ByteArray = buf.toByteArray()
        fun uint(elementId: Long, value: Long) = raw(elementId, uintBytes(value))
        fun string(elementId: Long, value: String) = raw(elementId, value.toByteArray(Charsets.UTF_8))
        fun float(elementId: Long, value: Double) = raw(elementId, double(value))
        fun bytes(elementId: Long, value: ByteArray) = raw(elementId, value)
        fun child(elementId: Long, block: Ebml.() -> Unit) = raw(elementId, Ebml().apply(block).bytes())
        private fun raw(elementId: Long, data: ByteArray) {
            buf.write(id(elementId)); buf.write(size(data.size.toLong())); buf.write(data)
        }
    }

    companion object {
        const val MAX_CLUSTER_BYTES = 8 * 1024 * 1024
        const val SEEK_HEAD_SPACE = 160

        const val EBML = 0x1A45DFA3L
        const val EBML_VERSION = 0x4286L
        const val EBML_READ_VERSION = 0x42F7L
        const val EBML_MAX_ID_LENGTH = 0x42F2L
        const val EBML_MAX_SIZE_LENGTH = 0x42F3L
        const val DOC_TYPE = 0x4282L
        const val DOC_TYPE_VERSION = 0x4287L
        const val DOC_TYPE_READ_VERSION = 0x4285L
        const val SEGMENT = 0x18538067L
        const val SEEK_HEAD = 0x114D9B74L
        const val SEEK = 0x4DBBL
        const val SEEK_ID = 0x53ABL
        const val SEEK_POSITION = 0x53ACL
        const val INFO = 0x1549A966L
        const val TIMECODE_SCALE = 0x2AD7B1L
        const val DURATION = 0x4489L
        const val MUXING_APP = 0x4D80L
        const val WRITING_APP = 0x5741L
        const val TRACKS = 0x1654AE6BL
        const val TRACK_ENTRY = 0xAEL
        const val TRACK_NUMBER = 0xD7L
        const val TRACK_UID = 0x73C5L
        const val TRACK_TYPE = 0x83L
        const val FLAG_LACING = 0x9CL
        const val DEFAULT_DURATION = 0x23E383L
        const val CODEC_ID = 0x86L
        const val CODEC_PRIVATE = 0x63A2L
        const val CODEC_DELAY = 0x56AAL
        const val SEEK_PRE_ROLL = 0x56BBL
        const val VIDEO = 0xE0L
        const val PIXEL_WIDTH = 0xB0L
        const val PIXEL_HEIGHT = 0xBAL
        const val DISPLAY_WIDTH = 0x54B0L
        const val DISPLAY_HEIGHT = 0x54BAL
        const val AUDIO = 0xE1L
        const val SAMPLING_FREQUENCY = 0xB5L
        const val CHANNELS = 0x9FL
        const val CLUSTER = 0x1F43B675L
        const val CLUSTER_TIMECODE = 0xE7L
        const val SIMPLE_BLOCK = 0xA3L
        const val CUES = 0x1C53BB6BL
        const val CUE_POINT = 0xBBL
        const val CUE_TIME = 0xB3L
        const val CUE_TRACK_POSITIONS = 0xB7L
        const val CUE_TRACK = 0xF7L
        const val CUE_CLUSTER_POSITION = 0xF1L

        fun element(elementId: Long, block: Ebml.() -> Unit): ByteArray {
            val body = Ebml().apply(block).bytes()
            return id(elementId) + size(body.size.toLong()) + body
        }

        /** Element-ID: die Bytes, wie sie in der Spezifikation stehen (Längenmarker inklusive). */
        fun id(value: Long): ByteArray {
            val n = when {
                value > 0xFFFFFF -> 4
                value > 0xFFFF -> 3
                value > 0xFF -> 2
                else -> 1
            }
            return ByteArray(n) { i -> (value shr (8 * (n - 1 - i))).toByte() }
        }

        /** Größe als EBML-Vint mit minimaler Länge. */
        fun size(value: Long): ByteArray {
            var len = 1
            while (len < 8 && value >= (1L shl (7 * len)) - 1) len++
            val b = ByteArray(len)
            for (i in 0 until len) b[i] = (value shr (8 * (len - 1 - i))).toByte()
            b[0] = (b[0].toInt() or (0x80 ushr (len - 1))).toByte()
            return b
        }

        fun uintBytes(value: Long): ByteArray {
            var n = 1
            while (n < 8 && (value ushr (8 * n)) != 0L) n++
            return ByteArray(n) { i -> (value ushr (8 * (n - 1 - i))).toByte() }
        }

        fun double(value: Double): ByteArray {
            val bits = java.lang.Double.doubleToLongBits(value)
            return ByteArray(8) { i -> (bits ushr (8 * (7 - i))).toByte() }
        }
    }
}

/**
 * Hilfen für H.264/H.265/AV1: Annex-B-Startcodes ↔ Längenpräfix und die Konfigurationsblöcke
 * (avcC, hvcC, av1C), die Container statt der Parametersätze im Datenstrom erwarten.
 */
object NalUnits {
    /** NAL-Einheiten eines Annex-B-Puffers (ohne Startcodes). */
    fun split(data: ByteArray, offset: Int = 0, length: Int = data.size - offset): List<ByteArray> {
        val end = offset + length
        val starts = ArrayList<Pair<Int, Int>>() // (Startcode-Position, Daten-Beginn)
        var i = offset
        while (i + 2 < end) {
            if (data[i].toInt() == 0 && data[i + 1].toInt() == 0) {
                if (data[i + 2].toInt() == 1) {
                    starts += i to i + 3; i += 3; continue
                }
                if (i + 3 < end && data[i + 2].toInt() == 0 && data[i + 3].toInt() == 1) {
                    starts += i to i + 4; i += 4; continue
                }
            }
            i++
        }
        if (starts.isEmpty()) return listOf(data.copyOfRange(offset, end))
        return starts.mapIndexed { k, (_, begin) ->
            var stop = if (k + 1 < starts.size) starts[k + 1].first else end
            // Nachlaufende Nullbytes gehören zum nächsten Startcode
            while (stop > begin && data[stop - 1].toInt() == 0 && k + 1 < starts.size) stop--
            data.copyOfRange(begin, stop)
        }.filter { it.isNotEmpty() }
    }

    /** true, wenn der Puffer mit einem Annex-B-Startcode beginnt. */
    fun isAnnexB(data: ByteArray, offset: Int = 0, length: Int = data.size - offset): Boolean =
        length >= 4 && data[offset].toInt() == 0 && data[offset + 1].toInt() == 0 &&
            (data[offset + 2].toInt() == 1 || (data[offset + 2].toInt() == 0 && data[offset + 3].toInt() == 1))

    /** Annex B → 4-Byte-Längenpräfix (wie in MP4/MKV). */
    fun toLengthPrefixed(data: ByteArray, offset: Int, length: Int): ByteArray {
        if (!isAnnexB(data, offset, length)) return data.copyOfRange(offset, offset + length)
        val out = ByteArrayOutputStream(length + 16)
        for (nal in split(data, offset, length)) {
            out.write(nal.size ushr 24); out.write(nal.size ushr 16); out.write(nal.size ushr 8); out.write(nal.size)
            out.write(nal)
        }
        return out.toByteArray()
    }

    fun avcType(nal: ByteArray) = nal[0].toInt() and 0x1F
    fun hevcType(nal: ByteArray) = (nal[0].toInt() shr 1) and 0x3F

    /** Emulation-Prevention-Bytes (00 00 03) entfernen. */
    fun unescape(nal: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(nal.size)
        var zeros = 0
        for (b in nal) {
            val v = b.toInt() and 0xFF
            if (zeros >= 2 && v == 3) { zeros = 0; continue }
            out.write(v)
            zeros = if (v == 0) zeros + 1 else 0
        }
        return out.toByteArray()
    }

    /** AVCDecoderConfigurationRecord aus SPS und PPS. */
    fun avcC(sps: List<ByteArray>, pps: List<ByteArray>): ByteArray {
        require(sps.isNotEmpty() && pps.isNotEmpty()) { "SPS/PPS fehlen" }
        val s = sps[0]
        val out = ByteArrayOutputStream()
        out.write(1); out.write(s[1].toInt() and 0xFF); out.write(s[2].toInt() and 0xFF); out.write(s[3].toInt() and 0xFF)
        out.write(0xFF) // 4-Byte-Längen
        out.write(0xE0 or sps.size)
        for (x in sps) { out.write(x.size shr 8); out.write(x.size and 0xFF); out.write(x) }
        out.write(pps.size)
        for (x in pps) { out.write(x.size shr 8); out.write(x.size and 0xFF); out.write(x) }
        return out.toByteArray()
    }

    /** HEVCDecoderConfigurationRecord aus VPS, SPS und PPS (Profil/Stufe aus dem SPS). */
    fun hvcC(vps: List<ByteArray>, sps: List<ByteArray>, pps: List<ByteArray>): ByteArray {
        require(vps.isNotEmpty() && sps.isNotEmpty() && pps.isNotEmpty()) { "VPS/SPS/PPS fehlen" }
        // SPS: 2 Byte NAL-Kopf, 1 Byte (VPS-ID, max_sub_layers, nesting), dann profile_tier_level (12 Byte)
        val raw = unescape(sps[0])
        val ptl = if (raw.size >= 15) raw.copyOfRange(3, 15) else ByteArray(12).also { it[0] = 1; it[11] = 93 }
        val maxSubLayers = if (raw.size > 2) ((raw[2].toInt() shr 1) and 0x07) + 1 else 1
        val out = ByteArrayOutputStream()
        out.write(1)
        out.write(ptl, 0, 12) // general_profile_space/tier/profile_idc, compat flags (4), constraint flags (6), level_idc
        out.write(0xF0); out.write(0x00) // min_spatial_segmentation_idc = 0
        out.write(0xFC) // parallelismType = 0
        out.write(0xFD) // chroma_format_idc = 1 (4:2:0)
        out.write(0xF8) // bit_depth_luma_minus8 = 0
        out.write(0xF8) // bit_depth_chroma_minus8 = 0
        out.write(0x00); out.write(0x00) // avgFrameRate
        out.write(((maxSubLayers and 0x07) shl 3) or 0x04 or 0x03) // constantFrameRate 0, numTemporalLayers, temporalIdNested 1, lengthSizeMinusOne 3
        val arrays = listOf(32 to vps, 33 to sps, 34 to pps)
        out.write(arrays.size)
        for ((type, list) in arrays) {
            out.write(0x80 or type)
            out.write(list.size shr 8); out.write(list.size and 0xFF)
            for (x in list) { out.write(x.size shr 8); out.write(x.size and 0xFF); out.write(x) }
        }
        return out.toByteArray()
    }

    /** Konfiguration aus Annex-B-Codec-Daten (csd-0/csd-1 von MediaCodec) für H.264. */
    fun avcFromCsd(vararg csd: ByteArray): ByteArray {
        val nals = csd.flatMap { split(it) }
        return avcC(nals.filter { avcType(it) == 7 }, nals.filter { avcType(it) == 8 })
    }

    fun hevcFromCsd(vararg csd: ByteArray): ByteArray {
        val nals = csd.flatMap { split(it) }
        return hvcC(nals.filter { hevcType(it) == 32 }, nals.filter { hevcType(it) == 33 }, nals.filter { hevcType(it) == 34 })
    }

    /**
     * AV1CodecConfigurationRecord: ist [csd] schon einer (beginnt mit 0x81), unverändert; sonst
     * (Sequence-Header-OBU) mit Kopf für Profil 0, 8 Bit, 4:2:0 versehen.
     */
    fun av1C(csd: ByteArray): ByteArray {
        if (csd.isNotEmpty() && (csd[0].toInt() and 0xFF) == 0x81) return csd
        val head = byteArrayOf(0x81.toByte(), 0x00, 0x0C, 0x00)
        return head + csd
    }
}
