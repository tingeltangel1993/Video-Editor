package com.tingeltangel.videoeditor.core.model

/** Welche Kante eines Clips getrimmt wird. */
enum class TrimEdge { START, END }

/** Ergebnis eines Trims: neue Timeline und die tatsächlich angewendete Verschiebung der Kante. */
data class TrimResult(val timeline: Timeline, val appliedDeltaUs: Long)

/** Ergebnis von Einfügen/Duplizieren: neue Timeline und die IDs der neu entstandenen Clips. */
data class PasteResult(val timeline: Timeline, val newClipIds: Set<String>)

/** Ein kopierter Clip: Spur, auf der er lag, und Abstand zum frühesten kopierten Clip. */
data class ClipboardEntry(val clip: Clip, val trackId: String, val trackType: TrackType, val offsetUs: Long)

/** Inhalt der Zwischenablage. */
data class ClipboardContent(val entries: List<ClipboardEntry>) {
    val durationUs: Long get() = entries.maxOfOrNull { it.offsetUs + it.clip.durationUs } ?: 0L
}

/**
 * Schnittoperationen für einzelne Clips und Clipgruppen. Wie [TimelineOps] rein funktional:
 * Jede Funktion liefert eine neue Timeline oder `null`, wenn die Bearbeitung nicht möglich ist
 * (gesperrte Spur, Überlappung, außerhalb der Quelldatei). Gesperrte Spuren werden nie verändert.
 *
 * Framegenauigkeit: Alle Kanten, die eine Operation neu setzt, liegen auf Bildgrenzen der
 * Projekt-Bildrate. Ausnahme ist das natürliche Ende einer Quelldatei, das selten exakt auf einer
 * Bildgrenze liegt – dorthin darf eine Kante trotzdem gezogen werden.
 */
object ClipEdits {

    /** Länge der Quelldatei eines Clips; `null` = unbegrenzt (Standbilder). */
    fun interface SourceLimits {
        fun sourceDurationUs(clip: Clip): Long?

        companion object {
            val Unlimited = SourceLimits { null }

            /** Grenzen aus dem Medienpool: Video und Audio sind durch ihre Dateilänge begrenzt. */
            fun of(project: Project): SourceLimits = SourceLimits { clip ->
                if (clip.type == MediaType.IMAGE || clip.type == MediaType.TEXT) null else project.asset(clip.assetId)?.durationUs?.takeIf { it > 0 }
            }
        }
    }

    // region Auswahl

    /** Erweitert eine Auswahl um alle verknüpften Clips (Bild + Originalton). */
    fun expandLinks(timeline: Timeline, clipIds: Set<String>): Set<String> =
        clipIds.flatMapTo(mutableSetOf()) { TimelineOps.linkedClipIds(timeline, it) }

    fun allClipIds(timeline: Timeline): Set<String> =
        timeline.tracks.flatMapTo(mutableSetOf()) { track -> track.clips.map { it.id } }

    // endregion

    // region Verschieben

    /**
     * Verschiebt eine Gruppe von Clips um [deltaUs] und – für Clips vom Typ [shiftType] – um
     * [trackShift] Spuren (positive Werte = in Richtung höherer Spurnummern, also V1 → V2, A1 → A2).
     *
     * Clips vom verschobenen Typ landen exakt auf ihrer Zielspur oder gar nicht. Clips des anderen
     * Typs (z. B. der Originalton beim Ziehen eines Videos) bleiben auf ihrer Spur, solange dort
     * Platz ist, und weichen sonst auf die nächste freie Spur ihres Typs aus.
     */
    fun moveClips(
        timeline: Timeline,
        clipIds: Set<String>,
        deltaUs: Long,
        trackShift: Int = 0,
        shiftType: TrackType? = null,
    ): Timeline? {
        if (clipIds.isEmpty()) return null
        val moving = clipIds.mapNotNull { id -> timeline.trackOf(id)?.let { track -> track to track.clips.first { it.id == id } } }
        if (moving.size != clipIds.size) return null
        if (moving.any { (track, clip) -> track.isLocked || clip.startUs + deltaUs < 0 }) return null
        if (deltaUs == 0L && (trackShift == 0 || shiftType == null)) return timeline

        val placed = staticPlacement(timeline, clipIds)
        val (strict, flexible) = moving.partition { (track, _) -> shiftType == null || track.type == shiftType }
        val strictTargets = mutableListOf<Pair<String, Clip>>()
        for ((track, clip) in strict.sortedBy { it.second.startUs }) {
            val target = if (shiftType != null && track.type == shiftType) shiftedTrack(timeline, track, trackShift) else track
            if (target == null || target.isLocked) return null
            val moved = clip.copy(startUs = clip.startUs + deltaUs)
            if (!fits(placed.getValue(target.id), moved)) return null
            placed.getValue(target.id) += moved
            strictTargets += target.id to moved
        }
        for ((track, clip) in flexible.sortedBy { it.second.startUs }) {
            val moved = clip.copy(startUs = clip.startUs + deltaUs)
            val target = candidateTracks(timeline, track).firstOrNull { !it.isLocked && fits(placed.getValue(it.id), moved) } ?: return null
            placed.getValue(target.id) += moved
        }
        return rebuild(timeline, placed)
    }

