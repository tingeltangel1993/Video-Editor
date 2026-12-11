package com.tingeltangel.videoeditor.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class TrackingTest {
    private val quad0 = floatArrayOf(0.3f, 0.3f, 0.6f, 0.32f, 0.58f, 0.62f, 0.31f, 0.6f)

    /** Perspektivische Bewegung je Bild: Fläche dreht sich weg und wandert nach links. */
    private fun motion(k: Int): Mat3 = Mat3.of(1.0 - 0.004 * k, 0.001 * k, -0.006 * k, 0.0, 1.0, 0.002 * k, -0.003 * k, 0.0, 1.0).normalized()

    private fun trackWithFrames(n: Int, lost: Set<Int> = emptySet()): MotionTrack {
        val results = HashMap<Long, Pair<FloatArray, Int>>()
        for (k in 0 until n) {
            val q = Quads.map(motion(k), DoubleArray(8) { quad0[it].toDouble() })!!
            results[k * 40_000L] = FloatArray(8) { q[it].toFloat() } to if (k in lost) MotionTrack.FLAG_LOST else MotionTrack.FLAG_TRACKED
        }
        val t = MotionTrack("t1", "Fassade", TrackingMode.PLANAR, 0, quad0.toList(), aspect = 16f / 9f)
        return TrackEdits.merge(t, results)
    }

    @Test
    fun samplesArePackedAndInterpolated() {
        val t = trackWithFrames(10, lost = setOf(5))
        assertEquals(10, t.frameCount)
        assertEquals(0L..360_000L, t.trackedRange)
        assertEquals(listOf(200_000L), t.lostTimes)
        // Zwischen zwei Bildern linear
        val mid = t.quadAt(60_000)
        val a = t.quadAt(40_000); val b = t.quadAt(80_000)
        for (i in 0..7) assertEquals((a[i] + b[i]) / 2, mid[i], 1e-6f)
        // Verlorenes Bild wird übersprungen (zwischen 4 und 6 interpoliert)
        val atLost = t.quadAt(200_000)
        val q4 = t.quadAt(160_000); val q6 = t.quadAt(240_000)
        for (i in 0..7) assertEquals((q4[i] + q6[i]) / 2, atLost[i], 1e-6f)
        // Außerhalb: nächster Rand
        for (i in 0..7) assertEquals(t.quadAt(360_000)[i], t.quadAt(900_000)[i], 0f)
        assertEquals(MotionTrack.FLAG_LOST, t.flagAt(200_000))
        // Bereinigen und Zurücksetzen
        assertEquals(5, TrackEdits.clearBeyond(t, 160_000, forward = true).frameCount)
        assertEquals(6, TrackEdits.clearBeyond(t, 160_000, forward = false).frameCount)
        assertEquals(0, TrackEdits.reset(t).frameCount)
        val corrected = TrackEdits.correct(t, 200_000, quad0)
        assertEquals(MotionTrack.FLAG_MANUAL, corrected.flagAt(200_000))
        for (i in 0..7) assertEquals(quad0[i], corrected.quadAt(200_000)[i], 0f)
    }

    private fun project(element: Clip, video: Clip): Project {
        var t = Timeline.default()
        t = TimelineOps.updateTrack(t, "V1") { it.copy(clips = listOf(video)) }
        t = TimelineOps.updateTrack(t, "V2") { it.copy(clips = listOf(element)) }
        val asset = MediaAsset("a", "content://x", "Drohne", MediaType.VIDEO, 10_000_000, width = 1920, height = 1080)
        return Project("p", "P", 0, 0, ProjectSettings(), t, listOf(asset))
    }

    @Test
    fun linkedElementFollowsThePerspectiveOfTheSurface() {
        val track = trackWithFrames(20)
        val video = Clip("v", "a", "Drohne", MediaType.VIDEO, 0, 2_000_000, motionTracks = listOf(track))
        val logo = Clip("l", "logo", "Logo", MediaType.IMAGE, 0, 2_000_000, trackLink = TrackLink("v", "t1", anchorUs = 0))
        val p = project(logo, video)
        val w = 1920f; val h = 1080f
        // Zur Ankerzeit keine Bewegung
        val m0 = TrackingGeometry.linkedMotion(p, logo, 0, w, h)!!
        val corner = m0.map(700.0, 400.0)!!
        assertEquals(700.0, corner[0], 1e-6); assertEquals(400.0, corner[1], 1e-6)
        // Bei Bild 12: Bildschirmpunkt der Fläche landet dort, wo die Fläche jetzt ist
        val m = TrackingGeometry.linkedMotion(p, logo, 480_000, w, h)!!
        for ((u, v) in listOf(0.35 to 0.4, 0.5 to 0.5, 0.55 to 0.58)) {
            val screen0 = doubleArrayOf(u * w, v * h)
            val expectUv = motion(12).map(u, v)!!
            val got = m.map(screen0[0], screen0[1])!!
            assertEquals(expectUv[0] * w, got[0], 0.05)
            assertEquals(expectUv[1] * h, got[1], 0.05)
        }
        // Echte Perspektive: Abbildung nicht affin
        assertTrue(abs(m[6]) + abs(m[7]) > 1e-6)
        // Nur Position: reine Verschiebung
        val posOnly = TrackingGeometry.linkedMotion(project(logo.copy(trackLink = logo.trackLink!!.copy(follow = TrackFollow.POSITION)), video), logo.copy(trackLink = logo.trackLink!!.copy(follow = TrackFollow.POSITION)), 480_000, w, h)!!
        assertEquals(1.0, posOnly[0], 1e-9); assertEquals(0.0, posOnly[1], 1e-9); assertEquals(0.0, posOnly[6], 1e-12)
        // Kopplung an einen gelöschten Clip: keine Bewegung
        assertNull(TrackingGeometry.linkedMotion(project(logo, video.copy(id = "anderer")), logo, 480_000, w, h))
    }

    @Test
    fun linkRespectsTheTrackedClipTransformAndTrimming() {
        val track = trackWithFrames(40)
        // Getrackter Clip vergrößert, verschoben und ab Quelle 0,4 s getrimmt; startet bei 1 s auf der Timeline
        val video = Clip("v", "a", "Drohne", MediaType.VIDEO, 1_000_000, 1_000_000, sourceInUs = 400_000, motionTracks = listOf(track),
            look = ClipLook(transform = ClipTransform(scale = 1.3f, positionX = 0.1f, positionY = -0.05f)))
        val text = Clip("x", "", "Text", MediaType.TEXT, 1_000_000, 1_000_000, trackLink = TrackLink("v", "t1", anchorUs = 400_000))
        val p = project(text, video)
        val w = 1920f; val h = 1080f
        val toScreen = TrackingGeometry.sourceToScreen(video.look.transform, 16f / 9f, w, h, null)!!
        // Timeline 1,4 s = Quelle 0,8 s = Bild 20; Anker Bild 10
        val m = TrackingGeometry.linkedMotion(p, text, 1_400_000, w, h)!!
        val uv = doubleArrayOf(0.45, 0.45)
        val screenAnchor = toScreen.map(uv[0], uv[1])!!
        val moved = Mat3.quadToQuad(DoubleArray(8) { track.quadAt(400_000)[it].toDouble() }, DoubleArray(8) { track.quadAt(800_000)[it].toDouble() })!!.map(uv[0], uv[1])!!
        val expect = toScreen.map(moved[0], moved[1])!!
        val got = m.map(screenAnchor[0], screenAnchor[1])!!
        assertEquals(expect[0], got[0], 0.05)
        assertEquals(expect[1], got[1], 0.05)
    }

    @Test
    fun maskFollowsItsTrack() {
        val track = trackWithFrames(20)
        val mask = ClipMask("m", "Gebäude", MaskShape.RECTANGLE, width = 0.3f, height = 0.4f, points = MaskGeometry.defaultPoints(MaskShape.RECTANGLE), occluder = true, trackId = "t1", trackAnchorUs = 0)
        val clip = Clip("v", "a", "Drohne", MediaType.VIDEO, 0, 2_000_000, motionTracks = listOf(track), look = ClipLook(masks = listOf(mask)))
        val moved = clip.masksAt(480_000).single()
        // Ecke der Maske (Ebene) liegt dort, wo die Fläche sie hinbewegt hat
        val tmp = FloatArray(2)
        MaskGeometry.toLayer(mask, mask.points[0].x, mask.points[0].y, tmp)
        val a = 16.0 / 9
        val uv = doubleArrayOf(tmp[0] / a + 0.5, tmp[1] + 0.5)
        val target = motion(12).map(uv[0], uv[1])!!
        val expectLayer = doubleArrayOf((target[0] - 0.5) * a, target[1] - 0.5)
        val got = FloatArray(2).also { MaskGeometry.toLayer(moved, moved.points[0].x, moved.points[0].y, it) }
        assertEquals(expectLayer[0], got[0].toDouble(), 1e-4)
        assertEquals(expectLayer[1], got[1].toDouble(), 1e-4)
        assertNotNull(moved)
    }

    @Test
    fun homographyHelpersAreConsistent() {
        val from = doubleArrayOf(10.0, 10.0, 110.0, 12.0, 105.0, 90.0, 8.0, 95.0)
        val to = doubleArrayOf(30.0, 5.0, 140.0, 25.0, 120.0, 100.0, 20.0, 80.0)
        val h = Mat3.quadToQuad(from, to)!!
        val mapped = Quads.map(h, from)!!
        for (i in 0..7) assertEquals(to[i], mapped[i], 1e-9)
        val inv = h.inverse()!!
        val back = Quads.map(inv, to)!!
        for (i in 0..7) assertEquals(from[i], back[i], 1e-9)
        assertTrue(Quads.isConvex(to))
        assertTrue(!Quads.isConvex(doubleArrayOf(0.0, 0.0, 10.0, 10.0, 10.0, 0.0, 0.0, 10.0)))
        val packed = Packed.floats(floatArrayOf(1.5f, -2f, Float.NaN))
        val back2 = Packed.floats(packed)
        assertEquals(1.5f, back2[0], 0f); assertTrue(back2[2].isNaN())
        assertEquals(2, Packed.nearest(intArrayOf(0, 10, 20, 30), 21))
        assertEquals(1, Packed.floor(intArrayOf(0, 10, 20, 30), 19))
    }
}
