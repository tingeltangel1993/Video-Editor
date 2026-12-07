package com.tingeltangel.videoeditor.core.model

/**
 * Reine, seiteneffektfreie Timeline-Operationen. Jede Funktion liefert eine neue Timeline
 * zurück; ist nichts zu tun, wird dieselbe Instanz zurückgegeben.
 *
 * Bewusst minimal gehalten: Import anhängen, Teilen, Entfernen, Spurzustände.
 * Trimmen, Verschieben, Ripple usw. folgen in späteren Ausbaustufen.
 */
object TimelineOps {
    const val DEFAULT_STILL_DURATION_US = 5_000_000L

    fun appendAsset(timeline: Timeline, asset: MediaAsset, newId: () -> String): Timeline {
        val duration = if (asset.durationUs > 0) asset.durationUs else DEFAULT_STILL_DURATION_US
        return when (asset.type) {
            MediaType.VIDEO, MediaType.IMAGE -> {
                val videoTrack = timeline.primaryVideoTrack() ?: return timeline
                val audioTrack = if (asset.type == MediaType.VIDEO && asset.hasAudio) timeline.primaryAudioTrack() else null
                val start = maxOf(videoTrack.endUs, audioTrack?.endUs ?: 0L)
                val linkId = if (audioTrack != null) newId() else null

                val videoClip = Clip(
                    id = newId(), assetId = asset.id, name = asset.name, type = asset.type,
                    startUs = start, durationUs = duration, linkId = linkId,
                )
                var result = timeline.replaceTrack(videoTrack.copy(clips = videoTrack.clips + videoClip))
                if (audioTrack != null) {
                    val audioClip = Clip(
                        id = newId(), assetId = asset.id, name = asset.name, type = MediaType.AUDIO,
                        startUs = start, durationUs = duration, linkId = linkId,
                    )
                    result = result.replaceTrack(audioTrack.copy(clips = audioTrack.clips + audioClip))
                }
                result
            }

            MediaType.AUDIO -> {
                val track = timeline.secondaryAudioTrack() ?: timeline.primaryAudioTrack() ?: return timeline
                val clip = Clip(
                    id = newId(), assetId = asset.id, name = asset.name, type = MediaType.AUDIO,
                    startUs = track.endUs, durationUs = duration,
                )
                timeline.replaceTrack(track.copy(clips = track.clips + clip))
            }
        }
    }

    /** Alle Clip-IDs, die mit [clipId] verknüpft sind (inklusive [clipId] selbst). */
    fun linkedClipIds(timeline: Timeline, clipId: String): Set<String> {
        val clip = timeline.findClip(clipId) ?: return emptySet()
        val link = clip.linkId ?: return setOf(clipId)
        return timeline.tracks
            .flatMap { it.clips }
            .filter { it.linkId == link }
            .mapTo(mutableSetOf()) { it.id }
    }

    /** Entfernt Clips (ohne Ripple). Gesperrte Spuren bleiben unverändert. */
    fun removeClips(timeline: Timeline, clipIds: Set<String>): Timeline {
        if (clipIds.isEmpty()) return timeline
        var changed = false
        val tracks = timeline.tracks.map { track ->
            if (track.isLocked || track.clips.none { it.id in clipIds }) {
                track
            } else {
                changed = true
                track.copy(clips = track.clips.filterNot { it.id in clipIds })
            }
        }
        return if (changed) timeline.copy(tracks = tracks) else timeline
    }

    /**
     * Teilt Clips an [positionUs]. Mit [clipIds] == null werden alle Clips unter der
     * Abspielposition auf nicht gesperrten Spuren geteilt (wie „Blade“ in Resolve).
     */
    fun splitAt(timeline: Timeline, positionUs: Long, clipIds: Set<String>?, newId: () -> String): Timeline {
        var changed = false
        val rightLinkIds = mutableMapOf<String, String>()
        val tracks = timeline.tracks.map { track ->
            if (track.isLocked) return@map track
            val clips = track.clips.flatMap { clip ->
                val targeted = clipIds == null || clip.id in clipIds
                if (!targeted || !clip.strictlyContains(positionUs)) {
                    listOf(clip)
                } else {
                    changed = true
                    val leftDuration = positionUs - clip.startUs
                    listOf(
                        clip.copy(durationUs = leftDuration),
                        clip.copy(
                            id = newId(),
                            startUs = positionUs,
                            durationUs = clip.durationUs - leftDuration,
                            sourceInUs = clip.sourceInUs + leftDuration,
                            linkId = clip.linkId?.let { rightLinkIds.getOrPut(it) { newId() } },
                        ),
                    )
                }
            }
            track.copy(clips = clips)
        }
        return if (changed) timeline.copy(tracks = tracks) else timeline
    }

    /** Entfernt alle Clips eines Mediums – auch auf gesperrten Spuren, da das Medium selbst wegfällt. */
    fun removeAsset(timeline: Timeline, assetId: String): Timeline {
        if (timeline.tracks.none { track -> track.clips.any { it.assetId == assetId } }) return timeline
        return timeline.copy(tracks = timeline.tracks.map { track -> track.copy(clips = track.clips.filterNot { it.assetId == assetId }) })
    }

    /**
     * Wie oft das Medium in der Timeline vorkommt. Bild und verknüpfter Originalton zählen
     * zusammen als eine Verwendung.
     */
    fun usageCount(timeline: Timeline, assetId: String): Int =
        timeline.tracks
            .flatMap { track -> track.clips.filter { it.assetId == assetId } }
            .distinctBy { it.linkId ?: it.id }
            .size

    fun updateTrack(timeline: Timeline, trackId: String, transform: (Track) -> Track): Timeline =
        timeline.copy(tracks = timeline.tracks.map { if (it.id == trackId) transform(it) else it })
}
