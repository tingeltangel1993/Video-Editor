package com.tingeltangel.videoeditor.core.model

import kotlinx.serialization.Serializable
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Masken eines Bild- oder Videoclips ([ClipLook.masks]).
 *
 * **Koordinaten („Ebene“):** bezogen auf das Bild des Clips selbst (nicht auf das Ausgabebild),
 * damit eine Maske Lage, Größe und Drehung des Clips mitmacht. Einheit ist die Bildhöhe des
 * Clips: y läuft von −0,5 (oben) bis +0,5 (unten), x von −Seitenverhältnis/2 bis +Seitenverhältnis/2;
 * (0, 0) ist die Bildmitte. So bleibt ein Kreis in jedem Seitenverhältnis rund.
 *
 * **Form:** [ClipMask.points] (Kontrollpunkte) bzw. [ClipMask.strokes] (Pinselstriche) liegen
 * in einem lokalen Feld um den Maskenmittelpunkt (Einheitsquadrat −0,5 … +0,5). Daraus wird mit
 * Scherung ([ClipMask.skewX]/[ClipMask.skewY]), Breite/Höhe, Drehung und Mittelpunkt die Lage im Bild.
 * Rechteck und Quadrat haben 4 Eckpunkte, Kreis und Ellipse 8 runde Punkte; jeder Punkt kann
 * einzeln verschoben, hinzugefügt, entfernt und zwischen Ecke und rund umgeschaltet werden.
 *
 * **Kante:** [ClipMask.feather] = Übergangsbreite (weiche Kante) in Bildhöhen, [ClipMask.hardness]
 * = Steilheit des Übergangs (0 = ganz weich über die volle Breite, 1 = scharf an der Formkante).
 *
 * **Mehrere Masken** werden in Listenreihenfolge verrechnet ([MaskMode]); beginnt die erste aktive
 * Maske mit „Abziehen“, ist der Ausgangswert „alles sichtbar“, sonst „nichts sichtbar“.
 */
@Serializable
enum class MaskShape(val label: String) {
    RECTANGLE("Rechteck"),
    SQUARE("Quadrat"),
    CIRCLE("Kreis"),
    ELLIPSE("Ellipse"),
    FREEHAND("Freihand"),
    ;

    val isFreehand: Boolean get() = this == FREEHAND
}

/** Wie eine Maske mit den Masken davor verrechnet wird. */
@Serializable
enum class MaskMode(val label: String) {
    ADD("Hinzufügen"),
    SUBTRACT("Abziehen"),
    INTERSECT("Schnittmenge"),
}

/** Kontrollpunkt im lokalen Feld der Maske; [smooth] = runder Punkt (Kurve), sonst Ecke. */
@Serializable
data class MaskPoint(val x: Float, val y: Float, val smooth: Boolean = false)

/** Pinselstrich: Punkte (x, y abwechselnd) und Radius im lokalen Feld; [erase] = Radiergummi. */
@Serializable
data class MaskStroke(val points: List<Float>, val radius: Float, val erase: Boolean = false) {
    val pointCount: Int get() = points.size / 2
}

