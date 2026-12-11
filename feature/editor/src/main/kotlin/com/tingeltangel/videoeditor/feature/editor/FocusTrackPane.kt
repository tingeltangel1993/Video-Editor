package com.tingeltangel.videoeditor.feature.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CloseFullscreen
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tingeltangel.videoeditor.core.designsystem.VeColors
import com.tingeltangel.videoeditor.core.model.FrameRate
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.Timecode
import com.tingeltangel.videoeditor.core.model.Track
import com.tingeltangel.videoeditor.core.model.TrackType
import com.tingeltangel.videoeditor.engine.api.PlaybackState
import com.tingeltangel.videoeditor.feature.editor.timeline.TimelineMedia
import com.tingeltangel.videoeditor.feature.editor.timeline.TimelineViewport
import com.tingeltangel.videoeditor.feature.editor.timeline.TrackLayout

private const val ZOOM_STEP = 1.5f

/**
 * Einzelspur-Ansicht: Eine Video- oder Audiospur über die volle Bildschirmbreite und die ganze
 * verfügbare Höhe – große Filmstreifen bzw. Wellenformen, feiner Zoom bis auf Einzelbilder.
 *
 * Sie nutzt dieselbe Spurfläche wie die Übersicht (Auswahl, Trim-Griffe, Verschieben mit Magnet,
 * Teilen und alle Werkzeuge) und arbeitet auf demselben Projektstand. Ein Wechsel der Ansicht
 * ändert also nichts an Clips, Auswahl, Zwischenablage oder Undo-Verlauf.
 *
 * Zurück zur Übersicht: Schaltfläche „Übersicht“ oben links, schwebende Schaltfläche unten rechts
 * (Daumenbereich), System-Zurück (Taste oder Randgeste), Wischen nach unten oder Doppeltippen
 * auf die Spur.
 */
@Composable
fun FocusTrackPane(
    project: Project,
    track: Track,
    playback: PlaybackState,
    state: EditorUiState,
    media: TimelineMedia,
    actions: EditorActions,
    viewport: TimelineViewport,
    overviewViewport: TimelineViewport,
    compact: Boolean,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val frameRate = project.settings.frameRate
    viewport.contentDurationUs = project.timeline.durationUs

    // Beim Öffnen: einmalig stärker zoomen als die Übersicht und auf Auswahl bzw. Abspielkopf zentrieren.
    val currentState by rememberUpdatedState(state)
    val currentPosition by rememberUpdatedState(playback.positionUs)
    LaunchedEffect(track.id) {
        while (viewport.viewportWidth <= 0f) withFrameNanos { }
        if (!viewport.initialized) {
            viewport.zoomTo(overviewViewport.pxPerSecond * 2.5f)
            viewport.initialized = true
        }
        val selected = track.clips.firstOrNull { it.id in currentState.selectedClipIds }
        viewport.centerOn(selected?.let { it.startUs + it.durationUs / 2 } ?: currentPosition)
    }
    LaunchedEffect(viewport) {
        snapshotFlow { currentPosition }.collect { if (!viewport.isInteracting) viewport.follow(it) }
    }

    Column(
        modifier
            .background(VeColors.TimelineBackground)
            .testTag("focus_pane"),
    ) {
        FocusHeader(project, track, state, actions, viewport, compact, { currentPosition })
        HorizontalDivider(color = VeColors.Outline)
        if (!compact) {
            FocusControls(viewport, project.timeline.durationUs, { currentPosition }, state, actions)
            HorizontalDivider(color = VeColors.Outline)
        }
        TimelineEditBar(state, actions)
        HorizontalDivider(color = VeColors.Outline)
        FocusInfo(track, playback, state, viewport, frameRate, compact)
        HorizontalDivider(color = VeColors.Outline)
        TimeRuler(
            viewport = viewport,
            frameRate = frameRate,
            playheadUs = playback.positionUs,
            onSeek = actions.onSeek,
            modifier = Modifier
                .fillMaxWidth()
                .height(30.dp)
                .testTag("focus_ruler"),
        )
        HorizontalDivider(color = VeColors.Outline)
        BoxWithConstraints(
            Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            val laneHeight = with(density) { maxHeight.toPx() }
            val layout = remember(track, laneHeight) { TrackLayout(listOf(track), laneHeight, laneHeight, 0f) }
            viewport.contentHeight = layout.contentHeight
            TrackArea(
                project = project,
                layout = layout,
                viewport = viewport,
                playheadUs = playback.positionUs,
                state = state,
                media = media,
                actions = actions,
                modifier = Modifier.fillMaxSize(),
                onSwipeDown = actions.onExitFocus,
                areaTag = "focus_track_area",
            )
            // Zweite, gut erreichbare Zurück-Schaltfläche im Daumenbereich
            Row(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(10.dp)
                    .height(38.dp)
                    .clip(RoundedCornerShape(19.dp))
                    .background(VeColors.SurfaceHigh.copy(alpha = 0.92f))
                    .border(1.dp, VeColors.OutlineStrong, RoundedCornerShape(19.dp))
                    .clickable(onClick = actions.onExitFocus)
                    .semantics(mergeDescendants = true) { contentDescription = "Übersicht anzeigen" }
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.CloseFullscreen, contentDescription = null, tint = VeColors.TextPrimary, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Übersicht", style = MaterialTheme.typography.labelLarge, color = VeColors.TextPrimary)
            }
        }
    }
}

