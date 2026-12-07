package com.tingeltangel.videoeditor.feature.projects

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tingeltangel.videoeditor.core.data.ProjectRepository
import com.tingeltangel.videoeditor.core.model.Project
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class HomeUiState(
    val isLoading: Boolean = true,
    val projects: List<Project> = emptyList(),
)

class HomeViewModel(private val repository: ProjectRepository) : ViewModel() {

    val uiState: StateFlow<HomeUiState> = repository.observeProjects()
        .map { HomeUiState(isLoading = false, projects = it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    fun deleteProject(id: String) {
        viewModelScope.launch { repository.deleteProject(id) }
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

class ProjectBrowserViewModel(private val repository: ProjectRepository) : ViewModel() {

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()
    private val sort = MutableStateFlow(ProjectSort.MODIFIED)

    val uiState: StateFlow<ProjectBrowserUiState> =
        combine(repository.observeProjects(), _query, sort) { projects, query, sort ->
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
