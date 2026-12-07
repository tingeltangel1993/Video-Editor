package com.tingeltangel.videoeditor.engine.android

import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.Timecode
import com.tingeltangel.videoeditor.engine.api.PlaybackEngine
import com.tingeltangel.videoeditor.engine.api.PlaybackState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Taktgeber ohne Dekodierung: bewegt die Abspielposition in Echtzeit über die Timeline.
 * Damit lassen sich Transport, Playhead und Timeline-Scrolling vollständig nutzen,
 * bevor die echte Video-Engine existiert. Wird später durch eine Media3-basierte
 * Implementierung mit derselben Schnittstelle ersetzt.
 */
class SimulatedPlaybackEngine : PlaybackEngine {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow(PlaybackState())
    override val state: StateFlow<PlaybackState> = _state.asStateFlow()
    private var ticker: Job? = null

    override fun load(project: Project) {
        val duration = project.timeline.durationUs
        _state.update {
            it.copy(
                durationUs = duration,
                frameRate = project.settings.frameRate,
                positionUs = it.positionUs.coerceIn(0L, duration),
            )
        }
        if (duration == 0L) pause()
    }

    override fun play() {
        val current = _state.value
        if (current.durationUs <= 0L || current.isPlaying) return
        if (current.positionUs >= current.durationUs) _state.update { it.copy(positionUs = 0L) }
        _state.update { it.copy(isPlaying = true) }

        ticker?.cancel()
        ticker = scope.launch {
            var last = System.nanoTime()
            while (isActive) {
                delay(FRAME_INTERVAL_MS)
                val now = System.nanoTime()
                val elapsedUs = (now - last) / 1_000
                last = now
                val reachedEnd = _state.value.let { it.positionUs + elapsedUs >= it.durationUs }
                _state.update {
                    if (reachedEnd) {
                        it.copy(positionUs = it.durationUs, isPlaying = false)
                    } else {
                        it.copy(positionUs = it.positionUs + elapsedUs)
                    }
                }
                if (reachedEnd) break
            }
        }
    }

    override fun pause() {
        ticker?.cancel()
        ticker = null
        _state.update { it.copy(isPlaying = false) }
    }

    override fun togglePlayback() {
        if (_state.value.isPlaying) pause() else play()
    }

    override fun seekTo(positionUs: Long) {
        _state.update { it.copy(positionUs = positionUs.coerceIn(0L, it.durationUs)) }
    }

    override fun stepFrames(frames: Int) {
        pause()
        val current = _state.value
        val frame = Timecode.frameIndex(current.positionUs, current.frameRate) + frames
        seekTo(Timecode.frameStartUs(frame.coerceAtLeast(0), current.frameRate))
    }

    override fun release() {
        ticker?.cancel()
        scope.cancel()
    }

    private companion object {
        const val FRAME_INTERVAL_MS = 16L
    }
}
