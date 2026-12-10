package com.tingeltangel.videoeditor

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
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tingeltangel.videoeditor.core.model.AnimTarget
import com.tingeltangel.videoeditor.core.model.keys
import com.tingeltangel.videoeditor.core.model.AudioMath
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
 * Audio-Bedienung in der App: Clip-Lautstärke, Fade In/Out (Regler und Ziehen am Fade-Griff),
 * Keyframes setzen/ändern/löschen, Mixer (Spur-Fader, Panorama, stumm, solo, Master, Limiter),
 * Undo eines ganzen Reglerzugs, Pegelanzeige und Ausgabestatus während der Wiedergabe.
 */
@RunWith(AndroidJUnit4::class)
class AudioUiTest {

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
        val musik = asset("mix_700.mp3", "Musik.mp3")
        val atmo = asset("mix_300.wav", "Atmo.wav")
        val sprecher = asset("mix_1100.aac", "Sprecher.aac")
        var t = Timeline.default()
        t = TimelineOps.updateTrack(t, "A1") { it.copy(clips = listOf(Clip("musik", musik.id, "Musik", MediaType.AUDIO, 0, 4_000_000))) }
        t = TimelineOps.updateTrack(t, "A2") { it.copy(clips = listOf(Clip("atmo", atmo.id, "Atmo", MediaType.AUDIO, 0, 4_000_000))) }
        t = TimelineOps.updateTrack(t, "A3") { it.copy(clips = listOf(Clip("sprecher", sprecher.id, "Sprecher", MediaType.AUDIO, 500_000, 3_000_000))) }
        val repository = container.projectRepository
        val project = repository.createProject("E2E Audio", ProjectSettings())
        repository.saveProject(project.copy(timeline = t, mediaPool = listOf(musik, atmo, sprecher)).revised())
        projectId = project.id
    }

    private fun stored(): Timeline = runBlocking { container.projectRepository.getProject(projectId) }!!.timeline

    private fun waitStored(what: String, condition: (Timeline) -> Boolean) {
        try {
            compose.waitUntil(5_000) { condition(stored()) }
        } catch (e: Throwable) {
            val t = stored()
            throw AssertionError("$what – gespeichert: ${t.tracks.filter { it.clips.isNotEmpty() }.map { tr -> "${tr.id} vol=${tr.volume} pan=${tr.pan} m=${tr.isMuted} s=${tr.isSolo} ${tr.clips.map { c -> "${c.name} g=${c.gainDb} in=${c.fadeInUs} out=${c.fadeOutUs} k=${c.keys(AnimTarget.VOLUME)}" }}" }} master=${t.master}", e)
        }
    }

    private fun setProgress(description: String, value: Float) {
        compose.onNodeWithContentDescription(description).performSemanticsAction(SemanticsActions.SetProgress) { it(value) }
        compose.waitForIdle()
    }

    @Test
    fun audioClipEditingAndMixer() {
        seed()
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitFor(hasText("E2E Audio"))
            compose.onNodeWithText("E2E Audio").performClick()
            compose.waitFor(hasTestTag("timeline_tracks"))
            Thread.sleep(1_200)

            // Musik (A1) auswählen
            val tracks = compose.bounds("timeline_tracks")
            val a1 = compose.bounds("track_header_A1")
            val density = compose.density.density
            fun x(seconds: Double): Float {
                val (scrollX, pps) = compose.onNodeWithTag("timeline_tracks").fetchSemanticsNode().config[TimelineMappingKey]
                return (seconds * pps - scrollX).toFloat()
            }
            val musikX = x(2.0)
            compose.onNodeWithTag("timeline_tracks").performTouchInput { click(Offset(musikX, a1.center.y - tracks.top)) }
            compose.waitFor(hasText("1 Clip"))

            // Fade-Out am Griff ziehen: Griff oben rechts am Clip, 1 s nach links
            val handleX = x(4.0) - (1 + 5.5f + 1) * density
            val handleY = a1.top - tracks.top + (3 + 9) * density
            val oneSecond = x(1.0) - x(0.0)
            compose.onNodeWithTag("timeline_tracks").performTouchInput {
                down(Offset(handleX, handleY))
                for (i in 1..10) {
                    advanceEventTime(16)
                    moveTo(Offset(handleX - oneSecond * i / 10f, handleY))
                }
                advanceEventTime(16)
                up()
            }
            waitStored("Fade-Out per Griff ≈ 1 s") { abs(it.findClip("musik")!!.fadeOutUs - 1_000_000) <= fps.frameDurationUs * 3 }
            val dragged = stored().findClip("musik")!!.fadeOutUs
            assertEquals("auf Bildgrenze", Timecode.snapToFrame(dragged, fps), dragged)
            Log.i("DeviceTest", "Fade-Out per Griff: $dragged µs")

            // Tonclip ausgewählt → Audiowerkzeugleiste: „Lautstärke“ öffnet den Clip-Reiter
            compose.onNode(hasText("Lautstärke") and hasClickAction()).performClick()
            compose.waitFor(hasTestTag("audio_clip_name"))
            assertEquals("Musik", compose.text("audio_clip_name"))

            // Clip-Lautstärke: drei Werte in einem Zug → ein Undo-Schritt
            setProgress("Clip-Lautstärke", -3f)
            setProgress("Clip-Lautstärke", -6f)
            setProgress("Clip-Lautstärke", -9f)
            waitStored("Clip −9 dB") { abs(it.findClip("musik")!!.gainDb + 9f) < 0.01f }
            assertEquals("−9,0 dB", compose.text("value_Clip-Lautstärke"))
            compose.onNodeWithContentDescription("Rückgängig").performClick()
            waitStored("ein Undo setzt den ganzen Reglerzug zurück") { it.findClip("musik")!!.gainDb == 0f }
            compose.onNodeWithContentDescription("Wiederholen").performClick()
            waitStored("Wiederholen") { abs(it.findClip("musik")!!.gainDb + 9f) < 0.01f }

            // Fades per Regler (auf Bildgrenzen)
            setProgress("Fade In", 1.0f)
            setProgress("Fade Out", 0.5f)
            waitStored("Fades") { it.findClip("musik")!!.fadeInUs == 1_000_000L && it.findClip("musik")!!.fadeOutUs == 500_000L }

            // Keyframe bei 2 s setzen und auf −20 dB ziehen
            // (halbes Bild nach rechts tippen: der Abspielkopf rastet auf den Bildanfang)
            val keyAt2 = x(2.016)
            compose.onNodeWithTag("timeline_ruler").performTouchInput { click(Offset(keyAt2, height / 2f)) }
            compose.waitForIdle()
            compose.onNodeWithContentDescription("Keyframe setzen").performClick()
            waitStored("Keyframe gesetzt") { it.findClip("musik")!!.keys(AnimTarget.VOLUME).size == 1 }
            compose.waitFor(hasContentDescription("Keyframe-Pegel"))
            setProgress("Keyframe-Pegel", -20f)
            waitStored("Keyframe −20 dB") { abs(it.findClip("musik")!!.keys(AnimTarget.VOLUME).single().value + 20f) < 0.01f }
            assertEquals(2_000_000L, stored().findClip("musik")!!.keys(AnimTarget.VOLUME).single().sourceUs)
            val keyAt3 = x(3.016)
            compose.onNodeWithTag("timeline_ruler").performTouchInput { click(Offset(keyAt3, height / 2f)) }
            compose.waitForIdle()
            compose.onNodeWithContentDescription("Keyframe setzen").performClick()
            waitStored("zweiter Keyframe") { it.findClip("musik")!!.keys(AnimTarget.VOLUME).size == 2 }
            compose.onNodeWithContentDescription("Vorheriger Keyframe").performClick()
            compose.waitForIdle()
            compose.onNodeWithContentDescription("Keyframe löschen").performClick()
            waitStored("Keyframe bei 2 s gelöscht") { k -> k.findClip("musik")!!.keys(AnimTarget.VOLUME).map { it.sourceUs } == listOf(3_000_000L) }
            TestMedia.screenshot("21_audio_clip")

            // Mixer: Fader, Panorama, stumm, solo, Master, Limiter
            compose.onNodeWithContentDescription("Audio Mixer").performClick()
            compose.waitFor(hasTestTag("mixer_strip_master"))
            setProgress("Mixer A1 Lautstärke", -12f)
            waitStored("A1 −12 dB") { abs(AudioMath.gainToDb(it.track("A1")!!.volume) + 12f) < 0.05f }
            assertEquals("−12,0", compose.text("mixer_db_A1"))
            setProgress("Mixer A2 Panorama", -0.5f)
            waitStored("A2 halb links") { abs(it.track("A2")!!.pan + 0.5f) < 0.01f }
            assertEquals("L 50", compose.text("mixer_pan_A2"))
            compose.onNodeWithContentDescription("Mixer A2 stumm").performClick()
            waitStored("A2 stumm") { it.track("A2")!!.isMuted }
            compose.onNodeWithContentDescription("Mixer A3 solo").performClick()
            waitStored("A3 solo") { it.track("A3")!!.isSolo }
            compose.onNodeWithContentDescription("Mixer A3 solo").performClick()
            waitStored("A3 solo aus") { !it.track("A3")!!.isSolo }
            setProgress("Master-Lautstärke", -3f)
            waitStored("Master −3 dB") { abs(it.master.gainDb + 3f) < 0.05f }
            compose.onNodeWithContentDescription("Limiter").performClick()
            waitStored("Limiter aus") { !it.master.limiter }
            compose.onNodeWithContentDescription("Limiter").performClick()
            waitStored("Limiter an") { it.master.limiter }

            // Wiedergabe: Pegel und Ausgabestatus live
            val start = x(0.0) + 2
            compose.onNodeWithTag("timeline_ruler").performTouchInput { click(Offset(start, height / 2f)) }
            compose.onNodeWithContentDescription("Wiedergabe").performClick()
            // Während der Wiedergabe zeichnen die Pegel 30-mal pro Sekunde neu – das Foto daher ohne
            // Warten auf Ruhe; erst danach (nach Ende der Wiedergabe) den Status lesen.
            Thread.sleep(1_500)
            TestMedia.screenshot("22_audio_mixer_wiedergabe")
            val status = compose.text("audio_status")
            Log.i("DeviceTest", "Audio-Status: $status")
            assertTrue("Status zeigt Abtastrate und Latenz ($status)", status.contains("48 kHz") && status.contains("Latenz"))
            val final = stored()
            Log.i("DeviceTest", "Audio-UI: Musik ${final.findClip("musik")}, A1 ${final.track("A1")!!.volume}, A2 pan ${final.track("A2")!!.pan}, Master ${final.master}")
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
