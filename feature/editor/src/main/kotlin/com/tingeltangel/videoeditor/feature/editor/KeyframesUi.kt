package com.tingeltangel.videoeditor.feature.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tingeltangel.videoeditor.core.designsystem.VeColors
import com.tingeltangel.videoeditor.core.model.AnimProperty
import com.tingeltangel.videoeditor.core.model.AnimTarget
import com.tingeltangel.videoeditor.core.model.Clip
import com.tingeltangel.videoeditor.core.model.Easing
import com.tingeltangel.videoeditor.core.model.KeyframeEdits
import com.tingeltangel.videoeditor.core.model.KeyframeRef
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.TransformParam
import com.tingeltangel.videoeditor.core.model.isAnimated
import com.tingeltangel.videoeditor.core.model.keys
import com.tingeltangel.videoeditor.core.model.sourceAt
import com.tingeltangel.videoeditor.core.model.timelineAt
import com.tingeltangel.videoeditor.core.model.valueAt
import com.tingeltangel.videoeditor.engine.api.PlaybackState
import java.util.Locale
import kotlin.math.abs

/** Eine Eigenschaft eines Clips im Keyframe-Editor. */
data class LaneKey(val clipId: String, val targetKey: String)

data class KeyframeLane(val clip: Clip, val target: AnimTarget, val label: String) {
    val key: LaneKey get() = LaneKey(clip.id, target.key)
}

/** Zuordnung zwischen Transformationsreglern und Keyframe-Eigenschaften, Beschriftung, Anzeige. */
object KeyframeUi {
    fun targetOf(param: TransformParam): AnimTarget = when (param) {
        TransformParam.OPACITY -> AnimTarget.OPACITY
        TransformParam.ROTATION -> AnimTarget.ROTATION
        TransformParam.SCALE -> AnimTarget.SCALE
        TransformParam.POSITION_X, TransformParam.POSITION_Y -> AnimTarget.POSITION
    }

    fun transformParams(property: AnimProperty): List<TransformParam> = when (property) {
        AnimProperty.POSITION -> listOf(TransformParam.POSITION_X, TransformParam.POSITION_Y)
        AnimProperty.SCALE -> listOf(TransformParam.SCALE)
        AnimProperty.ROTATION -> listOf(TransformParam.ROTATION)
        AnimProperty.OPACITY -> listOf(TransformParam.OPACITY)
        else -> emptyList()
    }

    fun label(clip: Clip, target: AnimTarget): String {
        if (target.property.isMask) {
            val mask = clip.look.masks.firstOrNull { it.id == target.maskId } ?: return "Maske · ${target.property.label}"
            return "${mask.name} · ${target.property.label}"
        }
        if (target.property != AnimProperty.EFFECT) return target.property.label
        val effect = clip.look.effects.firstOrNull { it.id == target.effectId } ?: return "Effekt"
        return videoEffectName(clip.look.effects, effect)
    }

    private fun num(v: Float, signed: Boolean): String {
        val r = if (abs(v) < 0.05f) 0f else v
        return String.format(Locale.GERMANY, if (signed) "%+.0f" else "%.0f", r).replace('-', '−')
    }

    /** Anzeigewert (Modellwert × Faktor) mit Einheit. */
    fun format(property: AnimProperty, value: Float, valueY: Float = 0f): String = when (property) {
        AnimProperty.POSITION, AnimProperty.MASK_POSITION -> "X ${num(value * 100f, true)} · Y ${num(valueY * 100f, true)}"
        AnimProperty.MASK_SIZE -> "B ${num(value * 100f, false)} · H ${num(valueY * 100f, false)} %"
        AnimProperty.MASK_SHAPE -> "Form"
        AnimProperty.ROTATION, AnimProperty.MASK_ROTATION -> "${num(value, true)}°"
        AnimProperty.VOLUME -> formatDb(value)
        else -> "${num(value * property.displayFactor, false)} %"
    }
}

