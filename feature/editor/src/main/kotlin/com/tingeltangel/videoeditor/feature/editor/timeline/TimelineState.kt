package com.tingeltangel.videoeditor.feature.editor.timeline

import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.DecayAnimationSpec
import androidx.compose.animation.core.animateDecay
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.semantics.SemanticsPropertyKey
import com.tingeltangel.videoeditor.core.model.Timeline
import com.tingeltangel.videoeditor.core.model.Track
import com.tingeltangel.videoeditor.core.model.TrimEdge
import com.tingeltangel.videoeditor.core.model.TrackType
import com.tingeltangel.videoeditor.engine.api.Waveform
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.max

/**
 * Semantik-Eigenschaft der Spurfläche: aktuelle Abbildung Zeit → x (Bildlauf in px, Pixel pro
 * Sekunde). Wird von Bedienungshilfen ignoriert und dient Gerätetests für exakte Touch-Positionen.
 */
val TimelineMappingKey = SemanticsPropertyKey<Pair<Float, Float>>("TimelineMapping")

/** Asynchron geladene Medien für die Timeline-Darstellung (Filmstreifen, Wellenformen). */
@Stable
class TimelineMedia {
    val filmstrips = mutableStateMapOf<String, FilmstripImage>()
    val waveforms = mutableStateMapOf<String, Waveform>()
}

class FilmstripImage(
    val image: ImageBitmap,
    val frameCount: Int,
    val frameWidth: Int,
    val frameHeight: Int,
) {
    fun frameIndexAt(sourceTimeUs: Long, sourceDurationUs: Long): Int {
        if (frameCount <= 1 || sourceDurationUs <= 0) return 0
        return (sourceTimeUs.toDouble() / sourceDurationUs * frameCount).toInt().coerceIn(0, frameCount - 1)
    }
}

/**
 * Sichtbarer Ausschnitt der Timeline: horizontaler/vertikaler Bildlauf und Zoom (Pixel pro Sekunde).
 * Alle Werte sind Compose-State; Änderungen zeichnen nur die betroffenen Canvas neu.
 */
@Stable
class TimelineViewport(
    initialPxPerSecond: Float,
    private val minPxPerSecond: Float,
    private val maxPxPerSecond: Float,
    private val startInsetPx: Float,
) {
    var scrollX by mutableFloatStateOf(-startInsetPx)
        private set
    var scrollY by mutableFloatStateOf(0f)
        private set
    var pxPerSecond by mutableFloatStateOf(initialPxPerSecond)
        private set

    /** true, solange der Nutzer die Timeline berührt (Playhead-Nachführung pausiert). */
    var isInteracting by mutableStateOf(false)

    var viewportWidth = 0f
    var viewportHeight = 0f
    var contentDurationUs = 0L
    var contentHeight = 0f

    private var flingJob: Job? = null

    val zoomPercent: Int get() = (pxPerSecond / initialPxPerSecondRef * 100).toInt()
    private val initialPxPerSecondRef = initialPxPerSecond

    private val minScrollX: Float get() = -startInsetPx
    private val maxScrollX: Float
        get() = max(minScrollX, contentDurationUs / 1_000_000f * pxPerSecond + viewportWidth * 0.4f - viewportWidth)
    private val maxScrollY: Float get() = max(0f, contentHeight - viewportHeight)

    fun xOf(timeUs: Long): Float = timeUs / 1_000_000f * pxPerSecond - scrollX

    fun timeAt(x: Float): Long = ((scrollX + x) / pxPerSecond * 1_000_000f).toLong()

    /** @return true, wenn sich etwas bewegt hat (für Fling-Abbruch am Rand). */
    fun scrollBy(dx: Float, dy: Float): Boolean {
        val newX = (scrollX + dx).coerceIn(minScrollX, maxScrollX)
        val newY = (scrollY + dy).coerceIn(0f, maxScrollY)
        val moved = newX != scrollX || newY != scrollY
        scrollX = newX
        scrollY = newY
        return moved
    }

    /** Zoomt horizontal um [factor]; die Zeit unter [anchorX] bleibt an Ort und Stelle. */
    fun zoomBy(factor: Float, anchorX: Float) {
        val anchorTime = (scrollX + anchorX) / pxPerSecond
        pxPerSecond = (pxPerSecond * factor).coerceIn(minPxPerSecond, maxPxPerSecond)
        scrollX = (anchorTime * pxPerSecond - anchorX).coerceIn(minScrollX, maxScrollX)
    }

    /** Setzt die Zoomstufe (Pixel pro Sekunde); die Zeit unter [anchorX] bleibt stehen. */
    fun zoomTo(targetPxPerSecond: Float, anchorX: Float = viewportWidth / 2f) {
        if (pxPerSecond > 0f) zoomBy(targetPxPerSecond / pxPerSecond, anchorX)
    }

    /** Scrollt so, dass [timeUs] in der Mitte steht. */
    fun centerOn(timeUs: Long) {
        if (viewportWidth <= 0f) return
        scrollX = (timeUs / 1_000_000f * pxPerSecond - viewportWidth / 2f).coerceIn(minScrollX, maxScrollX)
    }

    /** Sichtbarer Zeitbereich (Anfang, Ende) in Mikrosekunden. */
    val visibleStartUs: Long get() = timeAt(0f).coerceAtLeast(0L)
    val visibleEndUs: Long get() = timeAt(viewportWidth).coerceAtLeast(0L)

    /** Für die Einzelspur-Ansicht: einmalig beim ersten Öffnen eingerichtet. */
    var initialized = false

    /** Ganze Timeline in den sichtbaren Bereich einpassen. */
    fun fitToContent() {
        if (viewportWidth <= 0f) return
        val seconds = max(contentDurationUs / 1_000_000f, 1f)
        pxPerSecond = ((viewportWidth - startInsetPx * 2) / seconds).coerceIn(minPxPerSecond, maxPxPerSecond)
        scrollX = minScrollX
    }

    /** Hält den Playhead sichtbar (folgt während der Wiedergabe und bei Sprüngen). */
    fun follow(timeUs: Long) {
        if (viewportWidth <= 0f) return
        val x = xOf(timeUs)
        if (x < 0f || x > viewportWidth * 0.85f) {
            scrollX = (timeUs / 1_000_000f * pxPerSecond - viewportWidth * 0.15f).coerceIn(minScrollX, maxScrollX)
        }
    }

    fun clamp() {
        scrollX = scrollX.coerceIn(minScrollX, maxScrollX)
        scrollY = scrollY.coerceIn(0f, maxScrollY)
    }

    fun stopFling() {
        flingJob?.cancel()
        flingJob = null
    }

    /** Ausrollen nach dem Loslassen (Spline-Decay wie bei Android-Listen). */
    fun fling(scope: CoroutineScope, velocityX: Float, velocityY: Float, decay: DecayAnimationSpec<Float>) {
        stopFling()
        flingJob = scope.launch {
            coroutineScope {
                launch { decayAxis(velocityX, decay) { scrollBy(it, 0f) } }
                launch { decayAxis(velocityY, decay) { scrollBy(0f, it) } }
            }
        }
    }

    private suspend fun decayAxis(velocity: Float, decay: DecayAnimationSpec<Float>, apply: (Float) -> Boolean) {
        if (kotlin.math.abs(velocity) < 50f) return
        var last = 0f
        AnimationState(initialValue = 0f, initialVelocity = velocity).animateDecay(decay) {
            val delta = value - last
            last = value
            if (!apply(delta)) cancelAnimation()
        }
    }
}

