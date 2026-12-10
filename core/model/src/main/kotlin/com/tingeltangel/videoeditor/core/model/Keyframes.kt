package com.tingeltangel.videoeditor.core.model

import kotlinx.serialization.Serializable
import kotlin.math.abs

/**
 * Keyframe-Animation von Clip-Eigenschaften.
 *
 * Jede animierbare Eigenschaft eines Clips hat eine eigene, nach Zeit sortierte Liste von
 * [Keyframe]s ([Clip.keyframes], Schlüssel = [AnimTarget.key]). Keyframes sind an der
 * **Quellzeit** verankert – Trimmen, Teilen und Verschieben des Clips verschieben die Animation
 * nicht gegenüber dem Bild bzw. Ton (wie die Lautstärke-Keyframes zuvor).
 *
 * Ausgewertet wird an genau einer Stelle ([Clip.valueAt], [Clip.lookAt], [Clip.envelopeDbAt]);
 * Vorschau, Offline-Rendering (Export) und Audiomix nutzen dieselben Funktionen und sehen bzw.
 * hören daher dasselbe.
 *
 * Werte außerhalb der Keyframes werden gehalten: vor dem ersten Keyframe gilt sein Wert, nach dem
 * letzten ebenso. Die Kurve eines Abschnitts bestimmt der Keyframe am **Anfang** des Abschnitts
 * ([Keyframe.easing]).
 */

/** Verlauf zwischen zwei Keyframes. */
@Serializable
enum class Easing(val label: String, val description: String) {
    LINEAR("Linear", "Gleichmäßige Änderung"),
    EASE_IN("Ease In", "Langsamer Start, dann schneller"),
    EASE_OUT("Ease Out", "Schneller Start, sanftes Ende"),
    EASE_IN_OUT("Ease In/Out", "Sanfter Start und sanftes Ende"),
    ;

    /** Fortschritt 0…1 → gewichteter Fortschritt 0…1 (kubisch). */
    fun apply(t: Float): Float {
        val x = if (t <= 0f) 0f else if (t >= 1f) 1f else t
        return when (this) {
            LINEAR -> x
            EASE_IN -> x * x * x
            EASE_OUT -> {
                val u = 1f - x
                1f - u * u * u
            }
            EASE_IN_OUT -> if (x < 0.5f) {
                4f * x * x * x
            } else {
                val u = -2f * x + 2f
                1f - u * u * u / 2f
            }
        }
    }
}

/**
 * Ein Keyframe. [sourceUs] = Zeit in der Quelldatei, [value] = Wert (bei der Position: X),
 * [valueY] = zweiter Wert (nur Position: Y), [easing] = Verlauf zum nächsten Keyframe.
 * Werte in Modell-Einheiten (Skalierung 1 = 100 %, Deckkraft 0…1, Position als Anteil der
 * Bildbreite/-höhe, Rotation in Grad, Lautstärke in dB, Effektintensität 0…1).
 */
@Serializable
data class Keyframe(
    val sourceUs: Long,
    val value: Float,
    val valueY: Float = 0f,
    val easing: Easing = Easing.LINEAR,
    /** Nur Maskenform: Lage aller Kontrollpunkte (x, y abwechselnd, lokales Maskenfeld). */
    val points: List<Float>? = null,
)

