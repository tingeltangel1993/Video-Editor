package com.tingeltangel.videoeditor.screenshots

import com.tingeltangel.videoeditor.core.data.LutInfo
import com.tingeltangel.videoeditor.core.model.AudioFileFormat
import com.tingeltangel.videoeditor.core.model.MaskEdits
import com.tingeltangel.videoeditor.core.model.MaskMode
import com.tingeltangel.videoeditor.core.model.MaskShape
import com.tingeltangel.videoeditor.core.model.ExportKind
import com.tingeltangel.videoeditor.core.model.SubtitleEdits
import com.tingeltangel.videoeditor.core.model.TextAnimation
import com.tingeltangel.videoeditor.core.model.TextEdits
import com.tingeltangel.videoeditor.core.model.TextStyle
import com.tingeltangel.videoeditor.core.model.VideoContainer
import com.tingeltangel.videoeditor.core.model.WavEncoding
import com.tingeltangel.videoeditor.engine.api.text.SpeechModel
import com.tingeltangel.videoeditor.engine.api.text.StaticFontCatalog
import com.tingeltangel.videoeditor.engine.api.text.TranscriptionPhase
import com.tingeltangel.videoeditor.engine.api.text.TranscriptionState
import com.tingeltangel.videoeditor.feature.editor.AutoSubtitlesDialog
import com.tingeltangel.videoeditor.feature.editor.GlobalSubtitleStyleDialog
import com.tingeltangel.videoeditor.feature.editor.SubtitleEditDialog
import com.tingeltangel.videoeditor.feature.editor.TextActions
import com.tingeltangel.videoeditor.feature.editor.TextTab
import com.tingeltangel.videoeditor.feature.editor.MaskTab
import com.tingeltangel.videoeditor.feature.editor.MaskTool
import com.tingeltangel.videoeditor.core.model.AudioEffect
import com.tingeltangel.videoeditor.core.model.BuiltInLuts
import com.tingeltangel.videoeditor.core.model.ClipLook
import com.tingeltangel.videoeditor.core.model.ClipTransform
import com.tingeltangel.videoeditor.core.model.ColorAdjustments
import com.tingeltangel.videoeditor.core.model.ColorParam
import com.tingeltangel.videoeditor.core.model.ColorWheels
import com.tingeltangel.videoeditor.core.model.Curve
import com.tingeltangel.videoeditor.core.model.CurvePoint
import com.tingeltangel.videoeditor.core.model.LutSelection
import com.tingeltangel.videoeditor.core.model.RgbCurves
import com.tingeltangel.videoeditor.core.model.TransitionEdge
import com.tingeltangel.videoeditor.core.model.TransitionEdits
import com.tingeltangel.videoeditor.core.model.TransitionRef
import com.tingeltangel.videoeditor.core.model.TransitionType
import com.tingeltangel.videoeditor.core.model.VideoEffect
import com.tingeltangel.videoeditor.core.model.VideoEffectType
import com.tingeltangel.videoeditor.core.model.WheelValue
import com.tingeltangel.videoeditor.feature.editor.ColorTab
import com.tingeltangel.videoeditor.core.model.OriginalSource
import com.tingeltangel.videoeditor.core.model.SourceDetails
import com.tingeltangel.videoeditor.feature.editor.SaveFeedback
import com.tingeltangel.videoeditor.feature.editor.SaveStatus
import com.tingeltangel.videoeditor.feature.projects.ResumeInfo
import com.tingeltangel.videoeditor.core.designsystem.MediaSourceDialog
import com.tingeltangel.videoeditor.feature.editor.CompareView
import com.tingeltangel.videoeditor.feature.editor.LookStudioState
import com.tingeltangel.videoeditor.feature.editor.StudioTab
import com.tingeltangel.videoeditor.feature.editor.FxTab
import com.tingeltangel.videoeditor.core.model.BuiltInPresets
import com.tingeltangel.videoeditor.core.model.EffectPreset
import com.tingeltangel.videoeditor.core.model.EffectTargets
import com.tingeltangel.videoeditor.core.model.EffectType
import com.tingeltangel.videoeditor.core.model.MasterBus
import com.tingeltangel.videoeditor.core.model.AnimProperty
import com.tingeltangel.videoeditor.feature.editor.ExportPanel
import com.tingeltangel.videoeditor.feature.editor.ExportActions
import com.tingeltangel.videoeditor.engine.api.ExportState
import com.tingeltangel.videoeditor.engine.api.ExportResult
import com.tingeltangel.videoeditor.engine.api.ExportPhase
import com.tingeltangel.videoeditor.engine.api.ExportCapabilities
import com.tingeltangel.videoeditor.engine.api.EncoderInfo
import com.tingeltangel.videoeditor.core.model.VideoCodec
import com.tingeltangel.videoeditor.core.model.ExportSettings
import com.tingeltangel.videoeditor.core.model.ExportResolution
import com.tingeltangel.videoeditor.core.model.AnimTarget
import com.tingeltangel.videoeditor.core.model.Easing
import com.tingeltangel.videoeditor.core.model.KeyframeEdits
import com.tingeltangel.videoeditor.core.model.KeyframeRef
import com.tingeltangel.videoeditor.core.model.sourceAt
import com.tingeltangel.videoeditor.core.model.Keyframe
import com.tingeltangel.videoeditor.engine.api.AudioStatus
import com.tingeltangel.videoeditor.engine.api.audio.ChannelMeter
import com.tingeltangel.videoeditor.engine.api.audio.MixerMeters
import com.tingeltangel.videoeditor.feature.editor.AudioFeeds
import com.tingeltangel.videoeditor.feature.editor.LaneKey
import com.tingeltangel.videoeditor.feature.editor.AudioTab
import kotlinx.coroutines.flow.MutableStateFlow
import com.tingeltangel.videoeditor.feature.projects.ProjectPosterRef
import com.tingeltangel.videoeditor.feature.projects.ProjectNameDialog
import com.tingeltangel.videoeditor.feature.projects.ImportTargetDialog
import com.tingeltangel.videoeditor.feature.projects.ImportProgress as HomeImportProgress
import com.tingeltangel.videoeditor.core.designsystem.ImageMemoryCache
import com.tingeltangel.videoeditor.core.model.SfxLibrary
import com.tingeltangel.videoeditor.core.model.SoundEffect
import com.tingeltangel.videoeditor.feature.editor.SfxFeeds
import com.tingeltangel.videoeditor.feature.sfx.SfxLibraryCallbacks
import com.tingeltangel.videoeditor.feature.sfx.SfxLibraryContent
import com.tingeltangel.videoeditor.feature.sfx.SfxLibraryUiState
import com.tingeltangel.videoeditor.feature.sfx.SfxPreviewState
import com.tingeltangel.videoeditor.feature.sfx.SfxWaveforms
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.ScreenOrientation
import com.tingeltangel.videoeditor.core.designsystem.VeColors
import com.tingeltangel.videoeditor.core.designsystem.VideoEditorTheme
import com.tingeltangel.videoeditor.core.model.AspectRatioPreset
import com.tingeltangel.videoeditor.core.model.FrameRate
import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.core.model.MediaFileFormat
import com.tingeltangel.videoeditor.core.model.MediaType
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.ProjectSettings
import com.tingeltangel.videoeditor.core.model.QualityPreset
import com.tingeltangel.videoeditor.core.model.Resolution
import com.tingeltangel.videoeditor.core.model.Timeline
import com.tingeltangel.videoeditor.core.model.TimelineOps
import com.tingeltangel.videoeditor.engine.api.PlaybackState
import com.tingeltangel.videoeditor.engine.api.PlayerStatus
import com.tingeltangel.videoeditor.engine.api.PreviewPlayerState
import com.tingeltangel.videoeditor.feature.media.MediaFilter
import com.tingeltangel.videoeditor.feature.media.MediaPlaceholder
import com.tingeltangel.videoeditor.feature.media.MediaPlayerCallbacks
import com.tingeltangel.videoeditor.feature.media.MediaPlayerContent
import com.tingeltangel.videoeditor.feature.media.MediaPlayerUiState
import com.tingeltangel.videoeditor.feature.media.MediaPoolCallbacks
import com.tingeltangel.videoeditor.feature.media.MediaPoolContent
import com.tingeltangel.videoeditor.feature.media.MediaPoolUiState
import com.tingeltangel.videoeditor.feature.media.ImportProgress
import com.tingeltangel.videoeditor.feature.editor.EditorActions
import com.tingeltangel.videoeditor.feature.editor.EditorContent
import com.tingeltangel.videoeditor.feature.editor.timeline.FilmstripImage
import com.tingeltangel.videoeditor.feature.editor.timeline.TimelineMedia
import com.tingeltangel.videoeditor.core.model.Clip
import com.tingeltangel.videoeditor.engine.api.Waveform
import com.tingeltangel.videoeditor.feature.editor.EditorUiState
import com.tingeltangel.videoeditor.feature.editor.ToolCategory
import com.tingeltangel.videoeditor.feature.newproject.NewProjectCallbacks
import com.tingeltangel.videoeditor.feature.newproject.NewProjectContent
import com.tingeltangel.videoeditor.feature.newproject.NewProjectUiState
import com.tingeltangel.videoeditor.feature.projects.HomeContent
import com.tingeltangel.videoeditor.feature.projects.HomeUiState
import com.tingeltangel.videoeditor.feature.projects.ProjectBrowserContent
import com.tingeltangel.videoeditor.feature.projects.ProjectBrowserUiState
import com.tingeltangel.videoeditor.feature.settings.ProjectSettingsCallbacks
import com.tingeltangel.videoeditor.feature.settings.ProjectSettingsContent
import com.tingeltangel.videoeditor.feature.settings.ProjectSettingsUiState
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test

/**
 * Rendert alle Hauptbildschirme ohne Gerät. Bilder: `./gradlew :tools:screenshots:recordPaparazziDebug`
 * → tools/screenshots/src/test/snapshots/images/
 */
class ScreenshotTest {

    @get:Rule
    val paparazzi = Paparazzi(
        deviceConfig = PORTRAIT,
        theme = "android:Theme.Material.NoActionBar",
        maxPercentDifference = 1.0,
    )

    @Test
    fun home_empty() = snap(PORTRAIT, "home_empty") {
        HomeContent(HomeUiState(isLoading = false))
    }

    @Test
    fun home_projects_portrait() = snap(PORTRAIT, "home_projects_portrait") {
        HomeContent(posterState())
    }

    @Test
    fun home_projects_landscape() = snap(LANDSCAPE, "home_projects_landscape") {
        HomeContent(posterState())
    }

    @Test
    fun browser_portrait() = snap(PORTRAIT, "browser_portrait") {
        ProjectBrowserContent(
            state = ProjectBrowserUiState(isLoading = false, projects = SampleData.projects, totalCount = SampleData.projects.size),
            query = "",
            onQueryChange = {}, onSortChange = {}, onBack = {}, onCreateProject = {},
            onOpenProject = {}, onOpenProjectSettings = {}, onDeleteProject = {},
        )
    }

    @Test
    fun new_project_portrait() = snap(PORTRAIT, "new_project_portrait") {
        NewProjectContent(NewProjectUiState(name = "Sommerfilm 2026"), newProjectCallbacks, {}, {})
    }

