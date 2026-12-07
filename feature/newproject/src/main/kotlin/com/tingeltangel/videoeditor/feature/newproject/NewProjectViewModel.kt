package com.tingeltangel.videoeditor.feature.newproject

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tingeltangel.videoeditor.core.data.ProjectRepository
import com.tingeltangel.videoeditor.core.model.AspectRatioPreset
import com.tingeltangel.videoeditor.core.model.FrameRate
import com.tingeltangel.videoeditor.core.model.ProjectSettings
import com.tingeltangel.videoeditor.core.model.QualityPreset
import com.tingeltangel.videoeditor.core.model.Resolution
import com.tingeltangel.videoeditor.core.model.VideoFormats
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class NewProjectUiState(
    val name: String,
    val aspect: AspectRatioPreset = AspectRatioPreset.LANDSCAPE_16_9,
    val quality: QualityPreset = QualityPreset.FULL_HD,
    val frameRate: FrameRate = FrameRate.FPS_30,
    val isCreating: Boolean = false,
    val createdProjectId: String? = null,
) {
    val resolution: Resolution get() = VideoFormats.resolution(aspect, quality)
}

class NewProjectViewModel(private val repository: ProjectRepository) : ViewModel() {

    private val _uiState = MutableStateFlow(NewProjectUiState(name = defaultName()))
    val uiState: StateFlow<NewProjectUiState> = _uiState.asStateFlow()

    fun onNameChange(value: String) = _uiState.update { it.copy(name = value) }
    fun onAspectChange(value: AspectRatioPreset) = _uiState.update { it.copy(aspect = value) }
    fun onQualityChange(value: QualityPreset) = _uiState.update { it.copy(quality = value) }
    fun onFrameRateChange(value: FrameRate) = _uiState.update { it.copy(frameRate = value) }

    fun createProject() {
        val state = _uiState.value
        if (state.isCreating || state.createdProjectId != null) return
        _uiState.update { it.copy(isCreating = true) }
        viewModelScope.launch {
            val project = repository.createProject(
                name = state.name,
                settings = ProjectSettings(resolution = state.resolution, frameRate = state.frameRate),
            )
            _uiState.update { it.copy(isCreating = false, createdProjectId = project.id) }
        }
    }

    private fun defaultName(): String =
        "Projekt " + SimpleDateFormat("dd.MM. HH:mm", Locale.GERMANY).format(Date())
}
