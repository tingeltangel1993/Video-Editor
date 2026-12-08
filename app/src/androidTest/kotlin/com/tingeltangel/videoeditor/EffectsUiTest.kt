package com.tingeltangel.videoeditor

import android.util.Log
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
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
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tingeltangel.videoeditor.core.model.AudioEffect
import com.tingeltangel.videoeditor.core.model.BuiltInPresets
import com.tingeltangel.videoeditor.core.model.Clip
import com.tingeltangel.videoeditor.core.model.EffectTargets
import com.tingeltangel.videoeditor.core.model.EffectType
import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.core.model.MediaType
import com.tingeltangel.videoeditor.core.model.ProjectSettings
import com.tingeltangel.videoeditor.core.model.Timeline
import com.tingeltangel.videoeditor.core.model.TimelineOps
import com.tingeltangel.videoeditor.engine.api.ProbeResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs
import kotlin.math.ln

/**
 * Effekt-Bedienung in der App: Effekte hinzufügen, Reihenfolge ändern, an/aus, Compressor-Regler,
 * Preset speichern und laden, grafischen EQ per Regler und per Ziehen am Bandpunkt, Master-Kette,
 * Undo, FX-Knopf im Mixer und Wiedergabe mit Effekten. Jede Bedienung wird am gespeicherten Projekt
 * geprüft (die Engine bekommt dasselbe Projekt).
 */
