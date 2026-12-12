package com.tingeltangel.videoeditor.feature.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.tingeltangel.videoeditor.core.designsystem.VeColors
import com.tingeltangel.videoeditor.core.model.Clip
import com.tingeltangel.videoeditor.core.model.CutoutCategory
import com.tingeltangel.videoeditor.core.model.CutoutGeometry
import com.tingeltangel.videoeditor.core.model.CutoutSettings
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.StabilizationSolver
import com.tingeltangel.videoeditor.core.model.TrackingGeometry
import com.tingeltangel.videoeditor.core.model.lookAt
import com.tingeltangel.videoeditor.core.model.sourceAt
import com.tingeltangel.videoeditor.engine.api.PlaybackState
import com.tingeltangel.videoeditor.engine.api.video.CutoutCandidate
import com.tingeltangel.videoeditor.engine.api.video.CutoutOutcome
import com.tingeltangel.videoeditor.engine.api.video.CutoutPhase
import com.tingeltangel.videoeditor.engine.api.video.CutoutPreview
import com.tingeltangel.videoeditor.engine.api.video.CutoutState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/** Bedienung des automatischen Ausschneidens (KI-Freistellung). */
class CutoutActions(
    val state: StateFlow<CutoutState> = MutableStateFlow(CutoutState.Idle),
    val available: Boolean = false,
    val onDetect: () -> Unit = {},
    val onSelectCandidate: (CutoutCandidate) -> Unit = {},
    val onTapSelect: (x: Float, y: Float) -> Unit = { _, _ -> },
    val onAnalyze: () -> Unit = {},
    val onStop: () -> Unit = {},
    val onSettings: (coalesce: String?, change: (CutoutSettings) -> CutoutSettings) -> Unit = { _, _ -> },
    val onEnabled: (Boolean) -> Unit = {},
    val onRemove: () -> Unit = {},
    val onTool: (CutoutTool) -> Unit = {},
    val onBrushRadius: (Float) -> Unit = {},
    val onSpread: (Int) -> Unit = {},
    val onStroke: (points: List<Float>, add: Boolean) -> Unit = { _, _ -> },
    val onClearStrokes: () -> Unit = {},
    val onZoom: (PreviewZoom) -> Unit = {},
)

/**
 * Symbol „Ausschneiden (KI)“: Person mit gestricheltem Umriss (freigestellt) und KI-Funken – bewusst
 * anders als Stabilisierung (Wellen) und Tracking (Fadenkreuz).
 */
val CutoutIcon: ImageVector by lazy {
    ImageVector.Builder(name = "KiAusschneiden", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
        val stroke = SolidColor(Color.Black)
        // Kopf: gestrichelter Kreis (8 Striche)
        val hx = 10f; val hy = 7.2f; val hr = 3.4f
        for (k in 0 until 8) {
            val a0 = Math.toRadians(k * 45.0 + 8).toFloat()
            val a1 = Math.toRadians(k * 45.0 + 34).toFloat()
            path(stroke = stroke, strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round) {
                moveTo(hx + hr * cos(a0), hy + hr * sin(a0))
                lineTo(hx + hr * cos((a0 + a1) / 2), hy + hr * sin((a0 + a1) / 2))
                lineTo(hx + hr * cos(a1), hy + hr * sin(a1))
            }
        }
        // Schultern/Körper: gestrichelter Bogen
        val bx = 10f; val by = 21f; val rx = 7f; val ry = 7.4f
        var deg = 180.0
        while (deg < 360.0) {
            val a0 = Math.toRadians(deg + 3).toFloat()
            val a1 = Math.toRadians(minOf(deg + 22, 357.0)).toFloat()
            path(stroke = stroke, strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round) {
                moveTo(bx + rx * cos(a0), by + ry * sin(a0))
                lineTo(bx + rx * cos((a0 + a1) / 2), by + ry * sin((a0 + a1) / 2))
                lineTo(bx + rx * cos(a1), by + ry * sin(a1))
            }
            deg += 30.0
        }
        // KI-Funke oben rechts (gefüllter Vierstrahlstern) und ein kleiner zweiter
        path(fill = SolidColor(Color.Black)) {
            moveTo(19.5f, 1.2f); lineTo(20.5f, 4.0f); lineTo(23.3f, 5.0f); lineTo(20.5f, 6.0f)
            lineTo(19.5f, 8.8f); lineTo(18.5f, 6.0f); lineTo(15.7f, 5.0f); lineTo(18.5f, 4.0f); close()
        }
        path(fill = SolidColor(Color.Black)) {
            moveTo(21.2f, 10.2f); lineTo(21.7f, 11.5f); lineTo(23f, 12f); lineTo(21.7f, 12.5f)
            lineTo(21.2f, 13.8f); lineTo(20.7f, 12.5f); lineTo(19.4f, 12f); lineTo(20.7f, 11.5f); close()
        }
    }.build()
}

