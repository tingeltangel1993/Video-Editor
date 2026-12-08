package com.tingeltangel.videoeditor.feature.editor

/** Bereiche des Vorschau-Editors (Großansicht für Farbe und Videoeffekte). */
enum class StudioTab(val label: String) {
    ADJUST("Korrektur"),
    WHEELS("Farbräder"),
    CURVES("Kurven"),
    LUT("LUT"),
    EFFECTS("Effekte"),
}

/** Was die Vorschau des Vorschau-Editors zeigt. */
enum class CompareView(val label: String) {
    /** Clip ohne Farbkorrektur und Effekte. */
    ORIGINAL("Original"),

    /** Clip mit den aktuellen Einstellungen. */
    EDITED("Bearbeitet"),

    /** Links Original, rechts bearbeitet – Trennlinie verschiebbar. */
    SPLIT("Vergleich"),
}

/**
 * Geöffneter Vorschau-Editor. Er bearbeitet die ausgewählten Bildclips ([EditorUiState.selectedVisualClips]);
 * alle Änderungen bis „Übernehmen“ bilden einen Bearbeitungsvorgang: „Abbrechen“ verwirft ihn,
 * „Übernehmen“ speichert ihn als einen einzigen Undo-Schritt.
 */
data class LookStudioState(
    val tab: StudioTab,
    val view: CompareView = CompareView.EDITED,
    /** Lage der Vergleichslinie (Anteil der Bildbreite). */
    val split: Float = 0.5f,
    /** Nur den bearbeiteten Clip zeigen (andere Spuren und Übergänge ausgeblendet). */
    val solo: Boolean = false,
    /** Es gibt noch nicht übernommene Änderungen. */
    val dirty: Boolean = false,
    /** Aufgeklappter Videoeffekt im Bereich „Effekte“. */
    val expandedEffectId: String? = null,
    /** Rückfrage beim Verlassen mit offenen Änderungen. */
    val confirmClose: Boolean = false,
)

val ColorTab.studioTab: StudioTab
    get() = when (this) {
        ColorTab.ADJUST -> StudioTab.ADJUST
        ColorTab.WHEELS -> StudioTab.WHEELS
        ColorTab.CURVES -> StudioTab.CURVES
        ColorTab.LUT -> StudioTab.LUT
    }

val StudioTab.colorTab: ColorTab?
    get() = when (this) {
        StudioTab.ADJUST -> ColorTab.ADJUST
        StudioTab.WHEELS -> ColorTab.WHEELS
        StudioTab.CURVES -> ColorTab.CURVES
        StudioTab.LUT -> ColorTab.LUT
        StudioTab.EFFECTS -> null
    }
