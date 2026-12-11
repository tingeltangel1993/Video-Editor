package com.tingeltangel.videoeditor.engine.android.motion

import android.content.Context
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.util.Log
import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.core.model.MediaType
import com.tingeltangel.videoeditor.core.model.MotionAnalysis
import com.tingeltangel.videoeditor.core.model.MotionTrack
import com.tingeltangel.videoeditor.core.model.Packed
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.TrackingMode
import com.tingeltangel.videoeditor.core.model.Timecode
import com.tingeltangel.videoeditor.core.motion.CameraMotion
import com.tingeltangel.videoeditor.core.motion.GrayImage
import com.tingeltangel.videoeditor.core.motion.Pyramid
import com.tingeltangel.videoeditor.core.motion.SurfaceTracker
import com.tingeltangel.videoeditor.core.motion.TrackerKind
import com.tingeltangel.videoeditor.engine.android.video.DecoderFrameSource
import com.tingeltangel.videoeditor.engine.android.video.EglCore
import com.tingeltangel.videoeditor.engine.android.video.FrameCallbacks
import com.tingeltangel.videoeditor.engine.android.video.TimelineRenderer
import com.tingeltangel.videoeditor.engine.android.video.VideoCompositor
import com.tingeltangel.videoeditor.engine.android.vfi.SourceTimestamps
import com.tingeltangel.videoeditor.engine.api.video.MotionEngine
import com.tingeltangel.videoeditor.engine.api.video.MotionOutcome
import com.tingeltangel.videoeditor.engine.api.video.MotionState
import com.tingeltangel.videoeditor.engine.api.video.MotionTask
import com.tingeltangel.videoeditor.engine.api.video.TrackRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Bewegungsanalyse auf dem Gerät: eigener Thread mit eigenem GL-Kontext und Video-Dekoder
 * (Hardware-Dekodierung in eine GPU-Textur, Verkleinern auf der GPU, Auslesen in Analysegröße),
 * die Rechnung selbst in [com.tingeltangel.videoeditor.core.motion]. Läuft unabhängig von der
 * Wiedergabe; die Oberfläche bleibt bedienbar. Höchstens eine Analyse gleichzeitig – eine neue
 * beendet die laufende.
 */
class MotionAnalyzer(context: Context) : MotionEngine {
    private val appContext = context.applicationContext
    private val thread = HandlerThread("Bewegungsanalyse", Process.THREAD_PRIORITY_BACKGROUND + Process.THREAD_PRIORITY_MORE_FAVORABLE).apply { start() }
    private val handler = Handler(thread.looper)
    private val main = Handler(Looper.getMainLooper())
    private val _state = MutableStateFlow<MotionState>(MotionState.Idle)
    override val state: StateFlow<MotionState> = _state.asStateFlow()

    @Volatile private var generation = 0
    @Volatile private var released = false

    // Nur auf [thread]
    private var egl: EglCore? = null
    private var compositor: VideoCompositor? = null
    private var buffer: ByteBuffer? = null

    override fun stabilize(project: Project, clipId: String, onResult: (MotionAnalysis) -> Unit) {
        val clip = project.timeline.findClip(clipId) ?: return
        val asset = project.asset(clip.assetId)?.takeIf { it.type == MediaType.VIDEO } ?: return
        val from = max(0L, clip.sourceInUs - MARGIN_US)
        val to = clip.sourceInUs + clip.sourceDurationUs + MARGIN_US
        // Bereits gemessen (anderer Clip desselben Mediums, z. B. nach Teilen)? Dann übernehmen.
        project.timeline.tracks.flatMap { it.clips }.mapNotNull { it.stabilization?.analysis }
            .firstOrNull { it.assetId == asset.id && it.covers(clip.sourceInUs, clip.sourceInUs + clip.sourceDurationUs) }
            ?.let { cached ->
                Log.i(TAG, "Stabilisierung ${asset.name}: vorhandene Analyse übernommen")
                onResult(cached)
                return
            }
        val gen = ++generation
        val task = MotionTask.Stabilize(clipId)
        _state.value = MotionState.Running(task, 0, 0, 0f, from)
        handler.post { runCatchingJob(task, gen) { analyze(asset, from, to, task, gen, onResult) } }
    }

