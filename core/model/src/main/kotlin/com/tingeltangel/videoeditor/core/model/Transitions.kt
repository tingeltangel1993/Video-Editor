package com.tingeltangel.videoeditor.core.model

import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

enum class TransitionCategory(val label: String) { BLEND("Blenden"), MOTION("Bewegung"), STYLE("Stilisiert") }

data class TransitionParam(val key: String, val label: String, val min: Float, val max: Float, val default: Float, val unit: String = "", val step: Float = 0f)

/**
 * Übergangsarten. [edge] = nur am Clipanfang (Fade In) bzw. -ende (Fade Out) möglich; alle anderen
 * wirken an einem Schnitt zwischen zwei Clips oder am Rand eines Clips über die Ebenen darunter.
 */
@Serializable
enum class TransitionType(
    val label: String,
    val category: TransitionCategory,
    val description: String,
    val params: List<TransitionParam> = emptyList(),
    val edge: TransitionEdge? = null,
) {
    CROSS_DISSOLVE("Cross Dissolve", TransitionCategory.BLEND, "Weiche Überblendung von Bild zu Bild"),
    FADE_IN("Fade In", TransitionCategory.BLEND, "Aus Schwarz einblenden", edge = TransitionEdge.IN),
    FADE_OUT("Fade Out", TransitionCategory.BLEND, "Nach Schwarz ausblenden", edge = TransitionEdge.OUT),
    DIP_TO_BLACK("Dip to Black", TransitionCategory.BLEND, "Über Schwarz zum nächsten Bild"),
    DIP_TO_WHITE("Dip to White", TransitionCategory.BLEND, "Über Weiß zum nächsten Bild"),
    WIPE(
        "Wipe", TransitionCategory.MOTION, "Eine Kante schiebt sich über das Bild",
        listOf(TransitionParam("angle", "Richtung", 0f, 315f, 0f, "°", step = 45f), TransitionParam("softness", "Weichheit", 0f, 100f, 15f, "%")),
    ),
    SLIDE(
        "Slide", TransitionCategory.MOTION, "Das neue Bild gleitet herein",
        listOf(TransitionParam("angle", "Richtung", 0f, 315f, 0f, "°", step = 45f), TransitionParam("push", "Schieben", 0f, 1f, 0f, step = 1f)),
    ),
    ZOOM(
        "Zoom", TransitionCategory.MOTION, "Durch das Bild hindurch ins nächste zoomen",
        listOf(TransitionParam("strength", "Stärke", 10f, 300f, 150f, "%")),
    ),
    BLUR(
        "Blur", TransitionCategory.STYLE, "Unscharf aus- und wieder scharf einblenden",
        listOf(TransitionParam("radius", "Unschärfe", 2f, 80f, 30f, "px")),
    ),
    ;

    fun param(key: String): TransitionParam? = params.firstOrNull { it.key == key }

    val defaults: Map<String, Float> get() = params.associate { it.key to it.default }

    /** Wirkt nur am Clip selbst (nie als Schnittübergang). */
    val isEdgeOnly: Boolean get() = edge != null
}

@Serializable
enum class TransitionEdge { IN, OUT }

@Serializable
data class Transition(
    val type: TransitionType,
    val durationUs: Long = DEFAULT_DURATION_US,
    val params: Map<String, Float> = type.defaults,
) {
    fun value(key: String): Float = params[key] ?: type.param(key)?.default ?: 0f

    companion object {
        const val DEFAULT_DURATION_US = 1_000_000L
        const val MAX_DURATION_US = 10_000_000L
    }
}

/** Wo ein Übergang gespeichert ist: Clip und Kante. */
@Serializable
data class TransitionRef(val clipId: String, val edge: TransitionEdge)

/** Art eines aufgelösten Übergangs. */
enum class TransitionKind {
    /** Schnitt zwischen zwei Clips derselben Spur, mittig auf dem Schnitt. */
    CUT,

