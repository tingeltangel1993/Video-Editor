package com.tingeltangel.videoeditor.core.model

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Projektive 3×3-Transformation (Homographie) in Zeilenform: (x, y) → ((a x + b y + c)/(g x + h y + i),
 * (d x + e y + f)/(g x + h y + i)). Grundlage für Stabilisierung (Ähnlichkeit als Sonderfall) und
 * Motion Tracking (Punkt = Verschiebung, Objekt = Ähnlichkeit, Fläche = volle Perspektive).
 * Unveränderlich; Rechnung in Double.
 */
class Mat3(private val m: DoubleArray) {
    init { require(m.size == 9) }

    operator fun get(i: Int): Double = m[i]

    /** this ∘ other (zuerst [other], dann this). */
    operator fun times(other: Mat3): Mat3 {
        val o = other.m
        val r = DoubleArray(9)
        for (row in 0..2) for (col in 0..2) {
            r[row * 3 + col] = m[row * 3] * o[col] + m[row * 3 + 1] * o[3 + col] + m[row * 3 + 2] * o[6 + col]
        }
        return Mat3(r)
    }

    fun inverse(): Mat3? {
        val a = m[0]; val b = m[1]; val c = m[2]; val d = m[3]; val e = m[4]
        val f = m[5]; val g = m[6]; val h = m[7]; val i = m[8]
        val A = e * i - f * h
        val B = -(d * i - f * g)
        val C = d * h - e * g
        val det = a * A + b * B + c * C
        if (!det.isFinite() || abs(det) < 1e-14) return null
        val inv = doubleArrayOf(
            A, -(b * i - c * h), b * f - c * e,
            B, a * i - c * g, -(a * f - c * d),
            C, -(a * h - b * g), a * e - b * d,
        )
        for (k in 0..8) inv[k] /= det
        return Mat3(inv)
    }

    /** Punkt abbilden; null hinter dem Horizont (w ≤ 0). */
    fun map(x: Double, y: Double): DoubleArray? {
        val w = m[6] * x + m[7] * y + m[8]
        if (w <= 1e-12) return null
        return doubleArrayOf((m[0] * x + m[1] * y + m[2]) / w, (m[3] * x + m[4] * y + m[5]) / w)
    }

    /** Homogene Koordinaten (x', y', w) – für perspektivisch korrektes Zeichnen auf der GPU. */
    fun mapHomogeneous(x: Double, y: Double): DoubleArray =
        doubleArrayOf(m[0] * x + m[1] * y + m[2], m[3] * x + m[4] * y + m[5], m[6] * x + m[7] * y + m[8])

    /** Auf h33 = 1 normiert (falls möglich). */
    fun normalized(): Mat3 {
        val s = m[8]
        if (abs(s) < 1e-12) return this
        return Mat3(DoubleArray(9) { m[it] / s })
    }

    val isFinite: Boolean get() = m.all { it.isFinite() }

    /** Spaltenweise als Float (für GLSL mat3). */
    fun toGlColumnMajor(): FloatArray = floatArrayOf(
        m[0].toFloat(), m[3].toFloat(), m[6].toFloat(),
        m[1].toFloat(), m[4].toFloat(), m[7].toFloat(),
        m[2].toFloat(), m[5].toFloat(), m[8].toFloat(),
    )

    fun toDoubleArray(): DoubleArray = m.copyOf()

    override fun equals(other: Any?): Boolean = other is Mat3 && other.m.contentEquals(m)
    override fun hashCode(): Int = m.contentHashCode()
    override fun toString(): String = m.joinToString(prefix = "Mat3[", postfix = "]") { "%.5f".format(it) }

