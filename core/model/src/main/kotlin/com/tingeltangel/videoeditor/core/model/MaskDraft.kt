package com.tingeltangel.videoeditor.core.model

/**
 * Entwurf der Masken eines Clips („Maske erstellen“): alle Masken ([ClipLook.masks]) und ihre
 * Keyframes ([AnimTarget.MASK_PREFIX]…), getrennt von der tatsächlich aktiven Maske im Projekt.
 *
 * Solange die Bearbeitung offen ist, ändern alle Maskenwerkzeuge nur diesen Entwurf. Das Projekt –
 * und damit Speichern, Export und die normale Vorschau – behält die zuletzt bestätigte Maske.
 * Erst „Übernehmen“ (Häkchen) schreibt den Entwurf mit [MaskDrafts.apply] in den Clip.
 */
data class MaskDraft(
    val clipId: String,
    val masks: List<ClipMask> = emptyList(),
    /** Nur die Masken-Keyframes des Clips (Schlüssel `mask:<id>:<eigenschaft>`). */
    val keyframes: Map<String, List<Keyframe>> = emptyMap(),
)

/**
 * Rechnen mit [MaskDraft]: Entwurf aus einem Clip lesen, auf einen Clip bzw. die Timeline legen und
 * die Ansicht der Maskenbearbeitung (unverändertes Originalbild) bilden. Reine Funktionen.
 *
 * Vorschau und Übernehmen benutzen dieselbe Abbildung [applyTo]: Die Vorschau zeigt die Timeline
 * aus [apply], also genau den Clip, der nach dem Bestätigen im Projekt steht – berechnet von
 * derselben Masken-Pipeline wie Wiedergabe und Export. Vorschau und Ergebnis können sich daher nicht
 * unterscheiden.
 */
object MaskDrafts {

    fun isMaskKey(key: String): Boolean = key.startsWith(AnimTarget.MASK_PREFIX)

    /** Aktuelle (bestätigte) Masken des Clips als Ausgangspunkt eines Entwurfs. */
    fun capture(clip: Clip): MaskDraft = MaskDraft(clip.id, clip.look.masks, clip.keyframes.filterKeys(::isMaskKey))

    /** Entwurf des Clips [clipId] aus einer Timeline lesen (null, wenn es den Clip nicht mehr gibt). */
    fun extract(timeline: Timeline, clipId: String): MaskDraft? = timeline.findClip(clipId)?.let(::capture)

    /**
     * Clip mit den Masken und Masken-Keyframes des Entwurfs; alles andere (Farbe, Effekte,
     * Transformation, übrige Keyframes, Freistellung, Länge …) bleibt, wie es im Clip steht.
     */
    fun applyTo(clip: Clip, draft: MaskDraft): Clip {
        val keys = clip.keyframes.filterKeys { !isMaskKey(it) } + draft.keyframes.filterValues { it.isNotEmpty() }
        val next = clip.copy(look = clip.look.copy(masks = draft.masks), keyframes = keys)
        return if (next == clip) clip else next
    }

    /** Timeline mit dem Entwurf im Clip [MaskDraft.clipId]; null, wenn es den Clip nicht mehr gibt. */
    fun apply(timeline: Timeline, draft: MaskDraft): Timeline? {
        if (timeline.findClip(draft.clipId) == null) return null
        return timeline.copy(
            tracks = timeline.tracks.map { track ->
                if (track.clips.none { it.id == draft.clipId }) track
                else track.copy(clips = track.clips.map { if (it.id == draft.clipId) applyTo(it, draft) else it })
            },
        )
    }

    /** true, wenn der Entwurf etwas anderes ergibt als die bestätigten Masken [base]. */
    fun changed(draft: MaskDraft, base: MaskDraft): Boolean =
        draft.masks != base.masks || draft.keyframes.filterValues { it.isNotEmpty() } != base.keyframes.filterValues { it.isNotEmpty() }

    /**
     * Der Clip so, wie er aus der Quelle kommt: ohne Masken, Freistellung, Farbe, Effekte,
     * Transformation, Keyframes, Übergänge und Tracking-Kopplung – das vollständige Bild im
     * eigenen Seitenverhältnis, in die Vorschau eingepasst. Tempo, Trimmung und Stabilisierung
     * bleiben (sie bestimmen, welches Bild an welcher Stelle zu sehen ist bzw. worauf sich die
     * Maske bezieht).
     */
    fun original(clip: Clip): Clip = clip.copy(
        look = ClipLook(),
        keyframes = emptyMap(),
        transitionIn = null,
        transitionOut = null,
        trackLink = null,
        cutout = clip.cutout?.copy(enabled = false),
    )

    /**
     * Ansicht der Maskenbearbeitung: nur der Clip [clipId] als [original], keine anderen Bild-, Text-
     * oder Untertitelspuren darüber oder darunter – nichts verdeckt oder schneidet das Originalbild.
     * Tonspuren bleiben unverändert. null, wenn es den Clip nicht gibt.
     */
    fun editView(timeline: Timeline, clipId: String): Timeline? {
        val owner = timeline.trackOf(clipId) ?: return null
        return timeline.copy(
            tracks = timeline.tracks.map { track ->
                when {
                    track.id == owner.id -> track.copy(clips = track.clips.filter { it.id == clipId }.map(::original), isVisible = true)
                    track.type == TrackType.AUDIO -> track
                    else -> track.copy(isVisible = false)
                }
            },
        )
    }
}
