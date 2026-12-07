package com.tingeltangel.videoeditor.feature.editor

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tingeltangel.videoeditor.core.data.ProjectRepository
import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.Timeline
import com.tingeltangel.videoeditor.core.model.TimelineOps
import com.tingeltangel.videoeditor.core.model.Track
import com.tingeltangel.videoeditor.core.model.TrackType
import com.tingeltangel.videoeditor.engine.api.EditorEngine
import com.tingeltangel.videoeditor.engine.api.ExportRequest
import com.tingeltangel.videoeditor.engine.api.ExportResult
import com.tingeltangel.videoeditor.engine.api.Filmstrip
import com.tingeltangel.videoeditor.engine.api.MediaServices
import com.tingeltangel.videoeditor.engine.api.Waveform
import com.tingeltangel.videoeditor.engine.api.PlaybackState
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

data class EditorUiState(
    val isLoading: Boolean = true,
    val project: Project? = null,
    val selectedClipId: String? = null,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val activeCategory: ToolCategory = ToolCategory.EDIT,
    val showSafeAreas: Boolean = false,
    val engineName: String = "",
) {
    val notFound: Boolean get() = !isLoading && project == null
}

sealed interface EditorEvent {
    data class Message(val text: String) : EditorEvent
}

/**
 * Zustand der Schnittoberfläche. Hält den aktuellen Projektstand, die Undo-Historie und
 * reicht Änderungen an Engine und Repository weiter. Jede Bearbeitung wird sofort gespeichert.
 */
