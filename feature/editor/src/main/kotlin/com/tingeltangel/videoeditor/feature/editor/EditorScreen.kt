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
import com.tingeltangel.videoeditor.core.model.Project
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
    val onScrub: (Long) -> Unit,
    val onStepFrame: (Int) -> Unit,
    val onJumpToStart: () -> Unit,
    val onJumpToEnd: () -> Unit,
    val onZoom: (Float) -> Unit,
    val onSelectClip: (String?) -> Unit,
    val onToolClick: (EditorTool) -> Unit,
    val onCategoryClick: (ToolCategory) -> Unit,
    val onToggleSafeAreas: () -> Unit,
    val onToggleTrackMuted: (String) -> Unit,
    val onToggleTrackLocked: (String) -> Unit,
    val onToggleTrackVisible: (String) -> Unit,
)

@Composable
fun EditorScreen(
    viewModel: EditorViewModel,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val playback by viewModel.playback.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris: List<Uri> ->
        uris.forEach { uri ->
            // Dauerhafte Leseberechtigung, damit das Projekt nach einem Neustart weiter auf die Datei zugreifen kann.
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        viewModel.importMedia(uris.map { it.toString() })
    }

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
            onScrub = viewModel::scrubBy,
            onStepFrame = viewModel::stepFrame,
            onJumpToStart = viewModel::jumpToStart,
            onJumpToEnd = viewModel::jumpToEnd,
            onZoom = viewModel::zoomBy,
            onSelectClip = viewModel::selectClip,
            onToolClick = { tool ->
                if (tool == EditorTool.IMPORT) {
                    importLauncher.launch(arrayOf("video/*", "audio/*", "image/*"))
                } else {
                    viewModel.onToolSelected(tool)
                }
            },
            onCategoryClick = viewModel::selectCategory,
            onToggleSafeAreas = viewModel::toggleSafeAreas,
            onToggleTrackMuted = viewModel::toggleTrackMuted,
            onToggleTrackLocked = viewModel::toggleTrackLocked,
            onToggleTrackVisible = viewModel::toggleTrackVisible,
        )
    }

    EditorContent(
        state = state,
        playback = playback,
        actions = actions,
        snackbarHostState = snackbarHostState,
    )
}

/** Zustandslose Schnittoberfläche – wählt anhand der verfügbaren Fläche Hoch- oder Querformat. */
@Composable
fun EditorContent(
    state: EditorUiState,
    playback: PlaybackState,
    actions: EditorActions,
    snackbarHostState: SnackbarHostState,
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
                        LandscapeEditor(project, state, playback, actions)
                    } else {
                        PortraitEditor(project, state, playback, actions)
                    }
                }
            }
            if (state.isImporting) {
                LinearProgressIndicator(
                    color = VeColors.Accent,
                    trackColor = VeColors.SurfaceHigh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter),
                )
            }
        }
    }
}

/**
 * Hochformat: Viewer oben, Transport, Timeline, Werkzeugleiste unten (Daumen-Reichweite).
 */
@Composable
private fun PortraitEditor(project: Project, state: EditorUiState, playback: PlaybackState, actions: EditorActions) {
    Column(Modifier.fillMaxSize()) {
        EditorTopBar(project, state, actions, compact = false)
        PreviewPane(
            project = project,
            playback = playback,
            showSafeAreas = state.showSafeAreas,
            modifier = Modifier
                .fillMaxWidth()
                .weight(0.9f),
        )
        TransportBar(playback, project.settings.frameRate, state.showSafeAreas, actions, compact = false)
        HorizontalDivider(color = VeColors.Outline)
        TimelinePane(
            project = project,
            playback = playback,
            selectedClipId = state.selectedClipId,
            zoomDpPerSecond = state.zoomDpPerSecond,
            trackHeight = 44.dp,
            headerWidth = 84.dp,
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
private fun LandscapeEditor(project: Project, state: EditorUiState, playback: PlaybackState, actions: EditorActions) {
    Column(Modifier.fillMaxSize()) {
        EditorTopBar(project, state, actions, compact = true)
        Row(
            Modifier
                .fillMaxWidth()
                .weight(0.56f),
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
            zoomDpPerSecond = state.zoomDpPerSecond,
            trackHeight = 30.dp,
            headerWidth = 84.dp,
            actions = actions,
            modifier = Modifier
                .fillMaxWidth()
                .weight(0.44f),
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
