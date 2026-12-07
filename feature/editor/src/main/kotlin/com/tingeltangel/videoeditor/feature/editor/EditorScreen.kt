package com.tingeltangel.videoeditor.feature.editor

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tingeltangel.videoeditor.core.designsystem.EmptyState
import com.tingeltangel.videoeditor.core.designsystem.VeColors
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.asImageBitmap
import com.tingeltangel.videoeditor.core.model.MediaType
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.TrackType
import com.tingeltangel.videoeditor.feature.editor.timeline.FilmstripImage
import com.tingeltangel.videoeditor.feature.editor.timeline.TimelineMedia
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.tingeltangel.videoeditor.engine.api.PlaybackState
import kotlinx.coroutines.launch

/** Bündelt alle Benutzeraktionen der Schnittoberfläche, damit Teilkomponenten schlank bleiben. */
class EditorActions(
    val onBack: () -> Unit,
    val onOpenSettings: () -> Unit,
    val onExport: () -> Unit,
    val onUndo: () -> Unit,
    val onRedo: () -> Unit,
    val onTogglePlayback: () -> Unit,
    val onSeek: (Long) -> Unit,
    val onStepFrame: (Int) -> Unit,
    val onJumpToStart: () -> Unit,
    val onJumpToEnd: () -> Unit,
    val onSelectClip: (String?) -> Unit,
    val onMoveClip: (clipId: String, trackId: String, startUs: Long) -> Unit,
    val onToolClick: (EditorTool) -> Unit,
    val onCategoryClick: (ToolCategory) -> Unit,
    val onToggleSafeAreas: () -> Unit,
    val onToggleTrackMuted: (String) -> Unit,
    val onToggleTrackLocked: (String) -> Unit,
    val onToggleTrackVisible: (String) -> Unit,
    val onToggleTrackSolo: (String) -> Unit,
    val onSetTrackVolume: (trackId: String, volume: Float) -> Unit,
    val onAddTrack: (TrackType) -> Unit,
    val onRemoveTrack: (String) -> Unit,
)

@Composable
fun EditorScreen(
    viewModel: EditorViewModel,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenMediaPool: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val playback by viewModel.playback.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is EditorEvent.Message -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    launch { snackbarHostState.showSnackbar(event.text) }
                }
            }
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { viewModel.pause() }

    val actions = remember(viewModel) {
        EditorActions(
            onBack = onBack,
            onOpenSettings = onOpenSettings,
            onExport = viewModel::export,
            onUndo = viewModel::undo,
            onRedo = viewModel::redo,
            onTogglePlayback = viewModel::togglePlayback,
            onSeek = viewModel::seekTo,
            onStepFrame = viewModel::stepFrame,
            onJumpToStart = viewModel::jumpToStart,
            onJumpToEnd = viewModel::jumpToEnd,
            onSelectClip = viewModel::selectClip,
            onMoveClip = { clipId, trackId, startUs -> viewModel.moveClip(clipId, trackId, startUs) },
            onToolClick = { tool ->
                if (tool == EditorTool.MEDIA) onOpenMediaPool() else viewModel.onToolSelected(tool)
            },
            onCategoryClick = viewModel::selectCategory,
            onToggleSafeAreas = viewModel::toggleSafeAreas,
            onToggleTrackMuted = viewModel::toggleTrackMuted,
            onToggleTrackLocked = viewModel::toggleTrackLocked,
            onToggleTrackVisible = viewModel::toggleTrackVisible,
            onToggleTrackSolo = viewModel::toggleTrackSolo,
            onSetTrackVolume = viewModel::setTrackVolume,
            onAddTrack = viewModel::addTrack,
            onRemoveTrack = viewModel::removeTrack,
        )
    }

    // Filmstreifen und Wellenformen der verwendeten Medien im Hintergrund laden.
    val media = remember { TimelineMedia() }
    val project = state.project
    val usedAssets = remember(project?.timeline, project?.mediaPool) {
        val ids = project?.timeline?.tracks?.flatMap { track -> track.clips.map { it.assetId } }?.toSet().orEmpty()
        project?.mediaPool?.filter { it.id in ids }.orEmpty()
    }
    LaunchedEffect(usedAssets) {
        usedAssets.forEach { asset ->
            if (asset.type != MediaType.AUDIO && asset.id !in media.filmstrips) {
                launch {
                    val strip = viewModel.filmstrip(asset, FILMSTRIP_FRAMES, FILMSTRIP_HEIGHT_PX) ?: return@launch
                    val image = withContext(Dispatchers.IO) {
                        runCatching { BitmapFactory.decodeFile(strip.path)?.asImageBitmap() }.getOrNull()
                    } ?: return@launch
                    media.filmstrips[asset.id] = FilmstripImage(image, strip.frameCount, strip.frameWidth, strip.frameHeight)
                }
            }
            if ((asset.type == MediaType.AUDIO || asset.hasAudio) && asset.id !in media.waveforms) {
                launch { viewModel.waveform(asset)?.let { media.waveforms[asset.id] = it } }
            }
        }
    }

    EditorContent(
        state = state,
        playback = playback,
        actions = actions,
        snackbarHostState = snackbarHostState,
        media = media,
    )
}

