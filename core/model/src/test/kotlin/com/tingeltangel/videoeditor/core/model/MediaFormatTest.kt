package com.tingeltangel.videoeditor.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MediaFormatTest {

    @Test
    fun detectsAllSupportedFormatsByExtension() {
        val expected = mapOf(
            "Urlaub.MP4" to MediaFileFormat.MP4,
            "iphone.mov" to MediaFileFormat.MOV,
            "voice.wav" to MediaFileFormat.WAV,
            "song.mp3" to MediaFileFormat.MP3,
            "track.aac" to MediaFileFormat.AAC,
            "memo.m4a" to MediaFileFormat.AAC,
            "foto.JPEG" to MediaFileFormat.JPEG,
            "foto.jpg" to MediaFileFormat.JPEG,
            "logo.png" to MediaFileFormat.PNG,
        )
        expected.forEach { (name, format) -> assertEquals(name, format, MediaFileFormat.detect(null, name)) }
    }

    @Test
    fun fallsBackToMimeType() {
        assertEquals(MediaFileFormat.MOV, MediaFileFormat.detect("video/quicktime", "Clip ohne Endung"))
        assertEquals(MediaFileFormat.WAV, MediaFileFormat.detect("audio/x-wav", null))
        assertEquals(MediaFileFormat.MP3, MediaFileFormat.detect("audio/mpeg; charset=binary", null))
        assertEquals(MediaFileFormat.AAC, MediaFileFormat.detect("audio/aac", ""))
    }

    @Test
    fun extensionWinsOverMimeType() {
        assertEquals(MediaFileFormat.MOV, MediaFileFormat.detect("video/mp4", "clip.mov"))
    }

    @Test
    fun rejectsUnsupportedFormats() {
        assertNull(MediaFileFormat.detect("video/x-matroska", "film.mkv"))
        assertNull(MediaFileFormat.detect("image/gif", "anim.gif"))
        assertNull(MediaFileFormat.detect(null, null))
    }

    @Test
    fun describesMedia() {
        val video = MediaAsset(
            id = "v", uri = "u", name = "Clip", type = MediaType.VIDEO, durationUs = 1,
            width = 1920, height = 1080, format = MediaFileFormat.MP4, frameRate = 25f,
        )
        val audio = MediaAsset(
            id = "a", uri = "u", name = "Song", type = MediaType.AUDIO, durationUs = 1,
            format = MediaFileFormat.MP3, sampleRate = 44_100, channelCount = 2,
        )
        assertEquals("MP4 · 1920 × 1080 · 25 fps", MediaInfo.summary(video))
        assertEquals("MP3 · 44,1 kHz · Stereo", MediaInfo.summary(audio))
        assertEquals("29,97 fps", MediaInfo.frameRate(29.97f))
        assertEquals("48 kHz", MediaInfo.sampleRate(48_000))
        assertEquals("2,4 MB", MediaInfo.fileSize(2_400_000))
        assertEquals("834 KB", MediaInfo.fileSize(834_000))
        assertEquals("1,5 Mbit/s", MediaInfo.bitrate(1_500_000))
        assertEquals("H.264", MediaInfo.codecLabel("video/avc"))
        assertEquals("AAC", MediaInfo.codecLabel("audio/mp4a-latm"))
    }

    @Test
    fun removingAnAssetRemovesAllItsClips() {
        var id = 0
        val asset = MediaAsset("a", "u", "Clip", MediaType.VIDEO, 2_000_000, hasAudio = true)
        var timeline = TimelineOps.appendAsset(Timeline.default(), asset, { "id${id++}" })
        timeline = TimelineOps.appendAsset(timeline, asset, { "id${id++}" })
        timeline = TimelineOps.updateTrack(timeline, "V1") { it.copy(isLocked = true) }
        assertEquals("Bild + Originalton zählen als eine Verwendung", 2, TimelineOps.usageCount(timeline, "a"))

        val result = TimelineOps.removeAsset(timeline, "a")
        assertEquals(0, TimelineOps.usageCount(result, "a"))
        assertEquals(true, result.isEmpty)
    }

    @Test
    fun oldProjectFilesStillLoad() {
        val legacy = """
            {"id":"p","name":"Alt","createdAt":1,"modifiedAt":2,
             "settings":{"resolution":{"width":1920,"height":1080}},
             "mediaPool":[{"id":"a","uri":"content://x","name":"Clip","type":"VIDEO","durationUs":5}]}
        """.trimIndent()
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        val project = json.decodeFromString(Project.serializer(), legacy)
        assertEquals(0L, project.revision)
        assertNull(project.mediaPool.single().format)
    }
}
