package com.tingeltangel.videoeditor.feature.editor

import android.util.Log
import androidx.compose.animation.splineBasedDecay
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import com.tingeltangel.videoeditor.feature.editor.timeline.ZoomIcons
import com.tingeltangel.videoeditor.core.model.TimelineZoom
import com.tingeltangel.videoeditor.core.model.FrameRuler
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tingeltangel.videoeditor.core.designsystem.VeColors
import com.tingeltangel.videoeditor.core.model.Clip
import com.tingeltangel.videoeditor.core.model.FrameRate
import com.tingeltangel.videoeditor.core.model.MediaType
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.Timecode
import com.tingeltangel.videoeditor.core.model.Timeline
import com.tingeltangel.videoeditor.core.model.TimelineOps
import com.tingeltangel.videoeditor.core.model.Track
import com.tingeltangel.videoeditor.core.model.ResolvedTransition
import com.tingeltangel.videoeditor.core.model.TrackType
import com.tingeltangel.videoeditor.core.model.TransitionKind
import com.tingeltangel.videoeditor.core.model.TransitionLayout
import com.tingeltangel.videoeditor.core.model.TransitionRef
import com.tingeltangel.videoeditor.engine.api.PlaybackState
import com.tingeltangel.videoeditor.core.model.AnimTarget
import com.tingeltangel.videoeditor.core.model.AudioEdits
import com.tingeltangel.videoeditor.core.model.KeyframeEdits
import com.tingeltangel.videoeditor.core.model.hasVisualAnimation
import com.tingeltangel.videoeditor.core.model.isAnimated
import com.tingeltangel.videoeditor.core.model.AudioMath
import com.tingeltangel.videoeditor.core.model.ClipEdits
import com.tingeltangel.videoeditor.core.model.envelopeDbAt
import com.tingeltangel.videoeditor.core.model.gainAt
import com.tingeltangel.videoeditor.core.model.TrimEdge
import com.tingeltangel.videoeditor.feature.editor.timeline.ClipDrag
import com.tingeltangel.videoeditor.feature.editor.timeline.ClipTrim
import com.tingeltangel.videoeditor.feature.editor.timeline.TimelineMappingKey
import com.tingeltangel.videoeditor.feature.editor.timeline.TimelineMedia
import com.tingeltangel.videoeditor.feature.editor.timeline.TimelineViewport
import com.tingeltangel.videoeditor.feature.editor.timeline.TrackLayout
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** Größen der Timeline; im Querformat kompakter. */
data class TimelineMetrics(
    val videoTrackHeight: Dp,
    val audioTrackHeight: Dp,
    val headerWidth: Dp,
) {
    companion object {
        val Portrait = TimelineMetrics(videoTrackHeight = 56.dp, audioTrackHeight = 44.dp, headerWidth = 92.dp)
        val Landscape = TimelineMetrics(videoTrackHeight = 46.dp, audioTrackHeight = 38.dp, headerWidth = 88.dp)
    }
}

private val RulerHeight = 28.dp
private val FooterHeight = 44.dp
private val StartInset = 16.dp
private const val DEFAULT_DP_PER_SECOND = 60f

private val VideoLane = Color(0xFF111620)
private val VideoLaneAlt = Color(0xFF0F131B)
private val AudioLane = Color(0xFF0F1612)
private val AudioLaneAlt = Color(0xFF0D130F)
private val VideoHeader = Color(0xFF151A23)
private val AudioHeader = Color(0xFF141A16)
private val SnapColor = Color(0xFFFFC53D)
private val SfxGhostColor = Color(0xFF3DDC97)
private val SoloColor = Color(0xFFFFC53D)
private val LockColor = Color(0xFFFF9F43)
private val TrimHandleColor = Color(0xFFF2F2F2)

/**
 * Multitrack-Timeline: Zeitlineal, Spurköpfe und Spurfläche.
 *
 * Touch:
 * - Wischen (eine Hand) scrollt horizontal **und** vertikal, mit Schwung.
 * - Zwei Finger zoomen um den Mittelpunkt der Finger.
 * - Tippen wählt einen Clip, Tippen ins Leere hebt die Auswahl auf. Im Mehrfachauswahl-Modus
 *   schaltet Tippen Clips in der Auswahl um.
 * - Langes Drücken auf einen Clip und Ziehen verschiebt ihn (bzw. die ganze Auswahl) zeitlich und
 *   auf andere Spuren – framegenau, mit magnetischem Einrasten an Clipkanten und Playhead.
 * - Ausgewählte Clips haben Trim-Griffe an beiden Kanten; Ziehen am Griff trimmt sofort.
 * - Doppeltippen auf eine Spur (oder das Vergrößern-Symbol im Spurkopf) öffnet die Einzelspur-Ansicht.
 * - Tippen oder Ziehen im Lineal setzt den Playhead.
 */
@Composable
fun TimelinePane(
    project: Project,
    playback: PlaybackState,
    state: EditorUiState,
    media: TimelineMedia,
    metrics: TimelineMetrics,
    actions: EditorActions,
    modifier: Modifier = Modifier,
    viewport: TimelineViewport = rememberTimelineViewport(),
) {
    val density = LocalDensity.current
    val timeline = project.timeline
    val layout = remember(timeline.tracks, metrics, density) {
        with(density) {
            TrackLayout(timeline.tracks, metrics.videoTrackHeight.toPx(), metrics.audioTrackHeight.toPx(), FooterHeight.toPx())
        }
    }
    viewport.contentDurationUs = timeline.durationUs
    viewport.contentHeight = layout.contentHeight

    // Playhead sichtbar halten (Wiedergabe und Sprünge), außer der Nutzer bewegt gerade die Timeline.
    val currentPosition by rememberUpdatedState(playback.positionUs)
    // Audio-Bereich geöffnet: die Spur des ausgewählten Audioclips (sonst A1) in den sichtbaren Bereich holen,
    // damit Fades, Lautstärkelinie und Keyframes beim Einstellen zu sehen sind.
    // Ebenso für Farbe/Effekte die Spur des ausgewählten Videoclips (sonst V1).
    val laneType = when (state.panelCategory) {
        ToolCategory.AUDIO -> TrackType.AUDIO
        ToolCategory.COLOR, ToolCategory.EFFECTS, ToolCategory.MASK -> TrackType.VIDEO
        // Keyframes: Spur des ausgewählten Clips (Bild oder Ton) sichtbar halten
        ToolCategory.KEYFRAMES -> state.selectedClipIds.firstNotNullOfOrNull { timeline.trackOf(it) }?.type ?: TrackType.VIDEO
        else -> null
    }
    val audioLane = if (laneType != null) {
        val selected = state.selectedClipIds.mapNotNull { timeline.trackOf(it) }.firstOrNull { it.type == laneType }
        val fallback = if (laneType == TrackType.AUDIO) layout.tracks.firstOrNull { it.type == laneType } else layout.tracks.lastOrNull { it.type == laneType }
        layout.tracks.indexOfFirst { it.id == (selected ?: fallback)?.id }
    } else {
        -1
    }
    LaunchedEffect(audioLane, layout) {
        if (audioLane < 0) return@LaunchedEffect
        while (viewport.viewportHeight <= 0f) withFrameNanos { }
        val top = layout.tops[audioLane]
        val bottom = top + layout.heights[audioLane]
        if (top < viewport.scrollY || bottom > viewport.scrollY + viewport.viewportHeight) {
            viewport.scrollBy(0f, top - viewport.scrollY)
        }
    }
    LaunchedEffect(viewport) {
        snapshotFlow { currentPosition }.collect { if (!viewport.isInteracting) viewport.follow(it) }
    }

    Column(modifier.background(VeColors.TimelineBackground)) {
        TimelineEditBar(state, actions)
        HorizontalDivider(color = VeColors.Outline)
        Row(Modifier.height(RulerHeight)) {
            Row(
                Modifier
                    .width(metrics.headerWidth)
                    .fillMaxHeight()
                    .background(VeColors.RulerBackground)
                    .padding(start = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "${viewport.zoomPercent.takeIf { it > 0 } ?: "<1"} %",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = VeColors.TextTertiary,
                    maxLines = 1,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("timeline_zoom"),
                )
                ZoomToggleButton(viewport, timeline.durationUs, { currentPosition }, "Timeline einpassen", "timeline_zoom_toggle") { icon, description, onClick ->
                    SmallIconToggle(icon, description, active = false, size = 26.dp, onClick = onClick)
                }
            }
            VerticalDivider(color = VeColors.Outline)
            TimeRuler(
                viewport = viewport,
                frameRate = project.settings.frameRate,
                playheadUs = playback.positionUs,
                onSeek = actions.onSeek,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            )
        }
        HorizontalDivider(color = VeColors.Outline)
        Row(Modifier.weight(1f)) {
            TrackHeaders(
                timeline = timeline,
                viewport = viewport,
                metrics = metrics,
                actions = actions,
                modifier = Modifier
                    .width(metrics.headerWidth)
                    .fillMaxHeight(),
            )
            VerticalDivider(color = VeColors.Outline)
            TrackArea(
                project = project,
                layout = layout,
                viewport = viewport,
                playheadUs = playback.positionUs,
                state = state,
                media = media,
                actions = actions,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            )
        }
    }
}

/**
 * Sichtbarer Ausschnitt einer Timeline-Ansicht. Wird oberhalb des Ansichtswechsels gehalten, damit
 * Übersicht und Einzelspur-Ansicht ihren Bildlauf und Zoom behalten.
 */
@Composable
fun rememberTimelineViewport(): TimelineViewport {
    val density = LocalDensity.current
    return remember(density) {
        with(density) {
            TimelineViewport(
                initialPxPerSecond = DEFAULT_DP_PER_SECOND.dp.toPx(),
                // Klein genug, dass „Einpassen“ auch Projekte über zwei Stunden ganz zeigt
                minPxPerSecond = 0.04.dp.toPx(),
                maxPxPerSecond = 1_500.dp.toPx(),
                startInsetPx = StartInset.toPx(),
            )
        }
    }
}

// region Lineal

/** Semantik des Lineals: sichtbare Bild-Beschriftungen (Bildindex, Text, x) – für Gerätetests. */
val RulerFramesKey = SemanticsPropertyKey<List<RulerFrameLabel>>("RulerFrames")

data class RulerFrameLabel(val frame: Long, val text: String, val x: Float)

/** Feste Maße des Lineals in Pixeln (einmal je Dichte gemessen). */
internal class RulerMetrics(
    /** Mindestabstand der Sekunden-Beschriftungen (wie bisher 84 dp). */
    val secondsMinPx: Float,
    /** Breite einer zweistelligen Bildnummer je Schriftgröße ([FRAME_FONT_SIZES]). */
    val frameLabelWidthPx: FloatArray,
    val gapPx: Float,
    val minTickPx: Float,
    val highlightMinPx: Float,
)

