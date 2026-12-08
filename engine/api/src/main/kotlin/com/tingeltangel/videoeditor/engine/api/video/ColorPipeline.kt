package com.tingeltangel.videoeditor.engine.api.video

import com.tingeltangel.videoeditor.core.model.ClipLook
import com.tingeltangel.videoeditor.core.model.ColorParam
import com.tingeltangel.videoeditor.core.model.CubeLut
import com.tingeltangel.videoeditor.core.model.CurveChannel
import com.tingeltangel.videoeditor.core.model.WheelValue
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Liefert LUT-Daten zu einer Kennung (Werks-LUT oder importierte Datei). */
fun interface LutLibrary {
    fun lut(id: String): CubeLut?
}

/** Ziel für Shader-Parameter – die GL-Implementierung setzt damit Uniforms und Texturen. */
interface UniformSink {
    fun float(name: String, value: Float)
    fun vec3(name: String, x: Float, y: Float, z: Float)
    fun vec3(name: String, v: FloatArray) = vec3(name, v[0], v[1], v[2])

    /** RGBA8-Tabelle [ColorPipeline.CURVE_SIZE]×1 (R, G, B je Kanal). */
    fun curveTable(name: String, table: ByteArray)

    /** 3D-LUT (RGBA8, size³). */
    fun lut3d(name: String, lut: QuantizedLut)
}

/**
 * LUT, wie sie auf der Grafikkarte liegt (8 Bit je Kanal). Die CPU-Referenz rechnet mit
 * denselben Werten – so sind Vorschau und Referenz vergleichbar.
 */
class QuantizedLut(val source: CubeLut) {
    val size = source.size
    val rgba = ByteArray(size * size * size * 4).also { bytes ->
        for (i in 0 until size * size * size) {
            for (c in 0..2) bytes[i * 4 + c] = toByte(source.data[i * 3 + c])
            bytes[i * 4 + 3] = 0xFF.toByte()
        }
    }
    val asFloat = CubeLut(source.title, size, FloatArray(size * size * size * 3) { i -> (rgba[(i / 3) * 4 + i % 3].toInt() and 0xFF) / 255f }, source.domainMin, source.domainMax)
}

internal fun toByte(v: Float): Byte = (v.coerceIn(0f, 1f) * 255f).roundToInt().toByte()

/**
 * Vorberechnete Werte einer Farbkorrektur (einmal je Look, nicht je Pixel): Verstärkungen,
 * Matrizen, Rad-Vektoren, Kurventabelle, LUT.
 */
class GradeSetup(val look: ClipLook, luts: LutLibrary?) {
    private val a = look.adjust

    val exposureGain: Float = 2f.pow(a[ColorParam.EXPOSURE])
    val whiteBalance: FloatArray = run {
        val t = a[ColorParam.TEMPERATURE] / 100f
        val g = a[ColorParam.TINT] / 100f
        val gains = floatArrayOf(1f + 0.3f * t, 1f - 0.3f * g, 1f - 0.3f * t)
        val l = ColorMath.luma(gains[0], gains[1], gains[2])
        FloatArray(3) { gains[it] / l * exposureGain }
    }
    val contrast: Float = (a[ColorParam.CONTRAST] / 100f).let { k -> if (k >= 0f) 1f + 2f * k else 1f + k }
    val brightness: Float = a[ColorParam.BRIGHTNESS] / 100f * 0.3f
    val shadows: Float = a[ColorParam.SHADOWS] / 100f * 0.3f
    val highlights: Float = a[ColorParam.HIGHLIGHTS] / 100f * 0.3f
    val saturation: Float = 1f + a[ColorParam.SATURATION] / 100f

    /** Drehung um die Grauachse (Zeilen der 3×3-Matrix). */
    val hueRows: Array<FloatArray> = run {
        val angle = a[ColorParam.HUE] * PI.toFloat() / 180f
        val c = cos(angle)
        val s = sin(angle)
        val k = (1f - c) / 3f
        val q = sqrt(1f / 3f) * s
        arrayOf(floatArrayOf(c + k, k - q, k + q), floatArrayOf(k + q, c + k, k - q), floatArrayOf(k - q, k + q, c + k))
    }