@Serializable
data class ClipMask(
    val id: String,
    val name: String,
    val shape: MaskShape,
    val enabled: Boolean = true,
    val mode: MaskMode = MaskMode.ADD,
    val inverted: Boolean = false,
    val centerX: Float = 0f,
    val centerY: Float = 0f,
    val width: Float = 0.5f,
    val height: Float = 0.5f,
    /** Grad, im Uhrzeigersinn. */
    val rotation: Float = 0f,
    /** Verzerrung (Scherung) des lokalen Felds: x += skewX·y, y += skewY·x. */
    val skewX: Float = 0f,
    val skewY: Float = 0f,
    val points: List<MaskPoint> = emptyList(),
    val strokes: List<MaskStroke> = emptyList(),
    /** Übergangsbreite der weichen Kante in Bildhöhen (0 = keine). */
    val feather: Float = 0f,
    /** Kantenhärte 0 … 1. */
    val hardness: Float = 0f,
    /** Deckkraft der Maske 0 … 1 (wie stark sie wirkt). */
    val opacity: Float = 1f,
    /**
     * Verdeckungsmaske (Vordergrund): schneidet nicht den eigenen Clip aus, sondern verdeckt an
     * diesen Clip gekoppelte Texte und Grafiken ([TrackLink.occlusion]) – etwa ein Gebäude, hinter
     * dem ein Schriftzug verschwindet.
     */
    val occluder: Boolean = false,
    /** Maske folgt diesem Tracking-Ergebnis des eigenen Clips (null = nicht). */
    val trackId: String? = null,
    /** Quellzeit, zu der die Maske so liegt, wie sie gezeichnet ist (Bezug für [trackId]). */
    val trackAnchorUs: Long = 0L,
) {
    /** Form, wie sie gerade aussieht: ein gestreckter Kreis ist eine Ellipse usw. */
    val displayShape: MaskShape
        get() = when {
            shape == MaskShape.CIRCLE && abs(width - height) > 1e-3f -> MaskShape.ELLIPSE
            shape == MaskShape.SQUARE && abs(width - height) > 1e-3f -> MaskShape.RECTANGLE
            else -> shape
        }

    fun clamped(): ClipMask = copy(
        centerX = centerX.coerceIn(-MAX_CENTER, MAX_CENTER),
        centerY = centerY.coerceIn(-MAX_CENTER, MAX_CENTER),
        width = width.coerceIn(MIN_SIZE, MAX_SIZE),
        height = height.coerceIn(MIN_SIZE, MAX_SIZE),
        rotation = rotation.coerceIn(-360f, 360f),
        skewX = skewX.coerceIn(-MAX_SKEW, MAX_SKEW),
        skewY = skewY.coerceIn(-MAX_SKEW, MAX_SKEW),
        points = points.map { MaskPoint(it.x.coerceIn(-MAX_POINT, MAX_POINT), it.y.coerceIn(-MAX_POINT, MAX_POINT), it.smooth) },
        feather = feather.coerceIn(0f, MAX_FEATHER),
        hardness = hardness.coerceIn(0f, 1f),
        opacity = opacity.coerceIn(0f, 1f),
    )

    companion object {
        const val MIN_SIZE = 0.01f
        const val MAX_SIZE = 8f
        const val MAX_CENTER = 4f
        const val MAX_SKEW = 2f
        const val MAX_POINT = 4f
        const val MAX_FEATHER = 0.5f
        const val MIN_POINTS = 3
        const val MAX_POINTS = 64
        const val MAX_STROKES = 500
        const val MAX_STROKE_POINTS = 4000
        const val MIN_BRUSH = 0.002f
        const val MAX_BRUSH = 0.5f
        const val MAX_MASKS = 8
    }
}

// region Geometrie

/** Gemeinsame Geometrie für Vorschau-Griffe, GPU-Rasterung und Tests. */
object MaskGeometry {
    /** Ausgangspunkte einer Form im lokalen Feld. */
    fun defaultPoints(shape: MaskShape): List<MaskPoint> = when (shape) {
        MaskShape.RECTANGLE, MaskShape.SQUARE -> listOf(
            MaskPoint(-0.5f, -0.5f), MaskPoint(0.5f, -0.5f), MaskPoint(0.5f, 0.5f), MaskPoint(-0.5f, 0.5f),
        )
        MaskShape.CIRCLE, MaskShape.ELLIPSE -> (0 until 8).map { i ->
            val a = -PI / 2 + i * PI / 4
            MaskPoint((0.5 * cos(a)).toFloat(), (0.5 * sin(a)).toFloat(), smooth = true)
        }
        MaskShape.FREEHAND -> emptyList()
    }

    /**
     * Länge der Kurven-Anfasser runder Punkte relativ zum Abstand der Nachbarpunkte: so gewählt,
     * dass [n] gleichmäßig verteilte runde Punkte einen Kreis ergeben (Bezier-Näherung).
     */
    fun handleFactor(n: Int): Float {
        if (n < 3) return 1f / 6f
        val arc = 2.0 * PI / n
        return ((4.0 / 3.0) * tan(arc / 4.0) / (2.0 * sin(arc))).toFloat()
    }

    /** Lokaler Punkt → Ebene. */
    fun toLayer(m: ClipMask, x: Float, y: Float, out: FloatArray = FloatArray(2)): FloatArray {
        val sx = (x + m.skewX * y) * m.width
        val sy = (y + m.skewY * x) * m.height
        val a = m.rotation * (PI / 180.0).toFloat()
        val c = cos(a)
        val s = sin(a)
        out[0] = m.centerX + sx * c - sy * s
        out[1] = m.centerY + sx * s + sy * c
        return out
    }

