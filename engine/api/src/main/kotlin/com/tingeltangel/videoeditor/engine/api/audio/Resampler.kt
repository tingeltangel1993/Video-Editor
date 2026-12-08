package com.tingeltangel.videoeditor.engine.api.audio

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToLong
import kotlin.math.sin

/**
 * Abtastratenwandlung (Stereo) mit gefensterter Sinc-Interpolation – für die einmalige
 * Aufbereitung der Quellen auf die Mixrate (z. B. 44,1 → 48 kHz). Beim Herunterrechnen wird die
 * Grenzfrequenz gesenkt (Anti-Aliasing). Arbeitet in Stücken, damit auch lange Dateien mit wenig
 * Speicher auskommen. Die Ausgabe ist zeitlich exakt ausgerichtet: Sample 0 der Eingabe entspricht
 * Sample 0 der Ausgabe, insgesamt entstehen round(n · out / in) Frames.
 */
class StereoResampler(
    val inputRate: Int,
    val outputRate: Int,
    private val halfTaps: Int = 16,
    private val phases: Int = 256,
) {
    private val passthrough = inputRate == outputRate
    private val step = inputRate.toDouble() / outputRate
    private val cutoff = min(1.0, outputRate.toDouble() / inputRate) * 0.97
    private val taps = halfTaps * 2

    /** kernel[p * taps + k]: Gewicht für Eingabe i0 + k − halfTaps + 1 bei Phase p/phases. */
    private val kernel = FloatArray((phases + 1) * taps).also { table ->
        for (p in 0..phases) {
            val frac = p.toDouble() / phases
            var sum = 0.0
            val row = DoubleArray(taps)
            for (k in 0 until taps) {
                val t = (k - halfTaps + 1) - frac
                row[k] = sinc(cutoff * t) * cutoff * window(t / halfTaps)
                sum += row[k]
            }
            // Gleichanteil normieren (Einheitsverstärkung)
            for (k in 0 until taps) table[p * taps + k] = (row[k] / sum).toFloat()
        }
    }

    // Eingabepuffer (verschachtelt), beginnend bei Eingabe-Frame bufferStart
    private var buffer = FloatArray(8192 * 2)
    private var bufferFrames = 0
    private var bufferStart = -halfTaps.toLong() // Vorlauf aus Nullen
    private var inputTotal = 0L
    private var outputIndex = 0L
    private var finished = false

    init {
        bufferFrames = halfTaps // Nullen als Vorgeschichte
    }

    /** Verarbeitet [frames] Eingabe-Frames; Ausgabe über [emit] (Puffer, Frames). */
    fun process(input: FloatArray, frames: Int, emit: (FloatArray, Int) -> Unit) {
        check(!finished)
        if (passthrough) {
            emit(input, frames)
            inputTotal += frames
            return
        }
        append(input, frames)
        inputTotal += frames
        produce(emit)
    }

    /** Restliche Ausgabe erzeugen (Ende der Eingabe mit Nullen aufgefüllt). */
    fun finish(emit: (FloatArray, Int) -> Unit) {
        if (finished) return
        finished = true
        if (passthrough) return
        append(FloatArray(halfTaps * 2 + 2), halfTaps + 1)
        produce(emit, limit = expectedOutput())
    }

    private fun expectedOutput(): Long = (inputTotal * outputRate.toDouble() / inputRate).roundToLong()

    private val out = FloatArray(4096 * 2)

    private fun produce(emit: (FloatArray, Int) -> Unit, limit: Long = Long.MAX_VALUE) {
        var count = 0
        while (outputIndex < limit) {
            val x = outputIndex * step
            val i0 = floor(x).toLong()
            // Benötigt Eingabe-Frames i0 − halfTaps + 1 … i0 + halfTaps
            if (i0 + halfTaps - bufferStart >= bufferFrames) break
            val frac = x - i0
            val pos = frac * phases
            val p = pos.toInt()
            val mix = (pos - p).toFloat()
            var left = 0f
            var right = 0f
            val base = ((i0 - halfTaps + 1) - bufferStart).toInt()
            val rowA = p * taps
            val rowB = rowA + taps
            for (k in 0 until taps) {
                val w = kernel[rowA + k] + (kernel[rowB + k] - kernel[rowA + k]) * mix
                val idx = (base + k) * 2
                left += buffer[idx] * w
                right += buffer[idx + 1] * w
            }
            out[count * 2] = left
            out[count * 2 + 1] = right
            count++
            outputIndex++
            if (count == out.size / 2) {
                emit(out, count)
                count = 0
            }
        }
        if (count > 0) emit(out, count)
        compact()
    }

    private fun append(input: FloatArray, frames: Int) {
        val needed = (bufferFrames + frames) * 2
        if (needed > buffer.size) buffer = buffer.copyOf(maxOf(needed, buffer.size * 2))
        System.arraycopy(input, 0, buffer, bufferFrames * 2, frames * 2)
        bufferFrames += frames
    }

    /** Verbrauchte Eingabe verwerfen (bis auf die Vorgeschichte für den nächsten Kernel). */
    private fun compact() {
        val nextI0 = floor(outputIndex * step).toLong()
        val keepFrom = nextI0 - halfTaps + 1 - bufferStart
        if (keepFrom <= 1024) return
        val drop = keepFrom.toInt()
        System.arraycopy(buffer, drop * 2, buffer, 0, (bufferFrames - drop) * 2)
        bufferFrames -= drop
        bufferStart += drop
    }

    private fun sinc(x: Double): Double = if (x == 0.0) 1.0 else sin(PI * x) / (PI * x)

    /** Blackman-Fenster auf [-1, 1]. */
    private fun window(x: Double): Double {
        if (x <= -1.0 || x >= 1.0) return 0.0
        val n = (x + 1.0) / 2.0
        return 0.42 - 0.5 * cos(2 * PI * n) + 0.08 * cos(4 * PI * n)
    }
}

/** Kanal-Abbildung beliebiger Quellen auf Stereo. */
object ChannelMapping {
    private const val CENTER = 0.7071f

    /**
     * Mono → beide Seiten, Stereo unverändert, Mehrkanal (z. B. 5.1: L R C LFE Ls Rs) →
     * L + 0,707·C + 0,707·Ls bzw. R + 0,707·C + 0,707·Rs; LFE entfällt.
     */
    fun toStereo(src: FloatArray, frames: Int, channels: Int, dst: FloatArray) {
        when (channels) {
            1 -> for (i in 0 until frames) {
                dst[i * 2] = src[i]; dst[i * 2 + 1] = src[i]
            }
            2 -> System.arraycopy(src, 0, dst, 0, frames * 2)
            else -> for (i in 0 until frames) {
                val b = i * channels
                val c = src[b + 2] * CENTER
                val ls = if (channels > 4) src[b + 4] * CENTER else 0f
                val rs = if (channels > 5) src[b + 5] * CENTER else 0f
                dst[i * 2] = src[b] + c + ls
                dst[i * 2 + 1] = src[b + 1] + c + rs
            }
        }
    }
}
