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
 * Timeline-Uhr: bewegt die Abspielposition in Echtzeit und steuert die Mehrspur-Audioausgabe
 * ([MultiTrackAudioEngine]) – Start, Stopp, Sprünge und regelmäßige Synchronisation.
 * Videobilder liefert noch keine Dekodierung (Viewer zeigt Filmstreifen-Einzelbilder).
 * Alle Aufrufe auf dem Main-Thread.
 */
class TimelinePlaybackEngine(private val audio: MultiTrackAudioEngine? = null) : PlaybackEngine {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(PlaybackState())
    override val state: StateFlow<PlaybackState> = _state.asStateFlow()
    private var ticker: Job? = null

    init {
        audio?.clock = { _state.value.positionUs }
    }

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
        audio?.start(_state.value.positionUs)

        ticker?.cancel()
        ticker = scope.launch {
            var last = System.nanoTime()
            var lastSync = last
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
                if (reachedEnd) {
                    audio?.stop()
                    break
                }
                if (now - lastSync >= SYNC_INTERVAL_NS) {
                    audio?.sync(_state.value.positionUs)
                    lastSync = now
                }
            }
        }
    }

    override fun pause() {
        ticker?.cancel()
        ticker = null
        val wasPlaying = _state.value.isPlaying
        _state.update { it.copy(isPlaying = false) }
        if (wasPlaying) audio?.stop()
    }

    override fun togglePlayback() {
        if (_state.value.isPlaying) pause() else play()
    }

    override fun seekTo(positionUs: Long) {
        _state.update { it.copy(positionUs = positionUs.coerceIn(0L, it.durationUs)) }
        audio?.seek(_state.value.positionUs)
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
        const val SYNC_INTERVAL_NS = 250_000_000L
    }
}
