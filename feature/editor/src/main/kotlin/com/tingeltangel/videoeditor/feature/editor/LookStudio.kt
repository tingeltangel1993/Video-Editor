package com.tingeltangel.videoeditor.feature.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LayersClear
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tingeltangel.videoeditor.core.designsystem.VeColors
import com.tingeltangel.videoeditor.core.designsystem.VeTextStyles
import com.tingeltangel.videoeditor.core.model.ColorParam
import com.tingeltangel.videoeditor.core.model.LookSection
import com.tingeltangel.videoeditor.core.model.LookStudioOps
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.StudioLayout
import com.tingeltangel.videoeditor.core.model.Timecode
import com.tingeltangel.videoeditor.engine.api.PlaybackState
import com.tingeltangel.videoeditor.feature.editor.timeline.TimelineMedia
import kotlin.math.roundToInt

private val HeaderHeight = 48.dp
private val ScrubHeight = 38.dp
private val CompareHeight = 40.dp
private val TabsHeight = 36.dp

/** Grundkorrektur in drei Gruppen – die Reihenfolge, in der man meist vorgeht. */
private val AdjustGroups = listOf(
    "Licht" to listOf(ColorParam.EXPOSURE, ColorParam.BRIGHTNESS, ColorParam.CONTRAST, ColorParam.SHADOWS, ColorParam.HIGHLIGHTS),
    "Farbe" to listOf(ColorParam.SATURATION, ColorParam.TEMPERATURE, ColorParam.TINT, ColorParam.HUE),
    "Details" to listOf(ColorParam.SHARPNESS, ColorParam.VIGNETTE),
)

/**
 * Vorschau-Editor für Farbe und Videoeffekte: große Vorschau des ausgewählten Clips, darunter
 * (Hochformat) bzw. daneben (Querformat) die Regler. Die Aufteilung richtet sich nach dem
 * Projektformat ([StudioLayout]): Die Vorschau bekommt so viel Fläche, wie das Bild nutzen kann,
 * die Regler behalten eine bedienbare Mindestgröße. Änderungen wirken sofort in der Vorschau;
 * „Übernehmen“ speichert sie, „Abbrechen“ verwirft sie.
 */
@Composable
fun LookStudio(
    project: Project,
    state: EditorUiState,
    studio: LookStudioState,
    playback: PlaybackState,
    actions: EditorActions,
    media: TimelineMedia,
    modifier: Modifier = Modifier,
) {
    val ratio = project.settings.resolution.aspectRatio
    BoxWithConstraints(
        modifier
            .background(VeColors.Background)
            .testTag("look_studio"),
    ) {
        if (maxWidth > maxHeight) {
            // Unter dem Bild liegt die Positionsleiste – die Bildhöhe ist die Höhe ohne sie
            val split = StudioLayout.landscape(maxWidth.value, (maxHeight - ScrubHeight).value, ratio)
            Row(Modifier.fillMaxSize()) {
                Column(
                    Modifier
                        .width(split.preview.dp)
                        .fillMaxHeight()
                        .testTag("studio_preview_area"),
                ) {
                    StudioPreview(project, state, studio, playback, actions, media, Modifier.fillMaxWidth().weight(1f))
                    ScrubRow(project, state, playback, actions)
                }
                VerticalDivider(color = VeColors.Outline)
                Column(
                    Modifier
                        .fillMaxSize()
                        .background(VeColors.Surface)
                        .testTag("studio_controls"),
                ) {
                    StudioHeader(state, studio, actions, compact = true)
                    CompareBar(studio, actions)
                    StudioTabs(studio, state, actions)
                    StudioControls(state, studio, actions, Modifier.fillMaxWidth().weight(1f))
                }
            }
        } else {
            val fixed = HeaderHeight + ScrubHeight + CompareHeight + TabsHeight + 3.dp
            val split = StudioLayout.portrait(maxWidth.value, (maxHeight - fixed).value, ratio)
            val narrow = maxWidth < 380.dp
            Column(Modifier.fillMaxSize()) {
                StudioHeader(state, studio, actions, compact = narrow)
                StudioPreview(
                    project, state, studio, playback, actions, media,
                    Modifier
                        .fillMaxWidth()
                        .height(split.preview.dp)
                        .testTag("studio_preview_area"),
                )
                ScrubRow(project, state, playback, actions)
                HorizontalDivider(color = VeColors.Outline)
                Column(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .background(VeColors.Surface)
                        .testTag("studio_controls"),
                ) {
                    CompareBar(studio, actions)
                    StudioTabs(studio, state, actions)
                    StudioControls(state, studio, actions, Modifier.fillMaxWidth().weight(1f))
                }
            }
        }
        if (studio.confirmClose) {
            val clips = state.selectedVisualClips
            AlertDialog(
                onDismissRequest = actions.onStudioDismissConfirm,
                title = { Text("Änderungen übernehmen?") },
                text = {
                    Text(
                        if (clips.size == 1) "Farbe und Effekte von „${clips.first().name}“ wurden geändert." else "Farbe und Effekte wurden geändert.",
                    )
                },
                confirmButton = { TextButton(onClick = actions.onStudioApply) { Text("Übernehmen") } },
                dismissButton = { TextButton(onClick = actions.onStudioCancel) { Text("Verwerfen") } },
            )
        }
    }
}

