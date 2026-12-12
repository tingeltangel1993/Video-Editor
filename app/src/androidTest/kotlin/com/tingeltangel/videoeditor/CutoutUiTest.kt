package com.tingeltangel.videoeditor

import android.util.Log
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.printToLog
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tingeltangel.videoeditor.core.model.Clip
import com.tingeltangel.videoeditor.core.model.CutoutCategory
import com.tingeltangel.videoeditor.core.model.MediaType
import com.tingeltangel.videoeditor.core.model.ProjectSettings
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

/**
 * Automatisches Ausschneiden in der echten App, per Touch: Videoclip wählen → „KI-Ausschneiden“ →
 * erkannte Personen werden angeboten → Person antippen → Masken werden mit Fortschritt berechnet →
 * Ein/Aus, Zoom, Pinselkorrektur (Neuberechnung) – geprüft am gespeicherten Projekt.
 */
@RunWith(AndroidJUnit4::class)
class CutoutUiTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val context get() = TestMedia.targetContext
    private val container get() = (context.applicationContext as VideoEditorApplication).container
    private lateinit var projectId: String
    private val name = "E2E Ausschneiden"

    private fun log(line: String) = Log.i("DeviceTest", "Freistellung-UI: $line")

    private fun stored() = runBlocking { container.projectRepository.getProject(projectId) }!!

    private fun ComposeTestRule.exists(matcher: SemanticsMatcher) = onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun ComposeTestRule.waitFor(matcher: SemanticsMatcher, timeoutMs: Long = 10_000) = waitUntil(timeoutMs) { exists(matcher) }

    private fun seed() = runBlocking {
        val probe = container.mediaServices.probe
        val video = (probe.probe(TestMedia.copy("cutout_person.mp4", "E2E_Person.mp4").toString()) as ProbeResult.Success).asset
        val repo = container.projectRepository
        val project = repo.createProject(name, ProjectSettings())
        projectId = project.id
        // 1 s (15 Bilder): genug für den Ablauf, kurz genug für den Emulator
        val t = TimelineOps.updateTrack(Timeline.default(), "V1") { it.copy(clips = listOf(Clip("v", video.id, video.name, MediaType.VIDEO, 0, 1_000_000))) }
        repo.saveProject(project.copy(timeline = t, mediaPool = listOf(video)).revised())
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
    fun detectSelectCutOutAndCorrectByTouch() {
        seed()
        ActivityScenario.launch(MainActivity::class.java).use {
            open()
            seek(0.0)
            compose.tapTimeline("V1", 0.5)
            seek(0.0)
            chip("toolbar_cutout")
            compose.waitFor(hasTestTag("cutout_panel"))
            assertTrue("als KI gekennzeichnet", compose.exists(hasTestTag("cutout_ai_badge")))
            // Beim Öffnen wird das Bild am Abspielkopf durchsucht: Personen einzeln angeboten
            compose.waitFor(hasTestTag("cutout_candidate_0"), 180_000)
            log("Kandidaten: " + (0 until 12).filter { compose.exists(hasTestTag("cutout_candidate_$it")) }.joinToString { "$it" })
            TestMedia.screenshot("130_ausschneiden_erkennung")
            chip("cutout_candidate_0")
            // Masken für den ganzen Clip (Fortschritt im Bedienfeld)
            compose.waitUntil(30_000) { stored().timeline.findClip("v")?.cutout != null }
            assertEquals(CutoutCategory.PERSON, stored().timeline.findClip("v")!!.cutout!!.target.category)
            compose.waitUntil(900_000) { stored().timeline.findClip("v")?.cutout?.analysis?.complete == true }
            val analysis = stored().timeline.findClip("v")!!.cutout!!.analysis!!
            log("Fertig: ${analysis.frameCount} Bilder, ${analysis.msPerFrame} ms je Bild; Status „${text("cutout_status")}“")
            assertTrue(analysis.frameCount >= 15)
            compose.waitUntil(5_000) { text("cutout_status").contains("freigestellt") }
            Thread.sleep(800)
            TestMedia.screenshot("131_ausschneiden_fertig")

            // Ein/Aus (nicht destruktiv)
            chip("cutout_enabled")
            compose.waitUntil(5_000) { stored().timeline.findClip("v")!!.cutout!!.enabled == false }
            chip("cutout_enabled")
            compose.waitUntil(5_000) { stored().timeline.findClip("v")!!.cutout!!.enabled }

            // Zoom in der Vorschau
            compose.onNodeWithTag("cutout_panel").performScrollToNode(hasTestTag("cutout_zoom_2"))
            compose.waitForIdle()
            compose.onNodeWithTag("cutout_zoom_2").performClick()
            compose.waitForIdle()
            // Zustand im Bedienfeld (Chip gewählt), dann die vergrößerte Vorschau
            val zoomed = runCatching { compose.waitUntil(5_000) { compose.exists(hasTestTag("cutout_zoom_2") and isSelected()) } }
            if (zoomed.isFailure) {
                TestMedia.screenshot("132_ausschneiden_zoom_fehler")
                compose.onRoot(useUnmergedTree = true).printToLog("Freistellung-UI")
            }
            zoomed.getOrThrow()
            compose.waitFor(hasTestTag("viewer_zoomed"))
            Thread.sleep(600)
            TestMedia.screenshot("132_ausschneiden_zoom")
            chip("cutout_zoom_1")
            compose.waitUntil(5_000) { !compose.exists(hasTestTag("viewer_zoomed")) }

            // Pinsel „entfernen“ über den Kopf (oben im Personenrahmen) → Neuberechnung
            chip("cutout_tool_remove")
            val box = stored().timeline.findClip("v")!!.cutout!!.target.box
            val hx = (box[0] + box[2]) / 2f
            val hy = box[1] + (box[3] - box[1]) * 0.08f
            compose.onNodeWithTag("cutout_overlay").performTouchInput {
                swipe(Offset(width * (hx - 0.02f), height * hy), Offset(width * (hx + 0.02f), height * hy), durationMillis = 400)
            }
            compose.waitUntil(10_000) { stored().timeline.findClip("v")!!.cutout!!.corrections.size == 1 }
            compose.waitUntil(600_000) { stored().timeline.findClip("v")!!.cutout!!.analysis!!.maskFile != analysis.maskFile }
            val after = stored().timeline.findClip("v")!!.cutout!!
            log("Korrektur: ${after.corrections.first().points.size / 2} Punkte, neue Masken ${after.analysis!!.maskFile}")
            Thread.sleep(800)
            TestMedia.screenshot("133_ausschneiden_korrektur")
            chip("cutout_tool_select")
        }
    }
}
