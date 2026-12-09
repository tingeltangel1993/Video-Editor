package com.tingeltangel.videoeditor.feature.media

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.graphics.SurfaceTexture
import android.view.Surface
import android.view.TextureView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Forward5
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Replay5
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tingeltangel.videoeditor.core.designsystem.AsyncFileImage
import com.tingeltangel.videoeditor.core.designsystem.EmptyState
import com.tingeltangel.videoeditor.core.designsystem.VeColors
import com.tingeltangel.videoeditor.core.designsystem.VeTextStyles
import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.core.model.MediaInfo
import com.tingeltangel.videoeditor.core.model.MediaType
import com.tingeltangel.videoeditor.engine.api.PlayerStatus
import com.tingeltangel.videoeditor.engine.api.PreviewPlayerState
import com.tingeltangel.videoeditor.engine.api.RenderTarget
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

class MediaPlayerCallbacks(
    val onBack: () -> Unit,
    val onTogglePlayback: () -> Unit,
    val onSeek: (positionUs: Long, exact: Boolean) -> Unit,
    val onSeekBy: (deltaUs: Long) -> Unit,
    val onToggleMute: () -> Unit,
    val onToggleFullscreen: () -> Unit,
    val onAddToTimeline: () -> Unit,
)

private const val SKIP_US = 5_000_000L

@Composable
fun MediaPlayerScreen(viewModel: MediaPlayerViewModel, onBack: () -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val player by viewModel.playerState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(viewModel) {
        viewModel.messages.collect { text ->
            snackbarHostState.currentSnackbarData?.dismiss()
            launch { snackbarHostState.showSnackbar(text) }
        }
    }
    BackHandler(enabled = state.isFullscreen) { viewModel.setFullscreen(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { viewModel.pause() }
    KeepScreenOn(player.isPlaying)
    val aspect = player.videoAspectRatio ?: state.asset?.aspectRatio ?: 1f
    FullscreenSystemUi(enabled = state.isFullscreen, preferLandscape = aspect > 1.05f)

    val assetId = state.asset?.id
    MediaPlayerContent(
        state = state,
        player = player,
        callbacks = MediaPlayerCallbacks(
            onBack = { if (state.isFullscreen) viewModel.setFullscreen(false) else onBack() },
            onTogglePlayback = viewModel::togglePlayback,
            onSeek = viewModel::seekTo,
            onSeekBy = viewModel::seekBy,
            onToggleMute = viewModel::toggleMute,
            onToggleFullscreen = { viewModel.setFullscreen(!state.isFullscreen) },
            onAddToTimeline = viewModel::addToTimeline,
        ),
        snackbarHostState = snackbarHostState,
        videoSurface = { modifier ->
            VideoSurface(onAttach = viewModel::attachRenderTarget, onDetach = viewModel::detachRenderTarget, modifier = modifier)
        },
        imageContent = { modifier ->
            val type = state.asset?.type ?: MediaType.IMAGE
            AsyncFileImage(
                key = "full:$assetId",
                loadPath = { viewModel.imagePath(if (type == MediaType.IMAGE) 2048 else 768) },
                modifier = modifier,
                contentScale = if (type == MediaType.IMAGE) ContentScale.Fit else ContentScale.Crop,
                cache = false,
                placeholder = { MediaPlaceholder(type, modifier, iconSize = 48.dp) },
            )
        },
    )
}

/** Zustandsloser Player. [videoSurface] liefert die Bildausgabe, [imageContent] Bild bzw. Cover. */
@Composable
fun MediaPlayerContent(
    state: MediaPlayerUiState,
    player: PreviewPlayerState,
    callbacks: MediaPlayerCallbacks,
    snackbarHostState: SnackbarHostState,
    videoSurface: @Composable (Modifier) -> Unit,
    imageContent: @Composable (Modifier) -> Unit,
) {
    Scaffold(
        containerColor = if (state.isFullscreen) Color.Black else VeColors.Background,
        contentWindowInsets = if (state.isFullscreen) WindowInsets(0, 0, 0, 0) else WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            val asset = state.asset
            when {
                state.isLoading -> CircularProgressIndicator(color = VeColors.Accent, modifier = Modifier.align(Alignment.Center))
                asset == null -> EmptyState(
                    icon = Icons.Rounded.ErrorOutline,
                    title = "Medium nicht gefunden",
                    message = "Es wurde aus dem Projekt entfernt.",
                    modifier = Modifier.align(Alignment.Center),
                    action = { Button(onClick = callbacks.onBack) { Text("Zurück") } },
                )
                state.isFullscreen -> FullscreenLayout(asset, state, player, callbacks, videoSurface, imageContent)
                else -> BoxWithConstraints(Modifier.fillMaxSize()) {
                    if (maxWidth > maxHeight) {
                        LandscapeLayout(asset, state, player, callbacks, videoSurface, imageContent)
                    } else {
                        PortraitLayout(asset, state, player, callbacks, videoSurface, imageContent)
                    }
                }
            }
        }
    }
}

@Composable
private fun PortraitLayout(
    asset: MediaAsset,
    state: MediaPlayerUiState,
    player: PreviewPlayerState,
    callbacks: MediaPlayerCallbacks,
    videoSurface: @Composable (Modifier) -> Unit,
    imageContent: @Composable (Modifier) -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        PlayerTopBar(asset, callbacks, showFullscreenAction = !asset.isPlayable)
        Stage(
            asset = asset,
            state = state,
            player = player,
            videoSurface = videoSurface,
            imageContent = imageContent,
            onTap = callbacks.onTogglePlayback,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        )
        if (asset.isPlayable) PlayerControls(player, fullscreen = false, callbacks = callbacks)
        DetailsSection(
            asset = asset,
            state = state,
            callbacks = callbacks,
            modifier = Modifier
                .fillMaxWidth()
                .weight(0.85f),
        )
    }
}