/** Schriftgrößen der Bildnummern (größte zuerst); passt die größte nicht, wird kleiner gesetzt. */
private val FRAME_FONT_SIZES = floatArrayOf(10f, 9f, 8f)

/** Bild-Ebene des Lineals: Beschriftung alle [step] Bilder in Schrift [fontIndex], Striche alle [tickStep] Bilder. */
internal data class FrameRulerPlan(val step: Int, val fontIndex: Int, val tickStep: Int, val pxPerFrame: Double)

/**
 * Wählt die Bild-Ebene für den aktuellen Zoom oder null (dann Sekunden/Minuten wie bisher).
 * Jedes Bild beschriftet, sobald eine zweistellige Nummer mit Abstand hineinpasst (Schrift wird bei
 * Bedarf bis 8 sp verkleinert); sonst jedes 2., 3., 5. … Bild (Teiler der Sekunde), solange eine
 * Sekunde breit genug für die Sekunden-Beschriftung ist.
 */
internal fun frameRulerPlan(pxPerSecond: Double, frameRate: FrameRate, m: RulerMetrics): FrameRulerPlan? {
    if (pxPerSecond < m.secondsMinPx) return null
    val perFrame = FrameRuler.pxPerFrame(pxPerSecond, frameRate)
    val tickStep = FrameRuler.tickStep(pxPerSecond, frameRate, m.minTickPx.toDouble()) ?: frameRate.nominalFps
    for (i in FRAME_FONT_SIZES.indices) {
        if (perFrame >= m.frameLabelWidthPx[i] + m.gapPx) return FrameRulerPlan(1, i, 1, perFrame)
    }
    val small = FRAME_FONT_SIZES.indices.first { FRAME_FONT_SIZES[it] == 9f }
    val step = FrameRuler.labelStep(pxPerSecond, frameRate, (m.frameLabelWidthPx[small] + m.gapPx).toDouble(), m.secondsMinPx.toDouble()) ?: return null
    return FrameRulerPlan(step, small, minOf(tickStep, step), perFrame)
}

/** Sichtbare Bild-Beschriftungen (gleiche Rechnung wie beim Zeichnen). */
internal fun rulerFrameLabels(viewport: TimelineViewport, frameRate: FrameRate, width: Float, plan: FrameRulerPlan): List<RulerFrameLabel> {
    val range = FrameRuler.visibleFrames(viewport.timeAt(0f), viewport.timeAt(width), frameRate)
    val out = ArrayList<RulerFrameLabel>()
    for (k in range) {
        val x = viewport.xOf(Timecode.frameStartUs(k, frameRate))
        if (x < 0f || x > width) continue
        when {
            FrameRuler.isSecondStart(k, frameRate) -> out += RulerFrameLabel(k, FrameRuler.secondLabel(FrameRuler.secondOf(k, frameRate)), x)
            k % plan.step == 0L -> out += RulerFrameLabel(k, FrameRuler.frameInSecond(k, frameRate).toString(), x)
        }
    }
    return out
}

@Composable
internal fun TimeRuler(
    viewport: TimelineViewport,
    frameRate: FrameRate,
    playheadUs: Long,
    onSeek: (Long) -> Unit,
    modifier: Modifier,
) {
    val textMeasurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, color = VeColors.TextSecondary)
    val frameStyles = remember(labelStyle) {
        FRAME_FONT_SIZES.map { labelStyle.copy(fontSize = it.sp, lineHeight = (it + 1f).sp, color = VeColors.TextTertiary) }
    }
    val density = LocalDensity.current
    val metrics = remember(density, textMeasurer, frameStyles) {
        with(density) {
            RulerMetrics(
                secondsMinPx = 84.dp.toPx(),
                frameLabelWidthPx = FloatArray(frameStyles.size) { textMeasurer.measure("88", style = frameStyles[it], softWrap = false, maxLines = 1).size.width.toFloat() },
                gapPx = 6.dp.toPx(),
                minTickPx = 4.dp.toPx(),
                highlightMinPx = 6.dp.toPx(),
            )
        }
    }
    val seek by rememberUpdatedState(onSeek)
    var rulerWidth by remember { mutableFloatStateOf(0f) }
    // Für die Semantik in der Komposition gelesen: Bildlauf/Zoom-Änderungen erneuern die
    // Beschriftungsliste zuverlässig (das Zeichnen selbst liest den Ausschnitt im Draw-Schritt)
    val semanticsScroll = viewport.scrollX
    val semanticsPps = viewport.pxPerSecond
    val semanticsWidth = rulerWidth
    Canvas(
        modifier
            .clipToBounds()
            .testTag("timeline_ruler")
            .onSizeChanged { rulerWidth = it.width.toFloat() }
            .semantics {
                this[TimelineMappingKey] = semanticsScroll to semanticsPps
                val plan = frameRulerPlan(semanticsPps.toDouble(), frameRate, metrics)
                this[RulerFramesKey] = if (plan == null) emptyList() else rulerFrameLabels(viewport, frameRate, semanticsWidth, plan)
            }
            .pointerInput(viewport) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    viewport.isInteracting = true
                    try {
                        seek(viewport.timeAt(down.position.x).coerceAtLeast(0L))
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            if (change.positionChanged()) {
                                seek(viewport.timeAt(change.position.x).coerceAtLeast(0L))
                                change.consume()
                            }
                        }
                    } finally {
                        viewport.isInteracting = false
                    }
                }
            },
    ) {
        drawRect(VeColors.RulerBackground)
        val plan = frameRulerPlan(viewport.pxPerSecond.toDouble(), frameRate, metrics)
        if (plan != null) {
            drawFrameRuler(viewport, frameRate, plan, metrics, playheadUs, textMeasurer, labelStyle, frameStyles[plan.fontIndex])
        } else {
            forEachTick(viewport, size.width, 84.dp.toPx()) { x, timeUs, major ->
                val tickHeight = if (major) size.height * 0.42f else size.height * 0.2f
                drawLine(
                    if (major) VeColors.TextTertiary else VeColors.OutlineStrong,
                    Offset(x, size.height - tickHeight),
                    Offset(x, size.height),
                    1f,
                )
                if (major) {
                    val layout = textMeasurer.measure(
                        Timecode.formatRuler(timeUs, frameRate, false),
                        style = labelStyle,
                        softWrap = false,
                        maxLines = 1,
                    )
                    drawText(layout, topLeft = Offset(x + 4.dp.toPx(), 3.dp.toPx()))
                }
            }
        }
        // Playhead-Kopf
        val x = viewport.xOf(playheadUs)
        if (x > -20f && x < size.width + 20f) {
            val head = 7.dp.toPx()
            val path = Path().apply {
                moveTo(x - head, size.height - head * 1.6f)
                lineTo(x + head, size.height - head * 1.6f)
                lineTo(x + head, size.height - head * 0.6f)
                lineTo(x, size.height)
                lineTo(x - head, size.height - head * 0.6f)
                close()
            }
            drawPath(path, VeColors.Playhead)
            drawLine(VeColors.Playhead, Offset(x, 0f), Offset(x, size.height), 2.dp.toPx())
        }
    }
}

/**
 * Bild-Ebene: Sekunden-Beschriftung oben (wie bisher), darunter die Bildnummern innerhalb der
 * Sekunde. Alle Positionen kommen aus ganzzahligen Bildindizes (Bildanfang = [Timecode.frameStartUs]).
 * Das Bild unter dem Abspielkopf wird hinterlegt, seine Nummer in der Playhead-Farbe gezeigt.
 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawFrameRuler(
    viewport: TimelineViewport,
    frameRate: FrameRate,
    plan: FrameRulerPlan,
    metrics: RulerMetrics,
    playheadUs: Long,
    textMeasurer: androidx.compose.ui.text.TextMeasurer,
    secondStyle: TextStyle,
    frameStyle: TextStyle,
) {
    val range = FrameRuler.visibleFrames(viewport.timeAt(0f), viewport.timeAt(size.width), frameRate)
    val playheadFrame = Timecode.frameIndex(playheadUs, frameRate)
    if (plan.pxPerFrame >= metrics.highlightMinPx && playheadFrame in range) {
        val x0 = viewport.xOf(Timecode.frameStartUs(playheadFrame, frameRate))
        val x1 = viewport.xOf(Timecode.frameStartUs(playheadFrame + 1, frameRate))
        drawRect(VeColors.Playhead.copy(alpha = 0.16f), Offset(x0, 0f), androidx.compose.ui.geometry.Size(x1 - x0, size.height))
    }
    val frameTop = 16.dp.toPx()
    for (k in range) {
        val second = FrameRuler.isSecondStart(k, frameRate)
        val labeled = !second && k % plan.step == 0L
        if (!second && !labeled && k % plan.tickStep != 0L) continue
        val x = viewport.xOf(Timecode.frameStartUs(k, frameRate))
        if (x < -60f || x > size.width + 2f) continue
        val tickHeight = size.height * when {
            second -> 0.42f
            labeled -> 0.28f
            else -> 0.16f
        }
        drawLine(
            if (second || labeled) VeColors.TextTertiary else VeColors.OutlineStrong,
            Offset(x, size.height - tickHeight),
            Offset(x, size.height),
            1f,
        )
        if (second) {
            val layout = textMeasurer.measure(FrameRuler.secondLabel(FrameRuler.secondOf(k, frameRate)), style = secondStyle, softWrap = false, maxLines = 1)
            drawText(layout, topLeft = Offset(x + 4.dp.toPx(), 3.dp.toPx()))
        } else if (labeled) {
            val style = if (k == playheadFrame) frameStyle.copy(color = VeColors.Playhead) else frameStyle
            val layout = textMeasurer.measure(FrameRuler.frameInSecond(k, frameRate).toString(), style = style, softWrap = false, maxLines = 1)
            // Jedes Bild beschriftet: Nummer mittig im Bild (rechts neben dem Kopf des Abspielkopfs);
            // bei größeren Schritten wie die übrigen Beschriftungen rechts neben dem Strich
            val textX = if (plan.step == 1) {
                val cell = plan.pxPerFrame.toFloat()
                val w = layout.size.width
                val clearOfHead = 8.dp.toPx()
                if (clearOfHead + w <= cell - 2.dp.toPx()) maxOf(x + (cell - w) / 2f, x + clearOfHead) else x + (cell - w) / 2f
            } else {
                x + 2.dp.toPx()
            }
            drawText(layout, topLeft = Offset(textX, frameTop))
        }
    }
}

/** Sekunden-/Minuten-Ebene: ruft [block] für jede sichtbare Lineal-Marke auf (Abstand passt sich dem Zoom an). */
private inline fun forEachTick(
    viewport: TimelineViewport,
    width: Float,
    minSpacingPx: Float,
    block: (x: Float, timeUs: Long, major: Boolean) -> Unit,
) {
    val pps = viewport.pxPerSecond
    val candidates = doubleArrayOf(1.0, 2.0, 5.0, 10.0, 15.0, 30.0, 60.0, 120.0, 300.0, 600.0, 1800.0, 3600.0, 7200.0)
    val major = candidates.firstOrNull { it * pps >= minSpacingPx } ?: 3600.0
    val subdivisions = 5
    val minor = major / subdivisions
    val startSec = max(0.0, (viewport.scrollX / pps).toDouble())
    val endSec = (viewport.scrollX + width) / pps.toDouble()
    val first = floor(startSec / minor).toLong()
    val last = ceil(endSec / minor).toLong()
    for (tick in first..last) {
        val seconds = tick * minor
        val x = (seconds * pps - viewport.scrollX).toFloat()
        block(x, (seconds * 1_000_000).roundToLong(), tick % subdivisions == 0L)
    }
}

