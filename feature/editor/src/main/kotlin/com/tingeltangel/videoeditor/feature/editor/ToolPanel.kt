package com.tingeltangel.videoeditor.feature.editor

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Animation
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CenterFocusWeak
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tingeltangel.videoeditor.core.designsystem.ToolButton
import com.tingeltangel.videoeditor.core.designsystem.VeColors
import com.tingeltangel.videoeditor.core.designsystem.VeTextStyles
import com.tingeltangel.videoeditor.core.model.MediaType
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.SpeedEdits
import com.tingeltangel.videoeditor.core.model.Timecode
import com.tingeltangel.videoeditor.engine.api.PlaybackState
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import androidx.compose.foundation.border
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.focus.onFocusChanged
import com.tingeltangel.videoeditor.core.model.FrameRate
import androidx.compose.foundation.layout.width

/**
 * Einträge der Werkzeugleiste. Welche erscheinen, hängt von der Auswahl ab ([toolbarItems]):
 * allgemeine Werkzeuge ohne Auswahl, Clipwerkzeuge bei Video, Audiowerkzeuge bei Ton,
 * Textwerkzeuge bei Text. Einträge mit [category] öffnen bzw. schließen ein Bedienfeld.
 */
enum class ToolbarItem(
    val label: String,
    val icon: ImageVector,
    val category: ToolCategory? = null,
    val audioTab: AudioTab? = null,
) {
    // Allgemein (keine Auswahl)
    MEDIA("Medien", Icons.Rounded.VideoLibrary),
    IMPORT("Importieren", Icons.Rounded.AddPhotoAlternate),
    TEXT_NEW("Text", Icons.Rounded.TextFields),
    SUBTITLES("Untertitel", Icons.Rounded.Subtitles, ToolCategory.TEXT),
    AUDIO_GENERAL("Audio", Icons.Rounded.GraphicEq, ToolCategory.AUDIO),
    SPLIT("Teilen", Icons.Rounded.ContentCut),
    DELETE("Löschen", Icons.Rounded.Delete),
    PASTE("Einfügen", Icons.Rounded.ContentPaste),
    POSTER("Vorschaubild", Icons.Rounded.Wallpaper),

    // Video- bzw. Bildclip
    CUT("Schnitt", Icons.Rounded.ContentCut, ToolCategory.CUT),
    AUDIO("Audio", Icons.Rounded.GraphicEq, ToolCategory.AUDIO),
    TEXT_FOR_CLIP("Text", Icons.Rounded.TextFields),
    EFFECTS("Effekte", Icons.Rounded.AutoAwesome, ToolCategory.EFFECTS),
    KEYFRAMES("Keyframes", Icons.Rounded.Animation, ToolCategory.KEYFRAMES),
    COLOR("Farbe", Icons.Rounded.Palette, ToolCategory.COLOR),
    MASK("Maske", Icons.Rounded.CenterFocusWeak, ToolCategory.MASK),
    SPEED("Tempo", Icons.Rounded.Speed, ToolCategory.SPEED),
    STABILIZE("Stabilisierung", Icons.Rounded.Vibration, ToolCategory.STABILIZE),
    TRACKING("Tracking", Icons.Rounded.GpsFixed, ToolCategory.TRACKING),
    /** KI-Freistellung: Person mit gestricheltem Umriss und Funken (nicht mit Stabilisierung/Tracking verwechselbar). */
    CUTOUT("KI-Ausschneiden", CutoutIcon, ToolCategory.CUTOUT),

    // Tonclip
    VOLUME("Lautstärke", Icons.AutoMirrored.Rounded.VolumeUp, ToolCategory.AUDIO, AudioTab.CLIP),
    AUDIO_FX("Audioeffekte", Icons.Rounded.Equalizer, ToolCategory.AUDIO, AudioTab.EFFECTS),

    // Text- oder Untertitelclip
    TEXT_EDIT("Text", Icons.Rounded.TextFields, ToolCategory.TEXT),
    ;

    val tag: String get() = "toolbar_" + name.lowercase(Locale.ROOT)
}

