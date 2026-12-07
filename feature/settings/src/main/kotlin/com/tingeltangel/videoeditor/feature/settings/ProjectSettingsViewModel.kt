package com.tingeltangel.videoeditor.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tingeltangel.videoeditor.core.data.ProjectRepository
import com.tingeltangel.videoeditor.core.model.AspectRatioPreset
import com.tingeltangel.videoeditor.core.model.AudioChannels
import com.tingeltangel.videoeditor.core.model.FrameRate
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.ProjectSettings
import com.tingeltangel.videoeditor.core.model.QualityPreset
import com.tingeltangel.videoeditor.core.model.VideoFormats
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ProjectSettingsUiState(
    val isLoading: Boolean = true,
    val original: Project? = null,
    val name: String = "",
    val settings: ProjectSettings = ProjectSettings(),
    val isSaving: Boolean = false,
    val isDeleted: Boolean = false,
) {
    val notFound: Boolean get() = !isLoading && original == null
    val aspect: AspectRatioPreset? get() = AspectRatioPreset.matching(settings.resolution)
    val quality: QualityPreset? get() = QualityPreset.matching(settings.resolution)
    val hasChanges: Boolean
        get() = original != null && (name.trim() != original.name || settings != original.settings)
}

sealed interface SettingsEvent {
    data object Saved : SettingsEvent
}

class ProjectSettingsViewModel(
    private val projectId: String,
    private val repository: ProjectRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ProjectSettingsUiState())
    val uiState: StateFlow<ProjectSettingsUiState> = _uiState.asStateFlow()

    private val _events = Channel<SettingsEvent>(Channel.BUFFERED)
    val events: Flow<SettingsEvent> = _events.receiveAsFlow()

    init {
        viewModelScope.launch {
            val project = repository.getProject(projectId)
            _uiState.update {
                it.copy(
                    isLoading = false,
                    original = project,
                    name = project?.name.orEmpty(),
                    settings = project?.settings ?: ProjectSettings(),
                )
            }
        }
    }

    fun onNameChange(value: String) = _uiState.update { it.copy(name = value) }

    fun onAspectChange(aspect: AspectRatioPreset) = _uiState.update {
        val quality = it.quality ?: QualityPreset.FULL_HD
        it.copy(settings = it.settings.copy(resolution = VideoFormats.resolution(aspect, quality)))
    }

    fun onQualityChange(quality: QualityPreset) = _uiState.update {
        val aspect = it.aspect ?: AspectRatioPreset.LANDSCAPE_16_9
        it.copy(settings = it.settings.copy(resolution = VideoFormats.resolution(aspect, quality)))
    }

    fun onFrameRateChange(frameRate: FrameRate) = _uiState.update { it.copy(settings = it.settings.copy(frameRate = frameRate)) }

    fun onSampleRateChange(sampleRate: Int) = _uiState.update {
        it.copy(settings = it.settings.copy(audio = it.settings.audio.copy(sampleRate = sampleRate)))
    }

    fun onChannelsChange(channels: AudioChannels) = _uiState.update {
        it.copy(settings = it.settings.copy(audio = it.settings.audio.copy(channels = channels)))
    }

    fun save() {
        val state = _uiState.value
        val original = state.original ?: return
        if (!state.hasChanges || state.isSaving) return
        val updated = original.copy(
            name = state.name.trim().ifEmpty { original.name },
            settings = state.settings,
            modifiedAt = System.currentTimeMillis(),
        )
        _uiState.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            repository.saveProject(updated)
            _uiState.update { it.copy(isSaving = false, original = updated, name = updated.name) }
            _events.send(SettingsEvent.Saved)
        }
    }

    fun delete() {
        viewModelScope.launch {
            repository.deleteProject(projectId)
            _uiState.update { it.copy(isDeleted = true) }
        }
    }
}
