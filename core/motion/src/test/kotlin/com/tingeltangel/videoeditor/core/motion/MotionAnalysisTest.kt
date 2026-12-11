package com.tingeltangel.videoeditor.core.motion

import com.tingeltangel.videoeditor.core.model.Mat3
import com.tingeltangel.videoeditor.core.model.Quads
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

class MotionAnalysisTest {
    private val scene = SyntheticScene()
    private val w = 480
    private val h = 320

    /** Kamera blickt auf die ebene Szene: Gieren/Nicken in Grad, Verschiebung in Szenenpixeln, Abstand. */
    private fun camera(yawDeg: Double, pitchDeg: Double, tx: Double, ty: Double, distance: Double = 1.0, rollDeg: Double = 0.0): Mat3 {
        val f = 520.0
        val yaw = yawDeg * PI / 180; val pitch = pitchDeg * PI / 180; val roll = rollDeg * PI / 180
        // R = Rz(roll) · Rx(pitch) · Ry(yaw); Ebene z = 0, Szene zentriert und auf Einheiten von 500 px skaliert
        val cy = cos(yaw); val sy = sin(yaw); val cp = cos(pitch); val sp = sin(pitch); val cr = cos(roll); val sr = sin(roll)
        val ry = arrayOf(doubleArrayOf(cy, 0.0, sy), doubleArrayOf(0.0, 1.0, 0.0), doubleArrayOf(-sy, 0.0, cy))
        val rx = arrayOf(doubleArrayOf(1.0, 0.0, 0.0), doubleArrayOf(0.0, cp, -sp), doubleArrayOf(0.0, sp, cp))
        val rz = arrayOf(doubleArrayOf(cr, -sr, 0.0), doubleArrayOf(sr, cr, 0.0), doubleArrayOf(0.0, 0.0, 1.0))
        fun mul(a: Array<DoubleArray>, b: Array<DoubleArray>) = Array(3) { i -> DoubleArray(3) { j -> (0..2).sumOf { a[i][it] * b[it][j] } } }
        val r = mul(rz, mul(rx, ry))
        val k = Mat3.of(f, 0.0, w / 2.0, 0.0, f, h / 2.0, 0.0, 0.0, 1.0)
        val plane = Mat3.of(r[0][0], r[0][1], tx / 500, r[1][0], r[1][1], ty / 500, r[2][0], r[2][1], distance)
        val center = Mat3.of(1 / 500.0, 0.0, -scene.width / 1000.0, 0.0, 1 / 500.0, -scene.height / 1000.0, 0.0, 0.0, 1.0)
        return (k * plane * center).normalized()
    }

    private fun pyr(img: GrayImage) = Pyramid(img, 4)

    private fun maxCornerError(a: DoubleArray, b: DoubleArray): Double = (0..3).maxOf { hypot(a[it * 2] - b[it * 2], a[it * 2 + 1] - b[it * 2 + 1]) }

    @Test
    fun opticalFlowFindsSubpixelAndLargeShifts() {
        for ((sx, sy) in listOf(3.4 to -2.1, 24.6 to 17.3)) {
            val a = scene.render(Mat3.translation(-200.0, -150.0), w, h)
            val b = scene.render(Mat3.translation(-200.0 + sx, -150.0 + sy), w, h)
            val pa = pyr(a); val pb = pyr(b)
            val corners = Features.detect(a, 120, border = 30)
            assertTrue("Merkmale gefunden: ${corners.size}", corners.size >= 60)
            val px = FloatArray(corners.size) { corners[it].x }
            val py = FloatArray(corners.size) { corners[it].y }
            val flow = OpticalFlow.trackChecked(pa, pb, px, py)
            val errors = corners.indices.filter { flow.ok[it] }.map { hypot(flow.x[it] - px[it] - sx, flow.y[it] - py[it] - sy) }.sorted()
            assertTrue("verfolgt ${errors.size}", errors.size >= corners.size * 0.8)
            assertTrue("Median-Fehler ${errors[errors.size / 2]} px bei ($sx, $sy)", errors[errors.size / 2] < 0.08)
        }
    }