private const val FILMSTRIP_FRAMES = 12
private const val FILMSTRIP_HEIGHT_PX = 120

/** Zustandslose Schnittoberfläche – wählt anhand der verfügbaren Fläche Hoch- oder Querformat. */
@Composable
fun EditorContent(
    state: EditorUiState,
    playback: PlaybackState,
    actions: EditorActions,
    snackbarHostState: SnackbarHostState,
    media: TimelineMedia,
) {
    Scaffold(
        containerColor = VeColors.Background,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            val project = state.project
            when {
                state.isLoading -> CircularProgressIndicator(color = VeColors.Accent, modifier = Modifier.align(Alignment.Center))
                project == null -> EmptyState(
                    icon = Icons.Rounded.ErrorOutline,
                    title = "Projekt nicht gefunden",
                    message = "Das Projekt wurde gelöscht oder konnte nicht geladen werden.",
                    modifier = Modifier.align(Alignment.Center),
                    action = { Button(onClick = actions.onBack) { Text("Zur Übersicht") } },
                )

                else -> BoxWithConstraints(Modifier.fillMaxSize()) {
                    if (maxWidth > maxHeight) {
                        LandscapeEditor(project, state, playback, actions, media)
                    } else {
                        PortraitEditor(project, state, playback, actions, media)
                    }
                }
            }
        }
    }
}

/**
 * Hochformat: Viewer oben, Transport, Timeline, Werkzeugleiste unten (Daumen-Reichweite).
 */
@Composable
private fun PortraitEditor(project: Project, state: EditorUiState, playback: PlaybackState, actions: EditorActions, media: TimelineMedia) {
    Column(Modifier.fillMaxSize()) {
        EditorTopBar(project, state, actions, compact = false)
        PreviewPane(
            project = project,
            playback = playback,
            showSafeAreas = state.showSafeAreas,
            media = media,
            modifier = Modifier
                .fillMaxWidth()
                .weight(0.75f),
        )
        TransportBar(playback, project.settings.frameRate, state.showSafeAreas, actions, compact = false)
        HorizontalDivider(color = VeColors.Outline)
        TimelinePane(
            project = project,
            playback = playback,
            selectedClipId = state.selectedClipId,
            media = media,
            metrics = TimelineMetrics.Portrait,
            actions = actions,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        )
        HorizontalDivider(color = VeColors.Outline)
        ToolPanelHorizontal(project, state, actions)
    }
}

/**
 * Querformat im Resolve-Stil: Viewer links oben, Inspector/Werkzeuge rechts, Timeline über die volle Breite.
 */
@Composable
private fun LandscapeEditor(project: Project, state: EditorUiState, playback: PlaybackState, actions: EditorActions, media: TimelineMedia) {
    Column(Modifier.fillMaxSize()) {
        EditorTopBar(project, state, actions, compact = true)
        Row(
            Modifier
                .fillMaxWidth()
                .weight(0.5f),
        ) {
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            ) {
                PreviewPane(
                    project = project,
                    playback = playback,
                    showSafeAreas = state.showSafeAreas,
                    media = media,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                )
                TransportBar(playback, project.settings.frameRate, state.showSafeAreas, actions, compact = true)
            }
            VerticalDivider(color = VeColors.Outline)
            ToolPanelVertical(
                project = project,
                state = state,
                actions = actions,
                modifier = Modifier
                    .width(264.dp)
                    .fillMaxHeight(),
            )
        }
        HorizontalDivider(color = VeColors.Outline)
        TimelinePane(
            project = project,
            playback = playback,
            selectedClipId = state.selectedClipId,
            media = media,
            metrics = TimelineMetrics.Landscape,
            actions = actions,
            modifier = Modifier
                .fillMaxWidth()
                .weight(0.5f),
        )
    }
}

@Composable
private fun EditorTopBar(project: Project, state: EditorUiState, actions: EditorActions, compact: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(if (compact) 44.dp else 52.dp)
            .background(VeColors.Background)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = actions.onBack) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Zurück")
        }
        Column(Modifier.weight(1f)) {
            Text(
                project.name,
                style = MaterialTheme.typography.titleSmall,
                color = VeColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                project.settings.summary,
                style = MaterialTheme.typography.labelSmall,
                color = VeColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = actions.onUndo, enabled = state.canUndo) {
            Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Rückgängig")
        }
        IconButton(onClick = actions.onRedo, enabled = state.canRedo) {
            Icon(Icons.AutoMirrored.Rounded.Redo, contentDescription = "Wiederholen")
        }
        IconButton(onClick = actions.onOpenSettings) {
            Icon(Icons.Rounded.Settings, contentDescription = "Projekteinstellungen")
        }
        Button(
            onClick = actions.onExport,
            contentPadding = PaddingValues(horizontal = 14.dp),
            shape = MaterialTheme.shapes.small,
            modifier = Modifier
                .padding(start = 4.dp, end = 8.dp)
                .height(34.dp),
        ) {
            Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Export", style = MaterialTheme.typography.labelLarge)
        }
    }
}
