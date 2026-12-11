package com.tingeltangel.videoeditor.feature.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.tingeltangel.videoeditor.core.designsystem.VeColors
import com.tingeltangel.videoeditor.core.model.Clip
import com.tingeltangel.videoeditor.core.model.Mat3
import com.tingeltangel.videoeditor.core.model.MotionEdits
import com.tingeltangel.videoeditor.core.model.MotionTrack
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.Stabilization
import com.tingeltangel.videoeditor.core.model.StabilizationSolver
import com.tingeltangel.videoeditor.core.model.Timecode
import com.tingeltangel.videoeditor.core.model.TrackFollow
import com.tingeltangel.videoeditor.core.model.TrackingGeometry
import com.tingeltangel.videoeditor.core.model.TrackingMode
import com.tingeltangel.videoeditor.core.model.lookAt
import com.tingeltangel.videoeditor.core.model.sourceAt
import com.tingeltangel.videoeditor.engine.api.PlaybackState
import com.tingeltangel.videoeditor.engine.api.video.MotionOutcome
import com.tingeltangel.videoeditor.engine.api.video.MotionState
import com.tingeltangel.videoeditor.engine.api.video.MotionTask
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale
import kotlin.math.roundToInt

/** Bedienung von Stabilisierung, Motion Tracking und Kopplung. */
class MotionActions(
    val state: StateFlow<MotionState> = MutableStateFlow(MotionState.Idle),
    val onStabilization: (coalesce: String?, change: (Stabilization) -> Stabilization) -> Unit = { _, _ -> },
    val onAnalyze: () -> Unit = {},
    val onRemoveStabilization: () -> Unit = {},
    val onCompare: (StabCompare) -> Unit = {},
    val onAddTrack: (TrackingMode) -> Unit = {},
    val onSelectTrack: (String) -> Unit = {},
    val onTrackQuad: (FloatArray, String?) -> Unit = { _, _ -> },
    val onTrack: (forward: Boolean) -> Unit = {},
    val onStop: () -> Unit = {},
    val onResume: () -> Unit = {},
    val onReset: () -> Unit = {},
    val onDuplicateTrack: () -> Unit = {},
    val onDeleteTrack: () -> Unit = {},
    val onSearchRadius: (Float) -> Unit = {},
    val onLink: (clipId: String, trackId: String, follow: TrackFollow) -> Unit = { _, _, _ -> },
    val onLinkFollow: (TrackFollow) -> Unit = {},
    val onLinkOcclusion: (Boolean) -> Unit = {},
    val onReanchor: () -> Unit = {},
    val onUnlink: () -> Unit = {},
)

private fun pct(v: Float) = String.format(Locale.GERMANY, "%.0f %%", v)

// region Bausteine

@Composable
private fun Chip(label: String, selected: Boolean, tag: String, icon: ImageVector? = null, enabled: Boolean = true, onClick: () -> Unit) {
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
private fun LabeledSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, display: String, description: String, tag: String, onChange: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = VeColors.TextSecondary, modifier = Modifier.width(96.dp))
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(thumbColor = VeColors.TextPrimary, activeTrackColor = VeColors.Accent),
            modifier = Modifier.weight(1f).semantics { contentDescription = description; stateDescription = display }.testTag(tag),
        )
        Text(display, style = MaterialTheme.typography.labelMedium, color = VeColors.TextPrimary, modifier = Modifier.width(52.dp).padding(start = 6.dp))
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, tag: String, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(40.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = VeColors.TextSecondary, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange, modifier = Modifier.testTag(tag))
    }
}

@Composable
private fun Hint(text: String, tag: String? = null) {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        color = VeColors.TextTertiary,
        modifier = Modifier.padding(vertical = 3.dp).let { if (tag != null) it.testTag(tag) else it },
    )
}

// endregion

// region Stabilisierung

