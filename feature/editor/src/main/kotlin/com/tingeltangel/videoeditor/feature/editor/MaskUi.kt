package com.tingeltangel.videoeditor.feature.editor

import androidx.compose.foundation.Canvas
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoFixOff
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.Crop169
import androidx.compose.material.icons.rounded.CropSquare
import androidx.compose.material.icons.rounded.Lens
import androidx.compose.material.icons.rounded.PanoramaFishEye
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Diamond
import androidx.compose.material.icons.rounded.Gesture
import androidx.compose.material.icons.rounded.OpenWith
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.tingeltangel.videoeditor.core.designsystem.VeColors
import com.tingeltangel.videoeditor.core.model.AnimProperty
import com.tingeltangel.videoeditor.core.model.AnimTarget
import com.tingeltangel.videoeditor.core.model.Clip
import com.tingeltangel.videoeditor.core.model.ClipMask
import com.tingeltangel.videoeditor.core.model.ClipTransform
import com.tingeltangel.videoeditor.core.model.KeyframeEdits
import com.tingeltangel.videoeditor.core.model.MaskGeometry
import com.tingeltangel.videoeditor.core.model.MaskMode
import com.tingeltangel.videoeditor.core.model.MaskShape
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.isAnimated
import com.tingeltangel.videoeditor.core.model.lookAt
import com.tingeltangel.videoeditor.core.model.maskAt
import com.tingeltangel.videoeditor.core.model.sourceAt
import com.tingeltangel.videoeditor.engine.api.PlaybackState
import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** Was ein Finger in der Vorschau tut, wenn eine Freihandmaske gewählt ist. */
enum class MaskTool(val label: String) {
    MOVE("Bewegen"),
    BRUSH("Pinsel"),
    ERASER("Radierer"),
}

enum class MaskTab(val label: String) {
    SHAPE("Form"),
    EDGE("Kante"),
    BRUSH("Pinsel"),
}

class MaskActions(
    val onAdd: (MaskShape) -> Unit = {},
    val onSelect: (String) -> Unit = {},
    /** Maske so ändern, wie sie am Abspielkopf aussieht ([coalesce] fasst Zug-Schritte zusammen). */
    val onEdit: (maskId: String, coalesce: String?, change: (ClipMask) -> ClipMask) -> Unit = { _, _, _ -> },
    val onToggleKeyframe: (maskId: String, property: AnimProperty) -> Unit = { _, _ -> },
    val onDuplicate: (String) -> Unit = {},
    val onDelete: (String) -> Unit = {},
    val onMove: (maskId: String, delta: Int) -> Unit = { _, _ -> },
    val onInsertPoint: (String) -> Unit = {},
    val onRemovePoint: (String) -> Unit = {},
    val onTogglePointSmooth: (String) -> Unit = {},
    val onResetShape: (String) -> Unit = {},
    val onSelectPoint: (Int?) -> Unit = {},
    val onTool: (MaskTool) -> Unit = {},
    val onTab: (MaskTab) -> Unit = {},
    val onBrushRadius: (Float) -> Unit = {},
    val onStroke: (maskId: String, points: List<Float>, radius: Float, erase: Boolean) -> Unit = { _, _, _, _ -> },
    val onUndoStroke: (String) -> Unit = {},
    val onClearStrokes: (String) -> Unit = {},
    /** Verdeckungsmaske (Vordergrund für gekoppelte Elemente). */
    val onOccluder: (maskId: String, occluder: Boolean) -> Unit = { _, _ -> },
    /** Maske folgt einem Tracking des Clips (null = nicht). */
    val onTrack: (maskId: String, trackId: String?) -> Unit = { _, _ -> },
    val onSeekAnchor: (String) -> Unit = {},
    /** Vorschau (Auge): Ergebnis ansehen bzw. zurück zur Bearbeitung. */
    val onTogglePreview: () -> Unit = {},
    /** Häkchen: Maske übernehmen. */
    val onConfirm: () -> Unit = {},
    /** Abbrechen: Entwurf verwerfen, bestätigte Maske bleibt. */
    val onCancel: () -> Unit = {},
    /** Rückfrage beim Verlassen: weiter bearbeiten, verwerfen, übernehmen. */
    val onLeaveContinue: () -> Unit = {},
    val onLeaveDiscard: () -> Unit = {},
    val onLeaveApply: () -> Unit = {},
)

private fun shapeIcon(shape: MaskShape): ImageVector = when (shape) {
    MaskShape.RECTANGLE -> Icons.Rounded.Crop169
    MaskShape.SQUARE -> Icons.Rounded.CropSquare
    MaskShape.CIRCLE -> Icons.Rounded.Lens
    MaskShape.ELLIPSE -> Icons.Rounded.PanoramaFishEye
    MaskShape.FREEHAND -> Icons.Rounded.Gesture
}

private fun pct(v: Float) = String.format(Locale.GERMANY, "%.0f %%", v)
private fun signedPct(v: Float) = String.format(Locale.GERMANY, "%+.0f %%", if (abs(v) < 0.5f) 0f else v).replace('-', '−')

// region Bedienfeld

/**
 * Bedienfeld „Maske“: Masken des ausgewählten Clips anlegen und wählen, Form (Lage, Größe,
 * Drehung, Verzerrung, Kontrollpunkte), Kante (weiche Kante, Härte, Deckkraft, Umkehren, Modus)
 * und Pinsel (Freihand). Animierbare Werte haben eine Keyframe-Raute.
 */
