package com.tingeltangel.videoeditor.feature.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatAlignLeft
import androidx.compose.material.icons.automirrored.rounded.FormatAlignRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Diamond
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.FontDownload
import androidx.compose.material.icons.rounded.FormatAlignCenter
import androidx.compose.material.icons.rounded.FormatBold
import androidx.compose.material.icons.rounded.FormatItalic
import androidx.compose.material.icons.rounded.FormatUnderlined
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.tingeltangel.videoeditor.core.designsystem.VeColors
import com.tingeltangel.videoeditor.core.designsystem.VeTextStyles
import com.tingeltangel.videoeditor.core.model.Clip
import com.tingeltangel.videoeditor.core.model.KeyframeEdits
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.SubtitleEdits
import com.tingeltangel.videoeditor.core.model.SubtitleStyle
import com.tingeltangel.videoeditor.core.model.TextAlign
import com.tingeltangel.videoeditor.core.model.TextAnimation
import com.tingeltangel.videoeditor.core.model.TextRendering
import com.tingeltangel.videoeditor.core.model.TextStyle
import com.tingeltangel.videoeditor.core.model.Timecode
import com.tingeltangel.videoeditor.core.model.TrackType
import com.tingeltangel.videoeditor.core.model.TransformParam
import com.tingeltangel.videoeditor.core.model.lookAtTimeline
import com.tingeltangel.videoeditor.engine.api.PlaybackState
import com.tingeltangel.videoeditor.engine.api.text.FontInfo
import com.tingeltangel.videoeditor.engine.api.text.SpeechLanguages
import com.tingeltangel.videoeditor.engine.api.text.SpeechModel
import com.tingeltangel.videoeditor.engine.api.text.TranscriptionState
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

/** Reiter des Text-Bereichs. */
enum class TextTab(val label: String) {
    TEXT("Text"),
    STYLE("Stil"),
    ANIMATION("Animation"),
    POSITION("Position"),
}

/** Alle Aktionen rund um Texte und Untertitel (Teil von [EditorActions]). */
class TextActions(
    val onAddText: () -> Unit = {},
    val onSetText: (String) -> Unit = {},
    val onStyle: (key: String, transform: (TextStyle) -> TextStyle) -> Unit = { _, _ -> },
    val onAnimation: (entering: Boolean, animation: TextAnimation, durationUs: Long?) -> Unit = { _, _, _ -> },
    val onTransform: (TransformParam, Float) -> Unit = { _, _ -> },
    val onToggleKeyframe: (TransformParam) -> Unit = {},
    val onMoveBy: (dx: Float, dy: Float) -> Unit = { _, _ -> },
    val onScaleBy: (Float) -> Unit = {},
    val onTab: (TextTab) -> Unit = {},
    val onImportFont: () -> Unit = {},
    val onDeleteFont: (String) -> Unit = {},
    val onAddSubtitle: () -> Unit = {},
    val onOpenSubtitle: (String) -> Unit = {},
    val onCloseSubtitle: () -> Unit = {},
    val onSubtitleText: (clipId: String, text: String) -> Unit = { _, _ -> },
    val onSubtitleTimes: (clipId: String, startUs: Long, endUs: Long) -> Unit = { _, _, _ -> },
    val onShiftSubtitle: (clipId: String, deltaUs: Long) -> Unit = { _, _ -> },
    val onSplitSubtitle: (String) -> Unit = {},
    val onMergeNext: (String) -> Unit = {},
    val onMergeSelected: () -> Unit = {},
    val onDeleteSubtitle: (String) -> Unit = {},
    val onUseGlobal: (clipId: String, global: Boolean) -> Unit = { _, _ -> },
    val onResetAllToGlobal: () -> Unit = {},
    val onGlobalStyleOpen: (Boolean) -> Unit = {},
    val onGlobalStyle: (key: String, transform: (SubtitleStyle) -> SubtitleStyle) -> Unit = { _, _ -> },
    val onImportSrt: () -> Unit = {},
    val onExportSrt: () -> Unit = {},
    val onAutoOpen: (Boolean) -> Unit = {},
    val onDownloadModel: (String) -> Unit = {},
    val onCancelDownload: () -> Unit = {},
    val onImportModel: () -> Unit = {},
    val onDeleteModel: (String) -> Unit = {},
    val onStartTranscription: (modelId: String, trackId: String?, language: String?, selectionOnly: Boolean, replace: Boolean) -> Unit = { _, _, _, _, _ -> },
    val onCancelTranscription: () -> Unit = {},
)

private val SWATCHES = listOf(
    0xFFFFFFFF, 0xFF000000, 0xFFFFD400, 0xFFFF9F1C, 0xFFE63946, 0xFFFF5DA2,
    0xFF8E7CFF, 0xFF3A86FF, 0xFF2EC4B6, 0xFF70E000, 0xFF9AA0A6, 0xFF4A4E54,
).map { it.toInt() }

/** Schriftfamilie für die Live-Vorschau im Auswahlfeld (Fehler → Systemschrift). */
@Composable
private fun rememberFontFamily(font: FontInfo?): FontFamily {
    val context = LocalContext.current
    return remember(font?.id, font?.filePath, font?.assetPath) {
        runCatching {
            val file = font?.filePath
            val asset = font?.assetPath
            when {
                file != null -> FontFamily(Font(File(file)))
                asset != null -> FontFamily(Font(asset, context.assets))
                else -> FontFamily.Default
            }
        }.getOrDefault(FontFamily.Default)
    }
}