    companion object {
        val IDENTITY = Mat3(doubleArrayOf(1.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 1.0))

        fun translation(tx: Double, ty: Double) = Mat3(doubleArrayOf(1.0, 0.0, tx, 0.0, 1.0, ty, 0.0, 0.0, 1.0))
        fun scale(sx: Double, sy: Double = sx) = Mat3(doubleArrayOf(sx, 0.0, 0.0, 0.0, sy, 0.0, 0.0, 0.0, 1.0))

        /** Drehung um den Ursprung (Bogenmaß, im Uhrzeigersinn bei y nach unten). */
        fun rotation(radians: Double): Mat3 {
            val c = cos(radians)
            val s = sin(radians)
            return Mat3(doubleArrayOf(c, -s, 0.0, s, c, 0.0, 0.0, 0.0, 1.0))
        }

        /** Ähnlichkeit: erst Skalierung [scale] und Drehung [radians] um den Ursprung, dann Verschiebung. */
        fun similarity(tx: Double, ty: Double, radians: Double, scale: Double): Mat3 {
            val c = cos(radians) * scale
            val s = sin(radians) * scale
            return Mat3(doubleArrayOf(c, -s, tx, s, c, ty, 0.0, 0.0, 1.0))
        }

        fun of(vararg values: Double) = Mat3(values.copyOf())

        /**
         * Homographie, die das Einheitsquadrat (0,0),(1,0),(1,1),(0,1) auf das Viereck [q]
         * (x0,y0, x1,y1, x2,y2, x3,y3 in derselben Reihenfolge) abbildet (Heckbert). null bei
         * entartetem Viereck.
         */
        fun squareToQuad(q: DoubleArray): Mat3? {
            val x0 = q[0]; val y0 = q[1]; val x1 = q[2]; val y1 = q[3]
            val x2 = q[4]; val y2 = q[5]; val x3 = q[6]; val y3 = q[7]
            val sx = x0 - x1 + x2 - x3
            val sy = y0 - y1 + y2 - y3
            val result = if (abs(sx) < 1e-12 && abs(sy) < 1e-12) {
                doubleArrayOf(x1 - x0, x2 - x1, x0, y1 - y0, y2 - y1, y0, 0.0, 0.0, 1.0)
            } else {
                val dx1 = x1 - x2; val dx2 = x3 - x2
                val dy1 = y1 - y2; val dy2 = y3 - y2
                val den = dx1 * dy2 - dx2 * dy1
                if (abs(den) < 1e-14) return null
                val g = (sx * dy2 - dx2 * sy) / den
                val h = (dx1 * sy - sx * dy1) / den
                doubleArrayOf(
                    x1 - x0 + g * x1, x3 - x0 + h * x3, x0,
                    y1 - y0 + g * y1, y3 - y0 + h * y3, y0,
                    g, h, 1.0,
                )
            }
            return Mat3(result).takeIf { it.isFinite }
        }

        /** Homographie von Viereck [from] auf Viereck [to] (je 8 Werte, gleiche Eckenreihenfolge). */
        fun quadToQuad(from: DoubleArray, to: DoubleArray): Mat3? {
            val a = squareToQuad(from)?.inverse() ?: return null
            val b = squareToQuad(to) ?: return null
            return (b * a).normalized()
        }

        fun quadToQuad(from: List<Float>, to: List<Float>): Mat3? =
            quadToQuad(DoubleArray(8) { from[it].toDouble() }, DoubleArray(8) { to[it].toDouble() })
    }
}

/** Geometrische Prüfungen für Vierecke (8 Werte, Ecken im Umlauf). */
object Quads {
    /** Vorzeichenbehaftete Fläche (Schuhbandformel). */
    fun area(q: DoubleArray): Double {
        var s = 0.0
        for (i in 0..3) {
            val j = (i + 1) % 4
            s += q[i * 2] * q[j * 2 + 1] - q[j * 2] * q[i * 2 + 1]
        }
        return s / 2
    }

    /** true, wenn das Viereck konvex und nicht entartet ist (alle Kreuzprodukte gleiches Vorzeichen). */
    fun isConvex(q: DoubleArray): Boolean {
        var sign = 0
        for (i in 0..3) {
            val ax = q[((i + 1) % 4) * 2] - q[i * 2]
            val ay = q[((i + 1) % 4) * 2 + 1] - q[i * 2 + 1]
            val bx = q[((i + 2) % 4) * 2] - q[((i + 1) % 4) * 2]
            val by = q[((i + 2) % 4) * 2 + 1] - q[((i + 1) % 4) * 2 + 1]
            val cross = ax * by - ay * bx
            if (abs(cross) < 1e-12) return false
            val s = if (cross > 0) 1 else -1
            if (sign == 0) sign = s else if (s != sign) return false
        }
        return true
    }

    fun map(h: Mat3, q: DoubleArray): DoubleArray? {
        val out = DoubleArray(8)
        for (i in 0..3) {
            val p = h.map(q[i * 2], q[i * 2 + 1]) ?: return null
            out[i * 2] = p[0]; out[i * 2 + 1] = p[1]
        }
        return out
    }

    fun center(q: DoubleArray): DoubleArray = doubleArrayOf((q[0] + q[2] + q[4] + q[6]) / 4, (q[1] + q[3] + q[5] + q[7]) / 4)

    /** Mittlere Kantenlänge (Größenmaß). */
    fun size(q: DoubleArray): Double {
        var s = 0.0
        for (i in 0..3) {
            val j = (i + 1) % 4
            val dx = q[j * 2] - q[i * 2]
            val dy = q[j * 2 + 1] - q[i * 2 + 1]
            s += sqrt(dx * dx + dy * dy)
        }
        return s / 4
    }
}
