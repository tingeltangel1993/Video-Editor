package com.tingeltangel.videoeditor.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.sin
import kotlin.math.sqrt

class StabilizationTest {
    private val fps = 30.0

    /**
     * Analyse aus einem vorgegebenen Kamerapfad (je Bild absolute Lage tx, ty, Winkel, Zoom):
     * die Schritte sind die Differenzen aufeinanderfolgender Lagen – wie sie die Messung liefert.
     */
    private fun analysis(n: Int, path: (Int) -> DoubleArray, cuts: Set<Int> = emptySet()): MotionAnalysis {
        val times = IntArray(n) { Math.round(it * 1e6 / fps).toInt() }
        val steps = FloatArray(n * 4)
        for (k in 1 until n) {
            if (k in cuts) { for (j in 0..3) steps[k * 4 + j] = Float.NaN; continue }
            val a = path(k - 1); val b = path(k)
            val pa = Mat3.similarity(a[0], a[1], a[2], a[3])
            val pb = Mat3.similarity(b[0], b[1], b[2], b[3])
            val step = (pb * pa.inverse()!!).normalized()
            steps[k * 4] = step[2].toFloat(); steps[k * 4 + 1] = step[5].toFloat()
            steps[k * 4 + 2] = atan2(step[3], step[0]).toFloat(); steps[k * 4 + 3] = (sqrt(step[0] * step[0] + step[3] * step[3]) - 1).toFloat()
        }
        return MotionAnalysis("a", 0, times.last().toLong(), 16f / 9f, 480, Packed.ints(times), Packed.floats(steps))
    }

    /** Lage eines Weltpunkts im stabilisierten Bild über die Zeit (Pfad nach Korrektur). */
    private fun stabilizedX(sol: StabilizationSolver.Solution, path: (Int) -> DoubleArray, n: Int): DoubleArray = DoubleArray(n) { k ->
        val p = path(k)
        val raw = Mat3.similarity(p[0], p[1], p[2], p[3]).map(0.0, 0.0)!!
        sol.corrections[k].map(raw[0], raw[1])!![0]
    }

    private fun jitter(values: DoubleArray): Double {
        // Mittlere Abweichung vom gleitenden Mittel über 0,5 s (= Zittern)
        var s = 0.0
        for (k in 8 until values.size - 8) {
            val mean = (k - 7..k + 7).sumOf { values[it] } / 15
            s += (values[k] - mean) * (values[k] - mean)
        }
        return sqrt(s / (values.size - 16))
    }

    private val shakyPan: (Int) -> DoubleArray = { k ->
        val t = k / fps
        // Schwenk 0,1 Bildhöhen/s plus Zittern (7 Hz, 1 % Bildhöhe) und Drehzittern
        doubleArrayOf(0.1 * t + 0.01 * sin(2 * PI * 7 * t), 0.006 * sin(2 * PI * 5.3 * t + 1), 0.004 * sin(2 * PI * 6.1 * t), 1.0)
    }

    @Test
    fun shakeIsRemovedButThePanStays() {
        val n = 150
        val a = analysis(n, shakyPan)
        val sol = StabilizationSolver.solve(Stabilization(strength = 1f, smoothing = 0.5f, autoCrop = true, maxCrop = 0.3f, analysis = a))!!
        val rawX = DoubleArray(n) { shakyPan(it)[0] }
        val stabX = stabilizedX(sol, shakyPan, n)
        val before = jitter(rawX)
        val after = jitter(stabX)
        assertTrue("Zittern vorher $before, nachher $after", after < before * 0.1)
        // Der Schwenk bleibt: der Weltpunkt wandert weiter etwa 0,1 Bildhöhen je Sekunde
        val speed = (stabX[120] - stabX[30]) / (90 / fps)
        assertEquals("Schwenk erhalten", 0.1, speed, 0.01)
        // Gleichbleibender Zoom, der die Ränder abdeckt
        for (c in sol.corrections) assertTrue(StabilizationSolver.requiredZoom(c, 16.0 / 9) <= sol.zoom + 1e-6)
        assertTrue("Zoom ${sol.zoom}", sol.zoom > 1.0 && sol.zoom < 1.1)
        assertFalse(sol.limited)
    }

    @Test
    fun strengthAxesAndRotationAreRespected() {
        val n = 120
        val a = analysis(n, shakyPan)
        val full = StabilizationSolver.solve(Stabilization(strength = 1f, analysis = a))!!
        val half = StabilizationSolver.solve(Stabilization(strength = 0.5f, analysis = a))!!
        for (k in listOf(20, 47, 80)) assertEquals(full.corrections[k][2] / 2, half.corrections[k][2], 2e-4)
        val noX = StabilizationSolver.solve(Stabilization(strength = 1f, horizontal = false, analysis = a))!!
        // Ohne horizontale Stabilisierung bleibt die x-Lage des Weltpunkts unverändert
        val stabX = stabilizedX(noX, shakyPan, n)
        for (k in 10 until n - 10) assertEquals(shakyPan(k)[0], stabX[k], 0.004)
        val noRot = StabilizationSolver.solve(Stabilization(strength = 1f, rotation = false, analysis = a))!!
        for (k in 0 until n) assertEquals(0.0, atan2(noRot.corrections[k][3], noRot.corrections[k][0]), 1e-9)
        val withRot = StabilizationSolver.solve(Stabilization(strength = 1f, analysis = a))!!
        assertTrue((0 until n).maxOf { abs(atan2(withRot.corrections[it][3], withRot.corrections[it][0])) } > 0.002)
    }

