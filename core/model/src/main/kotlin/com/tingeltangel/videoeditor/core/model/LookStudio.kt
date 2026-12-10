package com.tingeltangel.videoeditor.core.model

import kotlin.math.max
import kotlin.math.min

/**
 * Berechnungen für den Vorschau-Editor (Großansicht für Farbe und Effekte): Original- und
 * Solo-Ansicht, Zurücknehmen beim Abbrechen und Clipwechsel. Reine Funktionen ohne Zustand.
 */
object LookStudioOps {

    /**
     * Look ohne Farbkorrektur und Effekte. Die Transformation (Lage, Größe, Drehung, Deckkraft)
     * und die Masken bleiben, damit das Bild im Vorher/Nachher-Vergleich nicht springt.
     */
    fun originalLook(look: ClipLook): ClipLook = ClipLook(transform = look.transform, masks = look.masks)

    /** Timeline, in der die Clips [ids] ohne Farbkorrektur und Effekte erscheinen. */
    fun original(timeline: Timeline, ids: Set<String>): Timeline = mapClips(timeline, ids) { it.copy(look = originalLook(it.look)) }

    /**
     * Nur die Clips [ids] auf den Videospuren – so zeigt die Vorschau den bearbeiteten Clip auch,
     * wenn eine höhere Spur ihn verdeckt oder seine Spur ausgeblendet ist. Übergänge entfallen,
     * damit kein Ein- oder Ausblenden ins Schwarze entsteht.
     */
    fun solo(timeline: Timeline, ids: Set<String>): Timeline = timeline.copy(
        tracks = timeline.tracks.map { track ->
            if (track.type != TrackType.VIDEO) return@map track
            val kept = track.clips.filter { it.id in ids }.map { it.copy(transitionIn = null, transitionOut = null) }
            track.copy(clips = kept, isVisible = kept.isNotEmpty())
        },
    )

    /** Die Clips [ids] bekommen Look und Keyframes aus [base] zurück (Abbrechen). Lage und Länge bleiben. */
    fun revert(timeline: Timeline, base: Timeline, ids: Set<String>): Timeline = mapClips(timeline, ids) { clip ->
        val before = base.findClip(clip.id) ?: return@mapClips clip
        clip.copy(look = before.look, keyframes = before.keyframes)
    }

    /** true, wenn sich Look oder Keyframes eines der Clips [ids] gegenüber [base] unterscheiden. */
    fun changed(timeline: Timeline, base: Timeline, ids: Set<String>): Boolean = ids.any { id ->
        val now = timeline.findClip(id)
        val before = base.findClip(id)
        now != null && before != null && (now.look != before.look || now.keyframes != before.keyframes)
    }

    /**
     * Zeitpunkt, an dem die Vorschau den Clip zeigt: der Abspielkopf, wenn er im Clip liegt, sonst
     * ein Bild kurz nach dem Anfang (höchstens 1 s, bei kurzen Clips ein Drittel der Länge).
     */
    fun previewPosition(clip: Clip, playheadUs: Long): Long =
        if (playheadUs >= clip.startUs && playheadUs < clip.endUs) playheadUs else clip.startUs + min(1_000_000L, clip.durationUs / 3)

    /** true, wenn an [positionUs] eine andere Bildebene über dem Clip liegt oder seine Spur ausgeblendet ist. */
    fun isCovered(timeline: Timeline, clipId: String, positionUs: Long): Boolean =
        timeline.videoLayersAt(positionUs).firstOrNull()?.id != clipId

    /** Alle Bild- und Videoclips in Bearbeitungsreihenfolge: nach Zeit, bei gleicher Zeit die obere Spur zuerst. */
    fun visualClips(timeline: Timeline): List<Clip> = timeline.tracks
        .withIndex()
        .filter { it.value.type == TrackType.VIDEO }
        .flatMap { (index, track) -> track.clips.filter(LookEdits::isVisual).map { index to it } }
        .sortedWith(compareBy({ it.second.startUs }, { it.first }))
        .map { it.second }

    /** Vorheriger (−1) bzw. nächster (+1) Bildclip, null am Rand. */
    fun neighbour(timeline: Timeline, clipId: String, direction: Int): Clip? {
        val clips = visualClips(timeline)
        val index = clips.indexOfFirst { it.id == clipId }
        if (index < 0) return clips.firstOrNull()
        return clips.getOrNull(index + direction.coerceIn(-1, 1))
    }

    /** Clip für den Vorschau-Editor, wenn nichts ausgewählt ist: der sichtbare am Abspielkopf, sonst der erste. */
    fun clipFor(timeline: Timeline, playheadUs: Long): Clip? =
        timeline.videoLayersAt(playheadUs).firstOrNull(LookEdits::isVisual) ?: visualClips(timeline).firstOrNull()

    private fun mapClips(timeline: Timeline, ids: Set<String>, transform: (Clip) -> Clip): Timeline = timeline.copy(
        tracks = timeline.tracks.map { track ->
            if (track.clips.none { it.id in ids }) track else track.copy(clips = track.clips.map { if (it.id in ids) transform(it) else it })
        },
    )
}

/**
 * Aufteilung des Vorschau-Editors (Maße in dp): Die Vorschau bekommt so viel Fläche, wie das Bild im
 * Projektformat sinnvoll nutzen kann; die Regler behalten eine bedienbare Mindestgröße und bekommen
 * den Rest. Ein 16:9-Bild im Hochformat braucht z. B. nur ein Viertel der Höhe – dann gewinnen die Regler.
 */
object StudioLayout {
    /** Mindesthöhe der Regler im Hochformat (gut sechs Regler ohne Blättern). */
    const val MIN_CONTROLS_PORTRAIT = 236f

    /** Mindest- und Höchstbreite der Reglerspalte im Querformat. */
    const val MIN_CONTROLS_LANDSCAPE = 300f
    const val MAX_CONTROLS_LANDSCAPE = 440f

    /** Rand um das Vorschaubild (beide Seiten zusammen). */
    const val PREVIEW_PADDING = 8f

    data class Split(val preview: Float, val controls: Float)

    /** Hochformat: Vorschau oben in voller Breite [width], darunter die Regler; [available] = Höhe für beides. */
    fun portrait(width: Float, available: Float, aspect: Float, minControls: Float = MIN_CONTROLS_PORTRAIT): Split {
        if (available <= 0f || width <= 0f || aspect <= 0f) return Split(0f, max(0f, available))
        val natural = (width - PREVIEW_PADDING) / aspect + PREVIEW_PADDING
        // Auch auf sehr kleinen Bildschirmen bleibt mindestens ein Drittel für die Vorschau
        val limit = max(available - minControls, available / 3f)
        val preview = min(natural, limit)
        return Split(preview, available - preview)
    }

    /** Querformat: Vorschau links in voller Höhe [height], Regler rechts; [width] = Breite für beides. */
    fun landscape(
        width: Float,
        height: Float,
        aspect: Float,
        minControls: Float = MIN_CONTROLS_LANDSCAPE,
        maxControls: Float = MAX_CONTROLS_LANDSCAPE,
    ): Split {
        if (width <= 0f || height <= 0f || aspect <= 0f) return Split(max(0f, width), 0f)
        val natural = (height - PREVIEW_PADDING) * aspect + PREVIEW_PADDING
        val lower = min(minControls, width / 2f)
        var preview = min(natural, width - lower)
        // Schmales Bild (9:16): die Reglerspalte nicht beliebig breit ziehen, der Rest gehört der Vorschau
        if (width - preview > maxControls) preview = width - maxControls
        return Split(preview, width - preview)
    }
}
