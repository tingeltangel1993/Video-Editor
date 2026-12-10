package com.tingeltangel.videoeditor

import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tingeltangel.videoeditor.core.model.Fonts
import com.tingeltangel.videoeditor.core.model.TextAlign
import com.tingeltangel.videoeditor.core.model.TextStyle
import com.tingeltangel.videoeditor.engine.android.text.AndroidFontRepository
import com.tingeltangel.videoeditor.engine.android.text.FontFiles
import com.tingeltangel.videoeditor.engine.android.text.TextBitmapRenderer
import com.tingeltangel.videoeditor.engine.api.text.FontImportResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Schriften und Textdarstellung auf dem Gerät: alle mitgelieferten Schriften laden (normal und
 * fett), Import einer eigenen TTF (und Abweisen einer Nicht-Schrift), Zeichnen mit Umrandung,
 * Schatten, Hintergrundbox, Ausrichtung, Abständen.
 */
@RunWith(AndroidJUnit4::class)
class TextDeviceTest {
    private val context = TestMedia.targetContext
    private val fonts = AndroidFontRepository.shared(context)
    private val renderer = TextBitmapRenderer(fonts)

    private fun log(line: String) = Log.i("DeviceTest", "Text: $line")

    @Test
    fun allBuiltInFontsLoadWithTheirOwnShapes() {
        val widths = HashMap<String, Int>()
        for (b in Fonts.BUILTIN) {
            val regular = fonts.face(b.id, bold = false, italic = false)
            assertNotEquals("${b.label} geladen", Typeface.DEFAULT, regular.typeface)
            val bold = fonts.face(b.id, bold = true, italic = false)
            assertEquals("${b.label} fett als Datei", b.hasBold, bold.realBold)
            val w = renderer.measure("Videoschnitt 123", TextStyle(fontId = b.id, sizePt = 72f), 1920, 1080).width
            val wb = renderer.measure("Videoschnitt 123", TextStyle(fontId = b.id, sizePt = 72f, bold = true), 1920, 1080).width
            widths[b.id] = w
            log("${b.label}: Breite $w px (fett $wb px, Fett ${if (bold.realBold) "eigene Datei" else "nachgebildet"}, kursiv ${if (fonts.face(b.id, false, true).realItalic) "eigene Datei" else "nachgebildet"})")
            // Eigene Fett-Datei: breitere Zeichen; nachgebildet (nur Bebas Neue): gleiche Laufweite, dickere Striche
            if (b.hasBold) assertTrue("${b.label}: fett ist breiter", wb > w) else assertTrue(wb >= w)
        }
        assertTrue("Schriften unterscheiden sich: $widths", widths.values.toSet().size >= 6)
        // Liste für die Oberfläche
        assertTrue(fonts.fonts.value.map { it.id }.containsAll(Fonts.BUILTIN.map { it.id }))
    }

    @Test
    fun importOwnFontAndRejectOtherFiles() = runBlocking {
        // Eine TTF wie aus dem Dateimanager: Oswald unter eigenem Namen
        val file = File(context.cacheDir, "Meine Schrift.ttf")
        context.assets.open("fonts/oswald/regular.ttf").use { input -> file.outputStream().use { input.copyTo(it) } }
        assertEquals("ttf", FontFiles.kind(file.readBytes()))
        val result = fonts.importFont(Uri.fromFile(file).toString())
        assertTrue("Import: $result", result is FontImportResult.Success)
        val font = (result as FontImportResult.Success).font
        log("Importiert: ${font.id} (${font.label}) → ${font.filePath}")
        assertTrue(font.isUser)
        assertTrue(fonts.fonts.value.any { it.id == font.id })
        val own = renderer.measure("Videoschnitt 123", TextStyle(fontId = font.id), 1920, 1080).width
        val roboto = renderer.measure("Videoschnitt 123", TextStyle(fontId = "roboto"), 1920, 1080).width
        log("Eigene Schrift $own px, Roboto $roboto px")
        assertNotEquals(roboto, own)
        assertNotNull(renderer.render("Test", TextStyle(fontId = font.id), 1280, 720))

        // Keine Schrift: Bild und Zufallsdaten werden abgewiesen
        val jpg = TestMedia.copy("photo.jpg", "keine_schrift.ttf")
        val bad = fonts.importFont(jpg.toString())
        log("Bild als Schrift: $bad")
        assertTrue(bad is FontImportResult.Failure)
        assertTrue(fonts.importFont(TestMedia.garbage("kaputt.otf").toString()) is FontImportResult.Failure)

        // Löschen: Texte fallen auf Roboto zurück
        assertTrue(fonts.deleteFont(font.id))
        assertTrue(fonts.fonts.value.none { it.id == font.id })
        assertEquals(roboto, renderer.measure("Videoschnitt 123", TextStyle(fontId = font.id), 1920, 1080).width)
    }

