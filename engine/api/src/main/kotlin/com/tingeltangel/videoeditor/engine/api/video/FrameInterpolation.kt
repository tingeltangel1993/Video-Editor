package com.tingeltangel.videoeditor.engine.api.video

import com.tingeltangel.videoeditor.core.model.Clip
import com.tingeltangel.videoeditor.core.model.FrameRate
import com.tingeltangel.videoeditor.core.model.MediaType
import com.tingeltangel.videoeditor.core.model.Project
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.max
import kotlin.math.roundToLong

/**
 * KI-Zwischenbilder für Zeitlupe. Das Tempo legt fest, welche Quellzeit zu einem Ausgabebild
 * gehört ([Clip.sourceOffset]); die Interpolation füllt nur die Bilder, die zwischen zwei
 * Quellbildern liegen. Quellbilder selbst werden nie verändert.
 */
object InterpolationTiming {
    /** Näher als dieser Anteil am Quellbild: das Quellbild selbst zeigen (kein Zwischenbild nötig). */
    const val SNAP = 0.02

    /**
     * Szenenwechsel zwischen zwei Quellbildern (Helligkeits-Histogramm und mittlere Differenz,
     * beide Werte von [FrameDifference]): dort gibt es keine Bewegung zum Interpolieren – statt eines
     * fehlerhaften Mischbilds wird das zeitlich nächste Quellbild gezeigt. Gemessene Werte
     * (Histogramm / Differenz): Schnitt zwischen zwei Motiven 1,07 / 50 und 0,55 / 36 (Testvideo);
     * schnelle Bewegung mit Kameraschwenk 0,02 / 24; Helligkeitsblende 0,97 / 28 (bleibt
     * interpoliert). Bewegung ändert das Histogramm kaum, ein Schnitt deutlich – daher beide Werte.
     */
    fun isSceneCut(difference: FrameDifference): Boolean = difference.histogram > 0.3f && difference.mad > 30f

    /** Ist für diesen Clip die Interpolation wirksam? Nur Video, nur Zeitlupe (unter 100 %). */
    fun isActive(clip: Clip): Boolean = clip.type == MediaType.VIDEO && clip.interpolateFrames && clip.speed < 0.999f

    /**
     * Welche Quellbilder gehören zur Quellzeit [sourceUs]? [pts] = aufsteigende Zeitstempel aller
     * Quellbilder. Liegt die Zeit auf (oder sehr nah an) einem Quellbild, ist es dieses; sonst die
     * beiden umgebenden mit dem Anteil t (0 < t < 1) – genau dort entsteht ein Zwischenbild.
     */
    fun choose(pts: LongArray, sourceUs: Long): FrameChoice {
        require(pts.isNotEmpty())
        if (sourceUs <= pts.first()) return FrameChoice.Original(0)
        if (sourceUs >= pts.last()) return FrameChoice.Original(pts.size - 1)
        var lo = 0
        var hi = pts.size - 1
        while (hi - lo > 1) {
            val mid = (lo + hi) ushr 1
            if (pts[mid] <= sourceUs) lo = mid else hi = mid
        }
        val span = (pts[hi] - pts[lo]).toDouble()
        val t = if (span <= 0) 0.0 else (sourceUs - pts[lo]) / span
        return when {
            t <= SNAP -> FrameChoice.Original(lo)
            t >= 1 - SNAP -> FrameChoice.Original(hi)
            else -> FrameChoice.Between(lo, hi, t.toFloat())
        }
    }

    /**
     * Raster der Vorschau: Quellabstand zweier Ausgabebilder (Tempo × Bilddauer). Zwischenbilder der
     * Vorschau liegen auf ganzzahligen Vielfachen davon und lassen sich so zwischenspeichern.
     */
    fun gridStepUs(speed: Float, frameRate: FrameRate): Long =
        max(1L, (speed.toDouble() * frameRate.frameDurationUs).roundToLong())

    /** Nächster Rasterpunkt einer Quellzeit (höchstens ein halbes Ausgabebild daneben). */
    fun gridIndex(sourceUs: Long, stepUs: Long): Long = Math.floorDiv(sourceUs + stepUs / 2, stepUs)

    /** Anteil der Ausgabebilder eines Clips, die Zwischenbilder sind (Rest: Quellbilder). */
    fun interpolatedShare(pts: LongArray, fromUs: Long, toUs: Long, stepUs: Long): Float {
        if (pts.size < 2 || toUs <= fromUs) return 0f
        var total = 0
        var between = 0
        var n = gridIndex(fromUs, stepUs)
        while (n * stepUs < toUs && total < 100_000) {
            if (choose(pts, n * stepUs) is FrameChoice.Between) between++
            total++
            n++
        }
        return if (total == 0) 0f else between / total.toFloat()
    }

    /** Durchschnittlicher Abstand der Quellbilder (für Anzeige: Quell-Bildrate). */
    fun sourceFrameDurationUs(pts: LongArray): Long =
        if (pts.size < 2) 33_333 else max(1L, (pts.last() - pts.first()) / (pts.size - 1))
}

sealed interface FrameChoice {
    /** Ein Quellbild unverändert. */
    data class Original(val index: Int) : FrameChoice

    /** Zwischenbild zwischen [first] und [second] beim Anteil [t]. */
    data class Between(val first: Int, val second: Int, val t: Float) : FrameChoice
}

/** Vergleich zweier Quellbilder: L1-Abstand der Helligkeitshistogramme (0–2) und mittlere Differenz (0–255). */
data class FrameDifference(val histogram: Float, val mad: Float)

/** Zustand der Bildinterpolation (Anzeige im Tempo-Bedienfeld, Tests). */
data class InterpolationStatus(
    /** Modell geladen und lauffähig. */
    val available: Boolean = false,
    /** Rechenwerk, z. B. „GPU (Vulkan): Adreno (TM) 740“ oder „CPU · 8 Threads“. */
    val backend: String = "",
    /** Grund, falls nicht verfügbar. */
    val problem: String? = null,
    /** Fortschritt der Vorschau-Zwischenbilder je Clip (0–1). */
    val previewProgress: Map<String, Float> = emptyMap(),
    /** Bisher berechnete Zwischenbilder (Vorschau und Export) und mittlere Zeit je Bild. */
    val framesComputed: Long = 0,
    val averageMs: Float = 0f,
    /** Davon wegen Szenenwechsel durch das nächste Quellbild ersetzt. */
    val sceneCutFallbacks: Long = 0,
    /** Bilder, für die die Quelle nicht gelesen werden konnte (dann herkömmliches Quellbild). */
    val sourceFallbacks: Long = 0,
)

/** Berechnet die Vorschau-Zwischenbilder im Hintergrund, sobald ein Clip sie braucht. */
interface FrameInterpolationEngine {
    val status: StateFlow<InterpolationStatus>
    fun load(project: Project)
}

object NoFrameInterpolation : FrameInterpolationEngine {
    override val status: StateFlow<InterpolationStatus> = MutableStateFlow(InterpolationStatus(problem = "Keine Bildinterpolation in dieser Umgebung"))
    override fun load(project: Project) = Unit
}
