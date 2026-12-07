package com.tingeltangel.videoeditor.feature.media

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tingeltangel.videoeditor.core.designsystem.AsyncFileImage
import com.tingeltangel.videoeditor.core.designsystem.EmptyState
import com.tingeltangel.videoeditor.core.designsystem.VeColors
import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.core.model.MediaFileFormat
import com.tingeltangel.videoeditor.core.model.MediaType
import com.tingeltangel.videoeditor.core.model.Timecode
import kotlinx.coroutines.launch

class MediaPoolCallbacks(
    val onBack: () -> Unit,
    val onImport: () -> Unit,
    val onFilterChange: (MediaFilter) -> Unit,
    val onOpen: (MediaAsset) -> Unit,
    val onToggleSelection: (MediaAsset) -> Unit,
    val onClearSelection: () -> Unit,
    val onAddToTimeline: (List<String>) -> Unit,
    val onRemove: (List<String>) -> Unit,
)

@Composable
fun MediaPoolScreen(
    viewModel: MediaPoolViewModel,
    onBack: () -> Unit,
    onOpenAsset: (String) -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var pendingRemoval by remember { mutableStateOf<List<String>?>(null) }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris: List<Uri> ->
        viewModel.import(uris.map { it.toString() })
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is MediaPoolEvent.Message -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    launch { snackbarHostState.showSnackbar(event.text) }
                }
            }
        }
    }

    MediaPoolContent(
        state = state,
        callbacks = MediaPoolCallbacks(
            onBack = { if (state.isSelecting) viewModel.clearSelection() else onBack() },
            onImport = { importLauncher.launch(MediaFileFormat.pickerMimeTypes) },
            onFilterChange = viewModel::setFilter,
            onOpen = { onOpenAsset(it.id) },
            onToggleSelection = { viewModel.toggleSelection(it.id) },
            onClearSelection = viewModel::clearSelection,
            onAddToTimeline = viewModel::addToTimeline,
            onRemove = { ids ->
                // Nur nachfragen, wenn Clips in der Timeline betroffen sind.
                if (ids.sumOf { state.usage(it) } > 0) pendingRemoval = ids else viewModel.remove(ids)
            },
        ),
        snackbarHostState = snackbarHostState,
        thumbnail = { asset, modifier ->
            AsyncFileImage(
                key = "pool:${asset.id}",
                loadPath = { viewModel.thumbnailPath(asset) },
                modifier = modifier,
                placeholder = { MediaPlaceholder(asset.type, modifier) },
            )
        },
    )

    pendingRemoval?.let { ids ->
        val clips = ids.sumOf { state.usage(it) }
        AlertDialog(
            onDismissRequest = { pendingRemoval = null },
            containerColor = VeColors.SurfaceRaised,
            title = { Text(if (ids.size == 1) "Medium entfernen?" else "${ids.size} Medien entfernen?") },
            text = {
                Text(
                    "$clips Clip${if (clips == 1) "" else "s"} in der Timeline verwenden ${if (ids.size == 1) "dieses Medium" else "diese Medien"} und werden ebenfalls entfernt. Die Originaldateien bleiben erhalten.",
                    color = VeColors.TextSecondary,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.remove(ids)
                    pendingRemoval = null
                }) { Text("Entfernen", color = VeColors.Danger) }
            },
            dismissButton = { TextButton(onClick = { pendingRemoval = null }) { Text("Abbrechen") } },
        )
    }
}

