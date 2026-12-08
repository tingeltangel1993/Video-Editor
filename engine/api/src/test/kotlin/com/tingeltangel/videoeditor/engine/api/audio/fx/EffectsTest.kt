package com.tingeltangel.videoeditor.engine.api.audio.fx

import com.tingeltangel.videoeditor.core.model.AudioEffect
import com.tingeltangel.videoeditor.core.model.EffectType
import com.tingeltangel.videoeditor.core.model.EqBand
import com.tingeltangel.videoeditor.core.model.EqBandType
import com.tingeltangel.videoeditor.core.model.Equalizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/** Jeder Effekt wird mit Messsignalen geprüft: Er muss das Signal messbar so verändern, wie er soll. */
class EffectsTest {

    private val rate = 48_000
    private val block = 240

    private fun sine(freq: Double, amp: Float, seconds: Double, right: Double = freq) =
        FloatArray((rate * seconds).toInt() * 2) { i ->
            val t = (i / 2).toDouble() / rate
            (amp * sin(2 * PI * (if (i % 2 == 0) freq else right) * t)).toFloat()
        }

    private fun noise(amp: Float, seconds: Double, seed: Long = 7): FloatArray {
        val r = java.util.Random(seed)
        return FloatArray((rate * seconds).toInt() * 2) { ((r.nextFloat() * 2 - 1) * amp) }
    }

    private fun run(processor: AudioProcessor, input: FloatArray): FloatArray {
        val out = input.copyOf()
        val frames = out.size / 2
        val tmp = FloatArray(block * 2)
        var f = 0
        while (f < frames) {
            val n = minOf(block, frames - f)
            System.arraycopy(out, f * 2, tmp, 0, n * 2)
            processor.process(tmp, n)
            System.arraycopy(tmp, 0, out, f * 2, n * 2)
            f += n
        }
        return out
    }

    private fun effect(type: EffectType, vararg params: Pair<String, Float>, eq: Equalizer? = null) =
        AudioEffect("t", type, params = params.toMap(), eq = eq ?: if (type == EffectType.EQUALIZER) Equalizer() else null)

    private fun processor(e: AudioEffect) = AudioProcessor.create(e.type, rate).apply { configure(e) }

    /** Pegel (dB) einer Frequenz im linken Kanal per Goertzel, Ausschnitt ab [fromSec]. */
    private fun levelDb(buf: FloatArray, freq: Double, fromSec: Double = 0.5, toSec: Double = -1.0, channel: Int = 0): Double {
        val start = (fromSec * rate).toInt()
        val end = if (toSec < 0) buf.size / 2 else (toSec * rate).toInt()
        val w = 2 * PI * freq / rate
        val c = 2 * cos(w)
        var s1 = 0.0
        var s2 = 0.0
        for (i in start until end) {
            val s = buf[i * 2 + channel] + c * s1 - s2
            s2 = s1; s1 = s
        }
        val n = end - start
        val power = s1 * s1 + s2 * s2 - c * s1 * s2
        val amplitude = 2 * sqrt(max(power, 0.0)) / n
        return 20 * log10(max(amplitude, 1e-9))
    }

    private fun rmsDb(buf: FloatArray, fromSec: Double, toSec: Double, channel: Int = -1): Double {
        var sum = 0.0
        var n = 0
        for (i in (fromSec * rate).toInt() until minOf((toSec * rate).toInt(), buf.size / 2)) {
            for (c in 0..1) if (channel < 0 || channel == c) {
                sum += buf[i * 2 + c] * buf[i * 2 + c]; n++
            }
        }
        return 10 * log10(max(sum / n, 1e-18))
    }

    private fun peak(buf: FloatArray, fromFrame: Int = 0) = (fromFrame * 2 until buf.size).maxOf { abs(buf[it]) }

