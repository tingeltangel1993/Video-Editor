package com.tingeltangel.videoeditor.engine.api.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

class ResamplerTest {

    private fun sine(rate: Int, freq: Double, seconds: Double, amplitude: Float = 0.5f): FloatArray {
        val n = (rate * seconds).toInt()
        return FloatArray(n * 2) { i -> (amplitude * sin(2 * PI * freq * (i / 2) / rate)).toFloat() }
    }

    private fun resample(input: FloatArray, from: Int, to: Int, chunk: Int = 1000): FloatArray {
        val r = StereoResampler(from, to)
        val out = ArrayList<Float>()
        val collect = { buf: FloatArray, n: Int -> for (i in 0 until n * 2) out += buf[i] }
        var pos = 0
        val frames = input.size / 2
        while (pos < frames) {
            val n = minOf(chunk, frames - pos)
            r.process(input.copyOfRange(pos * 2, (pos + n) * 2), n, collect)
            pos += n
        }
        r.finish(collect)
        return out.toFloatArray()
    }

    @Test
    fun upsamplingKeepsPitchAmplitudeAndTiming() {
        val out = resample(sine(44_100, 1_000.0, 1.0), 44_100, 48_000)
        assertEquals(48_000, out.size / 2)
        // Mit der idealen 48-kHz-Sinuswelle vergleichen (gleiche Zeitbasis)
        var maxError = 0f
        for (n in 1_000 until 47_000) {
            val ideal = (0.5 * sin(2 * PI * 1_000.0 * n / 48_000)).toFloat()
            maxError = maxOf(maxError, abs(out[n * 2] - ideal), abs(out[n * 2 + 1] - ideal))
        }
        assertTrue("max. Abweichung $maxError", maxError < 0.003f)
    }

    @Test
    fun downsamplingSuppressesAliasing() {
        // 30 kHz liegt über der neuen Nyquist-Grenze von 24 kHz und muss verschwinden
        val out = resample(sine(96_000, 30_000.0, 0.5), 96_000, 48_000)
        val rms = sqrt((2_000 until out.size / 2 - 2_000).sumOf { (out[it * 2] * out[it * 2]).toDouble() } / (out.size / 2 - 4_000))
        val db = 20 * log10(rms / (0.5 / sqrt(2.0)))
        assertTrue("Dämpfung $db dB", db < -40)
        // 1 kHz bleibt erhalten
        val keep = resample(sine(96_000, 1_000.0, 0.5), 96_000, 48_000)
        val peak = (2_000 until keep.size / 2 - 2_000).maxOf { abs(keep[it * 2]) }
        assertTrue("1 kHz Pegel $peak", abs(peak - 0.5f) < 0.01f)
    }

    @Test
    fun chunkingDoesNotChangeResult() {
        val input = sine(44_100, 3_000.0, 0.3)
        val a = resample(input, 44_100, 48_000, chunk = 7)
        val b = resample(input, 44_100, 48_000, chunk = 100_000)
        assertEquals(a.size, b.size)
        for (i in a.indices) assertTrue(abs(a[i] - b[i]) < 1e-6f)
    }

    @Test
    fun passthroughAndChannelMapping() {
        val input = sine(48_000, 440.0, 0.1)
        val out = resample(input, 48_000, 48_000)
        assertTrue(input.contentEquals(out))

        val stereo = FloatArray(4)
        ChannelMapping.toStereo(floatArrayOf(0.3f, -0.2f), 2, 1, stereo)
        assertTrue(stereo.contentEquals(floatArrayOf(0.3f, 0.3f, -0.2f, -0.2f)))
        val six = floatArrayOf(0.1f, 0.2f, 0.5f, 0.9f, 0f, 0f)
        ChannelMapping.toStereo(six, 1, 6, stereo)
        assertTrue(abs(stereo[0] - (0.1f + 0.5f * 0.7071f)) < 1e-5f)
        assertTrue(abs(stereo[1] - (0.2f + 0.5f * 0.7071f)) < 1e-5f)
    }
}
