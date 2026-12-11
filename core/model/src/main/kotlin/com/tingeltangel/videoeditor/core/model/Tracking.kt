package com.tingeltangel.videoeditor.core.model

import kotlinx.serialization.Serializable
import java.util.TreeMap
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/** Verfahren des Motion Trackings. */
@Serializable
enum class TrackingMode(val label: String, val description: String) {
    POINT("Punkt", "Verfolgt einen Bildpunkt – nur die Lage"),
    OBJECT("Objekt", "Verfolgt ein Objekt – Lage, Größe und Drehung"),
    PLANAR("Fläche", "Verfolgt eine ebene Fläche samt Perspektive (Fassade, Wand, Boden)"),
}

/**
 * Ergebnis eines Motion Trackings in einem Video-Clip. Alle Vierecke in normierten Quellkoordinaten
 * (0…1, y nach unten, Ecken oben links → oben rechts → unten rechts → unten links), damit sie für
 * Vorschau und Export in jeder Auflösung gelten und Trimmen/Teilen/Tempo überstehen (Bezug ist die
 * Quellzeit, nicht die Timeline).
 *
 * Je verfolgtem Bild wird das Viereck gespeichert ([times]/[quads]/[flags], gepackt). Die
 * Bewegung zwischen zwei Zeitpunkten ist die Homographie zwischen ihren Vierecken – beim
 * Punkt-Tracking eine Verschiebung, beim Objekt-Tracking eine Ähnlichkeit, beim Planar Tracking
 * eine volle perspektivische Abbildung.
 */
@Serializable
data class MotionTrack(
    val id: String,
    val name: String,
    val mode: TrackingMode,
    /** Quellzeit, zu der der Bereich markiert wurde. */
    val refUs: Long,
    /** Markierter Bereich (8 Werte). */
    val refQuad: List<Float>,
    /** Bildzeiten (µs, absolut, int32 – [Packed]), aufsteigend. */
    val times: String = "",
    /** Je Bild 8 Werte ([Packed]). */
    val quads: String = "",
    /** Je Bild [FLAG_TRACKED], [FLAG_MANUAL] oder [FLAG_LOST] ([Packed]). */
    val flags: String = "",
    /** Punkt-Tracking: Suchbereich um den Punkt (Anteil der Bildhöhe). */
    val searchRadius: Float = 0.04f,
    /** Seitenverhältnis der Quelle (Breite/Höhe) – für Masken, die dem Tracking folgen. */
    val aspect: Float = 16f / 9f,
) {
    val frameCount: Int get() = Packed.ints(times).size

    /** Erstes und letztes verfolgtes Bild (Quellzeit) oder null. */
    val trackedRange: LongRange?
        get() {
            val t = Packed.ints(times)
            val f = Packed.ints(flags)
            var first = -1; var last = -1
            for (i in t.indices) if (f.getOrElse(i) { FLAG_TRACKED } != FLAG_LOST) { if (first < 0) first = i; last = i }
            return if (first < 0) null else t[first].toLong()..t[last].toLong()
        }

    /** Zeitpunkte, an denen das Tracking verloren ging (Quellzeit). */
    val lostTimes: List<Long>
        get() {
            val t = Packed.ints(times)
            val f = Packed.ints(flags)
            return t.indices.filter { f.getOrElse(it) { FLAG_TRACKED } == FLAG_LOST }.map { t[it].toLong() }
        }

    /**
     * Viereck an der Quellzeit [sourceUs]: zwischen zwei verfolgten Bildern linear, außerhalb des
     * verfolgten Bereichs (oder über verlorenen Bildern) das nächstgelegene gültige; ohne Daten der
     * markierte Bereich.
     */
    fun quadAt(sourceUs: Long): FloatArray {
        val t = Packed.ints(times)
        val q = Packed.floats(quads)
        val f = Packed.ints(flags)
        if (t.isEmpty() || q.size < t.size * 8) return refQuad.toFloatArray()
        fun good(i: Int) = f.getOrElse(i) { FLAG_TRACKED } != FLAG_LOST
        fun quad(i: Int) = FloatArray(8) { q[i * 8 + it] }
        val i = Packed.floor(t, sourceUs)
        // Vorheriges und nächstes gültiges Bild
        var a = i
        while (a >= 0 && !good(a)) a--
        var b = if (i >= 0 && t[i].toLong() == sourceUs && good(i)) i else i + 1
        while (b < t.size && !good(b)) b++
        return when {
            a < 0 && b >= t.size -> refQuad.toFloatArray()
            a < 0 -> quad(b)
            b >= t.size -> quad(a)
            a == b || t[b] == t[a] -> quad(a)
            else -> {
                val k = ((sourceUs - t[a]).toFloat() / (t[b] - t[a])).coerceIn(0f, 1f)
                FloatArray(8) { q[a * 8 + it] + (q[b * 8 + it] - q[a * 8 + it]) * k }
            }
        }
    }

    /** Status an der Quellzeit (nächstes Bild): verfolgt, manuell, verloren oder null (keine Daten). */
    fun flagAt(sourceUs: Long, toleranceUs: Long = 40_000): Int? {
        val t = Packed.ints(times)
        val i = Packed.nearest(t, sourceUs)
        if (i < 0 || kotlin.math.abs(t[i] - sourceUs) > toleranceUs) return null
        return Packed.ints(flags).getOrElse(i) { FLAG_TRACKED }
    }

    companion object {
        const val FLAG_LOST = 0
        const val FLAG_TRACKED = 1
        const val FLAG_MANUAL = 2
    }
}

