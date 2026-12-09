package com.tingeltangel.videoeditor.core.model

import java.util.Locale
import kotlin.math.abs
import kotlin.math.round

/** Deutschsprachige Beschreibungen von Medieneigenschaften für die Oberfläche. */
object MediaInfo {

    /** Einzeilige Zusammenfassung, z. B. „MP4 · 1920 × 1080 · 25 fps“ oder „MP3 · 44,1 kHz · Stereo“. */
    fun summary(asset: MediaAsset): String {
        val parts = mutableListOf<String>()
        parts += asset.format?.label ?: asset.mimeType?.substringAfter('/')?.uppercase() ?: asset.type.label
        when (asset.type) {
            MediaType.VIDEO -> {
                resolution(asset)?.let(parts::add)
                asset.frameRate?.let { parts += frameRate(it) }
            }
            MediaType.AUDIO -> {
                asset.sampleRate?.let { parts += sampleRate(it) }
                asset.channelCount?.let { parts += channels(it) }
            }
            MediaType.IMAGE -> resolution(asset)?.let(parts::add)
            MediaType.TEXT -> Unit
        }
        return parts.joinToString(" · ")
    }

    fun resolution(asset: MediaAsset): String? {
        val w = asset.width ?: return null
        val h = asset.height ?: return null
        return if (w > 0 && h > 0) "$w × $h" else null
    }

    fun fileSize(bytes: Long): String = when {
        bytes < 1_000 -> "$bytes B"
        bytes < 1_000_000 -> "${decimal(bytes / 1_000.0, if (bytes < 10_000) 1 else 0)} KB"
        bytes < 1_000_000_000 -> "${decimal(bytes / 1_000_000.0, 1)} MB"
        else -> "${decimal(bytes / 1_000_000_000.0, 2)} GB"
    }

    fun sampleRate(hz: Int): String = "${decimal(hz / 1000.0, 1)} kHz"

    fun frameRate(fps: Float): String = "${decimal(fps.toDouble(), 2)} fps"

    fun channels(count: Int): String = when (count) {
        1 -> "Mono"
        2 -> "Stereo"
        6 -> "5.1"
        else -> "$count Kanäle"
    }

    fun bitrate(bitsPerSecond: Int): String = when {
        bitsPerSecond >= 1_000_000 -> "${decimal(bitsPerSecond / 1_000_000.0, 1)} Mbit/s"
        else -> "${(bitsPerSecond / 1000.0).toInt()} kbit/s"
    }

    /** Lesbarer Codec-Name zu einem Android/Media3-MIME-Typ. */
    fun codecLabel(mimeType: String?): String? = when (mimeType?.lowercase()) {
        null, "" -> null
        "video/avc" -> "H.264"
        "video/hevc" -> "H.265 (HEVC)"
        "video/av01" -> "AV1"
        "video/x-vnd.on2.vp8" -> "VP8"
        "video/x-vnd.on2.vp9" -> "VP9"
        "video/mp4v-es" -> "MPEG-4"
        "video/3gpp" -> "H.263"
        "video/mjpeg", "video/x-motion-jpeg" -> "Motion JPEG"
        "video/apv" -> "APV"
        "audio/mp4a-latm" -> "AAC"
        "audio/mpeg" -> "MP3"
        "audio/raw" -> "PCM"
        "audio/opus" -> "Opus"
        "audio/vorbis" -> "Vorbis"
        "audio/flac" -> "FLAC"
        "audio/ac3" -> "AC-3"
        "audio/eac3" -> "E-AC-3"
        "audio/3gpp" -> "AMR-NB"
        "audio/amr-wb" -> "AMR-WB"
        else -> mimeType.substringAfter('/').uppercase()
    }

    private val MediaType.label: String
        get() = when (this) {
            MediaType.VIDEO -> "Video"
            MediaType.AUDIO -> "Audio"
            MediaType.IMAGE -> "Bild"
            MediaType.TEXT -> "Text"
        }

    /** Dezimalzahl mit deutschem Komma, ohne überflüssige Nachkommanullen. */
    private fun decimal(value: Double, maxDigits: Int): String {
        if (maxDigits == 0 || abs(value - round(value)) < 0.005) return round(value).toLong().toString()
        val text = String.format(Locale.GERMANY, "%.${maxDigits}f", value)
        return text.trimEnd('0').trimEnd(',')
    }
}