@Composable
fun MaskPanel(project: Project, state: EditorUiState, playback: PlaybackState, actions: EditorActions, modifier: Modifier = Modifier) {
    val mask = actions.mask
    val clip = state.maskClip
    Column(modifier.testTag("mask_panel")) {
        if (clip == null) {
            Text(
                "Wähle in der Timeline einen Video- oder Bildclip aus – dann kannst du ihn hier maskieren.",
                style = MaterialTheme.typography.bodySmall,
                color = VeColors.TextSecondary,
                modifier = Modifier.padding(14.dp).testTag("mask_hint"),
            )
            return@Column
        }
        MaskEditBar(state, mask)
        // Neue Maske
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MaskShape.entries.forEach { shape ->
                ActionChip(shapeIcon(shape), shape.label, "mask_add_${shape.name.lowercase(Locale.ROOT)}") { mask.onAdd(shape) }
            }
        }
        val masks = clip.look.masks
        val selected = state.selectedMask
        if (masks.isEmpty() || selected == null) {
            Text(
                "Tippe auf eine Form, um „${clip.name}“ zu maskieren. Formen bearbeitest du direkt in der Vorschau, mit „Freihand“ malst du die Maske.",
                style = MaterialTheme.typography.labelSmall,
                color = VeColors.TextTertiary,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            )
            return@Column
        }
        // Masken des Clips + Aktionen der gewählten
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                masks.forEach { m ->
                    PillTab(
                        (if (m.enabled) "" else "○ ") + m.name + if (m.mode != MaskMode.ADD) " (${m.mode.label})" else "",
                        m.id == selected.id,
                        "mask_chip_${m.id}",
                    ) { mask.onSelect(m.id) }
                }
            }
            IconAction(Icons.Rounded.ContentCopy, "Maske duplizieren", "mask_duplicate") { mask.onDuplicate(selected.id) }
            IconAction(Icons.Rounded.Delete, "Maske löschen", "mask_delete") { mask.onDelete(selected.id) }
        }
        val at = playback.positionUs.coerceIn(clip.startUs, max(clip.startUs, clip.endUs - 1))
        val current = clip.maskAt(selected, clip.sourceAt(at))
        val tabs = if (selected.shape.isFreehand) MaskTab.entries else listOf(MaskTab.SHAPE, MaskTab.EDGE)
        val tab = if (state.maskTab in tabs) state.maskTab else MaskTab.SHAPE
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            tabs.forEach { t -> PillTab(t.label, t == tab, "mask_tab_${t.name.lowercase(Locale.ROOT)}") { mask.onTab(t) } }
            Spacer(Modifier.weight(1f))
            Text(current.displayShape.label, style = MaterialTheme.typography.labelSmall, color = VeColors.TextTertiary, modifier = Modifier.testTag("mask_shape_label"))
        }
        val scroll = androidx.compose.runtime.key(tab, selected.id) { rememberScrollState() }
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(scroll).padding(horizontal = 10.dp, vertical = 4.dp),
        ) {
            when (tab) {
                MaskTab.SHAPE -> ShapeControls(clip, current, state, playback.positionUs, mask)
                MaskTab.EDGE -> EdgeControls(clip, current, playback.positionUs, mask)
                MaskTab.BRUSH -> BrushControls(current, state, mask)
            }
        }
    }
}

/** Für Gerätetests: offene Maskenbearbeitung (Entwurf, Vorschau) an der Kopfzeile des Bedienfelds. */
val MaskEditKey = SemanticsPropertyKey<MaskEditState?>("MaskEdit")

/**
 * Kopfzeile der Maskenbearbeitung: **Vorschau** (Auge, schaltet zwischen Bearbeitung und Ergebnis),
 * Stand des Entwurfs, **Abbrechen** (✕) und **Übernehmen** (Häkchen). Vorschau zeigt nur an,
 * erst das Häkchen wendet die Maske auf den Clip an.
 */
@Composable
private fun MaskEditBar(state: EditorUiState, mask: MaskActions) {
    val edit = state.maskEdit
    val preview = edit?.preview == true
    val dirty = edit?.dirty == true
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 8.dp, end = 8.dp, top = 6.dp, bottom = 2.dp)
            .semantics { set(MaskEditKey, edit) }
            .testTag("mask_edit_bar"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val tint by animateColorAsState(if (preview) VeColors.Accent else VeColors.TextSecondary, label = "maskPreviewTint")
        val fill by animateColorAsState(if (preview) VeColors.Accent.copy(alpha = 0.22f) else VeColors.SurfaceHigh, label = "maskPreviewFill")
        Row(
            Modifier
                .height(36.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(fill)
                .border(1.dp, if (preview) VeColors.Accent else Color.Transparent, RoundedCornerShape(18.dp))
                .toggleable(value = preview, role = Role.Switch, onValueChange = { mask.onTogglePreview() })
                .semantics { contentDescription = "Maskenvorschau"; stateDescription = if (preview) "Vorschau an" else "Vorschau aus" }
                .padding(horizontal = 12.dp)
                .testTag("mask_preview"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(if (preview) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Vorschau", style = MaterialTheme.typography.labelMedium, color = if (preview) VeColors.Accent else VeColors.TextPrimary)
        }
        Text(
            when {
                dirty -> "Entwurf · noch nicht übernommen"
                preview -> "Ergebnis"
                else -> "Originalbild"
            },
            style = MaterialTheme.typography.labelSmall,
            color = if (dirty) VeColors.Accent else VeColors.TextTertiary,
            maxLines = 1,
            modifier = Modifier.weight(1f).padding(horizontal = 10.dp).testTag("mask_draft_status"),
        )
        IconAction(Icons.Rounded.Close, "Maskenbearbeitung abbrechen", "mask_cancel") { mask.onCancel() }
        Spacer(Modifier.width(6.dp))
        Box(
            Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(VeColors.Accent)
                .clickable(onClick = mask.onConfirm)
                .semantics { contentDescription = "Maske übernehmen" }
                .testTag("mask_confirm"),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
        }
    }
}

/** Rückfrage beim Verlassen der Maskenbearbeitung mit unbestätigten Änderungen. */
@Composable
fun MaskLeaveDialog(state: EditorUiState, mask: MaskActions) {
    val edit = state.maskEdit ?: return
    if (!edit.confirmLeave) return
    val name = state.project?.timeline?.findClip(edit.clipId)?.name
    AlertDialog(
        onDismissRequest = mask.onLeaveContinue,
        modifier = Modifier.testTag("mask_leave_dialog"),
        title = { Text("Maske nicht übernommen") },
        text = {
            Text(
                (if (name != null) "Die Änderungen an der Maske von „$name“" else "Die Änderungen an der Maske") +
                    " sind noch nicht übernommen. Verwerfen lässt die bisherige Maske unverändert.",
            )
        },
        confirmButton = {
            Row {
                TextButton(onClick = mask.onLeaveDiscard, modifier = Modifier.testTag("mask_leave_discard")) { Text("Verwerfen") }
                TextButton(onClick = mask.onLeaveApply, modifier = Modifier.testTag("mask_leave_apply")) { Text("Übernehmen") }
            }
        },
        dismissButton = {
            TextButton(onClick = mask.onLeaveContinue, modifier = Modifier.testTag("mask_leave_continue")) { Text("Weiter bearbeiten") }
        },
    )
}

@Composable
private fun IconAction(icon: ImageVector, description: String, tag: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(36.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .semantics { contentDescription = description }
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = VeColors.TextSecondary, modifier = Modifier.size(20.dp))
    }
}

/** Keyframe-Raute: gesetzt (hier ein Keyframe), animiert (anderswo Keyframes) oder aus. */
@Composable
private fun KeyDiamond(clip: Clip, maskId: String, property: AnimProperty, positionUs: Long, mask: MaskActions, tagSuffix: String = "") {
    val target = AnimTarget.mask(property, maskId)
    val keyed = KeyframeEdits.keyAt(clip, target, positionUs, 20_000L) != null
    val animated = clip.isAnimated(target)
    Box(
        Modifier
            .size(32.dp)
            .clip(CircleShape)
            .clickable { mask.onToggleKeyframe(maskId, property) }
            .semantics { contentDescription = "Keyframe Maske ${property.label}"; stateDescription = if (keyed) "gesetzt" else if (animated) "animiert" else "aus" }
            .testTag("mask_kf_${property.key}$tagSuffix"),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Rounded.Diamond, contentDescription = null, tint = if (keyed) VeColors.Accent else if (animated) VeColors.TextSecondary else VeColors.TextTertiary.copy(alpha = 0.5f), modifier = Modifier.size(16.dp))
    }
}