/** Text-Bereich: Text/Untertitel hinzufügen, automatische Untertitel, Bearbeitung des ausgewählten Textes. */
@Composable
fun TextPanel(project: Project, state: EditorUiState, playback: PlaybackState, actions: EditorActions, modifier: Modifier = Modifier) {
    val text = actions.text
    val clip = state.selectedTextClip
    val subtitle = state.selectedIsSubtitle
    Column(modifier.background(VeColors.Surface).testTag("text_panel")) {
        // Schnellzugriff
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ActionChip(Icons.Rounded.TextFields, "Text hinzufügen", "text_add", accent = true, onClick = text.onAddText)
            ActionChip(Icons.Rounded.AutoAwesome, "Automatische Untertitel", "subtitle_auto", accent = true) { text.onAutoOpen(true) }
            ActionChip(Icons.Rounded.Subtitles, "Untertitel hinzufügen", "subtitle_add", onClick = text.onAddSubtitle)
            ActionChip(Icons.Rounded.Palette, "Alle Untertitel formatieren", "subtitle_global") { text.onGlobalStyleOpen(true) }
            ActionChip(Icons.Rounded.FileOpen, "SRT importieren", "srt_import", onClick = text.onImportSrt)
            ActionChip(Icons.Rounded.UploadFile, "SRT exportieren", "srt_export", onClick = text.onExportSrt)
        }
        HorizontalDivider(color = VeColors.Outline)
        if (clip == null || clip.text == null) {
            val subs = SubtitleEdits.subtitles(project.timeline)
            Box(Modifier.fillMaxWidth().weight(1f).padding(16.dp), contentAlignment = Alignment.Center) {
                Text(
                    buildString {
                        append("Wähle einen Text oder Untertitel in der Timeline – oder füge einen neuen hinzu.")
                        if (subs.isNotEmpty()) append("\n${subs.size} Untertitel im Projekt.")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = VeColors.TextTertiary,
                )
            }
            return@Column
        }
        val content = clip.text!!
        val global = content.useGlobalStyle
        val style = if (global) project.timeline.subtitleStyle.style else content.style
        // Kopf: Art, Zeit, Untertitel-Optionen
        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${if (subtitle) "Untertitel" else "Text"} · ${Timecode.format(clip.startUs, project.settings.frameRate)}–${Timecode.format(clip.endUs, project.settings.frameRate)}",
                style = MaterialTheme.typography.labelSmall,
                color = VeColors.TextSecondary,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
            if (subtitle) {
                Text("Eigener Stil", style = MaterialTheme.typography.labelSmall, color = VeColors.TextSecondary)
                Switch(
                    checked = !global,
                    onCheckedChange = { own -> text.onUseGlobal(clip.id, !own) },
                    modifier = Modifier.padding(start = 4.dp).height(24.dp).semantics { contentDescription = "Eigener Stil für diesen Untertitel" },
                )
                TextButton(onClick = { text.onOpenSubtitle(clip.id) }, modifier = Modifier.testTag("subtitle_edit_open")) { Text("Zeiten") }
            }
        }
        // Reiter
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextTab.entries.forEach { tab ->
                PillTab(tab.label, tab == state.textTab, "text_tab_${tab.name.lowercase(Locale.ROOT)}") { text.onTab(tab) }
            }
        }
        if (global && subtitle) {
            Text(
                "Gemeinsamer Stil: Änderungen gelten für alle Untertitel ohne eigenen Stil.",
                style = MaterialTheme.typography.labelSmall,
                color = VeColors.TrackSubtitleLabel,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
            )
        }
        // Jeder Reiter beginnt oben (eigener Bildlauf je Reiter)
        val scroll = androidx.compose.runtime.key(state.textTab) { rememberScrollState() }
        Column(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(scroll)
                .padding(horizontal = 10.dp, vertical = 4.dp),
        ) {
            when (state.textTab) {
                TextTab.TEXT -> {
                    TextContentField(clip.id, content.text, state.textFocusRequest, text.onSetText)
                    Spacer(Modifier.height(6.dp))
                    FontPicker(state.fonts, style.fontId, onPick = { id -> text.onStyle("font") { it.copy(fontId = id) } }, onImport = text.onImportFont, onDelete = text.onDeleteFont)
                    FormatRow(style) { key, t -> text.onStyle(key, t) }
                    LookSlider("Größe", style.sizePt, TextStyle.MIN_SIZE, 200f, if (subtitle) TextStyle.SUBTITLE.sizePt else 72f, "${style.sizePt.roundToInt()} pt", "Schriftgröße") { v ->
                        text.onStyle("size") { it.copy(sizePt = v) }
                    }
                }
                TextTab.STYLE -> StyleControls(style) { key, t -> text.onStyle(key, t) }
                TextTab.ANIMATION -> AnimationControls(content.animationIn, content.animationInUs, content.animationOut, content.animationOutUs, clip.durationUs, text.onAnimation)
                TextTab.POSITION -> PositionControls(project, clip, playback.positionUs, actions)
            }
        }
    }
}

@Composable
internal fun ActionChip(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, tag: String, accent: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier
            .height(32.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (accent) VeColors.Accent.copy(alpha = 0.2f) else VeColors.SurfaceHigh)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = if (accent) VeColors.Accent else VeColors.TextSecondary, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(5.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = VeColors.TextPrimary, maxLines = 1, softWrap = false)
    }
}

