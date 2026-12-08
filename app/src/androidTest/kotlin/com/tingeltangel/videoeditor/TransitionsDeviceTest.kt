package com.tingeltangel.videoeditor

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tingeltangel.videoeditor.core.model.Clip
import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.ProjectSettings
import com.tingeltangel.videoeditor.core.model.Timeline
import com.tingeltangel.videoeditor.core.model.TimelineOps
import com.tingeltangel.videoeditor.core.model.Transition
import com.tingeltangel.videoeditor.core.model.TransitionType
import com.tingeltangel.videoeditor.engine.android.AndroidMediaProbe
import com.tingeltangel.videoeditor.engine.android.PreviewEditorEngine
import com.tingeltangel.videoeditor.engine.api.ProbeResult
import com.tingeltangel.videoeditor.engine.api.video.VideoSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Übergänge auf der GPU, Bild für Bild offline gerechnet (derselbe Weg wie der spätere Export):
 * jede Übergangsart an bekannten Farben gemessen, über mehrere Spuren, mit echten Videos und
 * Handles, und wiederholbar (zweimal gerechnet = identisch).
 */
@RunWith(AndroidJUnit4::class)
class TransitionsDeviceTest {

    private val context = TestMedia.targetContext
    private val probe = AndroidMediaProbe(context)
    private val w = 320
    private val h = 180

    private fun log(line: String) = Log.i("DeviceTest", "Übergang: $line")

    private fun image(name: String, pixel: (Int, Int) -> Int): MediaAsset {
        val pixels = IntArray(640 * 360) { pixel(it % 640, it / 640) }
        val bitmap = Bitmap.createBitmap(pixels, 640, 360, Bitmap.Config.ARGB_8888)
        val file = File(File(context.cacheDir, "test-media").apply { mkdirs() }, name)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return runBlocking { (probe.probe(Uri.fromFile(file).toString()) as? ProbeResult.Success)?.asset } ?: throw AssertionError("Probe $name")
    }

    private val red by lazy { image("t_red.png") { _, _ -> Color.RED } }
    private val blue by lazy { image("t_blue.png") { _, _ -> Color.BLUE } }
    private val green by lazy { image("t_green.png") { _, _ -> Color.GREEN } }
    private val checker by lazy { image("t_checker.png") { x, y -> if ((x / 8 + y / 8) % 2 == 0) Color.WHITE else Color.BLACK } }

    private fun clip(id: String, asset: MediaAsset, start: Long, duration: Long, sourceIn: Long = 0, transitionIn: Transition? = null, transitionOut: Transition? = null) =
        Clip(id, asset.id, asset.name, asset.type, start, duration, sourceIn, transitionIn = transitionIn, transitionOut = transitionOut)

    private fun project(v1: List<Clip>, v2: List<Clip> = emptyList(), assets: List<MediaAsset>): Project {
        var t = TimelineOps.updateTrack(Timeline.default(), "V1") { it.copy(clips = v1) }
        t = TimelineOps.updateTrack(t, "V2") { it.copy(clips = v2) }
        return Project("p", "Übergänge", 0, 0, ProjectSettings(), t, assets)
    }

    /** V1: Rot [0, 2 s), Blau [2 s, 4 s) mit Übergang am Schnitt. */
    private fun cut(type: TransitionType, durationUs: Long = 1_000_000, params: Map<String, Float> = emptyMap()) = project(
        listOf(clip("a", red, 0, 2_000_000), clip("b", blue, 2_000_000, 2_000_000, transitionIn = Transition(type, durationUs, type.defaults + params))),
        assets = listOf(red, blue),
    )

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
    private fun px(s: VideoSnapshot, x: Int, y: Int) = s.argb[y * s.width + x]
    private fun rgb(p: Int) = "(${ch(p, 0)}, ${ch(p, 1)}, ${ch(p, 2)})"

    private fun near(what: String, p: Int, r: Int, g: Int, b: Int, tol: Int = 4) =
        assertTrue("$what: erwartet ($r, $g, $b), war ${rgb(p)}", abs(ch(p, 0) - r) <= tol && abs(ch(p, 1) - g) <= tol && abs(ch(p, 2) - b) <= tol)

