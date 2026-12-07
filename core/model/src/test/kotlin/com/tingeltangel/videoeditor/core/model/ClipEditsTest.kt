package com.tingeltangel.videoeditor.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Schnittfunktionen auf Modellebene. Bildrate 30 fps (ein Bild = 33 333,3 µs).
 *
 * Ausgangslage:
 * - V1: a [0 s, 3 s) mit Ton aA auf A1 (verknüpft), b [3 s, 5 s) (Quelle nur 2 s lang), c [6 s, 7 s)
 * - A2: m (Musik) [1 s, 4 s)
 */
class ClipEditsTest {

    private val fps = FrameRate.FPS_30
    private val sources = mapOf("assetA" to 10_000_000L, "assetB" to 2_000_000L, "assetC" to 8_000_000L, "music" to 6_000_000L)
    private val limits = ClipEdits.SourceLimits { sources[it.assetId] }

    private fun fixture(): Timeline {
        val a = Clip("a", "assetA", "A", MediaType.VIDEO, 0, 3_000_000, linkId = "L")
        val aA = Clip("aA", "assetA", "A", MediaType.AUDIO, 0, 3_000_000, linkId = "L")
        val b = Clip("b", "assetB", "B", MediaType.VIDEO, 3_000_000, 2_000_000)
        val c = Clip("c", "assetC", "C", MediaType.VIDEO, 6_000_000, 1_000_000)
        val m = Clip("m", "music", "M", MediaType.AUDIO, 1_000_000, 3_000_000)
        var t = Timeline.default()
        t = TimelineOps.updateTrack(t, "V1") { it.copy(clips = listOf(a, b, c)) }
        t = TimelineOps.updateTrack(t, "A1") { it.copy(clips = listOf(aA)) }
        t = TimelineOps.updateTrack(t, "A2") { it.copy(clips = listOf(m)) }
        return t
    }

    private var counter = 0
    private val newId = { "n${counter++}" }

    private fun Timeline.clip(id: String) = findClip(id)!!
    private fun Timeline.trackIdOf(id: String) = trackOf(id)!!.id
    private fun aligned(us: Long) = Timecode.frameStartUs(Timecode.frameIndex(us, fps), fps) == us

    // region Verschieben

    @Test
    fun groupMoveShiftsAllSelectedClipsTogether() {
        val result = ClipEdits.moveClips(fixture(), setOf("b", "m"), 1_000_000)!!
        assertEquals(4_000_000L, result.clip("b").startUs)
        assertEquals(2_000_000L, result.clip("m").startUs)
        assertEquals("V1", result.trackIdOf("b"))
        assertEquals("A2", result.trackIdOf("m"))
    }

    @Test
    fun moveIntoNeighbourIsRejected() {
        assertNull(ClipEdits.moveClips(fixture(), setOf("a", "aA"), 1_000_000))
    }

    @Test
    fun moveToOtherTrackKeepsLinkedAudioOnItsTrack() {
        val result = ClipEdits.moveClips(fixture(), setOf("a", "aA"), 1_000_000, trackShift = 1, shiftType = TrackType.VIDEO)!!
        assertEquals("V2", result.trackIdOf("a"))
        assertEquals("A1", result.trackIdOf("aA"))
        assertEquals(1_000_000L, result.clip("a").startUs)
        assertEquals(1_000_000L, result.clip("aA").startUs)
    }

    @Test
    fun moveBeyondLastTrackOrBeforeZeroIsRejected() {
        assertNull(ClipEdits.moveClips(fixture(), setOf("b"), 0, trackShift = 4, shiftType = TrackType.VIDEO))
        assertNull(ClipEdits.moveClips(fixture(), setOf("b"), -4_000_000))
    }

    @Test
    fun audioMovesIndependentlyWhenNotLinked() {
        val unlinked = ClipEdits.unlink(fixture(), setOf("a"))!!
        assertNull(unlinked.clip("a").linkId)
        assertNull(unlinked.clip("aA").linkId)
        val result = ClipEdits.moveClips(unlinked, setOf("aA"), 3_000_000, trackShift = 2, shiftType = TrackType.AUDIO)!!
        assertEquals("A3", result.trackIdOf("aA"))
        assertEquals(3_000_000L, result.clip("aA").startUs)
        assertEquals(0L, result.clip("a").startUs) // Bild bleibt unverändert
    }