    @Test
    fun homographyIsRecoveredDespiteOutliers() {
        val truth = Mat3.of(1.08, 0.12, 14.0, -0.05, 0.93, -9.0, 0.0006, -0.0004, 1.0)
        val rnd = java.util.Random(11)
        val n = 200
        val sx = FloatArray(n); val sy = FloatArray(n); val dx = FloatArray(n); val dy = FloatArray(n)
        for (i in 0 until n) {
            sx[i] = rnd.nextFloat() * 400; sy[i] = rnd.nextFloat() * 300
            val p = truth.map(sx[i].toDouble(), sy[i].toDouble())!!
            if (i % 3 == 0) { dx[i] = rnd.nextFloat() * 400; dy[i] = rnd.nextFloat() * 300 } // 33 % Ausreißer
            else { dx[i] = (p[0] + rnd.nextGaussian() * 0.3).toFloat(); dy[i] = (p[1] + rnd.nextGaussian() * 0.3).toFloat() }
        }
        val fit = Estimation.fit(MotionModel.HOMOGRAPHY, sx, sy, dx, dy, threshold = 1.5)
        assertNotNull(fit)
        val q = doubleArrayOf(0.0, 0.0, 400.0, 0.0, 400.0, 300.0, 0.0, 300.0)
        val err = maxCornerError(Quads.map(fit!!.model, q)!!, Quads.map(truth, q)!!)
        assertTrue("Eckenfehler $err px", err < 0.4)
        assertTrue("Inlier ${fit.inlierCount}", fit.inlierCount in 125..140)
    }

    @Test
    fun cameraMotionMeasuresShakeAsSimilarity() {
        val base = camera(0.0, 0.0, 0.0, 0.0)
        // 1,5° Drehung, 2 % Zoom und Versatz um die Bildmitte
        val c = Mat3.translation(w / 2.0, h / 2.0)
        val step = c * Mat3.similarity(5.0, -3.0, 1.5 * PI / 180, 1.02) * c.inverse()!!
        val a = scene.render(base, w, h)
        val b = scene.render(step * base, w, h)
        val m = CameraMotion.estimate(pyr(a), pyr(b))
        assertTrue(m.valid)
        assertEquals("dx", 5.0 / h, m.dx, 0.15 / h)
        assertEquals("dy", -3.0 / h, m.dy, 0.15 / h)
        assertEquals("Winkel", 1.5 * PI / 180, m.angle, 0.0006)
        assertEquals("Zoom", 1.02, m.scale, 0.0006)
    }

    @Test
    fun cameraMotionIgnoresAMovingObject() {
        val base = camera(0.0, 0.0, 0.0, 0.0)
        val a = scene.render(base, w, h, occluder = intArrayOf(300, 60, 420, 200))
        // Kamera 3 px nach rechts, das Objekt 25 px nach links
        val b = scene.render(Mat3.translation(3.0, 0.0) * base, w, h, occluder = intArrayOf(275, 60, 395, 200))
        val m = CameraMotion.estimate(pyr(a), pyr(b))
        assertEquals(3.0 / h, m.dx, 0.2 / h)
        assertEquals(0.0, m.dy, 0.2 / h)
    }

    /** Drohnenflug seitlich an einer Fassade vorbei: Gieren −18° → +18°, Versatz, leichtes Nicken. */
    private fun facadeFlight(frames: Int, occludeFrom: Int = -1, occludeTo: Int = -1, occluder: (Int) -> IntArray? = { null }): List<Pair<Mat3, GrayImage>> =
        (0 until frames).map { k ->
            val t = k / (frames - 1.0)
            val hm = camera(-18 + 36 * t, 6 * sin(t * PI), 50 - 150 * t, 20 * t, distance = 1.15 - 0.25 * t, rollDeg = 3 * sin(2 * PI * t))
            hm to scene.render(hm, w, h, occluder = if (k in occludeFrom..occludeTo) occluder(k) else null)
        }

    private fun trackSequence(kind: TrackerKind, frames: List<Pair<Mat3, GrayImage>>, quad0: DoubleArray): List<Pair<SurfaceTracker.Step?, DoubleArray>> {
        val pyramids = frames.map { pyr(it.second) }
        val tracker = SurfaceTracker(kind, pyramids[0], quad0)
        val sceneQuad = Quads.map(frames[0].first.inverse()!!, quad0)!!
        val out = ArrayList<Pair<SurfaceTracker.Step?, DoubleArray>>()
        out += null to quad0
        for (k in 1 until frames.size) {
            val step = tracker.step(pyramids[k - 1], pyramids[k])
            out += step to Quads.map(frames[k].first, sceneQuad)!!
            if (!step.ok) break
        }
        return out
    }

    @Test
    fun planarTrackerFollowsAFacadeInPerspectiveWithoutDrift() {
        val frames = facadeFlight(36)
        val quad0 = doubleArrayOf(170.0, 90.0, 320.0, 100.0, 315.0, 230.0, 165.0, 220.0)
        val result = trackSequence(TrackerKind.PLANAR, frames, quad0)
        assertEquals("alle Bilder verfolgt", frames.size, result.size)
        val errors = result.drop(1).map { (s, truth) -> maxCornerError(s!!.quad, truth) }
        val worst = errors.maxOrNull()!!
        println("Planar: größter Eckenfehler ${"%.2f".format(worst)} px, letzter ${"%.2f".format(errors.last())} px, NCC min ${result.drop(1).minOf { it.first!!.quality }}")
        assertTrue("Eckenfehler $worst px", worst < 1.5)
        assertTrue("kein Drift: letzter Fehler ${errors.last()}", errors.last() < 1.5)
        // Die Fläche verzerrt sich tatsächlich perspektivisch (keine reine Ähnlichkeit)
        val last = result.last().second
        val leftEdge = hypot(last[6] - last[0], last[7] - last[1])
        val rightEdge = hypot(last[4] - last[2], last[5] - last[3])
        assertTrue("Perspektive: linke Kante $leftEdge, rechte $rightEdge", abs(leftEdge - rightEdge) / max(leftEdge, rightEdge) > 0.08)
    }

