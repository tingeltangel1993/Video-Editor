package com.tingeltangel.videoeditor.feature.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tingeltangel.videoeditor.core.designsystem.VeColors
import com.tingeltangel.videoeditor.core.designsystem.VeTextStyles
import com.tingeltangel.videoeditor.core.model.EditorLayout
import com.tingeltangel.videoeditor.core.model.EffectTargets
import com.tingeltangel.videoeditor.core.model.LandscapeSplit
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.Timecode
import com.tingeltangel.videoeditor.engine.api.PlaybackState
import com.tingeltangel.videoeditor.feature.editor.timeline.TimelineMedia
import kotlin.math.min

/**
 * Querformat-Schnittmodus (Vollbild): Schnittfläche links, Vorschau ganz rechts.
 *
 * - **Hochkant-Projekte** (9:16, 4:5 …): Die Vorschau nutzt die volle Bildschirmhöhe und ist dadurch
 *   schmal. Kategorien liegen als Leiste am linken Rand; Bedienfelder (Audio, Farbe, Effekte,
 *   Keyframes) öffnen sich zwischen Leiste und Timeline, Schnittwerkzeuge liegen unter der Timeline.
 * - **Querformat-Projekte** (16:9, 21:9, 1:1 …): Die Vorschau sitzt oben rechts und ist nur so groß wie
 *   nötig, darunter liegen in derselben Spalte die Werkzeuge. Die Timeline bekommt die volle Höhe.
 *
 * Kopfzeile mit Abspielsteuerung, Rückgängig und Export; was bei schmalen Bildschirmen nicht passt,
 * wandert in das Menü „Weitere Aktionen“. Das Bild behält immer das Seitenverhältnis des Projekts.
 */
@Composable
internal fun LandscapeFullscreenEditor(
    project: Project,
    state: EditorUiState,
    playback: PlaybackState,
    actions: EditorActions,
    media: TimelineMedia,
    viewports: TimelineViewports,
    width: Dp,
    height: Dp,
) {
    val split = remember(width, height, project.settings.resolution) {
        EditorLayout.landscape(width.value, height.value, project.settings.resolution.aspectRatio)
    }
    val tall = split.arrangement == LandscapeSplit.Arrangement.TALL
    Row(Modifier.fillMaxSize().testTag(if (tall) "landscape_mode_tall" else "landscape_mode_stacked")) {
        Column(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .testTag("landscape_edit_area"),
        ) {
            FullscreenHeader(project, state, playback, actions, availableWidth = (split.editWidth).dp)
            HorizontalDivider(color = VeColors.Outline)
            if (tall) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f),
                ) {
                    CategoryRail(state, actions, Modifier.width(52.dp).fillMaxHeight())
                    VerticalDivider(color = VeColors.Outline)
                    if (state.activeCategory.hasPanel && state.openEffect == null) {
                        Column(
                            Modifier
                                .width(min(280f, split.editWidth * 0.40f).dp)
                                .fillMaxHeight()
                                .background(VeColors.Surface)
                                .testTag("landscape_inspector"),
                        ) {
                            CategoryContent(project, state, playback, actions)
                        }
                        VerticalDivider(color = VeColors.Outline)
                    }
                    Column(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    ) {
                        EditArea(project, state, playback, actions, media, viewports, Modifier.fillMaxWidth().weight(1f))
                        if (!state.activeCategory.hasPanel && state.openEffect == null) {
                            HorizontalDivider(color = VeColors.Outline)
                            ToolRow(project, state, actions, Modifier.fillMaxWidth().background(VeColors.Surface))
                        }
                    }
                }
            } else {
                EditArea(project, state, playback, actions, media, viewports, Modifier.fillMaxWidth().weight(1f))
            }
        }
        VerticalDivider(color = VeColors.Outline)
        Column(
            Modifier
                .width(split.previewColumnWidth.dp)
                .fillMaxHeight()
                .background(VeColors.ViewerBackground)
                .testTag("landscape_preview_column"),
        ) {
            PreviewPane(
                project = project,
                playback = playback,
                showSafeAreas = state.showSafeAreas,
                media = media,
                overlay = {
                    TextDragOverlay(project, state, playback, actions)
                    MaskOverlay(project, state, playback, actions)
                },
                padding = EditorLayout.PREVIEW_PADDING.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (tall) Modifier.weight(1f) else Modifier.height(split.previewHeight.dp)),
            )
            if (!tall) {
                HorizontalDivider(color = VeColors.Outline)
                ToolPanelVertical(
                    project = project,
                    state = state,
                    playback = playback,
                    actions = actions,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                )
            }
        }
    }
}

