package com.tingeltangel.videoeditor

import android.util.Log
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tingeltangel.videoeditor.core.data.FileSfxRepository
import com.tingeltangel.videoeditor.core.data.SfxImportOutcome
import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.core.model.MediaType
import com.tingeltangel.videoeditor.core.model.ProjectSettings
import com.tingeltangel.videoeditor.core.model.SfxUsage
import com.tingeltangel.videoeditor.core.model.SoundEffect
import com.tingeltangel.videoeditor.core.model.Timeline
import com.tingeltangel.videoeditor.core.model.TimelineOps
import com.tingeltangel.videoeditor.engine.api.ProbeResult
import com.tingeltangel.videoeditor.feature.editor.timeline.TimelineMappingKey
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.MessageDigest

/**
 * SFX-Bibliothek in der echten App: Import von WAV, MP3, AAC und M4A (Kopie im App-Speicher,
 * Original unverändert), dauerhafte Speicherung, Umbenennen, Kategorien, Suche, Anhören/Pause,
 * Wellenformen, Löschen; im Editor „Zur Timeline hinzufügen“ und Ziehen auf eine Audiospur,
 * Bearbeiten wie ein normaler Audioclip, Löschen eines verwendeten Soundeffekts ohne Schaden
 * für das Projekt und Verfügbarkeit in einem weiteren Projekt.
 */
