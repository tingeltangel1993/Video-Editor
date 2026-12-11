package com.tingeltangel.videoeditor.core.motion

import java.nio.ByteBuffer
import kotlin.math.floor

/**
 * Graubild (Helligkeit 0–255 als Float, Zeilen von oben nach unten). Grundlage der Bewegungsanalyse;
 * die Analyse rechnet in reduzierter Größe (z. B. 480 Pixel Breite), Ergebnisse werden in
 * normierte Bildkoordinaten umgerechnet und gelten damit für jede Auflösung.
 */
class GrayImage(val width: Int, val height: Int, val data: FloatArray = FloatArray(width * height)) {
    init { require(data.size == width * height) }

    operator fun get(x: Int, y: Int): Float = data[y * width + x]

    /** Bilinear abgetastet; außerhalb an den Rand geklemmt. */
    fun sample(x: Float, y: Float): Float {
        val cx = x.coerceIn(0f, (width - 1).toFloat())
        val cy = y.coerceIn(0f, (height - 1).toFloat())
        val x0 = floor(cx).toInt().coerceAtMost(width - 2).coerceAtLeast(0)
        val y0 = floor(cy).toInt().coerceAtMost(height - 2).coerceAtLeast(0)
        val fx = cx - x0
        val fy = cy - y0
        val i = y0 * width + x0
        val a = data[i]
        val b = data[i + 1]
        val c = data[i + width]
        val d = data[i + width + 1]
        return (a + (b - a) * fx) + ((c + (d - c) * fx) - (a + (b - a) * fx)) * fy
    }

    fun inside(x: Float, y: Float, margin: Float = 0f): Boolean =
        x >= margin && y >= margin && x <= width - 1 - margin && y <= height - 1 - margin

    companion object {
        /**
         * Aus RGBA-Bytes (z. B. glReadPixels). [bottomUp] = Zeilen von unten nach oben (GL) – dann
         * wird gespiegelt, damit y nach unten zeigt. Helligkeit nach BT.601.
         */
        fun fromRgba(buffer: ByteBuffer, width: Int, height: Int, bottomUp: Boolean, into: GrayImage? = null): GrayImage {
            val img = into?.takeIf { it.width == width && it.height == height } ?: GrayImage(width, height)
            val d = img.data
            for (y in 0 until height) {
                val srcRow = if (bottomUp) height - 1 - y else y
                var p = srcRow * width * 4
                var o = y * width
                for (x in 0 until width) {
                    val r = buffer.get(p).toInt() and 0xFF
                    val g = buffer.get(p + 1).toInt() and 0xFF
                    val b = buffer.get(p + 2).toInt() and 0xFF
                    d[o++] = 0.299f * r + 0.587f * g + 0.114f * b
                    p += 4
                }
            }
            return img
        }

        fun fromBytes(bytes: ByteArray, width: Int, height: Int): GrayImage =
            GrayImage(width, height, FloatArray(width * height) { (bytes[it].toInt() and 0xFF).toFloat() })
    }
}

/**
 * Gauß-Pyramide (Binomialfilter 1-4-6-4-1, Halbierung je Stufe) mit Gradienten je Stufe
 * (Scharr-Operator) – für pyramidales Lucas-Kanade und die direkte Flächenausrichtung.
 */
class Pyramid(base: GrayImage, levels: Int) {
    val images: List<GrayImage>
    /** Gradienten je Stufe (x, y), skaliert auf Helligkeitsänderung je Pixel. */
    val gradX: List<FloatArray>
    val gradY: List<FloatArray>

    init {
        val list = ArrayList<GrayImage>()
        list += base
        var cur = base
        while (list.size < levels && cur.width >= 32 && cur.height >= 32) {
            cur = downsample(cur)
            list += cur
        }
        images = list
        gradX = ArrayList()
        gradY = ArrayList()
        for (img in images) {
            val (gx, gy) = scharr(img)
            gradX += gx
            gradY += gy
        }
    }

