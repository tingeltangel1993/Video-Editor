package com.tingeltangel.videoeditor.feature.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.tingeltangel.videoeditor.core.designsystem.VeColors
import com.tingeltangel.videoeditor.core.model.FrameRate
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.SfxLibrary
import com.tingeltangel.videoeditor.core.model.SfxLibraryOps
import com.tingeltangel.videoeditor.core.model.SoundEffect
import com.tingeltangel.videoeditor.core.model.Timecode
import com.tingeltangel.videoeditor.core.model.TimelineOps
import com.tingeltangel.videoeditor.core.model.TrackType
import com.tingeltangel.videoeditor.engine.api.PlaybackState
import com.tingeltangel.videoeditor.feature.sfx.EnsureWaveform
import com.tingeltangel.videoeditor.feature.sfx.SfxCategoryFilter
import com.tingeltangel.videoeditor.feature.sfx.SfxColor
import com.tingeltangel.videoeditor.feature.sfx.SfxPreviewState
import com.tingeltangel.videoeditor.feature.sfx.SfxRow
import com.tingeltangel.videoeditor.feature.sfx.SfxWaveform
import com.tingeltangel.videoeditor.feature.sfx.SfxWaveforms
import com.tingeltangel.videoeditor.feature.sfx.formatSfxDuration
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.roundToInt

/** Bibliothek, Wellenformen und Anhör-Zustand für den Editor. */
class SfxFeeds(
    val library: StateFlow<SfxLibrary>,
    val waveforms: SfxWaveforms,
    val preview: StateFlow<SfxPreviewState>,
) {
    companion object {
        val Idle = SfxFeeds(MutableStateFlow(SfxLibrary()), SfxWaveforms { null }, MutableStateFlow(SfxPreviewState()))
    }
}

val LocalSfxFeeds = staticCompositionLocalOf { SfxFeeds.Idle }

/** Ziel unter dem Finger: Audiospur und Zeitpunkt. */
data class SfxDropTarget(val trackId: String, val timeUs: Long)

/**
 * Ziehen eines Soundeffekts aus der Bibliothek in die Timeline. Positionen sind Bildschirm-
 * koordinaten der Compose-Wurzel; Spurflächen melden sich mit einer Umrechnung (Ort → Spur, Zeit) an.
 */
class SfxDragState {
    var effect by mutableStateOf<SoundEffect?>(null)
        private set
    var position by mutableStateOf(Offset.Zero)
        private set
    var hover by mutableStateOf<SfxDropTarget?>(null)
        private set

    private val targets = LinkedHashMap<String, (Offset) -> SfxDropTarget?>()

    fun register(key: String, resolve: (Offset) -> SfxDropTarget?) {
        targets[key] = resolve
    }

    fun unregister(key: String) {
        targets.remove(key)
    }

    private fun resolve(at: Offset): SfxDropTarget? = targets.values.firstNotNullOfOrNull { it(at) }

    fun start(effect: SoundEffect, at: Offset) {
        this.effect = effect
        position = at
        hover = resolve(at)
    }

    fun move(delta: Offset) {
        if (effect == null) return
        position += delta
        hover = resolve(position)
    }

    /** Loslassen: gezogener Soundeffekt und Ziel (null = keine Audiospur getroffen). */
    fun end(): Pair<SoundEffect, SfxDropTarget?>? {
        val dragged = effect ?: return null
        val target = hover
        effect = null
        hover = null
        return dragged to target
    }

    fun cancel() {
        effect = null
        hover = null
    }
}

val LocalSfxDrag = staticCompositionLocalOf { SfxDragState() }

/** Spurfläche als Ablageziel anmelden (Übersicht und Einzelspur je einmal). */
@Composable
internal fun RegisterSfxDropTarget(key: String, resolve: (Offset) -> SfxDropTarget?) {
    val drag = LocalSfxDrag.current
    DisposableEffect(drag, key) {
        drag.register(key, resolve)
        onDispose { drag.unregister(key) }
    }
}