    /** Ebene → lokaler Punkt (Umkehrung von [toLayer]); null, wenn die Scherung nicht umkehrbar ist. */
    fun toLocal(m: ClipMask, lx: Float, ly: Float): FloatArray? {
        val a = m.rotation * (PI / 180.0).toFloat()
        val c = cos(a)
        val s = sin(a)
        val dx = lx - m.centerX
        val dy = ly - m.centerY
        // Drehung zurück
        val sx = (dx * c + dy * s) / m.width
        val sy = (-dx * s + dy * c) / m.height
        // Scherung zurück: [1 kx; ky 1]·(x,y) = (sx, sy)
        val det = 1f - m.skewX * m.skewY
        if (abs(det) < 1e-4f) return null
        return floatArrayOf((sx - m.skewX * sy) / det, (sy - m.skewY * sx) / det)
    }

    /**
     * Umriss als geschlossene Kubik-Kurve in Ebenen-Koordinaten:
     * [x0, y0, (c1x, c1y, c2x, c2y, x, y) × Punktzahl]. Leer bei weniger als 3 Punkten.
     */
    fun outline(m: ClipMask): FloatArray {
        val pts = m.points
        val n = pts.size
        if (n < 3) return FloatArray(0)
        val k = handleFactor(n)
        // Anfasser im lokalen Feld (die Abbildung ist affin – Kurven bleiben exakt)
        val tx = FloatArray(n)
        val ty = FloatArray(n)
        for (i in 0 until n) {
            if (!pts[i].smooth) continue
            val prev = pts[(i - 1 + n) % n]
            val next = pts[(i + 1) % n]
            tx[i] = (next.x - prev.x) * k
            ty[i] = (next.y - prev.y) * k
        }
        val out = FloatArray(2 + 6 * n)
        val tmp = FloatArray(2)
        toLayer(m, pts[0].x, pts[0].y, tmp)
        out[0] = tmp[0]
        out[1] = tmp[1]
        for (i in 0 until n) {
            val a = pts[i]
            val j = (i + 1) % n
            val b = pts[j]
            val o = 2 + i * 6
            toLayer(m, a.x + tx[i], a.y + ty[i], tmp); out[o] = tmp[0]; out[o + 1] = tmp[1]
            toLayer(m, b.x - tx[j], b.y - ty[j], tmp); out[o + 2] = tmp[0]; out[o + 3] = tmp[1]
            toLayer(m, b.x, b.y, tmp); out[o + 4] = tmp[0]; out[o + 5] = tmp[1]
        }
        return out
    }

    /** Punkt auf dem Umriss zwischen Punkt [index] und dem nächsten, bei Parameter [t] (lokal). */
    fun pointOnSegment(m: ClipMask, index: Int, t: Float = 0.5f): MaskPoint {
        val pts = m.points
        val n = pts.size
        val k = handleFactor(n)
        val a = pts[index]
        val b = pts[(index + 1) % n]
        fun tangent(i: Int): Pair<Float, Float> {
            val p = pts[i]
            if (!p.smooth) return 0f to 0f
            val prev = pts[(i - 1 + n) % n]
            val next = pts[(i + 1) % n]
            return (next.x - prev.x) * k to (next.y - prev.y) * k
        }
        val (ax, ay) = tangent(index)
        val (bx, by) = tangent((index + 1) % n)
        val c1x = a.x + ax
        val c1y = a.y + ay
        val c2x = b.x - bx
        val c2y = b.y - by
        val u = 1f - t
        val x = u * u * u * a.x + 3 * u * u * t * c1x + 3 * u * t * t * c2x + t * t * t * b.x
        val y = u * u * u * a.y + 3 * u * u * t * c1y + 3 * u * t * t * c2y + t * t * t * b.y
        return MaskPoint(x, y, smooth = a.smooth && b.smooth)
    }

    /** Pinselstriche in Ebenen-Koordinaten (Radius mit der mittleren Skalierung). */
    fun strokesInLayer(m: ClipMask): List<MaskStroke> {
        val scale = sqrt(abs(m.width * m.height))
        val tmp = FloatArray(2)
        return m.strokes.map { stroke ->
            val pts = FloatArray(stroke.points.size)
            var i = 0
            while (i + 1 < stroke.points.size) {
                toLayer(m, stroke.points[i], stroke.points[i + 1], tmp)
                pts[i] = tmp[0]
                pts[i + 1] = tmp[1]
                i += 2
            }
            MaskStroke(pts.toList(), stroke.radius * scale, stroke.erase)
        }
    }