@Composable
private fun KeyedSlider(
    label: String,
    value: Float,
    min: Float,
    max: Float,
    default: Float,
    text: String,
    description: String,
    key: (@Composable () -> Unit)?,
    onChange: (Float) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        LookSlider(label, value, min, max, default, text, description, modifier = Modifier.weight(1f), labelWidth = 84.dp, onChange = onChange)
        if (key != null) key() else Spacer(Modifier.width(32.dp))
    }
}

@Composable
private fun ShapeControls(clip: Clip, m: ClipMask, state: EditorUiState, positionUs: Long, mask: MaskActions) {
    val id = m.id
    Text(
        if (m.shape.isFreehand) {
            "Mit „Bewegen“ verschiebst du die gemalte Maske in der Vorschau, zwei Finger ändern Größe und Drehung."
        } else {
            "In der Vorschau: Fläche ziehen verschiebt, Punkte ziehen formt (z. B. Rechteck → Viereck), Seitengriffe ändern Breite/Höhe, Ecken die Größe, der runde Griff dreht. Zwei Finger: Größe und Drehung."
        },
        style = MaterialTheme.typography.labelSmall,
        color = VeColors.TextTertiary,
    )
    // Eine Eigenschaft, mehrere Regler: jede Raute schaltet denselben Keyframe (eigene Kennung je Zeile)
    fun pos(suffix: String): @Composable () -> Unit = { KeyDiamond(clip, id, AnimProperty.MASK_POSITION, positionUs, mask, suffix) }
    fun size(suffix: String): @Composable () -> Unit = { KeyDiamond(clip, id, AnimProperty.MASK_SIZE, positionUs, mask, suffix) }
    KeyedSlider("Position X", m.centerX * 100f, -150f, 150f, 0f, signedPct(m.centerX * 100f), "Maske Position X", pos("")) { v -> mask.onEdit(id, "x") { it.copy(centerX = v / 100f) } }
    KeyedSlider("Position Y", m.centerY * 100f, -100f, 100f, 0f, signedPct(m.centerY * 100f), "Maske Position Y", pos("_y")) { v -> mask.onEdit(id, "y") { it.copy(centerY = v / 100f) } }
    KeyedSlider("Größe", m.width * 100f, 2f, 400f, m.width * 100f, pct(m.width * 100f), "Maske Größe", size("")) { v ->
        mask.onEdit(id, "scale") { it.copy(width = v / 100f, height = it.height * (v / 100f) / it.width) }
    }
    KeyedSlider("Breite", m.width * 100f, 1f, 400f, m.width * 100f, pct(m.width * 100f), "Maske Breite", size("_w")) { v -> mask.onEdit(id, "w") { it.copy(width = v / 100f) } }
    KeyedSlider("Höhe", m.height * 100f, 1f, 400f, m.height * 100f, pct(m.height * 100f), "Maske Höhe", size("_h")) { v -> mask.onEdit(id, "h") { it.copy(height = v / 100f) } }
    KeyedSlider("Drehung", m.rotation, -180f, 180f, 0f, "${m.rotation.roundToInt()}°", "Maske Drehung", { KeyDiamond(clip, id, AnimProperty.MASK_ROTATION, positionUs, mask) }) { v ->
        mask.onEdit(id, "rot") { it.copy(rotation = v) }
    }
    KeyedSlider("Verzerrung H", m.skewX * 100f, -100f, 100f, 0f, signedPct(m.skewX * 100f), "Maske Verzerrung horizontal", null) { v -> mask.onEdit(id, "skx") { it.copy(skewX = v / 100f) } }
    KeyedSlider("Verzerrung V", m.skewY * 100f, -100f, 100f, 0f, signedPct(m.skewY * 100f), "Maske Verzerrung vertikal", null) { v -> mask.onEdit(id, "sky") { it.copy(skewY = v / 100f) } }
    if (!m.shape.isFreehand) {
        val point = state.selectedMaskPoint?.takeIf { it in m.points.indices }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
            Text(
                "Kontrollpunkte: ${m.points.size}" + (point?.let { " · Punkt ${it + 1} gewählt (${if (m.points[it].smooth) "rund" else "Ecke"})" } ?: " · Punkt in der Vorschau antippen"),
                style = MaterialTheme.typography.labelSmall,
                color = VeColors.TextSecondary,
                modifier = Modifier.weight(1f).testTag("mask_points_info"),
            )
            Text("Form-Keyframe", style = MaterialTheme.typography.labelSmall, color = VeColors.TextSecondary)
            KeyDiamond(clip, id, AnimProperty.MASK_SHAPE, positionUs, mask)
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ActionChip(Icons.Rounded.Add, "Punkt einfügen", "mask_point_add") { mask.onInsertPoint(id) }
            ActionChip(Icons.Rounded.Remove, "Punkt löschen", "mask_point_remove") { mask.onRemovePoint(id) }
            ActionChip(Icons.Rounded.CheckBoxOutlineBlank, "Ecke / rund", "mask_point_smooth") { mask.onTogglePointSmooth(id) }
            ActionChip(Icons.Rounded.Refresh, "Form zurücksetzen", "mask_shape_reset") { mask.onResetShape(id) }
        }
    }
}

