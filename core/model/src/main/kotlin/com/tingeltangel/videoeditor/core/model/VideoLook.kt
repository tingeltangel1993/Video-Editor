package com.tingeltangel.videoeditor.core.model

import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Bildeinstellungen eines Videoclips (Video und Standbild). Alles ist unabhängig je Clip:
 * Farbkorrektur, Farbräder, Kurven, LUT, eine geordnete Liste von Effekten und die Transformation.
 * Neutrale Werte verändern das Bild nicht; die Engine überspringt neutrale Stufen.
 */
@Serializable
data class ClipLook(
    val adjust: ColorAdjustments = ColorAdjustments(),
    val wheels: ColorWheels = ColorWheels(),
    val curves: RgbCurves = RgbCurves(),
    val lut: LutSelection? = null,
    val effects: List<VideoEffect> = emptyList(),
    val transform: ClipTransform = ClipTransform(),
    /** Masken (Alpha) in Listenreihenfolge verrechnet – siehe [ClipMask]. */
    val masks: List<ClipMask> = emptyList(),
) {
    /** true, wenn mindestens eine Maske wirkt. */
    val hasMasks: Boolean get() = masks.any { it.enabled && !it.occluder }

    val isNeutral: Boolean
        get() = adjust.isNeutral && wheels.isNeutral && curves.isNeutral && (lut == null || lut.intensity == 0f) &&
            effects.none { it.isActive } && transform.isNeutral && !hasMasks

    /** Ohne Effekte: nur die Farbstufen (Korrektur, Räder, Kurven, LUT) neutral. */
    val isColorNeutral: Boolean
        get() = adjust.isNeutral && wheels.isNeutral && curves.isNeutral && (lut == null || lut.intensity == 0f)
}

// region Farbkorrektur

/**
 * Regler der Grundkorrektur. Erweiterbar: ein neuer Eintrag hier plus eine Stufe in der
 * Farb-Pipeline der Engine; gespeichert wird als Schlüssel/Wert, alte Projekte bleiben lesbar.
 */
enum class ColorParam(val key: String, val label: String, val min: Float, val max: Float, val default: Float, val unit: String = "") {
    EXPOSURE("exposure", "Belichtung", -4f, 4f, 0f, "EV"),
    BRIGHTNESS("brightness", "Helligkeit", -100f, 100f, 0f),
    CONTRAST("contrast", "Kontrast", -100f, 100f, 0f),
    SATURATION("saturation", "Sättigung", -100f, 100f, 0f),
    TEMPERATURE("temperature", "Farbtemperatur", -100f, 100f, 0f),
    TINT("tint", "Tönung", -100f, 100f, 0f),
    HUE("hue", "Farbton", -180f, 180f, 0f, "°"),
    SHADOWS("shadows", "Schatten", -100f, 100f, 0f),
    HIGHLIGHTS("highlights", "Lichter", -100f, 100f, 0f),
    SHARPNESS("sharpness", "Schärfe", 0f, 100f, 0f),
    VIGNETTE("vignette", "Vignette", -100f, 100f, 0f),
    ;

    companion object {
        fun of(key: String): ColorParam? = entries.firstOrNull { it.key == key }
    }
}

@Serializable
data class ColorAdjustments(val values: Map<String, Float> = emptyMap()) {
    operator fun get(param: ColorParam): Float = values[param.key] ?: param.default

    fun with(param: ColorParam, value: Float): ColorAdjustments {
        val v = value.coerceIn(param.min, param.max)
        return copy(values = if (v == param.default) values - param.key else values + (param.key to v))
    }

    val isNeutral: Boolean get() = ColorParam.entries.all { get(it) == it.default }
}

/**
 * Ein Farbrad: Richtung (Farbton in Grad) und Stärke (0…1) verschieben die Farbe, [luma] die
 * Helligkeit des Bereichs (−1…1).
 */
