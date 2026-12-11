package com.tingeltangel.videoeditor

import android.util.Log
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tingeltangel.videoeditor.core.model.FrameRate
import com.tingeltangel.videoeditor.core.model.ProjectSettings
import com.tingeltangel.videoeditor.core.model.Timeline
import com.tingeltangel.videoeditor.core.model.Timecode
import com.tingeltangel.videoeditor.engine.api.ProbeResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Tempo in der echten App (Tests 1–10, 12 und 15 der Anforderung): neu importierter Clip steht auf
 * 100 %, Stufen 50/200/400/10 %, eigener Wert im Eingabefeld, Tonhöhe beibehalten an/aus, mehrere
 * Clips mit verschiedenem Tempo hintereinander, Speichern und erneut öffnen, KI-Interpolation an/aus,
 * Zurücksetzen auf 100 %. Geprüft wird jeweils das gespeicherte Projekt, nicht nur die Anzeige.
 */
@RunWith(AndroidJUnit4::class)
class SpeedUiTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val container get() = (TestMedia.targetContext.applicationContext as VideoEditorApplication).container
    private lateinit var projectId: String
    private val name = "E2E Tempo"
    private val fps = FrameRate.FPS_30

    private fun log(line: String) = Log.i("DeviceTest", "Tempo-UI: $line")

    private fun stored(): Timeline = runBlocking { container.projectRepository.getProject(projectId) }!!.timeline

    private fun waitStored(what: String, condition: (Timeline) -> Boolean) {
        try {
            compose.waitUntil(8_000) { condition(stored()) }
        } catch (e: Throwable) {
            throw AssertionError("$what – gespeichert: ${stored().tracks.filter { it.clips.isNotEmpty() }.map { tr -> tr.id + ":" + tr.clips.map { "${it.id}@${it.startUs}+${it.durationUs} ×${it.speed} ki=${it.interpolateFrames} pitch=${it.preservePitch}" } }}", e)
        }
    }

    private fun ComposeTestRule.exists(matcher: SemanticsMatcher) = onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun ComposeTestRule.waitFor(matcher: SemanticsMatcher, timeoutMs: Long = 10_000) = waitUntil(timeoutMs) { exists(matcher) }

    /** Leeres Projekt, dann zwei Videos über denselben Import wie die App (Galerie/Teilen) anhängen. */
    private fun seed() = runBlocking {
        val repository = container.projectRepository
        val project = repository.createProject(name, ProjectSettings(frameRate = fps))
        projectId = project.id
        val first = TestMedia.copy("clip.mp4", "TempoA.mp4").toString()
        val second = TestMedia.copy("clip.mp4", "TempoB.mp4").toString()
        val report = container.mediaImporter.importInto(projectId, listOf(first, second))
        log("Import: $report")
    }

    private fun open() {
        compose.waitFor(hasScrollToNodeAction())
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(name))
        compose.onNodeWithText(name).performClick()
        compose.waitFor(hasTestTag("timeline_tracks"), 20_000)
        Thread.sleep(1_000)
    }

    private fun fit() {
        compose.onNode(hasContentDescription("Timeline einpassen")).performClick()
        compose.waitForIdle()
        Thread.sleep(500)
    }

    private fun clips() = stored().track("V1")!!.clips.sortedBy { it.startUs }

    private fun preset(percent: Int) {
        runCatching { compose.onNodeWithTag("speed_preset_$percent").performScrollTo() }
        compose.onNodeWithTag("speed_preset_$percent").performClick()
        compose.waitForIdle()
    }

    private fun label(): String = compose.onNodeWithTag("speed_value", useUnmergedTree = true).fetchSemanticsNode()
        .config[androidx.compose.ui.semantics.SemanticsProperties.Text].joinToString("") { it.text }

    @Test
    fun speedPresetsCustomValuePitchInterpolationAndReopen() {
        seed()
        ActivityScenario.launch(MainActivity::class.java).use {
            open()
            val (a, b) = clips()
            val sourceA = a.durationUs
            // 1. Neu importierter Clip: 100 %
            assertEquals(1f, a.speed, 0f)
            assertEquals(1f, b.speed, 0f)
            compose.tapTimeline("V1", 0.5)
            compose.onNodeWithTag("toolbar_speed").performClick()
            compose.waitFor(hasTestTag("speed_panel"))
            assertTrue("Anzeige 100 % · Standard: ${label()}", label().contains("100 %") && label().contains("Standard"))
            assertTrue("100 % ist gewählt", compose.exists(hasTestTag("speed_preset_100") and isSelected()))
            TestMedia.screenshot("105_tempo_100")

            // 2.–5. Stufen: Länge = Quelle / Tempo, Folgeclip rückt nach, Ton bleibt synchron
            for ((percent, factor) in listOf(50 to 2.0, 200 to 0.5, 400 to 0.25, 10 to 10.0)) {
                preset(percent)
                val expected = Math.round(sourceA * factor)
                waitStored("$percent %") { t -> t.findClip(a.id)!!.let { c -> SpeedEditsPercent.of(c.speed) == percent && kotlin.math.abs(c.durationUs - expected) <= fps.frameDurationUs } }
                val t = stored()
                val clipA = t.findClip(a.id)!!
                val audioA = t.tracks.flatMap { it.clips }.first { it.linkId == clipA.linkId && it.id != clipA.id }
                assertEquals("$percent %: Ton gleich lang", clipA.durationUs, audioA.durationUs)
                assertEquals("$percent %: Folgeclip direkt dahinter", clipA.endUs, t.findClip(b.id)!!.startUs)
                assertTrue("Anzeige $percent %: ${label()}", label().contains("$percent %"))
                log("$percent %: Länge ${Timecode.format(clipA.durationUs, fps)} (Quelle ${sourceA / 1000} ms)")
            }
            TestMedia.screenshot("106_tempo_10")

            // 6. Eigener Wert über das Eingabefeld
            compose.onNodeWithTag("speed_input").performScrollTo()
            compose.onNodeWithTag("speed_input").performTextReplacement("137")
            compose.onNodeWithTag("speed_input").performImeAction()
            waitStored("137 %") { t -> SpeedEditsPercent.of(t.findClip(a.id)!!.speed) == 137 }
            assertTrue(label().contains("137 %"))

            // 7./8. Tonhöhe beibehalten aus und wieder an (gespeichert am Tonclip)
            compose.onNodeWithTag("speed_preserve_pitch").performScrollTo().performClick()
            waitStored("Tonhöhe aus") { t -> t.tracks.flatMap { it.clips }.any { it.linkId == a.linkId && it.id != a.id && !it.preservePitch } }
            compose.onNodeWithTag("speed_preserve_pitch").performClick()
            waitStored("Tonhöhe an") { t -> t.tracks.flatMap { it.clips }.filter { it.linkId == a.linkId && it.id != a.id }.all { it.preservePitch } }

            // 12. KI-Interpolation an bei 50 %
            preset(50)
            compose.onNodeWithTag("speed_interpolation").performScrollTo().performClick()
            waitStored("KI an") { t -> t.findClip(a.id)!!.interpolateFrames && SpeedEditsPercent.of(t.findClip(a.id)!!.speed) == 50 }
            compose.waitUntil(30_000) {
                val text = compose.onNodeWithTag("speed_interpolation_status", useUnmergedTree = true).fetchSemanticsNode()
                    .config[androidx.compose.ui.semantics.SemanticsProperties.Text].joinToString("") { it.text }
                text.contains("RIFE")
            }
            TestMedia.screenshot("107_tempo_ki")

            // 9. Zweiter Clip mit anderem Tempo dahinter (Timeline einpassen, damit er sichtbar ist)
            fit()
            compose.tapTimeline("V1", stored().findClip(b.id)!!.startUs / 1e6 + 0.3)
            compose.waitUntil(5_000) { label().contains("100 %") }
            preset(200)
            waitStored("zweiter Clip 200 %") { t -> SpeedEditsPercent.of(t.findClip(b.id)!!.speed) == 200 }
            val mixed = stored()
            assertEquals("A bleibt bei 50 %", 50, SpeedEditsPercent.of(mixed.findClip(a.id)!!.speed))
            assertEquals("B direkt hinter A", mixed.findClip(a.id)!!.endUs, mixed.findClip(b.id)!!.startUs)
            for (track in mixed.tracks) {
                val sorted = track.clips.sortedBy { it.startUs }
                for (i in 1 until sorted.size) assertTrue("keine Überlappung auf ${track.id}", sorted[i].startUs >= sorted[i - 1].endUs)
            }
            TestMedia.screenshot("108_tempo_zwei_clips")
        }

        // 10. Speichern, App neu starten, Projekt erneut öffnen: Tempo und Einstellungen bleiben
        val before = stored()
        ActivityScenario.launch(MainActivity::class.java).use {
            open()
            val after = stored()
            val (a, b) = after.track("V1")!!.clips.sortedBy { it.startUs }
            assertEquals(50, SpeedEditsPercent.of(a.speed))
            assertEquals(200, SpeedEditsPercent.of(b.speed))
            assertTrue(a.interpolateFrames)
            assertEquals(before.findClip(a.id)!!.durationUs, a.durationUs)
            compose.tapTimeline("V1", 0.5)
            compose.onNodeWithTag("toolbar_speed").performClick()
            compose.waitFor(hasTestTag("speed_panel"))
            assertTrue("nach dem Öffnen 50 %: ${label()}", label().contains("50 %"))
            // 15. KI aus: herkömmliche Zeitlupe, Tempo unverändert
            compose.onNodeWithTag("speed_interpolation").performScrollTo().performClick()
            waitStored("KI aus") { t -> !t.findClip(a.id)!!.interpolateFrames && SpeedEditsPercent.of(t.findClip(a.id)!!.speed) == 50 }
            // Zurücksetzen auf 100 %: ursprüngliche Länge
            compose.onNode(hasContentDescription("Tempo auf 100 % zurücksetzen")).performClick()
            waitStored("100 %") { t -> t.findClip(a.id)!!.speed == 1f }
            assertTrue(label().contains("Standard"))
            TestMedia.screenshot("109_tempo_zurueckgesetzt")
        }
    }
}

/** Prozentwert wie in der App (33 % für ⅓). */
private object SpeedEditsPercent {
    fun of(speed: Float): Int = com.tingeltangel.videoeditor.core.model.SpeedEdits.percent(speed)
}