@Composable
internal fun PillTab(label: String, selected: Boolean, tag: String, onClick: () -> Unit) {
    Box(
        Modifier
            .padding(end = 6.dp, top = 3.dp, bottom = 3.dp)
            .height(28.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) VeColors.Accent.copy(alpha = 0.18f) else VeColors.SurfaceHigh)
            .clickable(onClick = onClick)
            .semantics { this.selected = selected }
            .testTag(tag)
            .padding(horizontal = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = if (selected) VeColors.TextPrimary else VeColors.TextSecondary, maxLines = 1, softWrap = false)
    }
}

/** Mehrzeiliges Textfeld; folgt Rückgängig/Wiederholen von außen. */
@Composable
private fun TextContentField(clipId: String, text: String, focusRequest: Int, onChange: (String) -> Unit, tag: String = "text_field") {
    var value by remember(clipId) { mutableStateOf(TextFieldValue(text, TextRange(text.length))) }
    LaunchedEffect(text) { if (value.text != text) value = TextFieldValue(text, TextRange(text.length)) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(clipId, focusRequest) { if (focusRequest > 0) runCatching { focus.requestFocus() } }
    OutlinedTextField(
        value = value,
        onValueChange = {
            value = it
            if (it.text != text) onChange(it.text)
        },
        label = { Text("Text") },
        minLines = 1,
        maxLines = 4,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        modifier = Modifier.fillMaxWidth().focusRequester(focus).testTag(tag),
    )
}

/** Schriftwahl mit Live-Vorschau jeder Schrift, Import eigener TTF/OTF. */
@Composable
private fun FontPicker(fonts: List<FontInfo>, selectedId: String, onPick: (String) -> Unit, onImport: () -> Unit, onDelete: (String) -> Unit, tagPrefix: String = "text_font") {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        fonts.forEach { font ->
            val family = rememberFontFamily(font)
            val selected = font.id == selectedId
            Column(
                Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (selected) VeColors.Accent.copy(alpha = 0.22f) else VeColors.SurfaceHigh)
                    .border(1.dp, if (selected) VeColors.Accent else Color.Transparent, RoundedCornerShape(8.dp))
                    .clickable { onPick(font.id) }
                    .semantics { contentDescription = "Schrift ${font.label}"; this.selected = selected }
                    .testTag("${tagPrefix}_${font.id}")
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("Aa", fontFamily = family, fontSize = 20.sp, color = VeColors.TextPrimary, maxLines = 1)
                Text(font.label, fontFamily = family, fontSize = 11.sp, color = VeColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(72.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                if (font.isUser && selected) {
                    Text("Entfernen", fontSize = 10.sp, color = VeColors.Danger, modifier = Modifier.clickable { onDelete(font.id) })
                }
            }
        }
        Column(
            Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(VeColors.SurfaceHigh)
                .clickable(onClick = onImport)
                .testTag("${tagPrefix}_import")
                .padding(horizontal = 10.dp, vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(Icons.Rounded.FontDownload, contentDescription = null, tint = VeColors.Accent, modifier = Modifier.size(24.dp))
            Text("Importieren", fontSize = 11.sp, color = VeColors.TextSecondary)
        }
    }
}

/** Fett, kursiv, unterstrichen, Ausrichtung. */
@Composable
private fun FormatRow(style: TextStyle, onStyle: (String, (TextStyle) -> TextStyle) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        ToggleIcon(Icons.Rounded.FormatBold, "Fett", style.bold, "text_bold") { onStyle("bold") { it.copy(bold = !it.bold) } }
        ToggleIcon(Icons.Rounded.FormatItalic, "Kursiv", style.italic, "text_italic") { onStyle("italic") { it.copy(italic = !it.italic) } }
        ToggleIcon(Icons.Rounded.FormatUnderlined, "Unterstrichen", style.underline, "text_underline") { onStyle("underline") { it.copy(underline = !it.underline) } }
        Spacer(Modifier.width(12.dp))
        ToggleIcon(Icons.AutoMirrored.Rounded.FormatAlignLeft, "Linksbündig", style.align == TextAlign.LEFT, "text_align_left") { onStyle("align") { it.copy(align = TextAlign.LEFT) } }
        ToggleIcon(Icons.Rounded.FormatAlignCenter, "Zentriert", style.align == TextAlign.CENTER, "text_align_center") { onStyle("align") { it.copy(align = TextAlign.CENTER) } }
        ToggleIcon(Icons.AutoMirrored.Rounded.FormatAlignRight, "Rechtsbündig", style.align == TextAlign.RIGHT, "text_align_right") { onStyle("align") { it.copy(align = TextAlign.RIGHT) } }
    }
}

@Composable
private fun ToggleIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, active: Boolean, tag: String, onClick: () -> Unit) {
    Box(
        Modifier
            .padding(end = 4.dp)
            .size(36.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (active) VeColors.Accent.copy(alpha = 0.25f) else VeColors.SurfaceHigh)
            .clickable(onClick = onClick)
            .semantics { contentDescription = label; stateDescription = if (active) "an" else "aus" }
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = if (active) VeColors.Accent else VeColors.TextSecondary, modifier = Modifier.size(20.dp))
    }
}

/** Farbfelder; [selected] ohne Deckkraft verglichen. */
@Composable
private fun SwatchRow(label: String, selected: Int, tag: String, onPick: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = VeColors.TextSecondary, modifier = Modifier.width(96.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            SWATCHES.forEachIndexed { i, c ->
                val isSelected = (c and 0xFFFFFF) == (selected and 0xFFFFFF)
                Box(
                    Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(Color(c))
                        .border(if (isSelected) 2.dp else 1.dp, if (isSelected) VeColors.Accent else VeColors.Outline, CircleShape)
                        .clickable { onPick(c) }
                        .semantics { contentDescription = "$label Farbe ${i + 1}"; this.selected = isSelected }
                        .testTag("${tag}_$i"),
                )
            }
        }
    }
}

