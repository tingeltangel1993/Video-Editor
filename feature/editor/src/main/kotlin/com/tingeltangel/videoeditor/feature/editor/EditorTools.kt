package com.tingeltangel.videoeditor.feature.editor

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.LastPage
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Animation
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.CenterFocusWeak
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.KeyboardDoubleArrowLeft
import androidx.compose.material.icons.rounded.KeyboardDoubleArrowRight
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.FirstPage
import androidx.compose.material.icons.rounded.Gradient
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.ui.graphics.vector.ImageVector

/** Werkzeugkategorien – entsprechen grob den „Pages“ in DaVinci Resolve. */
enum class ToolCategory(val label: String, val icon: ImageVector) {
    /** Nur die Werkzeugleiste, kein Bedienfeld offen. */
    EDIT("Werkzeuge", Icons.Rounded.ContentCut),
    /** Bedienfeld „Schnitt“: Schnittwerkzeuge für die Auswahl. */
    CUT("Schnitt", Icons.Rounded.ContentCut),
    AUDIO("Audio", Icons.Rounded.GraphicEq),
    TEXT("Text", Icons.Rounded.TextFields),
    EFFECTS("Effekte", Icons.Rounded.AutoAwesome),
    MASK("Maske", Icons.Rounded.CenterFocusWeak),
    KEYFRAMES("Keyframes", Icons.Rounded.Animation),
    COLOR("Farbe", Icons.Rounded.Palette),
    SPEED("Tempo", Icons.Rounded.Speed),
    STABILIZE("Stabilisierung", Icons.Rounded.Vibration),
    TRACKING("Tracking", Icons.Rounded.GpsFixed),
    /** Automatisches Ausschneiden (KI-Freistellung). */
    CUTOUT("Ausschneiden (KI)", CutoutIcon),
}

/**
 * Werkzeuge der Werkzeugleiste (Kategorie „Schnitt“; Audio, Text, Effekte, Maske, Keyframes und
 * Farbe haben eigene Bedienfelder). [available] = false: noch nicht umgesetzt – die Schaltfläche
 * ist als „bald“ gekennzeichnet und meldet das beim Antippen (siehe PROJECT_STATUS.md).
 */
enum class EditorTool(
    val label: String,
    val icon: ImageVector,
    val category: ToolCategory,
    val available: Boolean,
) {
    MEDIA("Medien", Icons.Rounded.VideoLibrary, ToolCategory.EDIT, true),
    /** Galerie, Fotoauswahl oder Dateien → ins geöffnete Projekt und an die Timeline. */
    IMPORT("Importieren", Icons.Rounded.AddPhotoAlternate, ToolCategory.EDIT, true),
    SPLIT("Teilen", Icons.Rounded.ContentCut, ToolCategory.EDIT, true),
    DELETE("Löschen", Icons.Rounded.Delete, ToolCategory.EDIT, true),
    RIPPLE_DELETE("Ripple-Löschen", Icons.Rounded.DeleteSweep, ToolCategory.EDIT, true),
    TRIM_START("Anfang hier", Icons.Rounded.FirstPage, ToolCategory.EDIT, true),
    TRIM_END("Ende hier", Icons.AutoMirrored.Rounded.LastPage, ToolCategory.EDIT, true),
    COPY("Kopieren", Icons.Rounded.ContentCopy, ToolCategory.EDIT, true),
    PASTE("Einfügen", Icons.Rounded.ContentPaste, ToolCategory.EDIT, true),
    DUPLICATE("Duplizieren", Icons.Rounded.LibraryAdd, ToolCategory.EDIT, true),
    NUDGE_BACK("−1 Bild", Icons.Rounded.KeyboardDoubleArrowLeft, ToolCategory.EDIT, true),
    NUDGE_FORWARD("+1 Bild", Icons.Rounded.KeyboardDoubleArrowRight, ToolCategory.EDIT, true),
    LINK("Verknüpfen", Icons.Rounded.Link, ToolCategory.EDIT, true),
    /** Bild am Abspielkopf als Projekt-Vorschaubild auf der Startseite. */
    POSTER("Vorschaubild", Icons.Rounded.Wallpaper, ToolCategory.EDIT, true),
    /** Öffnet das Bedienfeld „Maske“ für den ausgewählten Video-/Bildclip. */
    MASK("Maske", Icons.Rounded.CenterFocusWeak, ToolCategory.EDIT, true),
    REPLACE("Ersetzen", Icons.Rounded.SwapHoriz, ToolCategory.EDIT, false),
    SPEED("Tempo", Icons.Rounded.Speed, ToolCategory.EDIT, true),

    DETACH_AUDIO("Ton lösen", Icons.Rounded.LinkOff, ToolCategory.AUDIO, true),

    ;

    companion object {
        fun forCategory(category: ToolCategory): List<EditorTool> = entries.filter { it.category == category }
    }
}