    @Test
    fun new_project_landscape() = snap(LANDSCAPE, "new_project_landscape") {
        NewProjectContent(
            NewProjectUiState(name = "Reel", aspect = AspectRatioPreset.PORTRAIT_9_16, quality = QualityPreset.UHD, frameRate = FrameRate.FPS_60),
            newProjectCallbacks, {}, {},
        )
    }

    @Test
    fun editor_portrait() = snap(PORTRAIT, "editor_portrait") {
        EditorContent(SampleData.editorState(), SampleData.playback, noopActions, SnackbarHostState(), MediaSamples.timelineMedia(SampleData.multitrack))
    }

    @Test
    fun editor_landscape() = snap(LANDSCAPE, "editor_landscape") {
        EditorContent(SampleData.editorState(), SampleData.playback, noopActions, SnackbarHostState(), MediaSamples.timelineMedia(SampleData.multitrack))
    }

    // region Startseite: Vorschaubilder, Neues Projekt, Medien übernehmen

    /** Vorschaubilder der ersten Projekte (aus Testbildern), das leere Projekt mit Platzhalter. */
    private fun posterState(): HomeUiState {
        val files = listOf("thumb_video.jpg", "thumb_portrait.jpg", "thumb_photo.jpg")
        val posters = SampleData.projects.filter { it.clipCount > 0 }.zip(files).associate { (project, file) ->
            val path = "res:$file"
            val ref = ProjectPosterRef(path, 1)
            ImageMemoryCache.put("poster:${project.id}:${ref.version}:${path.hashCode()}", MediaSamples.resourceImage(file))
            project.id to ref
        }
        return HomeUiState(isLoading = false, projects = SampleData.projects, posters = posters)
    }

    @Test
    fun home_new_project_dialog() = snap(PORTRAIT, "home_new_project_dialog") {
        HomeContent(posterState())
        ProjectNameDialog(title = "Neues Projekt erstellen", onConfirm = {}, onDismiss = {})
    }

    @Test
    fun home_rename_dialog() = snap(PORTRAIT, "home_rename_dialog") {
        HomeContent(posterState())
        ProjectNameDialog(title = "Projekt umbenennen", initial = "Alpen-Roadtrip", onConfirm = {}, onDismiss = {})
    }

    @Test
    fun home_import_target() = snap(PORTRAIT, "home_import_target") {
        HomeContent(posterState())
        ImportTargetDialog(count = 3, projects = SampleData.projects.take(4), suggestedName = "Import 08.12.2026 22:30", onConfirm = {}, onDismiss = {})
    }

    @Test
    fun home_import_progress() = snap(PORTRAIT, "home_import_progress") {
        HomeContent(posterState().copy(importProgress = HomeImportProgress(1, 3)))
    }

    @Test
    fun home_posters_landscape() = snap(LANDSCAPE, "home_posters_landscape") {
        HomeContent(posterState())
    }

    @Test
    fun project_browser_posters() = snap(PORTRAIT, "project_browser_posters") {
        val state = posterState()
        ProjectBrowserContent(
            state = ProjectBrowserUiState(isLoading = false, projects = state.projects, totalCount = state.projects.size),
            query = "",
            onQueryChange = {}, onSortChange = {}, onBack = {}, onCreateProject = {},
            onOpenProject = {}, onOpenProjectSettings = {}, onDeleteProject = {},
            posters = state.posters,
        )
    }

    // endregion

    // region SFX-Bibliothek

    private fun sfxLibraryState(query: String = "", category: String? = null, deleting: Boolean = false) = SfxLibraryUiState(
        library = MediaSamples.sfxLibrary,
        query = query,
        category = category,
        preview = SfxPreviewState(effectId = "sfx-2", isPlaying = true, progress = 0.42f),
        deleteTarget = if (deleting) MediaSamples.sfxLibrary.effect("sfx-2") else null,
        deleteUsage = if (deleting) listOf("Alpen-Roadtrip", "Café Reel") else null,
    )

    @Test
    fun sfx_library() = snap(PORTRAIT, "sfx_library") {
        SfxLibraryContent(sfxLibraryState(), MediaSamples.sfxWaveforms(), SnackbarHostState(), SfxLibraryCallbacks())
    }

    @Test
    fun sfx_library_search_category() = snap(PORTRAIT, "sfx_library_search_category") {
        SfxLibraryContent(sfxLibraryState(query = "tür", category = "Foley"), MediaSamples.sfxWaveforms(), SnackbarHostState(), SfxLibraryCallbacks())
    }

    @Test
    fun sfx_library_delete_used() = snap(PORTRAIT, "sfx_library_delete_used") {
        SfxLibraryContent(sfxLibraryState(deleting = true), MediaSamples.sfxWaveforms(), SnackbarHostState(), SfxLibraryCallbacks())
    }

    @Test
    fun sfx_library_empty() = snap(PORTRAIT, "sfx_library_empty") {
        SfxLibraryContent(SfxLibraryUiState(), MediaSamples.sfxWaveforms(), SnackbarHostState(), SfxLibraryCallbacks())
    }

    @Test
    fun sfx_library_landscape() = snap(LANDSCAPE, "sfx_library_landscape") {
        SfxLibraryContent(sfxLibraryState(), MediaSamples.sfxWaveforms(), SnackbarHostState(), SfxLibraryCallbacks())
    }

    private fun sfxEditorFeeds() = SfxFeeds(
        MutableStateFlow(MediaSamples.sfxLibrary),
        MediaSamples.sfxWaveforms(),
        MutableStateFlow(SfxPreviewState(effectId = "sfx-2", isPlaying = true, progress = 0.42f)),
    )

    @Test
    fun editor_sfx_panel() = snap(PORTRAIT, "editor_sfx_panel") {
        EditorContent(
            SampleData.editorState(category = ToolCategory.AUDIO).copy(audioTab = AudioTab.SFX),
            SampleData.playback, noopActions, SnackbarHostState(), MediaSamples.timelineMedia(SampleData.multitrack),
            sfx = sfxEditorFeeds(),
        )
    }

    @Test
    fun editor_sfx_panel_landscape_9x16() = snap(LANDSCAPE, "editor_sfx_panel_landscape_9x16") {
        val state = SampleData.editorState(category = ToolCategory.AUDIO).copy(audioTab = AudioTab.SFX)
        EditorContent(
            state.copy(project = state.project!!.copy(settings = state.project!!.settings.copy(resolution = Resolution(1080, 1920)))),
            SampleData.playback, noopActions, SnackbarHostState(), MediaSamples.timelineMedia(SampleData.multitrack),
            sfx = sfxEditorFeeds(),
        )
    }

    @Test
    fun home_with_sfx_library() = snap(PORTRAIT, "home_with_sfx_library") {
        HomeContent(HomeUiState(isLoading = false, projects = SampleData.projects))
    }

    // endregion

    // region Querformat-Schnittmodus: Hoch- und Querformatprojekte auf verschiedenen Bildschirmgrößen

    private fun vertical(state: EditorUiState): EditorUiState =
        state.copy(project = state.project!!.copy(settings = state.project!!.settings.copy(resolution = Resolution(1080, 1920))))

    private fun editorSnap(device: DeviceConfig, name: String, state: EditorUiState) = snap(device, name) {
        EditorContent(state, SampleData.playback, noopActions, SnackbarHostState(), MediaSamples.timelineMedia(SampleData.multitrack))
    }

    // Kontextabhängige Werkzeugleiste (1.8.0): je Auswahl genau eine Leiste an derselben Stelle
    @Test
    fun editor_toolbar_none() = editorSnap(PORTRAIT, "editor_toolbar_none", SampleData.editorState().copy(selectedClipIds = emptySet()))

    @Test
    fun editor_toolbar_video() = editorSnap(PORTRAIT, "editor_toolbar_video", SampleData.editorState())

    @Test
    fun editor_toolbar_audio() = editorSnap(PORTRAIT, "editor_toolbar_audio", SampleData.audioOnly())

    @Test
    fun editor_toolbar_text() = editorSnap(PORTRAIT, "editor_toolbar_text", SampleData.textState(TextTab.TEXT).copy(activeCategory = ToolCategory.EDIT))

    @Test
    fun editor_cut_panel() = editorSnap(PORTRAIT, "editor_cut_panel", SampleData.editorState(category = ToolCategory.CUT))

    @Test
    fun editor_speed_panel() = editorSnap(PORTRAIT, "editor_speed_panel", SampleData.speedState())

    @Test
    fun editor_toolbar_landscape_9x16_audio() = editorSnap(LANDSCAPE, "editor_toolbar_landscape_9x16_audio", vertical(SampleData.audioOnly()))

    @Test
    fun editor_toolbar_landscape_16x9_none() = editorSnap(LANDSCAPE, "editor_toolbar_landscape_16x9_none", SampleData.editorState().copy(selectedClipIds = emptySet()))

    // Stabilisierung und Motion Tracking (1.11.0)
    @Test
    fun editor_stabilize_panel() = editorSnap(PORTRAIT, "editor_stabilize_panel", SampleData.stabilizeState())

    @Test
    fun editor_tracking_panel() = editorSnap(PORTRAIT, "editor_tracking_panel", SampleData.trackingState())

    // Automatisches Ausschneiden (1.15.0)
    private fun cutoutSnap(name: String, state: EditorUiState, status: com.tingeltangel.videoeditor.engine.api.video.CutoutState, device: DeviceConfig = PORTRAIT) = snap(device, name) {
        val actions = EditorActions(cutout = com.tingeltangel.videoeditor.feature.editor.CutoutActions(state = kotlinx.coroutines.flow.MutableStateFlow(status), available = true))
        EditorContent(state, SampleData.playback, actions, SnackbarHostState(), MediaSamples.timelineMedia(SampleData.multitrack))
    }

    @Test
    fun editor_cutout_candidates() {
        val st = SampleData.cutoutCandidatesState()
        cutoutSnap("editor_cutout_candidates", st, com.tingeltangel.videoeditor.engine.api.video.CutoutState.Finished(st.motionClip!!.id, com.tingeltangel.videoeditor.engine.api.video.CutoutPhase.DETECTING, com.tingeltangel.videoeditor.engine.api.video.CutoutOutcome.DONE, "3 Objekte erkannt", 1, 90f))
    }

    @Test
    fun editor_cutout_running() {
        val st = SampleData.cutoutState(analyzed = false)
        val w = 80; val h = 120
        val argb = IntArray(w * h) { i ->
            val x = i % w; val y = i / w
            val inside = (x - 40) * (x - 40) / 400f + (y - 30) * (y - 30) / 220f < 1f || (x in 22..58 && y in 40..118)
            if (inside) 0xFFD8C8A8.toInt() else if (((x / 8) + (y / 8)) % 2 == 0) 0xFFCDCDCD.toInt() else 0xFFA0A0A0.toInt()
        }
        cutoutSnap("editor_cutout_running", st, com.tingeltangel.videoeditor.engine.api.video.CutoutState.Running(st.motionClip!!.id, com.tingeltangel.videoeditor.engine.api.video.CutoutPhase.ANALYZING, 17, 45, 640f, 1_000_000, com.tingeltangel.videoeditor.engine.api.video.CutoutPreview(w, h, argb, 1_000_000)))
    }

    @Test
    fun editor_cutout_done() {
        val st = SampleData.cutoutState(analyzed = true)
        cutoutSnap("editor_cutout_done", st, com.tingeltangel.videoeditor.engine.api.video.CutoutState.Finished(st.motionClip!!.id, com.tingeltangel.videoeditor.engine.api.video.CutoutPhase.ANALYZING, com.tingeltangel.videoeditor.engine.api.video.CutoutOutcome.DONE, "Freistellung fertig", 45, 640f))
    }

