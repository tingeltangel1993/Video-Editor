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
    /** Wird bei jeder gespeicherten Änderung erhöht; Bildschirme erkennen daran fremde Änderungen. */
    val revision: Long = 0L,
    /** Zustand der Schnittoberfläche beim letzten Speichern (Abspielposition, Zoom, Modi). */
    val view: ProjectView? = null,
) {
    val durationUs: Long get() = timeline.durationUs
    val clipCount: Int get() = timeline.tracks.sumOf { it.clips.size }

    fun asset(id: String): MediaAsset? = mediaPool.firstOrNull { it.id == id }

    /** Nächste Revision mit aktualisiertem Änderungszeitpunkt. */
    fun revised(now: Long = System.currentTimeMillis()): Project = copy(revision = revision + 1, modifiedAt = now)

    companion object {
        const val FORMAT_VERSION = 1
    }
}

/**
 * Ansicht der Schnittoberfläche, mit dem Projekt gespeichert, damit nach einem Neustart dort
 * weitergearbeitet wird, wo aufgehört wurde. Kein Teil der Bearbeitung (kein Undo, keine Revision).
 */
@Serializable
data class ProjectView(
    val playheadUs: Long = 0L,
    /** Zoom der Timeline in Pixel je Sekunde (0 = nicht gespeichert). */
    val pixelsPerSecond: Float = 0f,
    /** Linker Rand der Timeline in µs. */
    val scrollUs: Long = 0L,
    val snapping: Boolean = true,
    val linkedSelection: Boolean = true,
    val selectedClipIds: List<String> = emptyList(),
)

@Serializable
enum class MediaType {
    VIDEO,
    AUDIO,
    IMAGE,
    /** Text- oder Untertitelclip ohne Mediendatei ([Clip.text]); nie Typ eines Mediums im Pool. */
    TEXT,
}

/**
 * Eine importierte Mediendatei im Medienpool. [uri] ist ein persistenter content://-URI;
 * die Datei selbst wird nicht kopiert (Ausnahme: Soundeffekte aus der SFX-Bibliothek, siehe [sfxId]). Breite/Höhe sind bereits um die Rotation korrigiert.
 */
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
    val format: MediaFileFormat? = null,
    val fileSizeBytes: Long? = null,
    val frameRate: Float? = null,
    val videoCodec: String? = null,
    val audioCodec: String? = null,
    val sampleRate: Int? = null,
    val channelCount: Int? = null,
    val bitrate: Int? = null,
    val importedAt: Long = 0L,
    /**
     * Stammt aus der SFX-Bibliothek: ID des Soundeffekts. [uri] zeigt dann auf die Kopie im
     * SFX-Ordner der App (file://), die erhalten bleibt, solange ein Projekt sie verwendet.
     */
    val sfxId: String? = null,
) {
    val aspectRatio: Float?
        get() {
            val w = width ?: return null
            val h = height ?: return null
            return if (w > 0 && h > 0) w.toFloat() / h else null
        }

    val isPlayable: Boolean get() = type != MediaType.IMAGE
}