/** Wie ein Element der Bewegung folgt. */
@Serializable
enum class TrackFollow(val label: String) {
    POSITION("Nur Position"),
    SIMILARITY("Position, Größe, Drehung"),
    PERSPECTIVE("Perspektive (Fläche)"),
}

/**
 * Kopplung eines Texts, Bilds oder Videos an ein Tracking-Ergebnis: Das Element liegt zur Quellzeit
 * [anchorUs] des getrackten Clips so, wie es eingestellt ist (eigene Lage, Größe, Drehung und
 * Keyframes), und folgt von dort der Bewegung der verfolgten Fläche.
 */
@Serializable
data class TrackLink(
    val clipId: String,
    val trackId: String,
    val anchorUs: Long,
    val follow: TrackFollow = TrackFollow.PERSPECTIVE,
    /** Verdeckungsmasken des getrackten Clips anwenden (Element verschwindet hinter dem Vordergrund). */
    val occlusion: Boolean = true,
)

/**
 * Geometrie für Tracking und Stabilisierung in Vorschau, Bedienung und Export – eine Rechnung für
 * alle, damit Vorschau und Export übereinstimmen. Bildschirm = Ausgabebild in Pixeln (y nach unten).
 */
object TrackingGeometry {
    /**
     * Quell-UV (0…1, y nach unten) eines Video-/Bildclips → Ausgabepixel, wie der Compositor die
     * Ebene zeichnet: Einpassen, Stabilisierung ([stab] = Ausgabe-UV → Quell-UV), Lage, Größe, Drehung.
     */
    fun sourceToScreen(transform: ClipTransform, sourceAspect: Float, outW: Float, outH: Float, stab: Mat3?): Mat3? {
        val unit = min(outH, outW / sourceAspect) * transform.scale
        val a = Math.toRadians(transform.rotation.toDouble())
        val cx = outW * (0.5 + transform.positionX)
        val cy = outH * (0.5 - transform.positionY)
        // Ebene: x = (u − 0,5)·Seitenverhältnis, y = v − 0,5 (Einheit Ebenenhöhe)
        val uvToLayer = Mat3.of(sourceAspect.toDouble(), 0.0, -sourceAspect / 2.0, 0.0, 1.0, -0.5, 0.0, 0.0, 1.0)
        val layerToScreen = Mat3.translation(cx, cy) * Mat3.of(cos(a) * unit, -sin(a) * unit, 0.0, sin(a) * unit, cos(a) * unit, 0.0, 0.0, 0.0, 1.0)
        val stabInv = if (stab == null) Mat3.IDENTITY else (stab.inverse() ?: return null)
        return (layerToScreen * uvToLayer * stabInv).normalized()
    }