private fun Double.roundToLong(): Long = kotlin.math.round(this).toLong()

/**
 * Zoom-Schaltfläche: wechselt zwischen Gesamtansicht (vier Pfeile nach außen, wie bisher) und größter
 * Zoomstufe (vier Pfeile nach innen). Das Symbol folgt dem tatsächlichen Zustand: Nur wenn gerade die
 * Gesamtansicht zu sehen ist, vergrößert ein Tipp auf das Maximum; nach manuellem Zoomen oder Scrollen
 * passt er zuerst wieder ein. Abgeleiteter State – neu gezeichnet wird nur beim Wechsel des Zustands.
 */
@Composable
internal fun ZoomToggleButton(
    viewport: TimelineViewport,
    durationUs: Long,
    playheadUs: () -> Long,
    fitDescription: String,
    tag: String,
    content: @Composable (icon: ImageVector, description: String, onClick: () -> Unit) -> Unit,
) {
    val currentDuration by rememberUpdatedState(durationUs)
    val action by remember(viewport) { derivedStateOf { viewport.zoomAction(currentDuration) } }
    val icon = if (action == TimelineZoom.Action.MAX) ZoomIcons.Max else ZoomIcons.Fit
    val description = if (action == TimelineZoom.Action.MAX) "Maximal hineinzoomen" else fitDescription
    Box(
        Modifier
            .testTag(tag)
            .semantics { stateDescription = if (action == TimelineZoom.Action.MAX) "Gesamtansicht" else "Gezoomt" },
    ) {
        content(icon, description) { viewport.toggleZoom(playheadUs(), currentDuration) }
    }
}

// endregion

// region Spurköpfe

@Composable
private fun TrackHeaders(
    timeline: Timeline,
    viewport: TimelineViewport,
    metrics: TimelineMetrics,
    actions: EditorActions,
    modifier: Modifier,
) {
    Box(
        modifier
            .clipToBounds()
            .background(VeColors.Surface)
            .draggable(
                state = rememberDraggableState { delta -> viewport.scrollBy(0f, -delta) },
                orientation = Orientation.Vertical,
            ),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .wrapContentHeight(align = Alignment.Top, unbounded = true)
                .offset { IntOffset(0, -viewport.scrollY.roundToInt()) },
        ) {
            timeline.tracks.forEach { track ->
                TrackHeader(
                    track = track,
                    height = if (track.type == TrackType.VIDEO) metrics.videoTrackHeight else metrics.audioTrackHeight,
                    audible = timeline.isAudible(track),
                    canRemove = TimelineOps.canRemoveTrack(timeline, track.id),
                    actions = actions,
                )
            }
            AddTrackFooter(actions)
        }
    }
}

@Composable
private fun TrackHeader(
    track: Track,
    height: Dp,
    audible: Boolean,
    canRemove: Boolean,
    actions: EditorActions,
) {
    // Bild-Spuren (Video, Text, Untertitel) haben „sichtbar“, Audiospuren „stumm/solo“
    val isVideo = track.type != TrackType.AUDIO
    val accent = when (track.type) {
        TrackType.VIDEO -> VeColors.TrackVideoLabel
        TrackType.AUDIO -> VeColors.TrackAudioLabel
        TrackType.TEXT -> VeColors.TrackTextLabel
        TrackType.SUBTITLE -> VeColors.TrackSubtitleLabel
    }
    val active = if (isVideo) track.isVisible else audible
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .height(height - 1.dp)
                .background(if (isVideo) VideoHeader else AudioHeader)
                .testTag("track_header_${track.id}"),
        ) {
            Box(
                Modifier
                    .width(3.dp)
                    .fillMaxHeight()
                    .background(if (active) accent else accent.copy(alpha = 0.3f)),
            )
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(start = 6.dp, end = 2.dp),
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        when (track.type) {
                            TrackType.VIDEO -> Icons.Rounded.Movie
                            TrackType.AUDIO -> Icons.Rounded.MusicNote
                            TrackType.TEXT -> Icons.Rounded.TextFields
                            TrackType.SUBTITLE -> Icons.Rounded.Subtitles
                        },
                        contentDescription = null,
                        tint = if (active) accent else VeColors.TextTertiary,
                        modifier = Modifier.size(11.dp),
                    )
                    Spacer(Modifier.width(3.dp))
                    Text(
                        track.name,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = if (active) VeColors.TextPrimary else VeColors.TextTertiary,
                        maxLines = 1,
                        modifier = Modifier.weight(1f),
                    )
                    SmallIconToggle(Icons.Rounded.OpenInFull, "${track.name} vergrößern", active = false, size = 18.dp) {
                        actions.onFocusTrack(track.id)
                    }
                    TrackMenu(track, canRemove, actions)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (isVideo) {
                        SmallIconToggle(
                            if (track.isVisible) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                            if (track.isVisible) "${track.name} ausblenden" else "${track.name} einblenden",
                            active = !track.isVisible,
                            activeColor = VeColors.Danger,
                        ) { actions.onToggleTrackVisible(track.id) }
                    } else {
                        SmallIconToggle(
                            if (track.isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                            if (track.isMuted) "${track.name} Ton an" else "${track.name} stumm",
                            active = track.isMuted,
                            activeColor = VeColors.Danger,
                        ) { actions.onToggleTrackMuted(track.id) }
                        SmallIconToggle(
                            Icons.Rounded.Headphones,
                            if (track.isSolo) "${track.name} Solo aus" else "${track.name} solo",
                            active = track.isSolo,
                            activeColor = SoloColor,
                        ) { actions.onToggleTrackSolo(track.id) }
                    }
                    SmallIconToggle(
                        if (track.isLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                        if (track.isLocked) "${track.name} entsperren" else "${track.name} sperren",
                        active = track.isLocked,
                        activeColor = LockColor,
                    ) { actions.onToggleTrackLocked(track.id) }
                }
            }
        }
        HorizontalDivider(color = VeColors.Outline)
    }
}

@Composable
private fun TrackMenu(track: Track, canRemove: Boolean, actions: EditorActions) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        SmallIconToggle(Icons.Rounded.MoreVert, "Optionen ${track.name}", active = false, size = 18.dp) { expanded = true }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            if (track.type == TrackType.AUDIO) {
                var volume by remember(track.volume) { mutableFloatStateOf(track.volume) }
                Column(Modifier.width(220.dp).padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Text(
                        "Lautstärke ${track.name}: ${formatDb(AudioMath.gainToDb(volume))}",
                        style = MaterialTheme.typography.labelMedium,
                        color = VeColors.TextSecondary,
                    )
                    Slider(
                        value = volume,
                        onValueChange = { volume = it },
                        onValueChangeFinished = { actions.onSetTrackVolume(track.id, volume) },
                        valueRange = 0f..AudioMath.MAX_TRACK_GAIN,
                        colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = VeColors.Accent),
                    )
                }
                HorizontalDivider(color = VeColors.Outline)
            }
            DropdownMenuItem(
                text = { Text("Einzelspur-Ansicht") },
                leadingIcon = { Icon(Icons.Rounded.OpenInFull, contentDescription = null) },
                onClick = {
                    expanded = false
                    actions.onFocusTrack(track.id)
                },
            )
            DropdownMenuItem(
                text = { Text("Spur ${track.name} löschen") },
                leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null) },
                enabled = canRemove,
                colors = MenuDefaults.itemColors(textColor = VeColors.Danger, leadingIconColor = VeColors.Danger),
                onClick = {
                    expanded = false
                    actions.onRemoveTrack(track.id)
                },
            )
        }
    }
}

@Composable
private fun AddTrackFooter(actions: EditorActions) {
    var expanded by remember { mutableStateOf(false) }
    Box(
        Modifier
            .fillMaxWidth()
            .height(FooterHeight)
            .padding(6.dp),
    ) {
        Row(
            Modifier
                .fillMaxSize()
                .clip(MaterialTheme.shapes.small)
                .background(VeColors.SurfaceHigh)
                .clickable { expanded = true }
                .semantics { contentDescription = "Spur hinzufügen" },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
        ) {
            Icon(Icons.Rounded.Add, contentDescription = null, tint = VeColors.Accent, modifier = Modifier.size(16.dp))
            Text("Spur", style = MaterialTheme.typography.labelMedium, color = VeColors.TextPrimary)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text("Videospur hinzufügen") },
                leadingIcon = { Icon(Icons.Rounded.Movie, contentDescription = null, tint = VeColors.TrackVideoLabel) },
                onClick = {
                    expanded = false
                    actions.onAddTrack(TrackType.VIDEO)
                },
            )
            DropdownMenuItem(
                text = { Text("Audiospur hinzufügen") },
                leadingIcon = { Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = VeColors.TrackAudioLabel) },
                onClick = {
                    expanded = false
                    actions.onAddTrack(TrackType.AUDIO)
                },
            )
            DropdownMenuItem(
                text = { Text("Textspur hinzufügen") },
                leadingIcon = { Icon(Icons.Rounded.TextFields, contentDescription = null, tint = VeColors.TrackTextLabel) },
                onClick = {
                    expanded = false
                    actions.onAddTrack(TrackType.TEXT)
                },
            )
        }
    }
}

/** Kompakter Schalter ohne 48-dp-Mindestfläche (dicht gepackte Spurköpfe). */
@Composable
internal fun SmallIconToggle(
    icon: ImageVector,
    description: String,
    active: Boolean,
    activeColor: Color = VeColors.Accent,
    size: Dp = 22.dp,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .size(size)
            .clip(MaterialTheme.shapes.extraSmall)
            .clickable(onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = if (active) activeColor else VeColors.TextTertiary, modifier = Modifier.size(size * 0.66f))
    }
}

// endregion

// region Spurfläche

private enum class Decision { Tap, Pan, Zoom, Cancel, LongPress }

private const val LOG_TAG = "Timeline"

/** Getroffener Trim-Griff: Clip, Kante und Spur. */
private data class HandleHit(val track: Track, val clip: Clip, val edge: TrimEdge)

