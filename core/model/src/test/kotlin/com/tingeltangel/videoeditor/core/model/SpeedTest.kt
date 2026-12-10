package com.tingeltangel.videoeditor.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeedTest {
    private val fps = FrameRate.FPS_30
    private val video = MediaAsset("v", "file://v.mp4", "Video", MediaType.VIDEO, 20_000_000, width = 1920, height = 1080, hasAudio = true)

    /** V1: Video (verknüpfter Ton auf A1) 0–6 s, danach ein zweiter Clip 6–9 s; Text darüber. */
    private fun timeline(): Timeline {
        var n = 0
        var t = TimelineOps.appendAsset(Timeline.default(), video) { "c${n++}" }
        val first = t.track("V1")!!.clips.first()
        val audio = t.track("A1")!!.clips.first()
        t = TimelineOps.updateTrack(t, "V1") { tr ->
            tr.copy(clips = listOf(first.copy(id = "a", durationUs = 6_000_000, sourceInUs = 2_000_000), first.copy(id = "b", linkId = null, startUs = 6_000_000, durationUs = 3_000_000, sourceInUs = 10_000_000)))
        }
        t = TimelineOps.updateTrack(t, "A1") { tr -> tr.copy(clips = listOf(audio.copy(id = "ta", durationUs = 6_000_000, sourceInUs = 2_000_000, linkId = first.linkId))) }
        return t
    }

    @Test
    fun doubleSpeedHalvesTheClipAndKeepsTheSourceRange() {
        val t = SpeedEdits.setSpeed(timeline(), setOf("a", "ta"), 2f, fps)!!
        val a = t.findClip("a")!!
        val ta = t.findClip("ta")!!
        assertEquals(3_000_000L, a.durationUs)
        assertEquals(2f, a.speed, 0f)
        assertEquals(6_000_000L, a.sourceDurationUs)
        assertEquals(2_000_000L, a.sourceInUs)
        // Zeitabbildung: 1 s Timeline = 2 s Quelle
        assertEquals(4_000_000L, a.sourceAt(1_000_000))
        assertEquals(1_000_000L, a.timelineAt(4_000_000))
        // Ton gleich behandelt, gleiche Länge
        assertEquals(a.durationUs, ta.durationUs)
        assertEquals(2f, ta.speed, 0f)
        // Folgeclip rückt nach (Lücke bleibt gleich: keine)
        assertEquals(3_000_000L, t.findClip("b")!!.startUs)
        assertEquals(1f, t.findClip("b")!!.speed, 0f)
    }

    @Test
    fun slowerSpeedLengthensAndPushesLaterClips() {
        val t = SpeedEdits.setSpeed(timeline(), setOf("a", "ta"), 0.5f, fps)!!
        assertEquals(12_000_000L, t.findClip("a")!!.durationUs)
        assertEquals(12_000_000L, t.findClip("b")!!.startUs)
        // Nichts überlappt
        for (track in t.tracks) {
            val clips = track.clips.sortedBy { it.startUs }
            for (i in 1 until clips.size) assertTrue(clips[i].startUs >= clips[i - 1].endUs)
        }
    }

    @Test
    fun lengthIsFrameAlignedAndSpeedLimited() {
        val t = SpeedEdits.setSpeed(timeline(), setOf("a"), 1.37f, fps)!!
        val a = t.findClip("a")!!
        assertEquals(Timecode.snapToFrame(a.endUs, fps), a.endUs)
        assertEquals(1.37f, a.speed, 1e-6f)
        val fast = SpeedEdits.setSpeed(timeline(), setOf("a"), 20f, fps)!!.findClip("a")!!
        assertEquals(SpeedEdits.MAX_SPEED, fast.speed, 0f)
        val slow = SpeedEdits.setSpeed(timeline(), setOf("a"), 0.01f, fps)!!.findClip("a")!!
        assertEquals(SpeedEdits.MIN_SPEED, slow.speed, 0f)
        // Gleiches Tempo: keine Änderung
        assertNull(SpeedEdits.setSpeed(timeline(), setOf("a"), 1f, fps))
        // Tonhöhe umschalten ohne Tempoänderung
        val pitch = SpeedEdits.setSpeed(timeline(), setOf("ta"), 1f, fps, preservePitch = false)!!
        assertEquals(false, pitch.findClip("ta")!!.preservePitch)
    }

    @Test
    fun splitTrimAndKeyframesFollowTheSpeed() {
        var t = SpeedEdits.setSpeed(timeline(), setOf("a", "ta"), 2f, fps)!!
        // Keyframe bei Quelle 5 s → Timeline 1,5 s
        t = KeyframeEdits.setKey(t, "a", AnimTarget.SCALE, 5_000_000, 1.5f)!!
        assertEquals(listOf(1_500_000L), KeyframeEdits.positions(t.findClip("a")!!, AnimTarget.SCALE))
        // Teilen bei 1 s: rechte Hälfte beginnt in der Quelle bei 2 + 2 = 4 s
        var n = 0
        t = TimelineOps.splitAt(t, 1_000_000, null) { "s${n++}" }
        val right = t.track("V1")!!.clips.first { it.startUs == 1_000_000L }
        assertEquals(4_000_000L, right.sourceInUs)
        assertEquals(2f, right.speed, 0f)
        // Keyframe bleibt am Inhalt (rechte Hälfte: weiterhin bei 1,5 s)
        assertEquals(listOf(1_500_000L), KeyframeEdits.positions(right, AnimTarget.SCALE))
        // Trimmen: Anfang 0,5 s später → Quelle 1 s später
        val limits = ClipEdits.SourceLimits { 20_000_000L }
        val left = t.track("V1")!!.clips.first { it.startUs == 0L }
        val trimmed = ClipEdits.trimToPosition(t, setOf(left.id), TrimEdge.START, 500_000L, fps, limits)!!.findClip(left.id)!!
        assertEquals(3_000_000L, trimmed.sourceInUs)
        // Ende höchstens bis Quellende: (20 − 4) s Quelle / 2 = 8 s nach dem Start der rechten Hälfte
        val range = ClipEdits.edgeRange(t.track("V1")!!, right, TrimEdge.END, fps, limits)
        assertTrue("Ende ${range.last}", range.last <= right.startUs + 8_000_000L)
    }

    @Test
    fun labelsAndLockedTracks() {
        assertEquals("2×", SpeedEdits.label(2f))
        assertEquals("0,5×", SpeedEdits.label(0.5f))
        assertEquals("1,25×", SpeedEdits.label(1.25f))
        val locked = TimelineOps.updateTrack(timeline(), "V1") { it.copy(isLocked = true) }
        assertNull(SpeedEdits.setSpeed(locked, setOf("a"), 2f, fps))
        // Bilder und Texte haben kein Tempo
        val image = Clip("i", "img", "Bild", MediaType.IMAGE, 0, 3_000_000)
        assertTrue(!SpeedEdits.supports(image))
    }
}