/** Alle Spuren des Editors: Bild-Eigenschaften des Bildclips, danach die Lautstärke des Tonclips. */
fun keyframeLanes(state: EditorUiState): List<KeyframeLane> =
    state.keyframeClips.flatMap { clip -> KeyframeEdits.targets(clip).map { KeyframeLane(clip, it, KeyframeUi.label(clip, it)) } }

/**
 * Kategorie „Keyframes“: je animierbare Eigenschaft eine Spur über die Länge des Clips mit ihren
 * Keyframes und dem Werteverlauf. Antippen wählt (und springt dorthin), waagerechtes Ziehen
 * verschiebt (bildgenau, die ganze Auswahl), senkrechtes Ziehen in der aktiven Spur ändert den
 * Wert. Darunter Verlauf (Linear, Ease In/Out), Kopieren/Einfügen und die Werte-Regler am
 * Abspielkopf (setzen automatisch Keyframes, sobald die Eigenschaft animiert ist).
 */
@Composable
fun KeyframePanel(project: Project, state: EditorUiState, playback: PlaybackState, actions: EditorActions, modifier: Modifier = Modifier) {
    val lanes = keyframeLanes(state)
    Column(modifier.background(VeColors.Surface).testTag("keyframe_panel")) {
        if (lanes.isEmpty()) {
            Box(Modifier.fillMaxWidth().weight(1f).padding(16.dp), contentAlignment = Alignment.Center) {
                Text(
                    "Wähle einen Clip in der Timeline. Keyframes animieren Position, Skalierung, Rotation, Transparenz und Effektintensität eines Bildes sowie die Lautstärke eines Tons.",
                    style = MaterialTheme.typography.bodySmall,
                    color = VeColors.TextTertiary,
                )
            }
            return@Column
        }
        val frameUs = project.settings.frameRate.frameDurationUs
        val tolerance = frameUs / 2
        val position = playback.positionUs
        val active = lanes.firstOrNull { it.key == state.activeLane } ?: lanes.first()
        val atPlayhead = KeyframeEdits.keyAt(active.clip, active.target, position, tolerance)
        val inside = position >= active.clip.startUs && position <= active.clip.endUs

        // Kopf: Clip, Springen, Keyframe setzen/entfernen, Kopieren, Einfügen, Löschen
        Row(
            Modifier.fillMaxWidth().height(34.dp).padding(start = 10.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                state.keyframeClips.joinToString(" + ") { it.name },
                style = MaterialTheme.typography.labelSmall,
                color = VeColors.TextTertiary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).testTag("keyframe_clip_name"),
            )
            PanelIcon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Vorheriger Keyframe", size = 30.dp) { actions.onJumpToAnyKeyframe(-1) }
            DiamondButton(
                filled = atPlayhead != null,
                description = if (atPlayhead != null) "Keyframe entfernen" else "Keyframe setzen",
                enabled = inside,
                size = 30.dp,
            ) { actions.onToggleKeyframe(active.key) }
            PanelIcon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Nächster Keyframe", size = 30.dp) { actions.onJumpToAnyKeyframe(1) }
            PanelIcon(Icons.Rounded.ContentCopy, "Keyframes kopieren", enabled = state.selectedKeyframes.isNotEmpty() || active.clip.isAnimated(active.target), size = 30.dp, onClick = actions.onCopyKeyframes)
            PanelIcon(Icons.Rounded.ContentPaste, "Keyframes einfügen", enabled = state.hasKeyframeClipboard, size = 30.dp, onClick = actions.onPasteKeyframes)
            PanelIcon(Icons.Rounded.Delete, "Keyframes löschen", enabled = state.selectedKeyframes.isNotEmpty() || atPlayhead != null, size = 30.dp, onClick = actions.onDeleteKeyframes)
        }

        // Verlauf der ausgewählten Keyframes (bis zum jeweils nächsten)
        val easingRefs = state.selectedKeyframes.ifEmpty { atPlayhead?.let { setOf(KeyframeRef(active.clip.id, active.target.key, it.sourceUs)) }.orEmpty() }
        val easings = easingRefs.mapNotNull { ref ->
            state.keyframeClips.firstOrNull { it.id == ref.clipId }?.let { clip -> AnimTarget.of(ref.targetKey)?.let { t -> clip.keys(t).firstOrNull { it.sourceUs == ref.sourceUs }?.easing } }
        }.toSet()
        Row(
            Modifier.fillMaxWidth().height(32.dp).padding(horizontal = 8.dp).horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (easingRefs.size > 1) "${easingRefs.size} gewählt" else "Verlauf",
                style = MaterialTheme.typography.labelSmall,
                color = VeColors.TextTertiary,
                modifier = Modifier.width(72.dp).testTag("keyframe_selection"),
            )
            Easing.entries.forEach { easing ->
                EasingChip(easing, selected = easings.size == 1 && easing in easings, enabled = easingRefs.isNotEmpty()) { actions.onSetKeyframeEasing(easing) }
            }
        }

        // Spuren
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
            lanes.forEach { lane ->
                LaneRow(lane, lane.key == active.key, state.selectedKeyframes, position, tolerance, state.multiSelect, actions)
            }
        }

        // Werte am Abspielkopf
        ValueSliders(active, position, actions)
    }
}