class EditorViewModel(
    private val projectId: String,
    private val repository: ProjectRepository,
    private val engine: EditorEngine,
    private val media: MediaServices,
) : ViewModel() {

    private val _uiState = MutableStateFlow(EditorUiState(engineName = engine.capabilities.name))
    val uiState: StateFlow<EditorUiState> = _uiState.asStateFlow()

    val playback: StateFlow<PlaybackState> = engine.playback.state

    private val _events = Channel<EditorEvent>(Channel.BUFFERED)
    val events: Flow<EditorEvent> = _events.receiveAsFlow()

    private val undoStack = ArrayDeque<Timeline>()
    private val redoStack = ArrayDeque<Timeline>()

    init {
        viewModelScope.launch {
            repository.observeProject(projectId).collect { stored ->
                val current = _uiState.value.project
                when {
                    stored == null && current == null -> _uiState.update { it.copy(isLoading = false) }
                    stored == null -> Unit
                    current == null -> {
                        _uiState.update { it.copy(isLoading = false, project = stored) }
                        syncEngine(stored)
                    }

                    // Eigene Speicherungen kommen mit gleicher oder älterer Revision zurück und werden
                    // ignoriert. Neuere Revisionen stammen aus anderen Bildschirmen (Medienpool,
                    // Einstellungen) und werden übernommen – Timeline-Änderungen bleiben rückgängig machbar.
                    stored.revision > current.revision -> {
                        if (stored.timeline != current.timeline) pushHistory(current.timeline)
                        _uiState.update { state ->
                            state.copy(
                                project = stored,
                                canUndo = undoStack.isNotEmpty(),
                                canRedo = redoStack.isNotEmpty(),
                                selectedClipId = state.selectedClipId?.takeIf { stored.timeline.findClip(it) != null },
                            )
                        }
                        syncEngine(stored)
                    }

                    else -> Unit
                }
            }
        }
    }

    // region Transport

    fun togglePlayback() = engine.playback.togglePlayback()

    fun pause() = engine.playback.pause()

    fun seekTo(positionUs: Long) = engine.playback.seekTo(positionUs)

    fun stepFrame(direction: Int) = engine.playback.stepFrames(direction)

    fun jumpToStart() = seekTo(0L)

    fun jumpToEnd() = seekTo(playback.value.durationUs)

    // endregion

    // region Ansicht

    fun selectClip(clipId: String?) = _uiState.update { it.copy(selectedClipId = clipId) }

    fun selectCategory(category: ToolCategory) = _uiState.update { it.copy(activeCategory = category) }

    fun toggleSafeAreas() = _uiState.update { it.copy(showSafeAreas = !it.showSafeAreas) }

    // endregion

    // region Bearbeitung

    fun onToolSelected(tool: EditorTool) {
        when (tool) {
            EditorTool.SPLIT -> splitAtPlayhead()
            EditorTool.DELETE -> deleteSelection()
            EditorTool.MEDIA -> Unit // Navigation zum Medienpool übernimmt die UI.
            else -> message("„${tool.label}“ folgt in einer späteren Version")
        }
    }

    fun splitAtPlayhead() {
        val project = _uiState.value.project ?: return
        val position = playback.value.positionUs
        val targets = _uiState.value.selectedClipId?.let { TimelineOps.linkedClipIds(project.timeline, it) }
        val result = TimelineOps.splitAt(project.timeline, position, targets, ::newId)
        if (result === project.timeline) {
            message(if (targets == null) "Kein Clip an der Abspielposition" else "Abspielposition liegt nicht im ausgewählten Clip")
            return
        }
        applyTimeline(result)
    }

    fun deleteSelection() {
        val project = _uiState.value.project ?: return
        val selected = _uiState.value.selectedClipId
        if (selected == null) {
            message("Tippe zuerst auf einen Clip, um ihn auszuwählen")
            return
        }
        val result = TimelineOps.removeClips(project.timeline, TimelineOps.linkedClipIds(project.timeline, selected))
        if (result === project.timeline) {
            message("Clip liegt auf einer gesperrten Spur")
            return
        }
        applyTimeline(result)
    }

    fun toggleTrackMuted(trackId: String) = updateTrack(trackId) { it.copy(isMuted = !it.isMuted) }

    fun toggleTrackLocked(trackId: String) = updateTrack(trackId) { it.copy(isLocked = !it.isLocked) }

    fun toggleTrackVisible(trackId: String) = updateTrack(trackId) { it.copy(isVisible = !it.isVisible) }

    fun toggleTrackSolo(trackId: String) = updateTrack(trackId) { it.copy(isSolo = !it.isSolo) }

    fun setTrackVolume(trackId: String, volume: Float) = updateTrack(trackId) { it.copy(volume = volume.coerceIn(0f, 1f)) }

    fun addTrack(type: TrackType) {
        val project = _uiState.value.project ?: return
        val result = TimelineOps.addTrack(project.timeline, type)
        applyTimeline(result)
        val added = result.tracks.first { track -> project.timeline.track(track.id) == null }
        message("Spur ${added.name} hinzugefügt")
    }

    fun removeTrack(trackId: String) {
        val project = _uiState.value.project ?: return
        if (!TimelineOps.canRemoveTrack(project.timeline, trackId)) {
            message("Die letzte Spur eines Typs und gesperrte Spuren können nicht gelöscht werden")
            return
        }
        applyTimeline(TimelineOps.removeTrack(project.timeline, trackId))
    }

    /** Verschiebt einen Clip (Zeit und Spur); ungültige Ziele werden abgelehnt. */
    fun moveClip(clipId: String, targetTrackId: String, newStartUs: Long): Boolean {
        val project = _uiState.value.project ?: return false
        val result = TimelineOps.moveClip(project.timeline, clipId, targetTrackId, newStartUs) ?: run {
            message("Dort ist kein Platz – Clips auf derselben Spur dürfen sich nicht überlappen")
            return false
        }
        applyTimeline(result)
        _uiState.update { it.copy(selectedClipId = clipId) }
        return true
    }

    suspend fun filmstrip(asset: MediaAsset, frames: Int, heightPx: Int): Filmstrip? =
        media.thumbnails.filmstrip(asset, frames, heightPx)

    suspend fun waveform(asset: MediaAsset): Waveform? = media.waveforms.waveform(asset)

    fun undo() {
        val project = _uiState.value.project ?: return
        val previous = undoStack.removeLastOrNull() ?: return
        redoStack.addLast(project.timeline)
        commit(project.copy(timeline = previous))
    }

    fun redo() {
        val project = _uiState.value.project ?: return
        val next = redoStack.removeLastOrNull() ?: return
        undoStack.addLast(project.timeline)
        commit(project.copy(timeline = next))
    }

    fun export() {
        val project = _uiState.value.project ?: return
        viewModelScope.launch {
            val result = engine.exporter.export(project, ExportRequest.defaultsFor(project, outputUri = ""))
            message(
                when (result) {
                    is ExportResult.Success -> "Export abgeschlossen"
                    is ExportResult.Failure -> "Export fehlgeschlagen: ${result.reason}"
                    ExportResult.NotAvailable -> "Export folgt mit der Render-Engine"
                },
            )
        }
    }

    // endregion

    private fun updateTrack(trackId: String, transform: (Track) -> Track) {
        val project = _uiState.value.project ?: return
        applyTimeline(TimelineOps.updateTrack(project.timeline, trackId, transform))
    }

    private fun applyTimeline(timeline: Timeline) {
        val project = _uiState.value.project ?: return
        if (timeline == project.timeline) return
        pushHistory(project.timeline)
        commit(project.copy(timeline = timeline))
    }

    private fun pushHistory(timeline: Timeline) {
        undoStack.addLast(timeline)
        while (undoStack.size > MAX_HISTORY) undoStack.removeFirst()
        redoStack.clear()
    }

    private fun commit(project: Project) {
        val updated = project.revised()
        _uiState.update { state ->
            state.copy(
                project = updated,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty(),
                selectedClipId = state.selectedClipId?.takeIf { updated.timeline.findClip(it) != null },
            )
        }
        syncEngine(updated)
        viewModelScope.launch { repository.saveProject(updated) }
    }

    private fun syncEngine(project: Project) {
        engine.playback.load(project)
        engine.audio.load(project)
    }

    private fun message(text: String) {
        _events.trySend(EditorEvent.Message(text))
    }

    private fun newId(): String = UUID.randomUUID().toString()

    override fun onCleared() {
        engine.release()
    }

    companion object {
        private const val MAX_HISTORY = 100
    }
}
