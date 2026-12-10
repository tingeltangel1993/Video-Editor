package com.tingeltangel.videoeditor

import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.util.Log
import android.view.KeyEvent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tingeltangel.videoeditor.core.model.Clip
import com.tingeltangel.videoeditor.core.model.ColorParam
import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.core.model.MediaType
import com.tingeltangel.videoeditor.core.model.ProjectSettings
import com.tingeltangel.videoeditor.core.model.Timeline
import com.tingeltangel.videoeditor.core.model.TimelineOps
import com.tingeltangel.videoeditor.core.model.VideoEffectType
import com.tingeltangel.videoeditor.engine.api.ProbeResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/**
 * Vorschau-Editor (Großansicht für Farbe und Effekte) in der echten App: automatisches Öffnen,
 * Aufteilung im Hoch- und Querformat, Echtzeit-Vorschau (gemessen an Bildschirmfotos der GPU-Ausgabe),
 * Original/Bearbeitet/Vergleich, Entwurfsqualität beim Ziehen, Clipwechsel, Abbrechen und Übernehmen.
 */
@RunWith(AndroidJUnit4::class)
class LookStudioUiTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val container get() = (TestMedia.targetContext.applicationContext as VideoEditorApplication).container
    private lateinit var projectId: String
    private lateinit var videoId: String
    private val photoId = "foto"

    private fun asset(source: String, name: String): MediaAsset = runBlocking {
        val result = container.mediaServices.probe.probe(TestMedia.copy(source, name).toString())
        (result as? ProbeResult.Success)?.asset ?: throw AssertionError("Import $name: $result")
    }

    private fun seed() = runBlocking {
        val strand = asset("clip.mp4", "Strand.mp4")
        val foto = asset("photo.jpg", "Foto.jpg")
        var n = 0
        var t = TimelineOps.appendAsset(Timeline.default(), strand) { "s${n++}" }
        videoId = t.track("V1")!!.clips.first().id
        t = TimelineOps.updateTrack(t, "V1") { it.copy(clips = it.clips + Clip(photoId, foto.id, foto.name, MediaType.IMAGE, 3_200_000, 2_000_000)) }
        val repository = container.projectRepository
        val project = repository.createProject("E2E Studio", ProjectSettings())
        repository.saveProject(project.copy(timeline = t, mediaPool = listOf(strand, foto)).revised())
        projectId = project.id
    }

    private fun stored(): Timeline = runBlocking { container.projectRepository.getProject(projectId) }!!.timeline

    private fun waitStored(what: String, condition: (Timeline) -> Boolean) {
        try {
            compose.waitUntil(5_000) { condition(stored()) }
        } catch (e: Throwable) {
            throw AssertionError("$what – gespeichert: ${stored().findClip(videoId)?.look} / ${stored().findClip(photoId)?.look}", e)
        }
    }

    private fun setProgress(description: String, value: Float) {
        compose.onNodeWithContentDescription(description).performSemanticsAction(SemanticsActions.SetProgress) { it(value) }
        compose.waitForIdle()
    }

    private fun click(description: String) {
        runCatching { compose.onNodeWithContentDescription(description).performScrollTo() }
        compose.onNodeWithContentDescription(description).performClick()
        compose.waitForIdle()
    }

    private fun studioOpen() = compose.onAllNodes(hasTestTag("look_studio"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    /** Pixel der GPU-Vorschau im Bereich [x0]…[x1] (Anteile der Breite) aus einem echten Bildschirmfoto. */
    private class Region(val saturation: Double, val detail: Double, val red: Double, val blue: Double)

    private fun region(x0: Float = 0.1f, x1: Float = 0.9f): Region {
        Thread.sleep(500)
        val b = compose.bounds("video_surface")
        val shot: Bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        var sat = 0.0
        var detail = 0.0
        var red = 0.0
        var blue = 0.0
        var count = 0
        val left = (b.left + b.width * x0).toInt()
        val right = (b.left + b.width * x1).toInt()
        val top = (b.top + b.height * 0.25f).toInt()
        val bottom = (b.bottom - b.height * 0.15f).toInt()
        for (y in top until bottom step 3) for (x in left until right - 1 step 3) {
            val p = shot.getPixel(x, y)
            val q = shot.getPixel(x + 1, y)
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val bl = p and 0xFF
            sat += maxOf(r, g, bl) - minOf(r, g, bl)
            detail += abs(((q shr 8) and 0xFF) - g)
            red += r
            blue += bl
            count++
        }
        shot.recycle()
        return Region(sat / count, detail / count, red / count, blue / count)
    }

    private fun statsState(): String =
        compose.onNodeWithTag("video_stats", useUnmergedTree = true).fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription).orEmpty()

    private fun draftFrames(): Long = Regex("Entwurfsbilder (\\d+)").find(statsState())?.groupValues?.get(1)?.toLong() ?: -1

    @Test
    fun previewStudioCompareSwitchCancelAndApply() {
        seed()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.waitFor(hasText("E2E Studio"))
            compose.onNodeWithText("E2E Studio").performClick()
            compose.waitFor(hasTestTag("timeline_tracks"))
            compose.waitFor(hasTestTag("video_surface"))
            Thread.sleep(1_500)

            // Clip antippen → Clipwerkzeugleiste: „Farbe“ öffnet die Großansicht
            compose.tapTimeline("V1", 1.0)
            compose.onNode(hasText("Farbe") and hasClickAction()).performClick()
            compose.waitFor(hasTestTag("look_studio"))
            assertEquals("Strand", compose.text("studio_clip_name"))
            compose.waitFor(hasTestTag("video_surface"))
            Thread.sleep(800)

            // Hochformat: Vorschau oben über die volle Breite, Regler darunter
            val window = compose.onNodeWithTag("look_studio", useUnmergedTree = true).fetchSemanticsNode().boundsInWindow
            val previewArea = compose.bounds("studio_preview_area")
            val controls = compose.bounds("studio_controls")
            val surface = compose.bounds("video_surface")
            Log.i("DeviceTest", "Studio hoch: Fenster $window, Vorschau $previewArea, Bild $surface, Regler $controls")
            assertTrue("Vorschau über den Reglern", previewArea.bottom <= controls.top + 1f)
            assertTrue("Bild nutzt die Breite (${surface.width} von ${window.width})", surface.width >= window.width * 0.95f)
            assertEquals("16:9", 16f / 9f, surface.width / surface.height, 0.03f)
            assertTrue("Regler bedienbar hoch (${controls.height})", controls.height >= 236f * density())

            val colourful = region()
            Log.i("DeviceTest", "Studio: Original-Sättigung ${"%.1f".format(colourful.saturation)}, Detail ${"%.1f".format(colourful.detail)}")
            assertTrue("farbiges Video ($colourful)", colourful.saturation > 60)

            // Echtzeit: Sättigung −100 → sofort grau, nichts gespeichert
            setProgress("Sättigung", -100f)
            val grey = region()
            Log.i("DeviceTest", "Studio: Sättigung −100 → ${"%.1f".format(grey.saturation)}")
            assertTrue("sofort grau (${grey.saturation})", grey.saturation < 8)
            assertTrue("noch nicht gespeichert", stored().findClip(videoId)!!.look.isNeutral)
            assertEquals("● Geändert", compose.text("studio_status"))

            // Entwurfsqualität beim Ziehen eines Reglers, danach wieder volle Auflösung
            val before = draftFrames()
            compose.onNodeWithContentDescription("Kontrast").performTouchInput {
                down(centerLeft.copy(x = width * 0.5f))
                for (i in 1..20) {
                    advanceEventTime(30)
                    moveBy(androidx.compose.ui.geometry.Offset(width * 0.01f, 0f))
                }
                advanceEventTime(30)
                up()
            }
            compose.waitUntil(5_000) { statsState().startsWith("Entwurf aus") && draftFrames() > before }
            val stats = statsState()
            Log.i("DeviceTest", "Studio: nach dem Ziehen $stats (vorher $before Entwurfsbilder)")
            val pxWidth = Regex("(\\d+)×(\\d+)").find(stats)!!.groupValues[1].toInt()
            assertEquals("wieder volle Auflösung", surface.width, pxWidth.toFloat(), 2f)
            setProgress("Kontrast", 0f)

            // Original / Bearbeitet / Vergleich
            click("Ansicht Original")
            val original = region()
            assertTrue("Original farbig (${original.saturation})", original.saturation > 60)
            click("Ansicht Bearbeitet")
            assertTrue("bearbeitet grau", region().saturation < 8)
            click("Ansicht Vergleich")
            compose.waitFor(hasContentDescription("Vergleichslinie"))
            val leftHalf = region(0.05f, 0.4f)
            val rightHalf = region(0.6f, 0.95f)
            Log.i("DeviceTest", "Studio: Vergleich links ${"%.1f".format(leftHalf.saturation)}, rechts ${"%.1f".format(rightHalf.saturation)}")
            assertTrue("links Original", leftHalf.saturation > 40)
            assertTrue("rechts bearbeitet", rightHalf.saturation < 8)
            TestMedia.screenshot("60_studio_vergleich")
            setProgress("Vergleichslinie", 0.2f)
            assertTrue("Linie verschoben: bei 30 % schon bearbeitet", region(0.25f, 0.35f).saturation < 8)
            click("Ansicht Bearbeitet")

            // Clipwechsel: Vorschau folgt
            click("Nächster Clip")
            assertEquals("Foto", compose.text("studio_clip_name"))
            val photo = region()
            Log.i("DeviceTest", "Studio: Foto rot ${"%.0f".format(photo.red)} blau ${"%.0f".format(photo.blue)} Sättigung ${"%.1f".format(photo.saturation)}")
            assertTrue("Vorschau zeigt das Foto (farbig, nicht das graue Video)", photo.saturation > 20)
            assertEquals("+0", compose.text("value_Sättigung"))
            setProgress("Helligkeit", 40f)
            click("Vorheriger Clip")
            assertEquals("Strand", compose.text("studio_clip_name"))
            assertEquals("−100", compose.text("value_Sättigung"))

            // Abbrechen verwirft alles (beide Clips)
            click("Abbrechen")
            compose.waitUntil(5_000) { !studioOpen() }
            Thread.sleep(300)
            assertTrue("Video unverändert", stored().findClip(videoId)!!.look.isNeutral)
            assertTrue("Foto unverändert", stored().findClip(photoId)!!.look.isNeutral)
            assertTrue("Vorschau wieder farbig", region().saturation > 60)

            // Zurück-Taste mit offenen Änderungen: Rückfrage → Übernehmen
            compose.onNode(hasText("Farbe") and hasClickAction()).performClick()
            compose.waitFor(hasTestTag("look_studio"))
            assertEquals("+0", compose.text("value_Sättigung"))
            setProgress("Kontrast", 35f)
            InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            compose.waitFor(hasText("Änderungen übernehmen?"))
            TestMedia.screenshot("61_studio_rueckfrage")
            compose.onNode(hasText("Übernehmen") and hasClickAction() and !hasContentDescription("Übernehmen")).performClick()
            compose.waitUntil(5_000) { !studioOpen() }
            waitStored("Kontrast übernommen") { t -> abs(t.findClip(videoId)!!.look.adjust[ColorParam.CONTRAST] - 35f) < 0.1f }

            // Effekt anwenden → Großansicht mit dem neuen Effekt; Blur wirkt sofort
            compose.onNode(hasText("Effekte") and hasClickAction()).performClick()
            compose.waitFor(hasTestTag("fx_panel"))
            click("Videoeffekt hinzufügen")
            click("Neuer Videoeffekt Gaussian Blur")
            compose.waitFor(hasTestTag("look_studio"))
            compose.waitFor(hasTestTag("studio_tab_EFFECTS"))
            setProgress("Gaussian Blur Radius", 0f)
            val sharp = region()
            setProgress("Gaussian Blur Radius", 30f)
            val blurred = region()
            Log.i("DeviceTest", "Studio: Detail scharf ${"%.2f".format(sharp.detail)} → Blur ${"%.2f".format(blurred.detail)}")
            assertTrue("Blur sofort sichtbar", blurred.detail < sharp.detail * 0.7)
            TestMedia.screenshot("62_studio_effekt_blur")

            // Querformat: Vorschau links in voller Höhe, Regler rechts
            scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
            compose.waitUntil(10_000) {
                runCatching { compose.bounds("studio_preview_area").let { a -> compose.bounds("studio_controls").let { c -> a.right <= c.left + 1f } } }.getOrDefault(false)
            }
            Thread.sleep(1_200)
            val landWindow = compose.onNodeWithTag("look_studio", useUnmergedTree = true).fetchSemanticsNode().boundsInWindow
            val landPreview = compose.bounds("studio_preview_area")
            val landSurface = compose.bounds("video_surface")
            Log.i("DeviceTest", "Studio quer: Fenster $landWindow, Vorschau $landPreview, Bild $landSurface")
            assertTrue("Vorschau nimmt den größten Teil (${landPreview.width / landWindow.width})", landPreview.width / landWindow.width > 0.55f)
            assertEquals("volle Höhe", landWindow.height, landPreview.height, 2f)
            assertEquals("Effekt bleibt offen", "Strand", compose.text("studio_clip_name"))
            assertTrue("Blur auch quer", region().detail < sharp.detail * 0.8)
            TestMedia.screenshot("63_studio_quer")
            click("Abbrechen")
            compose.waitUntil(5_000) { !studioOpen() }
            waitStored("Blur verworfen") { t -> t.findClip(videoId)!!.look.effects.none { it.type == VideoEffectType.GAUSSIAN_BLUR } }
            assertEquals(35f, stored().findClip(videoId)!!.look.adjust[ColorParam.CONTRAST], 0.1f)
            scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
        }
    }

    private fun density(): Float = TestMedia.targetContext.resources.displayMetrics.density

    private fun ComposeTestRule.bounds(tag: String): Rect =
        onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInWindow

    private fun ComposeTestRule.text(tag: String): String =
        onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode()
            .config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }.orEmpty()

    private fun ComposeTestRule.waitFor(matcher: SemanticsMatcher, timeoutMs: Long = 10_000) {
        waitUntil(timeoutMs) { onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
    }
}