    /** Ecken des Maskenfelds (lokal ±0,5) in der Ebene: oben links, oben rechts, unten rechts, unten links. */
    fun box(m: ClipMask): List<FloatArray> = listOf(-0.5f to -0.5f, 0.5f to -0.5f, 0.5f to 0.5f, -0.5f to 0.5f).map { (x, y) -> toLayer(m, x, y) }

    /**
     * Wirkung (Deckung 0 … 1) ohne weiche Kante an einem Ebenenpunkt – Referenz für Tests:
     * Formmasken per Punkt-in-Kurve (Umriss fein abgetastet), Pinsel per Abstand zu den Strichen.
     */
    fun inside(m: ClipMask, x: Float, y: Float): Boolean = tester(m)(x, y)

    /** Wie [inside], mit einmal vorberechneter Form – für viele Abfragen (Bildvergleiche). */
    fun tester(m: ClipMask): (Float, Float) -> Boolean {
        if (m.shape.isFreehand) {
            val strokes = strokesInLayer(m)
            return { x, y ->
                var covered = false
                for (s in strokes) {
                    if (nearStroke(s, x, y)) covered = !s.erase
                }
                covered
            }
        }
        val poly = flatten(outline(m), 16)
        return { x, y -> insidePolygon(poly, x, y) }
    }

    private fun insidePolygon(poly: FloatArray, x: Float, y: Float): Boolean {
        if (poly.size < 6) return false
        var inside = false
        var j = poly.size - 2
        var i = 0
        while (i < poly.size) {
            val xi = poly[i]
            val yi = poly[i + 1]
            val xj = poly[j]
            val yj = poly[j + 1]
            if ((yi > y) != (yj > y) && x < (xj - xi) * (y - yi) / (yj - yi) + xi) inside = !inside
            j = i
            i += 2
        }
        return inside
    }

    private fun nearStroke(s: MaskStroke, x: Float, y: Float): Boolean {
        val p = s.points
        val r2 = s.radius * s.radius
        if (p.size == 2) return (p[0] - x) * (p[0] - x) + (p[1] - y) * (p[1] - y) <= r2
        var i = 0
        while (i + 3 < p.size) {
            val ax = p[i]
            val ay = p[i + 1]
            val bx = p[i + 2]
            val by = p[i + 3]
            val dx = bx - ax
            val dy = by - ay
            val len2 = dx * dx + dy * dy
            val t = if (len2 <= 0f) 0f else (((x - ax) * dx + (y - ay) * dy) / len2).coerceIn(0f, 1f)
            val qx = ax + t * dx - x
            val qy = ay + t * dy - y
            if (qx * qx + qy * qy <= r2) return true
            i += 2
        }
        return false
    }

    /** Kubik-Umriss ([outline]) → Polygon mit [steps] Punkten je Segment. */
    fun flatten(outline: FloatArray, steps: Int): FloatArray {
        if (outline.size < 8) return FloatArray(0)
        val segments = (outline.size - 2) / 6
        val out = FloatArray(segments * steps * 2)
        var px = outline[0]
        var py = outline[1]
        var w = 0
        for (s in 0 until segments) {
            val o = 2 + s * 6
            for (k in 1..steps) {
                val t = k.toFloat() / steps
                val u = 1f - t
                out[w++] = u * u * u * px + 3 * u * u * t * outline[o] + 3 * u * t * t * outline[o + 2] + t * t * t * outline[o + 4]
                out[w++] = u * u * u * py + 3 * u * u * t * outline[o + 1] + 3 * u * t * t * outline[o + 3] + t * t * t * outline[o + 5]
            }
            px = outline[o + 4]
            py = outline[o + 5]
        }
        return out
    }

    /**
     * Verlauf der Kante: [coverage] = Deckung nach dem Weichzeichnen (0 … 1) → Wirkung, mit
     * [hardness] als Kontrast um die Formkante. Gleiche Formel wie im GPU-Shader.
     */
    fun edge(coverage: Float, hardness: Float): Float {
        val k = 1f / max(0.02f, 1f - hardness.coerceIn(0f, 1f) * 0.98f)
        return ((coverage - 0.5f) * k + 0.5f).coerceIn(0f, 1f)
    }

    /** Standardabweichung der Weichzeichnung für eine Übergangsbreite [feather] (gleiche Einheit). */
    fun sigma(feather: Float): Float = feather / 4f
}

// endregion

// region Keyframes

/** Animierbare Eigenschaften einer Maske. */
val MASK_PROPERTIES = listOf(AnimProperty.MASK_POSITION, AnimProperty.MASK_SIZE, AnimProperty.MASK_ROTATION, AnimProperty.MASK_FEATHER, AnimProperty.MASK_SHAPE)

