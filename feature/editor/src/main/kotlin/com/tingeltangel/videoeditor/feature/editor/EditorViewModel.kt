package com.tingeltangel.videoeditor.feature.editor

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tingeltangel.videoeditor.core.data.ProjectRepository
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.Timeline
import com.tingeltangel.videoeditor.core.model.TimelineOps
import com.tingeltangel.videoeditor.core.model.Track
import com.tingeltangel.videoeditor.engine.api.EditorEngine
import com.tingeltangel.videoeditor.engine.api.ExportRequest
import com.tingeltangel.videoeditor.engine.api.ExportResult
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
    val zoomDpPerSecond: Float = EditorViewModel.DEFAULT_ZOOM,
    val showSafeAreas: Boolean = false,
    val isImporting: Boolean = false,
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

                    else -> {
                        // Die Timeline ist lokal maßgeblich; von außen (Projekteinstellungen)
                        // kommen nur Name und Einstellungen.
                        val merged = current.copy(name = stored.name, settings = stored.settings)
                        if (merged != current) {
                            _uiState.update { it.copy(project = merged) }
                            syncEngine(merged)
                        }
                    }
                }
            }
        }
    }

    // region Transport

    fun togglePlayback() = engine.playback.togglePlayback()

    fun pause() = engine.playback.pause()

    fun seekTo(positionUs: Long) = engine.playback.seekTo(positionUs)

    fun scrubBy(deltaUs: Long) {
        val playbackEngine = engine.playback
        if (playbackEngine.state.value.isPlaying) playbackEngine.pause()
        playbackEngine.seekTo(playbackEngine.state.value.positionUs + deltaUs)
    }

    fun stepFrame(direction: Int) = engine.playback.stepFrames(direction)

    fun jumpToStart() = seekTo(0L)

    fun jumpToEnd() = seekTo(playback.value.durationUs)

    // endregion

    // region Ansicht

    fun zoomBy(factor: Float) = _uiState.update {
        it.copy(zoomDpPerSecond = (it.zoomDpPerSecond * factor).coerceIn(MIN_ZOOM, MAX_ZOOM))
    }

    fun selectClip(clipId: String?) = _uiState.update { it.copy(selectedClipId = clipId) }

    fun selectCategory(category: ToolCategory) = _uiState.update { it.copy(activeCategory = category) }

    fun toggleSafeAreas() = _uiState.update { it.copy(showSafeAreas = !it.showSafeAreas) }

    // endregion

    // region Bearbeitung

    fun onToolSelected(tool: EditorTool) {
        when (tool) {
            EditorTool.SPLIT -> splitAtPlayhead()
            EditorTool.DELETE -> deleteSelection()
            EditorTool.IMPORT -> Unit // Wird von der UI über den Dateiauswahldialog gestartet.
            else -> message("„${tool.label}“ folgt in einer späteren Version")
        }
    }

    fun importMedia(uris: List<String>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isImporting = true) }
            val assets = uris.mapNotNull { engine.mediaProbe.probe(it) }
            _uiState.update { it.copy(isImporting = false) }

            val project = _uiState.value.project ?: return@launch
            if (assets.isEmpty()) {
                message("Die ausgewählten Dateien konnten nicht gelesen werden")
                return@launch
            }
            var timeline = project.timeline
            assets.forEach { timeline = TimelineOps.appendAsset(timeline, it, ::newId) }
            pushHistory(project.timeline)
            commit(project.copy(timeline = timeline, mediaPool = project.mediaPool + assets))

            val skipped = uris.size - assets.size
            message(
                when {
                    skipped > 0 -> "${assets.size} importiert, $skipped übersprungen"
                    assets.size == 1 -> "1 Medium importiert"
                    else -> "${assets.size} Medien importiert"
                },
            )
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
        val updated = project.copy(modifiedAt = System.currentTimeMillis())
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
        const val DEFAULT_ZOOM = 60f
        const val MIN_ZOOM = 2f
        const val MAX_ZOOM = 1_200f
        private const val MAX_HISTORY = 100
    }
}