    override fun track(request: TrackRequest, onFrames: (Map<Long, Pair<FloatArray, Int>>) -> Unit) {
        val clip = request.project.timeline.findClip(request.clipId) ?: return
        val asset = request.project.asset(clip.assetId)?.takeIf { it.type == MediaType.VIDEO } ?: return
        val gen = ++generation
        val task = MotionTask.Track(request.clipId, request.trackId, request.forward)
        _state.value = MotionState.Running(task, 0, 0, 0f, request.startUs)
        handler.post { runCatchingJob(task, gen) { trackJob(asset, request, task, gen, onFrames) } }
    }

    override fun stop() {
        generation++
    }

    private inline fun runCatchingJob(task: MotionTask, gen: Int, block: () -> Unit) {
        if (released || gen != generation) return
        try {
            block()
        } catch (t: Throwable) {
            Log.e(TAG, "Bewegungsanalyse fehlgeschlagen", t)
            finish(task, MotionOutcome.FAILED, "Analyse fehlgeschlagen: ${t.message ?: t.javaClass.simpleName}", 0, 0f, 0)
        }
    }

    // region Stabilisierung

    private fun analyze(asset: MediaAsset, fromUs: Long, toUs: Long, task: MotionTask, gen: Int, onResult: (MotionAnalysis) -> Unit) {
        val comp = ensureGl() ?: return finish(task, MotionOutcome.FAILED, "Kein GL-Kontext für die Analyse", 0, 0f, fromUs)
        val pts = SourceTimestamps.of(appContext, asset.uri)
        val indices = pts.indices.filter { pts[it] in fromUs..toUs }
        if (indices.size < 2) return finish(task, MotionOutcome.FAILED, "Zu wenige Bilder für die Analyse", 0, 0f, fromUs)
        val decoder = DecoderFrameSource(appContext, asset, FrameCallbacks.handler)
        try {
            val (w, h) = analysisSize(decoder, STABILIZE_EDGE)
            val times = IntArray(indices.size)
            val steps = FloatArray(indices.size * 4)
            var prev: Pyramid? = null
            var gray: GrayImage? = null
            val started = SystemClock.elapsedRealtime()
            for ((n, i) in indices.withIndex()) {
                if (gen != generation || released) {
                    return finish(task, MotionOutcome.STOPPED, "Analyse angehalten", n, msPerFrame(started, n), pts[i])
                }
                times[n] = (pts[i] - pts[indices[0]]).toInt()
                val img = readGray(comp, decoder, pts[i], w, h, gray)
                if (img == null) {
                    // Nicht dekodierbar: Übergang als nicht messbar
                    for (k in 0..3) steps[n * 4 + k] = Float.NaN
                    prev = null
                    continue
                }
                gray = null
                val pyr = Pyramid(img, PYRAMID_LEVELS)
                if (n > 0) {
                    val p = prev
                    if (p == null) {
                        for (k in 0..3) steps[n * 4 + k] = Float.NaN
                    } else {
                        val step = CameraMotion.estimate(p, pyr)
                        if (step.valid) {
                            steps[n * 4] = step.dx.toFloat(); steps[n * 4 + 1] = step.dy.toFloat()
                            steps[n * 4 + 2] = step.angle.toFloat(); steps[n * 4 + 3] = (step.scale - 1).toFloat()
                        } else for (k in 0..3) steps[n * 4 + k] = Float.NaN
                    }
                }
                prev = pyr
                if (n % PROGRESS_EVERY == 0) _state.value = MotionState.Running(task, n + 1, indices.size, msPerFrame(started, n + 1), pts[i])
            }
            val ms = msPerFrame(started, indices.size)
            val analysis = MotionAnalysis(
                assetId = asset.id,
                startUs = pts[indices.first()],
                endUs = pts[indices.last()],
                aspect = decoder.width / decoder.height.toFloat(),
                analysisEdge = max(w, h),
                times = Packed.ints(times),
                steps = Packed.floats(steps),
            )
            Log.i(TAG, "Stabilisierung ${asset.name}: ${indices.size} Bilder in ${w}×$h, ${"%.1f".format(ms)} ms je Bild")
            main.post { if (gen == generation) onResult(analysis) }
            finish(task, MotionOutcome.DONE, "Bewegung analysiert (${indices.size} Bilder)", indices.size, ms, pts[indices.last()])
        } finally {
            decoder.release()
        }
    }

    // endregion

    // region Tracking

