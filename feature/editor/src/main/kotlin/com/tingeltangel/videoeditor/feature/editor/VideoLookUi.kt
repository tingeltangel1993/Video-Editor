package com.tingeltangel.videoeditor.feature.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tingeltangel.videoeditor.core.data.LutInfo
import com.tingeltangel.videoeditor.core.designsystem.VeColors
import com.tingeltangel.videoeditor.core.model.Clip
import com.tingeltangel.videoeditor.core.model.ColorParam
import com.tingeltangel.videoeditor.core.model.Curve
import com.tingeltangel.videoeditor.core.model.CurveChannel
import com.tingeltangel.videoeditor.core.model.CurveMath
import com.tingeltangel.videoeditor.core.model.CurvePoint
import com.tingeltangel.videoeditor.core.model.LookSection
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.lookAtTimeline
import com.tingeltangel.videoeditor.core.model.KeyframeEdits
import com.tingeltangel.videoeditor.core.model.RgbCurves
import com.tingeltangel.videoeditor.core.model.TransformParam
import com.tingeltangel.videoeditor.core.model.VideoEffect
import com.tingeltangel.videoeditor.core.model.VideoEffectParam
import com.tingeltangel.videoeditor.core.model.VideoEffectType
import com.tingeltangel.videoeditor.core.model.Wheel
import com.tingeltangel.videoeditor.core.model.WheelValue
import com.tingeltangel.videoeditor.engine.api.video.VideoPreviewStats
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** Zustand der GPU-Vorschau für Anzeigen in den Bedienfeldern. */
val LocalVideoStats = staticCompositionLocalOf<StateFlow<VideoPreviewStats>> { MutableStateFlow(VideoPreviewStats()) }

/** Bildausgabe der Engine (TextureView) – ohne sie zeigt der Viewer Vorschaubilder. */
val LocalVideoSurface = staticCompositionLocalOf<(@Composable (Modifier) -> Unit)?> { null }

private fun fmt(v: Float, decimals: Int = 0, signed: Boolean = true): String {
    val text = String.format(Locale.GERMANY, if (signed) "%+.${decimals}f" else "%.${decimals}f", if (abs(v) < 0.5f * Math.pow(10.0, -decimals.toDouble()).toFloat()) 0f else v)
    return text.replace('-', '−')
}

fun formatColorParam(param: ColorParam, value: Float): String = when (param) {
    ColorParam.EXPOSURE -> "${fmt(value, 2)} EV"
    ColorParam.HUE -> "${fmt(value)}°"
    ColorParam.SHARPNESS -> fmt(value, signed = false)
    else -> fmt(value)
}

// region Gemeinsame Bausteine

@Composable
private fun TabChips(labels: List<String>, selected: Int, prefix: String, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
        labels.forEachIndexed { i, label ->
            val active = i == selected
            Box(
                Modifier
                    .padding(end = 5.dp)
                    .height(28.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (active) VeColors.Accent.copy(alpha = 0.18f) else VeColors.SurfaceHigh)
                    .clickable { onSelect(i) }
                    .semantics { contentDescription = "$prefix $label" }
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(label, style = MaterialTheme.typography.labelMedium, color = if (active) VeColors.TextPrimary else VeColors.TextSecondary)
            }
        }
    }
}

/**
 * „GPU · 2,1 ms“ – zeigt, dass die Vorschau auf der Grafikkarte rechnet; „½“ = Entwurfsqualität,
 * solange ein Regler gezogen wird.
 */