    @Test
    fun everyTransitionTypeRendersAsSpecified(): Unit = runBlocking {
        withEngine { e ->
            val cx = w / 2
            val cy = h / 2
            // Cross Dissolve: Rot → Blau linear über 1 s, mittig auf dem Schnitt bei 2 s
            val dissolve = cut(TransitionType.CROSS_DISSOLVE)
            for ((t, p) in listOf(1_600_000L to 0.1f, 2_000_000L to 0.5f, 2_400_000L to 0.9f)) {
                val f = e.frame(dissolve, t)
                near("Cross Dissolve bei $t", px(f, cx, cy), ((1 - p) * 255).toInt(), 0, (p * 255).toInt(), 3)
            }
            near("vor dem Übergang", px(e.frame(dissolve, 1_400_000), cx, cy), 255, 0, 0, 0)
            log("Cross Dissolve: 1,6 s ${rgb(px(e.frame(dissolve, 1_600_000), cx, cy))}, 2,0 s ${rgb(px(e.frame(dissolve, 2_000_000), cx, cy))}, 2,4 s ${rgb(px(e.frame(dissolve, 2_400_000), cx, cy))}")

            val black = cut(TransitionType.DIP_TO_BLACK)
            near("Dip to Black Mitte", px(e.frame(black, 2_000_000), cx, cy), 0, 0, 0)
            near("Dip to Black 25 %", px(e.frame(black, 1_750_000), cx, cy), 128, 0, 0)
            near("Dip to White Mitte", px(e.frame(cut(TransitionType.DIP_TO_WHITE), 2_000_000), cx, cy), 255, 255, 255)

            val wipe = e.frame(cut(TransitionType.WIPE, params = mapOf("softness" to 0f, "angle" to 0f)), 2_000_000)
            near("Wipe →: links schon Blau", px(wipe, w / 4, cy), 0, 0, 255, 0)
            near("Wipe →: rechts noch Rot", px(wipe, 3 * w / 4, cy), 255, 0, 0, 0)
            val wipeUp = e.frame(cut(TransitionType.WIPE, params = mapOf("softness" to 0f, "angle" to 90f)), 2_000_000)
            near("Wipe ↑: unten Blau", px(wipeUp, cx, 3 * h / 4), 0, 0, 255, 0)
            near("Wipe ↑: oben Rot", px(wipeUp, cx, h / 4), 255, 0, 0, 0)

            val slide = e.frame(cut(TransitionType.SLIDE, params = mapOf("angle" to 0f)), 2_250_000) // 75 %
            near("Slide: Blau bis 75 % der Breite", px(slide, (w * 0.7).toInt(), cy), 0, 0, 255, 0)
            near("Slide: Rest Rot", px(slide, (w * 0.8).toInt(), cy), 255, 0, 0, 0)

            val zoom = e.frame(cut(TransitionType.ZOOM), 2_000_000)
            near("Zoom Mitte: beide halb", px(zoom, cx, cy), 128, 0, 128, 3)
            near("Zoom Ecke: B noch klein, nur A", px(zoom, 2, 2), 128, 0, 0, 3)
            log("Zoom bei 50 %: Mitte ${rgb(px(zoom, cx, cy))}, Ecke ${rgb(px(zoom, 2, 2))}")

            // Blur: Schachbrett wird zur Mitte hin unscharf
            val blurProject = project(
                listOf(clip("a", checker, 0, 2_000_000), clip("b", blue, 2_000_000, 2_000_000, transitionIn = Transition(TransitionType.BLUR))),
                assets = listOf(checker, blue),
            )
            fun contrast(f: VideoSnapshot): Double {
                val v = (0 until 4000).map { i -> ch(f.argb[(i * 97) % f.argb.size], 1).toDouble() }
                val m = v.average()
                return sqrt(v.sumOf { (it - m) * (it - m) } / v.size)
            }
            val sharp = contrast(e.frame(blurProject, 1_400_000, 640, 360))
            val early = contrast(e.frame(blurProject, 1_600_000, 640, 360))
            val strong = contrast(e.frame(blurProject, 1_850_000, 640, 360))
            log("Blur: Kontrast des Schachbretts vorher ${"%.0f".format(sharp)}, 10 % ${"%.0f".format(early)}, 35 % ${"%.0f".format(strong)}")
            assertTrue("Blur wird stärker", sharp > early && early > strong && strong < sharp * 0.5)

            // Fade In am Anfang, Fade Out am Ende
            val fades = project(
                listOf(clip("a", red, 0, 2_000_000, transitionIn = Transition(TransitionType.FADE_IN)), clip("b", blue, 3_000_000, 2_000_000, transitionOut = Transition(TransitionType.FADE_OUT))),
                assets = listOf(red, blue),
            )
            near("Fade In 50 %", px(e.frame(fades, 500_000), cx, cy), 128, 0, 0)
            near("Fade In 0 %", px(e.frame(fades, 0), cx, cy), 0, 0, 0)
            near("Fade Out 50 %", px(e.frame(fades, 4_500_000), cx, cy), 0, 0, 128)
        }
    }