/** Kopfzeile: Abbrechen · Clip (mit Wechsel zum vorherigen/nächsten) · Übernehmen. */
@Composable
private fun StudioHeader(state: EditorUiState, studio: LookStudioState, actions: EditorActions, compact: Boolean) {
    val clips = state.selectedVisualClips
    val clip = clips.firstOrNull()
    val timeline = state.project?.timeline
    val hasPrev = clip != null && timeline != null && LookStudioOps.neighbour(timeline, clip.id, -1) != null
    val hasNext = clip != null && timeline != null && LookStudioOps.neighbour(timeline, clip.id, 1) != null
    Row(
        Modifier
            .fillMaxWidth()
            .height(HeaderHeight)
            .background(VeColors.Background)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (compact) {
            IconButton(onClick = actions.onStudioCancel, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Rounded.Close, contentDescription = "Abbrechen", tint = VeColors.TextPrimary)
            }
        } else {
            TextButton(
                onClick = actions.onStudioCancel,
                contentPadding = PaddingValues(horizontal = 10.dp),
                modifier = Modifier.semantics { contentDescription = "Abbrechen" },
            ) {
                Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Abbrechen")
            }
        }
        IconButton(onClick = { actions.onStudioStep(-1) }, enabled = hasPrev, modifier = Modifier.size(36.dp)) {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = "Vorheriger Clip")
        }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                when {
                    clip == null -> "Kein Clip"
                    clips.size == 1 -> clip.name
                    else -> "${clips.size} Clips"
                },
                style = MaterialTheme.typography.titleSmall,
                color = VeColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("studio_clip_name"),
            )
            Text(
                if (studio.dirty) "Nicht übernommen" else if (compact) "Farbe & Effekte" else "Farbe & Effekte · Vorschau",
                style = MaterialTheme.typography.labelSmall,
                color = if (studio.dirty) VeColors.Accent else VeColors.TextTertiary,
                maxLines = 1,
                modifier = Modifier.testTag("studio_status"),
            )
        }
        IconButton(onClick = { actions.onStudioStep(1) }, enabled = hasNext, modifier = Modifier.size(36.dp)) {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = "Nächster Clip")
        }
        Button(
            onClick = actions.onStudioApply,
            contentPadding = PaddingValues(horizontal = if (compact) 10.dp else 14.dp),
            shape = MaterialTheme.shapes.small,
            modifier = Modifier
                .padding(start = 4.dp, end = 6.dp)
                .height(34.dp)
                .semantics { contentDescription = "Übernehmen" },
        ) {
            Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("Übernehmen", style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
}

/** Große Vorschau mit Vergleichslinie (Vergleich) bzw. Hinweis „Original“. */
@Composable
private fun StudioPreview(
    project: Project,
    state: EditorUiState,
    studio: LookStudioState,
    playback: PlaybackState,
    actions: EditorActions,
    media: TimelineMedia,
    modifier: Modifier,
) {
    Box(modifier) {
        PreviewPane(
            project = project,
            playback = playback,
            showSafeAreas = state.showSafeAreas,
            media = media,
            padding = (StudioLayout.PREVIEW_PADDING / 2f).dp,
            showInfo = false,
            modifier = Modifier.fillMaxSize(),
            overlay = { CompareOverlay(studio, actions) },
        )
        GpuBadge(
            Modifier
                .align(Alignment.TopEnd)
                .padding(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(Color.Black.copy(alpha = 0.55f))
                .padding(horizontal = 5.dp, vertical = 2.dp),
        )
    }
}

/** Über dem Bild: Trennlinie mit Griff und Beschriftungen; Ziehen (oder Tippen) verschiebt die Linie. */
@Composable
private fun BoxScope.CompareOverlay(studio: LookStudioState, actions: EditorActions) {
    when (studio.view) {
        CompareView.EDITED -> Unit
        CompareView.ORIGINAL -> CornerLabel("Original", Alignment.BottomStart)
        CompareView.SPLIT -> {
            val onSplit by rememberUpdatedState(actions.onStudioSplit)
            BoxWithConstraints(
                Modifier
                    .matchParentSize()
                    .testTag("compare_overlay")
                    .semantics {
                        contentDescription = "Vergleichslinie"
                        stateDescription = "${(studio.split * 100).roundToInt()} % Original"
                        progressBarRangeInfo = ProgressBarRangeInfo(studio.split, 0f..1f)
                        setProgress { value ->
                            onSplit(value)
                            true
                        }
                    }
                    .pointerInput(Unit) {
                        detectTapGestures { p -> onSplit(p.x / size.width) }
                    }
                    .pointerInput(Unit) {
                        detectHorizontalDragGestures { change, _ ->
                            change.consume()
                            onSplit(change.position.x / size.width)
                        }
                    },
            ) {
                val x = maxWidth * studio.split
                Canvas(Modifier.matchParentSize()) {
                    val px = size.width * studio.split
                    drawLine(Color.White, Offset(px, 0f), Offset(px, size.height), 2.dp.toPx())
                }
                Box(
                    Modifier
                        .align(Alignment.CenterStart)
                        .offset(x = x - 14.dp)
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color.White)
                        .border(2.dp, Color.Black.copy(alpha = 0.4f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("⇆", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold), color = Color.Black)
                }
                CornerLabel("Vorher", Alignment.BottomStart)
                CornerLabel("Nachher", Alignment.BottomEnd)
            }
        }
    }
}

@Composable
private fun BoxScope.CornerLabel(text: String, alignment: Alignment) {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
        color = Color.White,
        modifier = Modifier
            .align(alignment)
            .padding(6.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(Color.Black.copy(alpha = 0.6f))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

/** Wiedergabe und Position innerhalb des Clips. */
@Composable
private fun ScrubRow(project: Project, state: EditorUiState, playback: PlaybackState, actions: EditorActions) {
    val clip = state.selectedVisualClips.firstOrNull()
    val frameRate = project.settings.frameRate
    Row(
        Modifier
            .fillMaxWidth()
            .height(ScrubHeight)
            .background(VeColors.Surface)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = actions.onTogglePlayback, modifier = Modifier.size(34.dp)) {
            Icon(
                if (playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = if (playback.isPlaying) "Pause" else "Wiedergabe",
                tint = VeColors.TextPrimary,
            )
        }
        Text(
            Timecode.format(playback.positionUs, frameRate),
            style = VeTextStyles.TimecodeSmall,
            color = VeColors.TextPrimary,
            maxLines = 1,
            modifier = Modifier.testTag("playback_timecode"),
        )
        if (clip != null && clip.durationUs > 0) {
            val inClip = (playback.positionUs - clip.startUs).coerceIn(0L, clip.durationUs).toFloat()
            Slider(
                value = inClip,
                onValueChange = { actions.onSeek(clip.startUs + it.toLong().coerceIn(0L, clip.durationUs - 1)) },
                valueRange = 0f..clip.durationUs.toFloat(),
                colors = SliderDefaults.colors(thumbColor = VeColors.TextPrimary, activeTrackColor = VeColors.TextSecondary),
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 8.dp)
                    .height(30.dp)
                    .semantics { contentDescription = "Position im Clip" },
            )
        } else {
            Spacer(Modifier.weight(1f))
        }
    }
}

/** Original · Bearbeitet · Vergleich und „Nur Clip“. */
@Composable
private fun CompareBar(studio: LookStudioState, actions: EditorActions) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(CompareHeight)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier
                .height(30.dp)
                .clip(RoundedCornerShape(15.dp))
                .background(VeColors.SurfaceHigh),
        ) {
            CompareView.entries.forEach { view ->
                val active = view == studio.view
                Box(
                    Modifier
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(15.dp))
                        .background(if (active) VeColors.Accent else Color.Transparent)
                        .clickable { actions.onStudioView(view) }
                        .semantics {
                            contentDescription = "Ansicht ${view.label}"
                            selected = active
                        }
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(view.label, style = MaterialTheme.typography.labelMedium, color = if (active) Color.Black else VeColors.TextSecondary, maxLines = 1)
                }
            }
        }
        Spacer(Modifier.width(8.dp))
        Row(
            Modifier
                .height(30.dp)
                .clip(RoundedCornerShape(15.dp))
                .background(if (studio.solo) VeColors.Accent.copy(alpha = 0.2f) else VeColors.SurfaceHigh)
                .clickable(onClick = actions.onStudioSolo)
                .semantics {
                    contentDescription = "Nur diesen Clip zeigen"
                    stateDescription = if (studio.solo) "an" else "aus"
                }
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(if (studio.solo) Icons.Rounded.LayersClear else Icons.Rounded.Layers, contentDescription = null, tint = if (studio.solo) VeColors.Accent else VeColors.TextSecondary, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("Nur Clip", style = MaterialTheme.typography.labelMedium, color = if (studio.solo) VeColors.TextPrimary else VeColors.TextSecondary, maxLines = 1)
        }
    }
}

