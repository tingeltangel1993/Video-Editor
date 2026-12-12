package com.tingeltangel.videoeditor.engine.api.video

import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.engine.api.RenderTarget
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Bildausgabe der Timeline: setzt alle sichtbaren Videoebenen an der aktuellen Position mit
 * Farbkorrektur, Effekten und Transformation zusammen (auf der GPU) und zeichnet sie in eine
 * Ausgabefläche. Folgt der Wiedergabeposition der [com.tingeltangel.videoeditor.engine.api.PlaybackEngine].
 */
interface VideoPreview {
    val stats: StateFlow<VideoPreviewStats>

    /** Ausgabefläche anbinden ([RenderTarget.handle] = android.view.Surface) in Pixeln. */
    fun attach(target: RenderTarget, width: Int, height: Int)

    fun resize(width: Int, height: Int)

    /** Fläche lösen; kehrt erst zurück, wenn sie nicht mehr benutzt wird. */
    fun detach(target: RenderTarget)

    /** Neuer Projektstand (nach jeder Bearbeitung). */
    fun load(project: Project)

    /** Bild an [positionUs] ohne Ausgabefläche rendern (Tests, Standbild-Export). ARGB, Zeile 0 oben. */
    suspend fun snapshot(positionUs: Long, width: Int, height: Int): VideoSnapshot?

    /**
     * Vorher/Nachher-Vergleich: Links von [split] (Anteil der Breite, 0 … 1) zeigt die Fläche
     * [reference], rechts den normalen Stand aus [load]. null schaltet den Vergleich aus.
     */
    fun setComparison(reference: Project?, split: Float) = Unit

    /**
     * Entwurfsqualität, solange ein Regler bewegt wird: Die Bildschirmvorschau rechnet in reduzierter
     * Auflösung und wird hochskaliert. Export und [snapshot] rechnen immer in voller Auflösung.
     */
    fun setDraft(draft: Boolean) = Unit

    /**
     * Durchsichtige Bereiche als Schachbrett statt Schwarz zeigen (Bearbeitung der Freistellung).
     * Nur die Vorschau – der Export bleibt unverändert.
     */
    fun setTransparencyGrid(on: Boolean) = Unit

    fun release()
}

class VideoSnapshot(val width: Int, val height: Int, val argb: IntArray)

data class VideoPreviewStats(
    /** GPU-Beschleunigung aktiv (OpenGL ES 3). */
    val gpu: Boolean = false,
    val renderer: String = "",
    val width: Int = 0,
    val height: Int = 0,
    val layers: Int = 0,
    /** Rechenzeit des letzten Bilds auf dem Render-Thread. */
    val frameMs: Float = 0f,
    /** Gezeichnete Bilder pro Sekunde (gleitend). */
    val fps: Float = 0f,
    val framesRendered: Long = 0,
    val error: String? = null,
    /** Letztes Bild in Entwurfsqualität (reduzierte Auflösung beim Ziehen eines Reglers). */
    val draft: Boolean = false,
    /** Bisher in Entwurfsqualität gezeichnete Bilder. */
    val draftFrames: Long = 0,
    /** Vorher/Nachher-Vergleich aktiv. */
    val comparing: Boolean = false,
    /** Timeline-Position des zuletzt ausgegebenen Bilds (µs); −1 = noch keins. */
    val positionUs: Long = -1L,
    /** Das ausgegebene Bild ist vollständig (alle Ebenen genau an dieser Position dekodiert). */
    val settled: Boolean = false,
)

/** Keine Bildausgabe (z. B. ohne GPU) – die Oberfläche zeigt dann Vorschaubilder. */
object NoVideoPreview : VideoPreview {
    override val stats: StateFlow<VideoPreviewStats> = MutableStateFlow(VideoPreviewStats())
    override fun attach(target: RenderTarget, width: Int, height: Int) = Unit
    override fun resize(width: Int, height: Int) = Unit
    override fun detach(target: RenderTarget) = Unit
    override fun load(project: Project) = Unit
    override suspend fun snapshot(positionUs: Long, width: Int, height: Int): VideoSnapshot? = null
    override fun release() = Unit
}
