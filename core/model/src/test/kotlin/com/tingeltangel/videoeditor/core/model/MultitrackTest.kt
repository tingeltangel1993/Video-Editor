package com.tingeltangel.videoeditor.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class MultitrackTest {

    private var counter = 0
    private val newId: () -> String = { "id${counter++}" }

    private fun video(id: String, seconds: Int, audio: Boolean = true) =
        MediaAsset(id, "content://$id", id, MediaType.VIDEO, seconds * 1_000_000L, 1920, 1080, hasAudio = audio)

    private fun audio(id: String, seconds: Int) =
        MediaAsset(id, "content://$id", id, MediaType.AUDIO, seconds * 1_000_000L, hasAudio = true)

    @Test
    fun defaultTimelineHasFourVideoAndFourAudioTracks() {
        val timeline = Timeline.default()
        assertEquals(listOf("V4", "V3", "V2", "V1", "A1", "A2", "A3", "A4"), timeline.tracks.map { it.id })
        assertEquals(4, timeline.videoTracks.size)
        assertEquals(4, timeline.audioTracks.size)
    }

    @Test
    fun addedTracksGetUniqueIdsAndCorrectPosition() {
        var timeline = TimelineOps.addTrack(Timeline.default(), TrackType.VIDEO)
        timeline = TimelineOps.addTrack(timeline, TrackType.AUDIO)
        timeline = TimelineOps.addTrack(timeline, TrackType.AUDIO)
        assertEquals("V5", timeline.tracks.first().id)
        assertEquals(listOf("A5", "A6"), timeline.tracks.takeLast(2).map { it.id })
        assertEquals(11, timeline.tracks.size)

        // Nach dem Löschen wird keine ID doppelt vergeben.
        timeline = TimelineOps.removeTrack(timeline, "A5")
        timeline = TimelineOps.addTrack(timeline, TrackType.AUDIO)
        assertEquals(timeline.tracks.size, timeline.tracks.map { it.id }.toSet().size)
        assertEquals("A7", timeline.tracks.last().id)
    }

    @Test
    fun lastTrackOfATypeCannotBeRemoved() {
        var timeline = Timeline.default()
        listOf("A2", "A3", "A4").forEach { timeline = TimelineOps.removeTrack(timeline, it) }
        assertFalse(TimelineOps.canRemoveTrack(timeline, "A1"))
        assertSame(timeline, TimelineOps.removeTrack(timeline, "A1"))
    }

    @Test
    fun clipsOnDifferentVideoTracksMayOverlap() {
        var timeline = TimelineOps.appendAsset(Timeline.default(), video("a", 10, audio = false), newId)
        timeline = TimelineOps.appendAsset(timeline, video("b", 10, audio = false), newId)
        val second = timeline.track("V1")!!.clips[1]

        // Auf V3 über den ersten Clip legen (Bild-in-Bild / Überblendung)
        val moved = TimelineOps.moveClip(timeline, second.id, "V3", 4_000_000)
        assertNotNull(moved)
        moved!!
        assertEquals(1, moved.track("V1")!!.clips.size)
        assertEquals(4_000_000L, moved.track("V3")!!.clips.single().startUs)
        assertEquals("Oberste Ebene ist sichtbar", second.id, moved.topVisibleVideoClipAt(5_000_000)!!.id)
        assertEquals(2, moved.videoLayersAt(5_000_000).size)
    }

    @Test
    fun clipsOnTheSameTrackMustNotOverlap() {
        var timeline = TimelineOps.appendAsset(Timeline.default(), video("a", 10, audio = false), newId)
        timeline = TimelineOps.appendAsset(timeline, video("b", 10, audio = false), newId)
        val second = timeline.track("V1")!!.clips[1]
        assertNull(TimelineOps.moveClip(timeline, second.id, "V1", 5_000_000))
        assertNull("Kein Wechsel auf Audiospur", TimelineOps.moveClip(timeline, second.id, "A3", 30_000_000))
        assertNull("Keine negative Zeit", TimelineOps.moveClip(timeline, second.id, "V2", -1))
    }

    @Test
    fun linkedAudioMovesInTimeButStaysOnItsTrack() {
        val timeline = TimelineOps.appendAsset(Timeline.default(), video("a", 4), newId)
        val videoClip = timeline.track("V1")!!.clips.single()
        val moved = TimelineOps.moveClip(timeline, videoClip.id, "V2", 2_000_000)!!
        assertEquals(2_000_000L, moved.track("V2")!!.clips.single().startUs)
        assertEquals(2_000_000L, moved.track("A1")!!.clips.single().startUs)
    }

    @Test
    fun linkedAudioMovesToAFreeTrackWhenVideosAreStacked() {
        var timeline = TimelineOps.appendAsset(Timeline.default(), video("unten", 6), newId)
        timeline = TimelineOps.appendAsset(timeline, video("oben", 4), newId)
        val top = timeline.track("V1")!!.clips[1]

        // „oben“ auf V2 über „unten“ legen: der Ton kann nicht auf A1 bleiben (dort liegt der Ton von „unten“).
        val moved = TimelineOps.moveClip(timeline, top.id, "V2", 1_000_000)!!
        assertEquals(1_000_000L, moved.track("V2")!!.clips.single().startUs)
        assertEquals(1, moved.track("A1")!!.clips.size)
        val relocated = moved.track("A2")!!.clips.single()
        assertEquals(top.linkId, relocated.linkId)
        assertEquals(1_000_000L, relocated.startUs)
        assertEquals(2, moved.videoLayersAt(2_000_000).size)
    }

    @Test
    fun lockedTracksRejectMoves() {
        var timeline = TimelineOps.appendAsset(Timeline.default(), video("a", 4, audio = false), newId)
        val clip = timeline.track("V1")!!.clips.single()
        timeline = TimelineOps.updateTrack(timeline, "V3") { it.copy(isLocked = true) }
        assertNull(TimelineOps.moveClip(timeline, clip.id, "V3", 0))
    }

    @Test
    fun audioTracksAreIndependent() {
        var timeline = TimelineOps.appendAsset(Timeline.default(), audio("musik", 30), newId)
        timeline = TimelineOps.appendAsset(timeline, video("film", 10), newId)
        assertEquals(1, timeline.track("A2")!!.clips.size)
        assertEquals(1, timeline.track("A1")!!.clips.size)
        assertEquals(4, timeline.audibleAudioTracks.size)

        timeline = TimelineOps.updateTrack(timeline, "A2") { it.copy(isMuted = true) }
        assertEquals(listOf("A1", "A3", "A4"), timeline.audibleAudioTracks.map { it.id })

        timeline = TimelineOps.updateTrack(timeline, "A3") { it.copy(isSolo = true) }
        assertEquals(listOf("A3"), timeline.audibleAudioTracks.map { it.id })

        // Eine stumme Spur bleibt stumm, auch wenn sie solo ist.
        timeline = TimelineOps.updateTrack(timeline, "A2") { it.copy(isSolo = true) }
        assertEquals(listOf("A3"), timeline.audibleAudioTracks.map { it.id })
        assertTrue(timeline.track("A2")!!.clips.isNotEmpty())
    }
}
