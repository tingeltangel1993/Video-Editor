package com.tingeltangel.videoeditor.feature.sfx

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tingeltangel.videoeditor.core.data.ProjectRepository
import com.tingeltangel.videoeditor.core.data.SfxImportOutcome
import com.tingeltangel.videoeditor.core.data.SfxImporter
import com.tingeltangel.videoeditor.core.data.SfxRepository
import com.tingeltangel.videoeditor.core.model.SfxLibrary
import com.tingeltangel.videoeditor.core.model.SfxLibraryOps
import com.tingeltangel.videoeditor.core.model.SfxPlacement
import com.tingeltangel.videoeditor.core.model.SfxUsage
import com.tingeltangel.videoeditor.core.model.SoundEffect
import com.tingeltangel.videoeditor.engine.api.MediaServices
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SfxImportProgress(val done: Int, val total: Int)

data class SfxLibraryUiState(
    val library: SfxLibrary = SfxLibrary(),
    val query: String = "",
    /** Kategorie-Filter; null = alle, [SfxLibraryOps.UNCATEGORIZED] = ohne Kategorie. */
    val category: String? = null,
    val importProgress: SfxImportProgress? = null,
    val preview: SfxPreviewState = SfxPreviewState(),
    /** Löschen angefragt: Soundeffekt und Projekte, die ihn verwenden (null = wird geprüft). */
    val deleteTarget: SoundEffect? = null,
    val deleteUsage: List<String>? = null,
) {
    val visible: List<SoundEffect> get() = SfxLibraryOps.search(library, query, category)
}

/**
 * SFX-Bibliothek: Import (mehrere Dateien), Umbenennen, Kategorien, Suche, Anhören, Löschen.
 * Die Bibliothek ist projektübergreifend; Projekte erhalten beim Einfügen eine Referenz auf die
 * Kopie im SFX-Ordner.
 */
class SfxLibraryViewModel(
    private val repository: SfxRepository,
    private val importer: SfxImporter,
    private val projects: ProjectRepository,
    private val media: MediaServices,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SfxLibraryUiState(library = repository.library.value))
    val uiState: StateFlow<SfxLibraryUiState> = _uiState.asStateFlow()

    private val _events = Channel<String>(Channel.BUFFERED)
    val messages: Flow<String> = _events.receiveAsFlow()

    val waveforms = SfxWaveforms { effect -> media.waveforms.waveform(SfxPlacement.assetFor(effect, repository.uriOf(effect))) }

    private val preview = SfxPreview(media.createPlayer(), repository::uriOf, viewModelScope)

    init {
        viewModelScope.launch { repository.library.collect { library -> _uiState.update { it.copy(library = library) } } }
        viewModelScope.launch { preview.state.collect { p -> _uiState.update { it.copy(preview = p) } } }
    }

    fun import(uris: List<String>) {
        if (uris.isEmpty() || _uiState.value.importProgress != null) return
        viewModelScope.launch {
            _uiState.update { it.copy(importProgress = SfxImportProgress(0, uris.size)) }
            val results = importer.import(uris) { done, total ->
                _uiState.update { it.copy(importProgress = SfxImportProgress(done.coerceAtMost(total - 1), total)) }
            }
            _uiState.update { it.copy(importProgress = null) }
            _events.trySend(summary(results))
        }
    }

    fun setQuery(query: String) = _uiState.update { it.copy(query = query) }

    fun setCategoryFilter(category: String?) = _uiState.update { it.copy(category = category) }

    fun togglePlay(effect: SoundEffect) = preview.toggle(effect)

    fun rename(effect: SoundEffect, name: String) = viewModelScope.launch { repository.rename(effect.id, name) }

    fun assignCategory(effect: SoundEffect, category: String?) = viewModelScope.launch { repository.setCategory(effect.id, category) }

    fun addCategory(name: String) = viewModelScope.launch { repository.addCategory(name) }

    fun removeCategory(name: String) = viewModelScope.launch {
        repository.removeCategory(name)
        _uiState.update { if (it.category == name) it.copy(category = null) else it }
        _events.trySend("Kategorie „$name“ gelöscht – ihre Soundeffekte bleiben erhalten")
    }

    /** Löschen anfragen: erst prüfen, welche Projekte den Soundeffekt verwenden. */
    fun requestDelete(effect: SoundEffect) {
        _uiState.update { it.copy(deleteTarget = effect, deleteUsage = null) }
        viewModelScope.launch {
            val all = runCatching { projects.observeProjects().first() }.getOrDefault(emptyList())
            val users = SfxUsage.projectsUsing(all, effect.id, repository.uriOf(effect)).map { it.name }
            _uiState.update { if (it.deleteTarget?.id == effect.id) it.copy(deleteUsage = users) else it }
        }
    }

    fun cancelDelete() = _uiState.update { it.copy(deleteTarget = null, deleteUsage = null) }

    fun confirmDelete() {
        val state = _uiState.value
        val effect = state.deleteTarget ?: return
        val used = state.deleteUsage.orEmpty()
        if (state.preview.effectId == effect.id) preview.pause()
        _uiState.update { it.copy(deleteTarget = null, deleteUsage = null) }
        viewModelScope.launch {
            repository.delete(effect.id)
            _events.trySend(
                if (used.isEmpty()) "„${effect.name}“ gelöscht"
                else "„${effect.name}“ aus der Bibliothek entfernt – ${used.size} ${if (used.size == 1) "Projekt behält" else "Projekte behalten"} die Audiodatei",
            )
        }
    }

    override fun onCleared() {
        preview.release()
    }

    companion object {
        fun summary(results: List<SfxImportOutcome>): String {
            val imported = results.count { it is SfxImportOutcome.Imported }
            val duplicates = results.filterIsInstance<SfxImportOutcome.Duplicate>()
            val unsupported = results.filterIsInstance<SfxImportOutcome.Unsupported>()
            val unreadable = results.filterIsInstance<SfxImportOutcome.Unreadable>()
            return buildList {
                add(if (imported == 1) "1 Soundeffekt importiert" else "$imported Soundeffekte importiert")
                if (duplicates.isNotEmpty()) add("${duplicates.size} bereits vorhanden")
                if (unsupported.isNotEmpty()) add("nicht unterstützt (nur ${SfxLibraryOps.SUPPORTED_LABEL}): ${unsupported.joinToString { it.fileName }}")
                if (unreadable.isNotEmpty()) add("nicht lesbar: ${unreadable.joinToString { it.fileName }}")
            }.joinToString(" · ")
        }
    }
}