fun ClipMask.staticValue(property: AnimProperty, y: Boolean = false): Float = when (property) {
    AnimProperty.MASK_POSITION -> if (y) centerY else centerX
    AnimProperty.MASK_SIZE -> if (y) height else width
    AnimProperty.MASK_ROTATION -> rotation
    AnimProperty.MASK_FEATHER -> feather
    else -> 0f
}

/** Maske mit neuem Wert einer animierbaren Eigenschaft ([y] nur bei zweidimensionalen). */
fun ClipMask.withValue(property: AnimProperty, x: Float, y: Float? = null): ClipMask = when (property) {
    AnimProperty.MASK_POSITION -> copy(centerX = x, centerY = y ?: centerY)
    AnimProperty.MASK_SIZE -> copy(width = x, height = y ?: height)
    AnimProperty.MASK_ROTATION -> copy(rotation = x)
    AnimProperty.MASK_FEATHER -> copy(feather = x)
    else -> this
}

/** Punkte flach (x, y abwechselnd) – Wert eines Form-Keyframes. */
fun List<MaskPoint>.flat(): List<Float> = flatMap { listOf(it.x, it.y) }

/** Punktlage aus einem Form-Keyframe übernehmen (Ecke/rund bleibt wie in [base]). */
fun List<MaskPoint>.withFlat(values: List<Float>?): List<MaskPoint> {
    if (values == null || values.size != size * 2) return this
    return mapIndexed { i, p -> p.copy(x = values[i * 2], y = values[i * 2 + 1]) }
}

/** Maske an der Quellzeit mit allen Keyframes ausgewertet. */
fun Clip.maskAt(mask: ClipMask, sourceUs: Long): ClipMask {
    if (keyframes.isEmpty()) return mask
    fun keys(p: AnimProperty) = keyframes[AnimTarget.mask(p, mask.id).key]
    var m = mask
    keys(AnimProperty.MASK_POSITION)?.takeIf { it.isNotEmpty() }?.let {
        m = m.copy(centerX = KeyframeMath.sample(it, sourceUs, m.centerX), centerY = KeyframeMath.sample(it, sourceUs, m.centerY, y = true))
    }
    keys(AnimProperty.MASK_SIZE)?.takeIf { it.isNotEmpty() }?.let {
        m = m.copy(width = KeyframeMath.sample(it, sourceUs, m.width), height = KeyframeMath.sample(it, sourceUs, m.height, y = true))
    }
    keys(AnimProperty.MASK_ROTATION)?.takeIf { it.isNotEmpty() }?.let { m = m.copy(rotation = KeyframeMath.sample(it, sourceUs, m.rotation)) }
    keys(AnimProperty.MASK_FEATHER)?.takeIf { it.isNotEmpty() }?.let { m = m.copy(feather = KeyframeMath.sample(it, sourceUs, m.feather)) }
    keys(AnimProperty.MASK_SHAPE)?.takeIf { it.isNotEmpty() }?.let { m = m.copy(points = m.points.withFlat(KeyframeMath.samplePoints(it, sourceUs))) }
    return if (m === mask) mask else m.clamped()
}

fun Clip.masksAt(sourceUs: Long): List<ClipMask> = look.masks.map { m ->
    val animated = maskAt(m, sourceUs)
    if (m.trackId != null) MaskTracking.follow(this, animated, sourceUs) else animated
}

// endregion

// region Bearbeitung

/**
 * Masken anlegen, ändern, duplizieren, löschen – rein funktional wie [LookEdits]. Änderungen an
 * animierten Eigenschaften setzen bzw. ändern einen Keyframe an der Quellzeit (Auto-Keyframe).
 * Gesperrte Spuren und Clips ohne Bild bleiben unverändert (Ergebnis null).
 */
object MaskEdits {
    fun supports(clip: Clip): Boolean = LookEdits.isVisual(clip)