    private fun trackJob(asset: MediaAsset, r: TrackRequest, task: MotionTask, gen: Int, onFrames: (Map<Long, Pair<FloatArray, Int>>) -> Unit) {
        val comp = ensureGl() ?: return finish(task, MotionOutcome.FAILED, "Kein GL-Kontext für das Tracking", 0, 0f, r.startUs)
        val pts = SourceTimestamps.of(appContext, asset.uri)
        if (pts.isEmpty()) return finish(task, MotionOutcome.FAILED, "Keine Bilder im Video", 0, 0f, r.startUs)
        val decoder = DecoderFrameSource(appContext, asset, FrameCallbacks.handler)
        try {
            val (w, h) = analysisSize(decoder, TRACK_EDGE)
            fun toPx(q: FloatArray) = DoubleArray(8) { if (it % 2 == 0) q[it] * w.toDouble() else q[it] * h.toDouble() }
            fun toNorm(q: DoubleArray) = FloatArray(8) { if (it % 2 == 0) (q[it] / w).toFloat() else (q[it] / h).toFloat() }
            val startIndex = nearestIndex(pts, r.startUs)
            val startImg = readGray(comp, decoder, pts[startIndex], w, h, null) ?: return finish(task, MotionOutcome.FAILED, "Startbild nicht lesbar", 0, 0f, r.startUs)
            val startPyr = Pyramid(startImg, PYRAMID_LEVELS)
            val templateIndex = nearestIndex(pts, r.templateUs)
            val templatePyr = if (templateIndex == startIndex) startPyr else readGray(comp, decoder, pts[templateIndex], w, h, null)?.let { Pyramid(it, PYRAMID_LEVELS) }
            val kind = when (r.mode) {
                TrackingMode.POINT -> TrackerKind.POINT
                TrackingMode.OBJECT -> TrackerKind.OBJECT
                TrackingMode.PLANAR -> TrackerKind.PLANAR
            }
            val tracker = SurfaceTracker(kind, startPyr, toPx(r.startQuad), templatePyr ?: startPyr, toPx(if (templatePyr != null) r.templateQuad else r.startQuad))
            // Reihenfolge der Bilder
            val order: List<Int> = if (r.forward) {
                (startIndex + 1 until pts.size).takeWhile { pts[it] <= r.limitUs }
            } else {
                (startIndex - 1 downTo 0).takeWhile { pts[it] >= r.limitUs }
            }
            val batch = HashMap<Long, Pair<FloatArray, Int>>()
            batch[pts[startIndex]] = r.startQuad to MotionTrack.FLAG_TRACKED
            var prev = startPyr
            val started = SystemClock.elapsedRealtime()
            var done = 0
            fun flush() {
                if (batch.isEmpty()) return
                val copy = HashMap(batch)
                batch.clear()
                main.post { if (gen == generation || copy.isNotEmpty()) onFrames(copy) }
            }
            // Rückwärts: Abschnittsweise vorwärts dekodieren und dann rückwärts verfolgen
            var k = 0
            while (k < order.size) {
                val chunk: List<Pair<Int, GrayImage>> = if (r.forward) {
                    val i = order[k]
                    val img = readGray(comp, decoder, pts[i], w, h, null) ?: return lost(task, r, pts[i], done, started, batch, ::flush, "Bild nicht lesbar")
                    listOf(i to img)
                } else {
                    val slice = order.subList(k, minOf(order.size, k + BACKWARD_CHUNK))
                    val ascending = slice.sorted()
                    val images = ascending.map { i -> i to (readGray(comp, decoder, pts[i], w, h, null) ?: return lost(task, r, pts[i], done, started, batch, ::flush, "Bild nicht lesbar")) }
                    images.sortedByDescending { it.first }
                }
                for ((i, img) in chunk) {
                    if (gen != generation || released) {
                        flush()
                        return finish(task, MotionOutcome.STOPPED, "Tracking angehalten bei ${Timecode.formatShort(pts[i])}", done, msPerFrame(started, done), pts[i])
                    }
                    val cur = Pyramid(img, PYRAMID_LEVELS)
                    val step = tracker.step(prev, cur)
                    done++
                    if (!step.ok) {
                        batch[pts[i]] = toNorm(step.quad) to MotionTrack.FLAG_LOST
                        flush()
                        return finish(
                            task, MotionOutcome.LOST,
                            "Tracking bei ${Timecode.formatShort(pts[i])} verloren – Bereich dort anpassen und fortsetzen",
                            done, msPerFrame(started, done), pts[i],
                        )
                    }
                    batch[pts[i]] = toNorm(step.quad) to MotionTrack.FLAG_TRACKED
                    prev = cur
                    if (done % FLUSH_EVERY == 0) {
                        flush()
                        _state.value = MotionState.Running(task, done, order.size, msPerFrame(started, done), pts[i])
                    }
                }
                k += chunk.size
            }
            flush()
            val ms = msPerFrame(started, done)
            Log.i(TAG, "Tracking ${r.mode.label} ${asset.name}: $done Bilder ${if (r.forward) "vorwärts" else "rückwärts"} in ${w}×$h, ${"%.1f".format(ms)} ms je Bild")
            finish(task, MotionOutcome.DONE, "Tracking fertig ($done Bilder)", done, ms, if (order.isEmpty()) r.startUs else pts[order.last()])
        } finally {
            decoder.release()
        }
    }

