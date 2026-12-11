package com.tingeltangel.videoeditor.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Test

class ProjectStartTest {
    private fun video(id: String, w: Int = 1920, h: Int = 1080, fps: Float = 30f, seconds: Long = 10) =
        MediaAsset(id, "content://v/$id", id, MediaType.VIDEO, seconds * 1_000_000, width = w, height = h, frameRate = fps, hasAudio = true)

    private fun image(id: String, w: Int = 1080, h: Int = 1350) = MediaAsset(id, "content://i/$id", id, MediaType.IMAGE, 5_000_000, width = w, height = h)

    private fun audio(id: String) = MediaAsset(id, "content://a/$id", id, MediaType.AUDIO, 3_000_000, hasAudio = true)

    private val empty = Project("p", "P", 0, 0, ProjectSettings())

    @Test
    fun namesMustNotBeEmpty() {
        assertNull(ProjectNames.clean(""))
        assertNull(ProjectNames.clean("   \n\t "))
        assertEquals("Urlaub 2026", ProjectNames.clean("  Urlaub   2026 "))
        assertEquals(ProjectNames.MAX_LENGTH, ProjectNames.clean("x".repeat(100))!!.length)
    }

    @Test
    fun posterUsesTheFirstVideoClipOfTheTimeline() {
        assertNull("ohne Medien: Platzhalter", ProjectPoster.source(empty))
        var counter = 0
        val ids = { "c${counter++}" }
        val a = video("a")
        val b = video("b")
        var t = TimelineOps.appendAsset(Timeline.default(), a, ids)
        t = TimelineOps.appendAsset(t, b, ids)
        val project = empty.copy(timeline = t, mediaPool = listOf(a, b))
        val source = ProjectPoster.source(project)!!
        assertEquals("a", source.asset.id)
        assertEquals("1 s hinter dem Anfang", 1_000_000L, source.sourceUs)

        // Getrimmter Anfang: Bild aus dem sichtbaren Teil
        val trimmed = project.copy(timeline = TimelineOps.updateTrack(t, "V1") { track ->
            track.copy(clips = track.clips.map { if (it.assetId == "a") it.copy(sourceInUs = 4_000_000, durationUs = 1_500_000) else it })
        })
        assertEquals(4_500_000L, ProjectPoster.source(trimmed)!!.sourceUs)
        assertTrue("Schlüssel ändert sich mit dem Bild", source.key != ProjectPoster.source(trimmed)!!.key)
    }

    @Test
    fun posterFallsBackToImagesAndThePool() {
        val photo = image("foto")
        var t = TimelineOps.appendAsset(Timeline.default(), photo) { "x" }
        assertEquals("foto", ProjectPoster.source(empty.copy(timeline = t, mediaPool = listOf(photo)))!!.asset.id)
        val v = video("nur-im-pool")
        assertEquals("nur-im-pool", ProjectPoster.source(empty.copy(mediaPool = listOf(audio("ton"), v)))!!.asset.id)
        assertNull("nur Audio: Platzhalter", ProjectPoster.source(empty.copy(mediaPool = listOf(audio("ton")))))
        // Ausgeblendete Spur zählt nicht
        t = TimelineOps.updateTrack(t, "V1") { it.copy(isVisible = false) }
        assertEquals("aus dem Pool", "foto", ProjectPoster.source(empty.copy(timeline = t, mediaPool = listOf(photo)))!!.asset.id)
    }

    @Test
    fun newProjectsFollowTheFirstVideo() {
        assertEquals(Resolution(1080, 1920), ImportedProjectSettings.forMedia(listOf(audio("x"), video("hoch", 1080, 1920))).resolution)
        assertEquals(Resolution(1920, 1080), ImportedProjectSettings.forMedia(listOf(video("quer", 3840, 2160))).resolution)
        assertEquals(Resolution(1080, 1080), ImportedProjectSettings.forMedia(listOf(video("q", 1080, 1080))).resolution)
        assertEquals(FrameRate.FPS_25, ImportedProjectSettings.forMedia(listOf(video("pal", fps = 25f))).frameRate)
        assertEquals(FrameRate.FPS_29_97, ImportedProjectSettings.forMedia(listOf(video("ntsc", fps = 29.97f))).frameRate)
        assertEquals(FrameRate.FPS_60, ImportedProjectSettings.forMedia(listOf(video("hfr", fps = 59.94f))).frameRate)
        assertEquals("Bild ohne Video: Format des Bilds, 30 fps", Resolution(1080, 1920), ImportedProjectSettings.forMedia(listOf(image("i"))).resolution)
        assertEquals(ProjectSettings(), ImportedProjectSettings.forMedia(listOf(audio("a"))))
    }

    @Test
    fun copyNamesCountUpAndStayWithinTheLimit() {
        assertEquals("Urlaub (Kopie)", ProjectNames.copyName("Urlaub", listOf("Urlaub")))
        assertEquals("Urlaub (Kopie 2)", ProjectNames.copyName("Urlaub", listOf("Urlaub", "Urlaub (Kopie)")))
        assertEquals("Urlaub (Kopie 3)", ProjectNames.copyName("Urlaub", listOf("Urlaub", "urlaub (kopie)", "Urlaub (Kopie 2)")))
        // Kopie einer Kopie zählt weiter statt „(Kopie) (Kopie)“
        assertEquals("Urlaub (Kopie 2)", ProjectNames.copyName("Urlaub (Kopie)", listOf("Urlaub", "Urlaub (Kopie)")))
        assertEquals("Urlaub (Kopie 4)", ProjectNames.copyName("Urlaub (Kopie 3)", listOf("Urlaub", "Urlaub (Kopie)", "Urlaub (Kopie 2)", "Urlaub (Kopie 3)")))
        // Lücke: die erste freie Nummer
        assertEquals("Urlaub (Kopie)", ProjectNames.copyName("Urlaub", listOf("Urlaub", "Urlaub (Kopie 2)")))
        // Langer Name: gekürzt, Zusatz bleibt sichtbar
        val long = "A".repeat(60)
        val copy = ProjectNames.copyName(long, listOf(long))
        assertEquals(ProjectNames.MAX_LENGTH, copy.length)
        assertTrue(copy.endsWith(" (Kopie)"))
        assertEquals("Projekt (Kopie)", ProjectNames.copyName("   ", emptyList()))
    }
}