@Composable
private fun EdgeControls(clip: Clip, m: ClipMask, positionUs: Long, mask: MaskActions) {
    val id = m.id
    // Übergangsbreite in % der Bildhöhe des Clips (0,5 Bildhöhen = 100 %)
    KeyedSlider("Weiche Kante", m.feather * 200f, 0f, 100f, 0f, pct(m.feather * 200f), "Maske weiche Kante", { KeyDiamond(clip, id, AnimProperty.MASK_FEATHER, positionUs, mask) }) { v ->
        mask.onEdit(id, "feather") { it.copy(feather = v / 200f) }
    }
    KeyedSlider("Kantenhärte", m.hardness * 100f, 0f, 100f, 0f, pct(m.hardness * 100f), "Maske Kantenhärte", null) { v -> mask.onEdit(id, "hard") { it.copy(hardness = v / 100f) } }
    Text(
        "Weiche Kante = Breite des Übergangs. Kantenhärte = wie steil er darin verläuft: 0 % fließend, 100 % scharf an der Formkante.",
        style = MaterialTheme.typography.labelSmall,
        color = VeColors.TextTertiary,
        modifier = Modifier.padding(bottom = 4.dp),
    )
    KeyedSlider("Deckkraft", m.opacity * 100f, 0f, 100f, 100f, pct(m.opacity * 100f), "Maske Deckkraft", null) { v -> mask.onEdit(id, "opacity") { it.copy(opacity = v / 100f) } }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Umkehren", style = MaterialTheme.typography.labelMedium, color = VeColors.TextSecondary, modifier = Modifier.weight(1f))
        Switch(checked = m.inverted, onCheckedChange = { on -> mask.onEdit(id, null) { it.copy(inverted = on) } }, modifier = Modifier.testTag("mask_invert"))
        Spacer(Modifier.width(12.dp))
        Text("Aktiv", style = MaterialTheme.typography.labelMedium, color = VeColors.TextSecondary)
        Switch(checked = m.enabled, onCheckedChange = { on -> mask.onEdit(id, null) { it.copy(enabled = on) } }, modifier = Modifier.padding(start = 6.dp).testTag("mask_enabled"))
    }
    Text("Mit den Masken davor", style = MaterialTheme.typography.labelSmall, color = VeColors.TextTertiary)
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
        MaskMode.entries.forEach { mode ->
            PillTab(mode.label, m.mode == mode, "mask_mode_${mode.name.lowercase(Locale.ROOT)}") { mask.onEdit(id, null) { it.copy(mode = mode) } }
        }
        IconAction(Icons.Rounded.ArrowUpward, "Maske nach vorn", "mask_up") { mask.onMove(id, -1) }
        IconAction(Icons.Rounded.ArrowDownward, "Maske nach hinten", "mask_down") { mask.onMove(id, 1) }
    }
    // Räumliche Effekte mit Motion Tracking
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Verdeckungsmaske (Vordergrund)", style = MaterialTheme.typography.labelMedium, color = VeColors.TextSecondary)
            Text("Verdeckt gekoppelte Texte/Grafiken statt den Clip auszuschneiden", style = MaterialTheme.typography.labelSmall, color = VeColors.TextTertiary)
        }
        Switch(checked = m.occluder, onCheckedChange = { on -> mask.onOccluder(id, on) }, modifier = Modifier.testTag("mask_occluder"))
    }
    if (clip.motionTracks.isNotEmpty()) {
        Text("Folgt Tracking", style = MaterialTheme.typography.labelSmall, color = VeColors.TextTertiary)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
            PillTab("Nein", m.trackId == null, "mask_track_none") { mask.onTrack(id, null) }
            clip.motionTracks.forEach { t -> PillTab(t.name, m.trackId == t.id, "mask_track_${t.id}") { mask.onTrack(id, t.id) } }
        }
        if (m.trackId != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Form am Ankerbild bearbeiten – dazwischen folgt sie der Fläche.",
                    style = MaterialTheme.typography.labelSmall,
                    color = VeColors.TextTertiary,
                    modifier = Modifier.weight(1f),
                )
                PillTab("Zum Ankerbild", false, "mask_track_anchor") { mask.onSeekAnchor(id) }
            }
        }
    }
}

@Composable
private fun BrushControls(m: ClipMask, state: EditorUiState, mask: MaskActions) {
    val id = m.id
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        MaskTool.entries.forEach { tool ->
            val icon = when (tool) {
                MaskTool.MOVE -> Icons.Rounded.OpenWith
                MaskTool.BRUSH -> Icons.Rounded.Brush
                MaskTool.ERASER -> Icons.Rounded.AutoFixOff
            }
            ToolPill(icon, tool.label, state.maskTool == tool, "mask_tool_${tool.name.lowercase(Locale.ROOT)}") { mask.onTool(tool) }
        }
    }
    // Pinselgröße als Durchmesser in % der Clip-Bildhöhe
    LookSlider(
        "Pinselgröße", state.brushRadius * 200f, ClipMask.MIN_BRUSH * 200f, 50f, 8f, pct(state.brushRadius * 200f), "Pinselgröße", labelWidth = 84.dp,
    ) { v -> mask.onBrushRadius(v / 200f) }
    Text(
        "${m.strokes.size} Pinselstriche (${m.strokes.count { it.erase }} radiert). Malen und Radieren direkt in der Vorschau; die weiche Kante gilt für die ganze Maske.",
        style = MaterialTheme.typography.labelSmall,
        color = VeColors.TextTertiary,
        modifier = Modifier.padding(vertical = 4.dp).testTag("mask_stroke_info"),
    )
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        ActionChip(Icons.AutoMirrored.Rounded.Undo, "Letzten Strich zurück", "mask_stroke_undo") { mask.onUndoStroke(id) }
        ActionChip(Icons.Rounded.DeleteSweep, "Alles löschen", "mask_stroke_clear") { mask.onClearStrokes(id) }
    }
}

@Composable
private fun ToolPill(icon: ImageVector, label: String, selected: Boolean, tag: String, onClick: () -> Unit) {
    Row(
        Modifier
            .padding(end = 6.dp, top = 2.dp, bottom = 2.dp)
            .height(34.dp)
            .clip(RoundedCornerShape(17.dp))
            .background(if (selected) VeColors.Accent.copy(alpha = 0.22f) else VeColors.SurfaceHigh)
            .clickable(onClick = onClick)
            .semantics { this.selected = selected }
            .padding(horizontal = 12.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = if (selected) VeColors.Accent else VeColors.TextSecondary, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = VeColors.TextPrimary)
    }
}

