package com.tingeltangel.videoeditor.feature.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tingeltangel.videoeditor.core.designsystem.ToolButton
import com.tingeltangel.videoeditor.core.designsystem.VeColors
import com.tingeltangel.videoeditor.core.designsystem.VeTextStyles
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.engine.api.PlaybackState

private fun isToolEnabled(tool: EditorTool, project: Project, state: EditorUiState): Boolean = when (tool) {
    EditorTool.SPLIT, EditorTool.TRIM_START, EditorTool.TRIM_END, EditorTool.POSTER -> !project.timeline.isEmpty
    EditorTool.DELETE, EditorTool.RIPPLE_DELETE, EditorTool.COPY, EditorTool.DUPLICATE,
    EditorTool.NUDGE_BACK, EditorTool.NUDGE_FORWARD, EditorTool.LINK,
    -> state.hasSelection
    EditorTool.PASTE -> state.hasClipboard
    EditorTool.MASK -> state.maskClip != null
    EditorTool.DETACH_AUDIO -> state.selectionHasLink
    else -> true
}

/** „Verknüpfen“ zeigt „Lösen“, wenn die Auswahl bereits verknüpft ist. */
private fun toolLabel(tool: EditorTool, state: EditorUiState): String =
    if (tool == EditorTool.LINK && state.selectionHasLink) "Lösen" else tool.label

private fun toolIcon(tool: EditorTool, state: EditorUiState) =
    if (tool == EditorTool.LINK && state.selectionHasLink) EditorTool.DETACH_AUDIO.icon else tool.icon

/** Hochformat: Werkzeuge als horizontale Leiste, Kategorien darunter. */
@Composable
fun ToolPanelHorizontal(project: Project, state: EditorUiState, playback: PlaybackState, actions: EditorActions) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(VeColors.Surface),
    ) {
        if (state.activeCategory == ToolCategory.AUDIO) {
            AudioPanel(project, state, playback, actions, Modifier.fillMaxWidth().height(258.dp))
        } else if (state.activeCategory == ToolCategory.COLOR) {
            ColorPanel(project, state, actions, Modifier.fillMaxWidth().height(258.dp))
        } else if (state.activeCategory == ToolCategory.EFFECTS) {
            VideoFxPanel(project, state, actions, Modifier.fillMaxWidth().height(258.dp), playback.positionUs)
        } else if (state.activeCategory == ToolCategory.KEYFRAMES) {
            KeyframePanel(project, state, playback, actions, Modifier.fillMaxWidth().height(258.dp))
        } else if (state.activeCategory == ToolCategory.TEXT) {
            TextPanel(project, state, playback, actions, Modifier.fillMaxWidth().height(258.dp))
        } else if (state.activeCategory == ToolCategory.MASK) {
            MaskPanel(project, state, playback, actions, Modifier.fillMaxWidth().height(258.dp))
        } else ToolRow(project, state, actions, Modifier.fillMaxWidth())
        HorizontalDivider(color = VeColors.Outline)
        Row(
            Modifier
                .fillMaxWidth()
                .height(44.dp),
        ) {
            ToolCategory.entries.forEach { category ->
                CategoryTab(
                    category = category,
                    selected = category == state.activeCategory,
                    onClick = { actions.onCategoryClick(category) },
                    showIcon = false,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                )
            }
        }
    }
}

/** Querformat: Inspector-artige Seitenleiste mit Kategorie-Symbolen und Werkzeugraster. */
@Composable
fun ToolPanelVertical(project: Project, state: EditorUiState, playback: PlaybackState, actions: EditorActions, modifier: Modifier = Modifier) {
    Column(modifier.background(VeColors.Surface)) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(44.dp),
        ) {
            ToolCategory.entries.forEach { category ->
                CategoryTab(
                    category = category,
                    selected = category == state.activeCategory,
                    onClick = { actions.onCategoryClick(category) },
                    showIcon = true,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                )
            }
        }
        HorizontalDivider(color = VeColors.Outline)
        Text(
            state.activeCategory.label.uppercase(),
            style = VeTextStyles.SectionLabel,
            color = VeColors.TextTertiary,
            modifier = Modifier.padding(start = 12.dp, top = 10.dp, bottom = 2.dp),
        )
        CategoryContent(project, state, playback, actions)
    }
}

