package com.tingeltangel.videoeditor.core.data

import com.tingeltangel.videoeditor.core.model.FrameRate
import com.tingeltangel.videoeditor.core.model.ProjectSettings
import com.tingeltangel.videoeditor.core.model.Resolution
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
}
