package com.tingeltangel.videoeditor.feature.editor

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Animation
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.FormatColorText
import androidx.compose.material.icons.rounded.Gradient
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material.icons.rounded.Title
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.ui.graphics.vector.ImageVector

/** Werkzeugkategorien – entsprechen grob den „Pages“ in DaVinci Resolve. */
enum class ToolCategory(val label: String, val icon: ImageVector) {
    EDIT("Schnitt", Icons.Rounded.ContentCut),
    AUDIO("Audio", Icons.Rounded.GraphicEq),
    TEXT("Text", Icons.Rounded.TextFields),
    EFFECTS("Effekte", Icons.Rounded.AutoAwesome),
    COLOR("Farbe", Icons.Rounded.Palette),
}

/**
 * Alle Werkzeuge der Werkzeugleiste. [available] = false bedeutet: Platz in der Oberfläche
 * ist reserviert, die Funktion kommt mit einer späteren Engine-Ausbaustufe.
 */
enum class EditorTool(
    val label: String,
    val icon: ImageVector,
    val category: ToolCategory,
    val available: Boolean,
) {
    IMPORT("Import", Icons.Rounded.VideoLibrary, ToolCategory.EDIT, true),
    SPLIT("Teilen", Icons.Rounded.ContentCut, ToolCategory.EDIT, true),
    DELETE("Löschen", Icons.Rounded.Delete, ToolCategory.EDIT, true),
    DUPLICATE("Duplizieren", Icons.Rounded.ContentCopy, ToolCategory.EDIT, false),
    REPLACE("Ersetzen", Icons.Rounded.SwapHoriz, ToolCategory.EDIT, false),
    SPEED("Tempo", Icons.Rounded.Speed, ToolCategory.EDIT, false),

    VOLUME("Lautstärke", Icons.AutoMirrored.Rounded.VolumeUp, ToolCategory.AUDIO, false),
    MUSIC("Musik", Icons.Rounded.MusicNote, ToolCategory.AUDIO, false),
    VOICEOVER("Voiceover", Icons.Rounded.Mic, ToolCategory.AUDIO, false),
    EQUALIZER("Equalizer", Icons.Rounded.Equalizer, ToolCategory.AUDIO, false),
    DETACH_AUDIO("Ton lösen", Icons.Rounded.LinkOff, ToolCategory.AUDIO, false),

    TITLE("Titel", Icons.Rounded.Title, ToolCategory.TEXT, false),
    SUBTITLES("Untertitel", Icons.Rounded.Subtitles, ToolCategory.TEXT, false),
    TEXT_STYLE("Textstil", Icons.Rounded.FormatColorText, ToolCategory.TEXT, false),

    TRANSITIONS("Übergänge", Icons.Rounded.Animation, ToolCategory.EFFECTS, false),
    FILTERS("Filter", Icons.Rounded.BlurOn, ToolCategory.EFFECTS, false),
    TRANSFORM("Transform", Icons.Rounded.Crop, ToolCategory.EFFECTS, false),
    STABILIZE("Stabilisieren", Icons.Rounded.CenterFocusStrong, ToolCategory.EFFECTS, false),

    COLOR_WHEELS("Farbräder", Icons.Rounded.ColorLens, ToolCategory.COLOR, false),
    CURVES("Kurven", Icons.Rounded.Timeline, ToolCategory.COLOR, false),
    LUTS("LUTs", Icons.Rounded.Gradient, ToolCategory.COLOR, false),
    WHITE_BALANCE("Weißabgleich", Icons.Rounded.WbSunny, ToolCategory.COLOR, false),
    ADJUST("Anpassen", Icons.Rounded.Tune, ToolCategory.COLOR, false),
    ;

    companion object {
        fun forCategory(category: ToolCategory): List<EditorTool> = entries.filter { it.category == category }
    }
}