/** Laufender Zug an einem Fade-Griff (START = Fade-In, END = Fade-Out). */
private data class FadeDrag(val clipId: String, val edge: TrimEdge, val grabOffsetUs: Long, val valueUs: Long, val preview: Timeline?)

@Composable
internal fun TrackArea(
    project: Project,
    layout: TrackLayout,
    viewport: TimelineViewport,
    playheadUs: Long,
    state: EditorUiState,
    media: TimelineMedia,
    actions: EditorActions,
    modifier: Modifier,
    /** Einzelspur-Ansicht: Wischen nach unten kehrt zur Übersicht zurück. */
    onSwipeDown: (() -> Unit)? = null,
    areaTag: String = "timeline_tracks",
) {
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val textMeasurer = rememberTextMeasurer()
    val drag: MutableState<ClipDrag?> = remember { mutableStateOf(null) }
    val trim: MutableState<ClipTrim?> = remember { mutableStateOf(null) }
    val fade: MutableState<FadeDrag?> = remember { mutableStateOf(null) }
    val clipLabel = MaterialTheme.typography.labelSmall.copy(color = Color.White, fontWeight = FontWeight.Medium)
    val hintStyle = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, color = Color.White.copy(alpha = 0.6f))
    val infoStyle = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, color = Color.Black, fontWeight = FontWeight.Bold)

    val currentProject by rememberUpdatedState(project)
    val currentLayout by rememberUpdatedState(layout)
    val currentActions by rememberUpdatedState(actions)
    val currentPlayhead by rememberUpdatedState(playheadUs)
    val currentState by rememberUpdatedState(state)
    val snapPx = with(density) { 12.dp.toPx() }
    val edgePx = with(density) { 28.dp.toPx() }
    val handleHitPx = with(density) { 20.dp.toPx() }
    val fadeHitPx = with(density) { 18.dp.toPx() }
    val laneInsetPx = with(density) { 3.dp.toPx() }
    val fadeOffsetPx = with(density) { FADE_HANDLE_OFFSET.toPx() }
    val fadeRadiusPx = with(density) { FADE_HANDLE_SIZE.toPx() / 2 }
    val doubleTapSlopPx = with(density) { 40.dp.toPx() }
    val swipeDownPx = with(density) { 96.dp.toPx() }
    val currentSwipeDown by rememberUpdatedState(onSwipeDown)
    // Letztes Tippen (Zeit, Ort) für Doppeltippen über zwei Gesten hinweg
    var lastTap by remember { mutableStateOf<Pair<Long, Offset>?>(null) }

    /** Spur (aktueller Stand) an einer Bildschirmposition – nur Spuren dieser Ansicht. */
    fun trackAt(position: Offset): Track? {
        val index = currentLayout.indexAt(position.y + viewport.scrollY)
        val id = currentLayout.tracks.getOrNull(index)?.id ?: return null
        return currentProject.timeline.track(id)
    }

    fun hitClip(position: Offset): Pair<Track, Clip>? {
        val track = trackAt(position) ?: return null
        val time = viewport.timeAt(position.x)
        val clip = track.clips.firstOrNull { time >= it.startUs && time < it.endUs } ?: return null
        return track to clip
    }

    // Ablageziel für Soundeffekte aus der Bibliothek: Ort (Wurzelkoordinaten) → Audiospur und Zeit
    var areaBounds by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    val sfxDrag = LocalSfxDrag.current
    RegisterSfxDropTarget(areaTag) { root ->
        val bounds = areaBounds ?: return@RegisterSfxDropTarget null
        if (!bounds.contains(root)) return@RegisterSfxDropTarget null
        val local = root - bounds.topLeft
        val track = trackAt(local)?.takeIf { it.type == TrackType.AUDIO && !it.isLocked } ?: return@RegisterSfxDropTarget null
        SfxDropTarget(track.id, viewport.timeAt(local.x).coerceAtLeast(0L))
    }

    /** Übergangsmarke (mittleres Band der Videospur) an einer Position. */
    fun hitTransition(position: Offset): TransitionRef? {
        val index = currentLayout.indexAt(position.y + viewport.scrollY)
        val track = trackAt(position)?.takeIf { it.type == TrackType.VIDEO } ?: return null
        val top = currentLayout.tops[index] - viewport.scrollY
        val height = currentLayout.heights[index]
        val band = transitionBand(top, height, density.density)
        if (position.y < band.first - 6f || position.y > band.second + 6f) return null
        val minWidth = with(density) { TRANSITION_MIN_WIDTH.toPx() }
        return TransitionLayout.resolve(track).firstOrNull { r ->
            if (!transitionMarkerFits(r, viewport, minWidth)) return@firstOrNull false
            val (left, right) = transitionSpan(r, viewport, minWidth)
            position.x in left..right
        }?.ref
    }

    /** Trim-Griffe gibt es an ausgewählten Clips auf nicht gesperrten Spuren. */
    fun hitHandle(position: Offset): HandleHit? {
        val track = trackAt(position) ?: return null
        if (track.isLocked) return null
        var best: HandleHit? = null
        var bestDistance = handleHitPx
        track.clips.filter { it.id in currentState.selectedClipIds }.forEach { clip ->
            val left = viewport.xOf(clip.startUs)
            val right = viewport.xOf(clip.endUs)
            // Bei sehr kurzen Clips die Griffzonen nicht überlappen lassen.
            val zone = min(handleHitPx, (right - left) / 2f)
            val dLeft = abs(position.x - left)
            val dRight = abs(position.x - right)
            if (dLeft <= max(zone, 6f) && dLeft < bestDistance && position.x <= left + zone) {
                best = HandleHit(track, clip, TrimEdge.START); bestDistance = dLeft
            }
            if (dRight <= max(zone, 6f) && dRight < bestDistance && position.x >= right - zone) {
                best = HandleHit(track, clip, TrimEdge.END); bestDistance = dRight
            }
        }
        return best
    }

    /** Fade-Griffe: oben an den Fade-Enden ausgewählter Audioclips auf nicht gesperrten Spuren. */
    fun hitFadeHandle(position: Offset): Pair<Clip, TrimEdge>? {
        val index = currentLayout.indexAt(position.y + viewport.scrollY)
        val track = trackAt(position) ?: return null
        if (track.isLocked || track.type != TrackType.AUDIO) return null
        val laneTop = currentLayout.tops[index] - viewport.scrollY + laneInsetPx
        val handleY = laneTop + fadeOffsetPx
        if (abs(position.y - handleY) > fadeHitPx) return null
        var best: Pair<Clip, TrimEdge>? = null
        var bestDistance = fadeHitPx
        track.clips.filter { it.id in currentState.selectedClipIds }.forEach { clip ->
            val r = fadeRadiusPx
            val left = viewport.xOf(clip.startUs)
            val right = viewport.xOf(clip.endUs)
            val inX = (viewport.xOf(clip.startUs + clip.fadeInUs)).coerceIn(left + r + 1f, right - r - 1f)
            val outX = (viewport.xOf(clip.endUs - clip.fadeOutUs)).coerceIn(left + r + 1f, right - r - 1f)
            val dIn = abs(position.x - inX)
            val dOut = abs(position.x - outX)
            if (dIn < bestDistance) { best = clip to TrimEdge.START; bestDistance = dIn }
            if (dOut < bestDistance) { best = clip to TrimEdge.END; bestDistance = dOut }
        }
        return best
    }

    fun autoScroll(position: Offset) {
        if (position.x < edgePx) viewport.scrollBy(-edgePx / 3, 0f)
        if (position.x > viewport.viewportWidth - edgePx) viewport.scrollBy(edgePx / 3, 0f)
    }

    fun updateFade(position: Offset) {
        val current = fade.value ?: return
        val project = currentProject
        val clip = project.timeline.findClip(current.clipId) ?: return
        autoScroll(position)
        val frameRate = project.settings.frameRate
        val edgeTime = Timecode.snapToFrame((viewport.timeAt(position.x) - current.grabOffsetUs).coerceAtLeast(0L), frameRate)
        val value = when (current.edge) {
            TrimEdge.START -> edgeTime - clip.startUs
            TrimEdge.END -> clip.endUs - edgeTime
        }.coerceIn(0L, clip.durationUs)
        val preview = when (current.edge) {
            TrimEdge.START -> AudioEdits.setFades(project.timeline, setOf(clip.id), value, null)
            TrimEdge.END -> AudioEdits.setFades(project.timeline, setOf(clip.id), null, value)
        }
        fade.value = current.copy(valueUs = value, preview = preview)
    }

    /** Kandidaten für das magnetische Einrasten: Nullpunkt, Abspielkopf, Kanten anderer Clips. */
    fun snapTargets(exclude: Set<String>): List<Long> = buildList {
        add(0L)
        add(currentPlayhead)
        currentProject.timeline.tracks.forEach { track ->
            track.clips.forEach { if (it.id !in exclude) { add(it.startUs); add(it.endUs) } }
        }
    }

    fun updateDrag(position: Offset) {
        val current = drag.value ?: return
        val timeline = currentProject.timeline
        val frameRate = currentProject.settings.frameRate
        autoScroll(position)

        var start = (viewport.timeAt(position.x) - current.grabOffsetUs).coerceAtLeast(0L)
        var snapLine: Long? = null
        if (currentState.snapping) {
            val thresholdUs = (snapPx / viewport.pxPerSecond * 1_000_000f).toLong()
            var best = thresholdUs + 1
            for (candidate in snapTargets(current.movingIds)) {
                val dStart = abs(candidate - start)
                val dEnd = abs(candidate - (start + current.durationUs))
                if (dStart < best) {
                    best = dStart; snapLine = candidate
                }
                if (dEnd < best && candidate - current.durationUs >= 0) {
                    best = dEnd; snapLine = candidate
                }
            }
            snapLine?.let { line ->
                start = if (abs(line - start) <= abs(line - (start + current.durationUs))) line else line - current.durationUs
            }
        }
        if (snapLine == null) start = Timecode.snapToFrame(start, frameRate)

        val hovered = trackAt(position)
        val anchorTrack = timeline.track(current.anchorTrackId) ?: return
        val shift = if (hovered != null && hovered.type == current.anchorType) {
            ClipEdits.trackDistance(timeline, anchorTrack, hovered) ?: current.trackShift
        } else {
            current.trackShift
        }
        val delta = start - current.originalStartUs
        val target = ClipEdits.shiftedTrack(timeline, anchorTrack, shift)?.id ?: current.targetTrackId
        if (snapLine != null && snapLine != current.snapUs) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        drag.value = current.copy(
            deltaUs = delta,
            trackShift = shift,
            targetTrackId = target,
            preview = ClipEdits.moveClips(timeline, current.movingIds, delta, shift, current.anchorType),
            snapUs = snapLine,
        )
    }

    fun updateTrim(position: Offset) {
        val current = trim.value ?: return
        val project = currentProject
        autoScroll(position)
        var edge = viewport.timeAt(position.x) - current.grabOffsetUs
        var snapLine: Long? = null
        if (currentState.snapping) {
            val thresholdUs = (snapPx / viewport.pxPerSecond * 1_000_000f).toLong()
            snapLine = snapTargets(current.clipIds).minByOrNull { abs(it - edge) }?.takeIf { abs(it - edge) <= thresholdUs }
            snapLine?.let { edge = it }
        }
        val result = ClipEdits.trim(
            project.timeline, current.clipIds, current.edge, edge - current.originalEdgeUs,
            project.settings.frameRate, ClipEdits.SourceLimits.of(project),
        )
        if (snapLine != null && snapLine != current.snapUs) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        trim.value = current.copy(appliedDeltaUs = result?.appliedDeltaUs ?: 0L, preview = result?.timeline, snapUs = snapLine)
    }

    Box(
        modifier
            .clipToBounds()
            .onGloballyPositioned { areaBounds = it.boundsInRoot() }
            .onSizeChanged {
                viewport.viewportWidth = it.width.toFloat()
                viewport.viewportHeight = it.height.toFloat()
                viewport.clamp()
                // Neue Breite (z. B. nach dem Drehen): Zoom und Bildlauf bleiben, der Abspielkopf bleibt sichtbar
                viewport.follow(currentPlayhead)
            }
            .testTag(areaTag)
            .semantics { this[TimelineMappingKey] = viewport.scrollX to viewport.pxPerSecond }
            .pointerInput(viewport) {
                val decay = splineBasedDecay<Float>(this)
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    viewport.stopFling()
                    viewport.isInteracting = true
                    val tracker = VelocityTracker()
                    tracker.addPosition(down.uptimeMillis, down.position)
                    try {
                        val fadeHandle = hitFadeHandle(down.position)
                        val handle = if (fadeHandle == null) hitHandle(down.position) else null
                        val longPressMs = viewConfiguration.longPressTimeoutMillis
                        val decision = withTimeoutOrNull(longPressMs) {
                            classify(down, viewConfiguration.touchSlop, longPressMs, tracker)
                        } ?: Decision.LongPress
                        Log.d(LOG_TAG, "Geste: $decision bei ${down.position}${handle?.let { " (Griff ${it.edge} von ${it.clip.name})" } ?: ""}")
                        when {
                            // Fade-Griff: ohne langes Drücken sofort ziehen
                            fadeHandle != null && (decision == Decision.Pan || decision == Decision.LongPress) -> {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                val (clip, edge) = fadeHandle
                                val edgeUs = if (edge == TrimEdge.START) clip.startUs + clip.fadeInUs else clip.endUs - clip.fadeOutUs
                                fade.value = FadeDrag(clip.id, edge, viewport.timeAt(down.position.x) - edgeUs, if (edge == TrimEdge.START) clip.fadeInUs else clip.fadeOutUs, null)
                                dragLoop(down) { updateFade(it) }
                                fade.value?.let { final ->
                                    Log.d(LOG_TAG, "Fade beendet: ${final.edge} ${final.clipId} = ${final.valueUs} µs")
                                    if (final.preview != null) {
                                        if (final.edge == TrimEdge.START) {
                                            currentActions.onSetFades(setOf(final.clipId), final.valueUs, null)
                                        } else {
                                            currentActions.onSetFades(setOf(final.clipId), null, final.valueUs)
                                        }
                                    }
                                }
                            }
                            // Trim-Griff: ohne langes Drücken sofort ziehen
                            handle != null && (decision == Decision.Pan || decision == Decision.LongPress) -> {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                val ids = currentActions.onTrimGroup(handle.clip.id)
                                val edgeUs = if (handle.edge == TrimEdge.START) handle.clip.startUs else handle.clip.endUs
                                trim.value = ClipTrim(
                                    anchorId = handle.clip.id,
                                    clipIds = ids,
                                    edge = handle.edge,
                                    originalEdgeUs = edgeUs,
                                    grabOffsetUs = viewport.timeAt(down.position.x) - edgeUs,
                                    appliedDeltaUs = 0L,
                                    preview = null,
                                    snapUs = null,
                                )
                                dragLoop(down) { updateTrim(it) }
                                trim.value?.let { final ->
                                    Log.d(LOG_TAG, "Trim beendet: ${final.edge} ${final.clipIds} um ${final.appliedDeltaUs} µs")
                                    if (final.preview != null && final.appliedDeltaUs != 0L) {
                                        currentActions.onTrimClips(final.clipIds, final.edge, final.appliedDeltaUs)
                                    }
                                }
                            }
                            decision == Decision.Tap -> {
                                val previous = lastTap
                                val isDouble = previous != null &&
                                    down.uptimeMillis - previous.first <= viewConfiguration.doubleTapTimeoutMillis + 100 &&
                                    (down.position - previous.second).getDistance() <= doubleTapSlopPx
                                if (isDouble) {
                                    // Doppeltippen: Übersicht → Einzelspur dieser Spur, Einzelspur → Übersicht
                                    lastTap = null
                                    val swipe = currentSwipeDown
                                    if (swipe != null) swipe() else trackAt(down.position)?.let { currentActions.onFocusTrack(it.id) }
                                } else {
                                    lastTap = down.uptimeMillis to down.position
                                    val transitionHit = hitTransition(down.position)
                                    if (transitionHit != null) {
                                        Log.d(LOG_TAG, "Übergang angetippt: $transitionHit")
                                        currentActions.onSelectTransition(transitionHit)
                                    } else {
                                        currentActions.onTapClip(hitClip(down.position)?.second?.id)
                                    }
                                }
                            }
                            decision == Decision.Cancel -> Unit
                            decision == Decision.Zoom -> zoomLoop(viewport)
                            decision == Decision.Pan -> {
                                val pan = panLoop(down, viewport, tracker)
                                if (pan.secondFinger) zoomLoop(viewport)
                                val swipe = currentSwipeDown
                                if (swipe != null && !pan.secondFinger && pan.total.y > swipeDownPx && pan.total.y > abs(pan.total.x) * 2f) {
                                    Log.d(LOG_TAG, "Wischen nach unten: zurück zur Übersicht")
                                    swipe()
                                } else {
                                    val velocity = tracker.calculateVelocity()
                                    viewport.fling(scope, -velocity.x, -velocity.y, decay)
                                }
                            }
                            else -> {
                                val hit = hitClip(down.position)
                                if (hit != null && !hit.first.isLocked) {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    val moving = currentActions.onBeginDrag(hit.second.id)
                                    drag.value = ClipDrag(
                                        anchorId = hit.second.id,
                                        movingIds = moving,
                                        anchorTrackId = hit.first.id,
                                        anchorType = hit.first.type,
                                        originalStartUs = hit.second.startUs,
                                        durationUs = hit.second.durationUs,
                                        grabOffsetUs = viewport.timeAt(down.position.x) - hit.second.startUs,
                                        deltaUs = 0L,
                                        trackShift = 0,
                                        targetTrackId = hit.first.id,
                                        preview = currentProject.timeline,
                                        snapUs = null,
                                    )
                                    dragLoop(down) { updateDrag(it) }
                                    drag.value?.let { final ->
                                        Log.d(LOG_TAG, "Clip-Zug beendet: ${final.movingIds} Δ=${final.deltaUs} µs, Spuren ${final.trackShift} → ${final.targetTrackId}, gültig=${final.valid}")
                                        if (final.valid && final.changed) {
                                            currentActions.onMoveClips(final.movingIds, final.deltaUs, final.trackShift, final.anchorType)
                                        }
                                    }
                                } else {
                                    // Langes Drücken ins Leere: wie normales Wischen behandeln
                                    if (panLoop(down, viewport, tracker).secondFinger) zoomLoop(viewport)
                                }
                            }
                        }
                    } finally {
                        drag.value = null
                        trim.value = null
                        fade.value = null
                        viewport.isInteracting = false
                    }
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val currentDrag = drag.value
            val currentTrim = trim.value
            val currentFade = fade.value
            val original = project.timeline
            // Während Trim/Zug zeigt die Timeline das Ergebnis live; ungültige Züge als rote Geister.
            val shown = currentFade?.preview ?: currentTrim?.preview ?: currentDrag?.preview ?: original
            val active = currentDrag?.movingIds ?: currentTrim?.clipIds ?: emptySet()
            drawLanes(layout, viewport, shown)
            drawGrid(viewport, project.settings.frameRate)
            layout.tracks.forEachIndexed { index, layoutTrack ->
                val track = shown.track(layoutTrack.id) ?: return@forEachIndexed
                val top = layout.tops[index] - viewport.scrollY
                val height = layout.heights[index]
                if (top + height < 0f || top > size.height) return@forEachIndexed
                val dim = (track.type != TrackType.AUDIO && !track.isVisible) || (track.type == TrackType.AUDIO && !shown.isAudible(track))
                track.clips.forEach { clip ->
                    val isActive = clip.id in active
                    drawClip(
                        clip = clip,
                        project = project,
                        trackType = track.type,
                        top = top,
                        height = height,
                        viewport = viewport,
                        media = media,
                        selected = clip.id in state.selectedClipIds,
                        dimmed = dim || (isActive && currentDrag != null && !currentDrag.valid),
                        locked = track.isLocked,
                        textMeasurer = textMeasurer,
                        labelStyle = clipLabel,
                        hintStyle = hintStyle,
                        ghostValid = if (isActive && currentDrag != null && currentDrag.valid && currentDrag.changed) true else null,
                    )
                    if (clip.id in state.selectedClipIds && !track.isLocked && currentDrag == null) {
                        drawTrimHandles(clip, top, height, viewport, activeEdge = currentTrim?.takeIf { it.anchorId == clip.id }?.edge)
                    }
                }
                if (track.type == TrackType.VIDEO) {
                    val markerMin = TRANSITION_MIN_WIDTH.toPx()
                    TransitionLayout.resolve(track).forEach { r ->
                        if (transitionMarkerFits(r, viewport, markerMin)) drawTransitionMarker(r, top, height, viewport, selected = r.ref == state.selectedTransition, textMeasurer = textMeasurer, style = hintStyle)
                    }
                }
            }
            if (currentDrag != null && !currentDrag.valid) drawInvalidGhosts(currentDrag, project, layout, viewport, media, textMeasurer, clipLabel, hintStyle)
            (currentDrag?.snapUs ?: currentTrim?.snapUs)?.let {
                val sx = viewport.xOf(it)
                drawLine(SnapColor, Offset(sx, 0f), Offset(sx, size.height), 1.5.dp.toPx())
            }
            // Gezogener Soundeffekt: Vorschau auf der Zielspur
            if (sfxDrag.effect != null) {
                layout.tracks.forEachIndexed { index, layoutTrack ->
                    val top = layout.tops[index] - viewport.scrollY + 3.dp.toPx()
                    val height = layout.heights[index] - 6.dp.toPx()
                    sfxGhostRect(sfxDrag, layoutTrack.id, { viewport.xOf(it) }, top, height)?.let { r ->
                        drawRoundRect(SfxGhostColor.copy(alpha = 0.35f), r.topLeft, r.size, CornerRadius(5.dp.toPx()))
                        drawRoundRect(SfxGhostColor, r.topLeft, r.size, CornerRadius(5.dp.toPx()), style = Stroke(2.dp.toPx()))
                    }
                }
            }
            // Playhead
            val x = viewport.xOf(playheadUs)
            if (x in -4f..size.width + 4f) {
                drawLine(VeColors.Playhead, Offset(x, 0f), Offset(x, size.height), 2.dp.toPx())
            }
            (currentFade?.let { f -> "${if (f.edge == TrimEdge.START) "Fade In" else "Fade Out"} ${Timecode.format(f.valueUs, project.settings.frameRate)}" }
                ?: editInfo(currentDrag, currentTrim, shown, project))?.let { drawInfoPill(it, textMeasurer, infoStyle, if (currentDrag?.valid == false) VeColors.Danger else SnapColor) }
        }
        if (project.timeline.isEmpty) {
            Text(
                "Tippe auf „Medien“, um Videos, Audio oder Bilder zu importieren",
                style = MaterialTheme.typography.bodySmall,
                color = VeColors.TextTertiary,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 24.dp),
            )
        }
    }
}