    private fun lost(task: MotionTask, r: TrackRequest, atUs: Long, done: Int, started: Long, batch: Map<Long, Pair<FloatArray, Int>>, flush: () -> Unit, why: String) {
        flush()
        finish(task, MotionOutcome.FAILED, "$why (${Timecode.formatShort(atUs)})", done, msPerFrame(started, done), atUs)
    }

    // endregion

    private fun finish(task: MotionTask, outcome: MotionOutcome, message: String, frames: Int, ms: Float, positionUs: Long) {
        _state.value = MotionState.Finished(task, outcome, message, frames, ms, positionUs)
    }

    private fun msPerFrame(started: Long, frames: Int) = if (frames <= 0) 0f else (SystemClock.elapsedRealtime() - started) / frames.toFloat()

    private fun nearestIndex(pts: LongArray, us: Long): Int {
        var best = 0
        for (i in pts.indices) if (kotlin.math.abs(pts[i] - us) < kotlin.math.abs(pts[best] - us)) best = i
        return best
    }

    private fun analysisSize(decoder: DecoderFrameSource, edge: Int): Pair<Int, Int> {
        val w = max(1, decoder.width)
        val h = max(1, decoder.height)
        val f = minOf(1f, edge / max(w, h).toFloat())
        return max(32, (w * f).roundToInt()) to max(32, (h * f).roundToInt())
    }

    /** Bild an [ptsUs] dekodieren, auf der GPU verkleinern und als Graubild lesen (null = nicht dekodierbar). */
    private fun readGray(comp: VideoCompositor, decoder: DecoderFrameSource, ptsUs: Long, w: Int, h: Int, reuse: GrayImage?): GrayImage? {
        var ok = false
        for (attempt in 0 until DECODE_ATTEMPTS) {
            decoder.prepare(ptsUs, TimelineRenderer.EXACT_BUDGET_MS)
            if (decoder.isAt(ptsUs)) { ok = true; break }
        }
        if (!ok) {
            Log.w(TAG, "Bild bei $ptsUs µs nicht dekodierbar")
            return null
        }
        val buf = buffer?.takeIf { it.capacity() == w * h * 4 } ?: ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder()).also { buffer = it }
        comp.readFrame(decoder, w, h, buf)
        return GrayImage.fromRgba(buf, w, h, bottomUp = true, into = reuse)
    }

    private fun ensureGl(): VideoCompositor? {
        compositor?.let { return it }
        return try {
            val core = EglCore()
            core.makeOffscreenCurrent()
            egl = core
            VideoCompositor(null).also { compositor = it }
        } catch (t: Throwable) {
            Log.e(TAG, "Kein GL-Kontext für die Bewegungsanalyse", t)
            null
        }
    }

    override fun release() {
        released = true
        generation++
        handler.post {
            compositor?.release()
            compositor = null
            egl?.release()
            egl = null
            thread.quitSafely()
        }
    }

    private companion object {
        const val TAG = "Bewegungsanalyse"
        const val STABILIZE_EDGE = 480
        const val TRACK_EDGE = 640
        const val PYRAMID_LEVELS = 4
        const val MARGIN_US = 500_000L
        const val PROGRESS_EVERY = 4
        const val FLUSH_EVERY = 4
        const val BACKWARD_CHUNK = 12
        const val DECODE_ATTEMPTS = 8
    }
}
