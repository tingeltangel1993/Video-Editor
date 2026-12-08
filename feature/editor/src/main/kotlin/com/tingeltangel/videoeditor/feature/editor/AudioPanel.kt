package com.tingeltangel.videoeditor.feature.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tingeltangel.videoeditor.core.designsystem.VeColors
import com.tingeltangel.videoeditor.core.model.AnimTarget
import com.tingeltangel.videoeditor.core.model.AudioEdits
import com.tingeltangel.videoeditor.core.model.keys
import com.tingeltangel.videoeditor.core.model.AudioMath
import com.tingeltangel.videoeditor.core.model.Clip
import com.tingeltangel.videoeditor.core.model.ClipEdits
import com.tingeltangel.videoeditor.core.model.EffectTargets
import com.tingeltangel.videoeditor.core.model.MediaType
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.Track
import com.tingeltangel.videoeditor.core.model.TrackType
import com.tingeltangel.videoeditor.engine.api.AudioStatus
import com.tingeltangel.videoeditor.engine.api.PlaybackState
import com.tingeltangel.videoeditor.engine.api.audio.ChannelMeter
import com.tingeltangel.videoeditor.engine.api.audio.MixerMeters
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Live-Daten der Audio-Engine für die Oberfläche (Pegel ~30 Hz, Ausgabestatus). */
class AudioFeeds(val meters: StateFlow<MixerMeters>, val status: StateFlow<AudioStatus>) {
    companion object {
        val Idle = AudioFeeds(MutableStateFlow(MixerMeters.Silent), MutableStateFlow(AudioStatus()))
    }
}

/** Pegel nur dort lesen, wo sie gezeichnet werden – die übrige Oberfläche bleibt ruhig. */
val LocalAudioFeeds = staticCompositionLocalOf { AudioFeeds.Idle }

/**
 * Audio-Bereich der Werkzeugleiste:
 * - „Clip“: Lautstärke, Fade In/Out und Lautstärke-Keyframes der ausgewählten Audioclips
 * - „Mixer“: Kanalzüge aller Audiospuren (Pegel, Fader, Panorama, stumm, solo) und Master-Bus
 *   (Fader, stumm, Limiter, Pegelreduktion, Übersteuerungsanzeige)
 * - „Effekte“: Effektkette je Spur und Master (Reihenfolge, an/aus, hinzufügen, entfernen)
 * Alle Regler wirken sofort und in Echtzeit auf die laufende Wiedergabe.
 */
@Composable
fun AudioPanel(
    project: Project,
    state: EditorUiState,
    playback: PlaybackState,
    actions: EditorActions,
    modifier: Modifier = Modifier,
    scrollable: Boolean = false,
) {
    val audioClips = selectedAudioClips(project, state)
    val tab = state.audioTab
    Column(modifier.background(VeColors.Surface)) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(36.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AudioTab.entries.forEach { entry ->
                val selected = entry == tab
                Box(
                    Modifier
                        .padding(end = 6.dp)
                        .height(28.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (selected) VeColors.Accent.copy(alpha = 0.18f) else VeColors.SurfaceHigh)
                        .clickable { actions.onShowAudioTab(entry) }
                        .semantics { contentDescription = "Audio ${entry.label}" }
                        .padding(horizontal = 11.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(entry.label, style = MaterialTheme.typography.labelMedium, color = if (selected) VeColors.TextPrimary else VeColors.TextSecondary, maxLines = 1, softWrap = false)
                }
            }
            Spacer(Modifier.weight(1f))
            AudioStatusText()
        }
        val content = Modifier
            .fillMaxWidth()
            .weight(1f)
            // Die SFX-Liste scrollt selbst (LazyColumn) – nicht in einen zweiten Bildlauf schachteln
            .let { if (scrollable && tab != AudioTab.SFX) it.verticalScroll(rememberScrollState()) else it }
        when (tab) {
            AudioTab.CLIP -> ClipAudioEditor(project, audioClips, state, playback, actions, content)
            AudioTab.MIXER -> MixerStrips(project, actions, content)
            AudioTab.EFFECTS -> EffectChainPanel(project, state, actions, content)
            AudioTab.SFX -> SfxEditorPanel(project, state, playback, actions, content)
        }
    }
}