    /** Am Clipanfang: aus den Ebenen darunter (bzw. Schwarz) in den Clip. */
    IN,

    /** Am Clipende: aus dem Clip in die Ebenen darunter (bzw. Schwarz). */
    OUT,
}

/** Übergang mit seiner tatsächlichen Lage in der Timeline (nach Begrenzung auf die Cliplängen). */
data class ResolvedTransition(
    val ref: TransitionRef,
    val trackId: String,
    val kind: TransitionKind,
    val transition: Transition,
    val from: Clip?,
    val to: Clip?,
    val startUs: Long,
    val endUs: Long,
) {
    val durationUs: Long get() = endUs - startUs

    fun progressAt(positionUs: Long): Float =
        if (durationUs <= 0) 1f else ((positionUs - startUs).toDouble() / durationUs).toFloat().coerceIn(0f, 1f)

    fun contains(positionUs: Long) = positionUs in startUs until endUs
}

/** Was auf einer Videospur zu einem Zeitpunkt gezeichnet wird. */
sealed interface LayerPlan {
    val trackId: String

    /** Ein Clip ohne Übergang. [sourceUs] = Zeit in der Quelle. */
    data class Single(override val trackId: String, val clip: Clip, val sourceUs: Long) : LayerPlan

    /**
     * Übergang: [from]/[to] mit ihren Quellzeiten (bei einem Schnittübergang auch über die Clipgrenze
     * hinaus – „Handles“); null = Ebenen darunter (durchsichtig). [fromBlack]/[toBlack] für Fade.
     */
    data class Blend(
        override val trackId: String,
        val resolved: ResolvedTransition,
        val progress: Float,
        val from: Clip?,
        val fromSourceUs: Long,
        val to: Clip?,
        val toSourceUs: Long,
        val fromBlack: Boolean,
        val toBlack: Boolean,
    ) : LayerPlan
}

object TransitionLayout {
    /** Zwei Clips gelten als aneinander, wenn zwischen ihnen höchstens 1 ms liegt. */
    const val ADJACENT_TOLERANCE_US = 1_000L
    const val MIN_DURATION_US = 1_000L

    fun isVisualTrack(track: Track) = track.type == TrackType.VIDEO

    private fun sorted(track: Track) = track.clips.sortedBy { it.startUs }

    fun previousAdjacent(track: Track, clip: Clip): Clip? =
        sorted(track).lastOrNull { it.id != clip.id && abs(it.endUs - clip.startUs) <= ADJACENT_TOLERANCE_US && it.startUs < clip.startUs }

    fun nextAdjacent(track: Track, clip: Clip): Clip? =
        sorted(track).firstOrNull { it.id != clip.id && abs(it.startUs - clip.endUs) <= ADJACENT_TOLERANCE_US && it.startUs > clip.startUs }

    /** Ein Schnittübergang zwischen A und B (B.transitionIn, sonst A.transitionOut), ohne Fades. */
    private fun cutTransition(a: Clip, b: Clip): Pair<Transition, TransitionRef>? {
        b.transitionIn?.takeIf { !it.type.isEdgeOnly }?.let { return it to TransitionRef(b.id, TransitionEdge.IN) }
        a.transitionOut?.takeIf { !it.type.isEdgeOnly }?.let { return it to TransitionRef(a.id, TransitionEdge.OUT) }
        return null
    }

    /**
     * Alle Übergänge einer Videospur mit Lage und Länge. Längen werden so begrenzt, dass sich
     * Übergänge eines Clips nicht überschneiden und nie über den Clip hinausgehen.
     */
    fun resolve(track: Track): List<ResolvedTransition> {
        if (!isVisualTrack(track)) return emptyList()
        synchronized(resolveCache) {
            for (entry in resolveCache) if (entry != null && entry.first === track) return entry.second
        }
        val result = compute(track)
        synchronized(resolveCache) {
            resolveCache[resolveNext] = track to result
            resolveNext = (resolveNext + 1) % resolveCache.size
        }
        return result
    }

