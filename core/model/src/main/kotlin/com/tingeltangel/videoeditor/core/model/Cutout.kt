package com.tingeltangel.videoeditor.core.model

import kotlinx.serialization.Serializable

/**
 * „Automatisches Ausschneiden“ eines Videoclips: ein per KI erkanntes Objekt (Person, Tier,
 * Fahrzeug, Gegenstand …) bleibt sichtbar, der übrige Bildinhalt wird durchsichtig.
 *
 * Nicht-destruktiv: Das Originalvideo bleibt unverändert; gespeichert werden nur die Auswahl, die
 * berechneten Masken (eigene Datei, eine Maske je Quellbild, siehe [CutoutAnalysis]), manuelle
 * Korrekturen und die Einstellungen. Ausschalten oder Entfernen stellt den Clip sofort wieder her.
 */
@Serializable
data class Cutout(
    /** Ausgeschaltet: Clip wird vollständig gezeigt, Masken bleiben erhalten. */
    val enabled: Boolean = true,
    val target: CutoutTarget,
    val analysis: CutoutAnalysis? = null,
    val corrections: List<CutoutStroke> = emptyList(),
    val settings: CutoutSettings = CutoutSettings(),
) {
    /** Wirkt im Bild: eingeschaltet und Masken vorhanden. */
    val isActive: Boolean get() = enabled && analysis != null && analysis.frameCount > 0
}

/**
 * Das ausgewählte Objekt: Kategorie, Quellzeit des Auswahlbilds und dessen Begrenzungsrahmen
 * (normiert x0, y0, x1, y1 im Quellbild, y nach unten); bei Auswahl per Tipp zusätzlich der Punkt.
 */
@Serializable
data class CutoutTarget(
    val category: CutoutCategory,
    /** Anzeigename, z. B. „Person 2“, „Hund“, „Kopf von Person 1“, „Auswahl“. */
    val label: String,
    /** COCO-Klasse des Erkennungsmodells (−1 = per Tipp ausgewählt). */
    val classId: Int,
    val refUs: Long,
    val box: List<Float>,
    val point: List<Float>? = null,
)

/** Erkennungskategorien (Gesichter/Köpfe werden aus der Personenerkennung abgeleitet). */
@Serializable
enum class CutoutCategory(val label: String) {
    PERSON("Person"),
    HEAD("Kopf"),
    ANIMAL("Tier"),
    VEHICLE("Fahrzeug"),
    OBJECT("Gegenstand"),
    SELECTION("Auswahl"),
}

/**
 * Ergebnis der Analyse: Maskendatei [maskFile] (im Masken-Ordner der App, unveränderlich – eine
 * neue Berechnung schreibt eine neue Datei) für die Quellzeiten [startUs] … [endUs] des Mediums
 * [assetId]. [frameCount] Masken, davon [lostFrames] ohne sichtbares Objekt (verdeckt/außerhalb).
 */
@Serializable
data class CutoutAnalysis(
    val maskFile: String,
    val assetId: String,
    val startUs: Long,
    val endUs: Long,
    val frameCount: Int,
    val lostFrames: Int = 0,
    /** Analyse vollständig über den ganzen Clip (false = abgebrochen, fortsetzbar). */
    val complete: Boolean = true,
    /** Durchschnittliche Rechenzeit je Bild (ms), zur Anzeige. */
    val msPerFrame: Float = 0f,
) {
    fun covers(fromUs: Long, toUs: Long): Boolean = startUs <= fromUs && endUs >= toUs
}

/**
 * Manuelle Korrektur: Pinselstrich auf dem Quellbild an [sourceUs] – [add] = zur Auswahl hinzufügen,
 * sonst entfernen. Punkte normiert (x, y abwechselnd, y nach unten), Radius relativ zur Bildhöhe.
 * Die Korrektur wirkt auf [spreadFrames] Bilder davor und danach weiter: dort mit der Bewegung des
 * Objekts mitgeführt und als Hinweis an die Segmentierung gegeben.
 */
@Serializable
data class CutoutStroke(
    val id: String,
    val sourceUs: Long,
    val add: Boolean,
    val radius: Float,
    val points: List<Float>,
    val spreadFrames: Int = 15,
)

/** Kanten- und Deckkraft-Einstellungen; wirken in Vorschau und Export gleich (GPU). */
@Serializable
data class CutoutSettings(
    /** Kantenglättung 0 … 1 (glättet treppige Kanten vor der Schwelle). */
    val smoothing: Float = 0.3f,
    /** Weiche Kante 0 … 1 (Auslaufbreite nach außen und innen). */
    val feather: Float = 0.15f,
    /** −1 … 1: Maske verkleinern (negativ) oder erweitern (positiv). */
    val grow: Float = 0f,
    /** Kantenverfeinerung 0 … 1: Maskenkante an den Bildkanten des Originals ausrichten (Haare, Finger). */
    val refine: Float = 0.6f,
    /** Kantenkontrast 0 … 1: weicher Übergang (0) bis harte Kante (1). */
    val contrast: Float = 0.5f,
    /** Deckkraft der Maske 0 … 1: 1 = Hintergrund ganz durchsichtig, 0 = Maske wirkungslos. */
    val opacity: Float = 1f,
) {
    fun clamped() = copy(
        smoothing = smoothing.coerceIn(0f, 1f),
        feather = feather.coerceIn(0f, 1f),
        grow = grow.coerceIn(-1f, 1f),
        refine = refine.coerceIn(0f, 1f),
        contrast = contrast.coerceIn(0f, 1f),
        opacity = opacity.coerceIn(0f, 1f),
    )
}