private fun withRgb(color: Int, rgb: Int) = (color and 0xFF000000.toInt()) or (rgb and 0xFFFFFF)
private fun withAlpha(color: Int, alpha: Float) = ((alpha.coerceIn(0f, 1f) * 255).roundToInt() shl 24) or (color and 0xFFFFFF)
private fun alphaOf(color: Int) = ((color ushr 24) and 0xFF) / 255f

/** Farbe, Hintergrundbox, Umrandung, Schatten, Abstände, Zeilenbreite. */
@Composable
internal fun StyleControls(style: TextStyle, onStyle: (String, (TextStyle) -> TextStyle) -> Unit) {
    SwatchRow("Schriftfarbe", style.color, "text_color") { c -> onStyle("color") { it.copy(color = withRgb(it.color or 0xFF000000.toInt(), c)) } }
    LookSlider("Deckkraft Schrift", alphaOf(style.color) * 100f, 10f, 100f, 100f, "${(alphaOf(style.color) * 100).roundToInt()} %", "Deckkraft der Schrift") { v ->
        onStyle("coloralpha") { it.copy(color = withAlpha(it.color, v / 100f)) }
    }
    SectionHeader("Hintergrundbox", style.background, "text_box") { on -> onStyle("box") { it.copy(background = on) } }
    if (style.background) {
        SwatchRow("Boxfarbe", style.backgroundColor, "text_box_color") { c -> onStyle("boxcolor") { it.copy(backgroundColor = withRgb(it.backgroundColor, c)) } }
        LookSlider("Deckkraft Box", alphaOf(style.backgroundColor) * 100f, 0f, 100f, 60f, "${(alphaOf(style.backgroundColor) * 100).roundToInt()} %", "Deckkraft der Box") { v ->
            onStyle("boxalpha") { it.copy(backgroundColor = withAlpha(it.backgroundColor, v / 100f)) }
        }
    }
    LookSlider("Umrandung", style.outlineWidth, 0f, TextStyle.MAX_OUTLINE, 0f, "${String.format(Locale.GERMANY, "%.1f", style.outlineWidth)} pt", "Umrandung") { v ->
        onStyle("outline") { it.copy(outlineWidth = v) }
    }
    if (style.outlineWidth > 0f) SwatchRow("Randfarbe", style.outlineColor, "text_outline_color") { c -> onStyle("outlinecolor") { it.copy(outlineColor = withRgb(it.outlineColor or 0xFF000000.toInt(), c)) } }
    SectionHeader("Schatten", style.shadow, "text_shadow") { on -> onStyle("shadow") { it.copy(shadow = on) } }
    if (style.shadow) {
        LookSlider("Weichheit", style.shadowBlur, 0f, 40f, 6f, "${style.shadowBlur.roundToInt()} pt", "Schatten Weichheit") { v -> onStyle("shadowblur") { it.copy(shadowBlur = v) } }
        LookSlider("Versatz", style.shadowOffset, -20f, 20f, 3f, "${style.shadowOffset.roundToInt()} pt", "Schatten Versatz") { v -> onStyle("shadowoffset") { it.copy(shadowOffset = v) } }
        SwatchRow("Schattenfarbe", style.shadowColor, "text_shadow_color") { c -> onStyle("shadowcolor") { it.copy(shadowColor = withRgb(it.shadowColor, c)) } }
    }
    LookSlider("Zeilenabstand", style.lineSpacing, TextStyle.MIN_LINE_SPACING, TextStyle.MAX_LINE_SPACING, 1f, String.format(Locale.GERMANY, "%.2f×", style.lineSpacing), "Zeilenabstand") { v ->
        onStyle("linespacing") { it.copy(lineSpacing = v) }
    }
    LookSlider("Zeichenabstand", style.letterSpacing, TextStyle.MIN_LETTER_SPACING, TextStyle.MAX_LETTER_SPACING, 0f, String.format(Locale.GERMANY, "%.2f em", style.letterSpacing), "Zeichenabstand") { v ->
        onStyle("letterspacing") { it.copy(letterSpacing = v) }
    }
    LookSlider("Zeilenbreite", style.maxWidth * 100f, 20f, 100f, 90f, "${(style.maxWidth * 100).roundToInt()} %", "Größte Zeilenbreite") { v ->
        onStyle("maxwidth") { it.copy(maxWidth = v / 100f) }
    }
}

@Composable
private fun SectionHeader(label: String, on: Boolean, tag: String, onToggle: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = VeColors.TextPrimary, modifier = Modifier.weight(1f))
        Switch(checked = on, onCheckedChange = onToggle, modifier = Modifier.testTag(tag).semantics { contentDescription = label })
    }
}