private fun pct(v: Float) = String.format(Locale.GERMANY, "%.0f %%", v)

@Composable
private fun CutChip(label: String, selected: Boolean, tag: String, icon: ImageVector? = null, enabled: Boolean = true, onClick: () -> Unit) {
    Row(
        Modifier
            .padding(end = 6.dp, top = 2.dp, bottom = 2.dp)
            .height(32.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) VeColors.Accent.copy(alpha = 0.22f) else VeColors.SurfaceHigh)
            .clickable(enabled = enabled, onClick = onClick)
            .semantics { this.selected = selected }
            .testTag(tag)
            .padding(horizontal = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = if (!enabled) VeColors.TextTertiary else if (selected) VeColors.Accent else VeColors.TextSecondary, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(5.dp))
        }
        Text(label, style = MaterialTheme.typography.labelMedium, color = if (enabled) VeColors.TextPrimary else VeColors.TextTertiary)
    }
}

@Composable
private fun CutSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, display: String, description: String, tag: String, enabled: Boolean = true, onChange: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = VeColors.TextSecondary, modifier = Modifier.width(104.dp))
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            enabled = enabled,
            colors = SliderDefaults.colors(thumbColor = VeColors.TextPrimary, activeTrackColor = VeColors.Accent),
            modifier = Modifier.weight(1f).semantics { contentDescription = description; stateDescription = display }.testTag(tag),
        )
        Text(display, style = MaterialTheme.typography.labelMedium, color = VeColors.TextPrimary, modifier = Modifier.width(52.dp).padding(start = 6.dp))
    }
}

@Composable
private fun CutHint(text: String, tag: String? = null) {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        color = VeColors.TextTertiary,
        modifier = Modifier.padding(vertical = 3.dp).let { if (tag != null) it.testTag(tag) else it },
    )
}

private fun categoryLabel(c: CutoutCategory) = when (c) {
    CutoutCategory.PERSON -> "Personen"
    CutoutCategory.HEAD -> "Köpfe"
    CutoutCategory.ANIMAL -> "Tiere"
    CutoutCategory.VEHICLE -> "Fahrzeuge"
    CutoutCategory.OBJECT -> "Gegenstände"
    CutoutCategory.SELECTION -> "Auswahl"
}

