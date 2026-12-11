package com.tingeltangel.videoeditor.core.model

import kotlinx.serialization.Serializable
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Digitale Bildstabilisierung eines Video-Clips (Einstellungen je Clip, Bewegungsdaten im Projekt).
 *
 * Ablauf: Die Analyse misst Bild für Bild die Kamerabewegung als Ähnlichkeit (Verschiebung, Drehung,
 * Zoom; [MotionAnalysis]). Daraus entsteht der Kamerapfad; [StabilizationSolver] glättet ihn
 * zeitlich (gewollte Schwenks und Fahrten bleiben, Zittern verschwindet), berechnet je Bild die
 * Korrektur und einen für den ganzen Clip gleichbleibenden Zoom, der schwarze Ränder verhindert.
 * Vorschau und Export wenden dieselbe Korrektur an ([StabilizationSolver.sourceMatrix]).
 */
@Serializable
data class Stabilization(
    /** Stärke 0…1 (0 = aus): Anteil der geglätteten Korrektur. */
    val strength: Float = 0.5f,
    /** Bewegungs-Glättung 0…1: Zeitfenster der Glättung (kurz = folgt schneller, lang = ruhiger). */
    val smoothing: Float = 0.5f,
    val horizontal: Boolean = true,
    val vertical: Boolean = true,
    val rotation: Boolean = true,
    /** Automatischer Bildausschnitt: Zoom so, dass keine Ränder sichtbar werden. */
    val autoCrop: Boolean = true,
    /** Zuschnitt: höchstens so viel darf abgeschnitten werden (0,2 = Zoom bis 120 %). */
    val maxCrop: Float = 0.2f,
    /** Manueller Zoom (1 = 100 %); mit [autoCrop] ein Mindestwert. */
    val zoom: Float = 1f,
    /** Gemessene Kamerabewegung (null = noch nicht analysiert). */
    val analysis: MotionAnalysis? = null,
) {
    val isActive: Boolean get() = strength > 0f && analysis != null

    fun clamped() = copy(
        strength = strength.coerceIn(0f, 1f),
        smoothing = smoothing.coerceIn(0f, 1f),
        maxCrop = maxCrop.coerceIn(0f, MAX_CROP),
        zoom = zoom.coerceIn(1f, MAX_ZOOM),
    )

    companion object {
        const val MAX_CROP = 0.5f
        const val MAX_ZOOM = 2f
        val STRENGTH_PRESETS = listOf(0f, 0.25f, 0.5f, 0.75f, 1f)
    }
}

/**
 * Gemessene Kamerabewegung eines Quellabschnitts. Je Bild k (ab 1) die Bewegung von Bild k−1 nach k
 * als Ähnlichkeit in normierten Koordinaten (Ursprung Bildmitte, Einheit = Bildhöhe, y nach unten):
 * dx, dy, Drehung (Bogenmaß), Zoom − 1. Nicht messbare Übergänge (Szenenwechsel, Schwarzbild) als NaN.
 */
@Serializable
data class MotionAnalysis(
    val assetId: String,
    /** Quellzeit des ersten Bilds. */
    val startUs: Long,
    /** Quellzeit des letzten Bilds. */
    val endUs: Long,
    /** Bildseitenverhältnis der Quelle (Breite/Höhe, wie angezeigt). */
    val aspect: Float,
    /** Analysegröße (Pixel der längeren Kante), nur zur Information. */
    val analysisEdge: Int = 0,
    /** Bildzeiten relativ zu [startUs] (int32, µs, [Packed]). */
    val times: String,
    /** Je Bild 4 Werte (float32, [Packed]): dx, dy, Drehung, Zoom − 1. */
    val steps: String,
) {
    val frameCount: Int get() = Packed.ints(times).size

    /** true, wenn die Analyse den Quellabschnitt [fromUs]…[toUs] (bis auf ein Bild) abdeckt. */
    fun covers(fromUs: Long, toUs: Long, toleranceUs: Long = 70_000): Boolean = startUs <= fromUs + toleranceUs && endUs >= toUs - toleranceUs
}