    /** Bewegung der verfolgten Fläche von [fromUs] nach [toUs] (Quell-UV → Quell-UV) gemäß [follow]. */
    fun trackMotion(track: MotionTrack, fromUs: Long, toUs: Long, follow: TrackFollow): Mat3? {
        val a = track.quadAt(fromUs)
        val b = track.quadAt(toUs)
        return motionBetween(a, b, follow)
    }

    fun motionBetween(a: FloatArray, b: FloatArray, follow: TrackFollow): Mat3? = when (follow) {
        TrackFollow.POSITION -> {
            val ca = center(a); val cb = center(b)
            Mat3.translation(cb[0] - ca[0], cb[1] - ca[1])
        }
        TrackFollow.SIMILARITY -> similarity(a, b)
        TrackFollow.PERSPECTIVE -> Mat3.quadToQuad(DoubleArray(8) { a[it].toDouble() }, DoubleArray(8) { b[it].toDouble() })
    }

    private fun center(q: FloatArray) = doubleArrayOf((q[0] + q[2] + q[4] + q[6]) / 4.0, (q[1] + q[3] + q[5] + q[7]) / 4.0)

    /** Ähnlichkeit (kleinste Quadrate) zwischen den Ecken zweier Vierecke. */
    private fun similarity(a: FloatArray, b: FloatArray): Mat3 {
        val ca = center(a); val cb = center(b)
        var sa = 0.0; var sb = 0.0; var ss = 0.0
        for (i in 0..3) {
            val px = a[i * 2] - ca[0]; val py = a[i * 2 + 1] - ca[1]
            val qx = b[i * 2] - cb[0]; val qy = b[i * 2 + 1] - cb[1]
            sa += px * qx + py * qy; sb += px * qy - py * qx; ss += px * px + py * py
        }
        if (ss < 1e-12) return Mat3.translation(cb[0] - ca[0], cb[1] - ca[1])
        val scale = hypot(sa, sb) / ss
        val angle = atan2(sb, sa)
        return Mat3.translation(cb[0], cb[1]) * Mat3.similarity(0.0, 0.0, angle, scale) * Mat3.translation(-ca[0], -ca[1])
    }

    /**
     * Gekoppeltes Element: Abbildung Bildschirm → Bildschirm, die auf seine eingestellte Lage
     * anzuwenden ist (null = ohne Kopplung bzw. Ziel nicht gefunden – Element bleibt, wie es ist).
     * Rechenweg: Bildschirm → Quelle des getrackten Clips zur Ankerzeit → Bewegung der Fläche →
     * Quelle zur aktuellen Zeit → Bildschirm (mit Lage, Keyframes und Stabilisierung des Clips).
     */
    fun linkedMotion(project: Project, element: Clip, timelineUs: Long, outW: Float, outH: Float): Mat3? {
        val link = element.trackLink ?: return null
        val target = project.timeline.findClip(link.clipId) ?: return null
        val track = target.motionTracks.firstOrNull { it.id == link.trackId } ?: return null
        val aspect = project.asset(target.assetId)?.aspectRatio ?: project.settings.resolution.aspectRatio
        // Zeit im getrackten Clip (außerhalb seiner Länge: nächster Rand)
        val t = timelineUs.coerceIn(target.startUs, target.endUs - 1)
        val nowUs = target.sourceAt(t)
        val anchorUs = link.anchorUs
        val anchorLook = target.lookAt(anchorUs)
        val nowLook = target.lookAt(nowUs)
        val toScreenAnchor = sourceToScreen(anchorLook.transform, aspect, outW, outH, StabilizationSolver.sourceMatrix(target.stabilization, anchorUs)) ?: return null
        val toScreenNow = sourceToScreen(nowLook.transform, aspect, outW, outH, StabilizationSolver.sourceMatrix(target.stabilization, nowUs)) ?: return null
        val motion = trackMotion(track, anchorUs, nowUs, link.follow) ?: return null
        val back = toScreenAnchor.inverse() ?: return null
        return (toScreenNow * motion * back).normalized().takeIf { it.isFinite }
    }

