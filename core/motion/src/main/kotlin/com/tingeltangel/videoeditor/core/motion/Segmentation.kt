package com.tingeltangel.videoeditor.core.motion

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Achsparalleler Rahmen in Bildpunkten (x0, y0 oben links; x1, y1 unten rechts, exklusiv). */
data class Box(val x0: Float, val y0: Float, val x1: Float, val y1: Float) {
    val width get() = x1 - x0
    val height get() = y1 - y0
    val cx get() = (x0 + x1) / 2f
    val cy get() = (y0 + y1) / 2f
    val area get() = max(0f, width) * max(0f, height)

    fun iou(o: Box): Float {
        val ix = max(0f, min(x1, o.x1) - max(x0, o.x0))
        val iy = max(0f, min(y1, o.y1) - max(y0, o.y0))
        val inter = ix * iy
        val union = area + o.area - inter
        return if (union <= 0f) 0f else inter / union
    }

    operator fun plus(o: Box) = Box(x0 + o.x0, y0 + o.y0, x1 + o.x1, y1 + o.y1)
    operator fun minus(o: Box) = Box(x0 - o.x0, y0 - o.y0, x1 - o.x1, y1 - o.y1)
    operator fun times(f: Float) = Box(x0 * f, y0 * f, x1 * f, y1 * f)
    fun clip(w: Int, h: Int) = Box(x0.coerceIn(0f, w.toFloat()), y0.coerceIn(0f, h.toFloat()), x1.coerceIn(0f, w.toFloat()), y1.coerceIn(0f, h.toFloat()))

    companion object {
        val ZERO = Box(0f, 0f, 0f, 0f)
    }
}

/** Erkanntes Objekt: Rahmen im Analysebild, COCO-Klasse, Sicherheit. */
data class Detection(val box: Box, val classId: Int, val confidence: Float)

/**
 * Auswertung der YOLO11-seg-Ausgabe output0 [1, 4 + 80 + 32, N] (Box als Mitte/Größe im
 * 640×640-Letterbox-Bild, 80 Klassenwerte, 32 Maskenkoeffizienten): Schwelle, Rückrechnung in
 * Analysebild-Koordinaten, Non-Maximum-Suppression je Klasse.
 */
object YoloDecoder {
    const val INPUT = 640
    const val CLASSES = 80

    /** Skalierung Analysebild → Letterbox (Bild oben links, Rest grau aufgefüllt). */
    fun letterboxScale(w: Int, h: Int): Float = min(INPUT / w.toFloat(), INPUT / h.toFloat())

    fun decode(out: FloatArray, anchors: Int, scale: Float, imgW: Int, imgH: Int, minConfidence: Float = 0.35f, nmsIou: Float = 0.5f): List<Detection> {
        val candidates = ArrayList<Detection>()
        for (a in 0 until anchors) {
            var best = 0
            var conf = out[4 * anchors + a]
            for (c in 1 until CLASSES) {
                val v = out[(4 + c) * anchors + a]
                if (v > conf) { conf = v; best = c }
            }
            if (conf < minConfidence) continue
            val cx = out[a] / scale
            val cy = out[anchors + a] / scale
            val w = out[2 * anchors + a] / scale
            val h = out[3 * anchors + a] / scale
            candidates += Detection(Box(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2).clip(imgW, imgH), best, conf)
        }
        return nms(candidates, nmsIou)
    }

    fun nms(dets: List<Detection>, iou: Float): List<Detection> {
        val sorted = dets.sortedByDescending { it.confidence }
        val kept = ArrayList<Detection>()
        for (d in sorted) {
            if (kept.none { it.classId == d.classId && it.box.iou(d.box) > iou }) kept += d
        }
        return kept
    }
}

/**
 * Erscheinungsbild eines Objekts als Farbverteilung (HSV, 12 × 4 × 4 Fächer) – damit die Auswahl
 * bei mehreren Objekten derselben Art nicht auf ein anderes springt und nach einer Verdeckung
 * wiedererkannt wird.
 */
