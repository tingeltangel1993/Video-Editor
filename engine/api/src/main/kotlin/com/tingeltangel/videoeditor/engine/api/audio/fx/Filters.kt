package com.tingeltangel.videoeditor.engine.api.audio.fx

import com.tingeltangel.videoeditor.core.model.EqBand
import com.tingeltangel.videoeditor.core.model.EqBandType
import com.tingeltangel.videoeditor.core.model.Equalizer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Normierte Biquad-Koeffizienten (a0 = 1). */
data class Biquad(val b0: Double, val b1: Double, val b2: Double, val a1: Double, val a2: Double) {

    /** Betragsgang in dB bei [frequency]. */
    fun magnitudeDb(frequency: Double, sampleRate: Int): Double {
        val w = 2 * PI * frequency / sampleRate
        val c1 = cos(w)
        val s1 = sin(w)
        val c2 = cos(2 * w)
        val s2 = sin(2 * w)
        val nr = b0 + b1 * c1 + b2 * c2
        val ni = -(b1 * s1 + b2 * s2)
        val dr = 1 + a1 * c1 + a2 * c2
        val di = -(a1 * s1 + a2 * s2)
        val num = nr * nr + ni * ni
        val den = dr * dr + di * di
        return 10 * log10(num / den)
    }

    companion object {
        val Identity = Biquad(1.0, 0.0, 0.0, 0.0, 0.0)

        private fun normalized(b0: Double, b1: Double, b2: Double, a0: Double, a1: Double, a2: Double) =
            Biquad(b0 / a0, b1 / a0, b2 / a0, a1 / a0, a2 / a0)

        private fun omega(frequency: Double, sampleRate: Int) = 2 * PI * frequency.coerceIn(1.0, sampleRate * 0.49) / sampleRate

        // Formeln nach R. Bristow-Johnson, „Audio EQ Cookbook“

        fun lowPass(frequency: Double, q: Double, sampleRate: Int): Biquad {
            val w = omega(frequency, sampleRate)
            val c = cos(w)
            val alpha = sin(w) / (2 * q)
            return normalized((1 - c) / 2, 1 - c, (1 - c) / 2, 1 + alpha, -2 * c, 1 - alpha)
        }

        fun highPass(frequency: Double, q: Double, sampleRate: Int): Biquad {
            val w = omega(frequency, sampleRate)
            val c = cos(w)
            val alpha = sin(w) / (2 * q)
            return normalized((1 + c) / 2, -(1 + c), (1 + c) / 2, 1 + alpha, -2 * c, 1 - alpha)
        }

        /** Bandpass mit 0 dB im Maximum. */
        fun bandPass(frequency: Double, q: Double, sampleRate: Int): Biquad {
            val w = omega(frequency, sampleRate)
            val alpha = sin(w) / (2 * q)
            return normalized(alpha, 0.0, -alpha, 1 + alpha, -2 * cos(w), 1 - alpha)
        }

        fun peak(frequency: Double, q: Double, gainDb: Double, sampleRate: Int): Biquad {
            val a = 10.0.pow(gainDb / 40)
            val w = omega(frequency, sampleRate)
            val c = cos(w)
            val alpha = sin(w) / (2 * q)
            return normalized(1 + alpha * a, -2 * c, 1 - alpha * a, 1 + alpha / a, -2 * c, 1 - alpha / a)
        }

        fun lowShelf(frequency: Double, q: Double, gainDb: Double, sampleRate: Int): Biquad {
            val a = 10.0.pow(gainDb / 40)
            val w = omega(frequency, sampleRate)
            val c = cos(w)
            val alpha = sin(w) / (2 * q)
            val k = 2 * sqrt(a) * alpha
            return normalized(
                a * ((a + 1) - (a - 1) * c + k),
                2 * a * ((a - 1) - (a + 1) * c),
                a * ((a + 1) - (a - 1) * c - k),
                (a + 1) + (a - 1) * c + k,
                -2 * ((a - 1) + (a + 1) * c),
                (a + 1) + (a - 1) * c - k,
            )
        }

        fun highShelf(frequency: Double, q: Double, gainDb: Double, sampleRate: Int): Biquad {
            val a = 10.0.pow(gainDb / 40)
            val w = omega(frequency, sampleRate)
            val c = cos(w)
            val alpha = sin(w) / (2 * q)
            val k = 2 * sqrt(a) * alpha
            return normalized(
                a * ((a + 1) + (a - 1) * c + k),
                -2 * a * ((a - 1) + (a + 1) * c),
                a * ((a + 1) + (a - 1) * c - k),
                (a + 1) - (a - 1) * c + k,
                2 * ((a - 1) - (a + 1) * c),
                (a + 1) - (a - 1) * c - k,
            )
        }
    }
}

/** Stereo-Biquad (transponierte Direktform II, Zustand in Double für Stabilität bei tiefen Frequenzen). */
class StereoBiquad {
    var coefficients: Biquad = Biquad.Identity
    private var l1 = 0.0
    private var l2 = 0.0
    private var r1 = 0.0
    private var r2 = 0.0

    fun reset() {
        l1 = 0.0; l2 = 0.0; r1 = 0.0; r2 = 0.0
    }

