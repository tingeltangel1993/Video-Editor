package com.tingeltangel.videoeditor.navigation

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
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
import com.tingeltangel.videoeditor.feature.newproject.NewProjectScreen
import com.tingeltangel.videoeditor.feature.newproject.NewProjectViewModel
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
    @Serializable data object NewProject : Destination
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
                viewModel = viewModel { HomeViewModel(repository) },
                onCreateProject = { navController.navigate(Destination.NewProject) },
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
                viewModel = viewModel { ProjectBrowserViewModel(repository) },
                onBack = { navController.popBackStack() },
                onCreateProject = { navController.navigate(Destination.NewProject) },
                onOpenProject = { id -> navController.navigate(Destination.Editor(id)) },
                onOpenProjectSettings = { id -> navController.navigate(Destination.ProjectSettings(id)) },
            )
        }

        composable<Destination.NewProject> {
            NewProjectScreen(
                viewModel = viewModel { NewProjectViewModel(repository) },
                onClose = { navController.popBackStack() },
                onProjectCreated = { id ->
                    navController.navigate(Destination.Editor(id)) {
                        popUpTo(Destination.Home)
                    }
                },
            )
        }

        composable<Destination.Editor> { entry ->
            val route = entry.toRoute<Destination.Editor>()
            EditorScreen(
                viewModel = viewModel {
                    EditorViewModel(route.projectId, repository, container.engineFactory.create(), container.mediaServices, container.presetRepository, container.lutRepository, container.sfxRepository)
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