    @Test
    fun editor_cutout_landscape() {
        val st = SampleData.cutoutCandidatesState()
        cutoutSnap("editor_cutout_landscape", st, com.tingeltangel.videoeditor.engine.api.video.CutoutState.Idle, LANDSCAPE)
    }

    @Test
    fun editor_player_fullscreen() = editorSnap(LANDSCAPE, "editor_player_fullscreen", SampleData.editorState().copy(playerFullscreen = true))

    @Test
    fun editor_tracking_landscape() = editorSnap(LANDSCAPE, "editor_tracking_landscape", SampleData.trackingState())

    @Test
    fun editor_speed_landscape() = editorSnap(LANDSCAPE, "editor_speed_landscape", vertical(SampleData.speedState()))

    @Test
    fun editor_speed_slowmo_ai() {
        // 25 % mit KI-Zwischenbildern; Vorschau-Berechnung bei 45 %
        val state = SampleData.speedState(speed = 0.25f, interpolate = true)
        val status = kotlinx.coroutines.flow.MutableStateFlow(
            com.tingeltangel.videoeditor.engine.api.video.InterpolationStatus(available = true, previewProgress = mapOf(state.speedClip!!.id to 0.45f)),
        )
        snap(PORTRAIT, "editor_speed_slowmo_ai") {
            EditorContent(state, SampleData.playback, com.tingeltangel.videoeditor.feature.editor.EditorActions(interpolationStatus = status), SnackbarHostState(), MediaSamples.timelineMedia(SampleData.multitrack))
        }
    }

    @Test
    fun editor_landscape_9x16() = editorSnap(LANDSCAPE, "editor_landscape_9x16", vertical(SampleData.editorState()))

    @Test
    fun editor_landscape_9x16_audio() = editorSnap(LANDSCAPE, "editor_landscape_9x16_audio", vertical(SampleData.editorState(category = ToolCategory.AUDIO)))

    @Test
    fun editor_landscape_small_16x9() = editorSnap(SMALL_LANDSCAPE, "editor_landscape_small_16x9", SampleData.editorState())

    @Test
    fun editor_landscape_small_9x16() = editorSnap(SMALL_LANDSCAPE, "editor_landscape_small_9x16", vertical(SampleData.editorState()))

    @Test
    fun editor_landscape_tablet_16x9() = editorSnap(TABLET_LANDSCAPE, "editor_landscape_tablet_16x9", SampleData.editorState())

    @Test
    fun editor_landscape_tablet_9x16() = editorSnap(TABLET_LANDSCAPE, "editor_landscape_tablet_9x16", vertical(SampleData.editorState()))

    @Test
    fun editor_landscape_classic() = editorSnap(LANDSCAPE, "editor_landscape_classic", SampleData.editorState().copy(landscapeFullscreen = false))

    @Test
    fun editor_focus_landscape_9x16() = editorSnap(LANDSCAPE, "editor_focus_landscape_9x16", vertical(SampleData.editorState()).copy(focusedTrackId = "V1"))

    @Test
    fun editor_focus_landscape_16x9() = editorSnap(LANDSCAPE, "editor_focus_landscape_16x9", SampleData.editorState().copy(focusedTrackId = "V1"))

    @Test
    fun editor_focus_portrait_small() = editorSnap(SMALL_PORTRAIT, "editor_focus_portrait_small", vertical(SampleData.editorState()).copy(focusedTrackId = "V1"))

    @Test
    fun editor_portrait_tablet() = editorSnap(TABLET_PORTRAIT, "editor_portrait_tablet", SampleData.editorState())

    // endregion

    @Test
    fun editor_multitrack_no_media_loaded() = snap(PORTRAIT, "editor_multitrack_placeholders") {
        EditorContent(SampleData.editorState(), SampleData.playback, noopActions, SnackbarHostState(), TimelineMedia())
    }

    @Test
    fun editor_multiselect() = snap(PORTRAIT, "editor_multiselect") {
        EditorContent(SampleData.editorState(multiSelect = true), SampleData.playback, noopActions, SnackbarHostState(), MediaSamples.timelineMedia(SampleData.multitrack))
    }

    @Test
    fun editor_focus_video() = snap(PORTRAIT, "editor_focus_video") {
        EditorContent(
            SampleData.editorState().copy(focusedTrackId = "V1"),
            SampleData.playback,
            noopActions,
            SnackbarHostState(),
            MediaSamples.timelineMedia(SampleData.multitrack),
        )
    }

    @Test
    fun editor_focus_audio_landscape() = snap(LANDSCAPE, "editor_focus_audio_landscape") {
        val state = SampleData.editorState()
        val voice = state.project!!.timeline.track("A3")!!.clips.map { it.id }.toSet()
        EditorContent(
            state.copy(focusedTrackId = "A3", selectedClipIds = voice),
            SampleData.playback,
            noopActions,
            SnackbarHostState(),
            MediaSamples.timelineMedia(SampleData.multitrack),
        )
    }

    @Test
    fun editor_audio_clip() = snap(PORTRAIT, "editor_audio_clip") {
        EditorContent(SampleData.audioState(AudioTab.CLIP), SampleData.playback, noopActions, SnackbarHostState(), MediaSamples.timelineMedia(SampleData.multitrack), SampleData.audioFeeds)
    }

    @Test
    fun editor_audio_mixer() = snap(PORTRAIT, "editor_audio_mixer") {
        EditorContent(SampleData.audioState(AudioTab.MIXER), SampleData.playback, noopActions, SnackbarHostState(), MediaSamples.timelineMedia(SampleData.multitrack), SampleData.audioFeeds)
    }

    @Test
    fun editor_audio_effects() = snap(PORTRAIT, "editor_audio_effects") {
        EditorContent(SampleData.audioState(AudioTab.EFFECTS), SampleData.playback, noopActions, SnackbarHostState(), MediaSamples.timelineMedia(SampleData.multitrack), SampleData.audioFeeds)
    }

    @Test
    fun editor_effect_eq() = snap(PORTRAIT, "editor_effect_eq") {
        EditorContent(SampleData.audioState(AudioTab.EFFECTS, openEffect = "eq"), SampleData.playback, noopActions, SnackbarHostState(), MediaSamples.timelineMedia(SampleData.multitrack), SampleData.audioFeeds)
    }

    @Test
    fun editor_effect_eq_landscape() = snap(LANDSCAPE, "editor_effect_eq_landscape") {
        EditorContent(SampleData.audioState(AudioTab.EFFECTS, openEffect = "eq"), SampleData.playback, noopActions, SnackbarHostState(), MediaSamples.timelineMedia(SampleData.multitrack), SampleData.audioFeeds)
    }

    @Test
    fun editor_effect_compressor() = snap(PORTRAIT, "editor_effect_compressor") {
        EditorContent(SampleData.audioState(AudioTab.EFFECTS, openEffect = "fx-comp"), SampleData.playback, noopActions, SnackbarHostState(), MediaSamples.timelineMedia(SampleData.multitrack), SampleData.audioFeeds)
    }

    @Test
    fun editor_effect_master() = snap(PORTRAIT, "editor_effect_master") {
        EditorContent(SampleData.audioState(AudioTab.EFFECTS, target = EffectTargets.MASTER), SampleData.playback, noopActions, SnackbarHostState(), MediaSamples.timelineMedia(SampleData.multitrack), SampleData.audioFeeds)
    }

    @Test
    fun editor_color_adjust() = snap(PORTRAIT, "editor_color_adjust") {
        EditorContent(SampleData.lookState(ToolCategory.COLOR, ColorTab.ADJUST), SampleData.playback, noopActions, SnackbarHostState(), MediaSamples.timelineMedia(SampleData.multitrack))
    }

    @Test
    fun editor_color_wheels() = snap(PORTRAIT, "editor_color_wheels") {
        EditorContent(SampleData.lookState(ToolCategory.COLOR, ColorTab.WHEELS), SampleData.playback, noopActions, SnackbarHostState(), MediaSamples.timelineMedia(SampleData.multitrack))
    }

    @Test
    fun editor_color_curves() = snap(PORTRAIT, "editor_color_curves") {
        EditorContent(SampleData.lookState(ToolCategory.COLOR, ColorTab.CURVES), SampleData.playback, noopActions, SnackbarHostState(), MediaSamples.timelineMedia(SampleData.multitrack))
    }

    @Test
    fun editor_color_lut() = snap(PORTRAIT, "editor_color_lut") {
        EditorContent(SampleData.lookState(ToolCategory.COLOR, ColorTab.LUT), SampleData.playback, noopActions, SnackbarHostState(), MediaSamples.timelineMedia(SampleData.multitrack))
    }

    @Test
    fun editor_color_landscape() = snap(LANDSCAPE, "editor_color_landscape") {
        EditorContent(SampleData.lookState(ToolCategory.COLOR, ColorTab.WHEELS), SampleData.playback, noopActions, SnackbarHostState(), MediaSamples.timelineMedia(SampleData.multitrack))
    }

    @Test
    fun editor_fx_effects() = snap(PORTRAIT, "editor_fx_effects") {
        EditorContent(SampleData.lookState(ToolCategory.EFFECTS), SampleData.playback, noopActions, SnackbarHostState(), MediaSamples.timelineMedia(SampleData.multitrack))
    }

    @Test
    fun editor_fx_transform() = snap(PORTRAIT, "editor_fx_transform") {
        EditorContent(SampleData.lookState(ToolCategory.EFFECTS, fxTab = FxTab.TRANSFORM), SampleData.playback, noopActions, SnackbarHostState(), MediaSamples.timelineMedia(SampleData.multitrack))
    }

    // region Vorschau-Editor (Großansicht für Farbe und Effekte)

    private fun studio(
        tab: StudioTab,
        view: CompareView = CompareView.EDITED,
        vertical: Boolean = false,
        confirm: Boolean = false,
    ): EditorUiState {
        val base = SampleData.lookState(if (tab == StudioTab.EFFECTS) ToolCategory.EFFECTS else ToolCategory.COLOR)
        val state = base.copy(
            studio = LookStudioState(tab, view = view, split = 0.42f, dirty = view != CompareView.EDITED || confirm, expandedEffectId = "g", confirmClose = confirm),
        )
        return if (vertical) vertical(state) else state
    }

    @Test
    fun studio_portrait_adjust() = editorSnap(PORTRAIT, "studio_portrait_adjust", studio(StudioTab.ADJUST))

    @Test
    fun studio_portrait_compare() = editorSnap(PORTRAIT, "studio_portrait_compare", studio(StudioTab.ADJUST, CompareView.SPLIT))

    @Test
    fun studio_portrait_9x16_lut() = editorSnap(PORTRAIT, "studio_portrait_9x16_lut", studio(StudioTab.LUT, vertical = true))

    @Test
    fun studio_portrait_effects() = editorSnap(PORTRAIT, "studio_portrait_effects", studio(StudioTab.EFFECTS))

    @Test
    fun studio_small_portrait_wheels() = editorSnap(SMALL_PORTRAIT, "studio_small_portrait_wheels", studio(StudioTab.WHEELS, CompareView.ORIGINAL))

