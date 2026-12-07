package com.tingeltangel.videoeditor

import android.content.pm.ActivityInfo
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.core.model.ProjectSettings
import com.tingeltangel.videoeditor.core.model.Timeline
import com.tingeltangel.videoeditor.core.model.TimelineOps
import com.tingeltangel.videoeditor.engine.api.ProbeResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import android.util.Log
import androidx.compose.ui.test.onAllNodesWithContentDescription
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/**
 * Bedient die Multitrack-Timeline per Touch auf dem Gerät: Spuren, Clip per langem Drücken
 * auf eine andere Videospur ziehen (Überlagerung), Zoom per Zwei-Finger-Geste, horizontales und
 * vertikales Scrollen, Spur hinzufügen, Wiedergabe, Querformat.
 */
@RunWith(AndroidJUnit4::class)
class TimelineUiTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val container get() = (TestMedia.targetContext.applicationContext as VideoEditorApplication).container

    private fun asset(source: String, name: String): MediaAsset = runBlocking {
        val result = container.mediaServices.probe.probe(TestMedia.copy(source, name).toString())
        (result as? ProbeResult.Success)?.asset ?: throw AssertionError("Import $name: $result")
    }

    private fun seed(): String = runBlocking {
        val strand = asset("clip.mp4", "Strand.mp4")
        val hochkant = asset("clip.mov", "Hochkant.mov")
        val musik = asset("song.mp3", "Musik.mp3")
        val atmo = asset("tone.wav", "Atmo.wav")
        var counter = 0
        val id = { "clip${counter++}" }
        var timeline = Timeline.default()
        timeline = TimelineOps.appendAsset(timeline, strand, id)
        timeline = TimelineOps.appendAsset(timeline, hochkant, id)
        // Hochkant auf V2 ab 1 s legen – sein Ton weicht dabei automatisch auf A2 aus.
        val hochkantClip = timeline.track("V1")!!.clips[1]
        timeline = TimelineOps.moveClip(timeline, hochkantClip.id, "V2", 1_000_000)!!
        timeline = TimelineOps.appendAsset(timeline, musik, id) // A2 (hinten)
        timeline = TimelineOps.updateTrack(timeline, "A3") {
            it.copy(clips = listOf(com.tingeltangel.videoeditor.core.model.Clip("atmo", atmo.id, atmo.name, atmo.type, 500_000, atmo.durationUs)))
        }
        val repository = container.projectRepository
        val project = repository.createProject("E2E Timeline", ProjectSettings())
        repository.saveProject(project.copy(timeline = timeline, mediaPool = listOf(strand, hochkant, musik, atmo)).revised())
        project.id
    }

    @Test
    fun multitrackTimelineSupportsTouchEditing() {
        val projectId = seed()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.waitFor(hasText("E2E Timeline"))
            compose.onNodeWithText("E2E Timeline").performClick()
            compose.waitFor(hasTestTag("timeline_tracks"))

            // 4 Video- und 4 Audiospuren mit eigenem Kopf
            listOf("V4", "V3", "V2", "V1", "A1", "A2", "A3", "A4").forEach { compose.waitFor(hasTestTag("track_header_$it")) }
            Thread.sleep(2_500) // Filmstreifen und Wellenformen laden
            TestMedia.screenshot("08_timeline_multitrack")

            // Clip „Hochkant“ (V2, 1–4 s) per langem Drücken auf V4 ziehen.
            val tracks = compose.bounds("timeline_tracks")
            val density = compose.density.density
            val clipX = (16 + 60 * 2.5f) * density // StartInset + 2,5 s × 60 dp/s
            val fromY = compose.bounds("track_header_V2").center.y - tracks.top
            val toY = compose.bounds("track_header_V4").center.y - tracks.top
            val node = compose.onNodeWithTag("timeline_tracks")
            // Gesten-Zeitgeber laufen im Test über die Ereigniszeit: langes Drücken = Ereigniszeit vorstellen.
            node.performTouchInput {
                down(Offset(clipX, fromY))
                advanceEventTime(900)
                moveTo(Offset(clipX, fromY + 2f))
                advanceEventTime(100)
                moveTo(Offset(clipX, (fromY + toY) / 2))
                advanceEventTime(100)
                moveTo(Offset(clipX, toY))
            }
            Thread.sleep(300)
            TestMedia.screenshot("08b_timeline_clip_ziehen")
            node.performTouchInput { up() }
            compose.waitUntil(5_000) {
                runBlocking { container.projectRepository.getProject(projectId) }!!
                    .timeline.track("V4")!!.clips.any { it.name == "Hochkant" }
            }
            val moved = runBlocking { container.projectRepository.getProject(projectId) }!!.timeline
            val onV4 = moved.track("V4")!!.clips.single()
            assertTrue("Startzeit bleibt (${onV4.startUs})", abs(onV4.startUs - 1_000_000) < 150_000)
            assertTrue("V2 ist leer", moved.track("V2")!!.clips.isEmpty())
            assertEquals("Überlagerung bei 2 s", 2, moved.videoLayersAt(2_000_000).size)

            // Playhead per Tipp ins Lineal auf 2 s → Viewer meldet zwei Ebenen
            val ruler = compose.bounds("timeline_ruler")
            compose.onNodeWithTag("timeline_ruler").performTouchInput {
                down(Offset((16 + 60 * 2f) * density, ruler.height / 2))
                up()
            }
            compose.waitFor(hasText("2 Ebenen", substring = true))
            TestMedia.screenshot("09_timeline_ueberlagerung")

            // Zoom per Zwei-Finger-Geste
            val zoomBefore = compose.text("timeline_zoom")
            node.performTouchInput {
                pinch(center - Offset(60f, 0f), center - Offset(260f, 0f), center + Offset(60f, 0f), center + Offset(260f, 0f), 400)
            }
            compose.waitUntil(3_000) { compose.text("timeline_zoom") != zoomBefore }
            val zoomAfter = compose.text("timeline_zoom")
            assertTrue("Zoom vergrößert ($zoomBefore → $zoomAfter)", zoomPercent(zoomAfter) > zoomPercent(zoomBefore))

            // Horizontal scrollen: der Playhead (2 s) wandert im Lineal nach links
            node.performTouchInput { swipeLeft(startX = width * 0.8f, endX = width * 0.2f, durationMillis = 300) }
            Thread.sleep(800)

            // Vertikal scrollen: Spurköpfe wandern mit
            val a4Before = compose.position("track_header_A4").y
            node.performTouchInput { swipeUp(startY = height * 0.85f, endY = height * 0.1f, durationMillis = 300) }
            Thread.sleep(800)
            val a4After = compose.position("track_header_A4").y
            assertTrue("Vertikal gescrollt ($a4Before → $a4After)", a4After < a4Before - 10)
            TestMedia.screenshot("10_timeline_gescrollt_gezoomt")

            // Spur hinzufügen
            compose.onNodeWithContentDescription("Spur hinzufügen").performClick()
            compose.waitFor(hasText("Videospur hinzufügen"))
            compose.onNodeWithText("Videospur hinzufügen").performClick()
            compose.waitFor(hasTestTag("track_header_V5"))
            compose.waitUntil(5_000) {
                runBlocking { container.projectRepository.getProject(projectId) }!!.timeline.videoTracks.size == 5
            }

            // Wiedergabe der Mehrspur-Timeline starten
            // Während der Wiedergabe ändert sich der Timecode jedes Bild – Compose wird erst
            // am Ende „idle“. Daher prüfen wir den Fortschritt des Timecodes statt des Icons.
            val timecodeBefore = compose.text("playback_timecode")
            compose.onNodeWithContentDescription("Wiedergabe").performClick()
            Thread.sleep(1_500)
            val timecodeAfter = compose.text("playback_timecode")
            Log.i("DeviceTest", "Wiedergabe: $timecodeBefore → $timecodeAfter")
            assertTrue("Wiedergabe läuft ($timecodeBefore → $timecodeAfter)", timecodeAfter > timecodeBefore)
            compose.onAllNodesWithContentDescription("Pause").fetchSemanticsNodes()
                .takeIf { it.isNotEmpty() }
                ?.let { compose.onNodeWithContentDescription("Pause").performClick() }

            // Querformat
            scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
            Thread.sleep(2_000)
            compose.waitFor(hasTestTag("timeline_tracks"))
            TestMedia.screenshot("11_timeline_querformat")
            scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
        }
    }

    private fun zoomPercent(label: String): Int = label.filter { it.isDigit() }.toIntOrNull() ?: 0

    private fun ComposeTestRule.bounds(tag: String) =
        onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    /** Unbeschnittene Position (auch für Spuren außerhalb des sichtbaren Bereichs). */
    private fun ComposeTestRule.position(tag: String) =
        onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().positionInRoot

    private fun ComposeTestRule.text(tag: String): String =
        onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode()
            .config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }.orEmpty()

    private fun ComposeTestRule.waitFor(matcher: SemanticsMatcher, timeoutMs: Long = 10_000) {
        waitUntil(timeoutMs) { onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
    }
}
