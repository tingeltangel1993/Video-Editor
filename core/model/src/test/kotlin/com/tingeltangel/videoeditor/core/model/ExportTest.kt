package com.tingeltangel.videoeditor.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportTest {

    @Test
    fun resolutionsForEveryAspect() {
        fun size(r: ExportResolution, a: AspectRatioPreset) = ExportSettings(resolution = r, aspect = a).size
        assertEquals(Resolution(1920, 1080), size(ExportResolution.FULL_HD, AspectRatioPreset.LANDSCAPE_16_9))
        assertEquals(Resolution(1080, 1920), size(ExportResolution.FULL_HD, AspectRatioPreset.PORTRAIT_9_16))
        assertEquals(Resolution(1080, 1080), size(ExportResolution.FULL_HD, AspectRatioPreset.SQUARE_1_1))
        assertEquals(Resolution(3840, 2160), size(ExportResolution.UHD, AspectRatioPreset.LANDSCAPE_16_9))
        assertEquals(Resolution(2160, 3840), size(ExportResolution.UHD, AspectRatioPreset.PORTRAIT_9_16))
        assertEquals(Resolution(2160, 2160), size(ExportResolution.UHD, AspectRatioPreset.SQUARE_1_1))
        // Individuell: gerade Kantenlängen
        assertEquals(Resolution(1280, 720), ExportSettings(resolution = ExportResolution.CUSTOM, customWidth = 1280, customHeight = 720).size)
        assertEquals(Resolution(642, 362), ExportSettings(resolution = ExportResolution.CUSTOM, customWidth = 641, customHeight = 361).size)
    }

    @Test
    fun validation() {
        assertNull(ExportSettings().validate())
        for (fps in ExportSettings.FRAME_RATES) assertNull(ExportSettings(frameRate = fps).validate())
        // 23,976 und 29,97 fps werden seit 1.5.0 angeboten (Originalquelle), 48 fps nicht
        assertNotNull(ExportSettings(frameRate = FrameRate(48)).validate())
        assertNotNull(ExportSettings(audioBitrateKbps = 999).validate())
        assertNotNull(ExportSettings(resolution = ExportResolution.CUSTOM, customWidth = 100, customHeight = 720).validate())
        assertNotNull(ExportSettings(resolution = ExportResolution.CUSTOM, customWidth = 8000, customHeight = 720).validate())
        assertNotNull(ExportSettings(aspect = AspectRatioPreset.CINEMA_21_9).validate())
        assertNull(ExportSettings(resolution = ExportResolution.CUSTOM, aspect = AspectRatioPreset.CINEMA_21_9, customWidth = 2560, customHeight = 1080).validate())
    }

    @Test
    fun bitratesAndSize() {
        val hd = ExportSettings()
        assertEquals((1920L * 1080 * 30 * 0.1).toInt(), hd.videoBitrate)
        assertEquals((1920L * 1080 * 30 * 0.1 * 0.6).toInt(), hd.copy(codec = VideoCodec.H265).videoBitrate)
        assertTrue(hd.copy(resolution = ExportResolution.UHD).videoBitrate > hd.videoBitrate * 3)
        assertTrue(hd.copy(quality = ExportQuality.HIGH).videoBitrate > hd.videoBitrate)
        assertEquals(500_000, ExportSettings(resolution = ExportResolution.CUSTOM, customWidth = 128, customHeight = 128, frameRate = FrameRate.FPS_24).videoBitrate)
        assertEquals(192_000, hd.audioBitrate)
        // 10 s: (6,22 + 0,192) Mbit/s × 10 s / 8 ≈ 8,1 MB
        val bytes = hd.estimatedBytes(10_000_000)
        assertTrue("$bytes", bytes in 7_900_000L..8_300_000L)
    }

    @Test
    fun framePlanIsExact() {
        assertEquals(0L, ExportPlan.frameCount(0, FrameRate.FPS_30))
        assertEquals(120L, ExportPlan.frameCount(4_000_000, FrameRate.FPS_30))
        assertEquals(121L, ExportPlan.frameCount(4_000_001, FrameRate.FPS_30))
        assertEquals(96L, ExportPlan.frameCount(4_000_000, FrameRate.FPS_24))
        assertEquals(100L, ExportPlan.frameCount(4_000_000, FrameRate.FPS_25))
        assertEquals(200L, ExportPlan.frameCount(4_000_000, FrameRate.FPS_50))
        assertEquals(240L, ExportPlan.frameCount(4_000_000, FrameRate.FPS_60))
        assertEquals(0L, ExportPlan.frameTimeUs(0, FrameRate.FPS_30))
        assertEquals(33_334L, ExportPlan.frameTimeUs(1, FrameRate.FPS_30))
        assertEquals(1_000_000L, ExportPlan.frameTimeUs(30, FrameRate.FPS_30))
        assertEquals(1_000_000L, ExportPlan.frameTimeUs(60, FrameRate.FPS_60))
        assertEquals(40_000L, ExportPlan.frameTimeUs(1, FrameRate.FPS_25))
        assertEquals(1_001_000L, ExportPlan.frameTimeUs(30, FrameRate.FPS_29_97))
        // Bildzeit liegt im Bild, das die Vorschau an dieser Stelle zeigt
        for (fps in ExportSettings.FRAME_RATES + FrameRate.FPS_29_97) {
            for (i in 0L until 300L) assertEquals(i, Timecode.frameIndex(ExportPlan.frameTimeUs(i, fps), fps))
        }
        assertEquals(192_000L, ExportPlan.audioFrames(4_000_000, 48_000))
    }

    @Test
    fun remainingTimeAndFileNames() {
        assertNull(ExportPlan.remainingMs(100, 0.5))
        assertNull(ExportPlan.remainingMs(10_000, 0.01))
        assertEquals(10_000L, ExportPlan.remainingMs(10_000, 0.5))
        assertEquals(30_000L, ExportPlan.remainingMs(10_000, 0.25))
        assertEquals(0L, ExportPlan.remainingMs(10_000, 1.0))
        assertEquals("Urlaub 2026_ Teil 1", ExportPlan.safeFileName("Urlaub 2026/ Teil 1"))
        assertEquals("Export", ExportPlan.safeFileName("..."))
    }

    @Test
    fun defaultsFollowTheProject() {
        fun project(res: Resolution, fps: FrameRate) = Project("p", "P", 0, 0, ProjectSettings(resolution = res, frameRate = fps))
        assertEquals(ExportSettings(), ExportSettings.defaultsFor(project(Resolution(1920, 1080), FrameRate.FPS_30)))
        val vertical = ExportSettings.defaultsFor(project(Resolution(1080, 1920), FrameRate.FPS_25))
        assertEquals(Resolution(1080, 1920), vertical.size)
        assertEquals(FrameRate.FPS_25, vertical.frameRate)
        assertEquals(Resolution(3840, 2160), ExportSettings.defaultsFor(project(Resolution(3840, 2160), FrameRate.FPS_60)).size)
        val cinema = ExportSettings.defaultsFor(project(Resolution(2560, 1080), FrameRate.FPS_29_97))
        assertEquals(ExportResolution.CUSTOM, cinema.resolution)
        assertEquals(Resolution(2560, 1080), cinema.size)
        assertEquals(FrameRate.FPS_29_97, cinema.frameRate)
    }
}
