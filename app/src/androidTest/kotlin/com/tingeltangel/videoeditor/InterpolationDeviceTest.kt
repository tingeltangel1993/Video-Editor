package com.tingeltangel.videoeditor

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tingeltangel.videoeditor.core.model.Clip
import com.tingeltangel.videoeditor.core.model.ExportResolution
import com.tingeltangel.videoeditor.core.model.ExportSettings
import com.tingeltangel.videoeditor.core.model.FrameRate
import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.core.model.MediaType
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.ProjectSettings
import com.tingeltangel.videoeditor.core.model.SpeedEdits
import com.tingeltangel.videoeditor.core.model.Timeline
import com.tingeltangel.videoeditor.core.model.TimelineOps
import com.tingeltangel.videoeditor.engine.android.AndroidMediaProbe
import com.tingeltangel.videoeditor.engine.android.PreviewEditorEngine
import com.tingeltangel.videoeditor.engine.android.export.AndroidExportEngine
import com.tingeltangel.videoeditor.engine.android.vfi.FrameInterpolator
import com.tingeltangel.videoeditor.engine.api.ExportResult
import com.tingeltangel.videoeditor.engine.api.ProbeResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * KI-Frame-Interpolation (RIFE v4.6) und Tempo auf dem Gerät, gemessen an exportierten Dateien:
 *
 * - Testvideo motion_30.mp4 (30 fps, Kameraschwenk, schnelle Scheibe, drehender Arm, sich kreuzende
 *   Quadrate, Szenenwechsel bei 1,5 s) und Referenzbilder derselben Szene bei 120 fps
 *   (motion_gt_k.jpg = Zeit k/120 s, erzeugt mit tools/testmedia/make_interpolation_media.py).
 * - Bei 25 % in einem 30-fps-Projekt liegt Ausgabebild k genau bei Quellzeit k/120 s: die Referenz
 *   zeigt, wie das Bild wirklich aussehen müsste. Verglichen werden KI-Zwischenbild, herkömmliche
 *   Zeitlupe (Wiederholung des Quellbilds) und einfaches Überblenden (PSNR, auch je bewegtem Objekt).
 */
@RunWith(AndroidJUnit4::class)
class InterpolationDeviceTest {
    private val context = TestMedia.targetContext
    private val probe = AndroidMediaProbe(context)
    private val fps = FrameRate.FPS_30
    private fun log(line: String) = Log.i("DeviceTest", "Interpolation: $line")

    private fun asset(file: String, name: String): MediaAsset = runBlocking {
        (probe.probe(TestMedia.copy(file, name).toString()) as? ProbeResult.Success)?.asset ?: throw AssertionError("Probe $file")
    }

    /** Ein Videoclip (ohne Ton) mit Quellbereich [fromUs, toUs), Tempo [speed], KI an/aus. */
    private fun project(video: MediaAsset, fromUs: Long, toUs: Long, speed: Float, interpolate: Boolean, name: String): Project {
        val base = TimelineOps.updateTrack(Timeline.default(), "V1") {
            it.copy(clips = listOf(Clip("v", video.id, video.name, MediaType.VIDEO, 0, toUs - fromUs, sourceInUs = fromUs)))
        }
        val timeline = SpeedEdits.setSpeed(base, setOf("v"), speed, fps, interpolate = interpolate) ?: base
        return Project(name, name, 0, 0, ProjectSettings(frameRate = fps), timeline, listOf(video))
    }

    private fun export(project: Project, w: Int, h: Int, name: String): String = runBlocking {
        val settings = ExportSettings(resolution = ExportResolution.CUSTOM, customWidth = w, customHeight = h, frameRate = fps, videoBitrateKbps = 20_000, fileName = name)
        val result = AndroidExportEngine(context, null).export(project, settings)
        ((result as? ExportResult.Success) ?: throw AssertionError("Export fehlgeschlagen: $result")).uri
    }

    /** Alle Bilder einer Datei in Anzeigereihenfolge. */
    private fun frames(uri: String, indices: List<Int>): Map<Int, Bitmap> {
        val r = MediaMetadataRetriever()
        r.setDataSource(context, Uri.parse(uri))
        val out = indices.associateWith { i -> r.getFrameAtIndex(i)?.copy(Bitmap.Config.ARGB_8888, false) ?: throw AssertionError("Bild $i fehlt in $uri") }
        r.release()
        return out
    }