    @Test
    fun eqPeakMatchesDrawnCurveAndCutsAttenuate() {
        val eq = Equalizer(
            listOf(
                EqBand(EqBandType.LOW_CUT, 200f, slope = 24),
                EqBand(EqBandType.PEAK, 1_000f, gainDb = 6f, q = 1f),
                EqBand(EqBandType.HIGH_SHELF, 8_000f, gainDb = -9f),
            ),
        )
        val p = processor(effect(EffectType.EQUALIZER, eq = eq))
        for (freq in listOf(50.0, 1_000.0, 3_000.0, 15_000.0)) {
            p.reset()
            val out = run(p, sine(freq, 0.25f, 1.5))
            val measured = levelDb(out, freq) - 20 * log10(0.25)
            val drawn = EqDesign.responseDb(eq, freq, rate)
            assertEquals("Frequenz $freq", drawn, measured, 0.3)
        }
        assertEquals(6.0, EqDesign.responseDb(eq, 1_000.0, rate), 0.3)
        assertTrue("Low Cut 50 Hz", EqDesign.responseDb(eq, 50.0, rate) < -20)
        assertTrue("High Shelf", EqDesign.responseDb(eq, 15_000.0, rate) < -8)
    }

    @Test
    fun flatEqIsBitTransparent() {
        val input = noise(0.5f, 0.3)
        val out = run(processor(effect(EffectType.EQUALIZER)), input)
        assertTrue(input.contentEquals(out))
    }

    @Test
    fun compressorFollowsStaticCurveWithMakeup() {
        val c = CompressorProcessor(rate)
        c.configure(effect(EffectType.COMPRESSOR, "threshold" to -20f, "ratio" to 4f, "knee" to 0f, "makeup" to 3f))
        assertEquals(-7.5f, c.gainDb(-10f), 0.01f) // 10 dB über → 2,5 dB über
        assertEquals(0f, c.gainDb(-30f), 0.001f)
        val out = run(c, sine(1_000.0, 0.316f, 2.0)) // −10 dBFS Spitze
        val level = levelDb(out, 1_000.0, fromSec = 1.0)
        assertEquals(-10.0 - 7.5 + 3.0, level, 0.6)
        assertTrue(c.takeReductionDb() < -6f)
    }

    @Test
    fun limiterNeverExceedsCeiling() {
        val l = LimiterProcessor(rate)
        l.configure(effect(EffectType.LIMITER, "input" to 6f, "ceiling" to -1f, "release" to 50f))
        val input = sine(200.0, 0.9f, 1.0).also { buf -> for (i in 20_000 until 20_010) buf[i] = 1f } // Spitzen
        val out = run(l, input)
        val ceiling = Math.pow(10.0, -1.0 / 20).toFloat()
        assertTrue("Spitze ${peak(out)}", peak(out) <= ceiling + 1e-6f)
        // Vorausschau: Die Kurve wird abgesenkt, nicht hart abgeschnitten – kaum Oberwellen
        val fundamental = levelDb(out, 200.0, fromSec = 0.3)
        val third = levelDb(out, 600.0, fromSec = 0.3)
        assertTrue("Klirr ${third - fundamental}", third - fundamental < -30)
        assertEquals(l.latencyFrames, 72)
    }

    @Test
    fun gateClosesBelowThresholdAndOpensForSignal() {
        val g = GateProcessor(rate)
        g.configure(effect(EffectType.NOISE_GATE, "threshold" to -40f, "range" to -60f, "hold" to 20f, "release" to 50f))
        val quiet = noise(0.003f, 1.0) // ≈ −50 dBFS
        val loud = sine(500.0, 0.3f, 1.0)
        val out = run(g, quiet + loud)
        assertTrue("geschlossen", rmsDb(out, 0.5, 1.0) < rmsDb(quiet, 0.5, 1.0) - 50)
        assertEquals(levelDb(loud, 500.0, 0.2), levelDb(out, 500.0, 1.2), 0.1)
    }