    @Test
    fun planarTrackerSurvivesPartialOcclusionAndReportsFullOcclusion() {
        // Ein Mast schiebt sich über ein Viertel der Fläche
        val frames = facadeFlight(30, 8, 20) { k -> intArrayOf(150 + k * 3, 0, 190 + k * 3, h) }
        val quad0 = doubleArrayOf(170.0, 90.0, 320.0, 100.0, 315.0, 230.0, 165.0, 220.0)
        val result = trackSequence(TrackerKind.PLANAR, frames, quad0)
        assertEquals("teilweise verdeckt weiter verfolgt", frames.size, result.size)
        val worst = result.drop(1).maxOf { (s, truth) -> maxCornerError(s!!.quad, truth) }
        assertTrue("Eckenfehler trotz Verdeckung $worst px", worst < 2.0)

        // Vollständig verdeckt: Verlust wird gemeldet statt falscher Lage
        val covered = facadeFlight(12, 6, 11) { intArrayOf(0, 0, w, h) }
        val lost = trackSequence(TrackerKind.PLANAR, covered, quad0)
        assertFalse("Verlust erkannt", lost.last().first!!.ok)
        assertEquals(7, lost.size)
    }

    @Test
    fun objectTrackerFollowsPositionScaleAndRotation() {
        val bg = SyntheticScene(seed = 9L)
        val frames = (0 until 30).map { k ->
            val t = k / 29.0
            val motion = Mat3.translation(150.0 + 140 * t, 120.0 + 40 * sin(PI * t)) * Mat3.similarity(0.0, 0.0, 25 * PI / 180 * t, 1.0 + 0.45 * t) * Mat3.translation(-60.0, -45.0)
            // Objekt (120×90 aus der Szene) über ruhigem Hintergrund
            val back = bg.render(Mat3.translation(-100.0, -100.0), w, h)
            val inv = motion.inverse()!!
            for (y in 0 until h) for (x in 0 until w) {
                val s = inv.map(x.toDouble(), y.toDouble())!!
                if (s[0] in 0.0..120.0 && s[1] in 0.0..90.0) back.data[y * w + x] = scene.texture.sample((s[0] + 400).toFloat(), (s[1] + 300).toFloat())
            }
            motion to back
        }
        val quad0 = Quads.map(frames[0].first, doubleArrayOf(8.0, 8.0, 112.0, 8.0, 112.0, 82.0, 8.0, 82.0))!!
        val pyramids = frames.map { pyr(it.second) }
        val tracker = SurfaceTracker(TrackerKind.OBJECT, pyramids[0], quad0)
        var worst = 0.0
        for (k in 1 until frames.size) {
            val s = tracker.step(pyramids[k - 1], pyramids[k])
            assertTrue("Bild $k verfolgt", s.ok)
            val truth = Quads.map(frames[k].first, doubleArrayOf(8.0, 8.0, 112.0, 8.0, 112.0, 82.0, 8.0, 82.0))!!
            worst = max(worst, maxCornerError(s.quad, truth))
        }
        println("Objekt: größter Eckenfehler ${"%.2f".format(worst)} px")
        assertTrue("Objekt-Eckenfehler $worst", worst < 2.5)
    }

    @Test
    fun pointTrackerFollowsASinglePoint() {
        val frames = facadeFlight(30)
        val p0 = doubleArrayOf(240.0, 160.0)
        val r = 10.0
        val quad0 = doubleArrayOf(p0[0] - r, p0[1] - r, p0[0] + r, p0[1] - r, p0[0] + r, p0[1] + r, p0[0] - r, p0[1] + r)
        val sceneP = frames[0].first.inverse()!!.map(p0[0], p0[1])!!
        val pyramids = frames.map { pyr(it.second) }
        val tracker = SurfaceTracker(TrackerKind.POINT, pyramids[0], quad0)
        var worst = 0.0
        for (k in 1 until frames.size) {
            val s = tracker.step(pyramids[k - 1], pyramids[k])
            assertTrue(s.ok)
            val c = Quads.center(s.quad)
            val truth = frames[k].first.map(sceneP[0], sceneP[1])!!
            worst = max(worst, hypot(c[0] - truth[0], c[1] - truth[1]))
        }
        println("Punkt: größter Fehler ${"%.2f".format(worst)} px")
        assertTrue("Punktfehler $worst", worst < 1.5)
    }
}