/** Bearbeitungsfunktionen für die Freistellung eines Clips (reine Funktionen auf der Timeline). */
object CutoutEdits {
    fun supports(clip: Clip): Boolean = clip.type == MediaType.VIDEO

    /** Ändert die Freistellung eines Videoclips; null = keine Änderung (Clip fehlt, gesperrt, gleich). */
    fun update(timeline: Timeline, clipId: String, change: (Cutout?) -> Cutout?): Timeline? =
        MotionEdits.update(timeline, clipId) { clip -> if (supports(clip)) clip.copy(cutout = change(clip.cutout)) else clip }

    fun select(timeline: Timeline, clipId: String, target: CutoutTarget): Timeline? =
        update(timeline, clipId) { old -> Cutout(target = target, settings = old?.settings ?: CutoutSettings()) }

    fun setAnalysis(timeline: Timeline, clipId: String, analysis: CutoutAnalysis?): Timeline? =
        update(timeline, clipId) { it?.copy(analysis = analysis) }

    fun setSettings(timeline: Timeline, clipId: String, settings: CutoutSettings): Timeline? =
        update(timeline, clipId) { it?.copy(settings = settings.clamped()) }

    fun setEnabled(timeline: Timeline, clipId: String, enabled: Boolean): Timeline? =
        update(timeline, clipId) { it?.copy(enabled = enabled) }

    fun addStroke(timeline: Timeline, clipId: String, stroke: CutoutStroke): Timeline? =
        update(timeline, clipId) { it?.copy(corrections = it.corrections + stroke) }

    fun removeStroke(timeline: Timeline, clipId: String, strokeId: String): Timeline? =
        update(timeline, clipId) { it?.copy(corrections = it.corrections.filterNot { s -> s.id == strokeId }) }

    fun clearStrokes(timeline: Timeline, clipId: String): Timeline? =
        update(timeline, clipId) { it?.copy(corrections = emptyList()) }

    fun remove(timeline: Timeline, clipId: String): Timeline? = update(timeline, clipId) { null }

    /**
     * Bereich der Quellbilder, die eine Korrektur beeinflusst (±[CutoutStroke.spreadFrames] Bilder
     * bei [frameUs] Bilddauer), begrenzt auf den Clip.
     */
    fun affectedRange(stroke: CutoutStroke, frameUs: Long, clipFromUs: Long, clipToUs: Long): LongRange {
        val spread = stroke.spreadFrames.coerceAtLeast(0) * frameUs
        return (stroke.sourceUs - spread).coerceAtLeast(clipFromUs)..(stroke.sourceUs + spread).coerceAtMost(clipToUs)
    }

    /** Alle Masken-Dateien, die ein Projekt verwendet (zum Aufräumen nicht mehr benötigter Dateien). */
    fun maskFiles(project: Project): Set<String> =
        project.timeline.tracks.flatMap { it.clips }.mapNotNull { it.cutout?.analysis?.maskFile }.toSet()
}

/**
 * COCO-Klassen des Erkennungsmodells (YOLO11n-seg) mit deutschen Namen und Kategorie.
 */
object CocoClasses {
    val names = listOf(
        "Person", "Fahrrad", "Auto", "Motorrad", "Flugzeug", "Bus", "Zug", "Lkw", "Boot", "Ampel",
        "Hydrant", "Stoppschild", "Parkuhr", "Bank", "Vogel", "Katze", "Hund", "Pferd", "Schaf", "Kuh",
        "Elefant", "Bär", "Zebra", "Giraffe", "Rucksack", "Regenschirm", "Handtasche", "Krawatte", "Koffer", "Frisbee",
        "Ski", "Snowboard", "Ball", "Drachen", "Baseballschläger", "Baseballhandschuh", "Skateboard", "Surfbrett", "Tennisschläger", "Flasche",
        "Weinglas", "Tasse", "Gabel", "Messer", "Löffel", "Schüssel", "Banane", "Apfel", "Sandwich", "Orange",
        "Brokkoli", "Karotte", "Hotdog", "Pizza", "Donut", "Kuchen", "Stuhl", "Sofa", "Topfpflanze", "Bett",
        "Esstisch", "Toilette", "Fernseher", "Laptop", "Maus", "Fernbedienung", "Tastatur", "Handy", "Mikrowelle", "Backofen",
        "Toaster", "Spüle", "Kühlschrank", "Buch", "Uhr", "Vase", "Schere", "Teddybär", "Föhn", "Zahnbürste",
    )

    fun name(classId: Int): String = names.getOrElse(classId) { "Objekt" }

