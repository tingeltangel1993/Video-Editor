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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tingeltangel.videoeditor.core.designsystem.VeColors
import com.tingeltangel.videoeditor.core.model.AudioEffect
import com.tingeltangel.videoeditor.core.model.AudioEffectEdits
import com.tingeltangel.videoeditor.core.model.BuiltInPresets
import com.tingeltangel.videoeditor.core.model.EffectParam
import com.tingeltangel.videoeditor.core.model.EffectPreset
import com.tingeltangel.videoeditor.core.model.EffectTargets
import com.tingeltangel.videoeditor.core.model.EffectType
import com.tingeltangel.videoeditor.core.model.EqBand
import com.tingeltangel.videoeditor.core.model.EqBandType
import com.tingeltangel.videoeditor.core.model.Equalizer
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.TrackType
import com.tingeltangel.videoeditor.engine.api.audio.fx.EqDesign
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

// region Kette

/** Name eines Effekts in seiner Kette („Reverb“, bei mehreren gleichen „Reverb 2“). */
fun effectName(chain: List<AudioEffect>, effect: AudioEffect): String {
    val same = chain.filter { it.type == effect.type }
    return if (same.size <= 1) effect.type.label else "${effect.type.label} ${same.indexOf(effect) + 1}"
}

private fun targetName(project: Project, target: String): String =
    if (target == EffectTargets.MASTER) "Master" else project.timeline.track(target)?.name ?: target

private val DynamicsTypes = setOf(EffectType.COMPRESSOR, EffectType.LIMITER, EffectType.NOISE_GATE, EffectType.NOISE_REDUCTION, EffectType.DE_ESSER)

/**
 * Effekte-Reiter: Ziel (Spur oder Master), die Kette in Signalreihenfolge (oben zuerst) mit
 * an/aus, Reihenfolge, Bearbeiten und Entfernen, sowie „Effekt hinzufügen“.
 */
