package com.tingeltangel.videoeditor.engine.android

import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.FrameStep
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
 * Timeline-Uhr. Während der Wiedergabe ist die Audio-Engine die Master-Uhr: Die Abspielposition
 * (und damit das angezeigte Bild) folgt der tatsächlich hörbaren Audioposition ([AudioTransport.clockUs]).
 * Nur ohne Audioausgabe läuft die Position nach der Systemzeit. Alle Aufrufe auf dem Main-Thread.
 */
class TimelinePlaybackEngine(private val audio: AudioTransport? = null) : PlaybackEngine {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(PlaybackState())
    override val state: StateFlow<PlaybackState> = _state.asStateFlow()
    private var ticker: Job? = null
    /** Zählt Start/Stopp der Wiedergabe; ein Uhr-Durchlauf schreibt nur in „seiner“ Wiedergabe. */
    @Volatile private var generation = 0L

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
        val run = ++generation
        ticker = scope.launch {
            var last = System.nanoTime()
            while (isActive) {
                delay(FRAME_INTERVAL_MS)
                val now = System.nanoTime()
                val elapsedUs = (now - last) / 1_000
                last = now
                // Master-Uhr: hörbare Audioposition; ohne Audio die Systemzeit
                val next = audio?.clockUs() ?: (_state.value.positionUs + elapsedUs)
                val reachedEnd = next >= _state.value.durationUs
                // Nur schreiben, solange diese Wiedergabe läuft: ein Durchlauf, der beim Anhalten schon
                // gerechnet hatte, darf die Position nach Pause bzw. Sprung nicht mehr verschieben
                _state.update {
                    when {
                        run != generation || !it.isPlaying -> it
                        reachedEnd -> it.copy(positionUs = it.durationUs, isPlaying = false)
                        else -> it.copy(positionUs = next)
                    }
                }
                if (reachedEnd) {
                    audio?.stop()
                    break
                }
            }
        }
    }

    override fun pause() {
        generation++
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

    /** Genau [frames] Bilder der Projekt-Bildrate (ganzzahlig), nie vor Bild 0 oder hinter das letzte Bild. */
    override fun stepFrames(frames: Int) {
        pause()
        val current = _state.value
        seekTo(FrameStep.target(current.positionUs, current.durationUs, current.frameRate, frames))
    }

    override fun release() {
        ticker?.cancel()
        scope.cancel()
    }

    private companion object {
        const val FRAME_INTERVAL_MS = 16L
    }
}
