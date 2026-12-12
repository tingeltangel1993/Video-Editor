package com.tingeltangel.videoeditor

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Debug
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tingeltangel.videoeditor.core.data.FileProjectRepository
import com.tingeltangel.videoeditor.core.model.Clip
import com.tingeltangel.videoeditor.core.model.CutoutAnalysis
import com.tingeltangel.videoeditor.core.model.CutoutCategory
import com.tingeltangel.videoeditor.core.model.CutoutEdits
import com.tingeltangel.videoeditor.core.model.CutoutSettings
import com.tingeltangel.videoeditor.core.model.CutoutStroke
import com.tingeltangel.videoeditor.core.model.ExportResolution
import com.tingeltangel.videoeditor.core.model.ExportSettings
import com.tingeltangel.videoeditor.core.model.FrameRate
import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.core.model.MediaType
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.ProjectSettings
import com.tingeltangel.videoeditor.core.model.TextEdits
import com.tingeltangel.videoeditor.core.model.TextStyle
import com.tingeltangel.videoeditor.core.model.Timeline
import com.tingeltangel.videoeditor.core.model.TimelineOps
import com.tingeltangel.videoeditor.core.motion.FrameMask
import com.tingeltangel.videoeditor.engine.android.AndroidMediaProbe
import com.tingeltangel.videoeditor.engine.android.PreviewEditorEngine
import com.tingeltangel.videoeditor.engine.android.cutout.CutoutMaskStore
import com.tingeltangel.videoeditor.engine.android.export.AndroidExportEngine
import com.tingeltangel.videoeditor.engine.api.ExportResult
import com.tingeltangel.videoeditor.engine.api.ProbeResult
import com.tingeltangel.videoeditor.engine.api.video.CutoutCandidate
import com.tingeltangel.videoeditor.engine.api.video.CutoutOutcome
import com.tingeltangel.videoeditor.engine.api.video.CutoutPhase
import com.tingeltangel.videoeditor.engine.api.video.CutoutState
import com.tingeltangel.videoeditor.engine.api.video.VideoSnapshot
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Automatisches Ausschneiden auf dem Gerät mit echten KI-Modellen (ONNX Runtime):
 *
 * - cutout_person.mp4: echte Person mit bekannter Bewegung (Grundwahrheit exakt) über bewegtem,
 *   unruhigem Hintergrund – ruhig, schnell mit Drehung, Größe/Perspektive, Licht dunkel → hell,
 *   Verdeckung durch einen Mast, zweite (umgefärbte) Person daneben. Gemessen wird die
 *   Übereinstimmung (IoU) jeder gespeicherten Maske mit der Grundwahrheit.
 * - Mehrspur V1 Hintergrund, V2 freigestellte Person, V3 Text: Hintergrund scheint durch (kein
 *   Schwarz/Grün), Einstellungen wirken, Export (1080p) = Vorschau, Speichern/Laden, Korrekturen.
 * - cutout_people.mp4: echte Fußgänger (OpenCV vtest), Verdeckung durch ein Schild, ähnlich
 *   gekleidete Personen – Vergleich mit der Referenzrechnung des Prototyps, Fortsetzen nach Abbruch,
 *   Speicherbedarf.
 */
@RunWith(AndroidJUnit4::class)
class CutoutDeviceTest {
    private val context = TestMedia.targetContext
    private val probe = AndroidMediaProbe(context)

    private fun log(line: String) = Log.i("DeviceTest", "Freistellung: $line")

    private fun asset(name: String): MediaAsset = runBlocking {
        (probe.probe(TestMedia.copy(name).toString()) as? ProbeResult.Success)?.asset ?: throw AssertionError("Probe $name")
    }

    private fun rows(name: String): List<List<String>> =
        InstrumentationRegistry.getInstrumentation().context.assets.open("media/$name").bufferedReader().readLines()
            .map { line -> line.trim().split(",").filter { it.isNotBlank() } }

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