    /**
     * Neue Maske in der Bildmitte. [aspect] = Seitenverhältnis des Clipbilds (Breite/Höhe), damit
     * Rechteck und Ellipse zum Bild passen; [id] eindeutig ohne ':'.
     */
    fun create(shape: MaskShape, id: String, aspect: Float, existing: List<ClipMask>): ClipMask {
        val a = aspect.takeIf { it.isFinite() && it > 0f } ?: (16f / 9f)
        val number = existing.count { it.shape == shape || it.displayShape == shape } + 1
        val name = "${shape.label} $number"
        val short = minOf(a, 1f)
        return when (shape) {
            MaskShape.RECTANGLE -> ClipMask(id, name, shape, width = a * 0.6f, height = 0.6f)
            MaskShape.SQUARE -> ClipMask(id, name, shape, width = short * 0.6f, height = short * 0.6f)
            MaskShape.CIRCLE -> ClipMask(id, name, shape, width = short * 0.6f, height = short * 0.6f)
            MaskShape.ELLIPSE -> ClipMask(id, name, shape, width = a * 0.7f, height = 0.6f)
            MaskShape.FREEHAND -> ClipMask(id, name, shape, width = 1f, height = 1f)
        }.copy(points = MaskGeometry.defaultPoints(shape))
    }

    fun add(timeline: Timeline, clipId: String, mask: ClipMask): Timeline? = updateClip(timeline, clipId) { clip ->
        if (clip.look.masks.size >= ClipMask.MAX_MASKS || clip.look.masks.any { it.id == mask.id }) clip
        else clip.copy(look = clip.look.copy(masks = clip.look.masks + mask.clamped()))
    }

    fun remove(timeline: Timeline, clipId: String, maskId: String): Timeline? = updateClip(timeline, clipId) { clip ->
        KeyframeEdits.prune(clip.copy(look = clip.look.copy(masks = clip.look.masks.filterNot { it.id == maskId })))
    }

    /** Kopie direkt hinter dem Original, leicht versetzt, mit allen Keyframes. */
    fun duplicate(timeline: Timeline, clipId: String, maskId: String, newId: String): Timeline? = updateClip(timeline, clipId) { clip ->
        val masks = clip.look.masks
        val index = masks.indexOfFirst { it.id == maskId }
        if (index < 0 || masks.size >= ClipMask.MAX_MASKS) return@updateClip clip
        val original = masks[index]
        val copy = original.copy(id = newId, name = "${original.name} Kopie", centerX = original.centerX + 0.05f, centerY = original.centerY + 0.05f).clamped()
        val keys = clip.keyframes.toMutableMap()
        for (p in MASK_PROPERTIES) {
            val list = clip.keyframes[AnimTarget.mask(p, maskId).key] ?: continue
            keys[AnimTarget.mask(p, newId).key] = if (p == AnimProperty.MASK_POSITION) list.map { it.copy(value = it.value + 0.05f, valueY = it.valueY + 0.05f) } else list
        }
        clip.copy(look = clip.look.copy(masks = masks.toMutableList().apply { add(index + 1, copy) }), keyframes = keys)
    }

    /** Reihenfolge ändern (wirkt auf die Verrechnung). */
    fun move(timeline: Timeline, clipId: String, maskId: String, delta: Int): Timeline? = updateClip(timeline, clipId) { clip ->
        val masks = clip.look.masks
        val index = masks.indexOfFirst { it.id == maskId }
        if (index < 0) return@updateClip clip
        val to = (index + delta).coerceIn(0, masks.lastIndex)
        clip.copy(look = clip.look.copy(masks = masks.toMutableList().apply { add(to, removeAt(index)) }))
    }

    /** Nicht animierbare Einstellungen (Modus, Umkehren, an/aus, Härte, Deckkraft, Scherung, Name). */
    fun update(timeline: Timeline, clipId: String, maskId: String, transform: (ClipMask) -> ClipMask): Timeline? = updateClip(timeline, clipId) { clip ->
        clip.copy(look = clip.look.copy(masks = clip.look.masks.map { if (it.id == maskId) transform(it).clamped() else it }))
    }

