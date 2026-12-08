package com.tingeltangel.videoeditor.feature.projects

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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tingeltangel.videoeditor.core.designsystem.EmptyState
import com.tingeltangel.videoeditor.core.designsystem.SectionHeader
import com.tingeltangel.videoeditor.core.designsystem.VeColors
import com.tingeltangel.videoeditor.core.model.Project

private const val MAX_RECENT_PROJECTS = 8

@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onCreateProject: () -> Unit,
    onBrowseProjects: () -> Unit,
    onOpenProject: (String) -> Unit,
    onOpenProjectSettings: (String) -> Unit,
    onOpenSfxLibrary: () -> Unit = {},
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var pendingDelete by remember { mutableStateOf<Project?>(null) }

    HomeContent(
        state = state,
        onCreateProject = onCreateProject,
        onBrowseProjects = onBrowseProjects,
        onOpenProject = onOpenProject,
        onOpenProjectSettings = onOpenProjectSettings,
        onDeleteProject = { pendingDelete = it },
        onOpenSfxLibrary = onOpenSfxLibrary,
    )

    pendingDelete?.let { project ->
        DeleteProjectDialog(
            projectName = project.name,
            onConfirm = {
                viewModel.deleteProject(project.id)
                pendingDelete = null
            },
            onDismiss = { pendingDelete = null },
        )
    }
}

/** Zustandslose Startseite – auch für Vorschauen und Screenshot-Tests nutzbar. */
@Composable
fun HomeContent(
    state: HomeUiState,
    onCreateProject: () -> Unit,
    onBrowseProjects: () -> Unit,
    onOpenProject: (String) -> Unit,
    onOpenProjectSettings: (String) -> Unit,
    onDeleteProject: (Project) -> Unit,
    onOpenSfxLibrary: () -> Unit = {},
) {
    Scaffold(containerColor = VeColors.Background) { padding ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 168.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            fullWidthItem { HomeHeader() }
            fullWidthItem {
                QuickActions(
                    projectCount = state.projects.size,
                    onCreateProject = onCreateProject,
                    onBrowseProjects = onBrowseProjects,
                )
            }
            fullWidthItem { SfxLibraryTile(onOpenSfxLibrary) }
            fullWidthItem {
                SectionHeader(
                    title = "Zuletzt bearbeitet",
                    modifier = Modifier.padding(top = 12.dp),
                    action = if (state.projects.size > MAX_RECENT_PROJECTS) {
                        { TextButton(onClick = onBrowseProjects) { Text("Alle anzeigen") } }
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
                        message = "Lege dein erstes Projekt an. Format, Auflösung und Bildrate kannst du jederzeit ändern.",
                        modifier = Modifier.fillMaxWidth(),
                        action = {
                            FilledTonalButton(onClick = onCreateProject) {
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
                        onOpen = { onOpenProject(project.id) },
                        onOpenSettings = { onOpenProjectSettings(project.id) },
                        onDelete = { onDeleteProject(project) },
                    )
                }
            }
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
private fun QuickActions(projectCount: Int, onCreateProject: () -> Unit, onBrowseProjects: () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        ActionTile(
            icon = Icons.Rounded.Add,
            title = "Neues Projekt",
            subtitle = "Format & Bildrate wählen",
            primary = true,
            onClick = onCreateProject,
            modifier = Modifier.weight(1f),
        )
        ActionTile(
            icon = Icons.Rounded.FolderOpen,
            title = "Projekt öffnen",
            subtitle = when (projectCount) {
                0 -> "Keine Projekte"
                1 -> "1 Projekt"
                else -> "$projectCount Projekte"
            },
            primary = false,
            onClick = onBrowseProjects,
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