    /** Rechteck [w]×[h] mit Mitte, Drehung (Grad) → Ecken (oben links, oben rechts, unten rechts, unten links). */
    fun rect(cx: Double, cy: Double, w: Double, h: Double, rotationDeg: Double): DoubleArray {
        val a = Math.toRadians(rotationDeg)
        val c = cos(a); val s = sin(a)
        val corners = listOf(-w / 2 to -h / 2, w / 2 to -h / 2, w / 2 to h / 2, -w / 2 to h / 2)
        val out = DoubleArray(8)
        corners.forEachIndexed { i, (x, y) ->
            out[i * 2] = cx + x * c - y * s
            out[i * 2 + 1] = cy + x * s + y * c
        }
        return out
    }
}

/** Bearbeitung von Tracking-Daten (rein funktional). */
object TrackEdits {
    /**
     * Neue Tracking-Ergebnisse [results] (Quellzeit → Viereck und Status) übernehmen; vorhandene
     * Bilder mit gleicher Zeit werden ersetzt.
     */
    fun merge(track: MotionTrack, results: Map<Long, Pair<FloatArray, Int>>): MotionTrack {
        if (results.isEmpty()) return track
        val t = Packed.ints(track.times)
        val q = Packed.floats(track.quads)
        val f = Packed.ints(track.flags)
        val map = TreeMap<Long, Pair<FloatArray, Int>>()
        for (i in t.indices) if (q.size >= (i + 1) * 8) map[t[i].toLong()] = FloatArray(8) { q[i * 8 + it] } to f.getOrElse(i) { MotionTrack.FLAG_TRACKED }
        for ((time, v) in results) map[time] = v
        return pack(track, map)
    }

    /** Alle Daten nach (vorwärts) bzw. vor (rückwärts) [fromUs] entfernen – vor erneutem Tracking. */
    fun clearBeyond(track: MotionTrack, fromUs: Long, forward: Boolean): MotionTrack {
        val t = Packed.ints(track.times)
        val q = Packed.floats(track.quads)
        val f = Packed.ints(track.flags)
        val map = TreeMap<Long, Pair<FloatArray, Int>>()
        for (i in t.indices) {
            val time = t[i].toLong()
            if (forward && time > fromUs) continue
            if (!forward && time < fromUs) continue
            map[time] = FloatArray(8) { q[i * 8 + it] } to f.getOrElse(i) { MotionTrack.FLAG_TRACKED }
        }
        return pack(track, map)
    }

    /** Zurücksetzen: alle Daten weg, markierter Bereich bleibt. */
    fun reset(track: MotionTrack): MotionTrack = track.copy(times = "", quads = "", flags = "")

    /**
     * Manuelle Korrektur bzw. neuer Bereich an der Quellzeit [sourceUs]: Viereck setzen (Status
     * manuell). Ohne bisherige Daten wird der markierte Bereich selbst verschoben.
     */
    fun correct(track: MotionTrack, sourceUs: Long, quad: FloatArray): MotionTrack {
        if (track.frameCount == 0) return track.copy(refUs = sourceUs, refQuad = quad.toList())
        return merge(track, mapOf(sourceUs to (quad to MotionTrack.FLAG_MANUAL)))
    }

    private fun pack(track: MotionTrack, map: TreeMap<Long, Pair<FloatArray, Int>>): MotionTrack {
        val times = IntArray(map.size)
        val quads = FloatArray(map.size * 8)
        val flags = IntArray(map.size)
        var i = 0
        for ((time, v) in map) {
            times[i] = time.toInt()
            System.arraycopy(v.first, 0, quads, i * 8, 8)
            flags[i] = v.second
            i++
        }
        return track.copy(times = Packed.ints(times), quads = Packed.floats(quads), flags = Packed.ints(flags))
    }