    /** Verschiebt eine Gruppe um [frames] Bilder (framegenaues „Nudgen“). */
    fun nudge(timeline: Timeline, clipIds: Set<String>, frames: Int, frameRate: FrameRate): Timeline? {
        val anchor = clipIds.mapNotNull { timeline.findClip(it) }.minByOrNull { it.startUs } ?: return null
        val frame = Timecode.frameIndex(anchor.startUs, frameRate)
        // Liegt der Clip zwischen zwei Bildgrenzen, rastet der erste Schritt rückwärts auf die eigene Grenze ein.
        val aligned = Timecode.frameStartUs(frame, frameRate) == anchor.startUs
        val targetFrame = when {
            frames < 0 && !aligned -> frame + frames + 1
            else -> frame + frames
        }
        if (targetFrame < 0) return null
        return moveClips(timeline, clipIds, Timecode.frameStartUs(targetFrame, frameRate) - anchor.startUs)
    }

    // endregion

    // region Trimmen

    /**
     * Trimmt die [edge] aller Clips in [clipIds] um denselben Betrag. Der Betrag wird so begrenzt,
     * dass kein Clip in einen Nachbarn hineinwächst, über seine Quelldatei hinausgeht oder kürzer
     * als ein Bild wird. Die neuen Kanten liegen auf Bildgrenzen.
     *
     * @return null, wenn ein Clip auf einer gesperrten Spur liegt oder sich nichts ändern kann
     */
    fun trim(
        timeline: Timeline,
        clipIds: Set<String>,
        edge: TrimEdge,
        deltaUs: Long,
        frameRate: FrameRate,
        limits: SourceLimits,
    ): TrimResult? {
        val clips = clipIds.mapNotNull { id -> timeline.trackOf(id)?.let { it to it.clips.first { c -> c.id == id } } }
        if (clips.isEmpty() || clips.size != clipIds.size || clips.any { it.first.isLocked }) return null
        var minDelta = Long.MIN_VALUE
        var maxDelta = Long.MAX_VALUE
        for ((track, clip) in clips) {
            val range = edgeRange(track, clip, edge, frameRate, limits)
            val current = edgeOf(clip, edge)
            minDelta = maxOf(minDelta, range.first - current)
            maxDelta = minOf(maxDelta, range.last - current)
        }
        if (minDelta > maxDelta) return null
        val clamped = deltaUs.coerceIn(minDelta, maxDelta)
        val targets = clips.associate { (_, clip) -> clip.id to edgeOf(clip, edge) + clamped }
        val result = trimTo(timeline, targets, edge, frameRate, limits) ?: return null
        return TrimResult(result, clamped)
    }

    /**
     * Setzt die [edge] jedes Clips aus [clipIds], der [positionUs] echt enthält, auf diese Position
     * („Anfang/Ende bis zum Abspielkopf trimmen“). Andere Clips bleiben unverändert.
     */
    fun trimToPosition(
        timeline: Timeline,
        clipIds: Set<String>,
        edge: TrimEdge,
        positionUs: Long,
        frameRate: FrameRate,
        limits: SourceLimits,
    ): Timeline? {
        val affected = clipIds.mapNotNull { timeline.findClip(it) }.filter { it.strictlyContains(positionUs) }
        if (affected.isEmpty()) return null
        return trimTo(timeline, affected.associate { it.id to positionUs }, edge, frameRate, limits)
    }