    /**
     * Spuren sind unveränderlich: dieselbe Instanz ergibt dieselben Übergänge. Vorschau, Export und
     * Timeline-Zeichnung fragen in jedem Bild nach – der kleine Cache (nach Identität) erspart das
     * Neuberechnen über Hunderte Clips.
     */
    private val resolveCache = arrayOfNulls<Pair<Track, List<ResolvedTransition>>>(24)
    private var resolveNext = 0

    private fun compute(track: Track): List<ResolvedTransition> {
        val clips = sorted(track)
        val result = ArrayList<ResolvedTransition>()
        // Für jeden Clip: verbrauchte Zeit am Anfang/Ende (damit nichts überlappt)
        val usedStart = HashMap<String, Long>()
        val usedEnd = HashMap<String, Long>()
        // 1. Schnittübergänge (mittig, je Hälfte höchstens die halbe Cliplänge)
        for (i in 0 until clips.size - 1) {
            val a = clips[i]
            val b = clips[i + 1]
            if (abs(b.startUs - a.endUs) > ADJACENT_TOLERANCE_US) continue
            val (transition, ref) = cutTransition(a, b) ?: continue
            val half = min(transition.durationUs / 2, min(a.durationUs, b.durationUs) / 2)
            if (half <= 0) continue
            val cut = b.startUs
            result += ResolvedTransition(ref, track.id, TransitionKind.CUT, transition, a, b, cut - half, cut + half)
            usedEnd[a.id] = half
            usedStart[b.id] = half
        }
        // 2. Randübergänge (Fades immer; andere, wo kein Nachbar mit Schnittübergang ist)
        for ((i, clip) in clips.withIndex()) {
            // Nachbarn direkt aus der sortierten Liste (Clips einer Spur überlappen nicht) – linear statt quadratisch
            val prev = clips.getOrNull(i - 1)?.takeIf { abs(it.endUs - clip.startUs) <= ADJACENT_TOLERANCE_US && it.startUs < clip.startUs }
            val next = clips.getOrNull(i + 1)?.takeIf { abs(it.startUs - clip.endUs) <= ADJACENT_TOLERANCE_US && it.startUs > clip.startUs }
            clip.transitionIn?.let { t ->
                val isCut = !t.type.isEdgeOnly && prev != null
                if (isCut) return@let
                if (t.type.edge == TransitionEdge.OUT) return@let
                val available = clip.durationUs - (usedEnd[clip.id] ?: 0L)
                val d = min(t.durationUs, max(0L, available))
                if (d >= MIN_DURATION_US) {
                    result += ResolvedTransition(TransitionRef(clip.id, TransitionEdge.IN), track.id, TransitionKind.IN, t, null, clip, clip.startUs, clip.startUs + d)
                    usedStart[clip.id] = d
                }
            }
            clip.transitionOut?.let { t ->
                val isCut = !t.type.isEdgeOnly && next != null
                if (isCut) return@let
                if (t.type.edge == TransitionEdge.IN) return@let
                val available = clip.durationUs - (usedStart[clip.id] ?: 0L)
                val d = min(t.durationUs, max(0L, available))
                if (d >= MIN_DURATION_US) {
                    result += ResolvedTransition(TransitionRef(clip.id, TransitionEdge.OUT), track.id, TransitionKind.OUT, t, clip, null, clip.endUs - d, clip.endUs)
                }
            }
        }
        return result.sortedBy { it.startUs }
    }

    fun resolveAll(timeline: Timeline): List<ResolvedTransition> = timeline.tracks.flatMap { resolve(it) }

    fun find(timeline: Timeline, ref: TransitionRef): ResolvedTransition? = resolveAll(timeline).firstOrNull { it.ref == ref }

    private fun sourceAt(clip: Clip, positionUs: Long) = max(0L, clip.sourceInUs + clip.sourceOffset(positionUs - clip.startUs))

