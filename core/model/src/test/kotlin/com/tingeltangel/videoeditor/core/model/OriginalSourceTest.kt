package com.tingeltangel.videoeditor.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OriginalSourceTest {
    private fun video(id: String, seconds: Long = 10, w: Int = 3840, h: Int = 2160) =
        MediaAsset(id, "content://v/$id", id, MediaType.VIDEO, seconds * 1_000_000, width = w, height = h, frameRate = 30f, hasAudio = true, videoCodec = "video/hevc")

    private val audio = AudioSettings()

    @Test
    fun primaryIsTheVideoWithTheLargestShare() {
        val a = video("a", 4)
        val b = video("b", 10)
        var n = 0
        var t = TimelineOps.appendAsset(Timeline.default(), a) { "c${n++}" }
        t = TimelineOps.appendAsset(t, b) { "c${n++}" }
        val project = Project("p", "P", 0, 0, ProjectSettings(), t, listOf(a, b))
        val pick = OriginalSource.primary(project)!!
        assertEquals("b", pick.asset.id)
        assertTrue(pick.reason, pick.reason.startsWith("größter Anteil"))

        // Ohne Timeline-Video: nur eindeutig, wenn genau ein Video im Pool liegt
        val empty = Project("p", "P", 0, 0, ProjectSettings(), Timeline.default(), listOf(a))
        assertEquals("a", OriginalSource.primary(empty)!!.asset.id)
        val two = empty.copy(mediaPool = listOf(a, b))
        assertNull(OriginalSource.primary(two))
        assertTrue(OriginalSource.explainMissing(two).contains("nicht eindeutig"))
        assertTrue(OriginalSource.explainMissing(empty.copy(mediaPool = emptyList())).contains("kein Video"))
    }

    @Test
    fun exactSourceIsTakenOverCompletely() {
        val details = SourceDetails(
            "Clip", 3840, 2160, 30f, "video/hevc", videoBitrate = 42_000_000,
            audioMime = "audio/mp4a-latm", sampleRate = 48_000, channels = 2, audioBitrate = 256_000,
        )
        val r = OriginalSource.apply(details, "test", ExportSettings(fileName = "Mein Film"), audio)
        val s = r.settings
        assertEquals(Resolution(3840, 2160), s.size)
        assertEquals(ExportResolution.UHD, s.resolution)
        assertEquals(FrameRate.FPS_30, s.frameRate)
        assertEquals(VideoCodec.H265, s.codec)
        assertEquals(42_000_000, s.videoBitrate)
        assertEquals(48_000, s.audioSampleRate)
        assertEquals(AudioChannels.STEREO, s.audioChannels)
        assertEquals(256, s.audioBitrateKbps)
        assertEquals("Dateiname bleibt", "Mein Film", s.fileName)
        assertNull(s.validate())
        assertTrue("alles exakt: ${r.adjusted}", r.adjusted.isEmpty())
    }

    @Test
    fun nearestSupportedValuesAreUsedAndNamed() {
        // Hochkant 1081 × 1921 (ungerade), 120 fps, AV1, 32 kHz, 5.1, Opus 110 kbit/s, HDR
        val details = SourceDetails(
            "Zeitlupe", 1081, 1921, 120f, "video/av01", videoBitrate = 20_000_000, hdr = "HLG", bitDepth = 10,
            audioMime = "audio/opus", sampleRate = 32_000, channels = 6, audioBitrate = 110_000,
        )
        val r = OriginalSource.apply(details, "test", ExportSettings(), audio, codecAvailable = { it == VideoCodec.H264 })
        val s = r.settings
        assertEquals(Resolution(1080, 1920), s.size)
        assertEquals(FrameRate.FPS_60, s.frameRate)
        assertEquals(VideoCodec.H264, s.codec)
        assertEquals(44_100, s.audioSampleRate)
        assertEquals(AudioChannels.STEREO, s.audioChannels)
        assertEquals(96, s.audioBitrateKbps)
        val labels = r.adjusted.map { it.label }.toSet()
        for (l in listOf("Auflösung", "Bildrate", "Video-Codec", "Farbraum", "Abtastrate", "Audiokanäle", "Audiobitrate", "Audio-Codec")) {
            assertTrue("$l als angepasst markiert: $labels", l in labels)
        }
        assertTrue(r.items.first { it.label == "Bildrate" }.note!!.contains("60"))
        assertNull(s.validate())
    }

    @Test
    fun fractionalFrameRatesBecomeTheNearestWholeRateAndAreNamed() {
        val r = OriginalSource.apply(SourceDetails("NTSC", 1920, 1080, 29.97f, "video/avc", videoBitrate = 10_000_000), "t", ExportSettings(), audio)
        assertEquals(FrameRate.FPS_30, r.settings.frameRate)
        val item = r.items.first { it.label == "Bildrate" }
        assertFalse(item.exact)
        assertEquals("Export nur mit ganzzahligen Bildraten", item.note)
        // Audiobitrate 122 kbit/s → Stufe 128: als angepasst angezeigt
        val audio122 = OriginalSource.apply(SourceDetails("A", audioMime = "audio/mp4a-latm", sampleRate = 48_000, channels = 1, audioBitrate = 121_883), "t", ExportSettings(), audio)
        assertEquals(128, audio122.settings.audioBitrateKbps)
        assertFalse(audio122.items.first { it.label == "Audiobitrate" }.exact)
    }

    @Test
    fun codecChangeKeepsComparableQualityAndUnknownValuesDoNotCrash() {
        val hevc = SourceDetails("H", 1920, 1080, 30f, "video/hevc", videoBitrate = 6_000_000)
        val r = OriginalSource.apply(hevc, "t", ExportSettings(), audio, codecAvailable = { it == VideoCodec.H264 })
        assertEquals(VideoCodec.H264, r.settings.codec)
        assertEquals("6 Mbit/s H.265 ≈ 10 Mbit/s H.264", 10_000_000, r.settings.videoBitrate)

        // Fast nichts bekannt: keine Ausnahme, sinnvolle Vorgaben
        val unknown = OriginalSource.apply(SourceDetails("?"), "t", ExportSettings(frameRate = FrameRate.FPS_25), audio)
        assertEquals(FrameRate.FPS_25, unknown.settings.frameRate)
        assertEquals(ExportQuality.HIGH, unknown.settings.quality)
        assertNull(unknown.settings.videoBitrateKbps)
        assertNull(unknown.settings.validate())

        // Bitrate aus der Gesamtbitrate minus Ton
        val container = SourceDetails("C", 1280, 720, 25f, "video/avc", containerBitrate = 4_128_000, audioMime = "audio/mp4a-latm", audioBitrate = 128_000)
        assertEquals(4_000_000, container.effectiveVideoBitrate)
        assertEquals(4_000_000, OriginalSource.apply(container, "t", ExportSettings(), audio).settings.videoBitrate)
    }

    @Test
    fun deviceLimitsFallBackStepByStep() {
        val details = SourceDetails("4K60", 3840, 2160, 60f, "video/hevc", videoBitrate = 60_000_000)
        // Gerät: H.265 nur bis 1080p, H.264 4K nur bis 30 fps
        val check: (ExportSettings) -> String? = { s ->
            val ok = when (s.codec) {
                VideoCodec.H265 -> s.size.shortSide <= 1080
                VideoCodec.H264 -> s.size.shortSide <= 2160 && s.frameRate.fps <= 30.5
                VideoCodec.AV1, VideoCodec.VP9 -> false
            }
            if (ok) null else "zu groß"
        }
        val r = OriginalSource.apply(details, "t", ExportSettings(), audio, check = check)
        assertNull(check(r.settings))
        assertEquals("Auflösung bleibt, Bildrate sinkt zuerst", Resolution(3840, 2160), r.settings.size)
        assertEquals(30.0, r.settings.frameRate.fps, 0.01)
        assertEquals(VideoCodec.H264, r.settings.codec)
        val device = r.items.first { it.label == "Gerät" }
        assertFalse(device.exact)
        assertNotNull(device.note)
        // Bitrate mitgeführt: halbe Bildrate, H.264 statt H.265 → 60 · 0,5 / 0,6 = 50 Mbit/s
        assertEquals(50_000_000, r.settings.videoBitrate)
    }

    @Test
    fun exportSettingsOverridesAndLabels() {
        val s = ExportSettings(videoBitrateKbps = 12_345, audioSampleRate = 44_100, audioChannels = AudioChannels.MONO)
        assertEquals(12_345_000, s.videoBitrate)
        assertEquals(44_100, s.audioSampleRateFor(AudioSettings(48_000)))
        assertEquals(48_000, ExportSettings().audioSampleRateFor(AudioSettings(48_000)))
        assertEquals(AudioChannels.MONO, s.audioChannelsFor(AudioSettings()))
        assertNotNull(ExportSettings(audioSampleRate = 22_050).validate())
        assertNotNull(ExportSettings(videoBitrateKbps = 100).validate())
        assertEquals("16:9", OriginalSource.aspectLabel(1920, 1080))
        assertEquals("4:3", OriginalSource.aspectLabel(1440, 1080))
        assertEquals("29,97 fps", OriginalSource.fpsLabel(29.97))
        assertEquals("25 fps", OriginalSource.fpsLabel(25.0))
    }
}
