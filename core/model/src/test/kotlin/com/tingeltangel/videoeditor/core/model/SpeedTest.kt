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
        // Gespeichert wird genau der gewählte Wert; der genaue Quellabschnitt (6 s) bleibt gemerkt
        assertEquals(1.37f, a.speed, 0f)
        assertEquals(6_000_000L, a.sourceSpanUs)
        assertTrue(kotlin.math.abs(a.sourceDurationUs - 6_000_000L) <= fps.frameDurationUs * 1.37 / 2 + 1)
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
        assertEquals("200 %", SpeedEdits.label(2f))
        assertEquals("50 %", SpeedEdits.label(0.5f))
        assertEquals("33 %", SpeedEdits.label(1f / 3f))
        assertEquals("10 %", SpeedEdits.label(0.1f))
        assertEquals(listOf(10, 20, 25, 33, 50, 75, 100, 125, 150, 200, 300, 400), SpeedEdits.PRESETS.map { SpeedEdits.percent(it) })
        val locked = TimelineOps.updateTrack(timeline(), "V1") { it.copy(isLocked = true) }
        assertNull(SpeedEdits.setSpeed(locked, setOf("a"), 2f, fps))
        // Bilder und Texte haben kein Tempo
        val image = Clip("i", "img", "Bild", MediaType.IMAGE, 0, 3_000_000)
        assertTrue(!SpeedEdits.supports(image))
    }

    @Test
    fun defaultIs100PercentAndDurationsFollowTheSpeed() {
        val t = timeline()
        assertTrue(t.tracks.flatMap { it.clips }.all { it.speed == 1f && !it.interpolateFrames })
        val expected = mapOf(0.5f to 12_000_000L, 2f to 3_000_000L, 4f to 1_500_000L, 0.1f to 60_000_000L, 0.25f to 24_000_000L, 1.5f to 4_000_000L)
        for ((speed, duration) in expected) {
            val a = SpeedEdits.setSpeed(t, setOf("a", "ta"), speed, fps)!!.findClip("a")!!
            assertEquals("Tempo $speed", duration, a.durationUs)
            assertEquals("Quelle bleibt", 6_000_000L, a.sourceDurationUs)
        }
        // 33 %: 18 s, auf Bildgrenzen
        val third = SpeedEdits.setSpeed(t, setOf("a"), 1f / 3f, fps)!!.findClip("a")!!
        assertEquals(18_000_000L, third.durationUs)
    }

    @Test
    fun repeatedChangesKeepTheSourceExact() {
        // Krumme Länge (wie beim Import, nicht auf Bildgrenzen) und viele Wechsel: zurück auf 100 % = Ausgangslänge
        val start = TimelineOps.updateTrack(timeline(), "V1") { tr -> tr.copy(clips = tr.clips.map { if (it.id == "a") it.copy(durationUs = 6_233_333) else it.copy(startUs = 6_233_333) }) }
        var t = start
        for (speed in listOf(1f / 3f, 1.37f, 0.1f, 3f, 0.75f, 0.2f, 4f, 1.25f)) {
            t = SpeedEdits.setSpeed(t, setOf("a"), speed, fps) ?: t
            val a = t.findClip("a")!!
            assertEquals("Tempo genau wie gewählt", speed.toDouble(), a.speed.toDouble(), 0.0)
            assertEquals("Quellabschnitt bleibt gemerkt bei $speed", 6_233_333L, a.sourceSpanUs)
            assertTrue("Quelle bei $speed", kotlin.math.abs(a.sourceDurationUs - 6_233_333L) <= fps.frameDurationUs * speed / 2 + 2)
            assertEquals("Bildgrenze bei $speed", Timecode.snapToFrame(a.endUs, fps), a.endUs)
        }
        t = SpeedEdits.setSpeed(t, setOf("a"), 1f, fps)!!
        assertEquals(1f, t.findClip("a")!!.speed, 0f)
        assertEquals("genau die Ausgangslänge", 6_233_333L, t.findClip("a")!!.durationUs)
        assertEquals(t.findClip("a")!!.endUs, t.findClip("b")!!.startUs)
    }

    @Test
    fun linkedPartnersOfLaterClipsStayInSync() {
        // V1: a (ohne Ton) 0–6 s, b 6–9 s mit Ton tb auf A1; darüber ein Titelbild auf V2 bei 7 s
        var t = timeline()
        val b = t.findClip("b")!!
        t = TimelineOps.updateTrack(t, "V1") { tr -> tr.copy(clips = tr.clips.map { if (it.id == "a") it.copy(linkId = null) else if (it.id == "b") it.copy(linkId = "Lb") else it }) }
        t = TimelineOps.updateTrack(t, "A1") { tr -> tr.copy(clips = listOf(t.findClip("ta")!!.copy(id = "tb", startUs = 6_000_000, durationUs = 3_000_000, sourceInUs = b.sourceInUs, linkId = "Lb"))) }
        t = TimelineOps.updateTrack(t, "V2") { tr -> tr.copy(clips = listOf(Clip("img", "img", "Titel", MediaType.IMAGE, 7_000_000, 1_000_000))) }
        val slow = SpeedEdits.setSpeed(t, setOf("a"), 0.5f, fps)!!
        assertEquals(12_000_000L, slow.findClip("b")!!.startUs)
        assertEquals("verknüpfter Ton rückt mit", 12_000_000L, slow.findClip("tb")!!.startUs)
        assertEquals("andere Spur bleibt (Überlagerung erhalten)", 7_000_000L, slow.findClip("img")!!.startUs)
        // Schneller: rückt nach vorn; blockiert ein fremder Clip auf A1 den Platz, ändert sich nichts
        val fast = SpeedEdits.setSpeed(t, setOf("a"), 2f, fps)!!
        assertEquals(3_000_000L, fast.findClip("b")!!.startUs)
        assertEquals(3_000_000L, fast.findClip("tb")!!.startUs)
        val blocked = TimelineOps.updateTrack(t, "A1") { tr -> tr.copy(clips = listOf(tr.clips.first().copy(id = "x", startUs = 4_000_000, durationUs = 2_000_000, linkId = null)) + tr.clips) }
        assertNull(SpeedEdits.setSpeed(blocked, setOf("a"), 2f, fps))
    }

    @Test
    fun linkedPairFollowedByLinkedPairShiftsOnce() {
        // Wie nach einem Import: V1/A1 je zwei verknüpfte Paare a+ta (0–6 s) und b+tb (6–9 s)
        var t = timeline()
        t = TimelineOps.updateTrack(t, "V1") { tr -> tr.copy(clips = tr.clips.map { if (it.id == "b") it.copy(linkId = "Lb") else it }) }
        t = TimelineOps.updateTrack(t, "A1") { tr -> tr.copy(clips = tr.clips + t.findClip("ta")!!.copy(id = "tb", startUs = 6_000_000, durationUs = 3_000_000, linkId = "Lb")) }
        for ((speed, aEnd) in listOf(0.5f to 12_000_000L, 2f to 3_000_000L, 0.1f to 60_000_000L)) {
            val r = SpeedEdits.setSpeed(t, setOf("a", "ta"), speed, fps)!!
            assertEquals("a bei $speed", aEnd, r.findClip("a")!!.endUs)
            assertEquals("b genau einmal verschoben bei $speed", aEnd, r.findClip("b")!!.startUs)
            assertEquals("tb synchron bei $speed", aEnd, r.findClip("tb")!!.startUs)
        }
        // Zweites Paar zusätzlich mit eigenem Tempo: beide Änderungen addieren sich korrekt
        val both = SpeedEdits.setSpeed(SpeedEdits.setSpeed(t, setOf("a", "ta"), 0.5f, fps)!!, setOf("b", "tb"), 2f, fps)!!
        // Getrimmter Clip: der gemerkte Abschnitt gilt nicht mehr, die gekürzte Quelle bleibt
        val limits = ClipEdits.SourceLimits { 20_000_000L }
        val slow = SpeedEdits.setSpeed(t, setOf("a"), 0.5f, fps)!!
        val trimmed = ClipEdits.trimToPosition(slow, setOf("a"), TrimEdge.END, 8_000_000L, fps, limits)!!
        val back = SpeedEdits.setSpeed(trimmed, setOf("a"), 1f, fps)!!.findClip("a")!!
        assertEquals("getrimmte Quelle (8 s × 50 %)", 4_000_000L, back.durationUs)
        assertEquals(12_000_000L, both.findClip("b")!!.startUs)
        assertEquals(1_500_000L, both.findClip("b")!!.durationUs)
        assertEquals(both.findClip("b")!!.startUs, both.findClip("tb")!!.startUs)
        assertEquals(both.findClip("b")!!.durationUs, both.findClip("tb")!!.durationUs)
    }

    @Test
    fun interpolationIsPerVideoClipAndKeptWithTheSpeed() {
        var t = SpeedEdits.setInterpolation(timeline(), setOf("a", "ta"), true)!!
        assertTrue(t.findClip("a")!!.interpolateFrames)
        assertTrue("Ton hat keine Zwischenbilder", !t.findClip("ta")!!.interpolateFrames)
        assertTrue(!t.findClip("b")!!.interpolateFrames)
        t = SpeedEdits.setSpeed(t, setOf("a", "ta"), 0.25f, fps)!!
        assertTrue(t.findClip("a")!!.interpolateFrames)
        assertEquals(24_000_000L, t.findClip("a")!!.durationUs)
        // Zwischenbilder ändern weder Tempo noch Länge
        val off = SpeedEdits.setInterpolation(t, setOf("a"), false)!!
        assertEquals(t.findClip("a")!!.durationUs, off.findClip("a")!!.durationUs)
        assertEquals(t.findClip("a")!!.speed, off.findClip("a")!!.speed, 0f)
        assertNull(SpeedEdits.setInterpolation(off, setOf("a"), false))
    }
}