/** Schwebende Karte mit Name, Wellenform und Ziel, solange ein Soundeffekt gezogen wird. */
@Composable
internal fun SfxDragOverlay(drag: SfxDragState, frameRate: FrameRate?) {
    val effect = drag.effect ?: return
    var origin by remember { mutableStateOf(Offset.Zero) }
    val waveforms = LocalSfxFeeds.current.waveforms
    Box(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned { origin = it.positionInRoot() },
    ) {
        val hover = drag.hover
        Column(
            Modifier
                .offset { IntOffset((drag.position.x - origin.x - 70.dp.toPx()).roundToInt(), (drag.position.y - origin.y - 76.dp.toPx()).roundToInt()) }
                .width(150.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(VeColors.SurfaceRaised.copy(alpha = 0.95f))
                .border(1.5.dp, if (hover != null) SfxColor else VeColors.OutlineStrong, RoundedCornerShape(10.dp))
                .padding(8.dp)
                .testTag("sfx_drag_ghost"),
        ) {
            Text(effect.name, style = MaterialTheme.typography.labelMedium, color = VeColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            SfxWaveform(waveforms[effect], null, Modifier.fillMaxWidth().height(20.dp).padding(vertical = 3.dp))
            Text(
                if (hover != null && frameRate != null) "${hover.trackId} · ${Timecode.format(hover.timeUs, frameRate)}" else "Auf eine Audiospur ziehen",
                style = MaterialTheme.typography.labelSmall,
                color = if (hover != null) SfxColor else VeColors.TextTertiary,
                maxLines = 1,
            )
        }
    }
}

/**
 * „SFX“ im Audio-Bereich: Bibliothek durchsuchen, anhören, antippen → „Zur Timeline hinzufügen“,
 * lange drücken und auf eine Audiospur ziehen.
 */
@Composable
internal fun SfxEditorPanel(
    project: Project,
    state: EditorUiState,
    playback: PlaybackState,
    actions: EditorActions,
    modifier: Modifier,
) {
    val feeds = LocalSfxFeeds.current
    val library by feeds.library.collectAsState()
    val preview by feeds.preview.collectAsState()
    val drag = LocalSfxDrag.current
    var adding by remember { mutableStateOf<SoundEffect?>(null) }

    Column(modifier.testTag("sfx_panel")) {
        if (library.effects.isEmpty()) {
            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "Noch keine Soundeffekte. Importiere eigene Soundeffekte (${SfxLibraryOps.SUPPORTED_LABEL}) in der SFX-Bibliothek – sie stehen dann in jedem Projekt bereit.",
                    style = MaterialTheme.typography.bodySmall,
                    color = VeColors.TextSecondary,
                )
                TextButton(onClick = actions.onOpenSfxLibrary) { Text("SFX-Bibliothek öffnen") }
            }
            return@Column
        }
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier
                    .weight(1f)
                    .height(32.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(VeColors.SurfaceHigh)
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Search, contentDescription = null, tint = VeColors.TextTertiary, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Box(Modifier.weight(1f)) {
                    if (state.sfxQuery.isEmpty()) Text("Suchen", style = MaterialTheme.typography.bodySmall, color = VeColors.TextTertiary)
                    BasicTextField(
                        value = state.sfxQuery,
                        onValueChange = actions.onSfxQuery,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodySmall.copy(color = VeColors.TextPrimary),
                        cursorBrush = SolidColor(VeColors.Accent),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("sfx_panel_search"),
                    )
                }
            }
            TextButton(onClick = actions.onOpenSfxLibrary) { Text("Verwalten", style = MaterialTheme.typography.labelMedium) }
        }
        SfxCategoryFilter(library.categories, state.sfxCategory, actions.onSfxCategory)
        val visible = SfxLibraryOps.search(library, state.sfxQuery, state.sfxCategory)
        if (visible.isEmpty()) {
            Text("Keine Treffer", style = MaterialTheme.typography.bodySmall, color = VeColors.TextSecondary, modifier = Modifier.padding(12.dp))
        }
        LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
            items(visible, key = { it.id }) { effect ->
                EnsureWaveform(feeds.waveforms, effect)
                var origin by remember { mutableStateOf(Offset.Zero) }
                SfxRow(
                    effect = effect,
                    waveform = feeds.waveforms[effect],
                    playing = preview.isPlaying(effect.id),
                    progress = preview.progressOf(effect.id),
                    onTogglePlay = { actions.onToggleSfxPreview(effect.id) },
                    onClick = { adding = effect },
                    compact = true,
                    modifier = Modifier
                        .onGloballyPositioned { origin = it.positionInRoot() }
                        .pointerInputDrag(effect, drag, { origin }, actions)
                        .semantics { contentDescription = "Soundeffekt ${effect.name}" },
                )
            }
        }
        Text(
            "Antippen: zur Timeline hinzufügen · lange drücken und auf eine Audiospur ziehen",
            style = MaterialTheme.typography.labelSmall,
            color = VeColors.TextTertiary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp),
        )
    }

    adding?.let { effect ->
        SfxAddDialog(
            project = project,
            effect = effect,
            playheadUs = playback.positionUs,
            playing = preview.isPlaying(effect.id),
            onPreview = { actions.onToggleSfxPreview(effect.id) },
            onAdd = { trackId ->
                actions.onAddSfx(effect.id, trackId, playback.positionUs)
                adding = null
            },
            onDismiss = { adding = null },
        )
    }
}

