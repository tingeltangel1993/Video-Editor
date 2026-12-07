package com.tingeltangel.videoeditor.engine.android

import android.content.Context
import android.view.Surface
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.engine.api.PlayerStatus
import com.tingeltangel.videoeditor.engine.api.PreviewPlayer
import com.tingeltangel.videoeditor.engine.api.PreviewPlayerState
import com.tingeltangel.videoeditor.engine.api.RenderTarget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Surface als Bildausgabe für [PreviewPlayer.attachRenderTarget]. */
class SurfaceRenderTarget(val surface: Surface) : RenderTarget {
    override val handle: Any get() = surface
}

/**
 * Player auf Basis von Media3 ExoPlayer (Hardware-Dekodierung, Ton über AudioTrack,
 * Audiofokus, Pause beim Abziehen von Kopfhörern).
 *
 * Speicher: Der ExoPlayer entsteht erst beim ersten [open] und wird mit [release]
 * vollständig freigegeben. Puffer sind für lokale Dateien bewusst klein (max. 15 s).
 * Alle Aufrufe müssen auf dem Main-Thread erfolgen.
 */
@androidx.annotation.OptIn(UnstableApi::class)
class Media3PreviewPlayer(context: Context) : PreviewPlayer {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(PreviewPlayerState())
    override val state: StateFlow<PreviewPlayerState> = _state.asStateFlow()

