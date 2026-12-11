package com.tingeltangel.videoeditor.engine.android.video

import android.content.Context
import android.opengl.GLES30
import android.opengl.GLUtils
import android.util.Log
import com.tingeltangel.videoeditor.core.model.Clip
import com.tingeltangel.videoeditor.core.model.FrameRate
import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.engine.android.vfi.FrameInterpolator
import com.tingeltangel.videoeditor.engine.android.vfi.InterpolationBackground
import com.tingeltangel.videoeditor.engine.android.vfi.InterpolationCache
import com.tingeltangel.videoeditor.engine.api.video.InterpolationTiming
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Bildquelle eines Videoclips mit KI-Zwischenbildern ([InterpolationTiming.isActive]).
 *
 * - **Export** ([exportEdge] gesetzt): jedes Ausgabebild wird zur genauen Quellzeit in voller
 *   Rechengröße erzeugt (Quellbild oder RIFE-Zwischenbild) – unabhängig von der Vorschau.
 * - **Vorschau, Standbild**: Zwischenbild in Vorschaugröße sofort berechnen und zwischenspeichern.
 * - **Vorschau, Wiedergabe**: zwischengespeicherte Bilder zeigen; fehlt eines noch, das Quellbild
 *   des Dekoders (herkömmliche Zeitlupe) und die Berechnung im Hintergrund anstoßen.
 *
 * Bilder liegen als 2D-Textur vor (oben beginnend); fällt die Vorschau auf den Dekoder zurück,
 * ist es dessen OES-Textur.
 */
class InterpolatedFrameSource(
    context: Context,
    private val asset: MediaAsset,
    compositor: VideoCompositor,
    private val interpolator: FrameInterpolator,
    private val cache: InterpolationCache?,
    private val background: InterpolationBackground?,
) : FrameSource {
    private val decoder = DecoderFrameSource(context, asset, FrameCallbacks.handler)
    private val producer = InterpolationProducer(context, asset, compositor, interpolator, decoder)
    private val outTexture = Gl.createTexture()
    private var outW = 1
    private var outH = 1
    private var out: ByteBuffer? = null
    private var showingOwn = false
    private var shownKey: String? = null

    /** Vom Renderer vor jedem [prepare] gesetzt. */
    var clip: Clip? = null
    var frameRate: FrameRate = FrameRate.FPS_30

    /** Export: größte Kante der Rechengröße; null = Vorschau. */
    var exportEdge: Int? = null

    override val width: Int get() = if (showingOwn) outW else decoder.width
    override val height: Int get() = if (showingOwn) outH else decoder.height
    override val isExternal: Boolean get() = !showingOwn
    override val texture: Int get() = if (showingOwn) outTexture else decoder.texture
    override val texMatrix: FloatArray get() = decoder.texMatrix

    private var settled = false

    /** Zeigt die Quelle das genaue Bild für die letzte angefragte Zeit? */
    fun isSettled(): Boolean = settled

    override fun prepare(sourceUs: Long, budgetMs: Long): Boolean {
        val c = clip ?: return fallback(sourceUs, budgetMs)
        val edge = exportEdge
        if (edge != null) {
            // Export: genaue Quellzeit, volle Rechengröße
            val (w, h) = producer.size(edge)
            val key = "x$sourceUs/${w}x$h"
            if (showingOwn && shownKey == key) return true.also { settled = true }
            val buf = buffer(w, h)
            val choice = InterpolationTiming.choose(producer.pts, sourceUs)
            val result = producer.render(choice, w, h, buf)
            if (result == null) {
                Log.w(TAG, "Export: Bild bei $sourceUs µs ($choice) nicht erzeugt – Quellbild des Dekoders")
                interpolator.countFallback()
                return fallback(sourceUs, budgetMs)
            }
            upload(buf, w, h, key)
            settled = true
            return true
        }
        // Vorschau: Raster aus Tempo und Bildrate, damit Bilder wiederverwendbar sind
        val step = InterpolationTiming.gridStepUs(c.speed, frameRate)
        val n = InterpolationTiming.gridIndex(sourceUs, step)
        val (w, h) = producer.size(interpolator.maxEdge(export = false))
        val cacheKey = cache?.key(asset.uri, step, w, h)
        val key = "$cacheKey/$n"
        if (showingOwn && shownKey == key) return true.also { settled = true }
        if (cache != null && cacheKey != null) {
            cache.load(cacheKey, n)?.let { bitmap ->
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, outTexture)
                GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bitmap, 0)
                Gl.check("Zwischenbild hochladen")
                outW = bitmap.width
                outH = bitmap.height
                bitmap.recycle()
                showingOwn = true
                shownKey = key
                settled = true
                background?.request(c.id, n)
                return true
            }
        }
        if (budgetMs >= STILL_BUDGET_MS) {
            // Standbild: sofort rechnen (Vorschaugröße) und für später ablegen
            val buf = buffer(w, h)
            if (producer.render(InterpolationTiming.choose(producer.pts, n * step), w, h, buf) != null) {
                upload(buf, w, h, key)
                if (cacheKey != null) cache.store(cacheKey, n, buf, w, h)
                settled = true
                return true
            }
        }
        // Wiedergabe ohne fertiges Zwischenbild: herkömmliche Zeitlupe, Berechnung im Hintergrund
        background?.request(c.id, n)
        return fallback(sourceUs, budgetMs)
    }

    private fun fallback(sourceUs: Long, budgetMs: Long): Boolean {
        showingOwn = false
        shownKey = null
        val ready = decoder.prepare(sourceUs, budgetMs)
        settled = decoder.isAt(sourceUs)
        return ready
    }

    private fun buffer(w: Int, h: Int): ByteBuffer {
        val existing = out
        if (existing != null && existing.capacity() == w * h * 4) return existing
        return ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder()).also { out = it }
    }

    private fun upload(buf: ByteBuffer, w: Int, h: Int, key: String) {
        buf.position(0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, outTexture)
        GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1)
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, w, h, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, buf)
        Gl.check("Zwischenbild hochladen")
        outW = w
        outH = h
        showingOwn = true
        shownKey = key
    }

    override fun release() {
        producer.release()
        decoder.release()
        Gl.deleteTexture(outTexture)
        out = null
    }

    companion object {
        private const val TAG = "Interpolation"

        /** Ab diesem Dekodierbudget gilt ein Aufruf als Standbild (Wiedergabe: 30 ms, Standbild: 400 ms). */
        const val STILL_BUDGET_MS = 100L
    }
}
