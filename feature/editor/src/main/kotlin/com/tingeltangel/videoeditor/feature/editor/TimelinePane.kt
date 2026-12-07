package com.tingeltangel.videoeditor.feature.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tingeltangel.videoeditor.core.designsystem.VeColors
import com.tingeltangel.videoeditor.core.model.FrameRate
import com.tingeltangel.videoeditor.core.model.MediaType
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.Timecode
import com.tingeltangel.videoeditor.core.model.Timeline
import com.tingeltangel.videoeditor.core.model.Track
import com.tingeltangel.videoeditor.core.model.TrackType
import com.tingeltangel.videoeditor.engine.api.PlaybackState
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max

private val RulerHeight = 24.dp

/** Position des Playheads relativ zur Breite – zentriert wie in mobilen Profi-Editoren. */
private const val PLAYHEAD_ANCHOR = 0.5f

/**
 * Timeline mit Spurköpfen, Zeitlineal, Clips und feststehendem Playhead.
 * Gesten: horizontal wischen = scrubben, zwei Finger = zoomen, tippen = Clip wählen,
 * tippen auf das Lineal = springen.
 */
@Composable
fun TimelinePane(
    project: Project,
    playback: PlaybackState,
    selectedClipId: String?,
    zoomDpPerSecond: Float,
    trackHeight: Dp,
    headerWidth: Dp,
    actions: EditorActions,
    modifier: Modifier = Modifier,
) {
    Row(modifier.background(VeColors.TimelineBackground)) {
        Column(
            Modifier
                .width(headerWidth)
                .fillMaxHeight()
                .background(VeColors.Surface),
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(RulerHeight)
                    .background(VeColors.RulerBackground),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    zoomLabel(zoomDpPerSecond),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = VeColors.TextTertiary,
                )
            }
            project.timeline.tracks.forEach { track ->
                TrackHeader(track, trackHeight, actions)
            }
        }
        VerticalDivider(color = VeColors.Outline)
        TimelineCanvas(
            timeline = project.timeline,
            frameRate = project.settings.frameRate,
            positionUs = playback.positionUs,
            selectedClipId = selectedClipId,
            zoomDpPerSecond = zoomDpPerSecond,
            trackHeight = trackHeight,
            actions = actions,
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
        )
    }
}

private fun zoomLabel(dpPerSecond: Float): String =
    "Zoom ${(dpPerSecond / EditorViewModel.DEFAULT_ZOOM * 100).toInt()} %"

@Composable
private fun TrackHeader(track: Track, height: Dp, actions: EditorActions) {
    val labelColor = if (track.type == TrackType.VIDEO) VeColors.TrackVideoLabel else VeColors.TrackAudioLabel
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(height - 1.dp)
                .padding(start = 8.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                track.name,
                style = MaterialTheme.typography.labelMedium,
                color = labelColor,
                modifier = Modifier.weight(1f),
            )
            if (track.type == TrackType.AUDIO) {
                TrackToggle(
                    icon = if (track.isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                    description = if (track.isMuted) "Ton an" else "Stumm",
                    active = track.isMuted,
                    onClick = { actions.onToggleTrackMuted(track.id) },
                )
            } else {
                TrackToggle(
                    icon = if (track.isVisible) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                    description = if (track.isVisible) "Ausblenden" else "Einblenden",
                    active = !track.isVisible,
                    onClick = { actions.onToggleTrackVisible(track.id) },
                )
            }
            TrackToggle(
                icon = if (track.isLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                description = if (track.isLocked) "Entsperren" else "Sperren",
                active = track.isLocked,
                onClick = { actions.onToggleTrackLocked(track.id) },
            )
        }
        HorizontalDivider(color = VeColors.Outline)
    }
}

@Composable
private fun TrackToggle(icon: ImageVector, description: String, active: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(26.dp)) {
        Icon(
            icon,
            contentDescription = description,
            tint = if (active) VeColors.Playhead else VeColors.TextTertiary,
            modifier = Modifier.size(15.dp),
        )
    }
}

private sealed interface TimelineHit {
    data class Ruler(val timeUs: Long) : TimelineHit
    data class OnClip(val clipId: String) : TimelineHit
    data object Empty : TimelineHit
}

