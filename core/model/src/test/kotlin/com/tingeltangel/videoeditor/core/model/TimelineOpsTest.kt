package com.tingeltangel.videoeditor.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class TimelineOpsTest {

    private var counter = 0
    private val newId: () -> String = { "id${counter++}" }

    private fun video(id: String, durationUs: Long, hasAudio: Boolean = true) =
        MediaAsset(id = id, uri = "content://$id", name = id, type = MediaType.VIDEO, durationUs = durationUs, hasAudio = hasAudio)

    @Test
    fun appendVideoWithAudioCreatesLinkedClips() {
        val result = TimelineOps.appendAsset(Timeline.default(), video("a", 4_000_000), newId)

        val v1 = result.track("V1")!!.clips
        val a1 = result.track("A1")!!.clips
        assertEquals(1, v1.size)
        assertEquals(1, a1.size)
        assertNotNull(v1[0].linkId)
        assertEquals(v1[0].linkId, a1[0].linkId)
        assertEquals(4_000_000L, result.durationUs)
    }

    @Test
    fun appendedClipsAreSequential() {
        var timeline = TimelineOps.appendAsset(Timeline.default(), video("a", 4_000_000), newId)
        timeline = TimelineOps.appendAsset(timeline, video("b", 2_000_000, hasAudio = false), newId)

        val v1 = timeline.track("V1")!!.clips
        assertEquals(4_000_000L, v1[1].startUs)
        assertEquals(6_000_000L, timeline.durationUs)
    }

    @Test
    fun audioAssetsGoToSecondAudioTrack() {
        val asset = MediaAsset("m", "content://m", "Musik", MediaType.AUDIO, 10_000_000)
        val result = TimelineOps.appendAsset(Timeline.default(), asset, newId)
        assertEquals(1, result.track("A2")!!.clips.size)
        assertTrue(result.track("A1")!!.clips.isEmpty())
    }

    @Test
    fun splitLinkedClipKeepsLinkOnBothHalves() {
        val timeline = TimelineOps.appendAsset(Timeline.default(), video("a", 4_000_000), newId)
        val videoClip = timeline.track("V1")!!.clips.first()
        val targets = TimelineOps.linkedClipIds(timeline, videoClip.id)
        assertEquals(2, targets.size)

        val split = TimelineOps.splitAt(timeline, 1_000_000, targets, newId)
        val v1 = split.track("V1")!!.clips
        val a1 = split.track("A1")!!.clips
        assertEquals(2, v1.size)
        assertEquals(1_000_000L, v1[0].durationUs)
        assertEquals(3_000_000L, v1[1].durationUs)
        assertEquals(1_000_000L, v1[1].sourceInUs)
        assertEquals(v1[1].linkId, a1[1].linkId)
        assertNotEquals(v1[0].linkId, v1[1].linkId)
    }

    @Test
    fun splitOnClipEdgeDoesNothing() {
        val timeline = TimelineOps.appendAsset(Timeline.default(), video("a", 4_000_000), newId)
        assertSame(timeline, TimelineOps.splitAt(timeline, 0, null, newId))
        assertSame(timeline, TimelineOps.splitAt(timeline, 4_000_000, null, newId))
    }

    @Test
    fun lockedTracksAreNotModified() {
        var timeline = TimelineOps.appendAsset(Timeline.default(), video("a", 4_000_000), newId)
        timeline = TimelineOps.updateTrack(timeline, "A1") { it.copy(isLocked = true) }

        val split = TimelineOps.splitAt(timeline, 2_000_000, null, newId)
        assertEquals(2, split.track("V1")!!.clips.size)
        assertEquals(1, split.track("A1")!!.clips.size)
    }

    @Test
    fun removeLinkedClips() {
        val timeline = TimelineOps.appendAsset(Timeline.default(), video("a", 4_000_000), newId)
        val ids = TimelineOps.linkedClipIds(timeline, timeline.track("A1")!!.clips.first().id)
        val result = TimelineOps.removeClips(timeline, ids)
        assertTrue(result.isEmpty)
    }
}
