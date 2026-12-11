package com.tingeltangel.videoeditor

import android.graphics.Bitmap
import android.graphics.Color
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tingeltangel.videoeditor.core.data.FileProjectRepository
import com.tingeltangel.videoeditor.core.model.AnimProperty
import com.tingeltangel.videoeditor.core.model.AnimTarget
import com.tingeltangel.videoeditor.core.model.Clip
import com.tingeltangel.videoeditor.core.model.ClipLook
import com.tingeltangel.videoeditor.core.model.ClipMask
import com.tingeltangel.videoeditor.core.model.ClipTransform
import com.tingeltangel.videoeditor.core.model.ExportResolution
import com.tingeltangel.videoeditor.core.model.ExportSettings
import com.tingeltangel.videoeditor.core.model.FrameRate
import com.tingeltangel.videoeditor.core.model.KeyframeEdits
import com.tingeltangel.videoeditor.core.model.MaskGeometry
import com.tingeltangel.videoeditor.core.model.MaskShape
import com.tingeltangel.videoeditor.core.model.Mat3
import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.core.model.MediaType
import com.tingeltangel.videoeditor.core.model.MotionAnalysis
import com.tingeltangel.videoeditor.core.model.MotionTrack
import com.tingeltangel.videoeditor.core.model.Packed
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.ProjectSettings
import com.tingeltangel.videoeditor.core.model.Quads
import com.tingeltangel.videoeditor.core.model.Stabilization
import com.tingeltangel.videoeditor.core.model.StabilizationSolver
import com.tingeltangel.videoeditor.core.model.Timeline
import com.tingeltangel.videoeditor.core.model.TimelineOps
import com.tingeltangel.videoeditor.core.model.TrackEdits
import com.tingeltangel.videoeditor.core.model.TrackFollow
import com.tingeltangel.videoeditor.core.model.TrackLink
import com.tingeltangel.videoeditor.core.model.TrackingMode
import com.tingeltangel.videoeditor.core.motion.CameraMotion
import com.tingeltangel.videoeditor.core.motion.GrayImage
import com.tingeltangel.videoeditor.core.motion.Pyramid
import com.tingeltangel.videoeditor.engine.android.AndroidMediaProbe
import com.tingeltangel.videoeditor.engine.android.PreviewEditorEngine
import com.tingeltangel.videoeditor.engine.android.export.AndroidExportEngine
import com.tingeltangel.videoeditor.engine.api.ExportResult
import com.tingeltangel.videoeditor.engine.api.ProbeResult
import com.tingeltangel.videoeditor.engine.api.video.MotionOutcome
import com.tingeltangel.videoeditor.engine.api.video.MotionState
import com.tingeltangel.videoeditor.engine.api.video.MotionTask
import com.tingeltangel.videoeditor.engine.api.video.TrackRequest
import com.tingeltangel.videoeditor.engine.api.video.VideoSnapshot
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Stabilisierung und Motion Tracking auf dem Gerät mit Testvideos bekannter Bewegung
 * (tools/testmedia/make_motion_media.py): Messung gegen die Grundwahrheit, Ruhe des
 * stabilisierten Bilds (gemessen am gerenderten Bild), gewollte Bewegungen bleiben, Tracking von
 * Punkt, Objekt und Fassade (Perspektive), gekoppelte Grafik perspektivisch korrekt, Verdeckung,
 * Export = Vorschau, Speichern und Laden.
 */
@RunWith(AndroidJUnit4::class)
class MotionDeviceTest {
    private val context = TestMedia.targetContext
    private val probe = AndroidMediaProbe(context)
    private val fps = 30.0

    private fun log(line: String) = Log.i("DeviceTest", "Bewegung: $line")

    private fun asset(name: String, copyName: String = name): MediaAsset = runBlocking {
        (probe.probe(TestMedia.copy(name, copyName).toString()) as? ProbeResult.Success)?.asset ?: throw AssertionError("Probe $name")
    }

    private fun csv(name: String): List<DoubleArray> =
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().context.assets.open("media/$name").bufferedReader().readLines()
            .drop(1).filter { it.isNotBlank() }.map { line -> line.split(",").map { it.toDouble() }.toDoubleArray() }

    private fun frameUs(k: Int) = Math.round(k * 1e6 / fps)

    private fun project(video: MediaAsset, durationUs: Long, clip: (Clip) -> Clip = { it }, extra: List<MediaAsset> = emptyList(), more: (Timeline) -> Timeline = { it }): Project {
        var t = TimelineOps.updateTrack(Timeline.default(), "V1") { it.copy(clips = listOf(clip(Clip("v", video.id, video.name, MediaType.VIDEO, 0, durationUs)))) }
        t = more(t)
        return Project("motion", "Bewegung", 0, 0, ProjectSettings(), t, listOf(video) + extra)
    }