/** Text der Info-Anzeige während eines Zugs oder Trims (framegenauer Timecode). */
private fun editInfo(drag: ClipDrag?, trim: ClipTrim?, shown: Timeline, project: Project): String? {
    val frameRate = project.settings.frameRate
    fun signed(us: Long) = (if (us < 0) "−" else "+") + Timecode.format(abs(us), frameRate)
    return when {
        trim != null -> {
            val clip = shown.findClip(trim.anchorId) ?: return null
            val label = if (trim.edge == TrimEdge.START) "Anfang" else "Ende"
            "$label ${signed(trim.appliedDeltaUs)} · Dauer ${Timecode.format(clip.durationUs, frameRate)}"
        }
        drag != null && drag.changed -> {
            val count = if (drag.movingIds.size > 1) "${drag.movingIds.size} Clips " else ""
            val target = shown.track(drag.targetTrackId)?.name ?: drag.targetTrackId
            if (drag.valid) "$count${signed(drag.deltaUs)} → $target" else "Kein Platz auf $target"
        }
        else -> null
    }
}

private fun DrawScope.drawInfoPill(text: String, textMeasurer: TextMeasurer, style: TextStyle, color: Color) {
    val layout = textMeasurer.measure(text, style = style, softWrap = false, maxLines = 1)
    val padH = 8.dp.toPx()
    val padV = 3.dp.toPx()
    val width = layout.size.width + padH * 2
    val height = layout.size.height + padV * 2
    val left = ((size.width - width) / 2f).coerceAtLeast(4.dp.toPx())
    val top = 4.dp.toPx()
    drawRoundRect(color, Offset(left, top), Size(width, height), CornerRadius(height / 2))
    drawText(layout, topLeft = Offset(left + padH, top + padV))
}

