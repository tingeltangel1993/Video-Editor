package com.tingeltangel.videoeditor.engine.android.video

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.opengl.GLES30
import android.opengl.GLUtils
import com.tingeltangel.videoeditor.core.model.ClipMask
import com.tingeltangel.videoeditor.core.model.MaskGeometry
import com.tingeltangel.videoeditor.core.model.MaskMode

/**
 * Rastert die Form einer Maske (ohne weiche Kante) als 8-Bit-Deckung und lädt sie als Textur
 * hoch. Formen werden mit Kantenglättung als Kubik-Kurve gefüllt, Pinselstriche als runde Linien
 * gezogen (Radiergummi löscht). Das Ergebnis wird je Form und Größe zwischengespeichert: ändern
 * sich nur weiche Kante, Härte, Deckkraft, Modus oder Umkehren, wird nicht neu gerastert.
 * Nur auf dem GL-Thread benutzen.
 */
internal class MaskRaster {
    /** Alles, was die Rasterung beeinflusst. */
    private data class Key(val mask: ClipMask, val width: Int, val height: Int)
    private class Entry(val texture: Int, val width: Int, val height: Int, var lastUsed: Long)

    /** Freigewordene Texturen je Größe – animierte Masken rastern jedes Bild neu, ohne neue Texturen. */
    private val spare = HashMap<Long, ArrayDeque<Int>>()

    private val cache = LinkedHashMap<Key, Entry>(16, 0.75f, true)
    private var bitmap: Bitmap? = null
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = 0xFFFFFFFF.toInt() }
    private val brush = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = 0xFFFFFFFF.toInt()
    }
    private val eraser = Paint(brush).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = 0xFFFFFFFF.toInt() }
    private val dotEraser = Paint(dot).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) }
    private val path = Path()
    private var tick = 0L

    /** Anzahl Rasterungen seit dem Start (Tests: Zwischenspeicher greift). */
    var rasterCount = 0
        private set

    /** Textur (GL_ALPHA, Zeile 0 = oben) der Form von [mask] in [width] × [height] Pixeln. */
    fun texture(mask: ClipMask, width: Int, height: Int): Int {
        val now = ++tick
        val key = Key(shapeOnly(mask), width, height)
        cache[key]?.let { it.lastUsed = now; return it.texture }
        val bmp = bitmapOf(width, height)
        draw(key.mask, bmp)
        rasterCount++
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + SCRATCH_UNIT)
        // 1 Byte je Pixel: Zeilen sind nur bei passender Ausrichtung ohne Versatz lesbar
        GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, if (bmp.rowBytes == width) 1 else 4)
        val reused = spare[sizeKey(width, height)]?.removeFirstOrNull()
        val texture = if (reused != null) {
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, reused)
            GLUtils.texSubImage2D(GLES30.GL_TEXTURE_2D, 0, 0, 0, bmp)
            reused
        } else {
            Gl.createTexture().also { GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bmp, 0) }
        }
        Gl.check("Maske hochladen")
        cache[key] = Entry(texture, width, height, now)
        trim(now)
        return texture
    }

    private fun shapeOnly(m: ClipMask) = m.copy(
        id = "", name = "", enabled = true, mode = MaskMode.ADD, inverted = false, feather = 0f, hardness = 0f, opacity = 1f,
    )

    private fun bitmapOf(width: Int, height: Int): Bitmap {
        val current = bitmap
        if (current != null && current.width == width && current.height == height) return current
        current?.recycle()
        return Bitmap.createBitmap(width, height, Bitmap.Config.ALPHA_8).also { bitmap = it }
    }

    /** Form in Pixeln: Ebenen-Einheit = Bildhöhe, (0, 0) = Bildmitte. */
    private fun draw(m: ClipMask, bmp: Bitmap) {
        bmp.eraseColor(0)
        val canvas = Canvas(bmp)
        val unit = bmp.height.toFloat()
        val ox = bmp.width / 2f
        val oy = bmp.height / 2f
        if (m.shape.isFreehand) {
            for (stroke in MaskGeometry.strokesInLayer(m)) {
                val p = stroke.points
                if (p.size < 2) continue
                val radius = stroke.radius * unit
                if (p.size == 2) {
                    canvas.drawCircle(ox + p[0] * unit, oy + p[1] * unit, radius, if (stroke.erase) dotEraser else dot)
                    continue
                }
                path.rewind()
                path.moveTo(ox + p[0] * unit, oy + p[1] * unit)
                var i = 2
                while (i + 1 < p.size) {
                    path.lineTo(ox + p[i] * unit, oy + p[i + 1] * unit)
                    i += 2
                }
                val paint = if (stroke.erase) eraser else brush
                paint.strokeWidth = radius * 2f
                canvas.drawPath(path, paint)
            }
            return
        }
        val o = MaskGeometry.outline(m)
        if (o.isEmpty()) return
        path.rewind()
        path.moveTo(ox + o[0] * unit, oy + o[1] * unit)
        var i = 2
        while (i + 5 < o.size) {
            path.cubicTo(ox + o[i] * unit, oy + o[i + 1] * unit, ox + o[i + 2] * unit, oy + o[i + 3] * unit, ox + o[i + 4] * unit, oy + o[i + 5] * unit)
            i += 6
        }
        path.close()
        canvas.drawPath(path, fill)
    }

    private fun trim(now: Long) {
        if (cache.size <= MAX_ENTRIES) return
        val iterator = cache.entries.iterator()
        while (iterator.hasNext() && cache.size > MAX_ENTRIES / 2) {
            val (_, entry) = iterator.next()
            if (entry.lastUsed < now) {
                val queue = spare.getOrPut(sizeKey(entry.width, entry.height)) { ArrayDeque() }
                if (queue.size < MAX_SPARE) queue.addLast(entry.texture) else Gl.deleteTexture(entry.texture)
                iterator.remove()
            }
        }
    }

    private fun sizeKey(w: Int, h: Int) = (w.toLong() shl 32) or h.toLong()

    fun release() {
        cache.values.forEach { Gl.deleteTexture(it.texture) }
        cache.clear()
        spare.values.forEach { queue -> queue.forEach { Gl.deleteTexture(it) } }
        spare.clear()
        bitmap?.recycle()
        bitmap = null
    }

    companion object {
        /** Eigene Textureinheit fürs Hochladen, damit laufende Pässe ihre Bindungen behalten. */
        const val SCRATCH_UNIT = 13
        const val MAX_ENTRIES = 8
        const val MAX_SPARE = 2

        /** Größte Kante der Maskenfläche (schärfer braucht es nicht, darüber kostet es nur Speicher). */
        const val MAX_SIZE = 2048
    }
}
