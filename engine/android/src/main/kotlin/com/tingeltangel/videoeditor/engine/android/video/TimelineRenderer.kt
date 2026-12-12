package com.tingeltangel.videoeditor.engine.android.video

import android.content.Context
import android.opengl.GLES30
import android.util.Log
import com.tingeltangel.videoeditor.core.model.Clip
import com.tingeltangel.videoeditor.core.model.ClipLook
import com.tingeltangel.videoeditor.core.model.LayerPlan
import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.core.model.MediaType
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.TransitionLayout
import com.tingeltangel.videoeditor.core.model.lookAt
import com.tingeltangel.videoeditor.core.model.Mat3
import com.tingeltangel.videoeditor.core.model.StabilizationSolver
import com.tingeltangel.videoeditor.core.model.TrackingGeometry
import com.tingeltangel.videoeditor.core.model.sourceAt
import com.tingeltangel.videoeditor.engine.android.cutout.CutoutMaskStore
import com.tingeltangel.videoeditor.engine.android.vfi.FrameInterpolator
import com.tingeltangel.videoeditor.engine.android.vfi.InterpolationBackground
import com.tingeltangel.videoeditor.engine.api.video.InterpolationTiming
import com.tingeltangel.videoeditor.engine.api.video.LutLibrary
import kotlin.math.max

/**
 * Zeichnet die Timeline zu einem Zeitpunkt – **ein** Weg für Vorschau und Export: alle sichtbaren
 * Videospuren von unten nach oben ([TransitionLayout.layersAt]), Übergänge, Farbkorrektur,
 * Effekte, Masken, Transformation und Keyframes ([lookAt]), darüber Texte und Untertitel ([TextLayers]).
 * Hält die Bildquellen (Dekoder) der Clips.
 * Nur auf dem GL-Thread mit aktuellem Kontext benutzen.
 */
