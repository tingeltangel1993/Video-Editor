package com.tingeltangel.videoeditor

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.SemanticsMatcher
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tingeltangel.videoeditor.core.model.ProjectSettings
import com.tingeltangel.videoeditor.engine.api.ProbeResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Bedient die echte App: Projekt öffnen → Medienpool → Video abspielen → Vollbild →
 * Pause → zur Timeline hinzufügen → Audio und Bild öffnen. Legt Bildschirmfotos ab.
 *
 * Der Dateimanager selbst (System-UI) wird nicht automatisiert; die Testdateien werden
 * mit derselben Import-Logik ([com.tingeltangel.videoeditor.engine.api.MediaProbe]) eingelesen.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class MediaWorkflowUiTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val container get() = (TestMedia.targetContext.applicationContext as VideoEditorApplication).container

    private val files = listOf(
        "clip.mp4" to "Strand.mp4",
        "clip.mov" to "Hochkant.mov",
        "tone.wav" to "Atmo.wav",
        "song.mp3" to "Musik.mp3",
        "voice.aac" to "Sprache.aac",
        "photo.jpg" to "Foto.jpg",
        "logo.png" to "Logo.png",
    )

    private fun seedProject(): String = runBlocking {
        val repository = container.projectRepository
        val assets = files.map { (source, target) ->
            val result = container.mediaServices.probe.probe(TestMedia.copy(source, target).toString())
            (result as? ProbeResult.Success)?.asset ?: throw AssertionError("Import $target: $result")
        }.mapIndexed { index, asset -> asset.copy(importedAt = asset.importedAt + index) }
        val project = repository.createProject("E2E Medien", ProjectSettings())
        repository.saveProject(project.copy(mediaPool = assets).revised())
        project.id
    }

    @Test
    fun importedMediaCanBeBrowsedPlayedAndAddedToTimeline() {
        val projectId = seedProject()
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitFor(hasText("E2E Medien"))
            compose.onNodeWithText("E2E Medien").performClick()

            // Editor → Medienpool
            compose.waitFor(hasText("Medien"))
            compose.onNodeWithText("Medien").performClick()
            compose.waitFor(hasTestTag("media_grid"))
            // Alle sieben Formate sind im Pool (Raster ist lazy → hinscrollen).
            files.forEach { (_, name) -> compose.scrollToCard(name.substringBeforeLast('.')) }
            compose.onNodeWithTag("media_grid").performScrollToIndex(0)
            Thread.sleep(2_500) // Vorschaubilder laden
            TestMedia.screenshot("01_medienpool")

            // Video abspielen
            compose.scrollToCard("Strand")
            compose.onNodeWithTag("media_card_Strand").performClick()
            compose.waitFor(hasContentDescription("Pause"), timeoutMs = 15_000)
            Thread.sleep(1_200)
            val running = compose.positionText()
            assertNotEquals("Abspielposition läuft", "0:00.0", running)
            TestMedia.screenshot("02_player_video")

            // Vollbild (Testvideo ist kurz: vorher an den Anfang springen, damit es läuft)
            compose.onNodeWithContentDescription("5 Sekunden zurück").performClick()
            compose.onNodeWithContentDescription("Vollbild").performClick()
            compose.waitFor(hasTestTag("player_fullscreen"))
            Thread.sleep(1_000)
            TestMedia.screenshot("03_vollbild")
            compose.onNodeWithContentDescription("Vollbild beenden").performClick()
            compose.waitFor(hasContentDescription("Zurück"))

            // Pause hält die Position
            if (compose.exists(hasContentDescription("Pause"))) compose.onNodeWithContentDescription("Pause").performClick()
            compose.waitFor(hasContentDescription("Wiedergabe"))
            val paused = compose.positionText()
            Thread.sleep(700)
            assertEquals("Position steht nach Pause", paused, compose.positionText())

            // Zur Timeline hinzufügen
            compose.onNodeWithText("Zur Timeline hinzufügen").performClick()
            compose.waitFor(hasText("zur Timeline hinzugefügt", substring = true))
            val timeline = runBlocking { container.projectRepository.getProject(projectId)!!.timeline }
            assertEquals("Clip auf V1", 1, timeline.track("V1")!!.clips.size)
            assertEquals("Originalton auf A1", 1, timeline.track("A1")!!.clips.size)
            TestMedia.screenshot("04_player_hinzugefuegt")

            // Zurück zum Pool: Nutzung wird angezeigt
            compose.onNodeWithContentDescription("Zurück").performClick()
            compose.waitFor(hasText("1× in Timeline", substring = true))

            // Audio
            compose.scrollToCard("Musik")
            compose.onNodeWithTag("media_card_Musik").performClick()
            compose.waitFor(hasContentDescription("Pause"), timeoutMs = 15_000)
            Thread.sleep(1_200)
            TestMedia.screenshot("05_player_audio")
            compose.onNodeWithContentDescription("Zurück").performClick()

            // Bild
            compose.waitFor(hasTestTag("media_grid"))
            compose.scrollToCard("Foto")
            compose.onNodeWithTag("media_card_Foto").performClick()
            compose.waitFor(hasText("Bild"))
            Thread.sleep(1_500)
            TestMedia.screenshot("06_bild")
            compose.onNodeWithContentDescription("Zurück").performClick()

            // Zurück in den Editor: der neue Clip ist dort angekommen
            compose.waitFor(hasTestTag("media_grid"))
            compose.onNodeWithContentDescription("Zurück").performClick()
            compose.waitFor(hasText("Strand"))
            Thread.sleep(800)
            TestMedia.screenshot("07_editor_mit_clip")
        }
    }

    private fun ComposeTestRule.scrollToCard(name: String) {
        onNodeWithTag("media_grid").performScrollToNode(hasTestTag("media_card_$name"))
        waitFor(hasTestTag("media_card_$name"))
    }

    private fun ComposeTestRule.exists(matcher: SemanticsMatcher): Boolean =
        onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun ComposeTestRule.waitFor(matcher: SemanticsMatcher, timeoutMs: Long = 10_000) {
        waitUntil(timeoutMs) { exists(matcher) }
    }

    private fun ComposeTestRule.positionText(): String =
        onNodeWithTag("player_position", useUnmergedTree = true)
            .fetchSemanticsNode()
            .config.getOrNull(SemanticsProperties.Text)
            ?.joinToString("") { it.text }
            .orEmpty()
}
