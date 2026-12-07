package com.tingeltangel.videoeditor.engine.api

import com.tingeltangel.videoeditor.core.model.MediaAsset
import kotlinx.coroutines.flow.StateFlow

/**
 * Dienste für den Medienpool: Import-Analyse, Vorschaubilder und ein Player für einzelne
 * Medien (Quell-Monitor). Unabhängig von der Timeline-Engine, damit der Medienpool auch ohne
 * geöffnete Schnittoberfläche funktioniert.
 */
interface MediaServices {
    val probe: MediaProbe
    val thumbnails: ThumbnailProvider
    val waveforms: WaveformProvider

    /** Neuer Player; der Aufrufer muss [PreviewPlayer.release] aufrufen. Nur auf dem Main-Thread. */
    fun createPlayer(): PreviewPlayer
}

/**
 * Erzeugt verkleinerte Vorschaubilder und legt sie im Cache ab. Rückgabe ist der Pfad zu
 * einer JPEG-Datei, damit die Schnittstelle frei von Plattform-Bildtypen bleibt und
 * Vorschaubilder einen App-Neustart überdauern.
 */
interface ThumbnailProvider {
    /** @param maxSizePx längste Kante des Ergebnisses; null, wenn kein Bild erzeugt werden kann (z. B. Audio ohne Cover). */
    suspend fun thumbnail(asset: MediaAsset, maxSizePx: Int): String?

    /**
     * Filmstreifen: [frameCount] gleichmäßig über das Medium verteilte Einzelbilder,
     * nebeneinander in einer Bilddatei (Sprite). Bilder liefern ein Einzelbild, Audio null.
     */
    suspend fun filmstrip(asset: MediaAsset, frameCount: Int, frameHeightPx: Int): Filmstrip?

    /** Entfernt zwischengespeicherte Bilder eines Mediums. */
    suspend fun evict(asset: MediaAsset)
}

data class Filmstrip(
    val path: String,
    val frameCount: Int,
    val frameWidth: Int,
    val frameHeight: Int,
) {
    /** Index des Einzelbilds für eine Zeit innerhalb der Quelldatei. */
    fun frameIndexAt(sourceTimeUs: Long, sourceDurationUs: Long): Int {
        if (frameCount <= 1 || sourceDurationUs <= 0) return 0
        val fraction = sourceTimeUs.toDouble() / sourceDurationUs
        return (fraction * frameCount).toInt().coerceIn(0, frameCount - 1)
    }
}

/** Berechnet Pegelspitzen (Wellenform) der Tonspur eines Mediums. */
interface WaveformProvider {
    /** null, wenn das Medium keinen Ton hat oder nicht dekodiert werden kann. */
    suspend fun waveform(asset: MediaAsset): Waveform?
}

/**
 * Wellenform als Folge von Spitzenwerten (0 … 255) mit fester Rate [peaksPerSecond].
 * Klein genug für den Speicher: 3 Minuten bei 50/s ≈ 9 KB.
 */
class Waveform(val peaksPerSecond: Int, val peaks: ByteArray) {
    val durationUs: Long get() = peaks.size * 1_000_000L / peaksPerSecond

    /** Höchster Pegel (0 … 1) im Zeitfenster [fromUs, toUs) der Quelldatei. */
    fun maxIn(fromUs: Long, toUs: Long): Float {
        if (peaks.isEmpty()) return 0f
        val from = (fromUs * peaksPerSecond / 1_000_000L).toInt().coerceIn(0, peaks.size - 1)
        val to = (toUs * peaksPerSecond / 1_000_000L).toInt().coerceIn(from + 1, peaks.size)
        var max = 0
        for (i in from until to) {
            val value = peaks[i].toInt() and 0xFF
            if (value > max) max = value
        }
        return max / 255f
    }
}

/** Player für ein einzelnes Medium mit Bild- und Tonausgabe. */
interface PreviewPlayer {
    val state: StateFlow<PreviewPlayerState>

    fun open(asset: MediaAsset, playWhenReady: Boolean = true)
    fun play()
    fun pause()
    fun togglePlayback()

    /** @param exact false = schnelles Springen zum nächsten Keyframe (beim Ziehen des Reglers) */
    fun seekTo(positionUs: Long, exact: Boolean = true)
    fun seekBy(deltaUs: Long)
    fun setMuted(muted: Boolean)
    fun attachRenderTarget(target: RenderTarget?)

    /** Löst [target] nur, wenn es noch die aktuelle Ausgabe ist (sicher bei wechselnden Flächen, z. B. Vollbild). */
    fun detachRenderTarget(target: RenderTarget)
    fun release()
}

data class PreviewPlayerState(
    val status: PlayerStatus = PlayerStatus.IDLE,
    val isPlaying: Boolean = false,
    val positionUs: Long = 0L,
    val durationUs: Long = 0L,
    val bufferedUs: Long = 0L,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val hasVideo: Boolean = false,
    val hasAudio: Boolean = false,
    val isMuted: Boolean = false,
    val error: String? = null,
) {
    val progress: Float get() = if (durationUs > 0) (positionUs.toFloat() / durationUs).coerceIn(0f, 1f) else 0f
    val videoAspectRatio: Float? get() = if (videoWidth > 0 && videoHeight > 0) videoWidth.toFloat() / videoHeight else null
}

enum class PlayerStatus { IDLE, BUFFERING, READY, ENDED, ERROR }