    /**
     * Was auf jeder sichtbaren Videospur bei [positionUs] zu zeichnen ist – unterste Spur zuerst.
     * Dieselbe Funktion bestimmt Vorschau und (späteren) Export, Bild für Bild.
     */
    fun layersAt(timeline: Timeline, positionUs: Long): List<LayerPlan> {
        val result = ArrayList<LayerPlan>()
        for (track in timeline.tracks.asReversed()) {
            if (track.type != TrackType.VIDEO || !track.isVisible) continue
            val active = resolve(track).filter { it.contains(positionUs) }
            val blend = active.firstOrNull()
            if (blend != null) {
                val p = blend.progressAt(positionUs)
                val type = blend.transition.type
                result += LayerPlan.Blend(
                    trackId = track.id,
                    resolved = blend,
                    progress = p,
                    from = blend.from,
                    fromSourceUs = blend.from?.let { sourceAt(it, positionUs) } ?: 0L,
                    to = blend.to,
                    toSourceUs = blend.to?.let { sourceAt(it, positionUs) } ?: 0L,
                    fromBlack = type == TransitionType.FADE_IN,
                    toBlack = type == TransitionType.FADE_OUT,
                )
                continue
            }
            val clip = track.clipAt(positionUs) ?: continue
            result += LayerPlan.Single(track.id, clip, sourceAt(clip, positionUs))
        }
        return result
    }
}

/** Bearbeitungen der Übergänge. Ergebnis: neue Timeline und wo der Übergang jetzt liegt. */
object TransitionEdits {
    data class Result(val timeline: Timeline, val ref: TransitionRef)

    private fun trackOf(t: Timeline, clipId: String) = t.trackOf(clipId)?.takeIf { it.type == TrackType.VIDEO }

    private fun updateClip(t: Timeline, clipId: String, transform: (Clip) -> Clip): Timeline =
        t.copy(tracks = t.tracks.map { track -> if (track.clips.none { it.id == clipId }) track else track.copy(clips = track.clips.map { if (it.id == clipId) transform(it) else it }) })

    /**
     * Längste mögliche Dauer an dieser Stelle: Schnitt = doppelte kürzere Clip-Hälfte, Rand = Cliplänge
     * abzüglich eines Übergangs am anderen Ende.
     */
    fun maxDurationUs(t: Timeline, ref: TransitionRef, type: TransitionType): Long {
        val track = trackOf(t, ref.clipId) ?: return 0L
        val clip = track.clips.first { it.id == ref.clipId }
        val neighbour = when (ref.edge) {
            TransitionEdge.IN -> TransitionLayout.previousAdjacent(track, clip)
            TransitionEdge.OUT -> TransitionLayout.nextAdjacent(track, clip)
        }
        if (!type.isEdgeOnly && neighbour != null) return min(Transition.MAX_DURATION_US, min(clip.durationUs, neighbour.durationUs))
        val other = TransitionLayout.resolve(track).firstOrNull { r ->
            r.ref != ref && (r.from?.id == clip.id || r.to?.id == clip.id)
        }
        val otherUse = other?.let { r -> if (r.kind == TransitionKind.CUT) r.durationUs / 2 else r.durationUs } ?: 0L
        return min(Transition.MAX_DURATION_US, max(0L, clip.durationUs - otherUse))
    }

    /** Kanonischer Ort: Schnittübergänge liegen am Anfang des folgenden Clips. */
    fun canonical(t: Timeline, clipId: String, edge: TransitionEdge, type: TransitionType): TransitionRef? {
        val track = trackOf(t, clipId) ?: return null
        val clip = track.clips.first { it.id == clipId }
        if (type.edge != null && type.edge != edge) return null
        if (edge == TransitionEdge.OUT && !type.isEdgeOnly) {
            TransitionLayout.nextAdjacent(track, clip)?.let { return TransitionRef(it.id, TransitionEdge.IN) }
        }
        return TransitionRef(clipId, edge)
    }

    fun get(t: Timeline, ref: TransitionRef): Transition? = t.findClip(ref.clipId)?.let { if (ref.edge == TransitionEdge.IN) it.transitionIn else it.transitionOut }

