package com.tingeltangel.videoeditor.engine.api

import com.tingeltangel.videoeditor.core.model.ExportSettings
import com.tingeltangel.videoeditor.core.model.VideoCodec
import com.tingeltangel.videoeditor.core.model.VideoContainer
import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.SourceDetails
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

    /**
     * Liest die technischen Daten einer Datei für die Export-Einstellung „Originalquelle“
     * (Bitraten, HDR, Ton). null, wenn die Datei nicht lesbar ist.
     */
    suspend fun inspect(uri: String): SourceDetails? = null
}

sealed interface ProbeResult {
    data class Success(val asset: MediaAsset) : ProbeResult

    /** Format wird nicht unterstützt; [fileName] und [detail] für die Fehlermeldung. */
    data class Unsupported(val fileName: String, val detail: String) : ProbeResult

    /** Datei konnte nicht gelesen oder dekodiert werden. */
    data class Unreadable(val fileName: String, val reason: String) : ProbeResult
}

/**
 * Rendert die Timeline in eine Videodatei: dieselbe Bildberechnung wie die Vorschau (alle
 * Videospuren, Überlagerungen, Übergänge, Farbe, Effekte, Keyframes) und derselbe Mixer wie die
 * Wiedergabe (alle Audiospuren, Audioeffekte, Lautstärkeverläufe), kodiert mit H.264/H.265 und
 * AAC, gespeichert in der Mediathek. Es läuft höchstens ein Export gleichzeitig.
 */
interface ExportEngine {
    val state: StateFlow<ExportState>

    /** Encoder dieses Geräts (Codecs, Hardware, größte Auflösung). */
    fun capabilities(): ExportCapabilities

    /** Prüft die Einstellungen gegen die Encoder des Geräts; null = machbar, sonst die Meldung. */
    fun check(settings: ExportSettings): String? = settings.validate()

    /**
     * Exportiert und wartet auf das Ergebnis. Abbruch über [cancel] (oder Abbruch der
     * aufrufenden Coroutine) liefert [ExportResult.Cancelled]; halbfertige Dateien werden gelöscht.
     */
    suspend fun export(project: Project, settings: ExportSettings): ExportResult

    /** Startet einen Export im Hintergrund der Engine (unabhängig vom aufrufenden Bildschirm). */
    fun start(project: Project, settings: ExportSettings): Boolean

    fun cancel()

    /** Ergebnis wurde angezeigt: zurück zu [ExportState.Idle]. */
    fun acknowledge() = Unit
}

data class EncoderInfo(
    val codec: VideoCodec,
    val name: String,
    val hardware: Boolean,
    val maxWidth: Int,
    val maxHeight: Int,
    /** Höchste Videobitrate des Encoders in bit/s (0 = unbekannt). */
    val maxBitrate: Int = 0,
)

data class ExportCapabilities(
    val encoders: List<EncoderInfo> = emptyList(),
    val audioEncoder: String? = null,
    /** Opus-Encoder vorhanden (für WebM). */
    val opusEncoder: Boolean = false,
    /** Android-API-Stufe (0 = unbekannt, z. B. in Tests). */
    val sdk: Int = 0,
    /** MP3-Encoder (LAME) geladen; null = fehlt. */
    val mp3Encoder: String? = null,
) {
    /** Bevorzugter Encoder (Hardware zuerst) für [codec]. */
    fun best(codec: VideoCodec): EncoderInfo? = encoders.filter { it.codec == codec }.sortedByDescending { it.hardware }.firstOrNull()

    fun supports(codec: VideoCodec): Boolean = encoders.any { it.codec == codec }

    /**
     * Ob dieses Gerät [codec] in [container] schreiben kann: Encoder vorhanden, Container nimmt
     * den Codec auf, WebM braucht einen Opus-Encoder, AV1 in MP4 den Systemmuxer ab Android 14.
     */
    fun supports(container: VideoContainer, codec: VideoCodec): Boolean {
        if (codec !in container.codecs || !supports(codec)) return false
        if (container == VideoContainer.WEBM && !opusEncoder) return false
        if (codec == VideoCodec.AV1 && container == VideoContainer.MP4 && sdk < 34) return false
        return true
    }

    /** Codecs, die in [container] auf diesem Gerät möglich sind. */
    fun codecsFor(container: VideoContainer): List<VideoCodec> = container.codecs.filter { supports(container, it) }

    /** Container mit mindestens einem möglichen Codec. */
    val containers: List<VideoContainer> get() = VideoContainer.entries.filter { codecsFor(it).isNotEmpty() }

    /** Warum [container] hier nicht geht (für die Anzeige), null = geht. */
    fun whyNot(container: VideoContainer): String? = when {
        codecsFor(container).isNotEmpty() -> null
        container == VideoContainer.WEBM && !opusEncoder -> "kein Opus-Encoder auf diesem Gerät"
        else -> "kein passender Encoder (${container.codecs.joinToString { it.label }})"
    }
}

enum class ExportPhase(val label: String) {
    PREPARING("Vorbereiten"),
    RENDERING("Rendern"),
    FINISHING("Abschließen"),
    SAVING("In Mediathek speichern"),
}

sealed interface ExportState {
    data object Idle : ExportState

    data class Running(
        val projectName: String,
        val settings: ExportSettings,
        val phase: ExportPhase,
        val framesDone: Long,
        val framesTotal: Long,
        val elapsedMs: Long,
        /** Geschätzte Restzeit, null solange noch zu wenig bekannt ist. */
        val remainingMs: Long?,
        val encoder: String = "",
        val hardware: Boolean = false,
        val renderer: String = "",
    ) : ExportState {
        val fraction: Float get() = if (framesTotal <= 0) 0f else (framesDone.toFloat() / framesTotal).coerceIn(0f, 1f)
    }

    data class Done(val result: ExportResult) : ExportState
}

sealed interface ExportResult {
    data class Success(
        /** content://-Adresse in der Mediathek. */
        val uri: String,
        val displayName: String,
        /** Ordner in der Mediathek, z. B. „Movies/VideoEditor“. */
        val location: String,
        val sizeBytes: Long,
        val durationUs: Long,
        val width: Int,
        val height: Int,
        val frames: Long,
        val encoder: String,
        val hardware: Boolean,
        val elapsedMs: Long,
        /** Weitere gespeicherte Dateien (z. B. „Download/VideoEditor/Film.srt“). */
        val extraFiles: List<String> = emptyList(),
        /** Nur Ton exportiert. */
        val audioOnly: Boolean = false,
    ) : ExportResult

    data class Failure(val reason: String, val detail: String? = null) : ExportResult
    data object Cancelled : ExportResult
    data object NotAvailable : ExportResult
}
