package com.tingeltangel.videoeditor.engine.android.vfi

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import java.io.File
import java.nio.ByteBuffer
import java.security.MessageDigest

/**
 * Zwischenspeicher der Vorschau-Zwischenbilder auf der Platte (JPEG, Qualität 90): je Datei,
 * Rasterabstand (Tempo × Bilddauer) und Rechengröße ein Ordner, darin ein Bild je Rasterpunkt.
 * Was einmal berechnet ist, wird nicht noch einmal berechnet – auch nicht nach einem Neustart.
 * Ältere Ordner werden gelöscht, sobald mehr als [maxBytes] belegt sind. Der Export benutzt diesen
 * Speicher nicht (er rechnet immer in voller Qualität).
 */
class InterpolationCache(private val root: File, private val maxBytes: Long = 1_536L * 1024 * 1024) {

    fun key(uri: String, stepUs: Long, width: Int, height: Int): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(uri.toByteArray())
        val hex = digest.take(10).joinToString("") { "%02x".format(it) }
        return "${hex}_${stepUs}_${width}x$height"
    }

    private fun dir(key: String) = File(root, key)

    private fun file(key: String, index: Long) = File(dir(key), "$index.jpg")

    fun has(key: String, index: Long): Boolean = file(key, index).exists()

    /** Anzahl vorhandener Bilder im Bereich [from]..[to]. */
    fun count(key: String, from: Long, to: Long): Int {
        val names = dir(key).list() ?: return 0
        var n = 0
        for (name in names) {
            val i = name.removeSuffix(".jpg").toLongOrNull() ?: continue
            if (i in from..to) n++
        }
        return n
    }

    fun load(key: String, index: Long): Bitmap? {
        val f = file(key, index)
        if (!f.exists()) return null
        return runCatching { BitmapFactory.decodeFile(f.absolutePath, BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }) }.getOrNull()
    }

    /** Speichert ein Bild (RGBA, oben beginnend). */
    fun store(key: String, index: Long, pixels: ByteBuffer, width: Int, height: Int) {
        val d = dir(key)
        d.mkdirs()
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        try {
            pixels.position(0)
            bitmap.copyPixelsFromBuffer(pixels)
            pixels.position(0)
            val tmp = File(d, "$index.tmp${Thread.currentThread().id}")
            tmp.outputStream().buffered().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            if (!tmp.renameTo(file(key, index))) tmp.delete()
            d.setLastModified(System.currentTimeMillis())
        } catch (t: Throwable) {
            Log.w("Interpolation", "Zwischenbild nicht gespeichert", t)
        } finally {
            bitmap.recycle()
        }
    }

    /** Belegung begrenzen: die am längsten unbenutzten Ordner zuerst löschen. */
    fun trim() {
        val dirs = root.listFiles()?.filter { it.isDirectory } ?: return
        var total = dirs.sumOf { d -> d.listFiles()?.sumOf { it.length() } ?: 0L }
        for (d in dirs.sortedBy { it.lastModified() }) {
            if (total <= maxBytes) break
            val size = d.listFiles()?.sumOf { it.length() } ?: 0L
            d.deleteRecursively()
            total -= size
        }
    }

    fun clear() = root.deleteRecursively()
}
