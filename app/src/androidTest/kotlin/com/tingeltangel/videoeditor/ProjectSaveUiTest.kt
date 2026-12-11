package com.tingeltangel.videoeditor

import android.app.Activity
import android.app.Instrumentation
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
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
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.intent.Intents
import androidx.test.espresso.intent.Intents.intending
import androidx.test.espresso.intent.matcher.IntentMatchers.hasAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tingeltangel.videoeditor.core.data.EditorSessions
import com.tingeltangel.videoeditor.core.data.FileProjectRepository
import com.tingeltangel.videoeditor.core.data.InMemoryEditorSessions
import com.tingeltangel.videoeditor.core.model.Clip
import com.tingeltangel.videoeditor.core.model.ClipLook
import com.tingeltangel.videoeditor.core.model.ColorAdjustments
import com.tingeltangel.videoeditor.core.model.ColorParam
import com.tingeltangel.videoeditor.core.model.Keyframe
import com.tingeltangel.videoeditor.core.model.LutSelection
import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.core.model.MediaType
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.ProjectSettings
import com.tingeltangel.videoeditor.core.model.Timeline
import com.tingeltangel.videoeditor.core.model.TimelineOps
import com.tingeltangel.videoeditor.core.model.Transition
import com.tingeltangel.videoeditor.core.model.TransitionType
import com.tingeltangel.videoeditor.core.model.VideoEffect
import com.tingeltangel.videoeditor.core.model.VideoEffectType
import com.tingeltangel.videoeditor.engine.api.ProbeResult
import com.tingeltangel.videoeditor.feature.editor.timeline.TimelineMappingKey
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs

/**
 * Speichern in der echten App: „Speichern“ mit Bestätigung, vollständiger Projektstand nach dem
 * Schließen von der Festplatte gelesen, Abspielposition nach dem Neustart, „Weiter bearbeiten“
 * nach einer unterbrochenen Sitzung, fehlende Mediendatei erkennen und neu zuordnen.
 */
