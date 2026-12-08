package com.tingeltangel.videoeditor.engine.api.audio

import com.tingeltangel.videoeditor.core.model.AudioEffect
import com.tingeltangel.videoeditor.core.model.AudioEffectEdits
import com.tingeltangel.videoeditor.core.model.Clip
import com.tingeltangel.videoeditor.core.model.EffectTargets
import com.tingeltangel.videoeditor.core.model.EffectType
import com.tingeltangel.videoeditor.core.model.EqBand
import com.tingeltangel.videoeditor.core.model.EqBandType
import com.tingeltangel.videoeditor.core.model.Equalizer
import com.tingeltangel.videoeditor.core.model.MasterBus
import com.tingeltangel.videoeditor.core.model.MediaType
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.ProjectSettings
import com.tingeltangel.videoeditor.core.model.Timeline
import com.tingeltangel.videoeditor.core.model.TimelineOps
import com.tingeltangel.videoeditor.core.model.Track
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

/** Effekte im Mixer: Spurketten, Masterkette, Reihenfolge, Latenzausgleich, Ausklingen. */
class MixerEffectsTest {

    private val rate = 48_000
    private val block = 240

    private fun sine(freq: Double, amp: Float, seconds: Double = 4.0) =
        FloatArrayPcmSource(FloatArray((rate * seconds).toInt() * 2) { i -> (amp * sin(2 * PI * freq * (i / 2) / rate)).toFloat() })

    private fun clip(id: String, asset: String, startUs: Long = 0, durationUs: Long = 3_000_000) =
        Clip(id, asset, id, MediaType.AUDIO, startUs, durationUs)

    private fun project(master: MasterBus, vararg tracks: Pair<String, List<Clip>>, config: (Track) -> Track = { it }): Project {
        var t = Timeline.default().copy(master = master)
        for ((id, clips) in tracks) t = TimelineOps.updateTrack(t, id) { config(it.copy(clips = clips)) }
        return Project("p", "Test", 0, 0, ProjectSettings(), t, emptyList())
    }

    private fun render(mixer: AudioMixer, p: Project, sources: Map<String, PcmSource>, seconds: Double, from: Long = 0): FloatArray {
        val plan = MixPlan.build(p, rate)
        val total = (rate * seconds).toInt()
        val out = FloatArray(total * 2)
        val buf = FloatArray(block * 2)
        var done = 0
        while (done < total) {
            val n = minOf(block, total - done)
            mixer.render(plan, { sources[it] }, from + done, buf, n)
            System.arraycopy(buf, 0, out, done * 2, n * 2)
            done += n
        }
        return out
    }

    private fun levelDb(buf: FloatArray, freq: Double, fromSec: Double, toSec: Double): Double {
        val start = (fromSec * rate).toInt()
        val end = (toSec * rate).toInt()
        val c = 2 * cos(2 * PI * freq / rate)
        var s1 = 0.0
        var s2 = 0.0
        for (i in start until end) {
            val s = buf[i * 2] + c * s1 - s2
            s2 = s1; s1 = s
        }
        val power = s1 * s1 + s2 * s2 - c * s1 * s2
        return 20 * log10(max(2 * sqrt(max(power, 0.0)) / (end - start), 1e-9))
    }

    private val plain = MasterBus(effects = emptyList())

    @Test
    fun trackEqIsAppliedOnlyToItsTrack() {
        val boost = AudioEffect("eq", EffectType.EQUALIZER, eq = Equalizer(listOf(EqBand(EqBandType.PEAK, 1_000f, gainDb = 6f, q = 1f))))
        val p = project(plain, "A1" to listOf(clip("c1", "a")), "A2" to listOf(clip("c2", "b"))) { t ->
            if (t.id == "A1") t.copy(effects = listOf(boost)) else t
        }
        val out = render(AudioMixer(rate), p, mapOf("a" to sine(1_000.0, 0.1f), "b" to sine(3_000.0, 0.1f)), 1.0)
        assertEquals(-20.0 + 6.0, levelDb(out, 1_000.0, 0.3, 1.0), 0.3)
        assertEquals(-20.0, levelDb(out, 3_000.0, 0.3, 1.0), 0.3)
    }

    @Test
    fun masterChainCompressesSumAndReportsReduction() {
        var master = MasterBus()
        val comp = master.effects.first { it.type == EffectType.COMPRESSOR }
        master = master.copy(
            effects = master.effects.map {
                if (it.id == comp.id) it.copy(enabled = true, params = mapOf("threshold" to -20f, "ratio" to 4f, "knee" to 0f)) else it
            },
        )
        val p = project(master, "A1" to listOf(clip("c1", "a")))
        val mixer = AudioMixer(rate)
        val out = render(mixer, p, mapOf("a" to sine(500.0, 0.316f)), 1.5) // −10 dBFS
        assertEquals(-17.5, levelDb(out, 500.0, 1.0, 1.5), 0.7)
        assertTrue(mixer.meters.effectReduction(EffectTargets.MASTER, comp.id) < -5f)
    }