@RunWith(AndroidJUnit4::class)
class SfxLibraryUiTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val container get() = (TestMedia.targetContext.applicationContext as VideoEditorApplication).container
    private val sfx get() = container.sfxRepository

    private fun log(line: String) = Log.i("DeviceTest", "SFX: $line")

    private fun sha(file: File) = MessageDigest.getInstance("SHA-256").digest(file.readBytes())

    private fun asset(source: String, name: String): MediaAsset = runBlocking {
        (container.mediaServices.probe.probe(TestMedia.copy(source, name).toString()) as ProbeResult.Success).asset
    }

    private fun effect(name: String): SoundEffect = sfx.library.value.effects.first { it.name == name }

    private fun project(name: String, withVideo: Boolean): String = runBlocking {
        val repository = container.projectRepository
        val created = repository.createProject(name, ProjectSettings())
        if (withVideo) {
            val video = asset("clip.mp4", "SfxStrand.mp4")
            var counter = 0
            val t = TimelineOps.appendAsset(Timeline.default(), video) { "s${counter++}" }
            repository.saveProject(created.copy(timeline = t, mediaPool = listOf(video)).revised())
        }
        created.id
    }

    private fun stored(id: String) = runBlocking { container.projectRepository.getProject(id) }!!

    @Test
    fun importManageAndUseSoundEffectsAcrossProjects() {
        // Ausgangslage: leere Bibliothek
        runBlocking { sfx.library.value.effects.forEach { sfx.delete(it.id) } }

        // 1) Import mehrerer Dateien gleichzeitig (wie aus dem Dateimanager)
        val originals = listOf(
            TestMedia.copy("tone.wav", "Ton_lang.wav"),
            TestMedia.copy("song.mp3", "Musik_Stinger.mp3"),
            TestMedia.copy("voice.aac", "Stimme_Hallo.aac"),
            TestMedia.copy("sfx_whoosh.m4a", "Whoosh_schnell.m4a"),
            TestMedia.garbage("Rauschen.ogg"),
            TestMedia.garbage("Kaputt.wav"),
        )
        val files = originals.map { File(it.path!!) }
        val hashes = files.map { sha(it) }
        val modified = files.map { it.lastModified() }
        val outcomes = runBlocking { container.sfxImporter.import(originals.map { it.toString() }) { _, _ -> } }
        log("Import: ${outcomes.joinToString { "${it.fileName}=${it.javaClass.simpleName}" }}")
        assertEquals(listOf("Imported", "Imported", "Imported", "Imported", "Unsupported", "Unreadable"), outcomes.map { it.javaClass.simpleName })
        val imported = outcomes.filterIsInstance<SfxImportOutcome.Imported>().map { it.effect }
        assertEquals(listOf("WAV", "MP3", "AAC", "M4A"), imported.map { it.formatLabel })
        imported.forEach { e -> assertTrue("${e.name}: Dauer gelesen (${e.durationUs})", e.durationUs > 200_000) }

        // Kopien im SFX-Ordner, Originale unverändert
        val dir = File(TestMedia.targetContext.filesDir, "sfx")
        imported.forEachIndexed { i, e ->
            val copy = File(dir, e.fileName)
            assertTrue("Kopie ${e.fileName}", copy.isFile)
            assertArrayEquals("Kopie = Original (${e.name})", hashes[i], sha(copy))
            assertTrue("Original ${files[i].name} noch da", files[i].isFile)
            assertArrayEquals("Original ${files[i].name} unverändert", hashes[i], sha(files[i]))
            assertEquals("Original nicht angefasst", modified[i], files[i].lastModified())
        }
        assertTrue("Originale liegen außerhalb des SFX-Ordners", files.none { it.parentFile == dir })
        // Dauerhaft: eine neue Instanz (wie nach einem App-Neustart) liest dieselbe Bibliothek
        assertEquals(4, FileSfxRepository(dir).library.value.effects.size)
        // Doppelter Import wird erkannt
        val again = runBlocking { container.sfxImporter.import(listOf(originals[0].toString())) { _, _ -> } }
        assertTrue(again.single() is SfxImportOutcome.Duplicate)

        val editorProject = project("E2E SFX", withVideo = true)
        val laterProject = project("E2E SFX später", withVideo = false)

        ActivityScenario.launch(MainActivity::class.java).use {
            // 2) Bibliothek über die Startseite
            compose.waitFor(hasText("SFX-Bibliothek"))
            compose.onNodeWithText("SFX-Bibliothek").performClick()
            compose.waitFor(hasTestTag("sfx_list"))
            imported.forEach { e -> compose.waitFor(hasTestTag("sfx_row_${e.id}")) }
            // Wellenformen werden aus dem Ton berechnet
            imported.forEach { e -> compose.waitFor(hasTestTag("sfx_wave_${e.id}") and hasStateDescription("Wellenform geladen"), 15_000) }
            TestMedia.screenshot("50_sfx_bibliothek")

            // Suchen
            compose.onNodeWithTag("sfx_search").performTextInput("whoosh")
            compose.waitUntil(5_000) { !compose.exists(hasTestTag("sfx_row_${imported[0].id}")) }
            assertTrue(compose.exists(hasTestTag("sfx_row_${imported[3].id}")))
            compose.onNodeWithContentDescription("Suche leeren").performClick()
            compose.waitFor(hasTestTag("sfx_row_${imported[0].id}"))

            // Kategorie erstellen und zuweisen, danach filtern
            compose.onNodeWithContentDescription("Kategorie erstellen").performClick()
            compose.onNodeWithTag("sfx_text_field").performTextInput("Übergänge")
            compose.onNodeWithText("Erstellen").performClick()
            compose.waitUntil(5_000) { "Übergänge" in sfx.library.value.categories }
            compose.onNodeWithContentDescription("Aktionen für Whoosh schnell").performClick()
            compose.onNodeWithText("Kategorie …").performClick()
            compose.onNodeWithTag("sfx_category_option_Übergänge", useUnmergedTree = true).performClick()
            compose.waitUntil(5_000) { effect("Whoosh schnell").category == "Übergänge" }
            compose.onNode(hasText("Übergänge") and hasClickAction()).performClick()
            compose.waitUntil(5_000) { !compose.exists(hasTestTag("sfx_row_${imported[0].id}")) }
            assertTrue(compose.exists(hasTestTag("sfx_row_${imported[3].id}")))
            compose.onNode(hasText("Alle") and hasClickAction()).performClick()

            // Umbenennen
            compose.onNodeWithContentDescription("Aktionen für Musik Stinger").performClick()
            compose.onNodeWithText("Umbenennen").performClick()
            compose.onNodeWithTag("sfx_text_field").performTextReplacement("Stinger kurz")
            compose.onNode(hasText("Umbenennen") and hasClickAction()).performClick()
            compose.waitUntil(5_000) { sfx.library.value.effects.any { it.name == "Stinger kurz" } }

            // Anhören und pausieren
            // (sofort pausieren – der Ton ist nur 3 s lang; danach für das Bildschirmfoto erneut abspielen)
            // Auf einem ausgelasteten Emulator kann der kurze Ton schon zu Ende sein, bevor „Pause“
            // getippt wird – dann erneut abspielen
            var paused = false
            for (attempt in 0 until 4) {
                compose.onNodeWithContentDescription("Ton lang anhören").performClick()
                // Während des Abspielens wird die Oberfläche laufend neu gezeichnet; wird „pausieren“
                // nicht rechtzeitig gesehen (Ton schon zu Ende), nächster Versuch statt Abbruch
                val seen = runCatching { compose.waitFor(hasContentDescription("Ton lang pausieren"), 6_000) }.isSuccess
                paused = seen && runCatching { compose.onNodeWithContentDescription("Ton lang pausieren").performClick() }.isSuccess
                if (paused) break
                runCatching { compose.waitFor(hasContentDescription("Ton lang anhören"), 10_000) }
            }
            assertTrue("pausiert", paused)
            compose.waitFor(hasContentDescription("Ton lang anhören"))
            compose.onNodeWithContentDescription("Ton lang anhören").performClick()
            // Nur fürs Bildschirmfoto: der Rest des Tons kann schon vorbei sein
            runCatching { compose.waitFor(hasContentDescription("Ton lang pausieren"), 3_000) }
            TestMedia.screenshot("51_sfx_anhoeren")

            // Unbenutzten Soundeffekt löschen
            val voice = effect("Stimme Hallo")
            compose.onNodeWithContentDescription("Aktionen für Stimme Hallo").performClick()
            compose.onNodeWithText("Löschen").performClick()
            compose.waitUntil(5_000) { compose.text("sfx_delete_text").startsWith("Der Soundeffekt wird") }
            compose.onNode(hasText("Löschen") and hasClickAction()).performClick()
            compose.waitUntil(5_000) { sfx.library.value.effect(voice.id) == null }
            compose.onNodeWithContentDescription("Zurück").performClick()

            // 3) Im Editor: Audio → SFX, antippen → „Zur Timeline hinzufügen“ auf A2
            compose.waitFor(hasText("E2E SFX"))
            compose.onNodeWithText("E2E SFX").performClick()
            compose.waitFor(hasTestTag("timeline_tracks"), 20_000)
            Thread.sleep(800)
            compose.onNode(hasText("Audio") and hasClickAction()).performClick()
            compose.onNodeWithContentDescription("Audio SFX").performClick()
            compose.waitFor(hasTestTag("sfx_panel"))
            val whoosh = effect("Whoosh schnell")
            compose.onNodeWithContentDescription("Soundeffekt Whoosh schnell").performClick()
            compose.waitFor(hasText("Zur Timeline hinzufügen"))
            compose.onNodeWithContentDescription("Spur A2").performClick()
            compose.onNodeWithText("Hinzufügen").performClick()
            compose.waitUntil(5_000) { stored(editorProject).timeline.track("A2")!!.clips.any { it.assetId == SfxUsage.assetId(whoosh.id) } }
            val added = stored(editorProject)
            val pooled = added.mediaPool.single { it.sfxId == whoosh.id }
            assertEquals(MediaType.AUDIO, pooled.type)
            assertTrue("Projekt verweist auf die Kopie im SFX-Ordner", pooled.uri == sfx.uriOf(whoosh))
            log("Hinzugefügt: ${added.timeline.track("A2")!!.clips.map { "${it.name}@${it.startUs}+${it.durationUs}" }}")
            TestMedia.screenshot("52_sfx_editor")

            // 4) Ziehen: „Ton lang“ lange drücken und auf eine sichtbare Audiospur bei 3,5 s ziehen
            val tone = effect("Ton lang")
            val tracks = compose.bounds("timeline_tracks")
            val lane = listOf("A1", "A2", "A3", "A4").first { id ->
                compose.exists(hasTestTag("track_header_$id")) && compose.bounds("track_header_$id").let { it.top >= tracks.top && it.bottom <= tracks.bottom + 2f }
            }
            val laneBounds = compose.bounds("track_header_$lane")
            val (scrollX, pps) = compose.onNodeWithTag("timeline_tracks").fetchSemanticsNode().config[TimelineMappingKey]
            val target = Offset(tracks.left + (3.5 * pps - scrollX).toFloat(), laneBounds.center.y)
            val row = compose.onNodeWithContentDescription("Soundeffekt Ton lang", useUnmergedTree = false).fetchSemanticsNode().boundsInRoot
            val start = Offset(row.width * 0.35f, row.height / 2f)
            val end = target - row.topLeft
            compose.onNodeWithContentDescription("Soundeffekt Ton lang").performTouchInput {
                down(start)
                advanceEventTime(900)
                moveTo(start + Offset(0f, -4f))
                for (i in 1..12) {
                    advanceEventTime(30)
                    moveTo(start + (end - start) * (i / 12f))
                }
                advanceEventTime(100)
                moveTo(end)
            }
            compose.waitFor(hasTestTag("sfx_drag_ghost"))
            Thread.sleep(300)
            TestMedia.screenshot("53_sfx_ziehen")
            compose.onNodeWithContentDescription("Soundeffekt Ton lang").performTouchInput { up() }
            compose.waitUntil(5_000) { stored(editorProject).timeline.tracks.any { t -> t.clips.any { it.assetId == SfxUsage.assetId(tone.id) } } }
            val dropped = stored(editorProject).timeline.tracks.first { t -> t.clips.any { it.assetId == SfxUsage.assetId(tone.id) } }
            val droppedClip = dropped.clips.first { it.assetId == SfxUsage.assetId(tone.id) }
            log("Gezogen auf $lane → ${dropped.id} bei ${droppedClip.startUs} µs")
            assertEquals("auf der Zielspur", lane, dropped.id)
            assertTrue("bei etwa 3,5 s (${droppedClip.startUs})", kotlin.math.abs(droppedClip.startUs - 3_500_000) < 400_000)

            // 5) Wie ein normaler Audioclip: ausgewählt, löschen und rückgängig, Lautstärke im Clip-Reiter
            compose.waitFor(hasText("1 Clip"))
            compose.onNodeWithContentDescription("Audio Clip").performClick()
            compose.waitFor(hasText("Ton lang"))
            compose.onNode(hasText("Schnitt") and hasClickAction()).performClick()
            compose.onNode(hasText("Löschen") and hasClickAction()).performClick()
            compose.waitUntil(5_000) { stored(editorProject).timeline.findClip(droppedClip.id) == null }
            compose.onNodeWithContentDescription("Rückgängig").performClick()
            compose.waitUntil(5_000) { stored(editorProject).timeline.findClip(droppedClip.id) != null }
            compose.onNodeWithContentDescription("Zurück").performClick()

            // 6) Verwendeten Soundeffekt löschen: Projekt behält die Datei
            compose.waitFor(hasText("SFX-Bibliothek"))
            compose.onNodeWithText("SFX-Bibliothek").performClick()
            compose.waitFor(hasTestTag("sfx_list"))
            compose.onNodeWithContentDescription("Aktionen für Whoosh schnell").performClick()
            compose.onNodeWithText("Löschen").performClick()
            compose.waitUntil(5_000) { compose.text("sfx_delete_text").startsWith("Wird in einem Projekt verwendet") }
            assertTrue(compose.text("sfx_delete_text").contains("E2E SFX"))
            TestMedia.screenshot("54_sfx_loeschen_verwendet")
            compose.onNode(hasText("Löschen") and hasClickAction()).performClick()
            compose.waitUntil(5_000) { sfx.library.value.effect(whoosh.id) == null }
            val file = File(pooled.uri.removePrefix("file://"))
            assertTrue("Datei bleibt für das Projekt erhalten", file.isFile)
            val probe = runBlocking { container.mediaServices.probe.probe(pooled.uri) }
            assertTrue("Projekt-Audio weiter lesbar: $probe", probe is ProbeResult.Success)
            // Aufräumen wie beim App-Start: verwendete Datei bleibt, gelöschte unbenutzte verschwindet
            val referenced = runBlocking { SfxUsage.referencedUris(container.projectRepository.observeProjects().first()) }
            // (eigene Instanz ohne Schonfrist – die Dateien dieses Tests sind erst wenige Minuten alt)
            runBlocking { FileSfxRepository(dir, recentGraceMs = 0).collectGarbage(referenced) }
            assertTrue("verwendete Datei übersteht das Aufräumen", file.isFile)
            assertTrue("gelöschte, unbenutzte Datei entfernt", !File(dir, voice.fileName).exists())
            compose.onNodeWithContentDescription("Zurück").performClick()

            // 7) Projektübergreifend: ein anderes Projekt sieht dieselbe Bibliothek
            compose.waitFor(hasText("E2E SFX später"))
            compose.onNodeWithText("E2E SFX später").performClick()
            compose.waitFor(hasTestTag("timeline_tracks"), 20_000)
            compose.onNode(hasText("Audio") and hasClickAction()).performClick()
            compose.onNodeWithContentDescription("Audio SFX").performClick()
            compose.waitFor(hasContentDescription("Soundeffekt Stinger kurz"))
            assertTrue(compose.exists(hasContentDescription("Soundeffekt Ton lang")))
            compose.onNodeWithContentDescription("Soundeffekt Stinger kurz").performClick()
            compose.onNodeWithText("Hinzufügen").performClick()
            compose.waitUntil(5_000) { stored(laterProject).mediaPool.any { it.sfxId == effect("Stinger kurz").id } }
            log("Zweites Projekt: ${stored(laterProject).timeline.tracks.filter { it.clips.isNotEmpty() }.map { t -> "${t.id}=${t.clips.map { it.name }}" }}")
        }
    }

    // region Hilfen

    private fun ComposeTestRule.bounds(tag: String) =
        onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    private fun ComposeTestRule.text(tag: String): String =
        onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode()
            .config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }.orEmpty()

    private fun ComposeTestRule.exists(matcher: SemanticsMatcher) =
        onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun ComposeTestRule.waitFor(matcher: SemanticsMatcher, timeoutMs: Long = 10_000) {
        waitUntil(timeoutMs) { onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
    }

    // endregion
}
