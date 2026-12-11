package com.tingeltangel.videoeditor.navigation

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.tingeltangel.videoeditor.AppContainer
import com.tingeltangel.videoeditor.feature.editor.EditorScreen
import com.tingeltangel.videoeditor.feature.editor.EditorViewModel
import com.tingeltangel.videoeditor.feature.media.MediaPlayerScreen
import com.tingeltangel.videoeditor.feature.media.MediaPlayerViewModel
import com.tingeltangel.videoeditor.feature.media.MediaPoolScreen
import com.tingeltangel.videoeditor.feature.media.MediaPoolViewModel
import com.tingeltangel.videoeditor.feature.projects.HomeScreen
import com.tingeltangel.videoeditor.feature.projects.HomeViewModel
import com.tingeltangel.videoeditor.feature.projects.ProjectBrowserScreen
import com.tingeltangel.videoeditor.feature.projects.ProjectBrowserViewModel
import com.tingeltangel.videoeditor.feature.settings.ProjectSettingsScreen
import com.tingeltangel.videoeditor.feature.settings.ProjectSettingsViewModel
import com.tingeltangel.videoeditor.feature.sfx.SfxLibraryScreen
import com.tingeltangel.videoeditor.feature.sfx.SfxLibraryViewModel
import kotlinx.serialization.Serializable

/** Typsichere Navigationsziele. */
@Serializable
sealed interface Destination {
    @Serializable data object Home : Destination
    @Serializable data object ProjectBrowser : Destination
    @Serializable data class Editor(val projectId: String) : Destination
    @Serializable data class ProjectSettings(val projectId: String) : Destination
    @Serializable data class MediaPool(val projectId: String) : Destination
    @Serializable data class MediaPlayer(val projectId: String, val assetId: String) : Destination
    @Serializable data object SfxLibrary : Destination
}

@Composable
fun VideoEditorNavHost(
    container: AppContainer,
    navController: NavHostController = rememberNavController(),
) {
    val repository = container.projectRepository

    // Aus der Galerie geteilt: zur Startseite, dort wird das Zielprojekt gewählt
    val incoming by container.incomingMedia.pending.collectAsState()
    LaunchedEffect(incoming) {
        if (incoming.isEmpty()) return@LaunchedEffect
        val current = navController.currentDestination ?: return@LaunchedEffect
        // Im Editor geteilt: dieses Projekt im Zielfenster vorwählen
        navController.currentBackStackEntry?.takeIf { current.hasRoute(Destination.Editor::class) }?.let { entry ->
            container.incomingMedia.preferredProjectId = runCatching { entry.toRoute<Destination.Editor>().projectId }.getOrNull()
        }
        if (!current.hasRoute(Destination.Home::class)) {
            navController.navigate(Destination.Home) {
                popUpTo(Destination.Home) { inclusive = true }
                launchSingleTop = true
            }
        }
    }

    NavHost(
        navController = navController,
        startDestination = Destination.Home,
        enterTransition = { fadeIn(tween(220)) },
        exitTransition = { fadeOut(tween(160)) },
        popEnterTransition = { fadeIn(tween(220)) },
        popExitTransition = { fadeOut(tween(160)) },
    ) {
        composable<Destination.Home> {
            HomeScreen(
                viewModel = viewModel { HomeViewModel(repository, container.projectThumbnails, container.mediaImporter, container.incomingMedia, container.editorSessions, container.projectDuplicator) },
                onBrowseProjects = { navController.navigate(Destination.ProjectBrowser) },
                onOpenProject = { id -> navController.navigate(Destination.Editor(id)) },
                onOpenProjectSettings = { id -> navController.navigate(Destination.ProjectSettings(id)) },
                onOpenSfxLibrary = { navController.navigate(Destination.SfxLibrary) },
            )
        }

        composable<Destination.SfxLibrary> {
            SfxLibraryScreen(
                viewModel = viewModel { SfxLibraryViewModel(container.sfxRepository, container.sfxImporter, repository, container.mediaServices) },
                onBack = { navController.popBackStack() },
            )
        }

        composable<Destination.ProjectBrowser> {
            ProjectBrowserScreen(
                viewModel = viewModel { ProjectBrowserViewModel(repository, container.projectThumbnails, container.projectDuplicator) },
                onBack = { navController.popBackStack() },
                onOpenProject = { id -> navController.navigate(Destination.Editor(id)) },
                onOpenProjectSettings = { id -> navController.navigate(Destination.ProjectSettings(id)) },
            )
        }

        composable<Destination.Editor> { entry ->
            val route = entry.toRoute<Destination.Editor>()
            // Offenes Projekt merken: bleibt der Eintrag nach einem Absturz stehen, bietet die Startseite „Weiter bearbeiten“ an
            // (Erst wenn der Editor wirklich geschlossen wird – nicht beim Drehen oder im Medienpool – wird der Eintrag gelöscht.)
            DisposableEffect(entry) {
                container.editorSessions.opened(route.projectId)
                entry.lifecycle.addObserver(
                    LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_DESTROY) container.editorSessions.closed(route.projectId) },
                )
                onDispose { }
            }
            EditorScreen(
                viewModel = viewModel {
                    EditorViewModel(
                        route.projectId, repository, container.engineFactory.create(), container.mediaServices, container.presetRepository,
                        container.lutRepository, container.sfxRepository, container.projectThumbnails, container.mediaImporter,
                        fonts = container.fonts, speech = container.speech, speechProblem = container.speech.problem,
                        subtitleFiles = container.subtitleFiles,
                    )
                },
                onBack = { navController.popBackStack() },
                onOpenSettings = { navController.navigate(Destination.ProjectSettings(route.projectId)) },
                onOpenMediaPool = { navController.navigate(Destination.MediaPool(route.projectId)) },
                onOpenSfxLibrary = { navController.navigate(Destination.SfxLibrary) },
            )
        }

        composable<Destination.MediaPool> { entry ->
            val route = entry.toRoute<Destination.MediaPool>()
            MediaPoolScreen(
                viewModel = viewModel { MediaPoolViewModel(route.projectId, repository, container.mediaServices) },
                onBack = { navController.popBackStack() },
                onOpenAsset = { assetId -> navController.navigate(Destination.MediaPlayer(route.projectId, assetId)) },
            )
        }

        composable<Destination.MediaPlayer> { entry ->
            val route = entry.toRoute<Destination.MediaPlayer>()
            MediaPlayerScreen(
                viewModel = viewModel {
                    MediaPlayerViewModel(route.projectId, route.assetId, repository, container.mediaServices)
                },
                onBack = { navController.popBackStack() },
            )
        }

        composable<Destination.ProjectSettings> { entry ->
            val route = entry.toRoute<Destination.ProjectSettings>()
            ProjectSettingsScreen(
                viewModel = viewModel { ProjectSettingsViewModel(route.projectId, repository) },
                onBack = { navController.popBackStack() },
                onProjectDeleted = { navController.popBackStack(Destination.Home, inclusive = false) },
            )
        }
    }
}
