package com.tingeltangel.videoeditor.core.model

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Speichern und Laden der Freistellung (Projektdatei-Regeln: Standardwerte werden mitgelesen). */
class CutoutSerializationTest {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val base = CutoutTest()
    private fun project() = base.project()
    private val target get() = base.target

    @Test
    fun cutoutSurvivesSaveAndOldProjectsLoad() {
        var p = project()
        val t = CutoutEdits.setAnalysis(CutoutEdits.select(p.timeline, "v", target)!!, "v", CutoutAnalysis("cut-9.vecm", "a", 0, 1, 2))!!
        p = p.copy(timeline = t)
        val back = json.decodeFromString(Project.serializer(), json.encodeToString(Project.serializer(), p))
        assertEquals(p, back)
        assertEquals(setOf("cut-9.vecm"), CutoutEdits.maskFiles(back))
        // Alte Projektdatei ohne Freistellung
        val old = json.encodeToString(Project.serializer(), project()).replace(",\"cutout\":null", "")
        assertTrue(!old.contains("cutout"))
        assertNull(json.decodeFromString(Project.serializer(), old).timeline.findClip("v")!!.cutout)
    }

}