@Composable
private fun LaneRow(
    lane: KeyframeLane,
    active: Boolean,
    selection: Set<KeyframeRef>,
    positionUs: Long,
    toleranceUs: Long,
    additive: Boolean,
    actions: EditorActions,
) {
    val clip = lane.clip
    val source = clip.sourceAt(positionUs.coerceIn(clip.startUs, clip.endUs))
    val value = clip.valueAt(lane.target, source)
    val valueY = clip.valueAt(lane.target, source, y = true)
    val keyHere = KeyframeEdits.keyAt(clip, lane.target, positionUs, toleranceUs) != null
    Row(
        Modifier
            .fillMaxWidth()
            .height(if (active) 64.dp else 32.dp)
            .background(if (active) VeColors.SurfaceRaised else Color.Transparent)
            .padding(end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            Modifier
                .width(112.dp)
                .fillMaxHeight()
                .clickable { actions.onSelectKeyframeLane(lane.key) }
                .semantics {
                    contentDescription = "Eigenschaft ${lane.label}"
                    selected = active
                }
                .padding(start = 10.dp, end = 4.dp),
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (clip.isAnimated(lane.target)) {
                    DiamondGlyph(filled = keyHere, size = 9.dp, color = KEYFRAME_COLOR)
                    Spacer(Modifier.width(4.dp))
                }
                Text(
                    lane.label,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (active) VeColors.TextPrimary else VeColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                KeyframeUi.format(lane.target.property, value, valueY),
                style = MonoSmall,
                color = if (clip.isAnimated(lane.target)) KEYFRAME_COLOR else VeColors.TextTertiary,
                maxLines = 1,
                modifier = Modifier.testTag("lane_value_${lane.target.key}"),
            )
        }
        LaneCanvas(lane, active, selection, positionUs, additive, actions, Modifier.weight(1f).fillMaxHeight())
    }
}

/** Wertebereich der Kurvenansicht: aus den Keyframe-Werten mit Rand, mindestens 5 % der Skala. */
private fun valueRange(lane: KeyframeLane): Pair<Float, Float> {
    val p = lane.target.property
    val keys = lane.clip.keys(lane.target)
    if (keys.isEmpty()) return p.min to p.max
    val values = keys.map { it.value } + if (p.isTwoDimensional) keys.map { it.valueY } else emptyList()
    var lo = values.min()
    var hi = values.max()
    val minSpan = (p.max - p.min) * 0.05f
    if (hi - lo < minSpan) {
        val mid = (hi + lo) / 2f
        lo = mid - minSpan / 2f
        hi = mid + minSpan / 2f
    }
    val pad = (hi - lo) * 0.18f
    return (lo - pad) to (hi + pad)
}