    val lift: FloatArray = wheelVector(look.wheels.lift, 0.2f).let { v -> FloatArray(3) { v[it] } }
    val gain: FloatArray = wheelVector(look.wheels.gain, 0.4f).let { v -> FloatArray(3) { 1f + v[it] } }
    val gammaInv: FloatArray = wheelVector(look.wheels.gamma, 0.4f).let { v -> FloatArray(3) { 1f / max(0.1f, 1f + v[it]) } }

    /** Kurventabelle: Master-Kurve, danach Kanal-Kurve – als RGBA8 wie auf der GPU. */
    val curveTable: ByteArray? = if (look.curves.isNeutral) null else ByteArray(ColorPipeline.CURVE_SIZE * 4).also { table ->
        val n = ColorPipeline.CURVE_SIZE
        for (i in 0 until n) {
            val m = look.curves.master.evaluate(i / (n - 1f))
            table[i * 4] = toByte(look.curves[CurveChannel.RED].evaluate(m))
            table[i * 4 + 1] = toByte(look.curves[CurveChannel.GREEN].evaluate(m))
            table[i * 4 + 2] = toByte(look.curves[CurveChannel.BLUE].evaluate(m))
            table[i * 4 + 3] = 0xFF.toByte()
        }
    }

    val lut: QuantizedLut? = look.lut?.takeIf { it.intensity > 0f }?.let { sel -> luts?.lut(sel.lutId)?.let { QuantizedLut(it) } }
    val lutIntensity: Float = look.lut?.intensity ?: 0f

    /** Stufen, die das Bild verändern – nur diese werden gerechnet (GPU und CPU). */
    val activeStages: List<ColorStage> = ColorPipeline.stages.filter { it.isActive(this) }

    companion object {
        /** Farbradverschiebung: Richtung (Farbton, ohne Helligkeitsänderung) · Stärke + Helligkeit. */
        fun wheelVector(w: WheelValue, scale: Float): FloatArray {
            val rgb = ColorMath.hueToRgb(w.hue)
            val l = ColorMath.luma(rgb[0], rgb[1], rgb[2])
            return FloatArray(3) { ((rgb[it] - l) * w.amount + w.luma) * scale }
        }
    }
}

/**
 * Eine Stufe der Farbkorrektur. Jede Stufe bringt ihren GLSL-Code und ihre CPU-Referenz mit;
 * die Pipeline erzeugt daraus den Fragment-Shader. Neue Korrekturen: Stufe anlegen und in
 * [ColorPipeline.stages] eintragen.
 */
interface ColorStage {
    val name: String

    /** Uniform-Deklarationen. */
    val uniforms: String

    /** Funktion `vec3 <name>(vec3 c)`. */
    val function: String

    fun isActive(s: GradeSetup): Boolean
    fun bind(s: GradeSetup, sink: UniformSink)

    /** Dasselbe auf der CPU (Referenz für Tests), in-place auf [c]. */
    fun cpu(s: GradeSetup, c: FloatArray)
}

object ColorPipeline {
    const val CURVE_SIZE = 1024

    private object WhiteBalanceExposure : ColorStage {
        override val name = "wbExposure"
        override val uniforms = "uniform vec3 uWb;"
        override val function = """
            vec3 wbExposure(vec3 c) {
                return linearToSrgb(srgbToLinear(c) * uWb);
            }
        """.trimIndent()
        override fun isActive(s: GradeSetup) = s.whiteBalance.any { abs(it - 1f) > 1e-6f }
        override fun bind(s: GradeSetup, sink: UniformSink) = sink.vec3("uWb", s.whiteBalance)
        override fun cpu(s: GradeSetup, c: FloatArray) {
            for (i in 0..2) c[i] = ColorMath.linearToSrgb(ColorMath.srgbToLinear(c[i]) * s.whiteBalance[i])
        }
    }

    private object Contrast : ColorStage {
        override val name = "contrast"
        override val uniforms = "uniform float uContrast;"
        override val function = "vec3 contrast(vec3 c) { return (c - 0.5) * uContrast + 0.5; }"
        override fun isActive(s: GradeSetup) = s.contrast != 1f
        override fun bind(s: GradeSetup, sink: UniformSink) = sink.float("uContrast", s.contrast)
        override fun cpu(s: GradeSetup, c: FloatArray) {
            for (i in 0..2) c[i] = (c[i] - 0.5f) * s.contrast + 0.5f
        }
    }

