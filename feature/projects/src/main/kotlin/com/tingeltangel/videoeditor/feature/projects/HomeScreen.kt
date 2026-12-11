package com.tingeltangel.videoeditor.feature.projects

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.IconButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tingeltangel.videoeditor.core.designsystem.EmptyState
import com.tingeltangel.videoeditor.core.designsystem.rememberMediaImportLauncher
import com.tingeltangel.videoeditor.core.designsystem.SectionHeader
import com.tingeltangel.videoeditor.core.designsystem.VeColors
import com.tingeltangel.videoeditor.core.model.Project
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val MAX_RECENT_PROJECTS = 8

/** Arten von Medien, die „Videos importieren“ anbietet (der genaue Typ wird beim Import geprüft). */
val HomeImportMimeTypes = arrayOf("video/*", "image/*", "audio/*")

/** Aktionen der Startseite. */
class HomeCallbacks(
    val onCreateProject: () -> Unit = {},
    val onImportMedia: () -> Unit = {},
    val onBrowseProjects: () -> Unit = {},
    val onOpenProject: (String) -> Unit = {},
    val onRenameProject: (Project) -> Unit = {},
    val onDuplicateProject: (Project) -> Unit = {},
    val onOpenProjectSettings: (String) -> Unit = {},
    val onDeleteProject: (Project) -> Unit = {},
    val onResetPoster: (String) -> Unit = {},
    val onOpenSfxLibrary: () -> Unit = {},
    val onResume: () -> Unit = {},
    val onDismissResume: () -> Unit = {},
)

private sealed interface HomeDialog {
    data object NewProject : HomeDialog
    data class Rename(val project: Project) : HomeDialog
    data class Delete(val project: Project) : HomeDialog
}

@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onBrowseProjects: () -> Unit,
    onOpenProject: (String) -> Unit,
    onOpenProjectSettings: (String) -> Unit,
    onOpenSfxLibrary: () -> Unit = {},
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var dialog by remember { mutableStateOf<HomeDialog?>(null) }
    val context = LocalContext.current

    // Galerie-App, Android-Fotoauswahl oder Dateimanager: ein oder mehrere Videos, Bilder, Audiodateien
    val importLauncher = rememberMediaImportLauncher { uris: List<Uri> ->
        viewModel.offerMedia(uris.map { it.toString() })
    }
    // Aus der Galerie geteilte Medien: mit Leseberechtigung bleibt der Verweis gültig, sonst wird kopiert
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }
    LaunchedEffect(state.pendingMedia) {
        val fromGallery = state.pendingMedia.any { Uri.parse(it).authority == "media" }
        if (!fromGallery) return@LaunchedEffect
        val needed = if (Build.VERSION.SDK_INT >= 33) {
            arrayOf(Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_AUDIO)
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        val missing = needed.filter { ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) permissions.launch(missing.toTypedArray())
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is HomeEvent.OpenProject -> onOpenProject(event.projectId)
                is HomeEvent.Message -> {
                    snackbar.currentSnackbarData?.dismiss()
                    launch { snackbar.showSnackbar(event.text) }
                }
                is HomeEvent.Duplicated -> {
                    snackbar.currentSnackbarData?.dismiss()
                    launch {
                        val result = snackbar.showSnackbar(event.text, actionLabel = "Öffnen", duration = SnackbarDuration.Short)
                        if (result == SnackbarResult.ActionPerformed) onOpenProject(event.projectId)
                    }
                }
            }
        }
    }

    HomeContent(
        state = state,
        snackbarHostState = snackbar,
        callbacks = HomeCallbacks(
            onCreateProject = { dialog = HomeDialog.NewProject },
            onImportMedia = importLauncher::open,
            onBrowseProjects = onBrowseProjects,
            onOpenProject = onOpenProject,
            onRenameProject = { dialog = HomeDialog.Rename(it) },
            onDuplicateProject = { viewModel.duplicateProject(it.id) },
            onOpenProjectSettings = onOpenProjectSettings,
            onDeleteProject = { dialog = HomeDialog.Delete(it) },
            onResetPoster = viewModel::resetPoster,
            onOpenSfxLibrary = onOpenSfxLibrary,
            onResume = viewModel::resumeProject,
            onDismissResume = viewModel::dismissResume,
        ),
    )

    when (val d = dialog) {
        HomeDialog.NewProject -> ProjectNameDialog(
            title = "Neues Projekt erstellen",
            onConfirm = { name ->
                viewModel.createProject(name)
                dialog = null
            },
            onDismiss = { dialog = null },
        )
        is HomeDialog.Rename -> ProjectNameDialog(
            title = "Projekt umbenennen",
            initial = d.project.name,
            onConfirm = { name ->
                viewModel.renameProject(d.project.id, name)
                dialog = null
            },
            onDismiss = { dialog = null },
        )
        is HomeDialog.Delete -> DeleteProjectDialog(
            projectName = d.project.name,
            onConfirm = {
                viewModel.deleteProject(d.project.id)
                dialog = null
            },
            onDismiss = { dialog = null },
        )
        null -> Unit
    }

    if (state.pendingMedia.isNotEmpty() && state.importProgress == null) {
        val suggested = remember(state.pendingMedia) { "Import " + SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.GERMANY).format(Date()) }
        ImportTargetDialog(
            count = state.pendingMedia.size,
            projects = state.projects.take(5).let { recent ->
                val preferred = state.projects.firstOrNull { it.id == state.preferredTarget }
                if (preferred != null && preferred !in recent) listOf(preferred) + recent.take(4) else recent
            },
            initialProjectId = state.preferredTarget,
            suggestedName = suggested,
            onConfirm = viewModel::importPending,
            onDismiss = viewModel::dismissMedia,
        )
    }
}