@Composable
internal fun GpuBadge(modifier: Modifier = Modifier) {
    val stats by LocalVideoStats.current.collectAsState()
    if (!stats.gpu && stats.error == null) return
    val text = when {
        !stats.gpu -> "ohne GPU"
        stats.fps > 0f -> String.format(Locale.GERMANY, "GPU · %.0f fps", stats.fps)
        stats.framesRendered > 0 -> String.format(Locale.GERMANY, "GPU · %.1f ms", stats.frameMs)
        else -> "GPU"
    } + if (stats.draft) " · ½" else ""
    Text(
        text,
        style = MonoSmall,
        color = if (stats.gpu) VeColors.TextTertiary else WarningColor,
        maxLines = 1,
        modifier = modifier
            .testTag("video_stats")
            .semantics { stateDescription = "Entwurf ${if (stats.draft) "an" else "aus"}, Entwurfsbilder ${stats.draftFrames}, ${stats.width}×${stats.height}" },
    )
}

/** Beschrifteter Regler; Antippen des Namens setzt auf den Standardwert. */
@Composable
internal fun LookSlider(
    label: String,
    value: Float,
    min: Float,
    max: Float,
    default: Float,
    valueText: String,
    description: String,
    modifier: Modifier = Modifier,
    /** Eigene Zurücksetzen-Schaltfläche am Zeilenende (Vorschau-Editor). */
    showReset: Boolean = false,
    labelWidth: androidx.compose.ui.unit.Dp = 96.dp,
    /** Regler losgelassen. */
    onChangeFinished: (() -> Unit)? = null,
    onChange: (Float) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier.height(32.dp)) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = if (value != default) VeColors.TextPrimary else VeColors.TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .width(labelWidth)
                .clickable { onChange(default) }
                .then(if (showReset) Modifier else Modifier.semantics { contentDescription = "$description zurücksetzen" }),
        )
        Slider(
            value = value.coerceIn(min, max),
            onValueChange = onChange,
            onValueChangeFinished = onChangeFinished,
            valueRange = min..max,
            colors = SliderDefaults.colors(thumbColor = VeColors.TextPrimary, activeTrackColor = VeColors.Accent),
            modifier = Modifier
                .weight(1f)
                .height(30.dp)
                .semantics { contentDescription = description; stateDescription = valueText },
        )
        Text(valueText, style = MonoSmall, color = VeColors.TextPrimary, maxLines = 1, modifier = Modifier.width(if (showReset) 56.dp else 64.dp).padding(start = 6.dp).testTag("value_$description"))
        if (showReset) {
            PanelIcon(Icons.Rounded.RestartAlt, "$description zurücksetzen", enabled = value != default, size = 30.dp) {
                onChange(default)
                onChangeFinished?.invoke()
            }
        }
    }
}

@Composable
private fun NoVisualClip(modifier: Modifier) {
    Box(modifier.padding(16.dp), contentAlignment = Alignment.Center) {
        Text(
            "Wähle einen Video- oder Bildclip in der Timeline – Farbe, Effekte und Transformation gelten je Clip.",
            style = MaterialTheme.typography.bodySmall,
            color = VeColors.TextTertiary,
        )
    }
}

/** Kopf: Reiter, darunter Clipname, GPU-Anzeige und Look kopieren/einfügen/zurücksetzen. */
@Composable
private fun LookHeader(
    tabs: List<String>,
    selected: Int,
    prefix: String,
    onSelect: (Int) -> Unit,
    state: EditorUiState,
    actions: EditorActions,
    resetSection: LookSection?,
) {
    TabChips(
        tabs, selected, prefix, onSelect,
        Modifier
            .fillMaxWidth()
            .height(36.dp)
            .padding(horizontal = 8.dp),
    )
    val clips = state.selectedVisualClips
    Row(
        Modifier
            .fillMaxWidth()
            .height(30.dp)
            .padding(start = 10.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            when {
                clips.isEmpty() -> "Kein Videoclip ausgewählt"
                clips.size == 1 -> clips.first().name
                else -> "${clips.size} Clips – Änderungen gelten für alle"
            },
            style = MaterialTheme.typography.labelSmall,
            color = VeColors.TextTertiary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).testTag("look_clip_name"),
        )
        GpuBadge()
        PanelIcon(Icons.Rounded.ContentCopy, "Look kopieren", enabled = clips.isNotEmpty(), size = 30.dp, onClick = actions.onCopyLook)
        PanelIcon(Icons.Rounded.ContentPaste, "Look einfügen", enabled = state.hasLookClipboard && clips.isNotEmpty(), size = 30.dp, onClick = actions.onPasteLook)
        if (resetSection != null) PanelIcon(Icons.Rounded.RestartAlt, "Zurücksetzen", enabled = clips.isNotEmpty(), size = 30.dp) { actions.onResetLook(resetSection) }
    }
}