/** Art der Bewegung in einem Abschnitt – zur Anzeige und für die angepasste Glättung. */
enum class MotionKind(val label: String) {
    STEADY("Ruhig"),
    SHAKE("Verwacklung"),
    PAN("Schwenk"),
    TRAVEL("Gleichmäßige Fahrt"),
    SUDDEN("Plötzliche Bewegung"),
}

object StabilizationSolver {
    /** Ergebnis für eine Analyse und Einstellungen. */
    class Solution(
        /** Je Bild: Korrektur (Rohbild → stabilisiert) in normierten Koordinaten. */
        val corrections: Array<Mat3>,
        /** Gleichbleibender Zoom des Clips (≥ 1). */
        val zoom: Double,
        /** Benötigter Zoom ohne Begrenzung (Anzeige: wie viel Zuschnitt nötig wäre). */
        val requiredZoom: Double,
        /** true, wenn die Korrektur wegen des Zuschnitt-Limits abgeschwächt wurde. */
        val limited: Boolean,
        val kinds: Array<MotionKind>,
        val timesUs: IntArray,
        val startUs: Long,
        val aspect: Double,
    ) {
        fun frameAt(sourceUs: Long): Int = Packed.nearest(timesUs, sourceUs - startUs).coerceAtLeast(0)

        /** Anteile der Bewegungsarten (für die Anzeige). */
        fun kindShares(): Map<MotionKind, Float> {
            if (kinds.isEmpty()) return emptyMap()
            return kinds.groupingBy { it }.eachCount().mapValues { it.value / kinds.size.toFloat() }
        }
    }

