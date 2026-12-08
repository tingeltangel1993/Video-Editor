package com.tingeltangel.videoeditor

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tingeltangel.videoeditor.core.model.AnimProperty
import com.tingeltangel.videoeditor.core.model.AnimTarget
import com.tingeltangel.videoeditor.core.model.Clip
import com.tingeltangel.videoeditor.core.model.ClipLook
import com.tingeltangel.videoeditor.core.model.ClipTransform
import com.tingeltangel.videoeditor.core.model.Easing
import com.tingeltangel.videoeditor.core.model.Keyframe
import com.tingeltangel.videoeditor.core.model.MasterBus
import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.ProjectSettings
import com.tingeltangel.videoeditor.core.model.Timeline
import com.tingeltangel.videoeditor.core.model.TimelineOps
import com.tingeltangel.videoeditor.core.model.VideoEffect
import com.tingeltangel.videoeditor.core.model.VideoEffectType
import com.tingeltangel.videoeditor.core.model.envelopeDbAt
import com.tingeltangel.videoeditor.core.model.lookAtTimeline
import com.tingeltangel.videoeditor.engine.android.AndroidMediaProbe
import com.tingeltangel.videoeditor.engine.android.AudioConformer
import com.tingeltangel.videoeditor.engine.android.PreviewEditorEngine
import com.tingeltangel.videoeditor.engine.api.ProbeResult
import com.tingeltangel.videoeditor.engine.api.video.VideoSnapshot
import kotlinx.coroutines.Dispatchers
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
import kotlin.math.sqrt

/**
 * Keyframe-Animationen auf dem Gerät: jedes Bild offline auf der GPU gerechnet (derselbe Weg wie
 * Vorschau und Export) und gegen die Auswertung des Modells gemessen – Skalierung an einem echten
 * Video, Position, Rotation, Transparenz und Effektintensität an Testbildern, Lautstärke im
 * Offline-Mix der Audio-Engine.
 */
@RunWith(AndroidJUnit4::class)
class KeyframesDeviceTest {

    private val context = TestMedia.targetContext
    private val probe = AndroidMediaProbe(context)
    private val w = 320
    private val h = 180
    private val rate = AudioConformer.MIX_SAMPLE_RATE

    private fun log(line: String) = Log.i("DeviceTest", "Keyframes: $line")

    private fun image(name: String, pixel: (Int, Int) -> Int): MediaAsset {
        val pixels = IntArray(640 * 360) { pixel(it % 640, it / 640) }
        val bitmap = Bitmap.createBitmap(pixels, 640, 360, Bitmap.Config.ARGB_8888)
        val file = File(File(context.cacheDir, "test-media").apply { mkdirs() }, name)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return runBlocking { (probe.probe(Uri.fromFile(file).toString()) as? ProbeResult.Success)?.asset } ?: throw AssertionError("Probe $name")
    }

    private fun asset(file: String): MediaAsset = runBlocking {
        (probe.probe(TestMedia.copy(file).toString()) as? ProbeResult.Success)?.asset ?: throw AssertionError("Probe $file")
    }

    private val red by lazy { image("k_red.png") { _, _ -> Color.RED } }
    private val checker by lazy { image("k_checker.png") { x, y -> if ((x / 8 + y / 8) % 2 == 0) Color.WHITE else Color.BLACK } }

    private fun keys(vararg k: Pair<AnimTarget, List<Keyframe>>) = k.associate { (t, list) -> t.key to list }

    private fun project(clip: Clip, vararg assets: MediaAsset, track: String = "V1"): Project {
        val t = TimelineOps.updateTrack(Timeline.default().copy(master = MasterBus(effects = emptyList())), track) { it.copy(clips = listOf(clip)) }
        return Project("p", "Keyframes", 0, 0, ProjectSettings(), t, assets.toList())
    }

    private suspend fun <T> withEngine(block: suspend (PreviewEditorEngine) -> T): T = withContext(Dispatchers.Main) {
        val engine = PreviewEditorEngine(context)
        try {
            block(engine)
        } finally {
            engine.release()
        }
    }

