package com.tingeltangel.videoeditor.feature.sfx

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tingeltangel.videoeditor.core.designsystem.EmptyState
import com.tingeltangel.videoeditor.core.designsystem.VeColors
import com.tingeltangel.videoeditor.core.model.SfxLibraryOps
import com.tingeltangel.videoeditor.core.model.SoundEffect
import kotlinx.coroutines.launch

/** Aktionen der Bibliotheksoberfläche (für die echte App und Bildschirmfotos). */
class SfxLibraryCallbacks(
    val onBack: () -> Unit = {},
    val onImport: () -> Unit = {},
    val onQuery: (String) -> Unit = {},
    val onCategoryFilter: (String?) -> Unit = {},
    val onTogglePlay: (SoundEffect) -> Unit = {},
    val onRename: (SoundEffect, String) -> Unit = { _, _ -> },
    val onAssignCategory: (SoundEffect, String?) -> Unit = { _, _ -> },
    val onAddCategory: (String) -> Unit = {},
    val onRemoveCategory: (String) -> Unit = {},
    val onRequestDelete: (SoundEffect) -> Unit = {},
    val onConfirmDelete: () -> Unit = {},
    val onCancelDelete: () -> Unit = {},
)

@Composable
fun SfxLibraryScreen(viewModel: SfxLibraryViewModel, onBack: () -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris: List<Uri> ->
        viewModel.import(uris.map { it.toString() })
    }
    LaunchedEffect(viewModel) {
        viewModel.messages.collect { text ->
            snackbar.currentSnackbarData?.dismiss()
            launch { snackbar.showSnackbar(text) }
        }
    }
    SfxLibraryContent(
        state = state,
        waveforms = viewModel.waveforms,
        snackbarHostState = snackbar,
        callbacks = SfxLibraryCallbacks(
            onBack = onBack,
            onImport = { launcher.launch(SfxLibraryOps.pickerMimeTypes) },
            onQuery = viewModel::setQuery,
            onCategoryFilter = viewModel::setCategoryFilter,
            onTogglePlay = viewModel::togglePlay,
            onRename = { e, n -> viewModel.rename(e, n) },
            onAssignCategory = { e, c -> viewModel.assignCategory(e, c) },
            onAddCategory = { viewModel.addCategory(it) },
            onRemoveCategory = { viewModel.removeCategory(it) },
            onRequestDelete = viewModel::requestDelete,
            onConfirmDelete = viewModel::confirmDelete,
            onCancelDelete = viewModel::cancelDelete,
        ),
    )
}

private sealed interface SfxDialog {
    data class Rename(val effect: SoundEffect) : SfxDialog
    data class Category(val effect: SoundEffect) : SfxDialog
    data class NewCategory(val assignTo: SoundEffect?) : SfxDialog
}

