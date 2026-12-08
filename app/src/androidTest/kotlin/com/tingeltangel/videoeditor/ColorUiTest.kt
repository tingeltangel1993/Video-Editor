package com.tingeltangel.videoeditor

import android.graphics.Bitmap
import android.util.Log
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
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
import com.tingeltangel.videoeditor.core.model.CubeLut
import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.core.model.MediaType
import com.tingeltangel.videoeditor.core.model.ProjectSettings
import com.tingeltangel.videoeditor.core.model.Timeline
import com.tingeltangel.videoeditor.core.model.TimelineOps
import com.tingeltangel.videoeditor.core.model.VideoEffectType
import com.tingeltangel.videoeditor.engine.api.ProbeResult
import com.tingeltangel.videoeditor.feature.editor.timeline.TimelineMappingKey
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/**
 * Farbkorrektur und Videoeffekte per Touch in der echten App. Jede Bedienung wird am gespeicherten
 * Projekt geprüft; die GPU-Vorschau wird per Bildschirmfoto gemessen (Sättigung der Pixel),
 * damit feststeht, dass sie die Einstellungen tatsächlich zeigt.
 */
@RunWith(AndroidJUnit4::class)
class ColorUiTest {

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
        var t = TimelineOps.appendAsset(Timeline.default(), strand) { "c${n++}" }
        videoId = t.track("V1")!!.clips.first().id
        t = TimelineOps.updateTrack(t, "V1") { it.copy(clips = it.clips + Clip(photoId, foto.id, foto.name, MediaType.IMAGE, 3_200_000, 2_000_000)) }
        val repository = container.projectRepository
        val project = repository.createProject("E2E Farbe", ProjectSettings())
        repository.saveProject(project.copy(timeline = t, mediaPool = listOf(strand, foto)).revised())
        projectId = project.id
        // Eine importierte LUT (Invertieren) – wie über den Dateimanager
        val invert = CubeLut.generate("Invertieren", 9) { c -> for (i in 0..2) c[i] = 1f - c[i] }
        container.lutRepository.import("Test Invertieren.cube", invert.toCubeText()).getOrThrow()
    }

    private fun stored(): Timeline = runBlocking { container.projectRepository.getProject(projectId) }!!.timeline

    private fun look(id: String = videoId) = stored().findClip(id)!!.look

    private fun waitStored(what: String, condition: (Timeline) -> Boolean) {
        try {
            compose.waitUntil(5_000) { condition(stored()) }
        } catch (e: Throwable) {
            throw AssertionError("$what – gespeichert: ${stored().findClip(videoId)?.look}", e)
        }
    }

    private fun setProgress(description: String, value: Float) {
        compose.onNodeWithContentDescription(description).performSemanticsAction(SemanticsActions.SetProgress) { it(value) }
        compose.waitForIdle()
    }

    private fun click(description: String) {
        // In langen Listen erst in den sichtbaren Bereich scrollen
        runCatching { compose.onNodeWithContentDescription(description).performScrollTo() }
        compose.onNodeWithContentDescription(description).performClick()
        compose.waitForIdle()
    }

    /** Mittlere Sättigung (max − min der Kanäle) in der Mitte der Vorschau, aus einem echten Bildschirmfoto. */
    private fun previewSaturation(): Double {
        Thread.sleep(400)
        val bounds = compose.onNodeWithTag("video_surface", useUnmergedTree = true).fetchSemanticsNode().boundsInWindow
        val shot: Bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        var sum = 0.0
        var count = 0
        val x0 = (bounds.left + bounds.width * 0.1f).toInt()
        val x1 = (bounds.right - bounds.width * 0.1f).toInt()
        val y0 = (bounds.top + bounds.height * 0.3f).toInt()
        val y1 = (bounds.bottom - bounds.height * 0.1f).toInt()
        for (y in y0 until y1 step 4) for (x in x0 until x1 step 4) {
            val p = shot.getPixel(x, y)
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            sum += maxOf(r, g, b) - minOf(r, g, b)
            count++
        }
        shot.recycle()
        return sum / count
    }

    @Test
    fun colorCorrectionEffectsAndTransformByTouch() {
        seed()
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitFor(hasText("E2E Farbe"))
            compose.onNodeWithText("E2E Farbe").performClick()
            compose.waitFor(hasTestTag("timeline_tracks"))
            compose.waitFor(hasTestTag("video_surface"))
            Thread.sleep(1_500)

            // Videoclip auf V1 antippen
            val tracks = compose.bounds("timeline_tracks")
            val v1 = compose.bounds("track_header_V1")
            val (scrollX, pps) = compose.onNodeWithTag("timeline_tracks").fetchSemanticsNode().config[TimelineMappingKey]
            val clipX = (1.5 * pps - scrollX).toFloat()
            compose.onNodeWithTag("timeline_tracks").performTouchInput { click(Offset(clipX, v1.center.y - tracks.top)) }
            compose.waitFor(hasText("2 Clips"))

            val colourful = previewSaturation()
            Log.i("DeviceTest", "Farbe: Sättigung der Vorschau ohne Korrektur ${"%.1f".format(colourful)}")
            assertTrue("Vorschau zeigt das farbige Video ($colourful)", colourful > 60)

            // Farbe → öffnet die Großansicht (Vorschau-Editor) für den ausgewählten Clip
            compose.onNode(hasText("Farbe") and hasClickAction()).performClick()
            compose.waitFor(hasTestTag("look_studio"))
            assertEquals("Strand", compose.text("studio_clip_name"))
            setProgress("Belichtung", 0.5f)
            setProgress("Kontrast", 20f)
            setProgress("Farbtemperatur", 30f)
            assertEquals("+20", compose.text("value_Kontrast"))
            setProgress("Sättigung", -100f)
            assertEquals("−100", compose.text("value_Sättigung"))
            val grey = previewSaturation()
            Log.i("DeviceTest", "Farbe: Sättigung der Vorschau bei Sättigung −100: ${"%.1f".format(grey)} (vorher ${"%.1f".format(colourful)})")
            assertTrue("GPU-Vorschau zeigt die Korrektur sofort ($grey)", grey < 8)
            assertTrue("vor dem Übernehmen nichts gespeichert", look().isNeutral)
            val stats = compose.text("video_stats")
            Log.i("DeviceTest", "Farbe: Anzeige „$stats“")
            assertTrue("GPU aktiv ($stats)", stats.startsWith("GPU"))
            TestMedia.screenshot("26_farbe_korrektur")
            click("Sättigung zurücksetzen")
            assertEquals("+0", compose.text("value_Sättigung"))
            assertTrue("Farbe wieder da", previewSaturation() > 40)

            // Farbräder: Gain Richtung Orange ziehen, Lift-Helligkeit
            click("Bereich Farbräder")
            compose.waitFor(hasTestTag("wheel_pad_GAIN"))
            compose.onNodeWithTag("wheel_pad_GAIN").performTouchInput {
                val c = center
                down(c)
                for (i in 1..8) {
                    advanceEventTime(16)
                    moveTo(Offset(c.x + width * 0.35f * i / 8f, c.y + height * 0.2f * i / 8f))
                }
                advanceEventTime(16)
                up()
            }
            setProgress("Lift Helligkeit", 0.3f)
            TestMedia.screenshot("27_farbraeder")

            // Kurven: Punkt in der Mitte anheben, Blau-Kurve
            click("Bereich Kurven")
            compose.waitFor(hasTestTag("curve_editor"))
            compose.onNodeWithTag("curve_editor").performTouchInput {
                down(Offset(width * 0.5f, height * 0.5f))
                for (i in 1..8) {
                    advanceEventTime(16)
                    moveTo(Offset(width * 0.5f, height * (0.5f - 0.2f * i / 8f)))
                }
                advanceEventTime(16)
                up()
            }
            click("Kurve B wählen")
            compose.onNodeWithTag("curve_editor").performTouchInput { click(Offset(width * 0.25f, height * 0.9f)) }
            // Einzelnes Tippen zählt erst nach Ablauf der Doppeltipp-Zeit – auf den neuen Punkt warten
            compose.waitUntil(5_000) {
                val points = compose.onNodeWithTag("curve_editor", useUnmergedTree = true).fetchSemanticsNode()
                    .config.getOrNull(SemanticsProperties.StateDescription).orEmpty()
                points.count { it == '(' } == 3
            }
            TestMedia.screenshot("28_kurven")

            // LUT: importierte LUT wählen, Intensität 50 %, dann Werks-LUT
            click("Bereich LUT")
            compose.waitFor(hasContentDescription("LUT Test Invertieren"))
            click("LUT Test Invertieren")
            setProgress("LUT-Intensität", 50f)
            assertEquals("50 %", compose.text("value_LUT-Intensität"))
            click("LUT Teal & Orange")
            assertEquals("Teal & Orange", compose.text("lut_selected"))
            TestMedia.screenshot("29_lut")

            // Effekte: Glow und Sepia, Reihenfolge, an/aus
            click("Bereich Effekte")
            click("Videoeffekt hinzufügen")
            click("Neuer Videoeffekt Glow")
            setProgress("Glow Stärke", 150f)
            click("Videoeffekt hinzufügen")
            click("Neuer Videoeffekt Sepia")
            click("Sepia nach oben")
            click("Glow an/aus")
            TestMedia.screenshot("30_effekte")

            // Übernehmen: alles auf einmal gespeichert, Großansicht zu
            click("Übernehmen")
            compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag("look_studio"), useUnmergedTree = true).fetchSemanticsNodes().isEmpty() }
            waitStored("übernommen") { t ->
                val l = t.findClip(videoId)!!.look
                abs(l.adjust[ColorParam.EXPOSURE] - 0.5f) < 0.01f && abs(l.adjust[ColorParam.CONTRAST] - 20f) < 0.1f &&
                    abs(l.adjust[ColorParam.TEMPERATURE] - 30f) < 0.1f && l.adjust[ColorParam.SATURATION] == 0f &&
                    l.wheels.gain.amount > 0.4f && abs(l.wheels.lift.luma - 0.3f) < 0.01f &&
                    l.curves.master.points.size == 3 && l.curves.master.evaluate(0.5f) > 0.6f && l.curves.blue.points.size == 3 &&
                    l.lut?.lutId == "builtin:teal-orange" && abs(l.lut!!.intensity - 0.5f) < 0.01f &&
                    l.effects.map { it.type } == listOf(VideoEffectType.SEPIA, VideoEffectType.GLOW) &&
                    l.effects.first { it.type == VideoEffectType.GLOW }.let { !it.enabled && it.value("intensity") == 150f }
            }
            val gain = look().wheels.gain
            Log.i("DeviceTest", "Farbe: Gain-Rad ${gain.hue}°, Stärke ${gain.amount}")
            assertTrue("Richtung rechts unten ≈ 30° (${gain.hue})", gain.hue in 15f..45f)
            // Ein Undo-Schritt für den ganzen Bearbeitungsvorgang
            click("Rückgängig")
            waitStored("Undo: ganzer Vorgang") { t -> t.findClip(videoId)!!.look.isNeutral }
            click("Wiederholen")
            waitStored("Redo") { t -> t.findClip(videoId)!!.look.effects.size == 2 }

            // Effekte-Bereich im Editor: Liste ohne Regler; Transform bleibt dort
            compose.onNode(hasText("Effekte") and hasClickAction()).performClick()
            compose.waitFor(hasTestTag("fx_panel"))
            // Transform
            click("Video Transform")
            setProgress("Transparenz", 70f)
            setProgress("Rotation", 15f)
            setProgress("Skalierung", 120f)
            setProgress("Position X", 10f)
            waitStored("Transformation") { t ->
                t.findClip(videoId)!!.look.transform.let { abs(it.opacity - 0.7f) < 0.01f && abs(it.rotation - 15f) < 0.1f && abs(it.scale - 1.2f) < 0.01f && abs(it.positionX - 0.1f) < 0.01f }
            }
            click("Rückgängig")
            waitStored("Undo Position X") { t -> t.findClip(videoId)!!.look.transform.positionX == 0f }
            TestMedia.screenshot("31_transform")

            // Look kopieren und auf das Foto übertragen; der Ton (A1) bleibt unberührt
            click("Look kopieren")
            // Lage neu bestimmen: die Timeline holt V1 bei geöffnetem Bedienfeld ins Bild
            val tracksNow = compose.bounds("timeline_tracks")
            val v1Now = compose.bounds("track_header_V1")
            val (scrollNow, ppsNow) = compose.onNodeWithTag("timeline_tracks").fetchSemanticsNode().config[TimelineMappingKey]
            val visibleTop = maxOf(v1Now.top, tracksNow.top)
            val visibleBottom = minOf(v1Now.bottom, tracksNow.bottom)
            assertTrue("V1 sichtbar (${v1Now.top}…${v1Now.bottom} in ${tracksNow.top}…${tracksNow.bottom})", visibleBottom - visibleTop > 20f)
            val photoX = (4.0 * ppsNow - scrollNow).toFloat()
            compose.onNodeWithTag("timeline_tracks").performTouchInput { click(Offset(photoX, (visibleTop + visibleBottom) / 2f - tracksNow.top)) }
            compose.waitFor(hasText("1 Clip"))
            click("Look einfügen")
            waitStored("Look auf Foto") { t -> t.findClip(photoId)!!.look.lut?.lutId == "builtin:teal-orange" && t.findClip(photoId)!!.look.effects.size == 2 }
            val audio = stored().track("A1")!!.clips.first()
            assertTrue("Ton ohne Bildeinstellungen", audio.look.isNeutral)
            Log.i("DeviceTest", "Farbe-UI: Video ${look()}")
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
