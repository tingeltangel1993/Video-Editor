package com.tingeltangel.videoeditor.core.model

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64
import java.util.Collections
import java.util.WeakHashMap

/**
 * Kompakte Speicherung langer Zahlenreihen (Bewegungsdaten je Bild) in der Projektdatei: Base64
 * von Little-Endian-Werten. Ein 10-Minuten-Clip mit 30 fps und 8 Werten je Bild belegt so etwa
 * 770 KB statt mehrerer MB als JSON-Zahlenliste. Gelesene Reihen werden je Zeichenkette
 * zwischengespeichert, damit Vorschau und Export pro Bild nicht neu dekodieren.
 */
object Packed {
    private val floatCache = Collections.synchronizedMap(WeakHashMap<String, FloatArray>())
    private val intCache = Collections.synchronizedMap(WeakHashMap<String, IntArray>())

    fun floats(values: FloatArray): String {
        val b = ByteBuffer.allocate(values.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        for (v in values) b.putFloat(v)
        return Base64.getEncoder().encodeToString(b.array())
    }

    fun ints(values: IntArray): String {
        val b = ByteBuffer.allocate(values.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        for (v in values) b.putInt(v)
        return Base64.getEncoder().encodeToString(b.array())
    }

    fun floats(text: String): FloatArray {
        if (text.isEmpty()) return FloatArray(0)
        floatCache[text]?.let { return it }
        val bytes = try { Base64.getDecoder().decode(text) } catch (_: IllegalArgumentException) { return FloatArray(0) }
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val out = FloatArray(bytes.size / 4) { b.getFloat() }
        floatCache[text] = out
        return out
    }

    fun ints(text: String): IntArray {
        if (text.isEmpty()) return IntArray(0)
        intCache[text]?.let { return it }
        val bytes = try { Base64.getDecoder().decode(text) } catch (_: IllegalArgumentException) { return IntArray(0) }
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val out = IntArray(bytes.size / 4) { b.getInt() }
        intCache[text] = out
        return out
    }

    /**
     * Index des Werts in [sorted] (aufsteigend), der [value] am nächsten liegt; −1 bei leerer Reihe.
     */
    fun nearest(sorted: IntArray, value: Long): Int {
        if (sorted.isEmpty()) return -1
        var lo = 0
        var hi = sorted.size - 1
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (sorted[mid] < value) lo = mid + 1 else hi = mid
        }
        if (lo > 0 && value - sorted[lo - 1] < sorted[lo] - value) return lo - 1
        return lo
    }

    /** Größter Index i mit sorted[i] ≤ value (−1, wenn keiner). */
    fun floor(sorted: IntArray, value: Long): Int {
        var lo = 0
        var hi = sorted.size - 1
        var ans = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (sorted[mid] <= value) { ans = mid; lo = mid + 1 } else hi = mid - 1
        }
        return ans
    }
}
