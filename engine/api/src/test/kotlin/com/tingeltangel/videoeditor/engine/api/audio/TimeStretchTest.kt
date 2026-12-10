package com.tingeltangel.videoeditor.engine.api.audio

import com.tingeltangel.videoeditor.core.model.Clip
import com.tingeltangel.videoeditor.core.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

class TimeStretchTest {
    private val rate = 48_000

    private fun tone(freq: Double, seconds: Double, amp: Float = 0.5f): FloatArray {
        val n = (rate * seconds).toInt()
        return FloatArray(n * 2) { i -> (amp * sin(2 * PI * freq * (i / 2) / rate)).toFloat() }
    }

    private fun run(input: FloatArray, speed: Double, preservePitch: Boolean): FloatArray {
        val out = ArrayList<Float>()
        TimeStretch.process(FloatArrayPcmSource(input), speed, preservePitch, rate, { buf, n -> for (i in 0 until n * 2) out += buf[i] })
        return out.toFloatArray()
    }

    /** Goertzel-Betrag (links) bei [freq] über [from, to). */
    private fun level(x: FloatArray, freq: Double, from: Int, to: Int): Double {
        val w = 2 * PI * freq / rate
        val c = 2 * cos(w)
        var s1 = 0.0
        var s2 = 0.0
        for (i in from until to) {
            val s = x[i * 2] + c * s1 - s2
            s2 = s1
            s1 = s
        }
        return sqrt(s1 * s1 + s2 * s2 - c * s1 * s2) / (to - from) * 2
    }

    private fun rms(x: FloatArray, from: Int, to: Int): Double {
        var sum = 0.0
        for (i in from until to) sum += x[i * 2] * x[i * 2].toDouble()
        return sqrt(sum / (to - from))
    }

    @Test
    fun preservePitchKeepsTheFrequencyAndChangesTheLength() {
        val input = tone(440.0, 2.0)
        for (speed in listOf(2.0, 0.5, 1.5, 0.75, 4.0, 0.1, 1.0 / 3.0)) {
            val out = run(input, speed, preservePitch = true)
            val frames = out.size / 2
            assertEquals("Länge bei $speed×", Math.round(input.size / 2 / speed), frames.toLong())
            val mid = frames / 4
            // Messfenster höchstens 1 s: bei 10 % (20 s Ausgabe) wäre ein längeres Fenster so schmalbandig,
            // dass schon 0,05 Hz Abweichung den Pegel bei genau 440 Hz drückt
            val end = minOf(frames * 3 / 4, mid + rate)
            val at440 = level(out, 440.0, mid, end)
            val shifted = level(out, 440.0 * speed, mid, end)
            // Tonhöhe bleibt: 440 Hz dominiert, die verschobene Frequenz nicht
            assertTrue("$speed×: 440 Hz $at440 vs ${440 * speed} Hz $shifted", at440 > 0.4 && shifted < at440 * 0.1)
            // Pegel stabil (kein Pumpen durch Überblenden): RMS in 50-ms-Fenstern ±1 dB
            val window = rate / 20
            val levels = (mid until end - window step window).map { rms(out, it, it + window) }
            val spread = 20 * log10(levels.max() / levels.min())
            assertTrue("$speed×: Pegelschwankung $spread dB", spread < 1.0)
            // Anfang ohne Einblenden (erstes Stück ungefenstert)
            assertTrue(rms(out, 0, 480) > 0.3)
        }
    }

    @Test
    fun varispeedShiftsThePitch() {
        val input = tone(440.0, 2.0)
        val out = run(input, 2.0, preservePitch = false)
        val frames = out.size / 2
        assertEquals(48_000, frames)
        val at880 = level(out, 880.0, frames / 4, frames * 3 / 4)
        val at440 = level(out, 440.0, frames / 4, frames * 3 / 4)
        assertTrue("880 Hz $at880, 440 Hz $at440", at880 > 0.4 && at440 < 0.05)
    }

    @Test
    fun stretchedTimingDoesNotDrift() {
        // 40-ms-Töne alle 0,5 s: nach dem Strecken (2× bzw. 0,5×) liegt ihr Energieschwerpunkt
        // höchstens eine Stücklänge (≈ 43 ms) neben der Sollzeit – Einschwingvorgänge verwischen bei WSOLA um bis
        // zu ein Stück; entscheidend: keine Drift über die ganze Länge
        val n = rate * 4
        val burst = rate / 25
        val input = FloatArray(n * 2)
        for (k in 0 until 8) {
            val at = k * rate / 2
            for (i in 0 until burst) {
                val v = (0.6 * sin(2 * PI * 1000 * i / rate)).toFloat()
                input[(at + i) * 2] = v
                input[(at + i) * 2 + 1] = v
            }
        }
        for (speed in listOf(2.0, 0.5)) {
            val out = run(input, speed, preservePitch = true)
            for (k in 1 until 8) {
                // Einsatz des Tons: erstes Sample über halber Amplitude nahe der Sollzeit
                val expected = (k * rate / 2 / speed).toInt()
                val reach = rate / 25
                val onset = (maxOf(0, expected - reach) until minOf(out.size / 2, expected + reach)).firstOrNull { abs(out[it * 2]) > 0.3f }
                assertTrue("$speed×: Ton $k vorhanden", onset != null)
                val errorMs = (onset!! - expected) * 1000.0 / rate
                assertTrue("$speed×: Ton $k um $errorMs ms versetzt", abs(errorMs) <= 45.0)
            }
        }
    }

    @Test
    fun sourceKeysAndPlanPositions() {
        val clip = Clip("c", "asset", "Ton", MediaType.AUDIO, 1_000_000, 2_000_000, sourceInUs = 4_000_000, speed = 2f)
        assertEquals("asset@2000p", AudioSourceKey.of(clip))
        assertEquals("asset@2000v", AudioSourceKey.of(clip.copy(preservePitch = false)))
        assertEquals("asset", AudioSourceKey.of(clip.copy(speed = 1f)))
        // In der umgerechneten Fassung liegt Quelle 4 s bei 2 s
        val project = com.tingeltangel.videoeditor.core.model.Project(
            "p", "P", 0, 0, com.tingeltangel.videoeditor.core.model.ProjectSettings(),
            com.tingeltangel.videoeditor.core.model.TimelineOps.updateTrack(com.tingeltangel.videoeditor.core.model.Timeline.default(), "A1") { it.copy(clips = listOf(clip)) },
        )
        val plan = MixPlan.build(project, rate).tracks.first { it.id == "A1" }.clips.single()
        assertEquals(2L * rate, plan.sourceStartFrame)
        assertEquals("asset@2000p", plan.sourceKey)
    }
}
