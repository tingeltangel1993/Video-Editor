package com.tingeltangel.videoeditor.feature.editor

import android.app.Activity
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.movableContentOf
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import android.content.Intent
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Dialog
import android.os.Build
import android.content.pm.PackageManager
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.layout.Arrangement
import com.tingeltangel.videoeditor.core.designsystem.rememberMediaImportLauncher
import com.tingeltangel.videoeditor.core.model.MediaAsset
import kotlinx.coroutines.delay
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tingeltangel.videoeditor.core.designsystem.EmptyState
import com.tingeltangel.videoeditor.core.designsystem.VeColors
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.asImageBitmap
import android.content.Context
import android.graphics.SurfaceTexture
import android.provider.OpenableColumns
import android.view.Surface
import android.view.TextureView
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.viewinterop.AndroidView
import com.tingeltangel.videoeditor.core.data.LutInfo
import com.tingeltangel.videoeditor.core.model.ColorParam
import com.tingeltangel.videoeditor.core.model.CurveChannel
import com.tingeltangel.videoeditor.core.model.CurvePoint
import com.tingeltangel.videoeditor.core.model.LookSection
import com.tingeltangel.videoeditor.core.model.TransformParam
import com.tingeltangel.videoeditor.core.model.TransitionEdge
import com.tingeltangel.videoeditor.core.model.TransitionRef
import com.tingeltangel.videoeditor.core.model.Easing
import com.tingeltangel.videoeditor.core.model.KeyframeRef
import com.tingeltangel.videoeditor.core.model.TransitionType
import com.tingeltangel.videoeditor.core.model.VideoEffectType
import com.tingeltangel.videoeditor.core.model.Wheel
import com.tingeltangel.videoeditor.core.model.WheelValue
import com.tingeltangel.videoeditor.engine.api.RenderTarget
import com.tingeltangel.videoeditor.engine.api.video.VideoPreviewStats
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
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
    /** Vollbild-Schnittmodus (true = aus dem Hochformat, Querformat erzwingen). */
    val onEnterFullscreen: (Boolean) -> Unit = {},
    val onExitFullscreen: () -> Unit = {},
    val onPortraitShown: () -> Unit = {},
    /** Vollbild-Wiedergabe des bearbeiteten Videos öffnen bzw. schließen. */
    val onOpenPlayer: () -> Unit = {},
    val onClosePlayer: () -> Unit = {},
    /** Wiedergabe anhalten und den Abspielkopf auf den Anfang des gezeigten Bildes setzen. */
    val onPauseOnFrame: () -> Unit = {},
    /** Vollbild: Wiedergabe starten bzw. auf einem Bild anhalten (Zustand der Engine beim Tippen). */
    val onPlayPauseOnFrame: () -> Unit = {},
    /** Vollbild „−“/„+“: anhalten (Wiedergabe lief, false) oder ein Bild weiter (true). */
    val onStepOrPause: (Int) -> Boolean = { false },
    // SFX-Bibliothek
    val onToggleSfxPreview: (String) -> Unit = {},
    val onAddSfx: (effectId: String, trackId: String, atUs: Long) -> Unit = { _, _, _ -> },
    val onSfxDropMissed: () -> Unit = {},
    val onSfxQuery: (String) -> Unit = {},
    val onSfxCategory: (String?) -> Unit = {},
    val onOpenSfxLibrary: () -> Unit = {},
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
    /** Eintrag der kontextabhängigen Werkzeugleiste. */
    val onToolbar: (ToolbarItem) -> Unit = {},
    val onSpeed: (Float) -> Unit = {},
    val onPreservePitch: (Boolean) -> Unit = {},
    /** KI-Zwischenbilder für die Auswahl ein/aus. */
    val onInterpolation: (Boolean) -> Unit = {},
    /** Zustand der Bildinterpolation (Rechenwerk, Vorschau-Fortschritt). */
    val interpolationStatus: kotlinx.coroutines.flow.StateFlow<com.tingeltangel.videoeditor.engine.api.video.InterpolationStatus> =
        kotlinx.coroutines.flow.MutableStateFlow(com.tingeltangel.videoeditor.engine.api.video.InterpolationStatus()),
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
    val onShowColorTab: (ColorTab) -> Unit = {},
    val onShowFxTab: (FxTab) -> Unit = {},
    val onSetColor: (ColorParam, Float) -> Unit = { _, _ -> },
    val onSetTransform: (TransformParam, Float) -> Unit = { _, _ -> },
    val onSetWheel: (Wheel, WheelValue) -> Unit = { _, _ -> },
    val onSetCurve: (CurveChannel, List<CurvePoint>) -> Unit = { _, _ -> },
    val onSelectLut: (LutInfo?) -> Unit = {},
    val onSetLutIntensity: (Float) -> Unit = {},
    val onImportLut: () -> Unit = {},
    val onDeleteLut: (LutInfo) -> Unit = {},
    val onAddVideoEffect: (VideoEffectType) -> Unit = {},
    val onRemoveVideoEffect: (String) -> Unit = {},
    val onMoveVideoEffect: (String, Int) -> Unit = { _, _ -> },
    val onToggleVideoEffect: (String) -> Unit = {},
    val onSetVideoEffectParam: (effectId: String, key: String, value: Float) -> Unit = { _, _, _ -> },
    val onResetLook: (LookSection) -> Unit = {},
    val onCopyLook: () -> Unit = {},
    val onPasteLook: () -> Unit = {},
    val onSelectTransition: (TransitionRef?) -> Unit = {},
    val onApplyTransition: (TransitionType, TransitionEdge) -> Unit = { _, _ -> },
    val onSetTransitionDuration: (TransitionRef, Long) -> Unit = { _, _ -> },
    val onSetTransitionParam: (TransitionRef, String, Float) -> Unit = { _, _, _ -> },
    val onRemoveTransition: (TransitionRef) -> Unit = {},
    val onApplyTransitionToAll: (TransitionRef) -> Unit = {},
    // Keyframes
    val onSelectKeyframeLane: (LaneKey) -> Unit = {},
    val onSelectKeyframe: (KeyframeRef?, Boolean) -> Unit = { _, _ -> },
    val onToggleKeyframe: (LaneKey?) -> Unit = {},
    val onSetKeyframedValue: (LaneKey, Float, Float?) -> Unit = { _, _, _ -> },
    val onBeginKeyframeDrag: (KeyframeRef) -> Unit = {},
    val onDragKeyframes: (Long) -> Unit = {},
    val onEndKeyframeDrag: () -> Unit = {},
    val onSetKeyframeValue: (KeyframeRef, Float) -> Unit = { _, _ -> },
    val onSetKeyframeEasing: (Easing) -> Unit = {},
    val onDeleteKeyframes: () -> Unit = {},
    val onCopyKeyframes: () -> Unit = {},
    val onPasteKeyframes: () -> Unit = {},
    val onJumpToAnyKeyframe: (Int) -> Unit = {},
    // Vorschau-Editor (Großansicht für Farbe und Effekte)
    val onEditVideoEffect: (String) -> Unit = {},
    val onStudioTab: (StudioTab) -> Unit = {},
    val onStudioView: (CompareView) -> Unit = {},
    val onStudioSplit: (Float) -> Unit = {},
    val onStudioSolo: () -> Unit = {},
    val onStudioStep: (Int) -> Unit = {},
    val onStudioExpandEffect: (String?) -> Unit = {},
    val onStudioApply: () -> Unit = {},
    val onStudioCancel: () -> Unit = {},
    val onStudioDismissConfirm: () -> Unit = {},
    /** Regler losgelassen (Vorschau wieder in voller Qualität). */
    val onLookInteractionEnd: () -> Unit = {},
    // Speichern und Medien
    val onSave: () -> Unit = {},
    /** Speicher-Animation abgeschlossen. */
    val onSaveFeedbackShown: (Long) -> Unit = {},
    val onShowMissingMedia: (Boolean) -> Unit = {},
    val onRelinkMedia: (MediaAsset) -> Unit = {},
    /** Zoom (Pixel je Sekunde) und linker Rand (µs) der Timeline – für die gespeicherte Ansicht. */
    val onViewportChanged: (Float, Long) -> Unit = { _, _ -> },
    /** Texte und Untertitel. */
    val text: TextActions = TextActions(),
    /** Masken des ausgewählten Clips. */
    val mask: MaskActions = MaskActions(),
    /** Stabilisierung, Motion Tracking, Kopplung. */
    val motion: MotionActions = MotionActions(),
    /** Automatisches Ausschneiden (KI-Freistellung). */
    val cutout: CutoutActions = CutoutActions(),
)

