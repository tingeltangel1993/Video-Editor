package com.tingeltangel.videoeditor.core.data

import com.tingeltangel.videoeditor.core.model.FrameRate
import com.tingeltangel.videoeditor.core.model.ProjectSettings
import com.tingeltangel.videoeditor.core.model.Resolution
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FileProjectRepositoryTest {

    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun createSaveReloadAndDelete() = runBlocking {
        val dir = folder.newFolder("projects")
        var time = 1_000L
        val repo = FileProjectRepository(dir, clock = { time })

        val settings = ProjectSettings(resolution = Resolution(1080, 1920), frameRate = FrameRate.FPS_25)
        val first = repo.createProject("  Urlaub  ", settings)
        time = 2_000L
        val second = repo.createProject("", ProjectSettings())

        assertEquals("Urlaub", first.name)
        assertEquals("Unbenanntes Projekt", second.name)
        assertEquals(listOf(second.id, first.id), repo.observeProjects().first().map { it.id })

        repo.saveProject(first.copy(name = "Urlaub 2026", modifiedAt = 3_000L))

        val reloaded = FileProjectRepository(dir)
        val project = reloaded.getProject(first.id)!!
        assertEquals("Urlaub 2026", project.name)
        assertEquals(settings, project.settings)
        assertEquals(first.id, reloaded.observeProjects().first().first().id)

        reloaded.deleteProject(first.id)
        assertNull(FileProjectRepository(dir).getProject(first.id))
    }

    @Test
    fun everySaveKeepsTheProjectReadableAndABackupOfThePreviousState() = runBlocking {
        val dir = folder.newFolder("safe")
        val repo = FileProjectRepository(dir)
        val project = repo.createProject("Sicher", ProjectSettings())
        repo.saveProject(project.copy(name = "Stand 2").revised())
        repo.saveProject(project.copy(name = "Stand 3").revised())
        val main = java.io.File(dir, "${project.id}.vep.json")
        val backup = java.io.File(dir, "${project.id}.vep.json.bak")
        assertTrue(main.readText().contains("Stand 3"))
        assertTrue("Sicherung = vorheriger Stand", backup.readText().contains("Stand 2"))
        assertFalse("keine temporäre Datei übrig", java.io.File(dir, "${project.id}.vep.json.tmp").exists())
        assertTrue(repo.recoveredFromBackup().isEmpty())

        // Beschädigte Projektdatei (z. B. Absturz mitten im Schreiben ohne sicheres Schreiben): Sicherung wird geladen
        main.writeText("{\"id\":\"${project.id}\",\"name\":\"kaput")
        val afterCrash = FileProjectRepository(dir)
        assertEquals("Stand 2", afterCrash.getProject(project.id)!!.name)
        assertEquals(setOf(project.id), afterCrash.recoveredFromBackup())

        // Projektdatei fehlt ganz, nur die Sicherung ist da
        main.delete()
        assertEquals("Stand 2", FileProjectRepository(dir).getProject(project.id)!!.name)

        // Weiterarbeiten: der nächste Speichervorgang stellt eine gültige Projektdatei her
        afterCrash.saveProject(project.copy(name = "Stand 4").revised())
        assertEquals("Stand 4", FileProjectRepository(dir).getProject(project.id)!!.name)

        // Löschen entfernt auch die Sicherung
        afterCrash.deleteProject(project.id)
        assertFalse(backup.exists())
        assertNull(FileProjectRepository(dir).getProject(project.id))
    }

    @Test
    fun textsSubtitlesAndTheirStylesRoundTrip() = runBlocking {
        val dir = folder.newFolder("text")
        val repo = FileProjectRepository(dir)
        val base = repo.createProject("Text", ProjectSettings())
        var n = 0
        val style = com.tingeltangel.videoeditor.core.model.TextStyle(fontId = "user:Meine.ttf", italic = true, underline = true, outlineWidth = 3f, shadow = true, letterSpacing = 0.1f, lineSpacing = 1.4f)
        var (t, textId) = com.tingeltangel.videoeditor.core.model.TextEdits.addText(base.timeline, "Gespeichert", 500_000, style) { "c${n++}" }
        t = com.tingeltangel.videoeditor.core.model.TextEdits.setAnimation(t, setOf(textId), true, com.tingeltangel.videoeditor.core.model.TextAnimation.TYPEWRITER, 800_000)!!
        t = com.tingeltangel.videoeditor.core.model.KeyframeEdits.setKey(t, textId, com.tingeltangel.videoeditor.core.model.AnimTarget.SCALE, 0, 1.5f)!!
        t = com.tingeltangel.videoeditor.core.model.SubtitleEdits.addSegments(
            t, listOf(com.tingeltangel.videoeditor.core.model.SubtitleEdits.Segment(0, 1_000_000, "Hallo")),
        ) { "c${n++}" }!!.first
        val project = base.copy(
            timeline = t.copy(subtitleStyle = com.tingeltangel.videoeditor.core.model.SubtitleStyle(positionY = -0.2f)),
        ).revised()
        repo.saveProject(project)
        val loaded = FileProjectRepository(dir).getProject(project.id)!!
        assertEquals(project.timeline, loaded.timeline)
        assertEquals(-0.2f, loaded.timeline.subtitleStyle.positionY, 0f)
        assertEquals("user:Meine.ttf", loaded.timeline.findClip(textId)!!.text!!.style.fontId)
    }

    @Test
    fun masksStrokesAndMaskKeyframesRoundTrip() = runBlocking {
        val dir = folder.newFolder("masks")
        val repo = FileProjectRepository(dir)
        val base = repo.createProject("Masken", ProjectSettings())
        val video = com.tingeltangel.videoeditor.core.model.MediaAsset(
            "v", "content://media/external/video/media/9", "Clip", com.tingeltangel.videoeditor.core.model.MediaType.VIDEO, 4_000_000,
            width = 1080, height = 1920,
        )
        var t = com.tingeltangel.videoeditor.core.model.TimelineOps.appendAsset(base.timeline, video) { "c1" }
        val clipId = t.track("V1")!!.clips.first().id
        val edits = com.tingeltangel.videoeditor.core.model.MaskEdits
        t = edits.add(t, clipId, edits.create(com.tingeltangel.videoeditor.core.model.MaskShape.RECTANGLE, "m1", 0.5625f, emptyList()))!!
        t = edits.edit(t, clipId, "m1", 0) { m -> m.copy(skewX = 0.2f, feather = 0.1f, points = m.points.mapIndexed { i, p -> if (i == 3) p.copy(x = -0.8f) else p }) }!!
        t = edits.update(t, clipId, "m1") { it.copy(hardness = 0.6f, inverted = true, opacity = 0.8f) }!!
        t = edits.add(t, clipId, edits.create(com.tingeltangel.videoeditor.core.model.MaskShape.FREEHAND, "m2", 0.5625f, emptyList()).copy(mode = com.tingeltangel.videoeditor.core.model.MaskMode.SUBTRACT))!!
        t = edits.addStroke(t, clipId, "m2", 0, listOf(0f, 0f, 0.1f, 0.05f), 0.04f, erase = false)!!
        t = edits.addStroke(t, clipId, "m2", 0, listOf(0.05f, 0.02f), 0.01f, erase = true)!!
        val shape = com.tingeltangel.videoeditor.core.model.AnimTarget.mask(com.tingeltangel.videoeditor.core.model.AnimProperty.MASK_SHAPE, "m1")
        t = com.tingeltangel.videoeditor.core.model.KeyframeEdits.addAt(t, clipId, shape, 0)!!
        t = com.tingeltangel.videoeditor.core.model.KeyframeEdits.setKey(t, clipId, com.tingeltangel.videoeditor.core.model.AnimTarget.mask(com.tingeltangel.videoeditor.core.model.AnimProperty.MASK_POSITION, "m1"), 1_000_000, 0.1f, -0.2f)!!
        val project = base.copy(timeline = t, mediaPool = listOf(video)).revised()
        repo.saveProject(project)
        val loaded = FileProjectRepository(dir).getProject(project.id)!!
        assertEquals(project.timeline, loaded.timeline)
        val clip = loaded.timeline.findClip(clipId)!!
        assertEquals(2, clip.look.masks.size)
        assertEquals(-0.8f, clip.look.masks[0].points[3].x, 0f)
        assertEquals(2, clip.look.masks[1].strokes.size)
        assertEquals(8, clip.keyframes.getValue(shape.key).single().points!!.size)
    }

    @Test
    fun theWholeProjectStateRoundTrips() = runBlocking {
        val dir = folder.newFolder("full")
        val repo = FileProjectRepository(dir)
        val base = repo.createProject("Komplett", ProjectSettings(frameRate = FrameRate.FPS_25))
        val video = com.tingeltangel.videoeditor.core.model.MediaAsset(
            "v", "content://media/external/video/media/7", "Strand", com.tingeltangel.videoeditor.core.model.MediaType.VIDEO, 5_000_000,
            width = 1920, height = 1080, hasAudio = true,
        )
        var t = com.tingeltangel.videoeditor.core.model.TimelineOps.appendAsset(base.timeline, video) { "c" + java.util.UUID.randomUUID() }
        val clip = t.track("V1")!!.clips.first()
        val look = com.tingeltangel.videoeditor.core.model.ClipLook(
            adjust = com.tingeltangel.videoeditor.core.model.ColorAdjustments().with(com.tingeltangel.videoeditor.core.model.ColorParam.CONTRAST, 25f),
            lut = com.tingeltangel.videoeditor.core.model.LutSelection("builtin:teal-orange", "Teal & Orange", 0.7f),
            effects = listOf(com.tingeltangel.videoeditor.core.model.VideoEffect("g", com.tingeltangel.videoeditor.core.model.VideoEffectType.GLOW)),
        )
        t = com.tingeltangel.videoeditor.core.model.TimelineOps.updateTrack(t, "V1") { tr ->
            tr.copy(clips = tr.clips.map {
                it.copy(
                    look = look,
                    transitionIn = com.tingeltangel.videoeditor.core.model.Transition(com.tingeltangel.videoeditor.core.model.TransitionType.FADE_IN, 400_000),
                    keyframes = mapOf("scale" to listOf(com.tingeltangel.videoeditor.core.model.Keyframe(0, 0.5f), com.tingeltangel.videoeditor.core.model.Keyframe(1_000_000, 1f))),
                )
            })
        }
        t = com.tingeltangel.videoeditor.core.model.TimelineOps.updateTrack(t, "A1") { it.copy(volume = 0.6f, pan = -0.3f, isMuted = true) }
        val full = base.copy(
            timeline = t, mediaPool = listOf(video),
            view = com.tingeltangel.videoeditor.core.model.ProjectView(playheadUs = 2_400_000, pixelsPerSecond = 180f, scrollUs = 1_000_000, snapping = false, selectedClipIds = listOf(clip.id)),
        ).revised()
        repo.saveProject(full)
        val loaded = FileProjectRepository(dir).getProject(base.id)!!
        assertEquals(full, loaded)
        assertEquals("Mediendateien als Verweis, nicht kopiert", "content://media/external/video/media/7", loaded.mediaPool.single().uri)
        assertTrue(dir.listFiles()!!.all { it.length() < 64_000 })
    }
}