object Appearance {
    const val BINS = 12 * 4 * 4

    /**
     * Verteilung über die Bildpunkte von [rgba] (Breite [w], Zeilen von oben), für die [weight] > 0.5
     * ist; [weight] liefert für (x, y) des Analysebilds einen Wert 0 … 1. Jeder [step]-te Punkt.
     */
    fun histogram(rgba: ByteArray, w: Int, h: Int, region: Box, step: Int = 2, weight: (Int, Int) -> Float): FloatArray? {
        val hist = FloatArray(BINS)
        var n = 0f
        val x0 = region.x0.toInt().coerceIn(0, w - 1)
        val x1 = region.x1.toInt().coerceIn(x0 + 1, w)
        val y0 = region.y0.toInt().coerceIn(0, h - 1)
        val y1 = region.y1.toInt().coerceIn(y0 + 1, h)
        var y = y0
        while (y < y1) {
            var x = x0
            while (x < x1) {
                if (weight(x, y) > 0.5f) {
                    val i = (y * w + x) * 4
                    hist[bin(rgba[i].toInt() and 0xff, rgba[i + 1].toInt() and 0xff, rgba[i + 2].toInt() and 0xff)] += 1f
                    n += 1f
                }
                x += step
            }
            y += step
        }
        if (n < 8f) return null
        for (i in hist.indices) hist[i] /= n
        return hist
    }

    /** Kern eines Rahmens (ohne Ränder, wenig Hintergrund) – für Erkennungen ohne Maske. */
    fun boxCore(rgba: ByteArray, w: Int, h: Int, box: Box): FloatArray? {
        val core = Box(box.x0 + box.width * 0.25f, box.y0 + box.height / 6f, box.x1 - box.width * 0.25f, box.y1 - box.height / 6f)
        return histogram(rgba, w, h, core) { _, _ -> 1f }
    }

    fun bin(r: Int, g: Int, b: Int): Int {
        val mx = max(r, max(g, b))
        val mn = min(r, min(g, b))
        val v = mx
        val s = if (mx == 0) 0 else (mx - mn) * 255 / mx
        var hue = 0f
        if (mx != mn) {
            val d = (mx - mn).toFloat()
            hue = when (mx) {
                r -> 60f * (((g - b) / d) % 6f)
                g -> 60f * ((b - r) / d + 2f)
                else -> 60f * ((r - g) / d + 4f)
            }
            if (hue < 0f) hue += 360f
        }
        val hb = (hue / 30f).toInt().coerceIn(0, 11)
        val sb = (s / 64).coerceIn(0, 3)
        val vb = (v / 64).coerceIn(0, 3)
        return (hb * 4 + sb) * 4 + vb
    }

    /** Bhattacharyya-Abstand 0 (gleich) … 1 (verschieden); 1, wenn eine Verteilung fehlt. */
    fun distance(a: FloatArray?, b: FloatArray?): Float {
        if (a == null || b == null) return 1f
        var bc = 0.0
        for (i in a.indices) bc += sqrt((a[i] * b[i]).toDouble())
        return sqrt(max(0.0, 1.0 - bc)).toFloat()
    }

    fun blend(old: FloatArray?, new: FloatArray?, keep: Float): FloatArray? {
        if (old == null) return new
        if (new == null) return old
        return FloatArray(old.size) { old[it] * keep + new[it] * (1f - keep) }
    }
}

/**
 * Verfolgung des ausgewählten Objekts von Bild zu Bild: Vorhersage aus der Bewegung, Zuordnung zu
 * den Erkennungen derselben Klasse (Überlappung, Abstand, Größe, Erscheinungsbild), Prüfung des
 * Segmentierungsergebnisses. Ist das Objekt verdeckt, wird die Vorhersage fortgeschrieben und nur
 * eine Erkennung mit ähnlichem Aussehen übernommen (Wiedererkennung ohne Sprung auf ein anderes Objekt).
 */