    /** Standardbereich je Verfahren um die Bildmitte (normierte Quellkoordinaten). */
    fun defaultQuad(mode: TrackingMode, aspect: Float, cx: Float = 0.5f, cy: Float = 0.5f): FloatArray {
        val a = aspect.takeIf { it.isFinite() && it > 0f } ?: (16f / 9f)
        val h = when (mode) {
            TrackingMode.POINT -> 0.04f
            TrackingMode.OBJECT -> 0.25f
            TrackingMode.PLANAR -> 0.3f
        }
        val w = h / a * if (mode == TrackingMode.PLANAR) 1.4f else 1f
        return floatArrayOf(cx - w / 2, cy - h / 2, cx + w / 2, cy - h / 2, cx + w / 2, cy + h / 2, cx - w / 2, cy + h / 2)
    }
}

/**
 * Masken, die einem Tracking folgen ([ClipMask.trackId]): Die Maske ist in der Ebene des Clips zur
 * Ankerzeit gezeichnet und wird mit der Bewegung der verfolgten Fläche mitgeführt (Punkte und
 * Pinselstriche perspektivisch abgebildet). Stabilisierung des Clips wird berücksichtigt.
 */
object MaskTracking {
    fun follow(clip: Clip, mask: ClipMask, sourceUs: Long): ClipMask {
        val id = mask.trackId ?: return mask
        val track = clip.motionTracks.firstOrNull { it.id == id } ?: return mask
        val g = layerMotion(clip, track, mask.trackAnchorUs, sourceUs) ?: return mask
        return warp(mask, g)
    }

    /** Bewegung in Ebenenkoordinaten (Einheit Bildhöhe, Mitte 0, y nach unten). */
    fun layerMotion(clip: Clip, track: MotionTrack, fromUs: Long, toUs: Long): Mat3? {
        val a = track.aspect.toDouble()
        val layerToUv = Mat3.of(1 / a, 0.0, 0.5, 0.0, 1.0, 0.5, 0.0, 0.0, 1.0)
        val uvToLayer = layerToUv.inverse() ?: return null
        val stabFrom = StabilizationSolver.sourceMatrix(clip.stabilization, fromUs) ?: Mat3.IDENTITY
        val stabTo = StabilizationSolver.sourceMatrix(clip.stabilization, toUs)?.inverse() ?: Mat3.IDENTITY
        val motion = TrackingGeometry.trackMotion(track, fromUs, toUs, TrackFollow.PERSPECTIVE) ?: return null
        return (uvToLayer * stabTo * motion * stabFrom * layerToUv).normalized()
    }

    fun warp(mask: ClipMask, g: Mat3): ClipMask {
        val tmp = FloatArray(2)
        val points = mask.points.map { p ->
            MaskGeometry.toLayer(mask, p.x, p.y, tmp)
            val q = g.map(tmp[0].toDouble(), tmp[1].toDouble()) ?: return mask
            MaskPoint(q[0].toFloat(), q[1].toFloat(), p.smooth)
        }
        // Flächenmaßstab der Abbildung an der Maskenmitte (für Pinselradien)
        val c = g.map(mask.centerX.toDouble(), mask.centerY.toDouble())
        val cx = g.map(mask.centerX + 0.01, mask.centerY.toDouble())
        val cy = g.map(mask.centerX.toDouble(), mask.centerY + 0.01)
        val areaScale = if (c != null && cx != null && cy != null) {
            kotlin.math.sqrt(kotlin.math.abs((cx[0] - c[0]) * (cy[1] - c[1]) - (cx[1] - c[1]) * (cy[0] - c[0]))) / 0.01
        } else 1.0
        val strokes = MaskGeometry.strokesInLayer(mask).map { st ->
            val pts = FloatArray(st.points.size)
            var i = 0
            while (i + 1 < st.points.size) {
                val q = g.map(st.points[i].toDouble(), st.points[i + 1].toDouble()) ?: return mask
                pts[i] = q[0].toFloat(); pts[i + 1] = q[1].toFloat()
                i += 2
            }
            // strokesInLayer liefert den Radius in Ebenenmaß; im neuen lokalen Feld (Maßstab 1) direkt
            MaskStroke(pts.toList(), (st.radius * areaScale).toFloat(), st.erase)
        }
        return mask.copy(centerX = 0f, centerY = 0f, width = 1f, height = 1f, rotation = 0f, skewX = 0f, skewY = 0f, points = points, strokes = strokes)
    }
}

