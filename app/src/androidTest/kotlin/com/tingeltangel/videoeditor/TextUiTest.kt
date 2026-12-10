package com.tingeltangel.videoeditor

import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tingeltangel.videoeditor.core.model.Clip
import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.core.model.MediaType
import com.tingeltangel.videoeditor.core.model.ProjectSettings
import com.tingeltangel.videoeditor.core.model.SubtitleEdits
import com.tingeltangel.videoeditor.core.model.TextAlign
import com.tingeltangel.videoeditor.core.model.TextAnimation
import com.tingeltangel.videoeditor.core.model.Timeline
import com.tingeltangel.videoeditor.core.model.TimelineOps
import com.tingeltangel.videoeditor.core.model.TrackType
import com.tingeltangel.videoeditor.engine.api.ProbeResult
import com.tingeltangel.videoeditor.engine.api.text.ModelResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Text und Untertitel per Touch: Text anlegen und gestalten (Schrift, Größe, Fett, Ausrichtung,
 * Box, Animation, Position), Untertitel anlegen und im Bearbeitungsfenster korrigieren, teilen,
 * zusammenführen, verschieben; automatische Untertitel über den Dialog; Export-Dialog mit
 * Container/Codec und „Nur Audio“. Hochformat und Querformat.
 */
@RunWith(AndroidJUnit4::class)
class TextUiTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val container get() = (TestMedia.targetContext.applicationContext as VideoEditorApplication).container
    private val context = TestMedia.targetContext
    private lateinit var projectId: String

    private fun log(line: String) = Log.i("DeviceTest", "Text-UI: $line")

    private fun image(name: String, color: Int): MediaAsset {
        val bitmap = Bitmap.createBitmap(IntArray(640 * 360) { color }, 640, 360, Bitmap.Config.ARGB_8888)
        val file = File(File(context.cacheDir, "test-media").apply { mkdirs() }, name)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return runBlocking { (container.mediaServices.probe.probe(Uri.fromFile(file).toString()) as? ProbeResult.Success)?.asset } ?: throw AssertionError(name)
    }

    private fun seed(name: String, speech: Boolean = false) = runBlocking {
        val blue = image("TBlau.png", Color.rgb(30, 60, 140))
        val sound = if (speech) {
            (container.mediaServices.probe.probe(TestMedia.copy("speech_en.wav", "TSprache.wav").toString()) as ProbeResult.Success).asset
        } else {
            (container.mediaServices.probe.probe(TestMedia.copy("mix_700.mp3", "TMusik.mp3").toString()) as ProbeResult.Success).asset
        }
        val length = if (speech) sound.durationUs else 6_000_000
        var t = TimelineOps.updateTrack(Timeline.default(), "V1") { it.copy(clips = listOf(Clip("bild", blue.id, "Blau", blue.type, 0, length))) }
        t = TimelineOps.updateTrack(t, "A1") { it.copy(clips = listOf(Clip("ton", sound.id, "Ton", MediaType.AUDIO, 0, length))) }
        val repository = container.projectRepository
        val project = repository.createProject(name, ProjectSettings())
        repository.saveProject(project.copy(timeline = t, mediaPool = listOf(blue, sound)).revised())
        projectId = project.id
    }

    private fun stored(): Timeline = runBlocking { container.projectRepository.getProject(projectId) }!!.timeline

    private fun waitStored(what: String, condition: (Timeline) -> Boolean) {
        try {
            compose.waitUntil(8_000) { condition(stored()) }
        } catch (e: Throwable) {
            val t = stored()
            throw AssertionError("$what – gespeichert: ${t.tracks.filter { it.type.isText }.map { tr -> tr.id + ":" + tr.clips.map { "${it.text?.text}@${it.startUs}-${it.endUs} ${it.text?.style}" } }}", e)
        }
    }

    private fun open(name: String) {
        compose.waitFor(hasScrollToNodeAction())
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(name))
        compose.onNodeWithText(name).performClick()
        compose.waitFor(hasTestTag("timeline_tracks"), 20_000)
        Thread.sleep(800)
    }

    /** Antippen über die Bedienungshilfe-Aktion (unabhängig davon, ob der Knopf gerade im Bild ist). */
    private fun tag(tag: String) {
        runCatching { compose.onNodeWithTag(tag, useUnmergedTree = true).performScrollTo() }
        compose.onNodeWithTag(tag, useUnmergedTree = true).performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
    }

    private fun setProgress(description: String, value: Float) {
        runCatching { compose.onNodeWithContentDescription(description).performScrollTo() }
        compose.onNodeWithContentDescription(description).performSemanticsAction(SemanticsActions.SetProgress) { it(value) }
        compose.waitForIdle()
    }

    private fun textClip(t: Timeline) = t.tracks.filter { it.type == TrackType.TEXT }.flatMap { it.clips }.firstOrNull()

    @Test
    fun createAndFormatTextPortraitAndLandscape() {
        seed("E2E Text")
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            open("E2E Text")
            // Ohne Auswahl legt „Text“ in der allgemeinen Leiste gleich ein Textelement an
            compose.onNode(hasText("Text") and hasClickAction()).performClick()
            compose.waitFor(hasTestTag("text_panel"))
            waitStored("Text angelegt") { textClip(it) != null }
            compose.onNodeWithTag("text_field").performTextReplacement("Hallo Welt\nzweite Zeile")
            // Tastatur schließen: sie verdeckt sonst die Bedienelemente darunter
            androidx.test.espresso.Espresso.closeSoftKeyboard()
            Thread.sleep(500)
            waitStored("Text eingegeben") { textClip(it)?.text?.text == "Hallo Welt\nzweite Zeile" }
            tag("text_font_montserrat")
            tag("text_bold")
            tag("text_italic")
            tag("text_align_left")
            setProgress("Schriftgröße", 110f)
            waitStored("Schrift, Fett, Kursiv, Ausrichtung, Größe") {
                val s = textClip(it)?.text?.style
                s != null && s.fontId == "montserrat" && s.bold && s.italic && s.align == TextAlign.LEFT && s.sizePt in 105f..115f
            }
            TestMedia.screenshot("80_text_hochformat")
            // Stil: Farbe, Box, Umrandung, Schatten, Abstände
            tag("text_tab_style")
            tag("text_color_2")
            waitStored("Schriftfarbe gelb") { textClip(it)?.text?.style?.color == 0xFFFFD400.toInt() }
            tag("text_box")
            setProgress("Umrandung", 4f)
            tag("text_shadow")
            setProgress("Zeilenabstand", 1.5f)
            setProgress("Zeichenabstand", 0.1f)
            waitStored("Stil") {
                val s = textClip(it)?.text?.style
                s != null && s.color == 0xFFFFD400.toInt() && s.background && s.outlineWidth in 3.5f..4.5f && s.shadow && s.lineSpacing in 1.4f..1.6f && s.letterSpacing in 0.05f..0.15f
            }
            // Animation: Einblenden und Ausblenden
            tag("text_tab_animation")
            tag("text_anim_in_fade")
            tag("text_anim_out_slide_up")
            waitStored("Animation") { textClip(it)?.text?.let { c -> c.animationIn == TextAnimation.FADE && c.animationOut == TextAnimation.SLIDE_UP } == true }
            // Position, Größe, Deckkraft; Keyframe für die Position
            tag("text_tab_position")
            setProgress("Text Position Y", 30f)
            setProgress("Text Skalierung", 150f)
            setProgress("Text Transparenz", 80f)
            tag("text_kf_position_x")
            waitStored("Position, Größe, Deckkraft, Keyframe") {
                val c = textClip(it) ?: return@waitStored false
                val tr = c.look.transform
                // Position Y wurde gesetzt, bevor der Keyframe kam: fester Wert 0,3; Keyframe hält ihn
                tr.scale in 1.45f..1.55f && tr.opacity in 0.75f..0.85f && c.keyframes["position"].orEmpty().isNotEmpty()
            }
            TestMedia.screenshot("81_text_position")
            // Ziehen in der Vorschau verschiebt den Text
            val before = stored().let { textClip(it)!! }
            compose.onNodeWithTag("text_drag_overlay").performTouchInput {
                down(center)
                moveBy(androidx.compose.ui.geometry.Offset(-80f, 0f))
                moveBy(androidx.compose.ui.geometry.Offset(-80f, 0f))
                up()
            }
            waitStored("Ziehen verschiebt") { t ->
                val c = textClip(t)!!
                val x = c.keyframes["position"]?.firstOrNull()?.value ?: c.look.transform.positionX
                val x0 = before.keyframes["position"]?.firstOrNull()?.value ?: before.look.transform.positionX
                x < x0 - 0.05f
            }
            // Querformat: Bedienfeld weiter erreichbar
            scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
            Thread.sleep(1_800)
            compose.waitForIdle()
            compose.waitFor(hasTestTag("text_panel"))
            tag("text_tab_text")
            compose.waitFor(hasTestTag("text_field"))
            TestMedia.screenshot("82_text_querformat")
            scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
            Thread.sleep(1_200)
            log("Text gestaltet: ${textClip(stored())?.text}")
        }
    }

    @Test
    fun subtitlesAreEditedInTheirWindow() {
        seed("E2E Untertitel")
        ActivityScenario.launch(MainActivity::class.java).use {
            open("E2E Untertitel")
            compose.onNode(hasText("Untertitel") and hasClickAction()).performClick()
            compose.waitFor(hasTestTag("text_panel"))
            tag("subtitle_add")
            compose.waitFor(hasTestTag("subtitle_dialog"))
            compose.onNodeWithTag("subtitle_text").performTextReplacement("eins zwei drei vier")
            androidx.test.espresso.Espresso.closeSoftKeyboard()
            Thread.sleep(500)
            waitStored("Untertitel angelegt") { SubtitleEdits.subtitles(it).singleOrNull()?.text?.text == "eins zwei drei vier" }
            val first = SubtitleEdits.subtitles(stored()).single()
            tag("subtitle_end_plus")
            tag("subtitle_end_plus")
            tag("subtitle_start_plus")
            waitStored("Zeiten ±1 Bild") { t ->
                val s = SubtitleEdits.subtitles(t).single()
                s.endUs > first.endUs && s.startUs > first.startUs
            }
            tag("subtitle_shift_plus")
            waitStored("verschoben") { SubtitleEdits.subtitles(it).single().startUs >= first.startUs + 100_000 }
            TestMedia.screenshot("83_untertitel_fenster")
            tag("subtitle_split")
            waitStored("geteilt") { SubtitleEdits.subtitles(it).size == 2 }
            val parts = SubtitleEdits.subtitles(stored()).map { it.text!!.text }
            log("Geteilt: $parts")
            assertEquals(listOf("eins zwei", "drei vier"), parts)
            tag("subtitle_merge")
            waitStored("zusammengeführt") { SubtitleEdits.subtitles(it).map { s -> s.text!!.text } == listOf("eins zwei drei vier") }
            tag("subtitle_done")
            // Gemeinsamer Stil aller Untertitel
            tag("subtitle_global")
            compose.waitFor(hasTestTag("global_style_dialog"))
            tag("global_font_oswald")
            setProgress("Untertitel Position Y", -20f)
            waitStored("gemeinsamer Stil") { it.subtitleStyle.style.fontId == "oswald" && it.subtitleStyle.positionY in -0.22f..-0.18f }
            TestMedia.screenshot("84_untertitel_stil")
            tag("global_style_done")
            // SRT exportieren: Meldung mit Ort
            tag("srt_export")
            compose.waitFor(hasText("Download/VideoEditor", substring = true), 10_000)
            log("Untertitel: ${SubtitleEdits.subtitles(stored()).map { "${it.startUs}-${it.endUs} ${it.text?.text}" }}, Stil ${stored().subtitleStyle}")
        }
    }

    /** Modell aus /data/local/tmp (CI) wie einen Import übernehmen. */
    private fun installModel() = runBlocking {
        if (container.speech.models.value.any { it.installed }) return@runBlocking
        val file = File(context.cacheDir, "ggml-base-q5_1.bin")
        val pfd = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand("cat /data/local/tmp/ve-whisper-base.bin")
        ParcelFileDescriptor.AutoCloseInputStream(pfd).use { input -> file.outputStream().use { input.copyTo(it) } }
        val r = container.speech.importModel(Uri.fromFile(file).toString())
        file.delete()
        assertTrue("Modell: $r", r is ModelResult.Success)
    }

    @Test
    fun autoSubtitlesFromTheDialog() {
        installModel()
        seed("E2E Auto-Untertitel", speech = true)
        ActivityScenario.launch(MainActivity::class.java).use {
            open("E2E Auto-Untertitel")
            compose.onNode(hasText("Untertitel") and hasClickAction()).performClick()
            compose.waitFor(hasTestTag("text_panel"))
            tag("subtitle_auto")
            compose.waitFor(hasTestTag("auto_subtitles_dialog"))
            // Download nur nach Zustimmung: Dialog erscheint, hier ablehnen
            if (compose.exists(hasTestTag("auto_model_download_tiny"))) {
                tag("auto_model_download_tiny")
                compose.waitFor(hasText("Sprachmodell herunterladen?"))
                TestMedia.screenshot("85_modell_zustimmung")
                compose.onNodeWithText("Abbrechen").performClick()
                compose.waitForIdle()
            }
            tag("auto_lang_en")
            TestMedia.screenshot("86_auto_untertitel")
            val started = System.currentTimeMillis()
            tag("auto_start")
            compose.waitFor(hasTestTag("transcription_progress"), 20_000)
            TestMedia.screenshot("87_auto_untertitel_fortschritt")
            waitLong("Untertitel erkannt", 600_000) { SubtitleEdits.subtitles(stored()).size >= 3 }
            val subs = SubtitleEdits.subtitles(stored())
            log("Automatisch (${System.currentTimeMillis() - started} ms): ${subs.map { "${it.startUs / 1000}-${it.endUs / 1000} ${it.text?.text}" }}")
            assertTrue(subs.joinToString(" ") { it.text!!.text }.lowercase().contains("country"))
            assertTrue(subs.all { it.text!!.useGlobalStyle })
            compose.waitForIdle()
            TestMedia.screenshot("88_auto_untertitel_timeline")
        }
    }

    private fun waitLong(what: String, timeoutMs: Long, condition: () -> Boolean) {
        val until = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < until) {
            if (condition()) return
            Thread.sleep(500)
        }
        throw AssertionError("$what: Zeitüberschreitung")
    }

    @Test
    fun exportDialogSeparatesVideoAndAudio() {
        seed("E2E Export Formate")
        // Ergebnis eines früheren Exports (anderer Test) quittieren: der Dialog zeigt sonst das Ergebnis statt der Optionen
        container.exporter.acknowledge()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            open("E2E Export Formate")
            compose.onNode(hasText("Export") and hasClickAction()).performClick()
            compose.waitFor(hasTestTag("export_dialog"))
            compose.waitFor(hasTestTag("export_encoder"), 15_000)
            // Video: Container MKV, Codec bleibt verfügbar
            compose.onNodeWithContentDescription("Container MKV").performScrollTo().performClick()
            compose.waitForIdle()
            val mkv = compose.text("export_summary")
            log("MKV: $mkv")
            assertTrue(mkv, mkv.endsWith("MKV"))
            compose.onNodeWithContentDescription("Container MOV").performScrollTo().performClick()
            compose.waitForIdle()
            assertTrue(compose.text("export_summary").endsWith("MOV"))
            TestMedia.screenshot("89_export_container")
            // Nur Audio: andere Optionen
            tag("export_kind_audio")
            compose.waitFor(hasText("Audioformat".uppercase()))
            compose.onNodeWithContentDescription("Audioformat WAV").performScrollTo().performClick()
            compose.onNodeWithContentDescription("WAV 24 Bit").performScrollTo().performClick()
            compose.waitForIdle()
            val wav = compose.text("export_summary")
            log("Nur Audio: $wav")
            assertTrue(wav, wav.startsWith("WAV · 24 Bit"))
            compose.onNodeWithContentDescription("Audioformat MP3").performScrollTo().performClick()
            compose.onNodeWithContentDescription("MP3 320 kbit/s").performScrollTo().performClick()
            compose.waitForIdle()
            assertTrue(compose.text("export_summary").startsWith("MP3 · 320 kbit/s"))
            TestMedia.screenshot("90_export_nur_audio")
            scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
            Thread.sleep(1_800)
            compose.waitForIdle()
            compose.waitFor(hasTestTag("export_dialog"))
            TestMedia.screenshot("91_export_nur_audio_quer")
            scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
            Thread.sleep(1_200)
        }
    }

    private fun ComposeTestRule.text(tag: String): String =
        onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode()
            .config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }.orEmpty()

    private fun ComposeTestRule.exists(matcher: SemanticsMatcher) = onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun ComposeTestRule.waitFor(matcher: SemanticsMatcher, timeoutMs: Long = 10_000) {
        waitUntil(timeoutMs) { exists(matcher) }
    }
}