    private suspend fun <T> withEngine(block: suspend (PreviewEditorEngine) -> T): T {
        val engine = withContext(Dispatchers.Main) { PreviewEditorEngine(context) }
        try {
            return block(engine)
        } finally {
            withContext(Dispatchers.Main) { engine.release() }
        }
    }

    private suspend fun PreviewEditorEngine.snap(p: Project, at: Long, w: Int, h: Int): VideoSnapshot {
        withContext(Dispatchers.Main) { video.load(p) }
        return video.snapshot(at, w, h) ?: throw AssertionError("Kein Bild (GPU: ${video.stats.value})")
    }

    private suspend fun PreviewEditorEngine.analyze(p: Project): MotionAnalysis {
        val result = CompletableDeferred<MotionAnalysis>()
        withContext(Dispatchers.Main) { motion.stabilize(p, "v") { result.complete(it) } }
        val state = withTimeout(240_000) { motion.state.first { it is MotionState.Finished && it.task == MotionTask.Stabilize("v") } as MotionState.Finished }
        assertEquals(state.message, MotionOutcome.DONE, state.outcome)
        log("Analyse: ${state.message}, ${"%.1f".format(state.msPerFrame)} ms je Bild")
        return withTimeout(5_000) { result.await() }
    }

    /** Tracking laufen lassen und alle Ergebnisse einsammeln. */
    private suspend fun PreviewEditorEngine.track(p: Project, mode: TrackingMode, forward: Boolean, startUs: Long, quad: FloatArray, limitUs: Long): Pair<Map<Long, Pair<FloatArray, Int>>, MotionState.Finished> {
        val frames = java.util.concurrent.ConcurrentHashMap<Long, Pair<FloatArray, Int>>()
        withContext(Dispatchers.Main) {
            motion.track(TrackRequest(p, "v", "t", mode, forward, startUs, quad, startUs, quad, limitUs)) { frames.putAll(it) }
        }
        val state = withTimeout(300_000) { motion.state.first { it is MotionState.Finished && it.task is MotionTask.Track } as MotionState.Finished }
        withContext(Dispatchers.Main) { } // ausstehende Ergebnisse auf dem Main-Thread abwarten
        log("Tracking ${mode.label} ${if (forward) "vorwärts" else "rückwärts"}: ${state.outcome} – ${state.message}, ${state.framesDone} Bilder, ${"%.1f".format(state.msPerFrame)} ms je Bild")
        return frames to state
    }