class CutoutTracker(initial: Box, private val classId: Int) {
    var box: Box = initial
        private set
    private var velocity = Box.ZERO
    var appearance: FloatArray? = null
        private set
    /** Bilder in Folge ohne sichtbares Objekt. */
    var lost = 0
        private set
    private val areas = ArrayDeque<Float>()

    /** Ergebnis der Zuordnung: Rahmen für die Segmentierung (null = Objekt gilt als nicht im Bild). */
    data class Prompt(val box: Box?, val detection: Detection?)

    val predicted: Box get() = box + velocity

    /**
     * Wählt den Rahmen für dieses Bild. [appearanceOf] liefert das Aussehen einer Erkennung (Kern ihres Rahmens).
     */
    fun prompt(detections: List<Detection>, appearanceOf: (Box) -> FloatArray?): Prompt {
        val pred = predicted
        val hPred = max(pred.height, 1f)
        var best: Detection? = null
        var bestCost = Float.MAX_VALUE
        for (d in detections) {
            if (classId >= 0 && d.classId != classId) continue
            val b = d.box
            val dist = hypot(b.cx - pred.cx, b.cy - pred.cy) / hPred
            if (dist > GATE + GATE_GROWTH * lost) continue
            val look = if (appearance != null) Appearance.distance(appearance, appearanceOf(b)) else 0.3f
            if (lost > 0 && look > REACQUIRE_LOOK) continue
            val size = abs(ln((b.height + 1f) / (hPred + 1f)))
            val cost = (1f - b.iou(pred)) * 0.5f + dist * 0.8f + look * 1.2f + size * 0.5f
            if (cost < bestCost) { bestCost = cost; best = d }
        }
        return when {
            best != null -> Prompt(best.box, best)
            lost < MAX_PREDICT -> Prompt(pred, null)
            else -> Prompt(null, null)
        }
    }

    /**
     * Übernimmt das Segmentierungsergebnis: Maskenrahmen [maskBox] (null = leer), Fläche [area] in
     * Analysebild-Punkten, Aussehen [look]. @return true, wenn das Objekt als sichtbar gilt.
     */
    fun update(prompt: Prompt, maskBox: Box?, area: Float, look: FloatArray?, first: Boolean = false): Boolean {
        val median = if (areas.isEmpty()) area else areas.sorted()[areas.size / 2]
        val lookDistance = if (appearance != null && look != null) Appearance.distance(appearance, look) else 0f
        val visible = maskBox != null && area > LOST_AREA * median && (prompt.detection != null || lookDistance < KEEP_LOOK)
        if (visible) {
            var nb = maskBox!!
            prompt.detection?.let { nb = (nb + it.box) * 0.5f }
            if (!first) velocity = velocity * 0.6f + (nb - box) * 0.4f
            box = nb
            lost = 0
            areas.addLast(area)
            if (areas.size > 10) areas.removeFirst()
            appearance = Appearance.blend(appearance, look, if (appearance == null) 0f else 0.85f)
        } else {
            lost++
            box = predicted
            velocity = velocity * 0.9f
        }
        return visible
    }

    /** Lage aus einer gespeicherten Berechnung übernehmen (Geschwindigkeit und Verlust zurückgesetzt). */
    fun moveTo(b: Box) {
        box = b
        velocity = Box.ZERO
        lost = 0
    }

    /**
     * Neuer Verfolger ab dem aktuellen Stand (Rahmen, Aussehen, Flächenverlauf), ohne Geschwindigkeit
     * – für die Gegenrichtung ab dem Auswahlbild.
     */
    fun fork(): CutoutTracker = CutoutTracker(box, classId).also { t ->
        t.appearance = appearance
        t.areas.addAll(areas)
    }

    companion object {
        const val GATE = 0.6f
        const val GATE_GROWTH = 0.25f
        const val REACQUIRE_LOOK = 0.45f
        const val KEEP_LOOK = 0.65f
        const val LOST_AREA = 0.15f
        /** So viele Bilder wird ohne Erkennung mit der Vorhersage weitergesucht. */
        const val MAX_PREDICT = 15
    }
}