/** Kategorien mit eigenem Bedienfeld (statt einer Werkzeugleiste). */
internal val ToolCategory.hasPanel: Boolean
    get() = this == ToolCategory.AUDIO || this == ToolCategory.COLOR || this == ToolCategory.EFFECTS || this == ToolCategory.KEYFRAMES || this == ToolCategory.TEXT || this == ToolCategory.MASK

/** Werkzeuge der aktiven Kategorie als waagrechte, scrollbare Leiste. */
@Composable
internal fun ToolRow(project: Project, state: EditorUiState, actions: EditorActions, modifier: Modifier = Modifier) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        modifier = modifier,
    ) {
        items(EditorTool.forCategory(state.activeCategory), key = { it.name }) { tool ->
            ToolButton(
                icon = toolIcon(tool, state),
                label = toolLabel(tool, state),
                onClick = { actions.onToolClick(tool) },
                enabled = isToolEnabled(tool, project, state),
                comingSoon = !tool.available,
            )
        }
    }
}

/** Inhalt der aktiven Kategorie: Bedienfeld (Audio, Farbe, Effekte, Keyframes) oder Werkzeugraster. */
@Composable
internal fun ColumnScope.CategoryContent(project: Project, state: EditorUiState, playback: PlaybackState, actions: EditorActions) {
    run {
        if (state.activeCategory == ToolCategory.AUDIO) {
            AudioPanel(project, state, playback, actions, Modifier.fillMaxWidth().weight(1f), scrollable = true)
        } else if (state.activeCategory == ToolCategory.COLOR) {
            ColorPanel(project, state, actions, Modifier.fillMaxWidth().weight(1f))
        } else if (state.activeCategory == ToolCategory.EFFECTS) {
            VideoFxPanel(project, state, actions, Modifier.fillMaxWidth().weight(1f), playback.positionUs)
        } else if (state.activeCategory == ToolCategory.KEYFRAMES) {
            KeyframePanel(project, state, playback, actions, Modifier.fillMaxWidth().weight(1f))
        } else if (state.activeCategory == ToolCategory.TEXT) {
            TextPanel(project, state, playback, actions, Modifier.fillMaxWidth().weight(1f))
        } else if (state.activeCategory == ToolCategory.MASK) {
            MaskPanel(project, state, playback, actions, Modifier.fillMaxWidth().weight(1f))
        } else LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            contentPadding = PaddingValues(6.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            items(EditorTool.forCategory(state.activeCategory), key = { it.name }) { tool ->
                ToolButton(
                    icon = toolIcon(tool, state),
                    label = toolLabel(tool, state),
                    onClick = { actions.onToolClick(tool) },
                    enabled = isToolEnabled(tool, project, state),
                    comingSoon = !tool.available,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun CategoryTab(
    category: ToolCategory,
    selected: Boolean,
    onClick: () -> Unit,
    showIcon: Boolean,
    modifier: Modifier = Modifier,
) {
    val color = if (selected) VeColors.TextPrimary else VeColors.TextSecondary
    Box(
        modifier = modifier.clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (showIcon) {
            Icon(
                category.icon,
                contentDescription = category.label,
                tint = if (selected) VeColors.Accent else VeColors.TextSecondary,
                modifier = Modifier.size(20.dp),
            )
        } else {
            // Sieben Kategorien passen auch auf schmale Telefone (≈ 58 dp je Reiter)
            Text(category.label, style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp, letterSpacing = 0.sp), color = color, maxLines = 1, softWrap = false)
        }
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .width(if (selected) 24.dp else 0.dp)
                .height(2.dp)
                .clip(RoundedCornerShape(topStart = 2.dp, topEnd = 2.dp))
                .background(if (selected) VeColors.Accent else Color.Transparent),
        )
    }
}