@Composable
fun StabilizePanel(project: Project, state: EditorUiState, actions: EditorActions, modifier: Modifier = Modifier) {
    val motion = actions.motion
    val clip = state.motionClip
    val status by motion.state.collectAsState()
    Column(modifier.testTag("stabilize_panel").verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp)) {
        if (clip == null) {
            Hint("Wähle in der Timeline einen Videoclip aus – dann kannst du ihn hier stabilisieren.", "stabilize_hint")
            return@Column
        }
        val stab = clip.stabilization ?: Stabilization(strength = 0f)
        val solution = remember(stab) { StabilizationSolver.solve(stab) }
        // Status der Analyse
        val running = (status as? MotionState.Running)?.takeIf { it.task == MotionTask.Stabilize(clip.id) }
        val finished = (status as? MotionState.Finished)?.takeIf { it.task == MotionTask.Stabilize(clip.id) }
        val covered = stab.analysis?.covers(clip.sourceInUs, clip.sourceInUs + clip.sourceDurationUs) == true
        val statusText = when {
            running != null -> "Bewegung wird analysiert: ${running.framesDone}/${running.framesTotal} Bilder" + if (running.msPerFrame > 0) " · ${running.msPerFrame.roundToInt()} ms je Bild" else ""
            finished != null && finished.outcome == MotionOutcome.FAILED -> finished.message
            stab.analysis == null -> "Noch nicht analysiert – Stärke wählen startet die Analyse"
            !covered -> "Clip wurde verlängert – bitte neu analysieren"
            else -> buildString {
                append("Analysiert: ${stab.analysis?.frameCount ?: 0} Bilder")
                solution?.kindShares()?.entries?.sortedByDescending { it.value }?.take(3)?.filter { it.value >= 0.05f }?.let { shares ->
                    if (shares.isNotEmpty()) append(" · " + shares.joinToString { "${it.key.label} ${(it.value * 100).roundToInt()} %" })
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Stabilisierung", style = MaterialTheme.typography.titleSmall, color = VeColors.TextPrimary, modifier = Modifier.weight(1f))
            Text(pct(stab.strength * 100), style = MaterialTheme.typography.labelLarge, color = if (stab.strength > 0) VeColors.Accent else VeColors.TextTertiary, modifier = Modifier.testTag("stab_value"))
        }
        Text(statusText, style = MaterialTheme.typography.labelSmall, color = VeColors.TextTertiary, modifier = Modifier.padding(vertical = 2.dp).testTag("stab_status"))
        if (running != null) LinearProgressIndicator(progress = { running.fraction }, modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp).testTag("stab_progress"))
        // Stärke: Stufen und freier Regler
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 4.dp)) {
            for (preset in Stabilization.STRENGTH_PRESETS) {
                val p = (preset * 100).roundToInt()
                Chip(if (p == 0) "Aus" else "$p %", kotlin.math.abs(stab.strength - preset) < 0.005f, "stab_preset_$p") {
                    motion.onStabilization(null) { it.copy(strength = preset) }
                }
            }
        }
        LabeledSlider("Stärke", stab.strength * 100, 0f..100f, pct(stab.strength * 100), "Stabilisierungsstärke", "stab_strength") { v ->
            motion.onStabilization("strength") { it.copy(strength = (v.roundToInt() / 100f)) }
        }
        LabeledSlider("Glättung", stab.smoothing * 100, 0f..100f, pct(stab.smoothing * 100), "Bewegungs-Glättung", "stab_smoothing") { v ->
            motion.onStabilization("smoothing") { it.copy(smoothing = v.roundToInt() / 100f) }
        }
        Hint("Glättung: kurz = folgt Schwenks schneller, lang = ruhiger. Plötzliche Bewegungen und gleichmäßige Fahrten bleiben erhalten.")
        SwitchRow("Horizontal", stab.horizontal, "stab_horizontal") { on -> motion.onStabilization(null) { it.copy(horizontal = on) } }
        SwitchRow("Vertikal", stab.vertical, "stab_vertical") { on -> motion.onStabilization(null) { it.copy(vertical = on) } }
        SwitchRow("Rotation", stab.rotation, "stab_rotation") { on -> motion.onStabilization(null) { it.copy(rotation = on) } }
        SwitchRow("Automatischer Bildausschnitt", stab.autoCrop, "stab_autocrop") { on -> motion.onStabilization(null) { it.copy(autoCrop = on) } }
        LabeledSlider("Zuschnitt max.", stab.maxCrop * 100, 0f..Stabilization.MAX_CROP * 100, pct(stab.maxCrop * 100), "Größter Zuschnitt", "stab_maxcrop") { v ->
            motion.onStabilization("maxcrop") { it.copy(maxCrop = v.roundToInt() / 100f) }
        }
        LabeledSlider("Zoom", stab.zoom * 100, 100f..Stabilization.MAX_ZOOM * 100, pct(stab.zoom * 100), "Zoomfaktor", "stab_zoom") { v ->
            motion.onStabilization("zoom") { it.copy(zoom = v.roundToInt() / 100f) }
        }
        if (solution != null && stab.strength > 0f) {
            val needed = (solution.requiredZoom * 100).roundToInt()
            Hint(
                "Bildausschnitt: ${(solution.zoom * 100).roundToInt()} % (gleichbleibend)" +
                    if (solution.limited) " · Zuschnitt-Grenze erreicht ($needed % wären nötig) – Korrektur dort sanft abgeschwächt" else "",
                "stab_zoom_info",
            )
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            for (mode in StabCompare.entries) {
                Chip(mode.label, state.stabCompare == mode, "stab_compare_${mode.name.lowercase(Locale.ROOT)}", enabled = clip.stabilization != null) { motion.onCompare(mode) }
            }
            Chip("Neu analysieren", false, "stab_analyze", Icons.Rounded.Refresh, enabled = running == null) { motion.onAnalyze() }
            Chip("Entfernen", false, "stab_remove", Icons.Rounded.Delete, enabled = clip.stabilization != null) { motion.onRemoveStabilization() }
        }
        Hint("Wirkt in Vorschau und Export gleich. Die Messung läuft im Hintergrund und wird mit dem Projekt gespeichert.")
    }
}

