package com.tingeltangel.videoeditor.engine.api.video

import com.tingeltangel.videoeditor.core.model.Clip
import com.tingeltangel.videoeditor.core.model.FrameRate
import com.tingeltangel.videoeditor.core.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InterpolationTimingTest {
    /** 30-fps-Quelle, 2 s. */
    private val pts30 = LongArray(60) { Math.round(it * 1_000_000.0 / 30) }

    /** Ausgabezeitpunkte eines Clips mit Tempo [speed] in einem 30-fps-Projekt (Quelle ab 0). */
    private fun choices(speed: Float, outputFrames: Int): List<FrameChoice> = (0 until outputFrames).map { k ->
        val clip = Clip("c", "a", "c", MediaType.VIDEO, 0, 10_000_000, speed = speed)
        InterpolationTiming.choose(pts30, clip.sourceOffset(k * FrameRate.FPS_30.frameDurationUs))
    }

    @Test
    fun quarterSpeedPutsThreeFramesBetweenEachPairAtTheRightTimes() {
        val c = choices(0.25f, 9)
        assertEquals(FrameChoice.Original(0), c[0])
        assertEquals(FrameChoice.Between(0, 1, 0.25f), (c[1] as FrameChoice.Between).copy(t = Math.round((c[1] as FrameChoice.Between).t * 100) / 100f))
        assertEquals(0.5f, (c[2] as FrameChoice.Between).t, 0.01f)
        assertEquals(0.75f, (c[3] as FrameChoice.Between).t, 0.01f)
        assertEquals(FrameChoice.Original(1), c[4])
        assertEquals(FrameChoice.Original(2), c[8])
    }

    @Test
    fun interpolatedShareFollowsSpeedAndFrameRates() {
        val step = { s: Float -> InterpolationTiming.gridStepUs(s, FrameRate.FPS_30) }
        // 30-fps-Quelle in 30-fps-Projekt: 50 % → jedes zweite Bild neu, 25 % → drei von vier, 10 % → neun von zehn
        assertEquals(0.5f, InterpolationTiming.interpolatedShare(pts30, 0, 1_000_000, step(0.5f)), 0.03f)
        assertEquals(0.75f, InterpolationTiming.interpolatedShare(pts30, 0, 1_000_000, step(0.25f)), 0.03f)
        assertEquals(0.9f, InterpolationTiming.interpolatedShare(pts30, 0, 1_000_000, step(0.1f)), 0.03f)
        assertEquals(2f / 3f, InterpolationTiming.interpolatedShare(pts30, 0, 1_000_000, step(1f / 3f)), 0.03f)
        // 60-fps-Quelle bei 50 % in 30 fps: alle Bilder vorhanden, keine Zwischenbilder
        val pts60 = LongArray(120) { Math.round(it * 1_000_000.0 / 60) }
        assertEquals(0f, InterpolationTiming.interpolatedShare(pts60, 0, 1_000_000, step(0.5f)), 0.001f)
        // 120-fps-Quelle bei 25 %: ebenfalls keine
        val pts120 = LongArray(240) { Math.round(it * 1_000_000.0 / 120) }
        assertEquals(0f, InterpolationTiming.interpolatedShare(pts120, 0, 1_000_000, step(0.25f)), 0.001f)
    }

    @Test
    fun variableFrameRateUsesRealTimestamps() {
        // Ungleichmäßige Abstände (Handy-Videos mit variabler Bildrate)
        val pts = longArrayOf(0, 30_000, 70_000, 100_000)
        assertEquals(FrameChoice.Between(1, 2, 0.5f), InterpolationTiming.choose(pts, 50_000))
        assertEquals(FrameChoice.Original(2), InterpolationTiming.choose(pts, 70_400))
        assertEquals(FrameChoice.Original(3), InterpolationTiming.choose(pts, 500_000))
        assertEquals(FrameChoice.Original(0), InterpolationTiming.choose(pts, -5))
    }

    @Test
    fun gridAndActivation() {
        assertEquals(8_333L, InterpolationTiming.gridStepUs(0.25f, FrameRate.FPS_30))
        assertEquals(12L, InterpolationTiming.gridIndex(100_000, 8_333))
        val video = Clip("c", "a", "c", MediaType.VIDEO, 0, 1_000_000, speed = 0.5f, interpolateFrames = true)
        assertTrue(InterpolationTiming.isActive(video))
        assertFalse("100 %: keine Zeitlupe", InterpolationTiming.isActive(video.copy(speed = 1f)))
        assertFalse("schneller", InterpolationTiming.isActive(video.copy(speed = 2f)))
        assertFalse("aus", InterpolationTiming.isActive(video.copy(interpolateFrames = false)))
        assertFalse("Ton", InterpolationTiming.isActive(video.copy(type = MediaType.AUDIO)))
        assertTrue(InterpolationTiming.isSceneCut(FrameDifference(1.07f, 50.5f)))
        assertTrue("Schnitt im Testvideo", InterpolationTiming.isSceneCut(FrameDifference(0.552f, 36.2f)))
        assertFalse("schnelle Bewegung", InterpolationTiming.isSceneCut(FrameDifference(0.02f, 24.3f)))
        assertFalse("Blende", InterpolationTiming.isSceneCut(FrameDifference(0.97f, 28.2f)))
    }
}