/** Animierbare Eigenschaften. [displayFactor] rechnet Modellwert → Anzeigewert (z. B. 1 → 100 %). */
enum class AnimProperty(
    val key: String,
    val label: String,
    val unit: String,
    val min: Float,
    val max: Float,
    val default: Float,
    val displayFactor: Float,
    val isAudio: Boolean = false,
    val isTwoDimensional: Boolean = false,
    /** Eigenschaft einer Maske ([AnimTarget.maskId]). */
    val isMask: Boolean = false,
) {
    POSITION("position", "Position", "%", -1f, 1f, 0f, 100f, isTwoDimensional = true),
    SCALE("scale", "Skalierung", "%", ClipTransform.MIN_SCALE, ClipTransform.MAX_SCALE, 1f, 100f),
    ROTATION("rotation", "Rotation", "°", -360f, 360f, 0f, 1f),
    OPACITY("opacity", "Transparenz", "%", 0f, 1f, 1f, 100f),
    EFFECT("fx", "Effektintensität", "%", 0f, 1f, 1f, 100f),
    VOLUME("volume", "Lautstärke", "dB", AudioMath.MIN_DB, AudioMath.MAX_CLIP_DB, 0f, 1f, isAudio = true),
    MASK_POSITION("pos", "Position", "%", -ClipMask.MAX_CENTER, ClipMask.MAX_CENTER, 0f, 100f, isTwoDimensional = true, isMask = true),
    MASK_SIZE("size", "Größe", "%", ClipMask.MIN_SIZE, ClipMask.MAX_SIZE, 0.5f, 100f, isTwoDimensional = true, isMask = true),
    MASK_ROTATION("rot", "Drehung", "°", -360f, 360f, 0f, 1f, isMask = true),
    MASK_FEATHER("feather", "Weiche Kante", "%", 0f, ClipMask.MAX_FEATHER, 0f, 200f, isMask = true),
    /** Form (Lage der Kontrollpunkte) – Werte stehen in [Keyframe.points]. */
    MASK_SHAPE("shape", "Form", "", 0f, 1f, 0f, 1f, isMask = true),
    ;

    fun clamp(value: Float): Float = value.coerceIn(min, max)

    companion object {
        fun of(key: String): AnimProperty? = entries.firstOrNull { it.key == key && !it.isMask }

        fun ofMask(key: String): AnimProperty? = entries.firstOrNull { it.key == key && it.isMask }
    }
}

/**
 * Was animiert wird: eine Eigenschaft, bei [AnimProperty.EFFECT] zusätzlich welcher Videoeffekt,
 * bei Masken-Eigenschaften welche Maske ([maskId]).
 */
data class AnimTarget(val property: AnimProperty, val effectId: String? = null, val maskId: String? = null) {
    val key: String
        get() = when {
            property == AnimProperty.EFFECT -> "$EFFECT_PREFIX$effectId"
            property.isMask -> "$MASK_PREFIX$maskId:${property.key}"
            else -> property.key
        }

    companion object {
        const val EFFECT_PREFIX = "fx:"
        const val MASK_PREFIX = "mask:"

        fun of(key: String): AnimTarget? = when {
            key.startsWith(EFFECT_PREFIX) -> AnimTarget(AnimProperty.EFFECT, key.removePrefix(EFFECT_PREFIX))
            key.startsWith(MASK_PREFIX) -> {
                val rest = key.removePrefix(MASK_PREFIX)
                val cut = rest.lastIndexOf(':')
                if (cut <= 0) null else AnimProperty.ofMask(rest.substring(cut + 1))?.let { AnimTarget(it, maskId = rest.substring(0, cut)) }
            }
            else -> AnimProperty.of(key)?.takeIf { it != AnimProperty.EFFECT }?.let { AnimTarget(it) }
        }

        fun mask(property: AnimProperty, maskId: String) = AnimTarget(property, maskId = maskId)

        val POSITION = AnimTarget(AnimProperty.POSITION)
        val SCALE = AnimTarget(AnimProperty.SCALE)
        val ROTATION = AnimTarget(AnimProperty.ROTATION)
        val OPACITY = AnimTarget(AnimProperty.OPACITY)
        val VOLUME = AnimTarget(AnimProperty.VOLUME)
        fun effect(effectId: String) = AnimTarget(AnimProperty.EFFECT, effectId)
    }
}