@Composable
fun EffectChainPanel(project: Project, state: EditorUiState, actions: EditorActions, modifier: Modifier) {
    val target = state.resolvedEffectTarget ?: return
    val chain = AudioEffectEdits.chain(project.timeline, target).orEmpty()
    val targets = project.timeline.tracks.filter { it.type == TrackType.AUDIO }.map { it.id to it.name } + (EffectTargets.MASTER to "Master")
    val meters by LocalAudioFeeds.current.meters.collectAsState()
    Column(modifier.padding(horizontal = 8.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(34.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                targets.forEach { (id, name) ->
                    val selected = id == target
                    Box(
                        Modifier
                            .height(26.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (selected) VeColors.TrackAudioLabel.copy(alpha = 0.28f) else VeColors.SurfaceHigh)
                            .border(1.dp, if (selected) VeColors.TrackAudioLabel else Color.Transparent, RoundedCornerShape(6.dp))
                            .clickable { actions.onSelectEffectTarget(id) }
                            .semantics { contentDescription = "Effektziel $name" }
                            .padding(horizontal = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(name, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = if (selected) VeColors.TextPrimary else VeColors.TextSecondary)
                    }
                }
            }
            AddEffectButton { type -> actions.onAddEffect(target, type) }
        }
        Text(
            if (target == EffectTargets.MASTER) "Signalweg: Summe → Master-Fader → Effekte (oben zuerst) → Ausgangsschutz −0,3 dBFS"
            else "Signalweg: Clips → Effekte (oben zuerst) → Fader/Panorama → Master",
            style = MaterialTheme.typography.labelSmall,
            color = VeColors.TextTertiary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Column(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(top = 3.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (chain.isEmpty()) {
                Text("Keine Effekte – mit „+ Effekt“ hinzufügen.", style = MaterialTheme.typography.bodySmall, color = VeColors.TextTertiary, modifier = Modifier.padding(top = 8.dp))
            }
            chain.forEachIndexed { index, effect ->
                val name = effectName(chain, effect)
                val reduction = if (effect.type in DynamicsTypes && effect.enabled) meters.effectReduction(target, effect.id) else 0f
                EffectRow(
                    index = index,
                    count = chain.size,
                    name = name,
                    summary = effectSummary(effect),
                    effect = effect,
                    open = state.openEffectId == effect.id,
                    reductionDb = reduction,
                    onOpen = { actions.onOpenEffect(target, effect.id) },
                    onToggle = { actions.onToggleEffect(target, effect.id) },
                    onMove = { delta -> actions.onMoveEffect(target, effect.id, delta) },
                    onRemove = { actions.onRemoveEffect(target, effect.id) },
                )
            }
        }
    }
}

@Composable
private fun AddEffectButton(onAdd: (EffectType) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier
                .height(28.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(VeColors.Accent)
                .clickable { open = true }
                .semantics { contentDescription = "Effekt hinzufügen" }
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Add, contentDescription = null, tint = Color.Black, modifier = Modifier.size(16.dp))
            Text("Effekt", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = Color.Black)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            EffectType.entries.forEach { type ->
                DropdownMenuItem(
                    text = { Text(type.label) },
                    onClick = {
                        open = false
                        onAdd(type)
                    },
                    modifier = Modifier.semantics { contentDescription = "Neuer Effekt ${type.label}" },
                )
            }
        }
    }
}

@Composable
private fun EffectRow(
    index: Int,
    count: Int,
    name: String,
    summary: String,
    effect: AudioEffect,
    open: Boolean,
    reductionDb: Float,
    onOpen: () -> Unit,
    onToggle: () -> Unit,
    onMove: (Int) -> Unit,
    onRemove: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(40.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(if (open) VeColors.Accent.copy(alpha = 0.16f) else VeColors.SurfaceHigh)
            .testTag("effect_row_$index"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("${index + 1}", style = MonoSmall, color = VeColors.TextTertiary, modifier = Modifier.width(18.dp).padding(start = 6.dp))
        Switch(
            checked = effect.enabled,
            onCheckedChange = { onToggle() },
            colors = SwitchDefaults.colors(checkedTrackColor = VeColors.Accent),
            modifier = Modifier
                .padding(horizontal = 2.dp)
                .height(28.dp)
                .semantics { contentDescription = "$name an/aus" },
        )
        Column(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .clickable(onClick = onOpen)
                .semantics { contentDescription = "$name bearbeiten" }
                .padding(horizontal = 6.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                name,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = if (effect.enabled) VeColors.TextPrimary else VeColors.TextTertiary,
                maxLines = 1,
            )
            Text(
                if (reductionDb < -0.1f) "$summary · GR ${formatDb(reductionDb, short = true)}" else summary,
                style = MaterialTheme.typography.labelSmall,
                color = if (reductionDb < -0.1f) WarningColor else VeColors.TextTertiary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        PanelIcon(Icons.Rounded.Tune, "$name öffnen", size = 30.dp, onClick = onOpen)
        PanelIcon(Icons.Rounded.KeyboardArrowUp, "$name nach oben", enabled = index > 0, size = 30.dp) { onMove(-1) }
        PanelIcon(Icons.Rounded.KeyboardArrowDown, "$name nach unten", enabled = index < count - 1, size = 30.dp) { onMove(1) }
        PanelIcon(Icons.Rounded.Delete, "$name entfernen", size = 30.dp, onClick = onRemove)
    }
}

/** Kurzfassung der wichtigsten Einstellungen eines Effekts. */
fun effectSummary(effect: AudioEffect): String {
    fun v(key: String) = formatParam(effect.type.param(key)!!, effect.value(key))
    return when (effect.type) {
        EffectType.EQUALIZER -> {
            val active = effect.eq?.bands.orEmpty().count { it.enabled && (!it.type.hasGain || it.gainDb != 0f) }
            if (active == 0) "neutral" else "$active Bänder aktiv"
        }
        EffectType.COMPRESSOR -> "${v("threshold")} · ${v("ratio")}"
        EffectType.LIMITER -> "Grenze ${v("ceiling")}"
        EffectType.NOISE_GATE -> "Schwelle ${v("threshold")}"
        EffectType.NOISE_REDUCTION -> "−${formatNumber(effect.value("reduction"))} dB"
        EffectType.REVERB -> "Raum ${v("size")} · Mix ${v("mix")}"
        EffectType.DELAY -> "${v("time")} · FB ${v("feedback")}" + if (effect.value("pingpong") >= 0.5f) " · Ping-Pong" else ""
        EffectType.DISTORTION -> "Drive ${v("drive")}"
        EffectType.STEREO_WIDTH -> v("width")
        EffectType.DE_ESSER -> "${v("frequency")} · ${v("threshold")}"
    }
}

// endregion

// region Editor

/**
 * Effekt-Editor: ersetzt die Timeline, solange er offen ist; Bild und Ton laufen weiter, jede
 * Änderung ist sofort hörbar. Kopf: zurück, Name, an/aus, Pegelreduktion, Presets laden/speichern.
 */
@Composable
fun EffectEditorPane(
    project: Project,
    target: String,
    effect: AudioEffect,
    userPresets: List<EffectPreset>,
    actions: EditorActions,
    compact: Boolean,
    modifier: Modifier = Modifier,
) {
    val chain = AudioEffectEdits.chain(project.timeline, target).orEmpty()
    val name = effectName(chain, effect)
    Column(
        modifier
            .background(VeColors.Background)
            .testTag("effect_editor"),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(if (compact) 36.dp else 42.dp)
                .padding(end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = actions.onCloseEffect, modifier = Modifier.semantics { contentDescription = "Effekt schließen" }) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null)
            }
            Column(Modifier.weight(1f)) {
                Text(
                    "${targetName(project, target)} · $name",
                    style = MaterialTheme.typography.titleSmall,
                    color = VeColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("effect_title"),
                )
                if (effect.type in DynamicsTypes) ReductionMeter(target, effect)
            }
            Switch(
                checked = effect.enabled,
                onCheckedChange = { actions.onToggleEffect(target, effect.id) },
                colors = SwitchDefaults.colors(checkedTrackColor = VeColors.Accent),
                modifier = Modifier
                    .height(28.dp)
                    .semantics { contentDescription = "Effekt aktiv" },
            )
            Spacer(Modifier.width(6.dp))
            PresetMenu(effect, userPresets, onApply = { actions.onApplyPreset(target, effect.id, it) }, onDelete = actions.onDeletePreset)
            SavePresetButton(effect) { presetName -> actions.onSavePreset(target, effect.id, presetName) }
        }
        HorizontalDivider(color = VeColors.Outline)
        val body = Modifier
            .fillMaxWidth()
            .weight(1f)
        if (effect.type == EffectType.EQUALIZER) {
            EqEditor(effect, compact, onBand = { index, band -> actions.onSetEqBand(target, effect.id, index, band) }, modifier = body)
        } else {
            ParamEditor(effect, compact, onParam = { key, value -> actions.onSetEffectParam(target, effect.id, key, value) }, modifier = body)
        }
    }
}

/** Waagerechte Anzeige der Pegelreduktion (0 bis −24 dB) eines Dynamik-Effekts. */
@Composable
private fun ReductionMeter(target: String, effect: AudioEffect) {
    val meters by LocalAudioFeeds.current.meters.collectAsState()
    val db = if (effect.enabled) meters.effectReduction(target, effect.id) else 0f
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("GR", style = MonoSmall, color = VeColors.TextTertiary)
        Spacer(Modifier.width(4.dp))
        Canvas(
            Modifier
                .width(90.dp)
                .height(6.dp)
                .testTag("effect_gr"),
        ) {
            drawRect(Color.Black.copy(alpha = 0.55f))
            val fraction = (-db / 24f).coerceIn(0f, 1f)
            drawRect(WarningColor, Offset(size.width * (1f - fraction), 0f), androidx.compose.ui.geometry.Size(size.width * fraction, size.height))
        }
        Spacer(Modifier.width(4.dp))
        Text(formatDb(db, short = true), style = MonoSmall, color = if (db < -0.1f) WarningColor else VeColors.TextTertiary)
    }
}

