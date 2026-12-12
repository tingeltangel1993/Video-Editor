package com.tingeltangel.videoeditor.engine.android.cutout

import android.content.Context
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.util.Log
import com.tingeltangel.videoeditor.core.model.Clip
import com.tingeltangel.videoeditor.core.model.CocoClasses
import com.tingeltangel.videoeditor.core.model.Cutout
import com.tingeltangel.videoeditor.core.model.CutoutAnalysis
import com.tingeltangel.videoeditor.core.model.CutoutCategory
import com.tingeltangel.videoeditor.core.model.CutoutGeometry
import com.tingeltangel.videoeditor.core.model.CutoutStroke
import com.tingeltangel.videoeditor.core.model.CutoutTarget
import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.core.model.MediaType
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.Timecode
import com.tingeltangel.videoeditor.core.motion.Appearance
import com.tingeltangel.videoeditor.core.motion.Box
import com.tingeltangel.videoeditor.core.motion.CropPlanner
import com.tingeltangel.videoeditor.core.motion.CutoutTracker
import com.tingeltangel.videoeditor.core.motion.Detection
import com.tingeltangel.videoeditor.core.motion.FrameMask
import com.tingeltangel.videoeditor.core.motion.MaskFile
import com.tingeltangel.videoeditor.core.motion.MaskOps
import com.tingeltangel.videoeditor.core.motion.SamGeometry
import com.tingeltangel.videoeditor.core.motion.SoftMask
import com.tingeltangel.videoeditor.engine.android.video.DecoderFrameSource
import com.tingeltangel.videoeditor.engine.android.video.EglCore
import com.tingeltangel.videoeditor.engine.android.video.FrameCallbacks
import com.tingeltangel.videoeditor.engine.android.video.TimelineRenderer
import com.tingeltangel.videoeditor.engine.android.video.VideoCompositor
import com.tingeltangel.videoeditor.engine.android.vfi.SourceTimestamps
import com.tingeltangel.videoeditor.engine.api.video.CutoutCandidate
import com.tingeltangel.videoeditor.engine.api.video.CutoutEngine
import com.tingeltangel.videoeditor.engine.api.video.CutoutOutcome
import com.tingeltangel.videoeditor.engine.api.video.CutoutPhase
import com.tingeltangel.videoeditor.engine.api.video.CutoutPreview
import com.tingeltangel.videoeditor.engine.api.video.CutoutState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Automatisches Ausschneiden auf dem Gerät: eigener Thread mit eigenem GL-Kontext und Video-Dekoder,
 * KI-Modelle in ONNX Runtime ([SegmentationModels]).
 *
 * Je Quellbild: Objekterkennung im ganzen Bild (≈ 640 px), Zuordnung zum verfolgten Objekt
 * ([CutoutTracker]: Bewegung, Überlappung, Größe, Aussehen), dann Segmentierung eines Ausschnitts um
 * das Objekt in voller Quellauflösung (längste Seite 1024 px ins Modell) mit dem Rahmen und der Maske
 * des vorigen Bilds als Vorwissen – so bleibt die Maske von Bild zu Bild stabil und folgt Bewegung,
 * Drehung, Größe und Perspektive. Ergebnis: eine weiche Maske je Quellbild in einer eigenen Datei.
 *
 * Reihenfolge: vom Auswahlbild vorwärts bis zum Clipende, dann rückwärts bis zum Anfang. Abbruch
 * behält alles Berechnete; Fortsetzen rechnet nur fehlende Bilder.
 */
class CutoutAnalyzer(context: Context) : CutoutEngine {
    private val appContext = context.applicationContext
    private val thread = HandlerThread("Freistellung", Process.THREAD_PRIORITY_BACKGROUND + Process.THREAD_PRIORITY_MORE_FAVORABLE).apply { start() }
    private val handler = Handler(thread.looper)
    private val main = Handler(Looper.getMainLooper())
    private val _state = MutableStateFlow<CutoutState>(CutoutState.Idle)
    override val state: StateFlow<CutoutState> = _state.asStateFlow()
    override val available: Boolean = SegmentationModels.bundled(appContext)

    @Volatile private var generation = 0
    @Volatile private var released = false

    // Nur auf [thread]
    private var egl: EglCore? = null
    private var compositor: VideoCompositor? = null
    private var models: SegmentationModels? = null
    private var readBuffer: ByteBuffer? = null

    init {
        CutoutMaskStore.init(appContext)
    }

    /** Gerät und Ausführung der Modelle (nach dem ersten Laden), für Anzeige und Protokoll. */
    @Volatile var backend: String = ""
        private set

    override fun detect(project: Project, clipId: String, sourceUs: Long, onResult: (Long, List<CutoutCandidate>) -> Unit) {
        val (clip, asset) = resolve(project, clipId) ?: return
        val gen = ++generation
        _state.value = CutoutState.Running(clipId, CutoutPhase.DETECTING, 0, 0, 0f, sourceUs)
        handler.post { job(clipId, CutoutPhase.DETECTING, gen) { detectJob(clip, asset, sourceUs, gen, onResult) } }
    }

