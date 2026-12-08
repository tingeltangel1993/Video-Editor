package com.tingeltangel.videoeditor

import android.app.Activity
import android.app.Instrumentation
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsSelected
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
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.core.content.FileProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.intent.Intents
import androidx.test.espresso.intent.Intents.intended
import androidx.test.espresso.intent.Intents.intending
import androidx.test.espresso.intent.matcher.IntentMatchers.hasAction
import androidx.test.espresso.intent.matcher.IntentMatchers.hasExtra
import androidx.test.espresso.intent.matcher.IntentMatchers.isInternal
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tingeltangel.videoeditor.core.model.MediaType
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.feature.editor.timeline.TimelineMappingKey
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.hamcrest.Matchers.allOf
import org.hamcrest.Matchers.not
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Medienimport über die Galerie in der echten App. Die Systemauswahl (App-Auswahl mit Samsung
 * Galerie/Google Fotos, Android-Fotoauswahl, Dateimanager) gehört anderen Apps; der Test beantwortet
 * die von der App gestarteten Intents mit einem festen Ergebnis (Espresso-Intents) – geprüft wird,
 * dass die App die richtigen Intents startet und die Rückgabe vollständig übernimmt. Dazu
 * „Bearbeiten in …“ (ACTION_EDIT) und Teilen, während ein Projekt offen ist.
 */
