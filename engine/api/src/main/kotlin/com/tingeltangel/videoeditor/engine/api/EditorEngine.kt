package com.tingeltangel.videoeditor.engine.api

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