/** Interpolation über eine sortierte Keyframe-Liste – ohne Speicheranforderung (Audio-Thread). */
object KeyframeMath {
    /** Index des letzten Keyframes mit sourceUs ≤ [sourceUs] (−1, wenn keiner). */
    fun indexBefore(keys: List<Keyframe>, sourceUs: Long): Int {
        var lo = 0
        var hi = keys.size - 1
        var result = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (keys[mid].sourceUs <= sourceUs) {
                result = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return result
    }

    /** Wert an [sourceUs]; [y] wählt den zweiten Wert (Position Y). Leere Liste → [fallback]. */
    fun sample(keys: List<Keyframe>, sourceUs: Long, fallback: Float, y: Boolean = false): Float {
        if (keys.isEmpty()) return fallback
        val first = keys[0]
        if (sourceUs <= first.sourceUs) return if (y) first.valueY else first.value
        val last = keys[keys.size - 1]
        if (sourceUs >= last.sourceUs) return if (y) last.valueY else last.value
        val i = indexBefore(keys, sourceUs)
        val a = keys[i]
        val b = keys[i + 1]
        val span = (b.sourceUs - a.sourceUs).coerceAtLeast(1L)
        val t = a.easing.apply((sourceUs - a.sourceUs).toFloat() / span)
        val va = if (y) a.valueY else a.value
        val vb = if (y) b.valueY else b.value
        return va + (vb - va) * t
    }

    /**
     * Form-Keyframes: Punktlage an [sourceUs], Punkt für Punkt interpoliert. Haben zwei Keyframes
     * unterschiedlich viele Punkte, gilt bis zum nächsten Keyframe der vorherige.
     */
    fun samplePoints(keys: List<Keyframe>, sourceUs: Long): List<Float>? {
        if (keys.isEmpty()) return null
        val first = keys[0]
        if (sourceUs <= first.sourceUs) return first.points
        val last = keys[keys.size - 1]
        if (sourceUs >= last.sourceUs) return last.points
        val i = indexBefore(keys, sourceUs)
        val a = keys[i]
        val b = keys[i + 1]
        val pa = a.points ?: return b.points
        val pb = b.points ?: return pa
        if (pa.size != pb.size) return pa
        val span = (b.sourceUs - a.sourceUs).coerceAtLeast(1L)
        val t = a.easing.apply((sourceUs - a.sourceUs).toFloat() / span)
        return List(pa.size) { pa[it] + (pb[it] - pa[it]) * t }
    }
}

// region Auswertung am Clip

fun Clip.sourceAt(timelineUs: Long): Long = sourceInUs + sourceOffset(timelineUs - startUs)

fun Clip.timelineAt(sourceUs: Long): Long = startUs + timelineOffset(sourceUs - sourceInUs)

fun Clip.keys(target: AnimTarget): List<Keyframe> = keyframes[target.key].orEmpty()

fun Clip.isAnimated(target: AnimTarget): Boolean = !keyframes[target.key].isNullOrEmpty()

/** true, wenn irgendeine Bild-Eigenschaft animiert ist. */
val Clip.hasVisualAnimation: Boolean get() = keyframes.any { (key, keys) -> keys.isNotEmpty() && key != AnimProperty.VOLUME.key }

/** Wert ohne Animation (aus Transformation bzw. Standardwert). */
fun Clip.staticValue(target: AnimTarget, y: Boolean = false): Float {
    val t = look.transform
    if (target.property.isMask) return look.masks.firstOrNull { it.id == target.maskId }?.staticValue(target.property, y) ?: target.property.default
    return when (target.property) {
        AnimProperty.POSITION -> if (y) t.positionY else t.positionX
        AnimProperty.SCALE -> t.scale
        AnimProperty.ROTATION -> t.rotation
        AnimProperty.OPACITY -> t.opacity
        else -> target.property.default
    }
}

/** Wert der Eigenschaft an der Quellzeit (animiert oder statisch). */
fun Clip.valueAt(target: AnimTarget, sourceUs: Long, y: Boolean = false): Float {
    val keys = keyframes[target.key]
    return if (keys.isNullOrEmpty()) staticValue(target, y) else KeyframeMath.sample(keys, sourceUs, staticValue(target, y), y)
}

/**
 * Bildeinstellungen an der Quellzeit [sourceUs] – Transformation und Effektintensitäten
 * ausgewertet. Ohne Bild-Animation ist das Ergebnis [Clip.look] selbst (gleiche Instanz).
 */
fun Clip.lookAt(sourceUs: Long): ClipLook {
    if (!hasVisualAnimation) return look
    val base = look.transform
    fun v(target: AnimTarget, y: Boolean = false) = valueAt(target, sourceUs, y)
    val transform = ClipTransform(
        opacity = v(AnimTarget.OPACITY).coerceIn(0f, 1f),
        rotation = v(AnimTarget.ROTATION),
        scale = v(AnimTarget.SCALE).coerceIn(ClipTransform.MIN_SCALE, ClipTransform.MAX_SCALE),
        positionX = if (isAnimated(AnimTarget.POSITION)) v(AnimTarget.POSITION) else base.positionX,
        positionY = if (isAnimated(AnimTarget.POSITION)) v(AnimTarget.POSITION, y = true) else base.positionY,
    )
    val effects = look.effects.map { effect ->
        val target = AnimTarget.effect(effect.id)
        if (isAnimated(target)) effect.withIntensity(v(target)) else effect
    }
    return look.copy(transform = transform, effects = effects, masks = if (look.masks.isEmpty()) look.masks else masksAt(sourceUs))
}

fun Clip.lookAtTimeline(timelineUs: Long): ClipLook = lookAt(sourceAt(timelineUs))

/** Lautstärke-Hüllkurve in dB an der Timeline-Position (0 dB ohne Keyframes). */
fun Clip.envelopeDbAt(timelineUs: Long): Float {
    val keys = keyframes[AnimProperty.VOLUME.key]
    if (keys.isNullOrEmpty()) return 0f
    return KeyframeMath.sample(keys, sourceAt(timelineUs), 0f)
}

/** Effekt mit skalierter Hauptstärke (0 = aus, 1 = wie eingestellt). */
fun VideoEffect.withIntensity(intensity: Float): VideoEffect {
    val key = type.intensityKey
    val spec = type.param(key) ?: return this
    val scaled = (value(key) * intensity.coerceIn(0f, 1f)).coerceIn(spec.min, spec.max)
    return copy(params = params + (key to scaled))
}

// endregion

/** Ein Keyframe einer Eigenschaft eines Clips – für Auswahl und Bearbeitung. */
data class KeyframeRef(val clipId: String, val targetKey: String, val sourceUs: Long)

/** Kopierte Keyframes: Abstände relativ zum frühesten kopierten Keyframe. */
data class KeyframeClipboard(val entries: List<Entry>) {
    data class Entry(
        val property: AnimProperty,
        /** Quelle eines Effekt-Keyframes: Effekt-ID und Typ, um beim Einfügen zuzuordnen. */
        val effectId: String?,
        val effectType: VideoEffectType?,
        val offsetUs: Long,
        val keyframe: Keyframe,
        /** Quelle eines Masken-Keyframes. */
        val maskId: String? = null,
    )

