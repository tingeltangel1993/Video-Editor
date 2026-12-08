package com.tingeltangel.videoeditor.engine.api

import com.tingeltangel.videoeditor.core.model.FrameRate
import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.Resolution
import com.tingeltangel.videoeditor.engine.api.audio.MixerMeters
import kotlinx.coroutines.flow.StateFlow

/**
 * Audio-Engine: mischt alle Audiospuren in Echtzeit zu einer Stereosumme (Master-Bus).
 * Jede Spur ist eigenständig (Clips, Lautstärke, Panorama, stumm/solo); Clip-Lautstärke, Fades
 * und Keyframes wirken samplegenau. Die Einstellungen kommen aus dem Projekt ([load]).
 */
interface AudioEngine {
    /** Master-Pegel (Kurzform von [mixerMeters]). */
    val meter: StateFlow<AudioMeter>

    /** Pegel je Spur und Master, Limiter-Reduktion, Übersteuerung (~30 Hz). */
    val mixerMeters: StateFlow<MixerMeters>

    /** Zustand je Audiospur (für Anzeige und Tests). */
    val tracks: StateFlow<Map<String, AudioTrackState>>

    /** Ausgabe: Abtastrate, Latenz, Aussetzer, Aufbereitung der Quellen. */
    val status: StateFlow<AudioStatus>

    fun load(project: Project)
    fun release()
}

data class AudioTrackState(
    val trackId: String,
    val clipCount: Int,
    val audible: Boolean,
    val volume: Float,
    val pan: Float = 0f,
    val isPlaying: Boolean,
    val positionUs: Long,
)

data class AudioMeter(
    val peakLeftDb: Float = SILENCE_DB,
    val peakRightDb: Float = SILENCE_DB,
) {
    companion object {
        const val SILENCE_DB = -90f
    }
}

data class AudioStatus(
    val sampleRate: Int = 0,
    /** Gemessene Ausgabelatenz (Puffer + Gerät), 0 = noch unbekannt. */
    val outputLatencyMs: Int = 0,
    val blockMs: Float = 0f,
    val lowLatencyPath: Boolean = false,
    val underruns: Int = 0,
    val running: Boolean = false,
    /** Medien, deren Ton noch aufbereitet wird. */
    val preparing: Int = 0,
    val prepared: Int = 0,
)

/** Liest Metadaten einer Mediendatei (Format, Dauer, Auflösung, Codecs) für den Import. */
interface MediaProbe {
    suspend fun probe(uri: String): ProbeResult

    /** Sichert den dauerhaften Lesezugriff auf eine vom Dateimanager gewählte Datei. */
    fun retainAccess(uri: String): Boolean = true

    /** Prüft, ob die Datei noch lesbar ist (gelöscht, verschoben, Berechtigung entzogen?). */
    suspend fun isAvailable(uri: String): Boolean
}

sealed interface ProbeResult {
    data class Success(val asset: MediaAsset) : ProbeResult

    /** Format wird nicht unterstützt; [fileName] und [detail] für die Fehlermeldung. */
    data class Unsupported(val fileName: String, val detail: String) : ProbeResult

    /** Datei konnte nicht gelesen oder dekodiert werden. */
    data class Unreadable(val fileName: String, val reason: String) : ProbeResult
}

/** Rendert die Timeline in eine Datei. */
interface ExportEngine {
    suspend fun export(
        project: Project,
        request: ExportRequest,
        onProgress: (Float) -> Unit = {},
    ): ExportResult
}

data class ExportRequest(
    val outputUri: String,
    val resolution: Resolution,
    val frameRate: FrameRate,
    val videoBitrate: Int,
    val container: ExportContainer = ExportContainer.MP4,
) {
    companion object {
        fun defaultsFor(project: Project, outputUri: String): ExportRequest {
            val res = project.settings.resolution
            // Faustregel: ~0,15 bit pro Pixel und Bild
            val bitrate = (res.width.toLong() * res.height * project.settings.frameRate.fps * 0.15).toInt()
            return ExportRequest(outputUri, res, project.settings.frameRate, bitrate)
        }
    }
}

enum class ExportContainer { MP4 }

sealed interface ExportResult {
    data class Success(val outputUri: String) : ExportResult
    data class Failure(val reason: String) : ExportResult
    data object NotAvailable : ExportResult
}
