package com.tingeltangel.videoeditor

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.util.Log
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tingeltangel.videoeditor.core.model.Clip
import com.tingeltangel.videoeditor.core.model.ClipLook
import com.tingeltangel.videoeditor.core.model.ClipTransform
import com.tingeltangel.videoeditor.core.model.Mat3
import com.tingeltangel.videoeditor.core.model.MediaType
import com.tingeltangel.videoeditor.core.model.ProjectSettings
import com.tingeltangel.videoeditor.core.model.Quads
import com.tingeltangel.videoeditor.core.model.Timeline
import com.tingeltangel.videoeditor.core.model.TimelineOps
import com.tingeltangel.videoeditor.core.model.TrackFollow
import com.tingeltangel.videoeditor.engine.api.ProbeResult
import com.tingeltangel.videoeditor.feature.editor.timeline.TimelineMappingKey
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.hypot
import kotlin.math.max

/**
 * Stabilisierung und Motion Tracking in der echten App, per Touch: Clip wählen → „Stabilisierung“ →
 * 50 % (Analyse läuft im Hintergrund) → Vorher/Nachher; „Tracking“ → Fläche anlegen → Ecken im
 * Vorschaubild auf die Fassade ziehen → vorwärts verfolgen; Logo wählen → „Tracking“ → koppeln.
 * Geprüft wird das gespeicherte Projekt (und die Genauigkeit gegen die Grundwahrheit).
 */