private class LaneGeometry(val clip: Clip, val width: Float, val height: Float, val inset: Float, val range: Pair<Float, Float>) {
    private val span = (width - 2 * inset).coerceAtLeast(1f)
    val pxPerUs: Float get() = span / clip.durationUs.coerceAtLeast(1L)
    fun xOf(timelineUs: Long): Float = inset + (timelineUs - clip.startUs) * pxPerUs
    fun timeAt(x: Float): Long = (clip.startUs + ((x - inset) / pxPerUs).toLong()).coerceIn(clip.startUs, clip.endUs)
    fun yOf(value: Float): Float {
        val (lo, hi) = range
        val t = ((value - lo) / (hi - lo).coerceAtLeast(1e-6f)).coerceIn(0f, 1f)
        return height - 6f - t * (height - 12f)
    }
    fun valueAtY(y: Float): Float {
        val (lo, hi) = range
        val t = ((height - 6f - y) / (height - 12f)).coerceIn(0f, 1f)
        return lo + t * (hi - lo)
    }
}

@Composable
private fun LaneCanvas(
    lane: KeyframeLane,
    active: Boolean,
    selection: Set<KeyframeRef>,
    positionUs: Long,
    additive: Boolean,
    actions: EditorActions,
    modifier: Modifier,
) {
    val clip = lane.clip
    val target = lane.target
    val keys = clip.keys(target)
    val graph = active && !target.property.isTwoDimensional && target.property != AnimProperty.MASK_SHAPE
    val range = valueRange(lane)
    val current by rememberUpdatedState(lane)
    val currentRange by rememberUpdatedState(range)
    val currentAdditive by rememberUpdatedState(additive)
    val currentGraph by rememberUpdatedState(graph)
    Canvas(
        modifier
            .padding(vertical = 3.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(if (active) VeColors.SurfaceHigh else VeColors.TimelineLaneA)
            .testTag("lane_${target.key}")
            .semantics {
                contentDescription = "Keyframes ${lane.label}"
                stateDescription = "${keys.size} Keyframes"
            }
            .pointerInput(lane.key) {
                val inset = 8.dp.toPx()
                val hitX = 16.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val l = current
                    val geometry = LaneGeometry(l.clip, size.width.toFloat(), size.height.toFloat(), inset, currentRange)
                    val isGraph = currentGraph
                    val lKeys = l.clip.keys(l.target)
                    // Nächster Keyframe unter dem Finger (nur waagerecht – auf dem Telefon genauer
                    // als ein kleines Ziel; die Höhe bestimmt erst das Ziehen)
                    val hit = lKeys
                        .filter { l.clip.timelineAt(it.sourceUs) in l.clip.startUs..l.clip.endUs }
                        .map { k -> k to abs(down.position.x - geometry.xOf(l.clip.timelineAt(k.sourceUs))) }
                        .filter { (_, dx) -> dx <= hitX }
                        .minByOrNull { it.second }
                        ?.first
                    val ref = hit?.let { KeyframeRef(l.clip.id, l.target.key, it.sourceUs) }
                    val slop = viewConfiguration.touchSlop
                    var mode = 0 // 0 offen, 1 Zeit ziehen, 2 Wert ziehen, 3 Abspielkopf, −1 abgegeben
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            if (mode == 0) {
                                if (ref != null) {
                                    actions.onSelectKeyframe(ref, currentAdditive)
                                } else {
                                    actions.onSelectKeyframe(null, false)
                                    actions.onSelectKeyframeLane(l.key)
                                    actions.onSeek(geometry.timeAt(change.position.x))
                                }
                            }
                            if (mode == 1) actions.onEndKeyframeDrag()
                            break
                        }
                        val delta = change.position - down.position
                        if (mode == 0 && delta.getDistance() > slop) {
                            mode = when {
                                ref != null && abs(delta.x) >= abs(delta.y) -> {
                                    actions.onBeginKeyframeDrag(ref)
                                    1
                                }
                                ref != null && isGraph -> {
                                    actions.onSelectKeyframe(ref, false)
                                    2
                                }
                                ref == null && abs(delta.x) > abs(delta.y) -> {
                                    actions.onSelectKeyframeLane(l.key)
                                    3
                                }
                                else -> -1
                            }
                        }
                        when (mode) {
                            1 -> {
                                change.consume()
                                actions.onDragKeyframes((delta.x / geometry.pxPerUs).toLong())
                            }
                            2 -> {
                                change.consume()
                                actions.onSetKeyframeValue(ref!!, geometry.valueAtY(change.position.y))
                            }
                            3 -> {
                                change.consume()
                                actions.onSeek(geometry.timeAt(change.position.x))
                            }
                            -1 -> break
                        }
                    }
                }
            },
    ) {
        val inset = 8.dp.toPx()
        val g = LaneGeometry(clip, size.width, size.height, inset, range)
        val mid = size.height / 2f
        if (keys.isEmpty()) {
            drawLine(VeColors.Outline, Offset(inset, mid), Offset(size.width - inset, mid), 1.dp.toPx())
        } else {
            // Werteverlauf: zeigt Linear/Ease direkt in der Spur
            val step = 3.dp.toPx()
            fun curve(y: Boolean): Path {
                val path = Path()
                var x = inset
                var first = true
                val localRange = if (graph || target.property.isTwoDimensional) range else valueRange(lane)
                val lg = LaneGeometry(clip, size.width, size.height, inset, localRange)
                while (x <= size.width - inset + 0.5f) {
                    val t = g.timeAt(x)
                    val v = clip.valueAt(target, clip.sourceAt(t), y)
                    val py = if (active) lg.yOf(v) else mid + (lg.yOf(v) - mid) * 0.6f
                    if (first) path.moveTo(x, py) else path.lineTo(x, py)
                    first = false
                    x += step
                }
                return path
            }
            drawPath(curve(false), KEYFRAME_COLOR.copy(alpha = if (active) 0.9f else 0.45f), style = Stroke(if (active) 1.5.dp.toPx() else 1.dp.toPx()))
            if (target.property.isTwoDimensional) {
                drawPath(curve(true), VeColors.Accent.copy(alpha = if (active) 0.9f else 0.45f), style = Stroke(if (active) 1.5.dp.toPx() else 1.dp.toPx()))
            }
        }
        // Abspielkopf
        if (positionUs in clip.startUs..clip.endUs) {
            val px = g.xOf(positionUs)
            drawLine(VeColors.Playhead, Offset(px, 0f), Offset(px, size.height), 1.5.dp.toPx())
        }
        // Keyframes
        val d = (if (active) 6.dp else 5.dp).toPx()
        for (k in keys) {
            val at = clip.timelineAt(k.sourceUs)
            if (at < clip.startUs || at > clip.endUs) continue
            val x = g.xOf(at)
            val y = if (graph) g.yOf(k.value) else mid
            val isSelected = KeyframeRef(clip.id, target.key, k.sourceUs) in selection
            drawDiamond(Offset(x, y), d, if (isSelected) Color.White else KEYFRAME_COLOR, outline = if (isSelected) VeColors.Accent else Color.Black.copy(alpha = 0.7f))
        }
    }
}