// endregion

// region Vorschau

/**
 * Abbildung Ebene des Clips (Einheit = Bildhöhe des Clips, y nach unten) ↔ Bildschirmpunkte der
 * Vorschau – dieselbe Einpassung, Lage, Größe und Drehung wie im GPU-Compositor.
 */
internal class MaskMapping(width: Float, height: Float, sourceAspect: Float, t: ClipTransform) {
    private val unit = min(height, width / sourceAspect) * t.scale
    private val angle = Math.toRadians(t.rotation.toDouble())
    private val c = cos(angle).toFloat()
    private val s = sin(angle).toFloat()
    val center = Offset(width * (0.5f + t.positionX), height * (0.5f - t.positionY))

    fun toScreen(x: Float, y: Float): Offset {
        val px = x * unit
        val py = y * unit
        return Offset(center.x + px * c - py * s, center.y + px * s + py * c)
    }

    fun toLayer(p: Offset): Offset {
        val dx = p.x - center.x
        val dy = p.y - center.y
        return Offset((dx * c + dy * s) / unit, (-dx * s + dy * c) / unit)
    }

    /** Bildschirm-Verschiebung → Verschiebung in der Ebene. */
    fun vectorToLayer(v: Offset): Offset = Offset((v.x * c + v.y * s) / unit, (-v.x * s + v.y * c) / unit)

    /** Länge in der Ebene → Pixel. */
    fun pixels(length: Float) = length * unit
}

/** Griffe der gewählten Maske in der Vorschau. */
private sealed class MaskHandle {
    data class Point(val index: Int) : MaskHandle()
    data class Edge(val side: Int) : MaskHandle() // 0 oben, 1 rechts, 2 unten, 3 links
    data class Corner(val index: Int) : MaskHandle() // wie MaskGeometry.box
    data object Rotate : MaskHandle()
    data object Body : MaskHandle()
}

private val EDGE_LOCAL = listOf(0f to -0.5f, 0.5f to 0f, 0f to 0.5f, -0.5f to 0f)
private val CORNER_LOCAL = listOf(-0.5f to -0.5f, 0.5f to -0.5f, 0.5f to 0.5f, -0.5f to 0.5f)

private fun MaskMapping.local(m: ClipMask, x: Float, y: Float): Offset = MaskGeometry.toLayer(m, x, y).let { toScreen(it[0], it[1]) }

private fun MaskMapping.rotateHandle(m: ClipMask, distance: Float): Offset {
    val top = local(m, 0f, -0.5f)
    val mid = local(m, 0f, 0f)
    val d = top - mid
    val len = hypot(d.x, d.y)
    val dir = if (len < 1f) Offset(0f, -1f) else Offset(d.x / len, d.y / len)
    return top + dir * distance
}

/**
 * Über der Vorschau (Kategorie „Maske“): Umrisse aller Masken des Clips, Griffe der gewählten.
 * Ein Finger verschiebt Fläche, Punkte und Griffe, zwei Finger ändern Größe und Drehung; bei
 * Freihandmasken malen bzw. radieren Pinsel und Radierer direkt ins Bild.
 *
 * Bei offener Maskenbearbeitung zeigt das Bild darunter den Clip unverändert und vollständig
 * (eingepasst, ohne Lage, Größe und Drehung des Clips); die Masken liegen als Umriss und
 * halbtransparente Abdunklung der ausgeblendeten Bereiche darüber. In der **Vorschau** ist das Bild
 * das echte Ergebnis – dann ohne Umrisse und ohne Bearbeitung per Finger.
 */
@Composable
fun BoxScope.MaskOverlay(project: Project, state: EditorUiState, playback: PlaybackState, actions: EditorActions) {
    if (state.panelCategory != ToolCategory.MASK) return
    val clip = state.maskClip ?: return
    val position = playback.positionUs
    if (position < clip.startUs || position >= clip.endUs) return
    val edit = state.maskEdit
    if (edit?.preview != true) MaskEditLayer(project, state, actions, clip, position, edit)
    // An fester Stelle, damit der Wechsel Bearbeiten ↔ Vorschau überblendet
    if (edit != null) MaskModeBadge(preview = edit.preview)
}