@Composable
fun EditorScreen(
    viewModel: EditorViewModel,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenMediaPool: () -> Unit,
    onOpenSfxLibrary: () -> Unit = {},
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

    // In den Hintergrund: anhalten und den aktuellen Stand sofort sichern; zurück: Medien erneut prüfen
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
        viewModel.pause()
        viewModel.flushSave()
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.checkMedia() }
    // Fehlende Datei neu zuordnen: Dateiauswahl mit dauerhafter Freigabe
    var relinkTarget by remember { mutableStateOf<MediaAsset?>(null) }
    val relinkPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val target = relinkTarget
        relinkTarget = null
        if (uri != null && target != null) viewModel.relinkMedia(target.id, uri.toString())
    }
    // Medien ins geöffnete Projekt: Galerie, Fotoauswahl oder Dateien
    val importLauncher = rememberMediaImportLauncher { uris -> viewModel.importMedia(uris.map { it.toString() }) }
    val audioFeeds = remember(viewModel) { AudioFeeds(viewModel.mixerMeters, viewModel.audioStatus) }
    val sfxFeeds = remember(viewModel) { SfxFeeds(viewModel.sfxLibrary, viewModel.sfxWaveforms, viewModel.sfxPreviewState) }

    // .cube-Datei über den Dateimanager wählen, Text lesen und importieren
    val context = LocalContext.current
    val lutScope = rememberCoroutineScope()
    val lutPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) lutScope.launch {
            val file = withContext(Dispatchers.IO) { readTextDocument(context, uri) }
            if (file == null) viewModel.reportMessage("Datei konnte nicht gelesen werden") else viewModel.importLut(file.first, file.second)
        }
    }
    // Schrift (TTF/OTF), SRT-Datei und Sprachmodell vom Gerät wählen
    val fontPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) viewModel.importFont(uri.toString()) }
    val srtPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) viewModel.importSrt(uri.toString()) }
    val modelPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) viewModel.importSpeechModel(uri.toString()) }
    val videoSurface: @Composable (Modifier) -> Unit = { modifier -> VideoSurface(viewModel, modifier) }

    // System-Zurück (Taste oder Wischgeste vom Rand) verlässt zuerst die Einzelspur-Ansicht.
    // Maskenbearbeitung mit unbestätigten Änderungen: Zurück fragt nach (verwerfen oder weiter bearbeiten)
    BackHandler(enabled = state.maskEdit?.dirty == true && state.panelCategory == ToolCategory.MASK) {
        viewModel.requestMaskLeave { viewModel.selectCategory(ToolCategory.EDIT) }
    }
    BackHandler(enabled = state.focusedTrackId != null) { viewModel.exitFocus() }
    BackHandler(enabled = state.openEffectId != null) { viewModel.closeEffect() }
    // Zuletzt angemeldet = Vorrang: im Vorschau-Editor fragt Zurück bei offenen Änderungen nach
    BackHandler(enabled = state.studio != null) { viewModel.requestStudioClose() }
    // Zuletzt angemeldet = Vorrang: Zurück schließt zuerst die Vollbild-Wiedergabe (der Editor darunter ruht)
    BackHandler(enabled = state.playerFullscreen) { viewModel.closePlayer() }

    val actions = remember(viewModel) {
        EditorActions(
            // Editor verlassen: unbestätigte Masken erst nachfragen
            onBack = { viewModel.requestMaskLeave(onBack) },
            onOpenSettings = onOpenSettings,
            onExport = viewModel::export,
            onUndo = viewModel::undo,
            onRedo = viewModel::redo,
            onTogglePlayback = viewModel::togglePlayback,
            onSeek = viewModel::seekTo,
            onStepFrame = viewModel::stepFrame,
            onJumpToStart = viewModel::jumpToStart,
            onJumpToEnd = viewModel::jumpToEnd,
            onEnterFullscreen = viewModel::enterFullscreen,
            onExitFullscreen = viewModel::exitFullscreen,
            onPortraitShown = viewModel::onPortraitShown,
            onOpenPlayer = viewModel::openPlayer,
            onClosePlayer = viewModel::closePlayer,
            onPauseOnFrame = viewModel::pauseOnFrame,
            onPlayPauseOnFrame = viewModel::playPauseOnFrame,
            onStepOrPause = viewModel::stepOrPause,
            onToggleSfxPreview = viewModel::toggleSfxPreview,
            onAddSfx = { id, track, at -> viewModel.addSfx(id, track, at) },
            onSfxDropMissed = viewModel::sfxDropMissed,
            onSfxQuery = viewModel::setSfxQuery,
            onSfxCategory = viewModel::setSfxCategory,
            onOpenSfxLibrary = onOpenSfxLibrary,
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
                when (tool) {
                    EditorTool.MEDIA -> onOpenMediaPool()
                    EditorTool.IMPORT -> importLauncher.open()
                    else -> viewModel.onToolSelected(tool)
                }
            },
            onCategoryClick = viewModel::selectCategory,
            onToolbar = { item ->
                when (item) {
                    ToolbarItem.MEDIA -> onOpenMediaPool()
                    ToolbarItem.IMPORT -> importLauncher.open()
                    else -> viewModel.onToolbar(item)
                }
            },
            onSpeed = viewModel::setSpeed,
            onPreservePitch = viewModel::setPreservePitch,
            onInterpolation = viewModel::setInterpolation,
            interpolationStatus = viewModel.interpolationStatus,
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
            onShowColorTab = viewModel::showColorTab,
            onShowFxTab = viewModel::showFxTab,
            onSetColor = viewModel::setColor,
            onSetTransform = viewModel::setTransform,
            onSetWheel = viewModel::setWheel,
            onSetCurve = viewModel::setCurve,
            onSelectLut = viewModel::selectLut,
            onSetLutIntensity = viewModel::setLutIntensity,
            onImportLut = { lutPicker.launch(arrayOf("*/*")) },
            onDeleteLut = viewModel::deleteLut,
            onAddVideoEffect = viewModel::addVideoEffect,
            onRemoveVideoEffect = viewModel::removeVideoEffect,
            onMoveVideoEffect = viewModel::moveVideoEffect,
            onToggleVideoEffect = viewModel::toggleVideoEffect,
            onSetVideoEffectParam = viewModel::setVideoEffectParam,
            onResetLook = viewModel::resetLook,
            onCopyLook = viewModel::copyLook,
            onPasteLook = viewModel::pasteLook,
            onSelectTransition = viewModel::selectTransition,
            onApplyTransition = viewModel::applyTransition,
            onSetTransitionDuration = viewModel::setTransitionDuration,
            onSetTransitionParam = viewModel::setTransitionParam,
            onRemoveTransition = viewModel::removeTransition,
            onApplyTransitionToAll = viewModel::applyTransitionToAllCuts,
            onSelectKeyframeLane = viewModel::selectKeyframeLane,
            onSelectKeyframe = viewModel::selectKeyframe,
            onToggleKeyframe = viewModel::toggleKeyframe,
            onSetKeyframedValue = viewModel::setKeyframedValue,
            onBeginKeyframeDrag = viewModel::beginKeyframeDrag,
            onDragKeyframes = viewModel::dragKeyframes,
            onEndKeyframeDrag = viewModel::endKeyframeDrag,
            onSetKeyframeValue = viewModel::setKeyframeValue,
            onSetKeyframeEasing = viewModel::setKeyframeEasing,
            onDeleteKeyframes = viewModel::deleteKeyframes,
            onCopyKeyframes = viewModel::copyKeyframes,
            onPasteKeyframes = viewModel::pasteKeyframes,
            onJumpToAnyKeyframe = viewModel::jumpToAnyKeyframe,
            onEditVideoEffect = viewModel::editVideoEffect,
            onStudioTab = viewModel::setStudioTab,
            onStudioView = viewModel::setStudioView,
            onStudioSplit = viewModel::setStudioSplit,
            onStudioSolo = viewModel::toggleStudioSolo,
            onStudioStep = viewModel::studioStep,
            onStudioExpandEffect = viewModel::setStudioExpandedEffect,
            onStudioApply = { viewModel.finishStudio(apply = true) },
            onStudioCancel = { viewModel.finishStudio(apply = false) },
            onStudioDismissConfirm = viewModel::dismissStudioConfirm,
            onLookInteractionEnd = viewModel::endLookInteraction,
            onSave = viewModel::saveNow,
            onSaveFeedbackShown = viewModel::saveFeedbackShown,
            onShowMissingMedia = viewModel::showMissingMedia,
            onRelinkMedia = { asset ->
                relinkTarget = asset
                relinkPicker.launch(
                    arrayOf(
                        when (asset.type) {
                            MediaType.VIDEO -> "video/*"
                            MediaType.IMAGE -> "image/*"
                            MediaType.AUDIO -> "audio/*"
                            MediaType.TEXT -> "*/*"
                        },
                    ),
                )
            },
            onViewportChanged = viewModel::reportViewport,
            text = TextActions(
                onAddText = viewModel::addText,
                onSetText = viewModel::setTextContent,
                onStyle = viewModel::updateTextStyle,
                onAnimation = viewModel::setTextAnimation,
                onTransform = viewModel::setTextTransform,
                onToggleKeyframe = viewModel::toggleTextKeyframe,
                onMoveBy = viewModel::moveTextBy,
                onScaleBy = viewModel::scaleTextBy,
                onTab = viewModel::showTextTab,
                onImportFont = { fontPicker.launch(arrayOf("font/ttf", "font/otf", "font/sfnt", "application/x-font-ttf", "application/x-font-otf", "application/vnd.ms-opentype", "application/octet-stream", "*/*")) },
                onDeleteFont = viewModel::deleteFont,
                onAddSubtitle = viewModel::addSubtitle,
                onOpenSubtitle = viewModel::openSubtitleDialog,
                onCloseSubtitle = viewModel::closeSubtitleDialog,
                onSubtitleText = viewModel::setSubtitleText,
                onSubtitleTimes = viewModel::setSubtitleTimes,
                onShiftSubtitle = viewModel::shiftSubtitle,
                onSplitSubtitle = viewModel::splitSubtitle,
                onMergeNext = viewModel::mergeSubtitleWithNext,
                onMergeSelected = viewModel::mergeSelectedSubtitles,
                onDeleteSubtitle = viewModel::deleteSubtitle,
                onUseGlobal = viewModel::setSubtitleUseGlobal,
                onResetAllToGlobal = viewModel::resetAllSubtitlesToGlobal,
                onGlobalStyleOpen = viewModel::openGlobalSubtitleStyle,
                onGlobalStyle = viewModel::updateGlobalSubtitleStyle,
                onImportSrt = { srtPicker.launch(arrayOf("application/x-subrip", "text/plain", "text/*", "application/octet-stream", "*/*")) },
                onExportSrt = viewModel::exportSrt,
                onAutoOpen = viewModel::openAutoSubtitles,
                onDownloadModel = viewModel::downloadSpeechModel,
                onCancelDownload = viewModel::cancelModelDownload,
                onImportModel = { modelPicker.launch(arrayOf("application/octet-stream", "*/*")) },
                onDeleteModel = viewModel::deleteSpeechModel,
                onStartTranscription = viewModel::startTranscription,
                onCancelTranscription = viewModel::cancelTranscription,
            ),
            mask = MaskActions(
                onAdd = viewModel::addMask,
                onSelect = viewModel::selectMask,
                onEdit = viewModel::editMask,
                onToggleKeyframe = viewModel::toggleMaskKeyframe,
                onDuplicate = viewModel::duplicateMask,
                onDelete = viewModel::deleteMask,
                onMove = viewModel::moveMask,
                onInsertPoint = viewModel::insertMaskPoint,
                onRemovePoint = viewModel::removeMaskPoint,
                onTogglePointSmooth = viewModel::toggleMaskPointSmooth,
                onResetShape = viewModel::resetMaskShape,
                onSelectPoint = viewModel::selectMaskPoint,
                onTool = viewModel::setMaskTool,
                onTab = viewModel::setMaskTab,
                onBrushRadius = viewModel::setBrushRadius,
                onStroke = viewModel::addMaskStroke,
                onUndoStroke = viewModel::undoMaskStroke,
                onClearStrokes = viewModel::clearMaskStrokes,
                onOccluder = viewModel::setMaskOccluder,
                onTrack = viewModel::setMaskTrack,
                onSeekAnchor = viewModel::seekToMaskAnchor,
                onTogglePreview = viewModel::toggleMaskPreview,
                onConfirm = viewModel::confirmMaskEdit,
                onCancel = viewModel::cancelMaskEdit,
                onLeaveContinue = viewModel::continueMaskEdit,
                onLeaveDiscard = viewModel::cancelMaskEdit,
                onLeaveApply = viewModel::confirmMaskEdit,
            ),
            motion = MotionActions(
                state = viewModel.motionState,
                onStabilization = { coalesce, change -> viewModel.setStabilization(coalesce, change) },
                onAnalyze = viewModel::analyzeStabilization,
                onRemoveStabilization = viewModel::removeStabilization,
                onCompare = viewModel::setStabCompare,
                onAddTrack = viewModel::addTrack,
                onSelectTrack = viewModel::selectTrack,
                onTrackQuad = viewModel::setTrackQuad,
                onTrack = viewModel::startTracking,
                onStop = viewModel::stopTracking,
                onResume = viewModel::resumeTracking,
                onReset = viewModel::resetTrack,
                onDuplicateTrack = viewModel::duplicateTrack,
                onDeleteTrack = viewModel::deleteTrack,
                onSearchRadius = viewModel::setTrackSearchRadius,
                onLink = viewModel::linkToTrack,
                onLinkFollow = viewModel::setLinkFollow,
                onLinkOcclusion = viewModel::setLinkOcclusion,
                onReanchor = viewModel::reanchorLink,
                onUnlink = viewModel::unlink,
            ),
            cutout = CutoutActions(
                state = viewModel.cutoutState,
                available = viewModel.cutoutAvailable,
                onDetect = viewModel::detectCutoutObjects,
                onSelectCandidate = viewModel::selectCutoutCandidate,
                onTapSelect = viewModel::selectCutoutAt,
                onAnalyze = viewModel::analyzeCutout,
                onStop = viewModel::stopCutout,
                onSettings = { coalesce, change -> viewModel.setCutoutSettings(coalesce, change) },
                onEnabled = viewModel::setCutoutEnabled,
                onRemove = viewModel::removeCutout,
                onTool = viewModel::setCutoutTool,
                onBrushRadius = viewModel::setCutoutBrushRadius,
                onSpread = viewModel::setCutoutSpread,
                onStroke = viewModel::addCutoutStroke,
                onClearStrokes = viewModel::clearCutoutStrokes,
                onZoom = viewModel::setPreviewZoom,
            ),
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

    // Export: Dialog mit Einstellungen, Fortschritt und Ergebnis; läuft der Export im Hintergrund, eine Leiste
    val exportState by viewModel.exportState.collectAsStateWithLifecycle()
    val storagePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) viewModel.startExport() else viewModel.reportMessage("Ohne Speicherberechtigung kann nicht in die Mediathek gespeichert werden")
    }
    // Android 13+: Benachrichtigung mit Export-Fortschritt erlauben lassen (der Export läuft auch ohne)
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val exportActions = remember(viewModel) {
        ExportActions(
            onClose = viewModel::closeExport,
            onUpdate = viewModel::updateExportSettings,
            onStart = {
                if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    notificationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                }
                val permission = android.Manifest.permission.WRITE_EXTERNAL_STORAGE
                if (Build.VERSION.SDK_INT < 29 && context.checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) {
                    storagePermission.launch(permission)
                } else {
                    viewModel.startExport()
                }
            },
            onCancel = viewModel::cancelExport,
            onAcknowledge = viewModel::acknowledgeExport,
            onOriginalSource = viewModel::applyOriginalSource,
        )
    }

    EditorSystemUi(
        immersive = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE && state.landscapeFullscreen && state.project != null,
        forceLandscape = state.forceLandscape,
    )
    PlayerSystemUi(
        active = state.playerFullscreen && state.project != null,
        aspectRatio = state.project?.settings?.resolution?.aspectRatio ?: 1f,
    )

    Box(Modifier.fillMaxSize()) {
        EditorContent(
            state = state,
            playback = playback,
            actions = actions,
            snackbarHostState = snackbarHostState,
            media = media,
            audio = audioFeeds,
            sfx = sfxFeeds,
            videoStats = viewModel.videoStats,
            videoSurface = videoSurface,
        )
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
            TranscriptionBanner(state, actions.text)
            if (!state.exportOpen) ExportBanner(exportState, viewModel::openExport)
        }
    }
    // Maskenbearbeitung verlassen ohne Übernehmen: Rückfrage
    MaskLeaveDialog(state, actions.mask)
    // Texte und Untertitel: Bearbeitungsfenster, gemeinsamer Stil, automatische Erkennung
    state.project?.let { p ->
        state.subtitleDialogClipId?.let { id -> SubtitleEditDialog(p, id, playback.positionUs, actions.text) }
        if (state.globalStyleOpen) GlobalSubtitleStyleDialog(p, state.fonts, actions.text)
        if (state.autoSubtitlesOpen) AutoSubtitlesDialog(p, state, actions.text)
    }
    val exportProject = state.project
    if (state.exportOpen && exportProject != null) {
        Dialog(onDismissRequest = viewModel::closeExport, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            ExportPanel(
                exportProject, state, exportState, exportActions,
                Modifier
                    .fillMaxWidth()
                    .widthIn(max = 620.dp)
                    .padding(12.dp)
                    .clip(RoundedCornerShape(16.dp)),
            )
        }
    }
}