private fun DrawScope.drawDiamond(center: Offset, r: Float, fill: Color, outline: Color) {
    val path = Path().apply {
        moveTo(center.x, center.y - r); lineTo(center.x + r, center.y); lineTo(center.x, center.y + r); lineTo(center.x - r, center.y); close()
    }
    drawPath(path, fill)
    drawPath(path, outline, style = Stroke(1.5f))
}

@Composable
private fun DiamondGlyph(filled: Boolean, size: Dp, color: Color) {
    Canvas(Modifier.size(size)) {
        val r = this.size.minDimension / 2f
        val path = Path().apply {
            moveTo(center.x, center.y - r); lineTo(center.x + r, center.y); lineTo(center.x, center.y + r); lineTo(center.x - r, center.y); close()
        }
        if (filled) drawPath(path, color) else drawPath(path, color, style = Stroke(1.5.dp.toPx()))
    }
}

/** Rautensymbol als Schaltfläche: gefüllt = an dieser Stelle liegt ein Keyframe. */
@Composable
internal fun DiamondButton(filled: Boolean, description: String, enabled: Boolean = true, size: Dp = 34.dp, onClick: () -> Unit) {
    Box(
        Modifier
            .size(size)
            .clip(RoundedCornerShape(8.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        DiamondGlyph(filled, 16.dp, if (enabled) KEYFRAME_COLOR else VeColors.TextTertiary.copy(alpha = 0.5f))
    }
}

@Composable
private fun EasingChip(easing: Easing, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .padding(end = 5.dp)
            .height(26.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(if (selected) VeColors.Accent.copy(alpha = 0.22f) else VeColors.SurfaceHigh)
            .clickable(enabled = enabled, onClick = onClick)
            .semantics {
                contentDescription = "Verlauf ${easing.label}"
                this.selected = selected
            }
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val color = when {
            !enabled -> VeColors.TextTertiary.copy(alpha = 0.5f)
            selected -> VeColors.TextPrimary
            else -> VeColors.TextSecondary
        }
        Canvas(Modifier.size(width = 16.dp, height = 12.dp)) {
            val path = Path()
            for (i in 0..16) {
                val t = i / 16f
                val x = t * size.width
                val y = size.height - easing.apply(t) * size.height
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path, if (selected) KEYFRAME_COLOR else color, style = Stroke(1.5.dp.toPx()))
        }
        Spacer(Modifier.width(5.dp))
        Text(easing.label, style = MaterialTheme.typography.labelSmall, color = color, maxLines = 1)
    }
}

/** Regler für den Wert der aktiven Eigenschaft am Abspielkopf. */
@Composable
private fun ValueSliders(lane: KeyframeLane, positionUs: Long, actions: EditorActions) {
    val clip = lane.clip
    val target = lane.target
    val p = target.property
    val source = clip.sourceAt(positionUs.coerceIn(clip.startUs, clip.endUs))
    val x = clip.valueAt(target, source)
    val y = clip.valueAt(target, source, y = true)
    val f = p.displayFactor
    Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp)) {
        if (p == AnimProperty.MASK_SHAPE) {
            Text(
                "Form: im Bedienfeld „Maske“ die Punkte in der Vorschau ziehen – an dieser Stelle entsteht dann ein Form-Keyframe.",
                style = MaterialTheme.typography.labelSmall,
                color = VeColors.TextSecondary,
                modifier = Modifier.padding(vertical = 6.dp),
            )
        } else if (p.isTwoDimensional) {
            val size = p == AnimProperty.MASK_SIZE
            val (lx, ly) = if (size) "Breite" to "Höhe" else "Position X" to "Position Y"
            // Maskenwerte reichen weit; der Regler zeigt den sinnvollen Bereich
            val lo = if (size) p.min * f else if (p.isMask) -150f else p.min * f
            val hi = if (size) 300f else if (p.isMask) 150f else p.max * f
            LookSlider(lx, x * f, lo, hi, p.default * f, "${if (size) fmt0(x * f) else fmtSigned(x * f)} %", "Keyframe-Wert $lx") {
                actions.onSetKeyframedValue(lane.key, it / f, y)
            }
            LookSlider(ly, y * f, lo, hi, p.default * f, "${if (size) fmt0(y * f) else fmtSigned(y * f)} %", "Keyframe-Wert $ly") {
                actions.onSetKeyframedValue(lane.key, x, it / f)
            }
        } else {
            LookSlider(lane.label, x * f, p.min * f, p.max * f, p.default * f, KeyframeUi.format(p, x), "Keyframe-Wert ${lane.label}") {
                actions.onSetKeyframedValue(lane.key, it / f, null)
            }
        }
    }
}

private fun fmt0(v: Float): String = String.format(Locale.GERMANY, "%.0f", v)

private fun fmtSigned(v: Float): String = String.format(Locale.GERMANY, "%+.0f", if (abs(v) < 0.5f) 0f else v).replace('-', '−')