/**
 * Bildausschnitt für die Segmentierung: der Objektrahmen mit Rand, mindestens [minSize] Punkte. Das
 * Segmentierungsmodell sieht so das Objekt groß (feinere Kanten als bei einem Gesamtbild).
 */
object CropPlanner {
    fun cropFor(box: Box, w: Int, h: Int, pad: Float = 0.35f, minSize: Float = 96f): Box {
        val sw = max(minSize, box.width * (1 + 2 * pad))
        val sh = max(minSize, box.height * (1 + 2 * pad))
        val x0 = max(0f, box.cx - sw / 2).roundToInt()
        val y0 = max(0f, box.cy - sh / 2).roundToInt()
        val x1 = min(w.toFloat(), box.cx + sw / 2).roundToInt()
        val y1 = min(h.toFloat(), box.cy + sh / 2).roundToInt()
        return Box(x0.toFloat(), y0.toFloat(), max(x0 + 1, x1).toFloat(), max(y0 + 1, y1).toFloat())
    }

    /** Größe des Ausschnitts beim Rendern für das Modell: längste Seite [edge]. */
    fun inputSize(crop: Box, edge: Int = SamGeometry.INPUT): Pair<Int, Int> {
        val s = edge / max(crop.width, crop.height)
        return max(1, (crop.width * s).roundToInt()) to max(1, (crop.height * s).roundToInt())
    }
}

/** Koordinaten des Segmentierungsmodells (MobileSAM): Eingabe 1024 × 1024, Vorwissen 256 × 256. */
object SamGeometry {
    const val INPUT = 1024
    const val LOW_RES = 256

    /**
     * Vorwissen für das Modell: die Maske des vorigen Bilds ([prev], in dessen Ausschnitt [prevCrop])
     * auf den neuen Ausschnitt [crop] umgerechnet, im 256 × 256-Raster des Modells (Ausschnitt oben
     * links auf 1024 skaliert), als Logits (innen +8, außen −8).
     */
    fun prior(prev: SoftMask, prevCrop: Box, crop: Box): FloatArray {
        val out = FloatArray(LOW_RES * LOW_RES) { -8f }
        val s = INPUT / max(crop.width, crop.height)
        val cell = INPUT / LOW_RES.toFloat()
        for (gy in 0 until LOW_RES) {
            val py = crop.y0 + (gy + 0.5f) * cell / s
            if (py >= crop.y1) break
            for (gx in 0 until LOW_RES) {
                val px = crop.x0 + (gx + 0.5f) * cell / s
                if (px >= crop.x1) break
                val v = prev.sample((px - prevCrop.x0) / prevCrop.width, (py - prevCrop.y0) / prevCrop.height)
                out[gy * LOW_RES + gx] = v * 16f - 8f
            }
        }
        return out
    }

    /** Punkt im Analysebild → Modellkoordinate im Ausschnitt. */
    fun toInput(x: Float, y: Float, crop: Box): Pair<Float, Float> {
        val s = INPUT / max(crop.width, crop.height)
        return (x - crop.x0) * s to (y - crop.y0) * s
    }
}

/**
 * Weiche Maske 0 … 1 (Bytes 0 … 255, Zeilen von oben) über einem Ausschnitt. Wird pro Quellbild
 * gespeichert und beim Rendern auf der GPU verfeinert.
 */
class SoftMask(val width: Int, val height: Int, val data: ByteArray = ByteArray(width * height)) {
    operator fun get(x: Int, y: Int): Int = data[y * width + x].toInt() and 0xff