@Serializable
data class WheelValue(val hue: Float = 0f, val amount: Float = 0f, val luma: Float = 0f) {
    val isNeutral: Boolean get() = amount == 0f && luma == 0f
}

/** Drei Farbräder: Lift (Schatten), Gamma (Mitten), Gain (Lichter). */
@Serializable
data class ColorWheels(
    val lift: WheelValue = WheelValue(),
    val gamma: WheelValue = WheelValue(),
    val gain: WheelValue = WheelValue(),
) {
    val isNeutral: Boolean get() = lift.isNeutral && gamma.isNeutral && gain.isNeutral

    operator fun get(wheel: Wheel): WheelValue = when (wheel) {
        Wheel.LIFT -> lift
        Wheel.GAMMA -> gamma
        Wheel.GAIN -> gain
    }

    fun with(wheel: Wheel, value: WheelValue): ColorWheels {
        val v = WheelValue(((value.hue % 360f) + 360f) % 360f, value.amount.coerceIn(0f, 1f), value.luma.coerceIn(-1f, 1f))
        return when (wheel) {
            Wheel.LIFT -> copy(lift = v)
            Wheel.GAMMA -> copy(gamma = v)
            Wheel.GAIN -> copy(gain = v)
        }
    }
}

enum class Wheel(val label: String, val range: String) { LIFT("Lift", "Schatten"), GAMMA("Gamma", "Mitten"), GAIN("Gain", "Lichter") }

@Serializable
data class CurvePoint(val x: Float, val y: Float)

/**
 * Gradationskurve durch Stützpunkte (x, y ∈ 0…1, x streng steigend), monotone kubische
 * Interpolation (Fritsch-Carlson): keine Überschwinger, glatte Übergänge.
 */
@Serializable
data class Curve(val points: List<CurvePoint> = IDENTITY) {
    val isIdentity: Boolean get() = points.all { abs(it.x - it.y) < 1e-6f }

    fun evaluate(x: Float): Float = CurveMath.evaluate(points, x)

    companion object {
        val IDENTITY = listOf(CurvePoint(0f, 0f), CurvePoint(1f, 1f))
        const val MAX_POINTS = 16
        const val MIN_DISTANCE = 0.02f
    }
}

enum class CurveChannel(val label: String) { MASTER("Y"), RED("R"), GREEN("G"), BLUE("B") }

/** Master-Kurve (alle Kanäle) und je eine Kurve für Rot, Grün, Blau (nach der Master-Kurve). */
@Serializable
data class RgbCurves(
    val master: Curve = Curve(),
    val red: Curve = Curve(),
    val green: Curve = Curve(),
    val blue: Curve = Curve(),
) {
    val isNeutral: Boolean get() = master.isIdentity && red.isIdentity && green.isIdentity && blue.isIdentity

    operator fun get(channel: CurveChannel): Curve = when (channel) {
        CurveChannel.MASTER -> master
        CurveChannel.RED -> red
        CurveChannel.GREEN -> green
        CurveChannel.BLUE -> blue
    }

    fun with(channel: CurveChannel, curve: Curve): RgbCurves = when (channel) {
        CurveChannel.MASTER -> copy(master = curve)
        CurveChannel.RED -> copy(red = curve)
        CurveChannel.GREEN -> copy(green = curve)
        CurveChannel.BLUE -> copy(blue = curve)
    }
}

object CurveMath {
    fun evaluate(points: List<CurvePoint>, x: Float): Float {
        if (points.isEmpty()) return x
        if (points.size == 1) return points[0].y.coerceIn(0f, 1f)
        val px = x.coerceIn(0f, 1f)
        if (px <= points.first().x) return points.first().y.coerceIn(0f, 1f)
        if (px >= points.last().x) return points.last().y.coerceIn(0f, 1f)
        val n = points.size
        val slopes = tangents(points)
        var i = 0
        while (i < n - 2 && px > points[i + 1].x) i++
        val p0 = points[i]
        val p1 = points[i + 1]
        val h = p1.x - p0.x
        val t = (px - p0.x) / h
        val t2 = t * t
        val t3 = t2 * t
        val y = (2 * t3 - 3 * t2 + 1) * p0.y + (t3 - 2 * t2 + t) * h * slopes[i] + (-2 * t3 + 3 * t2) * p1.y + (t3 - t2) * h * slopes[i + 1]
        return y.coerceIn(0f, 1f)
    }

