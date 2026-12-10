package com.tingeltangel.videoeditor.feature.sfx

import android.util.Log
import com.tingeltangel.videoeditor.core.model.SfxPlacement
import com.tingeltangel.videoeditor.core.model.SoundEffect
import com.tingeltangel.videoeditor.engine.api.PlayerStatus
import com.tingeltangel.videoeditor.engine.api.PreviewPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn

/** Was gerade angehört wird. */
data class SfxPreviewState(
    val effectId: String? = null,
    val isPlaying: Boolean = false,
    val progress: Float = 0f,
    val error: String? = null,
) {
    fun isPlaying(id: String) = effectId == id && isPlaying

    fun progressOf(id: String): Float? = if (effectId == id) progress else null
}

/**
 * Anhören von Soundeffekten mit einem eigenen Player (unabhängig von der Timeline-Wiedergabe).
 * Antippen spielt ab bzw. pausiert; ein anderer Soundeffekt ersetzt den laufenden.
 */
class SfxPreview(
    private val player: PreviewPlayer,
    private val uriOf: (SoundEffect) -> String,
    scope: CoroutineScope,
) {
    private val current = MutableStateFlow<String?>(null)

    val state: StateFlow<SfxPreviewState> = combine(current, player.state) { id, s ->
        SfxPreviewState(
            effectId = id,
            isPlaying = id != null && s.isPlaying,
            progress = if (s.status == PlayerStatus.ENDED) 1f else s.progress,
            error = s.error,
        )
    }.onEach { if (it.effectId != null) Log.i(TAG, "Zustand: spielt=${it.isPlaying} Fortschritt=${"%.2f".format(it.progress)} Fehler=${it.error}") }
        .stateIn(scope, SharingStarted.Eagerly, SfxPreviewState())

    fun toggle(effect: SoundEffect) {
        val s = player.state.value
        Log.i(TAG, "Antippen ${effect.name}: Player ${s.status}, spielt=${s.isPlaying}, aktuell=${current.value == effect.id}")
        if (current.value == effect.id && s.status != PlayerStatus.IDLE && s.status != PlayerStatus.ERROR) {
            when {
                s.isPlaying -> player.pause()
                s.status == PlayerStatus.ENDED -> {
                    player.seekTo(0L)
                    player.play()
                }
                else -> player.play()
            }
            return
        }
        current.value = effect.id
        player.open(SfxPlacement.assetFor(effect, uriOf(effect)), playWhenReady = true)
    }

    fun pause() = player.pause()

    fun release() = player.release()

    private companion object {
        const val TAG = "SfxPreview"
    }
}