/** Vertikale Anordnung der Spuren in Pixeln. */
class TrackLayout(val tracks: List<Track>, videoHeightPx: Float, audioHeightPx: Float, footerPx: Float) {
    val tops = FloatArray(tracks.size)
    val heights = FloatArray(tracks.size)
    val contentHeight: Float
    val firstAudioIndex: Int = tracks.indexOfFirst { it.type == TrackType.AUDIO }

    init {
        var y = 0f
        tracks.forEachIndexed { index, track ->
            tops[index] = y
            heights[index] = if (track.type == TrackType.VIDEO) videoHeightPx else audioHeightPx
            y += heights[index]
        }
        contentHeight = y + footerPx
    }

    /** Spurindex an einer Inhalts-Y-Koordinate (inkl. Bildlauf) oder -1. */
    fun indexAt(contentY: Float): Int {
        for (i in tops.indices) if (contentY >= tops[i] && contentY < tops[i] + heights[i]) return i
        return -1
    }
}

/**
 * Laufender Zug einer Clipgruppe (langes Drücken + Ziehen). [preview] ist die Timeline nach dem
 * Verschieben oder null, wenn die Zielposition ungültig ist (Überlappung, gesperrte Spur …).
 */
data class ClipDrag(
    val anchorId: String,
    val movingIds: Set<String>,
    val anchorTrackId: String,
    val anchorType: TrackType,
    val originalStartUs: Long,
    val durationUs: Long,
    val grabOffsetUs: Long,
    val deltaUs: Long,
    val trackShift: Int,
    val targetTrackId: String,
    val preview: Timeline?,
    val snapUs: Long?,
) {
    val valid: Boolean get() = preview != null
    val changed: Boolean get() = deltaUs != 0L || trackShift != 0
}

/** Laufender Trim an einer Clipkante. [preview] ist die getrimmte Timeline (null = unverändert). */
data class ClipTrim(
    val anchorId: String,
    val clipIds: Set<String>,
    val edge: TrimEdge,
    val originalEdgeUs: Long,
    val grabOffsetUs: Long,
    val appliedDeltaUs: Long,
    val preview: Timeline?,
    val snapUs: Long?,
)