/** Einträge für die aktuelle Auswahl – genau eine Leiste. */
fun toolbarItems(state: EditorUiState, kind: SelectionKind = state.selectionKind): List<ToolbarItem> = when (kind) {
    SelectionKind.NONE -> buildList {
        add(ToolbarItem.MEDIA)
        add(ToolbarItem.IMPORT)
        add(ToolbarItem.TEXT_NEW)
        add(ToolbarItem.SUBTITLES)
        add(ToolbarItem.AUDIO_GENERAL)
        add(ToolbarItem.SPLIT)
        add(ToolbarItem.DELETE)
        if (state.hasClipboard) add(ToolbarItem.PASTE)
        add(ToolbarItem.POSTER)
    }
    SelectionKind.VIDEO -> buildList {
        addAll(listOf(ToolbarItem.CUT, ToolbarItem.AUDIO, ToolbarItem.TEXT_FOR_CLIP, ToolbarItem.EFFECTS, ToolbarItem.KEYFRAMES, ToolbarItem.COLOR, ToolbarItem.MASK, ToolbarItem.SPEED))
        // Stabilisierung nur für Video; Tracking auch für Bilder (Kopplung an ein Tracking)
        if (state.motionClip != null) add(ToolbarItem.STABILIZE)
        add(ToolbarItem.TRACKING)
        if (state.motionClip != null) add(ToolbarItem.CUTOUT)
    }
    SelectionKind.AUDIO -> listOf(ToolbarItem.CUT, ToolbarItem.VOLUME, ToolbarItem.AUDIO_FX, ToolbarItem.KEYFRAMES, ToolbarItem.SPEED)
    SelectionKind.TEXT -> buildList {
        add(ToolbarItem.TEXT_EDIT)
        add(ToolbarItem.CUT)
        if (state.keyframeClips.isNotEmpty()) add(ToolbarItem.KEYFRAMES)
        add(ToolbarItem.TRACKING)
    }
}

private fun isEnabled(item: ToolbarItem, project: Project, state: EditorUiState): Boolean = when (item) {
    ToolbarItem.SPLIT, ToolbarItem.DELETE, ToolbarItem.POSTER -> !project.timeline.isEmpty
    ToolbarItem.PASTE -> state.hasClipboard
    else -> true
}

private fun isActive(item: ToolbarItem, state: EditorUiState): Boolean {
    val category = item.category ?: return false
    return state.panelCategory == category && (item.audioTab == null || item.audioTab == state.audioTab)
}

/** Wechsel zwischen den Leisten: die alte blendet ganz aus, bevor die neue erscheint (nie beide sichtbar). */
private fun <S> toolbarTransition(horizontal: Boolean) = { _: androidx.compose.animation.AnimatedContentTransitionScope<S> ->
    val enter = if (horizontal) slideInHorizontally(tween(220, delayMillis = 110)) { -it / 4 } else slideInVertically(tween(220, delayMillis = 110)) { it / 3 }
    (fadeIn(tween(200, delayMillis = 110)) + enter) togetherWith fadeOut(tween(100))
}

/**
 * Die Werkzeugleiste (Hochformat, und oben im Werkzeugbereich im Querformat): eine Zeile mit
 * Symbol und Beschriftung, deren Inhalt der Auswahl folgt. Passen nicht alle Einträge, lässt sich
 * die Zeile waagrecht schieben.
 */
@Composable
fun EditorToolbar(project: Project, state: EditorUiState, actions: EditorActions, modifier: Modifier = Modifier) {
    AnimatedContent(
        targetState = state.selectionKind,
        transitionSpec = toolbarTransition<SelectionKind>(horizontal = false),
        label = "Werkzeugleiste",
        modifier = modifier
            .fillMaxWidth()
            .height(TOOLBAR_HEIGHT)
            .background(VeColors.Surface)
            .testTag("editor_toolbar"),
    ) { kind ->
        val items = toolbarItems(state, kind)
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth().fillMaxHeight().testTag("toolbar_kind_${kind.name.lowercase(Locale.ROOT)}")) {
            // Breite nach Beschriftungslänge verteilen, damit lange Namen (Vorschaubild) nicht abgeschnitten werden
            val units = items.sumOf { it.widthUnits }
            val fits = maxWidth >= DP_PER_UNIT * units
            Row(
                Modifier
                    .fillMaxWidth()
                    .fillMaxHeight()
                    .then(if (fits) Modifier else Modifier.horizontalScroll(rememberScrollState()))
                    .padding(horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                for (item in items) {
                    ToolbarCell(
                        item, isActive(item, state), isEnabled(item, project, state), { actions.onToolbar(item) },
                        if (fits) Modifier.weight(item.widthUnits.toFloat()) else Modifier.widthIn(min = MIN_ITEM_WIDTH).padding(horizontal = 3.dp),
                    )
                }
            }
        }
    }
}