/** Umrisse, Griffe, Abdunklung und Gesten der Maskenbearbeitung (nicht in der Vorschau). */
@Composable
private fun BoxScope.MaskEditLayer(project: Project, state: EditorUiState, actions: EditorActions, clip: Clip, position: Long, edit: MaskEditState?) {
    val look = clip.lookAt(clip.sourceAt(position))
    // Bearbeitung: Die Vorschau zeigt das Originalbild eingepasst (siehe MaskDrafts.editView)
    val layerTransform = if (edit != null) ClipTransform() else look.transform
    val masks = look.masks
    val selectedId = state.selectedMask?.id
    val selected = masks.firstOrNull { it.id == selectedId }
    val aspect = project.asset(clip.assetId)?.aspectRatio ?: project.settings.resolution.aspectRatio
    val density = LocalDensity.current
    val hitRadius = with(density) { 24.dp.toPx() }
    val minHitRadius = with(density) { 10.dp.toPx() }
    val handleOffset = with(density) { MASK_HANDLE_OFFSET_DP.dp.toPx() }
    val rotateDistance = with(density) { 46.dp.toPx() }
    val slop = LocalViewConfiguration.current.touchSlop
    val mask = actions.mask
    val brushing = selected?.shape?.isFreehand == true && state.maskTool != MaskTool.MOVE
    var live by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var cursor by remember { mutableStateOf<Offset?>(null) }
    var dragId by remember { mutableStateOf(0) }
    // In der Geste immer die aktuellen Werte
    val currentMasks by rememberUpdatedState(masks)
    val currentSelected by rememberUpdatedState(selected)
    val currentTransform by rememberUpdatedState(layerTransform)
    val currentTool by rememberUpdatedState(state.maskTool)
    val currentRadius by rememberUpdatedState(state.brushRadius)
    val currentPoint by rememberUpdatedState(state.selectedMaskPoint)

    Box(
        Modifier
            .matchParentSize()
            .testTag("mask_overlay")
            .semantics { contentDescription = "Maskenbearbeitung"; stateDescription = selected?.let { "${it.name}, ${if (brushing) currentTool.label else "Form"}" } ?: "keine Maske" }
            .pointerInput(clip.id, aspect) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val map = MaskMapping(size.width.toFloat(), size.height.toFloat(), aspect, currentTransform)
                    val m0 = currentSelected
                    val freehandTool = m0?.shape?.isFreehand == true && currentTool != MaskTool.MOVE
                    if (m0 != null && freehandTool) {
                        // Pinsel / Radierer: Strich in Ebenen-Koordinaten sammeln
                        val radius = currentRadius
                        val minStep = max(1.5f, map.pixels(radius) * 0.25f)
                        val screen = mutableListOf(down.position)
                        val layer = mutableListOf<Float>()
                        map.toLayer(down.position).let { layer += it.x; layer += it.y }
                        live = screen.toList()
                        cursor = down.position
                        var cancelled = false
                        while (true) {
                            val event = awaitPointerEvent()
                            if (event.changes.count { it.pressed } > 1) cancelled = true
                            val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.first()
                            if (!change.pressed) break
                            val p = change.position
                            cursor = p
                            if ((p - screen.last()).getDistance() >= minStep) {
                                screen += p
                                map.toLayer(p).let { layer += it.x; layer += it.y }
                                live = screen.toList()
                            }
                            event.changes.forEach { it.consume() }
                        }
                        live = emptyList()
                        cursor = null
                        if (!cancelled) mask.onStroke(m0.id, layer, radius, currentTool == MaskTool.ERASER)
                        return@awaitEachGesture
                    }
                    // Form bearbeiten
                    // Kleine Masken (z. B. im Querformat): Griffe dürfen die Fläche nicht überdecken
                    val handle: MaskHandle? = m0?.let { m ->
                        val box = MaskGeometry.box(m).map { map.toScreen(it[0], it[1]) }
                        val side = min((box[1] - box[0]).getDistance(), (box[3] - box[0]).getDistance())
                        hit(m, map, down.position, (side * 0.22f).coerceIn(minHitRadius, hitRadius), rotateDistance, handleOffset)
                    }
                    val id = ++dragId
                    var moved = false
                    var multi = false
                    var zoom = 1f
                    var turn = 0f
                    var pan = Offset.Zero
                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.count { it.pressed }
                        if (pressed == 0) break
                        if (m0 == null) continue
                        if (pressed >= 2) {
                            multi = true
                            moved = true
                            zoom *= event.calculateZoom()
                            turn += event.calculateRotation()
                            pan += event.calculatePan()
                            val d = map.vectorToLayer(pan)
                            mask.onEdit(m0.id, "pinch$id") {
                                m0.copy(centerX = m0.centerX + d.x, centerY = m0.centerY + d.y, width = m0.width * zoom, height = m0.height * zoom, rotation = normalize(m0.rotation + turn))
                            }
                            event.changes.forEach { it.consume() }
                            continue
                        }
                        if (multi) continue
                        val change = event.changes.firstOrNull { it.id == down.id } ?: continue
                        val total = change.position - down.position
                        if (!moved && total.getDistance() < slop) continue
                        moved = true
                        change.consume()
                        val next = drag(m0, handle ?: continue, map, down.position, change.position) ?: continue
                        mask.onEdit(m0.id, "drag$id") { next }
                    }
                    if (!moved) {
                        // Antippen: Punkt wählen, andere Maske wählen oder Auswahl lösen
                        when {
                            handle is MaskHandle.Point -> mask.onSelectPoint(handle.index)
                            handle != null -> Unit
                            else -> {
                                val p = map.toLayer(down.position)
                                val other = currentMasks.lastOrNull { it.id != m0?.id && MaskGeometry.inside(it, p.x, p.y) }
                                if (other != null) mask.onSelect(other.id) else if (currentPoint != null) mask.onSelectPoint(null)
                            }
                        }
                    }
                }
            },
    ) {
        Canvas(Modifier.matchParentSize()) {
            val map = MaskMapping(size.width, size.height, aspect, layerTransform)
            // Halbtransparente Überlagerung: was die Masken ausblenden, wird abgedunkelt
            if (edit != null) drawMaskCoverage(masks, map, aspect)
            for (m in masks) {
                val isSelected = m.id == selectedId
                drawMaskOutline(m, map, isSelected)
            }
            if (selected != null && !brushing) drawHandles(selected, map, state.selectedMaskPoint, rotateDistance)
            if (live.size >= 1 && selected != null) {
                val r = map.pixels(state.brushRadius)
                val color = if (state.maskTool == MaskTool.ERASER) Color(0xFF3A86FF) else Color(0xFFE63946)
                if (live.size == 1) {
                    drawCircle(color.copy(alpha = 0.45f), r, live[0])
                } else {
                    val path = Path().apply {
                        moveTo(live[0].x, live[0].y)
                        for (i in 1 until live.size) lineTo(live[i].x, live[i].y)
                    }
                    drawPath(path, color.copy(alpha = 0.45f), style = Stroke(width = r * 2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
            }
            cursor?.let { c ->
                drawCircle(Color.White, map.pixels(state.brushRadius), c, style = Stroke(width = 1.5.dp.toPx()))
            }
        }
    }
}

/** Kleine Anzeige unten links im Bild (oben links steht die Ebenen-Info): Bearbeitung (Originalbild) oder Vorschau (Ergebnis); blendet beim Umschalten über. */
@Composable
private fun BoxScope.MaskModeBadge(preview: Boolean) {
    Crossfade(
        targetState = preview,
        animationSpec = tween(220),
        label = "maskMode",
        modifier = Modifier
            .align(Alignment.BottomStart)
            .padding(8.dp)
            .semantics { contentDescription = "Maskenmodus"; stateDescription = if (preview) "Vorschau" else "Bearbeiten" }
            .testTag("mask_mode_badge"),
    ) { showing ->
        Row(
            Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(Color.Black.copy(alpha = 0.55f))
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                if (showing) Icons.Rounded.Visibility else Icons.Rounded.Gesture,
                contentDescription = null,
                tint = if (showing) VeColors.Accent else Color.White,
                modifier = Modifier.size(14.dp),
            )
            Spacer(Modifier.width(5.dp))
            Text(
                if (showing) "Vorschau" else "Bearbeiten",
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
            )
        }
    }
}

private fun normalize(deg: Float): Float {
    var d = deg % 360f
    if (d > 180f) d -= 360f
    if (d < -180f) d += 360f
    return d
}

/** Abstand der Seiten- und Eckgriffe außerhalb des Maskenfelds (damit sie Kontrollpunkte nicht verdecken). */
internal const val MASK_HANDLE_OFFSET_DP = 18f

/** Bildschirmlage eines Seiten- bzw. Eckgriffs: Feldpunkt, vom Mittelpunkt weg um [offset] nach außen. */
private fun MaskMapping.outerHandle(m: ClipMask, x: Float, y: Float, offset: Float): Offset {
    val p = local(m, x, y)
    val c = local(m, 0f, 0f)
    val d = p - c
    val len = d.getDistance()
    return if (len < 1f) p else p + d * (offset / len)
}

/** Griff unter dem Finger: der nächstgelegene innerhalb von [radius], sonst die Fläche (oder nichts). */
private fun hit(m: ClipMask, map: MaskMapping, p: Offset, radius: Float, rotateDistance: Float, handleOffset: Float): MaskHandle? {
    val candidates = ArrayList<Pair<MaskHandle, Offset>>()
    if (!m.shape.isFreehand) m.points.forEachIndexed { i, pt -> candidates += MaskHandle.Point(i) to map.local(m, pt.x, pt.y) }
    candidates += MaskHandle.Rotate to map.rotateHandle(m, rotateDistance)
    EDGE_LOCAL.forEachIndexed { i, (x, y) -> candidates += MaskHandle.Edge(i) to map.outerHandle(m, x, y, handleOffset) }
    CORNER_LOCAL.forEachIndexed { i, (x, y) -> candidates += MaskHandle.Corner(i) to map.outerHandle(m, x, y, handleOffset) }
    candidates.filter { (it.second - p).getDistance() <= radius }.minByOrNull { (it.second - p).getDistance() }?.let { return it.first }
    val l = map.toLayer(p)
    val local = MaskGeometry.toLocal(m, l.x, l.y)
    val inBox = local != null && abs(local[0]) <= 0.5f && abs(local[1]) <= 0.5f
    return if (inBox || MaskGeometry.inside(m, l.x, l.y)) MaskHandle.Body else null
}

/**
 * Neue Maske nach einem Zug von [from] nach [to] am Griff [handle], ausgehend von [m0]. Alles
 * relativ zum Aufsetzpunkt – nichts springt beim Anfassen.
 */
private fun drag(m0: ClipMask, handle: MaskHandle, map: MaskMapping, from: Offset, to: Offset): ClipMask? {
    val a = map.toLayer(from)
    val b = map.toLayer(to)
    val start = MaskGeometry.toLocal(m0, a.x, a.y) ?: return null
    val now = MaskGeometry.toLocal(m0, b.x, b.y) ?: return null
    fun ratio(n: Float, s: Float) = if (abs(s) < 1e-4f) 1f else max(0.02f, n / s)
    return when (handle) {
        MaskHandle.Body -> {
            val d = map.vectorToLayer(to - from)
            m0.copy(centerX = m0.centerX + d.x, centerY = m0.centerY + d.y)
        }
        is MaskHandle.Point -> m0.copy(
            points = m0.points.mapIndexed { i, p -> if (i == handle.index) p.copy(x = p.x + now[0] - start[0], y = p.y + now[1] - start[1]) else p },
        )
        is MaskHandle.Edge -> when (handle.side) {
            1, 3 -> m0.copy(width = m0.width * ratio(now[0], start[0]))
            else -> m0.copy(height = m0.height * ratio(now[1], start[1]))
        }
        is MaskHandle.Corner -> {
            val (cx, cy) = CORNER_LOCAL[handle.index]
            m0.copy(width = m0.width * ratio(now[0] * cx + now[1] * cy, start[0] * cx + start[1] * cy), height = m0.height * ratio(now[0] * cx + now[1] * cy, start[0] * cx + start[1] * cy))
        }
        MaskHandle.Rotate -> {
            val c = map.local(m0, 0f, 0f)
            val a0 = atan2(from.y - c.y, from.x - c.x)
            val a1 = atan2(to.y - c.y, to.x - c.x)
            m0.copy(rotation = normalize(m0.rotation + Math.toDegrees((a1 - a0).toDouble()).toFloat()))
        }
    }
}

/** Abdunklung der Bereiche, die die Masken ausblenden (Bearbeitung über dem Originalbild). */
private val MASK_DIM = Color(0xFF05070C).copy(alpha = 0.5f)

/** Umriss einer Formmaske als Pfad in Bildschirmpunkten (null bei Freihand oder ohne Punkte). */
private fun outlinePath(m: ClipMask, map: MaskMapping): Path? {
    if (m.shape.isFreehand) return null
    val o = MaskGeometry.outline(m)
    if (o.isEmpty()) return null
    val path = Path()
    val start = map.toScreen(o[0], o[1])
    path.moveTo(start.x, start.y)
    var i = 2
    while (i + 5 < o.size) {
        val a = map.toScreen(o[i], o[i + 1])
        val b = map.toScreen(o[i + 2], o[i + 3])
        val c = map.toScreen(o[i + 4], o[i + 5])
        path.cubicTo(a.x, a.y, b.x, b.y, c.x, c.y)
        i += 6
    }
    path.close()
    return path
}

/** Deckung einer Maske (weiß) zeichnen: Formfläche bzw. Pinselstriche, Radierer löscht. */
private fun DrawScope.drawMaskShape(m: ClipMask, map: MaskMapping) {
    outlinePath(m, map)?.let { drawPath(it, Color.White); return }
    for (s in MaskGeometry.strokesInLayer(m)) {
        val r = map.pixels(s.radius)
        val blend = if (s.erase) BlendMode.Clear else BlendMode.SrcOver
        if (s.pointCount < 1) continue
        if (s.pointCount == 1) {
            drawCircle(Color.White, r, map.toScreen(s.points[0], s.points[1]), blendMode = blend)
            continue
        }
        val path = Path()
        val first = map.toScreen(s.points[0], s.points[1])
        path.moveTo(first.x, first.y)
        var i = 2
        while (i + 1 < s.points.size) {
            val p = map.toScreen(s.points[i], s.points[i + 1])
            path.lineTo(p.x, p.y)
            i += 2
        }
        drawPath(path, Color.White, style = Stroke(width = r * 2f, cap = StrokeCap.Round, join = StrokeJoin.Round), blendMode = blend)
    }
}

/**
 * Halbtransparente Überlagerung der Maskenbearbeitung: Die Masken werden wie in der Bildberechnung
 * verrechnet (Reihenfolge, Hinzufügen/Abziehen/Schnittmenge, Umkehren, Deckkraft, Pinsel und
 * Radierer; Verdeckungsmasken schneiden den Clip nicht aus), und was danach ausgeblendet wäre, wird
 * über dem Originalbild abgedunkelt. Die weiche Kante zeigt erst die Vorschau.
 */
private fun DrawScope.drawMaskCoverage(masks: List<ClipMask>, map: MaskMapping, aspect: Float) {
    val active = masks.filter { it.enabled && !it.occluder }
    if (active.isEmpty()) return
    val half = aspect / 2f
    val frame = Path().apply {
        val corners = listOf(-half to -0.5f, half to -0.5f, half to 0.5f, -half to 0.5f).map { (x, y) -> map.toScreen(x, y) }
        moveTo(corners[0].x, corners[0].y)
        corners.drop(1).forEach { lineTo(it.x, it.y) }
        close()
    }
    val bounds = Rect(Offset.Zero, size)
    drawIntoCanvas { canvas ->
        // Sammelebene: weiß = sichtbar
        canvas.saveLayer(bounds, Paint())
        if (active.first().mode == MaskMode.SUBTRACT) drawPath(frame, Color.White)
        for (m in active) {
            val paint = Paint().apply {
                blendMode = when (m.mode) {
                    MaskMode.ADD -> BlendMode.SrcOver
                    MaskMode.SUBTRACT -> BlendMode.DstOut
                    MaskMode.INTERSECT -> BlendMode.DstIn
                }
                if (m.mode != MaskMode.INTERSECT) alpha = m.opacity.coerceIn(0f, 1f)
            }
            canvas.saveLayer(bounds, paint)
            if (m.inverted) {
                drawPath(frame, Color.White)
                canvas.saveLayer(bounds, Paint().apply { blendMode = BlendMode.DstOut })
                drawMaskShape(m, map)
                canvas.restore()
            } else {
                drawMaskShape(m, map)
            }
            canvas.restore()
        }
        // Nur wo keine Deckung ist, bleibt die Abdunklung stehen
        drawPath(frame, MASK_DIM, blendMode = BlendMode.SrcOut)
        canvas.restore()
    }
}

private fun DrawScope.drawMaskOutline(m: ClipMask, map: MaskMapping, selected: Boolean) {
    val accent = Color(0xFF4F8CFF)
    val color = if (selected) accent else Color.White.copy(alpha = 0.55f)
    val width = if (selected) 2.dp.toPx() else 1.dp.toPx()
    val dash = if (!m.enabled || m.mode == MaskMode.SUBTRACT || m.inverted) PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 5.dp.toPx())) else null
    if (m.shape.isFreehand) {
        // Rahmen um das Maskenfeld (die gemalte Fläche selbst zeigt das Bild)
        val box = MaskGeometry.box(m).map { map.toScreen(it[0], it[1]) }
        val path = Path().apply { moveTo(box[0].x, box[0].y); box.drop(1).forEach { lineTo(it.x, it.y) }; close() }
        drawPath(path, color.copy(alpha = if (selected) 0.8f else 0.4f), style = Stroke(width, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))))
        return
    }
    val path = outlinePath(m, map) ?: return
    // Dunkler Schatten für Sichtbarkeit auf hellem Bild
    drawPath(path, Color.Black.copy(alpha = 0.45f), style = Stroke(width + 2.dp.toPx(), pathEffect = dash))
    drawPath(path, color, style = Stroke(width, pathEffect = dash))
}