    @Test
    fun noiseReductionLowersNoiseAndKeepsVoice() {
        val nr = processor(effect(EffectType.NOISE_REDUCTION, "reduction" to 20f))
        val seconds = 4.0
        val hiss = noise(0.02f, seconds)
        // „Sprache“: 440-Hz-Ton in Silben (250 ms an, 250 ms aus) ab Sekunde 2
        val voice = FloatArray(hiss.size) { i ->
            val t = (i / 2).toDouble() / rate
            if (t >= 2 && ((t * 4).toInt() % 2 == 0)) (0.3 * sin(2 * PI * 440 * t)).toFloat() else 0f
        }
        val input = FloatArray(hiss.size) { hiss[it] + voice[it] }
        val out = run(nr, input)
        val delay = nr.latencyFrames.toDouble() / rate
        // Pause zwischen den Silben: Rauschen deutlich leiser
        val noiseBefore = rmsDb(input, 1.0, 2.0)
        val noiseAfter = rmsDb(out, 1.0 + delay, 2.0 + delay)
        assertTrue("Rauschen ${noiseAfter - noiseBefore} dB", noiseAfter - noiseBefore < -12)
        // Silbe bei 3,0–3,25 s: Ton bleibt nahezu erhalten
        val toneIn = levelDb(input, 440.0, 3.05, 3.2)
        val toneOut = levelDb(out, 440.0, 3.05 + delay, 3.2 + delay)
        assertEquals(toneIn, toneOut, 1.5)
    }

    @Test
    fun reverbAddsDecayingTail() {
        val r = processor(effect(EffectType.REVERB, "size" to 70f, "mix" to 40f, "predelay" to 20f))
        val input = FloatArray(rate * 3 * 2)
        for (i in 0 until 480) { input[i * 2] = 0.8f; input[i * 2 + 1] = 0.8f } // 10-ms-Burst
        val out = run(r, input)
        val early = rmsDb(out, 0.1, 0.3)
        val late = rmsDb(out, 1.5, 1.7)
        assertTrue("Hallfahne vorhanden $early", early > -45)
        assertTrue("klingt ab $early → $late", late < early - 10)
        // Pre-Delay: zwischen Burst-Ende und 20 ms kein Hall
        assertTrue(rmsDb(out, 0.0105, 0.019) < -80)
        assertTrue(r.hasTail)
    }

    @Test
    fun delayRepeatsAtSetTimeAndPingPongAlternates() {
        val d = processor(effect(EffectType.DELAY, "time" to 250f, "feedback" to 50f, "mix" to 50f, "tone" to 20_000f))
        val input = FloatArray(rate * 2 * 2)
        input[0] = 1f; input[1] = 1f
        val out = run(d, input)
        val echo = 12_000 // 250 ms
        assertEquals(0.5f, out[echo * 2], 0.02f)
        assertEquals(0.25f, out[echo * 2 * 2], 0.03f) // zweite Wiederholung: Feedback 50 %
        assertEquals(0f, out[(echo - 10) * 2], 1e-6f)

        val pp = processor(effect(EffectType.DELAY, "time" to 250f, "feedback" to 50f, "mix" to 50f, "pingpong" to 1f, "tone" to 20_000f))
        val ppOut = run(pp, input)
        assertTrue("1. Echo links", abs(ppOut[echo * 2]) > 0.2f && abs(ppOut[echo * 2 + 1]) < 1e-3f)
        assertTrue("2. Echo rechts", abs(ppOut[echo * 4 + 1]) > 0.1f && abs(ppOut[echo * 4]) < 1e-3f)
    }

    @Test
    fun distortionCreatesHarmonics() {
        val clean = sine(300.0, 0.5f, 1.0)
        val out = run(processor(effect(EffectType.DISTORTION, "drive" to 18f, "tone" to 12_000f, "output" to 0f)), clean)
        val h3 = levelDb(out, 900.0, 0.2) - levelDb(out, 300.0, 0.2)
        assertTrue("3. Harmonische $h3 dB", h3 > -20)
        assertTrue(levelDb(clean, 900.0, 0.2) - levelDb(clean, 300.0, 0.2) < -80)
        assertTrue("Spitze ${peak(out)}", peak(out) <= 1.2f)
    }

