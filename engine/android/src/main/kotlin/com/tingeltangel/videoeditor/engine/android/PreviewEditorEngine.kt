package com.tingeltangel.videoeditor.engine.android

import com.tingeltangel.videoeditor.engine.android.vfi.InterpolationBackground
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
import com.tingeltangel.videoeditor.engine.api.ExportCapabilities
import com.tingeltangel.videoeditor.engine.api.ExportState
import com.tingeltangel.videoeditor.core.model.ExportSettings
import com.tingeltangel.videoeditor.engine.android.export.AndroidExportEngine
import com.tingeltangel.videoeditor.engine.api.ExportResult
import com.tingeltangel.videoeditor.engine.api.audio.MixerMeters
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Aktuelle Ausbaustufe der Engine: Echtzeit-Audiomixer als Master-Uhr (alle Spuren, Fades,
 * Keyframes, Panorama, Master-Bus, Effekte), GPU-Bildausgabe (Dekodierung in GPU-Texturen,
 * Farbkorrektur, Effekte, Ebenen), Medien-Analyse und Export (gleiche Bild- und Tonberechnung).
 * Muss auf dem Main-Thread erzeugt werden.
 */
class PreviewEditorEngine(
    context: Context,
    luts: LutLibrary = BuiltInLutLibrary,
    /** Export läuft unabhängig vom Editor weiter, deshalb von außen (App-weit) übergeben. */
    override val exporter: ExportEngine = AndroidExportEngine(context, luts),
) : EditorEngine {
    val mixer = MixerAudioEngine(AudioConformer.shared(context), framesPerBurst(context))

    override val capabilities = EngineCapabilities(
        name = "Preview-Engine 0.5",
        decodesVideo = true,
        mixesAudio = true,
        canExport = true,
    )
    override val playback = TimelinePlaybackEngine(mixer)
    override val audio: AudioEngine = mixer
    override val mediaProbe = AndroidMediaProbe(context)
    override val interpolation = InterpolationBackground(context)
    override val video = GlVideoPreview(context.applicationContext, playback, luts, interpolation)
    override val motion = com.tingeltangel.videoeditor.engine.android.motion.MotionAnalyzer(context)
    override val cutout = com.tingeltangel.videoeditor.engine.android.cutout.CutoutAnalyzer(context)

    override fun release() {
        cutout.release()
        motion.release()
        video.release()
        interpolation.release()
        playback.release()
        mixer.release()
    }
}

class AndroidEditorEngineFactory(context: Context, private val luts: LutLibrary = BuiltInLutLibrary) : EditorEngineFactory {
    private val appContext = context.applicationContext

    /** Ein Export für die ganze App: läuft weiter, wenn der Editor geschlossen wird. */
    val exporter: ExportEngine by lazy { AndroidExportEngine(appContext, luts) }

    override fun create(): EditorEngine = PreviewEditorEngine(appContext, luts, exporter)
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

/** Ohne Export (Vorschauen, Screenshot-Tests). */
class UnavailableExportEngine : ExportEngine {
    override val state: StateFlow<ExportState> = MutableStateFlow(ExportState.Idle)
    override fun capabilities() = ExportCapabilities()
    override suspend fun export(project: Project, settings: ExportSettings): ExportResult = ExportResult.NotAvailable
    override fun start(project: Project, settings: ExportSettings) = false
    override fun cancel() = Unit
}

/** Natürliche Blockgröße der Audioausgabe des Geräts (für niedrige Latenz). */
private fun framesPerBurst(context: Context): Int {
    val manager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    return manager?.getProperty(AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER)?.toIntOrNull()?.takeIf { it > 0 } ?: 192
}
