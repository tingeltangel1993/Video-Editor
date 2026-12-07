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

    /** Entfernt zwischengespeicherte Bilder eines Mediums. */
    suspend fun evict(asset: MediaAsset)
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