@Composable
fun CutoutPanel(project: Project, state: EditorUiState, actions: EditorActions, modifier: Modifier = Modifier) {
    val cut = actions.cutout
    val clip = state.motionClip
    val status by cut.state.collectAsState()
    Column(modifier.testTag("cutout_panel").verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(CutoutIcon, contentDescription = null, tint = VeColors.Accent, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(6.dp))
            Text("Automatisch ausschneiden", style = MaterialTheme.typography.titleSmall, color = VeColors.TextPrimary, modifier = Modifier.weight(1f))
            Text(
                "KI",
                style = MaterialTheme.typography.labelSmall,
                color = VeColors.Accent,
                modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(VeColors.Accent.copy(alpha = 0.18f)).padding(horizontal = 6.dp, vertical = 1.dp).testTag("cutout_ai_badge"),
            )
        }
        if (clip == null) {
            CutHint("Wähle in der Timeline einen Videoclip aus – dann kannst du darin Personen, Tiere oder Objekte freistellen.", "cutout_hint")
            return@Column
        }
        if (!cut.available) {
            CutHint("Die KI-Modelle sind in dieser App-Version nicht enthalten.", "cutout_unavailable")
            return@Column
        }
        val mine = when (val s = status) {
            is CutoutState.Running -> s.takeIf { it.clipId == clip.id }
            is CutoutState.Finished -> s.takeIf { it.clipId == clip.id }
            else -> null
        }
        StatusSection(clip, state, mine, cut)
        val cutout = clip.cutout
        if (cutout == null) {
            SelectionSection(clip, state, mine, cut)
            return@Column
        }
        // Gewähltes Objekt und Berechnung
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            val running = mine is CutoutState.Running
            if (running) CutChip("Anhalten", false, "cutout_stop", Icons.Rounded.Pause) { cut.onStop() }
            else if (cutout.analysis?.complete != true) {
                CutChip(if (cutout.analysis == null) "Berechnen" else "Fortsetzen", false, "cutout_analyze", Icons.Rounded.PlayArrow) { cut.onAnalyze() }
            }
            CutChip("Neu wählen", false, "cutout_reselect", Icons.Rounded.Search, enabled = !running) { cut.onRemove(); cut.onDetect() }
            CutChip("Entfernen", false, "cutout_remove", Icons.Rounded.Delete, enabled = true) { cut.onRemove() }
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(40.dp)) {
            Text("Freistellung aktiv", style = MaterialTheme.typography.labelMedium, color = VeColors.TextSecondary, modifier = Modifier.weight(1f))
            Switch(checked = cutout.enabled, onCheckedChange = cut.onEnabled, modifier = Modifier.testTag("cutout_enabled"))
        }
        EdgeSection(cutout.settings, cut)
        CorrectionSection(clip, state, mine is CutoutState.Running, cut)
        CutHint(
            "Das Original bleibt unverändert; die Masken liegen getrennt und werden mit dem Projekt gespeichert. " +
                "Hintergrund wird durchsichtig – Spuren darunter scheinen durch. Vorschau und Export rechnen gleich.",
        )
    }
}

@Composable
private fun ColumnScope.StatusSection(clip: Clip, state: EditorUiState, mine: CutoutState?, cut: CutoutActions) {
    val cutout = clip.cutout
    val text = when (mine) {
        is CutoutState.Running -> when (mine.phase) {
            CutoutPhase.ANALYZING, CutoutPhase.RECOMPUTING ->
                "${mine.phase.label}: ${mine.framesDone}/${mine.framesTotal} Bilder" +
                    (if (mine.msPerFrame > 0) " · " + String.format(Locale.GERMANY, "%.1f s je Bild", mine.msPerFrame / 1000f) else "") +
                    remaining(mine)
            else -> mine.phase.label + " …"
        }
        is CutoutState.Finished -> if (mine.outcome == CutoutOutcome.DONE && cutout?.analysis != null) analysisText(clip) else mine.message
        else -> if (cutout?.analysis != null) analysisText(clip) else if (cutout != null) "„${cutout.target.label}“ gewählt – noch nicht berechnet" else ""
    }
    if (text.isNotEmpty()) {
        Text(
            text,
            style = MaterialTheme.typography.labelSmall,
            color = if ((mine as? CutoutState.Finished)?.outcome == CutoutOutcome.FAILED) VeColors.Danger else VeColors.TextTertiary,
            modifier = Modifier.padding(vertical = 2.dp).testTag("cutout_status"),
        )
    }
    if (mine is CutoutState.Running) {
        if (mine.framesTotal > 0) LinearProgressIndicator(progress = { mine.fraction }, modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp).testTag("cutout_progress"))
        else LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp).testTag("cutout_progress"))
        mine.preview?.let { PreviewImage(it) }
    }
}

private fun remaining(r: CutoutState.Running): String {
    if (r.msPerFrame <= 0f || r.framesTotal <= r.framesDone) return ""
    val s = ((r.framesTotal - r.framesDone) * r.msPerFrame / 1000f).roundToInt()
    return if (s >= 60) " · noch etwa ${s / 60} min" else " · noch etwa $s s"
}

