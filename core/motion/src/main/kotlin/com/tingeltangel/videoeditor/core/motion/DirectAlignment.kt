package com.tingeltangel.videoeditor.core.motion

import com.tingeltangel.videoeditor.core.model.Mat3
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Direkte (pixelbasierte) Ausrichtung einer Fläche: Homographie per inversem kompositionellem
 * Lucas-Kanade (Baker & Matthews) mit 8 Parametern, Helligkeits-/Kontrastausgleich und robuster
 * Huber-Gewichtung. Verfeinert die merkmalsbasierte Schätzung gegen die **Referenzansicht** der
 * Fläche und verhindert so, dass sich Fehler über viele Bilder aufsummieren (Drift).
 */
class PlanarTemplate private constructor(
    private val levels: List<Level>,
) {
    private class Level(
        val factor: Float,
        val px: FloatArray,
        val py: FloatArray,
        val t: FloatArray,
        /** Steilster-Abstieg-Zeilen (8 je Punkt) in normierten Koordinaten. */
        val sd: FloatArray,
        val norm: Mat3,
        val normInv: Mat3,
        val meanT: Float,
        val stdT: Float,
    )

    /** Ergebnis: verfeinerte Homographie (Referenz-Pixel → aktuelles Bild, Stufe 0) und Übereinstimmung. */
    class Result(val homography: Mat3, val ncc: Double)

    /**
     * Richtet die Vorlage im Bild [current] aus, Startwert [initial] (Referenz-Pixel → Bild-Pixel,
     * volle Analysegröße).
     */
    fun align(current: Pyramid, initial: Mat3, iterations: Int = 12): Result {
        var h = initial
        for (lvIndex in levels.indices.reversed()) {
            val lv = levels[lvIndex]
            val levelIndex = levelOf(lv.factor)
            if (levelIndex >= current.levels) continue
            val img = current.images[levelIndex]
            val s = Mat3.scale(1.0 / lv.factor)
            val sInv = Mat3.scale(lv.factor.toDouble())
            // Homographie auf dieser Stufe, in normierten Vorlagenkoordinaten
            var hn = s * h * sInv * lv.normInv
            for (it in 0 until iterations) {
                val step = iterate(lv, img, hn) ?: break
                val upd = Mat3.of(
                    1 + step[0], step[1], step[2],
                    step[3], 1 + step[4], step[5],
                    step[6], step[7], 1.0,
                ).inverse() ?: break
                hn = (hn * upd).normalized()
                var norm = 0.0
                for (v in step) norm += v * v
                if (norm < 1e-10) break
            }
            h = (sInv * hn * lv.norm * s).normalized()
        }
        return Result(h, ncc(levels.first(), current.images[0], Mat3.scale(1.0 / levels.first().factor) * h * Mat3.scale(levels.first().factor.toDouble())))
    }

    /** Übereinstimmung (normierte Kreuzkorrelation, −1…1) der Vorlage unter [h] im Bild. */
    fun score(current: Pyramid, h: Mat3): Double = ncc(levels.first(), current.images[0], h)

    private fun levelOf(factor: Float): Int {
        var f = 1f
        var i = 0
        while (f < factor - 0.01f) { f *= 2; i++ }
        return i
    }

    private fun iterate(lv: Level, img: GrayImage, hn: Mat3): DoubleArray? {
        val n = lv.px.size
        val values = FloatArray(n)
        val valid = BooleanArray(n)
        var sumI = 0.0; var sumI2 = 0.0; var sumT = 0.0; var sumT2 = 0.0
        var count = 0
        for (i in 0 until n) {
            val z = lv.norm.map(lv.px[i].toDouble(), lv.py[i].toDouble()) ?: continue
            val p = hn.map(z[0], z[1]) ?: continue
            val x = p[0].toFloat(); val y = p[1].toFloat()
            if (!img.inside(x, y, 1f)) continue
            val v = img.sample(x, y)
            values[i] = v; valid[i] = true
            sumI += v; sumI2 += v * v; sumT += lv.t[i]; sumT2 += lv.t[i] * lv.t[i]
            count++
        }
        if (count < max(16, n / 4)) return null
        // Helligkeit/Kontrast zweistufig: erst über alle, dann nur über passende Punkte (Verdeckung)
        var mI = sumI / count
        var gain = sqrt(max(1e-6, sumT2 / count - (sumT / count) * (sumT / count))) / sqrt(max(1e-6, sumI2 / count - mI * mI))
        var mT = sumT / count
        val errors = FloatArray(n)
        var sigma = 0.0
        repeat(2) { pass ->
            val abs = ArrayList<Float>(count)
            for (i in 0 until n) if (valid[i]) {
                val e = ((values[i] - mI) * gain + mT - lv.t[i]).toFloat()
                errors[i] = e
                abs += abs(e)
            }
            abs.sort()
            sigma = max(1.5, 1.4826 * abs[abs.size / 2])
            if (pass == 0) {
                var a = 0.0; var a2 = 0.0; var t = 0.0; var t2 = 0.0; var c = 0
                for (i in 0 until n) if (valid[i] && abs(errors[i]) <= 3 * sigma) {
                    a += values[i]; a2 += values[i] * values[i]; t += lv.t[i]; t2 += lv.t[i] * lv.t[i]; c++
                }
                if (c >= 16) {
                    mI = a / c; mT = t / c
                    gain = sqrt(max(1e-6, t2 / c - mT * mT)) / sqrt(max(1e-6, a2 / c - mI * mI))
                }
            }
        }
        // Tukey-Gewichte: deutlich abweichende Punkte (Verdeckung) zählen gar nicht
        val k = 4.685 * sigma
        val hess = Array(8) { DoubleArray(8) }
        val b = DoubleArray(8)
        for (i in 0 until n) if (valid[i]) {
            val e = errors[i].toDouble()
            if (abs(e) >= k) continue
            val u = e / k
            val w = (1 - u * u) * (1 - u * u)
            val o = i * 8
            for (r in 0..7) {
                val sr = lv.sd[o + r] * w
                b[r] += sr * e
                for (c in r..7) hess[r][c] += sr * lv.sd[o + c]
            }
        }
        for (r in 0..7) for (c in 0 until r) hess[r][c] = hess[c][r]
        return Linear.solve(hess, b)
    }

    /**
     * Robuste Übereinstimmung (0…1): Anteil der Vorlagenpunkte, die nach Helligkeits- und
     * Kontrastausgleich zur Vorlage passen. Verdeckte oder aus dem Bild gelaufene Teile zählen als
     * unpassend – eine zu einem Viertel verdeckte Fläche ergibt etwa 0,75, eine ganz verdeckte nahe 0.
     */
    private fun ncc(lv: Level, img: GrayImage, hPix: Mat3): Double {
        val n = lv.px.size
        val v = FloatArray(n)
        val ok = BooleanArray(n)
        for (i in 0 until n) {
            val p = hPix.map(lv.px[i].toDouble(), lv.py[i].toDouble()) ?: continue
            val x = p[0].toFloat(); val y = p[1].toFloat()
            if (!img.inside(x, y, 1f)) continue
            v[i] = img.sample(x, y); ok[i] = true
        }
        if (ok.count { it } < 16) return 0.0
        val tau = max(10.0, 0.3 * lv.stdT)
        var use = ok
        var count = 0
        repeat(2) {
            var sI = 0.0; var sI2 = 0.0; var sT = 0.0; var sT2 = 0.0; var c = 0
            for (i in 0 until n) if (use[i]) { sI += v[i]; sI2 += v[i] * v[i]; sT += lv.t[i]; sT2 += lv.t[i] * lv.t[i]; c++ }
            if (c < 16) return 0.0
            val mI = sI / c; val mT = sT / c
            val gain = sqrt(max(1e-6, sT2 / c - mT * mT)) / sqrt(max(1e-6, sI2 / c - mI * mI))
            val next = BooleanArray(n) { i -> ok[i] && abs((v[i] - mI) * gain + mT - lv.t[i]) <= tau }
            count = next.count { it }
            use = next
        }
        return count / n.toDouble()
    }

    companion object {
        /**
         * Vorlage aus dem Referenzbild [ref] innerhalb des Vierecks [quad] (Pixel der Stufe 0, 8 Werte),
         * höchstens [maxSamples] Punkte je Stufe.
         */
        fun create(ref: Pyramid, quad: DoubleArray, maxSamples: Int = 3000, maxLevels: Int = 3): PlanarTemplate? {
            val list = ArrayList<Level>()
            for (level in 0 until minOf(maxLevels, ref.levels)) {
                val f = (1 shl level).toFloat()
                val q = DoubleArray(8) { quad[it] / f }
                val img = ref.images[level]
                val gx = ref.gradX[level]
                val gy = ref.gradY[level]
                var minX = Double.MAX_VALUE; var minY = Double.MAX_VALUE; var maxX = -Double.MAX_VALUE; var maxY = -Double.MAX_VALUE
                for (i in 0..3) {
                    minX = minOf(minX, q[i * 2]); maxX = maxOf(maxX, q[i * 2])
                    minY = minOf(minY, q[i * 2 + 1]); maxY = maxOf(maxY, q[i * 2 + 1])
                }
                val area = (maxX - minX) * (maxY - minY)
                if (area < 64) break
                val stride = max(1.0, sqrt(area / maxSamples))
                val inside = insideTest(q)
                val xs = ArrayList<Float>(); val ys = ArrayList<Float>()
                var y = minY + stride / 2
                while (y < maxY) {
                    var x = minX + stride / 2
                    while (x < maxX) {
                        if (inside(x, y) && img.inside(x.toFloat(), y.toFloat(), 2f)) { xs += x.toFloat(); ys += y.toFloat() }
                        x += stride
                    }
                    y += stride
                }
                if (xs.size < 32) break
                val cx = (minX + maxX) / 2; val cy = (minY + maxY) / 2
                val scale = max(maxX - minX, maxY - minY) / 2
                val norm = Mat3.of(1 / scale, 0.0, -cx / scale, 0.0, 1 / scale, -cy / scale, 0.0, 0.0, 1.0)
                val normInv = norm.inverse() ?: break
                val n = xs.size
                val t = FloatArray(n)
                val sd = FloatArray(n * 8)
                var sum = 0.0; var sum2 = 0.0
                for (i in 0 until n) {
                    val px = xs[i]; val py = ys[i]
                    t[i] = img.sample(px, py)
                    sum += t[i]; sum2 += t[i] * t[i]
                    // Gradient in normierten Koordinaten
                    val gxv = gx.sampleAt(img.width, img.height, px, py) * scale.toFloat()
                    val gyv = gy.sampleAt(img.width, img.height, px, py) * scale.toFloat()
                    val zx = ((px - cx) / scale).toFloat(); val zy = ((py - cy) / scale).toFloat()
                    val o = i * 8
                    sd[o] = gxv * zx; sd[o + 1] = gxv * zy; sd[o + 2] = gxv
                    sd[o + 3] = gyv * zx; sd[o + 4] = gyv * zy; sd[o + 5] = gyv
                    sd[o + 6] = -gxv * zx * zx - gyv * zx * zy
                    sd[o + 7] = -gxv * zx * zy - gyv * zy * zy
                }
                val mean = (sum / n).toFloat()
                val std = sqrt(max(0.0, sum2 / n - mean * mean)).toFloat()
                list += Level(f, xs.toFloatArray(), ys.toFloatArray(), t, sd, norm, normInv, mean, std)
            }
            if (list.isEmpty()) return null
            // Zu wenig Struktur (einfarbige Fläche): direkte Ausrichtung nicht sinnvoll
            if (list.first().stdT < 2f) return null
            return PlanarTemplate(list)
        }

        /** Punkt-in-Viereck-Test (konvex oder nicht, gerade Kreuzungszahl). */
        fun insideTest(q: DoubleArray): (Double, Double) -> Boolean = { x, y ->
            var inside = false
            var j = 3
            for (i in 0..3) {
                val xi = q[i * 2]; val yi = q[i * 2 + 1]; val xj = q[j * 2]; val yj = q[j * 2 + 1]
                if ((yi > y) != (yj > y) && x < (xj - xi) * (y - yi) / (yj - yi) + xi) inside = !inside
                j = i
            }
            inside
        }
    }
}