/** Ausgewählte Audioclips (bei verknüpfter Auswahl inkl. Ton ausgewählter Videos). */
private fun selectedAudioClips(project: Project, state: EditorUiState): List<Clip> {
    val timeline = project.timeline
    val ids = if (state.linkedSelection) ClipEdits.expandLinks(timeline, state.selectedClipIds) else state.selectedClipIds
    return ids.mapNotNull { timeline.findClip(it) }.filter { it.type == MediaType.AUDIO }.sortedBy { it.startUs }
}

@Composable
private fun AudioStatusText() {
    val status by LocalAudioFeeds.current.status.collectAsState()
    val text = buildString {
        if (status.sampleRate > 0) append("${status.sampleRate / 1000} kHz")
        if (status.outputLatencyMs > 0) append(" · Latenz ${status.outputLatencyMs} ms")
        if (status.underruns > 0) append(" · Aussetzer ${status.underruns}")
        if (status.preparing > 0) append(" · Ton wird vorbereitet (${status.preparing})")
    }
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        color = if (status.preparing > 0) WarningColor else VeColors.TextTertiary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.testTag("audio_status"),
    )
}

// region Clip

@Composable
private fun ClipAudioEditor(
    project: Project,
    clips: List<Clip>,
    state: EditorUiState,
    playback: PlaybackState,
    actions: EditorActions,
    modifier: Modifier,
) {
    val clip = clips.firstOrNull()
    Column(modifier.padding(horizontal = 10.dp, vertical = 2.dp)) {
        if (clip == null) {
            Text(
                "Wähle einen Audioclip (oder ein Video mit Ton), um Lautstärke, Fades und Keyframes zu bearbeiten.",
                style = MaterialTheme.typography.bodySmall,
                color = VeColors.TextTertiary,
                modifier = Modifier.padding(top = 12.dp),
            )
            return@Column
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(24.dp)) {
            Text(
                if (clips.size == 1) clip.name else "${clips.size} Audioclips",
                style = MaterialTheme.typography.labelLarge,
                color = VeColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .testTag("audio_clip_name"),
            )
            if (state.selectionHasLink) {
                SmallTextButton(Icons.Rounded.LinkOff, "Ton lösen") { actions.onToolClick(EditorTool.DETACH_AUDIO) }
            }
        }
        val frameRate = project.settings.frameRate
        AudioSliderRow(
            label = "Lautstärke",
            value = clip.gainDb,
            range = AudioMath.MIN_DB..AudioMath.MAX_CLIP_DB,
            valueText = formatDb(clip.gainDb),
            description = "Clip-Lautstärke",
            onChange = actions.onSetClipGain,
            onReset = { actions.onSetClipGain(0f) },
        )
        val maxFade = clip.durationUs.coerceAtMost(10_000_000L) / 1_000_000f
        AudioSliderRow(
            label = "Fade In",
            value = clip.fadeInUs / 1_000_000f,
            range = 0f..maxFade,
            valueText = formatSeconds(clip.fadeInUs),
            description = "Fade In",
            onChange = { actions.onSetFadeIn((it * 1_000_000).toLong()) },
            onReset = { actions.onSetFadeIn(0L) },
        )
        AudioSliderRow(
            label = "Fade Out",
            value = clip.fadeOutUs / 1_000_000f,
            range = 0f..maxFade,
            valueText = formatSeconds(clip.fadeOutUs),
            description = "Fade Out",
            onChange = { actions.onSetFadeOut((it * 1_000_000).toLong()) },
            onReset = { actions.onSetFadeOut(0L) },
        )
        // Keyframes
        val position = playback.positionUs
        val inside = position >= clip.startUs && position <= clip.endUs
        val key = if (inside) AudioEdits.keyframeAt(clip, position, frameRate.frameDurationUs / 2) else null
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(36.dp)) {
            Text("Keyframes", style = MaterialTheme.typography.labelMedium, color = VeColors.TextSecondary, modifier = Modifier.width(76.dp))
            PanelIcon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Vorheriger Keyframe") { actions.onJumpKeyframe(-1) }
            PanelIcon(Icons.Rounded.AddCircleOutline, "Keyframe setzen", enabled = inside) { actions.onAddKeyframe() }
            PanelIcon(Icons.Rounded.RemoveCircleOutline, "Keyframe löschen", enabled = key != null) { actions.onRemoveKeyframe() }
            PanelIcon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Nächster Keyframe") { actions.onJumpKeyframe(1) }
            Text(
                when (clip.keys(AnimTarget.VOLUME).size) {
                    0 -> "keine"
                    1 -> "1 Keyframe"
                    else -> "${clip.keys(AnimTarget.VOLUME).size} Keyframes"
                },
                style = MaterialTheme.typography.labelSmall,
                color = VeColors.TextTertiary,
                modifier = Modifier
                    .padding(start = 6.dp)
                    .testTag("keyframe_count"),
            )
        }
        if (key != null) {
            AudioSliderRow(
                label = "Keyframe",
                value = key.value,
                range = AudioMath.MIN_DB..AudioMath.MAX_CLIP_DB,
                valueText = formatDb(key.value),
                description = "Keyframe-Pegel",
                onChange = actions.onSetKeyframeGain,
                onReset = { actions.onSetKeyframeGain(0f) },
            )
        }
    }
}