/** Langes Drücken startet das Ziehen; Loslassen über einer Audiospur fügt dort ein. */
private fun Modifier.pointerInputDrag(
    effect: SoundEffect,
    drag: SfxDragState,
    origin: () -> Offset,
    actions: EditorActions,
): Modifier = this.then(
    Modifier.pointerInput(effect.id) {
        detectDragGesturesAfterLongPress(
            onDragStart = { offset -> drag.start(effect, origin() + offset) },
            onDrag = { change, amount ->
                change.consume()
                drag.move(amount)
            },
            onDragEnd = {
                val (dragged, target) = drag.end() ?: return@detectDragGesturesAfterLongPress
                if (target != null) actions.onAddSfx(dragged.id, target.trackId, target.timeUs) else actions.onSfxDropMissed()
            },
            onDragCancel = { drag.cancel() },
        )
    },
)

/** „Zur Timeline hinzufügen“: Audiospur wählen, Einfügen am Abspielkopf. */
@Composable
private fun SfxAddDialog(
    project: Project,
    effect: SoundEffect,
    playheadUs: Long,
    playing: Boolean,
    onPreview: () -> Unit,
    onAdd: (trackId: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val audioTracks = project.timeline.tracks.filter { it.type == TrackType.AUDIO }
    val suggested = audioTracks.firstOrNull { !it.isLocked && TimelineOps.isFree(it, playheadUs, effect.durationUs) }
        ?: audioTracks.firstOrNull { !it.isLocked }
    var trackId by remember(effect.id) { mutableStateOf(suggested?.id) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = VeColors.SurfaceRaised,
        title = { Text("Zur Timeline hinzufügen") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = SfxColor, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(effect.name, style = MaterialTheme.typography.titleSmall, color = VeColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "${formatSfxDuration(effect.durationUs)} · ${effect.formatLabel}",
                            style = MaterialTheme.typography.labelSmall,
                            color = VeColors.TextTertiary,
                        )
                    }
                    TextButton(onClick = onPreview) { Text(if (playing) "Pause" else "Anhören") }
                }
                Text("Audiospur", style = MaterialTheme.typography.labelMedium, color = VeColors.TextSecondary)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    audioTracks.forEach { track ->
                        val selected = track.id == trackId
                        val free = TimelineOps.isFree(track, playheadUs, effect.durationUs)
                        Row(
                            Modifier
                                .height(34.dp)
                                .clip(RoundedCornerShape(17.dp))
                                .background(if (selected) VeColors.Accent.copy(alpha = 0.25f) else VeColors.SurfaceHigh)
                                .border(1.dp, if (selected) VeColors.Accent else Color.Transparent, RoundedCornerShape(17.dp))
                                .clickable(enabled = !track.isLocked) { trackId = track.id }
                                .semantics(mergeDescendants = true) { contentDescription = "Spur ${track.id}" }
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (track.isLocked) Icon(Icons.Rounded.Lock, contentDescription = null, tint = VeColors.TextTertiary, modifier = Modifier.size(14.dp))
                            Text(
                                track.name,
                                style = MaterialTheme.typography.labelLarge,
                                color = when {
                                    track.isLocked -> VeColors.TextTertiary
                                    !free -> VeColors.TextSecondary
                                    else -> VeColors.TextPrimary
                                },
                            )
                        }
                    }
                }
                val chosen = audioTracks.firstOrNull { it.id == trackId }
                Text(
                    buildString {
                        append("Am Abspielkopf ${Timecode.format(playheadUs, project.settings.frameRate)}")
                        if (chosen != null && !TimelineOps.isFree(chosen, playheadUs, effect.durationUs)) append(" – ${chosen.id} ist dort belegt, der Soundeffekt weicht auf die nächste freie Spur aus")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = VeColors.TextSecondary,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { trackId?.let(onAdd) }, enabled = trackId != null) { Text("Hinzufügen") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

/** Für die Spurfläche: Rechteck des gezogenen Soundeffekts auf seiner Zielspur. */
internal fun sfxGhostRect(drag: SfxDragState, trackId: String, left: (Long) -> Float, top: Float, height: Float): Rect? {
    val effect = drag.effect ?: return null
    val hover = drag.hover?.takeIf { it.trackId == trackId } ?: return null
    return Rect(left(hover.timeUs), top, left(hover.timeUs + effect.durationUs), top + height)
}