    /** Bilinear bei normierten Koordinaten u, v (0 … 1); außerhalb 0. */
    fun sample(u: Float, v: Float): Float {
        if (u < 0f || v < 0f || u >= 1f || v >= 1f) return 0f
        val fx = u * width - 0.5f
        val fy = v * height - 0.5f
        val x0 = fx.toInt().coerceIn(0, width - 1)
        val y0 = fy.toInt().coerceIn(0, height - 1)
        val x1 = (x0 + 1).coerceAtMost(width - 1)
        val y1 = (y0 + 1).coerceAtMost(height - 1)
        val ax = (fx - x0).coerceIn(0f, 1f)
        val ay = (fy - y0).coerceIn(0f, 1f)
        val top = this[x0, y0] * (1 - ax) + this[x1, y0] * ax
        val bottom = this[x0, y1] * (1 - ax) + this[x1, y1] * ax
        return (top * (1 - ay) + bottom * ay) / 255f
    }

    fun area(threshold: Int = 128): Int = data.count { (it.toInt() and 0xff) >= threshold }

    /** Rahmen der Punkte ≥ Schwelle in Maskenkoordinaten (null = leer). */
    fun bounds(threshold: Int = 128): IntArray? {
        var x0 = width; var y0 = height; var x1 = -1; var y1 = -1
        for (y in 0 until height) for (x in 0 until width) {
            if (this[x, y] >= threshold) {
                if (x < x0) x0 = x
                if (x > x1) x1 = x
                if (y < y0) y0 = y
                if (y > y1) y1 = y
            }
        }
        return if (x1 < 0) null else intArrayOf(x0, y0, x1 + 1, y1 + 1)
    }

    companion object {
        /**
         * Aus Logits des Modells ([w] × [h]) auf höchstens [maxEdge] Punkte verkleinert (Flächenmittel
         * der Wahrscheinlichkeiten – weiche, kantengenaue Ränder).
         */
        fun fromLogits(logits: FloatArray, w: Int, h: Int, maxEdge: Int): SoftMask {
            val f = min(1f, maxEdge / max(w, h).toFloat())
            val mw = max(1, (w * f).roundToInt())
            val mh = max(1, (h * f).roundToInt())
            val out = SoftMask(mw, mh)
            for (my in 0 until mh) {
                val sy0 = my * h / mh
                val sy1 = max(sy0 + 1, (my + 1) * h / mh)
                for (mx in 0 until mw) {
                    val sx0 = mx * w / mw
                    val sx1 = max(sx0 + 1, (mx + 1) * w / mw)
                    var sum = 0f
                    for (sy in sy0 until sy1) for (sx in sx0 until sx1) sum += sigmoid(logits[sy * w + sx])
                    out.data[my * mw + mx] = (sum / ((sy1 - sy0) * (sx1 - sx0)) * 255f).roundToInt().coerceIn(0, 255).toByte()
                }
            }
            return out
        }

        private fun sigmoid(x: Float): Float = 1f / (1f + exp(-x))
    }
}

/** Nachbearbeitung der Rohmaske (vor dem Speichern). */
object MaskOps {
    /**
     * Behält nur zusammenhängende Flächen, die den Rahmen [keep] (in Maskenkoordinaten) berühren –
     * versprengte Flecken (andere Objekte, Hintergrund) fallen weg, ohne Teile des Objekts zu verlieren.
     */
    fun keepComponents(mask: SoftMask, keep: Box, threshold: Int = 128): SoftMask {
        val w = mask.width
        val h = mask.height
        val label = IntArray(w * h)
        var next = 1
        val touches = HashSet<Int>()
        val stack = IntArray(w * h)
        for (start in 0 until w * h) {
            if (label[start] != 0 || (mask.data[start].toInt() and 0xff) < threshold) continue
            var sp = 0
            stack[sp++] = start
            label[start] = next
            var touching = false
            while (sp > 0) {
                val p = stack[--sp]
                val x = p % w
                val y = p / w
                if (x >= keep.x0 && x < keep.x1 && y >= keep.y0 && y < keep.y1) touching = true
                for (q in intArrayOf(p - 1, p + 1, p - w, p + w)) {
                    if (q < 0 || q >= w * h) continue
                    if ((q == p - 1 && x == 0) || (q == p + 1 && x == w - 1)) continue
                    if (label[q] == 0 && (mask.data[q].toInt() and 0xff) >= threshold) {
                        label[q] = next
                        stack[sp++] = q
                    }
                }
            }
            if (touching) touches += next
            next++
        }
        val out = SoftMask(w, h, mask.data.copyOf())
        for (i in 0 until w * h) {
            val l = label[i]
            if (l != 0 && l !in touches) out.data[i] = 0
            // Weicher Rand (unter der Schwelle) neben entfernten Flächen ebenfalls entfernen
            if (l == 0 && (out.data[i].toInt() and 0xff) > 0 && !nearKept(label, touches, i, w, h)) out.data[i] = 0
        }
        return out
    }