@Composable
private fun AudioSliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    valueText: String,
    description: String,
    onChange: (Float) -> Unit,
    onReset: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(38.dp)) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = VeColors.TextSecondary,
            maxLines = 1,
            modifier = Modifier
                .width(76.dp)
                .pointerInput(Unit) { detectTapGestures(onDoubleTap = { onReset() }) },
        )
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = VeColors.Accent, inactiveTrackColor = VeColors.SurfaceHigh),
            modifier = Modifier
                .weight(1f)
                .semantics { contentDescription = description },
        )
        Text(
            valueText,
            style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
            color = VeColors.TextPrimary,
            textAlign = TextAlign.End,
            maxLines = 1,
            modifier = Modifier
                .width(72.dp)
                .testTag("value_$description"),
        )
    }
}

// endregion

// region Mixer

@Composable
private fun MixerStrips(project: Project, actions: EditorActions, modifier: Modifier) {
    val tracks = project.timeline.tracks.filter { it.type == TrackType.AUDIO }
    Row(
        modifier
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 6.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        tracks.forEach { track -> ChannelStrip(track, project, actions) }
        MasterStrip(project, actions)
    }
}

private val StripWidth = 70.dp
private val FaderHeight = 104.dp

@Composable
private fun ChannelStrip(track: Track, project: Project, actions: EditorActions) {
    val audible = project.timeline.isAudible(track)
    val volumeDb = AudioMath.gainToDb(track.volume)
    Column(
        Modifier
            .width(StripWidth)
            .clip(RoundedCornerShape(8.dp))
            .background(VeColors.SurfaceHigh)
            .padding(5.dp)
            .testTag("mixer_strip_${track.id}"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                track.name,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = if (audible) VeColors.TrackAudioLabel else VeColors.TextTertiary,
            )
            Spacer(Modifier.width(4.dp))
            FxChip(active = track.effects.any { it.isAudible }, description = "Effekte ${track.name}") { actions.onSelectEffectTarget(track.id) }
        }
        Row(Modifier.height(FaderHeight), verticalAlignment = Alignment.CenterVertically) {
            StereoMeter(trackId = track.id, modifier = Modifier.fillMaxHeight().width(12.dp))
            Spacer(Modifier.width(5.dp))
            VerticalFader(
                db = volumeDb,
                maxDb = 6f,
                description = "Mixer ${track.name} Lautstärke",
                onChange = { db -> actions.onSetTrackVolume(track.id, AudioMath.dbToGain(db)) },
                modifier = Modifier.fillMaxHeight().width(34.dp),
            )
        }
        Text(formatDb(volumeDb, short = true), style = MonoSmall, color = VeColors.TextPrimary, modifier = Modifier.testTag("mixer_db_${track.id}"))
        PanControl(
            pan = track.pan,
            description = "Mixer ${track.name} Panorama",
            onChange = { actions.onSetTrackPan(track.id, it) },
            modifier = Modifier
                .fillMaxWidth()
                .height(22.dp)
                .padding(top = 4.dp),
        )
        Text(formatPan(track.pan), style = MonoSmall, color = VeColors.TextSecondary, modifier = Modifier.testTag("mixer_pan_${track.id}"))
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 3.dp)) {
            StripToggle("M", "Mixer ${track.name} stumm", track.isMuted, VeColors.Danger) { actions.onToggleTrackMuted(track.id) }
            StripToggle("S", "Mixer ${track.name} solo", track.isSolo, Color(0xFFFFC53D)) { actions.onToggleTrackSolo(track.id) }
        }
    }
}