    private fun frameCount(uri: String): Int {
        val r = MediaMetadataRetriever()
        r.setDataSource(context, Uri.parse(uri))
        val n = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT)!!.toInt()
        r.release()
        return n
    }

    private fun durationMs(uri: String): Long {
        val r = MediaMetadataRetriever()
        r.setDataSource(context, Uri.parse(uri))
        val d = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong()
        r.release()
        return d
    }

    private fun reference(k: Int): Bitmap =
        InstrumentationAssets.open("media/motion_gt_$k.jpg").use { BitmapFactory.decodeStream(it) }!!.copy(Bitmap.Config.ARGB_8888, false)

    private fun pixels(b: Bitmap): IntArray = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }

    /** PSNR (dB) im Rechteck [x0,x1)×[y0,y1). */
    private fun psnr(a: Bitmap, b: Bitmap, x0: Int = 0, y0: Int = 0, x1: Int = a.width, y1: Int = a.height): Double {
        val pa = pixels(a)
        val pb = pixels(b)
        var sum = 0.0
        var n = 0
        for (y in max(0, y0) until min(a.height, y1)) for (x in max(0, x0) until min(a.width, x1)) {
            val p = pa[y * a.width + x]
            val q = pb[y * b.width + x]
            for (s in intArrayOf(16, 8, 0)) {
                val d = ((p shr s) and 0xFF) - ((q shr s) and 0xFF)
                sum += d * d
                n++
            }
        }
        val mse = sum / max(1, n)
        return if (mse <= 1e-9) 99.0 else 10 * log10(255.0 * 255.0 / mse)
    }

    /** Mittlere Abweichung (0–255) zweier Bilder. */
    private fun mad(a: Bitmap, b: Bitmap): Double {
        val pa = pixels(a)
        val pb = pixels(b)
        var sum = 0L
        for (i in pa.indices step 3) for (s in intArrayOf(16, 8, 0)) sum += abs(((pa[i] shr s) and 0xFF) - ((pb[i] shr s) and 0xFF))
        return sum / (pa.size / 3.0 * 3)
    }

    private fun blend(a: Bitmap, b: Bitmap, t: Float): Bitmap {
        val pa = pixels(a)
        val pb = pixels(b)
        val out = IntArray(pa.size) { i ->
            val p = pa[i]
            val q = pb[i]
            Color.rgb(
                ((1 - t) * ((p shr 16) and 0xFF) + t * ((q shr 16) and 0xFF)).toInt(),
                ((1 - t) * ((p shr 8) and 0xFF) + t * ((q shr 8) and 0xFF)).toInt(),
                ((1 - t) * (p and 0xFF) + t * (q and 0xFF)).toInt(),
            )
        }
        return Bitmap.createBitmap(out, a.width, a.height, Bitmap.Config.ARGB_8888)
    }

    /** Mittlere Abweichung im Rechteck. */
    private fun madRegion(a: Bitmap, b: Bitmap, x0: Int, y0: Int, x1: Int, y1: Int): Double {
        val pa = pixels(a)
        val pb = pixels(b)
        var sum = 0L
        var n = 0
        for (y in max(0, y0) until min(a.height, y1)) for (x in max(0, x0) until min(a.width, x1)) {
            val i = y * a.width + x
            for (s in intArrayOf(16, 8, 0)) sum += abs(((pa[i] shr s) and 0xFF) - ((pb[i] shr s) and 0xFF))
            n += 3
        }
        return sum / max(1, n).toDouble()
    }

    /** Bewegte Bereiche der Testszene zur Zeit [t] (Sekunden): Name → (x0, y0, x1, y1). */
    private fun regions(t: Double): Map<String, IntArray> {
        val cx = (60 + 180 * t).toInt()
        val cy = (60 + 60 * t).toInt()
        return mapOf(
            "Scheibe" to intArrayOf(cx - 15, cy - 15, cx + 105, cy + 105),
            "Arm" to intArrayOf(360, 130, 600, 370),
            "Quadrate" to intArrayOf(150, 270, 480, 330),
        )
    }

    /** Höchster Speicher (RSS) des Prozesses während [block], in MB. */
    private fun <T> peakRssMb(block: () -> T): Pair<T, Long> {
        var peak = 0L
        val running = java.util.concurrent.atomic.AtomicBoolean(true)
        val sampler = Thread {
            while (running.get()) {
                peak = max(peak, rssKb())
                Thread.sleep(100)
            }
        }.apply { start() }
        val result = try { block() } finally {
            running.set(false)
            sampler.join()
        }
        return result to max(peak, rssKb()) / 1024
    }

    private fun rssKb(): Long = File("/proc/self/status").readLines().firstOrNull { it.startsWith("VmRSS:") }
        ?.filter { it.isDigit() }?.toLongOrNull() ?: 0L

    // region Tests

    /** Tests 12–15: 25 % mit und ohne KI gegen die 120-fps-Referenz; Quellbilder bleiben unverändert. */
    @Test
    fun aiInterpolationBeatsRepeatedAndBlendedFramesAgainstTheReference() {
        val video = asset("motion_30.mp4", "vfi_motion.mp4")
        val interpolator = FrameInterpolator.shared(context)
        assertTrue("Modell lädt: ${interpolator.status.value.problem}", interpolator.ensureLoaded())
        val backend = interpolator.status.value.backend
        log("Rechenwerk: $backend")
        // Quelle 0–1,2 s bei 25 % → 4,8 s, 144 Bilder; davon 108 Zwischenbilder
        val ai = project(video, 0, 1_200_000, 0.25f, interpolate = true, name = "KI 25")
        val plain = project(video, 0, 1_200_000, 0.25f, interpolate = false, name = "Ohne KI 25")
        assertEquals(4_800_000L, ai.timeline.findClip("v")!!.durationUs)
        val before = interpolator.status.value.framesComputed
        val started = SystemClock.elapsedRealtime()
        val (aiUri, peakMb) = peakRssMb { export(ai, 640, 360, "KI 25") }
        val aiMs = SystemClock.elapsedRealtime() - started
        val computed = interpolator.status.value.framesComputed - before
        val plainStarted = SystemClock.elapsedRealtime()
        val plainUri = export(plain, 640, 360, "Ohne KI 25")
        val plainMs = SystemClock.elapsedRealtime() - plainStarted
        log("Export 4,8 s (144 Bilder): mit KI $aiMs ms ($computed Zwischenbilder, Ø ${"%.0f".format(interpolator.status.value.averageMs)} ms je Bild, höchster Speicher $peakMb MB), ohne KI $plainMs ms")
        assertEquals("ein Zwischenbild je fehlendem Bild", 108L, computed)
        assertEquals(144, frameCount(aiUri))
        assertEquals(4_800.0, durationMs(aiUri).toDouble(), 60.0)

        val ks = listOf(5, 6, 7, 61, 62, 63, 129, 130, 131)
        // Alle Kandidaten aus derselben Kette (Dekoder → GPU → Export): KI, Wiederholung, Überblenden
        // der beiden Quellbilder (aus dem Export ohne KI, dort liegen sie bei 4·i)
        val aiFrames = frames(aiUri, ks + listOf(4, 60, 128))
        val plainFrames = frames(plainUri, (ks + ks.map { it / 4 * 4 } + ks.map { it / 4 * 4 + 4 } + listOf(4, 60, 128)).distinct())
        val sums = HashMap<String, DoubleArray>()
        for (k in ks) {
            val gt = reference(k)
            val t = (k % 4) / 4f
            val a = plainFrames.getValue(k / 4 * 4)
            val b = plainFrames.getValue(k / 4 * 4 + 4)
            val mixed = blend(a, b, t)
            val candidates = mapOf("KI" to aiFrames.getValue(k), "Wiederholung" to plainFrames.getValue(k), "Überblenden" to mixed)
            for ((name, img) in candidates) {
                val whole = psnr(img, gt)
                val parts = regions(k / 120.0).values.map { r -> psnr(img, gt, r[0], r[1], r[2], r[3]) }
                val s = sums.getOrPut(name) { DoubleArray(2) }
                s[0] += whole
                s[1] += parts.average()
            }
            if (k == 62) saveComparison(gt, aiFrames.getValue(k), plainFrames.getValue(k), mixed)
            mixed.recycle()
        }
        val avg = sums.mapValues { (_, v) -> v[0] / ks.size to v[1] / ks.size }
        for ((name, v) in avg) log("PSNR $name: Bild ${"%.1f".format(v.first)} dB, bewegte Objekte ${"%.1f".format(v.second)} dB")
        val aiScore = avg.getValue("KI")
        assertTrue("KI besser als Wiederholung (Objekte)", aiScore.second > avg.getValue("Wiederholung").second + 2.0)
        assertTrue("KI besser als Überblenden (Objekte, kein Ghosting)", aiScore.second > avg.getValue("Überblenden").second + 1.0)
        assertTrue("KI besser als Wiederholung (Bild)", aiScore.first > avg.getValue("Wiederholung").first + 1.5)

        // Quellbilder (jedes vierte Ausgabebild) bleiben unverändert: gleich dem Bild ohne KI
        for (k in listOf(4, 60, 128)) {
            val p = psnr(aiFrames.getValue(k), plainFrames.getValue(k))
            log("Quellbild bei Ausgabebild $k: PSNR zur herkömmlichen Ausgabe ${"%.1f".format(p)} dB")
            assertTrue("Quellbild $k unverändert ($p dB)", p > 38.0)
        }
        // Herkömmlich: vier gleiche Bilder je Quellbild; mit KI ist jedes Bild neu
        val plainRun = frames(plainUri, listOf(60, 61, 62, 63, 64))
        val aiRun = frames(aiUri, listOf(60, 61, 62, 63, 64))
        val plainSteps = (60 until 64).map { mad(plainRun.getValue(it), plainRun.getValue(it + 1)) }
        val aiSteps = (60 until 64).map { mad(aiRun.getValue(it), aiRun.getValue(it + 1)) }
        log("Bildänderung je Ausgabebild 60–64: ohne KI $plainSteps, mit KI $aiSteps")
        assertTrue("ohne KI wiederholt sich das Bild", plainSteps.count { it < REPEAT } >= 2)
        assertTrue("mit KI ist jedes Bild neu", aiSteps.all { it > REPEAT })
        delete(aiUri)
        delete(plainUri)
    }

    /** Szenenwechsel (1,5 s): kein Mischbild zweier Szenen, sondern das zeitlich nächste Quellbild. */
    @Test
    fun sceneCutFallsBackToTheNearestSourceFrame() {
        val video = asset("motion_30.mp4", "vfi_cut.mp4")
        val interpolator = FrameInterpolator.shared(context)
        assertTrue(interpolator.ensureLoaded())
        val cutsBefore = interpolator.status.value.sceneCutFallbacks
        // Quelle 1,4–1,6 s bei 25 % → 0,8 s; Quellbild 44 (1,467 s) | 45 (1,5 s, neue Szene)
        val p = project(video, 1_400_000, 1_600_000, 0.25f, interpolate = true, name = "Schnitt")
        val uri = export(p, 640, 360, "KI Schnitt")
        val plainUri = export(project(video, 1_400_000, 1_600_000, 0.25f, interpolate = false, name = "Schnitt ohne KI"), 640, 360, "Schnitt ohne KI")
        val out = frames(uri, listOf(9, 10, 11))
        // Ohne KI: Ausgabebild 8 = Quellbild 44 (alte Szene), 12 = Quellbild 45 (neue Szene)
        val source = frames(plainUri, listOf(8, 12))
        // Ausgabebild k ↔ Quelle 1,4 s + k/120 s; zwischen 44 und 45 liegen die Bilder 9–11
        for (k in 9..11) {
            val best = listOf(8, 12).maxOf { psnr(out.getValue(k), source.getValue(it)) }
            log("Schnitt: Ausgabebild $k nächstes Quellbild PSNR ${"%.1f".format(best)} dB")
            assertTrue("Bild $k ist ein Quellbild, kein Mischbild ($best dB)", best > 36.0)
        }
        delete(plainUri)
        assertTrue("Szenenwechsel erkannt", interpolator.status.value.sceneCutFallbacks > cutsBefore)
        delete(uri)
    }

    /** Test 13: 50 %, 20 % und 10 % – Länge, Bildzahl und keine doppelten Bilder. */
    @Test
    fun slowMotionAt50And20And10PercentProducesNewFramesAtTheRightLength() {
        val video = asset("motion_30.mp4", "vfi_speeds.mp4")
        assertTrue(FrameInterpolator.shared(context).ensureLoaded())
        for ((speed, span) in listOf(0.5f to 400_000L, 0.2f to 200_000L, 0.1f to 200_000L)) {
            val fallbacksBefore = FrameInterpolator.shared(context).status.value.sourceFallbacks
            val cutsBefore = FrameInterpolator.shared(context).status.value.sceneCutFallbacks
            val p = project(video, 200_000, 200_000 + span, speed, interpolate = true, name = "KI $speed")
            val expectedUs = Math.round(span / speed.toDouble())
            assertEquals(expectedUs.toDouble(), p.timeline.findClip("v")!!.durationUs.toDouble(), fps.frameDurationUs.toDouble())
            val started = SystemClock.elapsedRealtime()
            val uri = export(p, 320, 180, "KI ${(speed * 100).toInt()}")
            val ms = SystemClock.elapsedRealtime() - started
            val n = frameCount(uri)
            val all = frames(uri, (0 until n).toList())
            val steps = (0 until n - 1).map { mad(all.getValue(it), all.getValue(it + 1)) }
            // Wiederholung erkennen am bewegten Objekt (Scheibe), nicht am ganzen Bild: bei 20 % ändert
            // sich der langsam geschwenkte Hintergrund je Bild kaum
            val diskSteps = (0 until n - 1).map { k ->
                val t = (200_000 + (k * fps.frameDurationUs * speed).toLong()) / 1e6
                val r = regions(t).getValue("Scheibe").map { it / 2 }
                madRegion(all.getValue(k), all.getValue(k + 1), r[0], r[1], r[2], r[3])
            }
            if (speed == 0.2f) for (k in 0..2) TestMedia.saveBitmap(all.getValue(k), "vfi_20prozent_bild_$k")
            log("${(speed * 100).toInt()} %: Änderung an der Scheibe je Bild ${diskSteps.joinToString { "%.2f".format(it) }}")
            // Die ersten beiden P-Bilder nach dem Start glättet der Software-Encoder des Emulators
            // (Ratenregelung läuft an) – winzige Bewegung geht dort verloren. Sie werden deshalb am
            // gerenderten Bild selbst geprüft (unten), im Export erst ab Bild 2.
            val repeats = diskSteps.drop(2).count { it < REPEAT_OBJECT }
            log("${(speed * 100).toInt()} %: ${n} Bilder (${durationMs(uri)} ms, erwartet ${expectedUs / 1000} ms), Export $ms ms, wiederholte Bilder $repeats, Bildänderung je Bild ${steps.joinToString { "%.2f".format(it) }}")
            assertEquals((expectedUs / fps.frameDurationUs).toDouble(), n.toDouble(), 1.0)
            assertEquals("kein Szenenwechsel erkannt", cutsBefore, FrameInterpolator.shared(context).status.value.sceneCutFallbacks)
            assertEquals("jedes Bild aus der Interpolation (kein Rückfall auf den Dekoder)", fallbacksBefore, FrameInterpolator.shared(context).status.value.sourceFallbacks)
            assertEquals("keine wiederholten Bilder bei ${speed * 100} %", 0, repeats)
            all.values.forEach { it.recycle() }
            delete(uri)
            if (speed == 0.1f) firstFramesDifferBeforeEncoding(p)
        }
    }

    /** Bilder 0–3 direkt aus dem Renderer (ohne Encoder): jedes neu, keine Wiederholung. */
    private fun firstFramesDifferBeforeEncoding(project: Project) = runBlocking {
        withContext(Dispatchers.Main) {
            val engine = PreviewEditorEngine(context)
            try {
                engine.video.load(project)
                val shots = (0..3).map { k ->
                    val s = engine.video.snapshot(k * fps.frameDurationUs + 1_000, 320, 180)!!
                    Bitmap.createBitmap(s.argb, s.width, s.height, Bitmap.Config.ARGB_8888)
                }
                val steps = (0..2).map { k ->
                    val r = regions((200_000 + (k * fps.frameDurationUs * 0.1f).toLong()) / 1e6).getValue("Scheibe").map { it / 2 }
                    madRegion(shots[k], shots[k + 1], r[0], r[1], r[2], r[3])
                }
                log("10 % ohne Encoder: Änderung an der Scheibe Bild 0–3 ${steps.joinToString { "%.2f".format(it) }}")
                assertTrue("erste Bilder neu: $steps", steps.all { it > REPEAT_OBJECT })
            } finally {
                engine.release()
            }
        }
    }

    /** Test 11: Bild und Ton bleiben synchron (Blitz + Piep) bei 50 %, 200 % und 50 % mit KI. */
    @Test
    fun exportKeepsPictureAndSoundInSyncAtEverySpeed() {
        val sync = asset("sync_30.mp4", "vfi_sync.mp4")
        for ((speed, ai) in listOf(0.5f to false, 2f to false, 0.5f to true, 0.1f to false)) {
            var n = 0
            var t = TimelineOps.appendAsset(Timeline.default(), sync) { "s${n++}" }
            val ids = t.tracks.flatMap { it.clips }.map { it.id }.toSet()
            t = SpeedEdits.setSpeed(t, ids, speed, fps, preservePitch = true, interpolate = ai)!!
            val p = Project("sync", "Sync", 0, 0, ProjectSettings(frameRate = fps), t, listOf(sync))
            val uri = export(p, 320, 180, "Sync ${(speed * 100).toInt()}${if (ai) " KI" else ""}")
            // Blitz: Bilder mit mittlerer Helligkeit > 128
            val expectedUs = Math.round(500_000 / speed.toDouble())
            val count = frameCount(uri)
            val center = (expectedUs / fps.frameDurationUs).toInt()
            val window = (max(0, center - 20) until min(count, center + 20))
            val r = MediaMetadataRetriever()
            r.setDataSource(context, Uri.parse(uri))
            val batch = r.getFramesAtIndex(window.first, window.count())
            r.release()
            val bright = batch.withIndex().filter { (_, b) -> brightness(b) > 128 }.map { it.index + window.first }
            batch.forEach { it.recycle() }
            assertTrue("Blitz gefunden", bright.isNotEmpty())
            val firstFlashUs = bright.first() * fps.frameDurationUs
            val audio = decodeAudio(uri)
            val beepUs = onsetUs(audio.first, audio.second)
            log("${(speed * 100).toInt()} %${if (ai) " KI" else ""}: Blitz bei ${firstFlashUs / 1000} ms, Piep bei ${beepUs / 1000} ms, erwartet ${expectedUs / 1000} ms; Länge ${durationMs(uri)} ms")
            assertEquals("Blitz an der richtigen Stelle", expectedUs.toDouble(), firstFlashUs.toDouble(), fps.frameDurationUs * 1.5 / speed.coerceAtMost(1f))
            assertEquals("Piep an der richtigen Stelle", expectedUs.toDouble(), beepUs.toDouble(), 45_000.0 / speed.coerceAtMost(1f))
            delete(uri)
        }
    }

    /** Tests 16–17: längerer Clip mit KI – Laufzeit und Speicher (Emulator, nicht S23 Ultra). */
    @Test
    fun longerClipWithInterpolationExportsWithinMemory() {
        val video = asset("clip.mp4", "vfi_long.mp4") // 3 s, 25 fps, 640×360
        assertTrue(FrameInterpolator.shared(context).ensureLoaded())
        // Ganzer Clip (3,02 s) bei 25 % → 12,1 s, 363 Bilder
        val ai = project(video, 0, video.durationUs, 0.25f, interpolate = true, name = "Lang KI")
        val plain = project(video, 0, video.durationUs, 0.25f, interpolate = false, name = "Lang")
        val rssBefore = rssKb() / 1024
        val started = SystemClock.elapsedRealtime()
        val (aiUri, peak) = peakRssMb { export(ai, 640, 360, "Lang KI") }
        val aiMs = SystemClock.elapsedRealtime() - started
        val plainStarted = SystemClock.elapsedRealtime()
        val (plainUri, plainPeak) = peakRssMb { export(plain, 640, 360, "Lang") }
        val plainMs = SystemClock.elapsedRealtime() - plainStarted
        val status = FrameInterpolator.shared(context).status.value
        log("12-s-Export: mit KI $aiMs ms (Speicher vorher $rssBefore MB, höchstens $peak MB), ohne KI $plainMs ms (höchstens $plainPeak MB); ${status.backend}, Ø ${"%.0f".format(status.averageMs)} ms je Zwischenbild")
        assertEquals(ai.timeline.findClip("v")!!.durationUs / 1000.0, durationMs(aiUri).toDouble(), 80.0)
        assertTrue("Speicherzuwachs begrenzt ($rssBefore → $peak MB)", peak - rssBefore < 900)
        delete(aiUri)
        delete(plainUri)
    }

    /** Vorschau: Hintergrund füllt den Zwischenspeicher, Standbild zeigt das KI-Zwischenbild. */
    @Test
    fun previewComputesAndCachesInterpolatedFrames() = runBlocking {
        val video = asset("motion_30.mp4", "vfi_preview.mp4")
        val p = project(video, 500_000, 700_000, 0.25f, interpolate = true, name = "Vorschau")
        val off = project(video, 500_000, 700_000, 0.25f, interpolate = false, name = "Vorschau aus")
        withContext(Dispatchers.Main) {
            val engine = PreviewEditorEngine(context)
            try {
                engine.video.load(p)
                val started = SystemClock.elapsedRealtime()
                while (SystemClock.elapsedRealtime() - started < 180_000) {
                    if ((engine.interpolation.status.value.previewProgress["v"] ?: 0f) >= 1f) break
                    delay(250)
                }
                val progress = engine.interpolation.status.value.previewProgress["v"] ?: 0f
                log("Vorschau-Zwischenbilder fertig nach ${SystemClock.elapsedRealtime() - started} ms (Fortschritt $progress)")
                assertEquals(1f, progress, 0.001f)
                val cache = File(context.cacheDir, "interpolation")
                val files = cache.walkTopDown().count { it.name.endsWith(".jpg") }
                assertTrue("Zwischenspeicher gefüllt ($files Bilder)", files >= 24)
                // Ausgabebild 2 ↔ Quelle 0,5 s + 2/120 s = Referenz 62
                val shown = engine.video.snapshot(2 * fps.frameDurationUs + 1_000, 640, 360)!!
                engine.video.load(off)
                val plain = engine.video.snapshot(2 * fps.frameDurationUs + 1_000, 640, 360)!!
                val gt = reference(62)
                val a = Bitmap.createBitmap(shown.argb, shown.width, shown.height, Bitmap.Config.ARGB_8888)
                val b = Bitmap.createBitmap(plain.argb, plain.width, plain.height, Bitmap.Config.ARGB_8888)
                val r = regions(62 / 120.0).getValue("Scheibe")
                val pa = psnr(a, gt, r[0], r[1], r[2], r[3])
                val pb = psnr(b, gt, r[0], r[1], r[2], r[3])
                log("Vorschau-Standbild Scheibe: mit KI ${"%.1f".format(pa)} dB, ohne ${"%.1f".format(pb)} dB")
                TestMedia.saveBitmap(a, "vfi_vorschau_ki")
                assertTrue("Vorschau zeigt das Zwischenbild", pa > pb + 1.5)
            } finally {
                engine.release()
            }
        }
    }

    // endregion

    // region Hilfen

    private fun saveComparison(gt: Bitmap, ai: Bitmap, plain: Bitmap, mixed: Bitmap) {
        val out = Bitmap.createBitmap(gt.width * 2, gt.height * 2 + 60, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(Color.BLACK)
        val paint = Paint().apply { color = Color.WHITE; textSize = 26f; isAntiAlias = true }
        for ((i, pair) in listOf("Referenz (120 fps)" to gt, "KI-Interpolation (RIFE)" to ai, "Wiederholung (ohne KI)" to plain, "Überblenden" to mixed).withIndex()) {
            val x = (i % 2) * gt.width.toFloat()
            val y = (i / 2) * (gt.height + 30).toFloat()
            c.drawBitmap(pair.second, x, y + 30, null)
            c.drawText(pair.first, x + 8, y + 24, paint)
        }
        TestMedia.saveBitmap(out, "vfi_vergleich_25prozent")
        out.recycle()
    }

    private fun brightness(b: Bitmap): Double {
        val p = pixels(b)
        var sum = 0L
        for (i in p.indices step 5) sum += ((p[i] shr 16) and 0xFF) + ((p[i] shr 8) and 0xFF) + (p[i] and 0xFF)
        return sum / (p.size / 5.0 * 3)
    }

    /** Ton der Datei als Mono-Float und Abtastrate. */
    private fun decodeAudio(uri: String): Pair<FloatArray, Int> {
        val extractor = MediaExtractor()
        extractor.setDataSource(context, Uri.parse(uri), null)
        val index = (0 until extractor.trackCount).first { extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)!!.startsWith("audio/") }
        extractor.selectTrack(index)
        val format = extractor.getTrackFormat(index)
        val rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        val channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        val codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
        codec.configure(format, null, null, 0)
        codec.start()
        val out = ArrayList<Float>(rate * 8)
        val info = MediaCodec.BufferInfo()
        var inputDone = false
        while (true) {
            if (!inputDone) {
                val i = codec.dequeueInputBuffer(5_000)
                if (i >= 0) {
                    val n = extractor.readSampleData(codec.getInputBuffer(i)!!, 0)
                    if (n < 0) {
                        codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        codec.queueInputBuffer(i, 0, n, extractor.sampleTime, 0)
                        extractor.advance()
                    }
                }
            }
            val o = codec.dequeueOutputBuffer(info, 5_000)
            if (o >= 0) {
                val buffer = codec.getOutputBuffer(o)!!.order(java.nio.ByteOrder.LITTLE_ENDIAN)
                buffer.position(info.offset)
                val shorts = buffer.asShortBuffer()
                var k = 0
                while (k + channels <= info.size / 2) {
                    var s = 0f
                    for (c in 0 until channels) s += shorts.get(k + c) / 32768f
                    out += s / channels
                    k += channels
                }
                codec.releaseOutputBuffer(o, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
            }
        }
        codec.stop()
        codec.release()
        extractor.release()
        return out.toFloatArray() to rate
    }

    /** Einsatz des ersten 1-kHz-Tons (Energie in 5-ms-Fenstern über der Schwelle), in µs. */
    private fun onsetUs(x: FloatArray, rate: Int): Long {
        val win = rate / 200
        var i = 0
        while (i + win < x.size) {
            val c = 2 * cos(2 * PI * 1000.0 / rate)
            var s1 = 0.0
            var s2 = 0.0
            for (j in i until i + win) {
                val s = x[j] + c * s1 - s2
                s2 = s1
                s1 = s
            }
            val level = sqrt((s1 * s1 + s2 * s2 - c * s1 * s2).coerceAtLeast(0.0)) / win * 2
            if (level > 0.08) return i * 1_000_000L / rate
            i += win / 2
        }
        throw AssertionError("kein Piep gefunden")
    }

    private fun delete(uri: String) = runCatching { context.contentResolver.delete(Uri.parse(uri), null, null) }

    private companion object {
        /** Mittlere Bildänderung darunter: dasselbe Bild noch einmal (nur Kodierrauschen, gemessen 0,001–0,04). */
        const val REPEAT = 0.1

        /** Dasselbe am bewegten Objekt: dort ändert sich jedes neue Bild deutlich. */
        const val REPEAT_OBJECT = 0.3
    }


    /**
     * Fehler aus 1.9.0: Endete der Thread, auf dem die KI-Interpolation zuerst lief (z. B. der
     * Hintergrund-Thread eines geschlossenen Editors), beendete sich OpenMP; auf dem nächsten
     * Thread brach die Neuinitialisierung die App ab (SIGABRT). Jetzt mehrere kurzlebige Threads
     * nacheinander, mit niedriger Priorität wie der Hintergrund-Thread.
     */
    @Test
    fun interpolationWorksFromThreadsThatComeAndGo() {
        val interpolator = FrameInterpolator.shared(context)
        assertTrue(interpolator.ensureLoaded())
        val w = 96
        val h = 64
        fun frame(shift: Int): java.nio.ByteBuffer = java.nio.ByteBuffer.allocateDirect(w * h * 4).also { b ->
            for (y in 0 until h) for (x in 0 until w) {
                val v = (((x + shift) / 8 + y / 8) % 2) * 200 + 20
                b.put(v.toByte()); b.put((255 - v).toByte()); b.put((v / 2).toByte()); b.put(-1)
            }
            b.rewind()
        }
        repeat(4) { round ->
            var ok = false
            val thread = Thread({
                android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND)
                ok = interpolator.interpolate(frame(0), frame(4), w, h, 0.5f, java.nio.ByteBuffer.allocateDirect(w * h * 4))
            }, "KI-Test-$round")
            thread.start()
            thread.join(60_000)
            log("Thread ${thread.name} beendet: $ok")
            assertTrue("Zwischenbild auf Thread ${thread.name}", ok)
        }
    }


    // endregion
}

/** Zugriff auf die Test-Assets (androidTest/assets). */
private object InstrumentationAssets {
    fun open(path: String) = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().context.assets.open(path)
}