/** Unterscheidet Tippen, Wischen, Zoomen und langes Drücken. */
private suspend fun AwaitPointerEventScope.classify(
    down: PointerInputChange,
    touchSlop: Float,
    longPressMs: Long,
    tracker: VelocityTracker,
): Decision {
    while (true) {
        val event = awaitPointerEvent()
        if (event.changes.count { it.pressed } >= 2) return Decision.Zoom
        val change = event.changes.firstOrNull { it.id == down.id } ?: return Decision.Cancel
        if (!change.pressed) return Decision.Tap
        tracker.addPosition(change.uptimeMillis, change.position)
        val moved = (change.position - down.position).getDistance() > touchSlop
        // Auch über die Ereigniszeit erkennen – robust, falls der Zeitgeber verspätet feuert.
        if (!moved && change.uptimeMillis - down.uptimeMillis >= longPressMs) return Decision.LongPress
        if (moved) return Decision.Pan
    }
}

private class PanEnd(val secondFinger: Boolean, val total: Offset)

/** Ein-Finger-Bildlauf in beide Richtungen. Liefert, ob ein zweiter Finger dazukam, und den Gesamtweg. */
private suspend fun AwaitPointerEventScope.panLoop(
    down: PointerInputChange,
    viewport: TimelineViewport,
    tracker: VelocityTracker,
): PanEnd {
    var last = down.position
    while (true) {
        val event = awaitPointerEvent()
        if (event.changes.count { it.pressed } >= 2) return PanEnd(true, last - down.position)
        val change = event.changes.firstOrNull { it.id == down.id } ?: return PanEnd(false, last - down.position)
        tracker.addPosition(change.uptimeMillis, change.position)
        if (!change.pressed) return PanEnd(false, change.position - down.position)
        val delta = change.position - last
        last = change.position
        viewport.scrollBy(-delta.x, -delta.y)
        change.consume()
    }
}

/** Zwei-Finger-Zoom (horizontal) mit gleichzeitigem Verschieben. */
private suspend fun AwaitPointerEventScope.zoomLoop(viewport: TimelineViewport) {
    while (true) {
        val event = awaitPointerEvent()
        if (event.changes.none { it.pressed }) return
        val zoom = event.calculateZoom()
        val pan = event.calculatePan()
        val centroid = event.calculateCentroid(useCurrent = true)
        if (zoom != 1f && centroid.isSpecified) viewport.zoomBy(zoom, centroid.x)
        viewport.scrollBy(-pan.x, -pan.y)
        event.changes.forEach { if (it.positionChange() != Offset.Zero) it.consume() }
    }
}

private suspend fun AwaitPointerEventScope.dragLoop(down: PointerInputChange, onMove: (Offset) -> Unit) {
    while (true) {
        val event = awaitPointerEvent()
        val change = event.changes.firstOrNull { it.id == down.id } ?: return
        if (!change.pressed) return
        onMove(change.position)
        change.consume()
    }
}

// endregion

// region Zeichnen

private fun DrawScope.drawLanes(layout: TrackLayout, viewport: TimelineViewport, timeline: Timeline) {
    var videoIndex = 0
    var audioIndex = 0
    layout.tracks.forEachIndexed { index, track ->
        val top = layout.tops[index] - viewport.scrollY
        val height = layout.heights[index]
        val isVideo = track.type != TrackType.AUDIO
        val color = if (isVideo) {
            if (videoIndex++ % 2 == 0) VideoLane else VideoLaneAlt
        } else {
            if (audioIndex++ % 2 == 0) AudioLane else AudioLaneAlt
        }
        if (top + height >= 0f && top <= size.height) {
            drawRect(color, Offset(0f, top), Size(size.width, height))
            drawLine(VeColors.Outline, Offset(0f, top + height - 0.5f), Offset(size.width, top + height - 0.5f), 1f)
            if (track.isLocked) drawHatch(Rect(0f, top, size.width, top + height), alpha = 0.06f)
        }
        if (index == layout.firstAudioIndex && index > 0) {
            drawLine(VeColors.OutlineStrong, Offset(0f, top), Offset(size.width, top), 2.dp.toPx())
        }
    }
    // Bereich vor 00:00
    val zeroX = viewport.xOf(0L)
    if (zeroX > 0f) drawRect(Color.Black.copy(alpha = 0.35f), Offset.Zero, Size(zeroX, size.height))
    // Ende der Timeline
    val endX = viewport.xOf(timeline.durationUs)
    if (timeline.durationUs > 0 && endX in 0f..size.width) {
        drawLine(VeColors.TextTertiary.copy(alpha = 0.5f), Offset(endX, 0f), Offset(endX, size.height), 1f)
    }
}

/** Feine senkrechte Rasterlinien an den Hauptmarken – Orientierung über alle Spuren. */
private fun DrawScope.drawGrid(viewport: TimelineViewport, frameRate: FrameRate) {
    val pps = viewport.pxPerSecond.toDouble()
    if (pps < 84.dp.toPx()) {
        forEachTick(viewport, size.width, 84.dp.toPx()) { x, _, major ->
            if (major) drawLine(Color.White.copy(alpha = 0.035f), Offset(x, 0f), Offset(x, size.height), 1f)
        }
        return
    }
    // Bild-Ebene: Sekundenlinien wie im Lineal; ab 10 dp je Bild zusätzlich jede Bildgrenze (Bilder unterscheidbar)
    val perFrame = FrameRuler.pxPerFrame(pps, frameRate)
    val everyFrame = perFrame >= 10.dp.toPx()
    for (k in FrameRuler.visibleFrames(viewport.timeAt(0f), viewport.timeAt(size.width), frameRate)) {
        val second = FrameRuler.isSecondStart(k, frameRate)
        if (!second && !everyFrame) continue
        val x = viewport.xOf(Timecode.frameStartUs(k, frameRate))
        if (x < 0f || x > size.width) continue
        drawLine(Color.White.copy(alpha = if (second) 0.05f else 0.022f), Offset(x, 0f), Offset(x, size.height), 1f)
    }
}