    override fun selectAt(project: Project, clipId: String, sourceUs: Long, x: Float, y: Float, onResult: (CutoutCandidate?) -> Unit) {
        val (clip, asset) = resolve(project, clipId) ?: return
        val gen = ++generation
        _state.value = CutoutState.Running(clipId, CutoutPhase.SELECTING, 0, 0, 0f, sourceUs)
        handler.post { job(clipId, CutoutPhase.SELECTING, gen) { selectJob(clip, asset, sourceUs, x, y, gen, onResult) } }
    }

    override fun analyze(project: Project, clipId: String, onResult: (CutoutAnalysis) -> Unit) {
        val (clip, asset) = resolve(project, clipId) ?: return
        val cutout = clip.cutout ?: return
        val gen = ++generation
        _state.value = CutoutState.Running(clipId, CutoutPhase.ANALYZING, 0, 0, 0f, cutout.target.refUs)
        handler.post {
            job(clipId, CutoutPhase.ANALYZING, gen) {
                runAnalysis(clip, asset, cutout, CutoutPhase.ANALYZING, cutout.target.refUs, Long.MIN_VALUE, Long.MAX_VALUE, gen, onResult)
            }
        }
    }

    override fun recompute(project: Project, clipId: String, anchorUs: Long, fromUs: Long, toUs: Long, onResult: (CutoutAnalysis) -> Unit) {
        val (clip, asset) = resolve(project, clipId) ?: return
        val cutout = clip.cutout?.takeIf { it.analysis != null } ?: return
        val gen = ++generation
        _state.value = CutoutState.Running(clipId, CutoutPhase.RECOMPUTING, 0, 0, 0f, anchorUs)
        handler.post {
            job(clipId, CutoutPhase.RECOMPUTING, gen) {
                runAnalysis(clip, asset, cutout, CutoutPhase.RECOMPUTING, anchorUs, fromUs, toUs, gen, onResult)
            }
        }
    }

    override fun stop() {
        generation++
    }

    override fun cleanUp(used: Set<String>) {
        handler.post { CutoutMaskStore.cleanUp(appContext, used) }
    }

    private fun resolve(project: Project, clipId: String): Pair<Clip, MediaAsset>? {
        val clip = project.timeline.findClip(clipId) ?: return null
        val asset = project.asset(clip.assetId)?.takeIf { it.type == MediaType.VIDEO } ?: return null
        return clip to asset
    }

    private inline fun job(clipId: String, phase: CutoutPhase, gen: Int, block: () -> Unit) {
        if (released || gen != generation) return
        try {
            block()
        } catch (t: Throwable) {
            Log.e(TAG, "Freistellung fehlgeschlagen (${phase.label})", t)
            val why = when (t) {
                is OutOfMemoryError -> "zu wenig Arbeitsspeicher"
                else -> t.message ?: t.javaClass.simpleName
            }
            finish(clipId, phase, CutoutOutcome.FAILED, "${phase.label} fehlgeschlagen: $why", 0, 0f)
        }
    }

    private fun finish(clipId: String, phase: CutoutPhase, outcome: CutoutOutcome, message: String, frames: Int, ms: Float) {
        _state.value = CutoutState.Finished(clipId, phase, outcome, message, frames, ms)
    }

    // region Erkennung und Auswahl

    private fun detectJob(clip: Clip, asset: MediaAsset, sourceUs: Long, gen: Int, onResult: (Long, List<CutoutCandidate>) -> Unit) {
        val m = ensureModels(clip.id) ?: return
        val comp = ensureGl() ?: return finish(clip.id, CutoutPhase.DETECTING, CutoutOutcome.FAILED, "Kein GL-Kontext", 0, 0f)
        val pts = SourceTimestamps.of(appContext, asset.uri)
        if (pts.isEmpty()) return finish(clip.id, CutoutPhase.DETECTING, CutoutOutcome.FAILED, "Keine Bilder im Video", 0, 0f)
        val us = pts[nearestIndex(pts, sourceUs)]
        val decoder = DecoderFrameSource(appContext, asset, FrameCallbacks.handler)
        try {
            val (aw, ah) = analysisSize(decoder)
            val img = readFull(comp, decoder, us, aw, ah)
                ?: return finish(clip.id, CutoutPhase.DETECTING, CutoutOutcome.FAILED, "Bild nicht lesbar", 0, 0f)
            val dets = m.detect(img, aw, ah)
            val candidates = candidates(dets, aw, ah, us)
            Log.i(TAG, "Erkennung ${asset.name} bei ${Timecode.formatShort(us)}: ${candidates.size} Kandidaten in ${m.lastDetectMs} ms (${m.backend})")
            main.post { if (gen == generation) onResult(us, candidates) }
            val msg = if (dets.isEmpty()) "Kein Objekt erkannt – auf ein Objekt im Bild tippen" else "${dets.size} ${if (dets.size == 1) "Objekt" else "Objekte"} erkannt"
            finish(clip.id, CutoutPhase.DETECTING, CutoutOutcome.DONE, msg, 1, m.lastDetectMs.toFloat())
        } finally {
            decoder.release()
        }
    }