/**
 * Bearbeitung von Stabilisierung, Tracking-Ergebnissen und Kopplungen in der Timeline (rein
 * funktional; gesperrte Spuren bleiben unverändert → null).
 */
object MotionEdits {
    fun supportsMotion(clip: Clip) = clip.type == MediaType.VIDEO

    /** Texte, Bilder und Videos lassen sich an ein Tracking koppeln. */
    fun supportsLink(clip: Clip) = clip.type == MediaType.TEXT || clip.type == MediaType.IMAGE || clip.type == MediaType.VIDEO

    fun update(timeline: Timeline, clipId: String, transform: (Clip) -> Clip): Timeline? {
        val track = timeline.trackOf(clipId) ?: return null
        if (track.isLocked) return null
        val clip = track.clips.first { it.id == clipId }
        val next = transform(clip)
        if (next == clip) return null
        return timeline.replaceTrack(track.copy(clips = track.clips.map { if (it.id == clipId) next else it }))
    }

    fun setStabilization(timeline: Timeline, clipId: String, change: (Stabilization) -> Stabilization): Timeline? = update(timeline, clipId) { clip ->
        if (!supportsMotion(clip)) clip else clip.copy(stabilization = change(clip.stabilization ?: Stabilization()).clamped())
    }

    fun removeStabilization(timeline: Timeline, clipId: String): Timeline? = update(timeline, clipId) { it.copy(stabilization = null) }

    /** Name für ein neues Tracking: „Fläche 2“ usw. */
    fun nextName(clip: Clip, mode: TrackingMode): String {
        var n = clip.motionTracks.count { it.mode == mode } + 1
        while (clip.motionTracks.any { it.name == "${mode.label} $n" }) n++
        return "${mode.label} $n"
    }

    fun addTrack(timeline: Timeline, clipId: String, track: MotionTrack): Timeline? = update(timeline, clipId) { clip ->
        if (!supportsMotion(clip)) clip else clip.copy(motionTracks = clip.motionTracks + track)
    }

    fun updateTrack(timeline: Timeline, clipId: String, trackId: String, change: (MotionTrack) -> MotionTrack): Timeline? = update(timeline, clipId) { clip ->
        clip.copy(motionTracks = clip.motionTracks.map { if (it.id == trackId) change(it) else it })
    }

    /** Tracking löschen; Kopplungen und Masken, die es benutzen, werden gelöst. */
    fun removeTrack(timeline: Timeline, clipId: String, trackId: String): Timeline? {
        var t = update(timeline, clipId) { clip ->
            clip.copy(
                motionTracks = clip.motionTracks.filterNot { it.id == trackId },
                look = clip.look.copy(masks = clip.look.masks.map { if (it.trackId == trackId) it.copy(trackId = null) else it }),
            )
        } ?: return null
        for (c in t.tracks.flatMap { it.clips }) {
            if (c.trackLink?.clipId == clipId && c.trackLink.trackId == trackId) t = update(t, c.id) { it.copy(trackLink = null) } ?: t
        }
        return t
    }

    fun link(timeline: Timeline, elementId: String, link: TrackLink?): Timeline? = update(timeline, elementId) { clip ->
        if (!supportsLink(clip) || link?.clipId == clip.id) clip else clip.copy(trackLink = link)
    }

    /** Elemente, die an ein Tracking gekoppelt sind. */
    fun linkedElements(timeline: Timeline, clipId: String, trackId: String): List<Clip> =
        timeline.tracks.flatMap { it.clips }.filter { it.trackLink?.clipId == clipId && it.trackLink.trackId == trackId }

    /** Video-Clips mit Tracking-Ergebnissen, die sich zeitlich mit [element] überschneiden (zuerst). */
    fun linkCandidates(timeline: Timeline, element: Clip): List<Clip> =
        timeline.tracks.flatMap { it.clips }
            .filter { it.id != element.id && it.motionTracks.isNotEmpty() }
            .sortedByDescending { minOf(it.endUs, element.endUs) - maxOf(it.startUs, element.startUs) }
}