    /** Tangenten nach Fritsch-Carlson (monoton zwischen monotonen Stützpunkten). */
    private fun tangents(p: List<CurvePoint>): FloatArray {
        val n = p.size
        val d = FloatArray(n - 1) { (p[it + 1].y - p[it].y) / (p[it + 1].x - p[it].x) }
        val m = FloatArray(n)
        m[0] = d[0]
        m[n - 1] = d[n - 2]
        for (k in 1 until n - 1) m[k] = if (d[k - 1] * d[k] <= 0f) 0f else (d[k - 1] + d[k]) / 2f
        for (k in 0 until n - 1) {
            if (d[k] == 0f) {
                m[k] = 0f
                m[k + 1] = 0f
                continue
            }
            val a = m[k] / d[k]
            val b = m[k + 1] / d[k]
            val s = a * a + b * b
            if (s > 9f) {
                val tau = 3f / kotlin.math.sqrt(s)
                m[k] = tau * a * d[k]
                m[k + 1] = tau * b * d[k]
            }
        }
        return m
    }

    /** Punkt einfügen/verschieben mit sauberen Grenzen: sortiert, Endpunkte bei x = 0 und 1. */
    fun movePoint(points: List<CurvePoint>, index: Int, x: Float, y: Float): List<CurvePoint> {
        if (index !in points.indices) return points
        val list = points.toMutableList()
        val lo = if (index == 0) 0f else list[index - 1].x + Curve.MIN_DISTANCE
        val hi = if (index == list.lastIndex) 1f else list[index + 1].x - Curve.MIN_DISTANCE
        val nx = when (index) {
            0 -> if (list.size == 1) x.coerceIn(0f, 1f) else x.coerceIn(0f, min(hi, 1f))
            list.lastIndex -> x.coerceIn(max(lo, 0f), 1f)
            else -> if (lo > hi) list[index].x else x.coerceIn(lo, hi)
        }
        list[index] = CurvePoint(nx, y.coerceIn(0f, 1f))
        return list
    }

    /** Fügt einen Punkt ein (auf der Kurve, wenn [y] null ist); liefert Liste und neuen Index. */
    fun addPoint(points: List<CurvePoint>, x: Float, y: Float? = null): Pair<List<CurvePoint>, Int> {
        if (points.size >= Curve.MAX_POINTS) return points to -1
        val px = x.coerceIn(0f, 1f)
        if (points.any { abs(it.x - px) < Curve.MIN_DISTANCE }) return points to -1
        val point = CurvePoint(px, (y ?: evaluate(points, px)).coerceIn(0f, 1f))
        val list = (points + point).sortedBy { it.x }
        return list to list.indexOf(point)
    }

    /** Entfernt einen inneren Punkt (Endpunkte bleiben). */
    fun removePoint(points: List<CurvePoint>, index: Int): List<CurvePoint> =
        if (index <= 0 || index >= points.lastIndex) points else points.filterIndexed { i, _ -> i != index }
}

/** Gewählte LUT mit Deckkraft (0 … 1). */
@Serializable
data class LutSelection(val lutId: String, val name: String, val intensity: Float = 1f)

// endregion

// region Effekte

data class VideoEffectParam(
    val key: String,
    val label: String,
    val min: Float,
    val max: Float,
    val default: Float,
    val unit: String = "",
)

/**
 * Videoeffekte. Abstände (Radius, Länge, Versatz) sind in Pixeln bei 1080 Zeilen angegeben und
 * werden auf die tatsächliche Auflösung umgerechnet – die Vorschau sieht aus wie der Export.
 */