    @Test
    fun studio_landscape_adjust() = editorSnap(LANDSCAPE, "studio_landscape_adjust", studio(StudioTab.ADJUST, CompareView.SPLIT))

    @Test
    fun studio_landscape_9x16_effects() = editorSnap(LANDSCAPE, "studio_landscape_9x16_effects", studio(StudioTab.EFFECTS, vertical = true))

    @Test
    fun studio_tablet_curves() = editorSnap(TABLET_LANDSCAPE, "studio_tablet_curves", studio(StudioTab.CURVES))

    @Test
    fun studio_confirm_close() = editorSnap(PORTRAIT, "studio_confirm_close", studio(StudioTab.ADJUST, confirm = true))

    // endregion

    @Test
    fun editor_transitions() = snap(PORTRAIT, "editor_transitions") {
        EditorContent(SampleData.transitionState(selected = true), SampleData.playback, noopActions, SnackbarHostState(), MediaSamples.timelineMedia(SampleData.multitrack))
    }

    @Test
    fun editor_transitions_library() = snap(PORTRAIT, "editor_transitions_library") {
        EditorContent(SampleData.transitionState(selected = false), SampleData.playback, noopActions, SnackbarHostState(), MediaSamples.timelineMedia(SampleData.multitrack))
    }

    @Test
    fun editor_transitions_landscape() = snap(LANDSCAPE, "editor_transitions_landscape") {
        EditorContent(SampleData.transitionState(selected = true), SampleData.playback, noopActions, SnackbarHostState(), MediaSamples.timelineMedia(SampleData.multitrack))
    }

    @Test
    fun editor_keyframes() = snap(PORTRAIT, "editor_keyframes") {
        EditorContent(SampleData.keyframeState(), SampleData.playback, noopActions, SnackbarHostState(), MediaSamples.timelineMedia(SampleData.multitrack))
    }

    @Test
    fun editor_keyframes_volume() = snap(PORTRAIT, "editor_keyframes_volume") {
        EditorContent(SampleData.keyframeState(volume = true), SampleData.playback, noopActions, SnackbarHostState(), MediaSamples.timelineMedia(SampleData.multitrack))
    }

    @Test
    fun editor_keyframes_landscape() = snap(LANDSCAPE, "editor_keyframes_landscape") {
        EditorContent(SampleData.keyframeState(), SampleData.playback, noopActions, SnackbarHostState(), MediaSamples.timelineMedia(SampleData.multitrack))
    }

    @Test
    fun export_options() = snap(PORTRAIT, "export_options") {
        ExportPanel(SampleData.multitrack, SampleData.exportState(), ExportState.Idle, ExportActions(), Modifier.padding(12.dp))
    }

    // region Originalquelle, Speichern, fehlende Medien, Medienquellen (1.5.0)

    private fun originalState(details: SourceDetails, hevc: Boolean = true): EditorUiState {
        val base = SampleData.exportState()
        val result = OriginalSource.apply(
            details, "größter Anteil an der Timeline (41,8 s von 52,0 s)", base.exportSettings, SampleData.multitrack.settings.audio,
            codecAvailable = { it == VideoCodec.H264 || hevc },
        )
        return base.copy(exportSettings = result.settings, exportOriginal = result)
    }

    @Test
    fun export_original_source() = snap(PORTRAIT, "export_original_source") {
        val details = SourceDetails(
            "20261208_143512", 3840, 2160, 29.97f, "video/hevc", videoBitrate = 42_000_000,
            audioMime = "audio/mp4a-latm", sampleRate = 48_000, channels = 2, audioBitrate = 256_000,
        )
        ExportPanel(SampleData.multitrack, originalState(details), ExportState.Idle, ExportActions(), Modifier.padding(12.dp))
    }

    @Test
    fun export_original_source_adjusted() = snap(PORTRAIT, "export_original_source_adjusted") {
        val details = SourceDetails(
            "Zeitlupe_8K", 7680, 4320, 120f, "video/av01", videoBitrate = 80_000_000, hdr = "HDR10+", bitDepth = 10,
            audioMime = "audio/opus", sampleRate = 32_000, channels = 6, audioBitrate = 110_000,
        )
        ExportPanel(SampleData.multitrack, originalState(details, hevc = false), ExportState.Idle, ExportActions(), Modifier.padding(12.dp))
    }

    @Test
    fun editor_missing_media() = editorSnap(
        PORTRAIT, "editor_missing_media",
        SampleData.editorState().let { s -> s.copy(missingMedia = s.project!!.mediaPool.take(2), saveStatus = SaveStatus(lastSavedAt = 1_765_200_000_000L, unsaved = true)) },
    )

    @Test
    fun editor_missing_media_dialog() = editorSnap(
        PORTRAIT, "editor_missing_media_dialog",
        SampleData.editorState().let { s -> s.copy(missingMedia = s.project!!.mediaPool.take(2), missingMediaDialog = true) },
    )

    @Test
    fun editor_save_error_landscape() = editorSnap(
        LANDSCAPE, "editor_save_error_landscape",
        SampleData.editorState().copy(saveStatus = SaveStatus(error = "Kein Speicherplatz", unsaved = true), importStatus = "Übernehme 2 von 3 …"),
    )

    // Speichern von Hand (1.10.0): Rahmen und roter Aufnahmepunkt über der Vorschau (Höhepunkt)
    @Test
    fun editor_save_feedback() = stillSnap(
        PORTRAIT, "editor_save_feedback",
        SampleData.editorState().copy(saveStatus = SaveStatus(saving = true), saveFeedback = SaveFeedback(1, SaveFeedback.Phase.SAVING)),
    )

    @Test
    fun editor_save_feedback_landscape() = stillSnap(
        LANDSCAPE, "editor_save_feedback_landscape",
        SampleData.editorState().copy(saveFeedback = SaveFeedback(1, SaveFeedback.Phase.SAVED), saveStatus = SaveStatus(lastSavedAt = 1_765_200_000_000L)),
    )

