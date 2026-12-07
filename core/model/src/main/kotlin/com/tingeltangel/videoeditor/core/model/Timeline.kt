package com.tingeltangel.videoeditor.core.model

import kotlinx.serialization.Serializable

/**
 * Die Timeline. Spuren sind von oben nach unten sortiert, so wie sie angezeigt werden:
 * Videospuren oben (höchste Spur zuerst), Audiospuren darunter.
 * Alle Zeiten sind Mikrosekunden.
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

    /** Der Clip, den der Zuschauer an dieser Stelle sieht: oberste sichtbare Videospur gewinnt. */
    fun topVisibleVideoClipAt(positionUs: Long): Clip? =
        tracks.asSequence()
            .filter { it.type == TrackType.VIDEO && it.isVisible }
            .mapNotNull { it.clipAt(positionUs) }
            .firstOrNull()

    companion object {
        fun default(): Timeline = Timeline(
            listOf(
                Track(id = "V2", type = TrackType.VIDEO, name = "V2"),
                Track(id = "V1", type = TrackType.VIDEO, name = "V1"),
                Track(id = "A1", type = TrackType.AUDIO, name = "A1"),
                Track(id = "A2", type = TrackType.AUDIO, name = "A2"),
            ),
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