/** Timeline, Einzelspur-Ansicht oder Effekt-Editor – was gerade bearbeitet wird. */
@Composable
private fun EditArea(
    project: Project,
    state: EditorUiState,
    playback: PlaybackState,
    actions: EditorActions,
    media: TimelineMedia,
    viewports: TimelineViewports,
    modifier: Modifier,
) {
    val focused = state.focusedTrackId?.let { project.timeline.track(it) }
    val effect = state.openEffect
    when {
        effect != null -> EffectEditorPane(
            project = project,
            target = state.resolvedEffectTarget ?: EffectTargets.MASTER,
            effect = effect,
            userPresets = state.userPresets,
            actions = actions,
            compact = true,
            modifier = modifier,
        )
        focused != null -> FocusTrackPane(
            project = project,
            track = focused,
            playback = playback,
            state = state,
            media = media,
            actions = actions,
            viewport = viewports.focus,
            overviewViewport = viewports.overview,
            compact = true,
            modifier = modifier,
        )
        else -> TimelinePane(
            project = project,
            playback = playback,
            state = state,
            media = media,
            metrics = TimelineMetrics.Landscape,
            actions = actions,
            viewport = viewports.overview,
            modifier = modifier,
        )
    }
}

/** Kategorien als senkrechte Leiste. Erneutes Antippen der offenen Kategorie schließt ihr Bedienfeld. */
@Composable
private fun CategoryRail(state: EditorUiState, actions: EditorActions, modifier: Modifier) {
    Column(
        modifier
            .background(VeColors.Surface)
            .testTag("category_rail"),
        verticalArrangement = Arrangement.SpaceEvenly,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ToolCategory.entries.forEach { category ->
            val selected = category == state.activeCategory
            Column(
                Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .heightIn(min = 40.dp, max = 58.dp)
                    .clickable {
                        if (selected && category.hasPanel) actions.onCategoryClick(ToolCategory.EDIT) else actions.onCategoryClick(category)
                    }
                    .semantics(mergeDescendants = true) {
                        contentDescription = category.label
                        this.selected = selected
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Box(
                    Modifier
                        .size(32.dp, 24.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (selected) VeColors.Accent.copy(alpha = 0.18f) else Color.Transparent),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        category.icon,
                        contentDescription = null,
                        tint = if (selected) VeColors.Accent else VeColors.TextSecondary,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Text(
                    category.label,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                    color = if (selected) VeColors.TextPrimary else VeColors.TextTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Clip,
                )
            }
        }
    }
}

/**
 * Kopfzeile des Vollbild-Schnittmodus. Je nach Breite stehen Aktionen direkt in der Zeile oder im
 * Menü „Weitere Aktionen“; Abspielen, Bild vor/zurück, Rückgängig, Vollbild beenden und Export sind
 * immer direkt erreichbar.
 */
@Composable
private fun FullscreenHeader(
    project: Project,
    state: EditorUiState,
    playback: PlaybackState,
    actions: EditorActions,
    availableWidth: Dp,
) {
    val wide = availableWidth >= 700.dp
    val medium = availableWidth >= 560.dp
    val narrow = availableWidth >= 430.dp
    val frameRate = project.settings.frameRate
    var menu by remember { mutableStateOf(false) }

    Row(
        Modifier
            .fillMaxWidth()
            .height(44.dp)
            .background(VeColors.Background)
            .padding(horizontal = 2.dp)
            .testTag("fullscreen_header"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (medium) HeaderIcon(Icons.AutoMirrored.Rounded.ArrowBack, "Zurück", onClick = actions.onBack)
        Column(
            Modifier
                .padding(horizontal = 6.dp)
                .widthIn(min = 74.dp),
        ) {
            Text(
                Timecode.format(playback.positionUs, frameRate),
                style = VeTextStyles.Timecode,
                color = VeColors.TextPrimary,
                maxLines = 1,
                modifier = Modifier.testTag("playback_timecode"),
            )
            if (wide) {
                Text(
                    "${project.name} · " + Timecode.format(playback.durationUs, frameRate),
                    style = VeTextStyles.TimecodeSmall,
                    color = VeColors.TextTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 160.dp),
                )
            }
        }
        if (medium) HeaderIcon(Icons.Rounded.SkipPrevious, "Zum Anfang", onClick = actions.onJumpToStart)
        HeaderIcon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Ein Bild zurück") { actions.onStepFrame(-1) }
        FilledIconButton(
            onClick = actions.onTogglePlayback,
            modifier = Modifier
                .padding(horizontal = 2.dp)
                .size(36.dp),
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = VeColors.TextPrimary,
                contentColor = VeColors.Background,
            ),
        ) {
            Icon(
                if (playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = if (playback.isPlaying) "Pause" else "Wiedergabe",
            )
        }
        HeaderIcon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Ein Bild vor") { actions.onStepFrame(1) }
        if (medium) HeaderIcon(Icons.Rounded.SkipNext, "Zum Ende", onClick = actions.onJumpToEnd)
        if (wide) {
            Spacer(Modifier.width(6.dp))
            StereoMeter(trackId = null, horizontal = true, modifier = Modifier.width(36.dp).height(10.dp))
        }
        Spacer(Modifier.weight(1f))
        HeaderIcon(Icons.AutoMirrored.Rounded.Undo, "Rückgängig", enabled = state.canUndo, onClick = actions.onUndo)
        if (narrow) HeaderIcon(Icons.AutoMirrored.Rounded.Redo, "Wiederholen", enabled = state.canRedo, onClick = actions.onRedo)
        if (narrow) SaveButton(state.saveStatus, actions.onSave, size = 36.dp)
        if (wide) {
            HeaderIcon(Icons.Rounded.GridOn, "Hilfslinien", tint = if (state.showSafeAreas) VeColors.Accent else VeColors.TextSecondary, onClick = actions.onToggleSafeAreas)
            HeaderIcon(Icons.Rounded.Settings, "Projekteinstellungen", onClick = actions.onOpenSettings)
        }
        HeaderIcon(Icons.Rounded.FullscreenExit, "Vollbild beenden", onClick = actions.onExitFullscreen)
        if (!wide) {
            Box {
                HeaderIcon(Icons.Rounded.MoreVert, "Weitere Aktionen") { menu = true }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    if (!medium) {
                        DropdownMenuItem(text = { Text("Zurück zu den Projekten") }, onClick = { menu = false; actions.onBack() })
                        DropdownMenuItem(text = { Text("Zum Anfang") }, onClick = { menu = false; actions.onJumpToStart() })
                        DropdownMenuItem(text = { Text("Zum Ende") }, onClick = { menu = false; actions.onJumpToEnd() })
                    }
                    if (!narrow) {
                        DropdownMenuItem(text = { Text("Wiederholen") }, enabled = state.canRedo, onClick = { menu = false; actions.onRedo() })
                    }
                    DropdownMenuItem(
                        text = { Text(if (state.showSafeAreas) "Hilfslinien ausblenden" else "Hilfslinien einblenden") },
                        onClick = { menu = false; actions.onToggleSafeAreas() },
                    )
                    DropdownMenuItem(text = { Text("Projekteinstellungen") }, onClick = { menu = false; actions.onOpenSettings() })
                    if (!narrow) DropdownMenuItem(text = { Text("Speichern") }, onClick = { menu = false; actions.onSave() })
                }
            }
        }
        if (medium) {
            Button(
                onClick = actions.onExport,
                contentPadding = PaddingValues(horizontal = 12.dp),
                shape = MaterialTheme.shapes.small,
                modifier = Modifier
                    .padding(start = 4.dp, end = 6.dp)
                    .height(32.dp),
            ) {
                Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Export", style = MaterialTheme.typography.labelLarge)
            }
        } else {
            FilledIconButton(onClick = actions.onExport, modifier = Modifier.padding(end = 4.dp).size(34.dp)) {
                Icon(Icons.Rounded.FileUpload, contentDescription = "Export", modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun HeaderIcon(
    icon: ImageVector,
    description: String,
    enabled: Boolean = true,
    tint: Color? = null,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(38.dp)) {
        Icon(
            icon,
            contentDescription = description,
            tint = tint ?: if (enabled) VeColors.TextPrimary else VeColors.TextTertiary,
            modifier = Modifier.size(20.dp),
        )
    }
}
