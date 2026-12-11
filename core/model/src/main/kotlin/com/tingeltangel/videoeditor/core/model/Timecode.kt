package com.tingeltangel.videoeditor.core.model

import java.util.Locale

/** Timecode-Hilfen. Non-Drop-Frame; Bildzählung erfolgt mit der exakten Bildrate. */
object Timecode {

    fun frameIndex(positionUs: Long, frameRate: FrameRate): Long =
        positionUs.coerceAtLeast(0) * frameRate.numerator / (1_000_000L * frameRate.denominator)

    /** Startzeit eines Bildes in Mikrosekunden (aufgerundet, damit frameIndex(frameStart(n)) == n). */
    fun frameStartUs(frame: Long, frameRate: FrameRate): Long {
        val numerator = frameRate.numerator.toLong()
        return (frame * 1_000_000L * frameRate.denominator + numerator - 1) / numerator
    }

    fun snapToFrame(positionUs: Long, frameRate: FrameRate): Long =
        frameStartUs(frameIndex(positionUs, frameRate), frameRate)

    /** „HH:MM:SS:FF“ */
    fun format(positionUs: Long, frameRate: FrameRate): String {
        val fps = frameRate.nominalFps
        val totalFrames = frameIndex(positionUs, frameRate)
        val frames = totalFrames % fps
        val totalSeconds = totalFrames / fps
        return String.format(
            Locale.ROOT, "%02d:%02d:%02d:%02d",
            totalSeconds / 3600, (totalSeconds % 3600) / 60, totalSeconds % 60, frames,
        )
    }

    /** Zeitpunkt mit Zehntelsekunde, z. B. „0:03,2“ (Meldungen). */
    fun formatShort(positionUs: Long): String {
        val tenths = positionUs.coerceAtLeast(0) / 100_000
        val m = tenths / 600
        val s = (tenths / 10) % 60
        return String.format(Locale.ROOT, "%d:%02d,%d", m, s, tenths % 10)
    }

    /** Kompakte Dauer, z. B. „0:42“ oder „1:02:03“. */
    fun formatDuration(durationUs: Long): String {
        val totalSeconds = durationUs.coerceAtLeast(0) / 1_000_000
        val h = totalSeconds / 3600
        val m = (totalSeconds % 3600) / 60
        val s = totalSeconds % 60
        return if (h > 0) {
            String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s)
        } else {
            String.format(Locale.ROOT, "%d:%02d", m, s)
        }
    }

    /** Beschriftung für das Timeline-Lineal. */
    fun formatRuler(positionUs: Long, frameRate: FrameRate, showFrames: Boolean): String {
        val us = positionUs.coerceAtLeast(0)
        val totalSeconds = us / 1_000_000
        val h = totalSeconds / 3600
        val m = (totalSeconds % 3600) / 60
        val s = totalSeconds % 60
        val base = if (h > 0) {
            String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s)
        } else {
            String.format(Locale.ROOT, "%02d:%02d", m, s)
        }
        if (!showFrames) return base
        val frames = ((us % 1_000_000) * frameRate.fps / 1_000_000.0).toInt()
        return String.format(Locale.ROOT, "%s:%02d", base, frames)
    }
}
