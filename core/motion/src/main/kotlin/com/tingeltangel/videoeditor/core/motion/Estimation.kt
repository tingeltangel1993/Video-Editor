package com.tingeltangel.videoeditor.core.motion

import com.tingeltangel.videoeditor.core.model.Mat3
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt

/** Bewegungsmodelle zwischen zwei Punktmengen. */
enum class MotionModel(val minSamples: Int) {
    /** Nur Verschiebung (Punkt-Tracking). */
    TRANSLATION(1),
    /** Verschiebung, Drehung, gleichmäßige Skalierung (Kamera-Stabilisierung, Objekt-Tracking). */
    SIMILARITY(2),
    /** Volle Perspektive (Planar Tracking). */
    HOMOGRAPHY(4),
}

/**
 * Robuste Schätzung eines [MotionModel] aus Punktpaaren: RANSAC (zufällige Minimalstichproben,
 * Inlier-Zählung mit Schwelle in Pixeln, adaptive Iterationszahl) und anschließend
 * Kleinste-Quadrate-Lösung über alle Inlier. Deterministisch (fester Zufallsstartwert).
 */
object Estimation {
    class Fit(val model: Mat3, val inliers: BooleanArray, val inlierCount: Int, val rmsError: Double)

    fun fit(model: MotionModel, sx: FloatArray, sy: FloatArray, dx: FloatArray, dy: FloatArray, threshold: Double, seed: Long = 7L, maxIterations: Int = 500): Fit? {
        val n = sx.size
        if (n < model.minSamples) return null
        val all = IntArray(n) { it }
        var best: BooleanArray? = null
        var bestCount = 0
        if (n == model.minSamples) {
            val m = solve(model, sx, sy, dx, dy, all) ?: return null
            val inl = inliers(m, sx, sy, dx, dy, threshold)
            return refine(model, sx, sy, dx, dy, inl, threshold)
        }
        val rnd = java.util.Random(seed)
        var iterations = maxIterations
        var it = 0
        val sample = IntArray(model.minSamples)
        while (it < iterations) {
            it++
            // Stichprobe ohne Wiederholung
            var k = 0
            while (k < sample.size) {
                val c = rnd.nextInt(n)
                var dup = false
                for (j in 0 until k) if (sample[j] == c) dup = true
                if (!dup) sample[k++] = c
            }
            if (model == MotionModel.HOMOGRAPHY && !nonCollinear(sx, sy, sample)) continue
            val m = solve(model, sx, sy, dx, dy, sample) ?: continue
            val inl = inliers(m, sx, sy, dx, dy, threshold)
            val count = inl.count { it }
            if (count > bestCount) {
                bestCount = count
                best = inl
                val ratio = count.toDouble() / n
                val needed = ln(1 - 0.995) / ln(1 - ratio.pow(model.minSamples).coerceIn(1e-9, 1 - 1e-9))
                iterations = minOf(maxIterations, max(20, needed.toInt() + 1))
            }
        }
        val inl = best ?: return null
        if (bestCount < model.minSamples) return null
        return refine(model, sx, sy, dx, dy, inl, threshold)
    }

    private fun refine(model: MotionModel, sx: FloatArray, sy: FloatArray, dx: FloatArray, dy: FloatArray, start: BooleanArray, threshold: Double): Fit? {
        var inl = start
        var m: Mat3? = null
        repeat(3) {
            val idx = inl.indices.filter { inl[it] }.toIntArray()
            if (idx.size < model.minSamples) return null
            m = solve(model, sx, sy, dx, dy, idx) ?: return null
            val next = inliers(m!!, sx, sy, dx, dy, threshold)
            if (next.contentEquals(inl)) return@repeat
            if (next.count { it } < model.minSamples) return@repeat
            inl = next
        }
        val result = m ?: return null
        var sum = 0.0
        var c = 0
        for (i in inl.indices) if (inl[i]) {
            val p = result.map(sx[i].toDouble(), sy[i].toDouble()) ?: continue
            val ex = p[0] - dx[i]; val ey = p[1] - dy[i]
            sum += ex * ex + ey * ey; c++
        }
        return Fit(result, inl, c, if (c > 0) sqrt(sum / c) else 0.0)
    }

    private fun inliers(m: Mat3, sx: FloatArray, sy: FloatArray, dx: FloatArray, dy: FloatArray, threshold: Double): BooleanArray {
        val t2 = threshold * threshold
        return BooleanArray(sx.size) { i ->
            val p = m.map(sx[i].toDouble(), sy[i].toDouble())
            p != null && run {
                val ex = p[0] - dx[i]; val ey = p[1] - dy[i]
                ex * ex + ey * ey <= t2
            }
        }
    }

    private fun nonCollinear(x: FloatArray, y: FloatArray, s: IntArray): Boolean {
        for (a in 0 until s.size) for (b in a + 1 until s.size) for (c in b + 1 until s.size) {
            val cross = (x[s[b]] - x[s[a]]) * (y[s[c]] - y[s[a]]) - (y[s[b]] - y[s[a]]) * (x[s[c]] - x[s[a]])
            if (abs(cross) < 1f) return false
        }
        return true
    }

    /** Kleinste-Quadrate-Lösung über die Indizes [idx]. */
    fun solve(model: MotionModel, sx: FloatArray, sy: FloatArray, dx: FloatArray, dy: FloatArray, idx: IntArray): Mat3? = when (model) {
        MotionModel.TRANSLATION -> {
            var tx = 0.0; var ty = 0.0
            for (i in idx) { tx += dx[i] - sx[i]; ty += dy[i] - sy[i] }
            Mat3.translation(tx / idx.size, ty / idx.size)
        }
        MotionModel.SIMILARITY -> similarity(sx, sy, dx, dy, idx)
        MotionModel.HOMOGRAPHY -> homography(sx, sy, dx, dy, idx)
    }

