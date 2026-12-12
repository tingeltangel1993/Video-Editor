package com.tingeltangel.videoeditor

import android.content.pm.ActivityInfo
import android.util.Log
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipe
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tingeltangel.videoeditor.core.model.Clip
import com.tingeltangel.videoeditor.core.model.FrameRate
import com.tingeltangel.videoeditor.core.model.FrameRuler
import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.core.model.ProjectSettings
import com.tingeltangel.videoeditor.core.model.Timecode
import com.tingeltangel.videoeditor.core.model.Timeline
import com.tingeltangel.videoeditor.core.model.TimelineOps
import com.tingeltangel.videoeditor.engine.api.ProbeResult
import com.tingeltangel.videoeditor.feature.editor.RulerFrameLabel
import com.tingeltangel.videoeditor.feature.editor.RulerFramesKey
import com.tingeltangel.videoeditor.feature.editor.timeline.TimelineMappingKey
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/**
 * Zoom-Schaltfläche (Gesamtansicht ↔ 2500 %) und bildgenaue Nummerierung im Lineal – per Touch in
 * der echten App, gegen die tatsächliche Abbildung Zeit → x der Timeline geprüft.
 */
@RunWith(AndroidJUnit4::class)
class TimelineZoomUiTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val container get() = (TestMedia.targetContext.applicationContext as VideoEditorApplication).container

    private fun log(line: String) = Log.i("DeviceTest", "Zoom-UI: $line")

    private val maxDescription = "Maximal hineinzoomen"
    private val fitDescription = "Timeline einpassen"

    private fun asset(file: String, name: String): MediaAsset = runBlocking {
        (container.mediaServices.probe.probe(TestMedia.copy(file, name).toString()) as ProbeResult.Success).asset
    }

    /** Projekt mit 12 s Bildern auf V1 (drei Clips à 4 s) in der Bildrate [rate]. */
    private fun seed(name: String, rate: FrameRate): String = runBlocking {
        val photo = asset("photo.jpg", "Z${rate.numerator}.jpg")
        var t = Timeline.default()
        t = TimelineOps.updateTrack(t, "V1") { track ->
            track.copy(clips = (0 until 3).map { Clip("z$it", photo.id, "Bild $it", photo.type, it * 4_000_000L, 4_000_000L) })
        }
        val repository = container.projectRepository
        val project = repository.createProject(name, ProjectSettings(frameRate = rate))
        repository.saveProject(project.copy(timeline = t, mediaPool = listOf(photo)).revised())
        project.id
    }

    private fun open(name: String) {
        compose.waitUntil(20_000) { compose.onAllNodes(hasScrollToNodeAction()).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(name))
        compose.onNodeWithText(name).performClick()
        compose.waitFor(hasTestTag("timeline_tracks"), 20_000)
        Thread.sleep(800)
        compose.waitForIdle()
    }

    private fun mapping(tag: String = "timeline_tracks"): Pair<Float, Float> =
        compose.onNodeWithTag(tag).fetchSemanticsNode().config[TimelineMappingKey]

    private fun has(description: String) = compose.onAllNodes(hasContentDescription(description)).fetchSemanticsNodes().isNotEmpty()

    private fun toggle(expectAfter: String) {
        compose.onNodeWithTag("timeline_zoom_toggle", useUnmergedTree = true).performClick()
        compose.waitForIdle()
        compose.waitUntil(3_000) { has(expectAfter) }
    }

    private fun zoomText(): String = compose.text("timeline_zoom")

    /** Bildindex der Positionsanzeige (HH:MM:SS:FF, nominale Bildrate). */
    private fun shownFrame(rate: FrameRate): Long {
        val p = compose.text("playback_timecode").split(":").map { it.trim().toLong() }
        return ((p[0] * 3600 + p[1] * 60 + p[2]) * rate.nominalFps) + p[3]
    }

    /** Wartet, bis die Positionsanzeige Bild [frame] zeigt und (bei Bild-Beschriftung) das Lineal es enthält. */
    private fun awaitFrame(rate: FrameRate, frame: Long, inRuler: Boolean = false) {
        val ok = runCatching {
            compose.waitUntil(10_000) {
                shownFrame(rate) == frame && (!inRuler || compose.onNodeWithTag("timeline_ruler").fetchSemanticsNode().config[RulerFramesKey].any { it.frame == frame })
            }
        }.isSuccess
        if (!ok) {
            val ruler = compose.onNodeWithTag("timeline_ruler").fetchSemanticsNode().config
            log("Bild $frame nicht erreicht: Anzeige Bild ${shownFrame(rate)}, Lineal ${ruler[RulerFramesKey].map { it.frame }}, Abbildung ${ruler[TimelineMappingKey]}")
            TestMedia.screenshot("127_zoom_nicht_erreicht")
        }
        assertTrue("Bild $frame angezeigt${if (inRuler) " und im Lineal" else ""}", ok)
        compose.waitForIdle()
    }

    /**
     * Prüft die Bild-Beschriftungen des Lineals gegen die Abbildung Zeit → x: richtige Nummer je Bild,
     * Lage auf dem Bildanfang, keine Überlappung; bei [everyFrame] jedes Bild beschriftet.
     */
    private fun checkLabels(rate: FrameRate, everyFrame: Boolean, context: String): List<RulerFrameLabel> {
        compose.waitForIdle()
        val node = compose.onNodeWithTag("timeline_ruler").fetchSemanticsNode()
        val (scrollX, pps) = node.config[TimelineMappingKey]
        assertEquals("$context: Lineal und Spuren gleich abgebildet", mapping(), scrollX to pps)
        val labels = node.config[RulerFramesKey]
        assertTrue("$context: Bildnummern sichtbar", labels.isNotEmpty())
        val n = rate.nominalFps.toLong()
        for (l in labels) {
            val x = Timecode.frameStartUs(l.frame, rate) / 1e6 * pps - scrollX
            assertEquals("$context: Bild ${l.frame} auf seinem Anfang", x, l.x.toDouble(), 0.75)
            val expected = if (l.frame % n == 0L) FrameRuler.secondLabel(l.frame / n) else (l.frame % n).toString()
            assertEquals("$context: Beschriftung von Bild ${l.frame}", expected, l.text)
        }
        val frames = labels.map { it.frame }
        assertEquals("$context: aufsteigend", frames.sorted(), frames)
        if (everyFrame) assertTrue("$context: jedes Bild nummeriert $frames", frames.zipWithNext().all { (a, b) -> b - a == 1L })
        // Nummern (ohne Sekunden-Beschriftung) überlappen nicht: Abstand mind. 14 dp
        val density = TestMedia.targetContext.resources.displayMetrics.density
        val numbers = labels.filter { it.frame % n != 0L }
        assertTrue("$context: Abstand der Nummern", numbers.zipWithNext().all { (a, b) -> b.x - a.x >= 14 * density })
        return labels
    }

    @Test
    fun zoomButtonTogglesFitAndMaxAndRulerNumbersFrames() {
        val rate = FrameRate.FPS_25
        seed("E2E Zoom 25", rate)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            open("E2E Zoom 25")
            // Ausgangslage 100 %: nicht eingepasst → Symbol „einpassen“ (Pfeile nach außen)
            assertEquals("100 %", zoomText())
            assertTrue(has(fitDescription))
            val before = compose.text("timeline_zoom")

            // 1) Gesamtansicht → Symbol wechselt auf „maximal hineinzoomen“ (Pfeile nach innen)
            toggle(maxDescription)
            val fit = mapping()
            val fitZoom = zoomText()
            log("Gesamtansicht: $before → $fitZoom, Abbildung $fit")
            TestMedia.screenshot("125_zoom_gesamtansicht")
            // Abspielkopf auf 5 s setzen: Gesamtansicht bleibt (nichts nachzuführen)
            compose.onNodeWithTag("timeline_ruler").performTouchInput { click(Offset((5.02 * fit.second - fit.first).toFloat(), height / 2f)) }
            awaitFrame(rate, 5L * 25)
            assertEquals("Gesamtansicht bleibt nach Sprung", fit, mapping())
            assertTrue(has(maxDescription))

            // 2) Maximal: 2500 %, Abspielkopf sichtbar (mittig)
            toggle(fitDescription)
            val max = mapping()
            assertEquals("2500 %", zoomText())
            val width = compose.onNodeWithTag("timeline_tracks").fetchSemanticsNode().size.width
            val playheadX = 5.0 * max.second - max.first
            log("Maximal: ${zoomText()}, Abbildung $max, Abspielkopf bei ${"%.0f".format(playheadX)} von $width px")
            assertTrue("Abspielkopf sichtbar ($playheadX)", playheadX in 0.0..width.toDouble())
            assertTrue("Abspielkopf mittig", abs(playheadX - width / 2.0) < width * 0.1)
            checkLabels(rate, everyFrame = true, "25 fps maximal")
            TestMedia.screenshot("126_zoom_maximal_25fps")

            // 3) Beliebig oft umschalten: genau zwei Zustände, ohne Drift oder Sprünge
            repeat(5) {
                toggle(maxDescription)
                assertEquals("Gesamtansicht #$it", fit, mapping())
                toggle(fitDescription)
                assertEquals("Maximal #$it", max, mapping())
            }

            // 7) Horizontal scrollen bei 2500 %: Nummerierung bleibt richtig
            compose.onNodeWithTag("timeline_tracks").performTouchInput { swipe(Offset(width * 0.7f, height * 0.3f), Offset(width * 0.35f, height * 0.3f), 400) }
            Thread.sleep(900)
            compose.waitForIdle()
            assertTrue("gescrollt", mapping().first > max.first)
            checkLabels(rate, everyFrame = true, "nach Scrollen")
            // Scrollen ist eine manuelle Änderung → Schaltfläche passt wieder ein
            assertTrue(has(fitDescription))

            // 8) Abspielkopf bildgenau: Tipp in die Mitte eines Bildes im Lineal wählt genau dieses Bild
            val (sx, pps) = mapping()
            val labels = checkLabels(rate, everyFrame = true, "vor Tipp")
            val target = labels.first { it.x > 40 && it.frame % 25 != 0L }.frame
            val cellCenter = (Timecode.frameStartUs(target, rate) / 1e6 * pps - sx) + pps / 25 / 2
            compose.onNodeWithTag("timeline_ruler").performTouchInput { click(Offset(cellCenter.toFloat(), height / 2f)) }
            awaitFrame(rate, target)
            assertEquals("Tipp auf Bild $target", target, shownFrame(rate))
            log("Tipp auf Bild $target → ${compose.text("playback_timecode")}")
            // Bildweise weiter über eine ganze Sekunde: jedes Bild 0…24 einmal, Anzeige und Lineal stimmen
            toggle(maxDescription) // einpassen
            compose.onNodeWithTag("timeline_ruler").performTouchInput { click(Offset((1.02 * fit.second - fit.first).toFloat(), height / 2f)) }
            awaitFrame(rate, 25L)
            toggle(fitDescription) // maximal, Abspielkopf (1,00 s) mittig
            val seen = sortedMapOf<Long, String>()
            for (step in 0 until 25) {
                awaitFrame(rate, 25L + step, inRuler = true)
                val frame = shownFrame(rate)
                assertEquals("Schritt $step", 25L + step, frame)
                val visible = checkLabels(rate, everyFrame = true, "Bild $frame")
                visible.forEach { seen[it.frame] = it.text }
                assertTrue("Bild $frame im Lineal sichtbar", visible.any { it.frame == frame } || frame % 25 == 0L)
                compose.onNodeWithContentDescription("Ein Bild vor").performClick()
                compose.waitForIdle()
            }
            assertEquals("Sekunde 1 vollständig nummeriert", listOf("00:01") + (1..24).map { "$it" }, (25L..49L).map { seen[it] })
            TestMedia.screenshot("127_zoom_bild_fuer_bild")

            // 4) Pinch-to-Zoom aus der Gesamtansicht → manueller Zoom, Symbol „einpassen“
            toggle(maxDescription)
            assertEquals(fit, mapping())
            compose.onNodeWithTag("timeline_tracks").performTouchInput {
                pinch(center - Offset(40f, 0f), center - Offset(200f, 0f), center + Offset(40f, 0f), center + Offset(200f, 0f), 400)
            }
            Thread.sleep(500)
            compose.waitForIdle()
            log("Pinch: ${zoomText()}")
            assertTrue("Pinch vergrößert", mapping().second > fit.second * 1.5f)
            assertTrue("nach Pinch: einpassen", has(fitDescription))
            toggle(maxDescription)
            assertEquals("Pinch → Gesamtansicht", fit, mapping())
            // Herauszoomen per Pinch bis unter die Gesamtansicht → ebenfalls „einpassen“
            compose.onNodeWithTag("timeline_tracks").performTouchInput {
                pinch(center - Offset(200f, 0f), center - Offset(40f, 0f), center + Offset(200f, 0f), center + Offset(40f, 0f), 400)
            }
            Thread.sleep(500)
            assertTrue(has(fitDescription))
            toggle(maxDescription)

            // Einzelspur-Ansicht: dieselbe Schaltfläche
            compose.onNodeWithContentDescription("V1 vergrößern").performClick()
            compose.waitFor(hasTestTag("focus_pane"))
            compose.fitTimeline("Spur einpassen")
            assertTrue(has(maxDescription))
            compose.onNodeWithTag("focus_zoom_toggle", useUnmergedTree = true).performClick()
            compose.waitUntil(3_000) { compose.text("focus_zoom") == "2500 %" }
            compose.onNodeWithTag("focus_zoom_toggle", useUnmergedTree = true).performClick()
            compose.waitUntil(3_000) { has(maxDescription) }
            compose.onNodeWithContentDescription("Übersicht anzeigen").performClick()
            compose.waitFor(hasTestTag("track_header_V1"))

            // 9) Querformat: gleiche Schaltfläche, gleiche Zustände
            scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
            Thread.sleep(1_800)
            compose.waitForIdle()
            compose.fitTimeline()
            assertTrue("quer: Gesamtansicht", has(maxDescription))
            val fitLandscape = mapping()
            toggle(fitDescription)
            assertEquals("2500 %", zoomText())
            checkLabels(rate, everyFrame = true, "quer maximal")
            TestMedia.screenshot("128_zoom_maximal_quer")
            toggle(maxDescription)
            assertEquals(fitLandscape, mapping())
            scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
            Thread.sleep(1_800)
            compose.waitForIdle()
            compose.fitTimeline()
            assertTrue("hoch: Gesamtansicht", has(maxDescription))
            scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
        }
    }

    @Test
    fun frameNumberingFollowsTheProjectFrameRate() {
        val rates = listOf(FrameRate.FPS_24, FrameRate.FPS_29_97, FrameRate.FPS_30, FrameRate.FPS_50, FrameRate.FPS_60)
        for (rate in rates) {
            val name = "E2E Zoom ${rate.label}"
            seed(name, rate)
            ActivityScenario.launch(MainActivity::class.java).use {
                open(name)
                compose.fitTimeline()
                val fit = mapping()
                // Abspielkopf auf 2 s (Timecode-Sekunde 2 beginnt mit Bild 2·nominal)
                val second2 = Timecode.frameStartUs(2L * rate.nominalFps, rate)
                compose.onNodeWithTag("timeline_ruler").performTouchInput { click(Offset((second2 / 1e6 * fit.second - fit.first + 0.25).toFloat(), height / 2f)) }
                awaitFrame(rate, 2L * rate.nominalFps)
                assertEquals("${rate.label}: Sprung auf 00:00:02:00", 2L * rate.nominalFps, shownFrame(rate))
                toggle(fitDescription)
                assertEquals("2500 %", zoomText())
                val labels = checkLabels(rate, everyFrame = true, rate.label)
                assertTrue("${rate.label}: Sekunde 2 beschriftet", labels.any { it.text == "00:02" })
                // Bild für Bild über die Sekundengrenze zurück: Nummern zählen rückwärts bis nominal − 1
                compose.onNodeWithContentDescription("Ein Bild zurück").performClick()
                awaitFrame(rate, 2L * rate.nominalFps - 1, inRuler = true)
                val back = checkLabels(rate, everyFrame = true, "${rate.label} zurück")
                assertEquals("${rate.nominalFps - 1}", back.first { it.frame == 2L * rate.nominalFps - 1 }.text)
                log("${rate.label}: ${labels.joinToString(" ") { it.text }}")
                if (rate == FrameRate.FPS_60 || rate == FrameRate.FPS_29_97) TestMedia.screenshot("129_zoom_maximal_${rate.numerator}")
            }
        }
    }

    private fun ComposeTestRule.text(tag: String): String =
        onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode()
            .config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }.orEmpty()

    private fun ComposeTestRule.waitFor(matcher: SemanticsMatcher, timeoutMs: Long = 10_000) {
        waitUntil(timeoutMs) { onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
    }
}