    val isEmpty: Boolean get() = entries.isEmpty()
}

/**
 * Keyframes setzen, verschieben, löschen, kopieren und einfügen – rein funktional wie
 * [ClipEdits]. Gesperrte Spuren bleiben unverändert (Ergebnis null).
 */
object KeyframeEdits {
    const val MAX_KEYS = 600

    /** Eigenschaften, die an diesem Clip animiert werden können. */
    fun targets(clip: Clip): List<AnimTarget> = when (clip.type) {
        MediaType.VIDEO, MediaType.IMAGE ->
            listOf(AnimTarget.POSITION, AnimTarget.SCALE, AnimTarget.ROTATION, AnimTarget.OPACITY) +
                clip.look.effects.map { AnimTarget.effect(it.id) } +
                clip.look.masks.flatMap { mask -> MASK_PROPERTIES.filter { it != AnimProperty.MASK_SHAPE || !mask.shape.isFreehand }.map { AnimTarget.mask(it, mask.id) } }
        MediaType.AUDIO -> listOf(AnimTarget.VOLUME)
        MediaType.TEXT -> if (clip.text?.useGlobalStyle == true) emptyList() else listOf(AnimTarget.POSITION, AnimTarget.SCALE, AnimTarget.ROTATION, AnimTarget.OPACITY)
    }

