package com.tingeltangel.videoeditor.feature.projects

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tingeltangel.videoeditor.core.data.IncomingMedia
import com.tingeltangel.videoeditor.core.data.DuplicateResult
import com.tingeltangel.videoeditor.core.data.EditorSessions
import com.tingeltangel.videoeditor.core.data.NoProjectThumbnails
import com.tingeltangel.videoeditor.core.data.ProjectDuplicator
import com.tingeltangel.videoeditor.core.data.ProjectMediaImporter
import com.tingeltangel.videoeditor.core.data.ProjectRepository
import com.tingeltangel.videoeditor.core.data.ProjectThumbnails
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.ProjectNames
import com.tingeltangel.videoeditor.core.model.ProjectSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Bestätigung nach dem Duplizieren, mit Hinweis auf schon im Original fehlende Medien. */
internal fun duplicateMessage(result: DuplicateResult.Success): String {
    val hints = listOfNotNull(
        result.missingMedia.size.takeIf { it > 0 }?.let { if (it == 1) "1 Mediendatei fehlt (wie im Original)" else "$it Mediendateien fehlen (wie im Original)" },
        result.danglingClips.takeIf { it > 0 }?.let { "$it Clips ohne Medium übernommen" },
    )
    return "Projekt erfolgreich dupliziert" + if (hints.isEmpty()) "" else " · " + hints.joinToString(" · ")
}

/** Gespeichertes Vorschaubild eines Projekts; [version] ändert sich bei jedem neuen Bild. */
data class ProjectPosterRef(val path: String, val version: Long)

data class ImportProgress(val done: Int, val total: Int)

/** Wohin die gewählten bzw. geteilten Medien sollen. */
sealed interface ImportTarget {
    data class NewProject(val name: String) : ImportTarget
    data class Existing(val projectId: String) : ImportTarget
}

data class HomeUiState(
    val isLoading: Boolean = true,
    val projects: List<Project> = emptyList(),
    val posters: Map<String, ProjectPosterRef> = emptyMap(),
    /** Projekte mit im Editor gewähltem Vorschaubild. */
    val customPosters: Set<String> = emptySet(),
    /** Gewählte oder aus der Galerie geteilte Medien, die noch einem Projekt zugeordnet werden. */
    val pendingMedia: List<String> = emptyList(),
    val importProgress: ImportProgress? = null,
    /** Beim Teilen im Editor offenes Projekt (im Zielfenster vorgewählt). */
    val preferredTarget: String? = null,
    /** Die App wurde mitten in der Bearbeitung beendet: „Weiter bearbeiten“ anbieten. */
    val resume: ResumeInfo? = null,
)

/** Unterbrochene Bearbeitung (Absturz oder Neustart) mit dem zuletzt gespeicherten Stand. */
data class ResumeInfo(val projectId: String, val name: String, val savedAt: Long, val fromBackup: Boolean = false)

/**
 * Hält die Vorschaubilder einer Projektliste aktuell: erzeugt fehlende bzw. veraltete im Hintergrund
 * (nacheinander, damit nicht viele Dekoder gleichzeitig laufen) und entfernt die gelöschter Projekte.
 */
internal class PosterTracker(private val thumbnails: ProjectThumbnails, private val scope: CoroutineScope) {
    val posters = MutableStateFlow<Map<String, ProjectPosterRef>>(emptyMap())
    val custom = MutableStateFlow<Set<String>>(emptySet())
    private var job: Job? = null

    fun refresh(projects: List<Project>, limit: Int = Int.MAX_VALUE, prune: Boolean = true) {
        job?.cancel()
        job = scope.launch {
            if (prune) thumbnails.retainOnly(projects.mapTo(HashSet()) { it.id })
            for (project in projects.take(limit)) {
                val path = runCatching { thumbnails.ensure(project) }.getOrNull()
                val version = thumbnails.versions.value[project.id] ?: 0L
                posters.update { if (path == null) it - project.id else it + (project.id to ProjectPosterRef(path, version)) }
                custom.update { if (thumbnails.isCustom(project.id)) it + project.id else it - project.id }
            }
        }
    }
}

sealed interface HomeEvent {
    data class Message(val text: String) : HomeEvent

    /** Projekt dupliziert: kurze Bestätigung, „Öffnen“ öffnet die Kopie. */
    data class Duplicated(val projectId: String, val text: String) : HomeEvent
    data class OpenProject(val projectId: String) : HomeEvent
}