private fun analysisText(clip: Clip): String {
    val c = clip.cutout ?: return ""
    val a = c.analysis ?: return ""
    return "„${c.target.label}“: ${a.frameCount} Bilder freigestellt" +
        (if (a.lostFrames > 0) " · ${a.lostFrames} ohne sichtbares Objekt" else "") +
        (if (!a.complete) " · unvollständig – „Fortsetzen“" else "") +
        (if (c.corrections.isNotEmpty()) " · ${c.corrections.size} Korrekturen" else "")
}

@Composable
private fun PreviewImage(p: CutoutPreview) {
    val bitmap: ImageBitmap = remember(p) {
        android.graphics.Bitmap.createBitmap(p.argb, p.width, p.height, android.graphics.Bitmap.Config.ARGB_8888).asImageBitmap()
    }
    Image(bitmap, contentDescription = "Zuletzt berechnete Maske", modifier = Modifier.padding(vertical = 4.dp).height(96.dp).clip(RoundedCornerShape(6.dp)).testTag("cutout_live_preview"))
}

@Composable
private fun ColumnScope.SelectionSection(clip: Clip, state: EditorUiState, mine: CutoutState?, cut: CutoutActions) {
    val busy = mine is CutoutState.Running
    val candidates = if (state.cutoutCandidatesClip == clip.id) state.cutoutCandidates else emptyList()
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 3.dp)) {
        CutChip("Objekte erkennen", false, "cutout_detect", Icons.Rounded.Refresh, enabled = !busy) { cut.onDetect() }
    }
    if (candidates.isEmpty()) {
        CutHint("Tippe im Vorschaubild auf eine Person, ein Tier oder ein Objekt – oder lass das Bild am Abspielkopf durchsuchen.", "cutout_select_hint")
        return
    }
    for ((category, list) in candidates.groupBy { it.target.category }) {
        Text(categoryLabel(category), style = MaterialTheme.typography.labelSmall, color = VeColors.TextSecondary, modifier = Modifier.padding(top = 3.dp))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
            for (c in list) {
                val i = candidates.indexOf(c)
                CutChip(c.target.label, false, "cutout_candidate_$i", enabled = !busy) { cut.onSelectCandidate(c) }
            }
        }
    }
    CutHint("Oder im Vorschaubild auf das gewünschte Objekt tippen. Köpfe werden aus der Personenerkennung abgeleitet (kein eigenes Gesichtsmodell).")
}

@Composable
private fun EdgeSection(s: CutoutSettings, cut: CutoutActions) {
    Text("Kanten", style = MaterialTheme.typography.labelLarge, color = VeColors.TextPrimary, modifier = Modifier.padding(top = 4.dp))
    CutSlider("Glätten", s.smoothing * 100, 0f..100f, pct(s.smoothing * 100), "Kantenglättung", "cutout_smoothing") { v -> cut.onSettings("smooth") { it.copy(smoothing = v / 100f) } }
    CutSlider("Weiche Kante", s.feather * 100, 0f..100f, pct(s.feather * 100), "Weiche Kante", "cutout_feather") { v -> cut.onSettings("feather") { it.copy(feather = v / 100f) } }
    CutSlider("Erweitern", s.grow * 100, -100f..100f, (if (s.grow > 0) "+" else "") + pct(s.grow * 100), "Maske erweitern oder verkleinern", "cutout_grow") { v ->
        cut.onSettings("grow") { it.copy(grow = (if (abs(v) < 3f) 0f else v) / 100f) }
    }
    CutSlider("Verfeinern", s.refine * 100, 0f..100f, pct(s.refine * 100), "Kanten an Bildkanten ausrichten", "cutout_refine") { v -> cut.onSettings("refine") { it.copy(refine = v / 100f) } }
    CutSlider("Kontrast", s.contrast * 100, 0f..100f, pct(s.contrast * 100), "Kantenkontrast", "cutout_contrast") { v -> cut.onSettings("contrast") { it.copy(contrast = v / 100f) } }
    CutSlider("Deckkraft", s.opacity * 100, 0f..100f, pct(s.opacity * 100), "Deckkraft der Maske", "cutout_opacity") { v -> cut.onSettings("opacity") { it.copy(opacity = v / 100f) } }
    CutHint("Erweitern: negativ = verkleinern. Verfeinern richtet die Kante an Haaren, Fingern und Umrissen im Bild aus.")
}