/** Zustandslose Medienübersicht; [thumbnail] zeichnet das Vorschaubild eines Mediums. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaPoolContent(
    state: MediaPoolUiState,
    callbacks: MediaPoolCallbacks,
    snackbarHostState: SnackbarHostState,
    thumbnail: @Composable (MediaAsset, Modifier) -> Unit,
) {
    Scaffold(
        containerColor = VeColors.Background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            if (state.isSelecting) {
                TopAppBar(
                    title = { Text("${state.selection.size} ausgewählt") },
                    navigationIcon = {
                        IconButton(onClick = callbacks.onClearSelection) { Icon(Icons.Rounded.Close, contentDescription = "Auswahl aufheben") }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = VeColors.AccentMuted),
                )
            } else {
                TopAppBar(
                    title = {
                        Column {
                            Text("Medien", style = MaterialTheme.typography.titleMedium)
                            state.project?.let {
                                Text(
                                    "${it.name} · ${state.pool.size} ${if (state.pool.size == 1) "Medium" else "Medien"}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = VeColors.TextSecondary,
                                    maxLines = 1,
                                )
                            }
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = callbacks.onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Zurück") }
                    },
                    actions = {
                        IconButton(onClick = callbacks.onImport, enabled = state.importProgress == null) {
                            Icon(Icons.Rounded.FileDownload, contentDescription = "Medien importieren")
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = VeColors.Background),
                )
            }
        },
        floatingActionButton = {
            if (!state.isSelecting && state.pool.isNotEmpty() && state.importProgress == null) {
                ExtendedFloatingActionButton(
                    onClick = callbacks.onImport,
                    containerColor = VeColors.Accent,
                    contentColor = Color.White,
                    icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                    text = { Text("Importieren") },
                )
            }
        },
        bottomBar = {
            if (state.isSelecting) {
                SelectionBar(
                    count = state.selection.size,
                    onAddToTimeline = { callbacks.onAddToTimeline(orderedSelection(state)) },
                    onRemove = { callbacks.onRemove(state.selection.toList()) },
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
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }

            when {
                state.isLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = VeColors.Accent)
                }

                state.pool.isEmpty() -> EmptyPool(onImport = callbacks.onImport, importing = state.importProgress != null)

                else -> {
                    FilterRow(state, callbacks.onFilterChange)
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 156.dp),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("media_grid"),
                    ) {
                        items(state.visibleAssets, key = { it.id }) { asset ->
                            MediaCard(
                                asset = asset,
                                usageCount = state.usage(asset.id),
                                selected = asset.id in state.selection,
                                selecting = state.isSelecting,
                                offline = asset.id in state.offline,
                                callbacks = callbacks,
                                thumbnail = thumbnail,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Auswahl in der Reihenfolge des Medienpools, damit Clips in Import-Reihenfolge landen. */
private fun orderedSelection(state: MediaPoolUiState): List<String> =
    state.pool.map { it.id }.filter { it in state.selection }

@Composable
private fun FilterRow(state: MediaPoolUiState, onFilterChange: (MediaFilter) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(MediaFilter.entries) { filter ->
            val selected = state.filter == filter
            FilterChip(
                selected = selected,
                onClick = { onFilterChange(filter) },
                label = { Text("${filter.label} ${state.count(filter)}") },
                colors = FilterChipDefaults.filterChipColors(
                    containerColor = VeColors.SurfaceRaised,
                    labelColor = VeColors.TextSecondary,
                    selectedContainerColor = VeColors.AccentMuted,
                    selectedLabelColor = VeColors.OnAccentMuted,
                ),
                border = FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = selected,
                    borderColor = VeColors.Outline,
                    selectedBorderColor = VeColors.Accent,
                ),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MediaCard(
    asset: MediaAsset,
    usageCount: Int,
    selected: Boolean,
    selecting: Boolean,
    offline: Boolean,
    callbacks: MediaPoolCallbacks,
    thumbnail: @Composable (MediaAsset, Modifier) -> Unit,
) {
    val shape = MaterialTheme.shapes.medium
    Column(
        modifier = Modifier
            .clip(shape)
            .background(if (selected) VeColors.AccentMuted else VeColors.SurfaceRaised)
            .border(if (selected) 2.dp else 1.dp, if (selected) VeColors.Accent else VeColors.Outline, shape)
            .combinedClickable(
                onClick = { if (selecting) callbacks.onToggleSelection(asset) else callbacks.onOpen(asset) },
                onLongClick = { callbacks.onToggleSelection(asset) },
            )
            .testTag("media_card_${asset.name}"),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 10f)
                .background(VeColors.Surface),
        ) {
            MediaThumbnailFrame(asset, Modifier.fillMaxSize(), thumbnail)
            Badge(
                text = asset.format?.label ?: asset.type.label,
                icon = asset.type.icon,
                background = asset.type.tint.copy(alpha = 0.9f),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp),
            )
            if (asset.type != MediaType.IMAGE) {
                Badge(
                    text = Timecode.formatDuration(asset.durationUs),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp),
                )
            }
            if (offline) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.6f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Badge(text = "Offline", icon = Icons.Rounded.CloudOff, background = VeColors.Danger)
                }
            }
            if (selecting) {
                Icon(
                    Icons.Rounded.CheckCircle,
                    contentDescription = if (selected) "Ausgewählt" else null,
                    tint = if (selected) VeColors.Accent else Color.White.copy(alpha = 0.35f),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(22.dp)
                        .background(if (selected) Color.White else Color.Transparent, CircleShape),
                )
            }
        }
        Row(Modifier.padding(start = 10.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            MediaCaption(asset, usageCount, Modifier.weight(1f))
            if (!selecting) MediaCardMenu(asset, callbacks)
        }
    }
}