    /**
     * Geometrie oder weiche Kante ändern, so wie die Maske an [sourceUs] aussieht: [edit] bekommt
     * die ausgewertete Maske. Jede geänderte animierbare Eigenschaft wird – wenn animiert – als
     * Keyframe an [sourceUs] gesetzt (± [toleranceUs]), sonst als fester Wert. Ein Kreis bzw.
     * Quadrat mit ungleicher Breite und Höhe wird zur Ellipse bzw. zum Rechteck.
     */
    fun edit(timeline: Timeline, clipId: String, maskId: String, sourceUs: Long, toleranceUs: Long = 0L, edit: (ClipMask) -> ClipMask): Timeline? {
        val clip = timeline.findClip(clipId) ?: return null
        val stored = clip.look.masks.firstOrNull { it.id == maskId } ?: return null
        val before = clip.maskAt(stored, sourceUs)
        val after = edit(before).clamped()
        if (after == before) return null
        var t = timeline
        var static = stored.copy(
            enabled = after.enabled, mode = after.mode, inverted = after.inverted, skewX = after.skewX, skewY = after.skewY,
            hardness = after.hardness, opacity = after.opacity, name = after.name,
        )
        fun animated(p: AnimProperty) = clip.isAnimated(AnimTarget.mask(p, maskId))
        fun key(p: AnimProperty, x: Float, y: Float = 0f, points: List<Float>? = null) {
            KeyframeEdits.setKey(t, clipId, AnimTarget.mask(p, maskId), sourceUs, x, y, toleranceUs = toleranceUs, points = points)?.let { t = it }
        }
        if (after.centerX != before.centerX || after.centerY != before.centerY) {
            if (animated(AnimProperty.MASK_POSITION)) key(AnimProperty.MASK_POSITION, after.centerX, after.centerY)
            else static = static.copy(centerX = after.centerX, centerY = after.centerY)
        }
        if (after.width != before.width || after.height != before.height) {
            if (animated(AnimProperty.MASK_SIZE)) key(AnimProperty.MASK_SIZE, after.width, after.height)
            else static = static.copy(width = after.width, height = after.height)
            if (abs(after.width - after.height) > 1e-3f) {
                static = static.copy(shape = when (static.shape) { MaskShape.CIRCLE -> MaskShape.ELLIPSE; MaskShape.SQUARE -> MaskShape.RECTANGLE; else -> static.shape })
            }
        }
        if (after.rotation != before.rotation) {
            if (animated(AnimProperty.MASK_ROTATION)) key(AnimProperty.MASK_ROTATION, after.rotation)
            else static = static.copy(rotation = after.rotation)
        }
        if (after.feather != before.feather) {
            if (animated(AnimProperty.MASK_FEATHER)) key(AnimProperty.MASK_FEATHER, after.feather)
            else static = static.copy(feather = after.feather)
        }
        if (after.points != before.points) {
            val sameCount = after.points.size == before.points.size
            if (animated(AnimProperty.MASK_SHAPE) && sameCount) {
                key(AnimProperty.MASK_SHAPE, 0f, points = after.points.flat())
                // Ecke/rund gilt für alle Keyframes
                static = static.copy(points = static.points.mapIndexed { i, p -> p.copy(smooth = after.points[i].smooth) })
            } else {
                static = static.copy(points = after.points)
            }
        }
        if (after.strokes != before.strokes) static = static.copy(strokes = after.strokes)
        return update(t, clipId, maskId) { static } ?: t.takeIf { it != timeline }
    }

    /**
     * Kontrollpunkt nach Punkt [index] einfügen (auf der Kurve, Mitte des Abschnitts) – in der
     * festen Form und in jedem Form-Keyframe, damit die Animation stimmig bleibt.
     */
    fun insertPoint(timeline: Timeline, clipId: String, maskId: String, index: Int): Timeline? = updateClip(timeline, clipId) { clip ->
        val mask = clip.look.masks.firstOrNull { it.id == maskId } ?: return@updateClip clip
        val n = mask.points.size
        if (mask.shape.isFreehand || n >= ClipMask.MAX_POINTS || index !in 0 until n) return@updateClip clip
        fun inserted(points: List<MaskPoint>) = points.toMutableList().apply { add(index + 1, MaskGeometry.pointOnSegment(mask.copy(points = points), index)) }
        val target = AnimTarget.mask(AnimProperty.MASK_SHAPE, maskId)
        val keys = clip.keys(target).map { key -> key.copy(points = inserted(mask.points.withFlat(key.points)).flat()) }
        val updated = clip.copy(look = clip.look.copy(masks = clip.look.masks.map { if (it.id == maskId) it.copy(points = inserted(it.points)) else it }))
        if (keys.isEmpty()) updated else updated.copy(keyframes = updated.keyframes + (target.key to keys))
    }