@RunWith(AndroidJUnit4::class)
class GalleryImportUiTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val context get() = TestMedia.targetContext
    private val container get() = (context.applicationContext as VideoEditorApplication).container

    @Before
    fun setUp() = Intents.init()

    @After
    fun tearDown() = Intents.release()

    private fun log(text: String) = Log.i("DeviceTest", "Galerie-Import: $text")

    /** Datei wie aus einer Galerie: content://-URI eines FileProviders mit vorübergehender Freigabe. */
    private fun galleryUri(source: String, name: String): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.testshare", File(TestMedia.copy(source, name).path!!))

    /** Ergebnis einer Auswahl mit mehreren Dateien (ClipData), wie Galerie, Fotoauswahl und Dateimanager es liefern. */
    private fun picked(uris: List<Uri>): Instrumentation.ActivityResult {
        val data = Intent().apply {
            clipData = ClipData.newRawUri("Auswahl", uris.first()).also { clip -> uris.drop(1).forEach { clip.addItem(ClipData.Item(it)) } }
            if (uris.size == 1) data = uris.first()
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Instrumentation.ActivityResult(Activity.RESULT_OK, data)
    }

    private fun project(name: String): Project? = runBlocking { container.projectRepository.observeProjects().first().firstOrNull { it.name == name } }

    private fun waitProject(name: String, what: String, condition: (Project) -> Boolean): Project {
        try {
            compose.waitUntil(20_000) { project(name)?.let(condition) == true }
        } catch (e: Throwable) {
            throw AssertionError("$what – ${project(name)?.let { p -> p.mediaPool.map { it.name } + p.timeline.tracks.map { t -> "${t.id}:${t.clips.size}" } }}", e)
        }
        return project(name)!!
    }

    private fun click(description: String) {
        compose.onNodeWithContentDescription(description).performClick()
        compose.waitForIdle()
    }

    private fun tool(label: String) {
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(label))
        compose.onNodeWithText(label).performClick()
        compose.waitForIdle()
    }

    @Test
    fun galleryPhotoPickerFilesEditAndShareIntoOpenProject() {
        // 1) Startseite → „Videos importieren“ → Galerie: zwei Videos und ein Foto auf einmal
        val fromGallery = listOf(
            galleryUri("clip.mp4", "Galerie_Strand.mp4"),
            galleryUri("src_720p50.mp4", "Galerie_Sport.mp4"),
            galleryUri("photo.jpg", "Galerie_Foto.jpg"),
        )
        intending(hasAction(Intent.ACTION_CHOOSER)).respondWith(picked(fromGallery))
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitFor(hasText("Videos importieren"))
            compose.onNodeWithTag("home_grid").performScrollToNode(hasText("Videos importieren"))
            compose.onNode(hasText("Videos importieren") and hasClickAction()).performClick()
            compose.waitFor(hasContentDescription("Importieren aus Galerie"))
            TestMedia.screenshot("64_import_quellen")
            click("Importieren aus Galerie")
            // Die App startet ACTION_GET_CONTENT mit Mehrfachauswahl über die App-Auswahl (Samsung Galerie, Google Fotos …)
            intended(
                allOf(
                    hasAction(Intent.ACTION_CHOOSER),
                    hasExtra(org.hamcrest.Matchers.equalTo(Intent.EXTRA_INTENT), allOf(hasAction(Intent.ACTION_GET_CONTENT), hasExtra(Intent.EXTRA_ALLOW_MULTIPLE, true))),
                ),
            )
            compose.waitFor(hasText("3 Medien übernehmen"), 15_000)
            compose.onNodeWithTag("import_project_name").performTextReplacement("E2E Galerie")
            compose.onNodeWithText("Übernehmen").performClick()
            compose.waitFor(hasTestTag("timeline_tracks"), 30_000)
            val first = waitProject("E2E Galerie", "Galerie-Import") { it.mediaPool.size == 3 }
            log("Galerie → ${first.mediaPool.map { "${it.name} ${it.type} ${it.uri.substringAfterLast('/').take(30)}" }}")
            assertEquals(listOf("Galerie_Strand", "Galerie_Sport", "Galerie_Foto"), first.mediaPool.map { it.name })
            assertEquals("alle drei auf V1", 3, first.timeline.track("V1")!!.clips.size)

            // 2) Im geöffneten Projekt: „Importieren“ → Android-Fotoauswahl (Photo Picker)
            intending(not(isInternal())).respondWith(picked(listOf(galleryUri("clip.mov", "Auswahl_Hochkant.mov"))))
            tool("Importieren")
            compose.waitFor(hasContentDescription("Importieren aus Fotoauswahl"))
            click("Importieren aus Fotoauswahl")
            waitProject("E2E Galerie", "Fotoauswahl") { p -> p.mediaPool.any { it.name == "Auswahl_Hochkant" } && p.timeline.track("V1")!!.clips.size == 4 }

            // 3) „Importieren“ → Dateien (ACTION_OPEN_DOCUMENT): Musik
            intending(hasAction(Intent.ACTION_OPEN_DOCUMENT)).respondWith(picked(listOf(galleryUri("song.mp3", "Datei_Musik.mp3"))))
            tool("Importieren")
            click("Importieren aus Dateien")
            // (Die Fotoauswahl fällt auf Geräten ohne Photo Picker ebenfalls auf OPEN_DOCUMENT zurück – hier die mit Audio)
            intended(allOf(hasAction(Intent.ACTION_OPEN_DOCUMENT), hasExtra(org.hamcrest.Matchers.equalTo(Intent.EXTRA_MIME_TYPES), org.hamcrest.Matchers.hasItemInArray("audio/*"))))
            val withMusic = waitProject("E2E Galerie", "Dateien") { p ->
                val music = p.mediaPool.firstOrNull { it.name == "Datei_Musik" }
                music != null && p.timeline.tracks.any { t -> t.clips.any { it.assetId == music.id && it.type == MediaType.AUDIO } }
            }
            log("Im Editor importiert: ${withMusic.mediaPool.map { it.name }}")

            // 4) Die importierten Medien sind normale Clips: an 1,5 s teilen
            val v1Before = withMusic.timeline.track("V1")!!.clips.size
            val (scrollX, pps) = compose.onNodeWithTag("timeline_tracks").fetchSemanticsNode().config[TimelineMappingKey]
            compose.onNodeWithTag("timeline_ruler").performTouchInput { click(Offset(((1.5) * pps - scrollX).toFloat(), height / 2f)) }
            compose.waitForIdle()
            tool("Teilen")
            waitProject("E2E Galerie", "Teilen") { it.timeline.track("V1")!!.clips.size == v1Before + 1 }
            TestMedia.screenshot("65_import_im_editor")

            // 5) Teilen aus der Galerie, während dieses Projekt offen ist: es ist im Zielfenster vorgewählt
            val openId = withMusic.id
            assertEquals("Editor-Sitzung gemerkt", openId, container.editorSessions.current())
            container.incomingMedia.offer(listOf(galleryUri("clip.mp4", "Nachgeteilt.mp4").toString()))
            compose.waitFor(hasText("1 Medium übernehmen"), 15_000)
            compose.onNodeWithTag("import_target_$openId", useUnmergedTree = true).assertIsSelected()
            compose.onNodeWithText("Übernehmen").performClick()
            compose.waitFor(hasTestTag("timeline_tracks"), 30_000)
            waitProject("E2E Galerie", "in offenes Projekt geteilt") { p -> p.mediaPool.any { it.name == "Nachgeteilt" } }
        }

        // 6) Samsung Galerie „Bearbeiten in …“ (ACTION_EDIT): wird direkt erkannt, keine zweite Auswahl
        val target = project("E2E Galerie")!!
        val edit = Intent(Intent.ACTION_EDIT)
            .setClass(context, MainActivity::class.java)
            .setDataAndType(galleryUri("clip.mp4", "Bearbeiten_in.mp4"), "video/mp4")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        ActivityScenario.launch<MainActivity>(edit).use {
            compose.waitFor(hasText("1 Medium übernehmen"), 15_000)
            compose.onNodeWithTag("import_target_${target.id}").performClick()
            compose.onNodeWithText("Übernehmen").performClick()
            compose.waitFor(hasTestTag("timeline_tracks"), 30_000)
        }
        val done = waitProject("E2E Galerie", "Bearbeiten in") { p -> p.mediaPool.any { it.name == "Bearbeiten_in" } }
        log("Ende: ${done.mediaPool.size} Medien, ${done.timeline.tracks.sumOf { it.clips.size }} Clips")
        // Nur vorübergehend freigegeben → Kopie im App-Speicher, damit das Projekt auch nach einem Neustart funktioniert
        val copies = File(context.filesDir, "media/imported").absolutePath
        assertTrue(done.mediaPool.all { it.uri.startsWith("file://$copies") })
    }

    private fun ComposeTestRule.waitFor(matcher: SemanticsMatcher, timeoutMs: Long = 10_000) {
        waitUntil(timeoutMs) { onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
    }
}
