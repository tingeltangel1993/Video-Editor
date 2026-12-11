package com.tingeltangel.videoeditor.core.motion

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sqrt

/**
 * Pyramidaler Lucas-Kanade-Fluss (Bouguet): verfolgt einzelne Punkte von Bild A nach Bild B. Je
 * Pyramidenstufe von grob nach fein wird die Verschiebung iterativ so bestimmt, dass das Fenster
 * um den Punkt in B möglichst gleich dem in A ist. Große Bewegungen fängt die grobe Stufe ab.
 * Mit [trackChecked] zusätzlich Vorwärts-Rückwärts-Prüfung (verwirft unsichere Punkte).
 */
object OpticalFlow {
    class Result(
        val x: FloatArray,
        val y: FloatArray,
        /** true = verfolgt. */
        val ok: BooleanArray,
        /** Mittlere Helligkeitsabweichung im Fenster (0–255). */
        val error: FloatArray,
    )

    fun track(
        a: Pyramid,
        b: Pyramid,
        px: FloatArray,
        py: FloatArray,
        radius: Int = 7,
        iterations: Int = 20,
        guessX: FloatArray? = null,
        guessY: FloatArray? = null,
    ): Result {
        val n = px.size
        val outX = FloatArray(n)
        val outY = FloatArray(n)
        val ok = BooleanArray(n)
        val err = FloatArray(n)
        val levels = minOf(a.levels, b.levels)
        val win = (2 * radius + 1) * (2 * radius + 1)
        val ia = FloatArray(win)
        val ix = FloatArray(win)
        val iy = FloatArray(win)
        for (k in 0 until n) {
            var gx = 0f
            var gy = 0f
            if (guessX != null && guessY != null) {
                val f = (1 shl (levels - 1)).toFloat()
                gx = (guessX[k] - px[k]) / f
                gy = (guessY[k] - py[k]) / f
            }
            var good = true
            var lastErr = 0f
            for (level in levels - 1 downTo 0) {
                val f = (1 shl level).toFloat()
                val imgA = a.images[level]
                val imgB = b.images[level]
                val w = imgA.width
                val h = imgA.height
                val cx = px[k] / f
                val cy = py[k] / f
                if (!imgA.inside(cx, cy, radius.toFloat() + 1)) {
                    if (level == 0) { good = false; break }
                    gx *= 2; gy *= 2
                    continue
                }
                // Fenster in A und Gradienten (einmal je Stufe)
                var gxx = 0f; var gxy = 0f; var gyy = 0f
                var i = 0
                val gxA = a.gradX[level]
                val gyA = a.gradY[level]
                // Gleicher Subpixel-Anteil für das ganze Fenster: Gewichte einmal berechnen
                val ax0 = floor(cx).toInt(); val ay0 = floor(cy).toInt()
                val afx = cx - ax0; val afy = cy - ay0
                val w00 = (1 - afx) * (1 - afy); val w10 = afx * (1 - afy); val w01 = (1 - afx) * afy; val w11 = afx * afy
                val dA = imgA.data
                for (dy in -radius..radius) {
                    var o = (ay0 + dy) * w + ax0 - radius
                    for (dx in -radius..radius) {
                        val v = dA[o] * w00 + dA[o + 1] * w10 + dA[o + w] * w01 + dA[o + w + 1] * w11
                        val dxv = gxA[o] * w00 + gxA[o + 1] * w10 + gxA[o + w] * w01 + gxA[o + w + 1] * w11
                        val dyv = gyA[o] * w00 + gyA[o + 1] * w10 + gyA[o + w] * w01 + gyA[o + w + 1] * w11
                        ia[i] = v; ix[i] = dxv; iy[i] = dyv
                        gxx += dxv * dxv; gxy += dxv * dyv; gyy += dyv * dyv
                        i++; o++
                    }
                }
                val det = gxx * gyy - gxy * gxy
                val minEig = ((gxx + gyy) - sqrt((gxx - gyy) * (gxx - gyy) + 4 * gxy * gxy)) / (2f * win)
                if (det < 1e-6f || minEig < 1e-3f) {
                    if (level == 0) { good = false; break }
                    gx *= 2; gy *= 2
                    continue
                }
                var vx = 0f
                var vy = 0f
                for (it in 0 until iterations) {
                    var bx = 0f; var by = 0f
                    var e = 0f
                    i = 0
                    val ox = cx + gx + vx
                    val oy = cy + gy + vy
                    val bw = imgB.width
                    val bx0 = floor(ox).toInt(); val by0 = floor(oy).toInt()
                    if (bx0 - radius >= 0 && by0 - radius >= 0 && bx0 + radius + 1 < bw && by0 + radius + 1 < imgB.height) {
                        val bfx = ox - bx0; val bfy = oy - by0
                        val v00 = (1 - bfx) * (1 - bfy); val v10 = bfx * (1 - bfy); val v01 = (1 - bfx) * bfy; val v11 = bfx * bfy
                        val dB = imgB.data
                        for (dy in -radius..radius) {
                            var o = (by0 + dy) * bw + bx0 - radius
                            for (dx in -radius..radius) {
                                val diff = ia[i] - (dB[o] * v00 + dB[o + 1] * v10 + dB[o + bw] * v01 + dB[o + bw + 1] * v11)
                                bx += diff * ix[i]; by += diff * iy[i]
                                e += abs(diff)
                                i++; o++
                            }
                        }
                    } else {
                        for (dy in -radius..radius) for (dx in -radius..radius) {
                            val diff = ia[i] - imgB.sample(ox + dx, oy + dy)
                            bx += diff * ix[i]; by += diff * iy[i]
                            e += abs(diff)
                            i++
                        }
                    }
                    lastErr = e / win
                    val ddx = (gyy * bx - gxy * by) / det
                    val ddy = (gxx * by - gxy * bx) / det
                    vx += ddx; vy += ddy
                    if (ddx * ddx + ddy * ddy < 1e-4f) break
                }
                gx += vx; gy += vy
                if (level > 0) { gx *= 2; gy *= 2 }
            }
            val nx = px[k] + gx
            val ny = py[k] + gy
            val base = b.images[0]
            ok[k] = good && nx.isFinite() && ny.isFinite() && base.inside(nx, ny, radius.toFloat())
            outX[k] = nx
            outY[k] = ny
            err[k] = lastErr
        }
        return Result(outX, outY, ok, err)
    }

    /**
     * Vorwärts A→B und zurück B→A: Punkte, die nicht innerhalb von [maxFbError] Pixeln an ihren
     * Ursprung zurückfinden (Verdeckung, Spiegelung, Wiederholmuster), gelten als nicht verfolgt.
     */
    fun trackChecked(a: Pyramid, b: Pyramid, px: FloatArray, py: FloatArray, radius: Int = 7, maxFbError: Float = 1f, maxError: Float = 30f): Result {
        val fwd = track(a, b, px, py, radius)
        val back = track(b, a, fwd.x, fwd.y, radius)
        val ok = BooleanArray(px.size) { k ->
            fwd.ok[k] && back.ok[k] && fwd.error[k] <= maxError && run {
                val dx = back.x[k] - px[k]
                val dy = back.y[k] - py[k]
                dx * dx + dy * dy <= maxFbError * maxFbError
            }
        }
        return Result(fwd.x, fwd.y, ok, fwd.error)
    }
}