    @Test
    fun nudgeMovesByWholeFrames() {
        val plusOne = ClipEdits.nudge(fixture(), setOf("b"), 1, fps)!!
        assertEquals(Timecode.frameStartUs(91, fps), plusOne.clip("b").startUs)
        val back = ClipEdits.nudge(plusOne, setOf("b"), -1, fps)!!
        assertEquals(3_000_000L, back.clip("b").startUs)
        // Ein weiteres Bild zurück würde in a hineinragen
        assertNull(ClipEdits.nudge(back, setOf("b"), -1, fps))
    }

    // endregion

    // region Trimmen

    @Test
    fun trimEndShortensLinkedClipsTogetherOnFrameBoundary() {
        val result = ClipEdits.trim(fixture(), setOf("a", "aA"), TrimEdge.END, -500_010, fps, limits)!!
        assertEquals(2_500_000L, result.timeline.clip("a").durationUs)
        assertEquals(2_500_000L, result.timeline.clip("aA").durationUs)
        assertEquals(0L, result.timeline.clip("a").sourceInUs)
    }

    @Test
    fun trimSnapsToNearestFrame() {
        val target = 3_000_000L - 123_456
        val result = ClipEdits.trim(fixture(), setOf("a"), TrimEdge.END, -123_456, fps, limits)!!
        val end = result.timeline.clip("a").endUs
        assertTrue("Ende $end liegt auf Bildgrenze", aligned(end))
        assertTrue("höchstens ein halbes Bild daneben", kotlin.math.abs(end - target) <= fps.frameDurationUs / 2 + 1)
    }

    @Test
    fun trimStartMovesSourceInPoint() {
        val result = ClipEdits.trim(fixture(), setOf("b"), TrimEdge.START, 500_000, fps, limits)!!
        val b = result.timeline.clip("b")
        assertEquals(3_500_000L, b.startUs)
        assertEquals(1_500_000L, b.durationUs)
        assertEquals(500_000L, b.sourceInUs)
        assertEquals(5_000_000L, b.endUs) // Ende bleibt stehen
    }

    @Test
    fun trimIsLimitedBySourceAndNeighbours() {
        // b ist bereits so lang wie seine Quelle: nach rechts verlängern geht nicht.
        assertNull(ClipEdits.trim(fixture(), setOf("b"), TrimEdge.END, 1_000_000, fps, limits))
        // a stößt rechts an b.
        assertNull(ClipEdits.trim(fixture(), setOf("a"), TrimEdge.END, 1_000_000, fps, limits))
        // b vorne kürzen und wieder verlängern: Begrenzt durch a und Quellanfang.
        val shortened = ClipEdits.trim(fixture(), setOf("b"), TrimEdge.START, 500_000, fps, limits)!!.timeline
        val extended = ClipEdits.trim(shortened, setOf("b"), TrimEdge.START, -2_000_000, fps, limits)!!
        assertEquals(-500_000L, extended.appliedDeltaUs)
        assertEquals(3_000_000L, extended.timeline.clip("b").startUs)
        assertEquals(0L, extended.timeline.clip("b").sourceInUs)
        // c rechts verlängern: Quelle 8 s, also bis 14 s möglich – angefragt +2 s
        val c = ClipEdits.trim(fixture(), setOf("c"), TrimEdge.END, 2_000_000, fps, limits)!!.timeline.clip("c")
        assertEquals(3_000_000L, c.durationUs)
    }

