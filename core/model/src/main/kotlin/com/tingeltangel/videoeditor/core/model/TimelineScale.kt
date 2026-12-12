package com.tingeltangel.videoeditor.core.model

import java.util.Locale
import kotlin.math.abs

/**
 * Bildgenaue Einteilung des Timeline-Lineals. Gerechnet wird mit ganzzahligen Bildindizes
 * ([Timecode.frameIndex], [Timecode.frameStartUs]); Zeitpositionen werden daraus abgeleitet.
 *
 * Nummeriert wird wie im Timecode (HH:MM:SS:FF, Non-Drop-Frame): Bild k gehört zur Timecode-Sekunde
 * k / nominal und trägt die Nummer k % nominal (nominal = gerundete Bildrate, 23,976 → 24,
 * 29,97 → 30). Bei ganzzahligen Bildraten ist das exakt die Sekunde der Zeitachse; bei 23,976/29,97
 * stimmt es mit der Positionsanzeige überein (wie in jedem NDF-Timecode).
 */
object FrameRuler {

    /** Schrittweiten in Bildern, die eine Timecode-Sekunde glatt teilen (aufsteigend, ohne die Sekunde selbst). */
    fun steps(frameRate: FrameRate): List<Int> {
        val nominal = frameRate.nominalFps
        return (1 until nominal).filter { nominal % it == 0 }
    }

    /** Pixel je Bild bei [pxPerSecond]. */
    fun pxPerFrame(pxPerSecond: Double, frameRate: FrameRate): Double =
        pxPerSecond * frameRate.denominator / frameRate.numerator

    /**
     * Kleinste Beschriftungs-Schrittweite (in Bildern, teilt die Sekunde), deren Abstand mindestens
     * [minLabelPx] beträgt – oder null, wenn selbst die größte nicht passt oder eine Sekunde schmaler
     * als [minSecondPx] ist (dann bleibt die Sekunden-/Minuten-Anzeige).
     */
    fun labelStep(pxPerSecond: Double, frameRate: FrameRate, minLabelPx: Double, minSecondPx: Double = 0.0): Int? {
        if (pxPerSecond < minSecondPx) return null
        val perFrame = pxPerFrame(pxPerSecond, frameRate)
        return steps(frameRate).firstOrNull { it * perFrame >= minLabelPx }
    }

    /** Kleinste Teilstrich-Schrittweite (in Bildern) mit mindestens [minTickPx] Abstand; null = keine Teilstriche. */
    fun tickStep(pxPerSecond: Double, frameRate: FrameRate, minTickPx: Double): Int? {
        val perFrame = pxPerFrame(pxPerSecond, frameRate)
        return steps(frameRate).firstOrNull { it * perFrame >= minTickPx }
    }

    /** Bildindizes, die den Zeitbereich [startUs, endUs] (ganz oder teilweise) abdecken. */
    fun visibleFrames(startUs: Long, endUs: Long, frameRate: FrameRate): LongRange {
        val first = Timecode.frameIndex(startUs.coerceAtLeast(0), frameRate)
        val last = Timecode.frameIndex(endUs.coerceAtLeast(0), frameRate) + 1
        return first..last
    }

    /** Nummer des Bildes innerhalb seiner Timecode-Sekunde (0 … nominal − 1). */
    fun frameInSecond(frame: Long, frameRate: FrameRate): Int = (frame % frameRate.nominalFps).toInt()

    /** Timecode-Sekunde des Bildes. */
    fun secondOf(frame: Long, frameRate: FrameRate): Long = frame / frameRate.nominalFps

    /** true, wenn das Bild eine Timecode-Sekunde beginnt. */
    fun isSecondStart(frame: Long, frameRate: FrameRate): Boolean = frame % frameRate.nominalFps == 0L

    /** Sekunden-Beschriftung „mm:ss“ bzw. „h:mm:ss“ für eine Timecode-Sekunde. */
    fun secondLabel(totalSeconds: Long): String {
        val h = totalSeconds / 3600
        val m = (totalSeconds % 3600) / 60
        val s = totalSeconds % 60
        return if (h > 0) String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s) else String.format(Locale.ROOT, "%02d:%02d", m, s)
    }
}