// endregion

// region Tracking

private fun trackStatus(track: MotionTrack): String {
    val range = track.trackedRange ?: return "Noch nicht verfolgt"
    val lost = track.lostTimes
    return "${track.frameCount} Bilder verfolgt (${Timecode.formatShort(range.first)}–${Timecode.formatShort(range.last)})" +
        if (lost.isNotEmpty()) " · verloren bei ${Timecode.formatShort(lost.last())}" else ""
}

@Composable
fun TrackingPanel(project: Project, state: EditorUiState, playback: PlaybackState, actions: EditorActions, modifier: Modifier = Modifier) {
    val motion = actions.motion
    val clip = state.motionClip
    val element = state.linkElement
    val status by motion.state.collectAsState()
    Column(modifier.testTag("tracking_panel").verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp)) {
        if (clip == null && element == null) {
            Hint("Wähle einen Videoclip (zum Verfolgen) oder einen Text bzw. eine Grafik (zum Koppeln) aus.", "tracking_hint")
            return@Column
        }
        if (clip != null && state.selectionKind == SelectionKind.VIDEO) TrackSection(clip, state, status, motion)
        if (element != null) LinkSection(project, element, motion)
    }
}

@Composable
private fun ColumnScope.TrackSection(clip: Clip, state: EditorUiState, status: MotionState, motion: MotionActions) {
    Text("Motion Tracking", style = MaterialTheme.typography.titleSmall, color = VeColors.TextPrimary)
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 3.dp)) {
        for (mode in TrackingMode.entries) Chip(mode.label, false, "track_add_${mode.name.lowercase(Locale.ROOT)}", Icons.Rounded.Add) { motion.onAddTrack(mode) }
    }
    val track = state.selectedTrack
    if (track == null) {
        Hint("Punkt: eine Stelle · Objekt: Lage, Größe, Drehung · Fläche: Perspektive (Fassade, Wand, Boden). Danach den Bereich im Bild aufs Ziel ziehen.")
        return
    }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
        for (t in clip.motionTracks) Chip(t.name, t.id == track.id, "track_chip_${t.id}") { motion.onSelectTrack(t.id) }
    }
    val running = (status as? MotionState.Running)?.takeIf { (it.task as? MotionTask.Track)?.trackId == track.id }
    val finished = (status as? MotionState.Finished)?.takeIf { (it.task as? MotionTask.Track)?.trackId == track.id }
    Text(
        when {
            running != null -> "Verfolge ${if ((running.task as MotionTask.Track).forward) "vorwärts" else "rückwärts"}: ${running.framesDone}/${running.framesTotal} Bilder · ${running.msPerFrame.roundToInt()} ms je Bild"
            finished != null && finished.outcome != MotionOutcome.DONE -> finished.message
            else -> "${track.mode.label}: ${trackStatus(track)}"
        },
        style = MaterialTheme.typography.labelSmall,
        color = if (finished?.outcome == MotionOutcome.LOST) VeColors.Danger else VeColors.TextTertiary,
        modifier = Modifier.padding(vertical = 2.dp).testTag("track_status"),
    )
    if (running != null) LinearProgressIndicator(progress = { running.fraction }, modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp).testTag("track_progress"))
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Chip("Rückwärts", false, "track_backward", Icons.Rounded.FastRewind, enabled = running == null) { motion.onTrack(false) }
        if (running != null) Chip("Pause", false, "track_pause", Icons.Rounded.Pause) { motion.onStop() }
        else Chip("Fortsetzen", false, "track_resume", Icons.Rounded.PlayArrow, enabled = track.frameCount > 0) { motion.onResume() }
        Chip("Vorwärts", false, "track_forward", Icons.Rounded.FastForward, enabled = running == null) { motion.onTrack(true) }
        Chip("Zurücksetzen", false, "track_reset", Icons.Rounded.RestartAlt, enabled = track.frameCount > 0) { motion.onReset() }
        Chip("Kopie", false, "track_duplicate", Icons.Rounded.ContentCopy) { motion.onDuplicateTrack() }
        Chip("Löschen", false, "track_delete", Icons.Rounded.Delete) { motion.onDeleteTrack() }
    }
    if (track.mode == TrackingMode.POINT) {
        LabeledSlider("Suchbereich", track.searchRadius * 100, 1f..20f, pct(track.searchRadius * 100), "Suchbereich", "track_radius") { v -> motion.onSearchRadius(v / 100f) }
    }
    Hint(
        (if (track.frameCount == 0) "Jetzt den ${track.mode.label.lowercase(Locale.GERMANY)}-Bereich im Vorschaubild aufs Ziel ziehen, dann „Vorwärts“ oder „Rückwärts“. " else "") +
            "Bereich im Bild verschieben bzw. an den Ecken ziehen. Geht das Ziel verloren: dort Bereich korrigieren und „Fortsetzen“. " +
            "Ergebnisse werden mit dem Projekt gespeichert und können von beliebig vielen Texten und Grafiken genutzt werden.",
    )
}