/** Kopfzeile: Zurück, Spurname und -typ, Spurwechsel, Spurzustände (im Querformat auch Zoom/Nudge). */
@Composable
private fun FocusHeader(
    project: Project,
    track: Track,
    state: EditorUiState,
    actions: EditorActions,
    viewport: TimelineViewport,
    compact: Boolean,
    playheadUs: () -> Long,
) {
    val timeline = project.timeline
    // Bild-Spuren (Video, Text, Untertitel): Sichtbarkeit; Audiospuren: stumm/solo
    val isVideo = track.type != TrackType.AUDIO
    val accent = when (track.type) {
        TrackType.VIDEO -> VeColors.TrackVideoLabel
        TrackType.AUDIO -> VeColors.TrackAudioLabel
        TrackType.TEXT -> VeColors.TrackTextLabel
        TrackType.SUBTITLE -> VeColors.TrackSubtitleLabel
    }
    val index = timeline.tracks.indexOfFirst { it.id == track.id }
    Row(
        Modifier
            .fillMaxWidth()
            .height(if (compact) 42.dp else 48.dp)
            .background(VeColors.Surface)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier
                .height(36.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(VeColors.Accent.copy(alpha = 0.18f))
                .clickable(onClick = actions.onExitFocus)
                .semantics(mergeDescendants = true) { contentDescription = "Zurück zur Übersicht" }
                .padding(start = 8.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, tint = VeColors.Accent, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(4.dp))
            Text("Übersicht", style = MaterialTheme.typography.labelLarge, color = VeColors.TextPrimary)
        }
        Spacer(Modifier.width(10.dp))
        Box(
            Modifier
                .width(4.dp)
                .height(28.dp)
                .background(accent, RoundedCornerShape(2.dp)),
        )
        Spacer(Modifier.width(6.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(if (isVideo) Icons.Rounded.Movie else Icons.Rounded.MusicNote, contentDescription = null, tint = accent, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text(
                    track.name,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = VeColors.TextPrimary,
                    maxLines = 1,
                    modifier = Modifier.testTag("focus_track_name"),
                )
            }
            Text(
                "${when (track.type) { TrackType.VIDEO -> "Videospur"; TrackType.AUDIO -> "Audiospur"; TrackType.TEXT -> "Textspur"; TrackType.SUBTITLE -> "Untertitelspur" }} · ${track.clips.size} ${if (track.clips.size == 1) "Clip" else "Clips"}",
                style = MaterialTheme.typography.labelSmall,
                color = VeColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (compact) {
            FocusZoomButtons(viewport, project.timeline.durationUs, playheadUs)
            Spacer(Modifier.width(8.dp))
            FocusNudgeButtons(state, actions)
            Spacer(Modifier.width(8.dp))
        }
        HeaderIcon(Icons.Rounded.KeyboardArrowUp, "Spur darüber", enabled = index > 0) { actions.onFocusStep(-1) }
        HeaderIcon(Icons.Rounded.KeyboardArrowDown, "Spur darunter", enabled = index in 0 until timeline.tracks.lastIndex) { actions.onFocusStep(1) }
        if (isVideo) {
            SmallIconToggle(
                if (track.isVisible) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                if (track.isVisible) "${track.name} ausblenden" else "${track.name} einblenden",
                active = !track.isVisible,
                activeColor = VeColors.Danger,
                size = 30.dp,
            ) { actions.onToggleTrackVisible(track.id) }
        } else {
            SmallIconToggle(
                if (track.isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                if (track.isMuted) "${track.name} Ton an" else "${track.name} stumm",
                active = track.isMuted,
                activeColor = VeColors.Danger,
                size = 30.dp,
            ) { actions.onToggleTrackMuted(track.id) }
            SmallIconToggle(
                Icons.Rounded.Headphones,
                if (track.isSolo) "${track.name} Solo aus" else "${track.name} solo",
                active = track.isSolo,
                activeColor = Color(0xFFFFC53D),
                size = 30.dp,
            ) { actions.onToggleTrackSolo(track.id) }
        }
        SmallIconToggle(
            if (track.isLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
            if (track.isLocked) "${track.name} entsperren" else "${track.name} sperren",
            active = track.isLocked,
            activeColor = Color(0xFFFF9F43),
            size = 30.dp,
        ) { actions.onToggleTrackLocked(track.id) }
    }
}

/** Hochformat: zweite Zeile mit Zoom und bildgenauem Verschieben. */
@Composable
private fun FocusControls(viewport: TimelineViewport, durationUs: Long, playheadUs: () -> Long, state: EditorUiState, actions: EditorActions) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(40.dp)
            .background(VeColors.Surface)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FocusZoomButtons(viewport, durationUs, playheadUs)
        Spacer(Modifier.weight(1f))
        FocusNudgeButtons(state, actions)
    }
}

@Composable
private fun FocusZoomButtons(viewport: TimelineViewport, durationUs: Long, playheadUs: () -> Long) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        HeaderIcon(Icons.Rounded.Remove, "Herauszoomen") { viewport.zoomBy(1f / ZOOM_STEP, viewport.viewportWidth / 2f) }
        Text(
            "${viewport.zoomPercent} %",
            style = MaterialTheme.typography.labelMedium,
            color = VeColors.TextSecondary,
            maxLines = 1,
            modifier = Modifier
                .widthIn(min = 46.dp)
                .testTag("focus_zoom"),
        )
        HeaderIcon(Icons.Rounded.Add, "Hineinzoomen") { viewport.zoomBy(ZOOM_STEP, viewport.viewportWidth / 2f) }
        ZoomToggleButton(viewport, durationUs, playheadUs, "Spur einpassen", "focus_zoom_toggle") { icon, description, onClick ->
            HeaderIcon(icon, description, onClick = onClick)
        }
    }
}

/** Auswahl um 10 bzw. 1 Bild verschieben – präzise ohne Ziehen. */
@Composable
private fun FocusNudgeButtons(state: EditorUiState, actions: EditorActions) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        NudgeButton("−10", "10 Bilder früher", state.hasSelection) { actions.onNudge(-10) }
        NudgeButton("−1", "1 Bild früher", state.hasSelection) { actions.onNudge(-1) }
        NudgeButton("+1", "1 Bild später", state.hasSelection) { actions.onNudge(1) }
        NudgeButton("+10", "10 Bilder später", state.hasSelection) { actions.onNudge(10) }
    }
}