@Composable
private fun MasterStrip(project: Project, actions: EditorActions) {
    val master = project.timeline.master
    val meters by LocalAudioFeeds.current.meters.collectAsState()
    Column(
        Modifier
            .width(StripWidth + 8.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(VeColors.SurfaceHigh)
            .border(1.dp, VeColors.Accent.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
            .padding(5.dp)
            .testTag("mixer_strip_master"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Master", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold), color = VeColors.TextPrimary)
            Spacer(Modifier.width(3.dp))
            FxChip(active = master.effects.any { it.isAudible }, description = "Effekte Master") { actions.onSelectEffectTarget(EffectTargets.MASTER) }
            Spacer(Modifier.width(3.dp))
            // Übersteuerungs-LED
            Box(
                Modifier
                    .size(8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (meters.clipped) VeColors.Danger else VeColors.Outline),
            )
        }
        Row(Modifier.height(FaderHeight), verticalAlignment = Alignment.CenterVertically) {
            StereoMeter(trackId = null, modifier = Modifier.fillMaxHeight().width(14.dp))
            Spacer(Modifier.width(5.dp))
            VerticalFader(
                db = master.gainDb,
                maxDb = 6f,
                description = "Master-Lautstärke",
                onChange = actions.onSetMasterGain,
                modifier = Modifier.fillMaxHeight().width(34.dp),
            )
        }
        Text(formatDb(master.gainDb, short = true), style = MonoSmall, color = VeColors.TextPrimary, modifier = Modifier.testTag("mixer_db_master"))
        Text(
            if (master.limiter && meters.gainReductionDb < -0.1f) "GR ${formatDb(meters.gainReductionDb, short = true)}" else if (master.limiter) "Limiter an" else "Limiter aus",
            style = MonoSmall,
            color = if (meters.gainReductionDb < -0.1f) WarningColor else VeColors.TextTertiary,
            modifier = Modifier.height(26.dp).padding(top = 6.dp),
        )
        Text(" ", style = MonoSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 3.dp)) {
            StripToggle("M", "Master stumm", master.isMuted, VeColors.Danger, actions.onToggleMasterMute)
            StripToggle("L", "Limiter", master.limiter, VeColors.Accent, actions.onToggleLimiter)
        }
    }
}

internal val MonoSmall = androidx.compose.ui.text.TextStyle(fontFamily = FontFamily.Monospace, fontSize = 10.sp)

/** „FX“-Knopf im Kanalzug: öffnet die Effektkette; leuchtet, wenn Effekte das Signal verändern. */
@Composable
private fun FxChip(active: Boolean, description: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(width = 24.dp, height = 18.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(if (active) VeColors.Accent.copy(alpha = 0.85f) else VeColors.Surface)
            .clickable(onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Text("FX", style = MonoSmall.copy(fontWeight = FontWeight.Bold), color = if (active) Color.Black else VeColors.TextSecondary)
    }
}

@Composable
private fun StripToggle(label: String, description: String, active: Boolean, activeColor: Color, onClick: () -> Unit) {
    Box(
        Modifier
            .size(width = 30.dp, height = 26.dp)
            .clip(RoundedCornerShape(5.dp))
            .background(if (active) activeColor else VeColors.Surface)
            .clickable(onClick = onClick)
            .semantics {
                contentDescription = description
                stateDescription = if (active) "an" else "aus"
                role = Role.Switch
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = if (active) Color.Black else VeColors.TextSecondary)
    }
}

/**
 * Kompakter Panoramaregler: waagrechte Leiste mit Mittelmarke, Ziehen verschiebt, Doppeltippen
 * zentriert. Bedienungshilfen und Tests setzen den Wert direkt (−1 … +1).
 */
@Composable
private fun PanControl(pan: Float, description: String, onChange: (Float) -> Unit, modifier: Modifier) {
    val currentPan by rememberUpdatedState(pan)
    val currentOnChange by rememberUpdatedState(onChange)
    Canvas(
        modifier
            .semantics {
                contentDescription = description
                stateDescription = formatPan(pan)
                progressBarRangeInfo = ProgressBarRangeInfo(pan, -1f..1f)
                setProgress { target ->
                    currentOnChange(target.coerceIn(-1f, 1f))
                    true
                }
            }
            .pointerInput(Unit) { detectTapGestures(onDoubleTap = { currentOnChange(0f) }) }
            .pointerInput(Unit) {
                var value = 0f
                detectHorizontalDragGestures(onDragStart = { value = currentPan }) { change, amount ->
                    change.consume()
                    value = (value + amount / (size.width / 2f)).coerceIn(-1f, 1f)
                    // in der Mitte leicht einrasten
                    currentOnChange(if (abs(value) < 0.04f) 0f else value)
                }
            },
    ) {
        val h = 6.dp.toPx()
        val y = (size.height - h) / 2
        val cx = size.width / 2
        drawRoundRect(Color.Black.copy(alpha = 0.55f), Offset(0f, y), Size(size.width, h), CornerRadius(h / 2))
        val x = cx + pan * (size.width / 2 - 3.dp.toPx())
        drawRect(VeColors.TrackAudioLabel.copy(alpha = 0.8f), Offset(minOf(cx, x), y), Size(abs(x - cx), h))
        drawLine(Color.White.copy(alpha = 0.5f), Offset(cx, y - 2.dp.toPx()), Offset(cx, y + h + 2.dp.toPx()), 1f)
        drawRoundRect(Color.White, Offset(x - 2.dp.toPx(), y - 3.dp.toPx()), Size(4.dp.toPx(), h + 6.dp.toPx()), CornerRadius(2.dp.toPx()))
    }
}

// Fader-Skala: unten −∞, 0 dB bei 75 % der Höhe, oben +6 dB
internal fun dbToPosition(db: Float, maxDb: Float): Float = when {
    db <= AudioMath.MIN_DB -> 0f
    db <= 0f -> 0.75f * (db - AudioMath.MIN_DB) / -AudioMath.MIN_DB
    else -> 0.75f + 0.25f * (db / maxDb).coerceAtMost(1f)
}

private fun positionToDb(position: Float, maxDb: Float): Float = when {
    position <= 0.005f -> AudioMath.MIN_DB
    position <= 0.75f -> AudioMath.MIN_DB + (-AudioMath.MIN_DB) * position / 0.75f
    else -> (position - 0.75f) / 0.25f * maxDb
}

/**
 * Senkrechter Fader mit professioneller Skala (0 dB bei 75 %). Ziehen ändert den Pegel,
 * Doppeltippen setzt 0 dB. Bedienungshilfen und Tests können den Wert direkt setzen.
 */
@Composable
private fun VerticalFader(db: Float, maxDb: Float, description: String, onChange: (Float) -> Unit, modifier: Modifier) {
    val currentDb by rememberUpdatedState(db)
    val currentOnChange by rememberUpdatedState(onChange)
    var dragPosition by remember { mutableStateOf<Float?>(null) }
    Canvas(
        modifier
            .semantics {
                contentDescription = description
                stateDescription = formatDb(db)
                progressBarRangeInfo = ProgressBarRangeInfo(db.coerceIn(AudioMath.MIN_DB, maxDb), AudioMath.MIN_DB..maxDb)
                setProgress { target ->
                    currentOnChange(target.coerceIn(AudioMath.MIN_DB, maxDb))
                    true
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = { currentOnChange(0f) })
            }
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragStart = { dragPosition = dbToPosition(currentDb, maxDb) },
                    onDragEnd = { dragPosition = null },
                    onDragCancel = { dragPosition = null },
                ) { change, dragAmount ->
                    change.consume()
                    val next = ((dragPosition ?: 0f) - dragAmount / size.height).coerceIn(0f, 1f)
                    dragPosition = next
                    currentOnChange(positionToDb(next, maxDb))
                }
            },
    ) {
        val trackWidth = 4.dp.toPx()
        val cx = size.width / 2
        drawRoundRect(Color.Black.copy(alpha = 0.6f), Offset(cx - trackWidth / 2, 0f), Size(trackWidth, size.height), CornerRadius(trackWidth / 2))
        // Skalenstriche: +6, 0, −12, −24, −48
        for (mark in listOf(6f, 0f, -12f, -24f, -48f)) {
            val y = size.height * (1f - dbToPosition(mark, maxDb))
            drawLine(if (mark == 0f) Color.White.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.25f), Offset(2f, y), Offset(size.width * 0.28f, y), 1f)
        }
        val y = size.height * (1f - dbToPosition(db, maxDb))
        val thumbH = 14.dp.toPx()
        drawRoundRect(Color(0xFFE8E8EA), Offset(2f, y - thumbH / 2), Size(size.width - 4f, thumbH), CornerRadius(3.dp.toPx()))
        drawLine(Color.Black, Offset(4f, y), Offset(size.width - 4f, y), 1.5f)
    }
}