private fun DrawScope.drawHandles(m: ClipMask, map: MaskMapping, selectedPoint: Int?, rotateDistance: Float) {
    val offset = MASK_HANDLE_OFFSET_DP.dp.toPx()
    val accent = Color(0xFF4F8CFF)
    val r = 5.dp.toPx()
    // Feld: Seiten- und Eckgriffe
    val box = MaskGeometry.box(m).map { map.toScreen(it[0], it[1]) }
    val frame = Path().apply { moveTo(box[0].x, box[0].y); box.drop(1).forEach { lineTo(it.x, it.y) }; close() }
    drawPath(frame, Color.White.copy(alpha = 0.35f), style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 4.dp.toPx()))))
    CORNER_LOCAL.forEach { (x, y) ->
        val p = map.outerHandle(m, x, y, offset)
        drawRect(Color.White, topLeft = p - Offset(r, r), size = Size(2 * r, 2 * r))
        drawRect(accent, topLeft = p - Offset(r, r), size = Size(2 * r, 2 * r), style = Stroke(1.5.dp.toPx()))
    }
    EDGE_LOCAL.forEach { (x, y) ->
        val p = map.outerHandle(m, x, y, offset)
        drawRoundRect(accent, topLeft = p - Offset(r * 1.2f, r * 0.7f), size = Size(r * 2.4f, r * 1.4f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(r))
    }
    // Drehgriff
    val top = map.local(m, 0f, -0.5f)
    val rot = map.rotateHandle(m, rotateDistance)
    drawLine(Color.White.copy(alpha = 0.7f), top, rot, strokeWidth = 1.dp.toPx())
    drawCircle(Color.White, r * 1.3f, rot)
    drawCircle(accent, r * 1.3f, rot, style = Stroke(2.dp.toPx()))
    // Mittelpunkt
    val c = map.local(m, 0f, 0f)
    drawLine(Color.White, c - Offset(r * 1.5f, 0f), c + Offset(r * 1.5f, 0f), strokeWidth = 1.dp.toPx())
    drawLine(Color.White, c - Offset(0f, r * 1.5f), c + Offset(0f, r * 1.5f), strokeWidth = 1.dp.toPx())
    // Kontrollpunkte
    if (!m.shape.isFreehand) {
        m.points.forEachIndexed { i, pt ->
            val p = map.local(m, pt.x, pt.y)
            val chosen = i == selectedPoint
            drawCircle(Color.Black.copy(alpha = 0.5f), r * 1.6f, p)
            drawCircle(if (chosen) accent else Color.White, r * 1.3f, p)
            drawCircle(accent, r * 1.3f, p, style = Stroke(2.dp.toPx()))
            if (!pt.smooth) drawRect(if (chosen) Color.White else accent, topLeft = p - Offset(r * 0.45f, r * 0.45f), size = Size(r * 0.9f, r * 0.9f))
        }
    }
}

// endregion
