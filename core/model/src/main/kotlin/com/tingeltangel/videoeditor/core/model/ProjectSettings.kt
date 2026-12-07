package com.tingeltangel.videoeditor.core.model

import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.round
import kotlin.math.roundToLong

@Serializable
data class ProjectSettings(
    val resolution: Resolution = Resolution(1920, 1080),
    val frameRate: FrameRate = FrameRate.FPS_30,
    val audio: AudioSettings = AudioSettings(),
    val proxyEditing: Boolean = false,
) {
    /** Kurzbeschreibung, z. B. „16:9 · 1920 × 1080 · 30 fps“. */
    val summary: String
        get() {
            val aspect = AspectRatioPreset.matching(resolution)?.label
            return listOfNotNull(aspect, resolution.label, frameRate.label).joinToString(" · ")
        }
}

@Serializable
data class Resolution(val width: Int, val height: Int) {
    val aspectRatio: Float get() = width.toFloat() / height.toFloat()
    val shortSide: Int get() = minOf(width, height)
    val label: String get() = "$width × $height"
}

/** Bildrate als Bruch, damit 23,976 / 29,97 fps exakt darstellbar sind. */
@Serializable
data class FrameRate(val numerator: Int, val denominator: Int = 1) {
    val fps: Double get() = numerator.toDouble() / denominator
    val nominalFps: Int get() = round(fps).toInt().coerceAtLeast(1)
    val frameDurationUs: Long get() = 1_000_000L * denominator / numerator

    val label: String
        get() = if (denominator == 1) {
            "$numerator fps"
        } else {
            "${(fps * 1000).roundToLong() / 1000.0} fps"
        }

    companion object {
        val FPS_23_976 = FrameRate(24_000, 1_001)
        val FPS_24 = FrameRate(24)
        val FPS_25 = FrameRate(25)
        val FPS_29_97 = FrameRate(30_000, 1_001)
        val FPS_30 = FrameRate(30)
        val FPS_50 = FrameRate(50)
        val FPS_60 = FrameRate(60)

        val presets: List<FrameRate> = listOf(FPS_23_976, FPS_24, FPS_25, FPS_29_97, FPS_30, FPS_50, FPS_60)
    }
}

@Serializable
data class AudioSettings(
    val sampleRate: Int = 48_000,
    val channels: AudioChannels = AudioChannels.STEREO,
) {
    companion object {
        val sampleRates: List<Int> = listOf(44_100, 48_000)
    }
}

@Serializable
enum class AudioChannels(val count: Int, val label: String) {
    MONO(1, "Mono"),
    STEREO(2, "Stereo"),
}

enum class AspectRatioPreset(
    val widthRatio: Int,
    val heightRatio: Int,
    val label: String,
    val description: String,
) {
    LANDSCAPE_16_9(16, 9, "16:9", "Querformat"),
    PORTRAIT_9_16(9, 16, "9:16", "Hochformat"),
    SQUARE_1_1(1, 1, "1:1", "Quadrat"),
    PORTRAIT_4_5(4, 5, "4:5", "Feed"),
    CINEMA_21_9(21, 9, "21:9", "Kino"),
    ;

    val ratio: Float get() = widthRatio.toFloat() / heightRatio.toFloat()

    companion object {
        fun matching(resolution: Resolution): AspectRatioPreset? =
            entries.firstOrNull { abs(it.ratio - resolution.aspectRatio) < 0.01f }
    }
}

enum class QualityPreset(val shortSide: Int, val label: String) {
    HD(720, "720p"),
    FULL_HD(1080, "1080p"),
    QHD(1440, "1440p"),
    UHD(2160, "4K"),
    ;

    companion object {
        fun matching(resolution: Resolution): QualityPreset? =
            entries.firstOrNull { it.shortSide == resolution.shortSide }
    }
}

object VideoFormats {
    /** Berechnet eine Auflösung mit geraden Kantenlängen (Voraussetzung vieler Encoder). */
    fun resolution(aspect: AspectRatioPreset, quality: QualityPreset): Resolution {
        val short = quality.shortSide
        return if (aspect.widthRatio >= aspect.heightRatio) {
            Resolution(width = even(short * aspect.widthRatio / aspect.heightRatio.toDouble()), height = short)
        } else {
            Resolution(width = short, height = even(short * aspect.heightRatio / aspect.widthRatio.toDouble()))
        }
    }

    private fun even(value: Double): Int {
        val rounded = round(value).toInt()
        return if (rounded % 2 == 0) rounded else rounded + 1
    }
}