    /** Ohne laufende Uhr: die Speicher-Animation zeigt ihren Höhepunkt als Standbild. */
    private fun stillSnap(device: DeviceConfig, name: String, state: EditorUiState) = snap(device, name) {
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalInspectionMode provides true) {
            EditorContent(state, SampleData.playback, noopActions, SnackbarHostState(), MediaSamples.timelineMedia(SampleData.multitrack))
        }
    }

    @Test
    fun home_resume_card() = snap(PORTRAIT, "home_resume_card") {
        HomeContent(
            HomeUiState(
                isLoading = false, projects = SampleData.projects,
                resume = ResumeInfo(SampleData.projects.first().id, SampleData.projects.first().name, 1_765_200_000_000L),
            ),
        )
    }

    @Test
    fun media_source_dialog() = snap(PORTRAIT, "media_source_dialog") {
        MediaSourceDialog(onPick = {}, onDismiss = {})
    }

    // endregion

    // region Text, Untertitel, Exportformate (1.6.0)

    @Test
    fun editor_text_panel() = editorSnap(PORTRAIT, "editor_text_panel", SampleData.textState(TextTab.TEXT))

    @Test
    fun editor_text_style() = editorSnap(PORTRAIT, "editor_text_style", SampleData.textState(TextTab.STYLE))

    @Test
    fun editor_text_animation() = editorSnap(PORTRAIT, "editor_text_animation", SampleData.textState(TextTab.ANIMATION))

    @Test
    fun editor_text_landscape() = editorSnap(LANDSCAPE, "editor_text_landscape", SampleData.textState(TextTab.POSITION))

    @Test
    fun editor_mask_shape() = editorSnap(PORTRAIT, "editor_mask_shape", SampleData.maskState(MaskTab.SHAPE))

    @Test
    fun editor_mask_edge() = editorSnap(PORTRAIT, "editor_mask_edge", SampleData.maskState(MaskTab.EDGE))

    @Test
    fun editor_mask_brush() = editorSnap(PORTRAIT, "editor_mask_brush", SampleData.maskState(MaskTab.BRUSH, freehand = true))

    @Test
    fun editor_mask_landscape() = editorSnap(LANDSCAPE, "editor_mask_landscape", SampleData.maskState(MaskTab.SHAPE))

    @Test
    fun editor_mask_draft() = editorSnap(PORTRAIT, "editor_mask_draft", SampleData.maskDraftState(preview = false))

    @Test
    fun editor_mask_preview() = editorSnap(PORTRAIT, "editor_mask_preview", SampleData.maskDraftState(preview = true))

    @Test
    fun editor_mask_empty() = editorSnap(PORTRAIT, "editor_mask_empty", SampleData.editorState(category = ToolCategory.MASK))

    @Test
    fun editor_subtitle_selected() = editorSnap(PORTRAIT, "editor_subtitle_selected", SampleData.textState(TextTab.STYLE, subtitle = true))

    @Test
    fun subtitle_edit_dialog() = snap(PORTRAIT, "subtitle_edit_dialog") {
        val s = SampleData.textState(TextTab.TEXT, subtitle = true)
        SubtitleEditDialog(s.project!!, s.selectedClipIds.first(), SampleData.playback.positionUs, TextActions())
    }

    @Test
    fun subtitle_global_style() = snap(PORTRAIT, "subtitle_global_style") {
        val s = SampleData.textState(TextTab.TEXT, subtitle = true)
        GlobalSubtitleStyleDialog(s.project!!, s.fonts, TextActions())
    }

    @Test
    fun auto_subtitles_dialog() = snap(PORTRAIT, "auto_subtitles_dialog") {
        val s = SampleData.textState(TextTab.TEXT).copy(
            speechAvailable = true,
            speechModels = listOf(
                SpeechModel("tiny", "Tiny", "Sehr schnell, für klare Sprache", 32_200_000, installed = false),
                SpeechModel("base", "Base", "Empfohlen: guter Kompromiss", 59_700_000, installed = true),
                SpeechModel("small", "Small", "Genauer, deutlich langsamer", 190_100_000, installed = false),
            ),
            transcription = TranscriptionState.Running(TranscriptionPhase.RECOGNIZING, 0.42f, "de", 17, 31_000),
        )
        AutoSubtitlesDialog(s.project!!, s, TextActions())
    }

    @Test
    fun export_containers() = snap(PORTRAIT, "export_containers") {
        val s = SampleData.exportState().let { it.copy(exportSettings = it.exportSettings.copy(container = VideoContainer.MKV, exportSrt = true)) }
        ExportPanel(SampleData.textProject, s, ExportState.Idle, ExportActions(), Modifier.padding(12.dp))
    }

    @Test
    fun export_audio_only() = snap(PORTRAIT, "export_audio_only") {
        val s = SampleData.exportState().let { it.copy(exportSettings = it.exportSettings.copy(kind = ExportKind.AUDIO, audioFormat = AudioFileFormat.WAV, wavEncoding = WavEncoding.PCM_24)) }
        ExportPanel(SampleData.multitrack, s, ExportState.Idle, ExportActions(), Modifier.padding(12.dp))
    }

    @Test
    fun export_audio_only_landscape() = snap(LANDSCAPE, "export_audio_only_landscape") {
        val s = SampleData.exportState().let { it.copy(exportSettings = it.exportSettings.copy(kind = ExportKind.AUDIO)) }
        ExportPanel(SampleData.multitrack, s, ExportState.Idle, ExportActions(), Modifier.padding(12.dp))
    }

    // endregion

    @Test
    fun export_options_custom() = snap(PORTRAIT, "export_options_custom") {
        val state = SampleData.exportState().let { it.copy(exportSettings = it.exportSettings.copy(resolution = ExportResolution.CUSTOM, customWidth = 1440, customHeight = 1440, codec = VideoCodec.H265, frameRate = FrameRate.FPS_60)) }
        ExportPanel(SampleData.multitrack, state, ExportState.Idle, ExportActions(), Modifier.padding(12.dp))
    }

    @Test
    fun export_progress() = snap(PORTRAIT, "export_progress") {
        val s = SampleData.exportState()
        ExportPanel(
            SampleData.multitrack, s,
            ExportState.Running("Sommerurlaub", s.exportSettings, ExportPhase.RENDERING, 412, 1270, 61_000, 127_000, "OMX.qcom.video.encoder.avc", true, "Adreno (TM) 730"),
            ExportActions(), Modifier.padding(12.dp),
        )
    }

    @Test
    fun export_done() = snap(PORTRAIT, "export_done") {
        ExportPanel(
            SampleData.multitrack, SampleData.exportState(),
            ExportState.Done(ExportResult.Success("content://media/external/video/media/42", "Sommerurlaub 2026-12-08.mp4", "Movies/VideoEditor", 41_200_000, 42_300_000, 1920, 1080, 1270, "OMX.qcom.video.encoder.avc", true, 188_000)),
            ExportActions(), Modifier.padding(12.dp),
        )
    }

    @Test
    fun export_failed() = snap(PORTRAIT, "export_failed") {
        ExportPanel(
            SampleData.multitrack, SampleData.exportState(),
            ExportState.Done(ExportResult.Failure("3840 × 2160 bei 60 fps wird vom H.265-Encoder dieses Geräts nicht unterstützt (höchstens 1920 × 1088)")),
            ExportActions(), Modifier.padding(12.dp),
        )
    }

    @Test
    fun editor_audio_mixer_landscape() = snap(LANDSCAPE, "editor_audio_mixer_landscape") {
        EditorContent(SampleData.audioState(AudioTab.MIXER), SampleData.playback, noopActions, SnackbarHostState(), MediaSamples.timelineMedia(SampleData.multitrack), SampleData.audioFeeds)
    }

    @Test
    fun editor_landscape_color() = snap(LANDSCAPE, "editor_landscape_color") {
        EditorContent(
            SampleData.editorState(category = ToolCategory.COLOR, safeAreas = true),
            SampleData.playback,
            noopActions,
            SnackbarHostState(),
            MediaSamples.timelineMedia(SampleData.multitrack),
        )
    }

    @Test
    fun editor_portrait_vertical_project_empty() = snap(PORTRAIT, "editor_portrait_vertical_empty") {
        val project = SampleData.projects[1].copy(timeline = Timeline.default())
        EditorContent(
            EditorUiState(isLoading = false, project = project, activeCategory = ToolCategory.AUDIO),
            PlaybackState(frameRate = project.settings.frameRate),
            noopActions,
            SnackbarHostState(),
            TimelineMedia(),
        )
    }

    @Test
    fun settings_portrait() = snap(PORTRAIT, "settings_portrait") {
        val project = SampleData.projects[0]
        ProjectSettingsContent(
            state = ProjectSettingsUiState(isLoading = false, original = project, name = project.name, settings = project.settings),
            callbacks = ProjectSettingsCallbacks({}, {}, {}, {}, {}, {}),
            snackbarHostState = SnackbarHostState(),
            onBack = {}, onSave = {}, onDeleteClick = {},
        )
    }

    @Test
    fun media_pool_portrait() = snap(PORTRAIT, "media_pool_portrait") {
        MediaPoolContent(MediaPoolUiState(isLoading = false, project = MediaSamples.project, offline = setOf("aac")), poolCallbacks, SnackbarHostState(), MediaSamples.thumbnail)
    }

    @Test
    fun media_pool_selection_landscape() = snap(LANDSCAPE, "media_pool_selection_landscape") {
        MediaPoolContent(
            MediaPoolUiState(isLoading = false, project = MediaSamples.project, selection = setOf("mov", "jpg")),
            poolCallbacks, SnackbarHostState(), MediaSamples.thumbnail,
        )
    }

    @Test
    fun media_pool_empty_importing() = snap(PORTRAIT, "media_pool_empty_importing") {
        MediaPoolContent(
            MediaPoolUiState(isLoading = false, project = MediaSamples.project.copy(mediaPool = emptyList()), importProgress = ImportProgress(1, 4)),
            poolCallbacks, SnackbarHostState(), MediaSamples.thumbnail,
        )
    }

    @Test
    fun media_pool_audio_filter() = snap(PORTRAIT, "media_pool_audio_filter") {
        MediaPoolContent(MediaPoolUiState(isLoading = false, project = MediaSamples.project, filter = MediaFilter.AUDIO), poolCallbacks, SnackbarHostState(), MediaSamples.thumbnail)
    }

    @Test
    fun player_video_portrait() = snap(PORTRAIT, "player_video_portrait") {
        MediaSamples.player("mp4", MediaSamples.playing)
    }

    @Test
    fun player_video_landscape() = snap(LANDSCAPE, "player_video_landscape") {
        MediaSamples.player("mp4", MediaSamples.playing.copy(isPlaying = false))
    }

    @Test
    fun player_video_fullscreen() = snap(LANDSCAPE, "player_video_fullscreen") {
        MediaSamples.player("mp4", MediaSamples.playing.copy(isPlaying = false), fullscreen = true)
    }

    @Test
    fun player_portrait_video_portrait() = snap(PORTRAIT, "player_portrait_video") {
        MediaSamples.player("mov", MediaSamples.playing.copy(videoWidth = 360, videoHeight = 640))
    }

    @Test
    fun player_audio_portrait() = snap(PORTRAIT, "player_audio_portrait") {
        MediaSamples.player("mp3", MediaSamples.playing.copy(hasVideo = false, videoWidth = 0, videoHeight = 0, isMuted = true))
    }

    @Test
    fun player_image_portrait() = snap(PORTRAIT, "player_image_portrait") {
        MediaSamples.player("jpg", PreviewPlayerState())
    }

    private fun snap(device: DeviceConfig, name: String, content: @Composable () -> Unit) {
        paparazzi.unsafeUpdateConfig(deviceConfig = device)
        paparazzi.snapshot(name) {
            VideoEditorTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = VeColors.Background) {
                    content()
                }
            }
        }
    }

    private companion object {
        val PORTRAIT = DeviceConfig.PIXEL_6
        val LANDSCAPE = DeviceConfig.PIXEL_6.copy(
            screenWidth = DeviceConfig.PIXEL_6.screenHeight,
            screenHeight = DeviceConfig.PIXEL_6.screenWidth,
            orientation = ScreenOrientation.LANDSCAPE,
        )

        /** Kleines Handy (360 × 640 dp) und Tablet (1280 × 900 dp), jeweils hoch und quer. */
        val SMALL_PORTRAIT = DeviceConfig.NEXUS_5
        val SMALL_LANDSCAPE = DeviceConfig.NEXUS_5.copy(
            screenWidth = DeviceConfig.NEXUS_5.screenHeight,
            screenHeight = DeviceConfig.NEXUS_5.screenWidth,
            orientation = ScreenOrientation.LANDSCAPE,
        )
        val TABLET_LANDSCAPE = DeviceConfig.PIXEL_C.copy(
            screenWidth = maxOf(DeviceConfig.PIXEL_C.screenWidth, DeviceConfig.PIXEL_C.screenHeight),
            screenHeight = minOf(DeviceConfig.PIXEL_C.screenWidth, DeviceConfig.PIXEL_C.screenHeight),
            orientation = ScreenOrientation.LANDSCAPE,
        )
        val TABLET_PORTRAIT = TABLET_LANDSCAPE.copy(
            screenWidth = TABLET_LANDSCAPE.screenHeight,
            screenHeight = TABLET_LANDSCAPE.screenWidth,
            orientation = ScreenOrientation.PORTRAIT,
        )

        val newProjectCallbacks = NewProjectCallbacks({}, {}, {}, {})

        val poolCallbacks = MediaPoolCallbacks({}, {}, {}, {}, {}, {}, {}, {})

        val noopActions = EditorActions()
    }
}

private object SampleData {
    private const val MINUTE = 60_000L
    private val now = System.currentTimeMillis()
    private var counter = 0
    private val newId: () -> String = { "id${counter++}" }

    private fun asset(name: String, type: MediaType, seconds: Double, hasAudio: Boolean = true) = MediaAsset(
        id = newId(), uri = "content://sample/$name", name = name, type = type,
        durationUs = (seconds * 1_000_000).toLong(), width = 1920, height = 1080, hasAudio = hasAudio,
    )

    private fun project(
        name: String,
        resolution: Resolution,
        frameRate: FrameRate,
        minutesAgo: Long,
        assets: List<MediaAsset>,
    ): Project {
        var timeline = Timeline.default()
        assets.forEach { timeline = TimelineOps.appendAsset(timeline, it, newId) }
        return Project(
            id = newId(), name = name,
            createdAt = now - minutesAgo * MINUTE - 3 * 24 * 60 * MINUTE,
            modifiedAt = now - minutesAgo * MINUTE,
            settings = ProjectSettings(resolution = resolution, frameRate = frameRate),
            timeline = timeline, mediaPool = assets,
        )
    }

    val projects: List<Project> = listOf(
        project(
            "Alpen-Roadtrip", Resolution(3840, 2160), FrameRate.FPS_25, 4,
            listOf(
                asset("Anfahrt Brenner", MediaType.VIDEO, 9.4),
                asset("Gipfel Drohne", MediaType.VIDEO, 14.2, hasAudio = false),
                asset("Hütte Abend", MediaType.VIDEO, 7.8),
                asset("Panorama", MediaType.IMAGE, 5.0, hasAudio = false),
                asset("Soundtrack – Morning Air", MediaType.AUDIO, 38.0),
            ),
        ),
        project(
            "Café Reel", Resolution(1080, 1920), FrameRate.FPS_30, 95,
            listOf(asset("Latte Art", MediaType.VIDEO, 6.0), asset("Ambiente", MediaType.VIDEO, 4.5)),
        ),
        project("Hochzeit Lena & Tom", Resolution(1920, 1080), FrameRate.FPS_23_976, 60 * 26, emptyList()),
        project(
            "Produkt-Teaser", Resolution(1080, 1350), FrameRate.FPS_60, 60 * 24 * 4,
            listOf(asset("Packshot", MediaType.VIDEO, 3.2)),
        ),
        project("Kurzfilm Szene 4", Resolution(2520, 1080), FrameRate.FPS_24, 60 * 24 * 12, emptyList()),
    )

    val playback = PlaybackState(
        isPlaying = false,
        positionUs = 11_400_000,
        durationUs = projects[0].durationUs,
        frameRate = projects[0].settings.frameRate,
    )