@Composable
private fun AnimationControls(
    inAnim: TextAnimation,
    inUs: Long,
    outAnim: TextAnimation,
    outUs: Long,
    clipUs: Long,
    onAnimation: (Boolean, TextAnimation, Long?) -> Unit,
) {
    for (entering in listOf(true, false)) {
        val current = if (entering) inAnim else outAnim
        val duration = if (entering) inUs else outUs
        Text(if (entering) "Einblenden" else "Ausblenden", style = MaterialTheme.typography.labelLarge, color = VeColors.TextPrimary, modifier = Modifier.padding(top = 4.dp))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 2.dp)) {
            TextAnimation.entries.forEach { a ->
                PillTab(a.label, a == current, "text_anim_${if (entering) "in" else "out"}_${a.name.lowercase(Locale.ROOT)}") { onAnimation(entering, a, null) }
            }
        }
        if (current != TextAnimation.NONE) {
            val max = minOf(3_000_000L, maxOf(100_000L, clipUs / 2))
            LookSlider("Dauer", duration / 1000f, 0f, max / 1000f, 500f, String.format(Locale.GERMANY, "%.1f s", duration / 1_000_000f), "Dauer ${if (entering) "Einblenden" else "Ausblenden"}") { v ->
                onAnimation(entering, current, (v * 1000).toLong())
            }
        }
    }
}

/** Position, Größe, Drehung, Deckkraft – mit Keyframe-Schalter je Eigenschaft (am Abspielkopf). */
@Composable
private fun PositionControls(project: Project, clip: Clip, positionUs: Long, actions: EditorActions) {
    val text = actions.text
    val global = clip.text?.useGlobalStyle == true
    val at = positionUs.coerceIn(clip.startUs, clip.endUs - 1)
    val t = if (global) project.timeline.subtitleStyle.transform else clip.lookAtTimeline(at).transform
    Text(
        "In der Vorschau ziehen zum Verschieben, mit zwei Fingern die Größe ändern.",
        style = MaterialTheme.typography.labelSmall,
        color = VeColors.TextTertiary,
    )
    val params = if (global) listOf(TransformParam.POSITION_X, TransformParam.POSITION_Y) else TransformParam.entries
    for (param in params) {
        val target = KeyframeUi.targetOf(param)
        val keyed = !global && KeyframeEdits.keyAt(clip, target, positionUs, 20_000L) != null
        val animated = !global && clip.keyframes[target.key].orEmpty().isNotEmpty()
        Row(verticalAlignment = Alignment.CenterVertically) {
            LookSlider(
                param.label, param.read(t), param.min, param.max, param.default,
                "${param.read(t).roundToInt()}${param.unit}", "Text ${param.label}",
                modifier = Modifier.weight(1f),
            ) { v -> text.onTransform(param, v) }
            if (!global) {
                Box(
                    Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .clickable { text.onToggleKeyframe(param) }
                        .semantics { contentDescription = "Keyframe ${param.label}"; stateDescription = if (keyed) "gesetzt" else if (animated) "animiert" else "aus" }
                        .testTag("text_kf_${param.name.lowercase(Locale.ROOT)}"),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Diamond, contentDescription = null, tint = if (keyed) VeColors.Accent else if (animated) VeColors.TextSecondary else VeColors.TextTertiary.copy(alpha = 0.5f), modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

/**
 * Über der Vorschau: Ziehen verschiebt den ausgewählten Text, zwei Finger ändern die Größe.
 * Ein Fadenkreuz zeigt seinen Mittelpunkt.
 */
@Composable
fun BoxScope.TextDragOverlay(project: Project, state: EditorUiState, playback: PlaybackState, actions: EditorActions) {
    val clip = state.selectedTextClip ?: return
    if (state.activeCategory != ToolCategory.TEXT) return
    if (playback.positionUs < clip.startUs || playback.positionUs >= clip.endUs) return
    val global = clip.text?.useGlobalStyle == true
    val t = if (global) project.timeline.subtitleStyle.transform else clip.lookAtTimeline(playback.positionUs).transform
    val text = actions.text
    Box(
        Modifier
            .matchParentSize()
            .testTag("text_drag_overlay")
            .pointerInput(clip.id) {
                detectTransformGestures { _, pan, zoom, _ ->
                    if (size.width > 0 && size.height > 0 && (pan.x != 0f || pan.y != 0f)) text.onMoveBy(pan.x / size.width, -pan.y / size.height)
                    if (zoom != 1f) text.onScaleBy(zoom)
                }
            },
    ) {
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.matchParentSize()) {
            val cx = maxWidth * (0.5f + t.positionX)
            val cy = maxHeight * (0.5f - t.positionY)
            Box(
                Modifier
                    .offset(cx - 10.dp, cy - 10.dp)
                    .size(20.dp)
                    .border(1.5.dp, VeColors.Accent, CircleShape),
            )
        }
    }
}

// region Dialoge

/** Bearbeitungsfenster eines Untertitels: Text, Anfang/Ende, verschieben, teilen, zusammenführen, löschen. */
@Composable
fun SubtitleEditDialog(project: Project, clipId: String, playheadUs: Long, actions: TextActions) {
    val clip = project.timeline.findClip(clipId) ?: return
    val content = clip.text ?: return
    val fps = project.settings.frameRate
    val frame = fps.frameDurationUs
    Dialog(onDismissRequest = actions.onCloseSubtitle, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            color = VeColors.Surface,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth().padding(16.dp).testTag("subtitle_dialog"),
        ) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
                Text("Untertitel bearbeiten", style = MaterialTheme.typography.titleMedium, color = VeColors.TextPrimary)
                Spacer(Modifier.height(8.dp))
                TextContentField(clip.id, content.text, 0, { actions.onSubtitleText(clip.id, it) }, tag = "subtitle_text")
                Spacer(Modifier.height(8.dp))
                TimeRow("Anfang", clip.startUs, fps, "subtitle_start",
                    onDelta = { d -> actions.onSubtitleTimes(clip.id, clip.startUs + d, clip.endUs) },
                    onPlayhead = { actions.onSubtitleTimes(clip.id, playheadUs, clip.endUs) }, frame = frame)
                TimeRow("Ende", clip.endUs, fps, "subtitle_end",
                    onDelta = { d -> actions.onSubtitleTimes(clip.id, clip.startUs, clip.endUs + d) },
                    onPlayhead = { actions.onSubtitleTimes(clip.id, clip.startUs, playheadUs) }, frame = frame)
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
                    Text("Verschieben", style = MaterialTheme.typography.labelMedium, color = VeColors.TextSecondary, modifier = Modifier.width(88.dp))
                    StepButton("−0,1 s", "subtitle_shift_minus") { actions.onShiftSubtitle(clip.id, -100_000) }
                    StepButton("+0,1 s", "subtitle_shift_plus") { actions.onShiftSubtitle(clip.id, 100_000) }
                }
                Text("Dauer ${String.format(Locale.GERMANY, "%.2f s", clip.durationUs / 1_000_000f)}", style = MaterialTheme.typography.labelSmall, color = VeColors.TextTertiary)
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Eigener Stil", style = MaterialTheme.typography.labelMedium, color = VeColors.TextSecondary, modifier = Modifier.weight(1f))
                    Switch(checked = !content.useGlobalStyle, onCheckedChange = { own -> actions.onUseGlobal(clip.id, !own) }, modifier = Modifier.testTag("subtitle_own_style"))
                }
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ActionChip(Icons.Rounded.ContentCut, "Teilen", "subtitle_split") { actions.onSplitSubtitle(clip.id) }
                    ActionChip(Icons.Rounded.Link, "Mit nächstem zusammenführen", "subtitle_merge") { actions.onMergeNext(clip.id) }
                    ActionChip(Icons.Rounded.Delete, "Löschen", "subtitle_delete") { actions.onDeleteSubtitle(clip.id) }
                }
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = actions.onCloseSubtitle, modifier = Modifier.testTag("subtitle_done")) { Text("Fertig") }
                }
            }
        }
    }
}