    /** Erkennungen als Auswahl: nach Klasse nummeriert (von links), bei Personen zusätzlich der Kopf. */
    private fun candidates(dets: List<Detection>, aw: Int, ah: Int, us: Long): List<CutoutCandidate> {
        val out = ArrayList<CutoutCandidate>()
        val byClass = dets.groupBy { it.classId }
        for ((cls, list) in byClass) {
            val sorted = list.sortedBy { it.box.cx }
            for ((i, d) in sorted.withIndex()) {
                val name = CocoClasses.name(cls)
                val label = if (sorted.size > 1) "$name ${i + 1}" else name
                val box = normList(d.box, aw, ah)
                out += CutoutCandidate(CutoutTarget(CocoClasses.category(cls), label, cls, us, box), d.confidence)
                if (cls == 0 && d.box.height >= ah * 0.18f) {
                    out += CutoutCandidate(CutoutTarget(CutoutCategory.HEAD, "Kopf von $label", 0, us, box), d.confidence * 0.9f)
                }
            }
        }
        return out.sortedWith(compareBy<CutoutCandidate> { it.target.category.ordinal }.thenBy { it.target.box[0] }).take(MAX_CANDIDATES)
    }

    private fun selectJob(clip: Clip, asset: MediaAsset, sourceUs: Long, x: Float, y: Float, gen: Int, onResult: (CutoutCandidate?) -> Unit) {
        val m = ensureModels(clip.id) ?: return
        val comp = ensureGl() ?: return finish(clip.id, CutoutPhase.SELECTING, CutoutOutcome.FAILED, "Kein GL-Kontext", 0, 0f)
        val pts = SourceTimestamps.of(appContext, asset.uri)
        if (pts.isEmpty()) return finish(clip.id, CutoutPhase.SELECTING, CutoutOutcome.FAILED, "Keine Bilder im Video", 0, 0f)
        val us = pts[nearestIndex(pts, sourceUs)]
        val decoder = DecoderFrameSource(appContext, asset, FrameCallbacks.handler)
        try {
            val t0 = SystemClock.elapsedRealtime()
            val (aw, ah) = analysisSize(decoder)
            val img = readFull(comp, decoder, us, aw, ah)
                ?: return finish(clip.id, CutoutPhase.SELECTING, CutoutOutcome.FAILED, "Bild nicht lesbar", 0, 0f)
            val dets = m.detect(img, aw, ah)
            // Ganzes Bild segmentieren, Hinweis = angetippter Punkt
            val crop = Box(0f, 0f, aw.toFloat(), ah.toFloat())
            val (cw, ch) = CropPlanner.inputSize(crop)
            val region = readRegion(comp, decoder, Box(0f, 0f, 1f, 1f), cw, ch)
            val (mw, mh) = maskSize(Box(0f, 0f, 1f, 1f), decoder.width, decoder.height)
            val px = x * aw
            val py = y * ah
            val (ix, iy) = SamGeometry.toInput(px, py, crop)
            val result = m.encode(region, cw, ch).use { emb ->
                m.decode(emb, floatArrayOf(ix, iy, 0f, 0f), floatArrayOf(1f, -1f), null, mw, mh)
            }
            var mask = SoftMask.fromLogits(result.logits, result.maskW, result.maskH, MASK_EDGE)
            val tx = x * mask.width
            val ty = y * mask.height
            mask = MaskOps.keepComponents(mask, Box(tx - 2, ty - 2, tx + 3, ty + 3))
            val b = mask.bounds()
            if (b == null) {
                main.post { if (gen == generation) onResult(null) }
                return finish(clip.id, CutoutPhase.SELECTING, CutoutOutcome.DONE, "An dieser Stelle kein Objekt gefunden", 1, 0f)
            }
            val maskBox = Box(b[0] * aw / mask.width.toFloat(), b[1] * ah / mask.height.toFloat(), b[2] * aw / mask.width.toFloat(), b[3] * ah / mask.height.toFloat())
            // Passt eine Erkennung (gleiches Objekt)? Dann deren Klasse – die Verfolgung nutzt sie
            val match = dets.maxByOrNull { it.box.iou(maskBox) }?.takeIf { it.box.iou(maskBox) >= 0.5f }
            val target = if (match != null) {
                CutoutTarget(CocoClasses.category(match.classId), CocoClasses.name(match.classId), match.classId, us, normList(match.box, aw, ah), listOf(x, y))
            } else {
                CutoutTarget(CutoutCategory.SELECTION, "Auswahl", -1, us, normList(maskBox, aw, ah), listOf(x, y))
            }
            val ms = SystemClock.elapsedRealtime() - t0
            Log.i(TAG, "Auswahl per Tipp ${asset.name}: ${target.label}, Güte ${"%.2f".format(result.quality)}, $ms ms")
            main.post { if (gen == generation) onResult(CutoutCandidate(target, result.quality)) }
            finish(clip.id, CutoutPhase.SELECTING, CutoutOutcome.DONE, "${target.label} ausgewählt", 1, ms.toFloat())
        } finally {
            decoder.release()
        }
    }