    /** Alpen-Projekt mit Überlagerungen auf mehreren Video- und Audiospuren. */
    val multitrack: Project by lazy {
        val base = projects[0]
        var timeline = base.timeline
        val panorama = timeline.track("V1")!!.clips.first { it.type == MediaType.IMAGE }
        timeline = TimelineOps.moveClip(timeline, panorama.id, "V2", 7_000_000) ?: timeline
        val hut = timeline.track("V1")!!.clips.first { it.name == "Hütte Abend" }
        timeline = TimelineOps.moveClip(timeline, hut.id, "V3", 12_500_000) ?: timeline
        val voice = asset("Sprecher Intro", MediaType.AUDIO, 12.0)
        val wind = asset("Wind Atmo", MediaType.AUDIO, 30.0)
        timeline = TimelineOps.updateTrack(timeline, "A3") {
            it.copy(clips = listOf(Clip(newId(), voice.id, voice.name, MediaType.AUDIO, 1_500_000, 12_000_000)), isSolo = false, volume = 0.8f)
        }
        timeline = TimelineOps.updateTrack(timeline, "A4") {
            it.copy(clips = listOf(Clip(newId(), wind.id, wind.name, MediaType.AUDIO, 0, 30_000_000)), isMuted = true)
        }
        timeline = TimelineOps.updateTrack(timeline, "V4") { it.copy(isLocked = true) }
        base.copy(timeline = timeline, mediaPool = base.mediaPool + voice + wind)
    }

    /** Audio-Bereich: Sprecher (A3) ausgewählt mit Fades und Keyframes, A1 halb links, Master −1,5 dB. */
    fun audioState(tab: AudioTab, openEffect: String? = null, target: String = "A3"): EditorUiState {
        val base = editorState(category = ToolCategory.AUDIO)
        var timeline = base.project!!.timeline
        val voice = timeline.track("A3")!!.clips.first()
        timeline = TimelineOps.updateTrack(timeline, "A3") { track ->
            track.copy(
                clips = track.clips.map {
                    if (it.id != voice.id) it else it.copy(
                        gainDb = -3f,
                        fadeInUs = 600_000,
                        fadeOutUs = 1_200_000,
                        keyframes = mapOf(
                            AnimProperty.VOLUME.key to listOf(
                                Keyframe(it.sourceInUs + 1_500_000, 0f),
                                Keyframe(it.sourceInUs + 2_500_000, -14f),
                            ),
                        ),
                    )
                },
            )
        }
        timeline = TimelineOps.updateTrack(timeline, "A1") { it.copy(pan = -0.5f, volume = 0.7f) }
        // Sprecherkette: EQ „Stimme klar“ → Compressor „Sprache“ → De-Esser → kleiner Raum
        val voiceEq = BuiltInPresets.equalizer.first { it.name == "Stimme klar" }
        val speech = BuiltInPresets.others.first { it.name == "Sprache" }
        val room = BuiltInPresets.others.first { it.name == "Kleiner Raum" }
        timeline = TimelineOps.updateTrack(timeline, "A3") {
            it.copy(
                effects = listOf(
                    AudioEffect("eq", EffectType.EQUALIZER, eq = voiceEq.eq),
                    AudioEffect("fx-comp", EffectType.COMPRESSOR, params = EffectType.COMPRESSOR.defaults + speech.params),
                    AudioEffect("fx-deess", EffectType.DE_ESSER),
                    AudioEffect("fx-room", EffectType.REVERB, params = EffectType.REVERB.defaults + room.params),
                ),
            )
        }
        timeline = timeline.copy(
            master = MasterBus(gainDb = -1.5f).let { master ->
                master.copy(effects = master.effects.map { if (it.id == "master-comp") it.copy(enabled = true) else it })
            },
        )
        return base.copy(
            project = base.project!!.copy(timeline = timeline),
            selectedClipIds = setOf(voice.id),
            audioTab = tab,
            effectTarget = target,
            openEffectId = openEffect,
            userPresets = listOf(EffectPreset("Mein Podcast", EffectType.COMPRESSOR, mapOf("ratio" to 3.5f))),
        )
    }

    val audioFeeds = AudioFeeds(
        MutableStateFlow(
            MixerMeters(
                tracks = mapOf(
                    "A1" to ChannelMeter(-8f, -14f),
                    "A2" to ChannelMeter(-22f, -21f),
                    "A3" to ChannelMeter(-4f, -4.5f),
                    "A4" to ChannelMeter.Silent,
                ),
                master = ChannelMeter(-2.5f, -3.2f),
                gainReductionDb = -0.4f,
                effectReductionDb = mapOf(
                    "A3/fx-comp" to -4.6f,
                    "A3/fx-deess" to -2.1f,
                    "master/master-comp" to -1.8f,
                    "master/master-limiter" to -0.9f,
                ),
            ),
        ),
        MutableStateFlow(AudioStatus(sampleRate = 48_000, outputLatencyMs = 22, running = true)),
    )

    /** Übergänge: Schnitte auf V1 mit Cross Dissolve und Wipe, Einblendung auf V2, Fade In am Anfang. */
    fun transitionState(selected: Boolean): EditorUiState {
        val base = editorState(category = ToolCategory.EFFECTS)
        var timeline = base.project!!.timeline
        val v1 = timeline.track("V1")!!.clips.sortedBy { it.startUs }
        // Lücken schließen, damit es echte Schnitte gibt
        var pos = 0L
        timeline = TimelineOps.updateTrack(timeline, "V1") { t -> t.copy(clips = v1.map { c -> c.copy(startUs = pos).also { pos += c.durationUs } }) }
        val clips = timeline.track("V1")!!.clips.sortedBy { it.startUs }
        timeline = TransitionEdits.set(timeline, clips[0].id, TransitionEdge.IN, TransitionType.FADE_IN, 600_000)!!.timeline
        if (clips.size > 1) timeline = TransitionEdits.set(timeline, clips[0].id, TransitionEdge.OUT, TransitionType.CROSS_DISSOLVE, 1_000_000)!!.timeline
        if (clips.size > 2) timeline = TransitionEdits.set(timeline, clips[1].id, TransitionEdge.OUT, TransitionType.WIPE, 800_000)!!.timeline
        timeline.track("V2")!!.clips.firstOrNull()?.let { c -> timeline = TransitionEdits.set(timeline, c.id, TransitionEdge.IN, TransitionType.DIP_TO_WHITE, 700_000)!!.timeline }
        val ref = TransitionRef(clips.getOrElse(1) { clips[0] }.id, TransitionEdge.IN)
        return base.copy(
            project = base.project!!.copy(timeline = timeline),
            selectedClipIds = setOf(clips[0].id),
            fxTab = FxTab.TRANSITIONS,
            selectedTransition = if (selected) ref else null,
        )
    }

    /** Export-Dialog mit Encodern eines typischen Geräts. */
    fun exportState(): EditorUiState = editorState().copy(
        exportOpen = true,
        exportSettings = ExportSettings.defaultsFor(multitrack),
        exportCapabilities = ExportCapabilities(
            listOf(
                EncoderInfo(VideoCodec.H264, "OMX.qcom.video.encoder.avc", true, 4096, 2176),
                EncoderInfo(VideoCodec.H265, "OMX.qcom.video.encoder.hevc", true, 4096, 2176),
                EncoderInfo(VideoCodec.VP9, "c2.android.vp9.encoder", false, 2048, 2048),
            ),
            "c2.android.aac.encoder",
            opusEncoder = true,
            sdk = 34,
            mp3Encoder = "LAME 3.100",
        ),
    )

    /** Projekt mit Text (Textspur) und Untertiteln (Untertitelspur). */
    val textProject: Project by lazy {
        var t = multitrack.timeline
        val at = playback.positionUs - 600_000
        t = TextEdits.addText(t, "Sommer am See", at, TextStyle(fontId = "montserrat", sizePt = 96f, bold = true, outlineWidth = 3f, shadow = true), 4_000_000) { "text-1" }.first
        t = TextEdits.setAnimation(t, setOf("text-1"), true, TextAnimation.FADE, 600_000)!!
        var n = 0
        t = SubtitleEdits.addSegments(
            t,
            listOf(
                SubtitleEdits.Segment(at - 2_000_000, at + 400_000, "Heute fahren wir an den See"),
                SubtitleEdits.Segment(at + 400_000, at + 2_600_000, "und schauen uns den Sonnenuntergang an"),
                SubtitleEdits.Segment(at + 2_900_000, at + 5_000_000, "Das Wasser ist noch warm"),
            ),
        ) { "sub-${n++}" }!!.first
        multitrack.copy(timeline = t)
    }

    fun textState(tab: TextTab, subtitle: Boolean = false): EditorUiState {
        val base = editorState(category = ToolCategory.TEXT)
        return base.copy(
            project = textProject,
            selectedClipIds = setOf(if (subtitle) "sub-1" else "text-1"),
            textTab = tab,
            fonts = StaticFontCatalog().fonts.value,
        )
    }

    /** Nur ein Tonclip ausgewählt (Sprecher auf A3) → Audiowerkzeugleiste. */
    fun audioOnly(): EditorUiState {
        val base = editorState()
        val voice = base.project!!.timeline.track("A3")!!.clips.first()
        return base.copy(selectedClipIds = setOf(voice.id))
    }

    /** Video mit verknüpftem Ton auf [speed] (Tonhöhe erhalten), Bedienfeld „Tempo“ offen. */
    fun speedState(speed: Float = 2f, interpolate: Boolean = false): EditorUiState {
        val base = editorState(category = ToolCategory.SPEED)
        val timeline = com.tingeltangel.videoeditor.core.model.SpeedEdits.setSpeed(
            base.project!!.timeline, base.selectedClipIds, speed, base.project!!.settings.frameRate, interpolate = interpolate,
        ) ?: base.project!!.timeline
        return base.copy(project = base.project!!.copy(timeline = timeline))
    }

    /** Stabilisierung 75 % mit gemessener (zittriger) Kamerabewegung, Bedienfeld offen. */
    fun stabilizeState(): EditorUiState {
        val base = editorState(category = ToolCategory.STABILIZE)
        val clip = base.motionClip!!
        val n = 120
        val steps = FloatArray(n * 4)
        for (k in 1 until n) {
            val t = k / 30.0
            steps[k * 4] = (0.003 + 0.012 * kotlin.math.cos(2 * Math.PI * 6.3 * t)).toFloat()
            steps[k * 4 + 1] = (0.009 * kotlin.math.sin(2 * Math.PI * 5.1 * t)).toFloat()
            steps[k * 4 + 2] = (0.004 * kotlin.math.sin(2 * Math.PI * 7.7 * t)).toFloat()
        }
        val analysis = com.tingeltangel.videoeditor.core.model.MotionAnalysis(
            clip.assetId, clip.sourceInUs, clip.sourceInUs + clip.sourceDurationUs + 1_000_000, 16f / 9f, 480,
            com.tingeltangel.videoeditor.core.model.Packed.ints(IntArray(n) { Math.round(it * (clip.sourceDurationUs + 1_000_000) / (n - 1.0)).toInt() }),
            com.tingeltangel.videoeditor.core.model.Packed.floats(steps),
        )
        val timeline = com.tingeltangel.videoeditor.core.model.MotionEdits.setStabilization(base.project!!.timeline, clip.id) {
            it.copy(strength = 0.75f, analysis = analysis)
        }!!
        return base.copy(project = base.project!!.copy(timeline = timeline))
    }