@Composable
private fun TimeRow(label: String, us: Long, fps: com.tingeltangel.videoeditor.core.model.FrameRate, tag: String, onDelta: (Long) -> Unit, onPlayhead: () -> Unit, frame: Long) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = VeColors.TextSecondary, modifier = Modifier.width(56.dp))
        Text(Timecode.format(us, fps), style = VeTextStyles.TimecodeSmall, color = VeColors.TextPrimary, modifier = Modifier.width(92.dp).testTag("${tag}_value"))
        StepButton("−1 B.", "${tag}_minus") { onDelta(-frame) }
        StepButton("+1 B.", "${tag}_plus") { onDelta(frame) }
        StepButton("Abspielkopf", "${tag}_playhead", onClick = onPlayhead)
    }
}

@Composable
private fun StepButton(label: String, tag: String, onClick: () -> Unit) {
    Box(
        Modifier
            .padding(end = 4.dp)
            .height(30.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(VeColors.SurfaceHigh)
            .clickable(onClick = onClick)
            .testTag(tag)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, style = MaterialTheme.typography.labelSmall, color = VeColors.TextPrimary, maxLines = 1) }
}

/** Gemeinsamer Stil aller Untertitel (Schrift, Größe, Farben, Box, Rand, Schatten, Position, Ausrichtung, Abstände). */
@Composable
fun GlobalSubtitleStyleDialog(project: Project, fonts: List<FontInfo>, actions: TextActions) {
    val global = project.timeline.subtitleStyle
    val style = global.style
    val subs = SubtitleEdits.subtitles(project.timeline)
    val own = subs.count { it.text?.useGlobalStyle == false }
    Dialog(onDismissRequest = { actions.onGlobalStyleOpen(false) }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(color = VeColors.Surface, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().padding(12.dp).testTag("global_style_dialog")) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(14.dp)) {
                Text("Alle Untertitel formatieren", style = MaterialTheme.typography.titleMedium, color = VeColors.TextPrimary)
                Text(
                    "Gilt für ${subs.size - own} von ${subs.size} Untertiteln" + if (own > 0) " ($own mit eigenem Stil)" else "",
                    style = MaterialTheme.typography.labelSmall, color = VeColors.TextTertiary,
                )
                // Vorschau
                val family = rememberFontFamily(fonts.firstOrNull { it.id == style.fontId })
                Box(Modifier.fillMaxWidth().height(56.dp).padding(vertical = 6.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF3A4048)), contentAlignment = Alignment.Center) {
                    Text(
                        "Beispiel-Untertitel",
                        fontFamily = family,
                        fontWeight = if (style.bold) FontWeight.Bold else FontWeight.Normal,
                        fontStyle = if (style.italic) androidx.compose.ui.text.font.FontStyle.Italic else androidx.compose.ui.text.font.FontStyle.Normal,
                        color = Color(style.color),
                        fontSize = 18.sp,
                        modifier = Modifier
                            .background(if (style.background) Color(style.backgroundColor) else Color.Transparent, RoundedCornerShape(4.dp))
                            .padding(horizontal = 6.dp),
                    )
                }
                FontPicker(fonts, style.fontId, onPick = { id -> actions.onGlobalStyle("font") { it.copy(style = it.style.copy(fontId = id)) } }, onImport = actions.onImportFont, onDelete = actions.onDeleteFont, tagPrefix = "global_font")
                FormatRow(style) { key, t -> actions.onGlobalStyle(key) { it.copy(style = t(it.style)) } }
                LookSlider("Größe", style.sizePt, TextStyle.MIN_SIZE, 160f, TextStyle.SUBTITLE.sizePt, "${style.sizePt.roundToInt()} pt", "Untertitel Schriftgröße") { v ->
                    actions.onGlobalStyle("size") { it.copy(style = it.style.copy(sizePt = v)) }
                }
                LookSlider("Höhe", global.positionY * 100f, -50f, 50f, -38f, "${(global.positionY * 100).roundToInt()} %", "Untertitel Position Y") { v ->
                    actions.onGlobalStyle("posy") { it.copy(positionY = v / 100f) }
                }
                LookSlider("Seitlich", global.positionX * 100f, -50f, 50f, 0f, "${(global.positionX * 100).roundToInt()} %", "Untertitel Position X") { v ->
                    actions.onGlobalStyle("posx") { it.copy(positionX = v / 100f) }
                }
                StyleControls(style) { key, t -> actions.onGlobalStyle(key) { it.copy(style = t(it.style)) } }
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (own > 0) TextButton(onClick = actions.onResetAllToGlobal, modifier = Modifier.testTag("global_style_reset_all")) { Text("Alle auf diesen Stil") }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { actions.onGlobalStyleOpen(false) }, modifier = Modifier.testTag("global_style_done")) { Text("Fertig") }
                }
            }
        }
    }
}