    private fun store(t: Timeline, ref: TransitionRef, transition: Transition?): Timeline =
        updateClip(t, ref.clipId) { if (ref.edge == TransitionEdge.IN) it.copy(transitionIn = transition) else it.copy(transitionOut = transition) }

    /** Übergang setzen oder Art wechseln (Dauer und passende Einstellungen bleiben). */
    fun set(t: Timeline, clipId: String, edge: TransitionEdge, type: TransitionType, durationUs: Long? = null): Result? {
        val track = trackOf(t, clipId) ?: return null
        if (track.isLocked) return null
        val ref = canonical(t, clipId, edge, type) ?: return null
        var timeline = t
        // Doppelte Belegung am Schnitt vermeiden: der vorherige Clip verliert seinen Endübergang
        if (ref.edge == TransitionEdge.IN && !type.isEdgeOnly) {
            val target = track.clips.first { it.id == ref.clipId }
            TransitionLayout.previousAdjacent(track, target)?.let { prev ->
                if (prev.transitionOut?.type?.isEdgeOnly == false) timeline = store(timeline, TransitionRef(prev.id, TransitionEdge.OUT), null)
            }
        }
        val existing = get(timeline, ref)
        val wanted = durationUs ?: existing?.durationUs ?: Transition.DEFAULT_DURATION_US
        val params = type.defaults + (existing?.params.orEmpty().filterKeys { key -> type.param(key) != null })
        val clamped = wanted.coerceIn(TransitionLayout.MIN_DURATION_US, max(TransitionLayout.MIN_DURATION_US, maxDurationUs(timeline, ref, type)))
        timeline = store(timeline, ref, Transition(type, clamped, params))
        return Result(timeline, ref)
    }

    fun setDuration(t: Timeline, ref: TransitionRef, durationUs: Long): Timeline? {
        val transition = get(t, ref) ?: return null
        if (t.trackOf(ref.clipId)?.isLocked == true) return null
        val max = maxDurationUs(t, ref, transition.type)
        val d = durationUs.coerceIn(TransitionLayout.MIN_DURATION_US, max(TransitionLayout.MIN_DURATION_US, max))
        return if (d == transition.durationUs) null else store(t, ref, transition.copy(durationUs = d))
    }

    fun setParam(t: Timeline, ref: TransitionRef, key: String, value: Float): Timeline? {
        val transition = get(t, ref) ?: return null
        val spec = transition.type.param(key) ?: return null
        var v = value.coerceIn(spec.min, spec.max)
        if (spec.step > 0f) v = Math.round(v / spec.step) * spec.step
        if (t.trackOf(ref.clipId)?.isLocked == true) return null
        return store(t, ref, transition.copy(params = transition.params + (key to v)))
    }

    fun remove(t: Timeline, ref: TransitionRef): Timeline? {
        if (get(t, ref) == null) return null
        if (t.trackOf(ref.clipId)?.isLocked == true) return null
        return store(t, ref, null)
    }

    /** Denselben Übergang an alle Schnitte der Spur setzen. */
    fun applyToAllCuts(t: Timeline, trackId: String, transition: Transition): Timeline? {
        val track = t.track(trackId)?.takeIf { it.type == TrackType.VIDEO && !it.isLocked } ?: return null
        if (transition.type.isEdgeOnly) return null
        var timeline = t
        val clips = track.clips.sortedBy { it.startUs }
        for (i in 1 until clips.size) {
            if (abs(clips[i].startUs - clips[i - 1].endUs) > TransitionLayout.ADJACENT_TOLERANCE_US) continue
            val result = set(timeline, clips[i].id, TransitionEdge.IN, transition.type, transition.durationUs) ?: continue
            timeline = result.timeline
            transition.params.forEach { (k, v) -> setParam(timeline, result.ref, k, v)?.let { timeline = it } }
        }
        return if (timeline == t) null else timeline
    }
}