    private suspend fun PreviewEditorEngine.finished(phase: CutoutPhase, timeoutMs: Long = 1_200_000): CutoutState.Finished =
        withTimeout(timeoutMs) { cutout.state.first { it is CutoutState.Finished && it.phase == phase } as CutoutState.Finished }

    private suspend fun PreviewEditorEngine.detect(p: Project, clipId: String, us: Long): Pair<Long, List<CutoutCandidate>> {
        val result = CompletableDeferred<Pair<Long, List<CutoutCandidate>>>()
        withContext(Dispatchers.Main) { cutout.detect(p, clipId, us) { at, list -> result.complete(at to list) } }
        val state = finished(CutoutPhase.DETECTING, 180_000)
        assertEquals(state.message, CutoutOutcome.DONE, state.outcome)
        return withTimeout(5_000) { result.await() }
    }

    private suspend fun PreviewEditorEngine.analyze(p: Project, clipId: String): Pair<CutoutAnalysis, CutoutState.Finished> {
        val result = CompletableDeferred<CutoutAnalysis>()
        withContext(Dispatchers.Main) { cutout.analyze(p, clipId) { result.complete(it) } }
        val state = finished(CutoutPhase.ANALYZING)
        log("Analyse: ${state.outcome} – ${state.message}, ${state.framesDone} Bilder, ${state.msPerFrame.roundToInt()} ms je Bild")
        return withTimeout(10_000) { result.await() } to state
    }

    private suspend fun PreviewEditorEngine.recompute(p: Project, clipId: String, anchor: Long, from: Long, to: Long): CutoutAnalysis {
        val result = CompletableDeferred<CutoutAnalysis>()
        withContext(Dispatchers.Main) { cutout.recompute(p, clipId, anchor, from, to) { result.complete(it) } }
        val state = finished(CutoutPhase.RECOMPUTING)
        assertEquals(state.message, CutoutOutcome.DONE, state.outcome)
        log("Neuberechnung: ${state.message}, ${state.msPerFrame.roundToInt()} ms je Bild")
        return withTimeout(10_000) { result.await() }
    }

    private fun withCutout(p: Project, clipId: String, change: (Timeline) -> Timeline?): Project = p.copy(timeline = change(p.timeline) ?: p.timeline)

    /** Alle Masken einer Analyse (nach Bildnummer bei [fps]). */
    private fun masks(a: CutoutAnalysis, fps: Double): Map<Int, FrameMask> {
        val r = CutoutMaskStore.reader(a.maskFile) ?: throw AssertionError("Maskendatei ${a.maskFile} fehlt")
        return (0 until r.count).associate { i -> val f = r.read(i); (f.timeUs * fps / 1e6).roundToInt() to f }
    }

    /** Gespeicherte Maske im Raster [w]×[h] (normierte Bildkoordinaten, Schwelle 0,5). */
    private fun raster(f: FrameMask?, w: Int, h: Int): BooleanArray {
        val out = BooleanArray(w * h)
        val m = f?.mask ?: return out
        for (y in 0 until h) for (x in 0 until w) {
            val u = (x + 0.5f) / w
            val v = (y + 0.5f) / h
            val mu = (u - f.crop.x0) / f.crop.width
            val mv = (v - f.crop.y0) / f.crop.height
            out[y * w + x] = m.sample(mu, mv) >= 0.5f
        }
        return out
    }

    private fun iou(a: BooleanArray, b: BooleanArray): Double {
        var i = 0; var u = 0
        for (k in a.indices) { if (a[k] && b[k]) i++; if (a[k] || b[k]) u++ }
        return if (u == 0) 1.0 else i.toDouble() / u
    }

    private fun bbox(m: BooleanArray, w: Int, h: Int): IntArray? {
        var x0 = w; var y0 = h; var x1 = -1; var y1 = -1
        for (y in 0 until h) for (x in 0 until w) if (m[y * w + x]) { x0 = min(x0, x); y0 = min(y0, y); x1 = max(x1, x); y1 = max(y1, y) }
        return if (x1 < 0) null else intArrayOf(x0, y0, x1 + 1, y1 + 1)
    }