    private object Brightness : ColorStage {
        override val name = "brightness"
        override val uniforms = "uniform float uBrightness;"
        override val function = "vec3 brightness(vec3 c) { return c + uBrightness; }"
        override fun isActive(s: GradeSetup) = s.brightness != 0f
        override fun bind(s: GradeSetup, sink: UniformSink) = sink.float("uBrightness", s.brightness)
        override fun cpu(s: GradeSetup, c: FloatArray) {
            for (i in 0..2) c[i] += s.brightness
        }
    }

    private object ShadowsHighlights : ColorStage {
        override val name = "shadowsHighlights"
        override val uniforms = "uniform float uShadows; uniform float uHighlights;"
        override val function = """
            vec3 shadowsHighlights(vec3 c) {
                float l = clamp(luma(c), 0.0, 1.0);
                float ws = 1.0 - smoothstep(0.0, 0.55, l);
                float wh = smoothstep(0.45, 1.0, l);
                return c + uShadows * ws + uHighlights * wh;
            }
        """.trimIndent()
        override fun isActive(s: GradeSetup) = s.shadows != 0f || s.highlights != 0f
        override fun bind(s: GradeSetup, sink: UniformSink) {
            sink.float("uShadows", s.shadows)
            sink.float("uHighlights", s.highlights)
        }
        override fun cpu(s: GradeSetup, c: FloatArray) {
            val l = ColorMath.luma(c[0], c[1], c[2]).coerceIn(0f, 1f)
            val ws = 1f - ColorMath.smoothstep(0f, 0.55f, l)
            val wh = ColorMath.smoothstep(0.45f, 1f, l)
            val d = s.shadows * ws + s.highlights * wh
            for (i in 0..2) c[i] += d
        }
    }

    private object Wheels : ColorStage {
        override val name = "wheels"
        override val uniforms = "uniform vec3 uLift; uniform vec3 uGain; uniform vec3 uGammaInv;"
        override val function = """
            vec3 wheels(vec3 c) {
                c = c * uGain + uLift * (1.0 - c);
                return pow(max(c, vec3(0.0)), uGammaInv);
            }
        """.trimIndent()
        override fun isActive(s: GradeSetup) = !s.look.wheels.isNeutral
        override fun bind(s: GradeSetup, sink: UniformSink) {
            sink.vec3("uLift", s.lift)
            sink.vec3("uGain", s.gain)
            sink.vec3("uGammaInv", s.gammaInv)
        }
        override fun cpu(s: GradeSetup, c: FloatArray) {
            for (i in 0..2) {
                val v = c[i] * s.gain[i] + s.lift[i] * (1f - c[i])
                c[i] = max(v, 0f).pow(s.gammaInv[i])
            }
        }
    }

    private object Curves : ColorStage {
        override val name = "curves"
        override val uniforms = "uniform sampler2D uCurves;"
        override val function = """
            vec2 curveUv(float x) { return vec2(clamp(x, 0.0, 1.0) * ($CURVE_SIZE.0 - 1.0) / $CURVE_SIZE.0 + 0.5 / $CURVE_SIZE.0, 0.5); }
            vec3 curves(vec3 c) {
                return vec3(texture(uCurves, curveUv(c.r)).r, texture(uCurves, curveUv(c.g)).g, texture(uCurves, curveUv(c.b)).b);
            }
        """.trimIndent()
        override fun isActive(s: GradeSetup) = s.curveTable != null
        override fun bind(s: GradeSetup, sink: UniformSink) = sink.curveTable("uCurves", s.curveTable!!)
        override fun cpu(s: GradeSetup, c: FloatArray) {
            val t = s.curveTable!!
            for (i in 0..2) {
                val f = c[i].coerceIn(0f, 1f) * (CURVE_SIZE - 1)
                val i0 = min(floor(f).toInt(), CURVE_SIZE - 2)
                val d = f - i0
                val a = (t[i0 * 4 + i].toInt() and 0xFF) / 255f
                val b = (t[(i0 + 1) * 4 + i].toInt() and 0xFF) / 255f
                c[i] = a + (b - a) * d
            }
        }
    }