/** Selbe Leiste senkrecht (Querformat-Schnittmodus mit Hochkant-Projekt, linker Rand). */
@Composable
internal fun EditorToolbarRail(project: Project, state: EditorUiState, actions: EditorActions, modifier: Modifier = Modifier) {
    AnimatedContent(
        targetState = state.selectionKind,
        transitionSpec = toolbarTransition<SelectionKind>(horizontal = true),
        label = "Werkzeugleiste senkrecht",
        modifier = modifier.background(VeColors.Surface).testTag("category_rail"),
    ) { kind ->
        val items = toolbarItems(state, kind)
        Column(
            Modifier.fillMaxHeight().verticalScroll(rememberScrollState()).testTag("toolbar_kind_${kind.name.lowercase(Locale.ROOT)}"),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            for (item in items) {
                ToolbarCell(item, isActive(item, state), isEnabled(item, project, state), { actions.onToolbar(item) }, Modifier.fillMaxWidth().heightIn(min = 46.dp), compact = true)
            }
        }
    }
}

@Composable
private fun ToolbarCell(item: ToolbarItem, active: Boolean, enabled: Boolean, onClick: () -> Unit, modifier: Modifier, compact: Boolean = false) {
    val tint = when {
        !enabled -> VeColors.TextTertiary
        active -> VeColors.Accent
        else -> VeColors.TextPrimary
    }
    Column(
        modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(10.dp))
            .background(if (active) VeColors.Accent.copy(alpha = 0.14f) else Color.Transparent)
            .clickable(enabled = enabled, onClick = onClick)
            .semantics {
                role = Role.Button
                selected = active
                if (compact) contentDescription = item.label
            }
            .testTag(item.tag)
            .padding(vertical = if (compact) 4.dp else 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(item.icon, contentDescription = null, tint = tint, modifier = Modifier.size(if (compact) 19.dp else 22.dp))
        Spacer(Modifier.height(if (compact) 2.dp else 4.dp))
        Text(
            item.label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = if (compact) 9.sp else 10.5.sp, letterSpacing = 0.sp),
            color = if (active) VeColors.TextPrimary else if (enabled) VeColors.TextSecondary else VeColors.TextTertiary,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip,
            textAlign = TextAlign.Center,
        )
    }
}

private val TOOLBAR_HEIGHT = 60.dp
private val MIN_ITEM_WIDTH = 50.dp

/** Platzbedarf eines Eintrags in Breiteneinheiten (Beschriftung, mindestens Symbolbreite, plus Rand). */
private val ToolbarItem.widthUnits: Int get() = maxOf(label.length, 5) + 2

/** Mindestbreite je Einheit, ab der alle Einträge ohne Schieben passen. */
private val DP_PER_UNIT = 4.9.dp

/**
 * Hochformat: offenes Bedienfeld (falls eines zur Auswahl gehört) über der Werkzeugleiste.
 * Ohne Bedienfeld bleibt nur die eine Leiste – Vorschau und Timeline bekommen den Platz.
 */
@Composable
fun ToolPanelHorizontal(project: Project, state: EditorUiState, playback: PlaybackState, actions: EditorActions) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(VeColors.Surface),
    ) {
        val panel = state.panelCategory
        if (panel != ToolCategory.EDIT) {
            // Schnitt ist nur eine Reihe Werkzeuge: flach halten, damit die Timeline Platz behält
            val height = if (panel == ToolCategory.CUT) CUT_ROW_HEIGHT else PANEL_HEIGHT
            PanelContent(panel, project, state, playback, actions, Modifier.fillMaxWidth().height(height), scrollableAudio = false)
            HorizontalDivider(color = VeColors.Outline)
        }
        EditorToolbar(project, state, actions)
    }
}