@RunWith(AndroidJUnit4::class)
class MotionUiTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val context get() = TestMedia.targetContext
    private val container get() = (context.applicationContext as VideoEditorApplication).container
    private lateinit var projectId: String
    private val name = "E2E Bewegung"

    private fun log(line: String) = Log.i("DeviceTest", "Bewegung-UI: $line")

    private fun stored() = runBlocking { container.projectRepository.getProject(projectId) }!!

    private fun ComposeTestRule.exists(matcher: SemanticsMatcher) = onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun ComposeTestRule.waitFor(matcher: SemanticsMatcher, timeoutMs: Long = 10_000) = waitUntil(timeoutMs) { exists(matcher) }

    private fun csv(name: String): List<DoubleArray> =
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().context.assets.open("media/$name").bufferedReader().readLines()
            .drop(1).filter { it.isNotBlank() }.map { line -> line.split(",").map { it.toDouble() }.toDoubleArray() }

    private fun seed() = runBlocking {
        val probe = container.mediaServices.probe
        val video = (probe.probe(TestMedia.copy("drone_facade.mp4", "E2E_Drohne.mp4").toString()) as ProbeResult.Success).asset
        val bmp = Bitmap.createBitmap(400, 200, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.MAGENTA) }
        val file = File(File(context.cacheDir, "test-media").apply { mkdirs() }, "E2E_Logo.png")
        file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val logo = (probe.probe(Uri.fromFile(file).toString()) as ProbeResult.Success).asset
        val repo = container.projectRepository
        val project = repo.createProject(name, ProjectSettings())
        projectId = project.id
        var t = TimelineOps.updateTrack(Timeline.default(), "V1") { it.copy(clips = listOf(Clip("v", video.id, video.name, MediaType.VIDEO, 0, 4_000_000))) }
        t = TimelineOps.updateTrack(t, "V2") { it.copy(clips = listOf(Clip("logo", logo.id, "Logo", MediaType.IMAGE, 0, 4_000_000, look = ClipLook(transform = ClipTransform(scale = 0.2f, positionY = 0.1f))))) }
        repo.saveProject(project.copy(timeline = t, mediaPool = listOf(video, logo)).revised())
    }

    private fun open() {
        compose.waitFor(hasScrollToNodeAction())
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(name))
        compose.onNodeWithText(name).performClick()
        compose.waitFor(hasTestTag("timeline_tracks"), 20_000)
        Thread.sleep(1_000)
    }

    private fun text(tag: String): String = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode()
        .config[SemanticsProperties.Text].joinToString("") { it.text }

    private fun seek(seconds: Double) {
        val (scrollX, pps) = compose.onNodeWithTag("timeline_tracks").fetchSemanticsNode().config[TimelineMappingKey]
        compose.onNodeWithTag("timeline_ruler").performTouchInput { click(Offset(((seconds + 0.01) * pps - scrollX).toFloat(), height / 2f)) }
        compose.waitForIdle()
        Thread.sleep(400)
    }

    private fun chip(tag: String) {
        runCatching { compose.onNodeWithTag(tag).performScrollTo() }
        compose.onNodeWithTag(tag).performClick()
        compose.waitForIdle()
    }

    @Test
    fun stabilizeTrackAndCoupleByTouch() {
        seed()
        val g = csv("drone_facade.csv")
        ActivityScenario.launch(MainActivity::class.java).use {
            open()
            // Stabilisierung: Stärke 50 % startet die Analyse im Hintergrund
            compose.tapTimeline("V1", 0.6)
            chip("toolbar_stabilize")
            compose.waitFor(hasTestTag("stabilize_panel"))
            chip("stab_preset_50")
            compose.waitUntil(180_000) { stored().timeline.findClip("v")?.stabilization?.analysis != null }
            val stab = stored().timeline.findClip("v")!!.stabilization!!
            assertEquals(0.5f, stab.strength, 0.001f)
            compose.waitUntil(5_000) { text("stab_status").startsWith("Analysiert") }
            log("Stabilisierung: ${text("stab_status")}")
            assertTrue(compose.exists(hasTestTag("stab_preset_50") and isSelected()))
            TestMedia.screenshot("120_stabilisierung")
            chip("stab_compare_split")
            Thread.sleep(800)
            TestMedia.screenshot("121_vorher_nachher")
            chip("stab_compare_after")
            // Für das Tracking ohne Stabilisierung weiter (gemessen wird im Rohbild)
            chip("stab_preset_0")
            compose.waitUntil(5_000) { stored().timeline.findClip("v")!!.stabilization!!.strength == 0f }

            // Motion Tracking: Fläche anlegen, Ecken bei 1 s auf die Fassade ziehen
            seek(1.0)
            chip("toolbar_tracking")
            compose.waitFor(hasTestTag("tracking_panel"))
            chip("track_add_planar")
            compose.waitUntil(5_000) { stored().timeline.findClip("v")!!.motionTracks.size == 1 }
            compose.waitFor(hasTestTag("tracking_overlay"))
            val track0 = stored().timeline.findClip("v")!!.motionTracks.single()
            val frame = Math.round(track0.refUs / 1e6 * 30).toInt()
            val rect = doubleArrayOf(250.0, 200.0, 950.0, 200.0, 950.0, 600.0, 250.0, 600.0)
            val target = Quads.map(Mat3(DoubleArray(9) { g[frame][1 + it] }), rect)!!
            log("Bereich bei Bild $frame, Ziel ${target.joinToString { "%.0f".format(it) }}")
            val overlaySize = compose.onNodeWithTag("tracking_overlay", useUnmergedTree = true).fetchSemanticsNode().size
            log("Vorschau-Ebene ${overlaySize.width}×${overlaySize.height}")
            for (corner in 0..3) {
                val current = stored().timeline.findClip("v")!!.motionTracks.single().refQuad
                var from = Offset.Zero
                var to = Offset.Zero
                compose.onNodeWithTag("tracking_overlay").performTouchInput {
                    from = Offset(current[corner * 2] * width, current[corner * 2 + 1] * height)
                    to = Offset((target[corner * 2] / 640 * width).toFloat(), (target[corner * 2 + 1] / 360 * height).toFloat())
                    down(from)
                    for (s in 1..10) {
                        advanceEventTime(16)
                        moveTo(from + (to - from) * (s / 10f))
                    }
                    advanceEventTime(16)
                    up()
                }
                compose.waitForIdle()
                // Gespeicherten Stand abwarten (Speichern ist zusammengefasst), bevor die nächste Ecke gezogen wird
                val reached = runCatching {
                    compose.waitUntil(8_000) {
                        val q = stored().timeline.findClip("v")!!.motionTracks.single().refQuad
                        hypot(q[corner * 2] * 640.0 - target[corner * 2], q[corner * 2 + 1] * 360.0 - target[corner * 2 + 1]) < 4
                    }
                }.isSuccess
                val q = stored().timeline.findClip("v")!!.motionTracks.single().refQuad
                log("Ecke $corner: von $from nach $to – gespeichert ${q.joinToString { "%.3f".format(it) }} (erreicht: $reached)")
                if (!reached) TestMedia.screenshot("122_tracking_ecke_$corner")
            }
            val placed = stored().timeline.findClip("v")!!.motionTracks.single()
            val placedPx = DoubleArray(8) { if (it % 2 == 0) placed.refQuad[it] * 640.0 else placed.refQuad[it] * 360.0 }
            val placeError = (0..3).maxOf { hypot(placedPx[it * 2] - target[it * 2], placedPx[it * 2 + 1] - target[it * 2 + 1]) }
            log("Bereich gesetzt, Abweichung zum Ziel ${"%.1f".format(placeError)} px")
            assertTrue("Ecken per Touch gesetzt ($placeError px)", placeError < 6)
            TestMedia.screenshot("122_tracking_bereich")

            // Vorwärts verfolgen (Analyse im Hintergrund, Vorschau läuft mit)
            chip("track_forward")
            compose.waitUntil(300_000) { stored().timeline.findClip("v")!!.motionTracks.single().frameCount >= 85 && !compose.exists(hasTestTag("track_progress")) }
            val tracked = stored().timeline.findClip("v")!!.motionTracks.single()
            log("Tracking: ${text("track_status")}")
            // Genauigkeit gegen die Grundwahrheit (Abweichung des Startbereichs eingerechnet)
            var worst = 0.0
            for (k in listOf(45, 60, 80, 100)) {
                val q = tracked.quadAt(Math.round(k * 1e6 / 30))
                val exp = Quads.map((Mat3(DoubleArray(9) { g[k][1 + it] }) * Mat3(DoubleArray(9) { g[frame][1 + it] }).inverse()!!).normalized(), placedPx)!!
                worst = max(worst, (0..3).maxOf { hypot(q[it * 2] * 640.0 - exp[it * 2], q[it * 2 + 1] * 360.0 - exp[it * 2 + 1]) })
            }
            log("Tracking-Abweichung höchstens ${"%.2f".format(worst)} px")
            assertTrue("Tracking genau ($worst px)", worst < 5)
            TestMedia.screenshot("123_tracking_fertig")

            // Logo wählen und an das Tracking koppeln
            seek(1.0)
            compose.tapTimeline("V2", 1.2)
            compose.waitUntil(5_000) { compose.exists(hasTestTag("toolbar_tracking")) }
            // Das Bedienfeld „Tracking“ bleibt beim Wechsel der Auswahl offen; ein Tipp auf das aktive
            // Werkzeug würde es schließen
            if (!compose.exists(hasTestTag("tracking_panel"))) chip("toolbar_tracking")
            compose.waitFor(hasTestTag("link_title"))
            assertTrue("Logo ausgewählt", !compose.exists(hasTestTag("track_add_planar")))
            chip("link_to_${tracked.id}")
            compose.waitUntil(5_000) { stored().timeline.findClip("logo")!!.trackLink != null }
            val link = stored().timeline.findClip("logo")!!.trackLink!!
            assertEquals(TrackFollow.PERSPECTIVE, link.follow)
            assertEquals(tracked.id, link.trackId)
            log("Gekoppelt: Anker ${link.anchorUs} µs, ${text("link_status")}")
            seek(2.5)
            TestMedia.screenshot("124_logo_gekoppelt")
            chip("link_follow_position")
            compose.waitUntil(5_000) { stored().timeline.findClip("logo")!!.trackLink!!.follow == TrackFollow.POSITION }
            chip("link_follow_perspective")
            chip("link_remove")
            compose.waitUntil(5_000) { stored().timeline.findClip("logo")!!.trackLink == null }
            chip("link_to_${tracked.id}")
            compose.waitUntil(5_000) { stored().timeline.findClip("logo")!!.trackLink != null }
        }
        // Nach dem Schließen alles im Projekt
        val reopened = stored()
        assertNotNull(reopened.timeline.findClip("v")!!.stabilization?.analysis)
        assertTrue(reopened.timeline.findClip("v")!!.motionTracks.single().frameCount >= 85)
        assertNotNull(reopened.timeline.findClip("logo")!!.trackLink)
    }
}