@Composable
private fun PresetMenu(effect: AudioEffect, userPresets: List<EffectPreset>, onApply: (EffectPreset) -> Unit, onDelete: (EffectPreset) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val builtIn = BuiltInPresets.forType(effect.type)
    val own = userPresets.filter { it.type == effect.type }
    Box {
        TextButton(onClick = { open = true }, modifier = Modifier.semantics { contentDescription = "Presets" }) {
            Text("Presets", style = MaterialTheme.typography.labelLarge)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (builtIn.isEmpty() && own.isEmpty()) {
                DropdownMenuItem(text = { Text("Noch keine Presets – „Speichern“ legt eins an") }, onClick = { open = false }, enabled = false)
            }
            builtIn.forEach { preset ->
                DropdownMenuItem(
                    text = { Text(preset.name) },
                    onClick = {
                        open = false
                        onApply(preset)
                    },
                    modifier = Modifier.semantics { contentDescription = "Preset ${preset.name}" },
                )
            }
            if (builtIn.isNotEmpty() && own.isNotEmpty()) HorizontalDivider()
            own.forEach { preset ->
                DropdownMenuItem(
                    text = { Text(preset.name, fontWeight = FontWeight.Bold) },
                    onClick = {
                        open = false
                        onApply(preset)
                    },
                    trailingIcon = {
                        IconButton(onClick = { onDelete(preset) }, modifier = Modifier.semantics { contentDescription = "Preset ${preset.name} löschen" }) {
                            Icon(Icons.Rounded.Delete, contentDescription = null, tint = VeColors.TextSecondary)
                        }
                    },
                    modifier = Modifier.semantics { contentDescription = "Preset ${preset.name}" },
                )
            }
        }
    }
}

