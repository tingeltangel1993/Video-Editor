package com.tingeltangel.videoeditor.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SoundEffectsTest {
    private fun effect(id: String, name: String, ms: Long = 800, category: String? = null, file: String = "$id.wav") = SoundEffect(
        id = id, name = name, fileName = file, originalName = "$name.wav", format = MediaFileFormat.WAV,
        durationUs = ms * 1000, category = category,
    )

    private val library = SfxLibrary(
        effects = listOf(
            effect("a", "Tür knallt", category = "Foley"),
            effect("b", "Whoosh schnell", category = "Übergänge", file = "b.m4a"),
            effect("c", "Applaus"),
            effect("d", "Schritte Kies", category = "Foley"),
        ),
        categories = listOf("Foley", "Übergänge"),
    )

    @Test
    fun onlyAudioFormatsAreSupported() {
        assertEquals(MediaFileFormat.WAV, SfxLibraryOps.formatOf("knall.WAV", null))
        assertEquals(MediaFileFormat.MP3, SfxLibraryOps.formatOf("a.mp3", "audio/mpeg"))
        assertEquals(MediaFileFormat.AAC, SfxLibraryOps.formatOf("b.aac", null))
        assertEquals(MediaFileFormat.AAC, SfxLibraryOps.formatOf("c.m4a", "audio/mp4"))
        // Endung fehlt: MIME-Typ entscheidet
        assertEquals(MediaFileFormat.MP3, SfxLibraryOps.formatOf("download", "audio/mpeg"))
        assertNull(SfxLibraryOps.formatOf("film.mp4", "video/mp4"))
        assertNull(SfxLibraryOps.formatOf("bild.png", "image/png"))
        assertNull(SfxLibraryOps.formatOf("klang.ogg", "audio/ogg"))
        assertNull(SfxLibraryOps.formatOf("klang.flac", null))
        assertEquals("M4A", library.effect("b")!!.formatLabel)
        assertEquals("WAV", library.effect("a")!!.formatLabel)
        assertEquals("Tür knall laut", SfxLibraryOps.displayName("/x/Tür_knall_laut.wav"))
    }

    @Test
    fun renameKeepsEverythingElse() {
        val renamed = SfxLibraryOps.rename(library, "c", "  Applaus   kurz ")
        assertEquals("Applaus kurz", renamed.effect("c")!!.name)
        assertEquals(library.effect("c")!!.fileName, renamed.effect("c")!!.fileName)
        assertEquals("leerer Name ändert nichts", library, SfxLibraryOps.rename(library, "c", "   "))
        assertEquals(SfxLibraryOps.MAX_NAME_LENGTH, SfxLibraryOps.rename(library, "c", "x".repeat(200)).effect("c")!!.name.length)
    }

    @Test
    fun categoriesAreCreatedAssignedAndRemoved() {
        var lib = SfxLibraryOps.addCategory(library, " Atmo ")
        lib = SfxLibraryOps.addCategory(lib, "foley")
        assertEquals("sortiert, ohne Duplikate", listOf("Atmo", "Foley", "Übergänge"), lib.categories)
        lib = SfxLibraryOps.setCategory(lib, "c", "atmo")
        assertEquals("vorhandene Schreibweise", "Atmo", lib.effect("c")!!.category)
        lib = SfxLibraryOps.setCategory(lib, "c", "Publikum")
        assertTrue("neue Kategorie angelegt", "Publikum" in lib.categories)
        lib = SfxLibraryOps.setCategory(lib, "c", null)
        assertNull(lib.effect("c")!!.category)
        lib = SfxLibraryOps.removeCategory(lib, "Foley")
        assertTrue("Foley" !in lib.categories)
        assertEquals("Soundeffekte bleiben", 4, lib.effects.size)
        assertNull(lib.effect("a")!!.category)
    }

    @Test
    fun searchMatchesNameCategoryAndIgnoresCaseAndUmlauts() {
        fun ids(query: String, category: String? = null) = SfxLibraryOps.search(library, query, category).map { it.id }
        assertEquals("alphabetisch", listOf("c", "d", "a", "b"), ids(""))
        assertEquals(listOf("a"), ids("tur"))
        assertEquals(listOf("a"), ids("TÜR"))
        assertEquals(listOf("d", "a"), ids("foley"))
        assertEquals(listOf("b"), ids("uebergange".replace("ue", "u")))
        assertEquals(listOf("b"), ids("whoosh m4a"))
        assertEquals("alle Wörter müssen passen", emptyList<String>(), ids("whoosh tür"))
        assertEquals(listOf("d", "a"), ids("", "Foley"))
        assertEquals(listOf("c"), ids("", SfxLibraryOps.UNCATEGORIZED))
        assertEquals(listOf("d"), ids("kies", "Foley"))
    }

    @Test
    fun placingAddsAnAudioClipAtTheFrameAndAvoidsCollisions() {
        var project = Project(id = "p", name = "P", createdAt = 0, modifiedAt = 0, settings = ProjectSettings(frameRate = FrameRate.FPS_25))
        var counter = 0
        val newId = { "n${counter++}" }
        val whoosh = library.effect("b")!!
        val uri = "file:///data/sfx/b.m4a"

        val first = SfxPlacement.add(project, whoosh, uri, "A2", 1_013_000, newId)!!
        assertEquals("A2", first.trackId)
        assertEquals("auf das nächste Bild gerundet (25 fps)", 1_000_000L, first.startUs)
        project = first.project
        val clip = project.timeline.findClip(first.clipId)!!
        assertEquals(MediaType.AUDIO, clip.type)
        assertEquals(800_000L, clip.durationUs)
        assertEquals("Tonclip wie jeder andere", "sfx-b", clip.assetId)
        val asset = project.mediaPool.single()
        assertEquals("b", asset.sfxId)
        assertEquals(uri, asset.uri)
        assertEquals(MediaType.AUDIO, asset.type)

        // Überlappung auf A2 → weicht auf A3 aus, Medienpool-Eintrag wird wiederverwendet
        val second = SfxPlacement.add(project, whoosh, uri, "A2", 1_400_000, newId)!!
        assertEquals("A3", second.trackId)
        assertEquals(1, second.project.mediaPool.size)
        project = second.project

        // Alle Audiospuren an dieser Stelle belegt → neue Spur
        for (id in listOf("A1", "A4")) project = SfxPlacement.add(project, whoosh, uri, id, 1_200_000, newId)!!.project
        val full = SfxPlacement.add(project, whoosh, uri, "A1", 1_200_000, newId)!!
        assertTrue(full.addedTrack)
        assertEquals("A5", full.trackId)
        assertNotNull(full.project.timeline.track("A5")!!.clips.singleOrNull())

        // Keine Audiospur bzw. keine Länge
        assertNull(SfxPlacement.add(project, whoosh, uri, "V1", 0, newId))
        assertNull(SfxPlacement.add(project, whoosh.copy(durationUs = 0), uri, "A1", 0, newId))
    }

    @Test
    fun lockedTracksAreSkipped() {
        var project = Project(id = "p", name = "P", createdAt = 0, modifiedAt = 0, settings = ProjectSettings())
        project = project.copy(timeline = TimelineOps.updateTrack(project.timeline, "A1") { it.copy(isLocked = true) })
        val result = SfxPlacement.add(project, library.effect("a")!!, "file:///a.wav", "A1", 0, { "x" })!!
        assertEquals("A2", result.trackId)
    }

    @Test
    fun usageFindsProjectsByEffectOrFile() {
        val base = Project(id = "p", name = "P", createdAt = 0, modifiedAt = 0, settings = ProjectSettings())
        val a = base.copy(id = "1", mediaPool = listOf(SfxPlacement.assetFor(library.effect("a")!!, "file:///a.wav")))
        val b = base.copy(id = "2", mediaPool = listOf(MediaAsset("x", "file:///a.wav", "alt", MediaType.AUDIO, 1000)))
        val c = base.copy(id = "3")
        assertEquals(listOf("1", "2"), SfxUsage.projectsUsing(listOf(a, b, c), "a", "file:///a.wav").map { it.id })
        assertEquals(setOf("file:///a.wav"), SfxUsage.referencedUris(listOf(a, b, c)))
    }
}