@Composable
private fun ColumnScope.CorrectionSection(clip: Clip, state: EditorUiState, running: Boolean, cut: CutoutActions) {
    val cutout = clip.cutout ?: return
    Text("Korrigieren", style = MaterialTheme.typography.labelLarge, color = VeColors.TextPrimary, modifier = Modifier.padding(top = 6.dp))
    val ready = cutout.analysis != null && !running
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 3.dp)) {
        CutChip("Ansehen", state.cutoutTool == CutoutTool.SELECT, "cutout_tool_select", Icons.Rounded.TouchApp) { cut.onTool(CutoutTool.SELECT) }
        CutChip("Pinsel +", state.cutoutTool == CutoutTool.ADD, "cutout_tool_add", Icons.Rounded.Brush, enabled = ready) { cut.onTool(CutoutTool.ADD) }
        CutChip("Pinsel −", state.cutoutTool == CutoutTool.REMOVE, "cutout_tool_remove", Icons.Rounded.Brush, enabled = ready) { cut.onTool(CutoutTool.REMOVE) }
        CutChip("Korrekturen verwerfen", false, "cutout_clear_strokes", Icons.Rounded.RestartAlt, enabled = cutout.corrections.isNotEmpty() && !running) { cut.onClearStrokes() }
    }
    CutSlider("Pinselgröße", state.cutoutBrushRadius * 1000, 4f..100f, String.format(Locale.GERMANY, "%.1f %%", state.cutoutBrushRadius * 100), "Pinselgröße", "cutout_brush_size") { v -> cut.onBrushRadius(v / 1000f) }
    CutSlider("Reichweite", state.cutoutSpread.toFloat(), 0f..60f, "±${state.cutoutSpread}", "Bilder davor und danach, auf die eine Korrektur wirkt", "cutout_spread") { v -> cut.onSpread(v.roundToInt()) }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 3.dp)) {
        for (z in listOf(1f, 2f, 4f)) {
            CutChip("${z.roundToInt()}×", abs(state.previewZoom.scale - z) < 0.05f, "cutout_zoom_${z.roundToInt()}", Icons.Rounded.ZoomIn) {
                cut.onZoom(state.previewZoom.copy(scale = z))
            }
        }
    }
    CutHint("Pinsel: im Bild über Fehlstellen malen (Korrektur gilt hier genau und ±Reichweite mitgeführt, danach wird neu berechnet). Zwei Finger: zoomen und verschieben.")
}

/**
 * Über der Vorschau (Bedienfeld „Ausschneiden“): erkannte Objekte zum Antippen, Auswahl per Tipp,
 * Pinselkorrekturen und Zoom mit zwei Fingern.
 */