    @Test
    fun cropIsLimitedAndCorrectionIsSmoothlyReduced() {
        val n = 150
        // Sehr starkes Wackeln (6 % Bildhöhe)
        val strong: (Int) -> DoubleArray = { k -> doubleArrayOf(0.06 * sin(2 * PI * 3 * k / fps), 0.05 * sin(2 * PI * 2.3 * k / fps), 0.0, 1.0) }
        val a = analysis(n, strong)
        val free = StabilizationSolver.solve(Stabilization(strength = 1f, maxCrop = 0.5f, analysis = a))!!
        val tight = StabilizationSolver.solve(Stabilization(strength = 1f, maxCrop = 0.08f, analysis = a))!!
        assertTrue("ohne Limit ${free.zoom}", free.zoom > 1.1)
        assertTrue(tight.limited)
        assertTrue("Zoom ${tight.zoom}", tight.zoom <= 1.08 + 1e-6)
        for (c in tight.corrections) assertTrue(StabilizationSolver.requiredZoom(c, 16.0 / 9) <= tight.zoom + 1e-6)
        // Auch abgeschwächt beruhigt sie das Bild noch deutlich, ohne neue Sprünge
        val rawX = DoubleArray(n) { strong(it)[0] }
        val stabX = stabilizedX(tight, strong, n)
        assertTrue("abgeschwächt ${jitter(stabX)} vs. ${jitter(rawX)}", jitter(stabX) < jitter(rawX) * 0.8)
        for (k in 1 until n) assertTrue("Sprung bei $k", abs(stabX[k] - stabX[k - 1]) <= abs(rawX[k] - rawX[k - 1]) + 0.004)
        // Manueller Zoom ohne Automatik
        val manual = StabilizationSolver.solve(Stabilization(strength = 1f, autoCrop = false, zoom = 1.3f, analysis = a))!!
        assertEquals(1.3, manual.zoom, 1e-6)
    }

    @Test
    fun sceneCutsSplitThePathAndKindsAreRecognised() {
        val n = 180
        val a = analysis(n, shakyPan, cuts = setOf(90))
        val sol = StabilizationSolver.solve(Stabilization(strength = 1f, analysis = a))!!
        // Nach dem Schnitt beginnt der Pfad neu: keine riesige Korrektur am Schnitt
        assertTrue(abs(sol.corrections[90][2]) < 0.05)
        val shares = sol.kindShares()
        assertTrue("Verwacklung erkannt: $shares", (shares[MotionKind.SHAKE] ?: 0f) > 0.5f)

        // Gleichmäßige Drohnenfahrt ohne Zittern: kaum Korrektur, als Fahrt erkannt
        val drone: (Int) -> DoubleArray = { k -> doubleArrayOf(0.0, 0.08 * k / fps, 0.0, 1.0 + 0.002 * k / fps) }
        val d = StabilizationSolver.solve(Stabilization(strength = 1f, analysis = analysis(n, drone)))!!
        assertTrue("Fahrt: ${d.kindShares()}", (d.kindShares()[MotionKind.TRAVEL] ?: 0f) > 0.6f)
        assertTrue("kaum Korrektur", d.corrections.maxOf { abs(it[5]) } < 0.003)
        // Kameraschwenk (Drehung) als Schwenk
        val pan: (Int) -> DoubleArray = { k -> doubleArrayOf(0.0, 0.0, 10 * PI / 180 * k / fps, 1.0) }
        val pd = StabilizationSolver.solve(Stabilization(strength = 1f, analysis = analysis(n, pan)))!!
        assertTrue("Schwenk: ${pd.kindShares()}", (pd.kindShares()[MotionKind.PAN] ?: 0f) > 0.6f)
        // Plötzlicher Ruck: wird als solcher erkannt
        val jerk: (Int) -> DoubleArray = { k -> doubleArrayOf(if (k < 90) 0.0 else 0.25, 0.0, 0.0, 1.0) }
        val jd = StabilizationSolver.solve(Stabilization(strength = 1f, analysis = analysis(n, jerk)))!!
        assertTrue("Ruck: ${jd.kindShares()}", (jd.kindShares()[MotionKind.SUDDEN] ?: 0f) > 0f)
    }

    @Test
    fun sourceMatrixMatchesTheCorrection() {
        val n = 60
        val a = analysis(n, shakyPan)
        val s = Stabilization(strength = 1f, analysis = a)
        assertNull(StabilizationSolver.sourceMatrix(s.copy(strength = 0f), 0))
        assertNull(StabilizationSolver.sourceMatrix(s.copy(analysis = null), 0))
        val sol = StabilizationSolver.solve(s)!!
        val k = 33
        val m = StabilizationSolver.sourceMatrix(s, (k * 1e6 / fps).toLong())
        assertNotNull(m)
        // Ausgabemitte zeigt den Quellpunkt C⁻¹(0)/… : zurückgerechnet ergibt die Korrektur wieder die Mitte
        val src = m!!.map(0.5, 0.5)!!
        val norm = doubleArrayOf((src[0] - 0.5) * 16.0 / 9, src[1] - 0.5)
        val back = sol.corrections[k].map(norm[0], norm[1])!!
        assertEquals(0.0, back[0], 1e-9)
        assertEquals(0.0, back[1], 1e-9)
        // Ecke der Ausgabe liegt bei Zoom innerhalb der Quelle
        for ((u, v) in listOf(0.0 to 0.0, 1.0 to 0.0, 1.0 to 1.0, 0.0 to 1.0)) {
            val p = m.map(u, v)!!
            assertTrue(p[0] in -1e-6..1.000001 && p[1] in -1e-6..1.000001)
        }
    }
}
