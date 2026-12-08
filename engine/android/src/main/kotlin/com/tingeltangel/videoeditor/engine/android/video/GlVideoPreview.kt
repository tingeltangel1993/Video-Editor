package com.tingeltangel.videoeditor.engine.android.video

import android.content.Context
import android.opengl.EGLSurface
import android.opengl.GLES30
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.os.SystemClock
import android.util.Log
import android.view.Surface
import com.tingeltangel.videoeditor.core.model.Clip
import com.tingeltangel.videoeditor.core.model.ClipLook
import com.tingeltangel.videoeditor.core.model.lookAt
import com.tingeltangel.videoeditor.core.model.LayerPlan
import com.tingeltangel.videoeditor.core.model.TransitionLayout
import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.core.model.MediaType
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.engine.api.PlaybackEngine
import com.tingeltangel.videoeditor.engine.api.RenderTarget
import com.tingeltangel.videoeditor.engine.api.video.LutLibrary
import com.tingeltangel.videoeditor.engine.api.video.VideoPreview
import com.tingeltangel.videoeditor.engine.api.video.VideoPreviewStats
import com.tingeltangel.videoeditor.engine.api.video.VideoSnapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.math.max

/**
 * GPU-Vorschau der Timeline (OpenGL ES 3 auf eigenem Render-Thread). Setzt alle sichtbaren
 * Videoebenen an der Wiedergabeposition zusammen – mit Farbkorrektur, Kurven, LUT, Effekten,
 * Transformation und Deckkraft – und zeichnet in die angebundene Fläche. Videos werden über
 * MediaCodec direkt in GPU-Texturen dekodiert.
 */
