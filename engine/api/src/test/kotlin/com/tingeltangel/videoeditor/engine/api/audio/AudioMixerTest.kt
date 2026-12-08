package com.tingeltangel.videoeditor.engine.api.audio

import com.tingeltangel.videoeditor.core.model.Clip
import com.tingeltangel.videoeditor.core.model.MasterBus
import com.tingeltangel.videoeditor.core.model.MediaType
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.ProjectSettings
import com.tingeltangel.videoeditor.core.model.Timeline
import com.tingeltangel.videoeditor.core.model.TimelineOps
import com.tingeltangel.videoeditor.core.model.Track
import com.tingeltangel.videoeditor.core.model.AnimProperty
import com.tingeltangel.videoeditor.core.model.Easing
import com.tingeltangel.videoeditor.core.model.Keyframe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/** Mixer mit Gleichspannungs- und Sinusquellen: jede Stufe der Signalkette einzeln geprüft. */
class AudioMixerTest {

    private val rate = 48_000
    private val block = 480 // 10 ms

    /** Gleichspannung [level] auf beiden Kanälen, [seconds] lang. */
    private fun dc(level: Float, seconds: Double = 4.0) =
        FloatArrayPcmSource(FloatArray((rate * seconds).toInt() * 2) { level })

    private fun sine(freq: Double, amplitude: Float, seconds: Double = 4.0) =
        FloatArrayPcmSource(FloatArray((rate * seconds).toInt() * 2) { i -> (amplitude * sin(2 * PI * freq * (i / 2) / rate)).toFloat() })

    /** Master ohne Effektkette: prüft den reinen Mischpfad (Effekte: MixerEffectsTest). */
    private fun plainBus(gainDb: Float = 0f, isMuted: Boolean = false, limiter: Boolean = true) =
        MasterBus(gainDb, isMuted, limiter, effects = emptyList())

    private fun clip(id: String, asset: String, startUs: Long = 0, durationUs: Long = 3_000_000, configure: (Clip) -> Clip = { it }) =
        configure(Clip(id, asset, id, MediaType.AUDIO, startUs, durationUs))

    private fun project(master: MasterBus = plainBus(), vararg tracks: Pair<String, List<Clip>>, trackConfig: (Track) -> Track = { it }): Project {
        var t = Timeline.default().copy(master = master)
        for ((id, clips) in tracks) t = TimelineOps.updateTrack(t, id) { trackConfig(it.copy(clips = clips)) }
        return Project("p", "Test", 0, 0, ProjectSettings(), t, emptyList())
    }

    /** Rendert [seconds] Sekunden ab [fromFrame] in Blöcken. */
    private fun render(mixer: AudioMixer, plan: MixPlan, sources: Map<String, PcmSource>, seconds: Double, fromFrame: Long = 0): FloatArray {
        val total = (rate * seconds).toInt()
        val out = FloatArray(total * 2)
        val buf = FloatArray(block * 2)
        var done = 0
        while (done < total) {
            val n = minOf(block, total - done)
            mixer.render(plan, { sources[it] }, fromFrame + done, buf, n)
            System.arraycopy(buf, 0, out, done * 2, n * 2)
            done += n
        }
        return out
    }

    private fun near(expected: Float, actual: Float, tolerance: Float = 0.002f, what: String = "") =
        assertTrue("$what erwartet $expected, war $actual", abs(expected - actual) <= tolerance)

    @Test
    fun tracksAreSummed() {
        val p = project(plainBus(), "A1" to listOf(clip("c1", "a")), "A2" to listOf(clip("c2", "b")))
        val out = render(AudioMixer(rate), MixPlan.build(p, rate), mapOf("a" to dc(0.3f), "b" to dc(0.2f)), 0.5)
        near(0.5f, out[1000]); near(0.5f, out[1001])
    }

    @Test
    fun clipGainTrackVolumeAndMasterGainMultiply() {
        val p = project(plainBus(gainDb = -6.0206f), "A1" to listOf(clip("c", "a") { it.copy(gainDb = -6.0206f) })) { it.copy(volume = 0.5f) }
        val out = render(AudioMixer(rate), MixPlan.build(p, rate), mapOf("a" to dc(0.8f)), 0.2)
        near(0.8f * 0.5f * 0.5f * 0.5f, out[2000])
    }

    @Test
    fun muteAndSolo() {
        val muted = project(plainBus(), "A1" to listOf(clip("c", "a"))) { it.copy(isMuted = true) }
        assertTrue(render(AudioMixer(rate), MixPlan.build(muted, rate), mapOf("a" to dc(0.5f)), 0.1).all { it == 0f })

        var t = project(plainBus(), "A1" to listOf(clip("c1", "a")), "A2" to listOf(clip("c2", "b"))).timeline
        t = TimelineOps.updateTrack(t, "A2") { it.copy(isSolo = true) }
        val solo = Project("p", "Solo", 0, 0, ProjectSettings(), t, emptyList())
        val out = render(AudioMixer(rate), MixPlan.build(solo, rate), mapOf("a" to dc(0.3f), "b" to dc(0.2f)), 0.1)
        near(0.2f, out[500], what = "nur Solo-Spur")
        val masterMuted = project(plainBus(isMuted = true), "A1" to listOf(clip("c", "a")))
        assertTrue(render(AudioMixer(rate), MixPlan.build(masterMuted, rate), mapOf("a" to dc(0.5f)), 0.1).all { it == 0f })
    }

