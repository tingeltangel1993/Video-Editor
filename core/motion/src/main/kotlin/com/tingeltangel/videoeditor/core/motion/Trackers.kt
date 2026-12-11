package com.tingeltangel.videoeditor.core.motion

import com.tingeltangel.videoeditor.core.model.Mat3
import com.tingeltangel.videoeditor.core.model.Quads
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Kamerabewegung zwischen zwei aufeinanderfolgenden Bildern (für die Stabilisierung): gleichmäßig
 * verteilte Shi-Tomasi-Merkmale, Lucas-Kanade mit Vorwärts-Rückwärts-Prüfung, robuste Ähnlichkeit
 * (Verschiebung, Drehung, Zoom) per RANSAC – bewegte Objekte im Bild fallen als Ausreißer heraus.
 */
object CameraMotion {
    /**
     * Bewegung von [prev] nach [cur] in normierten Koordinaten (Ursprung Bildmitte, Einheit =
     * Bildhöhe, y nach unten): Abbildung „Punkt im vorigen Bild → derselbe Punkt im aktuellen“.
     */
    class Step(val dx: Double, val dy: Double, val angle: Double, val scale: Double, val inliers: Int, val tracked: Int, val valid: Boolean)

    fun estimate(prev: Pyramid, cur: Pyramid, maxFeatures: Int = 220): Step {
        val img = prev.images[0]
        val corners = Features.detectSpread(img, maxFeatures, minDistance = max(6f, img.height / 40f), gradients = prev.gradX[0] to prev.gradY[0])
        if (corners.size < 8) return Step(0.0, 0.0, 0.0, 1.0, 0, corners.size, false)
        val px = FloatArray(corners.size) { corners[it].x }
        val py = FloatArray(corners.size) { corners[it].y }
        val flow = OpticalFlow.trackChecked(prev, cur, px, py, radius = 7, maxFbError = 1f)
        val idx = flow.ok.indices.filter { flow.ok[it] }
        if (idx.size < 8) return Step(0.0, 0.0, 0.0, 1.0, 0, idx.size, false)
        val h = img.height.toFloat()
        val cx = img.width / 2f
        val cy = img.height / 2f
        val sx = FloatArray(idx.size) { (px[idx[it]] - cx) / h }
        val sy = FloatArray(idx.size) { (py[idx[it]] - cy) / h }
        val dx = FloatArray(idx.size) { (flow.x[idx[it]] - cx) / h }
        val dy = FloatArray(idx.size) { (flow.y[idx[it]] - cy) / h }
        // Schwelle: etwa 1,5 Pixel der Analysegröße
        val fit = Estimation.fit(MotionModel.SIMILARITY, sx, sy, dx, dy, threshold = 1.5 / h) ?: return Step(0.0, 0.0, 0.0, 1.0, 0, idx.size, false)
        val p = Estimation.similarityParams(fit.model)
        val enough = fit.inlierCount >= max(8, idx.size / 4)
        return Step(p[0], p[1], p[2], p[3], fit.inlierCount, idx.size, enough)
    }
}

/** Verfahren des Motion Trackings (Daten siehe Modell). */
enum class TrackerKind { POINT, OBJECT, PLANAR }

/**
 * Verfolgt eine Bildstelle Bild für Bild. Zustand: aktuelles Viereck (Pixel der Analysegröße) und
 * die zuletzt verfolgten Merkmale. Eine Instanz läuft in eine Richtung (vorwärts oder rückwärts –
 * die Bilder werden einfach in umgekehrter Reihenfolge übergeben).
 *
 * - **Punkt:** Merkmale im Suchbereich um den Punkt, robuste Verschiebung (Median); bei
 *   strukturarmen Stellen das Fenster um den Punkt selbst.
 * - **Objekt:** Merkmale im Rechteck, robuste Ähnlichkeit (Lage, Größe, Drehung) per RANSAC,
 *   regelmäßig neu erkannt (Aussehen ändert sich).
 * - **Fläche (Planar):** Merkmale in der Fläche, Homographie per RANSAC (Perspektive), dann direkte
 *   Ausrichtung gegen die Referenzansicht der Fläche ([PlanarTemplate]) gegen Drift. Verlust, wenn
 *   die Fläche nicht mehr zur Referenz passt (verdeckt, aus dem Bild).
 */