    private suspend fun PreviewEditorEngine.frame(p: Project, t: Long, width: Int = w, height: Int = h): VideoSnapshot {
        video.load(p)
        return video.snapshot(t, width, height) ?: throw AssertionError("kein Bild")
    }

    private fun ch(p: Int, c: Int) = (p shr (16 - 8 * c)) and 0xFF
    private fun luma(p: Int) = (ch(p, 0) * 3 + ch(p, 1) * 6 + ch(p, 2)) / 10
    private fun isRed(p: Int) = ch(p, 0) > 128 && ch(p, 1) < 70 && ch(p, 2) < 70

    /** Begrenzungsrechteck der Pixel, die [inside] erfüllen: links, oben, rechts, unten (inklusive). */
    private fun bounds(s: VideoSnapshot, inside: (Int) -> Boolean): IntArray {
        var l = s.width
        var t = s.height
        var r = -1
        var b = -1
        for (y in 0 until s.height) for (x in 0 until s.width) {
            if (inside(s.argb[y * s.width + x])) {
                if (x < l) l = x
                if (x > r) r = x
                if (y < t) t = y
                if (y > b) b = y
            }
        }
        return intArrayOf(l, t, r, b)
    }

    @Test
    fun videoStartsSmallAndGrowsDuringPlayback(): Unit = runBlocking {
        withEngine { e ->
            // Echtes Video (Farbbalken, nirgends schwarz): 30 % → 100 % mit Ease In/Out bis 2,5 s
            val video = asset("clip.mp4")
            val clip = Clip(
                "v", video.id, video.name, video.type, 0, 3_000_000,
                keyframes = keys(AnimTarget.SCALE to listOf(Keyframe(0, 0.3f, easing = Easing.EASE_IN_OUT), Keyframe(2_500_000, 1f))),
            )
            val p = project(clip, video)
            val times = (0..11).map { it * 250_000L } // bis 2,75 s (Clip endet bei 3 s)
            val widths = mutableListOf<Int>()
            val sequence = mutableListOf<Int>()
            for (t in times) {
                val f = e.frame(p, t)
                val box = bounds(f) { luma(it) > 24 }
                val width = box[2] - box[0] + 1
                val height = box[3] - box[1] + 1
                val scale = clip.lookAtTimeline(t).transform.scale
                assertTrue("Breite bei $t: erwartet ${scale * w}, gemessen $width", abs(width - scale * w) <= 3f)
                assertTrue("Höhe bei $t: erwartet ${scale * h}, gemessen $height", abs(height - scale * h) <= 3f)
                assertTrue("mittig bei $t", abs((box[0] + box[2]) / 2f - w / 2f) <= 2f && abs((box[1] + box[3]) / 2f - h / 2f) <= 2f)
                widths += width
                sequence += f.argb.contentHashCode()
            }
            log("Video wächst (Ease In/Out): Breite in px alle 0,25 s ${widths.joinToString(" ")} (Ziel ${times.joinToString(" ") { "%.0f".format(clip.lookAtTimeline(it).transform.scale * w) }})")
            assertTrue("wird stetig größer", widths.zipWithNext().all { (a, b) -> b >= a - 1 })
            assertEquals("klein am Anfang", 96f, widths.first().toFloat(), 3f)
            assertEquals("voll am Ende", w.toFloat(), widths.last().toFloat(), 1f)
            // Ease In/Out: im ersten Zehntel kaum Bewegung, in der Mitte am schnellsten
            assertTrue("sanfter Start", widths[1] - widths[0] < widths[5] - widths[4])
            // Export: dieselbe Bildfolge noch einmal gerechnet ist identisch
            val again = times.map { t -> e.frame(p, t).argb.contentHashCode() }
            assertEquals("wiederholbar", sequence, again)
        }
    }

