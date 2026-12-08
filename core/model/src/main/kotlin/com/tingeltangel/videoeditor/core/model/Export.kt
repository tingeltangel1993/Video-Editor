package com.tingeltangel.videoeditor.core.model

import kotlinx.serialization.Serializable
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** Auflösungsstufe des Exports. */
@Serializable
enum class ExportResolution(val label: String, val shortSide: Int) {
    FULL_HD("1080p", 1080),
    UHD("4K", 2160),
    CUSTOM("Individuell", 0),
}

/** Videocodec; [mime] für MediaCodec. */
@Serializable
enum class VideoCodec(val label: String, val mime: String, val description: String) {
    H264("H.264", "video/avc", "AVC – läuft überall"),
    H265("H.265", "video/hevc", "HEVC – etwa 40 % kleiner bei gleicher Qualität"),
}

/** Bildqualität: Bits je Pixel und Bild (H.264); H.265 braucht etwa 60 % davon. */
@Serializable
enum class ExportQuality(val label: String, val bitsPerPixel: Double) {
    LOW("Niedrig", 0.06),
    MEDIUM("Mittel", 0.1),
    HIGH("Hoch", 0.16),
}

/**
 * Export-Einstellungen. Die Bildgröße ergibt sich aus Stufe und Seitenverhältnis
 * (1080p 16:9 = 1920 × 1080, 9:16 = 1080 × 1920, 1:1 = 1080 × 1080; 4K entsprechend 2160) oder
 * frei bei [ExportResolution.CUSTOM]. Abweichungen vom Projektformat werden eingepasst (wie in
 * der Vorschau: jede Quelle wird ins Bild eingepasst, Position relativ zur Bildgröße).
 */
@Serializable
data class ExportSettings(
    val resolution: ExportResolution = ExportResolution.FULL_HD,
    val aspect: AspectRatioPreset = AspectRatioPreset.LANDSCAPE_16_9,
    val customWidth: Int = 1920,
    val customHeight: Int = 1080,
    val frameRate: FrameRate = FrameRate.FPS_30,
    val codec: VideoCodec = VideoCodec.H264,
    val quality: ExportQuality = ExportQuality.MEDIUM,
    val audioBitrateKbps: Int = 192,
    /** Dateiname ohne Endung; leer = Projektname mit Zeitstempel. */
    val fileName: String = "",
    /** Feste Videobitrate (z. B. von der Originalquelle übernommen); null = aus [quality] berechnet. */
    val videoBitrateKbps: Int? = null,
    /** Abtastrate des Tons (44 100 oder 48 000); null = wie in den Projekteinstellungen. */
    val audioSampleRate: Int? = null,
    /** Tonkanäle; null = wie in den Projekteinstellungen. */
    val audioChannels: AudioChannels? = null,
) {
    /** Bildgröße mit geraden Kantenlängen. */
    val size: Resolution
        get() = when (resolution) {
            ExportResolution.CUSTOM -> Resolution(even(customWidth), even(customHeight))
            else -> {
                val short = resolution.shortSide
                if (aspect.widthRatio >= aspect.heightRatio) {
                    Resolution(even(short * aspect.widthRatio / aspect.heightRatio.toDouble()), short)
                } else {
                    Resolution(short, even(short * aspect.heightRatio / aspect.widthRatio.toDouble()))
                }
            }
        }

    /**
     * Videobitrate in bit/s: die feste Bitrate ([videoBitrateKbps]) oder nach Bildgröße, Bildrate,
     * Qualität und Codec berechnet (mindestens 500 kbit/s).
     */
    val videoBitrate: Int
        get() {
            videoBitrateKbps?.let { return (it.toLong() * 1000).coerceIn(MIN_VIDEO_KBPS * 1000L, MAX_VIDEO_KBPS * 1000L).toInt() }
            val s = size
            val factor = if (codec == VideoCodec.H265) 0.6 else 1.0
            return (s.width.toLong() * s.height * frameRate.fps * quality.bitsPerPixel * factor).toLong()
                .coerceIn(500_000L, 200_000_000L).toInt()
        }

    val audioBitrate: Int get() = audioBitrateKbps * 1000

    /** Fehlermeldung für ungültige Einstellungen oder null. */
    fun validate(): String? {
        val s = size
        return when {
            frameRate !in FRAME_RATES -> "Bildrate ${frameRate.label} wird nicht angeboten"
            audioBitrateKbps !in AUDIO_BITRATES -> "Audio-Bitrate $audioBitrateKbps kbit/s wird nicht angeboten"
            audioSampleRate != null && audioSampleRate !in AUDIO_SAMPLE_RATES -> "Abtastrate $audioSampleRate Hz wird nicht angeboten"
            videoBitrateKbps != null && videoBitrateKbps !in MIN_VIDEO_KBPS..MAX_VIDEO_KBPS -> "Videobitrate muss zwischen ${MIN_VIDEO_KBPS / 1000.0} und ${MAX_VIDEO_KBPS / 1000} Mbit/s liegen"
            aspect !in ASPECTS && resolution != ExportResolution.CUSTOM -> "Seitenverhältnis ${aspect.label} wird nicht angeboten"
            s.width < MIN_SIDE || s.height < MIN_SIDE -> "Die Auflösung muss mindestens $MIN_SIDE × $MIN_SIDE Pixel haben"
            s.width > MAX_SIDE || s.height > MAX_SIDE -> "Die Auflösung darf höchstens $MAX_SIDE Pixel je Seite haben"
            else -> null
        }
    }

    /** Geschätzte Dateigröße in Byte (Video + Audio + ~1 % Container). */
    fun estimatedBytes(durationUs: Long): Long =
        ((videoBitrate.toLong() + audioBitrate) * durationUs / 8_000_000.0 * 1.01).roundToLong()

    val summary: String
        get() = "${size.width} × ${size.height} · ${frameRate.label} · ${codec.label} · AAC ${audioBitrateKbps} kbit/s"

    /** Tatsächliche Abtastrate und Kanäle des exportierten Tons (Einstellung oder Projekt). */
    fun audioSampleRateFor(project: AudioSettings): Int = audioSampleRate ?: project.sampleRate.takeIf { it in AUDIO_SAMPLE_RATES } ?: 48_000

    fun audioChannelsFor(project: AudioSettings): AudioChannels = audioChannels ?: project.channels

    companion object {
        const val MIN_SIDE = 128
        const val MAX_SIDE = 4096
        /**
         * Angebotene Bildraten. 23,976 und 29,97 fps fehlen bewusst: Auf dem Testgerät lagen die
         * Bildzeitstempel der Datei dabei um ~3 µs je Bild neben dem Soll (siehe PROJECT_STATUS.md) –
         * die Originalquelle wählt dann 24 bzw. 30 fps und zeigt das an.
         */
        val FRAME_RATES = listOf(FrameRate.FPS_24, FrameRate.FPS_25, FrameRate.FPS_30, FrameRate.FPS_50, FrameRate.FPS_60)
        val AUDIO_BITRATES = listOf(96, 128, 160, 192, 256, 320)
        val AUDIO_SAMPLE_RATES = listOf(44_100, 48_000)
        const val MIN_VIDEO_KBPS = 500
        const val MAX_VIDEO_KBPS = 200_000
        val ASPECTS = listOf(AspectRatioPreset.LANDSCAPE_16_9, AspectRatioPreset.PORTRAIT_9_16, AspectRatioPreset.SQUARE_1_1)

        private fun even(value: Double): Int = even(value.roundToInt())
        private fun even(value: Int): Int = if (value % 2 == 0) value else value + 1

        /** Vorgabe aus dem Projekt: gleiches Seitenverhältnis und gleiche Bildrate (falls angeboten). */
        fun defaultsFor(project: Project): ExportSettings {
            val res = project.settings.resolution
            val aspect = AspectRatioPreset.matching(res)?.takeIf { it in ASPECTS }
            val fps = project.settings.frameRate.takeIf { it in FRAME_RATES } ?: FrameRate.FPS_30
            val base = ExportSettings(frameRate = fps)
            return when {
                aspect == null -> base.copy(resolution = ExportResolution.CUSTOM, customWidth = res.width, customHeight = res.height)
                res.shortSide >= 2160 -> base.copy(resolution = ExportResolution.UHD, aspect = aspect)
                else -> base.copy(aspect = aspect)
            }
        }
    }
}