/** Zustandslose Bibliotheksansicht. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SfxLibraryContent(
    state: SfxLibraryUiState,
    waveforms: SfxWaveforms,
    snackbarHostState: SnackbarHostState,
    callbacks: SfxLibraryCallbacks,
) {
    var dialog by remember { mutableStateOf<SfxDialog?>(null) }
    val library = state.library
    Scaffold(
        containerColor = VeColors.Background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("SFX-Bibliothek", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "${library.effects.size} ${if (library.effects.size == 1) "Soundeffekt" else "Soundeffekte"} · in allen Projekten verfügbar",
                            style = MaterialTheme.typography.labelSmall,
                            color = VeColors.TextSecondary,
                            maxLines = 1,
                        )
                    }
                },
                navigationIcon = { IconButton(onClick = callbacks.onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Zurück") } },
                actions = {
                    IconButton(onClick = callbacks.onImport, enabled = state.importProgress == null) {
                        Icon(Icons.Rounded.FileDownload, contentDescription = "Soundeffekte importieren")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = VeColors.Background),
            )
        },
        floatingActionButton = {
            if (library.effects.isNotEmpty() && state.importProgress == null) {
                ExtendedFloatingActionButton(
                    onClick = callbacks.onImport,
                    containerColor = VeColors.Accent,
                    contentColor = Color.White,
                    icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                    text = { Text("Importieren") },
                )
            }
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            state.importProgress?.let { progress ->
                LinearProgressIndicator(
                    progress = { if (progress.total == 0) 0f else (progress.done + 0.5f) / progress.total },
                    color = VeColors.Accent,
                    trackColor = VeColors.SurfaceHigh,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    "Importiere ${progress.done + 1} von ${progress.total} …",
                    style = MaterialTheme.typography.labelMedium,
                    color = VeColors.TextSecondary,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                )
            }
            if (library.effects.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    EmptyState(
                        icon = Icons.Rounded.GraphicEq,
                        title = "Noch keine Soundeffekte",
                        message = "Importiere eigene Soundeffekte (${SfxLibraryOps.SUPPORTED_LABEL}). Sie werden in die App kopiert und stehen in jedem Projekt zur Verfügung.",
                        action = { Button(onClick = callbacks.onImport, enabled = state.importProgress == null) { Text("Soundeffekte importieren") } },
                    )
                }
                return@Column
            }
            OutlinedTextField(
                value = state.query,
                onValueChange = callbacks.onQuery,
                placeholder = { Text("Soundeffekte durchsuchen") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (state.query.isNotEmpty()) IconButton(onClick = { callbacks.onQuery("") }) { Icon(Icons.Rounded.Close, contentDescription = "Suche leeren") }
                },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp)
                    .testTag("sfx_search"),
            )
            SfxCategoryFilter(
                categories = library.categories,
                selected = state.category,
                onSelect = callbacks.onCategoryFilter,
                onAddCategory = { dialog = SfxDialog.NewCategory(null) },
            )
            val selectedCategory = state.category?.takeIf { it != SfxLibraryOps.UNCATEGORIZED }
            if (selectedCategory != null) {
                TextButton(onClick = { callbacks.onRemoveCategory(selectedCategory) }, modifier = Modifier.padding(start = 4.dp)) {
                    Text("Kategorie „$selectedCategory“ löschen", color = VeColors.TextSecondary)
                }
            }
            HorizontalDivider(color = VeColors.Outline)
            val visible = state.visible
            if (visible.isEmpty()) {
                Text(
                    "Keine Treffer",
                    style = MaterialTheme.typography.bodyMedium,
                    color = VeColors.TextSecondary,
                    modifier = Modifier.padding(16.dp),
                )
            }
            LazyColumn(
                contentPadding = PaddingValues(bottom = 88.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("sfx_list"),
            ) {
                items(visible, key = { it.id }) { effect ->
                    EnsureWaveform(waveforms, effect)
                    var menu by remember { mutableStateOf(false) }
                    SfxRow(
                        effect = effect,
                        waveform = waveforms[effect],
                        playing = state.preview.isPlaying(effect.id),
                        progress = state.preview.progressOf(effect.id),
                        onTogglePlay = { callbacks.onTogglePlay(effect) },
                        onClick = { callbacks.onTogglePlay(effect) },
                        trailing = {
                            Box {
                                IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, contentDescription = "Aktionen für ${effect.name}") }
                                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                    DropdownMenuItem(text = { Text("Umbenennen") }, onClick = { menu = false; dialog = SfxDialog.Rename(effect) })
                                    DropdownMenuItem(text = { Text("Kategorie …") }, onClick = { menu = false; dialog = SfxDialog.Category(effect) })
                                    DropdownMenuItem(
                                        text = { Text("Löschen", color = VeColors.Danger) },
                                        onClick = { menu = false; callbacks.onRequestDelete(effect) },
                                    )
                                }
                            }
                        },
                    )
                    HorizontalDivider(color = VeColors.Outline.copy(alpha = 0.5f))
                }
            }
        }
    }

    when (val d = dialog) {
        is SfxDialog.Rename -> SfxTextDialog(
            title = "Soundeffekt umbenennen",
            label = "Name",
            initial = d.effect.name,
            confirm = "Umbenennen",
            onConfirm = { callbacks.onRename(d.effect, it); dialog = null },
            onDismiss = { dialog = null },
        )
        is SfxDialog.Category -> SfxCategoryDialog(
            effect = d.effect,
            categories = library.categories,
            onSelect = { callbacks.onAssignCategory(d.effect, it); dialog = null },
            onNew = { dialog = SfxDialog.NewCategory(d.effect) },
            onDismiss = { dialog = null },
        )
        is SfxDialog.NewCategory -> SfxTextDialog(
            title = "Neue Kategorie",
            label = "Kategorie",
            initial = "",
            confirm = "Erstellen",
            onConfirm = { name ->
                if (d.assignTo != null) callbacks.onAssignCategory(d.assignTo, name) else callbacks.onAddCategory(name)
                dialog = null
            },
            onDismiss = { dialog = null },
        )
        null -> Unit
    }
    state.deleteTarget?.let { effect ->
        SfxDeleteDialog(effect, state.deleteUsage, onConfirm = callbacks.onConfirmDelete, onDismiss = callbacks.onCancelDelete)
    }
}
