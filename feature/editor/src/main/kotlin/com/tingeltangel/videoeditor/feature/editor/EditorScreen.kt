package com.tingeltangel.videoeditor.feature.editor

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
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
import androidx.compose.runtime.CompositionLocalProvider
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
import com.tingeltangel.videoeditor.core.model.EffectPreset
import com.tingeltangel.videoeditor.core.model.EffectTargets
import com.tingeltangel.videoeditor.core.model.EffectType
import com.tingeltangel.videoeditor.core.model.EqBand
import com.tingeltangel.videoeditor.core.model.MediaType
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.TrackType
import com.tingeltangel.videoeditor.core.model.TrimEdge
import com.tingeltangel.videoeditor.feature.editor.timeline.FilmstripImage
import com.tingeltangel.videoeditor.feature.editor.timeline.TimelineMedia
import com.tingeltangel.videoeditor.feature.editor.timeline.TimelineViewport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.tingeltangel.videoeditor.engine.api.PlaybackState
import kotlinx.coroutines.launch

/**
 * Bündelt alle Benutzeraktionen der Schnittoberfläche, damit Teilkomponenten schlank bleiben.
 * Alle Aktionen haben leere Vorgaben (praktisch für Vorschauen und Screenshot-Tests).
 */
class EditorActions(
    val onBack: () -> Unit = {},
    val onOpenSettings: () -> Unit = {},
    val onExport: () -> Unit = {},
    val onUndo: () -> Unit = {},
    val onRedo: () -> Unit = {},
    val onTogglePlayback: () -> Unit = {},
    val onSeek: (Long) -> Unit = {},
    val onStepFrame: (Int) -> Unit = {},
    val onJumpToStart: () -> Unit = {},
    val onJumpToEnd: () -> Unit = {},
    /** Tippen auf einen Clip bzw. ins Leere (null). */
    val onTapClip: (String?) -> Unit = {},
    /** Langes Drücken auf einen Clip: wählt ihn aus und liefert die zu bewegenden Clips. */
    val onBeginDrag: (String) -> Set<String> = { setOf(it) },
    /** Clips, die eine Trim-Geste am Clip mitnimmt. */
    val onTrimGroup: (String) -> Set<String> = { setOf(it) },
    val onMoveClips: (clipIds: Set<String>, deltaUs: Long, trackShift: Int, shiftType: TrackType?) -> Unit = { _, _, _, _ -> },
    val onTrimClips: (clipIds: Set<String>, edge: TrimEdge, deltaUs: Long) -> Unit = { _, _, _ -> },
    val onToggleMultiSelect: () -> Unit = {},
    val onToggleSnapping: () -> Unit = {},
    val onToggleLinkedSelection: () -> Unit = {},
    val onSelectAll: () -> Unit = {},
    val onClearSelection: () -> Unit = {},
    val onToolClick: (EditorTool) -> Unit = {},
    val onCategoryClick: (ToolCategory) -> Unit = {},
    val onToggleSafeAreas: () -> Unit = {},
    val onToggleTrackMuted: (String) -> Unit = {},
    val onToggleTrackLocked: (String) -> Unit = {},
    val onToggleTrackVisible: (String) -> Unit = {},
    val onToggleTrackSolo: (String) -> Unit = {},
    val onSetTrackVolume: (trackId: String, volume: Float) -> Unit = { _, _ -> },
    val onAddTrack: (TrackType) -> Unit = {},
    val onRemoveTrack: (String) -> Unit = {},
    /** Einzelspur-Ansicht öffnen, verlassen und Spur wechseln. */
    val onFocusTrack: (String) -> Unit = {},
    val onExitFocus: () -> Unit = {},
    val onFocusStep: (Int) -> Unit = {},
    /** Auswahl um n Bilder verschieben. */
    val onNudge: (Int) -> Unit = {},
    // Audio
    val onSetClipGain: (Float) -> Unit = {},
    val onSetFadeIn: (Long) -> Unit = {},
    val onSetFadeOut: (Long) -> Unit = {},
    val onSetFades: (clipIds: Set<String>, fadeInUs: Long?, fadeOutUs: Long?) -> Unit = { _, _, _ -> },
    val onAddKeyframe: () -> Unit = {},
    val onRemoveKeyframe: () -> Unit = {},
    val onSetKeyframeGain: (Float) -> Unit = {},
    val onJumpKeyframe: (Int) -> Unit = {},
    val onSetTrackPan: (trackId: String, pan: Float) -> Unit = { _, _ -> },
    val onSetMasterGain: (Float) -> Unit = {},
    val onToggleMasterMute: () -> Unit = {},
    val onToggleLimiter: () -> Unit = {},
    val onShowAudioTab: (AudioTab) -> Unit = {},
    val onSelectEffectTarget: (String) -> Unit = {},
    val onOpenEffect: (target: String, effectId: String) -> Unit = { _, _ -> },
    val onCloseEffect: () -> Unit = {},
    val onAddEffect: (target: String, EffectType) -> Unit = { _, _ -> },
    val onRemoveEffect: (target: String, effectId: String) -> Unit = { _, _ -> },
    val onMoveEffect: (target: String, effectId: String, delta: Int) -> Unit = { _, _, _ -> },
    val onToggleEffect: (target: String, effectId: String) -> Unit = { _, _ -> },
    val onSetEffectParam: (target: String, effectId: String, key: String, value: Float) -> Unit = { _, _, _, _ -> },
    val onSetEqBand: (target: String, effectId: String, index: Int, band: EqBand) -> Unit = { _, _, _, _ -> },
    val onApplyPreset: (target: String, effectId: String, EffectPreset) -> Unit = { _, _, _ -> },
    val onSavePreset: (target: String, effectId: String, name: String) -> Unit = { _, _, _ -> },
    val onDeletePreset: (EffectPreset) -> Unit = {},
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
    val audioFeeds = remember(viewModel) { AudioFeeds(viewModel.mixerMeters, viewModel.audioStatus) }

    // System-Zurück (Taste oder Wischgeste vom Rand) verlässt zuerst die Einzelspur-Ansicht.
    BackHandler(enabled = state.focusedTrackId != null) { viewModel.exitFocus() }
    BackHandler(enabled = state.openEffectId != null) { viewModel.closeEffect() }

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
            onTapClip = viewModel::tapClip,
            onBeginDrag = viewModel::beginDrag,
            onTrimGroup = viewModel::trimGroup,
            onMoveClips = { ids, delta, shift, type -> viewModel.moveClips(ids, delta, shift, type) },
            onTrimClips = { ids, edge, delta -> viewModel.trimClips(ids, edge, delta) },
            onToggleMultiSelect = viewModel::toggleMultiSelect,
            onToggleSnapping = viewModel::toggleSnapping,
            onToggleLinkedSelection = viewModel::toggleLinkedSelection,
            onSelectAll = viewModel::selectAll,
            onClearSelection = viewModel::clearSelection,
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
            onFocusTrack = viewModel::focusTrack,
            onExitFocus = viewModel::exitFocus,
            onFocusStep = viewModel::focusStep,
            onNudge = viewModel::nudgeSelection,
            onSetClipGain = viewModel::setClipGain,
            onSetFadeIn = viewModel::setFadeIn,
            onSetFadeOut = viewModel::setFadeOut,
            onSetFades = { ids, fadeIn, fadeOut -> viewModel.setFades(ids, fadeIn, fadeOut) },
            onAddKeyframe = viewModel::addKeyframe,
            onRemoveKeyframe = viewModel::removeKeyframe,
            onSetKeyframeGain = viewModel::setKeyframeGain,
            onJumpKeyframe = viewModel::jumpKeyframe,
            onSetTrackPan = viewModel::setTrackPan,
            onSetMasterGain = viewModel::setMasterGain,
            onToggleMasterMute = viewModel::toggleMasterMute,
            onToggleLimiter = viewModel::toggleLimiter,
            onShowAudioTab = viewModel::showAudioTab,
            onSelectEffectTarget = viewModel::selectEffectTarget,
            onOpenEffect = viewModel::openEffect,
            onCloseEffect = viewModel::closeEffect,
            onAddEffect = viewModel::addEffect,
            onRemoveEffect = viewModel::removeEffect,
            onMoveEffect = viewModel::moveEffect,
            onToggleEffect = viewModel::toggleEffect,
            onSetEffectParam = viewModel::setEffectParam,
            onSetEqBand = viewModel::setEqBand,
            onApplyPreset = viewModel::applyPreset,
            onSavePreset = viewModel::savePreset,
            onDeletePreset = viewModel::deletePreset,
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
        audio = audioFeeds,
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
    audio: AudioFeeds = AudioFeeds.Idle,
) {
    CompositionLocalProvider(LocalAudioFeeds provides audio) {
        EditorScaffold(state, playback, actions, snackbarHostState, media)
    }
}

