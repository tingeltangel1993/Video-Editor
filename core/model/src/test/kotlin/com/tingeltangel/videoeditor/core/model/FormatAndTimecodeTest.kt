package com.tingeltangel.videoeditor.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class FormatAndTimecodeTest {

    @Test
    fun resolutionsForPresets() {
        assertEquals(Resolution(1920, 1080), VideoFormats.resolution(AspectRatioPreset.LANDSCAPE_16_9, QualityPreset.FULL_HD))
        assertEquals(Resolution(2160, 3840), VideoFormats.resolution(AspectRatioPreset.PORTRAIT_9_16, QualityPreset.UHD))
        assertEquals(Resolution(1080, 1350), VideoFormats.resolution(AspectRatioPreset.PORTRAIT_4_5, QualityPreset.FULL_HD))
        assertEquals(Resolution(2520, 1080), VideoFormats.resolution(AspectRatioPreset.CINEMA_21_9, QualityPreset.FULL_HD))
        assertEquals(Resolution(720, 720), VideoFormats.resolution(AspectRatioPreset.SQUARE_1_1, QualityPreset.HD))
    }

    @Test
    fun presetsAreDetectedFromResolution() {
        val res = Resolution(1080, 1920)
        assertEquals(AspectRatioPreset.PORTRAIT_9_16, AspectRatioPreset.matching(res))
        assertEquals(QualityPreset.FULL_HD, QualityPreset.matching(res))
    }

    @Test
    fun frameRateLabels() {
        assertEquals("30 fps", FrameRate.FPS_30.label)
        assertEquals("23.976 fps", FrameRate.FPS_23_976.label)
        assertEquals("29.97 fps", FrameRate.FPS_29_97.label)
    }

    @Test
    fun timecodeFormatting() {
        assertEquals("00:00:00:00", Timecode.format(0, FrameRate.FPS_30))
        assertEquals("00:00:01:15", Timecode.format(1_500_000, FrameRate.FPS_30))
        assertEquals("01:02:03:12", Timecode.format(3_723_500_000, FrameRate.FPS_25))
        assertEquals("0:42", Timecode.formatDuration(42_900_000))
        assertEquals("1:00:05", Timecode.formatDuration(3_605_000_000))
    }

    @Test
    fun snapToFrameIsStable() {
        val rate = FrameRate.FPS_29_97
        for (us in longArrayOf(0, 1, 33_366, 33_367, 1_000_000, 123_456_789)) {
            val snapped = Timecode.snapToFrame(us, rate)
            assertEquals(snapped, Timecode.snapToFrame(snapped, rate))
            assertEquals(Timecode.frameIndex(us, rate), Timecode.frameIndex(snapped, rate))
        }
    }
}
