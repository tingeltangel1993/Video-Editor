package com.tingeltangel.videoeditor.core.motion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SegmentationTest {
    private fun yoloOutput(anchors: Int, entries: List<FloatArray>): FloatArray {
        // entries: cx, cy, w, h, classId, conf (im 640er-Letterbox)
        val out = FloatArray((4 + 80 + 32) * anchors)
        entries.forEachIndexed { a, e ->
            out[a] = e[0]; out[anchors + a] = e[1]; out[2 * anchors + a] = e[2]; out[3 * anchors + a] = e[3]
            out[(4 + e[4].toInt()) * anchors + a] = e[5]
        }
        return out
    }

    @Test
    fun yoloDecodeScalesBackAndSuppressesDuplicates() {
        val scale = YoloDecoder.letterboxScale(1280, 720) // 0.5
        assertEquals(0.5f, scale, 1e-6f)
        val out = yoloOutput(8, listOf(
            floatArrayOf(100f, 100f, 40f, 80f, 0f, 0.9f),
            floatArrayOf(102f, 101f, 42f, 80f, 0f, 0.8f), // Dublette derselben Person
            floatArrayOf(300f, 100f, 40f, 80f, 0f, 0.7f), // zweite Person
            floatArrayOf(101f, 100f, 40f, 80f, 16f, 0.6f), // Hund an gleicher Stelle (andere Klasse bleibt)
            floatArrayOf(500f, 100f, 40f, 80f, 2f, 0.2f), // zu unsicher
        ))
        val dets = YoloDecoder.decode(out, 8, scale, 1280, 720)
        assertEquals(3, dets.size)
        val first = dets.first()
        assertEquals(0, first.classId)
        assertEquals(160f, first.box.x0, 1e-3f)
        assertEquals(120f, first.box.y0, 1e-3f)
        assertEquals(240f, first.box.x1, 1e-3f)
        assertEquals(280f, first.box.y1, 1e-3f)
        assertTrue(dets.any { it.classId == 16 })
    }

    @Test
    fun appearanceDistinguishesColours() {
        val w = 20; val h = 20
        fun image(r: Int, g: Int, b: Int) = ByteArray(w * h * 4) { i -> when (i % 4) { 0 -> r; 1 -> g; 2 -> b; else -> 255 }.toByte() }
        val red = Appearance.histogram(image(200, 30, 30), w, h, Box(0f, 0f, 20f, 20f)) { _, _ -> 1f }
        val red2 = Appearance.histogram(image(210, 35, 25), w, h, Box(0f, 0f, 20f, 20f)) { _, _ -> 1f }
        val blue = Appearance.histogram(image(30, 30, 200), w, h, Box(0f, 0f, 20f, 20f)) { _, _ -> 1f }
        assertTrue(Appearance.distance(red, red2) < 0.1f)
        assertTrue(Appearance.distance(red, blue) > 0.9f)
        assertEquals(1f, Appearance.distance(red, null), 0f)
    }

    private val look = FloatArray(Appearance.BINS).also { it[5] = 1f }
    private val otherLook = FloatArray(Appearance.BINS).also { it[100] = 1f }

    @Test
    fun trackerFollowsTargetAndDoesNotSwitchToSimilarObject() {
        val t = CutoutTracker(Box(100f, 100f, 140f, 200f), classId = 0)
        t.update(CutoutTracker.Prompt(t.box, null), t.box, 3000f, look, first = true)
        // Ziel bewegt sich nach rechts, ein anders aussehendes Objekt ist näher an der Vorhersage
        var x = 100f
        repeat(5) {
            x += 10f
            val target = Detection(Box(x, 100f, x + 40f, 200f), 0, 0.9f)
            val decoy = Detection(Box(x - 6f, 100f, x + 34f, 200f), 0, 0.95f)
            val p = t.prompt(listOf(decoy, target)) { b -> if (b == target.box) look else otherLook }
            assertEquals(target, p.detection)
            assertTrue(t.update(p, target.box, 3000f, look))
        }
        assertEquals(x + 10f, t.predicted.x0, 2f) // Geschwindigkeit gelernt
        val back = t.fork()
        assertEquals(t.box, back.predicted) // ohne Geschwindigkeit
        assertTrue(back.appearance === t.appearance)
    }

    @Test
    fun trackerPredictsThroughOcclusionAndReacquiresOnlyMatchingLook() {
        val t = CutoutTracker(Box(100f, 100f, 140f, 200f), classId = 0)
        t.update(CutoutTracker.Prompt(t.box, null), t.box, 3000f, look, first = true)
        // Verdeckt: keine Erkennung, Maske leer
        repeat(3) {
            val p = t.prompt(emptyList()) { look }
            assertNull(p.detection)
            assertNotNull(p.box)
            assertTrue(!t.update(p, null, 0f, null))
        }
        assertEquals(3, t.lost)
        // Fremdes Objekt an derselben Stelle wird nicht übernommen
        val stranger = Detection(Box(100f, 100f, 140f, 200f), 0, 0.9f)
        assertNull(t.prompt(listOf(stranger)) { otherLook }.detection)
        // Das Ziel taucht wieder auf
        val back = Detection(Box(104f, 100f, 144f, 200f), 0, 0.9f)
        val p = t.prompt(listOf(back)) { look }
        assertEquals(back, p.detection)
        assertTrue(t.update(p, back.box, 2900f, look))
        assertEquals(0, t.lost)
        // Nach langer Verdeckung kein Rahmen mehr (keine Phantom-Maske)
        val t2 = CutoutTracker(Box(0f, 0f, 10f, 10f), 0)
        repeat(CutoutTracker.MAX_PREDICT) { t2.update(CutoutTracker.Prompt(null, null), null, 0f, null) }
        assertNull(t2.prompt(emptyList()) { null }.box)
    }

    @Test
    fun shrunkenMaskCountsAsLost() {
        val t = CutoutTracker(Box(100f, 100f, 140f, 200f), 0)
        repeat(4) { t.update(CutoutTracker.Prompt(t.box, null), t.box, 3000f, look, first = it == 0) }
        assertTrue(!t.update(CutoutTracker.Prompt(t.box, null), Box(110f, 110f, 112f, 112f), 50f, look))
    }

    @Test
    fun cropAddsMarginAndStaysInImage() {
        val c = CropPlanner.cropFor(Box(10f, 10f, 50f, 110f), 640, 480)
        assertEquals(0f, c.x0, 0f)
        assertEquals(0f, c.y0, 0f)
        assertEquals(145f, c.y1, 1f) // 100 * 1.7 um Mitte 60 → bis 145
        val small = CropPlanner.cropFor(Box(300f, 200f, 310f, 210f), 640, 480)
        assertEquals(96f, small.width, 1f)
        val (iw, ih) = CropPlanner.inputSize(Box(0f, 0f, 200f, 100f))
        assertEquals(1024, iw); assertEquals(512, ih)
    }

    @Test
    fun priorFollowsCropShift() {
        val prev = SoftMask(10, 10)
        for (y in 0 until 10) for (x in 0 until 5) prev.data[y * 10 + x] = 255.toByte() // linke Hälfte
        val prevCrop = Box(0f, 0f, 100f, 100f)
        // Gleicher Ausschnitt: linke Hälfte innen
        val same = SamGeometry.prior(prev, prevCrop, prevCrop)
        assertTrue(same[128 * 256 + 20] > 7f)
        assertTrue(same[128 * 256 + 230] < -7f)
        // Ausschnitt um 50 nach rechts verschoben: alte linke Hälfte liegt jetzt außerhalb
        val shifted = SamGeometry.prior(prev, prevCrop, Box(50f, 0f, 150f, 100f))
        assertTrue(shifted[128 * 256 + 20] < -7f)
        val (ix, iy) = SamGeometry.toInput(75f, 50f, Box(50f, 0f, 150f, 100f))
        assertEquals(256f, ix, 1e-3f); assertEquals(512f, iy, 1e-3f)
    }

    @Test
    fun logitsAreDownscaledToSoftMask() {
        val w = 8; val h = 4
        val logits = FloatArray(w * h) { i -> if (i % w < 4) 10f else -10f }
        val m = SoftMask.fromLogits(logits, w, h, 4)
        assertEquals(4, m.width); assertEquals(2, m.height)
        assertEquals(255, m[0, 0]); assertEquals(255, m[1, 1]); assertEquals(0, m[3, 0])
        assertEquals(0.5f, m.sample(0.5f, 0.5f), 0.05f) // weicher Übergang an der Kante
        assertEquals(intArrayOf(0, 0, 2, 2).toList(), m.bounds()!!.toList())
    }

    @Test
    fun strayBlobsAreRemoved() {
        val m = SoftMask(20, 10)
        for (y in 2..7) for (x in 2..7) m.data[y * 20 + x] = 255.toByte() // Objekt
        for (y in 2..4) for (x in 15..17) m.data[y * 20 + x] = 255.toByte() // Fleck
        m.data[2 * 20 + 18] = 60 // weicher Rand am Fleck
        val out = MaskOps.keepComponents(m, Box(3f, 3f, 6f, 6f))
        assertEquals(36, out.area())
        assertEquals(0, out[16, 3])
        assertEquals(0, out[18, 2])
        assertEquals(255, out[4, 4])
    }

    @Test
    fun brushAddsAndRemoves() {
        val m = SoftMask(20, 20)
        MaskOps.paint(m, listOf(5f to 10f, 15f to 10f), 2f, add = true)
        assertEquals(255, m[10, 10])
        assertEquals(255, m[5, 10])
        assertEquals(0, m[10, 15])
        MaskOps.paint(m, listOf(10f to 10f), 1.5f, add = false)
        assertEquals(0, m[10, 10])
        assertEquals(255, m[14, 10])
    }

    @Test
    fun correctionsAreCarriedWithObject() {
        val from = Box(100f, 100f, 200f, 300f)
        val to = Box(150f, 100f, 350f, 500f) // verschoben, doppelt so groß
        val moved = MaskOps.carry(listOf(150f to 200f), from, to)
        assertEquals(250f, moved[0].first, 1e-3f)
        assertEquals(300f, moved[0].second, 1e-3f)
        assertEquals(1f, MaskOps.carryWeight(0, 10), 0f)
        assertTrue(MaskOps.carryWeight(5, 10) in 0.4f..0.6f)
        assertEquals(0f, MaskOps.carryWeight(11, 10), 0f)
    }
}