    /** Bedienfeld „Ausschneiden“ mit erkannten Objekten im Bild am Abspielkopf. */
    fun cutoutCandidatesState(): EditorUiState {
        val base = editorState(category = ToolCategory.CUTOUT)
        val clip = base.motionClip!!
        val us = clip.sourceInUs + (playback.positionUs - clip.startUs)
        fun cand(cat: com.tingeltangel.videoeditor.core.model.CutoutCategory, label: String, cls: Int, box: List<Float>, conf: Float) =
            com.tingeltangel.videoeditor.engine.api.video.CutoutCandidate(com.tingeltangel.videoeditor.core.model.CutoutTarget(cat, label, cls, us, box), conf)
        val candidates = listOf(
            cand(com.tingeltangel.videoeditor.core.model.CutoutCategory.PERSON, "Person 1", 0, listOf(0.18f, 0.22f, 0.34f, 0.95f), 0.91f),
            cand(com.tingeltangel.videoeditor.core.model.CutoutCategory.PERSON, "Person 2", 0, listOf(0.55f, 0.3f, 0.68f, 0.92f), 0.84f),
            cand(com.tingeltangel.videoeditor.core.model.CutoutCategory.HEAD, "Kopf von Person 1", 0, listOf(0.18f, 0.22f, 0.34f, 0.95f), 0.82f),
            cand(com.tingeltangel.videoeditor.core.model.CutoutCategory.ANIMAL, "Hund", 16, listOf(0.72f, 0.66f, 0.9f, 0.93f), 0.77f),
        )
        return base.copy(cutoutCandidates = candidates, cutoutCandidatesUs = us, cutoutCandidatesClip = clip.id)
    }

    /** Gewählte Person, wahlweise berechnet (mit Korrektur und angepassten Kanten). */
    fun cutoutState(analyzed: Boolean): EditorUiState {
        val base = editorState(category = ToolCategory.CUTOUT)
        val clip = base.motionClip!!
        val target = com.tingeltangel.videoeditor.core.model.CutoutTarget(com.tingeltangel.videoeditor.core.model.CutoutCategory.PERSON, "Person 1", 0, clip.sourceInUs, listOf(0.18f, 0.22f, 0.34f, 0.95f))
        var t = com.tingeltangel.videoeditor.core.model.CutoutEdits.select(base.project!!.timeline, clip.id, target)!!
        if (analyzed) {
            t = com.tingeltangel.videoeditor.core.model.CutoutEdits.setAnalysis(t, clip.id, com.tingeltangel.videoeditor.core.model.CutoutAnalysis("cut-demo.vecm", clip.assetId, clip.sourceInUs, clip.sourceInUs + clip.sourceDurationUs, 45, lostFrames = 2, msPerFrame = 640f))!!
            t = com.tingeltangel.videoeditor.core.model.CutoutEdits.addStroke(t, clip.id, com.tingeltangel.videoeditor.core.model.CutoutStroke("s", clip.sourceInUs, false, 0.03f, listOf(0.3f, 0.3f, 0.32f, 0.31f)))!!
            t = com.tingeltangel.videoeditor.core.model.CutoutEdits.setSettings(t, clip.id, com.tingeltangel.videoeditor.core.model.CutoutSettings(feather = 0.25f, grow = -0.1f))!!
        }
        return base.copy(project = base.project!!.copy(timeline = t), cutoutTool = if (analyzed) com.tingeltangel.videoeditor.feature.editor.CutoutTool.REMOVE else com.tingeltangel.videoeditor.feature.editor.CutoutTool.SELECT)
    }

    /** Zwei Tracking-Ergebnisse (Fläche verfolgt, Punkt noch nicht) im Bedienfeld „Tracking“. */
    fun trackingState(): EditorUiState {
        val base = editorState(category = ToolCategory.TRACKING)
        val clip = base.motionClip!!
        val q0 = floatArrayOf(0.32f, 0.28f, 0.62f, 0.33f, 0.6f, 0.7f, 0.33f, 0.66f)
        val frames = (0..60).associate { k ->
            val us = clip.sourceInUs + k * 66_666L
            val d = k / 60f
            us to (FloatArray(8) { i -> q0[i] + if (i % 2 == 0) -0.08f * d + (if (i == 2 || i == 4) -0.03f * d else 0f) else 0.01f * d } to com.tingeltangel.videoeditor.core.model.MotionTrack.FLAG_TRACKED)
        }
        val planar = com.tingeltangel.videoeditor.core.model.TrackEdits.merge(
            com.tingeltangel.videoeditor.core.model.MotionTrack("t1", "Fläche 1", com.tingeltangel.videoeditor.core.model.TrackingMode.PLANAR, clip.sourceInUs, q0.toList()), frames,
        )
        val point = com.tingeltangel.videoeditor.core.model.MotionTrack("t2", "Punkt 1", com.tingeltangel.videoeditor.core.model.TrackingMode.POINT, clip.sourceInUs,
            com.tingeltangel.videoeditor.core.model.TrackEdits.defaultQuad(com.tingeltangel.videoeditor.core.model.TrackingMode.POINT, 16f / 9f, 0.75f, 0.3f).toList())
        var timeline = com.tingeltangel.videoeditor.core.model.MotionEdits.addTrack(base.project!!.timeline, clip.id, planar)!!
        timeline = com.tingeltangel.videoeditor.core.model.MotionEdits.addTrack(timeline, clip.id, point)!!
        return base.copy(project = base.project!!.copy(timeline = timeline), selectedTrackId = "t1")
    }

    /** Masken: verzerrtes Rechteck (Ecke verschoben) und abgezogene Ellipse bzw. Freihandmaske. */
    fun maskState(tab: MaskTab, freehand: Boolean = false): EditorUiState {
        val base = editorState(category = ToolCategory.MASK)
        var timeline = base.project!!.timeline
        val clip = timeline.track("V1")!!.clips.firstOrNull { playback.positionUs in it.startUs until it.endUs } ?: timeline.track("V1")!!.clips[1]
        val aspect = 16f / 9f
        val rect = MaskEdits.create(MaskShape.RECTANGLE, "m-rect", aspect, emptyList())
        timeline = MaskEdits.add(timeline, clip.id, rect.copy(
            points = rect.points.mapIndexed { i, p -> if (i == 2) p.copy(x = 0.75f, y = 0.65f) else p },
            feather = 0.04f, hardness = 0.5f, rotation = -6f,
        ))!!
        val ellipse = MaskEdits.create(MaskShape.ELLIPSE, "m-ell", aspect, emptyList())
        timeline = MaskEdits.add(timeline, clip.id, ellipse.copy(width = 0.4f, height = 0.25f, centerX = -0.2f, mode = MaskMode.SUBTRACT))!!
        var selected = "m-rect"
        if (freehand) {
            timeline = MaskEdits.add(timeline, clip.id, MaskEdits.create(MaskShape.FREEHAND, "m-free", aspect, emptyList()))!!
            timeline = MaskEdits.addStroke(timeline, clip.id, "m-free", clip.sourceInUs, listOf(-0.6f, 0.2f, -0.3f, 0.3f, 0f, 0.15f, 0.3f, 0.3f), 0.05f, erase = false)!!
            selected = "m-free"
        }
        return base.copy(
            project = base.project!!.copy(timeline = timeline),
            selectedClipIds = TimelineOps.linkedClipIds(timeline, clip.id),
            selectedMaskId = selected,
            selectedMaskPoint = if (freehand) null else 2,
            maskTab = tab,
            maskTool = if (freehand) MaskTool.BRUSH else MaskTool.MOVE,
        )
    }

    /**
     * Maskenbearbeitung mit Entwurf: Im Projekt hat der Clip noch keine Maske, der Entwurf enthält
     * Rechteck und abgezogene Ellipse – Bearbeiten (Umriss + Abdunklung) bzw. Vorschau (Ergebnis).
     */
    fun maskDraftState(preview: Boolean): EditorUiState {
        val drafted = maskState(MaskTab.SHAPE)
        val clip = drafted.maskClip!!
        val draft = com.tingeltangel.videoeditor.core.model.MaskDrafts.capture(clip)
        val committed = com.tingeltangel.videoeditor.core.model.MaskDrafts.apply(drafted.project!!.timeline, com.tingeltangel.videoeditor.core.model.MaskDraft(clip.id))!!
        return drafted.copy(
            project = drafted.project!!.copy(timeline = committed),
            maskEdit = com.tingeltangel.videoeditor.feature.editor.MaskEditState(base = com.tingeltangel.videoeditor.core.model.MaskDraft(clip.id), draft = draft, preview = preview),
        )
    }

    /** Keyframes: Videoclip unter dem Abspielkopf wächst (Ease In/Out), Ton wird leiser. */
    fun keyframeState(volume: Boolean = false): EditorUiState {
        val base = editorState(category = ToolCategory.KEYFRAMES)
        var timeline = base.project!!.timeline
        val position = playback.positionUs
        val video = timeline.track("V1")!!.clips.firstOrNull { position in it.startUs until it.endUs } ?: timeline.track("V1")!!.clips[1]
        timeline = TimelineOps.updateTrack(timeline, "V1") { t ->
            t.copy(clips = t.clips.map { if (it.id == video.id) it.copy(look = it.look.copy(effects = listOf(VideoEffect("blur", VideoEffectType.GAUSSIAN_BLUR)))) else it })
        }
        val v = timeline.findClip(video.id)!!
        fun src(f: Double) = v.sourceAt(v.startUs + (v.durationUs * f).toLong())
        timeline = KeyframeEdits.setKey(timeline, v.id, AnimTarget.SCALE, src(0.0), 0.4f, easing = Easing.EASE_IN_OUT)!!
        timeline = KeyframeEdits.setKey(timeline, v.id, AnimTarget.SCALE, src(0.7), 1.0f)!!
        timeline = KeyframeEdits.setKey(timeline, v.id, AnimTarget.POSITION, src(0.0), -0.2f, 0.1f, Easing.EASE_OUT)!!
        timeline = KeyframeEdits.setKey(timeline, v.id, AnimTarget.POSITION, src(0.7), 0f, 0f)!!
        timeline = KeyframeEdits.setKey(timeline, v.id, AnimTarget.OPACITY, src(0.0), 0f)!!
        timeline = KeyframeEdits.setKey(timeline, v.id, AnimTarget.OPACITY, src(0.25), 1f)!!
        timeline = KeyframeEdits.setKey(timeline, v.id, AnimTarget.effect("blur"), src(0.5), 1f, easing = Easing.EASE_IN)!!
        timeline = KeyframeEdits.setKey(timeline, v.id, AnimTarget.effect("blur"), src(1.0), 0f)!!
        val audio = TimelineOps.linkedClipIds(timeline, v.id).mapNotNull { timeline.findClip(it) }.firstOrNull { it.type == MediaType.AUDIO }
        if (audio != null) {
            timeline = KeyframeEdits.setKey(timeline, audio.id, AnimTarget.VOLUME, audio.sourceAt(audio.startUs), 0f, easing = Easing.EASE_IN)!!
            timeline = KeyframeEdits.setKey(timeline, audio.id, AnimTarget.VOLUME, audio.sourceAt(audio.endUs), -40f)!!
        }
        val lane = if (volume && audio != null) LaneKey(audio.id, AnimTarget.VOLUME.key) else LaneKey(v.id, AnimTarget.SCALE.key)
        return base.copy(
            project = base.project!!.copy(timeline = timeline),
            selectedClipIds = TimelineOps.linkedClipIds(timeline, v.id),
            activeLane = lane,
            selectedKeyframes = if (volume) emptySet() else setOf(KeyframeRef(v.id, AnimTarget.SCALE.key, src(0.7))),
            hasKeyframeClipboard = true,
        )
    }

