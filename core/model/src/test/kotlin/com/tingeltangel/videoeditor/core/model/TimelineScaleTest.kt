package com.tingeltangel.videoeditor.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class TimelineScaleTest {

    /** Grundzoom 100 % = 60 dp/s, größte Stufe 2500 % = 1500 dp/s (Dichte 1). */
    private val base = 60.0
    private val max = 1500.0

    @Test
    fun framesAreNumberedPerSecondFromIntegerIndices() {
        for ((rate, n) in listOf(FrameRate.FPS_25 to 25, FrameRate.FPS_30 to 30, FrameRate.FPS_60 to 60, FrameRate.FPS_24 to 24, FrameRate.FPS_50 to 50)) {
            // Zwischen Sekunde 1 und 2: genau n Bilder, nummeriert 0 … n−1, Start der Sekunde = Bild n
            val frames = FrameRuler.visibleFrames(1_000_000, 1_999_999, rate)
            val inSecond = frames.filter { Timecode.frameStartUs(it, rate) in 1_000_000 until 2_000_000 }
            assertEquals(rate.label, n, inSecond.size)
            assertEquals((0 until n).toList(), inSecond.map { FrameRuler.frameInSecond(it, rate) })
            assertTrue(inSecond.all { FrameRuler.secondOf(it, rate) == 1L })
            assertTrue(FrameRuler.isSecondStart(n.toLong(), rate))
            assertEquals(1_000_000L, Timecode.frameStartUs(n.toLong(), rate))
            // Jede Bildgrenze führt über frameIndex exakt zurück auf ihr Bild (keine Gleitkomma-Drift)
            for (k in 0L..(n * 3600L) step 7) assertEquals(k, Timecode.frameIndex(Timecode.frameStartUs(k, rate), rate))
        }
        // Beispiel aus der Aufgabe: 25 fps
        val r = FrameRate.FPS_25
        assertEquals(listOf(0L, 40_000L, 80_000L, 1_000_000L), listOf(0L, 1L, 2L, 25L).map { Timecode.frameStartUs(it, r) })
        assertEquals("00:01", FrameRuler.secondLabel(FrameRuler.secondOf(25, r)))
        assertEquals("1:00:00", FrameRuler.secondLabel(3600))
    }

    @Test
    fun nonIntegerRatesFollowTheTimecode() {
        // 29,97 fps: nummeriert 0 … 29 wie HH:MM:SS:FF; Bildgrenzen bleiben exakt
        val r = FrameRate.FPS_29_97
        assertEquals((1..29).filter { 30 % it == 0 }, FrameRuler.steps(r))
        val k = 30L * 61 + 17
        assertEquals(17, FrameRuler.frameInSecond(k, r))
        assertEquals(61L, FrameRuler.secondOf(k, r))
        val start = Timecode.frameStartUs(k, r)
        assertEquals(Timecode.format(start, r).substringAfterLast(':').toInt(), FrameRuler.frameInSecond(k, r))
        assertEquals(k, Timecode.frameIndex(start, r))
        // 23,976 → 24 je Timecode-Sekunde
        val f = FrameRate.FPS_23_976
        assertEquals(listOf(1, 2, 3, 4, 6, 8, 12), FrameRuler.steps(f))
        assertEquals(23, FrameRuler.frameInSecond(47, f))
    }

    @Test
    fun labelDensityAdaptsToZoom() {
        val minLabel = 18.0
        val minSecond = 84.0
        for ((rate, steps) in listOf(FrameRate.FPS_25 to listOf(1, 5), FrameRate.FPS_30 to listOf(1, 2, 3, 5, 6, 10, 15), FrameRate.FPS_60 to listOf(1, 2, 3, 4, 5, 6, 10, 12, 15, 20, 30))) {
            assertEquals(steps, FrameRuler.steps(rate))
            // Größte Zoomstufe: jedes Bild beschriftet
            assertEquals(rate.label, 1, FrameRuler.labelStep(max, rate, minLabel, minSecond))
            // Mittlere Stufen: Schritte teilen die Sekunde, Abstand nie unter dem Minimum
            for (pps in listOf(150.0, 300.0, 600.0, 1000.0)) {
                val step = FrameRuler.labelStep(pps, rate, minLabel, minSecond) ?: continue
                assertTrue(step * FrameRuler.pxPerFrame(pps, rate) >= minLabel)
                assertEquals(0, rate.nominalFps % step)
                // die nächstkleinere Schrittweite wäre zu eng
                steps.lastOrNull { it < step }?.let { assertTrue(it * FrameRuler.pxPerFrame(pps, rate) < minLabel) }
            }
            // Grundzoom: keine Bild-Beschriftung (Sekunden-Anzeige wie bisher), auch wenn Bildschritte passen würden
            assertNull(FrameRuler.labelStep(base, rate, minLabel, minSecond))
            assertTrue(FrameRuler.labelStep(base, rate, minLabel) != null || rate == FrameRate.FPS_25)
        }
        // 2500 % bei 60 fps: 25 px je Bild; bei 25 fps 60 px
        assertEquals(25.0, FrameRuler.pxPerFrame(max, FrameRate.FPS_60), 1e-9)
        assertEquals(60.0, FrameRuler.pxPerFrame(max, FrameRate.FPS_25), 1e-9)
        assertEquals(1, FrameRuler.tickStep(max, FrameRate.FPS_60, 4.0))
        assertEquals(5, FrameRuler.tickStep(120.0, FrameRate.FPS_25, 20.0))
    }

    @Test
    fun zoomButtonTogglesBetweenTwoFixedStates() {
        val width = 400.0
        val inset = 16.0
        val minScroll = -inset
        val duration = 95_000_000L
        val fit = TimelineZoom.fitPxPerSecond(width, inset, duration, 0.04, max)
        assertEquals((width - 2 * inset) / 95.0, fit, 1e-9)

        // Grundzustand (100 %, nicht eingepasst) → Tippen passt ein
        assertEquals(TimelineZoom.Action.FIT, TimelineZoom.nextAction(base, minScroll, minScroll, fit, max))
        var pps = fit
        var scroll = minScroll
        val seen = mutableListOf<Double>()
        repeat(10) {
            when (TimelineZoom.nextAction(pps, scroll, minScroll, fit, max)) {
                TimelineZoom.Action.MAX -> { pps = max; scroll = 12_345.0 }
                TimelineZoom.Action.FIT -> { pps = fit; scroll = minScroll }
            }
            seen += pps
        }
        // Immer genau zwei Zustände im Wechsel – kein schrittweises Weiterzoomen
        assertEquals(List(5) { listOf(max, fit) }.flatten(), seen)
        assertEquals(2500, TimelineZoom.percent(max, base))

        // Manuell gezoomt oder gescrollt → zuerst wieder Gesamtansicht
        assertEquals(TimelineZoom.Action.FIT, TimelineZoom.nextAction(fit * 1.3, minScroll, minScroll, fit, max))
        assertEquals(TimelineZoom.Action.FIT, TimelineZoom.nextAction(fit, minScroll + 40, minScroll, fit, max))
        assertEquals(TimelineZoom.Action.FIT, TimelineZoom.nextAction(max * 0.7, 900.0, minScroll, fit, max))
        // Kleine Rundungsabweichung (Pinch zurück auf Einpassen) zählt als Gesamtansicht
        assertEquals(TimelineZoom.Action.MAX, TimelineZoom.nextAction(fit * 1.002, minScroll + 0.5, minScroll, fit, max))
        // Sehr kurze Timeline: schon eingepasst bei größter Stufe → nichts zu vergrößern
        val tiny = TimelineZoom.fitPxPerSecond(2000.0, inset, 500_000, 0.04, max)
        assertEquals(max, tiny, 1e-9)
        assertEquals(TimelineZoom.Action.FIT, TimelineZoom.nextAction(tiny, minScroll, minScroll, tiny, max))
        assertFalse(TimelineZoom.isFitted(max, 300.0, minScroll, fit))
        // Sehr lange Timeline (3 h): Einpassen bleibt über dem Minimum
        assertTrue(TimelineZoom.fitPxPerSecond(width, inset, 3 * 3600_000_000L, 0.04, max) > 0.03)
    }

    @Test
    fun frameStepsAreExactAndBounded() {
        for (rate in FrameRate.presets) {
            val duration = 6_000_000L
            val last = FrameStep.lastFrame(duration, rate)
            assertTrue(rate.label, Timecode.frameStartUs(last, rate) < duration && Timecode.frameStartUs(last + 1, rate) >= duration)
            // 1 000 Schritte vor und zurück: jeder Schritt genau ein Bild, kein Überspringen, keine Doppel
            var pos = 0L
            var frame = 0L
            repeat(1_000) {
                val next = FrameStep.target(pos, duration, rate, 1)
                val nextFrame = Timecode.frameIndex(next, rate)
                assertEquals(rate.label, minOf(frame + 1, last), nextFrame)
                assertEquals("Bildanfang", Timecode.frameStartUs(nextFrame, rate), next)
                pos = next; frame = nextFrame
            }
            assertEquals("vorwärts endet am letzten Bild", last, frame)
            repeat(1_000) {
                val next = FrameStep.target(pos, duration, rate, -1)
                val nextFrame = Timecode.frameIndex(next, rate)
                assertEquals(maxOf(frame - 1, 0L), nextFrame)
                pos = next; frame = nextFrame
            }
            assertEquals("rückwärts endet bei Bild 0", 0L, frame)
            assertEquals(0L, FrameStep.target(0, duration, rate, -1))
            // Schrittweite exakt: 1/25 s, 1/30 s, 1/60 s, 1001/30000 s …
            val step = Timecode.frameStartUs(rate.numerator.toLong(), rate) - Timecode.frameStartUs(rate.numerator.toLong() - 1, rate)
            assertTrue(rate.label, abs(step - 1e6 * rate.denominator / rate.numerator) <= 1.0)
            // Mitten in einem Bild (z. B. nach der Wiedergabe): Schritt zählt vom Bild unter dem Abspielkopf
            val mid = Timecode.frameStartUs(40, rate) + 7_000
            assertEquals(41L, Timecode.frameIndex(FrameStep.target(mid, duration, rate, 1), rate))
            assertEquals(39L, Timecode.frameIndex(FrameStep.target(mid, duration, rate, -1), rate))
            // Am Ende (Abspielkopf = Dauer nach der Wiedergabe): „+“ führt auf das letzte Bild mit Inhalt
            val atEnd = Timecode.frameIndex(duration, rate)
            assertEquals(rate.label, last, Timecode.frameIndex(FrameStep.target(duration, duration, rate, 1), rate))
            assertEquals(rate.label, if (atEnd > last) last else last - 1, Timecode.frameIndex(FrameStep.target(duration, duration, rate, -1), rate))
        }
        assertEquals(40_000L, FrameStep.target(0, 6_000_000, FrameRate.FPS_25, 1))
        assertEquals(33_334L, FrameStep.target(0, 6_000_000, FrameRate.FPS_30, 1))
        assertEquals(16_667L, FrameStep.target(0, 6_000_000, FrameRate.FPS_60, 1))
        assertEquals(149L, FrameStep.lastFrame(6_000_000, FrameRate.FPS_25))
        assertEquals(0L, FrameStep.target(0, 0, FrameRate.FPS_25, 1))
    }
}