@Serializable
enum class VideoEffectType(val label: String, val params: List<VideoEffectParam>) {
    GAUSSIAN_BLUR("Gaussian Blur", listOf(VideoEffectParam("radius", "Radius", 0f, 60f, 8f, "px"))),
    MOTION_BLUR(
        "Motion Blur",
        listOf(VideoEffectParam("length", "Länge", 0f, 120f, 30f, "px"), VideoEffectParam("angle", "Winkel", 0f, 180f, 0f, "°")),
    ),
    GLOW(
        "Glow",
        listOf(
            VideoEffectParam("threshold", "Schwelle", 0f, 100f, 65f, "%"),
            VideoEffectParam("radius", "Radius", 1f, 60f, 18f, "px"),
            VideoEffectParam("intensity", "Stärke", 0f, 200f, 80f, "%"),
        ),
    ),
    FILM_GRAIN(
        "Film Grain",
        listOf(VideoEffectParam("amount", "Stärke", 0f, 100f, 35f, "%"), VideoEffectParam("size", "Korngröße", 1f, 4f, 1.5f, "px")),
    ),
    SHARPEN(
        "Sharpen",
        listOf(VideoEffectParam("amount", "Stärke", 0f, 300f, 100f, "%"), VideoEffectParam("radius", "Radius", 0.5f, 4f, 1f, "px")),
    ),
    CHROMATIC_ABERRATION("Chromatic Aberration", listOf(VideoEffectParam("amount", "Stärke", 0f, 100f, 30f, "%"))),
    RGB_SPLIT(
        "RGB Split",
        listOf(VideoEffectParam("offset", "Versatz", 0f, 60f, 12f, "px"), VideoEffectParam("angle", "Winkel", 0f, 360f, 0f, "°")),
    ),
    BLACK_WHITE("Schwarz-Weiß", listOf(VideoEffectParam("amount", "Stärke", 0f, 100f, 100f, "%"))),
    SEPIA("Sepia", listOf(VideoEffectParam("amount", "Stärke", 0f, 100f, 100f, "%"))),
    ;

    fun param(key: String): VideoEffectParam? = params.firstOrNull { it.key == key }

    /** Regler, den die Effektintensität (Keyframes) skaliert – die Stärke des Effekts. */
    val intensityKey: String
        get() = when (this) {
            GAUSSIAN_BLUR -> "radius"
            MOTION_BLUR -> "length"
            GLOW -> "intensity"
            RGB_SPLIT -> "offset"
            FILM_GRAIN, SHARPEN, CHROMATIC_ABERRATION, BLACK_WHITE, SEPIA -> "amount"
        }

    val defaults: Map<String, Float> get() = params.associate { it.key to it.default }
}

@Serializable
data class VideoEffect(
    val id: String,
    val type: VideoEffectType,
    val enabled: Boolean = true,
    val params: Map<String, Float> = type.defaults,
) {
    fun value(key: String): Float = params[key] ?: type.param(key)?.default ?: 0f

    /** Eingeschaltet und mit Wirkung (Stärke/Radius > 0). */
    val isActive: Boolean
        get() = enabled && when (type) {
            VideoEffectType.GAUSSIAN_BLUR -> value("radius") > 0f
            VideoEffectType.MOTION_BLUR -> value("length") > 0f
            VideoEffectType.GLOW -> value("intensity") > 0f
            VideoEffectType.FILM_GRAIN, VideoEffectType.SHARPEN, VideoEffectType.CHROMATIC_ABERRATION,
            VideoEffectType.BLACK_WHITE, VideoEffectType.SEPIA,
            -> value("amount") > 0f
            VideoEffectType.RGB_SPLIT -> value("offset") > 0f
        }
}

// endregion

// region Transformation

