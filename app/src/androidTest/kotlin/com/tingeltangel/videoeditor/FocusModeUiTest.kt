package com.tingeltangel.videoeditor

import android.content.pm.ActivityInfo
import android.util.Log
import android.view.KeyEvent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipe
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tingeltangel.videoeditor.core.model.Clip
import com.tingeltangel.videoeditor.core.model.FrameRate
import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.core.model.MediaType
import com.tingeltangel.videoeditor.core.model.ProjectSettings
import com.tingeltangel.videoeditor.core.model.Timecode
import com.tingeltangel.videoeditor.core.model.Timeline
import com.tingeltangel.videoeditor.core.model.TimelineOps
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
 * Einzelspur-Ansicht auf dem Smartphone (Emulator, Pixel-6-Profil):
 * Spur vergrößern (Video und Audio), volle Breite, Auswahl, präzises Verschieben (±1/±10 Bilder und
 * Ziehen), Trimmen, Teilen, Zoom, Scrollen, Positionsanzeige – und jeder Weg zurück zur Übersicht
 * (Schaltfläche oben, Schaltfläche unten, Wischen nach unten, Doppeltippen, System-Zurück), ohne dass
 * Clips, Auswahl oder Undo-Verlauf verloren gehen.
 *
 * Ausgangslage (30 fps): Strand (3,023 s) auf V1+A1 ab 0, Hochkant (3,021 s) auf V2 ab 1 s mit Ton
 * auf A2, Musik (3,03 s) auf A3 ab 0,5 s.
 */
