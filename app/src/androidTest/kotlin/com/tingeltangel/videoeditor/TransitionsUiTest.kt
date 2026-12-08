package com.tingeltangel.videoeditor

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.util.Log
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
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
import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.core.model.ProjectSettings
import com.tingeltangel.videoeditor.core.model.Timeline
import com.tingeltangel.videoeditor.core.model.TimelineOps
import com.tingeltangel.videoeditor.core.model.TransitionType
import com.tingeltangel.videoeditor.engine.api.ProbeResult
import com.tingeltangel.videoeditor.feature.editor.timeline.TimelineMappingKey
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs

/**
 * Übergänge per Touch: Bibliothek, Schnitt- und Randübergang, Dauer, Richtung, Art wechseln,
 * Auswahl über die Marke in der Timeline, Übergang über Spuren hinweg – und die Vorschau zeigt
 * ihn (per Bildschirmfoto gemessen).
 *
 * V1: Grün [0, 4 s) als Hintergrund; V2: Rot [0, 2 s), Blau [2 s, 4 s).
 */
@RunWith(AndroidJUnit4::class)
class TransitionsUiTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val container get() = (TestMedia.targetContext.applicationContext as VideoEditorApplication).container
    private lateinit var projectId: String

    private fun image(name: String, color: Int): MediaAsset {
        val bitmap = Bitmap.createBitmap(IntArray(640 * 360) { color }, 640, 360, Bitmap.Config.ARGB_8888)
        val file = File(File(TestMedia.targetContext.cacheDir, "test-media").apply { mkdirs() }, name)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return runBlocking { (container.mediaServices.probe.probe(Uri.fromFile(file).toString()) as? ProbeResult.Success)?.asset } ?: throw AssertionError(name)
    }

    private fun seed() = runBlocking {
        val green = image("Gruen.png", Color.GREEN)
        val red = image("Rot.png", Color.RED)
        val blue = image("Blau.png", Color.BLUE)
        var t = TimelineOps.updateTrack(Timeline.default(), "V1") { it.copy(clips = listOf(Clip("gruen", green.id, "Grün", green.type, 0, 4_000_000))) }
        t = TimelineOps.updateTrack(t, "V2") {
            it.copy(clips = listOf(Clip("rot", red.id, "Rot", red.type, 0, 2_000_000), Clip("blau", blue.id, "Blau", blue.type, 2_000_000, 2_000_000)))
        }
        val repository = container.projectRepository
        val project = repository.createProject("E2E Übergänge", ProjectSettings())
        repository.saveProject(project.copy(timeline = t, mediaPool = listOf(green, red, blue)).revised())
        projectId = project.id
    }

    private fun stored(): Timeline = runBlocking { container.projectRepository.getProject(projectId) }!!.timeline

    private fun waitStored(what: String, condition: (Timeline) -> Boolean) {
        try {
            compose.waitUntil(5_000) { condition(stored()) }
        } catch (e: Throwable) {
            val t = stored()
            throw AssertionError("$what – gespeichert: rot in=${t.findClip("rot")?.transitionIn} out=${t.findClip("rot")?.transitionOut}, blau in=${t.findClip("blau")?.transitionIn}", e)
        }
    }

    private fun click(description: String) {
        runCatching { compose.onNodeWithContentDescription(description).performScrollTo() }
        compose.onNodeWithContentDescription(description).performClick()
        compose.waitForIdle()
    }

    private fun setProgress(description: String, value: Float) {
        compose.onNodeWithContentDescription(description).performSemanticsAction(SemanticsActions.SetProgress) { it(value) }
        compose.waitForIdle()
    }

    /** x in der Spurfläche für eine Zeit, y = Mitte des sichtbaren Teils der Spur. */
    private fun lanePoint(trackId: String, seconds: Double): Offset {
        val tracks = compose.bounds("timeline_tracks")
        val lane = compose.bounds("track_header_$trackId")
        val (scrollX, pps) = compose.onNodeWithTag("timeline_tracks").fetchSemanticsNode().config[TimelineMappingKey]
        val top = maxOf(lane.top, tracks.top)
        val bottom = minOf(lane.bottom, tracks.bottom)
        assertTrue("$trackId sichtbar", bottom - top > 20f)
        return Offset((seconds * pps - scrollX).toFloat(), (top + bottom) / 2f - tracks.top)
    }

    private fun seek(seconds: Double) {
        val (scrollX, pps) = compose.onNodeWithTag("timeline_tracks").fetchSemanticsNode().config[TimelineMappingKey]
        compose.onNodeWithTag("timeline_ruler").performTouchInput { click(Offset((seconds * pps - scrollX).toFloat(), height / 2f)) }
        compose.waitForIdle()
        Thread.sleep(700)
    }

    /** Mittlere Farbe eines Ausschnitts der Vorschau (Anteile 0…1) aus einem echten Bildschirmfoto. */
    private fun previewColor(fx0: Float, fy0: Float, fx1: Float, fy1: Float): Triple<Int, Int, Int> {
        val b = compose.onNodeWithTag("video_surface", useUnmergedTree = true).fetchSemanticsNode().boundsInWindow
        val shot = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        var r = 0L
        var g = 0L
        var bl = 0L
        var n = 0
        for (y in (b.top + b.height * fy0).toInt() until (b.top + b.height * fy1).toInt() step 3) {
            for (x in (b.left + b.width * fx0).toInt() until (b.left + b.width * fx1).toInt() step 3) {
                val p = shot.getPixel(x, y)
                r += (p shr 16) and 0xFF; g += (p shr 8) and 0xFF; bl += p and 0xFF; n++
            }
        }
        shot.recycle()
        return Triple((r / n).toInt(), (g / n).toInt(), (bl / n).toInt())
    }

    /** Vorschau messen, bis sie die Erwartung erfüllt (der Emulator rechnet ohne echte GPU langsam). */
    private fun awaitPreview(fx0: Float, fy0: Float, fx1: Float, fy1: Float, ok: (Triple<Int, Int, Int>) -> Boolean): Triple<Int, Int, Int> {
        var color = previewColor(fx0, fy0, fx1, fy1)
        val until = System.currentTimeMillis() + 5_000
        while (!ok(color) && System.currentTimeMillis() < until) {
            Thread.sleep(300)
            color = previewColor(fx0, fy0, fx1, fy1)
        }
        return color
    }

    @Test
    fun transitionLibraryTimelineMarkersAndPreview() {
        seed()
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitFor(hasText("E2E Übergänge"))
            compose.onNodeWithText("E2E Übergänge").performClick()
            compose.waitFor(hasTestTag("timeline_tracks"))
            compose.waitFor(hasTestTag("video_surface"))
            Thread.sleep(1_000)

            // Rot auf V2 antippen, Effekte → Übergänge
            val rot = lanePoint("V2", 1.0)
            compose.onNodeWithTag("timeline_tracks").performTouchInput { click(rot) }
            compose.waitFor(hasText("1 Clip"))
            compose.onNode(hasText("Effekte") and hasClickAction()).performClick()
            click("Video Übergänge")
            compose.waitFor(hasTestTag("transitions_tab"))
            // Die Vorschau ist durch das größere Bedienfeld kleiner geworden: Bild füllt sie weiter ganz aus
            val whole = awaitPreview(0.03f, 0.2f, 0.97f, 0.97f) { it.first > 235 && it.second < 20 && it.third < 20 }
            Log.i("DeviceTest", "Übergang-UI: Vorschau nach Größenänderung $whole")
            assertTrue("Bild füllt die verkleinerte Vorschau ($whole)", whole.first > 235 && whole.second < 20 && whole.third < 20)
            TestMedia.screenshot("32_uebergaenge_bibliothek")

            // Am Ende (Schnitt mit Blau): Cross Dissolve
            click("Übergang am Ende")
            click("Übergang Cross Dissolve")
            waitStored("Cross Dissolve am Schnitt") { t -> t.findClip("blau")!!.transitionIn?.type == TransitionType.CROSS_DISSOLVE }
            compose.waitFor(hasTestTag("transition_editor"))
            assertEquals("Cross Dissolve", compose.text("transition_title"))
            setProgress("Übergangsdauer", 1_500_000f)
            waitStored("Dauer 1,5 s") { t -> t.findClip("blau")!!.transitionIn?.durationUs == 1_500_000L }
            assertTrue(compose.text("transition_duration").startsWith("1,50 s · 45 B"))

            // Art wechseln (Dauer bleibt), Richtung nach oben, harte Kante
            click("Übergang Wipe")
            waitStored("Wipe") { t -> t.findClip("blau")!!.transitionIn?.let { it.type == TransitionType.WIPE && it.durationUs == 1_500_000L } == true }
            setProgress("Übergang Richtung", 90f)
            setProgress("Übergang Weichheit", 0f)
            waitStored("Wipe nach oben") { t -> t.findClip("blau")!!.transitionIn?.let { it.value("angle") == 90f && it.value("softness") == 0f } == true }

            // Vorschau mitten im Übergang: oben noch Rot, unten schon Blau
            seek(2.0)
            val top = awaitPreview(0.2f, 0.3f, 0.8f, 0.45f) { it.first > 200 && it.third < 60 }
            val bottom = awaitPreview(0.2f, 0.6f, 0.8f, 0.9f) { it.third > 200 && it.first < 60 }
            Log.i("DeviceTest", "Übergang-UI: Wipe bei 2,0 s – oben $top, unten $bottom")
            assertTrue("oben Rot ($top)", top.first > 200 && top.third < 60)
            assertTrue("unten Blau ($bottom)", bottom.third > 200 && bottom.first < 60)
            TestMedia.screenshot("33_uebergang_wipe_vorschau")

            // Auswahl über die Marke in der Timeline: erst einen Clip antippen, dann die Marke
            compose.onNodeWithTag("timeline_tracks").performTouchInput { click(lanePoint("V2", 0.5).let { it.copy(y = it.y - 18f) }) }
            compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag("transition_editor"), useUnmergedTree = true).fetchSemanticsNodes().isEmpty() }
            compose.onNodeWithTag("timeline_tracks").performTouchInput { click(lanePoint("V2", 2.0)) }
            compose.waitFor(hasTestTag("transition_editor"))
            assertEquals("Wipe", compose.text("transition_title"))
            TestMedia.screenshot("34_uebergang_marke")

            // Rot: Einblendung über die Spur darunter (Grün auf V1)
            compose.onNodeWithTag("timeline_tracks").performTouchInput { click(lanePoint("V2", 0.8).let { it.copy(y = it.y - 18f) }) }
            compose.waitFor(hasText("1 Clip"))
            click("Übergang am Anfang")
            click("Übergang Cross Dissolve")
            waitStored("Einblendung über V1") { t -> t.findClip("rot")!!.transitionIn?.type == TransitionType.CROSS_DISSOLVE }
            seek(0.5)
            val mixed = awaitPreview(0.3f, 0.3f, 0.7f, 0.7f) { abs(it.first - 128) < 25 && abs(it.second - 128) < 25 && it.third < 30 }
            Log.i("DeviceTest", "Übergang-UI: Rot blendet über Grün ein bei 0,5 s → $mixed")
            assertTrue("halb Grün, halb Rot ($mixed)", abs(mixed.first - 128) < 25 && abs(mixed.second - 128) < 25 && mixed.third < 30)

            // Fade Out nur am Ende möglich; Dip to White am Ende von Blau
            compose.onNodeWithTag("timeline_tracks").performTouchInput { click(lanePoint("V2", 3.5).let { it.copy(y = it.y - 18f) }) }
            compose.waitFor(hasText("1 Clip"))
            click("Übergang am Ende")
            click("Übergang Fade Out")
            waitStored("Fade Out an Blau") { t -> t.findClip("blau")!!.transitionOut?.type == TransitionType.FADE_OUT }

            // Entfernen
            click("Übergang entfernen")
            waitStored("entfernt") { t -> t.findClip("blau")!!.transitionOut == null }
            click("Rückgängig")
            waitStored("Rückgängig") { t -> t.findClip("blau")!!.transitionOut != null }
            Log.i("DeviceTest", "Übergang-UI: rot ${stored().findClip("rot")!!.transitionIn}, blau ${stored().findClip("blau")!!.transitionIn} / ${stored().findClip("blau")!!.transitionOut}")
        }
    }

    private fun ComposeTestRule.bounds(tag: String) =
        onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    private fun ComposeTestRule.text(tag: String): String =
        onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode()
            .config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }.orEmpty()

    private fun ComposeTestRule.waitFor(matcher: SemanticsMatcher, timeoutMs: Long = 10_000) {
        waitUntil(timeoutMs) { onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
    }
}
