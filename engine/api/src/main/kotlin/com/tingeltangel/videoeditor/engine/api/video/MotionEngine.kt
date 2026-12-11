package com.tingeltangel.videoeditor.engine.api.video

import com.tingeltangel.videoeditor.core.model.MotionAnalysis
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.TrackingMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Laufende bzw. letzte Bewegungsanalyse (Stabilisierung oder Tracking). */
sealed interface MotionTask {
    val clipId: String

    data class Stabilize(override val clipId: String) : MotionTask
    data class Track(override val clipId: String, val trackId: String, val forward: Boolean) : MotionTask
}

enum class MotionOutcome { DONE, STOPPED, LOST, FAILED }

sealed interface MotionState {
    data object Idle : MotionState

    data class Running(
        val task: MotionTask,
        val framesDone: Int,
        val framesTotal: Int,
        /** Gemessene Zeit je Bild (Dekodieren + Analyse). */
        val msPerFrame: Float,
        /** Zuletzt bearbeitete Quellzeit. */
        val positionUs: Long,
    ) : MotionState {
        val fraction: Float get() = if (framesTotal <= 0) 0f else (framesDone / framesTotal.toFloat()).coerceIn(0f, 1f)
    }

    data class Finished(
        val task: MotionTask,
        val outcome: MotionOutcome,
        val message: String,
        val framesDone: Int,
        val msPerFrame: Float,
        val positionUs: Long,
    ) : MotionState
}

/**
 * Tracking eines Bereichs ab [startUs] mit dem Viereck [startQuad] (normierte Quellkoordinaten),
 * vorwärts oder rückwärts bis höchstens [limitUs]. [templateUs]/[templateQuad] = Referenzansicht
 * der Fläche (Planar: gegen Drift).
 */
data class TrackRequest(
    val project: Project,
    val clipId: String,
    val trackId: String,
    val mode: TrackingMode,
    val forward: Boolean,
    val startUs: Long,
    val startQuad: FloatArray,
    val templateUs: Long,
    val templateQuad: FloatArray,
    val limitUs: Long,
)

/**
 * Bewegungsanalyse im Hintergrund: eigener Thread mit eigenem GL-Kontext und Dekoder, unabhängig
 * von der Wiedergabe – die Oberfläche bleibt bedienbar. Ergebnisse kommen auf dem Main-Thread.
 */
interface MotionEngine {
    val state: StateFlow<MotionState>

    /** Kamerabewegung des Quellabschnitts von Clip [clipId] messen (für die Stabilisierung). */
    fun stabilize(project: Project, clipId: String, onResult: (MotionAnalysis) -> Unit)

    /** Bereich verfolgen; [onFrames] erhält laufend Ergebnisse (Quellzeit → Viereck und Status). */
    fun track(request: TrackRequest, onFrames: (Map<Long, Pair<FloatArray, Int>>) -> Unit)

    /** Laufende Analyse anhalten (Ergebnisse bis hierhin bleiben). */
    fun stop()

    fun release()
}

object NoMotionEngine : MotionEngine {
    override val state: StateFlow<MotionState> = MutableStateFlow(MotionState.Idle)
    override fun stabilize(project: Project, clipId: String, onResult: (MotionAnalysis) -> Unit) = Unit
    override fun track(request: TrackRequest, onFrames: (Map<Long, Pair<FloatArray, Int>>) -> Unit) = Unit
    override fun stop() = Unit
    override fun release() = Unit
}