    fun supports(clip: Clip, target: AnimTarget): Boolean = targets(clip).contains(target)

    /** Keyframe an der Timeline-Position (± [toleranceUs]) oder null. */
    fun keyAt(clip: Clip, target: AnimTarget, timelineUs: Long, toleranceUs: Long): Keyframe? {
        val source = clip.sourceAt(timelineUs)
        return clip.keys(target).filter { abs(it.sourceUs - source) <= toleranceUs }.minByOrNull { abs(it.sourceUs - source) }
    }

    /** Timeline-Positionen der Keyframes, die innerhalb des Clips liegen. */
    fun positions(clip: Clip, target: AnimTarget? = null): List<Long> {
        val lists = if (target != null) listOf(clip.keys(target)) else clip.keyframes.values
        return lists.flatten().map { clip.timelineAt(it.sourceUs) }.filter { it in clip.startUs..clip.endUs }.distinct().sorted()
    }

    /**
     * Keyframe setzen oder ändern: liegt innerhalb von [toleranceUs] schon einer, bekommt er den
     * neuen Wert (Zeit und – ohne [easing] – Verlauf bleiben).
     */
    fun setKey(
        timeline: Timeline,
        clipId: String,
        target: AnimTarget,
        sourceUs: Long,
        value: Float,
        valueY: Float = 0f,
        easing: Easing? = null,
        toleranceUs: Long = 0L,
        points: List<Float>? = null,
    ): Timeline? = update(timeline, clipId) { clip ->
        if (!supports(clip, target)) return@update clip
        val p = target.property
        // Der zweite Wert gilt nur für zweidimensionale Eigenschaften (Position, Maskengröße)
        val y = if (p.isTwoDimensional) p.clamp(valueY) else 0f
        // Form-Keyframes tragen die Punktlage; ohne Angabe die aktuelle Form
        val shape = if (p == AnimProperty.MASK_SHAPE) {
            points ?: clip.look.masks.firstOrNull { it.id == target.maskId }?.let { clip.maskAt(it, sourceUs).points.flat() } ?: return@update clip
        } else null
        val keys = clip.keys(target)
        val existing = keys.filter { abs(it.sourceUs - sourceUs) <= toleranceUs }.minByOrNull { abs(it.sourceUs - sourceUs) }
        val list = if (existing != null) {
            keys.map { if (it === existing) it.copy(value = p.clamp(value), valueY = y, easing = easing ?: it.easing, points = shape) else it }
        } else {
            if (keys.size >= MAX_KEYS) return@update clip
            // Ein neuer Keyframe übernimmt den Verlauf des Abschnitts, in den er fällt.
            val inherited = keys.getOrNull(KeyframeMath.indexBefore(keys, sourceUs))?.easing ?: Easing.LINEAR
            (keys + Keyframe(sourceUs, p.clamp(value), y, easing ?: inherited, shape)).sortedBy { it.sourceUs }
        }
        clip.withKeys(target, list)
    }

    /**
     * Keyframe an der Timeline-Position mit dem aktuellen Wert setzen (macht die Eigenschaft an
     * dieser Stelle zum Keyframe, ohne das Bild zu verändern).
     */
    fun addAt(timeline: Timeline, clipId: String, target: AnimTarget, timelineUs: Long, toleranceUs: Long = 0L): Timeline? {
        val clip = timeline.findClip(clipId) ?: return null
        if (timelineUs < clip.startUs || timelineUs > clip.endUs) return null
        val source = clip.sourceAt(timelineUs)
        val y = if (target.property.isTwoDimensional) clip.currentValue(target, source, y = true) else 0f
        return setKey(timeline, clipId, target, source, clip.currentValue(target, source, false), y, toleranceUs = toleranceUs)
    }