    fun process(buf: FloatArray, frames: Int) {
        val c = coefficients
        val b0 = c.b0
        val b1 = c.b1
        val b2 = c.b2
        val a1 = c.a1
        val a2 = c.a2
        var l1 = l1
        var l2 = l2
        var r1 = r1
        var r2 = r2
        for (i in 0 until frames) {
            val xl = buf[i * 2].toDouble()
            val yl = b0 * xl + l1
            l1 = b1 * xl - a1 * yl + l2
            l2 = b2 * xl - a2 * yl
            buf[i * 2] = yl.toFloat()
            val xr = buf[i * 2 + 1].toDouble()
            val yr = b0 * xr + r1
            r1 = b1 * xr - a1 * yr + r2
            r2 = b2 * xr - a2 * yr
            buf[i * 2 + 1] = yr.toFloat()
        }
        // Denormale vermeiden
        this.l1 = if (abs(l1) < 1e-20) 0.0 else l1
        this.l2 = if (abs(l2) < 1e-20) 0.0 else l2
        this.r1 = if (abs(r1) < 1e-20) 0.0 else r1
        this.r2 = if (abs(r2) < 1e-20) 0.0 else r2
    }

    private fun abs(x: Double) = if (x < 0) -x else x
}

/** Mono-Biquad (für Detektor-Signale). */
class MonoBiquad {
    var coefficients: Biquad = Biquad.Identity
    private var z1 = 0.0
    private var z2 = 0.0

    fun reset() {
        z1 = 0.0; z2 = 0.0
    }

    fun process(x: Float): Float {
        val c = coefficients
        val xd = x.toDouble()
        val y = c.b0 * xd + z1
        z1 = c.b1 * xd - c.a1 * y + z2
        z2 = c.b2 * xd - c.a2 * y
        return y.toFloat()
    }
}

/**
 * EQ-Entwurf: Ein Band wird zu einem oder mehreren Biquads. Cut-Filter mit 24 bzw. 48 dB/Oktave
 * sind Butterworth-Kaskaden; Bänder mit 0 dB (Mitten/Shelves) entfallen (exakt neutral).
 */
object EqDesign {
    private val BUTTERWORTH_24 = doubleArrayOf(0.5412, 1.3066)
    private val BUTTERWORTH_48 = doubleArrayOf(0.5098, 0.6013, 0.9000, 2.5629)

    fun sections(band: EqBand, sampleRate: Int): List<Biquad> {
        if (!band.enabled) return emptyList()
        val f = band.frequency.toDouble()
        val q = band.q.toDouble().coerceAtLeast(0.05)
        return when (band.type) {
            EqBandType.LOW_CUT, EqBandType.HIGH_CUT -> {
                val qs = when (band.slope) {
                    48 -> BUTTERWORTH_48.toList()
                    24 -> BUTTERWORTH_24.toList()
                    else -> listOf(q)
                }
                qs.map { if (band.type == EqBandType.LOW_CUT) Biquad.highPass(f, it, sampleRate) else Biquad.lowPass(f, it, sampleRate) }
            }
            EqBandType.LOW_SHELF -> if (band.gainDb == 0f) emptyList() else listOf(Biquad.lowShelf(f, q, band.gainDb.toDouble(), sampleRate))
            EqBandType.HIGH_SHELF -> if (band.gainDb == 0f) emptyList() else listOf(Biquad.highShelf(f, q, band.gainDb.toDouble(), sampleRate))
            EqBandType.PEAK -> if (band.gainDb == 0f) emptyList() else listOf(Biquad.peak(f, q, band.gainDb.toDouble(), sampleRate))
        }
    }

    /** Gesamter Frequenzgang (dB) – dieselben Koeffizienten wie im Audiosignal. */
    fun responseDb(eq: Equalizer, frequency: Double, sampleRate: Int): Double =
        eq.bands.sumOf { band -> sections(band, sampleRate).sumOf { it.magnitudeDb(frequency, sampleRate) } }

    /** Frequenzgang eines einzelnen Bands. */
    fun bandResponseDb(band: EqBand, frequency: Double, sampleRate: Int): Double =
        sections(band, sampleRate).sumOf { it.magnitudeDb(frequency, sampleRate) }
}

/** Komplexe FFT (Radix 2, in-place), Größe 2^n; Tabellen einmalig vorberechnet. */
class Fft(val size: Int) {
    private val levels = Integer.numberOfTrailingZeros(size)
    private val cosTable = FloatArray(size / 2) { cos(2 * PI * it / size).toFloat() }
    private val sinTable = FloatArray(size / 2) { sin(2 * PI * it / size).toFloat() }
    private val reversed = IntArray(size) { Integer.reverse(it) ushr (32 - levels) }

    init {
        require(size >= 2 && size and (size - 1) == 0) { "FFT-Größe muss 2^n sein" }
    }

    /** Vorwärts ([inverse] = false) oder rückwärts (ohne 1/N-Skalierung). */
    fun transform(re: FloatArray, im: FloatArray, inverse: Boolean) {
        for (i in 0 until size) {
            val j = reversed[i]
            if (j > i) {
                var t = re[i]; re[i] = re[j]; re[j] = t
                t = im[i]; im[i] = im[j]; im[j] = t
            }
        }
        var half = 1
        while (half < size) {
            val step = size / (half * 2)
            var start = 0
            while (start < size) {
                var k = 0
                for (j in start until start + half) {
                    val wr = cosTable[k]
                    val wi = if (inverse) sinTable[k] else -sinTable[k]
                    val l = j + half
                    val tr = re[l] * wr - im[l] * wi
                    val ti = re[l] * wi + im[l] * wr
                    re[l] = re[j] - tr
                    im[l] = im[j] - ti
                    re[j] += tr
                    im[j] += ti
                    k += step
                }
                start += half * 2
            }
            half *= 2
        }
    }
}