@Composable
fun BoxScope.CutoutOverlay(project: Project, state: EditorUiState, playback: PlaybackState, actions: EditorActions) {
    if (state.panelCategory != ToolCategory.CUTOUT) return
    val clip = state.motionClip ?: return
    if (state.selectionKind != SelectionKind.VIDEO || !actions.cutout.available) return
    val position = playback.positionUs
    if (position < clip.startUs || position >= clip.endUs) return
    val sourceUs = clip.sourceAt(position)
    val look = clip.lookAt(sourceUs)
    val aspect = project.asset(clip.assetId)?.aspectRatio ?: project.settings.resolution.aspectRatio
    val stab = StabilizationSolver.sourceMatrix(clip.stabilization, sourceUs)
    val cut = actions.cutout
    val density = LocalDensity.current
    val stroke = with(density) { 2.dp.toPx() }
    // Kandidaten nur im Bild, in dem sie erkannt wurden
    val candidates = if (state.cutoutCandidatesClip == clip.id && clip.cutout == null && abs(state.cutoutCandidatesUs - sourceUs) < 60_000) state.cutoutCandidates else emptyList()
    val tool = if (clip.cutout?.analysis == null) CutoutTool.SELECT else state.cutoutTool
    val currentTool by rememberUpdatedState(tool)
    val currentCandidates by rememberUpdatedState(candidates)
    val currentMap by rememberUpdatedState(Triple(look.transform, stab, aspect))
    val currentZoom by rememberUpdatedState(state.previewZoom)
    val currentRadius by rememberUpdatedState(state.cutoutBrushRadius)
    val hasCutout by rememberUpdatedState(clip.cutout != null)
    var live by remember { mutableStateOf<List<Offset>>(emptyList()) }
    Box(
        Modifier
            .matchParentSize()
            .testTag("cutout_overlay")
            .semantics {
                contentDescription = "Freistellung im Bild"
                stateDescription = "${tool.label}, ${candidates.size} Objekte"
            }
            .pointerInput(clip.id) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val (transform, st, asp) = currentMap
                    val toScreen = TrackingGeometry.sourceToScreen(transform, asp, size.width.toFloat(), size.height.toFloat(), st) ?: return@awaitEachGesture
                    val toSource = toScreen.inverse() ?: return@awaitEachGesture
                    fun src(p: Offset): Pair<Float, Float>? = toSource.map(p.x.toDouble(), p.y.toDouble())?.let { it[0].toFloat() to it[1].toFloat() }
                    down.consume()
                    var points = listOf(down.position)
                    var pinch = false
                    var startSpan = 0f
                    var startZoom = currentZoom
                    var startCentroid = Offset.Zero
                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.isEmpty()) break
                        if (pressed.size >= 2) {
                            // Zwei Finger: zoomen und verschieben (nur Ansicht)
                            // Lokale Koordinaten liegen in der vergrößerten Ebene – für eine ruhige Geste
                            // in Bildschirm-Koordinaten (mit dem gerade angezeigten Zoom) rechnen
                            val z = currentZoom
                            val w = size.width.toFloat()
                            val h = size.height.toFloat()
                            fun screen(p: Offset) = Offset(((p.x / w - z.centerX) * z.scale + 0.5f) * w, ((p.y / h - z.centerY) * z.scale + 0.5f) * h)
                            val a = screen(pressed[0].position)
                            val b = screen(pressed[1].position)
                            val centroid = (a + b) / 2f
                            val span = (a - b).getDistance()
                            if (!pinch) {
                                pinch = true
                                live = emptyList()
                                startSpan = span.coerceAtLeast(1f)
                                startZoom = z
                                startCentroid = centroid
                            } else {
                                val scale = (startZoom.scale * span / startSpan).coerceIn(1f, PreviewZoom.MAX)
                                // Bildpunkt unter dem Start-Mittelpunkt bleibt unter den Fingern
                                val px = startZoom.centerX + (startCentroid.x / w - 0.5f) / startZoom.scale
                                val py = startZoom.centerY + (startCentroid.y / h - 0.5f) / startZoom.scale
                                cut.onZoom(PreviewZoom(scale, px - (centroid.x / w - 0.5f) / scale, py - (centroid.y / h - 0.5f) / scale))
                            }
                            event.changes.forEach { it.consume() }
                            continue
                        }
                        if (pinch) continue
                        val change = event.changes.firstOrNull { it.id == down.id } ?: continue
                        change.consume()
                        if (currentTool != CutoutTool.SELECT) {
                            points = points + change.position
                            live = points
                        }
                    }
                    if (pinch) return@awaitEachGesture
                    when (currentTool) {
                        CutoutTool.SELECT -> {
                            if (hasCutout) return@awaitEachGesture
                            val (x, y) = src(down.position) ?: return@awaitEachGesture
                            if (x !in 0f..1f || y !in 0f..1f) return@awaitEachGesture
                            val hit = currentCandidates
                                .filter { c -> CutoutGeometry.displayBox(c.target, asp).let { b -> x in b[0]..b[2] && y in b[1]..b[3] } }
                                .minByOrNull { c -> CutoutGeometry.displayBox(c.target, asp).let { b -> (b[2] - b[0]) * (b[3] - b[1]) } }
                            if (hit != null) cut.onSelectCandidate(hit) else cut.onTapSelect(x, y)
                        }
                        CutoutTool.ADD, CutoutTool.REMOVE -> {
                            val norm = points.mapNotNull { src(it) }.flatMap { listOf(it.first, it.second) }
                            live = emptyList()
                            if (norm.isNotEmpty()) cut.onStroke(norm, currentTool == CutoutTool.ADD)
                        }
                    }
                }
            },
    ) {
        Canvas(Modifier.matchParentSize()) {
            val toScreen = TrackingGeometry.sourceToScreen(look.transform, aspect, size.width, size.height, stab) ?: return@Canvas
            fun scr(x: Float, y: Float): Offset? = toScreen.map(x.toDouble(), y.toDouble())?.let { Offset(it[0].toFloat(), it[1].toFloat()) }
            val dash = PathEffect.dashPathEffect(floatArrayOf(14f, 9f))
            for (c in candidates) {
                val b = CutoutGeometry.displayBox(c.target, aspect)
                val p0 = scr(b[0], b[1]) ?: continue
                val p1 = scr(b[2], b[3]) ?: continue
                val color = when (c.target.category) {
                    CutoutCategory.HEAD -> Color(0xFFFFB020)
                    CutoutCategory.PERSON -> VeColors.Accent
                    else -> VeColors.Success
                }
                drawRect(color, topLeft = Offset(minOf(p0.x, p1.x), minOf(p0.y, p1.y)), size = Size(abs(p1.x - p0.x), abs(p1.y - p0.y)), style = Stroke(stroke, pathEffect = dash))
            }
            // Gewähltes Objekt im Auswahlbild
            clip.cutout?.target?.takeIf { abs(it.refUs - sourceUs) < 60_000 && clip.cutout?.analysis == null }?.let { t ->
                val b = CutoutGeometry.displayBox(t, aspect)
                val p0 = scr(b[0], b[1]); val p1 = scr(b[2], b[3])
                if (p0 != null && p1 != null) drawRect(VeColors.Accent, topLeft = Offset(minOf(p0.x, p1.x), minOf(p0.y, p1.y)), size = Size(abs(p1.x - p0.x), abs(p1.y - p0.y)), style = Stroke(stroke * 1.5f))
            }
            // Pinsel: Korrekturen dieses Bilds und der laufende Strich
            val unit = (scr(0f, 1f)?.let { a -> scr(0f, 0f)?.let { b -> (a - b).getDistance() } }) ?: size.height
            clip.cutout?.corrections?.filter { abs(it.sourceUs - sourceUs) < 20_000 }?.forEach { s ->
                val pts = s.points.chunked(2).filter { it.size == 2 }.mapNotNull { (x, y) -> scr(x, y) }
                drawStroke(pts, s.radius * unit, if (s.add) VeColors.Success.copy(alpha = 0.35f) else VeColors.Danger.copy(alpha = 0.35f))
            }
            if (live.isNotEmpty()) {
                val c = if (tool == CutoutTool.ADD) VeColors.Success.copy(alpha = 0.5f) else VeColors.Danger.copy(alpha = 0.5f)
                drawStroke(live, state.cutoutBrushRadius * unit, c)
                drawCircle(Color.White, radius = state.cutoutBrushRadius * unit, center = live.last(), style = Stroke(stroke / 2))
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawStroke(pts: List<Offset>, radius: Float, color: Color) {
    if (pts.isEmpty()) return
    if (pts.size == 1) {
        drawCircle(color, radius = radius, center = pts[0])
        return
    }
    val path = Path().apply { moveTo(pts[0].x, pts[0].y); for (p in pts.drop(1)) lineTo(p.x, p.y) }
    drawPath(path, color, style = Stroke(width = radius * 2, cap = StrokeCap.Round, join = StrokeJoin.Round))
}