/**
 * Vollbild-Schnittmodus: System-Leisten ausblenden (Wischen vom Rand zeigt sie kurz) und – wenn von Hand
 * aus dem Hochformat gestartet – das Querformat erzwingen. Beim Verlassen wird beides zurückgesetzt.
 */
@Composable
private fun EditorSystemUi(immersive: Boolean, forceLandscape: Boolean) {
    val view = LocalView.current
    val activity = LocalContext.current.findActivity() ?: return
    DisposableEffect(activity, view, immersive) {
        val controller = WindowCompat.getInsetsController(activity.window, view)
        if (immersive) {
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose { if (immersive) controller.show(WindowInsetsCompat.Type.systemBars()) }
    }
    DisposableEffect(activity, forceLandscape) {
        if (!forceLandscape) return@DisposableEffect onDispose { }
        val previous = activity.requestedOrientation
        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        onDispose { activity.requestedOrientation = previous }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/** Name und Inhalt einer Textdatei (höchstens 32 MB). */
private fun readTextDocument(context: Context, uri: Uri): Pair<String, String>? = runCatching {
    val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
    } ?: uri.lastPathSegment ?: "LUT.cube"
    val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        var total = 0
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            total += n
            if (total > 32 * 1024 * 1024) error("Datei zu groß")
            out.write(buffer, 0, n)
        }
        out.toByteArray()
    } ?: return null
    name to String(bytes, Charsets.UTF_8)
}.getOrNull()

