package com.tingeltangel.videoeditor.core.model

import com.tingeltangel.videoeditor.core.model.LandscapeSplit.Arrangement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorLayoutTest {
    private data class Screen(val name: String, val width: Float, val height: Float)

    /** Querformat-Bildschirme in dp: kleines Handy, Pixel 6, großes Handy, Klapphandy innen, Tablet. */
    private val screens = listOf(
        Screen("klein", 592f, 360f),
        Screen("Pixel 6", 915f, 412f),
        Screen("groß", 960f, 440f),
        Screen("Fold", 882f, 720f),
        Screen("Tablet", 1280f, 800f),
    )

    private fun near(message: String, expected: Float, actual: Float, tolerance: Float) =
        assertTrue("$message: erwartet $expected, war $actual", kotlin.math.abs(expected - actual) <= tolerance)

    private fun near(expected: Float, actual: Float, tolerance: Float) = near("Wert", expected, actual, tolerance)

    private val ratios = mapOf("9:16" to 9f / 16f, "4:5" to 0.8f, "1:1" to 1f, "16:9" to 16f / 9f, "21:9" to 21f / 9f)

    @Test
    fun previewKeepsProjectAspectRatioOnEveryScreen() {
        for (s in screens) for ((name, ratio) in ratios) {
            val split = EditorLayout.landscape(s.width, s.height, ratio)
            near("${s.name} $name: Seitenverhältnis", ratio, split.frameWidth / split.frameHeight, 0.001f)
            assertTrue("${s.name} $name: Bild passt in die Spalte", split.frameWidth + 2 * EditorLayout.PREVIEW_PADDING <= split.previewColumnWidth + 0.01f)
            assertTrue("${s.name} $name: Bild passt in die Höhe", split.previewHeight <= s.height + 0.01f)
            near("${s.name} $name: Breiten ergeben den Bildschirm", s.width, split.editWidth + split.previewColumnWidth, 0.01f)
            // Die Schnittfläche bekommt immer den größten Teil
            assertTrue("${s.name} $name: Schnittfläche ≥ 55 % (${split.editWidth})", split.editWidth >= s.width * 0.55f)
        }
    }

    @Test
    fun portraitProjectsUseFullHeightAtTheRightEdge() {
        val split = EditorLayout.landscape(915f, 412f, 9f / 16f)
        assertEquals(Arrangement.TALL, split.arrangement)
        near(412f - 16f, split.frameHeight, 0.01f)
        near((412f - 16f) * 9f / 16f, split.frameWidth, 0.01f)
        // Gut sichtbar (über 200 dp breit) und trotzdem über 70 % für die Timeline
        assertTrue(split.frameWidth > 200f)
        assertTrue(split.editWidth / 915f > 0.72f)
        // Auf allen Handys und Tablets; nur das fast quadratische Klapphandy stapelt (Vorschau oben rechts, Werkzeuge darunter)
        for (s in screens) {
            val expected = if (s.name == "Fold") Arrangement.STACKED else Arrangement.TALL
            assertEquals(s.name, expected, EditorLayout.landscape(s.width, s.height, 9f / 16f).arrangement)
        }
    }

    @Test
    fun landscapeProjectsAreFullyVisibleButCompact() {
        for (s in screens) {
            val split = EditorLayout.landscape(s.width, s.height, 16f / 9f)
            assertEquals(s.name, Arrangement.STACKED, split.arrangement)
            assertTrue("${s.name}: nicht mehr als 45 % der Breite", split.previewColumnWidth <= s.width * 0.45f + 0.01f)
            assertTrue("${s.name}: Platz für die Werkzeuge darunter", s.height - split.previewHeight >= s.height * 0.42f - 0.01f)
            assertTrue("${s.name}: Bild nicht winzig (${split.frameWidth})", split.frameWidth >= 200f)
        }
        val pixel = EditorLayout.landscape(915f, 412f, 16f / 9f)
        near(915f * 0.36f, pixel.previewColumnWidth, 0.01f)
        near((915f * 0.36f - 16f) * 9f / 16f, pixel.frameHeight, 0.01f)
    }

    @Test
    fun squareAndNearSquareProjectsPickTheArrangementThatFits() {
        // 4:5 passt mit voller Höhe noch unter 42 % der Breite, 1:1 nicht mehr
        assertEquals(Arrangement.TALL, EditorLayout.landscape(915f, 412f, 0.8f).arrangement)
        val square = EditorLayout.landscape(915f, 412f, 1f)
        assertEquals(Arrangement.STACKED, square.arrangement)
        near(EditorLayout.STACKED_MIN_WIDTH, square.previewColumnWidth, 0.01f)
        assertTrue(square.frameHeight <= 412f * 0.58f)
    }
}