@Composable
private fun LandscapeLayout(
    asset: MediaAsset,
    state: MediaPlayerUiState,
    player: PreviewPlayerState,
    callbacks: MediaPlayerCallbacks,
    videoSurface: @Composable (Modifier) -> Unit,
    imageContent: @Composable (Modifier) -> Unit,
) {
    Row(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .weight(1f)
                .fillMaxHeight(),
        ) {
            PlayerTopBar(asset, callbacks, showFullscreenAction = !asset.isPlayable)
            Stage(
                asset = asset,
                state = state,
                player = player,
                videoSurface = videoSurface,
                imageContent = imageContent,
                onTap = callbacks.onTogglePlayback,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            )
            if (asset.isPlayable) PlayerControls(player, fullscreen = false, callbacks = callbacks, compact = true)
        }
        VerticalDivider(color = VeColors.Outline)
        DetailsSection(
            asset = asset,
            state = state,
            callbacks = callbacks,
            modifier = Modifier
                .width(320.dp)
                .fillMaxHeight(),
        )
    }
}

@Composable
private fun FullscreenLayout(
    asset: MediaAsset,
    state: MediaPlayerUiState,
    player: PreviewPlayerState,
    callbacks: MediaPlayerCallbacks,
    videoSurface: @Composable (Modifier) -> Unit,
    imageContent: @Composable (Modifier) -> Unit,
) {
    var controlsVisible by remember { mutableStateOf(true) }
    // Steuerelemente blenden sich während der Wiedergabe nach 3 s aus.
    LaunchedEffect(controlsVisible, player.isPlaying) {
        if (controlsVisible && player.isPlaying) {
            delay(3_000)
            controlsVisible = false
        }
    }
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag("player_fullscreen"),
    ) {
        Stage(
            asset = asset,
            state = state,
            player = player,
            videoSurface = videoSurface,
            imageContent = imageContent,
            onTap = { controlsVisible = !controlsVisible },
            modifier = Modifier.fillMaxSize(),
        )
        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.7f), Color.Transparent)))
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = callbacks.onToggleFullscreen) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Vollbild verlassen", tint = Color.White)
                }
                Text(
                    asset.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (asset.isPlayable) {
            AnimatedVisibility(
                visible = controlsVisible,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.BottomCenter),
            ) {
                Box(Modifier.background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.8f))))) {
                    PlayerControls(player, fullscreen = true, callbacks = callbacks)
                }
            }
        }
    }
}