    // region Grundwahrheit der Person

    private val personFps = 15.0
    private val personRows by lazy { rows("cutout_person.csv") }
    private val alpha: Bitmap by lazy {
        InstrumentationRegistry.getInstrumentation().context.assets.open("media/cutout_person_alpha.png").use { BitmapFactory.decodeStream(it) }
    }

    /** Grundwahrheit von Bild [k] im Raster [w]×[h] (Videoauflösung 640×360). */
    private fun truth(k: Int, w: Int, h: Int): BooleanArray {
        val r = personRows[k]
        val hm = DoubleArray(9) { r[it].toDouble() }
        val inv = com.tingeltangel.videoeditor.core.model.Mat3(hm).inverse()!!
        val p0 = r[9].toInt(); val p1 = r[10].toInt()
        val aw = alpha.width; val ah = alpha.height
        val px = IntArray(aw * ah).also { alpha.getPixels(it, 0, aw, 0, 0, aw, ah) }
        val out = BooleanArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            val fx = (x + 0.5) * 640.0 / w
            val fy = (y + 0.5) * 360.0 / h
            if (fx >= p0 && fx < p1) continue // Mast davor
            val s = inv.map(fx, fy) ?: continue
            val sx = s[0].toInt(); val sy = s[1].toInt()
            if (sx < 0 || sy < 0 || sx >= aw || sy >= ah) continue
            out[y * w + x] = Color.red(px[sy * aw + sx]) > 127
        }
        return out
    }

    // endregion

    private fun magentaImage(): MediaAsset = runBlocking {
        val dir = File(context.cacheDir, "test-media").apply { mkdirs() }
        val f = File(dir, "cutout_bg.png")
        val bmp = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(255, 0, 255)) }
        f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        (probe.probe(Uri.fromFile(f).toString()) as? ProbeResult.Success)?.asset ?: throw AssertionError("Probe Hintergrund")
    }

    private fun isMagenta(c: Int) = Color.red(c) > 190 && Color.green(c) < 80 && Color.blue(c) > 190

    @Test
    fun personIsCutOutAgainstGroundTruthAndComposited(): Unit = runBlocking {
        val video = asset("cutout_person.mp4")
        val bg = magentaImage()
        val duration = 3_000_000L
        var t = Timeline.default()
        t = TimelineOps.updateTrack(t, "V1") { it.copy(clips = listOf(Clip("bg", bg.id, "Hintergrund", MediaType.IMAGE, 0, duration))) }
        t = TimelineOps.updateTrack(t, "V2") { it.copy(clips = listOf(Clip("v", video.id, video.name, MediaType.VIDEO, 0, duration))) }
        t = TextEdits.addText(t, "TITEL", 0, TextStyle(sizePt = 70f, bold = true), duration) { "txt" }.first
        var p = Project("cutout", "Freistellung", 0, 0, ProjectSettings(), t, listOf(video, bg))
        val w = 320; val h = 180
        withEngine { engine ->
            assertTrue("KI-Modelle enthalten", engine.cutout.available)

            // Erkennung: beide Personen (Ziel + umgefärbte) und Köpfe einzeln angeboten
            val (us0, candidates) = engine.detect(p, "v", 0)
            log("Erkennung bei $us0 µs: " + candidates.joinToString { "${it.target.label} (${"%.2f".format(it.confidence)})" })
            val persons = candidates.filter { it.target.category == CutoutCategory.PERSON }
            assertTrue("mind. 2 Personen: ${persons.size}", persons.size >= 2)
            assertTrue("Köpfe angeboten", candidates.any { it.target.category == CutoutCategory.HEAD })
            val g0 = truth(0, w, h)
            val gb = bbox(g0, w, h)!!
            val target = persons.minByOrNull { c ->
                val b = c.target.box
                abs((b[0] + b[2]) / 2 * w - (gb[0] + gb[2]) / 2f) + abs((b[1] + b[3]) / 2 * h - (gb[1] + gb[3]) / 2f)
            }!!
            log("Ziel: ${target.target.label}, Rahmen ${target.target.box}")

            // Auswahl per Tipp auf die Person (Jacke) – gleiches Objekt, Klasse Person
            val tapped = CompletableDeferred<CutoutCandidate?>()
            val tx = (gb[0] + gb[2]) / 2f / w
            val ty = (gb[1] + (gb[3] - gb[1]) * 0.35f) / h
            withContext(Dispatchers.Main) { engine.cutout.selectAt(p, "v", 0, tx, ty) { tapped.complete(it) } }
            engine.finished(CutoutPhase.SELECTING, 180_000)
            val tap = withTimeout(5_000) { tapped.await() }
            assertNotNull("Tipp-Auswahl", tap)
            log("Tipp-Auswahl: ${tap!!.target.label} (Klasse ${tap.target.classId}), Rahmen ${tap.target.box}")
            assertEquals(0, tap.target.classId)

            // Masken berechnen
            p = withCutout(p, "v") { CutoutEdits.select(it, "v", target.target) }
            val heapBefore = Debug.getNativeHeapAllocatedSize()
            val (analysis, state) = engine.analyze(p, "v")
            assertEquals(state.message, CutoutOutcome.DONE, state.outcome)
            assertTrue("vollständig", analysis.complete)
            log("Speicher (nativ) vorher ${heapBefore / 1_000_000} MB, nachher ${Debug.getNativeHeapAllocatedSize() / 1_000_000} MB")
            p = withCutout(p, "v") { CutoutEdits.setAnalysis(it, "v", analysis) }
            val masks = masks(analysis, personFps)
            assertTrue("Bilder ${masks.size}", masks.size >= 44)

            // Übereinstimmung mit der Grundwahrheit je Szenario
            val ious = DoubleArray(45) { k -> iou(raster(masks[k], w, h), truth(k, w, h)) }
            fun mean(r: IntRange) = r.map { ious[it] }.average()
            log("IoU je Bild: " + ious.joinToString { "%.2f".format(it) })
            log("IoU ruhig ${"%.3f".format(mean(0..14))}, schnell+Drehung ${"%.3f".format(mean(15..24))}, Größe+Perspektive ${"%.3f".format(mean(25..44))}, Verdeckung ${"%.3f".format(mean(28..38))}, gesamt ${"%.3f".format(ious.average())}")
            assertTrue("IoU gesamt ${ious.average()}", ious.average() > 0.85)
            assertTrue("IoU ruhig", mean(0..14) > 0.88)
            assertTrue("IoU schnell", mean(15..24) > 0.85)
            assertTrue("IoU Größe/Perspektive", mean(25..44) > 0.8)
            val good = ious.count { it > 0.8 }
            assertTrue("Bilder mit IoU > 0,8: $good/45", good >= 40)
            // Keine Verwechslung mit der zweiten Person: Maske nie bei ihr (rechts, x > 500 von 640)
            for (k in 0 until 45) {
                val b = bbox(raster(masks[k], w, h), w, h) ?: continue
                assertTrue("Bild $k: Maske bei der anderen Person ${b.toList()}", (b[0] + b[2]) / 2f < 500f / 640f * w)
            }

            // Mehrspur: Hintergrund (V1) scheint durch, Person bleibt (gemessen ohne den Text darüber)
            val noText = p.copy(timeline = TimelineOps.updateTrack(p.timeline, p.timeline.trackOf("txt")!!.id) { it.copy(clips = emptyList()) })
            for (k in listOf(5, 20, 36)) {
                val s = engine.snap(noText, (k * 1e6 / personFps).toLong() + 1_000, 640, 360)
                val g = truth(k, 640, 360)
                var bgOk = 0; var bgAll = 0; var fgOk = 0; var fgAll = 0; var black = 0
                for (y in 4 until 356) for (x in 4 until 636) {
                    val i = y * 640 + x
                    // Abstand zur Kante: 4 px Rand der Grundwahrheit ausnehmen
                    val edge = (-4..4 step 4).any { dy -> (-4..4 step 4).any { dx -> g[(y + dy) * 640 + x + dx] != g[i] } }
                    if (edge) continue
                    val c = s.argb[i]
                    if (Color.red(c) + Color.green(c) + Color.blue(c) < 30) black++
                    if (g[i]) { fgAll++; if (!isMagenta(c)) fgOk++ } else { bgAll++; if (isMagenta(c)) bgOk++ }
                }
                log("Mehrspur Bild $k: Hintergrund sichtbar ${"%.3f".format(bgOk / bgAll.toDouble())}, Person sichtbar ${"%.3f".format(fgOk / fgAll.toDouble())}, schwarz $black")
                assertTrue("Hintergrund durchsichtig (Bild $k)", bgOk >= bgAll * 0.95)
                assertTrue("Person sichtbar (Bild $k)", fgOk >= fgAll * 0.95)
                assertTrue("kein schwarzer Hintergrund (Bild $k): $black", black < 640 * 360 / 200)
                TestMedia.saveSnapshot(engine.snap(p, (k * 1e6 / personFps).toLong() + 1_000, 640, 360), "freistellung_mehrspur_$k")
            }
            // Text (V3) liegt darüber
            val plain = engine.snap(noText, (20 * 1e6 / personFps).toLong() + 1_000, 640, 360)
            val withText = engine.snap(p, (20 * 1e6 / personFps).toLong() + 1_000, 640, 360)
            val textPixels = plain.argb.indices.count { plain.argb[it] != withText.argb[it] }
            log("Text ändert $textPixels Pixel")
            assertTrue("Text sichtbar", textPixels > 500)

            // Einstellungen wirken live: Erweitern/Verkleinern, Deckkraft, Aus
            fun coverage(s: VideoSnapshot) = s.argb.count { !isMagenta(it) }
            val at = (20 * 1e6 / personFps).toLong() + 1_000
            fun with(st: CutoutSettings) = withCutout(p, "v") { CutoutEdits.setSettings(it, "v", st) }
            val base = coverage(engine.snap(with(CutoutSettings()), at, 640, 360))
            val grown = coverage(engine.snap(with(CutoutSettings(grow = 1f)), at, 640, 360))
            val shrunk = coverage(engine.snap(with(CutoutSettings(grow = -1f)), at, 640, 360))
            val transparent0 = coverage(engine.snap(with(CutoutSettings(opacity = 0f)), at, 640, 360))
            val off = coverage(engine.snap(withCutout(p, "v") { CutoutEdits.setEnabled(it, "v", false) }, at, 640, 360))
            val feathered = engine.snap(with(CutoutSettings(feather = 1f)), at, 640, 360)
            val mixed = feathered.argb.count { c -> Color.red(c) > 120 && Color.blue(c) > 120 && Color.green(c) in 40..150 && !isMagenta(c) }
            log("Deckung: normal $base, erweitert $grown, verkleinert $shrunk, Deckkraft 0 $transparent0, aus $off; weiche Kante Mischpixel $mixed")
            assertTrue("erweitern", grown > base * 1.05)
            assertTrue("verkleinern", shrunk < base * 0.95)
            assertTrue("Deckkraft 0 = ganzer Clip", transparent0 > 640 * 360 * 0.95)
            assertTrue("ausgeschaltet = ganzer Clip", off > 640 * 360 * 0.95)
            assertTrue("weiche Kante", mixed > 200)

            // Export in 1080p = Vorschau (Maske aus der Analyse, Auflösung des Exports)
            val settings = ExportSettings(resolution = ExportResolution.CUSTOM, customWidth = 1920, customHeight = 1080, frameRate = FrameRate.FPS_30, fileName = "Freistellung Export")
            val result = AndroidExportEngine(context, null).export(p, settings) as? ExportResult.Success ?: throw AssertionError("Export")
            val retriever = MediaMetadataRetriever()
            retriever.setDataSource(context, Uri.parse(result.uri))
            for (k in listOf(5, 20, 36)) {
                val us = (k * 1e6 / personFps).toLong() + 1_000
                val preview = engine.snap(p, us, 1920, 1080)
                val bmp = retriever.getFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST)!!
                val px = IntArray(1920 * 1080)
                bmp.getPixels(px, 0, 1920, 0, 0, 1920, 1080)
                var same = 0; var black = 0
                for (i in px.indices step 3) {
                    if (isMagenta(px[i]) == isMagenta(preview.argb[i])) same++
                    if (Color.red(px[i]) + Color.green(px[i]) + Color.blue(px[i]) < 20 && isMagenta(preview.argb[i])) black++
                }
                val agree = same / (px.size / 3.0)
                log("Export Bild $k (1080p): gleich wie Vorschau ${"%.4f".format(agree)}, schwarz statt Hintergrund $black")
                assertTrue("Export = Vorschau ($agree)", agree > 0.985)
                assertTrue("kein Schwarz im Export", black < 500)
                if (k == 20) { TestMedia.saveBitmap(bmp, "freistellung_export_1080p"); TestMedia.saveSnapshot(preview, "freistellung_vorschau_1080p") }
            }
            retriever.release()
            runCatching { context.contentResolver.delete(Uri.parse(result.uri), null, null) }

            // Speichern und erneut öffnen: Objekt, Masken, Zeitbezug, Einstellungen da – gleiches Bild
            p = withCutout(p, "v") { CutoutEdits.setSettings(it, "v", CutoutSettings(feather = 0.3f, refine = 0.8f)) }
            val dir = File(context.cacheDir, "cutout-projects").apply { deleteRecursively(); mkdirs() }
            FileProjectRepository(dir).saveProject(p)
            val loaded = FileProjectRepository(dir).getProject(p.id)!!
            assertEquals(p.timeline, loaded.timeline)
            val again = engine.snap(loaded, at, 640, 360)
            val before = engine.snap(p, at, 640, 360)
            val diffs = again.argb.indices.count { again.argb[it] != before.argb[it] }
            log("Nach dem Laden: $diffs abweichende Pixel")
            assertTrue(diffs < again.argb.size / 1000)

            // Korrektur: Kopf an Bild 20 entfernen (±4 Bilder mitgeführt), Bild 30 bleibt unverändert
            fun headAt(k: Int): Pair<Float, Float> {
                val b = bbox(truth(k, w, h), w, h)!!
                return (b[0] + b[2]) / 2f / w to (b[1] + (b[3] - b[1]) * 0.08f) / h
            }
            val (hx, hy) = headAt(20)
            val g20 = truth(20, w, h)
            val stroke = CutoutStroke("s1", masks[20]!!.timeUs, add = false, radius = 0.05f, points = listOf(hx - 0.01f, hy, hx + 0.01f, hy), spreadFrames = 4)
            /** Anteil der Maske im Kopfkreis von Bild [k] (Lage aus der Grundwahrheit – die Person bewegt sich). */
            fun headCover(f: FrameMask?, k: Int): Double {
                val (cx0, cy0) = headAt(k)
                val m = raster(f, w, h); var n = 0; var c = 0
                val cx = cx0 * w; val cy = cy0 * h; val r = 0.05f * h
                for (y in 0 until h) for (x in 0 until w) if ((x + 0.5f - cx) * (x + 0.5f - cx) + (y + 0.5f - cy) * (y + 0.5f - cy) < r * r) { n++; if (m[y * w + x]) c++ }
                return c / max(1, n).toDouble()
            }
            val headBefore = headCover(masks[20], 20)
            p = withCutout(p, "v") { CutoutEdits.addStroke(it, "v", stroke) }
            val range = CutoutEdits.affectedRange(stroke, (1e6 / personFps).toLong(), 0, duration)
            val corrected = engine.recompute(p, "v", stroke.sourceUs, range.first, range.last)
            val cm = masks(corrected, personFps)
            log("Kopf an Bild 20: vorher ${"%.2f".format(headBefore)}, nachher ${"%.2f".format(headCover(cm[20], 20))}; " +
                "Bild 21: ${"%.2f".format(headCover(masks[21], 21))} → ${"%.2f".format(headCover(cm[21], 21))}; Bild 22: ${"%.2f".format(headCover(masks[22], 22))} → ${"%.2f".format(headCover(cm[22], 22))}")
            assertTrue("Kopf vorher in der Maske ($headBefore)", headBefore > 0.2)
            assertTrue("Kopf an Bild 20 entfernt", headCover(cm[20], 20) < headBefore * 0.2)
            assertTrue("Korrektur an Bild 21 mit dem Objekt mitgeführt", headCover(cm[21], 21) < headCover(masks[21], 21) * 0.6)
            org.junit.Assert.assertArrayEquals("Bild 30 unverändert", masks[30]!!.mask!!.data, cm[30]!!.mask!!.data)
            // Rest der Person bleibt: Vergleich mit der Grundwahrheit ohne den übermalten Bereich
            val r = stroke.radius * h
            val (sx0, sy) = (stroke.points[0] * w) to (stroke.points[1] * h)
            val sx1 = stroke.points[2] * w
            val rest = BooleanArray(w * h) { i ->
                val x = i % w + 0.5f; val y = i / w + 0.5f
                val dx = x - x.coerceIn(sx0, sx1); val dy = y - sy
                g20[i] && dx * dx + dy * dy > (r + 1) * (r + 1)
            }
            val restIou = iou(raster(cm[20], w, h), rest)
            log("Korrektur: IoU Bild 20 zur Grundwahrheit ohne übermalten Bereich $restIou; Bilder 16–24 vorher/nachher " +
                (16..24).joinToString { k -> "%.2f/%.2f".format(iou(raster(masks[k], w, h), truth(k, w, h)), iou(raster(cm[k], w, h), truth(k, w, h))) })
            assertTrue("Rest der Person bleibt ($restIou)", restIou > 0.85)
            for (k in 16..24) {
                val v = iou(raster(cm[k], w, h), truth(k, w, h))
                assertTrue("Bild $k bleibt nach der Korrektur stabil ($v)", v > 0.75)
            }
            // Korrekturen verwerfen: ursprünglicher Stand zurück
            p = withCutout(p, "v") { CutoutEdits.setAnalysis(CutoutEdits.clearStrokes(it, "v")!!, "v", corrected) }
            val restored = masks(engine.recompute(p, "v", stroke.sourceUs, range.first, range.last), personFps)
            val back = iou(raster(restored[20], w, h), raster(masks[20], w, h))
            log("Nach „Korrekturen verwerfen“: IoU zum Ausgangsstand $back")
            assertTrue("wiederhergestellt ($back)", back > 0.9)
        }
    }

    @Test
    fun pedestriansAreTrackedThroughOcclusionWithoutSwitching(): Unit = runBlocking {
        val video = asset("cutout_people.mp4")
        val fps = 10.0
        val duration = 4_800_000L
        val t = TimelineOps.updateTrack(Timeline.default(), "V1") { it.copy(clips = listOf(Clip("v", video.id, video.name, MediaType.VIDEO, 0, duration))) }
        var p = Project("people", "Fußgänger", 0, 0, ProjectSettings(), t, listOf(video))
        val refBoxes = rows("cutout_people.csv").map { r -> if (r.size == 4) floatArrayOf(r[0].toFloat() / 640f, r[1].toFloat() / 480f, r[2].toFloat() / 640f, r[3].toFloat() / 480f) else null }
        assertEquals(48, refBoxes.size)
        withEngine { engine ->
            val (_, candidates) = engine.detect(p, "v", 0)
            val persons = candidates.filter { it.target.category == CutoutCategory.PERSON }
            log("Fußgänger: ${persons.size} Personen erkannt")
            assertTrue("mehrere Personen einzeln (${persons.size})", persons.size >= 3)
            val r0 = refBoxes[0]!!
            fun boxIou(a: FloatArray, b: List<Float>): Float {
                val ix = max(0f, min(a[2], b[2]) - max(a[0], b[0])); val iy = max(0f, min(a[3], b[3]) - max(a[1], b[1]))
                val i = ix * iy
                return i / ((a[2] - a[0]) * (a[3] - a[1]) + (b[2] - b[0]) * (b[3] - b[1]) - i)
            }
            val target = persons.maxByOrNull { boxIou(r0, it.target.box) }!!
            assertTrue("Ziel erkannt", boxIou(r0, target.target.box) > 0.5f)
            p = p.copy(timeline = CutoutEdits.select(p.timeline, "v", target.target)!!)

            // Abbrechen nach einigen Bildern, dann fortsetzen
            withContext(Dispatchers.Main) { engine.cutout.analyze(p, "v") { partial -> p = p.copy(timeline = CutoutEdits.setAnalysis(p.timeline, "v", partial)!!) } }
            withTimeout(600_000) { engine.cutout.state.first { it is CutoutState.Running && it.phase == CutoutPhase.ANALYZING && it.framesDone >= 8 } }
            withContext(Dispatchers.Main) { engine.cutout.stop() }
            val stopped = engine.finished(CutoutPhase.ANALYZING, 120_000)
            withContext(Dispatchers.Main) { }
            log("Abgebrochen: ${stopped.message}")
            assertEquals(CutoutOutcome.STOPPED, stopped.outcome)
            val partial = p.timeline.findClip("v")!!.cutout!!.analysis!!
            assertTrue("unvollständig gespeichert", !partial.complete && partial.frameCount >= 8)
            val heap = Debug.getNativeHeapAllocatedSize()
            val (analysis, state) = engine.analyze(p, "v")
            assertEquals(state.message, CutoutOutcome.DONE, state.outcome)
            assertTrue("fortgesetzt, nicht neu: ${state.framesDone} + ${partial.frameCount}", state.framesDone <= 48 - partial.frameCount + 1)
            assertTrue(analysis.complete)
            log("Speicher (nativ) nach Fortsetzen: ${(Debug.getNativeHeapAllocatedSize() - heap) / 1_000_000} MB mehr; Java ${(Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) / 1_000_000} MB")
            val masks = masks(analysis, fps)
            val w = 320; val h = 240
            var compared = 0; var matched = 0; var near = 0
            for (k in 0 until 48) {
                val rb = refBoxes[k] ?: continue
                val b = bbox(raster(masks[k], w, h), w, h) ?: continue
                compared++
                val mine = floatArrayOf(b[0] / w.toFloat(), b[1] / h.toFloat(), b[2] / w.toFloat(), b[3] / h.toFloat())
                val io = boxIou(mine, rb.toList())
                if (io > 0.5f) matched++
                val d = kotlin.math.hypot((mine[0] + mine[2] - rb[0] - rb[2]) / 2, (mine[1] + mine[3] - rb[1] - rb[3]) / 2) / (rb[3] - rb[1])
                if (d < 0.5f) near++ else log("Bild $k: Abstand zur Referenz ${"%.2f".format(d)} Personenhöhen")
            }
            val visible = (0 until 48).count { masks[it]?.mask != null }
            log("Fußgänger: $visible/48 sichtbar, verglichen $compared, Rahmen passend $matched, am Ziel $near, ${analysis.lostFrames} ohne Objekt")
            assertTrue("meist sichtbar ($visible)", visible >= 42)
            assertTrue("Rahmen passend $matched/$compared", matched >= compared * 0.85)
            assertTrue("kein Wechsel zu einer anderen Person $near/$compared", near >= compared * 0.95)
            val shot = engine.snap(p.copy(timeline = CutoutEdits.setAnalysis(p.timeline, "v", analysis)!!), (30 * 1e5).toLong() + 1_000, 640, 480)
            TestMedia.saveSnapshot(shot, "freistellung_fussgaenger_30")
        }
    }
}