/** Stereo-Pegelanzeige (Spitzenwert) einer Spur oder – ohne [trackId] – des Masters. */
@Composable
fun StereoMeter(trackId: String?, modifier: Modifier, horizontal: Boolean = false) {
    val meters = LocalAudioFeeds.current.meters.collectAsState()
    Canvas(modifier.testTag(if (trackId == null) "meter_master" else "meter_$trackId")) {
        val current = meters.value
        val channel = if (trackId == null) current.master else current.tracks[trackId] ?: ChannelMeter.Silent
        val gap = 2f
        for ((index, peakDb) in listOf(channel.peakLeftDb, channel.peakRightDb).withIndex()) {
            val level = dbToPosition(peakDb.coerceAtMost(6f), 6f)
            if (horizontal) {
                val barH = (size.height - gap) / 2
                val top = index * (barH + gap)
                drawRect(Color.Black.copy(alpha = 0.55f), Offset(0f, top), Size(size.width, barH))
                drawRect(meterBrush(horizontal = true, length = size.width), Offset(0f, top), Size(size.width * level, barH))
            } else {
                val barW = (size.width - gap) / 2
                val left = index * (barW + gap)
                drawRect(Color.Black.copy(alpha = 0.55f), Offset(left, 0f), Size(barW, size.height))
                val h = size.height * level
                drawRect(meterBrush(horizontal = false, length = size.height), Offset(left, size.height - h), Size(barW, h))
            }
        }
    }
}