    /** Farbe/Effekte: erster Clip auf V1 mit vollständigem Look ausgewählt. */
    fun lookState(category: ToolCategory, colorTab: ColorTab = ColorTab.ADJUST, fxTab: FxTab = FxTab.EFFECTS): EditorUiState {
        val base = editorState(category = category)
        var timeline = base.project!!.timeline
        val clip = timeline.track("V1")!!.clips.first { it.type == MediaType.VIDEO }
        val adjust = listOf(
            ColorParam.EXPOSURE to 0.35f, ColorParam.CONTRAST to 18f, ColorParam.SATURATION to 12f, ColorParam.TEMPERATURE to 15f,
            ColorParam.SHADOWS to 20f, ColorParam.HIGHLIGHTS to -25f, ColorParam.SHARPNESS to 20f, ColorParam.VIGNETTE to 30f,
        ).fold(ColorAdjustments()) { a, (p, v) -> a.with(p, v) }
        val look = ClipLook(
            adjust = adjust,
            wheels = ColorWheels(lift = WheelValue(200f, 0.3f, -0.05f), gain = WheelValue(35f, 0.4f, 0.08f)),
            curves = RgbCurves(
                master = Curve(listOf(CurvePoint(0f, 0.04f), CurvePoint(0.25f, 0.2f), CurvePoint(0.75f, 0.83f), CurvePoint(1f, 1f))),
                blue = Curve(listOf(CurvePoint(0f, 0.08f), CurvePoint(0.6f, 0.58f), CurvePoint(1f, 0.94f))),
            ),
            lut = LutSelection("builtin:teal-orange", "Teal & Orange", 0.6f),
            effects = listOf(
                VideoEffect("g", VideoEffectType.GLOW),
                VideoEffect("fg", VideoEffectType.FILM_GRAIN),
                VideoEffect("ca", VideoEffectType.CHROMATIC_ABERRATION, enabled = false),
            ),
            transform = ClipTransform(opacity = 0.9f, rotation = 4f, scale = 1.1f, positionX = 0.05f),
        )
        timeline = TimelineOps.updateTrack(timeline, "V1") { t -> t.copy(clips = t.clips.map { if (it.id == clip.id) it.copy(look = look) else it }) }
        return base.copy(
            project = base.project!!.copy(timeline = timeline),
            selectedClipIds = setOf(clip.id),
            colorTab = colorTab,
            fxTab = fxTab,
            lutLibrary = BuiltInLuts.entries.map { LutInfo(it.id, it.name, 33, builtIn = true) } + LutInfo("lut-1", "Kodak 2383", 33, builtIn = false),
        )
    }

    fun editorState(
        category: ToolCategory = ToolCategory.EDIT,
        safeAreas: Boolean = false,
        multiSelect: Boolean = false,
    ): EditorUiState {
        val project = multitrack
        val v1 = project.timeline.track("V1")!!.clips
        val selected = if (multiSelect) {
            listOfNotNull(v1.getOrNull(0), v1.getOrNull(1)).map { it.id }.toSet() + project.timeline.track("A3")!!.clips.map { it.id }
        } else {
            TimelineOps.linkedClipIds(project.timeline, v1[1].id)
        }
        return EditorUiState(
            isLoading = false,
            project = project,
            selectedClipIds = selected,
            multiSelect = multiSelect,
            hasClipboard = multiSelect,
            canUndo = true,
            activeCategory = category,
            showSafeAreas = safeAreas,
        )
    }
}

private object MediaSamples {
    val sfxLibrary: SfxLibrary by lazy {
        fun e(id: String, name: String, ms: Long, file: String, category: String?, format: MediaFileFormat) =
            SoundEffect(id, name, "$id.$file", "$name.$file", format, ms * 1000, 48_000L * ms / 10, 48_000, 2, "audio/raw", category = category)
        SfxLibrary(
            effects = listOf(
                e("sfx-1", "Tür knallt", 820, "wav", "Foley", MediaFileFormat.WAV),
                e("sfx-2", "Whoosh schnell", 1050, "m4a", "Übergänge", MediaFileFormat.AAC),
                e("sfx-3", "Applaus Saal", 6400, "mp3", null, MediaFileFormat.MP3),
                e("sfx-4", "Schritte Kies", 3200, "wav", "Foley", MediaFileFormat.WAV),
                e("sfx-5", "Kamera-Auslöser", 400, "aac", "Foley", MediaFileFormat.AAC),
                e("sfx-6", "Riser 4 Takte", 7800, "wav", "Übergänge", MediaFileFormat.WAV),
            ),
            categories = listOf("Foley", "Übergänge"),
        )
    }

    fun resourceImage(name: String): ImageBitmap = image(name)

    fun sfxWaveforms(): SfxWaveforms = SfxWaveforms { null }.also { w ->
        sfxLibrary.effects.forEach { w.put(it.id, syntheticWaveform(it.durationUs, it.name.hashCode())) }
    }

    /** Filmstreifen (hier je ein Bild) und Wellenformen für die Timeline-Screenshots. */
    fun timelineMedia(project: Project): TimelineMedia {
        val media = TimelineMedia()
        val byName = mapOf(
            "Anfahrt Brenner" to "mp4", "Gipfel Drohne" to "mov", "Hütte Abend" to "mp4",
            "Panorama" to "jpg", "Latte Art" to "mp4", "Ambiente" to "mov", "Packshot" to "png",
        )
        project.mediaPool.forEach { asset ->
            byName[asset.name]?.let { key ->
                val bitmap = images.getValue(key)
                media.filmstrips[asset.id] = FilmstripImage(bitmap, 1, bitmap.width, bitmap.height)
            }
            if ((asset.type == MediaType.AUDIO || asset.hasAudio) && asset.name != "Wind Atmo") {
                media.waveforms[asset.id] = syntheticWaveform(asset.durationUs, asset.name.hashCode())
            }
        }
        return media
    }

    private fun syntheticWaveform(durationUs: Long, seed: Int): Waveform {
        val pps = 50
        val count = (durationUs * pps / 1_000_000L).toInt().coerceAtLeast(1)
        val random = java.util.Random(seed.toLong())
        val peaks = ByteArray(count) { i ->
            val envelope = 0.45 + 0.4 * kotlin.math.sin(i / 37.0) * kotlin.math.sin(i / 11.0)
            ((envelope * (0.55 + 0.45 * random.nextDouble())).coerceIn(0.03, 1.0) * 255).toInt().toByte()
        }
        return Waveform(pps, peaks)
    }

    private fun image(name: String): ImageBitmap =
        ScreenshotTest::class.java.getResourceAsStream("/$name")!!.use { BitmapFactory.decodeStream(it) }.asImageBitmap()

    private val images: Map<String, ImageBitmap> by lazy {
        mapOf(
            "mp4" to image("thumb_video.jpg"),
            "mov" to image("thumb_portrait.jpg"),
            "jpg" to image("thumb_photo.jpg"),
            "png" to image("thumb_logo.jpg"),
        )
    }

    private const val NOW = 1_765_130_000_000L

    val assets = listOf(
        MediaAsset(
            "mp4", "content://m/clip.mp4", "Strandspaziergang", MediaType.VIDEO, 42_300_000, 1920, 1080, true, "video/mp4",
            MediaFileFormat.MP4, 48_600_000, 25f, "video/avc", "audio/mp4a-latm", 48_000, 2, 9_200_000, NOW - 600_000,
        ),
        MediaAsset(
            "mov", "content://m/clip.mov", "iPhone Hochkant", MediaType.VIDEO, 12_800_000, 1080, 1920, true, "video/quicktime",
            MediaFileFormat.MOV, 31_400_000, 29.97f, "video/hevc", "audio/mp4a-latm", 44_100, 2, 19_600_000, NOW - 500_000,
        ),
        MediaAsset(
            "wav", "content://m/tone.wav", "Atmo Wald", MediaType.AUDIO, 95_000_000, null, null, true, "audio/wav",
            MediaFileFormat.WAV, 18_240_000, null, null, "audio/raw", 48_000, 2, 1_536_000, NOW - 400_000,
        ),
        MediaAsset(
            "mp3", "content://m/song.mp3", "Summer Breeze", MediaType.AUDIO, 184_000_000, null, null, true, "audio/mpeg",
            MediaFileFormat.MP3, 5_890_000, null, null, "audio/mpeg", 44_100, 2, 256_000, NOW - 300_000,
        ),
        MediaAsset(
            "aac", "content://m/voice.aac", "Sprachnotiz Intro", MediaType.AUDIO, 21_500_000, null, null, true, "audio/aac",
            MediaFileFormat.AAC, 690_000, null, null, "audio/mp4a-latm", 44_100, 1, 64_000, NOW - 200_000,
        ),
        MediaAsset(
            "jpg", "content://m/photo.jpg", "Sonnenuntergang", MediaType.IMAGE, 5_000_000, 4032, 3024, false, "image/jpeg",
            MediaFileFormat.JPEG, 3_200_000, importedAt = NOW - 100_000,
        ),
        MediaAsset(
            "png", "content://m/logo.png", "Titelgrafik", MediaType.IMAGE, 5_000_000, 2048, 2048, false, "image/png",
            MediaFileFormat.PNG, 1_150_000, importedAt = NOW,
        ),
    )

    val project: Project = run {
        var counter = 0
        var timeline = Timeline.default()
        listOf(assets[0], assets[0], assets[3]).forEach { timeline = TimelineOps.appendAsset(timeline, it) { "c${counter++}" } }
        Project(
            id = "p", name = "Sommer 2026", createdAt = NOW, modifiedAt = NOW,
            settings = ProjectSettings(), timeline = timeline, mediaPool = assets,
        )
    }

    val thumbnail: @Composable (MediaAsset, Modifier) -> Unit = { asset, modifier ->
        val bitmap = images[asset.id]
        if (bitmap != null) {
            Image(bitmap, contentDescription = null, modifier = modifier, contentScale = ContentScale.Crop)
        } else {
            MediaPlaceholder(asset.type, modifier)
        }
    }

    val playing = PreviewPlayerState(
        status = PlayerStatus.READY, isPlaying = true, positionUs = 14_600_000, durationUs = 42_300_000,
        bufferedUs = 30_000_000, videoWidth = 1920, videoHeight = 1080, hasVideo = true, hasAudio = true,
    )

    private val callbacks = MediaPlayerCallbacks({}, {}, { _, _ -> }, {}, {}, {}, {})

    @Composable
    fun player(assetId: String, state: PreviewPlayerState, fullscreen: Boolean = false) {
        val asset = assets.first { it.id == assetId }
        val durationState = if (asset.isPlayable) state.copy(durationUs = asset.durationUs) else state
        MediaPlayerContent(
            state = MediaPlayerUiState(isLoading = false, project = project, asset = asset, isFullscreen = fullscreen),
            player = durationState,
            callbacks = callbacks,
            snackbarHostState = SnackbarHostState(),
            videoSurface = { modifier ->
                val bitmap = images[asset.id]
                if (bitmap != null) Image(bitmap, null, modifier, contentScale = ContentScale.FillBounds) else MediaPlaceholder(asset.type, modifier)
            },
            imageContent = { modifier ->
                val bitmap = images[asset.id]
                if (bitmap != null) Image(bitmap, null, modifier, contentScale = ContentScale.Fit) else MediaPlaceholder(asset.type, modifier, iconSize = 48.dp)
            },
        )
    }
}