@RunWith(AndroidJUnit4::class)
class EffectsUiTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val container get() = (TestMedia.targetContext.applicationContext as VideoEditorApplication).container
    private lateinit var projectId: String

    private fun asset(source: String, name: String): MediaAsset = runBlocking {
        val result = container.mediaServices.probe.probe(TestMedia.copy(source, name).toString())
        (result as? ProbeResult.Success)?.asset ?: throw AssertionError("Import $name: $result")
    }

    private fun seed() = runBlocking {
        val sprecher = asset("fx_noisy_voice.wav", "Sprecher roh.wav")
        val musik = asset("mix_700.mp3", "Musik.mp3")
        var t = Timeline.default()
        t = TimelineOps.updateTrack(t, "A1") { it.copy(clips = listOf(Clip("sprecher", sprecher.id, "Sprecher", MediaType.AUDIO, 0, 4_000_000))) }
        t = TimelineOps.updateTrack(t, "A2") { it.copy(clips = listOf(Clip("musik", musik.id, "Musik", MediaType.AUDIO, 0, 4_000_000))) }
        val repository = container.projectRepository
        val project = repository.createProject("E2E Effekte", ProjectSettings())
        repository.saveProject(project.copy(timeline = t, mediaPool = listOf(sprecher, musik)).revised())
        projectId = project.id
    }

    private fun stored(): Timeline = runBlocking { container.projectRepository.getProject(projectId) }!!.timeline

    private fun chain(target: String): List<AudioEffect> =
        stored().let { if (target == EffectTargets.MASTER) it.master.effects else it.track(target)!!.effects }

    private fun waitStored(what: String, condition: (Timeline) -> Boolean) {
        try {
            compose.waitUntil(5_000) { condition(stored()) }
        } catch (e: Throwable) {
            val t = stored()
            throw AssertionError("$what – gespeichert: A1=${t.track("A1")!!.effects} master=${t.master.effects}", e)
        }
    }

    private fun setProgress(description: String, value: Float) {
        compose.onNodeWithContentDescription(description).performSemanticsAction(SemanticsActions.SetProgress) { it(value) }
        compose.waitForIdle()
    }

    private fun click(description: String) {
        compose.onNodeWithContentDescription(description).performClick()
        compose.waitForIdle()
    }

    /** Position eines Log-Reglers (20 Hz … 20 kHz) für eine Frequenz. */
    private fun freqPosition(f: Float) = (ln(f / 20f) / ln(1_000f))

    @Test
    fun effectChainsEqualizerPresetsAndMaster() {
        seed()
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitFor(hasText("E2E Effekte"))
            compose.onNodeWithText("E2E Effekte").performClick()
            compose.waitFor(hasTestTag("timeline_tracks"))
            Thread.sleep(1_000)

            // Audio → Effekte: Kette von A1 (Standard: neutraler EQ)
            compose.onNode(hasText("Audio") and hasClickAction()).performClick()
            click("Audio Effekte")
            compose.waitFor(hasContentDescription("Equalizer bearbeiten"))

            // Compressor hinzufügen → Editor öffnet sich
            click("Effekt hinzufügen")
            click("Neuer Effekt Compressor")
            waitStored("Compressor hinzugefügt") { t -> t.track("A1")!!.effects.map { it.type } == listOf(EffectType.EQUALIZER, EffectType.COMPRESSOR) }
            compose.waitFor(hasTestTag("effect_editor"))
            assertEquals("A1 · Compressor", compose.text("effect_title"))
            val compId = chain("A1")[1].id
            setProgress("Compressor Schwelle", -30f)
            setProgress("Compressor Make-up", 4f)
            waitStored("Compressor-Regler") { t -> t.track("A1")!!.effects[1].let { it.value("threshold") == -30f && it.value("makeup") == 4f } }
            assertEquals("−30,0 dB", compose.text("param_threshold"))

            // Als Preset speichern (projektübergreifend)
            click("Preset speichern")
            compose.onNodeWithTag("preset_name").performTextInput("Mein Sprecher")
            compose.onNodeWithText("Speichern").performClick()
            compose.waitUntil(5_000) { container.presetRepository.presets.value.any { it.name == "Mein Sprecher" && it.type == EffectType.COMPRESSOR } }
            val saved = container.presetRepository.presets.value.first { it.name == "Mein Sprecher" }
            assertEquals(-30f, saved.params["threshold"])
            TestMedia.screenshot("23_effekt_compressor")

            // Regler verstellen, eigenes Preset wieder laden
            setProgress("Compressor Schwelle", -10f)
            waitStored("Schwelle −10") { t -> t.track("A1")!!.effects[1].value("threshold") == -10f }
            click("Presets")
            click("Preset Mein Sprecher")
            waitStored("eigenes Preset geladen") { t -> t.track("A1")!!.effects[1].value("threshold") == -30f }
            click("Effekt schließen")
            compose.waitFor(hasTestTag("timeline_tracks"))

            // Reverb hinzufügen, nach oben schieben, ausschalten
            click("Effekt hinzufügen")
            click("Neuer Effekt Reverb")
            waitStored("Reverb hinzugefügt") { t -> t.track("A1")!!.effects.size == 3 }
            click("Effekt schließen")
            click("Reverb nach oben")
            waitStored("Reihenfolge EQ → Reverb → Compressor") { t ->
                t.track("A1")!!.effects.map { it.type } == listOf(EffectType.EQUALIZER, EffectType.REVERB, EffectType.COMPRESSOR)
            }
            click("Reverb an/aus")
            waitStored("Reverb aus") { t -> !t.track("A1")!!.effects[1].enabled }
            assertEquals(compId, chain("A1")[2].id)

            // EQ öffnen: Band „Mitten 2“ per Regler auf +6 dB / 2 kHz
            click("Equalizer bearbeiten")
            compose.waitFor(hasTestTag("eq_graph"))
            click("EQ-Band Mitten 2")
            setProgress("EQ Gain", 6f)
            setProgress("EQ Frequenz", freqPosition(2_000f))
            waitStored("Mitten 2: +6 dB bei 2 kHz") { t ->
                t.track("A1")!!.effects[0].eq!!.bands[3].let { abs(it.gainDb - 6f) < 0.05f && abs(it.frequency - 2_000f) < 20f }
            }

            // Bandpunkt „Mitten 1“ (400 Hz, 0 dB) im Diagramm nach oben ziehen → Anhebung
            val graph = compose.onNodeWithTag("eq_graph").fetchSemanticsNode().boundsInRoot
            val startX = graph.width * freqPosition(400f)
            val startY = graph.height / 2f
            compose.onNodeWithTag("eq_graph").performTouchInput {
                down(Offset(startX, startY))
                for (i in 1..12) {
                    advanceEventTime(16)
                    moveTo(Offset(startX, startY - graph.height * 0.3f * i / 12f))
                }
                advanceEventTime(16)
                up()
            }
            waitStored("Mitten 1 per Ziehen angehoben") { t -> t.track("A1")!!.effects[0].eq!!.bands[2].gainDb > 5f }
            val pulled = chain("A1")[0].eq!!.bands[2]
            Log.i("DeviceTest", "EQ per Ziehen: ${pulled.frequency} Hz, ${pulled.gainDb} dB")
            assertTrue("Frequenz bleibt beim senkrechten Ziehen ≈ 400 Hz (${pulled.frequency})", abs(pulled.frequency - 400f) < 40f)
            Thread.sleep(300)
            TestMedia.screenshot("24_effekt_eq")

            // Werkspreset „Telefon“ laden
            click("Presets")
            click("Preset Telefon")
            val telefon = BuiltInPresets.equalizer.first { it.name == "Telefon" }.eq
            waitStored("Preset Telefon") { t -> t.track("A1")!!.effects[0].eq == telefon }
            click("Effekt schließen")

            // Master-Kette: EQ, Compressor (aus), Limiter
            click("Effektziel Master")
            compose.waitFor(hasContentDescription("Limiter bearbeiten"))
            click("Compressor an/aus")
            waitStored("Master-Compressor an") { t -> t.master.effects.first { it.type == EffectType.COMPRESSOR }.enabled }
            click("Limiter bearbeiten")
            assertEquals("Master · Limiter", compose.text("effect_title"))
            setProgress("Limiter Obergrenze", -3f)
            waitStored("Master-Limiter −3 dB") { t -> t.master.effects.first { it.type == EffectType.LIMITER }.value("ceiling") == -3f }
            click("Rückgängig")
            waitStored("Undo: Obergrenze wieder −1 dB") { t -> t.master.effects.first { it.type == EffectType.LIMITER }.value("ceiling") == -1f }
            click("Effekt schließen")

            // FX-Knopf im Mixer öffnet die Kette der Spur
            click("Audio Mixer")
            compose.waitFor(hasTestTag("mixer_strip_master"))
            click("Effekte A2")
            compose.waitFor(hasContentDescription("Equalizer bearbeiten"))
            assertEquals(1, compose.onAllNodes(hasContentDescription("Equalizer bearbeiten"), useUnmergedTree = true).fetchSemanticsNodes().size)

            // A1 wieder anzeigen und mit allen Effekten abspielen
            click("Effektziel A1")
            compose.waitFor(hasContentDescription("Reverb an/aus"))
            // Während der Wiedergabe zeichnen die Pegel ständig neu – nicht auf Ruhe warten (das hieße:
            // bis zum Ende der Wiedergabe), Foto ohne Synchronisation.
            compose.onNodeWithContentDescription("Wiedergabe").performClick()
            Thread.sleep(1_500)
            TestMedia.screenshot("25_effekte_wiedergabe")
            Thread.sleep(3_000)
            val final = stored()
            Log.i("DeviceTest", "Effekte-UI: A1 ${final.track("A1")!!.effects.map { "${it.type.label}(${if (it.enabled) "an" else "aus"})" }}, Master ${final.master.effects.map { "${it.type.label}(${if (it.enabled) "an" else "aus"})" }}")
        }
    }

    private fun ComposeTestRule.text(tag: String): String =
        onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode()
            .config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }.orEmpty()

    private fun ComposeTestRule.waitFor(matcher: SemanticsMatcher, timeoutMs: Long = 10_000) {
        waitUntil(timeoutMs) { onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
    }
}
