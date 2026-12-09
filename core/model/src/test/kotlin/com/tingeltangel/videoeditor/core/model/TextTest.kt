package com.tingeltangel.videoeditor.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TextTest {
    private var n = 0
    private fun id() = "c${n++}"
    private fun project(t: Timeline = Timeline.default()) = Project("p", "P", 0, 0, ProjectSettings(), t)

    @Test
    fun textTracksSitAboveVideoAndSubtitlesOnTop() {
        var t = Timeline.default()
        t = TextEdits.addText(t, "Hallo", 0, newId = ::id).first
        t = SubtitleEdits.addAt(t, 0, "Untertitel", newId = ::id)!!.first
        t = TimelineOps.addTrack(t, TrackType.TEXT)
        t = TimelineOps.addTrack(t, TrackType.VIDEO)
        assertEquals(listOf("S1", "T2", "T1", "V5", "V4", "V3", "V2", "V1", "A1", "A2", "A3", "A4"), t.tracks.map { it.id })
        // Nur eine Untertitelspur
        assertEquals(t, TimelineOps.addTrack(t, TrackType.SUBTITLE))
        // Text- und Untertitelspuren dürfen ganz weg
        assertTrue(TimelineOps.canRemoveTrack(t, "S1"))
        assertTrue(TimelineOps.canRemoveTrack(TimelineOps.removeTrack(t, "T2"), "T1"))
    }

    @Test
    fun addTextUsesFreeTrackOrCreatesOne() {
        var t = Timeline.default()
        val (t1, a) = TextEdits.addText(t, "A", 1_000_000, newId = ::id)
        val (t2, b) = TextEdits.addText(t1, "B", 2_000_000, newId = ::id) // überlappt A → neue Spur
        val (t3, c) = TextEdits.addText(t2, "C", 5_000_000, newId = ::id) // frei auf T1
        t = t3
        assertEquals("T1", t.trackOf(a)!!.id)
        assertEquals("T2", t.trackOf(b)!!.id)
        assertEquals("T1", t.trackOf(c)!!.id)
        val clip = t.findClip(a)!!
        assertEquals(MediaType.TEXT, clip.type)
        assertEquals("A", clip.text!!.text)
        assertEquals(TextEdits.DEFAULT_DURATION_US, clip.durationUs)
    }

    @Test
    fun textClipsMoveTrimSplitAndDeleteLikeOtherClips() {
        val (t0, a) = TextEdits.addText(Timeline.default(), "Titel", 0, newId = ::id)
        // Verlängern ohne Quellgrenze
        val longer = ClipEdits.trim(t0, setOf(a), TrimEdge.END, 7_000_000, FrameRate.FPS_30, ClipEdits.SourceLimits.of(project(t0)))!!.timeline
        assertEquals(10_000_000L, longer.findClip(a)!!.durationUs)
        val moved = TimelineOps.moveClip(longer, a, "T1", 2_000_000)!!
        assertEquals(2_000_000L, moved.findClip(a)!!.startUs)
        val split = TimelineOps.splitAt(moved, 5_000_000, setOf(a), ::id)
        assertEquals(2, split.track("T1")!!.clips.size)
        assertTrue(split.track("T1")!!.clips.all { it.text!!.text == "Titel" })
        val deleted = ClipEdits.delete(split, split.track("T1")!!.clips.map { it.id }.toSet())!!
        assertTrue(deleted.track("T1")!!.clips.isEmpty())
    }

    @Test
    fun styleAndTextUpdatesAreClampedAndRenameClip() {
        val (t0, a) = TextEdits.addText(Timeline.default(), "Alt", 0, newId = ::id)
        val t1 = TextEdits.setText(t0, a, "Neuer Titel\nzweite Zeile")!!
        assertEquals("Neuer Titel", t1.findClip(a)!!.name)
        val t2 = TextEdits.setStyle(t1, setOf(a)) { it.copy(sizePt = 9999f, bold = true, lineSpacing = 0.1f) }!!
        val style = t2.findClip(a)!!.text!!.style
        assertEquals(TextStyle.MAX_SIZE, style.sizePt, 0f)
        assertEquals(TextStyle.MIN_LINE_SPACING, style.lineSpacing, 0f)
        assertTrue(style.bold)
        // Keine Änderung → null
        assertNull(TextEdits.setStyle(t2, setOf(a)) { it })
        // Gesperrte Spur
        val locked = TimelineOps.updateTrack(t2, "T1") { it.copy(isLocked = true) }
        assertNull(TextEdits.setText(locked, a, "x"))
    }

    @Test
    fun keyframesAnimatePositionScaleAndOpacity() {
        val (t0, a) = TextEdits.addText(Timeline.default(), "K", 0, durationUs = 2_000_000, newId = ::id)
        var t = KeyframeEdits.setKey(t0, a, AnimTarget.OPACITY, 0, 0f)!!
        t = KeyframeEdits.setKey(t, a, AnimTarget.OPACITY, 1_000_000, 1f)!!
        t = KeyframeEdits.setKey(t, a, AnimTarget.POSITION, 0, -0.5f, 0.2f)!!
        t = KeyframeEdits.setKey(t, a, AnimTarget.POSITION, 1_000_000, 0.5f, 0.2f)!!
        val clip = t.findClip(a)!!
        val mid = TextRendering.frameAt(clip, 500_000, SubtitleStyle())!!
        assertEquals(0.5f, mid.transform.opacity, 0.01f)
        assertEquals(0f, mid.transform.positionX, 0.01f)
        assertEquals(0.2f, mid.transform.positionY, 0.01f)
        // Ganz durchsichtig → nichts zu zeichnen
        assertNull(TextRendering.frameAt(clip, 0, SubtitleStyle()))
    }

    @Test
    fun fadeSlideZoomAndTypewriter() {
        val (t0, a) = TextEdits.addText(Timeline.default(), "Schreibmaschine", 0, durationUs = 4_000_000, newId = ::id)
        val fade = TextEdits.setAnimation(t0, setOf(a), entering = true, animation = TextAnimation.FADE, durationUs = 1_000_000)!!
        val fadeOut = TextEdits.setAnimation(fade, setOf(a), entering = false, animation = TextAnimation.FADE, durationUs = 1_000_000)!!
        val clip = fadeOut.findClip(a)!!
        assertEquals(0.25f, TextRendering.frameAt(clip, 250_000, SubtitleStyle())!!.transform.opacity, 0.01f)
        assertEquals(1f, TextRendering.frameAt(clip, 2_000_000, SubtitleStyle())!!.transform.opacity, 0.01f)
        assertEquals(0.5f, TextRendering.frameAt(clip, 3_500_000, SubtitleStyle())!!.transform.opacity, 0.01f)
        assertNull(TextRendering.frameAt(clip, 4_000_000, SubtitleStyle()))

        val typed = TextEdits.setAnimation(t0, setOf(a), true, TextAnimation.TYPEWRITER, 1_000_000)!!.findClip(a)!!
        assertEquals("Schreib", TextRendering.frameAt(typed, 500_000, SubtitleStyle())!!.text.take(7))
        assertEquals("Schreibmaschine", TextRendering.frameAt(typed, 1_500_000, SubtitleStyle())!!.text)

        val slide = TextEdits.setAnimation(t0, setOf(a), true, TextAnimation.SLIDE_UP, 1_000_000)!!.findClip(a)!!
        assertTrue(TextRendering.frameAt(slide, 100_000, SubtitleStyle())!!.transform.positionY < 0f)
        val zoom = TextEdits.setAnimation(t0, setOf(a), true, TextAnimation.ZOOM, 1_000_000)!!.findClip(a)!!
        assertTrue(TextRendering.frameAt(zoom, 100_000, SubtitleStyle())!!.transform.scale < 1f)
    }

    @Test
    fun subtitlesUseGlobalStyleUntilFormattedIndividually() {
        val global = SubtitleStyle(TextStyle.SUBTITLE.copy(color = 0xFFFFFF00.toInt()), positionY = -0.3f)
        val (t0, s) = SubtitleEdits.addAt(Timeline.default(), 1_000_000, "Hallo", newId = ::id)!!
        val clip = t0.findClip(s)!!
        val frame = TextRendering.frameAt(clip, 1_500_000, global)!!
        assertEquals(0xFFFFFF00.toInt(), frame.style.color)
        assertEquals(-0.3f, frame.transform.positionY, 0f)
        // Keine Keyframes für global formatierte Untertitel
        assertTrue(KeyframeEdits.targets(clip).isEmpty())
        val own = SubtitleEdits.setUseGlobal(t0, setOf(s), false, global)!!
        val ownClip = own.findClip(s)!!
        assertFalse(ownClip.text!!.useGlobalStyle)
        assertEquals(0xFFFFFF00.toInt(), ownClip.text!!.style.color)
        val changed = TextEdits.setStyle(own, setOf(s)) { it.copy(color = TextStyle.WHITE) }!!
        assertEquals(TextStyle.WHITE, TextRendering.frameAt(changed.findClip(s)!!, 1_500_000, global)!!.style.color)
    }

    @Test
    fun recognizedSegmentsBecomeNonOverlappingSubtitles() {
        val segments = listOf(
            SubtitleEdits.Segment(0, 2_000_000, " Hallo  Welt "),
            SubtitleEdits.Segment(1_500_000, 3_000_000, "zweiter"),
            SubtitleEdits.Segment(3_000_000, 3_050_000, "zu kurz"),
            SubtitleEdits.Segment(4_000_000, 5_000_000, ""),
        )
        val (t, ids) = SubtitleEdits.addSegments(Timeline.default(), segments, newId = ::id)!!
        val subs = SubtitleEdits.subtitles(t)
        assertEquals(2, ids.size)
        assertEquals("Hallo Welt", subs[0].text!!.text)
        assertEquals(1_500_000L, subs[0].endUs) // endet beim Beginn des nächsten
        assertEquals(1_500_000L, subs[1].startUs)
        assertTrue(subs.all { it.text!!.useGlobalStyle })
        // Erneute Erkennung ersetzt den Bereich
        val (t2, _) = SubtitleEdits.addSegments(t, listOf(SubtitleEdits.Segment(0, 1_000_000, "neu")), replaceRange = 0L..10_000_000L, newId = ::id)!!
        assertEquals(listOf("neu"), SubtitleEdits.subtitles(t2).map { it.text!!.text })
    }

    @Test
    fun splitMergeShiftAndRetime() {
        val (t0, ids) = SubtitleEdits.addSegments(
            Timeline.default(),
            listOf(SubtitleEdits.Segment(1_000_000, 3_000_000, "eins zwei drei vier"), SubtitleEdits.Segment(5_000_000, 6_000_000, "fünf")),
            newId = ::id,
        )!!
        val (t1, parts) = SubtitleEdits.split(t0, ids[0], 2_000_000, newId = ::id)!!
        val a = t1.findClip(parts.first)!!
        val b = t1.findClip(parts.second)!!
        assertEquals("eins zwei", a.text!!.text)
        assertEquals("drei vier", b.text!!.text)
        assertEquals(2_000_000L, a.endUs)
        assertEquals(2_000_000L, b.startUs)
        // Zusammenführen
        val (t2, merged) = SubtitleEdits.merge(t1, setOf(parts.first, parts.second))!!
        assertEquals("eins zwei drei vier", t2.findClip(merged)!!.text!!.text)
        assertEquals(1_000_000L to 3_000_000L, t2.findClip(merged)!!.let { it.startUs to it.endUs })
        // Zeiten setzen: Nachbar begrenzt das Ende
        val t3 = SubtitleEdits.setTimes(t2, merged, 500_000, 9_000_000)!!
        assertEquals(500_000L to 5_000_000L, t3.findClip(merged)!!.let { it.startUs to it.endUs })
        // Verschieben: Überlappung wird abgelehnt
        assertNull(SubtitleEdits.shift(t3, setOf(merged), 1_000_000))
        val t4 = SubtitleEdits.shift(t3, setOf(merged), -500_000)!!
        assertEquals(0L, t4.findClip(merged)!!.startUs)
        assertNull(SubtitleEdits.shift(t4, setOf(merged), -1))
    }

    @Test
    fun srtRoundTrip() {
        val (t, _) = SubtitleEdits.addSegments(
            Timeline.default(),
            listOf(SubtitleEdits.Segment(1_234_000, 3_500_000, "Erste Zeile\nzweite Zeile"), SubtitleEdits.Segment(3_661_001_000, 3_662_000_000, "Später")),
            newId = ::id,
        )!!
        val srt = Srt.format(SubtitleEdits.subtitles(t))
        assertTrue(srt, srt.startsWith("1\r\n00:00:01,234 --> 00:00:03,500\r\nErste Zeile\r\nzweite Zeile\r\n\r\n2\r\n01:01:01,001 --> 01:01:02,000\r\nSpäter"))
        val parsed = Srt.parse(srt)
        assertEquals(2, parsed.size)
        assertEquals(1_234_000L, parsed[0].startUs)
        assertEquals("Erste Zeile\nzweite Zeile", parsed[0].text)
        assertEquals(3_661_001_000L, parsed[1].startUs)
        // Formatierungs-Tags und BOM werden entfernt
        assertEquals("fett", Srt.parse("﻿1\n00:00:00,000 --> 00:00:01,000\n<b>fett</b>\n")[0].text)
    }

    @Test
    fun layersDrawTextTracksBottomUpThenSubtitlesAndRespectVisibility() {
        var t = TextEdits.addText(Timeline.default(), "unten", 0, newId = ::id).first
        t = TextEdits.addText(t, "oben", 0, newId = ::id).first
        t = SubtitleEdits.addAt(t, 0, "Untertitel", newId = ::id)!!.first
        val p = project(t)
        assertEquals(listOf("unten", "oben", "Untertitel"), TextRendering.layersAt(p, 1_000_000).map { it.text })
        val hidden = p.copy(timeline = TimelineOps.updateTrack(t, "S1") { it.copy(isVisible = false) })
        assertEquals(listOf("unten", "oben"), TextRendering.layersAt(hidden, 1_000_000).map { it.text })
    }

    @Test
    fun exportCombinationsAndAudioOnlySettings() {
        assertEquals(listOf(VideoCodec.VP9), VideoContainer.WEBM.codecs)
        assertEquals(AudioCodec.OPUS, VideoContainer.WEBM.audioCodec)
        assertNotNull(ExportSettings(container = VideoContainer.WEBM, codec = VideoCodec.H264).validate())
        assertNull(ExportSettings(container = VideoContainer.MKV, codec = VideoCodec.VP9).validate())
        assertEquals("mov", ExportSettings(container = VideoContainer.MOV).extension)
        val mp3 = ExportSettings(kind = ExportKind.AUDIO, audioFormat = AudioFileFormat.MP3, mp3BitrateKbps = 320)
        assertNull(mp3.validate())
        assertEquals("mp3", mp3.extension)
        assertEquals(40_400_000.0, mp3.estimatedBytes(1_000_000_000L).toDouble(), 50_000.0)
        assertNotNull(mp3.copy(mp3BitrateKbps = 160).validate())
        val wav = ExportSettings(kind = ExportKind.AUDIO, audioFormat = AudioFileFormat.WAV, wavEncoding = WavEncoding.PCM_24, audioSampleRate = 44_100, audioChannels = AudioChannels.MONO)
        assertEquals(44_100L * 3 * 10 + 44, wav.estimatedBytes(10_000_000L))
    }
}
