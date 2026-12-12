package com.tingeltangel.videoeditor.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CutoutTest {
    internal fun project(): Project {
        var t = Timeline.default()
        val video = Clip("v", "a", "Szene", MediaType.VIDEO, 0, 3_000_000, sourceInUs = 500_000)
        t = TimelineOps.updateTrack(t, "V1") { it.copy(clips = listOf(video)) }
        val asset = MediaAsset("a", "content://x", "Szene", MediaType.VIDEO, 10_000_000, width = 1920, height = 1080)
        return Project("p", "P", 0, 0, ProjectSettings(), t, listOf(asset))
    }

    internal val target = CutoutTarget(CutoutCategory.PERSON, "Person 2", 0, 1_200_000, listOf(0.4f, 0.2f, 0.6f, 0.95f))

    @Test
    fun selectAnalyzeCorrectAndToggleAreNonDestructive() {
        val p = project()
        var t = CutoutEdits.select(p.timeline, "v", target)!!
        val clip = t.findClip("v")!!
        assertNotNull(clip.cutout)
        assertTrue(!clip.cutout!!.isActive) // noch keine Masken
        val analysis = CutoutAnalysis("cut-1.vecm", "a", 500_000, 3_466_666, 90, lostFrames = 4, msPerFrame = 640f)
        t = CutoutEdits.setAnalysis(t, "v", analysis)!!
        assertTrue(t.findClip("v")!!.cutout!!.isActive)
        val stroke = CutoutStroke("s1", 1_500_000, add = true, radius = 0.02f, points = listOf(0.5f, 0.5f, 0.52f, 0.55f))
        t = CutoutEdits.addStroke(t, "v", stroke)!!
        t = CutoutEdits.setSettings(t, "v", CutoutSettings(feather = 3f, grow = -2f))!!
        val c = t.findClip("v")!!.cutout!!
        assertEquals(1, c.corrections.size)
        assertEquals(1f, c.settings.feather, 0f)
        assertEquals(-1f, c.settings.grow, 0f)
        t = CutoutEdits.setEnabled(t, "v", false)!!
        assertTrue(!t.findClip("v")!!.cutout!!.isActive)
        // Clip selbst unverändert (Quelle, Dauer, Lage)
        val v = t.findClip("v")!!
        assertEquals(500_000L, v.sourceInUs)
        assertEquals(3_000_000L, v.durationUs)
        t = CutoutEdits.removeStroke(t, "v", "s1")!!
        assertTrue(t.findClip("v")!!.cutout!!.corrections.isEmpty())
        // Neue Auswahl behält Einstellungen, verwirft Masken und Korrekturen
        t = CutoutEdits.select(t, "v", target.copy(label = "Person 1"))!!
        assertNull(t.findClip("v")!!.cutout!!.analysis)
        assertEquals(-1f, t.findClip("v")!!.cutout!!.settings.grow, 0f)
        t = CutoutEdits.remove(t, "v")!!
        assertNull(t.findClip("v")!!.cutout)
        assertNull(CutoutEdits.remove(t, "v")) // nichts zu ändern
    }

    @Test
    fun onlyVideoClipsCanBeCutOut() {
        val img = Clip("i", "b", "Bild", MediaType.IMAGE, 0, 1_000_000)
        var t = Timeline.default()
        t = TimelineOps.updateTrack(t, "V1") { it.copy(clips = listOf(img)) }
        assertNull(CutoutEdits.select(t, "i", target))
    }

    @Test
    fun cocoCategories() {
        assertEquals(CutoutCategory.PERSON, CocoClasses.category(0))
        assertEquals(CutoutCategory.ANIMAL, CocoClasses.category(16))
        assertEquals("Hund", CocoClasses.name(16))
        assertEquals(CutoutCategory.VEHICLE, CocoClasses.category(2))
        assertEquals(CutoutCategory.OBJECT, CocoClasses.category(39))
        assertEquals(CutoutCategory.SELECTION, CocoClasses.category(-1))
        assertEquals(80, CocoClasses.names.size)
    }

    @Test
    fun headIsTopOfPersonBox() {
        val head = CutoutGeometry.headBox(listOf(0.4f, 0.1f, 0.6f, 0.9f), 16f / 9f)
        assertEquals(0.1f, head[1], 1e-6f)
        assertEquals(0.26f, head[3], 1e-6f) // 20 % von 0,8
        val w = head[2] - head[0]
        assertEquals(0.16f / (16f / 9f) * 0.95f, w, 1e-5f) // etwa quadratisch im Bild
        assertEquals(0.5f, (head[0] + head[2]) / 2, 1e-6f)
    }

    @Test
    fun correctionRangeIsClampedToClip() {
        val s = CutoutStroke("s", 1_000_000, true, 0.02f, listOf(0.5f, 0.5f), spreadFrames = 10)
        val r = CutoutEdits.affectedRange(s, 33_333, 800_000, 3_000_000)
        assertEquals(800_000L, r.first)
        assertEquals(1_333_330L, r.last)
    }

    @Test
    fun shadingIsResolutionIndependentAndMonotonic() {
        val base = CutoutSettings(smoothing = 0f, grow = 0f, feather = 0f)
        val neutral = CutoutShading.of(base, 1080, 2f)
        assertEquals(0.5f, neutral.threshold, 1e-6f)
        assertEquals(0f, neutral.blurSigma, 0f)
        assertEquals(0f, neutral.featherSigma, 0f)
        val grow = CutoutShading.of(base.copy(grow = 1f), 1080, 2f)
        val shrink = CutoutShading.of(base.copy(grow = -1f), 1080, 2f)
        assertTrue(grow.threshold < 0.5f)
        assertTrue(shrink.threshold > 0.5f)
        assertEquals(1f - grow.threshold, shrink.threshold, 1e-4f)
        // Kante verschiebt sich um d = σ·Φ⁻¹(1 − t): 2,5 % der Höhe bei voller Stärke
        // Probe: Φ(−d/σ) = t
        val d = CutoutShading.MAX_GROW * 1080
        assertEquals(grow.threshold, CutoutShading.phi(-d / grow.blurSigma), 1e-5f)
        // Doppelte Auflösung → doppelte Radien, gleiche Schwelle
        val big = CutoutShading.of(base.copy(grow = 0.5f, feather = 0.4f), 2160, 4f)
        val small = CutoutShading.of(base.copy(grow = 0.5f, feather = 0.4f), 1080, 2f)
        assertEquals(small.threshold, big.threshold, 1e-5f)
        assertEquals(small.blurSigma * 2, big.blurSigma, 1e-3f)
        assertEquals(small.featherSigma * 2, big.featherSigma, 1e-3f)
        // Höherer Kontrast = schmalerer Übergang
        assertTrue(CutoutShading.of(base.copy(contrast = 1f), 1080, 2f).width < CutoutShading.of(base.copy(contrast = 0f), 1080, 2f).width)
        assertEquals(0.5f, CutoutShading.phi(0f), 1e-6f)
        assertEquals(0.8413f, CutoutShading.phi(1f), 1e-3f)
    }
}
