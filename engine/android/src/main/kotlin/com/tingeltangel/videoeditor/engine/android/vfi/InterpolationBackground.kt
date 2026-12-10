package com.tingeltangel.videoeditor.engine.android.vfi

import android.content.Context
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.util.Log
import com.tingeltangel.videoeditor.core.model.FrameRate
import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.core.model.MediaType
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.engine.android.video.EglCore
import com.tingeltangel.videoeditor.engine.android.video.InterpolationProducer
import com.tingeltangel.videoeditor.engine.android.video.VideoCompositor
import com.tingeltangel.videoeditor.engine.api.video.FrameInterpolationEngine
import com.tingeltangel.videoeditor.engine.api.video.InterpolationStatus
import com.tingeltangel.videoeditor.engine.api.video.InterpolationTiming
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap

/**
 * Berechnet die Vorschau-Zwischenbilder aller Clips mit KI-Interpolation im Hintergrund (eigener
 * Thread mit eigenem GL-Kontext und Dekoder, niedrige Priorität) und legt sie im
 * [InterpolationCache] ab – in Abschnitten von wenigen Bildern, beginnend dort, wo die Vorschau
 * gerade steht. So läuft die Zeitlupe danach flüssig mit Zwischenbildern; bis dahin zeigt die
 * Wiedergabe die herkömmliche Zeitlupe.
 */
class InterpolationBackground(context: Context) : FrameInterpolationEngine {
    private val appContext = context.applicationContext
    val interpolator = FrameInterpolator.shared(appContext)
    val cache = InterpolationCache(File(appContext.cacheDir, "interpolation"))
    override val status: StateFlow<InterpolationStatus> = interpolator.status

    private val thread = HandlerThread("Zwischenbilder", Process.THREAD_PRIORITY_BACKGROUND).apply { start() }
    private val handler = Handler(thread.looper)

    private data class Job(val clipId: String, val asset: MediaAsset, val speed: Float, val frameRate: FrameRate, val fromUs: Long, val toUs: Long)

    @Volatile private var jobs: List<Job> = emptyList()
    private val requested = ConcurrentHashMap<String, Long>()
    @Volatile private var posted = false
    @Volatile private var released = false

    // Nur auf [thread]
    private var egl: EglCore? = null
    private var compositor: VideoCompositor? = null
    private val producers = HashMap<String, InterpolationProducer>()
    private var buffer: ByteBuffer? = null
    private val progress = HashMap<String, Float>()

    override fun load(project: Project) {
        val list = project.timeline.tracks.filter { it.isVisible }.flatMap { it.clips }
            .filter { InterpolationTiming.isActive(it) }
            .mapNotNull { clip ->
                val asset = project.asset(clip.assetId)?.takeIf { it.type == MediaType.VIDEO } ?: return@mapNotNull null
                Job(clip.id, asset, clip.speed, project.settings.frameRate, clip.sourceInUs, clip.sourceInUs + clip.sourceDurationUs)
            }
        if (list == jobs) return
        jobs = list
        schedule()
    }

    /** Die Vorschau steht bei Rasterpunkt [index] von Clip [clipId]: dort zuerst rechnen. */
    fun request(clipId: String, index: Long) {
        if (requested.put(clipId, index) != index) schedule()
    }

    private fun schedule() {
        if (released || posted) return
        posted = true
        handler.post(work)
    }

    private val work = Runnable {
        posted = false
        try {
            step()
        } catch (t: Throwable) {
            Log.e(TAG, "Hintergrundberechnung abgebrochen", t)
        }
    }

    /** Rechnet einen kurzen Abschnitt und plant sich neu ein, solange etwas fehlt. */
    private fun step() {
        val current = jobs
        // Nicht mehr benötigte Dekoder schließen
        val assets = current.map { it.asset.id }.toSet()
        producers.keys.filter { it !in assets }.forEach { producers.remove(it)?.release() }
        if (current.isEmpty()) {
            publish(emptyMap())
            return
        }
        if (!interpolator.ensureLoaded()) return
        val comp = ensureGl() ?: return
        var remaining = false
        val result = HashMap<String, Float>()
        // Zuerst der Clip, an dem die Vorschau zuletzt stand
        val ordered = current.sortedByDescending { if (requested.containsKey(it.clipId)) 1 else 0 }
        var budget = FRAMES_PER_STEP
        for (job in ordered) {
            val producer = producers[job.asset.id] ?: try {
                InterpolationProducer(appContext, job.asset, comp, interpolator).also { producers[job.asset.id] = it }
            } catch (t: Throwable) {
                Log.e(TAG, "Dekoder für ${job.asset.name} nicht verfügbar", t)
                null
            } ?: continue
            val step = InterpolationTiming.gridStepUs(job.speed, job.frameRate)
            val (w, h) = producer.size(interpolator.maxEdge(export = false))
            val key = cache.key(job.asset.uri, step, w, h)
            val first = InterpolationTiming.gridIndex(job.fromUs, step)
            val last = InterpolationTiming.gridIndex(job.toUs, step)
            val start = (requested[job.clipId] ?: first).coerceIn(first, last)
            var n = start
            var done = 0
            while (budget > 0 && jobs === current) {
                val next = nextMissing(key, n, start, first, last) ?: break
                val buf = buffer(w, h)
                if (producer.render(InterpolationTiming.choose(producer.pts, next * step), w, h, buf) == null) break
                cache.store(key, next, buf, w, h)
                n = next + 1
                budget--
                done++
            }
            val total = (last - first + 1).coerceAtLeast(1)
            val have = cache.count(key, first, last)
            result[job.clipId] = (have / total.toFloat()).coerceIn(0f, 1f)
            if (have < total) remaining = true
            if (jobs !== current) break
        }
        publish(result)
        if (remaining && jobs === current) schedule() else if (jobs !== current) schedule() else cache.trim()
    }

    /** Nächster fehlender Rasterpunkt ab [from] (bis [last], danach von [first] bis [start]). */
    private fun nextMissing(key: String, from: Long, start: Long, first: Long, last: Long): Long? {
        var n = from
        while (n <= last) {
            if (!cache.has(key, n)) return n
            n++
        }
        n = first
        while (n < start) {
            if (!cache.has(key, n)) return n
            n++
        }
        return null
    }

    private fun ensureGl(): VideoCompositor? {
        compositor?.let { return it }
        return try {
            val core = EglCore()
            core.makeOffscreenCurrent()
            egl = core
            VideoCompositor(null).also { compositor = it }
        } catch (t: Throwable) {
            Log.e(TAG, "Kein GL-Kontext für die Hintergrundberechnung", t)
            null
        }
    }

    private fun buffer(w: Int, h: Int): ByteBuffer {
        buffer?.let { if (it.capacity() == w * h * 4) return it }
        return ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder()).also { buffer = it }
    }

    private fun publish(map: Map<String, Float>) {
        if (map == progress) return
        progress.clear()
        progress.putAll(map)
        interpolator.publishPreviewProgress(HashMap(map))
    }

    fun release() {
        released = true
        jobs = emptyList()
        handler.post {
            producers.values.forEach { runCatching { it.release() } }
            producers.clear()
            compositor?.release()
            compositor = null
            egl?.release()
            egl = null
            thread.quitSafely()
        }
    }

    private companion object {
        const val TAG = "Interpolation"

        /** Bilder je Abschnitt, bevor neu priorisiert wird. */
        const val FRAMES_PER_STEP = 4
    }
}