@Composable
private fun SavePresetButton(effect: AudioEffect, onSave: (String) -> Unit) {
    var dialog by remember { mutableStateOf(false) }
    var name by rememberSaveable(effect.id) { mutableStateOf("") }
    IconButton(onClick = { dialog = true }, modifier = Modifier.semantics { contentDescription = "Preset speichern" }) {
        Icon(Icons.Rounded.Save, contentDescription = null, tint = VeColors.TextPrimary)
    }
    if (dialog) {
        AlertDialog(
            onDismissRequest = { dialog = false },
            title = { Text("${effect.type.label}-Preset speichern") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(40) },
                    label = { Text("Name") },
                    singleLine = true,
                    modifier = Modifier.testTag("preset_name"),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        dialog = false
                        onSave(name)
                        name = ""
                    },
                    enabled = name.isNotBlank(),
                ) { Text("Speichern") }
            },
            dismissButton = { TextButton(onClick = { dialog = false }) { Text("Abbrechen") } },
        )
    }
}

// region EQ

private const val EQ_RANGE_DB = 20f
private const val EQ_SAMPLE_RATE = 48_000
private val BandColors = listOf(
    Color(0xFFFF6B6B), Color(0xFFFFA94D), Color(0xFFFFD43B), Color(0xFF69DB7C), Color(0xFF4DABF7), Color(0xFF9775FA), Color(0xFFF783AC),
)

private fun freqToFraction(f: Float): Float = (ln(f / Equalizer.MIN_FREQ) / ln(Equalizer.MAX_FREQ / Equalizer.MIN_FREQ)).coerceIn(0f, 1f)

private fun fractionToFreq(x: Float): Float = Equalizer.MIN_FREQ * (Equalizer.MAX_FREQ / Equalizer.MIN_FREQ).pow(x.coerceIn(0f, 1f))

private fun shortName(index: Int, band: EqBand): String = when (band.type) {
    EqBandType.LOW_CUT -> "LC"
    EqBandType.LOW_SHELF -> "LS"
    EqBandType.PEAK -> "M${(index - 1).coerceAtLeast(1)}"
    EqBandType.HIGH_SHELF -> "HS"
    EqBandType.HIGH_CUT -> "HC"
}

/**
 * Grafischer parametrischer EQ: Frequenzgang (aus denselben Filterkoeffizienten wie das Audiosignal),
 * ziehbare Bandpunkte (waagerecht = Frequenz, senkrecht = Gain, Doppeltippen = 0 dB), darunter die
 * Regler des gewählten Bands: an/aus, Frequenz, Gain, Q, Flankensteilheit.
 */
@Composable
private fun EqEditor(effect: AudioEffect, compact: Boolean, onBand: (Int, EqBand) -> Unit, modifier: Modifier) {
    val eq = effect.eq ?: Equalizer()
    var selected by rememberSaveable(effect.id) { mutableIntStateOf(2) }
    val index = selected.coerceIn(0, eq.bands.lastIndex)
    val band = eq.bands[index]
    if (compact) {
        Row(modifier.padding(6.dp)) {
            EqGraph(eq, index, onSelect = { selected = it }, onBand = onBand, modifier = Modifier.weight(1f).fillMaxHeight())
            Spacer(Modifier.width(8.dp))
            Column(
                Modifier
                    .width(300.dp)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState()),
            ) {
                BandChips(eq, index, onBand) { selected = it }
                BandControls(index, band, onBand)
            }
        }
    } else {
        Column(modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
            EqGraph(eq, index, onSelect = { selected = it }, onBand = onBand, modifier = Modifier.fillMaxWidth().weight(1f).heightIn(min = 100.dp))
            BandChips(eq, index, onBand) { selected = it }
            BandControls(index, band, onBand)
        }
    }
}

