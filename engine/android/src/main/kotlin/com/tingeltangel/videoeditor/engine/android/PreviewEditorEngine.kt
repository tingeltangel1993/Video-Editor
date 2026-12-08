package com.tingeltangel.videoeditor.engine.android

import android.content.Context
import android.media.AudioManager
import com.tingeltangel.videoeditor.core.model.BuiltInLuts
import com.tingeltangel.videoeditor.core.model.CubeLut
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.engine.android.video.GlVideoPreview
import com.tingeltangel.videoeditor.engine.api.video.LutLibrary
import com.tingeltangel.videoeditor.engine.api.AudioEngine
import com.tingeltangel.videoeditor.engine.api.AudioMeter
import com.tingeltangel.videoeditor.engine.api.AudioStatus
import com.tingeltangel.videoeditor.engine.api.AudioTrackState
import com.tingeltangel.videoeditor.engine.api.EditorEngine
import com.tingeltangel.videoeditor.engine.api.EditorEngineFactory
import com.tingeltangel.videoeditor.engine.api.EngineCapabilities
import com.tingeltangel.videoeditor.engine.api.ExportEngine
import com.tingeltangel.videoeditor.engine.api.ExportRequest
import com.tingeltangel.videoeditor.engine.api.ExportResult
import com.tingeltangel.videoeditor.engine.api.audio.MixerMeters
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Aktuelle Ausbaustufe der Engine: Echtzeit-Audiomixer als Master-Uhr (alle Spuren, Fades,
 * Keyframes, Panorama, Master-Bus, Effekte), GPU-Bildausgabe (Dekodierung in GPU-Texturen,
 * Farbkorrektur, Effekte, Ebenen), Medien-Analyse; noch kein Export.
 * Muss auf dem Main-Thread erzeugt werden.
 */
class PreviewEditorEngine(context: Context, luts: LutLibrary = BuiltInLutLibrary) : EditorEngine {
    val mixer = MixerAudioEngine(AudioConformer.shared(context), framesPerBurst(context))

    override val capabilities = EngineCapabilities(
        name = "Preview-Engine 0.5",
        decodesVideo = true,
        mixesAudio = true,
        canExport = false,
    )
    override val playback = TimelinePlaybackEngine(mixer)
    override val audio: AudioEngine = mixer
    override val mediaProbe = AndroidMediaProbe(context)
    override val exporter = UnavailableExportEngine()
    override val video = GlVideoPreview(context.applicationContext, playback, luts)

    override fun release() {
        video.release()
        playback.release()
        mixer.release()
    }
}

class AndroidEditorEngineFactory(context: Context, private val luts: LutLibrary = BuiltInLutLibrary) : EditorEngineFactory {
    private val appContext = context.applicationContext
    override fun create(): EditorEngine = PreviewEditorEngine(appContext, luts)
}

/** Nur die eingebauten LUTs. */
object BuiltInLutLibrary : LutLibrary {
    override fun lut(id: String): CubeLut? = BuiltInLuts.find(id)?.make()
}

class SilentAudioEngine : AudioEngine {
    private val _meter = MutableStateFlow(AudioMeter())
    override val meter: StateFlow<AudioMeter> = _meter.asStateFlow()
    override val mixerMeters: StateFlow<MixerMeters> = MutableStateFlow(MixerMeters.Silent)
    override val tracks: StateFlow<Map<String, AudioTrackState>> = MutableStateFlow(emptyMap())
    override val status: StateFlow<AudioStatus> = MutableStateFlow(AudioStatus())
    override fun load(project: Project) = Unit
    override fun release() = Unit
}

class UnavailableExportEngine : ExportEngine {
    override suspend fun export(
        project: Project,
        request: ExportRequest,
        onProgress: (Float) -> Unit,
    ): ExportResult = ExportResult.NotAvailable
}

/** Natürliche Blockgröße der Audioausgabe des Geräts (für niedrige Latenz). */
private fun framesPerBurst(context: Context): Int {
    val manager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    return manager?.getProperty(AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER)?.toIntOrNull()?.takeIf { it > 0 } ?: 192
}