private fun DrawScope.drawClip(
    clip: Clip,
    project: Project,
    top: Float,
    height: Float,
    viewport: TimelineViewport,
    media: TimelineMedia,
    selected: Boolean,
    dimmed: Boolean,
    locked: Boolean,
    textMeasurer: TextMeasurer,
    labelStyle: TextStyle,
    hintStyle: TextStyle,
    startUs: Long = clip.startUs,
    ghostValid: Boolean? = null,
    trackType: TrackType? = null,
) {
    val inset = 3.dp.toPx()
    val left = viewport.xOf(startUs) + 1f
    val right = viewport.xOf(startUs + clip.durationUs) - 1f
    if (right < 0f || left > size.width || right - left < 1f) return
    val rect = Rect(left, top + inset, right, top + height - inset)
    val corner = CornerRadius(5.dp.toPx())
    val path = Path().apply { addRoundRect(RoundRect(rect, corner)) }
    val base = when (clip.type) {
        MediaType.VIDEO -> VeColors.ClipVideo
        MediaType.IMAGE -> VeColors.ClipImage
        MediaType.AUDIO -> VeColors.ClipAudio
        MediaType.TEXT -> if (trackType == TrackType.SUBTITLE) VeColors.ClipSubtitle else VeColors.ClipText
    }
    val asset = project.asset(clip.assetId)

    clipPath(path) {
        drawRect(base.copy(alpha = 0.9f), rect.topLeft, rect.size)
        if (clip.type == MediaType.TEXT) {
            // Text/Untertitel: Inhalt als Beschriftung, Keyframes oben; Untertitel mit Streifenmuster unten
            if (trackType == TrackType.SUBTITLE) {
                drawRect(VeColors.TrackSubtitleLabel.copy(alpha = 0.55f), Offset(rect.left, rect.bottom - 3.dp.toPx()), Size(rect.width, 3.dp.toPx()))
            }
            drawVisualKeyframes(clip, rect, viewport)
        } else if (clip.type == MediaType.AUDIO) {
            drawWaveform(clip, rect, viewport, media, hintStyle, textMeasurer)
            drawAudioEnvelope(clip, rect, viewport, selected)
        } else {
            drawFilmstrip(clip, rect, viewport, media, asset?.durationUs ?: clip.durationUs)
            drawRect(
                Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f)), rect.top + rect.height * 0.45f, rect.bottom),
                rect.topLeft,
                rect.size,
            )
            drawVisualKeyframes(clip, rect, viewport)
        }
        drawRect(Color.White.copy(alpha = 0.18f), rect.topLeft, Size(rect.width, 1.5.dp.toPx()))
        if (locked) drawHatch(rect, alpha = 0.18f)
        if (dimmed) drawRect(Color.Black.copy(alpha = 0.5f), rect.topLeft, rect.size)

        // Name: bei Video unten auf dem Verlauf, bei Audio oben links; bleibt beim Scrollen sichtbar.
        val textLeft = max(rect.left, 0f) + 6.dp.toPx()
        val available = rect.right - textLeft - 4.dp.toPx()
        if (available > 16.dp.toPx() && rect.height > 14.dp.toPx()) {
            val text = textMeasurer.measure(
                // Geändertes Tempo vorn sichtbar (schneller Überblick wie in Edits)
                if (clip.speed != 1f) "${com.tingeltangel.videoeditor.core.model.SpeedEdits.label(clip.speed)}${if (clip.interpolateFrames && clip.speed < 1f) " KI" else ""} · ${clip.name}" else clip.name,
                style = labelStyle,
                overflow = TextOverflow.Ellipsis,
                maxLines = 1,
                softWrap = false,
                constraints = Constraints(maxWidth = available.toInt()),
            )
            val textTop = when (clip.type) {
                MediaType.AUDIO -> rect.top + 2.dp.toPx()
                MediaType.TEXT -> rect.center.y - text.size.height / 2f
                else -> rect.bottom - text.size.height - 2.dp.toPx()
            }
            drawText(text, topLeft = Offset(textLeft, textTop))
        }
    }

    val border = when {
        ghostValid == true -> VeColors.Success
        ghostValid == false -> VeColors.Danger
        selected -> Color.White
        else -> base.copy(alpha = 1f)
    }
    val stroke = if (selected || ghostValid != null) 2.dp.toPx() else 1.dp.toPx()
    drawRoundRect(
        border,
        topLeft = Offset(rect.left + stroke / 2, rect.top + stroke / 2),
        size = Size(rect.width - stroke, rect.height - stroke),
        cornerRadius = corner,
        style = Stroke(stroke),
    )
}

/** Keyframe-Rauten der Bild-Animation (Position, Größe, Rotation, Transparenz, Effekte) oben im Clip. */
private fun DrawScope.drawVisualKeyframes(clip: Clip, rect: Rect, viewport: TimelineViewport) {
    if (!clip.hasVisualAnimation) return
    val pxPerUs = viewport.pxPerSecond / 1_000_000f
    val d = 4.dp.toPx()
    val y = rect.top + 8.dp.toPx()
    val positions = KeyframeEdits.positions(clip)
    // Verbindungslinie zwischen erstem und letztem Keyframe: zeigt den animierten Bereich
    if (positions.size > 1) {
        drawLine(KEYFRAME_COLOR.copy(alpha = 0.55f), Offset(rect.left + (positions.first() - clip.startUs) * pxPerUs, y), Offset(rect.left + (positions.last() - clip.startUs) * pxPerUs, y), 1.5.dp.toPx())
    }
    for (position in positions) {
        val x = rect.left + (position - clip.startUs) * pxPerUs
        if (x < -d || x > size.width + d) continue
        val diamond = Path().apply { moveTo(x, y - d); lineTo(x + d, y); lineTo(x, y + d); lineTo(x - d, y); close() }
        drawPath(diamond, KEYFRAME_COLOR)
        drawPath(diamond, Color.Black.copy(alpha = 0.7f), style = Stroke(1f))
    }
}

internal val KEYFRAME_COLOR = Color(0xFFFFD166)

/** dB-Bereich der Lautstärkelinie im Clip: unten −60 dB, oben +12 dB. */
private fun envelopeY(db: Float, rect: Rect): Float {
    val t = ((db - AudioMath.MIN_DB) / (AudioMath.MAX_CLIP_DB - AudioMath.MIN_DB)).coerceIn(0f, 1f)
    return rect.bottom - 2f - t * (rect.height - 4f)
}

/**
 * Fades (abgedunkelte Ecken mit Kurve), Lautstärkelinie (Clip-Lautstärke + Keyframes) und
 * Keyframe-Punkte eines Audioclips; bei Auswahl zusätzlich die Fade-Griffe.
 */
private fun DrawScope.drawAudioEnvelope(clip: Clip, rect: Rect, viewport: TimelineViewport, selected: Boolean) {
    val pxPerUs = viewport.pxPerSecond / 1_000_000f
    val shade = Color.Black.copy(alpha = 0.38f)
    val curveColor = Color(0xFFFFD166)
    if (clip.fadeInUs > 0) {
        val width = clip.fadeInUs * pxPerUs
        val fadePath = Path().apply {
            moveTo(rect.left, rect.top)
            lineTo(rect.left, rect.bottom)
            for (i in 0..24) {
                val f = i / 24f
                lineTo(rect.left + width * f, rect.bottom - AudioMath.fadeCurve(f) * rect.height)
            }
            close()
        }
        drawPath(fadePath, shade)
        drawPath(Path().apply {
            moveTo(rect.left, rect.bottom)
            for (i in 1..24) lineTo(rect.left + width * i / 24f, rect.bottom - AudioMath.fadeCurve(i / 24f) * rect.height)
        }, curveColor, style = Stroke(1.5.dp.toPx()))
    }
    if (clip.fadeOutUs > 0) {
        val width = clip.fadeOutUs * pxPerUs
        val fadePath = Path().apply {
            moveTo(rect.right, rect.top)
            lineTo(rect.right, rect.bottom)
            for (i in 0..24) {
                val f = i / 24f
                lineTo(rect.right - width * f, rect.bottom - AudioMath.fadeCurve(f) * rect.height)
            }
            close()
        }
        drawPath(fadePath, shade)
        drawPath(Path().apply {
            moveTo(rect.right, rect.bottom)
            for (i in 1..24) lineTo(rect.right - width * i / 24f, rect.bottom - AudioMath.fadeCurve(i / 24f) * rect.height)
        }, curveColor, style = Stroke(1.5.dp.toPx()))
    }
    // Lautstärkelinie: nur wenn verändert oder der Clip ausgewählt ist
    val hasLevel = clip.gainDb != 0f || clip.isAnimated(AnimTarget.VOLUME)
    if (hasLevel || selected) {
        val lineColor = if (hasLevel) curveColor else Color.White.copy(alpha = 0.35f)
        val from = max(rect.left, 0f)
        val to = min(rect.right, size.width)
        val step = 4.dp.toPx()
        val line = Path()
        var x = from
        var first = true
        while (x <= to) {
            val t = clip.startUs + ((x - rect.left) / pxPerUs).toLong()
            val y = envelopeY(clip.gainDb + clip.envelopeDbAt(t), rect)
            if (first) line.moveTo(x, y) else line.lineTo(x, y)
            first = false
            x += step
        }
        drawPath(line, lineColor, style = Stroke(1.2.dp.toPx()))
        val diamond = 4.dp.toPx()
        for (position in AudioEdits.keyframePositions(clip)) {
            val kx = rect.left + (position - clip.startUs) * pxPerUs
            val ky = envelopeY(clip.gainDb + clip.envelopeDbAt(position), rect)
            drawPath(
                Path().apply {
                    moveTo(kx, ky - diamond); lineTo(kx + diamond, ky); lineTo(kx, ky + diamond); lineTo(kx - diamond, ky); close()
                },
                curveColor,
            )
            drawPath(
                Path().apply {
                    moveTo(kx, ky - diamond); lineTo(kx + diamond, ky); lineTo(kx, ky + diamond); lineTo(kx - diamond, ky); close()
                },
                Color.Black.copy(alpha = 0.6f),
                style = Stroke(1f),
            )
        }
    }
    if (selected) {
        // Fade-Griffe oben an den Fade-Enden
        val r = FADE_HANDLE_SIZE.toPx() / 2
        val y = rect.top + FADE_HANDLE_OFFSET.toPx()
        for (hx in listOf(rect.left + clip.fadeInUs * pxPerUs, rect.right - clip.fadeOutUs * pxPerUs)) {
            val cx = hx.coerceIn(rect.left + r + 1f, rect.right - r - 1f)
            drawRoundRect(Color.White, Offset(cx - r, y - r), Size(r * 2, r * 2), CornerRadius(2.dp.toPx()))
            drawRoundRect(Color.Black.copy(alpha = 0.7f), Offset(cx - r, y - r), Size(r * 2, r * 2), CornerRadius(2.dp.toPx()), style = Stroke(1f))
        }
    }
}

private val TRANSITION_MIN_WIDTH = 22.dp

/** Senkrechtes Band (oben, unten) der Übergangsmarke in einer Spur. */
private fun transitionBand(top: Float, height: Float, density: Float): Pair<Float, Float> {
    val band = min(24f * density, height * 0.5f)
    val center = top + height / 2f
    return center - band / 2f to center + band / 2f
}

/** Waagerechte Ausdehnung der Marke, mindestens [minWidth] (gut antippbar). */
/**
 * Marken nur zeigen (und antippbar machen), wenn die beteiligten Clips breit genug sind. Sonst würden
 * die auf Mindestbreite vergrößerten Marken bei kleinem Zoom die ganze Spur bedecken und das Antippen
 * der Clips verhindern.
 */
private fun transitionMarkerFits(r: ResolvedTransition, viewport: TimelineViewport, minWidth: Float): Boolean {
    val shortestUs = listOfNotNull(r.from, r.to).minOfOrNull { it.durationUs } ?: return true
    return shortestUs / 1e6 * viewport.pxPerSecond >= minWidth * 2f
}

private fun transitionSpan(r: ResolvedTransition, viewport: TimelineViewport, minWidth: Float): Pair<Float, Float> {
    var left = viewport.xOf(r.startUs)
    var right = viewport.xOf(r.endUs)
    if (right - left < minWidth) {
        val grow = (minWidth - (right - left)) / 2f
        when (r.kind) {
            TransitionKind.CUT -> { left -= grow; right += grow }
            TransitionKind.IN -> right = left + minWidth
            TransitionKind.OUT -> left = right - minWidth
        }
    }
    return left to right
}

