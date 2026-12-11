package com.tingeltangel.videoeditor

import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.util.Log
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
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
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.geometry.Offset
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tingeltangel.videoeditor.core.model.Clip
import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.core.model.MediaType
import com.tingeltangel.videoeditor.core.model.ProjectSettings
import com.tingeltangel.videoeditor.core.model.Timeline
import com.tingeltangel.videoeditor.core.model.TimelineOps
import com.tingeltangel.videoeditor.core.model.TrackType
import com.tingeltangel.videoeditor.engine.api.ProbeResult
import com.tingeltangel.videoeditor.feature.editor.timeline.TimelineMappingKey
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs

/**
 * Kontextabhängige Werkzeugleiste in der echten App: ohne Auswahl allgemein, Video → Clipwerkzeuge,
 * Ton → Audiowerkzeuge, Auswahl aufheben → allgemein, Wechsel zwischen Clips, Text über beide
 * Leisten, Tempo über die Leiste, immer genau eine Leiste an derselben Stelle – hoch und quer.
 */
@RunWith(AndroidJUnit4::class)
class ToolbarUiTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val container get() = (TestMedia.targetContext.applicationContext as VideoEditorApplication).container
    private val context = TestMedia.targetContext
    private lateinit var projectId: String
    private val name = "E2E Werkzeugleiste"

    private fun log(line: String) = Log.i("DeviceTest", "Werkzeugleiste: $line")

    private val general = listOf("Medien", "Importieren", "Text", "Untertitel", "Audio", "Teilen", "Löschen", "Vorschaubild")
    private val clipTools = listOf("Schnitt", "Audio", "Text", "Effekte", "Keyframes", "Farbe", "Maske", "Tempo")
    private val audioTools = listOf("Schnitt", "Lautstärke", "Audioeffekte", "Keyframes", "Tempo")

    private fun image(file: String, color: Int): MediaAsset {
        val bitmap = Bitmap.createBitmap(IntArray(640 * 360) { color }, 640, 360, Bitmap.Config.ARGB_8888)
        val f = File(File(context.cacheDir, "test-media").apply { mkdirs() }, file)
        f.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return runBlocking { (container.mediaServices.probe.probe(Uri.fromFile(f).toString()) as? ProbeResult.Success)?.asset } ?: throw AssertionError(file)
    }

    /** V1: Video (mit Ton auf A1) 0–3 s, blaues Bild 3–9 s; A2: Musik 0–6 s. */
    private fun seed() = runBlocking {
        val video = (container.mediaServices.probe.probe(TestMedia.copy("clip.mp4", "WVideo.mp4").toString()) as ProbeResult.Success).asset
        val music = (container.mediaServices.probe.probe(TestMedia.copy("mix_700.mp3", "WMusik.mp3").toString()) as ProbeResult.Success).asset
        val blue = image("WBlau.png", Color.rgb(30, 60, 160))
        var n = 0
        var t = TimelineOps.appendAsset(Timeline.default(), video) { "w${n++}" }
        t = TimelineOps.updateTrack(t, "V1") { tr ->
            tr.copy(clips = tr.clips.map { it.copy(id = "video", durationUs = minOf(it.durationUs, 3_000_000)) } + Clip("blau", blue.id, "Blau", MediaType.IMAGE, 3_000_000, 6_000_000))
        }
        t = TimelineOps.updateTrack(t, "A1") { tr -> tr.copy(clips = tr.clips.map { it.copy(id = "videoton", durationUs = minOf(it.durationUs, 3_000_000)) }) }
        t = TimelineOps.updateTrack(t, "A2") { it.copy(clips = listOf(Clip("musik", music.id, "Musik", MediaType.AUDIO, 0, 6_000_000))) }
        val repository = container.projectRepository
        val project = repository.createProject(name, ProjectSettings())
        repository.saveProject(project.copy(timeline = t, mediaPool = listOf(video, music, blue)).revised())
        projectId = project.id
    }

    private fun stored(): Timeline = runBlocking { container.projectRepository.getProject(projectId) }!!.timeline

    private fun waitStored(what: String, condition: (Timeline) -> Boolean) {
        try {
            compose.waitUntil(8_000) { condition(stored()) }
        } catch (e: Throwable) {
            throw AssertionError("$what – gespeichert: ${stored().tracks.filter { it.clips.isNotEmpty() }.map { tr -> tr.id + ":" + tr.clips.map { "${it.id}@${it.startUs}+${it.durationUs} ×${it.speed}" } }}", e)
        }
    }

    private fun ComposeTestRule.exists(matcher: SemanticsMatcher) = onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    /** Klickbare Einträge tragen ihre Beschriftung erst im zusammengeführten Baum. */
    private fun ComposeTestRule.existsMerged(matcher: SemanticsMatcher) = onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()
    private fun ComposeTestRule.waitFor(matcher: SemanticsMatcher, timeoutMs: Long = 10_000) = waitUntil(timeoutMs) { exists(matcher) }

    private fun open() {
        compose.waitFor(hasScrollToNodeAction())
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(name))
        compose.onNodeWithText(name).performClick()
        compose.waitFor(hasTestTag("timeline_tracks"), 20_000)
        Thread.sleep(1_000)
    }

    private fun seek(seconds: Double) {
        val (scrollX, pps) = compose.onNodeWithTag("timeline_tracks").fetchSemanticsNode().config[TimelineMappingKey]
        compose.onNodeWithTag("timeline_ruler").performTouchInput { click(Offset(((seconds + 0.016) * pps - scrollX).toFloat(), height / 2f)) }
        compose.waitForIdle()
        Thread.sleep(400)
    }

    /** Wie ein Nutzer: Textfeld über „Text“ in der Leiste schließen und die Tastatur weg – die Timeline bekommt den Platz zurück. */
    private fun closeTextEditing(scenario: ActivityScenario<MainActivity>) {
        if (compose.exists(hasTestTag("text_panel"))) {
            compose.onNodeWithTag("toolbar_text_edit").performClick()
            compose.waitUntil(5_000) { !compose.exists(hasTestTag("text_panel")) }
        }
        scenario.onActivity { activity ->
            val imm = activity.getSystemService(android.view.inputmethod.InputMethodManager::class.java)
            imm.hideSoftInputFromWindow(activity.window.decorView.windowToken, 0)
        }
        Thread.sleep(800) // Tastatur-Animation
        compose.waitForIdle()
    }

    private val kinds = listOf("none", "video", "audio", "text")

    /**
     * Genau die Leiste [kind] ist da (keine andere, auch nicht halb ausgeblendet), sie enthält genau
     * die erwarteten Einträge [labels] und keinen der [absent].
     */
    private fun assertToolbar(kind: String, labels: List<String>, absent: List<String> = emptyList()) {
        compose.waitForIdle()
        compose.waitUntil(5_000) { compose.exists(hasTestTag("toolbar_kind_$kind")) && kinds.none { it != kind && compose.exists(hasTestTag("toolbar_kind_$it")) } }
        for (other in kinds - kind) assertFalse("Leiste $other darf nicht sichtbar sein", compose.exists(hasTestTag("toolbar_kind_$other")))
        assertEquals("genau eine Werkzeugleiste", 1, compose.onAllNodes(hasTestTag("editor_toolbar").or(hasTestTag("category_rail")), useUnmergedTree = true).fetchSemanticsNodes().size)
        for (label in labels) assertTrue("„$label“ in der Leiste $kind", compose.existsMerged(hasText(label) and hasClickAction()))
        for (label in absent) assertFalse("„$label“ gehört nicht in die Leiste $kind", compose.existsMerged(hasText(label) and hasClickAction()))
    }

    @Test
    fun toolbarFollowsTheSelectionInPortraitAndLandscape() {
        seed()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            open()
            // 1. Keine Auswahl → allgemeine Werkzeugleiste
            assertToolbar("none", general, absent = listOf("Farbe", "Maske", "Tempo", "Lautstärke"))
            TestMedia.screenshot("98_leiste_allgemein")
            val bar = compose.onNodeWithTag("editor_toolbar", useUnmergedTree = true).fetchSemanticsNode().boundsInWindow
            val density = context.resources.displayMetrics.density
            log("Leiste: ${bar.height / density} dp hoch, unten bei ${bar.bottom / density} dp")
            assertTrue("eine Zeile (≤ 64 dp)", bar.height / density <= 64f)

            // 2. Video auswählen → Clipwerkzeuge, allgemeine verschwinden
            compose.tapTimeline("V1", 1.0)
            compose.waitFor(hasText("2 Clips"))
            assertToolbar("video", clipTools, absent = listOf("Importieren", "Medien", "Lautstärke"))
            val videoBar = compose.onNodeWithTag("editor_toolbar", useUnmergedTree = true).fetchSemanticsNode().boundsInWindow
            assertEquals("gleiche Stelle", bar.top, videoBar.top, 1f)
            TestMedia.screenshot("99_leiste_video")

            // 3. Ton auswählen → Audiowerkzeuge, keine Videofunktionen
            compose.tapTimeline("A2", 2.0)
            compose.waitFor(hasText("1 Clip"))
            assertToolbar("audio", audioTools, absent = listOf("Farbe", "Maske", "Effekte", "Importieren"))
            assertEquals(bar.top, compose.onNodeWithTag("editor_toolbar", useUnmergedTree = true).fetchSemanticsNode().boundsInWindow.top, 1f)
            TestMedia.screenshot("100_leiste_audio")

            // 4. Auswahl aufheben → allgemein
            compose.onNode(hasContentDescription("Auswahl aufheben") and hasClickAction()).performClick()
            assertToolbar("none", general)

            // 5. Wechsel zwischen Clips: Video → Bild (bleibt Clip) → Ton; offenes Masken-Bedienfeld schließt beim Ton
            compose.tapTimeline("V1", 1.0)
            assertToolbar("video", clipTools)
            compose.onNodeWithTag("toolbar_mask").performClick()
            compose.waitFor(hasTestTag("mask_panel"))
            compose.tapTimeline("V1", 5.0)
            compose.waitFor(hasText("1 Clip"))
            assertToolbar("video", clipTools)
            assertTrue("Masken-Bedienfeld bleibt beim Bildclip", compose.exists(hasTestTag("mask_panel")))
            compose.tapTimeline("A2", 2.0)
            assertToolbar("audio", audioTools)
            compose.waitUntil(5_000) { !compose.exists(hasTestTag("mask_panel")) }
            // Audio-Bedienfeld über „Lautstärke“, dann wieder Video: „Audio“ bleibt (gibt es auch dort)
            compose.onNodeWithTag("toolbar_volume").performClick()
            compose.waitFor(hasTestTag("audio_clip_name"))
            compose.tapTimeline("V1", 1.0)
            assertToolbar("video", clipTools)

            // 6a. Text ohne Auswahl: neues Textelement am Abspielkopf (allgemeine Leiste)
            compose.onNode(hasContentDescription("Auswahl aufheben") and hasClickAction()).performClick()
            assertToolbar("none", general)
            seek(2.0)
            compose.onNodeWithTag("toolbar_text_new").performClick()
            waitStored("Text ohne Auswahl") { t -> t.tracks.filter { it.type == TrackType.TEXT }.flatMap { it.clips }.size == 1 }
            val first = stored().tracks.filter { it.type == TrackType.TEXT }.flatMap { it.clips }.single()
            log("Text allgemein: ${first.startUs}–${first.endUs}")
            assertTrue("am Abspielkopf", abs(first.startUs - 2_000_000) <= 40_000)
            compose.waitFor(hasTestTag("text_panel"))
            assertToolbar("text", listOf("Text", "Schnitt", "Keyframes"), absent = listOf("Farbe", "Medien", "Tempo"))
            TestMedia.screenshot("101_leiste_text")
            // Wie ein Nutzer: Tastatur zu, Textfeld über „Text“ in der Leiste schließen – die Timeline bekommt den Platz zurück
            closeTextEditing(scenario)

            // 6b. Text über die Clipleiste: dem Bildclip „Blau“ zugeordnet (ab Abspielkopf bis Clipende)
            seek(4.0)
            compose.tapTimeline("V1", 4.5)
            assertToolbar("video", clipTools)
            compose.onNodeWithTag("toolbar_text_for_clip").performClick()
            waitStored("Text zum Clip") { t -> t.tracks.filter { it.type == TrackType.TEXT }.flatMap { it.clips }.size == 2 }
            val second = stored().tracks.filter { it.type == TrackType.TEXT }.flatMap { it.clips }.first { it.id != first.id }
            log("Text zum Clip: ${second.startUs}–${second.endUs}")
            assertTrue("beginnt am Abspielkopf im Clip", abs(second.startUs - 4_000_000) <= 40_000)
            assertEquals("endet mit dem Clip", 9_000_000L, second.endUs)
            closeTextEditing(scenario)

            // Tempo über die Clipleiste: Video + verknüpfter Ton 2×, Tonhöhe umschalten
            compose.tapTimeline("V1", 1.0)
            compose.onNodeWithTag("toolbar_speed").performClick()
            compose.waitFor(hasTestTag("speed_panel"))
            compose.onNodeWithTag("speed_preset_200").performScrollTo().performClick()
            waitStored("2×") { t -> kotlin.math.abs(t.findClip("video")!!.speed - 2f) < 0.01f && kotlin.math.abs(t.findClip("videoton")!!.speed - 2f) < 0.01f && t.findClip("video")!!.durationUs < 1_600_000 }
            assertEquals("Bild rückt nach", stored().findClip("video")!!.endUs, stored().findClip("blau")!!.startUs)
            runCatching { compose.onNodeWithTag("speed_preserve_pitch").performScrollTo() }
            compose.onNodeWithTag("speed_preserve_pitch").performClick()
            waitStored("Tonhöhe aus") { t -> !t.findClip("videoton")!!.preservePitch }
            TestMedia.screenshot("102_tempo")

            // 8. Querformat: dieselbe Logik in der senkrechten Leiste
            scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
            Thread.sleep(2_000)
            compose.waitForIdle()
            compose.waitFor(hasTestTag("toolbar_kind_video"))
            for (label in clipTools) assertTrue("quer: $label", compose.existsMerged(hasText(label) and hasClickAction()))
            TestMedia.screenshot("103_leiste_quer_video")
            compose.tapTimeline("A2", 2.0)
            compose.waitFor(hasTestTag("toolbar_kind_audio"))
            assertFalse(compose.exists(hasTestTag("toolbar_kind_video")))
            for (label in audioTools) assertTrue("quer: $label", compose.existsMerged(hasText(label) and hasClickAction()))
            compose.onNode(hasContentDescription("Auswahl aufheben") and hasClickAction()).performClick()
            compose.waitFor(hasTestTag("toolbar_kind_none"))
            assertFalse(compose.exists(hasTestTag("toolbar_kind_audio")))
            TestMedia.screenshot("104_leiste_quer_allgemein")
            scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
            Thread.sleep(1_200)
        }
    }
}
