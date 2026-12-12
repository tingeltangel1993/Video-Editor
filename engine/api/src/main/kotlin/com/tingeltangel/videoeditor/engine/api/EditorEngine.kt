package com.tingeltangel.videoeditor.engine.api

import com.tingeltangel.videoeditor.engine.api.video.CutoutEngine
import com.tingeltangel.videoeditor.engine.api.video.FrameInterpolationEngine
import com.tingeltangel.videoeditor.engine.api.video.NoCutoutEngine
import com.tingeltangel.videoeditor.engine.api.video.MotionEngine
import com.tingeltangel.videoeditor.engine.api.video.NoMotionEngine
import com.tingeltangel.videoeditor.engine.api.video.NoFrameInterpolation
import com.tingeltangel.videoeditor.engine.api.video.NoVideoPreview
import com.tingeltangel.videoeditor.engine.api.video.VideoPreview

/**
 * Fassade für alles, was Medien verarbeitet. Die UI kennt nur diese Schnittstellen;
 * welche Implementierung dahintersteht (heute: Simulation, später: Media3/MediaCodec,
 * OpenGL/Vulkan-Compositing, Oboe/AAudio-Mixer) entscheidet die [EditorEngineFactory] in der App.
 *
 * Eine Engine-Instanz gehört genau einer geöffneten Schnittoberfläche und wird mit
 * [release] freigegeben.
 */
interface EditorEngine {
    val capabilities: EngineCapabilities
    val playback: PlaybackEngine
    val audio: AudioEngine
    val mediaProbe: MediaProbe
    val exporter: ExportEngine

    /** Bildausgabe mit Farbkorrektur und Effekten (ohne GPU: [NoVideoPreview]). */
    val video: VideoPreview get() = NoVideoPreview

    /** KI-Zwischenbilder für Zeitlupe (Status, Vorschau-Berechnung im Hintergrund). */
    val interpolation: FrameInterpolationEngine get() = NoFrameInterpolation

    /** Bewegungsanalyse für Stabilisierung und Motion Tracking (im Hintergrund). */
    val motion: MotionEngine get() = NoMotionEngine

    /** Automatisches Ausschneiden per KI (im Hintergrund). */
    val cutout: CutoutEngine get() = NoCutoutEngine

    fun release()
}

fun interface EditorEngineFactory {
    fun create(): EditorEngine
}

data class EngineCapabilities(
    val name: String,
    val decodesVideo: Boolean,
    val mixesAudio: Boolean,
    val canExport: Boolean,
)