@Composable
private fun ColumnScope.LinkSection(project: Project, element: Clip, motion: MotionActions) {
    Spacer(Modifier.height(6.dp))
    Text("An Tracking koppeln", style = MaterialTheme.typography.titleSmall, color = VeColors.TextPrimary, modifier = Modifier.testTag("link_title"))
    val link = element.trackLink
    if (link != null) {
        val target = project.timeline.findClip(link.clipId)
        val track = target?.motionTracks?.firstOrNull { it.id == link.trackId }
        Text(
            if (track != null) "„${element.name}“ folgt „${track.name}“ in „${target?.name}“" else "Ziel nicht mehr vorhanden",
            style = MaterialTheme.typography.labelSmall,
            color = VeColors.TextSecondary,
            modifier = Modifier.padding(vertical = 2.dp).testTag("link_status"),
        )
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
            for (f in TrackFollow.entries) Chip(f.label, link.follow == f, "link_follow_${f.name.lowercase(Locale.ROOT)}") { motion.onLinkFollow(f) }
        }
        if (link.follow == TrackFollow.PERSPECTIVE && track != null && track.mode != TrackingMode.PLANAR) {
            Hint("Perspektive braucht ein Flächen-Tracking – ein ${track.mode.label}-Tracking liefert nur Lage, Größe und Drehung.")
        }
        val hasOccluders = target?.look?.masks?.any { it.occluder } == true
        SwitchRow("Hinter Vordergrund verschwinden", link.occlusion, "link_occlusion") { motion.onLinkOcclusion(it) }
        Hint(if (hasOccluders) "Verdeckungsmasken von „${target?.name}“ verdecken das Element." else "Für Verdeckung in „${target?.name ?: "dem Clip"}“ unter „Maske“ eine Verdeckungsmaske anlegen (kann dem Tracking folgen).")
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
            Chip("Anker hier", false, "link_reanchor") { motion.onReanchor() }
            Chip("Kopplung lösen", false, "link_remove", Icons.Rounded.LinkOff) { motion.onUnlink() }
        }
        return
    }
    val candidates = MotionEdits.linkCandidates(project.timeline, element).flatMap { c -> c.motionTracks.map { c to it } }
    if (candidates.isEmpty()) {
        Hint("Noch kein Tracking im Projekt: Videoclip wählen → „Tracking“ → Bereich verfolgen.", "link_none")
        return
    }
    Hint("Das Element behält seine jetzige Lage im aktuellen Bild und folgt dann der Bewegung.")
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
        for ((c, t) in candidates) {
            val follow = when (t.mode) {
                TrackingMode.PLANAR -> TrackFollow.PERSPECTIVE
                TrackingMode.OBJECT -> TrackFollow.SIMILARITY
                TrackingMode.POINT -> TrackFollow.POSITION
            }
            Chip("${t.name} · ${c.name}", false, "link_to_${t.id}") { motion.onLink(c.id, t.id, follow) }
        }
    }
}