    @Test
    fun transitionsBlendAcrossVideoTracks(): Unit = runBlocking {
        withEngine { e ->
            // V1 Grün über die ganze Zeit, V2 Rot mit Einblendung (1 s) und Wipe-Ausblendung (1 s)
            val p = project(
                listOf(clip("g", green, 0, 5_000_000)),
                listOf(
                    clip(
                        "r", red, 1_000_000, 3_000_000,
                        transitionIn = Transition(TransitionType.CROSS_DISSOLVE),
                        transitionOut = Transition(TransitionType.WIPE, params = TransitionType.WIPE.defaults + ("softness" to 0f)),
                    ),
                ),
                assets = listOf(red, green),
            )
            val inMid = e.frame(p, 1_500_000)
            near("Spur V2 blendet über V1 ein", px(inMid, w / 2, h / 2), 128, 128, 0)
            val full = e.frame(p, 2_500_000)
            near("V2 voll", px(full, w / 2, h / 2), 255, 0, 0, 0)
            val outMid = e.frame(p, 3_500_000)
            near("Wipe gibt V1 links frei", px(outMid, w / 4, h / 2), 0, 255, 0, 0)
            near("rechts noch V2", px(outMid, 3 * w / 4, h / 2), 255, 0, 0, 0)
            log("Über Spuren: Einblendung ${rgb(px(inMid, w / 2, h / 2))}, Wipe links ${rgb(px(outMid, w / 4, h / 2))} rechts ${rgb(px(outMid, 3 * w / 4, h / 2))}")
        }
    }

    @Test
    fun offlineRenderingIsFrameExactAndRepeatable(): Unit = runBlocking {
        withEngine { e ->
            // Alle Bilder eines Übergangs (30 fps) zweimal rechnen – wie ein Export
            val p = cut(TransitionType.CROSS_DISSOLVE, 1_000_000)
            val frames = (45..75).map { i -> i * 1_000_000L / 30 }
            val first = frames.map { t -> e.frame(p, t).argb[(h / 2) * w + w / 2] }
            val second = frames.map { t -> e.frame(p, t).argb[(h / 2) * w + w / 2] }
            assertTrue("wiederholbar", first == second)
            val reds = first.map { ch(it, 0) }
            log("Export-Bildfolge 1,5…2,5 s: Rot ${reds.joinToString(" ")}")
            assertTrue("gleichmäßig fallend", reds.zipWithNext().all { (a, b) -> b <= a } && reds.first() == 255 && reds.last() == 0)

            // Echtes Video mit Handles: A läuft über sein Ende, B beginnt vor seinem Anfang
            val video = runBlocking { (probe.probe(TestMedia.copy("clip.mp4").toString()) as? ProbeResult.Success)!!.asset }
            val handles = project(
                listOf(
                    clip("va", video, 0, 2_000_000, 0),
                    clip("vb", video, 2_000_000, 1_000_000, 500_000, transitionIn = Transition(TransitionType.CROSS_DISSOLVE)),
                ),
                assets = listOf(video),
            )
            val mixed = e.frame(handles, 2_240_000, 640, 360)
            // Referenzen: dieselben Quellbilder einzeln (A bei Quelle 2,24 s, B bei Quelle 0,74 s)
            val aAlone = e.frame(project(listOf(clip("x", video, 0, 1_000_000, 2_240_000)), assets = listOf(video)), 0, 640, 360)
            val bAlone = e.frame(project(listOf(clip("y", video, 0, 1_000_000, 740_000)), assets = listOf(video)), 0, 640, 360)
            val pr = 0.74f
            var sum = 0.0
            for (i in mixed.argb.indices step 7) for (c in 0..2) {
                val expected = ch(aAlone.argb[i], c) * (1 - pr) + ch(bAlone.argb[i], c) * pr
                sum += abs(ch(mixed.argb[i], c) - expected)
            }
            val mean = sum / ((mixed.argb.size / 7 + 1) * 3)
            log("Video-Übergang mit Handles bei 2,24 s: Abweichung zur Mischung der Quellbilder ${"%.2f".format(mean)}")
            assertTrue("Handles richtig ($mean)", mean < 3)
        }
    }
}
