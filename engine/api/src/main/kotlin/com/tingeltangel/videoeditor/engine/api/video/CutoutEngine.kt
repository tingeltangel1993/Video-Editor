package com.tingeltangel.videoeditor.engine.api.video

import com.tingeltangel.videoeditor.core.model.CutoutAnalysis
import com.tingeltangel.videoeditor.core.model.CutoutTarget
import com.tingeltangel.videoeditor.core.model.Project
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Ein erkanntes Objekt im Auswahlbild, zur Auswahl angeboten (drei Personen = drei Kandidaten). */
data class CutoutCandidate(val target: CutoutTarget, val confidence: Float)

enum class CutoutPhase(val label: String) {
    LOADING("KI-Modelle laden"),
    DETECTING("Objekte erkennen"),
    SELECTING("Auswahl berechnen"),
    ANALYZING("Masken berechnen"),
    RECOMPUTING("Korrektur übernehmen"),
}

enum class CutoutOutcome { DONE, STOPPED, FAILED }

/** Kleines Vorschaubild der zuletzt berechneten Maske (ARGB, freigestellt auf Schachbrett). */
class CutoutPreview(val width: Int, val height: Int, val argb: IntArray, val sourceUs: Long)

sealed interface CutoutState {
    data object Idle : CutoutState

    data class Running(
        val clipId: String,
        val phase: CutoutPhase,
        val framesDone: Int,
        val framesTotal: Int,
        val msPerFrame: Float,
        val positionUs: Long,
        val preview: CutoutPreview? = null,
    ) : CutoutState {
        val fraction: Float get() = if (framesTotal <= 0) 0f else (framesDone / framesTotal.toFloat()).coerceIn(0f, 1f)
    }

    data class Finished(
        val clipId: String,
        val phase: CutoutPhase,
        val outcome: CutoutOutcome,
        val message: String,
        val framesDone: Int,
        val msPerFrame: Float,
    ) : CutoutState
}

/**
 * Automatisches Ausschneiden (KI-Freistellung) auf dem Gerät: Objekterkennung, Segmentierung je Bild
 * mit zeitlicher Fortführung der Maske und Verfolgung des gewählten Objekts. Läuft im Hintergrund auf
 * eigenem Thread; Ergebnisse kommen auf dem Main-Thread. Höchstens eine Berechnung gleichzeitig.
 */
interface CutoutEngine {
    val state: StateFlow<CutoutState>

    /** KI-Modelle sind in der App enthalten und ladbar. */
    val available: Boolean

    /**
     * Objekte im Quellbild an [sourceUs] des Clips erkennen; [onResult] erhält die genaue Quellzeit
     * des Bilds und die Kandidaten (nach Sicherheit sortiert).
     */
    fun detect(project: Project, clipId: String, sourceUs: Long, onResult: (Long, List<CutoutCandidate>) -> Unit)

    /** Objekt an der Stelle [x], [y] (normiert, y nach unten) im Quellbild an [sourceUs] auswählen. */
    fun selectAt(project: Project, clipId: String, sourceUs: Long, x: Float, y: Float, onResult: (CutoutCandidate?) -> Unit)

    /**
     * Masken für den ganzen Clip berechnen (bzw. eine abgebrochene Berechnung fortsetzen). [onResult]
     * erhält die Analyse auch bei Abbruch (unvollständig, fortsetzbar).
     */
    fun analyze(project: Project, clipId: String, onResult: (CutoutAnalysis) -> Unit)

    /**
     * Quellbilder [fromUs] … [toUs] mit den manuellen Korrekturen neu berechnen, ausgehend von
     * [anchorUs] (Bild der letzten Korrektur). Übrige Bilder werden unverändert übernommen.
     */
    fun recompute(project: Project, clipId: String, anchorUs: Long, fromUs: Long, toUs: Long, onResult: (CutoutAnalysis) -> Unit)

    /** Laufende Berechnung anhalten (Ergebnis bis hierhin bleibt, fortsetzbar). */
    fun stop()

    /** Maskendateien löschen, die kein Projekt mehr verwendet ([used] = noch benutzte Dateinamen). */
    fun cleanUp(used: Set<String>) = Unit

    fun release()
}

object NoCutoutEngine : CutoutEngine {
    override val state: StateFlow<CutoutState> = MutableStateFlow(CutoutState.Idle)
    override val available = false
    override fun detect(project: Project, clipId: String, sourceUs: Long, onResult: (Long, List<CutoutCandidate>) -> Unit) = Unit
    override fun selectAt(project: Project, clipId: String, sourceUs: Long, x: Float, y: Float, onResult: (CutoutCandidate?) -> Unit) = Unit
    override fun analyze(project: Project, clipId: String, onResult: (CutoutAnalysis) -> Unit) = Unit
    override fun recompute(project: Project, clipId: String, anchorUs: Long, fromUs: Long, toUs: Long, onResult: (CutoutAnalysis) -> Unit) = Unit
    override fun stop() = Unit
    override fun release() = Unit
}
