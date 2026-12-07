package com.tingeltangel.videoeditor.screenshots

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.ScreenOrientation
import com.tingeltangel.videoeditor.core.designsystem.VeColors
import com.tingeltangel.videoeditor.core.designsystem.VideoEditorTheme
import com.tingeltangel.videoeditor.core.model.AspectRatioPreset
import com.tingeltangel.videoeditor.core.model.FrameRate
import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.core.model.MediaType
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.ProjectSettings
import com.tingeltangel.videoeditor.core.model.QualityPreset
import com.tingeltangel.videoeditor.core.model.Resolution
import com.tingeltangel.videoeditor.core.model.Timeline
import com.tingeltangel.videoeditor.core.model.TimelineOps
import com.tingeltangel.videoeditor.engine.api.PlaybackState
import com.tingeltangel.videoeditor.feature.editor.EditorActions
import com.tingeltangel.videoeditor.feature.editor.EditorContent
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
        HomeContent(HomeUiState(isLoading = false), {}, {}, {}, {}, {})
    }

    @Test
    fun home_projects_portrait() = snap(PORTRAIT, "home_projects_portrait") {
        HomeContent(HomeUiState(isLoading = false, projects = SampleData.projects), {}, {}, {}, {}, {})
    }

    @Test
    fun home_projects_landscape() = snap(LANDSCAPE, "home_projects_landscape") {
        HomeContent(HomeUiState(isLoading = false, projects = SampleData.projects), {}, {}, {}, {}, {})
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
        EditorContent(SampleData.editorState(), SampleData.playback, noopActions, SnackbarHostState())
    }

    @Test
    fun editor_landscape() = snap(LANDSCAPE, "editor_landscape") {
        EditorContent(SampleData.editorState(), SampleData.playback, noopActions, SnackbarHostState())
    }

    @Test
    fun editor_landscape_color() = snap(LANDSCAPE, "editor_landscape_color") {
        EditorContent(
            SampleData.editorState(category = ToolCategory.COLOR, safeAreas = true),
            SampleData.playback,
            noopActions,
            SnackbarHostState(),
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

        val newProjectCallbacks = NewProjectCallbacks({}, {}, {}, {})

        val noopActions = EditorActions(
            onBack = {}, onOpenSettings = {}, onExport = {}, onUndo = {}, onRedo = {},
            onTogglePlayback = {}, onSeek = {}, onScrub = {}, onStepFrame = {},
            onJumpToStart = {}, onJumpToEnd = {}, onZoom = {}, onSelectClip = {},
            onToolClick = {}, onCategoryClick = {}, onToggleSafeAreas = {},
            onToggleTrackMuted = {}, onToggleTrackLocked = {}, onToggleTrackVisible = {},
        )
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

    fun editorState(category: ToolCategory = ToolCategory.EDIT, safeAreas: Boolean = false): EditorUiState {
        val project = projects[0]
        val selected = project.timeline.track("V1")!!.clips[1].id
        return EditorUiState(
            isLoading = false,
            project = project,
            selectedClipId = selected,
            canUndo = true,
            activeCategory = category,
            showSafeAreas = safeAreas,
        )
    }
}
