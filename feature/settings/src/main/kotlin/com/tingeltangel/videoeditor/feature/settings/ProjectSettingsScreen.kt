package com.tingeltangel.videoeditor.feature.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.foundation.BorderStroke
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
import com.tingeltangel.videoeditor.core.designsystem.ChoiceChips
import com.tingeltangel.videoeditor.core.designsystem.EmptyState
import com.tingeltangel.videoeditor.core.designsystem.InfoRow
import com.tingeltangel.videoeditor.core.designsystem.SettingsGroup
import com.tingeltangel.videoeditor.core.designsystem.SwitchRow
import com.tingeltangel.videoeditor.core.designsystem.VeColors
import com.tingeltangel.videoeditor.core.designsystem.VeFormat
import com.tingeltangel.videoeditor.core.model.AspectRatioPreset
import com.tingeltangel.videoeditor.core.model.AudioChannels
import com.tingeltangel.videoeditor.core.model.AudioSettings
import com.tingeltangel.videoeditor.core.model.FrameRate
import com.tingeltangel.videoeditor.core.model.QualityPreset
import com.tingeltangel.videoeditor.core.model.Timecode

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectSettingsScreen(
    viewModel: ProjectSettingsViewModel,
    onBack: () -> Unit,
    onProjectDeleted: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }

    LaunchedEffect(state.isDeleted) {
        if (state.isDeleted) onProjectDeleted()
    }
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                SettingsEvent.Saved -> snackbarHostState.showSnackbar("Einstellungen gespeichert")
            }
        }
    }

    BackHandler(enabled = state.hasChanges) { confirmDiscard = true }

    ProjectSettingsContent(
        state = state,
        callbacks = ProjectSettingsCallbacks(
            onNameChange = viewModel::onNameChange,
            onAspectChange = viewModel::onAspectChange,
            onQualityChange = viewModel::onQualityChange,
            onFrameRateChange = viewModel::onFrameRateChange,
            onSampleRateChange = viewModel::onSampleRateChange,
            onChannelsChange = viewModel::onChannelsChange,
        ),
        snackbarHostState = snackbarHostState,
        onBack = { if (state.hasChanges) confirmDiscard = true else onBack() },
        onSave = viewModel::save,
        onDeleteClick = { confirmDelete = true },
    )

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = VeColors.SurfaceRaised,
            title = { Text("Projekt löschen?") },
            text = { Text("Das Projekt wird dauerhaft entfernt. Deine Originaldateien bleiben erhalten.", color = VeColors.TextSecondary) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    viewModel.delete()
                }) { Text("Löschen", color = VeColors.Danger) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Abbrechen") } },
        )
    }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            containerColor = VeColors.SurfaceRaised,
            title = { Text("Änderungen verwerfen?") },
            text = { Text("Du hast ungespeicherte Änderungen.", color = VeColors.TextSecondary) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDiscard = false
                    viewModel.save()
                    onBack()
                }) { Text("Speichern") }
            },
            dismissButton = {
                TextButton(onClick = {
                    confirmDiscard = false
                    onBack()
                }) { Text("Verwerfen", color = VeColors.Danger) }
            },
        )
    }
}

class ProjectSettingsCallbacks(
    val onNameChange: (String) -> Unit,
    val onAspectChange: (AspectRatioPreset) -> Unit,
    val onQualityChange: (QualityPreset) -> Unit,
    val onFrameRateChange: (FrameRate) -> Unit,
    val onSampleRateChange: (Int) -> Unit,
    val onChannelsChange: (AudioChannels) -> Unit,
)