// endregion

// region Farbe

/**
 * Kategorie „Farbe“: Grundkorrektur (Belichtung … Vignette), drei Farbräder, RGB-Kurven und
 * LUT mit Intensität. Alles wirkt sofort in der GPU-Vorschau.
 */
@Composable
fun ColorPanel(project: Project, state: EditorUiState, actions: EditorActions, modifier: Modifier = Modifier) {
    val clips = state.selectedVisualClips
    val tab = state.colorTab
    val section = when (tab) {
        ColorTab.ADJUST -> LookSection.ADJUST
        ColorTab.WHEELS -> LookSection.WHEELS
        ColorTab.CURVES -> LookSection.CURVES
        ColorTab.LUT -> LookSection.LUT
    }
    Column(modifier.background(VeColors.Surface).testTag("color_panel")) {
        LookHeader(ColorTab.entries.map { it.label }, tab.ordinal, "Farbe", { actions.onShowColorTab(ColorTab.entries[it]) }, state, actions, section)
        val clip = clips.firstOrNull()
        if (clip == null) {
            NoVisualClip(Modifier.fillMaxWidth().weight(1f))
            return@Column
        }
        val content = Modifier.fillMaxWidth().weight(1f)
        when (tab) {
            ColorTab.ADJUST -> Column(content.verticalScroll(rememberScrollState()).padding(horizontal = 10.dp)) {
                ColorParam.entries.forEach { param ->
                    val value = clip.look.adjust[param]
                    LookSlider(param.label, value, param.min, param.max, param.default, formatColorParam(param, value), param.label) { actions.onSetColor(param, it) }
                }
            }
            ColorTab.WHEELS -> WheelsEditor(clip, actions, content)
            ColorTab.CURVES -> CurvesTab(clip.look.curves, actions, content)
            ColorTab.LUT -> LutTab(clip, state.lutLibrary, actions, content)
        }
    }
}