@Composable
private fun EqGraph(eq: Equalizer, selected: Int, onSelect: (Int) -> Unit, onBand: (Int, EqBand) -> Unit, modifier: Modifier) {
    val currentEq by rememberUpdatedState(eq)
    val currentSelect by rememberUpdatedState(onSelect)
    val currentOnBand by rememberUpdatedState(onBand)
    val measurer = rememberTextMeasurer()
    // Gesamtkurve: 180 Punkte, logarithmisch verteilt
    val curve = remember(eq) {
        FloatArray(180) { i -> EqDesign.responseDb(eq, fractionToFreq(i / 179f).toDouble(), EQ_SAMPLE_RATE).toFloat() }
    }
    val selectedCurve = remember(eq, selected) {
        val b = eq.bands.getOrNull(selected)
        if (b == null) null else FloatArray(180) { i -> EqDesign.bandResponseDb(b, fractionToFreq(i / 179f).toDouble(), EQ_SAMPLE_RATE).toFloat() }
    }
    val padTop = 6f
    fun yFor(db: Float, height: Float) = padTop + (height - 2 * padTop) * (0.5f - db.coerceIn(-EQ_RANGE_DB - 4, EQ_RANGE_DB + 4) / (2 * EQ_RANGE_DB))
    fun dbFor(y: Float, height: Float) = (0.5f - (y - padTop) / (height - 2 * padTop)) * 2 * EQ_RANGE_DB
    fun handleY(b: EqBand, height: Float) = yFor(if (b.type.hasGain) b.gainDb else 0f, height)

    Canvas(
        modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF101114))
            .testTag("eq_graph")
            .semantics {
                contentDescription = "EQ-Kurve"
                stateDescription = eq.bands.mapIndexed { i, b -> "${shortName(i, b)} ${formatFrequency(b.frequency)} ${formatDb(b.gainDb, short = true)}" }.joinToString(", ")
            }
            .pointerInput(Unit) {
                fun nearest(position: Offset): Int? {
                    var best: Int? = null
                    var bestDistance = 36.dp.toPx()
                    currentEq.bands.forEachIndexed { i, b ->
                        val d = (Offset(freqToFraction(b.frequency) * size.width, handleY(b, size.height.toFloat())) - position).getDistance()
                        if (d < bestDistance) {
                            bestDistance = d
                            best = i
                        }
                    }
                    return best
                }
                detectTapGestures(
                    onTap = { position -> nearest(position)?.let(currentSelect) },
                    onDoubleTap = { position ->
                        val i = nearest(position) ?: return@detectTapGestures
                        val b = currentEq.bands[i]
                        currentSelect(i)
                        currentOnBand(i, if (b.type.hasGain) b.copy(gainDb = 0f) else b.copy(enabled = !b.enabled))
                    },
                )
            }
            .pointerInput(Unit) {
                var dragging: Int? = null
                var position = Offset.Zero
                detectDragGestures(
                    onDragStart = { start ->
                        var best: Int? = null
                        var bestDistance = 40.dp.toPx()
                        currentEq.bands.forEachIndexed { i, b ->
                            val d = (Offset(freqToFraction(b.frequency) * size.width, handleY(b, size.height.toFloat())) - start).getDistance()
                            if (d < bestDistance) {
                                bestDistance = d
                                best = i
                            }
                        }
                        dragging = best
                        best?.let { i ->
                            currentSelect(i)
                            val b = currentEq.bands[i]
                            position = Offset(freqToFraction(b.frequency) * size.width, handleY(b, size.height.toFloat()))
                        }
                    },
                    onDragEnd = { dragging = null },
                    onDragCancel = { dragging = null },
                ) { change, amount ->
                    val i = dragging ?: return@detectDragGestures
                    change.consume()
                    position += amount
                    val b = currentEq.bands[i]
                    val freq = fractionToFreq(position.x / size.width)
                    val gain = if (b.type.hasGain) (dbFor(position.y, size.height.toFloat()) * 10).roundToInt() / 10f else b.gainDb
                    // Ziehen schaltet ein ausgeschaltetes Band ein
                    currentOnBand(i, b.copy(frequency = roundFrequency(freq), gainDb = gain.coerceIn(-Equalizer.MAX_GAIN_DB, Equalizer.MAX_GAIN_DB), enabled = true))
                }
            },
    ) {
        val label = TextStyle(color = Color.White.copy(alpha = 0.45f), fontSize = 9.sp)
        // Raster: Frequenzen und Pegel
        for (f in listOf(50f, 100f, 200f, 500f, 1_000f, 2_000f, 5_000f, 10_000f)) {
            val x = freqToFraction(f) * size.width
            drawLine(Color.White.copy(alpha = if (f == 100f || f == 1_000f || f == 10_000f) 0.16f else 0.07f), Offset(x, 0f), Offset(x, size.height), 1f)
            drawText(measurer, formatFrequency(f), Offset(x + 2f, size.height - 13.dp.toPx()), label)
        }
        // Beschriftung nur so dicht, wie Platz ist (6-dB-Schritte ab ~16 dp Abstand, sonst 12 dB)
        val sixDbPx = yFor(0f, size.height) - yFor(6f, size.height)
        for (db in listOf(-18f, -12f, -6f, 0f, 6f, 12f, 18f)) {
            val y = yFor(db, size.height)
            drawLine(Color.White.copy(alpha = if (db == 0f) 0.3f else 0.07f), Offset(0f, y), Offset(size.width, y), 1f)
            val labelled = db != 0f && abs(db) != 18f && (sixDbPx >= 16.dp.toPx() || abs(db) == 12f)
            if (labelled) drawText(measurer, "${if (db > 0) "+" else ""}${db.toInt()}", Offset(3f, y - 11.dp.toPx()), label)
        }
        // Kurve des gewählten Bands (dezent), Gesamtkurve (gefüllt)
        selectedCurve?.let { drawCurve(it, BandColors[selected % BandColors.size].copy(alpha = 0.5f), ::yFor, dashed = true) }
        val zero = yFor(0f, size.height)
        val fill = Path().apply {
            moveTo(0f, zero)
            curve.forEachIndexed { i, db -> lineTo(i / 179f * size.width, yFor(db, size.height)) }
            lineTo(size.width, zero)
            close()
        }
        drawPath(fill, VeColors.Accent.copy(alpha = 0.16f))
        drawCurve(curve, VeColors.Accent, ::yFor, dashed = false)
        // Bandpunkte
        eq.bands.forEachIndexed { i, b ->
            val center = Offset(freqToFraction(b.frequency) * size.width, handleY(b, size.height))
            val color = BandColors[i % BandColors.size]
            val radius = 9.dp.toPx()
            if (b.enabled) drawCircle(color, radius, center) else drawCircle(color.copy(alpha = 0.6f), radius, center, style = Stroke(2.dp.toPx()))
            if (i == selected) drawCircle(Color.White, radius + 3.dp.toPx(), center, style = Stroke(2.dp.toPx()))
            val text = measurer.measure(shortName(i, b), TextStyle(color = if (b.enabled) Color.Black else color, fontSize = 8.sp, fontWeight = FontWeight.Bold))
            drawText(text, topLeft = Offset(center.x - text.size.width / 2f, center.y - text.size.height / 2f))
        }
    }
}