    @Test
    fun panning() {
        val left = project(plainBus(), "A1" to listOf(clip("c", "a"))) { it.copy(pan = -1f) }
        val out = render(AudioMixer(rate), MixPlan.build(left, rate), mapOf("a" to dc(0.5f)), 0.1)
        near(0.5f, out[1000], what = "links"); near(0f, out[1001], what = "rechts")
        val right = project(plainBus(), "A1" to listOf(clip("c", "a"))) { it.copy(pan = 1f) }
        val outR = render(AudioMixer(rate), MixPlan.build(right, rate), mapOf("a" to dc(0.5f)), 0.1)
        near(0f, outR[1000]); near(0.5f, outR[1001])
    }

    @Test
    fun clipsStartSampleAccurate() {
        // Clip beginnt bei Frame 1234 (Mitte eines Blocks)
        val startUs = 1234L * 1_000_000 / rate + 1
        assertEquals(1234L, MixPlan.usToFrames(startUs, rate))
        val p = project(plainBus(), "A1" to listOf(clip("c", "a", startUs = startUs)))
        val out = render(AudioMixer(rate), MixPlan.build(p, rate), mapOf("a" to dc(0.5f)), 0.1)
        assertEquals(0f, out[1233 * 2])
        near(0.5f, out[1234 * 2])
    }

    @Test
    fun sourceOffsetFollowsTrimmedInPoint() {
        // Quelle: Rampe, damit die Position eindeutig ist
        val ramp = FloatArrayPcmSource(FloatArray(rate * 2 * 2) { i -> (i / 2) / (rate * 2f) })
        val p = project(plainBus(), "A1" to listOf(clip("c", "a", durationUs = 1_000_000) { it.copy(sourceInUs = 500_000) }))
        val out = render(AudioMixer(rate), MixPlan.build(p, rate), mapOf("a" to ramp), 0.01)
        near(0.25f, out[0], 0.001f, "Quellzeit 0,5 s von 2 s")
    }

    @Test
    fun fadesAndKeyframes() {
        val fadeClip = project(plainBus(), "A1" to listOf(clip("c", "a", durationUs = 2_000_000) { it.copy(fadeInUs = 1_000_000, fadeOutUs = 500_000) }))
        val out = render(AudioMixer(rate), MixPlan.build(fadeClip, rate), mapOf("a" to dc(0.5f)), 2.0)
        near(0f, out[0], 0.01f, "Anfang")
        near(0.5f * 0.7071f, out[rate / 2 * 2], 0.005f, "halb eingeblendet")
        near(0.5f, out[rate * 2 + 400], 0.005f, "voll")
        near(0.5f * 0.7071f, out[(rate * 1.75).toInt() * 2], 0.005f, "halb ausgeblendet")
        assertTrue("Ende still", abs(out[(rate * 2 - 2) * 2]) < 0.01f)

        val keyed = project(plainBus(), "A1" to listOf(clip("c", "a") { it.copy(keyframes = mapOf(AnimProperty.VOLUME.key to listOf(Keyframe(0, 0f), Keyframe(2_000_000, -20f)))) }))
        val k = render(AudioMixer(rate), MixPlan.build(keyed, rate), mapOf("a" to dc(0.5f)), 2.5)
        near(0.5f, k[100], 0.005f)
        near(0.5f * 0.3162f, k[rate * 2], 0.005f, "−10 dB bei 1 s")
        near(0.05f, k[(rate * 2.2).toInt() * 2], 0.002f, "−20 dB gehalten")
    }

