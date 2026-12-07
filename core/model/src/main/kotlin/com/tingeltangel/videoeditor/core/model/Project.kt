package com.tingeltangel.videoeditor.core.model

import kotlinx.serialization.Serializable

/**
 * Ein Schnittprojekt. Unveränderlich: jede Bearbeitung erzeugt eine neue Instanz,
 * was Undo/Redo und die Übergabe an die Engine-Threads trivial macht.
 */
@Serializable
data class Project(
    val id: String,
    val name: String,
    val createdAt: Long,
    val modifiedAt: Long,
    val settings: ProjectSettings,
    val timeline: Timeline = Timeline.default(),
    val mediaPool: List<MediaAsset> = emptyList(),
) {
    val durationUs: Long get() = timeline.durationUs
    val clipCount: Int get() = timeline.tracks.sumOf { it.clips.size }

    companion object {
        const val FORMAT_VERSION = 1
    }
}

@Serializable
enum class MediaType { VIDEO, AUDIO, IMAGE }

/** Eine importierte Mediendatei im Medienpool. [uri] ist ein persistenter content://-URI. */
@Serializable
data class MediaAsset(
    val id: String,
    val uri: String,
    val name: String,
    val type: MediaType,
    val durationUs: Long,
    val width: Int? = null,
    val height: Int? = null,
    val hasAudio: Boolean = false,
    val mimeType: String? = null,
)
