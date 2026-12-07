package com.tingeltangel.videoeditor.feature.newproject

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tingeltangel.videoeditor.core.designsystem.AspectRatioGlyph
import com.tingeltangel.videoeditor.core.designsystem.ChoiceChips
import com.tingeltangel.videoeditor.core.designsystem.SectionHeader
import com.tingeltangel.videoeditor.core.designsystem.SelectableCard
import com.tingeltangel.videoeditor.core.designsystem.VeColors
import com.tingeltangel.videoeditor.core.model.AspectRatioPreset
import com.tingeltangel.videoeditor.core.model.FrameRate
import com.tingeltangel.videoeditor.core.model.QualityPreset

@Composable
fun NewProjectScreen(
    viewModel: NewProjectViewModel,
    onClose: () -> Unit,
    onProjectCreated: (String) -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(state.createdProjectId) {
        state.createdProjectId?.let(onProjectCreated)
    }

    NewProjectContent(
        state = state,
        callbacks = NewProjectCallbacks(
            onNameChange = viewModel::onNameChange,
            onAspectChange = viewModel::onAspectChange,
            onQualityChange = viewModel::onQualityChange,
            onFrameRateChange = viewModel::onFrameRateChange,
        ),
        onCreate = viewModel::createProject,
        onClose = onClose,
    )
}

class NewProjectCallbacks(
    val onNameChange: (String) -> Unit,
    val onAspectChange: (AspectRatioPreset) -> Unit,
    val onQualityChange: (QualityPreset) -> Unit,
    val onFrameRateChange: (FrameRate) -> Unit,
)

/** Zustandsloser Dialog „Neues Projekt“. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewProjectContent(
    state: NewProjectUiState,
    callbacks: NewProjectCallbacks,
    onCreate: () -> Unit,
    onClose: () -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth > maxHeight && maxWidth >= 560.dp

        Scaffold(
            containerColor = VeColors.Background,
            topBar = {
                TopAppBar(
                    title = { Text("Neues Projekt") },
                    navigationIcon = {
                        IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, contentDescription = "Schließen") }
                    },
                    actions = {
                        if (wide) {
                            CreateButton(isCreating = state.isCreating, onClick = onCreate, compact = true)
                            Spacer(Modifier.width(12.dp))
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = VeColors.Background),
                )
            },
            bottomBar = {
                if (!wide) {
                    Surface(color = VeColors.Surface) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .padding(16.dp),
                        ) {
                            CreateButton(isCreating = state.isCreating, onClick = onCreate, compact = false)
                        }
                    }
                }
            },
        ) { padding ->
            if (wide) {
                Row(
                    Modifier
                        .fillMaxSize()
                        .padding(padding),
                ) {
                    FormatPreview(
                        state = state,
                        modifier = Modifier
                            .weight(0.42f)
                            .fillMaxHeight()
                            .padding(start = 16.dp, end = 8.dp, bottom = 16.dp),
                    )
                    Column(
                        Modifier
                            .weight(0.58f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState())
                            .padding(start = 8.dp, end = 16.dp, bottom = 24.dp),
                    ) {
                        ProjectForm(state, callbacks)
                    }
                }
            } else {
                Column(
                    Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp),
                ) {
                    FormatPreview(state = state, modifier = Modifier.fillMaxWidth().height(190.dp))
                    Spacer(Modifier.height(8.dp))
                    ProjectForm(state, callbacks)
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }
}

@Composable
private fun CreateButton(isCreating: Boolean, onClick: () -> Unit, compact: Boolean) {
    Button(
        onClick = onClick,
        enabled = !isCreating,
        modifier = if (compact) Modifier.height(40.dp) else Modifier.fillMaxWidth().height(52.dp),
        shape = MaterialTheme.shapes.medium,
    ) {
        if (isCreating) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
        } else {
            Text("Projekt erstellen", style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun FormatPreview(state: NewProjectUiState, modifier: Modifier = Modifier) {
    val shape = MaterialTheme.shapes.large
    Column(
        modifier = modifier
            .clip(shape)
            .background(VeColors.ViewerBackground)
            .border(1.dp, VeColors.Outline, shape)
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .weight(1f),
            contentAlignment = Alignment.Center,
        ) {
            AspectRatioGlyph(
                ratio = state.resolution.aspectRatio,
                color = VeColors.Accent,
                filled = true,
                strokeWidth = 2.dp,
                modifier = Modifier.fillMaxSize(0.85f),
            )
        }
        Spacer(Modifier.height(12.dp))
        Text(state.resolution.label, style = MaterialTheme.typography.titleMedium, color = VeColors.TextPrimary)
        Text(
            "${state.aspect.label} ${state.aspect.description} · ${state.frameRate.label}",
            style = MaterialTheme.typography.bodySmall,
            color = VeColors.TextSecondary,
        )
    }
}

@Composable
private fun ProjectForm(state: NewProjectUiState, callbacks: NewProjectCallbacks) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionHeader("Projektname", Modifier.padding(top = 12.dp))
        OutlinedTextField(
            value = state.name,
            onValueChange = callbacks.onNameChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            shape = MaterialTheme.shapes.medium,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = VeColors.Accent,
                unfocusedBorderColor = VeColors.Outline,
                focusedContainerColor = VeColors.SurfaceRaised,
                unfocusedContainerColor = VeColors.SurfaceRaised,
            ),
        )

        SectionHeader("Seitenverhältnis", Modifier.padding(top = 8.dp))
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AspectRatioPreset.entries.forEach { preset ->
                SelectableCard(
                    selected = state.aspect == preset,
                    onClick = { callbacks.onAspectChange(preset) },
                    modifier = Modifier.width(88.dp),
                ) {
                    AspectRatioGlyph(
                        ratio = preset.ratio,
                        color = if (state.aspect == preset) VeColors.Accent else VeColors.TextSecondary,
                        filled = state.aspect == preset,
                        modifier = Modifier.size(40.dp),
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(preset.label, style = MaterialTheme.typography.labelLarge, color = VeColors.TextPrimary)
                    Text(preset.description, style = MaterialTheme.typography.labelSmall, color = VeColors.TextSecondary)
                }
            }
        }

        SectionHeader("Auflösung", Modifier.padding(top = 8.dp))
        ChoiceChips(
            options = QualityPreset.entries,
            selected = state.quality,
            label = { it.label },
            onSelect = callbacks.onQualityChange,
        )

        SectionHeader("Bildrate", Modifier.padding(top = 8.dp))
        ChoiceChips(
            options = FrameRate.presets,
            selected = state.frameRate,
            label = { it.label },
            onSelect = callbacks.onFrameRateChange,
        )

        Text(
            "Alle Werte lassen sich später in den Projekteinstellungen ändern.",
            style = MaterialTheme.typography.bodySmall,
            color = VeColors.TextTertiary,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}