class HomeViewModel(
    private val repository: ProjectRepository,
    private val thumbnails: ProjectThumbnails = NoProjectThumbnails,
    private val importer: ProjectMediaImporter? = null,
    private val incoming: IncomingMedia? = null,
    private val sessions: EditorSessions? = null,
    private val duplicator: ProjectDuplicator? = null,
) : ViewModel() {

    private val tracker = PosterTracker(thumbnails, viewModelScope)
    private val local = MutableStateFlow(HomeUiState())
    private val _events = Channel<HomeEvent>(Channel.BUFFERED)
    val events: Flow<HomeEvent> = _events.receiveAsFlow()

    val uiState: StateFlow<HomeUiState> = combine(
        // Auch bei neuen Vorschaubildern ohne Projektänderung (im Editor gewählt) neu abgleichen
        combine(repository.observeProjects(), thumbnails.versions) { projects, _ -> projects }
            .onEach { tracker.refresh(it, limit = MAX_POSTERS) },
        tracker.posters,
        tracker.custom,
        local,
    ) { projects, posters, custom, state ->
        state.copy(isLoading = false, projects = projects, posters = posters, customPosters = custom)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    init {
        incoming?.let { inbox ->
            viewModelScope.launch {
                inbox.pending.collect { uris ->
                    if (uris.isNotEmpty()) local.update { it.copy(pendingMedia = (it.pendingMedia + uris).distinct(), preferredTarget = inbox.preferredProjectId ?: sessions?.current() ?: it.preferredTarget) }
                }
            }
        }
        viewModelScope.launch {
            val recovered = runCatching { repository.recoveredFromBackup() }.getOrDefault(emptySet())
            val interrupted = sessions?.takeInterrupted()
            val project = interrupted?.let { repository.getProject(it) }
            if (project != null) {
                local.update { it.copy(resume = ResumeInfo(project.id, project.name, project.modifiedAt, project.id in recovered)) }
            }
            val others = recovered - setOfNotNull(project?.id)
            if (others.isNotEmpty()) {
                val names = others.mapNotNull { repository.getProject(it)?.name }
                message("Beschädigte Projektdatei – aus der Sicherung wiederhergestellt: ${names.joinToString()}")
            }
        }
    }

    fun dismissResume() = local.update { it.copy(resume = null) }

    fun resumeProject() {
        val id = local.value.resume?.projectId ?: return
        local.update { it.copy(resume = null) }
        viewModelScope.launch { _events.send(HomeEvent.OpenProject(id)) }
    }

    /** Neues, leeres Projekt mit Namen (leere Namen werden abgelehnt). */
    fun createProject(rawName: String) {
        val name = ProjectNames.clean(rawName) ?: return message("Bitte einen Projektnamen eingeben")
        viewModelScope.launch {
            val project = repository.createProject(name, ProjectSettings())
            _events.send(HomeEvent.OpenProject(project.id))
        }
    }

    fun renameProject(id: String, rawName: String) {
        val name = ProjectNames.clean(rawName) ?: return message("Bitte einen Projektnamen eingeben")
        viewModelScope.launch {
            val project = repository.getProject(id) ?: return@launch
            if (project.name != name) repository.saveProject(project.copy(name = name).revised())
        }
    }

    fun deleteProject(id: String) {
        viewModelScope.launch { repository.deleteProject(id) }
    }

    private var duplicating = false

    /** Kopie anlegen; sie erscheint sofort oben in der Liste (zuletzt geändert). */
    fun duplicateProject(id: String) {
        val service = duplicator ?: return
        if (duplicating) return
        duplicating = true
        viewModelScope.launch {
            try {
                when (val result = service.duplicate(id)) {
                    is DuplicateResult.Success -> _events.send(HomeEvent.Duplicated(result.project.id, duplicateMessage(result)))
                    is DuplicateResult.Failure -> message("Duplizieren fehlgeschlagen: ${result.reason}")
                }
            } finally {
                duplicating = false
            }
        }
    }

    fun resetPoster(id: String) {
        viewModelScope.launch {
            thumbnails.resetToAutomatic(id)
            repository.getProject(id)?.let { tracker.refresh(listOf(it), prune = false) }
        }
    }

    /** Im Dateimanager gewählte Medien: als Nächstes fragt die Startseite nach dem Zielprojekt. */
    fun offerMedia(uris: List<String>) {
        if (uris.isNotEmpty()) local.update { it.copy(pendingMedia = (it.pendingMedia + uris).distinct()) }
    }

    fun dismissMedia() {
        incoming?.clear()
        local.update { it.copy(pendingMedia = emptyList(), preferredTarget = null) }
    }

    /** Medien übernehmen und das Zielprojekt öffnen. */
    fun importPending(target: ImportTarget) {
        val uris = local.value.pendingMedia
        val importer = importer ?: return
        if (uris.isEmpty() || local.value.importProgress != null) return
        viewModelScope.launch {
            local.update { it.copy(importProgress = ImportProgress(0, uris.size)) }
            val projectId = when (target) {
                is ImportTarget.Existing -> target.projectId
                is ImportTarget.NewProject -> {
                    val name = ProjectNames.clean(target.name)
                    if (name == null) {
                        local.update { it.copy(importProgress = null) }
                        return@launch message("Bitte einen Projektnamen eingeben")
                    }
                    repository.createProject(name, importer.settingsFor(uris)).id
                }
            }
            val report = importer.importInto(projectId, uris) { done, total ->
                local.update { it.copy(importProgress = ImportProgress(done.coerceAtMost(total - 1), total)) }
            }
            incoming?.clear()
            local.update { it.copy(pendingMedia = emptyList(), importProgress = null, preferredTarget = null) }
            message(report.summary)
            if (report.imported.isNotEmpty() || target is ImportTarget.NewProject) _events.send(HomeEvent.OpenProject(projectId))
        }
    }

    private fun message(text: String) {
        _events.trySend(HomeEvent.Message(text))
    }

    private companion object {
        const val MAX_POSTERS = 12
    }
}

enum class ProjectSort(val label: String) {
    MODIFIED("Zuletzt geändert"),
    NAME("Name"),
    CREATED("Erstellt"),
    DURATION("Dauer"),
}

data class ProjectBrowserUiState(
    val isLoading: Boolean = true,
    val sort: ProjectSort = ProjectSort.MODIFIED,
    val projects: List<Project> = emptyList(),
    val totalCount: Int = 0,
)

class ProjectBrowserViewModel(
    private val repository: ProjectRepository,
    private val thumbnails: ProjectThumbnails = NoProjectThumbnails,
    private val duplicator: ProjectDuplicator? = null,
) : ViewModel() {
    private val _messages = Channel<String>(Channel.BUFFERED)
    /** Kurze Rückmeldungen (Duplizieren). */
    val messages: Flow<String> = _messages.receiveAsFlow()
    private var duplicating = false

    fun duplicateProject(id: String) {
        val service = duplicator ?: return
        if (duplicating) return
        duplicating = true
        viewModelScope.launch {
            try {
                _messages.send(
                    when (val result = service.duplicate(id)) {
                        is DuplicateResult.Success -> duplicateMessage(result)
                        is DuplicateResult.Failure -> "Duplizieren fehlgeschlagen: ${result.reason}"
                    },
                )
            } finally {
                duplicating = false
            }
        }
    }

    private val tracker = PosterTracker(thumbnails, viewModelScope)
    val posters: StateFlow<Map<String, ProjectPosterRef>> = tracker.posters.asStateFlow()

    private val _created = Channel<String>(Channel.BUFFERED)
    /** ID eines eben angelegten Projekts (zum Öffnen). */
    val created: Flow<String> = _created.receiveAsFlow()

    fun createProject(rawName: String) {
        val name = ProjectNames.clean(rawName) ?: return
        viewModelScope.launch { _created.send(repository.createProject(name, ProjectSettings()).id) }
    }

    fun renameProject(id: String, rawName: String) {
        val name = ProjectNames.clean(rawName) ?: return
        viewModelScope.launch {
            val project = repository.getProject(id) ?: return@launch
            if (project.name != name) repository.saveProject(project.copy(name = name).revised())
        }
    }

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()
    private val sort = MutableStateFlow(ProjectSort.MODIFIED)

    val uiState: StateFlow<ProjectBrowserUiState> =
        combine(repository.observeProjects().onEach { tracker.refresh(it) }, _query, sort) { projects, query, sort ->
            val needle = query.trim()
            val filtered = if (needle.isEmpty()) projects else projects.filter { it.name.contains(needle, ignoreCase = true) }
            val sorted = when (sort) {
                ProjectSort.MODIFIED -> filtered.sortedByDescending { it.modifiedAt }
                ProjectSort.NAME -> filtered.sortedBy { it.name.lowercase() }
                ProjectSort.CREATED -> filtered.sortedByDescending { it.createdAt }
                ProjectSort.DURATION -> filtered.sortedByDescending { it.durationUs }
            }
            ProjectBrowserUiState(isLoading = false, sort = sort, projects = sorted, totalCount = projects.size)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ProjectBrowserUiState())

    fun onQueryChange(value: String) {
        _query.value = value
    }

    fun onSortChange(value: ProjectSort) {
        sort.value = value
    }

    fun deleteProject(id: String) {
        viewModelScope.launch { repository.deleteProject(id) }
    }
}