    // endregion

    // region Masken berechnen

    /** Stand der Verfolgung in einer Richtung. */
    private class Seed(var tracker: CutoutTracker?, var prevMask: SoftMask?, var prevCrop: Box?)

    private fun runAnalysis(
        clip: Clip,
        asset: MediaAsset,
        cutout: Cutout,
        phase: CutoutPhase,
        anchorUs: Long,
        rangeFrom: Long,
        rangeTo: Long,
        gen: Int,
        onResult: (CutoutAnalysis) -> Unit,
    ) {
        val m = ensureModels(clip.id) ?: return
        val comp = ensureGl() ?: return finish(clip.id, phase, CutoutOutcome.FAILED, "Kein GL-Kontext", 0, 0f)
        val allPts = SourceTimestamps.of(appContext, asset.uri)
        val clipFrom = clip.sourceInUs - 1_000
        val clipTo = clip.sourceInUs + clip.sourceDurationUs
        val pts = allPts.filter { it in clipFrom..clipTo }.toLongArray()
        if (pts.isEmpty()) return finish(clip.id, phase, CutoutOutcome.FAILED, "Keine Bilder im Clip", 0, 0f)

        val old = cutout.analysis?.let { CutoutMaskStore.reader(it.maskFile) }
        if (phase == CutoutPhase.RECOMPUTING && old == null) return finish(clip.id, phase, CutoutOutcome.FAILED, "Masken fehlen – bitte neu berechnen", 0, 0f)
        val name = CutoutMaskStore.newName()
        val target = CutoutMaskStore.file(appContext, name)
        val tmp = File(target.parentFile, "$name.tmp")
        val writer = MaskFile.Writer(tmp)
        var ok = false
        val decoder = DecoderFrameSource(appContext, asset, FrameCallbacks.handler)
        try {
            // Vorhandene Masken übernehmen (Fortsetzen bzw. unveränderte Bilder einer Korrektur)
            val oldTimes = old?.timesUs?.toHashSet() ?: emptySet<Long>()
            old?.timesUs?.forEach { writer.copyFrom(old, it) }
            val needs = BooleanArray(pts.size) { i ->
                when (phase) {
                    CutoutPhase.RECOMPUTING -> pts[i] in rangeFrom..rangeTo
                    else -> pts[i] !in oldTimes
                }
            }
            val total = needs.count { it }
            if (total == 0) {
                writer.close()
                tmp.delete()
                val same = cutout.analysis!!.copy(complete = true)
                main.post { onResult(same) }
                return finish(clip.id, phase, CutoutOutcome.DONE, "Masken vollständig", 0, same.msPerFrame)
            }
            val (aw, ah) = analysisSize(decoder)
            val ctx = Ctx(m, comp, decoder, aw, ah, cutout, old, writer)
            val anchor = nearestIndex(pts, anchorUs)
            val started = SystemClock.elapsedRealtime()
            var done = 0
            var stoppedAt: Long? = null

            fun progress(us: Long, preview: CutoutPreview?) {
                _state.value = CutoutState.Running(clip.id, phase, done, total, msPerFrame(started, done), us, preview ?: (_state.value as? CutoutState.Running)?.preview)
            }

            /** Läuft eine Richtung ab; false = abgebrochen. */
            fun pass(order: IntProgression, seed: Seed, firstIsAnchor: Boolean): Boolean {
                var isAnchor = firstIsAnchor
                for (i in order) {
                    val us = pts[i]
                    if (!needs[i]) {
                        if (phase == CutoutPhase.RECOMPUTING) break // Bereichsende
                        // Bereits berechnet: Verfolgung von dort aus weiterführen
                        old?.let { r -> reseed(seed, r.read(r.nearest(us)), ctx) }
                        isAnchor = false
                        continue
                    }
                    if (gen != generation || released) { stoppedAt = us; return false }
                    val preview = processFrame(ctx, us, pts, i, seed, isAnchor, phase)
                    isAnchor = false
                    done++
                    if (done % PROGRESS_EVERY == 0 || preview != null) progress(us, preview)
                }
                return true
            }

            var completed: Boolean
            if (phase == CutoutPhase.RECOMPUTING) {
                // Korrektur: vorwärts durch den Bereich, ausgehend vom unveränderten Bild davor (so
                // stellt auch „Korrekturen verwerfen“ den ursprünglichen Stand wieder her)
                val first = needs.indexOfFirst { it }
                val seed = Seed(null, null, null)
                val r = old!!
                reseed(seed, r.read(r.nearest(pts[if (first > 0) first - 1 else first])), ctx)
                completed = pass(first until pts.size, seed, firstIsAnchor = first == 0)
            } else {
                // Ausgangslage am Ankerbild (Auswahlbild bzw. bereits berechnet beim Fortsetzen)
                val forwardSeed = Seed(null, null, null)
                if (!needs[anchor]) old?.let { r -> reseed(forwardSeed, r.read(r.nearest(pts[anchor])), ctx) }
                completed = true
                if (needs[anchor]) {
                    if (gen != generation || released) { stoppedAt = pts[anchor]; completed = false }
                    else {
                        val preview = processFrame(ctx, pts[anchor], pts, anchor, forwardSeed, true, phase)
                        done++
                        progress(pts[anchor], preview)
                    }
                }
                // Gegenrichtung startet vom Ergebnis des Ankers
                val backwardSeed = Seed(forwardSeed.tracker?.fork(), forwardSeed.prevMask, forwardSeed.prevCrop)
                if (completed) completed = pass(anchor + 1 until pts.size, forwardSeed, false)
                if (completed) completed = pass(anchor - 1 downTo 0, backwardSeed, backwardSeed.tracker == null)
            }

            writer.finish()
            if (!tmp.renameTo(target)) error("Maskendatei nicht speicherbar")
            CutoutMaskStore.refresh(name)
            ok = true
            val reader = CutoutMaskStore.reader(name) ?: error("Maskendatei nicht lesbar")
            val times = reader.timesUs
            var lost = 0
            for (k in 0 until reader.count) if (!reader.isVisible(k)) lost++
            val timeSet = times.toHashSet()
            val covered = pts.all { it in timeSet }
            val ms = msPerFrame(started, done)
            val analysis = CutoutAnalysis(
                maskFile = name,
                assetId = asset.id,
                startUs = times.first(),
                endUs = times.last(),
                frameCount = times.size,
                lostFrames = lost,
                complete = covered,
                msPerFrame = if (done > 0) ms else cutout.analysis?.msPerFrame ?: 0f,
            )
            Log.i(TAG, "${phase.label} ${asset.name}: $done Bilder berechnet in ${aw}×$ah (Ausschnitt bis 1024), ${"%.0f".format(ms)} ms je Bild, " +
                "${times.size} Masken, $lost ohne Objekt, ${m.backend}; zuletzt Erkennung ${m.lastDetectMs} ms, Encoder ${m.lastEncodeMs} ms, Decoder ${m.lastDecodeMs} ms")
            main.post { if (!released) onResult(analysis) }
            if (completed) {
                val msg = when (phase) {
                    CutoutPhase.RECOMPUTING -> "Korrektur übernommen ($done Bilder neu berechnet)"
                    else -> "Freistellung fertig: ${times.size} Bilder" + if (lost > 0) ", $lost ohne sichtbares Objekt" else ""
                }
                finish(clip.id, phase, CutoutOutcome.DONE, msg, done, ms)
            } else {
                val at = stoppedAt?.let { " bei ${Timecode.formatShort(it)}" } ?: ""
                finish(clip.id, phase, CutoutOutcome.STOPPED, "Angehalten$at – $done Bilder berechnet, fortsetzbar", done, ms)
            }
        } finally {
            decoder.release()
            if (!ok) {
                runCatching { writer.close() }
                tmp.delete()
            }
        }
    }