    /** Kontrollpunkt entfernen (mindestens 3 bleiben), auch in allen Form-Keyframes. */
    fun removePoint(timeline: Timeline, clipId: String, maskId: String, index: Int): Timeline? = updateClip(timeline, clipId) { clip ->
        val mask = clip.look.masks.firstOrNull { it.id == maskId } ?: return@updateClip clip
        if (mask.points.size <= ClipMask.MIN_POINTS || index !in mask.points.indices) return@updateClip clip
        fun removed(points: List<MaskPoint>) = points.filterIndexed { i, _ -> i != index }
        val target = AnimTarget.mask(AnimProperty.MASK_SHAPE, maskId)
        val keys = clip.keys(target).map { key -> key.copy(points = removed(mask.points.withFlat(key.points)).flat()) }
        val updated = clip.copy(look = clip.look.copy(masks = clip.look.masks.map { if (it.id == maskId) it.copy(points = removed(it.points)) else it }))
        if (keys.isEmpty()) updated else updated.copy(keyframes = updated.keyframes + (target.key to keys))
    }

    /** Punkt zwischen Ecke und rund umschalten. */
    fun toggleSmooth(timeline: Timeline, clipId: String, maskId: String, index: Int): Timeline? =
        update(timeline, clipId, maskId) { m -> m.copy(points = m.points.mapIndexed { i, p -> if (i == index) p.copy(smooth = !p.smooth) else p }) }

    /** Form zurück auf die Ausgangspunkte (Form-Keyframes entfallen). */
    fun resetShape(timeline: Timeline, clipId: String, maskId: String): Timeline? = updateClip(timeline, clipId) { clip ->
        val mask = clip.look.masks.firstOrNull { it.id == maskId } ?: return@updateClip clip
        val base = if (mask.shape == MaskShape.ELLIPSE) MaskShape.CIRCLE else if (mask.shape == MaskShape.RECTANGLE) MaskShape.SQUARE else mask.shape
        clip.copy(
            look = clip.look.copy(masks = clip.look.masks.map { if (it.id == maskId) it.copy(points = MaskGeometry.defaultPoints(base), skewX = 0f, skewY = 0f) else it }),
            keyframes = clip.keyframes - AnimTarget.mask(AnimProperty.MASK_SHAPE, maskId).key,
        )
    }

    /**
     * Pinselstrich anfügen. [layerPoints] (x, y abwechselnd) und [layerRadius] in Ebenen-Koordinaten
     * zum Zeitpunkt [sourceUs]; sie werden ins lokale Feld der Maske umgerechnet, damit der Strich
     * jede spätere Bewegung der Maske mitmacht.
     */
    fun addStroke(timeline: Timeline, clipId: String, maskId: String, sourceUs: Long, layerPoints: List<Float>, layerRadius: Float, erase: Boolean): Timeline? {
        if (layerPoints.size < 2) return null
        return updateClip(timeline, clipId) { clip ->
            val stored = clip.look.masks.firstOrNull { it.id == maskId } ?: return@updateClip clip
            if (!stored.shape.isFreehand || stored.strokes.size >= ClipMask.MAX_STROKES) return@updateClip clip
            val m = clip.maskAt(stored, sourceUs)
            val local = ArrayList<Float>(layerPoints.size)
            var i = 0
            while (i + 1 < layerPoints.size && local.size < ClipMask.MAX_STROKE_POINTS * 2) {
                val p = MaskGeometry.toLocal(m, layerPoints[i], layerPoints[i + 1]) ?: return@updateClip clip
                local += p[0]
                local += p[1]
                i += 2
            }
            val scale = sqrt(abs(m.width * m.height)).coerceAtLeast(1e-4f)
            val radius = (layerRadius.coerceIn(ClipMask.MIN_BRUSH, ClipMask.MAX_BRUSH)) / scale
            val stroke = MaskStroke(local, radius, erase)
            clip.copy(look = clip.look.copy(masks = clip.look.masks.map { if (it.id == maskId) it.copy(strokes = it.strokes + stroke) else it }))
        }
    }

    fun undoStroke(timeline: Timeline, clipId: String, maskId: String): Timeline? =
        update(timeline, clipId, maskId) { m -> if (m.strokes.isEmpty()) m else m.copy(strokes = m.strokes.dropLast(1)) }

    fun clearStrokes(timeline: Timeline, clipId: String, maskId: String): Timeline? =
        update(timeline, clipId, maskId) { it.copy(strokes = emptyList()) }

    private fun updateClip(timeline: Timeline, clipId: String, transform: (Clip) -> Clip): Timeline? {
        val track = timeline.trackOf(clipId) ?: return null
        if (track.isLocked) return null
        val clip = track.clips.first { it.id == clipId }
        if (!supports(clip)) return null
        val next = transform(clip)
        if (next == clip) return null
        return timeline.replaceTrack(track.copy(clips = track.clips.map { if (it.id == clipId) next else it }))
    }
}

// endregion