    /** Wert einer Eigenschaft an der Quellzeit – bei Masken die ausgewertete Maske. */
    private fun Clip.currentValue(target: AnimTarget, sourceUs: Long, y: Boolean): Float {
        if (!target.property.isMask) return valueAt(target, sourceUs, y)
        val mask = look.masks.firstOrNull { it.id == target.maskId } ?: return target.property.default
        return maskAt(mask, sourceUs).staticValue(target.property, y)
    }

    fun remove(timeline: Timeline, clipId: String, target: AnimTarget, sourceUs: Set<Long>): Timeline? =
        update(timeline, clipId) { clip -> clip.withKeys(target, clip.keys(target).filterNot { it.sourceUs in sourceUs }) }

    fun removeAll(timeline: Timeline, clipId: String, target: AnimTarget): Timeline? =
        update(timeline, clipId) { it.withKeys(target, emptyList()) }

    /** Mehrere Keyframes (auch verschiedener Eigenschaften und Clips) löschen. */
    fun removeRefs(timeline: Timeline, refs: Collection<KeyframeRef>): Timeline? {
        var t = timeline
        var changed = false
        for ((clipId, byClip) in refs.groupBy { it.clipId }) {
            for ((key, byTarget) in byClip.groupBy { it.targetKey }) {
                val target = AnimTarget.of(key) ?: continue
                remove(t, clipId, target, byTarget.mapTo(mutableSetOf()) { it.sourceUs })?.let { t = it; changed = true }
            }
        }
        return if (changed) t else null
    }

    data class MoveResult(val timeline: Timeline, val moved: Set<KeyframeRef>, val appliedDeltaUs: Long)

    /**
     * Ausgewählte Keyframes um [deltaUs] verschieben. Alle bleiben im sichtbaren Bereich ihres
     * Clips (die Verschiebung wird für alle gleich begrenzt). Ein nicht ausgewählter Keyframe, auf
     * dem ein verschobener landet (± [toleranceUs]), wird ersetzt.
     */
    fun move(timeline: Timeline, refs: Set<KeyframeRef>, deltaUs: Long, toleranceUs: Long = 0L): MoveResult? {
        if (refs.isEmpty()) return null
        var lo = Long.MIN_VALUE
        var hi = Long.MAX_VALUE
        for (ref in refs) {
            val clip = timeline.findClip(ref.clipId) ?: return null
            lo = maxOf(lo, clip.sourceInUs - ref.sourceUs)
            hi = minOf(hi, clip.sourceInUs + clip.durationUs - ref.sourceUs)
        }
        if (lo > hi) return null
        val delta = deltaUs.coerceIn(lo, hi)
        var t = timeline
        val moved = mutableSetOf<KeyframeRef>()
        for ((clipId, byClip) in refs.groupBy { it.clipId }) {
            for ((key, byTarget) in byClip.groupBy { it.targetKey }) {
                val target = AnimTarget.of(key) ?: continue
                val sources = byTarget.mapTo(mutableSetOf()) { it.sourceUs }
                t = update(t, clipId) { clip ->
                    val keys = clip.keys(target)
                    val selected = keys.filter { it.sourceUs in sources }.map { it.copy(sourceUs = it.sourceUs + delta) }
                    val rest = keys.filter { it.sourceUs !in sources }
                        .filterNot { other -> selected.any { abs(it.sourceUs - other.sourceUs) <= toleranceUs } }
                    clip.withKeys(target, (rest + selected).sortedBy { it.sourceUs }.distinctBy { it.sourceUs })
                } ?: t
                sources.forEach { moved += KeyframeRef(clipId, key, it + delta) }
            }
        }
        return MoveResult(t, moved, delta)
    }

    fun setEasing(timeline: Timeline, refs: Collection<KeyframeRef>, easing: Easing): Timeline? =
        mapRefs(timeline, refs) { it.copy(easing = easing) }

