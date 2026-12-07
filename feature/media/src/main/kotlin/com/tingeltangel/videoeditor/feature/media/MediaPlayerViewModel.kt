package com.tingeltangel.videoeditor.feature.media

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tingeltangel.videoeditor.core.data.ProjectRepository
import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.TimelineOps
import com.tingeltangel.videoeditor.engine.api.MediaServices
import com.tingeltangel.videoeditor.engine.api.PreviewPlayer
import com.tingeltangel.videoeditor.engine.api.PreviewPlayerState
import com.tingeltangel.videoeditor.engine.api.RenderTarget
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

data class MediaPlayerUiState(
    val isLoading: Boolean = true,
    val project: Project? = null,
    val asset: MediaAsset? = null,
    val isAvailable: Boolean = true,
    val isFullscreen: Boolean = false,
) {
    val usageCount: Int
        get() {
            val p = project ?: return 0
            val a = asset ?: return 0
            return TimelineOps.usageCount(p.timeline, a.id)
        }
}

/**
 * Quell-Monitor für ein einzelnes Medium. Besitzt genau einen Player, der in [onCleared]
 * freigegeben wird – auch bei Drehung bleibt die Wiedergabe dadurch unterbrechungsfrei.
 */
class MediaPlayerViewModel(
    private val projectId: String,
    private val assetId: String,
    private val repository: ProjectRepository,
    private val media: MediaServices,
) : ViewModel() {

    private val player: PreviewPlayer = media.createPlayer()
    val playerState: StateFlow<PreviewPlayerState> = player.state

    private val _uiState = MutableStateFlow(MediaPlayerUiState())
    val uiState: StateFlow<MediaPlayerUiState> = _uiState.asStateFlow()

    private val _events = Channel<String>(Channel.BUFFERED)
    val messages: Flow<String> = _events.receiveAsFlow()

    init {
        viewModelScope.launch {
            repository.observeProject(projectId).collect { project ->
                val asset = project?.asset(assetId)
                val first = _uiState.value.isLoading
                _uiState.update { it.copy(isLoading = false, project = project, asset = asset) }
                if (first && asset != null) {
                    if (asset.isPlayable) player.open(asset, playWhenReady = true)
                    val available = media.probe.isAvailable(asset.uri)
                    _uiState.update { it.copy(isAvailable = available) }
                }
            }
        }
    }

    fun togglePlayback() = player.togglePlayback()

    fun pause() = player.pause()

    fun seekTo(positionUs: Long, exact: Boolean) = player.seekTo(positionUs, exact)

    fun seekBy(deltaUs: Long) = player.seekBy(deltaUs)

    fun toggleMute() = player.setMuted(!player.state.value.isMuted)

    fun attachRenderTarget(target: RenderTarget) = player.attachRenderTarget(target)

    fun detachRenderTarget(target: RenderTarget) = player.detachRenderTarget(target)

    fun setFullscreen(fullscreen: Boolean) = _uiState.update { it.copy(isFullscreen = fullscreen) }

    suspend fun imagePath(maxSizePx: Int): String? {
        val asset = _uiState.value.asset ?: return null
        return media.thumbnails.thumbnail(asset, maxSizePx)
    }

    fun addToTimeline() {
        viewModelScope.launch {
            val project = repository.getProject(projectId) ?: return@launch
            val asset = project.asset(assetId) ?: return@launch
            val timeline = TimelineOps.appendAsset(project.timeline, asset) { UUID.randomUUID().toString() }
            repository.saveProject(project.copy(timeline = timeline).revised())
            _events.trySend("„${asset.name}“ zur Timeline hinzugefügt")
        }
    }

    override fun onCleared() {
        player.release()
    }
}