    /** Setzt Kanten auf Zielwerte (je Clip begrenzt und auf Bildgrenzen gerundet). */
    private fun trimTo(
        timeline: Timeline,
        targets: Map<String, Long>,
        edge: TrimEdge,
        frameRate: FrameRate,
        limits: SourceLimits,
    ): Timeline? {
        var changed = false
        val tracks = timeline.tracks.map { track ->
            if (track.clips.none { it.id in targets }) return@map track
            if (track.isLocked) return null
            track.copy(
                clips = track.clips.map { clip ->
                    val target = targets[clip.id] ?: return@map clip
                    val range = edgeRange(track, clip, edge, frameRate, limits)
                    val newEdge = quantize(target, range, frameRate)
                    if (newEdge == edgeOf(clip, edge)) return@map clip
                    changed = true
                    when (edge) {
                        TrimEdge.START -> clip.copy(
                            startUs = newEdge,
                            durationUs = clip.endUs - newEdge,
                            sourceInUs = (clip.sourceInUs + clip.sourceOffset(newEdge - clip.startUs)).coerceAtLeast(0L),
                        ).clampFades()
                        TrimEdge.END -> clip.copy(durationUs = newEdge - clip.startUs).clampFades()
                    }
                },
            )
        }
        return if (changed) timeline.copy(tracks = tracks) else null
    }

    /** Erlaubter Bereich der Kante: Nachbarclips, Quelldatei, Nullpunkt, Mindestlänge ein Bild. */
    internal fun edgeRange(track: Track, clip: Clip, edge: TrimEdge, frameRate: FrameRate, limits: SourceLimits): LongRange {
        val minDuration = frameRate.frameDurationUs.coerceAtLeast(1L)
        val others = track.clips.filter { it.id != clip.id }
        val source = limits.sourceDurationUs(clip)
        return when (edge) {
            TrimEdge.START -> {
                val previousEnd = others.filter { it.endUs <= clip.startUs }.maxOfOrNull { it.endUs } ?: 0L
                val sourceStart = if (source != null) clip.startUs - clip.timelineOffset(clip.sourceInUs) else Long.MIN_VALUE
                val min = maxOf(0L, previousEnd, sourceStart)
                min..maxOf(min, clip.endUs - minDuration)
            }
            TrimEdge.END -> {
                val nextStart = others.filter { it.startUs >= clip.endUs }.minOfOrNull { it.startUs } ?: Long.MAX_VALUE
                val sourceEnd = if (source != null) clip.startUs + clip.timelineOffset(source - clip.sourceInUs) else Long.MAX_VALUE
                val min = clip.startUs + minDuration
                min..maxOf(min, minOf(nextStart, sourceEnd))
            }
        }
    }

    /**
     * Rundet auf die nächste Bildgrenze innerhalb von [range]. Ziele auf oder jenseits einer
     * Bereichsgrenze landen exakt auf ihr – so lässt sich ein Clip bis zum letzten Bild seiner
     * Quelldatei oder bündig an den Nachbarn ziehen.
     */
    private fun quantize(target: Long, range: LongRange, frameRate: FrameRate): Long {
        // Über die Grenze hinaus gezogen: genau an die Grenze (Nachbar, Quellende, Mindestlänge).
        if (target >= range.last) return range.last
        if (target <= range.first) return range.first
        val clamped = target
        val frame = Timecode.frameIndex(clamped, frameRate)
        val lower = Timecode.frameStartUs(frame, frameRate)
        val upper = Timecode.frameStartUs(frame + 1, frameRate)
        val nearest = if (clamped - lower <= upper - clamped) lower else upper
        return when {
            nearest in range -> nearest
            lower in range -> lower
            upper in range -> upper
            else -> clamped
        }
    }

    /** Erste Bildgrenze ≥ [positionUs]. */
    fun ceilToFrame(positionUs: Long, frameRate: FrameRate): Long {
        val frame = Timecode.frameIndex(positionUs, frameRate)
        val start = Timecode.frameStartUs(frame, frameRate)
        return if (start >= positionUs) start else Timecode.frameStartUs(frame + 1, frameRate)
    }

    private fun edgeOf(clip: Clip, edge: TrimEdge): Long = if (edge == TrimEdge.START) clip.startUs else clip.endUs

    // endregion

    // region Löschen