@Composable
private fun RowScope.NudgeButton(label: String, description: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .height(32.dp)
            .widthIn(min = 40.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(VeColors.SurfaceHigh)
            .clickable(enabled = enabled, onClick = onClick)
            .semantics { contentDescription = description }
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            color = if (enabled) VeColors.TextPrimary else VeColors.TextTertiary,
        )
    }
}

@Composable
private fun HeaderIcon(icon: ImageVector, description: String, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier
            .size(36.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = if (enabled) VeColors.TextPrimary else VeColors.TextTertiary.copy(alpha = 0.5f), modifier = Modifier.size(22.dp))
    }
}

/**
 * Präzise Positionsanzeige: Abspielkopf und sichtbarer Bereich als Timecode (HH:MM:SS:FF) sowie
 * Start, Dauer, Ende und Quell-In des ausgewählten Clips dieser Spur.
 */
@Composable
private fun FocusInfo(
    track: Track,
    playback: PlaybackState,
    state: EditorUiState,
    viewport: TimelineViewport,
    frameRate: FrameRate,
    compact: Boolean,
) {
    val mono = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp)
    fun tc(us: Long) = Timecode.format(us, frameRate)
    val clip = track.clips.firstOrNull { it.id in state.selectedClipIds }
    val clipText = if (clip == null) {
        "Tippe auf einen Clip, um ihn auszuwählen"
    } else {
        buildString {
            append(clip.name)
            append(" · Start ").append(tc(clip.startUs))
            append(" · Dauer ").append(tc(clip.durationUs))
            if (compact) {
                append(" · Ende ").append(tc(clip.endUs))
                append(" · Quelle ab ").append(tc(clip.sourceInUs))
            }
        }
    }
    val position = "Position ${tc(playback.positionUs)}"
    val range = "Sichtbar ${tc(viewport.visibleStartUs)} – ${tc(viewport.visibleEndUs)}"
    val positionText: @Composable () -> Unit = {
        Text(
            position,
            style = mono.copy(fontWeight = FontWeight.Bold, fontSize = 12.sp),
            color = VeColors.TextPrimary,
            maxLines = 1,
            modifier = Modifier.testTag("focus_position"),
        )
    }
    val rangeText: @Composable (Modifier) -> Unit = { mod ->
        Text(range, style = mono, color = VeColors.TextTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = mod.testTag("focus_range"))
    }
    val clipInfo: @Composable (Modifier) -> Unit = { mod ->
        Text(
            clipText,
            style = mono,
            color = if (clip == null) VeColors.TextTertiary else VeColors.TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = mod.testTag("focus_clip_info"),
        )
    }
    val background = Modifier
        .fillMaxWidth()
        .background(VeColors.RulerBackground)
        .padding(horizontal = 10.dp, vertical = 4.dp)
    if (compact) {
        // Querformat: alles in einer Zeile, damit die Spur möglichst hoch bleibt.
        Row(background, verticalAlignment = Alignment.CenterVertically) {
            positionText()
            Spacer(Modifier.width(14.dp))
            clipInfo(Modifier.weight(1f))
            Spacer(Modifier.width(14.dp))
            rangeText(Modifier.widthIn(max = 300.dp))
        }
    } else {
        Column(background) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                positionText()
                Spacer(Modifier.width(12.dp))
                rangeText(Modifier.weight(1f))
            }
            clipInfo(Modifier.fillMaxWidth())
        }
    }
}