    val levels: Int get() = images.size

    companion object {
        fun blur(img: GrayImage): GrayImage {
            val w = img.width
            val h = img.height
            val tmp = FloatArray(w * h)
            val src = img.data
            for (y in 0 until h) {
                val row = y * w
                for (x in 0 until w) {
                    val x0 = (x - 2).coerceAtLeast(0); val x1 = (x - 1).coerceAtLeast(0)
                    val x3 = (x + 1).coerceAtMost(w - 1); val x4 = (x + 2).coerceAtMost(w - 1)
                    tmp[row + x] = (src[row + x0] + 4 * src[row + x1] + 6 * src[row + x] + 4 * src[row + x3] + src[row + x4]) / 16f
                }
            }
            val out = FloatArray(w * h)
            for (y in 0 until h) {
                val y0 = (y - 2).coerceAtLeast(0) * w; val y1 = (y - 1).coerceAtLeast(0) * w
                val y3 = (y + 1).coerceAtMost(h - 1) * w; val y4 = (y + 2).coerceAtMost(h - 1) * w
                val row = y * w
                for (x in 0 until w) {
                    out[row + x] = (tmp[y0 + x] + 4 * tmp[y1 + x] + 6 * tmp[row + x] + 4 * tmp[y3 + x] + tmp[y4 + x]) / 16f
                }
            }
            return GrayImage(w, h, out)
        }

        fun downsample(img: GrayImage): GrayImage {
            val b = blur(img)
            val w = (img.width + 1) / 2
            val h = (img.height + 1) / 2
            val out = FloatArray(w * h)
            for (y in 0 until h) {
                val sy = (y * 2).coerceAtMost(img.height - 1)
                for (x in 0 until w) out[y * w + x] = b.data[sy * img.width + (x * 2).coerceAtMost(img.width - 1)]
            }
            return GrayImage(w, h, out)
        }

        /** Scharr-Gradienten (normiert auf Helligkeit je Pixel). */
        fun scharr(img: GrayImage): Pair<FloatArray, FloatArray> {
            val w = img.width
            val h = img.height
            val d = img.data
            val gx = FloatArray(w * h)
            val gy = FloatArray(w * h)
            for (y in 0 until h) {
                val ym = (y - 1).coerceAtLeast(0) * w
                val yp = (y + 1).coerceAtMost(h - 1) * w
                val yc = y * w
                for (x in 0 until w) {
                    val xm = (x - 1).coerceAtLeast(0)
                    val xp = (x + 1).coerceAtMost(w - 1)
                    gx[yc + x] = (3 * (d[ym + xp] - d[ym + xm]) + 10 * (d[yc + xp] - d[yc + xm]) + 3 * (d[yp + xp] - d[yp + xm])) / 32f
                    gy[yc + x] = (3 * (d[yp + xm] - d[ym + xm]) + 10 * (d[yp + x] - d[ym + x]) + 3 * (d[yp + xp] - d[ym + xp])) / 32f
                }
            }
            return gx to gy
        }
    }
}

/** Bilineare Abtastung eines beliebigen Float-Felds (z. B. Gradienten) in Bildgröße [w]×[h]. */
internal fun FloatArray.sampleAt(w: Int, h: Int, x: Float, y: Float): Float {
    val cx = x.coerceIn(0f, (w - 1).toFloat())
    val cy = y.coerceIn(0f, (h - 1).toFloat())
    val x0 = floor(cx).toInt().coerceIn(0, w - 2)
    val y0 = floor(cy).toInt().coerceIn(0, h - 2)
    val fx = cx - x0
    val fy = cy - y0
    val i = y0 * w + x0
    val top = this[i] + (this[i + 1] - this[i]) * fx
    val bottom = this[i + w] + (this[i + w + 1] - this[i + w]) * fx
    return top + (bottom - top) * fy
}