    /** Ähnlichkeit nach Umeyama (geschlossene Lösung). */
    private fun similarity(sx: FloatArray, sy: FloatArray, dx: FloatArray, dy: FloatArray, idx: IntArray): Mat3? {
        val n = idx.size.toDouble()
        var msx = 0.0; var msy = 0.0; var mdx = 0.0; var mdy = 0.0
        for (i in idx) { msx += sx[i]; msy += sy[i]; mdx += dx[i]; mdy += dy[i] }
        msx /= n; msy /= n; mdx /= n; mdy /= n
        var a = 0.0; var b = 0.0; var ss = 0.0
        for (i in idx) {
            val px = sx[i] - msx; val py = sy[i] - msy
            val qx = dx[i] - mdx; val qy = dy[i] - mdy
            a += px * qx + py * qy
            b += px * qy - py * qx
            ss += px * px + py * py
        }
        if (ss < 1e-9) return Mat3.translation(mdx - msx, mdy - msy)
        val c = a / ss
        val s = b / ss
        val tx = mdx - (c * msx - s * msy)
        val ty = mdy - (s * msx + c * msy)
        return Mat3.of(c, -s, tx, s, c, ty, 0.0, 0.0, 1.0)
    }

    /** Normierte DLT (Hartley) mit h33 = 1, Normalengleichungen per Gauß-Elimination. */
    private fun homography(sx: FloatArray, sy: FloatArray, dx: FloatArray, dy: FloatArray, idx: IntArray): Mat3? {
        val ns = normalizer(sx, sy, idx) ?: return null
        val nd = normalizer(dx, dy, idx) ?: return null
        val ata = Array(8) { DoubleArray(8) }
        val atb = DoubleArray(8)
        val row = DoubleArray(8)
        for (i in idx) {
            val p = ns.map(sx[i].toDouble(), sy[i].toDouble())!!
            val q = nd.map(dx[i].toDouble(), dy[i].toDouble())!!
            val x = p[0]; val y = p[1]; val u = q[0]; val v = q[1]
            // u = (h0 x + h1 y + h2) / (h6 x + h7 y + 1)
            row[0] = x; row[1] = y; row[2] = 1.0; row[3] = 0.0; row[4] = 0.0; row[5] = 0.0; row[6] = -u * x; row[7] = -u * y
            accumulate(ata, atb, row, u)
            row[0] = 0.0; row[1] = 0.0; row[2] = 0.0; row[3] = x; row[4] = y; row[5] = 1.0; row[6] = -v * x; row[7] = -v * y
            accumulate(ata, atb, row, v)
        }
        val h = Linear.solve(ata, atb) ?: return null
        val hn = Mat3.of(h[0], h[1], h[2], h[3], h[4], h[5], h[6], h[7], 1.0)
        val ndInv = nd.inverse() ?: return null
        val result = (ndInv * hn * ns).normalized()
        return result.takeIf { it.isFinite }
    }

    private fun accumulate(ata: Array<DoubleArray>, atb: DoubleArray, row: DoubleArray, rhs: Double) {
        for (r in 0..7) {
            val v = row[r]
            if (v == 0.0) continue
            for (c in 0..7) ata[r][c] += v * row[c]
            atb[r] += v * rhs
        }
    }

    /** Schwerpunkt auf 0, mittlerer Abstand √2. */
    private fun normalizer(x: FloatArray, y: FloatArray, idx: IntArray): Mat3? {
        var mx = 0.0; var my = 0.0
        for (i in idx) { mx += x[i]; my += y[i] }
        mx /= idx.size; my /= idx.size
        var d = 0.0
        for (i in idx) d += sqrt((x[i] - mx) * (x[i] - mx) + (y[i] - my) * (y[i] - my))
        d /= idx.size
        if (d < 1e-9) return null
        val s = sqrt(2.0) / d
        return Mat3.of(s, 0.0, -s * mx, 0.0, s, -s * my, 0.0, 0.0, 1.0)
    }

    /** Parameter einer Ähnlichkeit: Verschiebung, Winkel (Bogenmaß), Skalierung. */
    fun similarityParams(m: Mat3): DoubleArray = doubleArrayOf(m[2], m[5], atan2(m[3], m[0]), sqrt(m[0] * m[0] + m[3] * m[3]))
}

/** Lineare Gleichungssysteme (Gauß mit Spaltenpivotsuche). */
object Linear {
    fun solve(a: Array<DoubleArray>, b: DoubleArray): DoubleArray? {
        val n = b.size
        val m = Array(n) { r -> DoubleArray(n + 1).also { row -> for (c in 0 until n) row[c] = a[r][c]; row[n] = b[r] } }
        for (col in 0 until n) {
            var piv = col
            for (r in col + 1 until n) if (abs(m[r][col]) > abs(m[piv][col])) piv = r
            if (abs(m[piv][col]) < 1e-12) return null
            if (piv != col) { val t = m[piv]; m[piv] = m[col]; m[col] = t }
            for (r in col + 1 until n) {
                val f = m[r][col] / m[col][col]
                if (f == 0.0) continue
                for (c in col..n) m[r][c] -= f * m[col][c]
            }
        }
        val x = DoubleArray(n)
        for (r in n - 1 downTo 0) {
            var s = m[r][n]
            for (c in r + 1 until n) s -= m[r][c] * x[c]
            x[r] = s / m[r][r]
        }
        return x.takeIf { v -> v.all { it.isFinite() } }
    }
}