    private object Hue : ColorStage {
        override val name = "hue"
        override val uniforms = "uniform vec3 uHueR; uniform vec3 uHueG; uniform vec3 uHueB;"
        override val function = "vec3 hue(vec3 c) { return vec3(dot(uHueR, c), dot(uHueG, c), dot(uHueB, c)); }"
        override fun isActive(s: GradeSetup) = s.look.adjust[ColorParam.HUE] != 0f
        override fun bind(s: GradeSetup, sink: UniformSink) {
            sink.vec3("uHueR", s.hueRows[0])
            sink.vec3("uHueG", s.hueRows[1])
            sink.vec3("uHueB", s.hueRows[2])
        }
        override fun cpu(s: GradeSetup, c: FloatArray) {
            val r = s.hueRows
            val o0 = r[0][0] * c[0] + r[0][1] * c[1] + r[0][2] * c[2]
            val o1 = r[1][0] * c[0] + r[1][1] * c[1] + r[1][2] * c[2]
            val o2 = r[2][0] * c[0] + r[2][1] * c[1] + r[2][2] * c[2]
            c[0] = o0; c[1] = o1; c[2] = o2
        }
    }

    private object Saturation : ColorStage {
        override val name = "saturation"
        override val uniforms = "uniform float uSaturation;"
        override val function = "vec3 saturation(vec3 c) { float l = luma(c); return vec3(l) + (c - vec3(l)) * uSaturation; }"
        override fun isActive(s: GradeSetup) = s.saturation != 1f
        override fun bind(s: GradeSetup, sink: UniformSink) = sink.float("uSaturation", s.saturation)
        override fun cpu(s: GradeSetup, c: FloatArray) {
            val l = ColorMath.luma(c[0], c[1], c[2])
            for (i in 0..2) c[i] = l + (c[i] - l) * s.saturation
        }
    }

    private object Lut : ColorStage {
        override val name = "lut"
        override val uniforms = "uniform highp sampler3D uLut; uniform float uLutSize; uniform vec3 uLutMin; uniform vec3 uLutMax; uniform float uLutMix;"
        override val function = """
            vec3 lut(vec3 c) {
                vec3 n = clamp((c - uLutMin) / (uLutMax - uLutMin), 0.0, 1.0);
                vec3 l = texture(uLut, n * ((uLutSize - 1.0) / uLutSize) + 0.5 / uLutSize).rgb;
                return mix(c, l, uLutMix);
            }
        """.trimIndent()
        override fun isActive(s: GradeSetup) = s.lut != null && s.lutIntensity > 0f
        override fun bind(s: GradeSetup, sink: UniformSink) {
            val lut = s.lut!!
            sink.lut3d("uLut", lut)
            sink.float("uLutSize", lut.size.toFloat())
            sink.vec3("uLutMin", lut.source.domainMin)
            sink.vec3("uLutMax", lut.source.domainMax)
            sink.float("uLutMix", s.lutIntensity)
        }
        private val out = ThreadLocal.withInitial { FloatArray(3) }
        override fun cpu(s: GradeSetup, c: FloatArray) {
            val o = out.get()
            s.lut!!.asFloat.sample(c[0], c[1], c[2], o)
            for (i in 0..2) c[i] = c[i] + (o[i] - c[i]) * s.lutIntensity
        }
    }

    /** Reihenfolge der Farbkorrektur (wie in Resolve: Primär → Räder → Kurven → Farbton/Sättigung → LUT). */
    val stages: List<ColorStage> = listOf(WhiteBalanceExposure, Contrast, Brightness, ShadowsHighlights, Wheels, Curves, Hue, Saturation, Lut)