@Composable
private fun MediaCardMenu(asset: MediaAsset, callbacks: MediaPoolCallbacks) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Rounded.MoreVert, contentDescription = "Optionen für ${asset.name}", tint = VeColors.TextSecondary)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(if (asset.type == MediaType.IMAGE) "Ansehen & Infos" else "Abspielen & Infos") },
                leadingIcon = { Icon(Icons.Rounded.PlayArrow, contentDescription = null) },
                onClick = {
                    expanded = false
                    callbacks.onOpen(asset)
                },
            )
            DropdownMenuItem(
                text = { Text("Zur Timeline hinzufügen") },
                leadingIcon = { Icon(Icons.Rounded.PlaylistAdd, contentDescription = null) },
                onClick = {
                    expanded = false
                    callbacks.onAddToTimeline(listOf(asset.id))
                },
            )
            DropdownMenuItem(
                text = { Text("Auswählen") },
                leadingIcon = { Icon(Icons.Rounded.CheckCircle, contentDescription = null) },
                onClick = {
                    expanded = false
                    callbacks.onToggleSelection(asset)
                },
            )
            HorizontalDivider(color = VeColors.Outline)
            DropdownMenuItem(
                text = { Text("Aus Projekt entfernen") },
                leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null) },
                colors = MenuDefaults.itemColors(textColor = VeColors.Danger, leadingIconColor = VeColors.Danger),
                onClick = {
                    expanded = false
                    callbacks.onRemove(listOf(asset.id))
                },
            )
        }
    }
}

@Composable
private fun SelectionBar(count: Int, onAddToTimeline: () -> Unit, onRemove: () -> Unit) {
    Surface(color = VeColors.Surface) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onRemove) {
                Icon(Icons.Rounded.Delete, contentDescription = null, tint = VeColors.Danger, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(6.dp))
                Text("Entfernen", color = VeColors.Danger)
            }
            Spacer(Modifier.weight(1f))
            Button(onClick = onAddToTimeline, shape = MaterialTheme.shapes.medium) {
                Icon(Icons.Rounded.PlaylistAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(8.dp))
                Text(if (count == 1) "Zur Timeline" else "$count zur Timeline")
            }
        }
    }
}

@Composable
private fun EmptyPool(onImport: () -> Unit, importing: Boolean) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        EmptyState(
            icon = Icons.Rounded.VideoLibrary,
            title = "Noch keine Medien",
            message = "Importiere Videos, Musik, Sprachaufnahmen und Fotos aus dem Dateimanager. Die Originale bleiben, wo sie sind.",
            action = {
                FilledTonalButton(onClick = onImport, enabled = !importing) {
                    Icon(Icons.Rounded.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(8.dp))
                    Text("Medien importieren")
                }
            },
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            MediaFileFormat.entries.forEach { format ->
                Text(
                    format.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = VeColors.TextSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .clip(MaterialTheme.shapes.extraSmall)
                        .border(1.dp, VeColors.Outline, MaterialTheme.shapes.extraSmall)
                        .padding(horizontal = 6.dp, vertical = 3.dp),
                )
            }
        }
    }
}
