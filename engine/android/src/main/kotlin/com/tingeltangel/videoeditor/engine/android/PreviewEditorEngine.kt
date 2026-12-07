package com.tingeltangel.videoeditor.engine.android

import android.content.Context
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.engine.api.AudioEngine
import com.tingeltangel.videoeditor.engine.api.AudioMeter
import com.tingeltangel.videoeditor.engine.api.EditorEngine
import com.tingeltangel.videoeditor.engine.api.EditorEngineFactory
import com.tingeltangel.videoeditor.engine.api.EngineCapabilities
import com.tingeltangel.videoeditor.engine.api.ExportEngine
import com.tingeltangel.videoeditor.engine.api.ExportRequest
import com.tingeltangel.videoeditor.engine.api.ExportResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Erste Ausbaustufe der Engine: echter Medien-Import (Metadaten), simulierte Wiedergabe,
 * noch keine Dekodierung, kein Audio-Mix, kein Export.
 */
class PreviewEditorEngine(context: Context) : EditorEngine {
    override val capabilities = EngineCapabilities(
        name = "Preview-Engine 0.1",
        decodesVideo = false,
        mixesAudio = false,
        canExport = false,
    )
    override val playback = SimulatedPlaybackEngine()
    override val audio = SilentAudioEngine()
    override val mediaProbe = AndroidMediaProbe(context)
    override val exporter = UnavailableExportEngine()

    override fun release() {
        playback.release()
        audio.release()
    }
}

class AndroidEditorEngineFactory(context: Context) : EditorEngineFactory {
    private val appContext = context.applicationContext
    override fun create(): EditorEngine = PreviewEditorEngine(appContext)
}

class SilentAudioEngine : AudioEngine {
    private val _meter = MutableStateFlow(AudioMeter())
    override val meter: StateFlow<AudioMeter> = _meter.asStateFlow()
    override fun load(project: Project) = Unit
    override fun setMasterGainDb(gainDb: Float) = Unit
    override fun release() = Unit
}

class UnavailableExportEngine : ExportEngine {
    override suspend fun export(
        project: Project,
        request: ExportRequest,
        onProgress: (Float) -> Unit,
    ): ExportResult = ExportResult.NotAvailable
}