/**
 * Automatische Untertitel: Quelle (Mix oder Spur), Bereich, Sprache, Modell (Download nur nach
 * Zustimmung oder Import einer Datei), Start mit Fortschritt und Abbruch.
 */
@Composable
fun AutoSubtitlesDialog(project: Project, state: EditorUiState, actions: TextActions) {
    var trackId by rememberSaveable { mutableStateOf<String?>(null) }
    var language by rememberSaveable { mutableStateOf<String?>(null) }
    var selectionOnly by rememberSaveable { mutableStateOf(false) }
    var replace by rememberSaveable { mutableStateOf(true) }
    val installed = state.speechModels.filter { it.installed }
    var modelId by rememberSaveable { mutableStateOf<String?>(null) }
    val chosen = modelId?.takeIf { id -> installed.any { it.id == id } } ?: installed.firstOrNull { it.id == "base" }?.id ?: installed.firstOrNull()?.id
    var consentFor by remember { mutableStateOf<SpeechModel?>(null) }
    val running = state.transcription as? TranscriptionState.Running
    val tracks = project.timeline.audioTracks.filter { it.clips.isNotEmpty() }

    Dialog(onDismissRequest = { actions.onAutoOpen(false) }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(color = VeColors.Surface, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().padding(12.dp).testTag("auto_subtitles_dialog")) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(14.dp)) {
                Text("Automatische Untertitel", style = MaterialTheme.typography.titleMedium, color = VeColors.TextPrimary)
                Text(
                    "Die Spracherkennung (Whisper) läuft vollständig auf diesem Gerät. Es werden keine Ton- oder Videodaten übertragen.",
                    style = MaterialTheme.typography.labelSmall, color = VeColors.TextTertiary,
                )
                if (!state.speechAvailable) {
                    Text(state.speechProblem ?: "Auf diesem Gerät nicht verfügbar", color = VeColors.Danger, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 8.dp).testTag("auto_unavailable"))
                }
                DialogSection("Ton")
                RadioLine("Alle hörbaren Spuren (Mix)", trackId == null, "auto_source_mix") { trackId = null }
                tracks.forEach { t -> RadioLine("Nur Spur ${t.name}${if (!project.timeline.isAudible(t)) " (stumm)" else ""}", trackId == t.id, "auto_source_${t.id}") { trackId = t.id } }
                DialogSection("Bereich")
                RadioLine("Ganze Timeline", !selectionOnly, "auto_range_all") { selectionOnly = false }
                RadioLine("Nur Bereich der Auswahl", selectionOnly, "auto_range_selection", enabled = state.hasSelection) { selectionOnly = true }
                DialogSection("Sprache")
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                    PillTab("Automatisch", language == null, "auto_lang_auto") { language = null }
                    SpeechLanguages.COMMON.forEach { (code, label) -> PillTab(label, language == code, "auto_lang_$code") { language = code } }
                }
                DialogSection("Sprachmodell")
                state.speechModels.forEach { m ->
                    ModelRow(m, selected = m.id == chosen, downloading = state.modelDownload?.takeIf { it.modelId == m.id }?.fraction,
                        onSelect = { modelId = m.id }, onDownload = { consentFor = m }, onDelete = { actions.onDeleteModel(m.id) }, onCancel = actions.onCancelDownload)
                }
                TextButton(onClick = actions.onImportModel, modifier = Modifier.testTag("auto_model_import")) {
                    Icon(Icons.Rounded.FileOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Modelldatei vom Gerät importieren (ggml-*.bin)")
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { replace = !replace }) {
                    Checkbox(checked = replace, onCheckedChange = { replace = it }, modifier = Modifier.testTag("auto_replace"))
                    Text("Vorhandene Untertitel im Bereich ersetzen", style = MaterialTheme.typography.bodySmall, color = VeColors.TextPrimary)
                }
                if (running != null) {
                    Spacer(Modifier.height(8.dp))
                    TranscriptionProgress(running, actions.onCancelTranscription)
                }
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { actions.onAutoOpen(false) }, modifier = Modifier.testTag("auto_close")) { Text(if (running != null) "Im Hintergrund weiter" else "Schließen") }
                    Spacer(Modifier.weight(1f))
                    TextButton(
                        onClick = { chosen?.let { actions.onStartTranscription(it, trackId, language, selectionOnly, replace) } },
                        enabled = state.speechAvailable && chosen != null && running == null && tracks.isNotEmpty(),
                        modifier = Modifier.testTag("auto_start"),
                    ) { Text("Untertitel erzeugen") }
                }
                if (tracks.isEmpty()) Text("Die Timeline enthält keinen Ton.", style = MaterialTheme.typography.labelSmall, color = VeColors.TextTertiary)
                else if (chosen == null) Text("Zuerst ein Sprachmodell laden oder importieren.", style = MaterialTheme.typography.labelSmall, color = VeColors.TextTertiary)
            }
        }
    }
    consentFor?.let { m ->
        AlertDialog(
            onDismissRequest = { consentFor = null },
            title = { Text("Sprachmodell herunterladen?") },
            text = {
                Text(
                    "„${m.label}“ (ca. ${m.sizeBytes / (1024 * 1024)} MB) wird einmalig von huggingface.co (ggerganov/whisper.cpp) geladen und auf dem Gerät gespeichert.\n\n" +
                        "Dabei werden keine Ton-, Video- oder Projektdaten gesendet – die Erkennung läuft danach ohne Internet auf dem Gerät.",
                )
            },
            confirmButton = { TextButton(onClick = { actions.onDownloadModel(m.id); consentFor = null }, modifier = Modifier.testTag("model_consent_accept")) { Text("Herunterladen") } },
            dismissButton = { TextButton(onClick = { consentFor = null }) { Text("Abbrechen") } },
        )
    }
}