/** Zustandslose Startseite – auch für Vorschauen und Screenshot-Tests nutzbar. */
@Composable
fun HomeContent(
    state: HomeUiState,
    callbacks: HomeCallbacks = HomeCallbacks(),
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    Scaffold(containerColor = VeColors.Background, snackbarHost = { SnackbarHost(snackbarHostState) }) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 168.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("home_grid"),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                fullWidthItem { HomeHeader() }
                state.resume?.let { resume -> fullWidthItem { ResumeCard(resume, callbacks.onResume, callbacks.onDismissResume) } }
                fullWidthItem { QuickActions(onCreateProject = callbacks.onCreateProject, onImportMedia = callbacks.onImportMedia) }
                fullWidthItem { SfxLibraryTile(callbacks.onOpenSfxLibrary) }
                fullWidthItem {
                    SectionHeader(
                        title = if (state.projects.isEmpty()) "Projekte" else "Zuletzt bearbeitet · ${state.projects.size}",
                        modifier = Modifier.padding(top = 12.dp),
                        action = if (state.projects.isNotEmpty()) {
                            { TextButton(onClick = callbacks.onBrowseProjects) { Text("Alle Projekte") } }
                        } else {
                            null
                        },
                    )
                }
                when {
                    state.isLoading -> fullWidthItem {
                        Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = VeColors.Accent)
                        }
                    }

                    state.projects.isEmpty() -> fullWidthItem {
                        EmptyState(
                            icon = Icons.Rounded.VideoLibrary,
                            title = "Noch keine Projekte",
                            message = "Lege ein Projekt an oder importiere Videos – auch direkt aus der Galerie über „Teilen“.",
                            modifier = Modifier.fillMaxWidth(),
                            action = {
                                FilledTonalButton(onClick = callbacks.onCreateProject) {
                                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.size(8.dp))
                                    Text("Neues Projekt")
                                }
                            },
                        )
                    }

                    else -> items(state.projects.take(MAX_RECENT_PROJECTS), key = { it.id }) { project ->
                        ProjectCard(
                            project = project,
                            poster = state.posters[project.id],
                            actions = ProjectActions(
                                onOpen = { callbacks.onOpenProject(project.id) },
                                onRename = { callbacks.onRenameProject(project) },
                                onDuplicate = { callbacks.onDuplicateProject(project) },
                                onOpenSettings = { callbacks.onOpenProjectSettings(project.id) },
                                onDelete = { callbacks.onDeleteProject(project) },
                                onResetPoster = if (project.id in state.customPosters) ({ callbacks.onResetPoster(project.id) }) else null,
                            ),
                        )
                    }
                }
            }
            state.importProgress?.let { progress -> ImportProgressCard(progress, Modifier.align(Alignment.Center)) }
        }
    }
}

/** Nach Absturz oder Neustart mitten in der Bearbeitung: „Weiter bearbeiten“ mit dem gespeicherten Stand. */
@Composable
private fun ResumeCard(resume: ResumeInfo, onResume: () -> Unit, onDismiss: () -> Unit) {
    val time = remember(resume.savedAt) { SimpleDateFormat("dd.MM. HH:mm:ss", Locale.GERMANY).format(Date(resume.savedAt)) }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(VeColors.AccentMuted)
            .clickable(onClick = onResume)
            .padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp)
            .testTag("resume_card"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Restore, contentDescription = null, tint = VeColors.OnAccentMuted)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("Weiter bearbeiten: ${resume.name}", style = MaterialTheme.typography.titleSmall, color = VeColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                (if (resume.fromBackup) "Aus der Sicherung wiederhergestellt · " else "Die App wurde beim Bearbeiten beendet · ") + "gespeichert $time",
                style = MaterialTheme.typography.bodySmall,
                color = VeColors.OnAccentMuted,
            )
        }
        TextButton(onClick = onResume) { Text("Öffnen") }
        IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, contentDescription = "Hinweis schließen", tint = VeColors.OnAccentMuted) }
    }
}