@RunWith(AndroidJUnit4::class)
class ProjectSaveUiTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val context get() = TestMedia.targetContext
    private val container get() = (context.applicationContext as VideoEditorApplication).container
    private lateinit var originalSessions: EditorSessions

    @Before
    fun setUp() {
        Intents.init()
        originalSessions = container.editorSessions
    }

    @After
    fun tearDown() {
        container.editorSessions = originalSessions
        Intents.release()
    }

    private fun log(text: String) = Log.i("DeviceTest", "Speichern: $text")

    private fun asset(source: String, name: String): MediaAsset = runBlocking {
        (container.mediaServices.probe.probe(TestMedia.copy(source, name).toString()) as? ProbeResult.Success)?.asset ?: throw AssertionError(name)
    }

    /** Projekt mit allem, was gespeichert werden muss: Clips, Spuren, Look/LUT/Effekt, Übergang, Keyframes, Lautstärken. */
    private fun seed(name: String): String = runBlocking {
        val video = asset("clip.mp4", "Speichern_Strand.mp4")
        val photo = asset("photo.jpg", "Speichern_Foto.jpg")
        val music = asset("song.mp3", "Speichern_Musik.mp3")
        var n = 0
        var t = TimelineOps.appendAsset(Timeline.default(), video) { "s${n++}" }
        val look = ClipLook(
            adjust = ColorAdjustments().with(ColorParam.CONTRAST, 25f).with(ColorParam.SATURATION, -30f),
            lut = LutSelection("builtin:teal-orange", "Teal & Orange", 0.6f),
            effects = listOf(VideoEffect("glow", VideoEffectType.GLOW)),
        )
        t = TimelineOps.updateTrack(t, "V1") { tr ->
            tr.copy(clips = tr.clips.map { it.copy(look = look, transitionIn = Transition(TransitionType.FADE_IN, 400_000)) } + Clip("foto", photo.id, photo.name, MediaType.IMAGE, video.durationUs, 2_000_000))
        }
        t = TimelineOps.updateTrack(t, "V2") { it.copy(clips = listOf(Clip("logo", photo.id, "Logo", MediaType.IMAGE, 500_000, 1_500_000, keyframes = mapOf("scale" to listOf(Keyframe(0, 0.4f), Keyframe(1_000_000, 1f)))))) }
        t = TimelineOps.updateTrack(t, "A2") { it.copy(clips = listOf(Clip("musik", music.id, music.name, MediaType.AUDIO, 0, 3_000_000, gainDb = -6f, fadeInUs = 500_000)), volume = 0.7f, pan = -0.4f) }
        val repository = container.projectRepository
        val project = repository.createProject(name, ProjectSettings())
        repository.saveProject(project.copy(timeline = t, mediaPool = listOf(video, photo, music)).revised())
        project.id
    }

    private fun stored(id: String): Project = runBlocking { container.projectRepository.getProject(id) }!!

    private fun click(description: String) {
        compose.onNodeWithContentDescription(description).performClick()
        compose.waitForIdle()
    }

    private fun tool(label: String) = compose.toolbarTool(label)

    private fun seek(seconds: Double) {
        val (scrollX, pps) = compose.onNodeWithTag("timeline_tracks").fetchSemanticsNode().config[TimelineMappingKey]
        compose.onNodeWithTag("timeline_ruler").performTouchInput { click(Offset(((seconds + 0.02) * pps - scrollX).toFloat(), height / 2f)) }
        compose.waitForIdle()
    }

    private fun timecodeSeconds(): Double {
        val parts = compose.text("playback_timecode").split(":").map { it.trim().toInt() }
        return parts[0] * 3600.0 + parts[1] * 60 + parts[2] + parts[3] / 30.0
    }

    private fun open(name: String) {
        compose.waitFor(hasText(name))
        compose.onNodeWithText(name).performClick()
        compose.waitFor(hasTestTag("timeline_tracks"), 15_000)
        Thread.sleep(800)
    }

    @Test
    fun saveButtonRestartRestoreAndResume() {
        val id = seed("E2E Speichern")
        val v1Before = stored(id).timeline.track("V1")!!.clips.size
        ActivityScenario.launch(MainActivity::class.java).use {
            open("E2E Speichern")
            // Editor merkt sich die offene Sitzung dauerhaft (für die Wiederherstellung nach einem Absturz)
            assertEquals(id, context.getSharedPreferences("editor_session", Context.MODE_PRIVATE).getString("open_project", null))

            seek(1.5)
            tool("Teilen")
            compose.waitUntil(5_000) { stored(id).timeline.track("V1")!!.clips.size == v1Before + 1 }
            click("Speichern")
            compose.waitUntil(8_000) { saveStatus().startsWith("Gespeichert") }
            val status = compose.onNodeWithTag("save_button").fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription).orEmpty()
            log("Speichern-Knopf: $status")
            assertTrue(status, status.startsWith("Gespeichert"))
            TestMedia.screenshot("68_gespeichert")
            compose.onNodeWithContentDescription("Zurück").performClick()
            compose.waitFor(hasText("Videos importieren"))
        }
        // Editor regulär verlassen: keine unterbrochene Sitzung
        assertNull(context.getSharedPreferences("editor_session", Context.MODE_PRIVATE).getString("open_project", null))

        // Wie nach einem Neustart: Projektdatei neu von der Festplatte lesen
        val inApp = stored(id)
        val fromDisk = runBlocking { FileProjectRepository(File(context.filesDir, "projects")).getProject(id) }!!
        log("Datei: ${fromDisk.timeline.tracks.sumOf { it.clips.size }} Clips, ${fromDisk.mediaPool.size} Medien, Ansicht ${fromDisk.view}")
        assertEquals("vollständiger Stand auf der Festplatte", inApp.copy(view = null), fromDisk.copy(view = null))
        assertEquals(v1Before + 1, fromDisk.timeline.track("V1")!!.clips.size)
        val strand = fromDisk.timeline.track("V1")!!.clips.first()
        assertEquals(25f, strand.look.adjust[ColorParam.CONTRAST])
        assertEquals("builtin:teal-orange", strand.look.lut?.lutId)
        assertEquals(TransitionType.FADE_IN, strand.transitionIn?.type)
        assertEquals(2, fromDisk.timeline.findClip("logo")!!.keyframes["scale"]!!.size)
        assertEquals(0.7f, fromDisk.timeline.track("A2")!!.volume)
        assertEquals(-6f, fromDisk.timeline.findClip("musik")!!.gainDb)
        assertTrue("Medien als Verweis gespeichert (keine Kopie)", fromDisk.mediaPool.all { it.uri.contains("/test-media/") })
        assertEquals("Abspielposition gespeichert", 1.5, fromDisk.view!!.playheadUs / 1e6, 0.05)
        assertTrue("Zoom gespeichert", fromDisk.view!!.pixelsPerSecond > 0f)

        // Neu öffnen: es geht an derselben Stelle weiter
        ActivityScenario.launch(MainActivity::class.java).use {
            open("E2E Speichern")
            compose.waitUntil(5_000) { abs(timecodeSeconds() - 1.5) < 0.05 }
            log("Nach dem Öffnen: Abspielposition ${timecodeSeconds()} s")
        }

        // Absturz nachstellen: Beim Start steht noch eine offene Sitzung → „Weiter bearbeiten“
        container.editorSessions = InMemoryEditorSessions(interrupted = id)
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitFor(hasTestTag("resume_card"))
            compose.waitFor(hasText("Weiter bearbeiten: E2E Speichern"))
            TestMedia.screenshot("69_weiter_bearbeiten")
            compose.onNode(hasText("Öffnen") and hasClickAction()).performClick()
            compose.waitFor(hasTestTag("timeline_tracks"), 15_000)
            compose.waitUntil(5_000) { abs(timecodeSeconds() - 1.5) < 0.05 }
        }
    }

    @Test
    fun missingMediaIsReportedAndCanBeRelinked() {
        val lost = asset("clip.mp4", "Verschwunden.mp4")
        val id = runBlocking {
            var n = 0
            val t = TimelineOps.appendAsset(Timeline.default(), lost) { "l${n++}" }
            val project = container.projectRepository.createProject("E2E Fehlend", ProjectSettings())
            container.projectRepository.saveProject(project.copy(timeline = t, mediaPool = listOf(lost)).revised())
            project.id
        }
        val clipsBefore = stored(id).timeline.tracks.sumOf { it.clips.size }
        File(Uri.parse(lost.uri).path!!).delete()
        val replacement = TestMedia.copy("clip.mp4", "Wiedergefunden.mp4")
        intending(hasAction(Intent.ACTION_OPEN_DOCUMENT)).respondWith(Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().setData(replacement)))
        ActivityScenario.launch(MainActivity::class.java).use {
            open("E2E Fehlend")
            compose.waitFor(hasTestTag("missing_media_banner"))
            compose.waitFor(hasText("1 Mediendatei fehlt"))
            TestMedia.screenshot("70_fehlende_medien")
            click("Fehlende Medien neu zuordnen")
            compose.waitFor(hasContentDescription("Datei wählen für Verschwunden"))
            click("Datei wählen für Verschwunden")
            compose.waitUntil(10_000) { stored(id).mediaPool.single().uri == replacement.toString() }
            compose.waitUntil(10_000) { compose.onAllNodes(hasTestTag("missing_media_banner"), useUnmergedTree = true).fetchSemanticsNodes().isEmpty() }
        }
        val after = stored(id)
        log("Neu zugeordnet: ${after.mediaPool.single().uri}")
        assertEquals("gleiche Medien-ID, Clips bleiben verbunden", lost.id, after.mediaPool.single().id)
        assertEquals(clipsBefore, after.timeline.tracks.sumOf { it.clips.size })
        assertTrue(after.timeline.tracks.flatMap { it.clips }.all { it.assetId == lost.id })
    }

    private fun saveStatus(): String =
        compose.onNodeWithTag("save_button").fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription).orEmpty()

    private fun ComposeTestRule.text(tag: String): String =
        onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }.orEmpty()

    private fun ComposeTestRule.waitFor(matcher: SemanticsMatcher, timeoutMs: Long = 10_000) {
        waitUntil(timeoutMs) { onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
    }
}