@Composable
private fun DialogSection(label: String) {
    Text(label.uppercase(Locale.GERMANY), style = VeTextStyles.SectionLabel, color = VeColors.TextTertiary, modifier = Modifier.padding(top = 10.dp, bottom = 2.dp))
}

@Composable
private fun RadioLine(label: String, selected: Boolean, tag: String, enabled: Boolean = true, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick).testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onClick, enabled = enabled, modifier = Modifier.size(36.dp))
        Text(label, style = MaterialTheme.typography.bodySmall, color = if (enabled) VeColors.TextPrimary else VeColors.TextTertiary)
    }
}

@Composable
private fun ModelRow(m: SpeechModel, selected: Boolean, downloading: Float?, onSelect: () -> Unit, onDownload: () -> Unit, onDelete: () -> Unit, onCancel: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 2.dp).testTag("auto_model_${m.id}")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected = selected && m.installed, onClick = onSelect, enabled = m.installed, modifier = Modifier.size(36.dp))
            Column(Modifier.weight(1f)) {
                Text("${m.label} · ${m.sizeBytes / (1024 * 1024)} MB", style = MaterialTheme.typography.bodySmall, color = VeColors.TextPrimary)
                Text(if (m.installed) "Installiert · ${m.description}" else m.description, style = MaterialTheme.typography.labelSmall, color = VeColors.TextTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            when {
                downloading != null -> TextButton(onClick = onCancel) { Text("Abbrechen") }
                m.installed -> TextButton(onClick = onDelete, modifier = Modifier.testTag("auto_model_delete_${m.id}")) { Text("Löschen", color = VeColors.TextSecondary) }
                else -> TextButton(onClick = onDownload, modifier = Modifier.testTag("auto_model_download_${m.id}")) {
                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text("Laden")
                }
            }
        }
        if (downloading != null) {
            LinearProgressIndicator(progress = { downloading }, modifier = Modifier.fillMaxWidth().padding(start = 36.dp, end = 8.dp))
        }
    }
}

@Composable
private fun TranscriptionProgress(running: TranscriptionState.Running, onCancel: () -> Unit) {
    Column(Modifier.fillMaxWidth().testTag("transcription_progress")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${running.phase.label} · ${(running.progress * 100).roundToInt()} %" +
                    (running.language?.let { " · ${SpeechLanguages.label(it)}" } ?: "") +
                    if (running.segments > 0) " · ${running.segments} Segmente" else "",
                style = MaterialTheme.typography.labelMedium,
                color = VeColors.TextPrimary,
                modifier = Modifier.weight(1f).semantics { stateDescription = "${(running.progress * 100).roundToInt()} %" },
            )
            TextButton(onClick = onCancel, modifier = Modifier.testTag("transcription_cancel")) { Text("Abbrechen") }
        }
        LinearProgressIndicator(progress = { running.progress }, modifier = Modifier.fillMaxWidth())
    }
}

/** Leiste unten, solange eine Erkennung im Hintergrund läuft (Dialog geschlossen). */
@Composable
fun TranscriptionBanner(state: EditorUiState, actions: TextActions) {
    val running = state.transcription as? TranscriptionState.Running ?: return
    if (state.autoSubtitlesOpen) return
    Surface(color = VeColors.SurfaceHigh, modifier = Modifier.fillMaxWidth().clickable { actions.onAutoOpen(true) }.testTag("transcription_banner")) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
            Text("Automatische Untertitel", style = MaterialTheme.typography.labelSmall, color = VeColors.TrackSubtitleLabel)
            TranscriptionProgress(running, actions.onCancelTranscription)
        }
    }
}

// endregion

/** Zeichnet der Vorschau einen Text an dieser Stelle? (für „Kein Bild an dieser Position“) */
internal fun hasTextAt(project: Project, positionUs: Long): Boolean = TextRendering.layersAt(project, positionUs).isNotEmpty()

/** Spuren, aus denen erkannt werden kann (für Tests/Anzeige). */
internal fun speechTracks(project: Project) = project.timeline.tracks.filter { it.type == TrackType.AUDIO && it.clips.isNotEmpty() }