/**
 * Zoom-Umschaltung der Timeline zwischen zwei festen Zuständen: Gesamtansicht (ganze Timeline im
 * sichtbaren Bereich) und größte Zoomstufe. Reine Rechnung – die Ansicht ([pxPerSecond], Bildlauf)
 * liegt in der Oberfläche.
 */
object TimelineZoom {

    /** Was ein Tipp auf die Zoom-Schaltfläche als Nächstes bewirkt. */
    enum class Action { FIT, MAX }

    /** Relative Toleranz für „gleiche Zoomstufe“ (Rundung beim Pinch, Pixelraster). */
    const val TOLERANCE = 0.005

    /** Zoom (Pixel pro Sekunde), bei dem [durationUs] (mindestens 1 s) zwischen die Ränder passt. */
    fun fitPxPerSecond(viewportWidth: Double, insetPx: Double, durationUs: Long, minPxPerSecond: Double, maxPxPerSecond: Double): Double {
        val seconds = maxOf(durationUs / 1_000_000.0, 1.0)
        return ((viewportWidth - insetPx * 2) / seconds).coerceIn(minPxPerSecond, maxPxPerSecond)
    }

    fun same(a: Double, b: Double): Boolean = b > 0 && abs(a - b) <= b * TOLERANCE

    /**
     * Gesamtansicht aktiv: Zoom gleich dem Einpass-Zoom und der Anfang der Timeline am linken Rand
     * (die ganze Timeline sichtbar).
     */
    fun isFitted(pxPerSecond: Double, scrollX: Double, minScrollX: Double, fitPxPerSecond: Double): Boolean =
        same(pxPerSecond, fitPxPerSecond) && abs(scrollX - minScrollX) <= 1.0

    fun isMax(pxPerSecond: Double, maxPxPerSecond: Double): Boolean = same(pxPerSecond, maxPxPerSecond)

    /**
     * Nächste Aktion: aus der Gesamtansicht → größte Zoomstufe; aus jedem anderen Zustand (größte
     * Zoomstufe, manuell gezoomt oder gescrollt) → Gesamtansicht. Passt die Timeline schon bei größter
     * Zoomstufe ganz hinein, gibt es nichts zu vergrößern (→ Einpassen).
     */
    fun nextAction(pxPerSecond: Double, scrollX: Double, minScrollX: Double, fitPxPerSecond: Double, maxPxPerSecond: Double): Action =
        if (isFitted(pxPerSecond, scrollX, minScrollX, fitPxPerSecond) && !same(fitPxPerSecond, maxPxPerSecond)) Action.MAX else Action.FIT

    /** Prozentanzeige relativ zum Grundzoom (100 %). */
    fun percent(pxPerSecond: Double, basePxPerSecond: Double): Int = Math.round(pxPerSecond / basePxPerSecond * 100).toInt()
}

/**
 * Bildschritte der Wiedergabe in ganzzahligen Bildindizes der Projekt-Bildrate. Ein Schritt bewegt um
 * genau ein Bild (1/25 s bei 25 fps, 1001/30000 s bei 29,97 fps …); das Ziel ist immer ein Bildanfang.
 */
object FrameStep {

    /** Letztes Bild mit Inhalt (beginnt vor dem Ende der Timeline); 0 bei leerer Timeline. */
    fun lastFrame(durationUs: Long, frameRate: FrameRate): Long =
        if (durationUs <= 0) 0 else Timecode.frameIndex(durationUs - 1, frameRate)

    /**
     * Ziel eines Schritts um [frames] Bilder ab [positionUs], immer zwischen Bild 0 und dem letzten Bild
     * mit Inhalt. Steht der Abspielkopf hinter dem letzten Bild (genau am Ende, z. B. nach der
     * Wiedergabe), führen beide Richtungen auf das letzte Bild. Rückgabe: Bildanfang in µs.
     */
    fun target(positionUs: Long, durationUs: Long, frameRate: FrameRate, frames: Int): Long {
        val current = Timecode.frameIndex(positionUs, frameRate)
        val next = (current + frames).coerceIn(0, lastFrame(durationUs, frameRate))
        return Timecode.frameStartUs(next, frameRate)
    }
}
