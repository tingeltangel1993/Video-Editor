package com.tingeltangel.videoeditor.core.data

import com.tingeltangel.videoeditor.core.model.AudioEffectEdits
import com.tingeltangel.videoeditor.core.model.EffectPreset
import com.tingeltangel.videoeditor.core.model.EffectTargets
import com.tingeltangel.videoeditor.core.model.EffectType
import com.tingeltangel.videoeditor.core.model.EqBand
import com.tingeltangel.videoeditor.core.model.EqBandType
import com.tingeltangel.videoeditor.core.model.Equalizer
import com.tingeltangel.videoeditor.core.model.ProjectSettings
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PresetRepositoryTest {

    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun presetsSurviveRestartAndReplaceByName(): Unit = runBlocking {
        val file = File(folder.root, "presets.json")
        val repo = FilePresetRepository(file)
        val eq = Equalizer(listOf(EqBand(EqBandType.PEAK, 2_500f, gainDb = 4.5f, q = 2f)))
        repo.save(EffectPreset("Meine Stimme", EffectType.EQUALIZER, eq = eq, builtIn = true))
        repo.save(EffectPreset("Laut", EffectType.COMPRESSOR, mapOf("ratio" to 6f)))
        repo.save(EffectPreset(" meine stimme ", EffectType.EQUALIZER, eq = Equalizer()))

        val reloaded = FilePresetRepository(file)
        val list = reloaded.presets.value
        assertEquals(2, list.size)
        assertEquals(Equalizer(), list.first { it.type == EffectType.EQUALIZER }.eq)
        assertFalse(list.any { it.builtIn })
        reloaded.delete(EffectType.COMPRESSOR, "LAUT")
        assertEquals(listOf("meine stimme"), FilePresetRepository(file).presets.value.map { it.name })
    }

    @Test
    fun effectChainsAreSavedWithTheProject(): Unit = runBlocking {
        val dir = folder.newFolder("projects")
        val repo = FileProjectRepository(dir)
        val project = repo.createProject("FX", ProjectSettings())
        var t = AudioEffectEdits.add(project.timeline, "A1", EffectType.REVERB, "fx-1")!!
        t = AudioEffectEdits.setParam(t, "A1", "fx-1", "mix", 40f)!!
        t = AudioEffectEdits.setBand(t, "A1", "eq", 3, EqBand(EqBandType.PEAK, 1_200f, gainDb = -4f, q = 3f))!!
        t = AudioEffectEdits.setEnabled(t, EffectTargets.MASTER, "master-comp", true)!!
        repo.saveProject(project.copy(timeline = t))

        val loaded = FileProjectRepository(dir).getProject(project.id)!!
        assertEquals(t.tracks, loaded.timeline.tracks)
        assertEquals(t.master, loaded.timeline.master)
    }
}
