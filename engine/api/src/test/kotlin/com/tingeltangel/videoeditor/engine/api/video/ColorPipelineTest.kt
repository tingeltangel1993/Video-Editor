package com.tingeltangel.videoeditor.engine.api.video

import com.tingeltangel.videoeditor.core.model.BuiltInLuts
import com.tingeltangel.videoeditor.core.model.ClipLook
import com.tingeltangel.videoeditor.core.model.ColorAdjustments
import com.tingeltangel.videoeditor.core.model.ColorParam
import com.tingeltangel.videoeditor.core.model.ColorWheels
import com.tingeltangel.videoeditor.core.model.CubeLut
import com.tingeltangel.videoeditor.core.model.Curve
import com.tingeltangel.videoeditor.core.model.CurvePoint
import com.tingeltangel.videoeditor.core.model.LutSelection
import com.tingeltangel.videoeditor.core.model.RgbCurves
import com.tingeltangel.videoeditor.core.model.WheelValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** CPU-Referenz der Farbkorrektur: jede Stufe mit bekannten Werten geprüft. */
class ColorPipelineTest {

    private fun look(vararg values: Pair<ColorParam, Float>) =
        ClipLook(adjust = values.fold(ColorAdjustments()) { a, (p, v) -> a.with(p, v) })

    private fun grade(look: ClipLook, r: Float, g: Float, b: Float, luts: LutLibrary? = null): FloatArray {
        val c = floatArrayOf(r, g, b)
        ColorPipeline.gradePixel(GradeSetup(look, luts), c)
        return c
    }

    private fun near(expected: Float, actual: Float, tol: Float = 0.004f, what: String = "") =
        assertTrue("$what erwartet $expected, war $actual", kotlin.math.abs(expected - actual) <= tol)

    @Test
    fun neutralLookIsIdentityAndGeneratesNoStages() {
        val setup = GradeSetup(ClipLook(), null)
        assertTrue(setup.activeStages.isEmpty())
        val c = grade(ClipLook(), 0.2f, 0.5f, 0.9f)
        near(0.2f, c[0]); near(0.5f, c[1]); near(0.9f, c[2])
        assertFalse(ColorPipeline.fragmentShader(setup.activeStages).contains("contrast("))
    }

    @Test
    fun exposureDoublesLinearLightPerStop() {
        val c = grade(look(ColorParam.EXPOSURE to 1f), 0.5f, 0.5f, 0.5f)
        val expected = ColorMath.linearToSrgb(ColorMath.srgbToLinear(0.5f) * 2f)
        near(expected, c[0]); near(expected, c[2])
        val shader = ColorPipeline.fragmentShader(GradeSetup(look(ColorParam.EXPOSURE to 1f), null).activeStages)
        assertTrue(shader.contains("c = wbExposure(c);"))
    }

    @Test
    fun temperatureWarmsAndKeepsLuminance() {
        val c = grade(look(ColorParam.TEMPERATURE to 60f), 0.5f, 0.5f, 0.5f)
        assertTrue("wärmer: Rot > Blau", c[0] > c[2] + 0.05f)
        val tinted = grade(look(ColorParam.TINT to 60f), 0.5f, 0.5f, 0.5f)
        assertTrue("Tönung magenta: Grün kleiner", tinted[1] < tinted[0])
    }

    @Test
    fun contrastBrightnessShadowsHighlights() {
        val c = grade(look(ColorParam.CONTRAST to 50f), 0.25f, 0.5f, 0.75f)
        near(0f, c[0]); near(0.5f, c[1]); near(1f, c[2])
        near(0.6f, grade(look(ColorParam.BRIGHTNESS to 33.3333f), 0.5f, 0.5f, 0.5f)[0])
        val sh = grade(look(ColorParam.SHADOWS to 100f), 0.1f, 0.1f, 0.1f)
        val shBright = grade(look(ColorParam.SHADOWS to 100f), 0.95f, 0.95f, 0.95f)
        assertTrue("Schatten aufgehellt", sh[0] > 0.3f)
        near(0.95f, shBright[0], 0.001f, "Lichter unberührt")
        val hl = grade(look(ColorParam.HIGHLIGHTS to -100f), 0.9f, 0.9f, 0.9f)
        assertTrue("Lichter abgesenkt", hl[0] < 0.7f)
        near(0.1f, grade(look(ColorParam.HIGHLIGHTS to -100f), 0.1f, 0.1f, 0.1f)[0], 0.001f)
    }