@Composable
private fun PlayerTopBar(asset: MediaAsset, callbacks: MediaPlayerCallbacks, showFullscreenAction: Boolean) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(56.dp)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = callbacks.onBack) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Zurück")
        }
        Column(Modifier.weight(1f)) {
            Text(asset.name, style = MaterialTheme.typography.titleSmall, color = VeColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(MediaInfo.summary(asset), style = MaterialTheme.typography.labelSmall, color = VeColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (showFullscreenAction) {
            IconButton(onClick = callbacks.onToggleFullscreen) {
                Icon(Icons.Rounded.Fullscreen, contentDescription = "Vollbild")
            }
        }
    }
}

/** Bildfläche: Video im richtigen Seitenverhältnis, Bild eingepasst oder Audio-Cover. */
@Composable
private fun Stage(
    asset: MediaAsset,
    state: MediaPlayerUiState,
    player: PreviewPlayerState,
    videoSurface: @Composable (Modifier) -> Unit,
    imageContent: @Composable (Modifier) -> Unit,
    onTap: () -> Unit,
    modifier: Modifier,
) {
    Box(
        modifier = modifier
            .background(Color.Black)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onTap)
            .testTag("player_stage"),
        contentAlignment = Alignment.Center,
    ) {
        when (asset.type) {
            MediaType.IMAGE -> imageContent(Modifier.fillMaxSize())
            MediaType.AUDIO, MediaType.TEXT -> AudioArtwork(asset, imageContent)
            MediaType.VIDEO -> BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                val aspect = player.videoAspectRatio ?: asset.aspectRatio ?: (16f / 9f)
                val (width, height) = fitInto(maxWidth, maxHeight, aspect)
                videoSurface(Modifier.size(width, height))
            }
        }

        when {
            !state.isAvailable -> StageMessage("Datei nicht mehr verfügbar. Wurde sie verschoben oder gelöscht?")
            player.status == PlayerStatus.ERROR -> StageMessage(player.error ?: "Wiedergabefehler")
            asset.isPlayable && player.status == PlayerStatus.BUFFERING ->
                CircularProgressIndicator(color = Color.White, strokeWidth = 3.dp, modifier = Modifier.size(40.dp))
        }
    }
}

private fun fitInto(maxWidth: Dp, maxHeight: Dp, aspect: Float): Pair<Dp, Dp> {
    if (maxHeight.value <= 0f || maxWidth.value <= 0f) return maxWidth to maxHeight
    return if (maxWidth / maxHeight > aspect) (maxHeight * aspect) to maxHeight else maxWidth to (maxWidth / aspect)
}

@Composable
private fun AudioArtwork(asset: MediaAsset, imageContent: @Composable (Modifier) -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(
            Modifier
                .size(140.dp)
                .clip(MaterialTheme.shapes.large),
        ) {
            imageContent(Modifier.fillMaxSize())
        }
        Text(asset.name, style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(MediaInfo.summary(asset), style = MaterialTheme.typography.bodySmall, color = VeColors.TextSecondary)
    }
}

@Composable
private fun StageMessage(text: String) {
    Column(
        Modifier
            .clip(MaterialTheme.shapes.medium)
            .background(Color.Black.copy(alpha = 0.75f))
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = VeColors.Danger)
        Spacer(Modifier.height(6.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = Color.White, textAlign = TextAlign.Center)
    }
}

@Composable
private fun PlayerControls(
    player: PreviewPlayerState,
    fullscreen: Boolean,
    callbacks: MediaPlayerCallbacks,
    compact: Boolean = false,
) {
    val contentColor = if (fullscreen) Color.White else VeColors.TextPrimary
    Column(
        Modifier
            .fillMaxWidth()
            .background(if (fullscreen) Color.Transparent else VeColors.Surface)
            .padding(horizontal = 12.dp, vertical = if (compact) 2.dp else 6.dp),
    ) {
        SeekBar(player, callbacks.onSeek)
        Row(Modifier.padding(horizontal = 4.dp)) {
            Text(
                formatTime(player.positionUs),
                style = VeTextStyles.Timecode,
                color = contentColor,
                modifier = Modifier.testTag("player_position"),
            )
            Spacer(Modifier.weight(1f))
            Text(formatTime(player.durationUs), style = VeTextStyles.Timecode, color = VeColors.TextSecondary)
        }
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = if (compact) 0.dp else 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = callbacks.onToggleMute) {
                Icon(
                    if (player.isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                    contentDescription = if (player.isMuted) "Ton an" else "Ton aus",
                    tint = if (player.isMuted) VeColors.Danger else contentColor,
                )
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { callbacks.onSeekBy(-SKIP_US) }) {
                Icon(Icons.Rounded.Replay5, contentDescription = "5 Sekunden zurück", tint = contentColor)
            }
            FilledIconButton(
                onClick = callbacks.onTogglePlayback,
                modifier = Modifier
                    .padding(horizontal = 12.dp)
                    .size(if (compact) 44.dp else 56.dp),
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color.White, contentColor = Color.Black),
            ) {
                val ended = player.status == PlayerStatus.ENDED
                Icon(
                    when {
                        player.isPlaying -> Icons.Rounded.Pause
                        ended -> Icons.Rounded.Replay
                        else -> Icons.Rounded.PlayArrow
                    },
                    contentDescription = if (player.isPlaying) "Pause" else "Wiedergabe",
                    modifier = Modifier.size(if (compact) 26.dp else 30.dp),
                )
            }
            IconButton(onClick = { callbacks.onSeekBy(SKIP_US) }) {
                Icon(Icons.Rounded.Forward5, contentDescription = "5 Sekunden vor", tint = contentColor)
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = callbacks.onToggleFullscreen) {
                Icon(
                    if (fullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                    contentDescription = if (fullscreen) "Vollbild beenden" else "Vollbild",
                    tint = contentColor,
                )
            }
        }
    }
}