    @Test
    fun easedVolumeKeyframesAreSampleExactAndIndependentOfBlockSize() {
        // Musik beginnt laut (0 dB) und wird bis 3 s mit Ease In/Out auf −40 dB leiser
        val keys = listOf(Keyframe(0, 0f, easing = Easing.EASE_IN_OUT), Keyframe(3_000_000, -40f))
        val p = project(plainBus(limiter = false), "A1" to listOf(clip("c", "a", durationUs = 3_500_000) { it.copy(keyframes = mapOf(AnimProperty.VOLUME.key to keys)) }))
        val plan = MixPlan.build(p, rate)
        val source = mapOf("a" to dc(0.5f))
        fun renderBlocks(blockFrames: Int): FloatArray {
            val mixer = AudioMixer(rate, 2048)
            val total = rate * 3
            val out = FloatArray(total * 2)
            val buf = FloatArray(2048 * 2)
            var done = 0
            while (done < total) {
                val n = minOf(blockFrames, total - done)
                mixer.render(plan, { source[it] }, done.toLong(), buf, n)
                System.arraycopy(buf, 0, out, done * 2, n * 2)
                done += n
            }
            return out
        }
        val realtime = renderBlocks(256) // Echtzeit-Wiedergabe
        val offline = renderBlocks(2048) // Offline-Export
        val odd = renderBlocks(333)
        for (i in realtime.indices) {
            assertTrue("Sample $i: Echtzeit ${realtime[i]} ≠ Export ${offline[i]}", realtime[i] == offline[i] && odd[i] == offline[i])
        }
        // Pegel folgt der Ease-In/Out-Kurve in dB
        fun db(frame: Int) = 20f * kotlin.math.log10(realtime[frame * 2] / 0.5f)
        near(0f, db(10), 0.05f, "laut am Anfang")
        near(-40f * 0.0625f, db(rate * 3 / 4), 0.05f, "nach 0,75 s erst wenig leiser")
        near(-20f, db(rate * 3 / 2), 0.05f, "Mitte")
        near(-40f * 0.9375f, db(rate * 9 / 4), 0.05f, "langsam am Ende")
        // stetig leiser, ohne Sprünge
        var last = 1f
        for (f in 0 until rate * 3 step 64) {
            val v = realtime[f * 2]
            assertTrue("wird leiser bei $f", v <= last + 1e-6f)
            last = v
        }
    }

    @Test
    fun limiterPreventsClippingAndReportsReduction() {
        val clips = (1..4).map { "A$it" to listOf(clip("c$it", "a")) }.toTypedArray()
        val loud = project(plainBus(), *clips)
        val mixer = AudioMixer(rate)
        val out = render(mixer, MixPlan.build(loud, rate), mapOf("a" to sine(440.0, 0.5f)), 0.5)
        val peak = out.maxOf { abs(it) }
        assertTrue("Limiter hält −0,3 dBFS ($peak)", peak <= AudioMixer.LIMITER_CEILING + 0.001f)
        assertTrue("Pegelreduktion angezeigt", mixer.meters.gainReductionDb < -3f)
        assertFalse(mixer.meters.clipped)

        val noLimiter = project(plainBus(limiter = false), *clips)
        val raw = AudioMixer(rate)
        val clippedOut = render(raw, MixPlan.build(noLimiter, rate), mapOf("a" to sine(440.0, 0.5f)), 0.5)
        assertTrue(clippedOut.maxOf { abs(it) } <= 1f)
        assertTrue("Übersteuerung gemeldet", raw.meters.clipped)
    }

    @Test
    fun gainChangesAreSmoothedAcrossBlock() {
        val p = project(plainBus(), "A1" to listOf(clip("c", "a")))
        val mixer = AudioMixer(rate)
        val sources = mapOf<String, PcmSource>("a" to dc(0.5f))
        render(mixer, MixPlan.build(p, rate), sources, 0.05)
        val quiet = project(plainBus(), "A1" to listOf(clip("c", "a"))) { it.copy(volume = 0f) }
        val out = FloatArray(block * 2)
        mixer.render(MixPlan.build(quiet, rate), { sources[it] }, 2400, out, block)
        assertTrue("beginnt fast laut (${out[0]})", out[0] > 0.49f)
        near(0.25f, out[(block / 2 - 1) * 2], 0.01f, "Mitte des Blocks")
        near(0f, out[(block - 1) * 2], 0.002f, "endet still")
    }

    @Test
    fun rampInAndOutAvoidClicks() {
        val p = project(plainBus(), "A1" to listOf(clip("c", "a")))
        val mixer = AudioMixer(rate)
        mixer.rampIn()
        val out = render(mixer, MixPlan.build(p, rate), mapOf("a" to dc(0.5f)), 0.02)
        assertTrue("startet leise (${out[0]})", out[0] < 0.01f)
        near(0.5f, out[300 * 2])
        mixer.rampOut()
        val tail = render(mixer, MixPlan.build(p, rate), mapOf("a" to dc(0.5f)), 0.02, fromFrame = 960)
        assertTrue(tail[0] > 0.45f)
        assertEquals(0f, tail[(rate / 200 + 10) * 2])
        assertTrue(mixer.isSilencedAfterRampOut)
    }

    @Test
    fun metersPerTrackAndMaster() {
        val p = project(plainBus(), "A1" to listOf(clip("c1", "a")), "A2" to listOf(clip("c2", "b"))) { it }
        val mixer = AudioMixer(rate)
        render(mixer, MixPlan.build(p, rate), mapOf("a" to dc(0.5f), "b" to dc(0.25f)), 0.1)
        val m = mixer.meters
        near(-6.02f, m.tracks.getValue("A1").peakLeftDb, 0.05f, "A1")
        near(-12.04f, m.tracks.getValue("A2").peakLeftDb, 0.05f, "A2")
        near(-2.5f, m.master.peakLeftDb, 0.05f, "Master 0,75")
        assertEquals(ChannelMeter.SILENCE_DB, m.tracks.getValue("A3").peakLeftDb)
    }
}
