package com.tingeltangel.videoeditor.feature.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tingeltangel.videoeditor.core.designsystem.VeColors
import com.tingeltangel.videoeditor.core.model.Clip
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.ResolvedTransition
import com.tingeltangel.videoeditor.core.model.TransitionCategory
import com.tingeltangel.videoeditor.core.model.TransitionEdge
import com.tingeltangel.videoeditor.core.model.TransitionEdits
import com.tingeltangel.videoeditor.core.model.TransitionKind
import com.tingeltangel.videoeditor.core.model.TransitionLayout
import com.tingeltangel.videoeditor.core.model.TransitionRef
import com.tingeltangel.videoeditor.core.model.TransitionType
import java.util.Locale
import kotlin.math.roundToInt

private val SideA = Color(0xFF3D7BFF)
private val SideB = Color(0xFFFF8A3D)

/** Übergang am Anfang/Ende eines Clips, wie er wirkt (Schnitt oder Rand). */
private fun transitionAt(project: Project, clip: Clip, edge: TransitionEdge): ResolvedTransition? {
    val track = project.timeline.trackOf(clip.id) ?: return null
    return TransitionLayout.resolve(track).firstOrNull { r ->
        when (edge) {
            TransitionEdge.IN -> (r.kind == TransitionKind.IN && r.to?.id == clip.id) || (r.kind == TransitionKind.CUT && r.to?.id == clip.id)
            TransitionEdge.OUT -> (r.kind == TransitionKind.OUT && r.from?.id == clip.id) || (r.kind == TransitionKind.CUT && r.from?.id == clip.id)
        }
    }
}

private fun seconds(us: Long) = String.format(Locale.GERMANY, "%.2f s", us / 1e6)

/**
 * Übergangsbibliothek: Ziel (Anfang/Ende des Clips – bei einem direkten Nachbarn ein Schnitt),
 * Bearbeitung des gewählten Übergangs (Dauer, Richtung, Weichheit …) und alle Übergänge nach
 * Gruppen mit Vorschaubild.
 */