@Composable
private fun TimelineCanvas(
    timeline: Timeline,
    frameRate: FrameRate,
    positionUs: Long,
    selectedClipId: String?,
    zoomDpPerSecond: Float,
    trackHeight: Dp,
    actions: EditorActions,
    modifier: Modifier,
) {
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    val pxPerSecond = with(density) { zoomDpPerSecond.dp.toPx() }
    val rulerPx = with(density) { RulerHeight.toPx() }
    val trackPx = with(density) { trackHeight.toPx() }
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = VeColors.TextPrimary)
    val rulerStyle = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, color = VeColors.TextSecondary)

    // Gesten laufen in langlebigen Coroutinen – aktuelle Werte über rememberUpdatedState lesen.
    val currentTimeline by rememberUpdatedState(timeline)
    val currentPosition by rememberUpdatedState(positionUs)
    val currentPxPerSecond by rememberUpdatedState(pxPerSecond)
    val currentActions by rememberUpdatedState(actions)

    Box(modifier) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds()
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        if (zoom != 1f) currentActions.onZoom(zoom)
                        if (pan.x != 0f) {
                            currentActions.onScrub((-pan.x / currentPxPerSecond * 1_000_000f).toLong())
                        }
                    }
                }
                .pointerInput(rulerPx, trackPx) {
                    detectTapGestures { offset ->
                        val hit = hitTest(
                            offset = offset,
                            width = size.width.toFloat(),
                            timeline = currentTimeline,
                            positionUs = currentPosition,
                            pxPerSecond = currentPxPerSecond,
                            rulerPx = rulerPx,
                            trackPx = trackPx,
                        )
                        when (hit) {
                            is TimelineHit.Ruler -> currentActions.onSeek(hit.timeUs)
                            is TimelineHit.OnClip -> currentActions.onSelectClip(hit.clipId)
                            TimelineHit.Empty -> currentActions.onSelectClip(null)
                        }
                    }
                },
        ) {
            drawTimeline(
                timeline = timeline,
                frameRate = frameRate,
                positionUs = positionUs,
                pxPerSecond = pxPerSecond,
                rulerPx = rulerPx,
                trackPx = trackPx,
                selectedClipId = selectedClipId,
                textMeasurer = textMeasurer,
                clipLabelStyle = labelStyle,
                rulerLabelStyle = rulerStyle,
            )
        }

        if (timeline.isEmpty) {
            Text(
                "Tippe auf „Medien“, um Videos, Audio oder Bilder zu importieren",
                style = MaterialTheme.typography.bodySmall,
                color = VeColors.TextTertiary,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 24.dp),
            )
        }
    }
}

private fun hitTest(
    offset: Offset,
    width: Float,
    timeline: Timeline,
    positionUs: Long,
    pxPerSecond: Float,
    rulerPx: Float,
    trackPx: Float,
): TimelineHit {
    val centerX = width * PLAYHEAD_ANCHOR
    val timeUs = positionUs + ((offset.x - centerX) / pxPerSecond * 1_000_000f).toLong()
    if (offset.y < rulerPx) return TimelineHit.Ruler(timeUs.coerceAtLeast(0L))
    val index = ((offset.y - rulerPx) / trackPx).toInt()
    val track = timeline.tracks.getOrNull(index) ?: return TimelineHit.Empty
    val clip = track.clipAt(timeUs) ?: return TimelineHit.Empty
    return TimelineHit.OnClip(clip.id)
}

/** Wählt den Abstand der Hauptmarken so, dass sie mindestens [minSpacingPx] auseinanderliegen. */
private fun majorTickSeconds(pxPerSecond: Float, minSpacingPx: Float, frameRate: FrameRate): Double {
    val frame = 1.0 / frameRate.fps
    val candidates = doubleArrayOf(
        frame, frame * 2, frame * 5, frame * 10,
        0.5, 1.0, 2.0, 5.0, 10.0, 15.0, 30.0, 60.0, 120.0, 300.0, 600.0, 1800.0, 3600.0,
    )
    return candidates.firstOrNull { it * pxPerSecond >= minSpacingPx } ?: 3600.0
}