    fun category(classId: Int): CutoutCategory = when (classId) {
        0 -> CutoutCategory.PERSON
        in 14..23 -> CutoutCategory.ANIMAL
        in 1..8 -> CutoutCategory.VEHICLE
        -1 -> CutoutCategory.SELECTION
        else -> CutoutCategory.OBJECT
    }
}

/** Geometrie der Auswahl (normierte Quellkoordinaten, y nach unten). */
object CutoutGeometry {
    /**
     * Kopf einer Person aus ihrem Rahmen [person] (x0, y0, x1, y1) und dem Seitenverhältnis des
     * Bilds [aspect] (Breite/Höhe): oberes Fünftel, etwa quadratisch, mittig. Es gibt kein eigenes
     * Gesichtsmodell – das Ergebnis setzt einen aufrechten Kopf oben im Personenrahmen voraus.
     */
    fun headBox(person: List<Float>, aspect: Float): List<Float> {
        val (x0, y0, x1, y1) = person
        val h = (y1 - y0) * 0.2f
        val wNorm = minOf(x1 - x0, h / aspect * 0.95f)
        val cx = (x0 + x1) / 2f
        return listOf(cx - wNorm / 2f, y0, cx + wNorm / 2f, y0 + h)
    }

    /** Sichtbarer Rahmen einer Auswahl: bei Köpfen der Kopf, sonst der Objektrahmen. */
    fun displayBox(target: CutoutTarget, aspect: Float): List<Float> =
        if (target.category == CutoutCategory.HEAD) headBox(target.box, aspect) else target.box
}

/**
 * Kanten-Parameter der Freistellung auf der GPU, aus den Einstellungen und der Ebenengröße – alle
 * Werte relativ zur Bildhöhe, damit Vorschau (kleiner) und Export (groß) gleich aussehen.
 *
 * Ablauf: Maske abtasten → Weichzeichnung (Glättung + Erweitern/Verkleinern) → Kantenverfeinerung
 * am Originalbild → Schwelle mit Übergangsbreite (Kontrast) → weiche Kante → Deckkraft.
 */
data class CutoutShading(
    /** Gauß-σ (Ebenenpixel) vor der Schwelle; 0 = keine. */
    val blurSigma: Float,
    /** Schwelle 0 … 1: < 0,5 erweitert, > 0,5 verkleinert die Maske. */
    val threshold: Float,
    /** Halbe Übergangsbreite um die Schwelle (Kantenkontrast). */
    val width: Float,
    /** Radius der Kantenverfeinerung (Ebenenpixel) und Stärke 0 … 1. */
    val refineRadius: Float,
    val refineAmount: Float,
    /** Gauß-σ (Ebenenpixel) der weichen Kante nach der Schwelle; 0 = keine. */
    val featherSigma: Float,
    val opacity: Float,
) {
    companion object {
        /** Größte Verschiebung der Kante beim Erweitern/Verkleinern: 2,5 % der Bildhöhe. */
        const val MAX_GROW = 0.025f

        /**
         * [layerHeight] Ebenenhöhe in Pixeln, [upsample] Ebenenpixel je Maskenpixel (Vergrößerung
         * der gespeicherten Maske auf die Ebene).
         */
        fun of(s: CutoutSettings, layerHeight: Int, upsample: Float): CutoutShading {
            val c = s.clamped()
            val up = upsample.coerceAtLeast(1f)
            val smoothSigma = c.smoothing * 1.5f * up
            val shift = c.grow * MAX_GROW * layerHeight
            val growSigma = kotlin.math.abs(shift) * 0.8f
            val sigma = kotlin.math.sqrt(smoothSigma * smoothSigma + growSigma * growSigma)
            // Kante eines weichgezeichneten Sprungs liegt bei Wert Φ(−d/σ) um d nach außen verschoben
            val threshold = if (shift == 0f || sigma < 1e-3f) 0.5f else phi(-shift / sigma)
            val width = (0.35f + (0.02f - 0.35f) * c.contrast).coerceAtMost(minOf(threshold, 1f - threshold) * 0.98f).coerceAtLeast(0.005f)
            return CutoutShading(
                blurSigma = if (sigma >= 0.3f) sigma else 0f,
                threshold = threshold,
                width = width,
                refineRadius = maxOf(1.5f, 1.5f * up),
                refineAmount = c.refine,
                featherSigma = MaskGeometry.sigma(c.feather * 0.04f) * layerHeight,
                opacity = c.opacity,
            )
        }

        /** Verteilungsfunktion der Standardnormalverteilung (Abramowitz/Stegun 7.1.26). */
        fun phi(x: Float): Float {
            val z = kotlin.math.abs(x) / kotlin.math.sqrt(2f)
            val t = 1f / (1f + 0.3275911f * z)
            val erf = 1f - (((((1.061405429f * t - 1.453152027f) * t) + 1.421413741f) * t - 0.284496736f) * t + 0.254829592f) * t * kotlin.math.exp(-z * z)
            return if (x >= 0f) 0.5f * (1f + erf) else 0.5f * (1f - erf)
        }
    }
}
