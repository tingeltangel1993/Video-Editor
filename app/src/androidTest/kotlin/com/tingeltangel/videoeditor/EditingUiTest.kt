package com.tingeltangel.videoeditor

import android.util.Log
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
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
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tingeltangel.videoeditor.core.model.Clip
import com.tingeltangel.videoeditor.core.model.FrameRate
import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.core.model.MediaType
import com.tingeltangel.videoeditor.core.model.ProjectSettings
import com.tingeltangel.videoeditor.core.model.Timecode
import com.tingeltangel.videoeditor.core.model.Timeline
import com.tingeltangel.videoeditor.core.model.TimelineOps
import com.tingeltangel.videoeditor.engine.api.ProbeResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/**
 * Schnittfunktionen per Touch auf dem Gerät: Tippen wählt aus, Trim-Griffe ziehen,
 * Verschieben per langem Drücken mit und ohne Magnet, Teilen am Abspielkopf, Ripple-Löschen,
 * Rückgängig/Wiederholen, Mehrfachauswahl, Duplizieren, Kopieren/Einfügen, Löschen und
 * unabhängige Bearbeitung von Bild und Ton.
 *
 * Ausgangslage (30 fps, 60 dp pro Sekunde): Strand (3,023 s) auf V1+A1 ab 0, Atmo (3 s) auf A3
 * ab 1 s, Musik (3,03 s) auf A2 ab 3,6 s.
 */