@Composable
fun TransitionsTab(project: Project, state: EditorUiState, actions: EditorActions, modifier: Modifier) {
    val clip = state.selectedVisualClips.firstOrNull()
    var edge by rememberSaveable { mutableStateOf(TransitionEdge.OUT) }
    val selected = state.selectedTransition?.let { ref -> TransitionLayout.find(project.timeline, ref) }
    val editEdge = when (selected?.kind) {
        null -> edge
        TransitionKind.CUT -> if (clip?.id == selected.from?.id) TransitionEdge.OUT else TransitionEdge.IN
        TransitionKind.IN -> TransitionEdge.IN
        TransitionKind.OUT -> TransitionEdge.OUT
    }
    Column(modifier.verticalScroll(rememberScrollState()).padding(horizontal = 8.dp).testTag("transitions_tab")) {
        if (clip != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 4.dp)) {
                TransitionEdge.entries.forEach { e ->
                    val existing = transitionAt(project, clip, e)
                    val track = project.timeline.trackOf(clip.id)!!
                    val neighbour = if (e == TransitionEdge.IN) TransitionLayout.previousAdjacent(track, clip) else TransitionLayout.nextAdjacent(track, clip)
                    val active = e == editEdge
                    Column(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (active) VeColors.Accent.copy(alpha = 0.18f) else VeColors.SurfaceHigh)
                            .border(1.dp, if (active) VeColors.Accent else Color.Transparent, RoundedCornerShape(8.dp))
                            .clickable {
                                edge = e
                                actions.onSelectTransition(existing?.ref)
                            }
                            .semantics { contentDescription = if (e == TransitionEdge.IN) "Übergang am Anfang" else "Übergang am Ende" }
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                    ) {
                        Text(
                            (if (e == TransitionEdge.IN) "Anfang" else "Ende") + (neighbour?.let { " · Schnitt mit ${it.name}" } ?: ""),
                            style = MaterialTheme.typography.labelSmall,
                            color = VeColors.TextTertiary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            existing?.let { "${it.transition.type.label} · ${seconds(it.durationUs)}" } ?: "kein Übergang",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = if (existing != null) VeColors.TextPrimary else VeColors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("transition_slot_${e.name}"),
                        )
                    }
                }
            }
        } else if (selected == null) {
            Text(
                "Wähle einen Video- oder Bildclip (oder tippe auf eine Übergangsmarke in der Timeline).",
                style = MaterialTheme.typography.bodySmall,
                color = VeColors.TextTertiary,
                modifier = Modifier.padding(vertical = 8.dp),
            )
        }
        if (selected != null) TransitionEditor(project, selected, actions)
        // Bibliothek
        TransitionCategory.entries.forEach { category ->
            Text(category.label.uppercase(), style = MaterialTheme.typography.labelSmall, color = VeColors.TextTertiary, modifier = Modifier.padding(top = 6.dp, bottom = 3.dp))
            TransitionType.entries.filter { it.category == category }.chunked(4).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 6.dp)) {
                    row.forEach { type ->
                        val allowed = (clip != null || selected != null) && (type.edge == null || type.edge == editEdge)
                        TransitionTile(type, current = selected?.transition?.type == type, enabled = allowed, modifier = Modifier.weight(1f)) {
                            actions.onApplyTransition(type, editEdge)
                        }
                    }
                    repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun TransitionEditor(project: Project, resolved: ResolvedTransition, actions: EditorActions) {
    val ref = resolved.ref
    val transition = resolved.transition
    val fps = project.settings.frameRate
    val frame = fps.frameDurationUs
    val max = TransitionEdits.maxDurationUs(project.timeline, ref, transition.type).coerceAtLeast(frame)
    val where = when (resolved.kind) {
        TransitionKind.CUT -> "Schnitt ${resolved.from?.name} → ${resolved.to?.name}"
        TransitionKind.IN -> "Anfang von ${resolved.to?.name} (über die Ebenen darunter)"
        TransitionKind.OUT -> "Ende von ${resolved.from?.name} (über die Ebenen darunter)"
    }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(VeColors.SurfaceHigh)
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .testTag("transition_editor"),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(transition.type.label, style = MaterialTheme.typography.titleSmall, color = VeColors.TextPrimary, modifier = Modifier.testTag("transition_title"))
                Text(where, style = MaterialTheme.typography.labelSmall, color = VeColors.TextTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (!transition.type.isEdgeOnly) {
                PanelIcon(Icons.Rounded.DoneAll, "Auf alle Schnitte der Spur", size = 32.dp) { actions.onApplyTransitionToAll(ref) }
            }
            PanelIcon(Icons.Rounded.Delete, "Übergang entfernen", size = 32.dp) { actions.onRemoveTransition(ref) }
        }
        val frames = (resolved.durationUs.toDouble() / frame).roundToInt()
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(32.dp)) {
            Text("Dauer", style = MaterialTheme.typography.labelMedium, color = VeColors.TextSecondary, modifier = Modifier.width(78.dp))
            Slider(
                value = resolved.durationUs.toFloat().coerceIn(frame.toFloat(), max.toFloat()),
                onValueChange = { actions.onSetTransitionDuration(ref, it.toLong()) },
                valueRange = frame.toFloat()..max.toFloat(),
                colors = SliderDefaults.colors(thumbColor = VeColors.TextPrimary, activeTrackColor = VeColors.Accent),
                modifier = Modifier
                    .weight(1f)
                    .height(30.dp)
                    .semantics { contentDescription = "Übergangsdauer"; stateDescription = seconds(resolved.durationUs) },
            )
            Text("${seconds(resolved.durationUs)} · $frames B", style = MonoSmall, color = VeColors.TextPrimary, maxLines = 1, modifier = Modifier.width(92.dp).padding(start = 6.dp).testTag("transition_duration"))
        }
        transition.type.params.forEach { param ->
            val value = transition.value(param.key)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(32.dp)) {
                Text(param.label, style = MaterialTheme.typography.labelMedium, color = VeColors.TextSecondary, modifier = Modifier.width(78.dp))
                if (param.step >= 1f && param.max - param.min <= 1f) {
                    Switch(
                        checked = value >= 0.5f,
                        onCheckedChange = { actions.onSetTransitionParam(ref, param.key, if (it) 1f else 0f) },
                        colors = SwitchDefaults.colors(checkedTrackColor = VeColors.Accent),
                        modifier = Modifier.semantics { contentDescription = "Übergang ${param.label}" },
                    )
                    Spacer(Modifier.weight(1f))
                } else {
                    val steps = if (param.step > 0f) ((param.max - param.min) / param.step).roundToInt() - 1 else 0
                    Slider(
                        value = value,
                        onValueChange = { actions.onSetTransitionParam(ref, param.key, it) },
                        valueRange = param.min..param.max,
                        steps = steps.coerceAtLeast(0),
                        colors = SliderDefaults.colors(thumbColor = VeColors.TextPrimary, activeTrackColor = VeColors.Accent),
                        modifier = Modifier
                            .weight(1f)
                            .height(30.dp)
                            .semantics { contentDescription = "Übergang ${param.label}" },
                    )
                    Text(
                        if (param.key == "angle") directionLabel(value) else "${value.roundToInt()} ${param.unit}",
                        style = MonoSmall,
                        color = VeColors.TextPrimary,
                        maxLines = 1,
                        modifier = Modifier.width(92.dp).padding(start = 6.dp),
                    )
                }
            }
        }
    }
}