/** Lage des Clips im Bild: Deckkraft, Drehung, Größe, Position (Anteil der Bildbreite/-höhe). */
@Serializable
data class ClipTransform(
    val opacity: Float = 1f,
    val rotation: Float = 0f,
    val scale: Float = 1f,
    val positionX: Float = 0f,
    val positionY: Float = 0f,
) {
    val isNeutral: Boolean get() = opacity == 1f && rotation == 0f && scale == 1f && positionX == 0f && positionY == 0f

    fun clamped() = ClipTransform(
        opacity.coerceIn(0f, 1f),
        rotation.coerceIn(-180f, 180f),
        scale.coerceIn(MIN_SCALE, MAX_SCALE),
        positionX.coerceIn(-1f, 1f),
        positionY.coerceIn(-1f, 1f),
    )

    companion object {
        const val MIN_SCALE = 0.1f
        const val MAX_SCALE = 4f
    }
}

enum class TransformParam(val label: String, val min: Float, val max: Float, val default: Float, val unit: String) {
    OPACITY("Transparenz", 0f, 100f, 100f, "%"),
    ROTATION("Rotation", -180f, 180f, 0f, "°"),
    SCALE("Skalierung", 10f, 400f, 100f, "%"),
    POSITION_X("Position X", -100f, 100f, 0f, "%"),
    POSITION_Y("Position Y", -100f, 100f, 0f, "%"),
    ;

    /** Anzeigewert (Prozent/Grad) aus der Transformation. */
    fun read(t: ClipTransform): Float = when (this) {
        OPACITY -> t.opacity * 100f
        ROTATION -> t.rotation
        SCALE -> t.scale * 100f
        POSITION_X -> t.positionX * 100f
        POSITION_Y -> t.positionY * 100f
    }

    fun write(t: ClipTransform, value: Float): ClipTransform = when (this) {
        OPACITY -> t.copy(opacity = value / 100f)
        ROTATION -> t.copy(rotation = value)
        SCALE -> t.copy(scale = value / 100f)
        POSITION_X -> t.copy(positionX = value / 100f)
        POSITION_Y -> t.copy(positionY = value / 100f)
    }.clamped()
}

// endregion

/** Bearbeitungen der Bildeinstellungen – wirken auf alle angegebenen Video-/Bildclips. */
object LookEdits {
    fun isVisual(clip: Clip) = clip.type == MediaType.VIDEO || clip.type == MediaType.IMAGE

    /** Position/Größe/Drehung/Deckkraft: Video, Bild und Texte mit eigenem Stil (Keyframes wie bei Videos). */
    fun isTransformable(clip: Clip) = isVisual(clip) || (clip.type == MediaType.TEXT && clip.text?.useGlobalStyle != true)

    fun update(timeline: Timeline, clipIds: Set<String>, transform: (ClipLook) -> ClipLook): Timeline? =
        update(timeline, clipIds, ::isVisual, transform)

    private fun update(timeline: Timeline, clipIds: Set<String>, accept: (Clip) -> Boolean, transform: (ClipLook) -> ClipLook): Timeline? {
        val targets = clipIds.filter { id -> timeline.findClip(id)?.let(accept) == true }.toSet()
        if (targets.isEmpty()) return null
        if (timeline.tracks.any { track -> track.isLocked && track.clips.any { it.id in targets } }) return null
        var changed = false
        val tracks = timeline.tracks.map { track ->
            if (track.clips.none { it.id in targets }) return@map track
            track.copy(
                clips = track.clips.map { clip ->
                    if (clip.id !in targets) return@map clip
                    val look = transform(clip.look)
                    if (look != clip.look) changed = true
                    // Keyframes entfernter Effekte fallen weg
                    KeyframeEdits.prune(clip.copy(look = look))
                },
            )
        }
        return if (changed) timeline.copy(tracks = tracks) else null
    }

    fun setAdjust(t: Timeline, ids: Set<String>, param: ColorParam, value: Float) =
        update(t, ids) { it.copy(adjust = it.adjust.with(param, value)) }

