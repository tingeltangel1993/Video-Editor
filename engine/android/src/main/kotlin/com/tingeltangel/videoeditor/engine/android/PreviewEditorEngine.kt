package com.tingeltangel.videoeditor.engine.android

import android.content.Context
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.engine.api.AudioEngine
import com.tingeltangel.videoeditor.engine.api.AudioMeter
import com.tingeltangel.videoeditor.engine.api.AudioTrackState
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
 * Aktuelle Ausbaustufe der Engine: Timeline-Uhr mit echter Mehrspur-Audiowiedergabe,
 * Medien-Analyse; Videobild noch ohne Dekodierung, kein Export.
 * Muss auf dem Main-Thread erzeugt werden.
 */
class PreviewEditorEngine(context: Context) : EditorEngine {
    private val mixer = MultiTrackAudioEngine(context)

    override val capabilities = EngineCapabilities(
        name = "Preview-Engine 0.3",
        decodesVideo = false,
        mixesAudio = true,
        canExport = false,
    )
    override val playback = TimelinePlaybackEngine(mixer)
    override val audio: AudioEngine = mixer
    override val mediaProbe = AndroidMediaProbe(context)
    override val exporter = UnavailableExportEngine()

    override fun release() {
        playback.release()
        mixer.release()
    }
}

class AndroidEditorEngineFactory(context: Context) : EditorEngineFactory {
    private val appContext = context.applicationContext
    override fun create(): EditorEngine = PreviewEditorEngine(appContext)
}

class SilentAudioEngine : AudioEngine {
    private val _meter = MutableStateFlow(AudioMeter())
    override val meter: StateFlow<AudioMeter> = _meter.asStateFlow()
    override val tracks: StateFlow<Map<String, AudioTrackState>> = MutableStateFlow(emptyMap())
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