/**
 * Übergangsmarke: Schnittübergang als Fliege (zwei Dreiecke) mittig auf dem Schnitt, Randübergang als
 * Rampe am Clipanfang/-ende; Name und Dauer, wenn Platz ist.
 */
private fun DrawScope.drawTransitionMarker(
    r: ResolvedTransition,
    top: Float,
    height: Float,
    viewport: TimelineViewport,
    selected: Boolean,
    textMeasurer: TextMeasurer,
    style: TextStyle,
) {
    val (left, right) = transitionSpan(r, viewport, TRANSITION_MIN_WIDTH.toPx())
    if (right < 0f || left > size.width) return
    val (bandTop, bandBottom) = transitionBand(top, height, density)
    val rect = Rect(left, bandTop, right, bandBottom)
    val radius = CornerRadius(4.dp.toPx())
    drawRoundRect(Color.Black.copy(alpha = 0.62f), rect.topLeft, rect.size, radius)
    val accent = if (selected) SnapColor else Color.White
    // Verlauf: von „vorher“ nach „nachher“
    drawRoundRect(
        Brush.horizontalGradient(listOf(Color.White.copy(alpha = 0.05f), accent.copy(alpha = 0.35f)), startX = rect.left, endX = rect.right),
        rect.topLeft, rect.size, radius,
    )
    drawRoundRect(accent.copy(alpha = if (selected) 1f else 0.75f), rect.topLeft, rect.size, radius, style = Stroke(if (selected) 2.dp.toPx() else 1.dp.toPx()))
    val glyph = Path()
    val gh = rect.height * 0.5f
    val cy = rect.center.y
    val gw = min(rect.width * 0.4f, gh)
    val cx = when (r.kind) {
        TransitionKind.CUT -> rect.center.x
        TransitionKind.IN -> rect.left + gw / 2 + 4.dp.toPx()
        TransitionKind.OUT -> rect.right - gw / 2 - 4.dp.toPx()
    }
    // Zwei gegeneinander gerichtete Dreiecke (Symbol für Überblendung)
    glyph.moveTo(cx - gw / 2, cy - gh / 2)
    glyph.lineTo(cx + gw / 2, cy + gh / 2)
    glyph.lineTo(cx + gw / 2, cy - gh / 2)
    glyph.lineTo(cx - gw / 2, cy + gh / 2)
    glyph.close()
    drawPath(glyph, accent)
    if (rect.width > 72.dp.toPx()) {
        val label = "${r.transition.type.label} ${String.format(java.util.Locale.GERMANY, "%.1f s", r.durationUs / 1e6)}"
        val text = textMeasurer.measure(label, style.copy(color = Color.White), maxLines = 1)
        val x = when (r.kind) {
            TransitionKind.OUT -> rect.left + 4.dp.toPx()
            else -> cx + gw / 2 + 4.dp.toPx()
        }
        if (x + text.size.width < rect.right - 2.dp.toPx()) drawText(text, topLeft = Offset(x, cy - text.size.height / 2f))
    }
}

private val FADE_HANDLE_SIZE = 11.dp
private val FADE_HANDLE_OFFSET = 9.dp

/** Kacheln des Filmstreifens: jedes Feld zeigt das Bild an seiner Quellzeit. */
private fun DrawScope.drawFilmstrip(clip: Clip, rect: Rect, viewport: TimelineViewport, media: TimelineMedia, assetDurationUs: Long) {
    val strip = media.filmstrips[clip.assetId] ?: return
    val tileHeight = rect.height
    val tileWidth = max(tileHeight * strip.frameWidth / strip.frameHeight, 8f)
    val firstTile = floor((max(rect.left, 0f) - rect.left) / tileWidth).toInt().coerceAtLeast(0)
    val lastTile = floor((min(rect.right, size.width) - rect.left) / tileWidth).toInt()
    for (tile in firstTile..lastTile) {
        val x = rect.left + tile * tileWidth
        if (x > rect.right) break
        val centerUs = clip.sourceInUs + clip.sourceOffset((((tile + 0.5f) * tileWidth) / viewport.pxPerSecond * 1_000_000f).toLong())
        val frame = strip.frameIndexAt(centerUs, assetDurationUs)
        drawImage(
            image = strip.image,
            srcOffset = IntOffset(frame * strip.frameWidth, 0),
            srcSize = IntSize(strip.frameWidth, strip.frameHeight),
            dstOffset = IntOffset(x.roundToInt(), rect.top.roundToInt()),
            dstSize = IntSize(ceil(tileWidth).toInt() + 1, tileHeight.roundToInt()),
        )
        drawLine(Color.Black.copy(alpha = 0.35f), Offset(x, rect.top), Offset(x, rect.bottom), 1f)
    }
}

/** Echte Wellenform, falls berechnet; sonst ein gekennzeichneter Platzhalter. */
private fun DrawScope.drawWaveform(
    clip: Clip,
    rect: Rect,
    viewport: TimelineViewport,
    media: TimelineMedia,
    hintStyle: TextStyle,
    textMeasurer: TextMeasurer,
) {
    val waveform = media.waveforms[clip.assetId]
    val step = 3.dp.toPx()
    val barWidth = 1.6.dp.toPx()
    val centerY = rect.top + rect.height * 0.58f
    val maxHalf = rect.height * 0.38f
    val color = if (waveform != null) Color.White.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.22f)
    val seed = clip.assetId.hashCode()
    var x = max(rect.left, 0f) + step / 2
    val end = min(rect.right, size.width)
    val usPerPx = 1_000_000f / viewport.pxPerSecond
    while (x < end) {
        val offsetUs = ((x - rect.left) * usPerPx).toLong()
        val from = clip.sourceInUs + clip.sourceOffset(offsetUs)
        // Wellenform nach Clip-Lautstärke, Keyframes und Fades – so, wie sie zu hören ist
        val gain = clip.gainAt(clip.startUs + offsetUs)
        val amplitude = waveform?.let { levelToDisplay(it.maxIn(from, from + clip.sourceOffset((step * usPerPx).toLong())) * gain) }
            ?: (placeholderAmplitude(seed, from) * gain.coerceAtMost(1f))
        val half = max(amplitude * maxHalf, 0.6f)
        drawLine(color, Offset(x, centerY - half), Offset(x, centerY + half), barWidth, cap = StrokeCap.Round)
        x += step
    }
    if (waveform == null && rect.width > 120.dp.toPx() && rect.height > 30.dp.toPx()) {
        val hint = textMeasurer.measure("Wellenform wird berechnet …", style = hintStyle, softWrap = false, maxLines = 1)
        val hx = max(rect.left, 0f) + 6.dp.toPx()
        clipRect(rect.left, rect.top, rect.right, rect.bottom) {
            drawText(hint, topLeft = Offset(hx, rect.bottom - hint.size.height - 1.dp.toPx()))
        }
    }
}

/** Logarithmische Darstellung (-48 dB … 0 dB), damit auch leise Passagen sichtbar sind. */
private fun levelToDisplay(peak: Float): Float {
    if (peak <= 0f) return 0f
    val db = 20f * kotlin.math.log10(peak)
    return ((db + 48f) / 48f).coerceIn(0f, 1f)
}

/** Gleichmäßig wirkende, aber feste Pseudo-Wellenform (nur Platzhalter). */
private fun placeholderAmplitude(seed: Int, timeUs: Long): Float {
    val t = timeUs / 1_000_000.0
    val v = sin(t * 7.3 + seed) * 0.5 + sin(t * 2.1 + seed * 0.37) * 0.3 + sin(t * 17.0 + seed * 1.7) * 0.2
    return (0.2 + abs(v) * 0.5).toFloat()
}

private fun DrawScope.drawHatch(rect: Rect, alpha: Float) {
    val spacing = 8.dp.toPx()
    clipRect(rect.left, rect.top, rect.right, rect.bottom) {
        var x = rect.left - rect.height
        while (x < rect.right) {
            drawLine(Color.White.copy(alpha = alpha), Offset(x, rect.bottom), Offset(x + rect.height, rect.top), 1.dp.toPx())
            x += spacing
        }
    }
}

/** Ungültiger Zug: rote Geister an der gewünschten Position (ohne Ausweichen). */
private fun DrawScope.drawInvalidGhosts(
    drag: ClipDrag,
    project: Project,
    layout: TrackLayout,
    viewport: TimelineViewport,
    media: TimelineMedia,
    textMeasurer: TextMeasurer,
    labelStyle: TextStyle,
    hintStyle: TextStyle,
) {
    val timeline = project.timeline
    drag.movingIds.forEach { id ->
        val track = timeline.trackOf(id) ?: return@forEach
        val clip = track.clips.first { it.id == id }
        val target = if (track.type == drag.anchorType) ClipEdits.shiftedTrack(timeline, track, drag.trackShift) ?: track else track
        val index = layout.tracks.indexOfFirst { it.id == target.id }
        if (index < 0) return@forEach
        drawClip(
            clip = clip,
            project = project,
            trackType = track.type,
            top = layout.tops[index] - viewport.scrollY,
            height = layout.heights[index],
            viewport = viewport,
            media = media,
            selected = true,
            dimmed = false,
            locked = false,
            textMeasurer = textMeasurer,
            labelStyle = labelStyle,
            hintStyle = hintStyle,
            startUs = (clip.startUs + drag.deltaUs).coerceAtLeast(0L),
            ghostValid = false,
        )
    }
}

/** Trim-Griffe an beiden Kanten eines ausgewählten Clips (die gezogene Kante leuchtet). */
private fun DrawScope.drawTrimHandles(clip: Clip, top: Float, height: Float, viewport: TimelineViewport, activeEdge: TrimEdge?) {
    val inset = 3.dp.toPx()
    val left = viewport.xOf(clip.startUs) + 1f
    val right = viewport.xOf(clip.endUs) - 1f
    if (right < -20f || left > size.width + 20f) return
    val width = min(9.dp.toPx(), (right - left) / 3f).coerceAtLeast(3.dp.toPx())
    val rectTop = top + inset
    val rectHeight = height - inset * 2
    val corner = CornerRadius(4.dp.toPx())
    for (edge in TrimEdge.entries) {
        val x = if (edge == TrimEdge.START) left else right - width
        val color = if (edge == activeEdge) SnapColor else TrimHandleColor
        drawRoundRect(color, Offset(x, rectTop), Size(width, rectHeight), corner)
        // Griffrillen
        val cx = x + width / 2
        val grip = rectHeight * 0.18f
        val center = rectTop + rectHeight / 2
        drawLine(Color.Black.copy(alpha = 0.55f), Offset(cx, center - grip), Offset(cx, center + grip), 1.5.dp.toPx(), cap = StrokeCap.Round)
    }
}

// endregion