    private fun nearKept(label: IntArray, keep: Set<Int>, i: Int, w: Int, h: Int): Boolean {
        val x = i % w
        val y = i / w
        for (dy in -2..2) for (dx in -2..2) {
            val xx = x + dx
            val yy = y + dy
            if (xx < 0 || yy < 0 || xx >= w || yy >= h) continue
            if (label[yy * w + xx] in keep) return true
        }
        return false
    }

    /**
     * Malt einen Pinselstrich ([points] in Maskenkoordinaten, Radius [radius] Punkte) in die Maske:
     * hinzufügen (255) oder entfernen (0), mit 1 Punkt weichem Rand.
     */
    fun paint(mask: SoftMask, points: List<Pair<Float, Float>>, radius: Float, add: Boolean) {
        if (points.isEmpty()) return
        val segs = if (points.size == 1) listOf(points[0] to points[0]) else points.zipWithNext()
        for ((a, b) in segs) {
            val x0 = (min(a.first, b.first) - radius - 1).toInt().coerceAtLeast(0)
            val x1 = (max(a.first, b.first) + radius + 1).toInt().coerceAtMost(mask.width - 1)
            val y0 = (min(a.second, b.second) - radius - 1).toInt().coerceAtLeast(0)
            val y1 = (max(a.second, b.second) + radius + 1).toInt().coerceAtMost(mask.height - 1)
            for (y in y0..y1) for (x in x0..x1) {
                val d = distanceToSegment(x + 0.5f, y + 0.5f, a, b)
                val cover = (radius + 0.5f - d).coerceIn(0f, 1f)
                if (cover <= 0f) continue
                val i = y * mask.width + x
                val old = mask.data[i].toInt() and 0xff
                val v = if (add) max(old, (cover * 255).roundToInt()) else min(old, ((1f - cover) * 255).roundToInt())
                mask.data[i] = v.toByte()
            }
        }
    }

    fun distanceToSegment(px: Float, py: Float, a: Pair<Float, Float>, b: Pair<Float, Float>): Float {
        val dx = b.first - a.first
        val dy = b.second - a.second
        val len2 = dx * dx + dy * dy
        val t = if (len2 <= 1e-6f) 0f else (((px - a.first) * dx + (py - a.second) * dy) / len2).coerceIn(0f, 1f)
        return hypot(px - (a.first + t * dx), py - (a.second + t * dy))
    }

    /**
     * Überträgt Punkte einer Korrektur vom Objektrahmen [from] (Bild der Korrektur) auf den Rahmen
     * [to] eines Nachbarbilds: gleiche Lage relativ zum Objekt (Verschiebung und Größe).
     */
    fun carry(points: List<Pair<Float, Float>>, from: Box, to: Box): List<Pair<Float, Float>> {
        val sx = if (from.width > 0f) to.width / from.width else 1f
        val sy = if (from.height > 0f) to.height / from.height else 1f
        return points.map { (x, y) -> to.x0 + (x - from.x0) * sx to to.y0 + (y - from.y0) * sy }
    }

    /** Gewicht einer übertragenen Korrektur nach [distance] Bildern (1 am Korrekturbild, 0 außerhalb [spread]). */
    fun carryWeight(distance: Int, spread: Int): Float =
        if (spread <= 0) (if (distance == 0) 1f else 0f) else (1f - abs(distance).toFloat() / (spread + 1)).coerceIn(0f, 1f)
}