/** Bereiche (Korrektur … Effekte) und „Bereich zurücksetzen“. */
@Composable
private fun StudioTabs(studio: LookStudioState, state: EditorUiState, actions: EditorActions) {
    Row(Modifier.fillMaxWidth().height(TabsHeight), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState())
                .padding(start = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StudioTab.entries.forEach { tab ->
                val active = tab == studio.tab
                Box(
                    Modifier
                        .padding(end = 5.dp)
                        .height(28.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (active) VeColors.Accent.copy(alpha = 0.18f) else VeColors.SurfaceHigh)
                        .clickable { actions.onStudioTab(tab) }
                        .semantics {
                            contentDescription = "Bereich ${tab.label}"
                            selected = active
                        }
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(tab.label, style = MaterialTheme.typography.labelMedium, color = if (active) VeColors.TextPrimary else VeColors.TextSecondary, maxLines = 1)
                }
            }
        }
        val section = when (studio.tab) {
            StudioTab.ADJUST -> LookSection.ADJUST
            StudioTab.WHEELS -> LookSection.WHEELS
            StudioTab.CURVES -> LookSection.CURVES
            StudioTab.LUT -> LookSection.LUT
            StudioTab.EFFECTS -> LookSection.EFFECTS
        }
        PanelIcon(Icons.Rounded.RestartAlt, "${studio.tab.label} zurücksetzen", enabled = state.selectedVisualClips.isNotEmpty(), size = 34.dp) {
            actions.onResetLook(section)
        }
    }
}