@RunWith(AndroidJUnit4::class)
class FocusModeUiTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val container get() = (TestMedia.targetContext.applicationContext as VideoEditorApplication).container
    private val fps = FrameRate.FPS_30
    private val frameUs = fps.frameDurationUs
    private lateinit var projectId: String

    private fun asset(source: String, name: String): MediaAsset = runBlocking {
        val result = container.mediaServices.probe.probe(TestMedia.copy(source, name).toString())
        (result as? ProbeResult.Success)?.asset ?: throw AssertionError("Import $name: $result")
    }

    private fun seed() = runBlocking {
        val strand = asset("clip.mp4", "Strand.mp4")
        val hochkant = asset("clip.mov", "Hochkant.mov")
        val musik = asset("song.mp3", "Musik.mp3")
        var counter = 0
        val id = { "f${counter++}" }
        var timeline = TimelineOps.appendAsset(Timeline.default(), strand, id)
        timeline = TimelineOps.appendAsset(timeline, hochkant, id)
        val hoch = timeline.track("V1")!!.clips[1]
        timeline = TimelineOps.moveClip(timeline, hoch.id, "V2", 1_000_000)!!
        timeline = TimelineOps.updateTrack(timeline, "A3") {
            it.copy(clips = listOf(Clip("musik", musik.id, musik.name, MediaType.AUDIO, 500_000, musik.durationUs)))
        }
        val repository = container.projectRepository
        val project = repository.createProject("E2E Einzelspur", ProjectSettings())
        repository.saveProject(project.copy(timeline = timeline, mediaPool = listOf(strand, hochkant, musik)).revised())
        projectId = project.id
    }

    private fun stored(): Timeline = runBlocking { container.projectRepository.getProject(projectId) }!!.timeline

    private fun waitStored(what: String, condition: (Timeline) -> Boolean) {
        try {
            compose.waitUntil(5_000) { condition(stored()) }
        } catch (e: Throwable) {
            throw AssertionError("$what – gespeichert: ${stored().tracks.filter { it.clips.isNotEmpty() }.joinToString { t -> "${t.id}=${t.clips.map { "${it.name}[${it.startUs},${it.endUs}) in=${it.sourceInUs}" }}" }}", e)
        }
    }

    private fun hochkant(t: Timeline = stored()) = t.track("V2")!!.clips.first()

    @Test
    fun singleTrackModeForVideoAndAudio() {
        seed()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.waitFor(hasText("E2E Einzelspur"))
            compose.onNodeWithText("E2E Einzelspur").performClick()
            compose.waitFor(hasTestTag("track_header_V2"))
            Thread.sleep(1_200)

            // 1) Videospur V2 vergrößern
            compose.onNodeWithContentDescription("V2 vergrößern").performClick()
            compose.waitFor(hasTestTag("focus_pane"))
            assertEquals("V2", compose.text("focus_track_name"))
            assertTrue("Übersicht ausgeblendet", !compose.exists(hasTestTag("track_header_V1")))
            val screenWidth = compose.onRoot().fetchSemanticsNode().size.width
            val laneWidth = compose.bounds("focus_track_area").width
            assertTrue("Spur nutzt die volle Breite ($laneWidth von $screenWidth)", laneWidth >= screenWidth * 0.98f)
            Thread.sleep(600) // Zentrieren nach dem Öffnen
            val zoomOpen = zoomPercent()
            assertTrue("stärker gezoomt als die Übersicht ($zoomOpen %)", zoomOpen >= 200)

            // 2) Clip auswählen – Positionsanzeige zeigt Start und Dauer bildgenau
            tapAt(2.5)
            compose.waitFor(hasText("2 Clips"))
            assertTrue(compose.text("focus_clip_info").startsWith("Hochkant · Start 00:00:01:00 · Dauer 00:00:03:00"))
            shot("17_einzelspur_video")

            // 3) Präzise verschieben: ±1 und ±10 Bilder
            compose.onNodeWithContentDescription("1 Bild später").performClick()
            waitStored("+1 Bild") { hochkant(it).startUs == Timecode.frameStartUs(31, fps) }
            compose.onNodeWithContentDescription("10 Bilder später").performClick()
            waitStored("+10 Bilder") { hochkant(it).startUs == Timecode.frameStartUs(41, fps) }
            assertEquals("Ton (A2) wandert mit", Timecode.frameStartUs(41, fps), stored().track("A2")!!.clips.single().startUs)
            compose.onNodeWithContentDescription("10 Bilder früher").performClick()
            compose.onNodeWithContentDescription("1 Bild früher").performClick()
            waitStored("zurück auf 1 s") { hochkant(it).startUs == 1_000_000L }

            // 4) Zoom: Schaltflächen und Zwei-Finger-Geste
            compose.onNodeWithContentDescription("Hineinzoomen").performClick()
            assertTrue("Zoom +", zoomPercent() > zoomOpen)
            compose.onNodeWithContentDescription("Herauszoomen").performClick()
            assertTrue("Zoom − (${zoomPercent()} vs $zoomOpen)", abs(zoomPercent() - zoomOpen) <= 1)
            val beforePinch = zoomPercent()
            compose.onNodeWithTag("focus_track_area").performTouchInput {
                pinch(center - Offset(40f, 0f), center - Offset(240f, 0f), center + Offset(40f, 0f), center + Offset(240f, 0f), 400)
            }
            assertTrue("Zwei-Finger-Zoom", zoomPercent() > beforePinch)

            // 5) Ganze Spur einpassen, dann horizontal scrollen
            compose.onNodeWithContentDescription("Spur einpassen").performClick()
            val rangeBefore = visibleRange()
            compose.onNodeWithTag("focus_track_area").performTouchInput {
                swipe(Offset(width * 0.2f, height * 0.5f), Offset(width * 0.7f, height * 0.5f), 300)
                swipe(Offset(width * 0.8f, height * 0.5f), Offset(width * 0.3f, height * 0.5f), 300)
            }
            Thread.sleep(800)
            val rangeAfter = visibleRange()
            assertTrue("horizontal gescrollt ($rangeBefore → $rangeAfter)", rangeAfter.first > rangeBefore.first)
            compose.onNodeWithContentDescription("Spur einpassen").performClick()
            Thread.sleep(300)

            // 6) Verschieben per langem Drücken: +0,5 s
            longPressDrag(from = 2.5, to = 3.0)
            waitStored("gezogen") { abs(hochkant(it).startUs - 1_500_000) <= 2 * frameUs }
            val moved = hochkant()
            assertTrue("auf Bildgrenze", Timecode.snapToFrame(moved.startUs, fps) == moved.startUs)

            // 7) Trimmen am rechten Griff: −0,7 s, Ton trimmt mit (vorher neu einpassen: Spur ist länger)
            compose.onNodeWithContentDescription("Spur einpassen").performClick()
            Thread.sleep(300)
            val end = moved.endUs / 1e6
            drag(from = end - 0.02, to = end - 0.72)
            waitStored("getrimmt") { hochkant(it).durationUs < moved.durationUs - 500_000 }
            val trimmed = hochkant()
            assertTrue("Ende ≈ ${(end - 0.7)} s (${trimmed.endUs})", abs(trimmed.endUs - (moved.endUs - 700_000)) <= 3 * frameUs)
            assertEquals("Ton gleich lang", trimmed.durationUs, stored().track("A2")!!.clips.single().durationUs)

            // 8) Schneiden am Abspielkopf (Lineal auf 2 s)
            compose.onNodeWithTag("focus_ruler").performTouchInput { click(Offset(xOf(2.0), height / 2f)) }
            compose.waitFor(hasText("Position 00:00:02:00"))
            tool("Teilen")
            waitStored("geteilt") { it.track("V2")!!.clips.size == 2 && it.track("A2")!!.clips.size == 2 }
            assertEquals(Timecode.snapToFrame(2_000_000, fps), stored().track("V2")!!.clips[1].startUs)

            // 9) Zurück über die untere Schaltfläche: nichts geht verloren
            val beforeSwitch = stored()
            val selectionBefore = compose.text("selection_count")
            compose.onNodeWithContentDescription("Übersicht anzeigen").performClick()
            compose.waitFor(hasTestTag("track_header_V1"))
            assertTrue(!compose.exists(hasTestTag("focus_pane")))
            assertEquals("Projekt unverändert", beforeSwitch, stored())
            assertEquals("Auswahl bleibt", selectionBefore, compose.text("selection_count"))
            assertTrue("Undo-Verlauf bleibt", compose.onNodeWithContentDescription("Rückgängig").fetchSemanticsNode().config.getOrNull(SemanticsProperties.Disabled) == null)
            shot("18_zurueck_in_der_uebersicht")

            // 10) Audiospur: über V2 öffnen und mit „Spur darunter“ zu A3 wechseln
            compose.onNodeWithContentDescription("V2 vergrößern").performClick()
            compose.waitFor(hasTestTag("focus_pane"))
            repeat(4) { compose.onNodeWithContentDescription("Spur darunter").performClick() }
            compose.waitFor(hasText("A3"))
            assertEquals("A3", compose.text("focus_track_name"))
            compose.onNodeWithContentDescription("Spur einpassen").performClick()
            Thread.sleep(800) // Wellenformen
            tapAt(2.0)
            compose.waitFor(hasText("1 Clip"))
            assertTrue(compose.text("focus_clip_info").startsWith("Musik · Start 00:00:00:15"))
            // Anfang um 0,5 s nach rechts trimmen: Quell-In wandert mit
            drag(from = 0.52, to = 1.02)
            waitStored("Musik getrimmt") { it.findClip("musik")!!.startUs > 800_000 }
            val musik = stored().findClip("musik")!!
            assertTrue("Start ≈ 1 s (${musik.startUs})", abs(musik.startUs - 1_000_000) <= 3 * frameUs)
            assertEquals("Quell-In = Trim", musik.startUs - 500_000, musik.sourceInUs)
            shot("19_einzelspur_audio")
            // Audio teilen am Abspielkopf (2 s)
            tool("Teilen")
            waitStored("Musik geteilt") { it.track("A3")!!.clips.size == 2 }

            // 11) Zurück per Wischen nach unten
            compose.onNodeWithTag("focus_track_area").performTouchInput { swipe(Offset(width * 0.9f, height * 0.05f), Offset(width * 0.9f, height * 0.95f), 250) }
            compose.waitFor(hasTestTag("track_header_V1"))

            // 12) Doppeltippen auf V1 öffnet die Einzelspur, System-Zurück schließt sie
            val tracks = compose.bounds("timeline_tracks")
            val v1 = compose.bounds("track_header_V1")
            compose.onNodeWithTag("timeline_tracks").performTouchInput {
                doubleClick(Offset((16 + 60 * 0.5f) * compose.density.density, v1.center.y - tracks.top))
            }
            compose.waitFor(hasTestTag("focus_pane"))
            assertEquals("V1", compose.text("focus_track_name"))
            InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            compose.waitFor(hasTestTag("track_header_V1"))

            // 13) Doppeltippen in der Einzelspur kehrt ebenfalls zurück; Querformat
            compose.onNodeWithContentDescription("V1 vergrößern").performClick()
            compose.waitFor(hasTestTag("focus_pane"))
            scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
            Thread.sleep(2_000)
            compose.waitFor(hasTestTag("focus_pane"))
            // Querformat-Schnittmodus: bearbeitete Spur links über die volle Breite der Schnittfläche, Vorschau ganz rechts
            val usable = compose.bounds("focus_pane").width
            val lane = compose.bounds("focus_track_area")
            val preview = compose.bounds("landscape_preview_column")
            val landscapeWidth = compose.onRoot().fetchSemanticsNode().size.width
            Log.i("DeviceTest", "Querformat: Spur ${lane.width} px, Schnittfläche $usable px, Vorschau ${preview.width} px, Bildschirm $landscapeWidth px")
            assertTrue("Spur füllt die Schnittfläche (${lane.width} von $usable)", lane.width >= usable - 2f)
            assertTrue("Spur ≥ 55 % der Breite (${lane.width} von $landscapeWidth)", lane.width >= landscapeWidth * 0.55f)
            assertTrue("Vorschau rechts neben der Spur", preview.left >= lane.right - 2f && preview.right >= landscapeWidth - 2f)
            shot("20_einzelspur_querformat")
            compose.onNodeWithTag("focus_track_area").performTouchInput { doubleClick(Offset(width * 0.9f, height * 0.5f)) }
            compose.waitFor(hasTestTag("track_header_V1"))
            scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
            Thread.sleep(1_000)

            val final = stored()
            // V1, A1: Strand · V2, A2: Hochkant geteilt · A3: Musik geteilt
            assertEquals("alle Clips vorhanden", 1 + 1 + 2 + 2 + 2, final.tracks.sumOf { it.clips.size })
            Log.i("DeviceTest", "Einzelspur: ${final.tracks.filter { it.clips.isNotEmpty() }.joinToString { t -> "${t.id}=${t.clips.size}" }}")
        }
    }

    // region Hilfen

    /** Bildschirmfoto erst, wenn die Oberfläche den neuesten Stand gezeichnet hat. */
    private fun shot(name: String) {
        compose.waitForIdle()
        Thread.sleep(300)
        TestMedia.screenshot(name)
    }

    /** Sichtbarer Bereich der Einzelspur laut Positionsanzeige (Sekunden). */
    private fun visibleRange(): Pair<Double, Double> {
        val parts = compose.text("focus_range").removePrefix("Sichtbar ").split(" – ")
        return parseTimecode(parts[0]) to parseTimecode(parts[1])
    }

    private fun parseTimecode(text: String): Double {
        val (h, m, s, f) = text.trim().split(":").map { it.toInt() }
        return Timecode.frameStartUs(((h * 3600L + m * 60 + s) * 30 + f), fps) / 1e6
    }

    /** x-Position (Pixel der Spurfläche bzw. des Lineals) einer Zeit – aus Bildlauf und Zoom der Ansicht. */
    private fun xOf(seconds: Double): Float {
        val (scrollX, pxPerSecond) = compose.onNodeWithTag("focus_track_area").fetchSemanticsNode().config[TimelineMappingKey]
        return (seconds * pxPerSecond - scrollX).toFloat()
    }

    private fun tapAt(seconds: Double) {
        val x = xOf(seconds)
        compose.onNodeWithTag("focus_track_area").performTouchInput { click(Offset(x, height * 0.5f)) }
    }

    /** Ziehen ohne langes Drücken (Trim-Griff). */
    private fun drag(from: Double, to: Double) {
        val x0 = xOf(from)
        val x1 = xOf(to)
        compose.onNodeWithTag("focus_track_area").performTouchInput {
            down(Offset(x0, height * 0.5f))
            for (i in 1..10) {
                advanceEventTime(16)
                moveTo(Offset(x0 + (x1 - x0) * i / 10f, height * 0.5f))
            }
            advanceEventTime(16)
            up()
        }
    }

    private fun longPressDrag(from: Double, to: Double) {
        val x0 = xOf(from)
        val x1 = xOf(to)
        compose.onNodeWithTag("focus_track_area").performTouchInput {
            down(Offset(x0, height * 0.5f))
            advanceEventTime(900)
            moveTo(Offset(x0, height * 0.5f + 1f))
            for (i in 1..8) {
                advanceEventTime(30)
                moveTo(Offset(x0 + (x1 - x0) * i / 8f, height * 0.5f))
            }
            advanceEventTime(30)
            up()
        }
    }

    private fun zoomPercent(): Int = compose.text("focus_zoom").filter { it.isDigit() }.toInt()

    private fun tool(label: String) {
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(label))
        compose.onNodeWithText(label).performClick()
        compose.waitForIdle()
    }

    private fun ComposeTestRule.bounds(tag: String) =
        onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    private fun ComposeTestRule.text(tag: String): String =
        onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode()
            .config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }.orEmpty()

    private fun ComposeTestRule.exists(matcher: SemanticsMatcher) =
        onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun ComposeTestRule.waitFor(matcher: SemanticsMatcher, timeoutMs: Long = 10_000) {
        waitUntil(timeoutMs) { onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
    }

    // endregion
}