class TimelineRenderer(
    private val context: Context,
    luts: LutLibrary?,
    /** Vorschau: Hintergrundberechnung und Zwischenspeicher der KI-Zwischenbilder; null im Export. */
    private val interpolation: InterpolationBackground? = null,
) {
    val compositor = VideoCompositor(luts)
    private val texts = TextLayers(context)

    init {
        CutoutMaskStore.init(context)
    }

    /** Texte/Untertitel im letzten Bild. */
    val lastTextCount: Int get() = texts.lastCount
    private val sources = HashMap<String, SourceEntry>()

    /** Zustand der Videodekoder (Protokoll, wenn ein Standbild nicht genau wird). */
    fun debugSources(): String = sources.values.mapNotNull { (it.source as? DecoderFrameSource)?.debugPosition() }.joinToString("; ")

    /**
     * Export: größte Kante, mit der KI-Zwischenbilder gerechnet werden (null = Vorschau). Der Export
     * rechnet jedes Bild zur genauen Quellzeit neu und verwendet keine Vorschaubilder.
     */
    var exportEdge: Int? = null
    private val interpolator by lazy { FrameInterpolator.shared(context) }
    private var tick = 0L

    private class SourceEntry(val source: FrameSource, var lastUsed: Long)

    /**
     * false, wenn im letzten Bild eine Ebene fehlte, weil ihre Quelle noch kein einziges Bild hatte.
     * Die Vorschau zeigt so ein Bild nicht an (sonst blitzt kurz Schwarz auf), solange sie nachdekodiert.
     */
    var lastFrameComplete = true
        private set

    /** Anzahl GPU-Pässe des letzten Bilds. */
    val passes: Int get() = compositor.passes

    /** Maskierte Ebenen im letzten Bild. */
    val maskedLayers: Int get() = compositor.maskedLayers

    /**
     * Zeichnet die Timeline an [positionUs] in den Framebuffer [fbo] ([width]×[height]). [budgetMs]
     * begrenzt die Dekodierzeit je Quelle. Liefert true, wenn jede Ebene ihr genaues Bild hat.
     */
    fun render(p: Project, positionUs: Long, budgetMs: Long, width: Int, height: Int, fbo: Int): Boolean {
        val comp = compositor
        comp.beginFrame()
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
        GLES30.glViewport(0, 0, width, height)
        GLES30.glClearColor(0f, 0f, 0f, 1f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
        if (transparencyGrid) comp.drawChecker(width, height, fbo)
        var settled = true
        lastFrameComplete = true
        val now = ++tick
        // Filmkorn wechselt mit der Zeit, nicht mit der Bildrate der Ausgabe – Vorschau = Export
        val frameIndex = positionUs / 33_333

        /** Quelle eines Clips bereitstellen; null, wenn (noch) kein Bild da ist. */
        fun prepared(clip: Clip, sourceUs: Long): FrameSource? {
            val asset = p.asset(clip.assetId) ?: return null
            val entry = sourceFor(clip, asset) ?: return null
            entry.lastUsed = now
            (entry.source as? InterpolatedFrameSource)?.let {
                it.clip = clip
                it.frameRate = p.settings.frameRate
                it.exportEdge = exportEdge?.let { edge -> minOf(edge, interpolator.maxEdge(export = true)) }
            }
            // Handles hinter dem Dateiende: letztes Bild halten
            val us = if (asset.type == MediaType.VIDEO && asset.durationUs > 0) sourceUs.coerceIn(0L, max(0L, asset.durationUs - HOLD_BEFORE_END_US)) else sourceUs
            val ready = entry.source.prepare(us, budgetMs)
            if (!isAt(entry.source, us)) settled = false
            // Noch gar kein Bild dieser Quelle (frisch geöffneter Dekoder): Ebene fehlt in diesem Bild
            if (!ready) lastFrameComplete = false
            return entry.source.takeIf { ready }
        }

        // Unterste Ebene zuerst, die oberste liegt vorne; Übergänge mischen zwei Seiten
        for (plan in TransitionLayout.layersAt(p.timeline, positionUs)) {
            when (plan) {
                is LayerPlan.Single -> {
                    val source = prepared(plan.clip, plan.sourceUs) ?: continue
                    // Keyframes: Look (Transformation, Effektintensität) an genau dieser Quellzeit;
                    // Stabilisierung und Tracking-Kopplung aus denselben Modell-Funktionen wie die Bedienung
                    val occlusion = occlusionFor(p, plan.clip, positionUs, width, height)
                    comp.drawLayer(
                        source, plan.clip.lookAt(plan.sourceUs), width, height, fbo, frameIndex,
                        stab = stabilization(plan.clip, plan.sourceUs),
                        motion = linkedMotion(p, plan.clip, positionUs, width, height),
                        occlusion = occlusion?.texture ?: 0,
                        cutout = cutoutFor(plan.clip, source, plan.sourceUs),
                    )
                    occlusion?.let { comp.recycleOcclusion(it) }
                }
                is LayerPlan.Blend -> {
                    val fromSource = plan.from?.let { prepared(it, plan.fromSourceUs) }
                    val from = VideoCompositor.BlendSide(
                        fromSource, plan.from?.lookAt(plan.fromSourceUs) ?: ClipLook(), plan.fromBlack,
                        plan.from?.let { stabilization(it, plan.fromSourceUs) }, plan.from?.let { linkedMotion(p, it, positionUs, width, height) },
                        plan.from?.let { c -> fromSource?.let { cutoutFor(c, it, plan.fromSourceUs) } },
                    )
                    val toSource = plan.to?.let { prepared(it, plan.toSourceUs) }
                    val to = VideoCompositor.BlendSide(
                        toSource, plan.to?.lookAt(plan.toSourceUs) ?: ClipLook(), plan.toBlack,
                        plan.to?.let { stabilization(it, plan.toSourceUs) }, plan.to?.let { linkedMotion(p, it, positionUs, width, height) },
                        plan.to?.let { c -> toSource?.let { cutoutFor(c, it, plan.toSourceUs) } },
                    )
                    comp.drawTransition(from, to, plan.resolved, plan.progress, width, height, fbo, frameIndex)
                }
            }
        }
        // Texte und Untertitel über allen Videospuren (gekoppelte Texte folgen ihrem Tracking)
        texts.draw(p, positionUs, comp, width, height, fbo) { clipId ->
            val clip = p.timeline.findClip(clipId) ?: return@draw null
            linkedMotion(p, clip, positionUs, width, height) to occlusionFor(p, clip, positionUs, width, height)
        }
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
        if (now % 60 == 0L) releaseUnusedSources(force = false)
        return settled
    }

    /** Stabilisierung im Bild anzeigen (false = Vorher-Ansicht). Export: immer true. */
    var stabilizationEnabled = true

    private fun stabilization(clip: Clip, sourceUs: Long): Mat3? =
        if (stabilizationEnabled) StabilizationSolver.sourceMatrix(clip.stabilization, sourceUs) else null

    /** Vorschau: durchsichtige Bereiche als Schachbrett (nur Bearbeitung der Freistellung). */
    var transparencyGrid = false

    /** Freistellung im Bild anzeigen (false = Vorher-Ansicht beim Bearbeiten). Export: immer true. */
    var cutoutEnabled = true

    /**
     * Objektmaske eines Clips für das gerade dekodierte Bild: die gespeicherte Maske mit der
     * Quellzeit am nächsten am tatsächlichen Bild ([FrameSource.frameUs]) – bildgenau, auch bei
     * Tempoänderungen. null = keine (aktive) Freistellung.
     */
    private fun cutoutFor(clip: Clip, source: FrameSource, sourceUs: Long): VideoCompositor.CutoutLayer? {
        val cutout = clip.cutout?.takeIf { it.isActive && cutoutEnabled } ?: return null
        val analysis = cutout.analysis ?: return null
        val us = source.frameUs.takeIf { it != Long.MIN_VALUE } ?: sourceUs
        // Bildabstand der Analyse: weiter entfernte Bilder wurden nicht berechnet (abgebrochen)
        val spacing = if (analysis.frameCount > 1) (analysis.endUs - analysis.startUs) / (analysis.frameCount - 1) else 1_000_000L
        val (key, frame) = CutoutMaskStore.frame(analysis.maskFile, us, spacing * 3 / 4 + 2_000) ?: return null
        return VideoCompositor.CutoutLayer(key, frame.crop, frame.mask, cutout.settings)
    }

    private fun linkedMotion(p: Project, clip: Clip, positionUs: Long, width: Int, height: Int): Mat3? =
        if (clip.trackLink == null) null else TrackingGeometry.linkedMotion(p, clip, positionUs, width.toFloat(), height.toFloat())

    /** Verdeckung eines gekoppelten Elements durch die Verdeckungsmasken seines Tracking-Clips. */
    private fun occlusionFor(p: Project, clip: Clip, positionUs: Long, width: Int, height: Int): Framebuffer? {
        val link = clip.trackLink?.takeIf { it.occlusion } ?: return null
        val target = p.timeline.findClip(link.clipId) ?: return null
        if (target.look.masks.none { it.occluder && it.enabled }) return null
        val t = positionUs.coerceIn(target.startUs, target.endUs - 1)
        val look = target.lookAt(target.sourceAt(t))
        val aspect = p.asset(target.assetId)?.aspectRatio ?: p.settings.resolution.aspectRatio
        return compositor.buildOcclusion(look.masks, aspect, look.transform, width, height)
    }

    /** Zeichnet so lange neu, bis alle Ebenen ihr genaues Bild haben (Standbild, Export). */
    fun renderExact(p: Project, positionUs: Long, width: Int, height: Int, fbo: Int, attempts: Int = 30): Boolean {
        var tries = 0
        while (!render(p, positionUs, EXACT_BUDGET_MS, width, height, fbo)) {
            if (++tries >= attempts) return false
        }
        return true
    }

    private fun isAt(source: FrameSource, sourceUs: Long): Boolean = when (source) {
        is DecoderFrameSource -> source.isAt(sourceUs)
        is InterpolatedFrameSource -> source.isSettled()
        else -> true
    }

    /** Offene Bildquellen bzw. davon Video-Dekoder (für Anzeige und Tests). */
    @Volatile var openSources = 0
        private set
    @Volatile var openDecoders = 0
        private set

    private fun sourceFor(clip: Clip, asset: MediaAsset): SourceEntry? {
        // KI-Zwischenbilder: eigene Quelle (Schlüssel getrennt, damit Ein-/Ausschalten sofort wirkt)
        val interpolate = asset.type == MediaType.VIDEO && InterpolationTiming.isActive(clip) && interpolator.ensureLoaded()
        val key = "${clip.id}/${asset.id}" + if (interpolate) "/vfi" else ""
        sources[key]?.let { return it }
        // Geräte haben nur wenige Video-Dekoder: beim schnellen Springen durch viele Clips die am
        // längsten unbenutzten schließen, bevor ein neuer geöffnet wird (nie die des aktuellen Bilds).
        if (asset.type == MediaType.VIDEO) {
            while (sources.values.count { it.source.usesDecoder } >= MAX_DECODERS) {
                val oldest = sources.entries.filter { it.value.source.usesDecoder && it.value.lastUsed < tick }.minByOrNull { it.value.lastUsed } ?: break
                oldest.value.source.release()
                sources.remove(oldest.key)
            }
        }
        val source = try {
            when (asset.type) {
                MediaType.IMAGE -> BitmapFrameSource(context, asset)
                MediaType.VIDEO -> if (interpolate) {
                    InterpolatedFrameSource(context, asset, compositor, interpolator, interpolation?.cache, interpolation)
                } else try {
                    DecoderFrameSource(context, asset, FrameCallbacks.handler)
                } catch (t: Throwable) {
                    Log.w(TAG, "Hardware-Dekoder für ${asset.name} nicht verfügbar, Einzelbild-Modus", t)
                    RetrieverFrameSource(context, asset)
                }
                else -> return null
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Quelle ${asset.name} nicht lesbar", t)
            return null
        }
        return SourceEntry(source, tick).also {
            sources[key] = it
            countSources()
        }
    }

    private fun countSources() {
        openSources = sources.size
        openDecoders = sources.values.count { it.source.usesDecoder }
    }

    /** Quellen freigeben, die länger nicht gebraucht wurden ([force]: alle nicht im letzten Bild). */
    fun releaseUnusedSources(force: Boolean) {
        val limit = if (force) 0 else 90
        val iterator = sources.entries.iterator()
        while (iterator.hasNext()) {
            val (_, entry) = iterator.next()
            if (tick - entry.lastUsed > limit || (force && entry.lastUsed < tick)) {
                entry.source.release()
                iterator.remove()
            }
        }
        countSources()
        compositor.trim()
    }

    fun invalidateLuts() = compositor.invalidateLuts()

    fun release() {
        sources.values.forEach { runCatching { it.source.release() } }
        sources.clear()
        countSources()
        texts.release()
        compositor.release()
    }

    private val FrameSource.usesDecoder: Boolean get() = this is DecoderFrameSource || this is InterpolatedFrameSource

    companion object {
        private const val TAG = "VideoPreview"
        const val HOLD_BEFORE_END_US = 20_000L
        const val EXACT_BUDGET_MS = 400L

        /** Höchstens so viele Video-Dekoder gleichzeitig (4 Spuren × 2 Seiten eines Übergangs). */
        const val MAX_DECODERS = 8
    }
}