@RunWith(AndroidJUnit4::class)
class EditingUiTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val container get() = (TestMedia.targetContext.applicationContext as VideoEditorApplication).container
    private val fps = FrameRate.FPS_30
    private lateinit var projectId: String

    private fun asset(source: String, name: String): MediaAsset = runBlocking {
        val result = container.mediaServices.probe.probe(TestMedia.copy(source, name).toString())
        (result as? ProbeResult.Success)?.asset ?: throw AssertionError("Import $name: $result")
    }

    private fun seed() = runBlocking {
        val strand = asset("clip.mp4", "Strand.mp4")
        val musik = asset("song.mp3", "Musik.mp3")
        val atmo = asset("tone.wav", "Atmo.wav")
        var counter = 0
        var timeline = TimelineOps.appendAsset(Timeline.default(), strand) { "s${counter++}" }
        timeline = TimelineOps.updateTrack(timeline, "A2") {
            it.copy(clips = listOf(Clip("musik", musik.id, musik.name, MediaType.AUDIO, 3_600_000, musik.durationUs)))
        }
        timeline = TimelineOps.updateTrack(timeline, "A3") {
            it.copy(clips = listOf(Clip("atmo", atmo.id, atmo.name, MediaType.AUDIO, 1_000_000, atmo.durationUs)))
        }
        val repository = container.projectRepository
        val project = repository.createProject("E2E Schnitt", ProjectSettings())
        repository.saveProject(project.copy(timeline = timeline, mediaPool = listOf(strand, musik, atmo)).revised())
        projectId = project.id
    }

    private fun stored(): Timeline = runBlocking { container.projectRepository.getProject(projectId) }!!.timeline

    private fun waitStored(what: String, condition: (Timeline) -> Boolean) {
        try {
            compose.waitUntil(5_000) { condition(stored()) }
        } catch (e: Throwable) {
            throw AssertionError("$what – gespeichert ist: ${stored().tracks.filter { it.clips.isNotEmpty() }.joinToString { t -> "${t.id}=${t.clips.map { "${it.name}[${it.startUs},${it.endUs})" }}" }}", e)
        }
    }

    private fun aligned(us: Long) = Timecode.frameStartUs(Timecode.frameIndex(us, fps), fps) == us

    @Test
    fun allEditingFunctionsByTouch() {
        seed()
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitFor(hasText("E2E Schnitt"))
            compose.onNodeWithText("E2E Schnitt").performClick()
            compose.waitFor(hasTestTag("timeline_tracks"))
            Thread.sleep(1_500) // Filmstreifen und Wellenformen

            val density = compose.density.density
            val tracks = compose.bounds("timeline_tracks")
            fun x(seconds: Double) = ((16 + 60 * seconds) * density).toFloat()
            // Mitte des sichtbaren Teils der Spur, relativ zur Spurfläche.
            fun lane(trackId: String): Float {
                val header = compose.onNodeWithTag("track_header_$trackId", useUnmergedTree = true).fetchSemanticsNode()
                val visible = header.boundsInRoot
                // Sichtbaren Teil der Spur treffen (auch wenn sie nur halb im Bild ist).
                val y = if (visible.height > 4f) {
                    visible.center.y
                } else {
                    header.positionInRoot.y + header.size.height / 2f
                }
                // Fläche jedes Mal neu messen: ein offenes Bedienfeld über der Werkzeugleiste verschiebt die Timeline
                val area = compose.bounds("timeline_tracks")
                Log.i("DeviceTest", "Spur $trackId: y=${y - area.top} (sichtbar $visible, Position ${header.positionInRoot}, Größe ${header.size}, Fläche $area)")
                return y - area.top
            }
            val node = compose.onNodeWithTag("timeline_tracks")

            fun longPressDrag(fromX: Float, y: Float, toX: Float) = node.performTouchInput {
                down(Offset(fromX, y))
                advanceEventTime(900)
                moveTo(Offset(fromX, y + 1f))
                for (i in 1..8) {
                    advanceEventTime(30)
                    moveTo(Offset(fromX + (toX - fromX) * i / 8f, y))
                }
                advanceEventTime(30)
                up()
            }

            // 1) Magnet: Musik so ziehen, dass ihr Anfang 0,13 s hinter dem Strand-Ende landet → rastet ein
            longPressDrag(x(4.2), lane("A2"), x(4.2 - 0.45))
            waitStored("Musik rastet am Strand-Ende ein") { it.findClip("musik")!!.startUs == 3_023_000L }
            Log.i("DeviceTest", "Magnet: Musik beginnt exakt bei ${stored().findClip("musik")!!.startUs} µs (Strand-Ende)")

            // 2) Ohne Magnet: gleiche Geste → Position nur auf Bildgrenze gerundet
            compose.onNodeWithContentDescription("Magnetisches Einrasten").performClick()
            longPressDrag(x(4.2), lane("A2"), x(4.2 + 0.3))
            waitStored("Musik frei verschoben") { it.findClip("musik")!!.startUs != 3_023_000L }
            val freeStart = stored().findClip("musik")!!.startUs
            assertTrue("auf Bildgrenze ($freeStart)", aligned(freeStart))
            assertTrue("≈ 3,323 s ($freeStart)", abs(freeStart - 3_323_000) <= fps.frameDurationUs + 2_000)
            compose.onNodeWithContentDescription("Magnetisches Einrasten").performClick()

            // 3) Auswählen: Tippen auf Strand wählt Bild + Ton
            node.performTouchInput { click(Offset(x(1.5), lane("V1"))) }
            compose.waitFor(hasText("2 Clips"))
            TestMedia.screenshot("12_auswahl_trimgriffe")

            // 4) Trimmen am rechten Griff: Ende ~1 s nach links
            val fromX = x(3.023) - 2 * density
            val toX = x(2.0)
            node.performTouchInput {
                down(Offset(fromX, lane("V1")))
                for (i in 1..10) {
                    advanceEventTime(16)
                    moveTo(Offset(fromX + (toX - fromX) * i / 10f, lane("V1")))
                }
            }
            Thread.sleep(300)
            TestMedia.screenshot("13_trimmen")
            node.performTouchInput { up() }
            val expectedEnd = 3_023_000L - ((fromX - toX) / density / 60f * 1_000_000f).toLong()
            waitStored("Strand getrimmt") { it.track("V1")!!.clips.single().durationUs < 2_500_000 }
            val trimmedV = stored().track("V1")!!.clips.single()
            val trimmedA = stored().track("A1")!!.clips.single()
            assertTrue("Ende auf Bildgrenze (${trimmedV.endUs})", aligned(trimmedV.endUs))
            assertTrue("Ende ≈ $expectedEnd (${trimmedV.endUs})", abs(trimmedV.endUs - expectedEnd) <= fps.frameDurationUs + 2_000)
            assertEquals("Ton mitgetrimmt", trimmedV.durationUs, trimmedA.durationUs)

            // 5) Teilen am Abspielkopf (1 s per Lineal)
            compose.onNodeWithTag("timeline_ruler").performTouchInput { click(Offset(x(1.0), height / 2f)) }
            tool("Teilen")
            waitStored("geteilt") { it.track("V1")!!.clips.size == 2 && it.track("A1")!!.clips.size == 2 }
            assertEquals(1_000_000L, stored().track("V1")!!.clips[1].startUs)

            // 6) Ripple-Löschen des linken Teils: rechter Teil rückt auf 0, Atmo (A3) bleibt
            node.performTouchInput { click(Offset(x(0.5), lane("V1"))) }
            compose.waitFor(hasText("2 Clips"))
            tool("Ripple-Löschen")
            waitStored("Ripple") { it.track("V1")!!.clips.size == 1 && it.track("V1")!!.clips[0].startUs == 0L }
            assertEquals(0L, stored().track("A1")!!.clips.single().startUs)
            assertEquals(1_000_000L, stored().findClip("atmo")!!.startUs)

            // 7) Rückgängig und Wiederholen
            compose.onNodeWithContentDescription("Rückgängig").performClick()
            waitStored("rückgängig") { it.track("V1")!!.clips.size == 2 }
            compose.onNodeWithContentDescription("Wiederholen").performClick()
            waitStored("wiederholt") { it.track("V1")!!.clips.size == 1 }

            // 8) Mehrfachauswahl: Strand (Bild+Ton) + Atmo, dann duplizieren.
            //    Vorher nach unten scrollen, damit A3 im Hochformat sichtbar ist.
            node.performTouchInput { swipeUp(startY = height * 0.9f, endY = height * 0.1f, durationMillis = 300) }
            Thread.sleep(800)
            assertTrue("A3 sichtbar", lane("A3") + 10 * density < compose.bounds("timeline_tracks").height)
            compose.onNodeWithContentDescription("Mehrfachauswahl").performClick()
            node.performTouchInput { click(Offset(x(0.5), lane("V1"))) }
            node.performTouchInput { click(Offset(x(2.0), lane("A3"))) }
            compose.waitFor(hasText("3 Clips"))
            TestMedia.screenshot("14_mehrfachauswahl")
            tool("Duplizieren")
            waitStored("dupliziert") { it.track("V1")!!.clips.size == 2 && it.track("A3")!!.clips.size == 2 }
            val dup = stored()
            val atmoCopy = dup.track("A3")!!.clips[1]
            assertTrue("Duplikat hinter dem Original", atmoCopy.startUs >= dup.findClip("atmo")!!.endUs)
            assertEquals("Duplikat gleich lang", dup.findClip("atmo")!!.durationUs, atmoCopy.durationUs)

            // 9) Kopieren, Einfügen (am Abspielkopf, weicht auf freie Spuren aus), Löschen
            val before = dup.tracks.sumOf { it.clips.size }
            tool("Kopieren")
            tool("Einfügen")
            waitStored("eingefügt") { it.tracks.sumOf { t -> t.clips.size } == before + 3 }
            TestMedia.screenshot("15_eingefuegt")
            tool("Löschen")
            waitStored("gelöscht") { it.tracks.sumOf { t -> t.clips.size } == before }

            // 10) Bild und Ton unabhängig: verknüpfte Auswahl aus → Tippen wählt nur das Bild
            compose.onNodeWithContentDescription("Mehrfachauswahl").performClick()
            compose.onNodeWithContentDescription("Verknüpfte Auswahl").performClick()
            node.performTouchInput { click(Offset(x(0.5), lane("V1"))) }
            compose.waitFor(hasText("1 Clip"))
            tool("+1 Bild")
            waitStored("nur Bild verschoben") { tl ->
                tl.track("V1")!!.clips[0].startUs == Timecode.frameStartUs(1, fps) && tl.track("A1")!!.clips[0].startUs == 0L
            }
            assertNotEquals(stored().track("V1")!!.clips[0].startUs, stored().track("A1")!!.clips[0].startUs)
            compose.onNodeWithContentDescription("Verknüpfte Auswahl").performClick()
            TestMedia.screenshot("16_nach_bearbeitung")
            Log.i("DeviceTest", "Touch-Schnitt: ${stored().tracks.filter { it.clips.isNotEmpty() }.joinToString { t -> "${t.id}=${t.clips.size}" }}")
        }
    }

    /** Werkzeug in der (scrollbaren) Werkzeugleiste antippen. */
    private fun tool(label: String) = compose.toolbarTool(label)

    private fun ComposeTestRule.bounds(tag: String) =
        onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    private fun ComposeTestRule.waitFor(matcher: SemanticsMatcher, timeoutMs: Long = 10_000) {
        waitUntil(timeoutMs) { onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
    }
}