private fun DrawScope.drawCurve(values: FloatArray, color: Color, yFor: (Float, Float) -> Float, dashed: Boolean) {
    val path = Path()
    values.forEachIndexed { i, db ->
        val x = i / (values.size - 1f) * size.width
        val y = yFor(db, size.height)
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    drawPath(path, color, style = Stroke(width = if (dashed) 1.5.dp.toPx() else 2.2.dp.toPx(), pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(8f, 6f)) else null))
}

@Composable
private fun BandChips(eq: Equalizer, selected: Int, onBand: (Int, EqBand) -> Unit, onSelect: (Int) -> Unit) {
    val band = eq.bands[selected]
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        BandChipList(eq, selected, onSelect, Modifier.weight(1f))
        Switch(
            checked = band.enabled,
            onCheckedChange = { onBand(selected, band.copy(enabled = it)) },
            colors = SwitchDefaults.colors(checkedTrackColor = VeColors.Accent),
            modifier = Modifier
                .padding(start = 6.dp)
                .height(26.dp)
                .semantics { contentDescription = "EQ-Band an/aus" },
        )
    }
}

@Composable
private fun BandChipList(eq: Equalizer, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier) {
    Row(
        modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        eq.bands.forEachIndexed { i, b ->
            val color = BandColors[i % BandColors.size]
            Box(
                Modifier
                    .height(26.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (i == selected) color.copy(alpha = 0.3f) else VeColors.SurfaceHigh)
                    .border(1.dp, if (i == selected) color else Color.Transparent, RoundedCornerShape(6.dp))
                    .clickable { onSelect(i) }
                    .semantics { contentDescription = "EQ-Band ${Equalizer.bandName(i, b)}" }
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    Equalizer.bandName(i, b),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = if (b.enabled) VeColors.TextPrimary else VeColors.TextTertiary,
                )
            }
        }
    }
}