/** Grün bis −12 dB, Gelb bis −3 dB, darüber Rot – auf die Fader-Skala abgebildet. */
private fun meterBrush(horizontal: Boolean, length: Float): Brush {
    val yellow = dbToPosition(-12f, 6f)
    val red = dbToPosition(-3f, 6f)
    val stops = arrayOf(0f to Color(0xFF2ECC71), yellow to Color(0xFF2ECC71), (yellow + 0.01f) to Color(0xFFF1C40F), red to Color(0xFFF1C40F), (red + 0.01f) to Color(0xFFE74C3C), 1f to Color(0xFFE74C3C))
    return if (horizontal) {
        Brush.horizontalGradient(*stops, startX = 0f, endX = length)
    } else {
        Brush.verticalGradient(*stops.map { (1f - it.first) to it.second }.reversed().toTypedArray(), startY = 0f, endY = length)
    }
}

// endregion

@Composable
internal fun PanelIcon(icon: ImageVector, description: String, enabled: Boolean = true, size: Dp = 34.dp, onClick: () -> Unit) {
    Box(
        Modifier
            .size(size)
            .clip(RoundedCornerShape(8.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = if (enabled) VeColors.TextPrimary else VeColors.TextTertiary.copy(alpha = 0.5f), modifier = Modifier.size(22.dp))
    }
}

@Composable
private fun SmallTextButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(
        Modifier
            .height(24.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(VeColors.SurfaceHigh)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = VeColors.TextSecondary, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = VeColors.TextSecondary)
    }
}

fun formatDb(db: Float, short: Boolean = false): String {
    if (db <= AudioMath.MIN_DB || db.isInfinite()) return if (short) "−∞" else "−∞ dB"
    val text = String.format(Locale.GERMANY, "%+.1f", if (abs(db) < 0.05f) 0f else db).replace('-', '−')
    return if (short) text else "$text dB"
}

fun formatSeconds(us: Long): String = String.format(Locale.GERMANY, "%.2f s", us / 1_000_000f)

fun formatPan(pan: Float): String {
    val percent = (abs(pan) * 100).roundToInt()
    return when {
        percent == 0 -> "C"
        pan < 0 -> "L $percent"
        else -> "R $percent"
    }
}

internal val WarningColor = Color(0xFFFFB020)