    @Test
    fun stereoWidthZeroIsMonoAndWideIncreasesSide() {
        val input = sine(500.0, 0.4f, 0.5, right = 700.0)
        val mono = run(processor(effect(EffectType.STEREO_WIDTH, "width" to 0f)), input)
        for (i in 0 until mono.size / 2) assertEquals(mono[i * 2], mono[i * 2 + 1], 1e-6f)
        val wide = run(processor(effect(EffectType.STEREO_WIDTH, "width" to 200f)), input)
        fun side(b: FloatArray) = (0 until b.size / 2).sumOf { ((b[it * 2] - b[it * 2 + 1]) * (b[it * 2] - b[it * 2 + 1])).toDouble() }
        assertEquals(4.0, side(wide) / side(input), 0.01)
        val same = run(processor(effect(EffectType.STEREO_WIDTH, "width" to 100f)), input)
        assertTrue(input.contentEquals(same))
    }

    @Test
    fun deEsserReducesSibilanceOnly() {
        val sibilant = sine(7_000.0, 0.2f, 1.0)
        val body = sine(200.0, 0.3f, 1.0)
        val mixed = FloatArray(sibilant.size) { sibilant[it] + body[it] }
        val de = processor(effect(EffectType.DE_ESSER, "frequency" to 7_000f, "threshold" to -35f, "range" to 12f))
        val out = run(de, mixed)
        val sReduction = levelDb(out, 7_000.0, 0.3) - levelDb(mixed, 7_000.0, 0.3)
        val bodyChange = levelDb(out, 200.0, 0.3) - levelDb(mixed, 200.0, 0.3)
        assertTrue("Zischlaut $sReduction dB", sReduction < -6)
        assertEquals(0.0, bodyChange, 0.5)
        // Ohne Zischlaut bleibt das Signal unverändert
        val clean = run(processor(effect(EffectType.DE_ESSER, "frequency" to 7_000f, "threshold" to -35f)), body)
        assertEquals(levelDb(body, 200.0, 0.3), levelDb(clean, 200.0, 0.3), 0.05)
    }

    @Test
    fun chainOrderMattersAndBypassSkips() {
        val dist = AudioEffect("d", EffectType.DISTORTION, params = mapOf("drive" to 20f, "output" to 0f))
        val width = AudioEffect("w", EffectType.STEREO_WIDTH, params = mapOf("width" to 0f))
        val gate = AudioEffect("g", EffectType.NOISE_GATE, enabled = false)
        val input = sine(400.0, 0.6f, 0.3, right = 400.0).also { b -> for (i in 0 until b.size / 2) b[i * 2 + 1] *= 0.1f }

        fun render(effects: List<AudioEffect>): FloatArray {
            val chain = EffectChain(rate)
            chain.update(effects)
            val out = input.copyOf()
            chain.process(out, out.size / 2)
            return out
        }
        val a = render(listOf(dist, width, gate))
        val b = render(listOf(width, dist, gate))
        assertTrue("Reihenfolge verändert das Ergebnis", (a.indices).any { abs(a[it] - b[it]) > 0.05f })
        val chain = EffectChain(rate)
        chain.update(listOf(gate))
        assertTrue(chain.isEmpty)
    }

    @Test
    fun chainKeepsStateWhenParamsChangeAndReportsLatency() {
        val chain = EffectChain(rate)
        val delay = AudioEffect("d", EffectType.DELAY, params = mapOf("time" to 100f, "mix" to 100f, "feedback" to 0f))
        val limiter = AudioEffect("l", EffectType.LIMITER)
        val nr = AudioEffect("n", EffectType.NOISE_REDUCTION)
        chain.update(listOf(delay, limiter, nr))
        assertEquals(72 + 512, chain.latencyFrames)
        assertTrue(chain.hasTail)
        val buf = FloatArray(block * 2)
        buf[0] = 1f
        chain.update(listOf(delay))
        chain.process(buf, block)
        // Parameteränderung (mix) – Verzögerungspuffer bleibt erhalten, Echo kommt nach 100 ms
        chain.update(listOf(delay.copy(params = delay.params + ("mix" to 50f))))
        var found = 0f
        repeat(30) {
            buf.fill(0f)
            chain.process(buf, block)
            found = max(found, buf.maxOf { abs(it) })
        }
        assertEquals(0.5f, found, 0.01f)
    }
}