    @Test
    fun positionRotationOpacityAndEffectIntensityAnimate(): Unit = runBlocking {
        withEngine { e ->
            val cy = h / 2
            // Position: ein Viertel so groß, von links (−30 %) nach rechts (+30 %), linear über 2 s
            val moving = Clip(
                "r", red.id, red.name, red.type, 0, 3_000_000,
                look = ClipLook(transform = ClipTransform(scale = 0.25f)),
                keyframes = keys(AnimTarget.POSITION to listOf(Keyframe(0, -0.3f, 0.1f), Keyframe(2_000_000, 0.3f, -0.1f))),
            )
            val centers = listOf(0L, 1_000_000L, 2_000_000L).map { t ->
                val b = bounds(e.frame(project(moving, red), t), ::isRed)
                (b[0] + b[2]) / 2f to (b[1] + b[3]) / 2f
            }
            log("Position: Mitte bei 0 / 1 / 2 s ${centers.joinToString(" ") { "(%.0f, %.0f)".format(it.first, it.second) }}")
            assertEquals(w / 2f - 0.3f * w, centers[0].first, 2f)
            assertEquals(w / 2f, centers[1].first, 2f)
            assertEquals(w / 2f + 0.3f * w, centers[2].first, 2f)
            // y: +10 % = im GL-Koordinatensystem nach oben → im Bild weiter oben
            assertEquals(h / 2f - 0.1f * h, centers[0].second, 2f)
            assertEquals(h / 2f + 0.1f * h, centers[2].second, 2f)

            // Rotation: halbe Größe (160 × 90), 0° → 90° in 2 s
            val turning = Clip(
                "r", red.id, red.name, red.type, 0, 3_000_000,
                look = ClipLook(transform = ClipTransform(scale = 0.5f)),
                keyframes = keys(AnimTarget.ROTATION to listOf(Keyframe(0, 0f), Keyframe(2_000_000, 90f))),
            )
            val boxes = listOf(0L, 1_000_000L, 2_000_000L).map { t -> bounds(e.frame(project(turning, red), t), ::isRed).let { b -> (b[2] - b[0] + 1) to (b[3] - b[1] + 1) } }
            log("Rotation: Begrenzung bei 0° / 45° / 90°: ${boxes.joinToString(" ") { "${it.first}×${it.second}" }}")
            assertEquals(160f, boxes[0].first.toFloat(), 2f)
            assertEquals(90f, boxes[0].second.toFloat(), 2f)
            assertEquals((160 + 90) * cos(PI / 4).toFloat(), boxes[1].first.toFloat(), 3f)
            assertEquals(90f, boxes[2].first.toFloat(), 2f)
            assertEquals(160f, boxes[2].second.toFloat(), 2f)

            // Transparenz: 0 → 100 % mit Ease In (kubisch) in 2 s über Schwarz
            val fading = Clip(
                "r", red.id, red.name, red.type, 0, 3_000_000,
                keyframes = keys(AnimTarget.OPACITY to listOf(Keyframe(0, 0f, easing = Easing.EASE_IN), Keyframe(2_000_000, 1f))),
            )
            val reds = listOf(0L, 1_000_000L, 1_500_000L, 2_000_000L).map { t -> ch(e.frame(project(fading, red), t).argb[cy * w + w / 2], 0) }
            log("Transparenz (Ease In): Rot bei 0 / 1 / 1,5 / 2 s ${reds.joinToString(" ")}")
            assertEquals(0f, reds[0].toFloat(), 2f)
            assertEquals(255f * 0.125f, reds[1].toFloat(), 4f)
            assertEquals(255f * 0.421875f, reds[2].toFloat(), 4f)
            assertEquals(255f, reds[3].toFloat(), 2f)

            // Effektintensität: Gaussian Blur (Radius 20) von 0 % auf 100 % in 2 s
            val blurred = Clip(
                "c", checker.id, checker.name, checker.type, 0, 3_000_000,
                look = ClipLook(effects = listOf(VideoEffect("blur", VideoEffectType.GAUSSIAN_BLUR, params = mapOf("radius" to 20f)))),
                keyframes = keys(AnimTarget.effect("blur") to listOf(Keyframe(0, 0f), Keyframe(2_000_000, 1f))),
            )
            fun contrast(f: VideoSnapshot): Double {
                val v = (0 until 4000).map { i -> ch(f.argb[(i * 97) % f.argb.size], 1).toDouble() }
                val m = v.average()
                return sqrt(v.sumOf { (it - m) * (it - m) } / v.size)
            }
            val contrasts = listOf(0L, 500_000L, 1_000_000L, 2_000_000L).map { t -> contrast(e.frame(project(blurred, checker), t, 640, 360)) }
            log("Effektintensität Blur 0 / 25 / 50 / 100 %: Kontrast ${contrasts.joinToString(" ") { "%.0f".format(it) }}")
            assertTrue("bei 0 % scharf", contrasts[0] > 120)
            assertTrue("wird mit der Intensität unschärfer", contrasts.zipWithNext().all { (a, b) -> b < a })
            assertTrue("bei 100 % stark unscharf", contrasts[3] < contrasts[0] * 0.4)
        }
    }