    private class Ctx(
        val models: SegmentationModels,
        val comp: VideoCompositor,
        val decoder: DecoderFrameSource,
        val aw: Int,
        val ah: Int,
        val cutout: Cutout,
        val old: MaskFile.Reader?,
        val writer: MaskFile.Writer,
    ) {
        val classId = cutout.target.classId
        val head = cutout.target.category == CutoutCategory.HEAD
        val aspect = aw / ah.toFloat()
        var lastPreviewAt = 0L
        /** Objektrahmen (normiert) am Bild jeder Korrektur, aus der bisherigen Berechnung. */
        val strokeBoxes = HashMap<String, Box?>()
    }

    private fun reseed(seed: Seed, f: FrameMask, ctx: Ctx) {
        val box = px(f.box, ctx.aw, ctx.ah)
        // Aussehen und Flächenverlauf weiterführen, Lage und Geschwindigkeit neu
        seed.tracker?.moveTo(box) ?: run { seed.tracker = CutoutTracker(box, ctx.classId) }
        seed.prevMask = f.mask
        seed.prevCrop = if (f.mask != null) px(f.crop, ctx.aw, ctx.ah) else null
    }

    /** Segmentierungsrahmen: bei Köpfen der Kopf aus dem Personenrahmen. */
    private fun segBox(trackBox: Box, ctx: Ctx): Box {
        if (!ctx.head) return trackBox
        val h = CutoutGeometry.headBox(listOf(trackBox.x0 / ctx.aw, trackBox.y0 / ctx.ah, trackBox.x1 / ctx.aw, trackBox.y1 / ctx.ah), ctx.aspect)
        return Box(h[0] * ctx.aw, h[1] * ctx.ah, h[2] * ctx.aw, h[3] * ctx.ah)
    }