/** Bildausgabe der GPU-Engine als TextureView; meldet Fläche und Größe an das ViewModel. */
@Composable
private fun VideoSurface(viewModel: EditorViewModel, modifier: Modifier) {
    AndroidView(
        factory = { ctx ->
            TextureView(ctx).apply {
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    private var target: SurfaceRenderTarget? = null

                    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
                        val t = SurfaceRenderTarget(Surface(texture))
                        target = t
                        viewModel.attachVideo(t, width, height)
                    }

                    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) = viewModel.resizeVideo(width, height)

                    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
                        target?.let {
                            viewModel.detachVideo(it)
                            it.handle.release()
                        }
                        target = null
                        return true
                    }

                    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit
                }
            }
        },
        modifier = modifier.testTag("video_surface"),
    )
}

private class SurfaceRenderTarget(override val handle: Surface) : RenderTarget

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
    videoStats: StateFlow<VideoPreviewStats> = MutableStateFlow(VideoPreviewStats()),
    videoSurface: (@Composable (Modifier) -> Unit)? = null,
    sfx: SfxFeeds = SfxFeeds.Idle,
) {
    // Die GPU-Bildfläche wird bei Hoch ↔ Quer nicht neu angelegt, sondern an die neue Stelle verschoben
    // (kein schwarzes Bild, kein erneutes Anbinden der Engine).
    val movableSurface = remember(videoSurface) {
        videoSurface?.let { surface -> movableContentOf<Modifier> { modifier -> surface(modifier) } }
    }
    val sfxDrag = remember { SfxDragState() }
    CompositionLocalProvider(
        LocalAudioFeeds provides audio,
        LocalVideoStats provides videoStats,
        LocalVideoSurface provides movableSurface,
        LocalSfxFeeds provides sfx,
        LocalSfxDrag provides sfxDrag,
    ) {
        val playerProject = state.project?.takeIf { state.playerFullscreen }
        Box(Modifier.fillMaxSize()) {
            if (playerProject != null) {
                // Vollbild-Wiedergabe: die GPU-Bildfläche wandert hierher (movableContentOf), der Editor ruht
                FullscreenPlayer(playerProject, playback, media, actions)
            } else {
                EditorScaffold(state, playback, actions, snackbarHostState, media)
                // Gezogener Soundeffekt folgt dem Finger über alle Bereiche hinweg
                SfxDragOverlay(sfxDrag, state.project?.settings?.frameRate)
            }
        }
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
        // Gespeicherte Ansicht wiederherstellen (Zoom, Abspielposition im Blick), sobald die Timeline vermessen ist
        val initialView = state.initialView
        LaunchedEffect(initialView) {
            val view = initialView ?: return@LaunchedEffect
            repeat(60) {
                if (overviewViewport.viewportWidth > 0f) {
                    if (view.pixelsPerSecond > 0f) overviewViewport.zoomTo(view.pixelsPerSecond, 0f)
                    overviewViewport.centerOn(view.playheadUs)
                    return@LaunchedEffect
                }
                delay(50)
            }
        }
        val onViewport by rememberUpdatedState(actions.onViewportChanged)
        LaunchedEffect(overviewViewport) {
            snapshotFlow { overviewViewport.pxPerSecond to overviewViewport.scrollX }.collect { (pps, scrollX) ->
                if (pps > 0f) onViewport(pps, (scrollX.coerceAtLeast(0f) / pps * 1_000_000f).toLong())
            }
        }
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
                    val landscape = maxWidth > maxHeight
                    // Im Hochformat wird der Querformat-Schnittmodus für die nächste Drehung wieder scharf geschaltet.
                    LaunchedEffect(landscape) { if (!landscape) actions.onPortraitShown() }
                    val studio = state.studio
                    when {
                        studio != null -> LookStudio(project, state, studio, playback, actions, media, Modifier.fillMaxSize())
                        landscape && state.landscapeFullscreen ->
                            LandscapeFullscreenEditor(project, state, playback, actions, media, viewports, maxWidth, maxHeight)
                        landscape -> LandscapeEditor(project, state, playback, actions, media, viewports)
                        else -> PortraitEditor(project, state, playback, actions, media, viewports)
                    }
                }
            }
            if (state.studio == null && project != null) {
                Column(
                    Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 52.dp, start = 8.dp, end = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (state.missingMedia.isNotEmpty()) MissingMediaBanner(state.missingMedia, actions)
                    state.importStatus?.let { ImportStatusBanner(it) }
                }
                if (state.missingMediaDialog) MissingMediaDialog(project, state.missingMedia, actions)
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
        EditorTopBar(project, state, actions, compact = false, onFullscreen = { actions.onEnterFullscreen(true) })
        PreviewPane(
            project = project,
            playback = playback,
            showSafeAreas = state.showSafeAreas,
            media = media,
            overlay = {
                TextDragOverlay(project, state, playback, actions)
                MaskOverlay(project, state, playback, actions)
                TrackingOverlay(project, state, playback, actions)
                CutoutOverlay(project, state, playback, actions)
            },
            saveFeedback = state.saveFeedback,
            onSaveFeedbackShown = actions.onSaveFeedbackShown,
            onFullscreen = actions.onOpenPlayer,
            zoom = state.cutoutZoom,
            modifier = Modifier
                .fillMaxWidth()
                // Einzelspur: Spur möglichst groß, die Vorschau darüber bleibt erkennbar
                .weight(if (focused != null) 0.4f else if (effect != null) 0.5f else 0.75f),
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
        EditorTopBar(project, state, actions, compact = true, onFullscreen = { actions.onEnterFullscreen(false) })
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
                    overlay = {
                TextDragOverlay(project, state, playback, actions)
                MaskOverlay(project, state, playback, actions)
                TrackingOverlay(project, state, playback, actions)
                CutoutOverlay(project, state, playback, actions)
            },
            saveFeedback = state.saveFeedback,
            onSaveFeedbackShown = actions.onSaveFeedbackShown,
            onFullscreen = actions.onOpenPlayer,
            zoom = state.cutoutZoom,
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
private fun EditorTopBar(project: Project, state: EditorUiState, actions: EditorActions, compact: Boolean, onFullscreen: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(if (compact) 44.dp else 52.dp)
            .background(VeColors.Background)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = actions.onBack, modifier = Modifier.size(40.dp)) {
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
        IconButton(onClick = actions.onUndo, enabled = state.canUndo, modifier = Modifier.size(40.dp)) {
            Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Rückgängig")
        }
        IconButton(onClick = actions.onRedo, enabled = state.canRedo, modifier = Modifier.size(40.dp)) {
            Icon(Icons.AutoMirrored.Rounded.Redo, contentDescription = "Wiederholen")
        }
        SaveButton(state.saveStatus, actions.onSave)
        IconButton(onClick = onFullscreen, modifier = Modifier.size(40.dp)) {
            Icon(Icons.Rounded.Fullscreen, contentDescription = "Vollbild-Schnittmodus")
        }
        IconButton(onClick = actions.onOpenSettings, modifier = Modifier.size(40.dp)) {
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