@Composable
private fun BandControls(index: Int, band: EqBand, onBand: (Int, EqBand) -> Unit) {
    Column(Modifier.fillMaxWidth().testTag("eq_band_controls")) {
        val freqSpec = EffectParam("frequency", "Frequenz", Equalizer.MIN_FREQ, Equalizer.MAX_FREQ, band.frequency, "Hz", logarithmic = true)
        ParamSlider(freqSpec, band.frequency, "EQ Frequenz") { onBand(index, band.copy(frequency = roundFrequency(it))) }
        if (band.type.hasGain) {
            val gainSpec = EffectParam("gain", "Gain", -Equalizer.MAX_GAIN_DB, Equalizer.MAX_GAIN_DB, 0f, "dB")
            ParamSlider(gainSpec, band.gainDb, "EQ Gain") { onBand(index, band.copy(gainDb = (it * 10).roundToInt() / 10f)) }
        }
        if (band.type == EqBandType.LOW_CUT || band.type == EqBandType.HIGH_CUT) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(30.dp)) {
                Text("Flanke", style = MaterialTheme.typography.labelMedium, color = VeColors.TextSecondary, modifier = Modifier.width(78.dp))
                listOf(12, 24, 48).forEach { slope ->
                    val active = band.slope == slope
                    Box(
                        Modifier
                            .padding(end = 6.dp)
                            .height(24.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(if (active) VeColors.Accent.copy(alpha = 0.3f) else VeColors.SurfaceHigh)
                            .clickable { onBand(index, band.copy(slope = slope, enabled = true)) }
                            .semantics { contentDescription = "Flanke $slope dB/Oktave" }
                            .padding(horizontal = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("$slope dB/Okt.", style = MonoSmall, color = if (active) VeColors.TextPrimary else VeColors.TextSecondary)
                    }
                }
            }
        }
        if (band.type == EqBandType.PEAK || band.type == EqBandType.LOW_SHELF || band.type == EqBandType.HIGH_SHELF || band.slope == 12) {
            val qSpec = EffectParam("q", "Q", Equalizer.MIN_Q, Equalizer.MAX_Q, 0.71f, "", logarithmic = true)
            ParamSlider(qSpec, band.q, "EQ Q") { onBand(index, band.copy(q = (it * 100).roundToInt() / 100f)) }
        }
    }
}

private fun roundFrequency(f: Float): Float = when {
    f < 100f -> (f * 10).roundToInt() / 10f
    f < 1_000f -> f.roundToInt().toFloat()
    else -> (f / 10).roundToInt() * 10f
}

// endregion

/** Regler aller Parameter eines Effekts (Ping-Pong als Schalter). */
@Composable
private fun ParamEditor(effect: AudioEffect, compact: Boolean, onParam: (String, Float) -> Unit, modifier: Modifier) {
    val params = effect.type.params
    Column(
        modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        val rows = if (compact) params.chunked(2) else params.map { listOf(it) }
        rows.forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { param ->
                    Box(Modifier.weight(1f)) {
                        if (param.step >= 1f && param.max - param.min <= 1f) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(36.dp)) {
                                Text(param.label, style = MaterialTheme.typography.labelMedium, color = VeColors.TextSecondary, modifier = Modifier.width(78.dp))
                                Switch(
                                    checked = effect.value(param.key) >= 0.5f,
                                    onCheckedChange = { onParam(param.key, if (it) 1f else 0f) },
                                    colors = SwitchDefaults.colors(checkedTrackColor = VeColors.Accent),
                                    modifier = Modifier.semantics { contentDescription = "${effect.type.label} ${param.label}" },
                                )
                            }
                        } else {
                            ParamSlider(param, effect.value(param.key), "${effect.type.label} ${param.label}") { onParam(param.key, it) }
                        }
                    }
                }
                if (row.size == 1 && compact) Spacer(Modifier.weight(1f))
            }
        }
        Text(effectHelp(effect.type), style = MaterialTheme.typography.labelSmall, color = VeColors.TextTertiary, modifier = Modifier.padding(top = 4.dp))
    }
}