    /** Ein Bild berechnen und speichern; liefert ein Vorschaubild, wenn es Zeit für eines ist. */
    private fun processFrame(ctx: Ctx, us: Long, pts: LongArray, index: Int, seed: Seed, isAnchor: Boolean, phase: CutoutPhase): CutoutPreview? {
        val m = ctx.models
        val aw = ctx.aw
        val ah = ctx.ah
        val img = readFull(ctx.comp, ctx.decoder, us, aw, ah)
        if (img == null) {
            ctx.writer.write(FrameMask(us, Box.ZERO, seed.tracker?.box?.let { norm(it, aw, ah) } ?: Box.ZERO, null))
            seed.prevMask = null
            return null
        }
        val dets = if (ctx.classId >= 0) m.detect(img, aw, ah) else emptyList()
        // Rahmen für dieses Bild
        val prompt: CutoutTracker.Prompt
        val tracker: CutoutTracker
        if (seed.tracker == null || isAnchor) {
            val start = seed.tracker?.box ?: px(ctx.cutout.target.box.let { Box(it[0], it[1], it[2], it[3]) }, aw, ah)
            tracker = seed.tracker ?: CutoutTracker(start, ctx.classId)
            val det = dets.filter { ctx.classId < 0 || it.classId == ctx.classId }.maxByOrNull { it.box.iou(start) }?.takeIf { it.box.iou(start) >= 0.5f }
            prompt = CutoutTracker.Prompt(start, det)
        } else {
            tracker = seed.tracker!!
            prompt = tracker.prompt(dets) { b -> Appearance.boxCore(img, aw, ah, b) }
        }
        seed.tracker = tracker
        val trackBox = prompt.box
        if (trackBox == null) {
            tracker.update(prompt, null, 0f, null)
            ctx.writer.write(FrameMask(us, Box.ZERO, norm(tracker.box, aw, ah), null))
            seed.prevMask = null
            return null
        }
        val sb = segBox(trackBox, ctx)
        val crop = CropPlanner.cropFor(sb, aw, ah)
        val cropNorm = norm(crop, aw, ah)
        val (cw, ch) = CropPlanner.inputSize(crop)
        val region = readRegion(ctx.comp, ctx.decoder, cropNorm, cw, ch)
        val (mw, mh) = maskSize(cropNorm, ctx.decoder.width, ctx.decoder.height)

        // Hinweise: Rahmen, beim Anker der angetippte Punkt, Korrekturen in der Nähe
        val points = ArrayList<Float>()
        val labels = ArrayList<Float>()
        val (bx0, by0) = SamGeometry.toInput(sb.x0, sb.y0, crop)
        val (bx1, by1) = SamGeometry.toInput(sb.x1, sb.y1, crop)
        points += listOf(bx0, by0, bx1, by1); labels += listOf(2f, 3f)
        if (isAnchor && phase == CutoutPhase.ANALYZING) ctx.cutout.target.point?.let { (x, y) ->
            val (ix, iy) = SamGeometry.toInput(x * aw, y * ah, crop)
            points += listOf(ix, iy); labels += 1f
        }
        val strokes = strokesFor(ctx, pts, index, sb)
        for ((stroke, carried, weight) in strokes) {
            if (weight < 0.25f) continue
            val step = max(1, carried.size / 4)
            for (k in carried.indices step step) {
                val (x, y) = carried[k]
                if (x < crop.x0 || y < crop.y0 || x >= crop.x1 || y >= crop.y1) continue
                val (ix, iy) = SamGeometry.toInput(x, y, crop)
                points += listOf(ix, iy); labels += if (stroke.add) 1f else 0f
            }
        }
        val prior = if (seed.prevMask != null && seed.prevCrop != null) SamGeometry.prior(seed.prevMask!!, seed.prevCrop!!, crop) else null
        val result = m.encode(region, cw, ch).use { emb -> m.decode(emb, points.toFloatArray(), labels.toFloatArray(), prior, mw, mh) }
        var mask = SoftMask.fromLogits(result.logits, result.maskW, result.maskH, MASK_EDGE)
        // Nur Flächen, die zum Objekt gehören (Kern des Rahmens berühren)
        val toMask = { x: Float, y: Float -> (x - crop.x0) / crop.width * mask.width to (y - crop.y0) / crop.height * mask.height }
        val (kx0, ky0) = toMask(sb.x0 + sb.width * 0.25f, sb.y0 + sb.height * 0.25f)
        val (kx1, ky1) = toMask(sb.x1 - sb.width * 0.25f, sb.y1 - sb.height * 0.25f)
        mask = MaskOps.keepComponents(mask, Box(kx0, ky0, max(kx0 + 1, kx1), max(ky0 + 1, ky1)))
        // Pinselkorrekturen direkt in die Maske (am Korrekturbild genau, daneben mitgeführt)
        for ((stroke, carried, weight) in strokes) {
            if (weight < 0.5f) continue
            val r = stroke.radius * ah / crop.height * mask.height
            MaskOps.paint(mask, carried.map { (x, y) -> toMask(x, y) }, r, stroke.add)
        }
        val b = mask.bounds()
        val maskBox = b?.let { Box(crop.x0 + it[0] * crop.width / mask.width, crop.y0 + it[1] * crop.height / mask.height, crop.x0 + it[2] * crop.width / mask.width, crop.y0 + it[3] * crop.height / mask.height) }
        val area = mask.area() * (crop.width / mask.width) * (crop.height / mask.height)
        val look = if (ctx.head || maskBox == null) Appearance.boxCore(img, aw, ah, trackBox)
        else Appearance.histogram(img, aw, ah, maskBox) { x, y -> mask.sample((x - crop.x0) / crop.width, (y - crop.y0) / crop.height) }
        val trackerBox = if (ctx.head) (if (maskBox != null) prompt.detection?.box ?: trackBox else null) else maskBox
        val visible = tracker.update(prompt, trackerBox, area, look, first = isAnchor)
        ctx.writer.write(FrameMask(us, cropNorm, norm(tracker.box, aw, ah), if (visible) mask else null))
        seed.prevMask = if (visible) mask else null
        seed.prevCrop = crop
        val now = SystemClock.elapsedRealtime()
        if (now - ctx.lastPreviewAt < PREVIEW_EVERY_MS && !isAnchor) return null
        ctx.lastPreviewAt = now
        return preview(region, cw, ch, if (visible) mask else null, us)
    }