@Composable
private fun EditorScaffold(
    state: EditorUiState,
    playback: PlaybackState,
    actions: EditorActions,
    snackbarHostState: SnackbarHostState,
    media: TimelineMedia,
) {
    Scaffold(
        containerColor = VeColors.Background,
        contentWindowInsets = WindowInsets.safeDrawing,
    ) { padding ->
        // Bildlauf und Zoom beider Ansichten überleben den Wechsel Übersicht ↔ Einzelspur.
        val overviewViewport = rememberTimelineViewport()
        val focusViewport = rememberTimelineViewport()
        val viewports = remember(overviewViewport, focusViewport) { TimelineViewports(overviewViewport, focusViewport) }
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
                        LandscapeEditor(project, state, playback, actions, media, viewports)
                    } else {
                        PortraitEditor(project, state, playback, actions, media, viewports)
                    }
                }
            }
            // Meldungen oben unter der Kopfzeile: Werkzeuge und Timeline (Daumenbereich) bleiben frei.
            SnackbarHost(
                snackbarHostState,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 48.dp),
            )
        }
    }
}

/**
 * Hochformat: Viewer oben, Transport, Timeline, Werkzeugleiste unten (Daumen-Reichweite).
 */
@Composable
private fun PortraitEditor(
    project: Project,
    state: EditorUiState,
    playback: PlaybackState,
    actions: EditorActions,
    media: TimelineMedia,
    viewports: TimelineViewports,
) {
    val focused = state.focusedTrackId?.let { project.timeline.track(it) }
    val effect = state.openEffect
    Column(Modifier.fillMaxSize()) {
        EditorTopBar(project, state, actions, compact = false)
        PreviewPane(
            project = project,
            playback = playback,
            showSafeAreas = state.showSafeAreas,
            media = media,
            modifier = Modifier
                .fillMaxWidth()
                .weight(if (focused != null || effect != null) 0.5f else 0.75f),
        )
        TransportBar(playback, project.settings.frameRate, state.showSafeAreas, actions, compact = false)
        HorizontalDivider(color = VeColors.Outline)
        if (effect != null) {
            EffectEditorPane(
                project = project,
                target = state.resolvedEffectTarget ?: EffectTargets.MASTER,
                effect = effect,
                userPresets = state.userPresets,
                actions = actions,
                compact = false,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            )
        } else if (focused != null) {
            FocusTrackPane(
                project = project,
                track = focused,
                playback = playback,
                state = state,
                media = media,
                actions = actions,
                viewport = viewports.focus,
                overviewViewport = viewports.overview,
                compact = false,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            )
        } else {
            TimelinePane(
                project = project,
                playback = playback,
                state = state,
                media = media,
                metrics = TimelineMetrics.Portrait,
                actions = actions,
                viewport = viewports.overview,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            )
        }
        HorizontalDivider(color = VeColors.Outline)
        ToolPanelHorizontal(project, state, playback, actions)
    }
}