    @Test
    fun trimBeyondSourceLandsExactlyOnSourceEnd() {
        val odd = Clip("o", "odd", "O", MediaType.VIDEO, 0, 1_000_000)
        val t = TimelineOps.updateTrack(Timeline.default(), "V1") { it.copy(clips = listOf(odd)) }
        val result = ClipEdits.trim(t, setOf("o"), TrimEdge.END, 5_000_000, fps) { 2_010_000L }!!
        assertEquals(2_010_000L, result.timeline.clip("o").endUs) // letzte Stelle der Quelle, keine Bildgrenze
        // Innerhalb des Bereichs wird dagegen auf Bildgrenzen gerundet
        val inside = ClipEdits.trim(t, setOf("o"), TrimEdge.END, 505_000, fps) { 2_010_000L }!!
        assertTrue(aligned(inside.timeline.clip("o").endUs))
    }

    @Test
    fun trimNeverGoesBelowOneFrame() {
        val result = ClipEdits.trim(fixture(), setOf("a"), TrimEdge.END, -10_000_000, fps, limits)!!
        val duration = result.timeline.clip("a").durationUs
        assertTrue("mindestens ein Bild ($duration)", duration >= fps.frameDurationUs)
        assertTrue(duration <= Timecode.frameStartUs(1, fps))
    }

    @Test
    fun stillImagesCanBeExtendedFreely() {
        val still = Clip("s", "photo", "Foto", MediaType.IMAGE, 0, 5_000_000)
        val t = TimelineOps.updateTrack(Timeline.default(), "V2") { it.copy(clips = listOf(still)) }
        val result = ClipEdits.trim(t, setOf("s"), TrimEdge.END, 20_000_000, fps, ClipEdits.SourceLimits.Unlimited)!!
        assertEquals(25_000_000L, result.timeline.clip("s").durationUs)
    }

    @Test
    fun trimToPlayheadAffectsOnlyClipsUnderPlayhead() {
        val result = ClipEdits.trimToPosition(fixture(), setOf("a", "aA", "b"), TrimEdge.START, 1_500_000, fps, limits)!!
        assertEquals(1_500_000L, result.clip("a").startUs)
        assertEquals(1_500_000L, result.clip("a").sourceInUs)
        assertEquals(1_500_000L, result.clip("aA").startUs)
        assertEquals(3_000_000L, result.clip("b").startUs)
        val end = ClipEdits.trimToPosition(fixture(), setOf("b"), TrimEdge.END, 4_000_000, fps, limits)!!
        assertEquals(1_000_000L, end.clip("b").durationUs)
        assertNull(ClipEdits.trimToPosition(fixture(), setOf("c"), TrimEdge.END, 4_000_000, fps, limits))
    }

    @Test
    fun lockedTracksCannotBeEdited() {
        val locked = TimelineOps.updateTrack(fixture(), "V1") { it.copy(isLocked = true) }
        assertNull(ClipEdits.trim(locked, setOf("b"), TrimEdge.START, 100_000, fps, limits))
        assertNull(ClipEdits.moveClips(locked, setOf("b"), 1_000_000))
        assertNull(ClipEdits.rippleDelete(locked, setOf("b")))
        assertNull(ClipEdits.delete(locked, setOf("b")))
    }

    // endregion

    // region Teilen

    @Test
    fun splitOnFrameBoundaryKeepsSourceContinuity() {
        val position = Timecode.snapToFrame(1_234_567, fps)
        assertTrue(aligned(position))
        val result = TimelineOps.splitAt(fixture(), position, ClipEdits.expandLinks(fixture(), setOf("a")), newId)
        val parts = result.track("V1")!!.clips.filter { it.assetId == "assetA" }
        assertEquals(2, parts.size)
        assertEquals(position, parts[0].endUs)
        assertEquals(position, parts[1].startUs)
        assertEquals(position, parts[1].sourceInUs)
        assertEquals(2, result.track("A1")!!.clips.size)
        // Die rechten Hälften von Bild und Ton bleiben miteinander verknüpft, aber nicht mit links.
        val rightAudio = result.track("A1")!!.clips[1]
        assertEquals(parts[1].linkId, rightAudio.linkId)
        assertNotEquals(parts[0].linkId, parts[1].linkId)
    }

    // endregion

    // region Löschen