    /**
     * Löscht Clips und schließt die entstehenden Lücken: Auf jeder betroffenen Spur rücken die
     * folgenden Clips um die Länge der gelöschten Clips nach links. Unbeteiligte Spuren bleiben
     * unverändert – wird Bild und Ton gemeinsam gelöscht, bleiben beide synchron.
     */
    fun rippleDelete(timeline: Timeline, clipIds: Set<String>): Timeline? {
        if (clipIds.isEmpty()) return null
        val affected = timeline.tracks.filter { track -> track.clips.any { it.id in clipIds } }
        if (affected.isEmpty() || affected.any { it.isLocked }) return null
        return timeline.copy(
            tracks = timeline.tracks.map { track ->
                val removed = track.clips.filter { it.id in clipIds }
                if (removed.isEmpty()) return@map track
                track.copy(
                    clips = track.clips
                        .filterNot { it.id in clipIds }
                        .map { clip ->
                            val shift = removed.filter { it.startUs < clip.startUs }.sumOf { it.durationUs }
                            clip.copy(startUs = clip.startUs - shift)
                        },
                )
            },
        )
    }

    /** Löscht Clips ohne Ripple. null, wenn ein Clip auf einer gesperrten Spur liegt. */
    fun delete(timeline: Timeline, clipIds: Set<String>): Timeline? {
        if (clipIds.isEmpty()) return null
        if (timeline.tracks.any { track -> track.isLocked && track.clips.any { it.id in clipIds } }) return null
        val result = TimelineOps.removeClips(timeline, clipIds)
        return if (result === timeline) null else result
    }

    // endregion

    // region Kopieren, Einfügen, Duplizieren

    fun copy(timeline: Timeline, clipIds: Set<String>): ClipboardContent? {
        val entries = timeline.tracks.flatMap { track ->
            track.clips.filter { it.id in clipIds }.map { track to it }
        }
        if (entries.isEmpty()) return null
        val origin = entries.minOf { it.second.startUs }
        return ClipboardContent(
            entries.map { (track, clip) -> ClipboardEntry(clip, track.id, track.type, clip.startUs - origin) }
                .sortedBy { it.offsetUs },
        )
    }

    /**
     * Fügt die Zwischenablage an [atUs] ein. Jeder Clip kommt bevorzugt auf seine ursprüngliche
     * Spur; ist dort kein Platz, auf die nächste freie Spur gleichen Typs. Verknüpfungen innerhalb
     * der eingefügten Gruppe bleiben erhalten (mit neuer Verknüpfungs-ID).
     */
    fun paste(timeline: Timeline, content: ClipboardContent, atUs: Long, newId: () -> String): PasteResult? {
        if (content.entries.isEmpty() || atUs < 0) return null
        val placed = staticPlacement(timeline, emptySet())
        val links = mutableMapOf<String, String>()
        val newIds = mutableSetOf<String>()
        for (entry in content.entries) {
            val preferred = timeline.track(entry.trackId)?.takeIf { it.type == entry.trackType }
                ?: timeline.tracks.firstOrNull { it.type == entry.trackType }
                ?: return null
            val clip = entry.clip.copy(
                id = newId(),
                startUs = atUs + entry.offsetUs,
                linkId = entry.clip.linkId?.let { links.getOrPut(it) { newId() } },
            )
            val target = candidateTracks(timeline, preferred).firstOrNull { !it.isLocked && fits(placed.getValue(it.id), clip) }
                ?: return null
            placed.getValue(target.id) += clip
            newIds += clip.id
        }
        // Verknüpfung nur behalten, wenn mindestens zwei Clips der Gruppe sie teilen.
        val result = rebuild(timeline, placed)
        val single = result.tracks.flatMap { it.clips }.filter { it.id in newIds && it.linkId != null }
            .groupBy { it.linkId }.filterValues { it.size < 2 }.keys
        val cleaned = if (single.isEmpty()) result else result.copy(
            tracks = result.tracks.map { track ->
                track.copy(clips = track.clips.map { if (it.id in newIds && it.linkId in single) it.copy(linkId = null) else it })
            },
        )
        return PasteResult(cleaned, newIds)
    }

