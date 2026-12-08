package com.tingeltangel.videoeditor.core.data

import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.core.model.MediaType
import com.tingeltangel.videoeditor.core.model.SfxUsage
import com.tingeltangel.videoeditor.core.model.SfxPlacement
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.ProjectSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SfxRepositoryTest {
    @get:Rule
    val temp = TemporaryFolder()

    private var ids = 0
    private fun repo(dir: File) = FileSfxRepository(dir, Dispatchers.Unconfined, clock = { 1_000L }, idGenerator = { "sfx-${ids++}" }, recentGraceMs = 0)

    /** „Probe“: alles Lesbare gilt als 0,5 s Ton. */
    private val describe: suspend (String) -> MediaAsset? = { uri ->
        val file = File(uri.removePrefix("file://"))
        if (file.readBytes().first() == 'X'.code.toByte()) null
        else MediaAsset("x", uri, file.name, MediaType.AUDIO, 500_000, hasAudio = true, sampleRate = 48_000, channelCount = 2, audioCodec = "audio/raw")
    }

    private fun original(name: String, bytes: ByteArray = ByteArray(2048) { (it % 97).toByte() }): File =
        File(temp.root, "originals").apply { mkdirs() }.resolve(name).apply { writeBytes(bytes) }

    @Test
    fun importCopiesIntoTheSfxFolderAndLeavesTheOriginalUntouched() = runBlocking {
        val dir = File(temp.root, "files/sfx")
        val repository = repo(dir)
        val source = original("Tür_knall.wav")
        val before = source.readBytes()
        val modified = source.lastModified()

        val outcome = repository.import(source.name, "audio/wav", { source.inputStream() }, describe)
        val effect = (outcome as SfxImportOutcome.Imported).effect
        assertEquals("Tür knall", effect.name)
        assertEquals(500_000L, effect.durationUs)
        assertEquals(2048L, effect.fileSizeBytes)
        val copy = File(dir, effect.fileName)
        assertTrue("Kopie im SFX-Ordner", copy.isFile)
        assertArrayEquals("Kopie gleich dem Original", before, copy.readBytes())
        assertArrayEquals("Original unverändert", before, source.readBytes())
        assertEquals("Original nicht angefasst", modified, source.lastModified())
        assertTrue("Original noch da", source.exists())
        assertEquals("file://" + copy.absolutePath, repository.uriOf(effect))
        assertTrue("keine Zwischendateien", dir.listFiles()!!.none { it.name.endsWith(".part") })
    }

    @Test
    fun libraryPersistsAcrossRestarts() = runBlocking {
        val dir = File(temp.root, "sfx")
        val first = repo(dir)
        val a = (first.import("a.mp3", null, { original("a.mp3").inputStream() }, describe) as SfxImportOutcome.Imported).effect
        val b = (first.import("b.m4a", null, { original("b.m4a", ByteArray(100) { 1 }).inputStream() }, describe) as SfxImportOutcome.Imported).effect
        first.rename(a.id, "Knall")
        first.addCategory("Foley")
        first.setCategory(b.id, "Foley")

        val reopened = repo(dir).library.value
        assertEquals(listOf("Knall", "b"), reopened.effects.map { it.name })
        assertEquals(listOf("Foley"), reopened.categories)
        assertEquals("Foley", reopened.effect(b.id)!!.category)
        assertEquals("M4A", reopened.effect(b.id)!!.formatLabel)
    }

    @Test
    fun unsupportedDuplicateAndUnreadableFilesAreReported() = runBlocking {
        val dir = File(temp.root, "sfx")
        val repository = repo(dir)
        assertTrue(repository.import("musik.ogg", "audio/ogg", { original("musik.ogg").inputStream() }, describe) is SfxImportOutcome.Unsupported)
        assertTrue(repository.import("film.mp4", "video/mp4", { original("film.mp4").inputStream() }, describe) is SfxImportOutcome.Unsupported)
        assertTrue(repository.import("a.wav", null, { original("a.wav").inputStream() }, describe) is SfxImportOutcome.Imported)
        assertTrue("gleicher Name und Größe", repository.import("a.wav", null, { original("a.wav").inputStream() }, describe) is SfxImportOutcome.Duplicate)
        val broken = repository.import("kaputt.wav", null, { original("kaputt.wav", "XXXX".toByteArray()).inputStream() }, describe)
        assertTrue(broken is SfxImportOutcome.Unreadable)
        val empty = repository.import("leer.wav", null, { original("leer.wav", ByteArray(0)).inputStream() }, describe)
        assertTrue(empty is SfxImportOutcome.Unreadable)
        val failing = repository.import("weg.wav", null, { throw java.io.FileNotFoundException("weg") }, describe)
        assertTrue(failing is SfxImportOutcome.Unreadable)
        assertEquals("nur der eine gültige Import", 1, repository.library.value.effects.size)
        assertEquals("keine Reste im Ordner", 1, dir.listFiles()!!.count { it.name != "library.json" })
    }

    @Test
    fun deletingKeepsFilesThatProjectsStillUse() = runBlocking {
        val dir = File(temp.root, "sfx")
        val repository = repo(dir)
        val used = (repository.import("used.wav", null, { original("used.wav").inputStream() }, describe) as SfxImportOutcome.Imported).effect
        val unused = (repository.import("unused.wav", null, { original("unused.wav", ByteArray(10) { 5 }).inputStream() }, describe) as SfxImportOutcome.Imported).effect
        val project = SfxPlacement.add(
            Project("p", "P", 0, 0, ProjectSettings()), used, repository.uriOf(used), "A1", 0, { "c" },
        )!!.project

        repository.delete(used.id)
        repository.delete(unused.id)
        assertTrue("aus der Bibliothek entfernt", repository.library.value.effects.isEmpty())
        assertTrue("Dateien bleiben nach dem Löschen zunächst liegen", File(dir, used.fileName).isFile && File(dir, unused.fileName).isFile)

        // Aufräumen (App-Start): nur, was kein Projekt mehr verwendet
        val removed = repository.collectGarbage(SfxUsage.referencedUris(listOf(project)))
        assertEquals(1, removed)
        assertTrue("vom Projekt verwendete Datei bleibt", File(dir, used.fileName).isFile)
        assertFalse("unbenutzte Datei entfernt", File(dir, unused.fileName).exists())
        assertTrue("Projekt verweist weiter auf eine vorhandene Datei", File(project.mediaPool.single().uri.removePrefix("file://")).isFile)

        // Wird das Projekt den Soundeffekt los, verschwindet auch die Datei
        assertEquals(1, repository.collectGarbage(emptySet()))
        assertFalse(File(dir, used.fileName).exists())
        assertTrue("Inhaltsverzeichnis bleibt", File(dir, "library.json").isFile)
    }

    @Test
    fun freshFilesSurviveCleanupWhileAnImportMightRun() = runBlocking {
        val dir = File(temp.root, "sfx")
        val repository = FileSfxRepository(dir, Dispatchers.Unconfined)
        dir.mkdirs()
        File(dir, "sfx-77.wav.part").writeText("läuft gerade")
        assertEquals(0, repository.collectGarbage(emptySet()))
        assertTrue(File(dir, "sfx-77.wav.part").exists())
    }

    @Test
    fun garbageCollectionNeverTouchesLibraryFiles() = runBlocking {
        val dir = File(temp.root, "sfx")
        val repository = repo(dir)
        val effect = (repository.import("a.wav", null, { original("a.wav").inputStream() }, describe) as SfxImportOutcome.Imported).effect
        File(dir, "sfx-99.wav.part").writeText("abgebrochen")
        assertEquals(1, repository.collectGarbage(emptySet()))
        assertTrue(File(dir, effect.fileName).isFile)
        assertEquals(1, repo(dir).library.value.effects.size)
    }
}