/**
 * Querformat (Werkzeugspalte): dieselbe Leiste oben, darunter das offene Bedienfeld. Ohne
 * Bedienfeld zeigt die Spalte nur die Leiste.
 */
@Composable
fun ToolPanelVertical(project: Project, state: EditorUiState, playback: PlaybackState, actions: EditorActions, modifier: Modifier = Modifier) {
    Column(modifier.background(VeColors.Surface)) {
        ToolbarGrid(project, state, actions)
        HorizontalDivider(color = VeColors.Outline)
        CategoryContent(project, state, playback, actions)
    }
}

/** Leiste als Raster (schmale Werkzeugspalte im Querformat): alle Einträge ohne Schieben erreichbar. */
@Composable
private fun ToolbarGrid(project: Project, state: EditorUiState, actions: EditorActions) {
    AnimatedContent(
        targetState = state.selectionKind,
        transitionSpec = toolbarTransition<SelectionKind>(horizontal = false),
        label = "Werkzeugleiste Raster",
        modifier = Modifier.fillMaxWidth().testTag("editor_toolbar"),
    ) { kind ->
        val items = toolbarItems(state, kind)
        Column(Modifier.fillMaxWidth().padding(4.dp).testTag("toolbar_kind_${kind.name.lowercase(Locale.ROOT)}")) {
            for (row in items.chunked(GRID_COLUMNS)) {
                Row(Modifier.fillMaxWidth().height(54.dp)) {
                    for (item in row) ToolbarCell(item, isActive(item, state), isEnabled(item, project, state), { actions.onToolbar(item) }, Modifier.weight(1f))
                    repeat(GRID_COLUMNS - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

private const val GRID_COLUMNS = 4
private val PANEL_HEIGHT = 258.dp
private val CUT_ROW_HEIGHT = 76.dp

/** Kategorien mit eigenem Bedienfeld (alle außer „nur Leiste“). */
internal val ToolCategory.hasPanel: Boolean get() = this != ToolCategory.EDIT

/** Inhalt der Werkzeugspalte (Querformat): das offene Bedienfeld oder ein Hinweis. */
@Composable
internal fun ColumnScope.CategoryContent(project: Project, state: EditorUiState, playback: PlaybackState, actions: EditorActions) {
    val panel = state.panelCategory
    if (panel == ToolCategory.EDIT) {
        Text(
            when (state.selectionKind) {
                SelectionKind.NONE -> "Tippe einen Clip in der Timeline an – dann erscheinen hier seine Werkzeuge."
                else -> "Werkzeug oben wählen."
            },
            style = MaterialTheme.typography.labelSmall,
            color = VeColors.TextTertiary,
            modifier = Modifier.padding(12.dp),
        )
        return
    }
    PanelContent(panel, project, state, playback, actions, Modifier.fillMaxWidth().weight(1f), scrollableAudio = true)
}

@Composable
private fun PanelContent(panel: ToolCategory, project: Project, state: EditorUiState, playback: PlaybackState, actions: EditorActions, modifier: Modifier, scrollableAudio: Boolean) {
    when (panel) {
        ToolCategory.AUDIO -> AudioPanel(project, state, playback, actions, modifier, scrollable = scrollableAudio)
        ToolCategory.COLOR -> ColorPanel(project, state, actions, modifier)
        ToolCategory.EFFECTS -> VideoFxPanel(project, state, actions, modifier, playback.positionUs)
        ToolCategory.KEYFRAMES -> KeyframePanel(project, state, playback, actions, modifier)
        ToolCategory.TEXT -> TextPanel(project, state, playback, actions, modifier)
        ToolCategory.MASK -> MaskPanel(project, state, playback, actions, modifier)
        ToolCategory.CUT -> CutPanel(project, state, actions, modifier, singleRow = !scrollableAudio)
        ToolCategory.SPEED -> SpeedPanel(project, state, actions, modifier)
        ToolCategory.STABILIZE -> StabilizePanel(project, state, actions, modifier)
        ToolCategory.TRACKING -> TrackingPanel(project, state, playback, actions, modifier)
        ToolCategory.CUTOUT -> CutoutPanel(project, state, actions, modifier)
        ToolCategory.EDIT -> Unit
    }
}

// region Schnitt

private val CUT_TOOLS = listOf(
    EditorTool.SPLIT, EditorTool.DELETE, EditorTool.RIPPLE_DELETE, EditorTool.TRIM_START, EditorTool.TRIM_END,
    EditorTool.COPY, EditorTool.PASTE, EditorTool.DUPLICATE, EditorTool.NUDGE_BACK, EditorTool.NUDGE_FORWARD,
    EditorTool.LINK, EditorTool.POSTER, EditorTool.REPLACE,
)

private fun isToolEnabled(tool: EditorTool, project: Project, state: EditorUiState): Boolean = when (tool) {
    EditorTool.SPLIT, EditorTool.TRIM_START, EditorTool.TRIM_END, EditorTool.POSTER -> !project.timeline.isEmpty
    EditorTool.DELETE, EditorTool.RIPPLE_DELETE, EditorTool.COPY, EditorTool.DUPLICATE,
    EditorTool.NUDGE_BACK, EditorTool.NUDGE_FORWARD, EditorTool.LINK,
    -> state.hasSelection
    EditorTool.PASTE -> state.hasClipboard
    EditorTool.DETACH_AUDIO -> state.selectionHasLink
    else -> true
}

/** „Verknüpfen“ zeigt „Lösen“, wenn die Auswahl bereits verknüpft ist. */
private fun toolLabel(tool: EditorTool, state: EditorUiState): String =
    if (tool == EditorTool.LINK && state.selectionHasLink) "Lösen" else tool.label

private fun toolIcon(tool: EditorTool, state: EditorUiState) =
    if (tool == EditorTool.LINK && state.selectionHasLink) EditorTool.DETACH_AUDIO.icon else tool.icon

/** Bedienfeld „Schnitt“: alle Schnittwerkzeuge für die Auswahl als Raster (ohne Schieben). */
@Composable
private fun CutPanel(project: Project, state: EditorUiState, actions: EditorActions, modifier: Modifier, singleRow: Boolean) {
    if (singleRow) {
        // Hochformat: eine schiebbare Reihe direkt über der Leiste
        Row(
            modifier.testTag("cut_panel").horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (tool in CUT_TOOLS) {
                ToolButton(
                    icon = toolIcon(tool, state),
                    label = toolLabel(tool, state),
                    onClick = { actions.onToolClick(tool) },
                    enabled = isToolEnabled(tool, project, state),
                    comingSoon = !tool.available,
                )
            }
        }
        return
    }
    androidx.compose.foundation.layout.BoxWithConstraints(modifier.testTag("cut_panel")) {
        val columns = (maxWidth / 72.dp).toInt().coerceIn(3, 6)
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(6.dp)) {
            for (row in CUT_TOOLS.chunked(columns)) {
                Row(Modifier.fillMaxWidth()) {
                    for (tool in row) {
                        ToolButton(
                            icon = toolIcon(tool, state),
                            label = toolLabel(tool, state),
                            onClick = { actions.onToolClick(tool) },
                            enabled = isToolEnabled(tool, project, state),
                            comingSoon = !tool.available,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

// endregion

// region Tempo

/**
 * Bedienfeld „Tempo“: Stufen 10 % … 400 % (100 % = Standard, hervorgehoben), stufenloser Regler
 * (logarithmisch, 1 %-Raster) und Eingabefeld, Zurücksetzen, „KI-Frame-Interpolation“ (nur Video)
 * und „Tonhöhe beibehalten“. Gilt für die Auswahl samt verknüpftem Bild bzw. Ton.
 */
@Composable
private fun SpeedPanel(project: Project, state: EditorUiState, actions: EditorActions, modifier: Modifier) {
    val clip = state.speedClip
    Column(modifier.testTag("speed_panel").verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp)) {
        if (clip == null) {
            Text("Wähle einen Video- oder Tonclip aus.", style = MaterialTheme.typography.bodySmall, color = VeColors.TextSecondary)
            return@Column
        }
        val fps = project.settings.frameRate
        val normal = clip.speed == 1f
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Tempo ${SpeedEdits.label(clip.speed)}" + if (normal) " · Standard" else "",
                style = MaterialTheme.typography.titleSmall,
                color = VeColors.TextPrimary,
                modifier = Modifier.testTag("speed_value"),
            )
            Spacer(Modifier.weight(1f))
            Text(
                "Länge ${Timecode.format(clip.durationUs, fps)}",
                style = VeTextStyles.TimecodeSmall,
                color = VeColors.TextSecondary,
                modifier = Modifier.testTag("speed_length"),
            )
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (normal) Color.Transparent else VeColors.SurfaceHigh)
                    .clickable(enabled = !normal) { actions.onSpeed(SpeedEdits.DEFAULT_SPEED) }
                    .semantics { contentDescription = "Tempo auf 100 % zurücksetzen" }
                    .testTag("speed_reset")
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            ) {
                Text("100 %", style = MaterialTheme.typography.labelMedium, color = if (normal) VeColors.TextTertiary else VeColors.Accent)
            }
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (preset in SpeedEdits.PRESETS) {
                val selected = SpeedEdits.same(clip.speed, preset)
                val standard = preset == SpeedEdits.DEFAULT_SPEED
                Box(
                    Modifier
                        .height(32.dp)
                        .widthIn(min = 50.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (selected) VeColors.Accent.copy(alpha = 0.22f) else VeColors.SurfaceHigh)
                        .then(if (standard) Modifier.border(1.dp, VeColors.Accent.copy(alpha = 0.7f), RoundedCornerShape(16.dp)) else Modifier)
                        .clickable { actions.onSpeed(preset) }
                        .semantics { this.selected = selected }
                        .testTag("speed_preset_${SpeedEdits.percent(preset)}")
                        .padding(horizontal = 9.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        SpeedEdits.label(preset),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = if (standard) FontWeight.Bold else FontWeight.Medium),
                        color = if (selected) VeColors.Accent else VeColors.TextPrimary,
                    )
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            // Logarithmisch: 10 % … 100 % … 400 %, Raster 1 %
            val min = log2(SpeedEdits.MIN_SPEED)
            val max = log2(SpeedEdits.MAX_SPEED)
            Slider(
                value = log2(clip.speed).coerceIn(min, max),
                onValueChange = { v -> actions.onSpeed((2.0.pow(v.toDouble()) * 100).roundToInt() / 100f) },
                valueRange = min..max,
                colors = SliderDefaults.colors(thumbColor = VeColors.TextPrimary, activeTrackColor = VeColors.Accent),
                modifier = Modifier.weight(1f).semantics { contentDescription = "Tempo"; stateDescription = SpeedEdits.label(clip.speed) },
            )
            Spacer(Modifier.width(8.dp))
            SpeedInput(clip.speed, onCommit = { percent -> actions.onSpeed(percent / 100f) })
        }
        if (SpeedEdits.supportsInterpolation(clip)) {
            val status by actions.interpolationStatus.collectAsState()
            val share = remember(clip.speed, fps) { interpolatedShareLabel(clip.speed, fps) }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("KI-Frame-Interpolation", style = MaterialTheme.typography.labelLarge, color = VeColors.TextPrimary)
                    val progress = status.previewProgress[clip.id]
                    Text(
                        when {
                            status.problem != null && !status.available && clip.interpolateFrames -> status.problem!!
                            !clip.interpolateFrames -> "Aus: Quellbilder werden wiederholt (herkömmliche Zeitlupe)"
                            clip.speed >= 1f -> "Wirkt bei Zeitlupe (unter 100 %)"
                            progress != null && progress < 1f -> "RIFE berechnet Zwischenbilder für die Vorschau: ${(progress * 100).roundToInt()} %$share"
                            else -> "RIFE-Zwischenbilder aktiv$share" + if (status.backend.isNotEmpty()) " · ${status.backend}" else ""
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = VeColors.TextTertiary,
                        modifier = Modifier.testTag("speed_interpolation_status"),
                    )
                }
                Switch(checked = clip.interpolateFrames, onCheckedChange = actions.onInterpolation, modifier = Modifier.testTag("speed_interpolation"))
            }
        }
        val hasAudio = clip.type == MediaType.AUDIO || state.selectedClipIds.any { project.timeline.findClip(it)?.type == MediaType.AUDIO }
        if (hasAudio) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("Tonhöhe beibehalten", style = MaterialTheme.typography.labelLarge, color = VeColors.TextPrimary)
                    val audio = state.selectedClipIds.mapNotNull { project.timeline.findClip(it) }.firstOrNull { it.type == MediaType.AUDIO } ?: clip
                    Text(
                        if (audio.preservePitch) "Stimmen klingen bei jedem Tempo natürlich (Time-Stretch)" else "Ton wird höher bzw. tiefer, wie ein schneller laufendes Band",
                        style = MaterialTheme.typography.labelSmall,
                        color = VeColors.TextTertiary,
                    )
                }
                val audio = state.selectedClipIds.mapNotNull { project.timeline.findClip(it) }.firstOrNull { it.type == MediaType.AUDIO } ?: clip
                Switch(checked = audio.preservePitch, onCheckedChange = actions.onPreservePitch, modifier = Modifier.testTag("speed_preserve_pitch"))
            }
        }
        Text(
            "Quelle ${Timecode.format(clip.sourceDurationUs, fps)} bleibt gleich; spätere Clips der Spur (und ihr verknüpfter Ton) rücken nach. Keyframes bleiben am Inhalt.",
            style = MaterialTheme.typography.labelSmall,
            color = VeColors.TextTertiary,
            modifier = Modifier.padding(top = 4.dp).alpha(0.9f),
        )
    }
}

private fun log2(v: Float): Float = (ln(v.toDouble()) / ln(2.0)).toFloat()

/** „ · 3 von 4 Bildern neu“ – Anteil der Zwischenbilder bei gleicher Quell- und Projektbildrate. */
private fun interpolatedShareLabel(speed: Float, fps: FrameRate): String {
    if (speed >= 1f) return ""
    val perSource = 1f / speed
    return if (perSource >= 1.5f) " · bei gleicher Bildrate ${(perSource - 1).roundToInt()} von ${perSource.roundToInt()} Bildern neu" else ""
}

/** Eingabefeld für das Tempo in Prozent (10–400), übernimmt mit „Fertig“ oder beim Verlassen. */
@Composable
private fun SpeedInput(speed: Float, onCommit: (Int) -> Unit) {
    val current = SpeedEdits.percent(speed)
    var text by remember(current) { mutableStateOf(current.toString()) }
    val focus = LocalFocusManager.current
    fun commit() {
        val value = text.trim().toIntOrNull()
        if (value == null) {
            text = current.toString()
            return
        }
        val clamped = value.coerceIn(SpeedEdits.percent(SpeedEdits.MIN_SPEED), SpeedEdits.percent(SpeedEdits.MAX_SPEED))
        text = clamped.toString()
        if (clamped != current) onCommit(clamped)
    }
    Row(
        Modifier
            .width(84.dp)
            .height(40.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(VeColors.SurfaceHigh)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.compose.foundation.text.BasicTextField(
            value = text,
            onValueChange = { v -> text = v.filter { it.isDigit() }.take(3) },
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = VeColors.TextPrimary, textAlign = TextAlign.End),
            cursorBrush = androidx.compose.ui.graphics.SolidColor(VeColors.Accent),
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number, imeAction = androidx.compose.ui.text.input.ImeAction.Done),
            keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { commit(); focus.clearFocus() }),
            modifier = Modifier
                .weight(1f)
                .onFocusChanged { if (!it.isFocused) commit() }
                .semantics { contentDescription = "Tempo in Prozent" }
                .testTag("speed_input"),
        )
        Text(" %", style = MaterialTheme.typography.bodyMedium, color = VeColors.TextSecondary)
    }
}

// endregion