    const val COMMON_GLSL = """
float luma(vec3 c) { return dot(c, vec3(0.2126, 0.7152, 0.0722)); }
float srgbToLinear1(float v) { return v <= 0.04045 ? v / 12.92 : pow((v + 0.055) / 1.055, 2.4); }
float linearToSrgb1(float v) { return v <= 0.0031308 ? v * 12.92 : 1.055 * pow(v, 1.0 / 2.4) - 0.055; }
vec3 srgbToLinear(vec3 c) { return vec3(srgbToLinear1(c.r), srgbToLinear1(c.g), srgbToLinear1(c.b)); }
vec3 linearToSrgb(vec3 c) { return vec3(linearToSrgb1(c.r), linearToSrgb1(c.g), linearToSrgb1(c.b)); }
"""

    /** Fragment-Shader (GLSL ES 3.0) für genau die aktiven Stufen. */
    fun fragmentShader(active: List<ColorStage>): String = buildString {
        appendLine("#version 300 es")
        appendLine("precision highp float;")
        appendLine("in vec2 vUv;")
        appendLine("out vec4 fragColor;")
        appendLine("uniform sampler2D uTex;")
        active.forEach { appendLine(it.uniforms) }
        appendLine(COMMON_GLSL)
        active.forEach { appendLine(it.function) }
        appendLine("void main() {")
        appendLine("    vec4 src = texture(uTex, vUv);")
        appendLine("    vec3 c = src.rgb;")
        active.forEach { appendLine("    c = ${it.name}(c);") }
        appendLine("    fragColor = vec4(clamp(c, 0.0, 1.0), src.a);")
        appendLine("}")
    }

    /** Schlüssel für den Shader-Cache. */
    fun key(active: List<ColorStage>): String = active.joinToString("|") { it.name }

    /** CPU-Referenz eines Pixels (0…1), Ergebnis in [c]. */
    fun gradePixel(setup: GradeSetup, c: FloatArray) {
        for (stage in setup.activeStages) stage.cpu(setup, c)
        for (i in 0..2) c[i] = c[i].coerceIn(0f, 1f)
    }

    /** CPU-Referenz eines ARGB-Bilds (Werte auf 8 Bit gerundet wie in einer RGBA8-Fläche). */
    fun gradeImage(setup: GradeSetup, argb: IntArray): IntArray {
        val c = FloatArray(3)
        return IntArray(argb.size) { i ->
            val p = argb[i]
            c[0] = ((p shr 16) and 0xFF) / 255f
            c[1] = ((p shr 8) and 0xFF) / 255f
            c[2] = (p and 0xFF) / 255f
            gradePixel(setup, c)
            (p and 0xFF000000.toInt()) or ((c[0] * 255f).roundToInt() shl 16) or ((c[1] * 255f).roundToInt() shl 8) or (c[2] * 255f).roundToInt()
        }
    }
}

object ColorMath {
    fun luma(r: Float, g: Float, b: Float) = 0.2126f * r + 0.7152f * g + 0.0722f * b

    fun srgbToLinear(v: Float): Float = if (v <= 0.04045f) v / 12.92f else ((v + 0.055f) / 1.055f).pow(2.4f)

    fun linearToSrgb(v: Float): Float = if (v <= 0.0031308f) v * 12.92f else 1.055f * v.pow(1f / 2.4f) - 0.055f

    fun smoothstep(e0: Float, e1: Float, x: Float): Float {
        val t = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /** Voll gesättigte Farbe zu einem Farbton (HSV mit S = V = 1). */
    fun hueToRgb(hueDeg: Float): FloatArray {
        val h = ((hueDeg % 360f) + 360f) % 360f / 60f
        val x = 1f - abs(h % 2f - 1f)
        return when (h.toInt()) {
            0 -> floatArrayOf(1f, x, 0f)
            1 -> floatArrayOf(x, 1f, 0f)
            2 -> floatArrayOf(0f, 1f, x)
            3 -> floatArrayOf(0f, x, 1f)
            4 -> floatArrayOf(x, 0f, 1f)
            else -> floatArrayOf(1f, 0f, x)
        }
    }
}

/** Umrechnung der Effektgrößen (Pixel bei 1080 Zeilen) auf die tatsächliche Bildhöhe. */
object EffectScale {
    const val REFERENCE_HEIGHT = 1080f
    fun px(valueAt1080: Float, frameHeightPx: Int): Float = valueAt1080 * frameHeightPx / REFERENCE_HEIGHT
}