    /** Dupliziert die Clips direkt hinter das Ende der Gruppe (bei Bedarf auf freie Spuren). */
    fun duplicate(timeline: Timeline, clipIds: Set<String>, frameRate: FrameRate, newId: () -> String): PasteResult? {
        val content = copy(timeline, clipIds) ?: return null
        val clips = clipIds.mapNotNull { timeline.findClip(it) }
        val end = clips.maxOf { it.endUs }
        // Liegen alle Clips auf Bildgrenzen, beginnt das Duplikat auf der ersten Bildgrenze ab dem
        // Gruppenende (das Ende einer Quelldatei liegt oft zwischen zwei Bildern).
        val aligned = clips.all { Timecode.snapToFrame(it.startUs, frameRate) == it.startUs }
        val at = if (aligned) ceilToFrame(end, frameRate) else end
        return paste(timeline, content, at, newId)
    }

    // endregion

    // region Verknüpfen

    /** Löst die Verknüpfung aller Clips in [clipIds] und ihrer Partner. */
    fun unlink(timeline: Timeline, clipIds: Set<String>): Timeline? {
        val links = clipIds.mapNotNull { timeline.findClip(it)?.linkId }.toSet()
        if (links.isEmpty()) return null
        return timeline.copy(
            tracks = timeline.tracks.map { track ->
                if (track.clips.none { it.linkId in links }) track
                else track.copy(clips = track.clips.map { if (it.linkId in links) it.copy(linkId = null) else it })
            },
        )
    }

    /** Verknüpft mindestens zwei Clips zu einer gemeinsam bearbeiteten Gruppe. */
    fun link(timeline: Timeline, clipIds: Set<String>, newId: () -> String): Timeline? {
        val ids = clipIds.filter { timeline.findClip(it) != null }.toSet()
        if (ids.size < 2) return null
        val link = newId()
        return timeline.copy(
            tracks = timeline.tracks.map { track ->
                if (track.clips.none { it.id in ids }) track
                else track.copy(clips = track.clips.map { if (it.id in ids) it.copy(linkId = link) else it })
            },
        )
    }

    // endregion

    // region Hilfen

    /** Spuren gleichen Typs in Reihenfolge ihrer Nummer (V1, V2, … bzw. A1, A2, …). */
    fun tracksOfTypeAscending(timeline: Timeline, type: TrackType): List<Track> =
        timeline.tracks.filter { it.type == type }.let { if (type == TrackType.VIDEO || type == TrackType.TEXT) it.reversed() else it }

    /** Spur [shift] Positionen weiter (höhere Nummer) als [track]; null außerhalb. */
    fun shiftedTrack(timeline: Timeline, track: Track, shift: Int): Track? {
        val ordered = tracksOfTypeAscending(timeline, track.type)
        return ordered.getOrNull(ordered.indexOfFirst { it.id == track.id } + shift)
    }

    /** Wie viele Spuren [to] von [from] entfernt liegt (gleicher Typ, positiv = höhere Nummer). */
    fun trackDistance(timeline: Timeline, from: Track, to: Track): Int? {
        if (from.type != to.type) return null
        val ordered = tracksOfTypeAscending(timeline, from.type)
        return ordered.indexOfFirst { it.id == to.id } - ordered.indexOfFirst { it.id == from.id }
    }

    /** Ausweichreihenfolge: eigene Spur, dann höhere Nummern, dann niedrigere. */
    private fun candidateTracks(timeline: Timeline, preferred: Track): List<Track> {
        val ordered = tracksOfTypeAscending(timeline, preferred.type)
        val index = ordered.indexOfFirst { it.id == preferred.id }
        return listOf(preferred) + ordered.drop(index + 1) + ordered.take(index.coerceAtLeast(0))
    }

    private fun staticPlacement(timeline: Timeline, moving: Set<String>): Map<String, MutableList<Clip>> =
        timeline.tracks.associate { track -> track.id to track.clips.filterNot { it.id in moving }.toMutableList() }

    private fun fits(clips: List<Clip>, clip: Clip): Boolean =
        clips.none { it.startUs < clip.endUs && clip.startUs < it.endUs }

    private fun rebuild(timeline: Timeline, placed: Map<String, List<Clip>>): Timeline =
        timeline.copy(
            tracks = timeline.tracks.map { track ->
                val clips = placed.getValue(track.id).sortedBy { it.startUs }
                if (clips == track.clips) track else track.copy(clips = clips)
            },
        )

    // endregion
}
