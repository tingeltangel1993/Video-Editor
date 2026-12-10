package com.tingeltangel.videoeditor.core.model

/**
 * Reine, seiteneffektfreie Timeline-Operationen. Jede Funktion liefert eine neue Timeline
 * zurück; ist nichts zu tun, wird dieselbe Instanz zurückgegeben.
 *
 * Grundoperationen: Import anhängen, Teilen, Entfernen, Spuren. Die eigentlichen
 * Schnittfunktionen (Gruppen verschieben, Trimmen, Ripple, Kopieren …) liegen in [ClipEdits].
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

            // Texte sind keine Medien im Pool
            MediaType.TEXT -> timeline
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
                    // Fades und Übergänge bleiben außen: Die linke Hälfte behält Fade-In und
                    // Eingangsübergang, die rechte Fade-Out und Ausgangsübergang. Keyframes hängen an
                    // der Quellzeit und gelten für beide Hälften.
                    listOf(
                        clip.copy(durationUs = leftDuration, fadeOutUs = 0L, transitionOut = null).clampFades(),
                        clip.copy(
                            id = newId(),
                            startUs = positionUs,
                            durationUs = clip.durationUs - leftDuration,
                            sourceInUs = clip.sourceInUs + clip.sourceOffset(leftDuration),
                            linkId = clip.linkId?.let { rightLinkIds.getOrPut(it) { newId() } },
                            fadeInUs = 0L,
                            transitionIn = null,
                        ).clampFades(),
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

    // region Spuren

    /**
     * Neue Spur: Videospuren kommen oben hinzu (V5 über V4), Audiospuren unten (A5 unter A4),
     * Textspuren über den Videospuren (T2 über T1), die Untertitelspur ganz oben (nur eine).
     */
    fun addTrack(timeline: Timeline, type: TrackType): Timeline {
        if (type == TrackType.SUBTITLE && timeline.tracks.any { it.type == TrackType.SUBTITLE }) return timeline
        val prefix = type.prefix
        var number = (timeline.tracks.filter { it.type == type }.mapNotNull { it.id.removePrefix(prefix).toIntOrNull() }.maxOrNull() ?: 0) + 1
        while (timeline.track("$prefix$number") != null) number++
        val name = when (type) {
            TrackType.SUBTITLE -> "Untertitel"
            else -> "$prefix$number"
        }
        val track = Track(id = "$prefix$number", type = type, name = name)
        val tracks = timeline.tracks.toMutableList()
        when (type) {
            TrackType.SUBTITLE -> tracks.add(0, track)
            TrackType.TEXT -> {
                val firstText = tracks.indexOfFirst { it.type == TrackType.TEXT }
                val afterSubtitles = tracks.indexOfLast { it.type == TrackType.SUBTITLE } + 1
                tracks.add(if (firstText >= 0) firstText else afterSubtitles, track)
            }
            TrackType.VIDEO -> {
                val firstVideo = tracks.indexOfFirst { it.type == TrackType.VIDEO }
                val afterText = tracks.indexOfLast { it.type.isText } + 1
                tracks.add(if (firstVideo >= 0) firstVideo else afterText, track)
            }
            TrackType.AUDIO -> {
                val lastAudio = tracks.indexOfLast { it.type == TrackType.AUDIO }
                tracks.add(if (lastAudio >= 0) lastAudio + 1 else tracks.size, track)
            }
        }
        return timeline.copy(tracks = tracks)
    }

    /** Mindestens eine Video- und eine Audiospur bleibt erhalten; Text- und Untertitelspuren dürfen alle weg. */
    fun canRemoveTrack(timeline: Timeline, trackId: String): Boolean {
        val track = timeline.track(trackId) ?: return false
        return !track.isLocked && (track.type.isText || timeline.tracks.count { it.type == track.type } > 1)
    }

    /** Löscht eine Spur samt Clips; verknüpfte Partner-Clips auf anderen Spuren werden entkoppelt. */
    fun removeTrack(timeline: Timeline, trackId: String): Timeline {
        if (!canRemoveTrack(timeline, trackId)) return timeline
        val removed = timeline.track(trackId) ?: return timeline
        val orphanedLinks = removed.clips.mapNotNull { it.linkId }.toSet()
        return timeline.copy(
            tracks = timeline.tracks
                .filter { it.id != trackId }
                .map { track ->
                    if (orphanedLinks.isEmpty()) track
                    else track.copy(clips = track.clips.map { if (it.linkId in orphanedLinks) it.copy(linkId = null) else it })
                },
        )
    }

    // endregion

    // region Clips verschieben

    /** true, wenn [startUs, startUs + durationUs) auf der Spur frei ist (Clips in [ignore] zählen nicht). */
    fun isFree(track: Track, startUs: Long, durationUs: Long, ignore: Set<String> = emptySet()): Boolean {
        val end = startUs + durationUs
        return track.clips.none { it.id !in ignore && it.startUs < end && startUs < it.endUs }
    }

    /**
     * Verschiebt einen Clip zeitlich und optional auf eine andere Spur gleichen Typs.
     * Innerhalb einer Spur dürfen sich Clips nicht überlappen – auf verschiedenen Spuren schon.
     *
     * Verknüpfte Clips (Bild + Originalton) wandern zeitlich mit. Sie bleiben auf ihrer Spur,
     * solange dort Platz ist; sonst weichen sie auf die nächste freie Spur ihres Typs aus
     * (z. B. Ton von A1 auf A2, wenn zwei Videos übereinanderliegen).
     *
     * @return neue Timeline oder null, wenn die Position ungültig ist
     */
    fun moveClip(timeline: Timeline, clipId: String, targetTrackId: String, newStartUs: Long): Timeline? {
        val sourceTrack = timeline.trackOf(clipId) ?: return null
        val clip = sourceTrack.clips.first { it.id == clipId }
        val target = timeline.track(targetTrackId) ?: return null
        val shift = ClipEdits.trackDistance(timeline, sourceTrack, target) ?: return null
        if (newStartUs < 0) return null
        return ClipEdits.moveClips(timeline, linkedClipIds(timeline, clipId), newStartUs - clip.startUs, shift, sourceTrack.type)
    }

    // endregion

    fun updateTrack(timeline: Timeline, trackId: String, transform: (Track) -> Track): Timeline =
        timeline.copy(tracks = timeline.tracks.map { if (it.id == trackId) transform(it) else it })
}
