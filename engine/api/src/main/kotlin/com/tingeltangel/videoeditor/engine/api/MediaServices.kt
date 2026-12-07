package com.tingeltangel.videoeditor.engine.api

import com.tingeltangel.videoeditor.core.model.FrameRate
import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.Resolution
import kotlinx.coroutines.flow.StateFlow

/** Audio-Mischung, Pegelanzeige und später Effekte pro Spur. */
interface AudioEngine {
    val meter: StateFlow<AudioMeter>

    fun load(project: Project)
    fun setMasterGainDb(gainDb: Float)
    fun release()
}

data class AudioMeter(
    val peakLeftDb: Float = SILENCE_DB,
    val peakRightDb: Float = SILENCE_DB,
) {
    companion object {
        const val SILENCE_DB = -90f
    }
}

/** Liest Metadaten einer Mediendatei (Dauer, Auflösung, Spuren) für den Import. */
interface MediaProbe {
    suspend fun probe(uri: String): MediaAsset?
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