    @Test
    fun rippleDeleteClosesGapOnAffectedTracksOnly() {
        val result = ClipEdits.rippleDelete(fixture(), setOf("b"))!!
        assertNull(result.findClip("b"))
        assertEquals(4_000_000L, result.clip("c").startUs)
        assertEquals(1_000_000L, result.clip("m").startUs) // andere Spur unverändert
    }

    @Test
    fun rippleDeleteOfLinkedClipsKeepsSync() {
        val result = ClipEdits.rippleDelete(fixture(), setOf("a", "aA"))!!
        assertEquals(0L, result.clip("b").startUs)
        assertEquals(3_000_000L, result.clip("c").startUs)
        assertTrue(result.track("A1")!!.clips.isEmpty())
        assertEquals(1_000_000L, result.clip("m").startUs)
    }

    @Test
    fun deleteLeavesGap() {
        val result = ClipEdits.delete(fixture(), setOf("b"))!!
        assertEquals(6_000_000L, result.clip("c").startUs)
    }

    // endregion

    // region Kopieren, Einfügen, Duplizieren

    @Test
    fun pasteKeepsLinkWithNewLinkId() {
        val content = ClipEdits.copy(fixture(), setOf("a", "aA"))!!
        assertEquals(3_000_000L, content.durationUs)
        val pasted = ClipEdits.paste(fixture(), content, 10_000_000, newId)!!
        assertEquals(2, pasted.newClipIds.size)
        val clips = pasted.newClipIds.map { pasted.timeline.clip(it) }
        assertTrue(clips.all { it.startUs == 10_000_000L })
        assertEquals(setOf("V1", "A1"), pasted.newClipIds.map { pasted.timeline.trackIdOf(it) }.toSet())
        val link = clips.first().linkId
        assertNotNull(link)
        assertTrue(clips.all { it.linkId == link })
        assertNotEquals("L", link)
    }

    @Test
    fun pasteFallsBackToFreeTracks() {
        val content = ClipEdits.copy(fixture(), setOf("a", "aA"))!!
        val pasted = ClipEdits.paste(fixture(), content, 0, newId)!!
        val tracks = pasted.newClipIds.associateBy { pasted.timeline.findClip(it)!!.type }.mapValues { pasted.timeline.trackIdOf(it.value) }
        assertEquals("V2", tracks[MediaType.VIDEO]) // V1 ist bei 0 s belegt
        assertEquals("A3", tracks[MediaType.AUDIO]) // A1 und A2 sind belegt
    }

    @Test
    fun duplicatePlacesCopyBehindSelection() {
        val result = ClipEdits.duplicate(fixture(), setOf("a", "aA"), fps, newId)!!
        val copies = result.newClipIds.map { result.timeline.clip(it) }
        assertTrue(copies.all { it.startUs == 3_000_000L })
        // V1 ist ab 3 s durch b belegt → Bild weicht auf V2 aus, Ton liegt frei auf A1.
        val video = copies.first { it.type == MediaType.VIDEO }
        val audio = copies.first { it.type == MediaType.AUDIO }
        assertEquals("V2", result.timeline.trackIdOf(video.id))
        assertEquals("A1", result.timeline.trackIdOf(audio.id))
        assertEquals(video.linkId, audio.linkId)
    }

    @Test
    fun duplicateOfUnalignedEndStartsOnNextFrame() {
        val odd = Clip("o", "assetC", "O", MediaType.VIDEO, 0, 1_010_000)
        val t = TimelineOps.updateTrack(Timeline.default(), "V1") { it.copy(clips = listOf(odd)) }
        val result = ClipEdits.duplicate(t, setOf("o"), fps, newId)!!
        val copy = result.timeline.clip(result.newClipIds.single())
        assertTrue(aligned(copy.startUs))
        assertTrue(copy.startUs >= 1_010_000L && copy.startUs - 1_010_000L < fps.frameDurationUs + 1)
    }

    // endregion

    @Test
    fun linkGroupsSelectedClips() {
        val linked = ClipEdits.link(fixture(), setOf("b", "m"), newId)!!
        assertEquals(setOf("b", "m"), TimelineOps.linkedClipIds(linked, "b"))
        assertNull(ClipEdits.link(fixture(), setOf("b"), newId))
    }
}
