package com.tingeltangel.videoeditor

import android.Manifest
import android.content.ContentValues
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import android.view.KeyEvent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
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
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.core.content.FileProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.core.model.MediaType
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.ProjectSettings
import com.tingeltangel.videoeditor.core.model.Resolution
import com.tingeltangel.videoeditor.core.model.Timeline
import com.tingeltangel.videoeditor.core.model.TimelineOps
import com.tingeltangel.videoeditor.engine.api.ProbeResult
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.MessageDigest

/**
 * Startseite und Projektverwaltung in der echten App: Pop-up „Neues Projekt erstellen“ (leere Namen
 * gesperrt, Abbrechen erstellt nichts), Umbenennen, Löschen, Vorschaubilder (automatisch aus dem
 * ersten Videoclip, Platzhalter, gewähltes Projektbild, dauerhaft gespeichert), „Videos importieren“
 * öffnet die Android-Dateiauswahl, und Teilen aus einer anderen App (ein und mehrere Medien) in ein
 * neues oder ein vorhandenes Projekt – mit Kopie bei nur vorübergehender Freigabe und Verweis bei
 * Mediathek-URIs mit Leseberechtigung.
 */
@RunWith(AndroidJUnit4::class)
class HomeImportUiTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val context get() = TestMedia.targetContext
    private val container get() = (context.applicationContext as VideoEditorApplication).container
    private val repository get() = container.projectRepository

    private fun log(line: String) = Log.i("DeviceTest", "Start: $line")

    private fun projects(): List<Project> = runBlocking { repository.observeProjects().first() }

    private fun project(name: String): Project? = projects().firstOrNull { it.name == name }

    private fun sha(file: File) = MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }

    /** Datei wie aus einer fremden App teilen: content:// über einen FileProvider, nur vorübergehend lesbar. */
    private fun shareUri(source: String, name: String): Pair<Uri, File> {
        val local = TestMedia.copy(source, name)
        val file = File(local.path!!)
        return FileProvider.getUriForFile(context, "${context.packageName}.testshare", file) to file
    }

    /** Video in die Mediathek legen (wie die Galerie es teilt). */
    private fun mediaStoreVideo(source: String, name: String): Uri {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, name)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= 29) {
                put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/E2E-Teilen")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
        }
        val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)!!
        resolver.openOutputStream(uri)!!.use { out -> InstrumentationRegistry.getInstrumentation().context.assets.open("media/$source").use { it.copyTo(out) } }
        if (Build.VERSION.SDK_INT >= 29) resolver.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
        return uri
    }

    private fun shareIntent(uris: List<Uri>, type: String): Intent =
        Intent(context, MainActivity::class.java).apply {
            if (uris.size == 1) {
                action = Intent.ACTION_SEND
                putExtra(Intent.EXTRA_STREAM, uris.single())
            } else {
                action = Intent.ACTION_SEND_MULTIPLE
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
            }
            this.type = type
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

    private fun asset(source: String, name: String): MediaAsset = runBlocking {
        (container.mediaServices.probe.probe(TestMedia.copy(source, name).toString()) as ProbeResult.Success).asset
    }

    private fun scrollTo(tag: String) {
        compose.onNodeWithTag("home_grid").performScrollToNode(hasTestTag(tag))
    }

    @Test
    fun newProjectDialogRenameDeleteAndPosters() {
        // Projekt mit Video (Vorschaubild aus dem ersten Clip) und ein leeres (Platzhalter)
        val video = asset("clip.mp4", "Vorschau_Strand.mp4")
        val withVideo = runBlocking {
            val p = repository.createProject("E2E Vorschau", ProjectSettings())
            var counter = 0
            repository.saveProject(p.copy(timeline = TimelineOps.appendAsset(Timeline.default(), video) { "v${counter++}" }, mediaPool = listOf(video)).revised())
            p.id
        }
        val empty = runBlocking { repository.createProject("E2E Leer", ProjectSettings()).id }
        val posterDir = File(context.filesDir, "thumbnails/projects")

        ActivityScenario.launch(MainActivity::class.java).use {
            // Vorschaubilder: Bild für das Video-Projekt, Platzhalter für das leere
            compose.waitFor(hasTestTag("home_grid"))
            scrollTo("project_card_$withVideo")
            compose.waitFor(hasTestTag("project_poster_$withVideo"), 15_000)
            scrollTo("project_card_$empty")
            compose.waitFor(hasTestTag("project_placeholder_$empty"))
            val posterFile = File(posterDir, "$withVideo.jpg")
            assertTrue("Vorschaubild gespeichert", posterFile.isFile)
            val bitmap = BitmapFactory.decodeFile(posterFile.path)
            log("Vorschaubild ${bitmap.width}×${bitmap.height}, ${posterFile.length() / 1024} KB, Quelle ${File(posterDir, "$withVideo.key").readText()}")
            assertTrue("Bild aus dem Video (nicht leer)", bitmap.width >= 320 && (0 until bitmap.width step 17).map { bitmap.getPixel(it, bitmap.height / 2) }.toSet().size > 3)
            assertTrue("kein Bild für das leere Projekt", !File(posterDir, "$empty.jpg").exists())
            // Dauerhaft: erneutes Prüfen erzeugt es nicht neu
            val stamp = posterFile.lastModified()
            runBlocking { container.projectThumbnails.ensure(repository.getProject(withVideo)!!) }
            assertEquals("unverändert wiederverwendet", stamp, posterFile.lastModified())
            compose.onNodeWithTag("home_grid").performScrollToNode(hasText("Neues Projekt"))
            TestMedia.screenshot("55_startseite_vorschaubilder")

            // Neues Projekt: Pop-up, leerer Name gesperrt, Abbrechen erstellt nichts
            val before = projects().size
            compose.onNode(hasText("Neues Projekt") and hasClickAction()).performClick()
            compose.waitFor(hasText("Neues Projekt erstellen"))
            compose.waitFor(hasText("Projektname eingeben"))
            compose.onNode(hasText("OK") and hasClickAction()).assertIsNotEnabled()
            compose.onNodeWithTag("project_name_field").performTextInput("    ")
            compose.onNode(hasText("OK") and hasClickAction()).assertIsNotEnabled()
            compose.waitFor(hasText("Der Projektname darf nicht leer sein"))
            TestMedia.screenshot("56_neues_projekt_leer")
            compose.onNodeWithText("Abbrechen").performClick()
            Thread.sleep(500)
            assertEquals("Abbrechen erstellt kein Projekt", before, projects().size)

            compose.onNode(hasText("Neues Projekt") and hasClickAction()).performClick()
            compose.onNodeWithTag("project_name_field").performTextInput("E2E Neu per Dialog")
            compose.onNode(hasText("OK") and hasClickAction()).assertIsEnabled().performClick()
            compose.waitFor(hasTestTag("timeline_tracks"), 15_000)
            val created = project("E2E Neu per Dialog")!!
            assertEquals(before + 1, projects().size)
            assertEquals(ProjectSettings().resolution, created.settings.resolution)

            // Im Editor: Bild am Abspielkopf als Vorschaubild für das Video-Projekt festlegen
            compose.onNodeWithContentDescription("Zurück").performClick()
            compose.waitFor(hasTestTag("home_grid"))
            scrollTo("project_card_$withVideo")
            compose.onNodeWithTag("project_card_$withVideo").performClick()
            compose.waitFor(hasTestTag("timeline_tracks"), 15_000)
            Thread.sleep(1_000)
            compose.toolbarTool("Vorschaubild")
            // Datei wird beim Neuerzeugen ersetzt: Lesefehler zwischendurch zählen als „noch nicht“
            compose.waitUntil(10_000) { runCatching { File(posterDir, "$withVideo.key").readText() }.getOrNull() == "custom" }
            compose.onNodeWithContentDescription("Zurück").performClick()
            compose.waitFor(hasTestTag("home_grid"))

            // Umbenennen über das Menü der Kachel
            scrollTo("project_card_${created.id}")
            compose.onNodeWithContentDescription("Optionen für E2E Neu per Dialog").performClick()
            compose.onNodeWithText("Umbenennen").performClick()
            compose.waitFor(hasText("Projekt umbenennen"))
            compose.onNodeWithTag("project_name_field").performTextReplacement("")
            compose.onNode(hasText("OK") and hasClickAction()).assertIsNotEnabled()
            compose.onNodeWithTag("project_name_field").performTextInput("E2E Umbenannt")
            compose.onNode(hasText("OK") and hasClickAction()).performClick()
            compose.waitUntil(5_000) { project("E2E Umbenannt") != null }
            compose.waitFor(hasText("E2E Umbenannt"))

            // Gewähltes Vorschaubild zurück auf automatisch
            scrollTo("project_card_$withVideo")
            compose.onNodeWithContentDescription("Optionen für E2E Vorschau").performClick()
            compose.onNodeWithText("Automatisches Vorschaubild").performClick()
            compose.waitUntil(10_000) { runCatching { File(posterDir, "$withVideo.key").readText() }.getOrNull().let { it != null && it != "custom" } }

            // Löschen über das Menü: Projekt und Vorschaubild verschwinden
            scrollTo("project_card_$empty")
            compose.onNodeWithContentDescription("Optionen für E2E Leer").performClick()
            compose.onNodeWithText("Löschen").performClick()
            compose.onNode(hasText("Löschen") and hasClickAction()).performClick()
            compose.waitUntil(5_000) { project("E2E Leer") == null }

            // „Videos importieren“ öffnet die Android-Dateiauswahl (fremde Oberfläche: nur Bildschirmfoto)
            compose.onNodeWithTag("home_grid").performScrollToNode(hasText("Videos importieren"))
            compose.onNode(hasText("Videos importieren") and hasClickAction()).performClick()
            // Quelle wählen (Galerie, Fotoauswahl, Dateien) → Dateien: Android-Dateiauswahl
            compose.waitUntil(5_000) { compose.onAllNodes(hasContentDescription("Importieren aus Dateien"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithContentDescription("Importieren aus Dateien").performClick()
            Thread.sleep(2_500)
            TestMedia.screenshot("57_dateiauswahl")
            // Die Dateiauswahl gehört einer anderen App: Zurück über die Shell statt per Instrumentation
            InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand("input keyevent KEYCODE_BACK").close()
            Thread.sleep(1_000)
        }
    }

    @Test
    fun sharedMediaGoIntoNewAndExistingProjects() {
        // 1) Mehrere Medien teilen (wie aus einer Galerie-App mit vorübergehender Freigabe) → neues Projekt
        val shared = listOf(
            shareUri("clip.mov", "Hochkant_Urlaub.mov"),
            shareUri("clip.mp4", "Strand_Urlaub.mp4"),
            shareUri("photo.jpg", "Foto_Urlaub.jpg"),
            shareUri("song.mp3", "Musik_Urlaub.mp3"),
        )
        val hashes = shared.map { sha(it.second) }
        ActivityScenario.launch<MainActivity>(shareIntent(shared.map { it.first }, "*/*")).use {
            compose.waitFor(hasText("4 Medien übernehmen"), 15_000)
            TestMedia.screenshot("58_teilen_ziel")
            compose.onNodeWithTag("import_project_name").performTextReplacement("E2E Geteilt")
            compose.onNodeWithText("Übernehmen").performClick()
            compose.waitFor(hasTestTag("timeline_tracks"), 30_000)
        }
        val project = project("E2E Geteilt")!!
        log("Geteilt: ${project.mediaPool.map { "${it.name} ${it.type} ${it.uri.take(60)}" }} · ${project.settings.summary}")
        assertEquals(listOf("Hochkant_Urlaub", "Strand_Urlaub", "Foto_Urlaub", "Musik_Urlaub"), project.mediaPool.map { it.name })
        assertEquals(listOf(MediaType.VIDEO, MediaType.VIDEO, MediaType.IMAGE, MediaType.AUDIO), project.mediaPool.map { it.type })
        assertEquals("Format vom ersten Video (hochkant)", Resolution(1080, 1920), project.settings.resolution)
        val copiesDir = File(context.filesDir, "media/imported")
        project.mediaPool.forEachIndexed { i, a ->
            assertTrue("${a.name}: ohne dauerhafte Freigabe in den App-Speicher kopiert", a.uri.startsWith("file://" + copiesDir.absolutePath))
            assertEquals("${a.name}: Kopie = Original", hashes[i], sha(File(Uri.parse(a.uri).path!!)))
            assertEquals("${a.name}: Original unverändert", hashes[i], sha(shared[i].second))
        }
        assertEquals("drei Bild-Clips auf V1", 3, project.timeline.track("V1")!!.clips.size)
        assertTrue("Ton in der Timeline", project.timeline.tracks.any { t -> t.clips.any { it.assetId == project.mediaPool[3].id } })

        // 2) Ein einzelnes Video teilen → in ein vorhandenes Projekt
        val target = runBlocking { repository.createProject("E2E Ziel", ProjectSettings()) }
        val single = shareUri("clip.mp4", "Nachtrag.mp4")
        ActivityScenario.launch<MainActivity>(shareIntent(listOf(single.first), "video/mp4")).use {
            compose.waitFor(hasText("1 Medium übernehmen"), 15_000)
            compose.onNodeWithTag("import_target_${target.id}").performClick()
            compose.onNodeWithText("Übernehmen").performClick()
            compose.waitFor(hasTestTag("timeline_tracks"), 30_000)
        }
        val updated = runBlocking { repository.getProject(target.id) }!!
        assertEquals(listOf("Nachtrag"), updated.mediaPool.map { it.name })
        assertEquals(1, updated.timeline.track("V1")!!.clips.size)

        // 3) Aus der Mediathek (Galerie) mit Leseberechtigung: der Verweis genügt, keine Kopie
        InstrumentationRegistry.getInstrumentation().uiAutomation.grantRuntimePermission(
            context.packageName,
            if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_VIDEO else Manifest.permission.READ_EXTERNAL_STORAGE,
        )
        val gallery = mediaStoreVideo("clip.mp4", "Galerie_Clip_${System.currentTimeMillis()}.mp4")
        ActivityScenario.launch<MainActivity>(shareIntent(listOf(gallery), "video/mp4")).use {
            compose.waitFor(hasText("1 Medium übernehmen"), 15_000)
            compose.onNodeWithTag("import_target_${target.id}").performClick()
            compose.onNodeWithText("Übernehmen").performClick()
            compose.waitFor(hasTestTag("timeline_tracks"), 30_000)
            TestMedia.screenshot("59_geteilt_im_editor")
        }
        val withGallery = runBlocking { repository.getProject(target.id) }!!
        val galleryAsset = withGallery.mediaPool.last()
        log("Galerie: ${galleryAsset.uri}")
        assertEquals("Mediathek-URI bleibt", gallery.toString(), galleryAsset.uri)
        assertEquals(2, withGallery.timeline.track("V1")!!.clips.size)
        context.contentResolver.delete(gallery, null, null)
    }

    // region Hilfen

    private fun ComposeTestRule.waitFor(matcher: SemanticsMatcher, timeoutMs: Long = 10_000) {
        waitUntil(timeoutMs) { onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
    }

    @Suppress("unused")
    private fun ComposeTestRule.text(tag: String): String =
        onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }.orEmpty()

    // endregion
}