    /** Korrekturen, die auf Bild [index] wirken: Punkte (Analysebild-Pixel) mit dem Objekt mitgeführt, Gewicht. */
    private fun strokesFor(ctx: Ctx, pts: LongArray, index: Int, seg: Box): List<Triple<CutoutStroke, List<Pair<Float, Float>>, Float>> {
        val strokes = ctx.cutout.corrections
        if (strokes.isEmpty()) return emptyList()
        val out = ArrayList<Triple<CutoutStroke, List<Pair<Float, Float>>, Float>>()
        for (s in strokes) {
            val si = nearestIndex(pts, s.sourceUs)
            val d = abs(index - si)
            val w = MaskOps.carryWeight(d, s.spreadFrames)
            if (w <= 0f) continue
            val raw = s.points.chunked(2).filter { it.size == 2 }.map { (x, y) -> x * ctx.aw to y * ctx.ah }
            val carried = if (d == 0) raw else {
                val from = ctx.strokeBoxes.getOrPut(s.id) {
                    ctx.old?.let { r -> r.read(r.nearest(pts[si])).box.takeIf { it.area > 0f } }
                }
                if (from == null) raw else MaskOps.carry(raw, segBox(px(from, ctx.aw, ctx.ah), ctx), seg)
            }
            out += Triple(s, carried, w)
        }
        return out
    }