    private val cache = object : LinkedHashMap<Any, Solution>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Any, Solution>?) = size > 12
    }

    /** Lösung (zwischengespeichert je Analyse und Einstellungen); null ohne Analyse. */
    fun solve(s: Stabilization): Solution? {
        val a = s.analysis ?: return null
        val key = s.copy(analysis = null) to (a.steps to a.times)
        synchronized(cache) { cache[key]?.let { return it } }
        val solution = compute(a, s.clamped()) ?: return null
        synchronized(cache) { cache[key] = solution }
        return solution
    }

    /**
     * Abbildung Ausgabe-UV → Quell-UV (0…1, y nach unten) für die Quellzeit [sourceUs]: so tastet die
     * GPU das Rohbild ab. null, wenn keine Stabilisierung wirkt.
     */
    fun sourceMatrix(s: Stabilization?, sourceUs: Long): Mat3? {
        if (s == null || !s.isActive) return null
        val sol = solve(s) ?: return null
        if (sol.corrections.isEmpty()) return null
        val k = sol.frameAt(sourceUs)
        val corr = sol.corrections[k]
        val a = sol.aspect
        // uv → normiert (Mitte, Einheit Höhe) → /Zoom → Korrektur⁻¹ → uv
        val toNorm = Mat3.of(a, 0.0, -a / 2, 0.0, 1.0, -0.5, 0.0, 0.0, 1.0)
        val toUv = Mat3.of(1 / a, 0.0, 0.5, 0.0, 1.0, 0.5, 0.0, 0.0, 1.0)
        val inv = corr.inverse() ?: return null
        return (toUv * inv * Mat3.scale(1 / sol.zoom) * toNorm).normalized()
    }

    // region Berechnung

    private class Path(val tx: DoubleArray, val ty: DoubleArray, val angle: DoubleArray, val logScale: DoubleArray)

    private fun compute(a: MotionAnalysis, s: Stabilization): Solution? {
        val times = Packed.ints(a.times)
        val steps = Packed.floats(a.steps)
        val n = times.size
        if (n == 0 || steps.size < n * 4) return null
        val aspect = a.aspect.toDouble().takeIf { it.isFinite() && it > 0 } ?: (16.0 / 9)
        val duration = max(1, times.last() - times.first()) / 1e6
        val fps = if (n > 1) (n - 1) / duration else 30.0

        // Rohpfad P_k (Bild 0 → Bild k) und Abschnitte zwischen nicht messbaren Übergängen
        val raw = Path(DoubleArray(n), DoubleArray(n), DoubleArray(n), DoubleArray(n))
        val segmentStart = IntArray(n)
        var p = Mat3.IDENTITY
        var seg = 0
        var lastAngle = 0.0
        for (k in 0 until n) {
            if (k > 0) {
                val o = k * 4
                val dx = steps[o].toDouble(); val dy = steps[o + 1].toDouble()
                val da = steps[o + 2].toDouble(); val ds = steps[o + 3].toDouble()
                if (dx.isNaN() || dy.isNaN() || da.isNaN() || ds.isNaN()) {
                    // Neuer Abschnitt: Pfad beginnt neu (keine Glättung über einen Szenenwechsel)
                    seg = k
                    p = Mat3.IDENTITY
                    lastAngle = 0.0
                } else {
                    p = (Mat3.similarity(dx, dy, da, 1 + ds) * p).normalized()
                }
            }
            segmentStart[k] = seg
            raw.tx[k] = p[2]; raw.ty[k] = p[5]
            var ang = atan2(p[3], p[0])
            // Winkel stetig halten
            while (ang - lastAngle > PI) ang -= 2 * PI
            while (ang - lastAngle < -PI) ang += 2 * PI
            lastAngle = ang
            raw.angle[k] = ang
            raw.logScale[k] = ln(max(1e-6, sqrt(p[0] * p[0] + p[3] * p[3])))
        }

        // Absicht (langsamer Verlauf) und Bewegungsarten
        val sigmaSeconds = 0.15 + 2.6 * s.smoothing * s.smoothing
        val sigma = max(0.5, sigmaSeconds * fps)
        val kinds = Array(n) { MotionKind.STEADY }
        val sudden = DoubleArray(n)
        classify(raw, segmentStart, fps, kinds, sudden)

        // Angepasste Glättung: bei plötzlichen Bewegungen kürzeres Fenster (folgt statt nachzuziehen)
        val localSigma = DoubleArray(n) { sigma / (1 + 4 * sudden[it]) }
        val smooth = Path(
            protectIntent(raw.tx, segmentStart, localSigma, fps, 0.003),
            protectIntent(raw.ty, segmentStart, localSigma, fps, 0.003),
            protectIntent(raw.angle, segmentStart, localSigma, fps, 0.003),
            protectIntent(raw.logScale, segmentStart, localSigma, fps, 0.003),
        )
        val st = s.strength.toDouble()
        fun target(k: Int): Mat3 {
            val tx = if (s.horizontal) raw.tx[k] + st * (smooth.tx[k] - raw.tx[k]) else raw.tx[k]
            val ty = if (s.vertical) raw.ty[k] + st * (smooth.ty[k] - raw.ty[k]) else raw.ty[k]
            val an = if (s.rotation) raw.angle[k] + st * (smooth.angle[k] - raw.angle[k]) else raw.angle[k]
            val ls = raw.logScale[k] + st * (smooth.logScale[k] - raw.logScale[k])
            return Mat3.similarity(tx, ty, an, exp(ls))
        }
        val full = Array(n) { k ->
            val pk = Mat3.similarity(raw.tx[k], raw.ty[k], raw.angle[k], exp(raw.logScale[k]))
            (target(k) * (pk.inverse() ?: Mat3.IDENTITY)).normalized()
        }

        // Zuschnitt: gleichbleibender Zoom, bei Überschreitung des Limits Korrektur abschwächen
        val required = DoubleArray(n) { requiredZoom(full[it], aspect) }
        val needed = required.maxOrNull() ?: 1.0
        val limit = 1.0 + s.maxCrop
        var corrections = full
        var limited = false
        var zoom = needed
        if (s.autoCrop && needed > limit + 1e-6) {
            limited = true
            val lambda = DoubleArray(n) { k -> if (required[k] <= limit) 1.0 else fitLambda(full[k], aspect, limit) }
            // Zeitlich glatt und nie über dem zulässigen Wert (kein Springen der Korrektur)
            val window = max(1, (0.4 * fps).roundToInt())
            val minFiltered = DoubleArray(n) { k -> var m = 1.0; for (j in max(0, k - window)..min(n - 1, k + window)) m = min(m, lambda[j]); m }
            val smoothed = smoothChannel(minFiltered, IntArray(n), DoubleArray(n) { 0.25 * fps })
            val lam = DoubleArray(n) { min(lambda[it], smoothed[it]).coerceIn(0.0, 1.0) }
            corrections = Array(n) { scaleCorrection(full[it], lam[it]) }
            zoom = corrections.maxOf { requiredZoom(it, aspect) }.coerceAtMost(limit)
        }
        val finalZoom = if (s.autoCrop) max(zoom, s.zoom.toDouble()) else s.zoom.toDouble()
        return Solution(corrections, max(1.0, finalZoom), needed, limited, kinds, times, a.startUs, aspect)
    }

    /**
     * Starke Glättung, die gewollte Bewegungen nicht „abkürzt“: Der geglättete Pfad darf sich von
     * der Absicht (Glättung über höchstens 0,25 s – entfernt Zittern ab etwa 2 Hz) nur um ein Maß
     * entfernen, das dem örtlichen Zittern entspricht (dreifache Streuung des schnellen Rests,
     * mindestens [floor]).
     * So beruhigt eine lange Glättung langsames Wanken, folgt aber einem Schwenk, einer Rollbewegung
     * oder einem Anflug, statt ihn am Anfang zu bremsen und am Ende nachzuziehen.
     */
    private fun protectIntent(values: DoubleArray, segmentStart: IntArray, sigma: DoubleArray, fps: Double, floor: Double): DoubleArray {
        val n = values.size
        val strong = smoothChannel(values, segmentStart, sigma)
        val intent = smoothChannel(values, segmentStart, DoubleArray(n) { min(sigma[it], 0.25 * fps) })
        val w = max(1, (0.5 * fps).roundToInt())
        // Örtliche Stärke des Zitterns: schneller Rest um eine sehr kurze Glättung (0,08 s) –
        // gewollte Bewegungen tragen dazu kaum bei, auch nicht an Anfang und Ende
        val quick = smoothChannel(values, segmentStart, DoubleArray(n) { max(0.6, 0.08 * fps) })
        val sq = DoubleArray(n + 1)
        for (k in 0 until n) sq[k + 1] = sq[k] + (values[k] - quick[k]) * (values[k] - quick[k])
        val clamped = DoubleArray(n) { k ->
            val a = max(0, k - w); val b = min(n, k + w + 1)
            val rms = sqrt((sq[b] - sq[a]) / (b - a))
            val limit = max(floor, 3.0 * rms)
            intent[k] + (strong[k] - intent[k]).coerceIn(-limit, limit)
        }
        // Übergänge der Begrenzung weich (kein Knick im Pfad)
        return smoothChannel(clamped, segmentStart, DoubleArray(n) { max(0.5, 0.1 * fps) })
    }

    /** Variabel breiter Gauß je Abschnitt; Ränder linear fortgesetzt (Trends bleiben am Rand erhalten). */
    private fun smoothChannel(values: DoubleArray, segmentStart: IntArray, sigma: DoubleArray): DoubleArray {
        val n = values.size
        val out = DoubleArray(n)
        var k0 = 0
        while (k0 < n) {
            var k1 = k0
            while (k1 + 1 < n && segmentStart[k1 + 1] == segmentStart[k0]) k1++
            val len = k1 - k0 + 1
            // Steigung an den Rändern über ein kurzes Stück
            val edge = min(len - 1, max(1, len / 8))
            val slopeStart = if (len > 1) (values[k0 + edge] - values[k0]) / edge else 0.0
            val slopeEnd = if (len > 1) (values[k1] - values[k1 - edge]) / edge else 0.0
            fun at(j: Int): Double = when {
                j < k0 -> values[k0] + slopeStart * (j - k0)
                j > k1 -> values[k1] + slopeEnd * (j - k1)
                else -> values[j]
            }
            for (k in k0..k1) {
                val sg = sigma[k]
                val r = (3 * sg).toInt().coerceAtLeast(1)
                var sum = 0.0
                var wsum = 0.0
                for (j in k - r..k + r) {
                    val d = (j - k).toDouble()
                    val w = exp(-d * d / (2 * sg * sg))
                    sum += w * at(j); wsum += w
                }
                out[k] = sum / wsum
            }
            k0 = k1 + 1
        }
        return out
    }

    /**
     * Bewegungsarten: Absicht = Glättung über 0,5 s; Verwacklung = schneller Rest um die Absicht;
     * Schwenk = Drehung bzw. waagerechte Bewegung mit gleichmäßiger Geschwindigkeit; Fahrt =
     * gleichmäßige Verschiebung (z. B. Drohne); plötzlich = Sprung der Geschwindigkeit.
     */
    private fun classify(raw: Path, segmentStart: IntArray, fps: Double, kinds: Array<MotionKind>, sudden: DoubleArray) {
        val n = raw.tx.size
        if (n < 3) return
        // Absicht: über 0,25 s geglättet; Zittern: was eine sehr kurze Glättung (0,08 s) entfernt
        val intent = DoubleArray(n) { 0.25 * fps }
        val short = DoubleArray(n) { max(0.6, 0.08 * fps) }
        val ix = smoothChannel(raw.tx, segmentStart, intent)
        val iy = smoothChannel(raw.ty, segmentStart, intent)
        val ia = smoothChannel(raw.angle, segmentStart, intent)
        val iz = smoothChannel(raw.logScale, segmentStart, intent)
        val sx = smoothChannel(raw.tx, segmentStart, short)
        val sy = smoothChannel(raw.ty, segmentStart, short)
        val sa = smoothChannel(raw.angle, segmentStart, short)
        val speed = DoubleArray(n)
        val turn = DoubleArray(n)
        val zoomRate = DoubleArray(n)
        for (k in 1 until n) {
            speed[k] = sqrt((ix[k] - ix[k - 1]) * (ix[k] - ix[k - 1]) + (iy[k] - iy[k - 1]) * (iy[k] - iy[k - 1])) * fps
            turn[k] = abs(ia[k] - ia[k - 1]) * fps * 180 / PI
            zoomRate[k] = abs(iz[k] - iz[k - 1]) * fps
        }
        speed[0] = speed[1]; turn[0] = turn[1]; zoomRate[0] = zoomRate[1]
        val hf = DoubleArray(n) { k ->
            val dx = raw.tx[k] - sx[k]; val dy = raw.ty[k] - sy[k]; val da = (raw.angle[k] - sa[k]) * 0.5
            sqrt(dx * dx + dy * dy + da * da)
        }
        val w = max(1, (0.15 * fps).roundToInt())
        // Plötzlich: einzelner Bildschritt weit über dem Üblichen (Ruck, Stoß)
        val rawSpeed = DoubleArray(n)
        for (k in 1 until n) if (segmentStart[k] == segmentStart[k - 1]) {
            rawSpeed[k] = sqrt((raw.tx[k] - raw.tx[k - 1]) * (raw.tx[k] - raw.tx[k - 1]) + (raw.ty[k] - raw.ty[k - 1]) * (raw.ty[k] - raw.ty[k - 1])) * fps
        }
        val typical = rawSpeed.sorted()[n / 2]
        val threshold = max(1.5, 8 * typical)
        for (k in 0 until n) {
            var r = 0.0; var c = 0
            for (j in max(0, k - w)..min(n - 1, k + w)) { r += hf[j] * hf[j]; c++ }
            r = sqrt(r / c)
            var suddenness = 0.0
            for (j in max(0, k - w)..min(n - 1, k + w)) suddenness = max(suddenness, ((rawSpeed[j] - threshold) / threshold).coerceIn(0.0, 1.0) * 0.7 + if (rawSpeed[j] > threshold) 0.3 else 0.0)
            sudden[k] = suddenness
            kinds[k] = when {
                suddenness > 0.3 -> MotionKind.SUDDEN
                // Zittern: schneller Rest deutlich (> ~0,4 Pixel bei 360 Zeilen) und nicht klein gegen die gewollte Bewegung
                r > 0.0012 && r * fps > 0.3 * speed[k] -> MotionKind.SHAKE
                turn[k] > 3.0 -> MotionKind.PAN
                speed[k] > 0.04 && horizontal(ix, iy, k) -> MotionKind.PAN
                speed[k] > 0.03 || zoomRate[k] > 0.02 -> MotionKind.TRAVEL
                r > 0.0012 -> MotionKind.SHAKE
                else -> MotionKind.STEADY
            }
        }
        val sm = smoothChannel(sudden, segmentStart, DoubleArray(n) { 0.2 * fps })
        for (k in 0 until n) sudden[k] = max(sudden[k], sm[k])
    }

    private fun horizontal(ix: DoubleArray, iy: DoubleArray, k: Int): Boolean {
        val j = if (k + 1 < ix.size) k + 1 else k
        val i = if (j == k) k - 1 else k
        if (i < 0) return false
        return abs(ix[j] - ix[i]) > 2 * abs(iy[j] - iy[i])
    }

    /** Kleinster Zoom, bei dem das korrigierte Bild den ganzen Ausgabeausschnitt füllt. */
    fun requiredZoom(correction: Mat3, aspect: Double): Double {
        val inv = correction.inverse() ?: return Double.MAX_VALUE
        var lo = 1.0
        var hi = 4.0
        if (!covers(inv, aspect, hi)) return hi
        if (covers(inv, aspect, lo)) return lo
        repeat(30) {
            val mid = (lo + hi) / 2
            if (covers(inv, aspect, mid)) hi = mid else lo = mid
        }
        return hi
    }

    private fun covers(inv: Mat3, aspect: Double, zoom: Double): Boolean {
        val hx = aspect / 2 / zoom
        val hy = 0.5 / zoom
        for ((x, y) in listOf(-hx to -hy, hx to -hy, hx to hy, -hx to hy)) {
            val p = inv.map(x, y) ?: return false
            if (abs(p[0]) > aspect / 2 + 1e-9 || abs(p[1]) > 0.5 + 1e-9) return false
        }
        return true
    }

    /** Größter Anteil λ der Korrektur, der mit dem Zoom [limit] ohne Ränder auskommt. */
    private fun fitLambda(c: Mat3, aspect: Double, limit: Double): Double {
        var lo = 0.0
        var hi = 1.0
        repeat(24) {
            val mid = (lo + hi) / 2
            if (requiredZoom(scaleCorrection(c, mid), aspect) <= limit) lo = mid else hi = mid
        }
        return lo
    }

    /** Korrektur mit Anteil [lambda] (0 = keine, 1 = volle) – Parameter der Ähnlichkeit linear skaliert. */
    fun scaleCorrection(c: Mat3, lambda: Double): Mat3 {
        val angle = atan2(c[3], c[0])
        val scale = sqrt(c[0] * c[0] + c[3] * c[3])
        return Mat3.similarity(c[2] * lambda, c[5] * lambda, angle * lambda, exp(ln(scale) * lambda))
    }

    // endregion
}
