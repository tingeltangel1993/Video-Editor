package com.tingeltangel.videoeditor

import android.content.pm.ActivityInfo
import android.util.Log
import androidx.compose.ui.geometry.Offset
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
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tingeltangel.videoeditor.core.data.FileProjectRepository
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.Rule
import org.junit.runner.RunWith
import java.io.File

/**
 * „Projekt duplizieren“ über das Kachelmenü (vollständige, unabhängige Kopie, mehrfach, nach dem
 * erneuten Start noch richtig) und die Aufnahme-Animation beim „Speichern“ (Erfolg, langes und
 * fehlgeschlagenes Speichern, Hoch- und Querformat, Bedienbarkeit währenddessen).
 */
@RunWith(AndroidJUnit4::class)
class DuplicateAndSaveFeedbackUiTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val context get() = TestMedia.targetContext
    private val container get() = (context.applicationContext as VideoEditorApplication).container
    private val repository get() = container.projectRepository
    private val projectsDir get() = File(context.filesDir, "projects")

    private fun log(text: String) = Log.i("DeviceTest", "Duplizieren: $text")

    private fun asset(source: String, name: String): MediaAsset = runBlocking {
        (container.mediaServices.probe.probe(TestMedia.copy(source, name).toString()) as ProbeResult.Success).asset
    }

    private fun projects(): List<Project> = runBlocking { repository.observeProjects().first() }
    private fun named(name: String): Project? = projects().firstOrNull { it.name == name }
    private fun stored(id: String): Project = runBlocking { repository.getProject(id) }!!

    /** Projekt mit Spuren, Überlappung, Trim, Tempo + KI, Look/LUT/Effekt, Übergang, Keyframes, Lautstärken. */
    private fun seed(name: String): String = runBlocking {
        val video = asset("clip.mp4", "Dup_Strand.mp4")
        val photo = asset("photo.jpg", "Dup_Foto.jpg")
        val music = asset("song.mp3", "Dup_Musik.mp3")
        var n = 0
        var t = TimelineOps.appendAsset(Timeline.default(), video) { "d${n++}" }
        t = TimelineOps.appendAsset(t, video) { "d${n++}" }
        val look = ClipLook(
            adjust = ColorAdjustments().with(ColorParam.CONTRAST, 20f),
            lut = LutSelection("builtin:teal-orange", "Teal & Orange", 0.5f),
            effects = listOf(VideoEffect("glow", VideoEffectType.GLOW)),
        )
        t = TimelineOps.updateTrack(t, "V1") { tr ->
            tr.copy(clips = tr.clips.mapIndexed { i, c ->
                if (i == 0) c.copy(look = look, transitionIn = Transition(TransitionType.FADE_IN, 300_000), sourceInUs = 200_000, durationUs = c.durationUs - 200_000)
                else c.copy(speed = 0.5f, interpolateFrames = true)
            })
        }
        t = TimelineOps.updateTrack(t, "V2") { it.copy(clips = listOf(Clip("logo", photo.id, "Logo", MediaType.IMAGE, 300_000, 1_200_000, keyframes = mapOf("scale" to listOf(Keyframe(0, 0.5f), Keyframe(900_000, 1f)))))) }
        t = TimelineOps.updateTrack(t, "A2") { it.copy(clips = listOf(Clip("musik", music.id, music.name, MediaType.AUDIO, 0, 2_500_000, gainDb = -4f, fadeInUs = 400_000)), volume = 0.6f, pan = 0.3f) }
        val project = repository.createProject(name, ProjectSettings())
        repository.saveProject(project.copy(timeline = t, mediaPool = listOf(video, photo, music)).revised())
        project.id
    }

    private fun scrollTo(id: String) {
        compose.waitFor(hasTestTag("home_grid"))
        compose.onNodeWithTag("home_grid").performScrollToNode(hasTestTag("project_card_$id"))
        compose.waitForIdle()
    }

    private fun duplicateViaMenu(source: Project) {
        scrollTo(source.id)
        compose.onNodeWithContentDescription("Optionen für ${source.name}").performClick()
        compose.waitFor(hasText("Projekt duplizieren"))
        compose.onNodeWithText("Projekt duplizieren").performClick()
    }

    private fun clipCount(p: Project) = p.timeline.tracks.sumOf { it.clips.size }

    /** Alles außer Identität ist gleich. */
    private fun assertSameContent(original: Project, copy: Project) {
        assertEquals("Timeline", original.timeline, copy.timeline)
        assertEquals("Medien", original.mediaPool, copy.mediaPool)
        assertEquals("Einstellungen", original.settings, copy.settings)
    }

    @Test
    fun duplicateFromMenuIsCompleteIndependentAndSurvivesARestart() {
        val id = seed("E2E Dup")
        val original = stored(id)
        val clips = clipCount(original)
        var editedClips = -1
        ActivityScenario.launch(MainActivity::class.java).use {
            scrollTo(id)
            compose.onNodeWithContentDescription("Optionen für E2E Dup").performClick()
            compose.waitFor(hasText("Projekt duplizieren"))
            TestMedia.screenshot("110_menue_duplizieren")
            compose.onNodeWithText("Projekt duplizieren").performClick()

            // 1) Kopie erscheint sofort (ohne Neustart) mit Bestätigung
            compose.waitFor(hasText("Projekt erfolgreich dupliziert", substring = true))
            compose.waitUntil(5_000) { named("E2E Dup (Kopie)") != null }
            compose.waitFor(hasText("E2E Dup (Kopie)"))
            TestMedia.screenshot("111_dupliziert")
            val copy = named("E2E Dup (Kopie)")!!
            assertNotEquals("eigene Projekt-ID", id, copy.id)
            assertTrue("eigene Projektdatei", File(projectsDir, "${copy.id}.vep.json").isFile)
            // 2) Alle Spuren und Clips samt Einstellungen
            assertSameContent(original, copy)
            assertEquals(clips, clipCount(copy))
            val slow = copy.timeline.track("V1")!!.clips[1]
            assertEquals(0.5f, slow.speed, 0f)
            assertTrue(slow.interpolateFrames)
            assertEquals("builtin:teal-orange", copy.timeline.track("V1")!!.clips[0].look.lut?.lutId)
            assertEquals(2, copy.timeline.findClip("logo")!!.keyframes["scale"]!!.size)
            assertEquals(0.6f, copy.timeline.track("A2")!!.volume, 0f)
            log("Kopie ${copy.id}: ${clipCount(copy)} Clips, ${copy.mediaPool.size} Medien")

            // 3) + 4) Kopie über „Öffnen“ der Bestätigung öffnen … (falls schon verschwunden: Kachel)
            val action = compose.onAllNodes(hasText("Öffnen") and hasClickAction(), useUnmergedTree = true).fetchSemanticsNodes()
            if (action.isNotEmpty()) compose.onNode(hasText("Öffnen") and hasClickAction()).performClick()
            else { scrollTo(copy.id); compose.onNodeWithTag("project_card_${copy.id}").performClick() }
            compose.waitFor(hasTestTag("timeline_tracks"), 15_000)
            Thread.sleep(800)
            // … und dort schneiden und speichern
            seek(0.8)
            val v1 = copy.timeline.track("V1")!!.clips.size
            compose.toolbarTool("Teilen")
            compose.waitUntil(5_000) { stored(copy.id).timeline.track("V1")!!.clips.size == v1 + 1 }
            editedClips = clipCount(stored(copy.id))
            compose.onNodeWithContentDescription("Speichern").performClick()
            compose.waitUntil(8_000) { saveStatus().startsWith("Gespeichert") }
            compose.onNodeWithContentDescription("Zurück").performClick()
            compose.waitFor(hasTestTag("home_grid"))

            // 5) Original unverändert
            assertEquals("Original unverändert", original.timeline, stored(id).timeline)
            assertEquals(original.revision, stored(id).revision)

            // 6) Mehrere Kopien desselben Projekts
            duplicateViaMenu(original)
            compose.waitUntil(5_000) { named("E2E Dup (Kopie 2)") != null }
            duplicateViaMenu(stored(id))
            compose.waitUntil(5_000) { named("E2E Dup (Kopie 3)") != null }
            assertSameContent(original, named("E2E Dup (Kopie 2)")!!)
            assertSameContent(original, named("E2E Dup (Kopie 3)")!!)

            // Original öffnen: unverändert (Bearbeitung der Kopie ist nicht angekommen)
            scrollTo(id)
            compose.onNodeWithTag("project_card_$id").performClick()
            compose.waitFor(hasTestTag("timeline_tracks"), 15_000)
            Thread.sleep(600)
            assertEquals(clips, clipCount(stored(id)))
            compose.onNodeWithContentDescription("Zurück").performClick()
            compose.waitFor(hasTestTag("home_grid"))
        }

        // 7) + 8) Wie nach einem Neustart: alles neu von der Festplatte lesen, App neu starten
        val fromDisk = runBlocking { FileProjectRepository(projectsDir).observeProjects().first() }
        val family = fromDisk.filter { it.name.startsWith("E2E Dup") }.associateBy { it.name }
        log("Nach dem Neustart: ${family.keys}")
        assertEquals(setOf("E2E Dup", "E2E Dup (Kopie)", "E2E Dup (Kopie 2)", "E2E Dup (Kopie 3)"), family.keys)
        assertEquals("Original", original.timeline, family.getValue("E2E Dup").timeline)
        assertEquals(clips, clipCount(family.getValue("E2E Dup")))
        assertTrue("Kopie wurde bearbeitet", editedClips > clips)
        assertEquals("bearbeitete Kopie", editedClips, clipCount(family.getValue("E2E Dup (Kopie)")))
        assertSameContent(original, family.getValue("E2E Dup (Kopie 2)"))
        assertSameContent(original, family.getValue("E2E Dup (Kopie 3)"))
        assertEquals(4, family.values.map { it.id }.toSet().size)
        ActivityScenario.launch(MainActivity::class.java).use {
            for (p in family.values) {
                scrollTo(p.id)
                compose.waitFor(hasText(p.name))
            }
            // Kopie einer Kopie zählt weiter
            duplicateViaMenu(family.getValue("E2E Dup (Kopie)"))
            compose.waitUntil(5_000) { named("E2E Dup (Kopie 4)") != null }
            assertEquals(editedClips, clipCount(named("E2E Dup (Kopie 4)")!!))
        }
    }

    @Test
    fun saveFeedbackFollowsTheRealSave() {
        val id = seed("E2E Speichern Animation")
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scrollTo(id)
            compose.onNodeWithTag("project_card_$id").performClick()
            compose.waitFor(hasTestTag("timeline_tracks"), 15_000)
            Thread.sleep(800)

            // Erfolg: Animation erscheint mit dem Auslösen, bestätigt nach dem Schreiben und verschwindet
            val before = stored(id).modifiedAt
            compose.mainClock.autoAdvance = false
            compose.onNodeWithContentDescription("Speichern").performClick()
            compose.mainClock.advanceTimeBy(250)
            assertTrue("Animation sichtbar", feedbackNodes().isNotEmpty())
            TestMedia.screenshot("112_speichern_animation")
            // Bestätigung ohne Hinweistext: Bild für Bild weiter, bis die Animation „Gespeichert“
            // meldet (bei laufender Testuhr wäre die kurze Bestätigung zwischen zwei Abfragen vorbei)
            var confirmed = false
            val deadline = System.currentTimeMillis() + 8_000
            while (!confirmed && System.currentTimeMillis() < deadline) {
                compose.mainClock.advanceTimeByFrame()
                val node = feedbackNodes().firstOrNull()
                if (node?.config?.getOrNull(SemanticsProperties.StateDescription) == "Gespeichert") confirmed = true else Thread.sleep(16)
                assertTrue("Animation nicht vor der Bestätigung beendet", confirmed || node != null)
            }
            compose.mainClock.autoAdvance = true
            assertTrue("Animation bestätigt das Speichern", confirmed)
            assertTrue("kein Hinweistext über der Vorschau", compose.onAllNodes(hasText("Projekt gespeichert"), useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
            compose.waitUntil(5_000) { feedbackNodes().isEmpty() }
            assertTrue(saveStatus().startsWith("Gespeichert"))
            assertTrue("wirklich gespeichert", stored(id).modifiedAt >= before)
            log("Animation nach erfolgreichem Speichern beendet")

            // Bedienbarkeit: während der Animation weiter schneiden
            val v1Before = stored(id).timeline.track("V1")!!.clips.size
            compose.onNodeWithContentDescription("Speichern").performClick()
            seek(0.6)
            compose.toolbarTool("Teilen")
            compose.waitUntil(5_000) { stored(id).timeline.track("V1")!!.clips.size == v1Before + 1 }
            compose.waitUntil(5_000) { feedbackNodes().isEmpty() }

            // Fehler: Speicherort schreibgeschützt → kein vorgetäuschter Erfolg
            assertTrue(projectsDir.setWritable(false, false))
            try {
                compose.onNodeWithContentDescription("Speichern").performClick()
                compose.waitFor(hasText("Speichern fehlgeschlagen", substring = true), 8_000)
                compose.waitUntil(5_000) { feedbackNodes().isEmpty() }
                val status = saveStatus()
                log("Nach dem Fehler: $status")
                assertFalse("kein „Gespeichert“", status.startsWith("Gespeichert"))
                TestMedia.screenshot("113_speichern_fehler")
            } finally {
                projectsDir.setWritable(true, false)
            }
            // Danach klappt es wieder
            compose.onNodeWithContentDescription("Speichern").performClick()
            compose.waitUntil(8_000) { saveStatus().startsWith("Gespeichert") }

            // Querformat (anderer Bildschirmzuschnitt): Animation über der Vorschau rechts
            scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
            Thread.sleep(1_800)
            compose.waitForIdle()
            compose.mainClock.autoAdvance = false
            if (compose.onAllNodes(hasContentDescription("Speichern") and hasClickAction()).fetchSemanticsNodes().isNotEmpty()) {
                compose.onNode(hasContentDescription("Speichern") and hasClickAction()).performClick()
            } else {
                compose.onNodeWithContentDescription("Weitere Aktionen").performClick()
                compose.mainClock.advanceTimeBy(400)
                compose.onNodeWithText("Speichern").performClick()
            }
            compose.mainClock.advanceTimeBy(250)
            val frame = feedbackNodes().single().boundsInRoot
            val viewer = compose.onNodeWithTag("viewer_frame", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            log("Querformat: Animation $frame, Vorschau $viewer")
            assertTrue("Animation liegt in der Vorschau", viewer.contains(frame.center) && frame.width > 0f)
            TestMedia.screenshot("114_speichern_animation_quer")
            compose.mainClock.autoAdvance = true
            compose.waitUntil(5_000) { feedbackNodes().isEmpty() }
            scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
            Thread.sleep(1_200)
        }
    }

    private fun saveStatus(): String =
        compose.onNodeWithTag("save_button").fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription).orEmpty()

    private fun feedbackNodes() = compose.onAllNodes(hasTestTag("save_feedback"), useUnmergedTree = true).fetchSemanticsNodes()

    private fun seek(seconds: Double) {
        val (scrollX, pps) = compose.onNodeWithTag("timeline_tracks").fetchSemanticsNode().config[TimelineMappingKey]
        compose.onNodeWithTag("timeline_ruler").performTouchInput { click(Offset(((seconds + 0.02) * pps - scrollX).toFloat(), height / 2f)) }
        compose.waitForIdle()
    }

    private fun ComposeTestRule.waitFor(matcher: SemanticsMatcher, timeoutMs: Long = 10_000) {
        waitUntil(timeoutMs) { onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
    }
}
