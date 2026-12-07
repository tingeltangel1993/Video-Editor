package com.tingeltangel.videoeditor.feature.media

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tingeltangel.videoeditor.core.data.ProjectRepository
import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.core.model.MediaFileFormat
import com.tingeltangel.videoeditor.core.model.MediaType
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.TimelineOps
import com.tingeltangel.videoeditor.engine.api.MediaServices
import com.tingeltangel.videoeditor.engine.api.ProbeResult
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

enum class MediaFilter(val label: String, val type: MediaType?) {
    ALL("Alle", null),
    VIDEO("Video", MediaType.VIDEO),
    AUDIO("Audio", MediaType.AUDIO),
    IMAGE("Bilder", MediaType.IMAGE),
}

data class ImportProgress(val done: Int, val total: Int)

data class MediaPoolUiState(
    val isLoading: Boolean = true,
    val project: Project? = null,
    val filter: MediaFilter = MediaFilter.ALL,
    val selection: Set<String> = emptySet(),
    val importProgress: ImportProgress? = null,
    val offline: Set<String> = emptySet(),
) {
    val pool: List<MediaAsset> get() = project?.mediaPool.orEmpty()

    /** Gefiltert, neueste zuerst. */
    val visibleAssets: List<MediaAsset>
        get() = pool.filter { filter.type == null || it.type == filter.type }.asReversed()

    val isSelecting: Boolean get() = selection.isNotEmpty()

    fun count(filter: MediaFilter): Int = pool.count { filter.type == null || it.type == filter.type }

    fun usage(assetId: String): Int = project?.let { TimelineOps.usageCount(it.timeline, assetId) } ?: 0
}

sealed interface MediaPoolEvent {
    data class Message(val text: String) : MediaPoolEvent
}

/**
 * Medienpool eines Projekts: Import über den Dateimanager, Übersicht, Hinzufügen zur Timeline.
 * Dateien werden nicht kopiert; gespeichert wird ein dauerhafter Lesezugriff auf den URI.
 */
class MediaPoolViewModel(
    private val projectId: String,
    private val repository: ProjectRepository,
    private val media: MediaServices,
) : ViewModel() {

    private val _uiState = MutableStateFlow(MediaPoolUiState())
    val uiState: StateFlow<MediaPoolUiState> = _uiState.asStateFlow()

    private val _events = Channel<MediaPoolEvent>(Channel.BUFFERED)
    val events: Flow<MediaPoolEvent> = _events.receiveAsFlow()

    init {
        viewModelScope.launch {
            repository.observeProject(projectId).collect { project ->
                val firstLoad = _uiState.value.isLoading
                _uiState.update { state ->
                    state.copy(
                        isLoading = false,
                        project = project,
                        selection = state.selection.filterTo(mutableSetOf()) { id -> project?.asset(id) != null },
                    )
                }
                if (firstLoad && project != null) checkAvailability(project.mediaPool)
            }
        }
    }

    fun setFilter(filter: MediaFilter) = _uiState.update { it.copy(filter = filter) }

    fun toggleSelection(assetId: String) = _uiState.update {
        it.copy(selection = if (assetId in it.selection) it.selection - assetId else it.selection + assetId)
    }

    fun clearSelection() = _uiState.update { it.copy(selection = emptySet()) }

    suspend fun thumbnailPath(asset: MediaAsset): String? = media.thumbnails.thumbnail(asset, THUMBNAIL_PX)

    fun import(uris: List<String>) {
        if (uris.isEmpty() || _uiState.value.importProgress != null) return
        viewModelScope.launch {
            val known = repository.getProject(projectId)?.mediaPool?.mapTo(HashSet()) { it.uri } ?: return@launch
            val imported = mutableListOf<MediaAsset>()
            val unsupported = mutableListOf<String>()
            val unreadable = mutableListOf<String>()
            var duplicates = 0

            uris.forEachIndexed { index, uri ->
                _uiState.update { it.copy(importProgress = ImportProgress(index, uris.size)) }
                if (uri in known) {
                    duplicates++
                    return@forEachIndexed
                }
                media.probe.retainAccess(uri)
                when (val result = media.probe.probe(uri)) {
                    is ProbeResult.Success -> {
                        imported += result.asset
                        known += uri
                    }
                    is ProbeResult.Unsupported -> unsupported += result.fileName
                    is ProbeResult.Unreadable -> unreadable += result.fileName
                }
            }
            _uiState.update { it.copy(importProgress = null) }

            if (imported.isNotEmpty()) {
                val latest = repository.getProject(projectId) ?: return@launch
                repository.saveProject(latest.copy(mediaPool = latest.mediaPool + imported).revised())
            }
            message(importSummary(imported.size, duplicates, unsupported, unreadable))
        }
    }

    fun addToTimeline(assetIds: List<String>) {
        if (assetIds.isEmpty()) return
        viewModelScope.launch {
            val project = repository.getProject(projectId) ?: return@launch
            val assets = assetIds.mapNotNull(project::asset)
            var timeline = project.timeline
            assets.forEach { timeline = TimelineOps.appendAsset(timeline, it, ::newId) }
            repository.saveProject(project.copy(timeline = timeline).revised())
            clearSelection()
            message(if (assets.size == 1) "„${assets.first().name}“ zur Timeline hinzugefügt" else "${assets.size} Medien zur Timeline hinzugefügt")
        }
    }

    fun remove(assetIds: List<String>) {
        if (assetIds.isEmpty()) return
        viewModelScope.launch {
            val project = repository.getProject(projectId) ?: return@launch
            val ids = assetIds.toSet()
            var timeline = project.timeline
            ids.forEach { timeline = TimelineOps.removeAsset(timeline, it) }
            val removed = project.mediaPool.filter { it.id in ids }
            repository.saveProject(
                project.copy(timeline = timeline, mediaPool = project.mediaPool.filterNot { it.id in ids }).revised(),
            )
            removed.forEach { media.thumbnails.evict(it) }
            clearSelection()
            message(if (removed.size == 1) "„${removed.first().name}“ entfernt" else "${removed.size} Medien entfernt")
        }
    }

    private fun checkAvailability(assets: List<MediaAsset>) {
        if (assets.isEmpty()) return
        viewModelScope.launch {
            val offline = assets.filterNot { media.probe.isAvailable(it.uri) }.mapTo(mutableSetOf()) { it.id }
            _uiState.update { it.copy(offline = offline) }
        }
    }

    private fun importSummary(imported: Int, duplicates: Int, unsupported: List<String>, unreadable: List<String>): String {
        if (imported == 0 && duplicates == 0 && unreadable.isEmpty() && unsupported.size == 1) {
            return "„${unsupported.first()}“ wird nicht unterstützt. Erlaubt: ${MediaFileFormat.supportedLabel}"
        }
        val parts = mutableListOf<String>()
        if (imported > 0) parts += if (imported == 1) "1 Medium importiert" else "$imported Medien importiert"
        if (duplicates > 0) parts += "$duplicates bereits vorhanden"
        if (unsupported.isNotEmpty()) parts += "${unsupported.size} nicht unterstützt (${unsupported.first()})"
        if (unreadable.isNotEmpty()) parts += "${unreadable.size} nicht lesbar (${unreadable.first()})"
        return parts.joinToString(" · ").ifEmpty { "Nichts importiert" }
    }

    private fun message(text: String) {
        _events.trySend(MediaPoolEvent.Message(text))
    }

    private fun newId(): String = UUID.randomUUID().toString()

    companion object {
        const val THUMBNAIL_PX = 384
    }
}