    private var player: ExoPlayer? = null
    private var ticker: Job? = null
    private var asset: MediaAsset? = null
    private var surface: Surface? = null
    private var released = false

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            publish()
            updateTicker()
        }

        override fun onPlayerError(error: PlaybackException) {
            _state.update {
                it.copy(status = PlayerStatus.ERROR, isPlaying = false, error = describe(error))
            }
        }
    }

    override fun open(asset: MediaAsset, playWhenReady: Boolean) {
        if (released) return
        val exo = obtainPlayer()
        this.asset = asset
        _state.value = PreviewPlayerState(
            status = PlayerStatus.BUFFERING,
            durationUs = asset.durationUs,
            videoWidth = asset.width ?: 0,
            videoHeight = asset.height ?: 0,
            isMuted = _state.value.isMuted,
        )
        exo.setMediaItem(MediaItem.fromUri(asset.uri))
        exo.playWhenReady = playWhenReady
        exo.prepare()
    }

    override fun play() {
        val exo = player ?: return
        if (exo.playbackState == Player.STATE_ENDED) exo.seekTo(0)
        if (exo.playbackState == Player.STATE_IDLE) exo.prepare()
        exo.play()
    }

    override fun pause() {
        player?.pause()
    }

    override fun togglePlayback() {
        val exo = player ?: return
        if (exo.playWhenReady && exo.playbackState != Player.STATE_ENDED) pause() else play()
    }

    override fun seekTo(positionUs: Long, exact: Boolean) {
        val exo = player ?: return
        exo.setSeekParameters(if (exact) SeekParameters.EXACT else SeekParameters.CLOSEST_SYNC)
        val durationUs = _state.value.durationUs
        val target = if (durationUs > 0) positionUs.coerceIn(0L, durationUs) else positionUs.coerceAtLeast(0L)
        exo.seekTo(target / 1_000)
        _state.update { it.copy(positionUs = target) }
    }

    override fun seekBy(deltaUs: Long) {
        val exo = player ?: return
        seekTo(exo.currentPosition * 1_000 + deltaUs, exact = true)
    }

    override fun setMuted(muted: Boolean) {
        player?.volume = if (muted) 0f else 1f
        _state.update { it.copy(isMuted = muted) }
    }

    override fun attachRenderTarget(target: RenderTarget?) {
        val newSurface = target?.handle as? Surface
        surface = newSurface
        val exo = player ?: return
        if (newSurface == null) {
            exo.clearVideoSurface()
            return
        }
        exo.setVideoSurface(newSurface)
        // Eine neue Fläche (z. B. Wechsel ins Vollbild) ist leer, bis ein Bild dekodiert wird.
        // Im Pause- oder Endzustand das aktuelle Bild erneut ausgeben.
        when {
            exo.playbackState == Player.STATE_ENDED && exo.duration > 0 -> {
                exo.pause()
                exo.seekTo((exo.duration - REFRESH_BEFORE_END_MS).coerceAtLeast(0))
            }
            !exo.isPlaying && exo.playbackState == Player.STATE_READY -> exo.seekTo(exo.currentPosition)
        }
    }

    override fun detachRenderTarget(target: RenderTarget) {
        val old = target.handle as? Surface ?: return
        if (surface === old) surface = null
        player?.clearVideoSurface(old)
    }

    override fun release() {
        if (released) return
        released = true
        ticker?.cancel()
        scope.cancel()
        player?.let {
            it.removeListener(listener)
            it.release()
        }
        player = null
        surface = null
    }

    private fun obtainPlayer(): ExoPlayer {
        player?.let { return it }
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(MIN_BUFFER_MS, MAX_BUFFER_MS, BUFFER_FOR_PLAYBACK_MS, BUFFER_AFTER_REBUFFER_MS)
            .build()
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()
        // Ermöglicht Springen in MP3/ADTS-AAC-Dateien ohne Seek-Tabelle.
        val extractors = DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)
            .setConstantBitrateSeekingAlwaysEnabled(true)
        val exo = ExoPlayer.Builder(appContext)
            .setMediaSourceFactory(DefaultMediaSourceFactory(appContext, extractors))
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true)
            .build()
        exo.addListener(listener)
        exo.volume = if (_state.value.isMuted) 0f else 1f
        surface?.let { exo.setVideoSurface(it) }
        player = exo
        return exo
    }

    private fun publish() {
        val exo = player ?: return
        val durationMs = exo.duration
        val durationUs = if (durationMs != C.TIME_UNSET && durationMs > 0) durationMs * 1_000 else asset?.durationUs ?: 0L
        val videoSize = exo.videoSize
        val tracks = exo.currentTracks
        _state.update { current ->
            current.copy(
                status = when (exo.playbackState) {
                    Player.STATE_BUFFERING -> PlayerStatus.BUFFERING
                    Player.STATE_READY -> PlayerStatus.READY
                    Player.STATE_ENDED -> PlayerStatus.ENDED
                    else -> if (exo.playerError != null) PlayerStatus.ERROR else PlayerStatus.IDLE
                },
                isPlaying = exo.isPlaying,
                positionUs = exo.currentPosition * 1_000,
                durationUs = durationUs,
                bufferedUs = exo.bufferedPosition * 1_000,
                videoWidth = if (videoSize.width > 0) (videoSize.width * videoSize.pixelWidthHeightRatio).roundToInt() else current.videoWidth,
                videoHeight = if (videoSize.height > 0) videoSize.height else current.videoHeight,
                hasVideo = tracks.isTypeSelected(C.TRACK_TYPE_VIDEO),
                hasAudio = tracks.isTypeSelected(C.TRACK_TYPE_AUDIO),
                error = exo.playerError?.let(::describe),
            )
        }
    }

    /** Position nur aktualisieren, solange wirklich abgespielt wird. */
    private fun updateTicker() {
        val playing = player?.isPlaying == true
        if (playing && ticker?.isActive != true) {
            ticker = scope.launch {
                while (isActive) {
                    publish()
                    delay(POSITION_INTERVAL_MS)
                }
            }
        } else if (!playing) {
            ticker?.cancel()
            ticker = null
        }
    }

    private fun describe(error: PlaybackException): String = when (error.errorCode) {
        PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
        PlaybackException.ERROR_CODE_IO_NO_PERMISSION,
        -> "Datei nicht gefunden oder kein Zugriff mehr"
        PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
        -> "Dieses Gerät kann das Format nicht dekodieren"
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
        -> "Die Datei ist beschädigt oder nicht lesbar"
        else -> "Wiedergabefehler (${error.errorCodeName})"
    }

    private companion object {
        const val MIN_BUFFER_MS = 2_500
        const val MAX_BUFFER_MS = 15_000
        const val BUFFER_FOR_PLAYBACK_MS = 500
        const val BUFFER_AFTER_REBUFFER_MS = 1_000
        const val POSITION_INTERVAL_MS = 50L
        const val REFRESH_BEFORE_END_MS = 100L
    }
}