@Composable
private fun ImportProgressCard(progress: ImportProgress, modifier: Modifier) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.55f))
            .clickable(enabled = true, onClick = {}),
    ) {
        Column(
            modifier
                .align(Alignment.Center)
                .width(280.dp)
                .clip(MaterialTheme.shapes.large)
                .background(VeColors.SurfaceRaised)
                .padding(20.dp)
                .testTag("import_progress"),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Medien werden übernommen", style = MaterialTheme.typography.titleSmall, color = VeColors.TextPrimary)
            LinearProgressIndicator(
                progress = { if (progress.total == 0) 0f else (progress.done + 0.5f) / progress.total },
                color = VeColors.Accent,
                trackColor = VeColors.SurfaceHigh,
                modifier = Modifier.fillMaxWidth(),
            )
            Text("${progress.done + 1} von ${progress.total} …", style = MaterialTheme.typography.labelMedium, color = VeColors.TextSecondary)
        }
    }
}

private fun LazyGridScope.fullWidthItem(content: @Composable () -> Unit) {
    item(span = { GridItemSpan(maxLineSpan) }) { content() }
}

@Composable
private fun HomeHeader() {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 8.dp)) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(MaterialTheme.shapes.medium)
                .background(Brush.linearGradient(listOf(VeColors.Accent, VeColors.AccentStrong))),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.Movie, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.size(12.dp))
        Column(Modifier.weight(1f)) {
            Text("Video Editor", style = MaterialTheme.typography.titleLarge, color = VeColors.TextPrimary)
            Text("Professioneller Schnitt für unterwegs", style = MaterialTheme.typography.bodySmall, color = VeColors.TextSecondary)
        }
        // Versionsnummer aus dem installierten Paket (früher fest „PREVIEW 0.1“)
        val context = LocalContext.current
        val version = remember(context) {
            runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }
                .getOrNull()?.substringBefore("-").orEmpty()
        }
        if (version.isNotEmpty()) Text(
            "VERSION $version",
            style = MaterialTheme.typography.labelSmall,
            color = VeColors.TextSecondary,
            modifier = Modifier
                .clip(MaterialTheme.shapes.extraSmall)
                .border(1.dp, VeColors.Outline, MaterialTheme.shapes.extraSmall)
                .padding(horizontal = 6.dp, vertical = 3.dp),
        )
    }
}

/** Zugang zur projektübergreifenden SFX-Bibliothek. */
@Composable
private fun SfxLibraryTile(onClick: () -> Unit) {
    val shape = MaterialTheme.shapes.large
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp)
            .clip(shape)
            .background(VeColors.SurfaceRaised)
            .border(1.dp, VeColors.Outline, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = VeColors.Accent, modifier = Modifier.size(24.dp))
        Spacer(Modifier.size(14.dp))
        Column(Modifier.weight(1f)) {
            Text("SFX-Bibliothek", style = MaterialTheme.typography.titleSmall, color = VeColors.TextPrimary)
            Text("Eigene Soundeffekte für alle Projekte", style = MaterialTheme.typography.bodySmall, color = VeColors.TextSecondary, maxLines = 1)
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = VeColors.TextTertiary)
    }
}

@Composable
private fun QuickActions(onCreateProject: () -> Unit, onImportMedia: () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        ActionTile(
            icon = Icons.Rounded.Add,
            title = "Neues Projekt",
            subtitle = "Leeres Projekt mit Namen",
            primary = true,
            onClick = onCreateProject,
            modifier = Modifier.weight(1f),
        )
        ActionTile(
            icon = Icons.Rounded.VideoLibrary,
            title = "Videos importieren",
            subtitle = "Videos, Bilder, Audio",
            primary = false,
            onClick = onImportMedia,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun ActionTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    primary: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = MaterialTheme.shapes.large
    val background = if (primary) {
        Brush.linearGradient(listOf(VeColors.Accent, VeColors.AccentStrong))
    } else {
        SolidColor(VeColors.SurfaceRaised)
    }
    Column(
        modifier = modifier
            .height(116.dp)
            .clip(shape)
            .background(background)
            .border(1.dp, if (primary) Color.Transparent else VeColors.Outline, shape)
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Icon(icon, contentDescription = null, tint = if (primary) Color.White else VeColors.Accent, modifier = Modifier.size(26.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleMedium, color = if (primary) Color.White else VeColors.TextPrimary)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = if (primary) Color.White.copy(alpha = 0.8f) else VeColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
