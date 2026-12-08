package com.tingeltangel.videoeditor.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoLookTest {

    private fun timeline(): Timeline {
        var t = Timeline.default()
        t = TimelineOps.updateTrack(t, "V1") {
            it.copy(clips = listOf(Clip("v", "a", "Video", MediaType.VIDEO, 0, 2_000_000), Clip("i", "b", "Bild", MediaType.IMAGE, 2_000_000, 1_000_000)))
        }
        t = TimelineOps.updateTrack(t, "A1") { it.copy(clips = listOf(Clip("s", "a", "Ton", MediaType.AUDIO, 0, 2_000_000))) }
        return t
    }

    @Test
    fun adjustmentsAreClampedPerClipAndOnlyForVisualClips() {
        val t = LookEdits.setAdjust(timeline(), setOf("v", "s"), ColorParam.EXPOSURE, 9f)!!
        assertEquals(4f, t.findClip("v")!!.look.adjust[ColorParam.EXPOSURE])
        assertTrue("Bild bleibt neutral", t.findClip("i")!!.look.isNeutral)
        assertEquals(ClipLook(), t.findClip("s")!!.look)
        assertNull("nur Ton → keine Änderung", LookEdits.setAdjust(timeline(), setOf("s"), ColorParam.CONTRAST, 20f))
        val back = LookEdits.setAdjust(t, setOf("v"), ColorParam.EXPOSURE, 0f)!!
        assertTrue("Standardwert wird nicht gespeichert", back.findClip("v")!!.look.adjust.values.isEmpty())
    }

    @Test
    fun effectsAreIndependentOrderedAndClamped() {
        var t = LookEdits.addEffect(timeline(), setOf("v"), VideoEffectType.GAUSSIAN_BLUR, "b")!!
        t = LookEdits.addEffect(t, setOf("v"), VideoEffectType.SEPIA, "s")!!
        t = LookEdits.addEffect(t, setOf("i"), VideoEffectType.GLOW, "g")!!
        assertEquals(listOf(VideoEffectType.GAUSSIAN_BLUR, VideoEffectType.SEPIA), t.findClip("v")!!.look.effects.map { it.type })
        assertEquals(listOf(VideoEffectType.GLOW), t.findClip("i")!!.look.effects.map { it.type })
        t = LookEdits.moveEffect(t, setOf("v"), "s", -1)!!
        assertEquals(listOf("s", "b"), t.findClip("v")!!.look.effects.map { it.id })
        t = LookEdits.setEffectParam(t, setOf("v"), "b", "radius", 500f)!!
        assertEquals(60f, t.findClip("v")!!.look.effects.first { it.id == "b" }.value("radius"))
        t = LookEdits.setEffectEnabled(t, setOf("v"), "s", false)!!
        assertTrue(!t.findClip("v")!!.look.effects.first { it.id == "s" }.isActive)
        t = LookEdits.removeEffect(t, setOf("v"), "b")!!
        assertEquals(1, t.findClip("v")!!.look.effects.size)
    }

    @Test
    fun transformAndSplitKeepTheLook() {
        var t = LookEdits.setTransform(timeline(), setOf("v"), TransformParam.SCALE, 900f)!!
        t = LookEdits.setTransform(t, setOf("v"), TransformParam.OPACITY, 40f)!!
        t = LookEdits.setTransform(t, setOf("v"), TransformParam.ROTATION, -45f)!!
        val tr = t.findClip("v")!!.look.transform
        assertEquals(4f, tr.scale)
        assertEquals(0.4f, tr.opacity, 1e-6f)
        assertEquals(-45f, tr.rotation)
        var n = 0
        val split = TimelineOps.splitAt(t, 1_000_000, setOf("v")) { "neu${n++}" }
        val parts = split.track("V1")!!.clips.filter { it.type == MediaType.VIDEO }
        assertEquals(2, parts.size)
        parts.forEach { assertEquals(tr, it.look.transform) }
    }

    @Test
    fun curvesAreMonotoneAndPassThroughPoints() {
        val s = Curve(listOf(CurvePoint(0f, 0f), CurvePoint(0.25f, 0.15f), CurvePoint(0.75f, 0.88f), CurvePoint(1f, 1f)))
        assertEquals(0.15f, s.evaluate(0.25f), 1e-5f)
        assertEquals(0.88f, s.evaluate(0.75f), 1e-5f)
        var last = -1f
        for (i in 0..200) {
            val y = s.evaluate(i / 200f)
            assertTrue("monoton bei $i", y >= last - 1e-6f)
            last = y
        }
        assertTrue(Curve().isIdentity)
        assertEquals(0.37f, Curve().evaluate(0.37f), 1e-6f)
        val (added, index) = CurveMath.addPoint(Curve.IDENTITY, 0.5f)
        assertEquals(1, index)
        assertEquals(0.5f, added[1].y, 1e-6f)
        val moved = CurveMath.movePoint(added, 1, 2f, 0.8f)
        assertEquals(1f - Curve.MIN_DISTANCE, moved[1].x, 1e-6f)
        assertEquals(2, CurveMath.removePoint(moved, 1).size)
        assertEquals(3, CurveMath.removePoint(moved, 0).size)
    }

    @Test
    fun cubeFilesParse3dAnd1dAndRejectBrokenFiles() {
        val text = """
            # Kommentar
            TITLE "Test"
            LUT_3D_SIZE 2
            DOMAIN_MIN 0 0 0
            DOMAIN_MAX 1 1 1
            0 0 0
            1 0 0
            0 1 0
            1 1 0
            0 0 1
            1 0 1
            0 1 1
            1 1 1
        """.trimIndent()
        val lut = CubeLut.parse(text)
        assertEquals("Test", lut.title)
        assertEquals(2, lut.size)
        val out = FloatArray(3)
        lut.sample(0.3f, 0.6f, 0.9f, out)
        assertEquals(0.3f, out[0], 1e-5f); assertEquals(0.6f, out[1], 1e-5f); assertEquals(0.9f, out[2], 1e-5f)
        val again = CubeLut.parse(lut.toCubeText())
        assertTrue(lut.data.contentEquals(again.data))

        val oneD = CubeLut.parse("LUT_1D_SIZE 3\n0 0 0\n0.25 0.5 0.75\n1 1 1\n")
        oneD.sample(0.5f, 0.5f, 0.5f, out)
        assertEquals(0.25f, out[0], 1e-4f); assertEquals(0.5f, out[1], 1e-4f); assertEquals(0.75f, out[2], 1e-4f)

        for (broken in listOf("LUT_3D_SIZE 2\n0 0 0\n", "0 0 0\n", "LUT_3D_SIZE 2\n" + "x y z\n".repeat(8), "LUT_3D_SIZE 99\n0 0 0")) {
            val error = runCatching { CubeLut.parse(broken) }.exceptionOrNull()
            assertTrue("abgelehnt: $broken → $error", error is CubeParseException)
        }
        BuiltInLuts.entries.forEach { assertNotNull(it.make()) }
    }

    @Test
    fun wheelsAndLutSelectionAreClamped() {
        var t = LookEdits.setWheel(timeline(), setOf("v"), Wheel.GAIN, WheelValue(400f, 3f, -2f))!!
        val g = t.findClip("v")!!.look.wheels.gain
        assertEquals(40f, g.hue, 1e-4f); assertEquals(1f, g.amount); assertEquals(-1f, g.luma)
        t = LookEdits.setLut(t, setOf("v"), LutSelection("builtin:warm-film", "Warmer Film", 2f))!!
        assertEquals(1f, t.findClip("v")!!.look.lut!!.intensity)
        t = LookEdits.setLutIntensity(t, setOf("v"), 0.3f)!!
        assertEquals(0.3f, t.findClip("v")!!.look.lut!!.intensity)
        t = LookEdits.reset(t, setOf("v"), LookSection.ALL)!!
        assertTrue(t.findClip("v")!!.look.isNeutral)
    }
}
