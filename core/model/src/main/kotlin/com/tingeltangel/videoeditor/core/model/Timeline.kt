package com.tingeltangel.videoeditor.core.model

import kotlinx.serialization.Serializable

/**
 * Die Timeline. Spuren sind von oben nach unten sortiert, so wie sie angezeigt werden:
 * Videospuren oben (höchste Spur zuerst, sie liegt im Bild vorne), Audiospuren darunter.
 * Jede Spur ist eine eigenständige Einheit mit eigenen Clips und eigenen Zuständen
 * (stumm, solo, gesperrt, sichtbar, Lautstärke). Alle Zeiten sind Mikrosekunden.
 */
@Serializable
data class Timeline(val tracks: List<Track> = emptyList()) {
    val durationUs: Long get() = tracks.maxOfOrNull { it.endUs } ?: 0L
    val isEmpty: Boolean get() = tracks.all { it.clips.isEmpty() }

    fun track(id: String): Track? = tracks.firstOrNull { it.id == id }

    fun findClip(clipId: String): Clip? {
        for (track in tracks) {
            val clip = track.clips.firstOrNull { it.id == clipId }
            if (clip != null) return clip
        }
        return null
    }

    /** Hauptvideospur (unterste Videospur, „V1“). */
    fun primaryVideoTrack(): Track? = tracks.lastOrNull { it.type == TrackType.VIDEO }

    /** Erste Audiospur („A1“), nimmt den Originalton von Videos auf. */
    fun primaryAudioTrack(): Track? = tracks.firstOrNull { it.type == TrackType.AUDIO }

    /** Zweite Audiospur („A2“), für Musik und reine Audiodateien. */
    fun secondaryAudioTrack(): Track? = tracks.filter { it.type == TrackType.AUDIO }.getOrNull(1)

    fun replaceTrack(track: Track): Timeline = copy(tracks = tracks.map { if (it.id == track.id) track else it })

    val videoTracks: List<Track> get() = tracks.filter { it.type == TrackType.VIDEO }
    val audioTracks: List<Track> get() = tracks.filter { it.type == TrackType.AUDIO }

    fun trackOf(clipId: String): Track? = tracks.firstOrNull { track -> track.clips.any { it.id == clipId } }

    /** Der Clip, den der Zuschauer an dieser Stelle sieht: oberste sichtbare Videospur gewinnt. */
    fun topVisibleVideoClipAt(positionUs: Long): Clip? = videoLayersAt(positionUs).firstOrNull()

    /** Alle sichtbaren Videoebenen an einer Position, oberste zuerst (Überlagerung). */
    fun videoLayersAt(positionUs: Long): List<Clip> =
        tracks.filter { it.type == TrackType.VIDEO && it.isVisible }.mapNotNull { it.clipAt(positionUs) }

    /** Solo hat Vorrang: Ist irgendeine Audiospur solo, sind nur Solo-Spuren hörbar. */
    fun isAudible(track: Track): Boolean {
        if (track.type != TrackType.AUDIO || track.isMuted) return false
        val anySolo = tracks.any { it.type == TrackType.AUDIO && it.isSolo }
        return !anySolo || track.isSolo
    }

    val audibleAudioTracks: List<Track> get() = audioTracks.filter(::isAudible)

    companion object {
        const val DEFAULT_VIDEO_TRACKS = 4
        const val DEFAULT_AUDIO_TRACKS = 4

        /** V4 … V1 oben, A1 … A4 unten. */
        fun default(): Timeline = Timeline(
            (DEFAULT_VIDEO_TRACKS downTo 1).map { Track(id = "V$it", type = TrackType.VIDEO, name = "V$it") } +
                (1..DEFAULT_AUDIO_TRACKS).map { Track(id = "A$it", type = TrackType.AUDIO, name = "A$it") },
        )
    }
}

@Serializable
enum class TrackType { VIDEO, AUDIO }

@Serializable
data class Track(
    val id: String,
    val type: TrackType,
    val name: String,
    val clips: List<Clip> = emptyList(),
    val isMuted: Boolean = false,
    val isLocked: Boolean = false,
    val isVisible: Boolean = true,
    val isSolo: Boolean = false,
    /** Lineare Lautstärke 0 … 1 (nur Audiospuren). */
    val volume: Float = 1f,
) {
    val endUs: Long get() = clips.maxOfOrNull { it.endUs } ?: 0L

    fun clipAt(positionUs: Long): Clip? =
        clips.firstOrNull { positionUs >= it.startUs && positionUs < it.endUs }
}

/**
 * Ein Clip auf der Timeline.
 * @param startUs Position auf der Timeline
 * @param sourceInUs Startpunkt innerhalb der Quelldatei
 * @param linkId Clips mit gleicher linkId (Bild + Originalton) werden gemeinsam bearbeitet.
 */
@Serializable
data class Clip(
    val id: String,
    val assetId: String,
    val name: String,
    val type: MediaType,
    val startUs: Long,
    val durationUs: Long,
    val sourceInUs: Long = 0L,
    val linkId: String? = null,
) {
    val endUs: Long get() = startUs + durationUs

    /** true, wenn [positionUs] echt innerhalb des Clips liegt (nicht auf einer Kante). */
    fun strictlyContains(positionUs: Long): Boolean = positionUs > startUs && positionUs < endUs
}