class GlVideoPreview(
    private val context: Context,
    playback: PlaybackEngine,
    private val luts: LutLibrary?,
) : VideoPreview {
    private val thread = HandlerThread("VideoPreview", Process.THREAD_PRIORITY_DISPLAY).apply { start() }
    private val handler = Handler(thread.looper)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _stats = MutableStateFlow(VideoPreviewStats())
    override val stats: StateFlow<VideoPreviewStats> = _stats.asStateFlow()

    @Volatile private var project: Project? = null
    @Volatile private var positionUs = 0L
    @Volatile private var playing = false

    // Nur auf dem Render-Thread
    private var egl: EglCore? = null
    private var compositor: VideoCompositor? = null
    private var window: EGLSurface? = null
    private var target: RenderTarget? = null
    private var outW = 0
    private var outH = 0
    private var renderer = ""
    private val sources = HashMap<String, SourceEntry>()
    private var frameCounter = 0L
    private var lastFrameAt = 0L
    private var fps = 0f
    private var pending = false
    private var retries = 0
    private var resizeRetries = 0
    private var failed: String? = null

    private class SourceEntry(val source: FrameSource, var lastUsed: Long)

    init {
        handler.post { initGl() }
        scope.launch {
            playback.state.collect { state ->
                positionUs = state.positionUs
                playing = state.isPlaying
                requestRender()
            }
        }
    }

    private fun initGl() {
        try {
            egl = EglCore()
            compositor = VideoCompositor(luts)
            renderer = "${GLES30.glGetString(GLES30.GL_RENDERER)} · ${GLES30.glGetString(GLES30.GL_VERSION)}"
            Log.i(TAG, "GPU-Vorschau bereit: $renderer")
            _stats.value = _stats.value.copy(gpu = true, renderer = renderer)
        } catch (t: Throwable) {
            failed = t.message ?: t.javaClass.simpleName
            Log.e(TAG, "GPU-Vorschau nicht verfügbar", t)
            _stats.value = VideoPreviewStats(gpu = false, error = failed)
        }
    }

    private fun onGl(block: () -> Unit) {
        val latch = CountDownLatch(1)
        handler.post {
            try {
                block()
            } catch (t: Throwable) {
                Log.e(TAG, "Render-Thread", t)
            } finally {
                latch.countDown()
            }
        }
        latch.await(3, TimeUnit.SECONDS)
    }

    override fun attach(target: RenderTarget, width: Int, height: Int) {
        val surface = target.handle as? Surface ?: return
        onGl {
            val core = egl ?: return@onGl
            window?.let { core.releaseSurface(it) }
            window = null
            try {
                window = core.createWindowSurface(surface)
                this.target = target
                outW = width
                outH = height
                Log.i(TAG, "Ausgabefläche ${width}×$height angebunden")
            } catch (t: Throwable) {
                Log.e(TAG, "Ausgabefläche nicht nutzbar", t)
                _stats.value = _stats.value.copy(error = "Ausgabefläche: ${t.message}")
            }
        }
        requestRender()
    }

    override fun resize(width: Int, height: Int) {
        handler.post {
            outW = width
            outH = height
        }
        requestRender()
    }

    override fun detach(target: RenderTarget) {
        onGl {
            if (this.target !== target) return@onGl
            window?.let { egl?.releaseSurface(it) }
            window = null
            this.target = null
        }
    }

    override fun load(project: Project) {
        val previous = this.project
        this.project = project
        if (previous != null && previous.mediaPool != project.mediaPool) handler.post { releaseUnusedSources(force = true) }
        requestRender()
    }

    /** LUTs neu einlesen (nach einem Import). */
    fun invalidateLuts() {
        handler.post { compositor?.invalidateLuts() }
        requestRender()
    }

    private fun requestRender() {
        handler.post {
            if (pending) return@post
            pending = true
            handler.post(renderRunnable)
        }
    }

    private val renderRunnable = Runnable {
        pending = false
        val core = egl ?: return@Runnable
        val surface = window ?: return@Runnable
        val p = project ?: return@Runnable
        if (outW <= 0 || outH <= 0) return@Runnable
        try {
            core.makeCurrent(surface)
            // In der tatsächlichen Flächengröße zeichnen; nach einer Größenänderung folgt sie erst
            // mit dem nächsten Bild – dann gleich noch einmal zeichnen.
            val (surfaceW, surfaceH) = core.surfaceSize(surface)
            val w = if (surfaceW > 0) surfaceW else outW
            val h = if (surfaceH > 0) surfaceH else outH
            val started = SystemClock.elapsedRealtimeNanos()
            val settled = render(p, positionUs, playing, w, h, 0)
            core.swap(surface)
            if ((w != outW || h != outH) && resizeRetries++ < 10) handler.postDelayed({ requestRender() }, 16) else if (w == outW && h == outH) resizeRetries = 0
            val ms = (SystemClock.elapsedRealtimeNanos() - started) / 1e6f
            val now = SystemClock.elapsedRealtime()
            if (lastFrameAt > 0) {
                val interval = (now - lastFrameAt).coerceAtLeast(1)
                fps = if (fps == 0f) 1000f / interval else fps * 0.9f + 0.1f * (1000f / interval)
            }
            lastFrameAt = now
            frameCounter++
            _stats.value = VideoPreviewStats(
                gpu = true, renderer = renderer, width = w, height = h,
                layers = TransitionLayout.layersAt(p.timeline, positionUs).size, frameMs = ms, fps = if (playing) fps else 0f,
                framesRendered = frameCounter,
            )
            // Standbild: weiterdekodieren, bis das genaue Bild da ist
            if (!settled && !playing && retries++ < 20) handler.postDelayed({ requestRender() }, 10) else if (settled) retries = 0
        } catch (t: Throwable) {
            Log.e(TAG, "Bild konnte nicht gezeichnet werden", t)
            _stats.value = _stats.value.copy(error = t.message)
        }
    }

    /** Zeichnet alle Ebenen in den Framebuffer [fbo]. Liefert true, wenn jede Ebene ihr genaues Bild hat. */
    private fun render(p: Project, position: Long, isPlaying: Boolean, width: Int, height: Int, fbo: Int): Boolean {
        val comp = compositor ?: return true
        comp.beginFrame()
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
        GLES30.glViewport(0, 0, width, height)
        GLES30.glClearColor(0f, 0f, 0f, 1f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
        var settled = true
        val tick = ++renderTick
        val budget = if (isPlaying) PLAY_BUDGET_MS else STILL_BUDGET_MS
        val frameIndex = position / 33_333

        /** Quelle eines Clips bereitstellen; null, wenn (noch) kein Bild da ist. */
        fun prepared(clip: Clip, sourceUs: Long): FrameSource? {
            val asset = p.asset(clip.assetId) ?: return null
            val entry = sourceFor(clip, asset) ?: return null
            entry.lastUsed = tick
            // Handles hinter dem Dateiende: letztes Bild halten
            val us = if (asset.type == MediaType.VIDEO && asset.durationUs > 0) sourceUs.coerceIn(0L, max(0L, asset.durationUs - HOLD_BEFORE_END_US)) else sourceUs
            val ready = entry.source.prepare(us, budget)
            if (!isAt(entry.source, us)) settled = false
            return entry.source.takeIf { ready }
        }

        // Unterste Ebene zuerst, die oberste liegt vorne; Übergänge mischen zwei Seiten
        for (plan in TransitionLayout.layersAt(p.timeline, position)) {
            when (plan) {
                is LayerPlan.Single -> {
                    val source = prepared(plan.clip, plan.sourceUs) ?: continue
                    // Keyframes: Look (Transformation, Effektintensität) an genau dieser Quellzeit
                    comp.drawLayer(source, plan.clip.lookAt(plan.sourceUs), width, height, fbo, frameIndex)
                }
                is LayerPlan.Blend -> {
                    val from = VideoCompositor.BlendSide(plan.from?.let { prepared(it, plan.fromSourceUs) }, plan.from?.lookAt(plan.fromSourceUs) ?: ClipLook(), plan.fromBlack)
                    val to = VideoCompositor.BlendSide(plan.to?.let { prepared(it, plan.toSourceUs) }, plan.to?.lookAt(plan.toSourceUs) ?: ClipLook(), plan.toBlack)
                    comp.drawTransition(from, to, plan.resolved, plan.progress, width, height, fbo, frameIndex)
                }
            }
        }
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
        if (tick % 60 == 0L) releaseUnusedSources(force = false)
        return settled
    }

    private var renderTick = 0L

    private fun isAt(source: FrameSource, sourceUs: Long): Boolean = when (source) {
        is DecoderFrameSource -> source.isAt(sourceUs)
        else -> true
    }

    private fun sourceFor(clip: Clip, asset: MediaAsset): SourceEntry? {
        val key = "${clip.id}/${asset.id}"
        sources[key]?.let { return it }
        val source = try {
            when (asset.type) {
                MediaType.IMAGE -> BitmapFrameSource(context, asset)
                MediaType.VIDEO -> try {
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
        return SourceEntry(source, renderTick).also { sources[key] = it }
    }

    private fun releaseUnusedSources(force: Boolean) {
        val limit = if (force) 0 else 90
        val iterator = sources.entries.iterator()
        while (iterator.hasNext()) {
            val (_, entry) = iterator.next()
            if (renderTick - entry.lastUsed > limit || (force && entry.lastUsed < renderTick)) {
                entry.source.release()
                iterator.remove()
            }
        }
        compositor?.trim()
    }

    override suspend fun snapshot(positionUs: Long, width: Int, height: Int): VideoSnapshot? = suspendCancellableCoroutine { cont ->
        handler.post {
            val result = runCatching {
                val core = egl ?: return@runCatching null
                val p = project ?: return@runCatching null
                core.makeOffscreenCurrent()
                val fb = Framebuffer(width, height)
                try {
                    var tries = 0
                    while (!render(p, positionUs, false, width, height, fb.fbo) && tries++ < 30) Unit
                    GLES30.glFinish()
                    val buffer = ByteBuffer.allocateDirect(width * height * 4).order(ByteOrder.nativeOrder())
                    fb.bind()
                    GLES30.glReadPixels(0, 0, width, height, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, buffer)
                    Gl.check("glReadPixels")
                    val bytes = ByteArray(width * height * 4)
                    buffer.get(bytes)
                    // GL: Zeile 0 unten → ARGB mit Zeile 0 oben
                    val argb = IntArray(width * height)
                    for (y in 0 until height) {
                        val row = (height - 1 - y) * width * 4
                        for (x in 0 until width) {
                            val i = row + x * 4
                            argb[y * width + x] = ((bytes[i + 3].toInt() and 0xFF) shl 24) or ((bytes[i].toInt() and 0xFF) shl 16) or
                                ((bytes[i + 1].toInt() and 0xFF) shl 8) or (bytes[i + 2].toInt() and 0xFF)
                        }
                    }
                    VideoSnapshot(width, height, argb)
                } finally {
                    GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
                    fb.release()
                }
            }.onFailure { Log.e(TAG, "Standbild fehlgeschlagen", it) }.getOrNull()
            cont.resume(result)
        }
    }

    /** Anzahl GPU-Pässe des letzten Bilds. */
    val lastPasses: Int get() = compositor?.passes ?: 0

    override fun release() {
        scope.cancel()
        onGl {
            sources.values.forEach { runCatching { it.source.release() } }
            sources.clear()
            compositor?.release()
            compositor = null
            window?.let { egl?.releaseSurface(it) }
            window = null
            egl?.release()
            egl = null
        }
        thread.quitSafely()
    }

    companion object {
        private const val TAG = "VideoPreview"
        private const val PLAY_BUDGET_MS = 30L
        private const val STILL_BUDGET_MS = 400L
        private const val HOLD_BEFORE_END_US = 20_000L
    }
}