@Composable
private fun StudioControls(state: EditorUiState, studio: LookStudioState, actions: EditorActions, modifier: Modifier) {
    val clip = state.selectedVisualClips.firstOrNull()
    if (clip == null) {
        Box(modifier.padding(16.dp), contentAlignment = Alignment.Center) {
            Text("Kein Video- oder Bildclip", style = MaterialTheme.typography.bodySmall, color = VeColors.TextTertiary)
        }
        return
    }
    Box(modifier.testTag("studio_tab_${studio.tab.name}")) {
        val content = Modifier.fillMaxSize()
        when (studio.tab) {
            StudioTab.ADJUST -> Column(content.verticalScroll(rememberScrollState()).padding(start = 10.dp, end = 4.dp, bottom = 8.dp)) {
                AdjustGroups.forEach { (title, params) ->
                    GroupLabel(title)
                    params.forEach { param ->
                        val value = clip.look.adjust[param]
                        LookSlider(
                            param.label, value, param.min, param.max, param.default, formatColorParam(param, value), param.label,
                            showReset = true, labelWidth = 92.dp, onChangeFinished = actions.onLookInteractionEnd,
                        ) { actions.onSetColor(param, it) }
                    }
                }
            }
            StudioTab.WHEELS -> WheelsEditor(clip, actions, content, showReset = true)
            StudioTab.CURVES -> CurvesTab(clip.look.curves, actions, content)
            StudioTab.LUT -> LutTab(clip, state.lutLibrary, actions, content, showReset = true)
            StudioTab.EFFECTS -> Column(content) {
                EffectList(
                    clip.look.effects, actions, Modifier.fillMaxWidth().weight(1f),
                    expanded = studio.expandedEffectId,
                    onExpand = actions.onStudioExpandEffect,
                    inStudio = true,
                )
            }
        }
    }
}

@Composable
private fun GroupLabel(text: String, top: Dp = 6.dp) {
    Text(
        text.uppercase(),
        style = VeTextStyles.SectionLabel,
        color = VeColors.TextTertiary,
        modifier = Modifier.padding(top = top, bottom = 2.dp),
    )
}