    private fun gray(s: VideoSnapshot): GrayImage = GrayImage(s.width, s.height, FloatArray(s.width * s.height) { i ->
        val c = s.argb[i]
        0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)
    })

    /** Mittlere Abweichung vom gleitenden Mittel (±7 Bilder) – das Zittern eines Verlaufs. */
    private fun jitter(v: DoubleArray): Double {
        var s = 0.0
        for (k in 7 until v.size - 7) {
            val m = (k - 7..k + 7).sumOf { v[it] } / 15
            s += (v[k] - m) * (v[k] - m)
        }
        return sqrt(s / (v.size - 14))
    }

    private fun gtStep(g: List<DoubleArray>, k: Int): Mat3 {
        val a = Mat3.similarity(g[k - 1][1], g[k - 1][2], g[k - 1][3], g[k - 1][4])
        val b = Mat3.similarity(g[k][1], g[k][2], g[k][3], g[k][4])
        return (b * a.inverse()!!).normalized()
    }

    // region Stabilisierung

    @Test
    fun analysisMeasuresTheKnownCameraMotion(): Unit = runBlocking {
        for (name in listOf("shake_light", "shake_strong")) {
            val video = asset("$name.mp4")
            val g = csv("$name.csv")
            val p = project(video, 3_000_000)
            val a = withEngine { it.analyze(p) }
            val steps = Packed.floats(a.steps)
            val times = Packed.ints(a.times)
            assertTrue("Bilder ${times.size}", times.size >= 85)
            var worstPx = 0.0
            var worstDeg = 0.0
            for (n in 1 until times.size) {
                val k = Math.round(times[n] / 1e6 * fps).toInt() + Math.round(a.startUs / 1e6 * fps).toInt()
                if (k < 1 || k >= g.size) continue
                val truth = gtStep(g, k)
                worstPx = max(worstPx, hypot(steps[n * 4] - truth[2], steps[n * 4 + 1] - truth[5]) * 360)
                worstDeg = max(worstDeg, abs(steps[n * 4 + 2] - atan2(truth[3], truth[0])) * 180 / Math.PI)
            }
            log("$name: Messfehler höchstens ${"%.2f".format(worstPx)} px (bei 360 Zeilen), ${"%.3f".format(worstDeg)}°")
            assertTrue("$name Verschiebung $worstPx px", worstPx < 0.8)
            assertTrue("$name Drehung $worstDeg°", worstDeg < 0.1)
        }
    }

    /** Bewegung des gerenderten Bilds Bild für Bild messen (wie wackelt das Ergebnis?). */
    private suspend fun PreviewEditorEngine.renderedPath(p: Project, frames: IntRange, w: Int = 480, h: Int = 270, corners: MutableList<Float>? = null): Array<DoubleArray> {
        var prev: Pyramid? = null
        var tx = 0.0; var ty = 0.0; var an = 0.0
        val xs = ArrayList<Double>(); val ys = ArrayList<Double>(); val angles = ArrayList<Double>()
        for (k in frames) {
            val s = snap(p, frameUs(k), w, h)
            if (corners != null) {
                // Mittlere Helligkeit der vier Ecken (schwarze Ränder?)
                for ((cx, cy) in listOf(2 to 2, w - 6 to 2, 2 to h - 6, w - 6 to h - 6)) {
                    var sum = 0f
                    for (y in cy until cy + 4) for (x in cx until cx + 4) { val c = s.argb[y * w + x]; sum += (Color.red(c) + Color.green(c) + Color.blue(c)) / 3f }
                    corners += sum / 16
                }
            }
            val pyr = Pyramid(gray(s), 4)
            prev?.let { pv ->
                val step = CameraMotion.estimate(pv, pyr)
                tx += step.dx; ty += step.dy; an += step.angle
            }
            xs += tx * 360; ys += ty * 360; angles += Math.toDegrees(an)
            prev = pyr
        }
        return arrayOf(xs.toDoubleArray(), ys.toDoubleArray(), angles.toDoubleArray())
    }

    @Test
    fun stabilizedPictureIsSteadyAtEveryStrengthWithoutBlackBorders(): Unit = runBlocking {
        for (name in listOf("shake_strong", "shake_light")) {
            val video = asset("$name.mp4", "stab_$name.mp4")
            val base = project(video, 3_000_000)
            withEngine { engine ->
                val analysis = engine.analyze(base)
                val results = LinkedHashMap<Float, Double>()
                val strengths = if (name == "shake_strong") listOf(0f, 0.25f, 0.5f, 0.75f, 1f) else listOf(0f, 1f)
                for (strength in strengths) {
                    val s = Stabilization(strength = strength, analysis = analysis)
                    val p = project(video, 3_000_000, { it.copy(stabilization = s) })
                    val corners = ArrayList<Float>()
                    val path = engine.renderedPath(p, 6..84, corners = corners)
                    val j = jitter(path[0]) + jitter(path[1])
                    results[strength] = j
                    val darkest = corners.minOrNull() ?: 0f
                    val zoom = StabilizationSolver.solve(s)?.zoom ?: 1.0
                    log("$name Stärke ${(strength * 100).toInt()} %: Zittern ${"%.2f".format(j)} px, Drehzittern ${"%.3f".format(jitter(path[2]))}°, Zoom ${"%.3f".format(zoom)}, dunkelste Ecke ${"%.0f".format(darkest)}")
                    assertTrue("$name keine schwarzen Ränder (Ecke $darkest)", darkest > 12f)
                    if (strength == 1f) {
                        val snap = engine.snap(p, frameUs(45), 640, 360)
                        TestMedia.saveSnapshot(snap, "stab_${name}_nachher")
                        TestMedia.saveSnapshot(engine.snap(base, frameUs(45), 640, 360), "stab_${name}_vorher")
                    }
                }
                val raw = results.getValue(0f)
                val full = results.getValue(1f)
                assertTrue("$name: Zittern $raw → $full", full < raw * 0.2)
                if (name == "shake_strong") {
                    // Stärker = ruhiger
                    val values = results.values.toList()
                    for (i in 1 until values.size) assertTrue("monoton: $results", values[i] <= values[i - 1] * 1.05)
                }
            }
        }
    }

    @Test
    fun intentionalMovesStayAndExportMatchesPreview(): Unit = runBlocking {
        val video = asset("stab_moves.mp4")
        val g = csv("stab_moves.csv")
        withEngine { engine ->
            val analysis = engine.analyze(project(video, 3_000_000))
            val s = Stabilization(strength = 1f, analysis = analysis)
            val p = project(video, 3_000_000, { it.copy(stabilization = s) })
            val shares = StabilizationSolver.solve(s)!!.kindShares()
            log("Bewegungsarten gewollter Bewegungen: $shares")
            assertTrue("überwiegend Schwenk/Fahrt: $shares", (shares[com.tingeltangel.videoeditor.core.model.MotionKind.PAN] ?: 0f) + (shares[com.tingeltangel.videoeditor.core.model.MotionKind.TRAVEL] ?: 0f) > 0.5f)
            val path = engine.renderedPath(p, 2..87)
            // Seitliche Fahrt (Bild 5 → 25) und Rollen (Bild 35 → 55) bleiben zum größten Teil erhalten
            val travelRaw = (g[25][1] - g[5][1]) * 360
            val travelStab = path[0][25 - 2] - path[0][5 - 2]
            val rollRaw = Math.toDegrees(g[55][3] - g[35][3])
            val rollStab = path[2][55 - 2] - path[2][35 - 2]
            log("Fahrt roh ${"%.1f".format(travelRaw)} px, stabilisiert ${"%.1f".format(travelStab)} px; Rollen roh ${"%.2f".format(rollRaw)}°, stabilisiert ${"%.2f".format(rollStab)}°")
            assertTrue("Fahrt erhalten", travelStab / travelRaw > 0.7)
            assertTrue("Rollen erhalten", rollStab / rollRaw > 0.7)

            // Export = Vorschau (gleiche Stabilisierung, gleicher Zuschnitt)
            val w = 640; val h = 360
            val settings = ExportSettings(resolution = ExportResolution.CUSTOM, customWidth = w, customHeight = h, frameRate = FrameRate.FPS_30, fileName = "Stabilisierung Export")
            val result = AndroidExportEngine(context, null).export(p, settings) as? ExportResult.Success ?: throw AssertionError("Export fehlgeschlagen")
            val retriever = MediaMetadataRetriever()
            retriever.setDataSource(context, Uri.parse(result.uri))
            for (k in listOf(15, 45, 75)) {
                val preview = engine.snap(p, frameUs(k), w, h)
                val bmp = retriever.getFrameAtTime(frameUs(k), MediaMetadataRetriever.OPTION_CLOSEST)!!
                val px = IntArray(w * h)
                bmp.getPixels(px, 0, w, 0, 0, w, h)
                var diff = 0.0
                for (i in px.indices) diff += abs(Color.green(px[i]) - Color.green(preview.argb[i]))
                diff /= px.size
                log("Export Bild $k: mittlere Abweichung zur Vorschau ${"%.2f".format(diff)}")
                assertTrue("Export = Vorschau (Abweichung $diff)", diff < 9)
                if (k == 45) TestMedia.saveBitmap(bmp, "stab_export")
            }
            retriever.release()
            runCatching { context.contentResolver.delete(Uri.parse(result.uri), null, null) }
        }
    }

    // endregion

    // region Tracking

    private val facadeRect = doubleArrayOf(250.0, 200.0, 950.0, 200.0, 950.0, 600.0, 250.0, 600.0)

    private fun facadeH(g: List<DoubleArray>, k: Int) = Mat3(DoubleArray(9) { g[k][1 + it] })

    private fun norm(q: DoubleArray) = FloatArray(8) { if (it % 2 == 0) (q[it] / 640).toFloat() else (q[it] / 360).toFloat() }

    private fun px(q: FloatArray) = DoubleArray(8) { if (it % 2 == 0) q[it] * 640.0 else q[it] * 360.0 }

    private fun cornerError(a: DoubleArray, b: DoubleArray) = (0..3).maxOf { hypot(a[it * 2] - b[it * 2], a[it * 2 + 1] - b[it * 2 + 1]) }

    private fun planarTrack(frames: Map<Long, Pair<FloatArray, Int>>, g: List<DoubleArray>): MotionTrack {
        val start = Quads.map(facadeH(g, 0), facadeRect)!!
        val t = MotionTrack("t", "Fassade", TrackingMode.PLANAR, 0, norm(start).toList(), aspect = 16f / 9f)
        return TrackEdits.merge(t, frames)
    }

    @Test
    fun planarTrackingFollowsTheFacadeForwardAndBackward(): Unit = runBlocking {
        val video = asset("drone_facade.mp4")
        val g = csv("drone_facade.csv")
        val p = project(video, 4_000_000)
        withEngine { engine ->
            val start = Quads.map(facadeH(g, 0), facadeRect)!!
            val (frames, state) = engine.track(p, TrackingMode.PLANAR, true, 0, norm(start), 4_000_000)
            assertEquals(state.message, MotionOutcome.DONE, state.outcome)
            val errors = frames.entries.sortedBy { it.key }.map { (us, v) ->
                val k = Math.round(us / 1e6 * fps).toInt()
                cornerError(px(v.first), Quads.map(facadeH(g, k), facadeRect)!!)
            }
            val sorted = errors.sorted()
            log("Fassade vorwärts: ${errors.size} Bilder, Eckenfehler Median ${"%.2f".format(sorted[sorted.size / 2])} px, höchstens ${"%.2f".format(sorted.last())} px (640×360)")
            assertTrue("alle Bilder", errors.size >= 115)
            assertTrue("Median ${sorted[sorted.size / 2]}", sorted[sorted.size / 2] < 1.5)
            assertTrue("höchstens ${sorted.last()}", sorted.last() < 5.0)
            // Perspektive: Kantenlängen der verfolgten Fläche ändern sich unterschiedlich (keine Ähnlichkeit)
            val q0 = px(frames.getValue(frames.keys.min()).first)
            val q1 = px(frames.getValue(frames.keys.max()).first)
            fun ratio(q: DoubleArray) = hypot(q[6] - q[0], q[7] - q[1]) / hypot(q[4] - q[2], q[5] - q[3])
            log("Verhältnis linke/rechte Kante: Anfang ${"%.3f".format(ratio(q0))}, Ende ${"%.3f".format(ratio(q1))}")
            assertTrue(abs(ratio(q0) - ratio(q1)) > 0.1)

            // Rückwärts ab Bild 60
            val mid = Quads.map(facadeH(g, 60), facadeRect)!!
            val (back, backState) = engine.track(p, TrackingMode.PLANAR, false, frameUs(60), norm(mid), 0)
            assertEquals(MotionOutcome.DONE, backState.outcome)
            val backErrors = back.map { (us, v) -> cornerError(px(v.first), Quads.map(facadeH(g, Math.round(us / 1e6 * fps).toInt()), facadeRect)!!) }
            log("Fassade rückwärts: ${back.size} Bilder, höchstens ${"%.2f".format(backErrors.max())} px")
            assertTrue(back.size >= 60)
            assertTrue(backErrors.max() < 4.0)
        }
    }

    @Test
    fun pointAndObjectTrackingWithOcclusionAndManualCorrection(): Unit = runBlocking {
        val video = asset("drone_facade.mp4", "drone_po.mp4")
        val g = csv("drone_facade.csv")
        val p = project(video, 4_000_000)
        withEngine { engine ->
            // Punkt auf der Fassade: bis zur Verdeckung durch den Turm genau, dann „verloren“
            fun pointQuad(k: Int): DoubleArray { val c = facadeH(g, k).map(600.0, 450.0)!!; return doubleArrayOf(c[0] - 8, c[1] - 8, c[0] + 8, c[1] - 8, c[0] + 8, c[1] + 8, c[0] - 8, c[1] + 8) }
            val (pf, ps) = engine.track(p, TrackingMode.POINT, true, 0, norm(pointQuad(0)), 4_000_000)
            var worstPoint = 0.0
            for ((us, v) in pf) {
                if (v.second == MotionTrack.FLAG_LOST) continue
                val k = Math.round(us / 1e6 * fps).toInt()
                worstPoint = max(worstPoint, hypot(Quads.center(px(v.first))[0] - Quads.center(pointQuad(k))[0], Quads.center(px(v.first))[1] - Quads.center(pointQuad(k))[1]))
            }
            log("Punkt: ${ps.outcome} nach ${ps.framesDone} Bildern, Fehler höchstens ${"%.2f".format(worstPoint)} px")
            assertTrue("Punktfehler $worstPoint", worstPoint < 2.5)

            // Auto (Objekt): Lage, Größe, Drehung; wird vom Turm verdeckt → verloren, danach korrigieren und fortsetzen
            fun carQuad(k: Int) = DoubleArray(8) { g[k][10 + it] }
            val (of, os) = engine.track(p, TrackingMode.OBJECT, true, 0, norm(carQuad(0)), 4_000_000)
            var worstCar = 0.0
            for ((us, v) in of) {
                if (v.second == MotionTrack.FLAG_LOST) continue
                worstCar = max(worstCar, cornerError(px(v.first), carQuad(Math.round(us / 1e6 * fps).toInt())))
            }
            log("Auto: ${os.outcome} nach ${os.framesDone} Bildern (${os.message}), Eckenfehler höchstens ${"%.2f".format(worstCar)} px")
            assertTrue("Autofehler $worstCar", worstCar < 4.0)
            // Größe wächst um 45 %: verfolgtes Viereck wächst mit
            val firstCar = px(of.getValue(of.keys.min()).first)
            val lastGood = of.entries.filter { it.value.second != MotionTrack.FLAG_LOST }.maxBy { it.key }
            val grow = Quads.size(px(lastGood.value.first)) / Quads.size(firstCar)
            val k = Math.round(lastGood.key / 1e6 * fps).toInt()
            log("Auto-Größe bis Bild $k: ×${"%.3f".format(grow)} (wahr ×${"%.3f".format(Quads.size(carQuad(k)) / Quads.size(carQuad(0)))})")
            if (os.outcome == MotionOutcome.LOST) {
                assertTrue("verloren erst bei Verdeckung (Bild ≥ 70)", Math.round(os.positionUs / 1e6 * fps) >= 70)
                // Manuelle Korrektur nach der Verdeckung (Bild 96) und fortsetzen
                val (cf, cs) = engine.track(p, TrackingMode.OBJECT, true, frameUs(96), norm(carQuad(96)), 4_000_000)
                val worstAfter = cf.map { (us, v) -> cornerError(px(v.first), carQuad(Math.round(us / 1e6 * fps).toInt())) }.max()
                log("Auto nach Korrektur: ${cs.outcome}, ${cf.size} Bilder, Eckenfehler höchstens ${"%.2f".format(worstAfter)} px")
                assertEquals(MotionOutcome.DONE, cs.outcome)
                assertTrue(worstAfter < 4.0)
            }
        }
    }

    /** Magentafarbene Grafik (400×200) als Logo. */
    private fun logoAsset(): MediaAsset {
        val bmp = Bitmap.createBitmap(400, 200, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.MAGENTA) }
        val file = File(File(context.cacheDir, "test-media").apply { mkdirs() }, "track_logo.png")
        file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return runBlocking { (probe.probe(Uri.fromFile(file).toString()) as ProbeResult.Success).asset }
    }

    private fun isMagenta(c: Int) = Color.red(c) > 170 && Color.blue(c) > 170 && Color.green(c) < 90

    @Test
    fun graphicCoupledToTheFacadeFollowsThePerspectiveIsOccludedAndExportsAsPreviewed(): Unit = runBlocking {
        val video = asset("drone_facade.mp4", "drone_link.mp4")
        val logo = logoAsset()
        val g = csv("drone_facade.csv")
        withEngine { engine ->
            val start = Quads.map(facadeH(g, 0), facadeRect)!!
            val (frames, state) = engine.track(project(video, 4_000_000), TrackingMode.PLANAR, true, 0, norm(start), 4_000_000)
            assertEquals(MotionOutcome.DONE, state.outcome)
            val track = planarTrack(frames, g)
            // Logo 0,25-fach mittig auf die Fassade (Bild 0): Rechteck um den Fassadenpunkt (600, 330)
            val c0 = facadeH(g, 0).map(600.0, 330.0)!!
            val transform = ClipTransform(scale = 0.25f, positionX = (c0[0] / 640 - 0.5).toFloat(), positionY = (0.5 - c0[1] / 360).toFloat())
            val fit = minOf(640f / 400f, 360f / 200f)
            val rest = com.tingeltangel.videoeditor.core.model.TrackingGeometry.rect(c0[0], c0[1], 400.0 * fit * 0.25, 200.0 * fit * 0.25, 0.0)
            // Verdeckungsmaske über dem Turm mit zwei Keyframes (Turm fährt gleichmäßig), Ebenenkoordinaten
            fun towerCenter(k: Int) = ((g[k][18] + g[k][19]) / 2 - 320) / 360
            val occluder = ClipMask("o", "Turm", MaskShape.RECTANGLE, centerX = towerCenter(50).toFloat(), centerY = 0.1f, width = 50f / 360, height = 0.9f,
                points = MaskGeometry.defaultPoints(MaskShape.RECTANGLE), occluder = true)
            fun build(occlusion: Boolean): Project = project(video, 4_000_000, { it.copy(motionTracks = listOf(track), look = ClipLook(masks = listOf(occluder))) }, listOf(logo)) { t ->
                var tl = TimelineOps.updateTrack(t, "V2") { it.copy(clips = listOf(Clip("logo", logo.id, "Logo", MediaType.IMAGE, 0, 4_000_000, look = ClipLook(transform = transform), trackLink = TrackLink("v", "t", 0, TrackFollow.PERSPECTIVE, occlusion)))) }
                val pos = AnimTarget.mask(AnimProperty.MASK_POSITION, "o")
                tl = KeyframeEdits.setKey(tl, "v", pos, frameUs(50), towerCenter(50).toFloat(), 0.1f)!!
                tl = KeyframeEdits.setKey(tl, "v", pos, frameUs(110), towerCenter(110).toFloat(), 0.1f)!!
                tl
            }
            val p = build(occlusion = true)
            // Verdeckungsmaske schneidet das Video selbst nicht aus
            val plain = engine.snap(project(video, 4_000_000), frameUs(30), 640, 360)
            for (k in listOf(0, 30, 60, 100)) {
                val expect = Quads.map((facadeH(g, k) * facadeH(g, 0).inverse()!!).normalized(), rest)!!
                val shot = engine.snap(p, frameUs(k), 640, 360)
                // Außerhalb des Turms: Logo liegt im erwarteten (perspektivisch verzerrten) Viereck
                val tower = if (g[k][18] >= 0) g[k][18]..g[k][19] else null
                val score = iouOutside(shot, expect, tower)
                log("Logo Bild $k: Übereinstimmung mit erwarteter Lage ${"%.3f".format(score)}" + (tower?.let { " (Turm ${it.start.toInt()}–${it.endInclusive.toInt()} ausgenommen)" } ?: ""))
                assertTrue("Bild $k: IoU $score", score > 0.85)
                if (k == 60) TestMedia.saveSnapshot(shot, "tracking_logo_fassade")
                if (k == 30) {
                    var same = 0
                    for (i in shot.argb.indices) if (!isMagenta(shot.argb[i]) && abs(Color.green(shot.argb[i]) - Color.green(plain.argb[i])) < 6) same++
                    assertTrue("Video ohne Ausschnitt", same > shot.argb.size * 0.6)
                }
            }
            // Verdeckung: bei Bild 88 liegt der Turm mitten über dem Logo
            val k = 88
            val shot = engine.snap(p, frameUs(k), 640, 360)
            val open = engine.snap(build(occlusion = false), frameUs(k), 640, 360)
            fun magentaIn(s: VideoSnapshot, x0: Int, x1: Int) = (0 until 360).sumOf { y -> (x0 until x1).count { x -> isMagenta(s.argb[y * 640 + x]) } }
            val tx0 = g[k][18].toInt() + 6; val tx1 = g[k][19].toInt() - 6
            val hidden = magentaIn(shot, tx0, tx1)
            val visible = magentaIn(open, tx0, tx1)
            log("Verdeckung Bild $k: Logo-Pixel im Turm $hidden (ohne Verdeckung $visible)")
            assertTrue("ohne Verdeckung sichtbar", visible > 300)
            assertTrue("hinter dem Turm verborgen", hidden < visible / 20)
            TestMedia.saveSnapshot(shot, "tracking_verdeckung")

            // Export = Vorschau
            val settings = ExportSettings(resolution = ExportResolution.CUSTOM, customWidth = 640, customHeight = 360, frameRate = FrameRate.FPS_30, fileName = "Tracking Export")
            val result = AndroidExportEngine(context, null).export(p, settings) as? ExportResult.Success ?: throw AssertionError("Export")
            val retriever = MediaMetadataRetriever()
            retriever.setDataSource(context, Uri.parse(result.uri))
            for (f in listOf(20, 60, 100)) {
                val preview = engine.snap(p, frameUs(f), 640, 360)
                val bmp = retriever.getFrameAtTime(frameUs(f), MediaMetadataRetriever.OPTION_CLOSEST)!!
                val px = IntArray(640 * 360)
                bmp.getPixels(px, 0, 640, 0, 0, 640, 360)
                var both = 0; var either = 0
                for (i in px.indices) { val a = isMagenta(px[i]); val b = isMagenta(preview.argb[i]); if (a && b) both++; if (a || b) either++ }
                val agree = both.toDouble() / max(1, either)
                log("Export Bild $f: Logo deckungsgleich mit Vorschau ${"%.3f".format(agree)}")
                assertTrue("Export = Vorschau ($agree)", agree > 0.92)
                if (f == 60) TestMedia.saveBitmap(bmp, "tracking_export")
            }
            retriever.release()
            runCatching { context.contentResolver.delete(Uri.parse(result.uri), null, null) }

            // Speichern und erneut öffnen: alles da, gleiches Bild
            val dir = File(context.cacheDir, "motion-projects").apply { deleteRecursively(); mkdirs() }
            val repo = FileProjectRepository(dir)
            repo.saveProject(p)
            val loaded = FileProjectRepository(dir).getProject(p.id)!!
            assertEquals(p.timeline, loaded.timeline)
            val again = engine.snap(loaded, frameUs(60), 640, 360)
            val before = engine.snap(p, frameUs(60), 640, 360)
            var diffs = 0
            for (i in again.argb.indices) if (again.argb[i] != before.argb[i]) diffs++
            log("Nach dem Laden: $diffs abweichende Pixel")
            assertTrue(diffs < again.argb.size / 1000)
        }
    }

    private fun iouOutside(s: VideoSnapshot, quad: DoubleArray, tower: ClosedFloatingPointRange<Double>?): Double {
        val inside = com.tingeltangel.videoeditor.core.motion.PlanarTemplate.insideTest(quad)
        var both = 0; var either = 0
        for (y in 0 until s.height) for (x in 0 until s.width) {
            if (tower != null && x + 0.5 in (tower.start - 2)..(tower.endInclusive + 2)) continue
            val a = isMagenta(s.argb[y * s.width + x])
            val b = inside(x + 0.5, y + 0.5)
            if (a && b) both++
            if (a || b) either++
        }
        return if (either == 0) 0.0 else both.toDouble() / either
    }

    @Test
    fun severalTracksInOneClipDriveDifferentElements(): Unit = runBlocking {
        val video = asset("drone_facade.mp4", "drone_multi.mp4")
        val logo = logoAsset()
        val g = csv("drone_facade.csv")
        withEngine { engine ->
            val base = project(video, 2_000_000)
            val start = Quads.map(facadeH(g, 0), facadeRect)!!
            val (pf, _) = engine.track(base, TrackingMode.PLANAR, true, 0, norm(start), 2_000_000)
            val carQ = DoubleArray(8) { g[0][10 + it] }
            val (of, _) = engine.track(base, TrackingMode.OBJECT, true, 0, norm(carQ), 2_000_000)
            val facade = TrackEdits.merge(MotionTrack("t", "Fassade", TrackingMode.PLANAR, 0, norm(start).toList()), pf)
            val car = TrackEdits.merge(MotionTrack("c", "Auto", TrackingMode.OBJECT, 0, norm(carQ).toList()), of)
            val c0 = facadeH(g, 0).map(600.0, 330.0)!!
            val carC = Quads.center(carQ)
            val p = project(video, 2_000_000, { it.copy(motionTracks = listOf(facade, car)) }, listOf(logo)) { t ->
                TimelineOps.updateTrack(t, "V2") {
                    it.copy(clips = listOf(
                        Clip("a", logo.id, "Logo Fassade", MediaType.IMAGE, 0, 2_000_000, look = ClipLook(transform = ClipTransform(scale = 0.2f, positionX = (c0[0] / 640 - 0.5).toFloat(), positionY = (0.5 - c0[1] / 360).toFloat())), trackLink = TrackLink("v", "t", 0)),
                    ))
                }.let { tl ->
                    TimelineOps.updateTrack(tl, "V3") {
                        it.copy(clips = listOf(
                            Clip("b", logo.id, "Logo Auto", MediaType.IMAGE, 0, 2_000_000, look = ClipLook(transform = ClipTransform(scale = 0.08f, positionX = (carC[0] / 640 - 0.5).toFloat(), positionY = (0.5 - (carC[1] - 40) / 360).toFloat())), trackLink = TrackLink("v", "c", 0, TrackFollow.SIMILARITY)),
                        ))
                    }
                }
            }
            val k = 50
            val shot = engine.snap(p, frameUs(k), 640, 360)
            // Magenta-Schwerpunkte beider Logos an den erwarteten Stellen
            val fit = minOf(640f / 400f, 360f / 200f)
            val expFacade = Quads.center(Quads.map((facadeH(g, k) * facadeH(g, 0).inverse()!!).normalized(), com.tingeltangel.videoeditor.core.model.TrackingGeometry.rect(c0[0], c0[1], 400.0 * fit * 0.2, 200.0 * fit * 0.2, 0.0))!!)
            val carNow = DoubleArray(8) { g[k][10 + it] }
            val carMotion = Mat3.quadToQuad(carQ, carNow)!!
            val expCar = carMotion.map(carC[0], carC[1] - 40)!!
            fun centroid(x0: Int, x1: Int, y0: Int, y1: Int): DoubleArray {
                var sx = 0.0; var sy = 0.0; var n = 0
                for (y in y0 until y1) for (x in x0 until x1) if (isMagenta(shot.argb[y * 640 + x])) { sx += x + 0.5; sy += y + 0.5; n++ }
                return doubleArrayOf(sx / max(1, n), sy / max(1, n), n.toDouble())
            }
            val cf = centroid((expFacade[0] - 90).toInt().coerceAtLeast(0), (expFacade[0] + 90).toInt().coerceAtMost(640), (expFacade[1] - 50).toInt().coerceAtLeast(0), (expFacade[1] + 50).toInt().coerceAtMost(360))
            val cc = centroid((expCar[0] - 30).toInt().coerceAtLeast(0), (expCar[0] + 30).toInt().coerceAtMost(640), (expCar[1] - 20).toInt().coerceAtLeast(0), (expCar[1] + 20).toInt().coerceAtMost(360))
            log("Zwei Trackings: Fassaden-Logo bei (${"%.1f".format(cf[0])}, ${"%.1f".format(cf[1])}) erwartet (${"%.1f".format(expFacade[0])}, ${"%.1f".format(expFacade[1])}); Auto-Logo bei (${"%.1f".format(cc[0])}, ${"%.1f".format(cc[1])}) erwartet (${"%.1f".format(expCar[0])}, ${"%.1f".format(expCar[1])})")
            assertTrue(hypot(cf[0] - expFacade[0], cf[1] - expFacade[1]) < 3)
            assertTrue(hypot(cc[0] - expCar[0], cc[1] - expCar[1]) < 4)
            TestMedia.saveSnapshot(shot, "tracking_zwei_ergebnisse")
        }
    }

    // endregion
}