    /** Wert eines bestimmten Keyframes ändern. */
    fun setValue(timeline: Timeline, ref: KeyframeRef, value: Float, valueY: Float? = null): Timeline? {
        val property = AnimTarget.of(ref.targetKey)?.property ?: return null
        return mapRefs(timeline, listOf(ref)) { it.copy(value = property.clamp(value), valueY = if (property.isTwoDimensional) valueY?.let(property::clamp) ?: it.valueY else 0f) }
    }

    /** Kopiert die Keyframes [refs]; Abstände bleiben erhalten. */
    fun copy(timeline: Timeline, refs: Collection<KeyframeRef>): KeyframeClipboard {
        val entries = refs.mapNotNull { ref ->
            val clip = timeline.findClip(ref.clipId) ?: return@mapNotNull null
            val target = AnimTarget.of(ref.targetKey) ?: return@mapNotNull null
            val key = clip.keys(target).firstOrNull { it.sourceUs == ref.sourceUs } ?: return@mapNotNull null
            val effect = target.effectId?.let { id -> clip.look.effects.firstOrNull { it.id == id } }
            // Zeit auf der Timeline, damit Keyframes verschiedener Clips zueinander passen
            Triple(clip.timelineAt(key.sourceUs), target, key to effect)
        }
        val origin = entries.minOfOrNull { it.first } ?: return KeyframeClipboard(emptyList())
        return KeyframeClipboard(
            entries.map { (at, target, pair) ->
                KeyframeClipboard.Entry(target.property, target.effectId, pair.second?.type, at - origin, pair.first, target.maskId)
            }.sortedBy { it.offsetUs },
        )
    }

    /**
     * Fügt kopierte Keyframes ab der Timeline-Position [timelineUs] in die Clips [clipIds] ein:
     * Bild-Eigenschaften in den Bildclip, Lautstärke in den Tonclip. Effekt-Keyframes gehen an den
     * gleichen Effekt oder den ersten Effekt desselben Typs. Liefert die eingefügten Keyframes.
     */
    fun paste(timeline: Timeline, clipIds: List<String>, clipboard: KeyframeClipboard, timelineUs: Long, toleranceUs: Long = 0L): Pair<Timeline, Set<KeyframeRef>>? {
        var t = timeline
        val pasted = mutableSetOf<KeyframeRef>()
        for (entry in clipboard.entries) {
            val at = timelineUs + entry.offsetUs
            val clip = clipIds.mapNotNull { t.findClip(it) }.firstOrNull { clip ->
                at >= clip.startUs && at <= clip.endUs && resolveTarget(clip, entry) != null
            } ?: continue
            val target = resolveTarget(clip, entry) ?: continue
            val source = clip.sourceAt(at)
            val k = entry.keyframe
            setKey(t, clip.id, target, source, k.value, k.valueY, k.easing, toleranceUs, k.points)?.let {
                t = it
                val stored = it.findClip(clip.id)?.let { c -> keyAt(c, target, at, toleranceUs) }
                pasted += KeyframeRef(clip.id, target.key, stored?.sourceUs ?: source)
            }
        }
        return if (pasted.isEmpty()) null else t to pasted
    }

    private fun resolveTarget(clip: Clip, entry: KeyframeClipboard.Entry): AnimTarget? {
        if (entry.property.isMask) {
            val masks = clip.look.masks
            val pointCount = entry.keyframe.points?.size?.div(2)
            // Gleiche Maske, sonst die erste passende (bei der Form: gleiche Punktzahl)
            val mask = masks.firstOrNull { it.id == entry.maskId }?.takeIf { pointCount == null || it.points.size == pointCount }
                ?: masks.firstOrNull { pointCount == null || (!it.shape.isFreehand && it.points.size == pointCount) }
                ?: return null
            return AnimTarget.mask(entry.property, mask.id).takeIf { supports(clip, it) }
        }
        if (entry.property != AnimProperty.EFFECT) return AnimTarget(entry.property).takeIf { supports(clip, it) }
        val effects = clip.look.effects
        val effect = effects.firstOrNull { it.id == entry.effectId } ?: effects.firstOrNull { it.type == entry.effectType } ?: return null
        return AnimTarget.effect(effect.id)
    }