@Composable
private fun SeekBar(player: PreviewPlayerState, onSeek: (Long, Boolean) -> Unit) {
    var dragFraction by remember { mutableStateOf<Float?>(null) }
    val duration = player.durationUs
    Slider(
        value = dragFraction ?: player.progress,
        onValueChange = { fraction ->
            dragFraction = fraction
            onSeek((fraction * duration).toLong(), false)
        },
        onValueChangeFinished = {
            dragFraction?.let { onSeek((it * duration).toLong(), true) }
            dragFraction = null
        },
        enabled = duration > 0,
        colors = SliderDefaults.colors(
            thumbColor = Color.White,
            activeTrackColor = VeColors.Accent,
            inactiveTrackColor = VeColors.SurfaceHighest,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .height(32.dp)
            .testTag("player_seekbar"),
    )
}

@Composable
private fun DetailsSection(asset: MediaAsset, state: MediaPlayerUiState, callbacks: MediaPlayerCallbacks, modifier: Modifier) {
    Column(
        modifier
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        Button(
            onClick = callbacks.onAddToTimeline,
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
        ) {
            Icon(Icons.Rounded.PlaylistAdd, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Zur Timeline hinzufügen")
        }
        Spacer(Modifier.height(20.dp))
        MediaInfoPanel(asset, usageCount = state.usageCount, isAvailable = state.isAvailable)
    }
}

/** Zeit als m:ss.z (Zehntelsekunden), bei Überlänge h:mm:ss. */
internal fun formatTime(us: Long): String {
    val tenths = us.coerceAtLeast(0) / 100_000
    val totalSeconds = tenths / 10
    val h = totalSeconds / 3600
    val m = (totalSeconds % 3600) / 60
    val s = totalSeconds % 60
    return if (h > 0) {
        String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s)
    } else {
        String.format(Locale.ROOT, "%d:%02d.%d", m, s, tenths % 10)
    }
}

/**
 * Bildausgabe über eine TextureView. Sie fügt sich wie jede andere View in die Compose-Ebenen
 * ein (Überblendungen, Vollbildwechsel, darüberliegende Steuerelemente), anders als eine
 * SurfaceView, die ein Loch in das Fenster stanzt.
 */
@Composable
private fun VideoSurface(
    onAttach: (RenderTarget) -> Unit,
    onDetach: (RenderTarget) -> Unit,
    modifier: Modifier,
) {
    val attach by rememberUpdatedState(onAttach)
    val detach by rememberUpdatedState(onDetach)
    AndroidView(
        modifier = modifier.testTag("player_video"),
        factory = { context ->
            TextureView(context).apply {
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    private var surface: Surface? = null
                    private var target: RenderTarget? = null

                    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
                        val newSurface = Surface(texture)
                        val newTarget = object : RenderTarget {
                            override val handle: Any = newSurface
                        }
                        surface = newSurface
                        target = newTarget
                        attach(newTarget)
                    }

                    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) = Unit

                    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
                        target?.let(detach)
                        target = null
                        surface?.release()
                        surface = null
                        return true
                    }

                    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit
                }
            }
        },
    )
}

@Composable
private fun KeepScreenOn(enabled: Boolean) {
    val view = LocalView.current
    DisposableEffect(view, enabled) {
        view.keepScreenOn = enabled
        onDispose { view.keepScreenOn = false }
    }
}

/** Blendet System-Leisten im Vollbild aus und dreht bei Querformat-Videos ins Querformat. */
@Composable
private fun FullscreenSystemUi(enabled: Boolean, preferLandscape: Boolean) {
    val view = LocalView.current
    val activity = LocalContext.current.findActivity()
    DisposableEffect(enabled, preferLandscape, activity) {
        if (!enabled || activity == null) {
            onDispose { }
        } else {
            val controller = WindowCompat.getInsetsController(activity.window, view)
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
            val previousOrientation = activity.requestedOrientation
            if (preferLandscape) activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            onDispose {
                controller.show(WindowInsetsCompat.Type.systemBars())
                activity.requestedOrientation = previousOrientation
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