/** Bildfolge des Exports: Anzahl und Zeitpunkte der Bilder (exakt als Bruch gerechnet). */
object ExportPlan {
    /** Bilder für [durationUs] (das letzte angefangene Bild zählt mit). */
    fun frameCount(durationUs: Long, frameRate: FrameRate): Long {
        if (durationUs <= 0) return 0
        return ceil(durationUs * frameRate.numerator / (1_000_000.0 * frameRate.denominator) - 1e-9).toLong().coerceAtLeast(1)
    }

    /**
     * Zeitpunkt (Timeline und Zeitstempel im Video) von Bild [index] – derselbe Bildanfang, auf
     * den der Abspielkopf der Vorschau einrastet ([Timecode.frameStartUs]).
     */
    fun frameTimeUs(index: Long, frameRate: FrameRate): Long = Timecode.frameStartUs(index, frameRate)

    /** Audio-Frames (Samples je Kanal) für [durationUs] bei [sampleRate]. */
    fun audioFrames(durationUs: Long, sampleRate: Int): Long = (durationUs * sampleRate + 999_999) / 1_000_000

    /** Restzeit aus bisheriger Dauer und Fortschritt (null, solange zu wenig bekannt ist). */
    fun remainingMs(elapsedMs: Long, fraction: Double): Long? {
        if (fraction < 0.02 || elapsedMs < 500) return null
        return ((elapsedMs / fraction) * (1 - fraction)).roundToLong().coerceAtLeast(0)
    }

    /** Dateiname: erlaubte Zeichen, ohne Endung. */
    fun safeFileName(name: String): String {
        val cleaned = name.map { c -> if (c.isLetterOrDigit() || c == ' ' || c == '-' || c == '_' || c == '.') c else '_' }.joinToString("").trim().trim('.')
        return cleaned.ifEmpty { "Export" }.take(80)
    }
}