@Composable
internal fun WheelsEditor(clip: Clip, actions: EditorActions, modifier: Modifier, showReset: Boolean = false) {
    Row(modifier.padding(horizontal = 6.dp, vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Wheel.entries.forEach { wheel ->
            val value = clip.look.wheels[wheel]
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("${wheel.label} · ${wheel.range}", style = MaterialTheme.typography.labelSmall, color = VeColors.TextSecondary, maxLines = 1)
                ColorWheelControl(
                    wheel, value, { actions.onSetWheel(wheel, it) },
                    Modifier
                        .weight(1f, fill = false)
                        .aspectRatio(1f)
                        .padding(4.dp),
                )
                Slider(
                    value = value.luma,
                    onValueChange = { actions.onSetWheel(wheel, value.copy(luma = it)) },
                    onValueChangeFinished = actions.onLookInteractionEnd,
                    valueRange = -1f..1f,
                    colors = SliderDefaults.colors(thumbColor = VeColors.TextPrimary, activeTrackColor = VeColors.TextSecondary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(26.dp)
                        .semantics { contentDescription = "${wheel.label} Helligkeit"; stateDescription = fmt(value.luma * 100) },
                )
                Text(
                    "${fmt(value.hue, signed = false)}° · ${fmt(value.amount * 100, signed = false)} % · ${fmt(value.luma * 100)}",
                    style = MonoSmall,
                    color = VeColors.TextTertiary,
                    maxLines = 1,
                    modifier = Modifier.testTag("wheel_${wheel.name}"),
                )
                if (showReset) {
                    PanelIcon(Icons.Rounded.RestartAlt, "${wheel.label} zurücksetzen", enabled = value != WheelValue(), size = 28.dp) {
                        actions.onSetWheel(wheel, WheelValue())
                    }
                }
            }
        }
    }
}

/**
 * Farbrad: Farbtonkreis, der Punkt zeigt Richtung (Farbton) und Stärke. Ziehen verschiebt,
 * Doppeltippen setzt die Farbe zurück.
 */
@Composable
fun ColorWheelControl(wheel: Wheel, value: WheelValue, onChange: (WheelValue) -> Unit, modifier: Modifier) {
    val current by rememberUpdatedState(value)
    val currentOnChange by rememberUpdatedState(onChange)
    val hues = remember { listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red) }
    Canvas(
        modifier
            .testTag("wheel_pad_${wheel.name}")
            .semantics {
                contentDescription = "Farbrad ${wheel.label}"
                stateDescription = "Farbton ${value.hue.roundToInt()}°, Stärke ${(value.amount * 100).roundToInt()} %"
            }
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = { currentOnChange(current.copy(amount = 0f, hue = 0f)) })
            }
            .pointerInput(Unit) {
                fun update(p: Offset) {
                    val r = min(size.width, size.height) / 2f
                    val dx = p.x - size.width / 2f
                    val dy = p.y - size.height / 2f
                    var hue = Math.toDegrees(atan2(dy, dx).toDouble()).toFloat()
                    if (hue < 0f) hue += 360f
                    currentOnChange(current.copy(hue = hue, amount = (hypot(dx, dy) / r).coerceIn(0f, 1f)))
                }
                detectDragGestures(onDragStart = { update(it) }) { change, _ ->
                    change.consume()
                    update(change.position)
                }
            },
    ) {
        val r = size.minDimension / 2f
        val center = Offset(size.width / 2f, size.height / 2f)
        drawCircle(Brush.sweepGradient(hues, center), r, center, alpha = 0.85f)
        drawCircle(Brush.radialGradient(listOf(Color(0xFF2A2B30), Color(0xFF2A2B30).copy(alpha = 0f)), center, r), r, center)
        drawCircle(Color.White.copy(alpha = 0.35f), r, center, style = Stroke(1.dp.toPx()))
        drawLine(Color.White.copy(alpha = 0.2f), Offset(center.x - r, center.y), Offset(center.x + r, center.y), 1f)
        drawLine(Color.White.copy(alpha = 0.2f), Offset(center.x, center.y - r), Offset(center.x, center.y + r), 1f)
        val angle = Math.toRadians(value.hue.toDouble())
        val dot = Offset(center.x + (cos(angle) * value.amount * r).toFloat(), center.y + (sin(angle) * value.amount * r).toFloat())
        drawCircle(Color.Black, 7.dp.toPx(), dot)
        drawCircle(Color.White, 5.dp.toPx(), dot)
    }
}

private val CurveColors = mapOf(
    CurveChannel.MASTER to Color(0xFFE8E8EA),
    CurveChannel.RED to Color(0xFFFF5A5A),
    CurveChannel.GREEN to Color(0xFF4CD964),
    CurveChannel.BLUE to Color(0xFF4DA3FF),
)

