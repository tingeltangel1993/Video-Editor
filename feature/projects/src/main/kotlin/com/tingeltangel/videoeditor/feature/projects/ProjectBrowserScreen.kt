package com.tingeltangel.videoeditor.feature.projects

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tingeltangel.videoeditor.core.designsystem.EmptyState
import com.tingeltangel.videoeditor.core.designsystem.VeColors
import com.tingeltangel.videoeditor.core.model.Project
import kotlinx.coroutines.launch

@Composable
fun ProjectBrowserScreen(
    viewModel: ProjectBrowserViewModel,
    onBack: () -> Unit,
    onOpenProject: (String) -> Unit,
    onOpenProjectSettings: (String) -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val query by viewModel.query.collectAsStateWithLifecycle()
    val posters by viewModel.posters.collectAsStateWithLifecycle()
    var pendingDelete by remember { mutableStateOf<Project?>(null) }
    var renaming by remember { mutableStateOf<Project?>(null) }
    var creating by remember { mutableStateOf(false) }
    LaunchedEffect(viewModel) { viewModel.created.collect { onOpenProject(it) } }
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(viewModel) {
        viewModel.messages.collect { text ->
            snackbar.currentSnackbarData?.dismiss()
            launch { snackbar.showSnackbar(text) }
        }
    }

    ProjectBrowserContent(
        state = state,
        query = query,
        onQueryChange = viewModel::onQueryChange,
        onSortChange = viewModel::onSortChange,
        onBack = onBack,
        onCreateProject = { creating = true },
        onOpenProject = onOpenProject,
        onOpenProjectSettings = onOpenProjectSettings,
        onDeleteProject = { pendingDelete = it },
        onRenameProject = { renaming = it },
        onDuplicateProject = { viewModel.duplicateProject(it.id) },
        posters = posters,
        snackbarHostState = snackbar,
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
    renaming?.let { project ->
        ProjectNameDialog(
            title = "Projekt umbenennen",
            initial = project.name,
            onConfirm = { viewModel.renameProject(project.id, it); renaming = null },
            onDismiss = { renaming = null },
        )
    }
    if (creating) {
        ProjectNameDialog(
            title = "Neues Projekt erstellen",
            onConfirm = { viewModel.createProject(it); creating = false },
            onDismiss = { creating = false },
        )
    }
}

/** Zustandsloser Projektbrowser. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectBrowserContent(
    state: ProjectBrowserUiState,
    query: String,
    onQueryChange: (String) -> Unit,
    onSortChange: (ProjectSort) -> Unit,
    onBack: () -> Unit,
    onCreateProject: () -> Unit,
    onOpenProject: (String) -> Unit,
    onOpenProjectSettings: (String) -> Unit,
    onDeleteProject: (Project) -> Unit,
    onRenameProject: (Project) -> Unit = {},
    onDuplicateProject: (Project) -> Unit = {},
    posters: Map<String, ProjectPosterRef> = emptyMap(),
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    Scaffold(
        containerColor = VeColors.Background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Projekte öffnen") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Zurück")
                    }
                },
                actions = {
                    IconButton(onClick = onCreateProject) {
                        Icon(Icons.Rounded.Add, contentDescription = "Neues Projekt")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = VeColors.Background),
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                placeholder = { Text("Projekte durchsuchen") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { onQueryChange("") }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Suche leeren")
                        }
                    }
                },
                singleLine = true,
                shape = MaterialTheme.shapes.medium,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = VeColors.Accent,
                    unfocusedBorderColor = VeColors.Outline,
                    focusedContainerColor = VeColors.SurfaceRaised,
                    unfocusedContainerColor = VeColors.SurfaceRaised,
                ),
            )

            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(ProjectSort.entries) { sort ->
                    FilterChip(
                        selected = state.sort == sort,
                        onClick = { onSortChange(sort) },
                        label = { Text(sort.label) },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = VeColors.SurfaceRaised,
                            labelColor = VeColors.TextSecondary,
                            selectedContainerColor = VeColors.AccentMuted,
                            selectedLabelColor = VeColors.OnAccentMuted,
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = state.sort == sort,
                            borderColor = VeColors.Outline,
                            selectedBorderColor = VeColors.Accent,
                        ),
                    )
                }
            }

            when {
                state.isLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = VeColors.Accent)
                }

                state.totalCount == 0 -> EmptyState(
                    icon = Icons.Rounded.VideoLibrary,
                    title = "Keine Projekte vorhanden",
                    message = "Erstelle ein neues Projekt, um mit dem Schnitt zu beginnen.",
                    modifier = Modifier.fillMaxWidth().padding(top = 32.dp),
                )

                state.projects.isEmpty() -> EmptyState(
                    icon = Icons.Rounded.SearchOff,
                    title = "Keine Treffer",
                    message = "Kein Projekt enthält „$query“.",
                    modifier = Modifier.fillMaxWidth().padding(top = 32.dp),
                )

                else -> LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 340.dp),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(state.projects, key = { it.id }) { project ->
                        ProjectListRow(
                            project = project,
                            poster = posters[project.id],
                            actions = ProjectActions(
                                onOpen = { onOpenProject(project.id) },
                                onRename = { onRenameProject(project) },
                                onDuplicate = { onDuplicateProject(project) },
                                onOpenSettings = { onOpenProjectSettings(project.id) },
                                onDelete = { onDeleteProject(project) },
                            ),
                        )
                    }
                }
            }
        }
    }

}
