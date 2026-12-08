package com.tingeltangel.videoeditor.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class AudioMixTest {

    private fun clip(
        start: Long = 1_000_000,
        duration: Long = 4_000_000,
        sourceIn: Long = 0,
        gainDb: Float = 0f,
        fadeIn: Long = 0,
        fadeOut: Long = 0,
        keys: List<Keyframe> = emptyList(),
    ) = Clip("c", "a", "Ton", MediaType.AUDIO, start, duration, sourceIn, null, gainDb, fadeIn, fadeOut,
        keyframes = if (keys.isEmpty()) emptyMap() else mapOf(AnimProperty.VOLUME.key to keys))

    private fun near(expected: Float, actual: Float, tolerance: Float = 1e-3f) =
        assertTrue("erwartet $expected, war $actual", abs(expected - actual) <= tolerance)

    @Test
    fun dbConversion() {
        near(1f, AudioMath.dbToGain(0f))
        near(0.5012f, AudioMath.dbToGain(-6f))
        near(2f, AudioMath.dbToGain(6.0206f))
        assertEquals(0f, AudioMath.dbToGain(-60f))
        near(-6.0206f, AudioMath.gainToDb(0.5f))
    }

    @Test
    fun panLawIsUnityInCentreAndSilencesOppositeSide() {
        val (l0, r0) = AudioMath.panGains(0f)
        near(1f, l0); near(1f, r0)
        val (lL, rL) = AudioMath.panGains(-1f)
        near(1f, lL); near(0f, rL)
        val (lR, rR) = AudioMath.panGains(1f)
        near(0f, lR); near(1f, rR)
        // Halb rechts: rechts voll, links abgesenkt
        val (lh, rh) = AudioMath.panGains(0.5f)
        near(1f, rh)
        assertTrue(lh in 0.5f..0.8f)
    }

    @Test
    fun fadesUseEqualPowerCurve() {
        val c = clip(fadeIn = 1_000_000, fadeOut = 2_000_000)
        near(0f, c.fadeGainAt(1_000_000))
        near(0.7071f, c.fadeGainAt(1_500_000)) // halbe Einblendung: −3 dB
        near(1f, c.fadeGainAt(2_500_000))
        near(1f, c.fadeGainAt(3_000_000)) // Beginn Fade-Out
        near(0.7071f, c.fadeGainAt(4_000_000))
        near(0f, c.fadeGainAt(5_000_000))
    }

    @Test
    fun keyframesInterpolateInDbAndHoldOutside() {
        val c = clip(keys = listOf(Keyframe(1_000_000, 0f), Keyframe(3_000_000, -20f)))
        near(0f, c.envelopeDbAt(1_000_000)) // Quelle 0 s: vor erstem Keyframe
        near(0f, c.envelopeDbAt(2_000_000)) // Quelle 1 s
        near(-10f, c.envelopeDbAt(3_000_000)) // Quelle 2 s
        near(-20f, c.envelopeDbAt(4_500_000)) // nach letztem Keyframe gehalten
        // Gesamtgain = Clip-Lautstärke + Hüllkurve
        val loud = c.copy(gainDb = 6f)
        near(AudioMath.dbToGain(-4f), loud.gainAt(3_000_000))
    }

    @Test
    fun keyframesStayAnchoredToSourceWhenTrimming() {
        val c = clip(keys = listOf(Keyframe(2_000_000, -12f)))
        val t = TimelineOps.updateTrack(Timeline.default(), "A1") { it.copy(clips = listOf(c)) }
        val trimmed = ClipEdits.trim(t, setOf("c"), TrimEdge.START, 1_000_000, FrameRate.FPS_30, ClipEdits.SourceLimits.Unlimited)!!.timeline
        val after = trimmed.findClip("c")!!
        // Quellzeit 2 s lag vorher bei Timeline 3 s und liegt dort weiterhin
        assertEquals(listOf(3_000_000L), AudioEdits.keyframePositions(after))
        near(-12f, after.envelopeDbAt(3_000_000))
    }

    @Test
    fun splitKeepsFadesOutsideAndEnvelopeContinuous() {
        val c = clip(fadeIn = 500_000, fadeOut = 500_000, keys = listOf(Keyframe(0, 0f), Keyframe(4_000_000, -24f)))
        val t = TimelineOps.updateTrack(Timeline.default(), "A1") { it.copy(clips = listOf(c)) }
        var n = 0
        val split = TimelineOps.splitAt(t, 3_000_000, null) { "r${n++}" }
        val (left, right) = split.track("A1")!!.clips
        assertEquals(500_000L, left.fadeInUs); assertEquals(0L, left.fadeOutUs)
        assertEquals(0L, right.fadeInUs); assertEquals(500_000L, right.fadeOutUs)
        near(left.envelopeDbAt(2_999_999), right.envelopeDbAt(3_000_000), 0.01f)
    }

    @Test
    fun trimClampsFades() {
        val c = clip(duration = 4_000_000, fadeIn = 3_000_000, fadeOut = 1_000_000)
        val t = TimelineOps.updateTrack(Timeline.default(), "A1") { it.copy(clips = listOf(c)) }
        val trimmed = ClipEdits.trim(t, setOf("c"), TrimEdge.END, -2_000_000, FrameRate.FPS_30, ClipEdits.SourceLimits.Unlimited)!!.timeline.findClip("c")!!
        assertTrue(trimmed.fadeInUs + trimmed.fadeOutUs <= trimmed.durationUs)
    }

    @Test
    fun audioEditsGainFadesKeyframesPanMaster() {
        val t = TimelineOps.updateTrack(Timeline.default(), "A1") { it.copy(clips = listOf(clip())) }
        val gained = AudioEdits.setClipGain(t, setOf("c"), -6f)!!
        assertEquals(-6f, gained.findClip("c")!!.gainDb)
        assertEquals(-60f, AudioEdits.setClipGain(t, setOf("c"), -100f)!!.findClip("c")!!.gainDb)

        val faded = AudioEdits.setFades(gained, setOf("c"), 1_000_000, null)!!
        assertEquals(1_000_000L, faded.findClip("c")!!.fadeInUs)
        // Fade-Out länger als der Rest: Fade-In wird kürzer, neuer Wert hat Vorrang
        val both = AudioEdits.setFades(faded, setOf("c"), null, 3_500_000)!!.findClip("c")!!
        assertEquals(3_500_000L, both.fadeOutUs)
        assertEquals(500_000L, both.fadeInUs)

        val keyed = AudioEdits.addKeyframe(t, "c", 2_000_000, gainDb = -10f)!!
        val key = AudioEdits.keyframeAt(keyed.findClip("c")!!, 2_000_000, 1_000)
        assertNotNull(key)
        assertEquals(1_000_000L, key!!.sourceUs)
        val changed = AudioEdits.setKeyframeGain(keyed, "c", key, -3f)!!
        near(-3f, changed.findClip("c")!!.envelopeDbAt(2_000_000))
        val removed = AudioEdits.removeKeyframe(changed, "c", changed.findClip("c")!!.keys(AnimTarget.VOLUME).single())!!
        assertTrue(removed.findClip("c")!!.keyframes.isEmpty())
        assertNull("außerhalb des Clips", AudioEdits.addKeyframe(t, "c", 9_000_000))

        val panned = AudioEdits.setTrackPan(t, "A1", -2f)
        assertEquals(-1f, panned.track("A1")!!.pan)
        assertEquals(2f, AudioEdits.setTrackVolume(t, "A1", 5f).track("A1")!!.volume)
        val master = AudioEdits.setMaster(t) { it.copy(gainDb = -3f, limiter = false) }
        assertEquals(MasterBus(gainDb = -3f, limiter = false), master.master)

        val locked = TimelineOps.updateTrack(t, "A1") { it.copy(isLocked = true) }
        assertNull(AudioEdits.setClipGain(locked, setOf("c"), -6f))
    }
}