private fun directionLabel(angle: Float): String = when (((angle.roundToInt() % 360) + 360) % 360) {
    0 -> "→ nach rechts"
    45 -> "↗ rechts oben"
    90 -> "↑ nach oben"
    135 -> "↖ links oben"
    180 -> "← nach links"
    225 -> "↙ links unten"
    270 -> "↓ nach unten"
    315 -> "↘ rechts unten"
    else -> "${angle.roundToInt()}°"
}

@Composable
private fun TransitionTile(type: TransitionType, current: Boolean, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier
            .alpha(if (enabled) 1f else 0.35f)
            .clip(RoundedCornerShape(8.dp))
            .background(if (current) VeColors.Accent.copy(alpha = 0.2f) else VeColors.SurfaceHigh)
            .border(1.dp, if (current) VeColors.Accent else Color.Transparent, RoundedCornerShape(8.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .semantics { contentDescription = "Übergang ${type.label}" }
            .padding(5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(36.dp)
                .clip(RoundedCornerShape(4.dp)),
        ) { drawTransitionPreview(type) }
        Text(type.label, style = MaterialTheme.typography.labelSmall, color = VeColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
    }
}

/** Schematische Vorschau bei halbem Fortschritt: A blau, B orange. */
private fun DrawScope.drawTransitionPreview(type: TransitionType) {
    val w = size.width
    val h = size.height
    fun fill(color: Color, x: Float = 0f, width: Float = w) = drawRect(color, Offset(x, 0f), Size(width, h))
    when (type) {
        TransitionType.CROSS_DISSOLVE -> {
            fill(SideA)
            fill(SideB.copy(alpha = 0.5f))
        }
        TransitionType.FADE_IN -> drawRect(Brush.horizontalGradient(listOf(Color.Black, SideB)), size = size)
        TransitionType.FADE_OUT -> drawRect(Brush.horizontalGradient(listOf(SideA, Color.Black)), size = size)
        TransitionType.DIP_TO_BLACK -> drawRect(Brush.horizontalGradient(listOf(SideA, Color.Black, SideB)), size = size)
        TransitionType.DIP_TO_WHITE -> drawRect(Brush.horizontalGradient(listOf(SideA, Color.White, SideB)), size = size)
        TransitionType.WIPE -> {
            fill(SideA)
            fill(SideB, 0f, w * 0.5f)
            drawRect(Brush.horizontalGradient(listOf(SideB, SideA), startX = w * 0.42f, endX = w * 0.58f), Offset(w * 0.42f, 0f), Size(w * 0.16f, h))
        }
        TransitionType.SLIDE -> {
            fill(SideA)
            fill(SideB, 0f, w * 0.55f)
            drawLine(Color.White, Offset(w * 0.55f, 0f), Offset(w * 0.55f, h), 2f)
            drawLine(Color.White, Offset(w * 0.25f, h / 2), Offset(w * 0.42f, h / 2), 2f)
            drawLine(Color.White, Offset(w * 0.42f, h / 2), Offset(w * 0.37f, h * 0.35f), 2f)
            drawLine(Color.White, Offset(w * 0.42f, h / 2), Offset(w * 0.37f, h * 0.65f), 2f)
        }
        TransitionType.ZOOM -> {
            fill(SideA.copy(alpha = 0.7f))
            drawRect(SideB, Offset(w * 0.3f, h * 0.25f), Size(w * 0.4f, h * 0.5f))
            drawRect(Color.White.copy(alpha = 0.7f), Offset(w * 0.18f, h * 0.12f), Size(w * 0.64f, h * 0.76f), style = Stroke(1.5f))
        }
        TransitionType.BLUR -> {
            drawRect(Brush.horizontalGradient(listOf(SideA, SideA.copy(alpha = 0.6f), SideB.copy(alpha = 0.6f), SideB)), size = size)
            clipRect {
                for (i in 0 until 5) drawCircle(Color.White.copy(alpha = 0.12f), h * (0.3f + i * 0.12f), Offset(w / 2f, h / 2f))
            }
        }
    }
}