    @Test
    fun saturationAndHue() {
        val grey = grade(look(ColorParam.SATURATION to -100f), 0.8f, 0.2f, 0.1f)
        near(grey[0], grey[1]); near(grey[1], grey[2])
        val rotated = grade(look(ColorParam.HUE to 120f), 1f, 0f, 0f)
        near(0f, rotated[0]); near(1f, rotated[1]); near(0f, rotated[2])
    }

    @Test
    fun wheelsShiftColourOnlyWhereIntended() {
        val warmGain = ClipLook(wheels = ColorWheels(gain = WheelValue(hue = 30f, amount = 1f)))
        val hi = grade(warmGain, 0.9f, 0.9f, 0.9f)
        val lo = grade(warmGain, 0.02f, 0.02f, 0.02f)
        assertTrue("Lichter orange", hi[0] > hi[2] + 0.2f)
        assertTrue("Schatten kaum betroffen", kotlin.math.abs(lo[0] - lo[2]) < 0.03f)
        val liftUp = ClipLook(wheels = ColorWheels(lift = WheelValue(luma = 1f)))
        val black = grade(liftUp, 0f, 0f, 0f)
        near(0.2f, black[0], 0.001f, "Lift hebt Schwarz")
        near(1f, grade(liftUp, 1f, 1f, 1f)[0], 0.001f, "Weiß bleibt")
        val gammaUp = ClipLook(wheels = ColorWheels(gamma = WheelValue(luma = 0.5f)))
        assertTrue(grade(gammaUp, 0.5f, 0.5f, 0.5f)[0] > 0.55f)
    }

    @Test
    fun curvesFollowTheCurveTable() {
        val invert = ClipLook(curves = RgbCurves(red = Curve(listOf(CurvePoint(0f, 1f), CurvePoint(1f, 0f)))))
        val c = grade(invert, 0.2f, 0.4f, 0.6f)
        near(0.8f, c[0]); near(0.4f, c[1]); near(0.6f, c[2])
        val master = ClipLook(curves = RgbCurves(master = Curve(listOf(CurvePoint(0f, 0f), CurvePoint(0.5f, 0.7f), CurvePoint(1f, 1f)))))
        near(0.7f, grade(master, 0.5f, 0.5f, 0.5f)[1])
    }

    @Test
    fun lutIntensityBlends() {
        val invert = CubeLut.generate("Invert", 17) { c -> for (i in 0..2) c[i] = 1f - c[i] }
        val luts = LutLibrary { if (it == "inv") invert else BuiltInLuts.find(it)?.make() }
        val full = grade(ClipLook(lut = LutSelection("inv", "Invert", 1f)), 0.2f, 0.5f, 0.7f, luts)
        near(0.8f, full[0]); near(0.5f, full[1]); near(0.3f, full[2])
        val half = grade(ClipLook(lut = LutSelection("inv", "Invert", 0.5f)), 0.2f, 0.5f, 0.7f, luts)
        near(0.5f, half[0]); near(0.5f, half[2])
        val missing = grade(ClipLook(lut = LutSelection("weg", "Weg", 1f)), 0.2f, 0.5f, 0.7f, luts)
        near(0.2f, missing[0])
        val shader = ColorPipeline.fragmentShader(GradeSetup(ClipLook(lut = LutSelection("inv", "Invert", 1f)), luts).activeStages)
        assertTrue(shader.contains("sampler3D uLut") && shader.contains("c = lut(c);"))
        // Werks-LUT verändert das Bild
        val teal = grade(ClipLook(lut = LutSelection("builtin:teal-orange", "Teal", 1f)), 0.8f, 0.6f, 0.5f, luts)
        assertTrue(teal[0] != 0.8f || teal[2] != 0.5f)
    }

    @Test
    fun imageReferenceRoundsLikeAnRgba8Surface() {
        val px = intArrayOf(0xFF336699.toInt(), 0x80FFFFFF.toInt())
        val out = ColorPipeline.gradeImage(GradeSetup(ClipLook(), null), px)
        assertEquals(px.toList(), out.toList())
    }
}