/** Zustandslose Einstellungsseite. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectSettingsContent(
    state: ProjectSettingsUiState,
    callbacks: ProjectSettingsCallbacks,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onSave: () -> Unit,
    onDeleteClick: () -> Unit,
) {

    Scaffold(
        containerColor = VeColors.Background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Projekteinstellungen", style = MaterialTheme.typography.titleMedium)
                        state.original?.let {
                            Text(it.name, style = MaterialTheme.typography.labelSmall, color = VeColors.TextSecondary, maxLines = 1)
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Zurück")
                    }
                },
                actions = {
                    TextButton(onClick = onSave, enabled = state.hasChanges && !state.isSaving) {
                        Text("Speichern")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = VeColors.Background),
            )
        },
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(padding),
            contentAlignment = Alignment.TopCenter,
        ) {
            when {
                state.isLoading -> CircularProgressIndicator(color = VeColors.Accent, modifier = Modifier.padding(top = 48.dp))
                state.notFound -> EmptyState(
                    icon = Icons.Rounded.ErrorOutline,
                    title = "Projekt nicht gefunden",
                    message = "Das Projekt wurde gelöscht oder konnte nicht geladen werden.",
                )

                else -> SettingsContent(
                    state = state,
                    callbacks = callbacks,
                    onDeleteClick = onDeleteClick,
                )
            }
        }
    }
}

@Composable
private fun SettingsContent(
    state: ProjectSettingsUiState,
    callbacks: ProjectSettingsCallbacks,
    onDeleteClick: () -> Unit,
) {
    val project = state.original ?: return
    Column(
        modifier = Modifier
            .widthIn(max = 720.dp)
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        SettingsGroup("Allgemein") {
            OutlinedTextField(
                value = state.name,
                onValueChange = callbacks.onNameChange,
                label = { Text("Projektname") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = VeColors.Accent,
                    unfocusedBorderColor = VeColors.Outline,
                ),
            )
        }

        SettingsGroup("Video") {
            FieldLabel("Seitenverhältnis")
            ChoiceChips(
                options = AspectRatioPreset.entries,
                selected = state.aspect,
                label = { "${it.label} ${it.description}" },
                onSelect = callbacks.onAspectChange,
            )
            FieldLabel("Auflösung")
            ChoiceChips(
                options = QualityPreset.entries,
                selected = state.quality,
                label = { it.label },
                onSelect = callbacks.onQualityChange,
            )
            FieldLabel("Bildrate")
            ChoiceChips(
                options = FrameRate.presets,
                selected = state.settings.frameRate,
                label = { it.label },
                onSelect = callbacks.onFrameRateChange,
            )
            InfoRow("Ausgabeformat", state.settings.resolution.label)
            if (project.clipCount > 0 && state.settings != project.settings) {
                Text(
                    "Bestehende Clips werden später von der Render-Engine an das neue Format angepasst.",
                    style = MaterialTheme.typography.bodySmall,
                    color = VeColors.TextTertiary,
                )
            }
        }

        SettingsGroup("Audio") {
            FieldLabel("Abtastrate")
            ChoiceChips(
                options = AudioSettings.sampleRates,
                selected = state.settings.audio.sampleRate,
                label = { if (it == 44_100) "44,1 kHz" else "${it / 1000} kHz" },
                onSelect = callbacks.onSampleRateChange,
            )
            FieldLabel("Kanäle")
            ChoiceChips(
                options = AudioChannels.entries,
                selected = state.settings.audio.channels,
                label = { it.label },
                onSelect = callbacks.onChannelsChange,
            )
        }

        SettingsGroup("Bearbeitung") {
            SwitchRow(
                title = "Proxy-Medien",
                subtitle = "Noch nicht verfügbar: niedriger aufgelöste Arbeitskopien für 4K-Material.",
                checked = state.settings.proxyEditing,
                onCheckedChange = {},
                enabled = false,
            )
        }

        SettingsGroup("Informationen") {
            InfoRow("Erstellt", VeFormat.dateTime(project.createdAt))
            InfoRow("Zuletzt geändert", VeFormat.dateTime(project.modifiedAt))
            InfoRow("Dauer", Timecode.format(project.durationUs, project.settings.frameRate))
            InfoRow("Clips", project.clipCount.toString())
            InfoRow("Medien im Pool", project.mediaPool.size.toString())
        }

        OutlinedButton(
            onClick = onDeleteClick,
            modifier = Modifier.fillMaxWidth(),
            border = BorderStroke(1.dp, VeColors.Danger.copy(alpha = 0.6f)),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = VeColors.Danger),
            shape = MaterialTheme.shapes.medium,
        ) {
            Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
            Text("  Projekt löschen")
        }
    }
}

@Composable
private fun FieldLabel(text: String) {
    Text(text, style = MaterialTheme.typography.labelMedium, color = VeColors.TextSecondary)
}