/**
 * Querformat im Resolve-Stil: Viewer links oben, Inspector/Werkzeuge rechts, Timeline über die volle Breite.
 */
@Composable
private fun LandscapeEditor(
    project: Project,
    state: EditorUiState,
    playback: PlaybackState,
    actions: EditorActions,
    media: TimelineMedia,
    viewports: TimelineViewports,
) {
    val focused = state.focusedTrackId?.let { project.timeline.track(it) }
    val effect = state.openEffect
    Column(Modifier.fillMaxSize()) {
        EditorTopBar(project, state, actions, compact = true)
        Row(
            Modifier
                .fillMaxWidth()
                .weight(if (effect != null) 0.38f else if (focused != null) 0.3f else 0.5f),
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
                playback = playback,
                actions = actions,
                modifier = Modifier
                    .width(264.dp)
                    .fillMaxHeight(),
            )
        }
        HorizontalDivider(color = VeColors.Outline)
        if (effect != null) {
            EffectEditorPane(
                project = project,
                target = state.resolvedEffectTarget ?: EffectTargets.MASTER,
                effect = effect,
                userPresets = state.userPresets,
                actions = actions,
                compact = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(0.62f),
            )
        } else if (focused != null) {
            FocusTrackPane(
                project = project,
                track = focused,
                playback = playback,
                state = state,
                media = media,
                actions = actions,
                viewport = viewports.focus,
                overviewViewport = viewports.overview,
                compact = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(0.7f),
            )
        } else {
            TimelinePane(
                project = project,
                playback = playback,
                state = state,
                media = media,
                metrics = TimelineMetrics.Landscape,
                actions = actions,
                viewport = viewports.overview,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(0.5f),
            )
        }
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

/** Bildlauf/Zoom der Übersicht und der Einzelspur-Ansicht. */
class TimelineViewports(val overview: TimelineViewport, val focus: TimelineViewport)
