package com.tingeltangel.videoeditor.core.data

import com.tingeltangel.videoeditor.core.model.AudioEffect
import com.tingeltangel.videoeditor.core.model.ClipLook
import com.tingeltangel.videoeditor.core.model.ColorAdjustments
import com.tingeltangel.videoeditor.core.model.ColorParam
import com.tingeltangel.videoeditor.core.model.FrameRate
import com.tingeltangel.videoeditor.core.model.Keyframe
import com.tingeltangel.videoeditor.core.model.LutSelection
import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.core.model.MediaType
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.ProjectSettings
import com.tingeltangel.videoeditor.core.model.ProjectView
import com.tingeltangel.videoeditor.core.model.SpeedEdits
import com.tingeltangel.videoeditor.core.model.TimelineOps
import com.tingeltangel.videoeditor.core.model.Transition
import com.tingeltangel.videoeditor.core.model.TransitionType
import com.tingeltangel.videoeditor.core.model.VideoEffect
import com.tingeltangel.videoeditor.core.model.VideoEffectType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ProjectDuplicatorTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val video = MediaAsset("v", "content://media/external/video/media/7", "Strand", MediaType.VIDEO, 5_000_000, width = 1920, height = 1080, hasAudio = true)
    private val music = MediaAsset("m", "file:///data/user/0/app/files/imported/musik.mp3", "Musik", MediaType.AUDIO, 8_000_000)

    /** Projekt mit Spuren, Clips, Tempo, Look/LUT, Effekten, Übergang, Keyframes, Audioeffekten, Ansicht. */
    private suspend fun richProject(repo: ProjectRepository, name: String = "Urlaub"): Project {
        val base = repo.createProject(name, ProjectSettings(frameRate = FrameRate.FPS_25))
        var n = 0
        var t = TimelineOps.appendAsset(base.timeline, video) { "c${n++}" }
        t = TimelineOps.appendAsset(t, video) { "c${n++}" }
        val first = t.track("V1")!!.clips.first()
        t = SpeedEdits.setSpeed(t, setOf(first.id) + t.tracks.flatMap { it.clips }.filter { it.linkId == first.linkId }.map { it.id }, 0.5f, FrameRate.FPS_25, interpolate = true)!!
        t = TimelineOps.updateTrack(t, "V1") { tr ->
            tr.copy(clips = tr.clips.map {
                it.copy(
                    look = ClipLook(
                        adjust = ColorAdjustments().with(ColorParam.CONTRAST, 25f),
                        lut = LutSelection("builtin:teal-orange", "Teal & Orange", 0.7f),
                        effects = listOf(VideoEffect("g", VideoEffectType.GLOW)),
                    ),
                    transitionIn = Transition(TransitionType.FADE_IN, 400_000),
                    keyframes = mapOf("scale" to listOf(Keyframe(0, 0.5f), Keyframe(1_000_000, 1f))),
                )
            })
        }
        t = TimelineOps.updateTrack(t, "A1") { it.copy(volume = 0.6f, pan = -0.3f, effects = AudioEffect.DEFAULT_TRACK_CHAIN.map { e -> e.copy(enabled = !e.enabled) }) }
        val project = base.copy(
            timeline = t,
            mediaPool = listOf(video, music),
            view = ProjectView(playheadUs = 2_400_000, pixelsPerSecond = 180f, scrollUs = 1_000_000, snapping = false),
        ).revised()
        repo.saveProject(project)
        return project
    }

    @Test
    fun copyHasEverythingButANewIdentityAndIsIndependent() = runBlocking {
        val dir = folder.newFolder("projects")
        var time = 10_000L
        var ids = 0
        val repo = FileProjectRepository(dir, clock = { time })
        val original = richProject(repo)
        time = 20_000L
        val duplicator = ProjectDuplicator(repo, clock = { time }, idGenerator = { "kopie-${ids++}" })

        val result = duplicator.duplicate(original.id) as DuplicateResult.Success
        val copy = result.project
        assertEquals("Urlaub (Kopie)", copy.name)
        assertNotEquals(original.id, copy.id)
        assertEquals("alle Spuren, Clips, Schnitte, Tempo, Looks, Effekte, Keyframes", original.timeline, copy.timeline)
        assertEquals(original.mediaPool, copy.mediaPool)
        assertEquals(original.settings, copy.settings)
        assertEquals(original.view, copy.view)
        assertEquals(20_000L, copy.createdAt)
        assertEquals(0L, copy.revision)
        // Eigene Datei, Original unverändert
        assertTrue(File(dir, "${copy.id}.vep.json").isFile)
        assertEquals(original, repo.getProject(original.id))
        // Neu einlesen (App-Neustart): beide da, beide vollständig
        val reloaded = FileProjectRepository(dir)
        assertEquals(original.timeline, reloaded.getProject(copy.id)!!.timeline)
        assertEquals(original, reloaded.getProject(original.id))

        // Änderungen am Duplikat wirken nicht auf das Original – und umgekehrt
        val clipId = copy.timeline.track("V1")!!.clips.first().id
        val changedCopy = copy.copy(timeline = TimelineOps.updateTrack(copy.timeline, "V1") { tr -> tr.copy(clips = tr.clips.drop(1)) }).revised()
        repo.saveProject(changedCopy)
        assertEquals(original, repo.getProject(original.id))
        assertEquals(original.timeline, FileProjectRepository(dir).getProject(original.id)!!.timeline)
        val linked = original.timeline.findClip(clipId)!!.linkId
        val withPartner = original.timeline.tracks.flatMap { it.clips }.filter { it.id == clipId || (linked != null && it.linkId == linked) }.mapTo(HashSet()) { it.id }
        val changedOriginal = original.copy(name = "Urlaub neu", timeline = SpeedEdits.setSpeed(original.timeline, withPartner, 2f, FrameRate.FPS_25)!!).revised()
        repo.saveProject(changedOriginal)
        assertEquals(changedCopy, repo.getProject(copy.id))
        // Löschen des Originals lässt die Kopie stehen
        repo.deleteProject(original.id)
        assertEquals(changedCopy, FileProjectRepository(dir).getProject(copy.id))
    }

    @Test
    fun severalCopiesAreNumberedAndAllSurviveAReload() = runBlocking {
        val dir = folder.newFolder("viele")
        val repo = FileProjectRepository(dir)
        val original = richProject(repo)
        val duplicator = ProjectDuplicator(repo)
        val names = (1..3).map { (duplicator.duplicate(original.id) as DuplicateResult.Success).project.name }
        assertEquals(listOf("Urlaub (Kopie)", "Urlaub (Kopie 2)", "Urlaub (Kopie 3)"), names)
        val fromCopy = duplicator.duplicate(repo.observeProjects().first().first { it.name == "Urlaub (Kopie)" }.id) as DuplicateResult.Success
        assertEquals("Urlaub (Kopie 4)", fromCopy.project.name)
        val all = FileProjectRepository(dir).observeProjects().first()
        assertEquals(5, all.size)
        assertEquals(5, all.map { it.id }.toSet().size)
        assertTrue(all.all { it.timeline == original.timeline })
    }

    @Test
    fun errorCasesAreReportedWithoutAHalfCopy() = runBlocking {
        val dir = folder.newFolder("fehler")
        val repo = FileProjectRepository(dir)
        val original = richProject(repo)
        // Unbekanntes Projekt
        assertTrue(ProjectDuplicator(repo).duplicate("gibt-es-nicht") is DuplicateResult.Failure)
        // Kein Platz: keine Datei, kein Eintrag
        val full = ProjectDuplicator(repo, freeBytes = { 10_000L }).duplicate(original.id)
        assertTrue(full is DuplicateResult.Failure && full.reason.contains("Speicher"))
        assertEquals(1, repo.observeProjects().first().size)
        assertEquals(2, dir.listFiles()!!.count { it.name.endsWith(".vep.json") || it.name.endsWith(".bak") })
        // Fehlende Mediendatei: Kopie entsteht trotzdem, mit Hinweis
        val missing = ProjectDuplicator(repo, mediaAvailable = { it.id != "m" }).duplicate(original.id) as DuplicateResult.Success
        assertEquals(listOf("Musik"), missing.missingMedia.map { it.name })
        // Clip ohne Medium im Pool (unvollständige Daten): mitkopiert und gemeldet
        val broken = original.copy(mediaPool = listOf(music)).revised()
        repo.saveProject(broken)
        val dangling = ProjectDuplicator(repo).duplicate(original.id) as DuplicateResult.Success
        assertEquals(broken.timeline, dangling.project.timeline)
        assertEquals(4, dangling.danglingClips)
        // Schreibschutz: Speichern scheitert → Fehler, nichts übrig
        dir.setWritable(false)
        try {
            val readOnly = ProjectDuplicator(repo).duplicate(original.id)
            assertTrue("$readOnly", readOnly is DuplicateResult.Failure)
        } finally {
            dir.setWritable(true)
        }
    }
}
