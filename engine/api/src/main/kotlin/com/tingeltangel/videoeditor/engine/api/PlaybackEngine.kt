package com.tingeltangel.videoeditor.engine.api

import com.tingeltangel.videoeditor.core.model.FrameRate
import com.tingeltangel.videoeditor.core.model.Project
import kotlinx.coroutines.flow.StateFlow

/**
 * Wiedergabe-Steuerung und Taktgeber der Timeline. Die Position ist die einzige
 * Wahrheit für Vorschaufenster, Timeline-Playhead und Audio.
 */
interface PlaybackEngine {
    val state: StateFlow<PlaybackState>

    /** Übernimmt einen neuen Projektstand (nach jeder Bearbeitung). */
    fun load(project: Project)

    fun play()
    fun pause()
    fun togglePlayback()
    fun seekTo(positionUs: Long)
    fun stepFrames(frames: Int)

    /** Spätere Engines binden hier ihre Ausgabefläche an (z. B. android.view.Surface). */
    fun attachRenderTarget(target: RenderTarget?) {}

    fun release()
}

data class PlaybackState(
    val isPlaying: Boolean = false,
    val positionUs: Long = 0L,
    val durationUs: Long = 0L,
    val frameRate: FrameRate = FrameRate.FPS_30,
)

/**
 * Plattformneutrale Bildausgabe. [handle] ist auf Android eine `android.view.Surface`;
 * die Engine-Implementierung kennt den konkreten Typ, die Schnittstelle bleibt frei von Android.
 */
interface RenderTarget {
    val handle: Any
}