private fun DrawScope.drawTimeline(
    timeline: Timeline,
    frameRate: FrameRate,
    positionUs: Long,
    pxPerSecond: Float,
    rulerPx: Float,
    trackPx: Float,
    selectedClipId: String?,
    textMeasurer: TextMeasurer,
    clipLabelStyle: TextStyle,
    rulerLabelStyle: TextStyle,
) {
    val centerX = size.width * PLAYHEAD_ANCHOR
    val positionSec = positionUs / 1_000_000.0
    fun xOf(us: Long): Float = centerX + ((us / 1_000_000.0 - positionSec) * pxPerSecond).toFloat()

    // Spurbahnen
    timeline.tracks.forEachIndexed { index, _ ->
        val top = rulerPx + index * trackPx
        drawRect(
            color = if (index % 2 == 0) VeColors.TimelineLaneA else VeColors.TimelineLaneB,
            topLeft = Offset(0f, top),
            size = Size(size.width, trackPx),
        )
        drawLine(VeColors.Outline, Offset(0f, top + trackPx - 0.5f), Offset(size.width, top + trackPx - 0.5f), 1f)
    }

    // Bereich vor 00:00 abdunkeln
    val zeroX = xOf(0L)
    if (zeroX > 0f) {
        drawRect(Color.Black.copy(alpha = 0.4f), topLeft = Offset(0f, rulerPx), size = Size(zeroX, size.height - rulerPx))
    }

    // Lineal
    drawRect(VeColors.RulerBackground, topLeft = Offset.Zero, size = Size(size.width, rulerPx))
    val major = majorTickSeconds(pxPerSecond, 84.dp.toPx(), frameRate)
    val subdivisions = 5
    val minor = major / subdivisions
    val startSec = max(0.0, positionSec - centerX / pxPerSecond)
    val endSec = positionSec + (size.width - centerX) / pxPerSecond
    val firstTick = floor(startSec / minor).toLong()
    val lastTick = ceil(endSec / minor).toLong()
    val showFrames = major < 1.0
    for (tick in firstTick..lastTick) {
        val seconds = tick * minor
        val x = centerX + ((seconds - positionSec) * pxPerSecond).toFloat()
        val isMajor = tick % subdivisions == 0L
        val tickHeight = if (isMajor) rulerPx * 0.45f else rulerPx * 0.2f
        drawLine(
            color = if (isMajor) VeColors.TextTertiary else VeColors.OutlineStrong,
            start = Offset(x, rulerPx - tickHeight),
            end = Offset(x, rulerPx),
            strokeWidth = 1f,
        )
        if (isMajor) {
            val label = textMeasurer.measure(
                text = Timecode.formatRuler((seconds * 1_000_000).toLong(), frameRate, showFrames),
                style = rulerLabelStyle,
                softWrap = false,
                maxLines = 1,
            )
            drawText(label, topLeft = Offset(x + 4.dp.toPx(), 2.dp.toPx()))
        }
    }
    drawLine(VeColors.Outline, Offset(0f, rulerPx - 0.5f), Offset(size.width, rulerPx - 0.5f), 1f)

    // Clips
    val inset = 3.dp.toPx()
    val corner = CornerRadius(4.dp.toPx())
    val minLabelWidth = 18.dp.toPx()
    timeline.tracks.forEachIndexed { index, track ->
        val top = rulerPx + index * trackPx + inset
        val height = trackPx - inset * 2
        val dimmed = (track.type == TrackType.AUDIO && track.isMuted) || (track.type == TrackType.VIDEO && !track.isVisible)
        track.clips.forEach { clip ->
            val left = xOf(clip.startUs) + 1f
            val right = xOf(clip.endUs) - 1f
            if (right < 0f || left > size.width || right <= left) return@forEach

            val base = when (clip.type) {
                MediaType.VIDEO -> VeColors.ClipVideo
                MediaType.IMAGE -> VeColors.ClipImage
                MediaType.AUDIO -> VeColors.ClipAudio
            }
            val color = if (dimmed) base.copy(alpha = 0.35f) else base
            val selected = clip.id == selectedClipId
            drawRoundRect(color, Offset(left, top), Size(right - left, height), corner)
            // Hellere Oberkante für Tiefe
            drawRect(Color.White.copy(alpha = 0.12f), Offset(left, top), Size(right - left, minOf(2.dp.toPx(), height)))
            if (track.isLocked) {
                drawRoundRect(Color.Black.copy(alpha = 0.35f), Offset(left, top), Size(right - left, height), corner)
            }
            if (selected) {
                val stroke = 2.dp.toPx()
                drawRoundRect(
                    color = Color.White,
                    topLeft = Offset(left + stroke / 2, top + stroke / 2),
                    size = Size(right - left - stroke, height - stroke),
                    cornerRadius = corner,
                    style = Stroke(stroke),
                )
            }

            // Beschriftung bleibt am linken Rand sichtbar, solange der Clip im Bild ist.
            val textLeft = max(left, 0f) + 6.dp.toPx()
            val available = right - textLeft - 4.dp.toPx()
            if (available > minLabelWidth && height > 12.dp.toPx()) {
                val layout = textMeasurer.measure(
                    text = clip.name,
                    style = clipLabelStyle,
                    overflow = TextOverflow.Ellipsis,
                    maxLines = 1,
                    constraints = Constraints(maxWidth = available.toInt()),
                )
                val textTop = if (height > 34.dp.toPx()) top + 4.dp.toPx() else top + (height - layout.size.height) / 2f
                clipRect(left, top, right, top + height) {
                    drawText(layout, topLeft = Offset(textLeft, textTop))
                }
            }
        }
    }

    // Playhead
    val playheadStroke = 2.dp.toPx()
    drawLine(VeColors.Playhead, Offset(centerX, 0f), Offset(centerX, size.height), playheadStroke)
    val head = 6.dp.toPx()
    val path = Path().apply {
        moveTo(centerX - head, 0f)
        lineTo(centerX + head, 0f)
        lineTo(centerX + head, head)
        lineTo(centerX, head * 2)
        lineTo(centerX - head, head)
        close()
    }
    drawPath(path, VeColors.Playhead)
}