    @Test
    fun masterLimiterHoldsCeilingOfHotMix() {
        val clips = (1..4).map { "A$it" to listOf(clip("c$it", "a")) }.toTypedArray()
        val mixer = AudioMixer(rate)
        val out = render(mixer, project(MasterBus(), *clips), mapOf("a" to sine(440.0, 0.5f)), 0.5)
        val ceiling = Math.pow(10.0, -1.0 / 20).toFloat() // Standard: −1 dBFS
        assertTrue("Spitze ${out.maxOf { abs(it) }}", out.maxOf { abs(it) } <= ceiling + 1e-5f)
        assertTrue(mixer.meters.effectReduction(EffectTargets.MASTER, "master-limiter") < -6f)
    }

    @Test
    fun latencyIsCompensatedSoClipsStayInSync() {
        // Spur mit Rauschminderung (512 Frames) + Master-Limiter (72 Frames): Clipstart bleibt exakt
        val nr = AudioEffect("nr", EffectType.NOISE_REDUCTION, params = mapOf("reduction" to 0f))
        val startUs = 500_000L
        val p = project(MasterBus(), "A1" to listOf(clip("c", "a", startUs = startUs))) { it.copy(effects = listOf(nr)) }
        val dc = FloatArrayPcmSource(FloatArray(rate * 4 * 2) { 0.5f })
        val mixer = AudioMixer(rate)
        val out = render(mixer, p, mapOf("a" to dc), 1.0)
        assertEquals(512 + 72, mixer.latencyFrames("A1"))
        val first = (0 until out.size / 2).first { abs(out[it * 2]) > 0.01f }
        val expected = (startUs * rate / 1_000_000).toInt()
        // Hann-Überlappung lässt den Einsatz über wenige Samples ansteigen
        assertTrue("Einsatz bei $first, erwartet $expected", abs(first - expected) <= 64)
        assertEquals(0.5f, out[(expected + 2_000) * 2], 0.01f)
    }

    @Test
    fun effectOrderChangesSoundAndBypassIsTransparent() {
        val dist = AudioEffect("d", EffectType.DISTORTION, params = mapOf("drive" to 24f, "output" to 0f))
        val gate = AudioEffect("g", EffectType.NOISE_GATE, params = mapOf("threshold" to -30f))
        val base = project(plain, "A1" to listOf(clip("c", "a"))) { it.copy(effects = listOf(dist, gate)) }
        val quiet = mapOf("a" to sine(200.0, 0.02f)) // −34 dBFS: unter der Gate-Schwelle
        // Verzerrung zuerst: Signal wird laut → Gate öffnet. Gate zuerst: Gate schließt → Stille.
        val distFirst = render(AudioMixer(rate), base, quiet, 0.5)
        val moved = AudioEffectEdits.move(base.timeline, "A1", "g", -1)!!
        val gateFirst = render(AudioMixer(rate), base.copy(timeline = moved), quiet, 0.5)
        assertTrue(levelDb(distFirst, 200.0, 0.2, 0.5) > -15)
        assertTrue(levelDb(gateFirst, 200.0, 0.2, 0.5) < -60)
        // Beide umgehen → identisch zum trockenen Signal
        val off = AudioEffectEdits.setEnabled(AudioEffectEdits.setEnabled(base.timeline, "A1", "d", false)!!, "A1", "g", false)!!
        val dry = render(AudioMixer(rate), base.copy(timeline = off), quiet, 0.2)
        val ref = render(AudioMixer(rate), project(plain, "A1" to listOf(clip("c", "a"))) { it.copy(effects = emptyList()) }, quiet, 0.2)
        val diff = dry.indices.firstOrNull { dry[it] != ref[it] }
        assertTrue("Abweichung bei $diff: ${diff?.let { dry[it] }} vs ${diff?.let { ref[it] }}", diff == null)
    }

    @Test
    fun reverbTailContinuesAfterClipEndAndSeekClearsIt() {
        val reverb = AudioEffect("r", EffectType.REVERB, params = mapOf("size" to 80f, "mix" to 50f))
        val p = project(plain, "A1" to listOf(clip("c", "a", durationUs = 500_000))) { it.copy(effects = listOf(reverb)) }
        val mixer = AudioMixer(rate)
        val out = render(mixer, p, mapOf("a" to sine(600.0, 0.3f)), 1.5)
        var tail = 0.0
        for (i in (0.7 * rate).toInt() until (1.0 * rate).toInt()) tail = max(tail, abs(out[i * 2]).toDouble())
        assertTrue("Hallfahne nach Clipende ($tail)", tail > 0.01)
        // Sprung an eine stille Stelle: alter Hall darf nicht weiterklingen
        mixer.rampIn()
        val after = render(mixer, p, mapOf("a" to sine(600.0, 0.3f)), 0.2, from = (2.0 * rate).toLong())
        assertTrue(after.all { it == 0f })
    }
}