class MaskFileTest {
    @Test
    fun roundTripOutOfOrderWithReplacementAndCopy() {
        val dir = java.nio.file.Files.createTempDirectory("vecm").toFile()
        val a = java.io.File(dir, "a.vecm")
        val m1 = SoftMask(30, 20, ByteArray(600) { (it % 256).toByte() })
        MaskFile.Writer(a).use { w ->
            w.write(FrameMask(66_666, Box(0.1f, 0.2f, 0.5f, 0.9f), Box(0.2f, 0.3f, 0.4f, 0.8f), m1))
            w.write(FrameMask(0, Box(0f, 0f, 1f, 1f), Box(0f, 0f, 1f, 1f), null))
            w.write(FrameMask(33_333, Box(0f, 0f, 1f, 1f), Box(0f, 0f, 1f, 1f), SoftMask(2, 2)))
            w.write(FrameMask(33_333, Box(0f, 0f, 1f, 1f), Box(0f, 0f, 1f, 1f), SoftMask(4, 4, ByteArray(16) { 7 }))) // ersetzt
        }
        MaskFile.Reader(a).use { r ->
            assertEquals(3, r.count)
            assertEquals(listOf(0L, 33_333L, 66_666L), r.timesUs.toList())
            assertEquals(1, r.nearest(40_000))
            assertEquals(2, r.nearest(1_000_000))
            assertEquals(0, r.nearest(-5))
            val f0 = r.read(0)
            assertTrue(!f0.visible)
            assertTrue(!r.isVisible(0))
            assertTrue(r.isVisible(1) && r.isVisible(2))
            val f1 = r.read(1)
            assertEquals(4, f1.mask!!.width); assertEquals(7, f1.mask!![3, 3])
            val f2 = r.read(2)
            assertEquals(0.5f, f2.crop.x1, 0f); assertEquals(0.8f, f2.box.y1, 0f)
            org.junit.Assert.assertArrayEquals(m1.data, f2.mask!!.data)
            val b = java.io.File(dir, "b.vecm")
            MaskFile.Writer(b).use { w -> w.copyFrom(r, 66_666); w.copyFrom(r, 12) }
            MaskFile.Reader(b).use { r2 ->
                assertEquals(1, r2.count)
                org.junit.Assert.assertArrayEquals(m1.data, r2.read(0).mask!!.data)
            }
        }
        dir.deleteRecursively()
    }
}