/**
 * Über der Vorschau (Bedienfeld „Tracking“): alle Tracking-Bereiche des Clips im aktuellen Bild,
 * der gewählte mit Griffen. Ecken ziehen ändert die Fläche, Ziehen im Inneren verschiebt sie.
 * Vor dem Tracking legt das den Bereich fest, danach ist es eine Korrektur an diesem Bild.
 */
@Composable
fun BoxScope.TrackingOverlay(project: Project, state: EditorUiState, playback: PlaybackState, actions: EditorActions) {
    if (state.panelCategory != ToolCategory.TRACKING) return
    val clip = state.motionClip ?: return
    if (state.selectionKind != SelectionKind.VIDEO) return
    val position = playback.positionUs
    if (position < clip.startUs || position >= clip.endUs || clip.motionTracks.isEmpty()) return
    val sourceUs = clip.sourceAt(position)
    val look = clip.lookAt(sourceUs)
    val aspect = project.asset(clip.assetId)?.aspectRatio ?: project.settings.resolution.aspectRatio
    val stab = StabilizationSolver.sourceMatrix(clip.stabilization, sourceUs)
    val selected = state.selectedTrack
    val density = LocalDensity.current
    val hit = with(density) { 26.dp.toPx() }
    val stroke = with(density) { 2.dp.toPx() }
    val motion = actions.motion
    val currentSelected by rememberUpdatedState(selected)
    val currentQuad by rememberUpdatedState(selected?.let { t -> if (t.frameCount == 0) t.refQuad.toFloatArray() else t.quadAt(sourceUs) })
    val currentLook by rememberUpdatedState(look)
    val currentStab by rememberUpdatedState(stab)
    var dragId by remember { mutableIntStateOf(0) }
    Box(
        Modifier
            .matchParentSize()
            .testTag("tracking_overlay")
            .semantics {
                contentDescription = "Tracking-Bereich"
                stateDescription = selected?.let { "${it.name}, ${it.mode.label}" + (it.flagAt(sourceUs)?.let { f -> if (f == MotionTrack.FLAG_LOST) ", verloren" else ", verfolgt" } ?: "") } ?: "kein Bereich"
            }
            .pointerInput(clip.id, aspect) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val track = currentSelected ?: return@awaitEachGesture
                    val quad = currentQuad ?: return@awaitEachGesture
                    val toScreen = TrackingGeometry.sourceToScreen(currentLook.transform, aspect, size.width.toFloat(), size.height.toFloat(), currentStab) ?: return@awaitEachGesture
                    val toSource = toScreen.inverse() ?: return@awaitEachGesture
                    val screen = (0..3).map { i -> toScreen.map(quad[i * 2].toDouble(), quad[i * 2 + 1].toDouble())?.let { Offset(it[0].toFloat(), it[1].toFloat()) } ?: Offset.Zero }
                    // Ecke (Fläche/Objekt) oder ganze Fläche
                    val corner = if (track.mode == TrackingMode.POINT) -1 else screen.indices.minByOrNull { (screen[it] - down.position).getDistance() }?.takeIf { (screen[it] - down.position).getDistance() <= hit } ?: -1
                    val inside = corner >= 0 || insideQuad(screen, down.position) || (track.mode == TrackingMode.POINT && (screenCenter(screen) - down.position).getDistance() <= hit * 2)
                    if (!inside) return@awaitEachGesture
                    down.consume()
                    dragId++
                    val key = "drag$dragId"
                    var points = screen.toMutableList()
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        val d = change.positionChange()
                        if (d == Offset.Zero) continue
                        change.consume()
                        points = if (corner >= 0) points.mapIndexed { i, p -> if (i == corner) p + d else p }.toMutableList() else points.map { it + d }.toMutableList()
                        val q = FloatArray(8)
                        for (i in 0..3) {
                            val s = toSource.map(points[i].x.toDouble(), points[i].y.toDouble()) ?: return@awaitEachGesture
                            q[i * 2] = s[0].toFloat(); q[i * 2 + 1] = s[1].toFloat()
                        }
                        motion.onTrackQuad(q, key)
                    }
                }
            },
    ) {
        Canvas(Modifier.matchParentSize()) {
            val toScreen = TrackingGeometry.sourceToScreen(look.transform, aspect, size.width, size.height, stab) ?: return@Canvas
            for (t in clip.motionTracks) {
                val isSel = t.id == selected?.id
                val q = if (t.frameCount == 0) t.refQuad.toFloatArray() else t.quadAt(sourceUs)
                val pts = (0..3).mapNotNull { i -> toScreen.map(q[i * 2].toDouble(), q[i * 2 + 1].toDouble())?.let { Offset(it[0].toFloat(), it[1].toFloat()) } }
                if (pts.size < 4) continue
                val flag = t.flagAt(sourceUs)
                val color = when {
                    !isSel -> Color.White.copy(alpha = 0.45f)
                    flag == MotionTrack.FLAG_LOST -> VeColors.Danger
                    flag == MotionTrack.FLAG_MANUAL -> Color(0xFFFFB020)
                    flag == MotionTrack.FLAG_TRACKED -> VeColors.Success
                    else -> VeColors.Accent
                }
                if (t.mode == TrackingMode.POINT) {
                    val c = screenCenter(pts)
                    val r = (pts[1] - pts[0]).getDistance() / 2
                    drawCircle(color, radius = r.coerceAtLeast(6f), center = c, style = Stroke(stroke))
                    drawLine(color, c - Offset(r * 1.6f, 0f), c + Offset(r * 1.6f, 0f), stroke)
                    drawLine(color, c - Offset(0f, r * 1.6f), c + Offset(0f, r * 1.6f), stroke)
                    if (isSel) {
                        val search = t.searchRadius * size.height
                        drawCircle(color.copy(alpha = 0.5f), radius = search, center = c, style = Stroke(stroke / 2, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))))
                    }
                    continue
                }
                val path = Path().apply { moveTo(pts[0].x, pts[0].y); for (i in 1..3) lineTo(pts[i].x, pts[i].y); close() }
                drawPath(path, color, style = Stroke(if (isSel) stroke else stroke / 2))
                if (isSel) {
                    if (t.mode == TrackingMode.PLANAR) {
                        // Raster zeigt die Perspektive der Fläche
                        val h = Mat3.quadToQuad(doubleArrayOf(0.0, 0.0, 1.0, 0.0, 1.0, 1.0, 0.0, 1.0), DoubleArray(8) { i -> if (i % 2 == 0) pts[i / 2].x.toDouble() else pts[i / 2].y.toDouble() })
                        if (h != null) for (k in 1..3) {
                            val f = k / 4.0
                            val a = h.map(f, 0.0); val b = h.map(f, 1.0); val c = h.map(0.0, f); val d = h.map(1.0, f)
                            if (a != null && b != null) drawLine(color.copy(alpha = 0.45f), Offset(a[0].toFloat(), a[1].toFloat()), Offset(b[0].toFloat(), b[1].toFloat()), stroke / 2)
                            if (c != null && d != null) drawLine(color.copy(alpha = 0.45f), Offset(c[0].toFloat(), c[1].toFloat()), Offset(d[0].toFloat(), d[1].toFloat()), stroke / 2)
                        }
                    }
                    for (p in pts) {
                        drawCircle(Color.Black.copy(alpha = 0.5f), radius = 9f * density.density / 2.6f + 3f, center = p)
                        drawCircle(color, radius = 7f * density.density / 2.6f + 2f, center = p)
                    }
                }
            }
        }
    }
}

private fun screenCenter(p: List<Offset>) = Offset(p.sumOf { it.x.toDouble() }.toFloat() / p.size, p.sumOf { it.y.toDouble() }.toFloat() / p.size)

private fun insideQuad(p: List<Offset>, q: Offset): Boolean {
    var inside = false
    var j = p.size - 1
    for (i in p.indices) {
        if ((p[i].y > q.y) != (p[j].y > q.y) && q.x < (p[j].x - p[i].x) * (q.y - p[i].y) / (p[j].y - p[i].y) + p[i].x) inside = !inside
        j = i
    }
    return inside
}

// endregion