    @Test
    fun outlineShadowBoxAlignmentAndSpacingAreDrawn() {
        val base = TextStyle(sizePt = 80f, color = Color.WHITE)
        fun render(style: TextStyle, text: String = "Hallo\nlange zweite Zeile") = renderer.render(text, style, 1920, 1080)!!
        fun count(r: TextBitmapRenderer.Rendered, test: (Int) -> Boolean): Int {
            val px = IntArray(r.width * r.height)
            r.bitmap.getPixels(px, 0, r.width, 0, 0, r.width, r.height)
            return px.count(test)
        }
        val plain = render(base)
        val boxed = render(base.copy(background = true, backgroundColor = Color.RED))
        val red = count(boxed) { Color.red(it) > 200 && Color.green(it) < 60 && Color.alpha(it) > 200 }
        log("Box: $red rote Pixel (${boxed.width}×${boxed.height})")
        assertTrue("Hintergrundbox gezeichnet", red > 1000)
        val outlined = render(base.copy(outlineWidth = 6f, outlineColor = Color.BLUE))
        val blue = count(outlined) { Color.blue(it) > 200 && Color.red(it) < 60 && Color.alpha(it) > 200 }
        log("Umrandung: $blue blaue Pixel")
        assertTrue("Umrandung gezeichnet", blue > 500)
        val shadow = render(base.copy(shadow = true, shadowColor = Color.BLACK, shadowBlur = 4f, shadowOffset = 6f))
        val dark = count(shadow) { Color.alpha(it) > 100 && Color.red(it) < 60 }
        log("Schatten: $dark dunkle Pixel")
        assertTrue("Schatten gezeichnet", dark > 300)
        // Ausrichtung: kurze Zeile links bzw. rechts
        fun firstInk(r: TextBitmapRenderer.Rendered): Int {
            val row = IntArray(r.width)
            for (y in r.height / 6 until r.height / 3) {
                r.bitmap.getPixels(row, 0, r.width, 0, y, r.width, 1)
                val x = row.indexOfFirst { Color.alpha(it) > 128 }
                if (x >= 0) return x
            }
            return -1
        }
        val left = firstInk(render(base.copy(align = TextAlign.LEFT)))
        val right = firstInk(render(base.copy(align = TextAlign.RIGHT)))
        log("Ausrichtung: erste Zeile links ab x=$left, rechts ab x=$right")
        assertTrue("rechtsbündig weiter rechts", right > left + 100)
        // Zeilen- und Zeichenabstand
        val spaced = render(base.copy(lineSpacing = 2f)).height
        log("Zeilenabstand 1,0 → ${plain.height} px, 2,0 → $spaced px")
        assertTrue(spaced > plain.height * 1.25)
        assertTrue(render(base.copy(letterSpacing = 0.5f)).width > plain.width * 1.3)
        // Größe skaliert mit der Bildgröße (Vorschau = Export)
        val small = renderer.measure("Hallo", base, 640, 360)
        val big = renderer.measure("Hallo", base, 1920, 1080)
        log("Größe: 640×360 → ${small.width} px, 1920×1080 → ${big.width} px")
        assertTrue(abs(big.width / small.width.toDouble() - 3.0) < 0.3)
    }

    private fun abs(x: Double) = kotlin.math.abs(x)
}