    /** Entfernt Keyframes von Effekten, die es nicht mehr gibt, und leere Listen. */
    fun prune(clip: Clip): Clip {
        if (clip.keyframes.isEmpty()) return clip
        val ids = clip.look.effects.mapTo(mutableSetOf()) { it.id }
        val maskIds = clip.look.masks.mapTo(mutableSetOf()) { it.id }
        val kept = clip.keyframes.filter { (key, keys) ->
            keys.isNotEmpty() && (!key.startsWith(AnimTarget.EFFECT_PREFIX) || key.removePrefix(AnimTarget.EFFECT_PREFIX) in ids) &&
                (!key.startsWith(AnimTarget.MASK_PREFIX) || AnimTarget.of(key)?.maskId in maskIds)
        }
        return if (kept.size == clip.keyframes.size) clip else clip.copy(keyframes = kept)
    }

    fun pruneAll(timeline: Timeline): Timeline {
        var changed = false
        val tracks = timeline.tracks.map { track ->
            var trackChanged = false
            val clips = track.clips.map { clip -> prune(clip).also { if (it !== clip) trackChanged = true } }
            if (trackChanged) changed = true
            if (trackChanged) track.copy(clips = clips) else track
        }
        return if (changed) timeline.copy(tracks = tracks) else timeline
    }

    private fun mapRefs(timeline: Timeline, refs: Collection<KeyframeRef>, transform: (Keyframe) -> Keyframe): Timeline? {
        var t = timeline
        var changed = false
        for ((clipId, byClip) in refs.groupBy { it.clipId }) {
            for ((key, byTarget) in byClip.groupBy { it.targetKey }) {
                val target = AnimTarget.of(key) ?: continue
                val sources = byTarget.mapTo(mutableSetOf()) { it.sourceUs }
                update(t, clipId) { clip -> clip.withKeys(target, clip.keys(target).map { if (it.sourceUs in sources) transform(it) else it }) }
                    ?.let { t = it; changed = true }
            }
        }
        return if (changed) t else null
    }

    private fun update(timeline: Timeline, clipId: String, transform: (Clip) -> Clip): Timeline? {
        val track = timeline.trackOf(clipId) ?: return null
        if (track.isLocked) return null
        var changed = false
        val updated = track.copy(
            clips = track.clips.map { clip ->
                if (clip.id != clipId) return@map clip
                val next = transform(clip)
                if (next != clip) changed = true
                next
            },
        )
        return if (changed) timeline.replaceTrack(updated) else null
    }
}

private fun Clip.withKeys(target: AnimTarget, keys: List<Keyframe>): Clip =
    copy(keyframes = if (keys.isEmpty()) keyframes - target.key else keyframes + (target.key to keys))

/** Ältere Projektdateien auf das aktuelle Format bringen. */
object ProjectMigrations {
    fun migrate(project: Project): Project {
        var changed = false
        val tracks = project.timeline.tracks.map { track ->
            if (track.clips.none { it.volumeKeyframes.isNotEmpty() }) return@map track
            changed = true
            track.copy(clips = track.clips.map(::migrateClip))
        }
        return if (changed) project.copy(timeline = project.timeline.copy(tracks = tracks)) else project
    }

    /** Lautstärke-Keyframes (bis 0.9) → allgemeine Keyframes der Eigenschaft „Lautstärke“. */
    fun migrateClip(clip: Clip): Clip {
        if (clip.volumeKeyframes.isEmpty()) return clip
        val keys = clip.volumeKeyframes.sortedBy { it.sourceUs }.distinctBy { it.sourceUs }
            .map { Keyframe(it.sourceUs, AnimProperty.VOLUME.clamp(it.gainDb)) }
        val existing = clip.keyframes[AnimProperty.VOLUME.key].orEmpty()
        return clip.copy(
            volumeKeyframes = emptyList(),
            keyframes = clip.keyframes + (AnimProperty.VOLUME.key to existing.ifEmpty { keys }),
        )
    }
}