    fun setTransform(t: Timeline, ids: Set<String>, param: TransformParam, value: Float) =
        update(t, ids, ::isTransformable) { it.copy(transform = param.write(it.transform, value)) }

    fun setWheel(t: Timeline, ids: Set<String>, wheel: Wheel, value: WheelValue) =
        update(t, ids) { it.copy(wheels = it.wheels.with(wheel, value)) }

    fun setCurve(t: Timeline, ids: Set<String>, channel: CurveChannel, points: List<CurvePoint>) =
        update(t, ids) { look ->
            val sorted = points.sortedBy { it.x }.map { CurvePoint(it.x.coerceIn(0f, 1f), it.y.coerceIn(0f, 1f)) }.take(Curve.MAX_POINTS)
            look.copy(curves = look.curves.with(channel, Curve(if (sorted.size < 2) Curve.IDENTITY else sorted)))
        }

    fun setLut(t: Timeline, ids: Set<String>, lut: LutSelection?) =
        update(t, ids) { it.copy(lut = lut?.copy(intensity = lut.intensity.coerceIn(0f, 1f))) }

    fun setLutIntensity(t: Timeline, ids: Set<String>, intensity: Float) =
        update(t, ids) { look -> look.copy(lut = look.lut?.copy(intensity = intensity.coerceIn(0f, 1f))) }

    fun addEffect(t: Timeline, ids: Set<String>, type: VideoEffectType, id: String) =
        update(t, ids) { it.copy(effects = it.effects + VideoEffect(id, type)) }

    fun removeEffect(t: Timeline, ids: Set<String>, effectId: String) =
        update(t, ids) { look -> look.copy(effects = look.effects.filterNot { it.id == effectId }) }

    fun moveEffect(t: Timeline, ids: Set<String>, effectId: String, delta: Int) =
        update(t, ids) { look ->
            val index = look.effects.indexOfFirst { it.id == effectId }
            if (index < 0) return@update look
            val to = (index + delta).coerceIn(0, look.effects.lastIndex)
            look.copy(effects = look.effects.toMutableList().apply { add(to, removeAt(index)) })
        }

    fun setEffectEnabled(t: Timeline, ids: Set<String>, effectId: String, enabled: Boolean) =
        update(t, ids) { look -> look.copy(effects = look.effects.map { if (it.id == effectId) it.copy(enabled = enabled) else it }) }

    fun setEffectParam(t: Timeline, ids: Set<String>, effectId: String, key: String, value: Float) =
        update(t, ids) { look ->
            look.copy(
                effects = look.effects.map { effect ->
                    val spec = effect.type.param(key)
                    if (effect.id != effectId || spec == null) effect else effect.copy(params = effect.params + (key to value.coerceIn(spec.min, spec.max)))
                },
            )
        }

    /** Abschnitt auf neutral setzen. */
    fun reset(t: Timeline, ids: Set<String>, section: LookSection) = update(t, ids) { look ->
        when (section) {
            LookSection.ADJUST -> look.copy(adjust = ColorAdjustments())
            LookSection.WHEELS -> look.copy(wheels = ColorWheels())
            LookSection.CURVES -> look.copy(curves = RgbCurves())
            LookSection.LUT -> look.copy(lut = null)
            LookSection.EFFECTS -> look.copy(effects = emptyList())
            LookSection.TRANSFORM -> look.copy(transform = ClipTransform())
            // Masken haben ein eigenes Bedienfeld und bleiben
            LookSection.ALL -> ClipLook(masks = look.masks)
        }
    }

    /** Ganzen Look auf andere Clips übertragen (Effekt-IDs neu vergeben). */
    fun paste(t: Timeline, ids: Set<String>, look: ClipLook, newId: () -> String) =
        update(t, ids) { target -> look.copy(effects = look.effects.map { it.copy(id = newId()) }, masks = target.masks) }
}

enum class LookSection { ADJUST, WHEELS, CURVES, LUT, EFFECTS, TRANSFORM, ALL }