class SurfaceTracker(
    val kind: TrackerKind,
    start: Pyramid,
    startQuad: DoubleArray,
    /** Bild und Viereck der Referenzansicht (Planar: Vorlage gegen Drift); null = [start]. */
    reference: Pyramid? = null,
    referenceQuad: DoubleArray? = null,
) {
    class Step(val quad: DoubleArray, val ok: Boolean, val quality: Float, val features: Int)

    var quad: DoubleArray = startQuad.copyOf()
        private set
    private var fx = FloatArray(0)
    private var fy = FloatArray(0)
    private var sinceDetect = 0
    private val template: PlanarTemplate? = if (kind == TrackerKind.PLANAR) PlanarTemplate.create(reference ?: start, referenceQuad ?: startQuad) else null
    /** Planar: Homographie Referenz-Viereck → aktuelles Bild. */
    private val refQuad = (referenceQuad ?: startQuad).copyOf()
    private var targetFeatures = 0

    init { detect(start) }

    private fun detect(img: Pyramid) {
        val base = img.images[0]
        val q = when (kind) {
            TrackerKind.POINT -> quad
            else -> quad
        }
        val inside = PlanarTemplate.insideTest(q)
        val size = Quads.size(q)
        val minDist = when (kind) {
            TrackerKind.POINT -> max(2f, (size / 6).toFloat())
            else -> max(3f, (size / 18).toFloat())
        }
        val corners = Features.detect(
            base, maxCount = if (kind == TrackerKind.POINT) 40 else 160, quality = 0.005f, minDistance = minDist, border = 8,
            accept = { x, y -> inside(x.toDouble(), y.toDouble()) },
            gradients = img.gradX[0] to img.gradY[0],
        )
        fx = FloatArray(corners.size) { corners[it].x }
        fy = FloatArray(corners.size) { corners[it].y }
        targetFeatures = max(targetFeatures, corners.size)
        sinceDetect = 0
    }

    /** Ein Bild weiter: [prev] ist das zuletzt verarbeitete, [cur] das neue Bild. */
    fun step(prev: Pyramid, cur: Pyramid): Step {
        if (fx.size < minFeatures()) detect(prev)
        val result = when (kind) {
            TrackerKind.POINT -> stepPoint(prev, cur)
            TrackerKind.OBJECT -> stepObject(prev, cur)
            TrackerKind.PLANAR -> stepPlanar(prev, cur)
        }
        if (result.ok) {
            quad = result.quad
            sinceDetect++
            val refresh = when (kind) {
                TrackerKind.POINT -> fx.size < 4 || sinceDetect >= 8
                TrackerKind.OBJECT -> fx.size < targetFeatures / 2 || sinceDetect >= 10
                TrackerKind.PLANAR -> fx.size < max(12, targetFeatures * 6 / 10)
            }
            if (refresh) detect(cur)
        }
        return result
    }

    private fun minFeatures() = when (kind) {
        TrackerKind.POINT -> 1
        TrackerKind.OBJECT -> 4
        TrackerKind.PLANAR -> 8
    }

    private fun keep(flow: OpticalFlow.Result, mask: BooleanArray?) {
        val idx = flow.ok.indices.filter { flow.ok[it] && (mask == null || mask[it]) }
        fx = FloatArray(idx.size) { flow.x[idx[it]] }
        fy = FloatArray(idx.size) { flow.y[idx[it]] }
    }

    private fun stepPoint(prev: Pyramid, cur: Pyramid): Step {
        val c = Quads.center(quad)
        val size = Quads.size(quad)
        // Der Punkt selbst (großes Fenster) und die Merkmale ringsum
        val n = fx.size
        val px = FloatArray(n + 1) { if (it < n) fx[it] else c[0].toFloat() }
        val py = FloatArray(n + 1) { if (it < n) fy[it] else c[1].toFloat() }
        val flow = OpticalFlow.trackChecked(prev, cur, px, py, radius = 9, maxFbError = 1.2f)
        val dxs = ArrayList<Float>()
        val dys = ArrayList<Float>()
        for (i in 0..n) if (flow.ok[i]) { dxs += flow.x[i] - px[i]; dys += flow.y[i] - py[i] }
        if (dxs.isEmpty()) return Step(quad, false, 0f, 0)
        val mdx = median(dxs)
        val mdy = median(dys)
        // Nur Merkmale, die mit der Mehrheit wandern
        val tol = max(1.5f, (size / 20).toFloat())
        val agree = BooleanArray(n + 1) { flow.ok[it] && hypot(flow.x[it] - px[it] - mdx, flow.y[it] - py[it] - mdy) <= tol }
        val count = agree.count { it }
        val sub = OpticalFlow.Result(flow.x.copyOf(n), flow.y.copyOf(n), flow.ok.copyOf(n), flow.error.copyOf(n))
        keep(sub, agree.copyOf(n))
        val q = DoubleArray(8) { if (it % 2 == 0) quad[it] + mdx else quad[it] + mdy }
        val quality = count / (n + 1f)
        return Step(q, insideImage(cur, q), quality, count)
    }

    private fun stepObject(prev: Pyramid, cur: Pyramid): Step {
        if (fx.size < 4) return Step(quad, false, 0f, fx.size)
        val flow = OpticalFlow.trackChecked(prev, cur, fx, fy, radius = 7, maxFbError = 1f)
        val idx = flow.ok.indices.filter { flow.ok[it] }
        if (idx.size < 4) return Step(quad, false, 0f, idx.size)
        val sx = FloatArray(idx.size) { fx[idx[it]] }
        val sy = FloatArray(idx.size) { fy[idx[it]] }
        val dx = FloatArray(idx.size) { flow.x[idx[it]] }
        val dy = FloatArray(idx.size) { flow.y[idx[it]] }
        val fit = Estimation.fit(MotionModel.SIMILARITY, sx, sy, dx, dy, threshold = max(1.5, Quads.size(quad) / 40)) ?: return Step(quad, false, 0f, idx.size)
        val q = Quads.map(fit.model, quad) ?: return Step(quad, false, 0f, idx.size)
        val mask = BooleanArray(fx.size)
        idx.forEachIndexed { k, i -> mask[i] = fit.inliers[k] }
        keep(flow, mask)
        val ratio = fit.inlierCount / fx.size.coerceAtLeast(1).toFloat()
        val ok = fit.inlierCount >= 4 && ratio >= 0.25f && insideImage(cur, q) && Quads.isConvex(q)
        return Step(q, ok, ratio, fit.inlierCount)
    }

    private fun stepPlanar(prev: Pyramid, cur: Pyramid): Step {
        val homRefPrev = Mat3.quadToQuad(refQuad, quad) ?: return Step(quad, false, 0f, 0)
        var estimate: Mat3? = null
        var inliers = 0
        var ratio = 0f
        if (fx.size >= 4) {
            val flow = OpticalFlow.trackChecked(prev, cur, fx, fy, radius = 7, maxFbError = 1f)
            val idx = flow.ok.indices.filter { flow.ok[it] }
            if (idx.size >= 6) {
                val sx = FloatArray(idx.size) { fx[idx[it]] }
                val sy = FloatArray(idx.size) { fy[idx[it]] }
                val dx = FloatArray(idx.size) { flow.x[idx[it]] }
                val dy = FloatArray(idx.size) { flow.y[idx[it]] }
                val fit = Estimation.fit(MotionModel.HOMOGRAPHY, sx, sy, dx, dy, threshold = 2.0)
                if (fit != null) {
                    estimate = (fit.model * homRefPrev).normalized()
                    inliers = fit.inlierCount
                    ratio = fit.inlierCount / fx.size.toFloat()
                    val mask = BooleanArray(fx.size)
                    idx.forEachIndexed { k, i -> mask[i] = fit.inliers[k] }
                    keep(flow, mask)
                } else keep(flow, null)
            } else keep(flow, null)
        }
        // Ohne verlässliche Merkmale: von der letzten Lage aus direkt ausrichten
        val start = estimate ?: homRefPrev
        val tpl = template
        var h = start
        var quality = ratio
        if (tpl != null) {
            val before = tpl.score(cur, start)
            val refined = tpl.align(cur, start)
            if (refined.homography.isFinite && refined.ncc >= before - 0.01) {
                h = refined.homography
                quality = refined.ncc.toFloat()
            } else quality = before.toFloat()
        }
        val q = Quads.map(h, refQuad) ?: return Step(quad, false, 0f, inliers)
        val plausible = Quads.isConvex(q) && Quads.size(q) > 4 && Quads.size(q) < 4 * Quads.size(refQuad) + 4 * Quads.size(quad) &&
            overlapsImage(cur, q)
        val ok = plausible && if (tpl != null) quality >= MIN_PLANAR_NCC else (inliers >= 8 && ratio >= 0.3f)
        return Step(q, ok, quality, inliers)
    }

    private fun insideImage(img: Pyramid, q: DoubleArray): Boolean {
        val c = Quads.center(q)
        return img.images[0].inside(c[0].toFloat(), c[1].toFloat())
    }

    private fun overlapsImage(img: Pyramid, q: DoubleArray): Boolean {
        val w = img.images[0].width; val h = img.images[0].height
        var minX = Double.MAX_VALUE; var minY = Double.MAX_VALUE; var maxX = -Double.MAX_VALUE; var maxY = -Double.MAX_VALUE
        for (i in 0..3) {
            minX = min(minX, q[i * 2]); maxX = max(maxX, q[i * 2]); minY = min(minY, q[i * 2 + 1]); maxY = max(maxY, q[i * 2 + 1])
        }
        val ix = min(maxX, w.toDouble()) - max(minX, 0.0)
        val iy = min(maxY, h.toDouble()) - max(minY, 0.0)
        if (ix <= 0 || iy <= 0) return false
        val area = (maxX - minX) * (maxY - minY)
        return ix * iy >= 0.2 * area
    }

    companion object {
        /** Mindestanteil der Fläche, der zur Referenzansicht passen muss (siehe [PlanarTemplate.score]). */
        const val MIN_PLANAR_NCC = 0.5f

        private fun median(v: List<Float>): Float {
            val s = v.sorted()
            return if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2
        }

        @Suppress("unused")
        private fun distance(ax: Double, ay: Double, bx: Double, by: Double) = sqrt((ax - bx) * (ax - bx) + (ay - by) * (ay - by))
    }
}