private fun effectHelp(type: EffectType): String = when (type) {
    EffectType.EQUALIZER -> ""
    EffectType.COMPRESSOR -> "Pegel über der Schwelle wird im Verhältnis „Ratio“ verringert; Make-up gleicht die Lautstärke aus."
    EffectType.LIMITER -> "Vorausschauender Brickwall-Limiter (1,5 ms): kein Sample überschreitet die Obergrenze."
    EffectType.NOISE_GATE -> "Unterhalb der Schwelle wird um „Dämpfung“ abgesenkt – Rauschen in Sprechpausen verschwindet."
    EffectType.NOISE_REDUCTION -> "Lernt den Rauschboden laufend aus den Pausen und zieht ihn spektral ab (Latenz ausgeglichen)."
    EffectType.REVERB -> "Algorithmischer Hall; klingt nach dem Clipende natürlich aus."
    EffectType.DELAY -> "Echo mit Rückkopplung; „Höhen“ dämpft jede Wiederholung, Ping-Pong wechselt links/rechts."
    EffectType.DISTORTION -> "Sättigung bis Verzerrung; „Ton“ filtert die Obertöne."
    EffectType.STEREO_WIDTH -> "0 % = mono, 100 % = unverändert, 200 % = doppelte Breite (Mitte bleibt gleich)."
    EffectType.DE_ESSER -> "Senkt nur Zischlaute oberhalb der Frequenz ab, wenn sie die Schwelle überschreiten."
}

/** Beschrifteter Regler; logarithmische Parameter (Frequenz, Zeiten, Ratio) mit Log-Skala. */
@Composable
private fun ParamSlider(param: EffectParam, value: Float, description: String, onChange: (Float) -> Unit) {
    val log = param.logarithmic && param.min > 0f
    val position = if (log) (ln(value.coerceIn(param.min, param.max) / param.min) / ln(param.max / param.min)) else value.coerceIn(param.min, param.max)
    val range = if (log) 0f..1f else param.min..param.max
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(32.dp)) {
        Text(param.label, style = MaterialTheme.typography.labelMedium, color = VeColors.TextSecondary, maxLines = 1, modifier = Modifier.width(78.dp))
        Slider(
            value = position,
            onValueChange = { p -> onChange(if (log) param.min * (param.max / param.min).pow(p) else p) },
            valueRange = range,
            colors = SliderDefaults.colors(thumbColor = VeColors.TextPrimary, activeTrackColor = VeColors.Accent),
            modifier = Modifier
                .weight(1f)
                .height(30.dp)
                .semantics { contentDescription = description; stateDescription = formatParam(param, value) },
        )
        Text(
            formatParam(param, value),
            style = MonoSmall.copy(fontSize = 11.sp),
            color = VeColors.TextPrimary,
            maxLines = 1,
            modifier = Modifier
                .width(66.dp)
                .padding(start = 6.dp)
                .testTag("param_${param.key}"),
        )
    }
}

// endregion

// region Formatierung

private fun formatNumber(v: Float, decimals: Int = 0): String = String.format(Locale.GERMANY, "%.${decimals}f", v).replace('-', '−')

fun formatFrequency(f: Float): String = when {
    f >= 10_000f -> "${formatNumber(f / 1_000f)}k"
    f >= 1_000f -> "${formatNumber(f / 1_000f, if (f % 1_000f == 0f) 0 else 1)}k"
    else -> formatNumber(f)
}

fun formatParam(param: EffectParam, value: Float): String = when (param.unit) {
    "Hz" -> if (value >= 1_000f) "${formatNumber(value / 1_000f, if (value >= 10_000f) 1 else 2)} kHz" else "${formatNumber(value, if (value < 100f) 1 else 0)} Hz"
    "ms" -> "${formatNumber(value, if (value < 10f) 1 else 0)} ms"
    "dB" -> formatDb(value)
    ":1" -> "${formatNumber(value, 1)}:1"
    "%" -> "${formatNumber(value)} %"
    else -> if (abs(value) < 10f) formatNumber(value, 2) else formatNumber(value)
}

// endregion