    @Test
    fun musicStartsLoudAndFadesSlowly(): Unit = runBlocking {
        withEngine { e ->
            val mixer = e.mixer
            val music = asset("mix_700.mp3")
            fun clip(keys: List<Keyframe>) = Clip("m", music.id, music.name, music.type, 0, 3_500_000, keyframes = if (keys.isEmpty()) emptyMap() else mapOf(AnimProperty.VOLUME.key to keys))
            val flat = project(clip(emptyList()), music, track = "A1")
            assertEquals(1, mixer.awaitPrepared(flat))

            fun amplitude(samples: FloatArray, fromS: Double, toS: Double): Double {
                val from = (fromS * rate).toInt()
                val to = (toS * rate).toInt()
                val n = to - from
                val coeff = 2 * cos(2 * PI * 700.0 / rate)
                var s1 = 0.0
                var s2 = 0.0
                for (i in from until to) {
                    val s0 = samples[i * 2] + coeff * s1 - s2
                    s2 = s1
                    s1 = s0
                }
                return 2 * sqrt((s1 * s1 + s2 * s2 - coeff * s1 * s2).coerceAtLeast(0.0)) / n
            }
            fun db(x: Double) = if (x <= 1e-9) -180.0 else 20 * log10(x)
            val reference = mixer.renderOffline(flat, 0, 3_200_000)

            // Laut beginnen, langsam leiser: 0 dB → −30 dB, einmal linear, einmal mit Ease Out
            for (easing in listOf(Easing.LINEAR, Easing.EASE_OUT)) {
                val c = clip(listOf(Keyframe(0, 0f, easing = easing), Keyframe(3_000_000, -30f)))
                val keyed = project(c, music, track = "A1")
                val out = mixer.renderOffline(keyed, 0, 3_200_000)
                val measured = (1..14).map { i ->
                    val mid = i * 0.2
                    val ref = db(amplitude(reference, mid - 0.05, mid + 0.05))
                    val level = db(amplitude(out, mid - 0.05, mid + 0.05)) - ref
                    val expected = c.envelopeDbAt((mid * 1e6).toLong()).toDouble()
                    assertTrue("${easing.label} bei $mid s: erwartet ${"%.1f".format(expected)} dB, gemessen ${"%.1f".format(level)} dB", abs(level - expected) <= 0.6)
                    level
                }
                log("Lautstärke ${easing.label}: dB alle 0,2 s ${measured.joinToString(" ") { "%.1f".format(it) }}")
                assertTrue("wird stetig leiser", measured.zipWithNext().all { (a, b) -> b <= a + 0.3 })
                // Export: zweimal gerechnet = identisch
                assertTrue("wiederholbar", out.contentEquals(mixer.renderOffline(keyed, 0, 3_200_000)))
            }
        }
    }
}