@Composable
internal fun CurvesTab(curves: RgbCurves, actions: EditorActions, modifier: Modifier) {
    var channel by rememberSaveable { mutableStateOf(CurveChannel.MASTER) }
    Row(modifier.padding(horizontal = 8.dp, vertical = 2.dp)) {
        Column(Modifier.width(44.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            CurveChannel.entries.forEach { ch ->
                val active = ch == channel
                Box(
                    Modifier
                        .size(40.dp, 30.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (active) CurveColors.getValue(ch).copy(alpha = 0.3f) else VeColors.SurfaceHigh)
                        .border(1.dp, if (active) CurveColors.getValue(ch) else Color.Transparent, RoundedCornerShape(6.dp))
                        .clickable { channel = ch }
                        .semantics { contentDescription = "Kurve ${ch.label} wählen" },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(ch.label, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = if (curves[ch].isIdentity) VeColors.TextSecondary else CurveColors.getValue(ch))
                }
            }
        }
        Spacer(Modifier.width(8.dp))
        CurveEditor(curves, channel, { ch, pts -> actions.onSetCurve(ch, pts) }, Modifier.weight(1f).fillMaxHeight())
        Spacer(Modifier.width(6.dp))
        Column(Modifier.width(96.dp)) {
            Text("Ziehen: Punkt bewegen\nTippen ins Leere: Punkt setzen\nDoppeltippen: Punkt löschen", style = MaterialTheme.typography.labelSmall, color = VeColors.TextTertiary)
            Spacer(Modifier.height(6.dp))
            Text(
                "Kanal zurücksetzen",
                style = MaterialTheme.typography.labelMedium,
                color = VeColors.Accent,
                modifier = Modifier
                    .clickable { actions.onSetCurve(channel, Curve.IDENTITY) }
                    .padding(vertical = 4.dp),
            )
        }
    }
}

/**
 * Kurveneditor: Stützpunkte ziehen, ins Leere tippen fügt einen Punkt ein, Doppeltippen auf
 * einen Punkt löscht ihn. Alle vier Kurven sind sichtbar, die gewählte hervorgehoben.
 */
@Composable
fun CurveEditor(curves: RgbCurves, channel: CurveChannel, onChange: (CurveChannel, List<CurvePoint>) -> Unit, modifier: Modifier) {
    val currentCurves by rememberUpdatedState(curves)
    val currentChannel by rememberUpdatedState(channel)
    val currentOnChange by rememberUpdatedState(onChange)
    val curve = curves[channel]
    Canvas(
        modifier
            .clip(RoundedCornerShape(6.dp))
            .background(Color(0xFF101114))
            .testTag("curve_editor")
            .semantics {
                contentDescription = "Kurve ${channel.label}"
                stateDescription = curve.points.joinToString(" ") { "(${(it.x * 100).roundToInt()}, ${(it.y * 100).roundToInt()})" }
            }
            .pointerInput(Unit) {
                fun toPoint(p: Offset) = CurvePoint((p.x / size.width).coerceIn(0f, 1f), (1f - p.y / size.height).coerceIn(0f, 1f))
                fun nearest(p: Offset): Int {
                    val pts = currentCurves[currentChannel].points
                    var best = -1
                    var bestD = 28.dp.toPx()
                    pts.forEachIndexed { i, cp ->
                        val d = hypot(cp.x * size.width - p.x, (1f - cp.y) * size.height - p.y)
                        if (d < bestD) {
                            bestD = d
                            best = i
                        }
                    }
                    return best
                }
                detectTapGestures(
                    onTap = { p ->
                        if (nearest(p) >= 0) return@detectTapGestures
                        val target = toPoint(p)
                        val (list, index) = CurveMath.addPoint(currentCurves[currentChannel].points, target.x, target.y)
                        if (index >= 0) currentOnChange(currentChannel, list)
                    },
                    onDoubleTap = { p ->
                        val i = nearest(p)
                        if (i >= 0) currentOnChange(currentChannel, CurveMath.removePoint(currentCurves[currentChannel].points, i))
                    },
                )
            }
            .pointerInput(Unit) {
                var index = -1
                var points = emptyList<CurvePoint>()
                var position = Offset.Zero
                detectDragGestures(
                    onDragStart = { start ->
                        points = currentCurves[currentChannel].points
                        var best = -1
                        var bestD = 32.dp.toPx()
                        points.forEachIndexed { i, cp ->
                            val d = hypot(cp.x * size.width - start.x, (1f - cp.y) * size.height - start.y)
                            if (d < bestD) {
                                bestD = d
                                best = i
                            }
                        }
                        if (best < 0) {
                            val (list, added) = CurveMath.addPoint(points, start.x / size.width, 1f - start.y / size.height)
                            points = list
                            best = added
                        }
                        index = best
                        position = if (best >= 0) Offset(points[best].x * size.width, (1f - points[best].y) * size.height) else start
                    },
                    onDragEnd = { index = -1 },
                    onDragCancel = { index = -1 },
                ) { change, amount ->
                    if (index < 0) return@detectDragGestures
                    change.consume()
                    position += amount
                    points = CurveMath.movePoint(points, index, position.x / size.width, 1f - position.y / size.height)
                    currentOnChange(currentChannel, points)
                }
            },
    ) {
        val w = size.width
        val h = size.height
        for (i in 1..3) {
            drawLine(Color.White.copy(alpha = 0.08f), Offset(w * i / 4f, 0f), Offset(w * i / 4f, h), 1f)
            drawLine(Color.White.copy(alpha = 0.08f), Offset(0f, h * i / 4f), Offset(w, h * i / 4f), 1f)
        }
        drawLine(Color.White.copy(alpha = 0.18f), Offset(0f, h), Offset(w, 0f), 1f)
        CurveChannel.entries.sortedBy { it == channel }.forEach { ch ->
            val c = curves[ch]
            if (ch != channel && c.isIdentity) return@forEach
            val path = Path()
            for (i in 0..96) {
                val x = i / 96f
                val y = c.evaluate(x)
                if (i == 0) path.moveTo(x * w, (1f - y) * h) else path.lineTo(x * w, (1f - y) * h)
            }
            drawPath(path, CurveColors.getValue(ch).copy(alpha = if (ch == channel) 1f else 0.35f), style = Stroke(if (ch == channel) 2.dp.toPx() else 1.dp.toPx()))
        }
        curve.points.forEach { p ->
            val center = Offset(p.x * w, (1f - p.y) * h)
            drawCircle(Color.Black, 6.dp.toPx(), center)
            drawCircle(CurveColors.getValue(channel), 4.5f.dp.toPx(), center)
        }
    }
}

@Composable
internal fun LutTab(clip: Clip, library: List<LutInfo>, actions: EditorActions, modifier: Modifier, showReset: Boolean = false) {
    val selected = clip.look.lut
    Column(modifier.padding(horizontal = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(34.dp)) {
            Row(
                Modifier
                    .height(28.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(VeColors.Accent)
                    .clickable(onClick = actions.onImportLut)
                    .semantics { contentDescription = "LUT importieren" }
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.FileOpen, contentDescription = null, tint = Color.Black, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(".cube importieren", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = Color.Black)
            }
            Spacer(Modifier.weight(1f))
            Text(selected?.name ?: "keine LUT", style = MaterialTheme.typography.labelMedium, color = VeColors.TextSecondary, modifier = Modifier.testTag("lut_selected"))
        }
        if (selected != null) {
            LookSlider(
                "Intensität", selected.intensity * 100f, 0f, 100f, 100f, "${fmt(selected.intensity * 100f, signed = false)} %", "LUT-Intensität",
                showReset = showReset, onChangeFinished = actions.onLookInteractionEnd,
            ) {
                actions.onSetLutIntensity(it / 100f)
            }
        }
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            LutRow("Keine LUT", "", selected == null, null) { actions.onSelectLut(null) }
            library.forEach { lut ->
                LutRow(lut.name, if (lut.builtIn) "Werks-LUT" else "${lut.size}³", selected?.lutId == lut.id, if (lut.builtIn) null else ({ actions.onDeleteLut(lut) })) {
                    actions.onSelectLut(lut)
                }
            }
        }
    }
}

@Composable
private fun LutRow(name: String, detail: String, selected: Boolean, onDelete: (() -> Unit)?, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(34.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(if (selected) VeColors.Accent.copy(alpha = 0.18f) else VeColors.SurfaceHigh)
            .clickable(onClick = onClick)
            .semantics { contentDescription = "LUT $name" }
            .padding(start = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(if (selected) VeColors.Accent else VeColors.Outline))
        Spacer(Modifier.width(8.dp))
        Text(name, style = MaterialTheme.typography.labelLarge, color = VeColors.TextPrimary, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(detail, style = MonoSmall, color = VeColors.TextTertiary)
        if (onDelete != null) PanelIcon(Icons.Rounded.Delete, "LUT $name löschen", size = 30.dp, onClick = onDelete) else Spacer(Modifier.width(10.dp))
    }
}

// endregion

// region Effekte und Transformation

/** Kategorie „Effekte“: Effektliste des Clips (Reihenfolge = Verarbeitung) und Transformation. */
@Composable
fun VideoFxPanel(project: Project, state: EditorUiState, actions: EditorActions, modifier: Modifier = Modifier, positionUs: Long = 0L) {
    val clips = state.selectedVisualClips
    val tab = state.fxTab
    Column(modifier.background(VeColors.Surface).testTag("fx_panel")) {
        LookHeader(
            FxTab.entries.map { it.label }, tab.ordinal, "Video", { actions.onShowFxTab(FxTab.entries[it]) }, state, actions,
            when (tab) {
                FxTab.EFFECTS -> LookSection.EFFECTS
                FxTab.TRANSITIONS -> null
                FxTab.TRANSFORM -> LookSection.TRANSFORM
            },
        )
        val content = Modifier.fillMaxWidth().weight(1f)
        if (tab == FxTab.TRANSITIONS) {
            TransitionsTab(project, state, actions, content)
            return@Column
        }
        val clip = clips.firstOrNull()
        if (clip == null) {
            NoVisualClip(Modifier.fillMaxWidth().weight(1f))
            return@Column
        }
        when (tab) {
            FxTab.TRANSITIONS -> Unit
            FxTab.EFFECTS -> EffectList(clip.look.effects, actions, content, expanded = null, onExpand = { id -> if (id != null) actions.onEditVideoEffect(id) })
            FxTab.TRANSFORM -> Column(content.verticalScroll(rememberScrollState()).padding(start = 2.dp, end = 10.dp)) {
                // Werte am Abspielkopf; animierte Eigenschaften bekommen beim Ändern einen Keyframe
                val look = clip.lookAtTimeline(positionUs.coerceIn(clip.startUs, clip.endUs))
                val frame = project.settings.frameRate.frameDurationUs
                TransformParam.entries.forEach { param ->
                    val value = param.read(look.transform)
                    val target = KeyframeUi.targetOf(param)
                    val here = KeyframeEdits.keyAt(clip, target, positionUs, frame / 2) != null
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        DiamondButton(
                            filled = here,
                            description = "Keyframe ${param.label}",
                            enabled = positionUs in clip.startUs..clip.endUs,
                            size = 30.dp,
                        ) { actions.onToggleKeyframe(LaneKey(clip.id, target.key)) }
                        LookSlider(
                            param.label, value, param.min, param.max, param.default,
                            "${fmt(value, signed = param != TransformParam.OPACITY && param != TransformParam.SCALE)} ${param.unit}",
                            param.label,
                            Modifier.weight(1f),
                        ) {
                            actions.onSetTransform(param, it)
                        }
                    }
                }
            }
        }
    }
}

fun videoEffectName(effects: List<VideoEffect>, effect: VideoEffect): String {
    val same = effects.filter { it.type == effect.type }
    return if (same.size <= 1) effect.type.label else "${effect.type.label} ${same.indexOf(effect) + 1}"
}

/**
 * Effektliste eines Clips. Im Editor öffnet „bearbeiten“ die Großansicht ([onExpand]); dort
 * ([inStudio]) klappt ein Effekt seine Regler mit Zurücksetzen je Einstellung auf.
 */
@Composable
internal fun EffectList(
    effects: List<VideoEffect>,
    actions: EditorActions,
    modifier: Modifier,
    expanded: String?,
    onExpand: (String?) -> Unit,
    inStudio: Boolean = false,
) {
    Column(modifier.padding(horizontal = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(34.dp)) {
            Text("Reihenfolge = Verarbeitung (oben zuerst)", style = MaterialTheme.typography.labelSmall, color = VeColors.TextTertiary, modifier = Modifier.weight(1f))
            AddVideoEffectButton(actions.onAddVideoEffect)
        }
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (effects.isEmpty()) Text("Keine Effekte – mit „+ Effekt“ hinzufügen.", style = MaterialTheme.typography.bodySmall, color = VeColors.TextTertiary)
            effects.forEachIndexed { index, effect ->
                val name = videoEffectName(effects, effect)
                val open = expanded == effect.id
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(7.dp))
                        .background(if (open) VeColors.Accent.copy(alpha = 0.12f) else VeColors.SurfaceHigh)
                        .testTag("vfx_row_$index"),
                ) {
                    Row(Modifier.height(40.dp), verticalAlignment = Alignment.CenterVertically) {
                        Switch(
                            checked = effect.enabled,
                            onCheckedChange = { actions.onToggleVideoEffect(effect.id) },
                            colors = SwitchDefaults.colors(checkedTrackColor = VeColors.Accent),
                            modifier = Modifier.padding(start = 6.dp).height(28.dp).semantics { contentDescription = "$name an/aus" },
                        )
                        Text(
                            name,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = if (effect.enabled) VeColors.TextPrimary else VeColors.TextTertiary,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clickable { onExpand(if (open) null else effect.id) }
                                .semantics { contentDescription = "$name bearbeiten" }
                                .padding(horizontal = 8.dp, vertical = 11.dp),
                        )
                        PanelIcon(Icons.Rounded.KeyboardArrowUp, "$name nach oben", enabled = index > 0, size = 30.dp) { actions.onMoveVideoEffect(effect.id, -1) }
                        PanelIcon(Icons.Rounded.KeyboardArrowDown, "$name nach unten", enabled = index < effects.lastIndex, size = 30.dp) { actions.onMoveVideoEffect(effect.id, 1) }
                        PanelIcon(Icons.Rounded.Delete, "$name entfernen", size = 30.dp) { actions.onRemoveVideoEffect(effect.id) }
                    }
                    if (open) {
                        Column(Modifier.padding(start = 10.dp, end = 6.dp, bottom = 4.dp)) {
                            effect.type.params.forEach { param ->
                                val value = effect.value(param.key)
                                LookSlider(
                                    param.label, value, param.min, param.max, param.default, formatEffectParam(param, value), "${effect.type.label} ${param.label}",
                                    showReset = inStudio, labelWidth = if (inStudio) 84.dp else 96.dp, onChangeFinished = actions.onLookInteractionEnd,
                                ) {
                                    actions.onSetVideoEffectParam(effect.id, param.key, it)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatEffectParam(param: VideoEffectParam, value: Float): String = when (param.unit) {
    "px" -> "${fmt(value, 1, signed = false)} px"
    "°" -> "${fmt(value, signed = false)}°"
    "%" -> "${fmt(value, signed = false)} %"
    else -> fmt(value, 1, signed = false)
}

@Composable
internal fun AddVideoEffectButton(onAdd: (VideoEffectType) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier
                .height(28.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(VeColors.Accent)
                .clickable { open = true }
                .semantics { contentDescription = "Videoeffekt hinzufügen" }
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Add, contentDescription = null, tint = Color.Black, modifier = Modifier.size(16.dp))
            Text("Effekt", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = Color.Black)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            VideoEffectType.entries.forEach { type ->
                DropdownMenuItem(
                    text = { Text(type.label) },
                    onClick = {
                        open = false
                        onAdd(type)
                    },
                    modifier = Modifier.semantics { contentDescription = "Neuer Videoeffekt ${type.label}" },
                )
            }
        }
    }
}

// endregion
