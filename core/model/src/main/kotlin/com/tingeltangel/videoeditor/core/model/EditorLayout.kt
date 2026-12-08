package com.tingeltangel.videoeditor.core.model

import kotlin.math.max
import kotlin.math.min

/**
 * Aufteilung des Querformat-Schnittmodus: Schnittfläche links, Vorschau rechts.
 *
 * Alle Werte sind in dp. Das Vorschaubild hat immer genau das Seitenverhältnis des Projekts – die
 * Drehung des Geräts verändert nur die Anordnung, nie das Bild selbst.
 */
data class LandscapeSplit(
    val arrangement: Arrangement,
    /** Breite der rechten Spalte (Vorschau samt Rand). */
    val previewColumnWidth: Float,
    /** Höhe des Vorschaubereichs samt Rand (bei [Arrangement.TALL] die volle Höhe). */
    val previewHeight: Float,
    /** Das eigentliche Bild im Projektformat. */
    val frameWidth: Float,
    val frameHeight: Float,
    /** Breite der Schnittfläche links. */
    val editWidth: Float,
) {
    enum class Arrangement {
        /**
         * Hochkant- und annähernd quadratische Projekte (z. B. 9:16, 4:5): Die Vorschau nutzt die volle
         * Höhe ganz rechts und ist dadurch schmal; Werkzeuge liegen links neben der Timeline.
         */
        TALL,

        /**
         * Querformat-Projekte (z. B. 16:9, 21:9, 1:1): Die Vorschau sitzt oben rechts, nur so breit wie
         * nötig; darunter liegen in derselben Spalte die Werkzeuge.
         */
        STACKED,
    }
}

object EditorLayout {
    /** Rand um das Vorschaubild (wie im Viewer). */
    const val PREVIEW_PADDING = 8f

    /** Bis zu diesem Anteil der Breite darf eine Vorschau über die volle Höhe gehen. */
    const val TALL_MAX_SHARE = 0.42f

    /** Querformat: gewünschter Anteil der Breite für die rechte Spalte, und dessen Grenzen. */
    const val STACKED_SHARE = 0.36f
    const val STACKED_MAX_SHARE = 0.45f

    /** Werkzeuge unter der Vorschau brauchen mindestens diese Breite. */
    const val STACKED_MIN_WIDTH = 264f

    /** Höchstens dieser Anteil der Höhe geht an das Bild, der Rest an die Werkzeuge darunter. */
    const val STACKED_MAX_HEIGHT_SHARE = 0.58f

    /**
     * @param width verfügbare Breite in dp
     * @param height verfügbare Höhe in dp (bei TALL steht der Vorschau die volle Höhe zur Verfügung)
     * @param aspectRatio Seitenverhältnis des Projekts (Breite / Höhe)
     */
    fun landscape(width: Float, height: Float, aspectRatio: Float): LandscapeSplit {
        require(width > 0f && height > 0f && aspectRatio > 0f) { "ungültige Maße" }
        val pad = PREVIEW_PADDING
        val tallFrameHeight = max(0f, height - 2 * pad)
        val tallFrameWidth = tallFrameHeight * aspectRatio
        val tallColumn = tallFrameWidth + 2 * pad
        if (tallColumn <= width * TALL_MAX_SHARE) {
            return LandscapeSplit(
                arrangement = LandscapeSplit.Arrangement.TALL,
                previewColumnWidth = tallColumn,
                previewHeight = height,
                frameWidth = tallFrameWidth,
                frameHeight = tallFrameHeight,
                editWidth = width - tallColumn,
            )
        }
        val maxColumn = width * STACKED_MAX_SHARE
        val wanted = min(maxColumn, max(STACKED_MIN_WIDTH, width * STACKED_SHARE))
        val maxFrameHeight = max(0f, height * STACKED_MAX_HEIGHT_SHARE - 2 * pad)
        val frameWidth = max(0f, min(wanted - 2 * pad, maxFrameHeight * aspectRatio))
        val frameHeight = frameWidth / aspectRatio
        val column = min(maxColumn, max(min(STACKED_MIN_WIDTH, maxColumn), frameWidth + 2 * pad))
        return LandscapeSplit(
            arrangement = LandscapeSplit.Arrangement.STACKED,
            previewColumnWidth = column,
            previewHeight = frameHeight + 2 * pad,
            frameWidth = frameWidth,
            frameHeight = frameHeight,
            editWidth = width - column,
        )
    }
}