    /** Vorschau: Ausschnitt verkleinert, Objekt auf Schachbrett (durchsichtiger Hintergrund). */
    private fun preview(rgba: ByteArray, w: Int, h: Int, mask: SoftMask?, us: Long): CutoutPreview {
        val ph = PREVIEW_HEIGHT
        val pw = max(1, (w * ph / h.toFloat()).roundToInt())
        val argb = IntArray(pw * ph)
        for (y in 0 until ph) {
            val sy = min(h - 1, y * h / ph)
            for (x in 0 until pw) {
                val sx = min(w - 1, x * w / pw)
                val i = (sy * w + sx) * 4
                val a = mask?.sample((x + 0.5f) / pw, (y + 0.5f) / ph) ?: 0f
                val checker = if (((x / 8) + (y / 8)) % 2 == 0) 205 else 160
                val r = ((rgba[i].toInt() and 0xff) * a + checker * (1 - a)).toInt()
                val g = ((rgba[i + 1].toInt() and 0xff) * a + checker * (1 - a)).toInt()
                val b = ((rgba[i + 2].toInt() and 0xff) * a + checker * (1 - a)).toInt()
                argb[y * pw + x] = (0xff shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return CutoutPreview(pw, ph, argb, us)
    }

    // endregion

    // region Bilder lesen

    private fun analysisSize(decoder: DecoderFrameSource): Pair<Int, Int> {
        val w = max(1, decoder.width)
        val h = max(1, decoder.height)
        val f = min(1f, ANALYSIS_EDGE / max(w, h).toFloat())
        return max(32, (w * f).roundToInt()) to max(32, (h * f).roundToInt())
    }

    /** Maskengröße für einen Ausschnitt (normiert): Quellauflösung, längste Seite höchstens [MASK_EDGE]. */
    private fun maskSize(cropNorm: Box, srcW: Int, srcH: Int): Pair<Int, Int> {
        val cw = cropNorm.width * srcW
        val ch = cropNorm.height * srcH
        val f = min(1f, MASK_EDGE / max(cw, ch))
        return max(8, (cw * f).roundToInt()) to max(8, (ch * f).roundToInt())
    }

    private fun decodeAt(decoder: DecoderFrameSource, us: Long): Boolean {
        for (attempt in 0 until DECODE_ATTEMPTS) {
            decoder.prepare(us, TimelineRenderer.EXACT_BUDGET_MS)
            if (decoder.isAt(us)) return true
        }
        Log.w(TAG, "Bild bei $us µs nicht dekodierbar")
        return false
    }

    /** Ganzes Bild an [us] in [w]×[h] als RGBA (Zeilen von oben); null = nicht dekodierbar. */
    private fun readFull(comp: VideoCompositor, decoder: DecoderFrameSource, us: Long, w: Int, h: Int): ByteArray? {
        if (!decodeAt(decoder, us)) return null
        val buf = buffer(w * h * 4)
        comp.readFrame(decoder, w, h, buf)
        return flipRows(buf, w, h)
    }

    /** Ausschnitt des bereits dekodierten Bilds in voller Auflösung abgetastet (Zeilen von oben). */
    private fun readRegion(comp: VideoCompositor, decoder: DecoderFrameSource, cropNorm: Box, w: Int, h: Int): ByteArray {
        val buf = buffer(w * h * 4)
        comp.readFrameRegion(decoder, cropNorm, w, h, buf)
        return flipRows(buf, w, h)
    }

    private fun buffer(bytes: Int): ByteBuffer =
        readBuffer?.takeIf { it.capacity() >= bytes }?.also { it.clear() }
            ?: ByteBuffer.allocateDirect(max(bytes, SamGeometry.INPUT * SamGeometry.INPUT * 4)).order(ByteOrder.nativeOrder()).also { readBuffer = it }

    private fun flipRows(buf: ByteBuffer, w: Int, h: Int): ByteArray {
        val out = ByteArray(w * h * 4)
        val row = w * 4
        for (y in 0 until h) {
            buf.position((h - 1 - y) * row)
            buf.get(out, y * row, row)
        }
        buf.position(0)
        return out
    }

    private fun ensureGl(): VideoCompositor? {
        compositor?.let { return it }
        return try {
            val core = EglCore()
            core.makeOffscreenCurrent()
            egl = core
            VideoCompositor(null).also { compositor = it }
        } catch (t: Throwable) {
            Log.e(TAG, "Kein GL-Kontext für die Freistellung", t)
            null
        }
    }

    private fun ensureModels(clipId: String): SegmentationModels? {
        models?.let { return it }
        if (!available) {
            finish(clipId, CutoutPhase.LOADING, CutoutOutcome.FAILED, "Die KI-Modelle fehlen in dieser App-Version", 0, 0f)
            return null
        }
        _state.value = CutoutState.Running(clipId, CutoutPhase.LOADING, 0, 0, 0f, 0)
        return SegmentationModels.load(appContext).also {
            models = it
            backend = it.backend
        }
    }

    // endregion

    private fun msPerFrame(started: Long, frames: Int) = if (frames <= 0) 0f else (SystemClock.elapsedRealtime() - started) / frames.toFloat()

    private fun nearestIndex(pts: LongArray, us: Long): Int {
        var lo = 0
        var hi = pts.size - 1
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (pts[mid] < us) lo = mid + 1 else hi = mid
        }
        if (lo > 0 && us - pts[lo - 1] <= pts[lo] - us) lo--
        return lo
    }

    private fun norm(b: Box, w: Int, h: Int) = Box(b.x0 / w, b.y0 / h, b.x1 / w, b.y1 / h)
    private fun normList(b: Box, w: Int, h: Int): List<Float> = listOf(b.x0 / w, b.y0 / h, b.x1 / w, b.y1 / h)
    private fun px(b: Box, w: Int, h: Int) = Box(b.x0 * w, b.y0 * h, b.x1 * w, b.y1 * h)

    override fun release() {
        released = true
        generation++
        handler.post {
            models?.close()
            models = null
            compositor?.release()
            compositor = null
            egl?.release()
            egl = null
            thread.quitSafely()
        }
    }

    private companion object {
        const val TAG = "Freistellung"
        /** Analysebild (Erkennung, Verfolgung): längste Seite. */
        const val ANALYSIS_EDGE = 640
        /** Gespeicherte Maske: längste Seite (Ausschnitt um das Objekt). */
        const val MASK_EDGE = 512
        const val MAX_CANDIDATES = 12
        const val PROGRESS_EVERY = 2
        const val PREVIEW_EVERY_MS = 1200L
        const val PREVIEW_HEIGHT = 120
        const val DECODE_ATTEMPTS = 8
    }
}
