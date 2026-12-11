package com.tingeltangel.videoeditor.core.motion

import kotlin.math.max
import kotlin.math.sqrt

/**
 * Merkmalserkennung nach Shi-Tomasi („Good Features to Track“): kleinster Eigenwert des
 * Strukturtensors über ein 5×5-Fenster, Nicht-Maximum-Unterdrückung, Mindestabstand und
 * gleichmäßige Verteilung über ein Raster (damit nicht alle Punkte auf einer Kante landen).
 */
object Features {
    class Corner(val x: Float, val y: Float, val score: Float)

    /**
     * Bis zu [maxCount] Ecken in [img]. [quality] = Anteil des stärksten Werts als Schwelle,
     * [minDistance] in Pixeln, [border] = Abstand zum Rand, [accept] = optionale Bereichsprüfung
     * (z. B. Inneres der Tracking-Fläche).
     */
    fun detect(
        img: GrayImage,
        maxCount: Int,
        quality: Float = 0.01f,
        minDistance: Float = 8f,
        border: Int = 8,
        accept: ((Float, Float) -> Boolean)? = null,
        gradients: Pair<FloatArray, FloatArray>? = null,
    ): List<Corner> {
        val w = img.width
        val h = img.height
        if (w < 2 * border + 3 || h < 2 * border + 3) return emptyList()
        val (gx, gy) = gradients ?: Pyramid.scharr(img)
        // Strukturtensor-Komponenten, dann 5×5-Kastensumme (separabel)
        val xx = FloatArray(w * h)
        val xy = FloatArray(w * h)
        val yy = FloatArray(w * h)
        for (i in 0 until w * h) {
            xx[i] = gx[i] * gx[i]; xy[i] = gx[i] * gy[i]; yy[i] = gy[i] * gy[i]
        }
        val sxx = box5(xx, w, h)
        val sxy = box5(xy, w, h)
        val syy = box5(yy, w, h)
        val score = FloatArray(w * h)
        var best = 0f
        for (y in border until h - border) for (x in border until w - border) {
            val i = y * w + x
            val a = sxx[i]; val b = sxy[i]; val c = syy[i]
            val half = (a + c) / 2
            val d = (a - c) / 2
            val lambda = half - sqrt(d * d + b * b)
            score[i] = lambda
            if (lambda > best) best = lambda
        }
        if (best <= 1e-6f) return emptyList()
        val threshold = best * quality
        val candidates = ArrayList<Corner>()
        for (y in border until h - border) for (x in border until w - border) {
            val i = y * w + x
            val s = score[i]
            if (s < threshold) continue
            // 3×3-Maximum
            var isMax = true
            loop@ for (dy in -1..1) for (dx in -1..1) {
                if (dx == 0 && dy == 0) continue
                if (score[i + dy * w + dx] > s) { isMax = false; break@loop }
            }
            if (!isMax) continue
            if (accept != null && !accept(x.toFloat(), y.toFloat())) continue
            candidates += Corner(x.toFloat(), y.toFloat(), s)
        }
        candidates.sortByDescending { it.score }
        // Mindestabstand über ein Belegungsraster
        val cell = max(1f, minDistance)
        val gw = (w / cell).toInt() + 1
        val gh = (h / cell).toInt() + 1
        val grid = arrayOfNulls<MutableList<Corner>>(gw * gh)
        val out = ArrayList<Corner>()
        val d2 = minDistance * minDistance
        for (c in candidates) {
            val cx = (c.x / cell).toInt()
            val cy = (c.y / cell).toInt()
            var ok = true
            loop@ for (yy2 in (cy - 1).coerceAtLeast(0)..(cy + 1).coerceAtMost(gh - 1)) for (xx2 in (cx - 1).coerceAtLeast(0)..(cx + 1).coerceAtMost(gw - 1)) {
                val list = grid[yy2 * gw + xx2] ?: continue
                for (o in list) {
                    val dx = o.x - c.x; val dy = o.y - c.y
                    if (dx * dx + dy * dy < d2) { ok = false; break@loop }
                }
            }
            if (!ok) continue
            (grid[cy * gw + cx] ?: ArrayList<Corner>().also { grid[cy * gw + cx] = it }).add(c)
            out += c
            if (out.size >= maxCount) break
        }
        return out
    }

    /**
     * Wie [detect], aber gleichmäßig über ein [cols]×[rows]-Raster verteilt: jede Zelle liefert ihre
     * besten Punkte (für die Stabilisierung, damit die Kamerabewegung aus dem ganzen Bild kommt).
     */
    fun detectSpread(img: GrayImage, maxCount: Int, cols: Int = 6, rows: Int = 4, minDistance: Float = 8f, gradients: Pair<FloatArray, FloatArray>? = null): List<Corner> {
        val all = detect(img, maxCount * 4, quality = 0.005f, minDistance = minDistance, gradients = gradients)
        if (all.isEmpty()) return all
        val perCell = max(1, maxCount / (cols * rows))
        val counts = IntArray(cols * rows)
        val picked = ArrayList<Corner>()
        val rest = ArrayList<Corner>()
        for (c in all) {
            val cx = (c.x / img.width * cols).toInt().coerceIn(0, cols - 1)
            val cy = (c.y / img.height * rows).toInt().coerceIn(0, rows - 1)
            val k = cy * cols + cx
            if (counts[k] < perCell) { counts[k]++; picked += c } else rest += c
        }
        for (c in rest) { if (picked.size >= maxCount) break; picked += c }
        return picked
    }

    private fun box5(src: FloatArray, w: Int, h: Int): FloatArray {
        val tmp = FloatArray(w * h)
        for (y in 0 until h) {
            val row = y * w
            var s = 0f
            for (x in -2..2) s += src[row + x.coerceIn(0, w - 1)]
            for (x in 0 until w) {
                tmp[row + x] = s
                s += src[row + (x + 3).coerceAtMost(w - 1)] - src[row + (x - 2).coerceAtLeast(0)]
            }
        }
        val out = FloatArray(w * h)
        for (x in 0 until w) {
            var s = 0f
            for (y in -2..2) s += tmp[y.coerceIn(0, h - 1) * w + x]
            for (y in 0 until h) {
                out[y * w + x] = s
                s += tmp[(y + 3).coerceAtMost(h - 1) * w + x] - tmp[(y - 2).coerceAtLeast(0) * w + x]
            }
        }
        return out
    }
}
