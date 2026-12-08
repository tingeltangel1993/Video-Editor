package com.tingeltangel.videoeditor

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.hardware.HardwareBuffer
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tingeltangel.videoeditor.core.model.BuiltInLuts
import com.tingeltangel.videoeditor.core.model.Clip
import com.tingeltangel.videoeditor.core.model.ClipLook
import com.tingeltangel.videoeditor.core.model.ClipTransform
import com.tingeltangel.videoeditor.core.model.ColorAdjustments
import com.tingeltangel.videoeditor.core.model.ColorParam
import com.tingeltangel.videoeditor.core.model.ColorWheels
import com.tingeltangel.videoeditor.core.model.CubeLut
import com.tingeltangel.videoeditor.core.model.Curve
import com.tingeltangel.videoeditor.core.model.CurvePoint
import com.tingeltangel.videoeditor.core.model.LutSelection
import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.core.model.MediaType
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.ProjectSettings
import com.tingeltangel.videoeditor.core.model.RgbCurves
import com.tingeltangel.videoeditor.core.model.Timeline
import com.tingeltangel.videoeditor.core.model.TimelineOps
import com.tingeltangel.videoeditor.core.model.VideoEffect
import com.tingeltangel.videoeditor.core.model.VideoEffectType
import com.tingeltangel.videoeditor.core.model.WheelValue
import com.tingeltangel.videoeditor.engine.android.AndroidMediaProbe
import com.tingeltangel.videoeditor.engine.android.PreviewEditorEngine
import com.tingeltangel.videoeditor.engine.api.ProbeResult
import com.tingeltangel.videoeditor.engine.api.RenderTarget
import com.tingeltangel.videoeditor.engine.api.video.ColorPipeline
import com.tingeltangel.videoeditor.engine.api.video.GradeSetup
import com.tingeltangel.videoeditor.engine.api.video.LutLibrary
import com.tingeltangel.videoeditor.engine.api.video.VideoSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * GPU-Bildverarbeitung auf dem Gerät: Jede Farbkorrektur wird auf der Grafikkarte gerechnet und
 * Pixel für Pixel mit der CPU-Referenz derselben Formeln verglichen. Effekte und Transformation
 * werden über messbare Bildeigenschaften geprüft, Video-Dekodierung über Bildgenauigkeit,
 * die Vorschau über Bildrate und Rechenzeit während der Wiedergabe.
 */
@RunWith(AndroidJUnit4::class)
class VideoEffectsDeviceTest {

    private val context = TestMedia.targetContext
    private val probe = AndroidMediaProbe(context)
    private val invert = CubeLut.generate("Invertieren", 17) { c -> for (i in 0..2) c[i] = 1f - c[i] }
    private val luts = LutLibrary { id -> if (id == "test:invert") invert else BuiltInLuts.find(id)?.make() }

    private fun log(line: String) = Log.i("DeviceTest", "Video: $line")

    private fun bitmapAsset(name: String, width: Int, height: Int, pixel: (Int, Int) -> Int): Pair<MediaAsset, IntArray> {
        val pixels = IntArray(width * height) { pixel(it % width, it / width) }
        val bitmap = Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
        val dir = File(context.cacheDir, "test-media").apply { mkdirs() }
        val file = File(dir, name)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val asset = runBlocking { (probe.probe(Uri.fromFile(file).toString()) as? ProbeResult.Success)?.asset } ?: throw AssertionError("Probe $name")
        return asset to pixels
    }

    private fun videoAsset(file: String): MediaAsset = runBlocking {
        (probe.probe(TestMedia.copy(file).toString()) as? ProbeResult.Success)?.asset ?: throw AssertionError("Probe $file")
    }

    /** Testbild: Verläufe, Graurampe, gesättigte Farbfelder. */
    private val testImage by lazy {
        bitmapAsset("look_test.png", 320, 180) { x, y ->
            when {
                y < 90 -> Color.rgb(x * 255 / 319, y * 255 / 89, (128 + 127 * kotlin.math.sin(x * 0.05)).toInt())
                x < 160 -> Color.rgb(x * 255 / 159, x * 255 / 159, x * 255 / 159)
                else -> {
                    val hsv = floatArrayOf(((x - 160) / 160f) * 360f, (y - 90) / 89f, 0.9f)
                    Color.HSVToColor(hsv)
                }
            }
        }
    }

    private fun project(vararg clips: Pair<String, Clip>, assets: List<MediaAsset>): Project {
        var t = Timeline.default()
        for ((track, clip) in clips) t = TimelineOps.updateTrack(t, track) { it.copy(clips = it.clips + clip) }
        return Project("p", "Video", 0, 0, ProjectSettings(), t, assets)
    }

    private fun clip(asset: MediaAsset, look: ClipLook = ClipLook(), id: String = "c-${asset.id}", durationUs: Long = 3_000_000) =
        Clip(id, asset.id, asset.name, asset.type, 0, durationUs, look = look)

    private suspend fun <T> withEngine(block: suspend (PreviewEditorEngine) -> T): T = withContext(Dispatchers.Main) {
        val engine = PreviewEditorEngine(context, luts)
        try {
            block(engine)
        } finally {
            engine.release()
        }
    }

    private suspend fun PreviewEditorEngine.render(p: Project, w: Int, h: Int, at: Long = 500_000): VideoSnapshot {
        video.load(p)
        return video.snapshot(at, w, h) ?: throw AssertionError("Kein Bild (GPU: ${video.stats.value})")
    }

    private fun ch(p: Int, c: Int) = (p shr (16 - 8 * c)) and 0xFF

    private fun lookOf(vararg values: Pair<ColorParam, Float>) = ClipLook(adjust = values.fold(ColorAdjustments()) { a, (k, v) -> a.with(k, v) })

    @Test
    fun gpuColorCorrectionMatchesCpuReference(): Unit = runBlocking {
        withEngine { engine ->
            val (asset, pixels) = testImage
            val cases = linkedMapOf(
                "neutral" to ClipLook(),
                "Belichtung +1" to lookOf(ColorParam.EXPOSURE to 1f),
                "Belichtung −1,5" to lookOf(ColorParam.EXPOSURE to -1.5f),
                "Helligkeit +40" to lookOf(ColorParam.BRIGHTNESS to 40f),
                "Kontrast +60" to lookOf(ColorParam.CONTRAST to 60f),
                "Kontrast −50" to lookOf(ColorParam.CONTRAST to -50f),
                "Sättigung −100" to lookOf(ColorParam.SATURATION to -100f),
                "Sättigung +70" to lookOf(ColorParam.SATURATION to 70f),
                "Temperatur +80" to lookOf(ColorParam.TEMPERATURE to 80f),
                "Tönung −60" to lookOf(ColorParam.TINT to -60f),
                "Farbton 90°" to lookOf(ColorParam.HUE to 90f),
                "Schatten +80" to lookOf(ColorParam.SHADOWS to 80f),
                "Lichter −80" to lookOf(ColorParam.HIGHLIGHTS to -80f),
                "Farbräder" to ClipLook(wheels = ColorWheels(lift = WheelValue(200f, 0.5f, 0.1f), gamma = WheelValue(90f, 0.3f, -0.2f), gain = WheelValue(30f, 0.6f, 0.1f))),
                "Kurven" to ClipLook(
                    curves = RgbCurves(
                        master = Curve(listOf(CurvePoint(0f, 0.05f), CurvePoint(0.3f, 0.2f), CurvePoint(0.7f, 0.85f), CurvePoint(1f, 1f))),
                        red = Curve(listOf(CurvePoint(0f, 0f), CurvePoint(0.5f, 0.6f), CurvePoint(1f, 1f))),
                        blue = Curve(listOf(CurvePoint(0f, 0.1f), CurvePoint(1f, 0.85f))),
                    ),
                ),
                "LUT invertiert 100 %" to ClipLook(lut = LutSelection("test:invert", "Invert", 1f)),
                "LUT Teal & Orange 70 %" to ClipLook(lut = LutSelection("builtin:teal-orange", "Teal", 0.7f)),
                "alles zusammen" to ClipLook(
                    adjust = listOf(
                        ColorParam.EXPOSURE to 0.4f, ColorParam.CONTRAST to 25f, ColorParam.SATURATION to 20f, ColorParam.TEMPERATURE to -30f,
                        ColorParam.TINT to 10f, ColorParam.HUE to -15f, ColorParam.SHADOWS to 30f, ColorParam.HIGHLIGHTS to -40f, ColorParam.BRIGHTNESS to -5f,
                    ).fold(ColorAdjustments()) { a, (k, v) -> a.with(k, v) },
                    wheels = ColorWheels(gain = WheelValue(40f, 0.3f, 0f)),
                    curves = RgbCurves(master = Curve(listOf(CurvePoint(0f, 0f), CurvePoint(0.5f, 0.45f), CurvePoint(1f, 1f)))),
                    lut = LutSelection("builtin:warm-film", "Warm", 0.5f),
                ),
            )
            for ((name, look) in cases) {
                val gpu = engine.render(project("V1" to clip(asset, look), assets = listOf(asset)), 320, 180)
                val cpu = ColorPipeline.gradeImage(GradeSetup(look, luts), pixels)
                var sum = 0L
                var max = 0
                for (i in cpu.indices) for (c in 0..2) {
                    val d = abs(ch(gpu.argb[i], c) - ch(cpu[i], c))
                    sum += d
                    if (d > max) max = d
                }
                val mean = sum.toDouble() / (cpu.size * 3)
                log("GPU = CPU-Referenz „$name“: mittlere Abweichung ${"%.2f".format(mean)}, größte $max (von 255), ${GradeSetup(look, luts).activeStages.size} Stufen")
                assertTrue("„$name“: mittel $mean, max $max", mean < 1.0 && max <= 6)
            }
            // Die Korrekturen verändern das Bild tatsächlich
            val neutral = engine.render(project("V1" to clip(asset), assets = listOf(asset)), 320, 180)
            val exposed = engine.render(project("V1" to clip(asset, lookOf(ColorParam.EXPOSURE to 1f)), assets = listOf(asset)), 320, 180)
            assertTrue((0 until 100).count { neutral.argb[it * 37] != exposed.argb[it * 37] } > 80)
        }
    }

    /** Schwarzes Bild mit weißem Quadrat (Kanten für Unschärfe, Glow, Aberration). */
    private val squareImage by lazy {
        bitmapAsset("square.png", 640, 360) { x, y -> if (x in 240 until 400 && y in 100 until 260) Color.WHITE else Color.BLACK }
    }

    private fun lum(s: VideoSnapshot, x: Int, y: Int) = s.argb[y * s.width + x].let { (ch(it, 0) + ch(it, 1) + ch(it, 2)) / 3 }

    /** Anzahl der Pixel einer Zeile/Spalte im Übergang (weder schwarz noch weiß). */
    private fun transition(s: VideoSnapshot, horizontal: Boolean, line: Int): Int =
        (0 until if (horizontal) s.width else s.height).count { i ->
            val v = if (horizontal) lum(s, i, line) else lum(s, line, i)
            v in 20..235
        }

    @Test
    fun spatialEffectsChangeTheImageAsExpected(): Unit = runBlocking {
        withEngine { engine ->
            val (asset, _) = squareImage
            suspend fun fx(vararg effects: VideoEffect, look: ClipLook = ClipLook()) =
                engine.render(project("V1" to clip(asset, look.copy(effects = effects.toList())), assets = listOf(asset)), 640, 360)

            val plain = fx()
            assertEquals(0, transition(plain, true, 180))

            val blurred = fx(VideoEffect("b", VideoEffectType.GAUSSIAN_BLUR, params = mapOf("radius" to 30f)))
            val blurWidth = transition(blurred, true, 180)
            log("Gaussian Blur 30 px: Kantenübergang ${blurWidth} px (ohne 0)")
            assertTrue(blurWidth >= 10)

            val motion = fx(VideoEffect("m", VideoEffectType.MOTION_BLUR, params = mapOf("length" to 60f, "angle" to 0f)))
            val mh = transition(motion, true, 180)
            val mv = transition(motion, false, 320)
            log("Motion Blur waagerecht: Übergang waagerecht $mh px, senkrecht $mv px")
            assertTrue("waagerecht verwischt, senkrecht scharf", mh >= 10 && mv <= 2)

            val glow = fx(VideoEffect("g", VideoEffectType.GLOW, params = mapOf("threshold" to 50f, "radius" to 30f, "intensity" to 150f)))
            log("Glow: Pixel 4 px neben dem Quadrat ${lum(glow, 236, 180)} (ohne ${lum(plain, 236, 180)})")
            assertTrue(lum(glow, 236, 180) > 40 && lum(plain, 236, 180) == 0)

            val ca = fx(VideoEffect("c", VideoEffectType.CHROMATIC_ABERRATION, params = mapOf("amount" to 100f)))
            val fringe = ca.argb.count { p -> abs(ch(p, 0) - ch(p, 2)) > 60 }
            log("Chromatic Aberration: $fringe Pixel mit Farbsaum")
            assertTrue(fringe > 200 && plain.argb.none { p -> ch(p, 0) != ch(p, 2) })

            val split = fx(VideoEffect("r", VideoEffectType.RGB_SPLIT, params = mapOf("offset" to 12f, "angle" to 0f)))
            // 12 px bei 1080 Zeilen = 4 px bei 360: Rot ist um 4 px nach links versetzt, Blau nach rechts
            val redEdge = (0 until 640).first { ch(split.argb[180 * 640 + it], 0) > 128 }
            val greenEdge = (0 until 640).first { ch(split.argb[180 * 640 + it], 1) > 128 }
            val blueEdge = (0 until 640).first { ch(split.argb[180 * 640 + it], 2) > 128 }
            log("RGB Split 12 px@1080: Kanten R $redEdge, G $greenEdge, B $blueEdge")
            assertEquals(240, greenEdge)
            assertTrue(abs(redEdge - 236) <= 1 && abs(blueEdge - 244) <= 1)

            val graySquare = bitmapAsset("gray_step.png", 640, 360) { x, _ -> if (x < 320) Color.rgb(80, 80, 80) else Color.rgb(160, 160, 160) }.first
            suspend fun gray(look: ClipLook) = engine.render(project("V1" to clip(graySquare, look), assets = listOf(graySquare)), 640, 360)
            val sharp = gray(ClipLook(effects = listOf(VideoEffect("s", VideoEffectType.SHARPEN, params = mapOf("amount" to 200f, "radius" to 3f)))))
            log("Sharpen: links der Kante ${lum(sharp, 319, 180)} (vorher 80), rechts ${lum(sharp, 320, 180)} (vorher 160)")
            assertTrue(lum(sharp, 319, 180) < 70 && lum(sharp, 320, 180) > 170)
            val sharpness = gray(lookOf(ColorParam.SHARPNESS to 100f))
            assertTrue("Regler Schärfe", lum(sharpness, 319, 180) < 75)

            val grainA = gray(ClipLook(effects = listOf(VideoEffect("f", VideoEffectType.FILM_GRAIN, params = mapOf("amount" to 80f, "size" to 1f)))))
            val values = (0 until 2000).map { lum(grainA, (it * 7) % 300, (it * 13) % 360).toDouble() }
            val mean = values.average()
            val sd = sqrt(values.sumOf { (it - mean) * (it - mean) } / values.size)
            log("Film Grain: Streuung ${"%.1f".format(sd)} (ohne 0)")
            assertTrue(sd > 4)
            engine.video.load(project("V1" to clip(graySquare, ClipLook(effects = listOf(VideoEffect("f", VideoEffectType.FILM_GRAIN, params = mapOf("amount" to 80f, "size" to 1f))))), assets = listOf(graySquare)))
            val grainB = engine.video.snapshot(1_500_000, 640, 360)!!
            assertTrue("Korn ändert sich von Bild zu Bild", (0 until 500).count { grainA.argb[it * 11] != grainB.argb[it * 11] } > 200)

            val colorImage = testImage.first
            val bw = engine.render(project("V1" to clip(colorImage, ClipLook(effects = listOf(VideoEffect("bw", VideoEffectType.BLACK_WHITE)))), assets = listOf(colorImage)), 320, 180)
            assertTrue("Schwarz-Weiß", bw.argb.all { p -> abs(ch(p, 0) - ch(p, 1)) <= 1 && abs(ch(p, 1) - ch(p, 2)) <= 1 })
            val sepia = gray(ClipLook(effects = listOf(VideoEffect("se", VideoEffectType.SEPIA))))
            val sp = sepia.argb[180 * 640 + 100]
            log("Sepia auf Grau 80: R ${ch(sp, 0)} G ${ch(sp, 1)} B ${ch(sp, 2)}")
            assertTrue(ch(sp, 0) > ch(sp, 1) && ch(sp, 1) > ch(sp, 2))
            val vignette = gray(lookOf(ColorParam.VIGNETTE to 100f))
            assertTrue("Vignette: Ecke dunkler als Mitte", lum(vignette, 2, 2) < lum(vignette, 160, 180) - 30)

            // Reihenfolge: Schwarz-Weiß vor/nach Sepia
            val order1 = engine.render(project("V1" to clip(colorImage, ClipLook(effects = listOf(VideoEffect("se", VideoEffectType.SEPIA), VideoEffect("bw", VideoEffectType.BLACK_WHITE)))), assets = listOf(colorImage)), 320, 180)
            val order2 = engine.render(project("V1" to clip(colorImage, ClipLook(effects = listOf(VideoEffect("bw", VideoEffectType.BLACK_WHITE), VideoEffect("se", VideoEffectType.SEPIA)))), assets = listOf(colorImage)), 320, 180)
            assertTrue("Reihenfolge wirkt", order1.argb[5000] != order2.argb[5000])
        }
    }

    @Test
    fun transformOpacityAndLayersComposite(): Unit = runBlocking {
        withEngine { engine ->
            // Weiß mit rotem Feld oben links
            val (marker, _) = bitmapAsset("marker.png", 640, 360) { x, y -> if (x < 160 && y < 90) Color.RED else Color.WHITE }
            suspend fun t(transform: ClipTransform) = engine.render(project("V1" to clip(marker, ClipLook(transform = transform)), assets = listOf(marker)), 640, 360)
            fun isRed(s: VideoSnapshot, x: Int, y: Int) = s.argb[y * s.width + x].let { ch(it, 0) > 200 && ch(it, 1) < 60 }

            val identity = t(ClipTransform())
            assertTrue(isRed(identity, 40, 40) && !isRed(identity, 600, 40))

            val half = t(ClipTransform(opacity = 0.5f))
            log("Transparenz 50 % über Schwarz: Weiß → ${lum(half, 500, 300)}")
            assertTrue(abs(lum(half, 500, 300) - 128) <= 2)

            val scaled = t(ClipTransform(scale = 0.5f))
            assertTrue("Skalierung 50 %: Rand schwarz", lum(scaled, 50, 180) == 0 && lum(scaled, 320, 180) == 255)
            assertTrue(isRed(scaled, 180, 100))

            val moved = t(ClipTransform(positionX = 0.25f))
            assertTrue("Position X +25 %", isRed(moved, 200, 40) && lum(moved, 100, 300) == 0)

            val rotated = t(ClipTransform(rotation = 180f))
            assertTrue("Rotation 180°: Feld unten rechts", isRed(rotated, 600, 320) && !isRed(rotated, 40, 40))

            // Zwei Ebenen: V2 halbtransparent über V1
            val (blue, _) = bitmapAsset("blue.png", 640, 360) { _, _ -> Color.BLUE }
            val layered = engine.render(
                project("V1" to clip(marker), "V2" to clip(blue, ClipLook(transform = ClipTransform(opacity = 0.5f))), assets = listOf(marker, blue)),
                640, 360,
            )
            val p = layered.argb[300 * 640 + 500]
            log("Ebenen: Blau 50 % über Weiß → R ${ch(p, 0)} G ${ch(p, 1)} B ${ch(p, 2)}")
            assertTrue(abs(ch(p, 0) - 128) <= 2 && abs(ch(p, 2) - 255) <= 2)
        }
    }

    @Test
    fun videoIsDecodedFrameAccuratelyOnTheGpu(): Unit = runBlocking {
        withEngine { engine ->
            val asset = videoAsset("clip.mp4")
            val p = project("V1" to clip(asset), assets = listOf(asset))
            engine.video.load(p)
            val retriever = MediaMetadataRetriever().apply { setDataSource(context, Uri.parse(asset.uri)) }
            fun reference(us: Long): IntArray {
                val bmp = retriever.getFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST)!!
                val scaled = Bitmap.createScaledBitmap(bmp, 640, 360, true)
                return IntArray(640 * 360).also { scaled.getPixels(it, 0, 640, 0, 0, 640, 360) }
            }
            /** Pixel, die sich zwischen zwei Referenzbildern deutlich ändern (Bildzähler, bewegte Elemente). */
            fun mask(a: IntArray, b: IntArray) = a.indices.filter { i -> (0..2).any { c -> abs(ch(a[i], c) - ch(b[i], c)) > 60 } }
            fun diff(a: IntArray, b: IntArray, pixels: List<Int>) = pixels.sumOf { i -> (0..2).sumOf { c -> abs(ch(a[i], c) - ch(b[i], c)) } }.toDouble() / (pixels.size * 3)
            val times = listOf(1_000_000L, 2_200_000L, 400_000L, 1_040_000L) // vorwärts, zurück, ein Bild weiter
            val frames = HashMap<Long, IntArray>()
            for (t in times) {
                val gpu = engine.video.snapshot(t, 640, 360)!!.argb
                frames[t] = gpu
                val refSame = reference(t)
                val refNext = reference(t + 40_000)
                val moving = mask(refSame, refNext)
                val same = diff(gpu, refSame, moving)
                val next = diff(gpu, refNext, moving)
                log("Video bei ${t / 1000} ms: ${moving.size} bewegte Pixel, Abweichung zum Referenzbild ${"%.1f".format(same)}, zum nächsten Bild ${"%.1f".format(next)}")
                assertTrue("bildgenau bei $t µs ($same vs $next)", moving.size > 100 && same < next * 0.35)
            }
            val moving = mask(reference(1_000_000L), reference(1_040_000L))
            assertTrue("aufeinanderfolgende Bilder unterscheiden sich", diff(frames.getValue(1_000_000L), frames.getValue(1_040_000L), moving) > 30)
            retriever.release()
        }
    }

    @Test
    fun previewRendersEffectsLiveDuringPlayback(): Unit = runBlocking {
        withEngine { engine ->
            val asset = videoAsset("clip.mp4")
            val heavy = ClipLook(
                adjust = listOf(ColorParam.EXPOSURE to 0.3f, ColorParam.CONTRAST to 20f, ColorParam.SATURATION to 15f, ColorParam.SHARPNESS to 30f, ColorParam.VIGNETTE to 40f)
                    .fold(ColorAdjustments()) { a, (k, v) -> a.with(k, v) },
                wheels = ColorWheels(gain = WheelValue(30f, 0.3f, 0f)),
                curves = RgbCurves(master = Curve(listOf(CurvePoint(0f, 0f), CurvePoint(0.5f, 0.55f), CurvePoint(1f, 1f)))),
                lut = LutSelection("builtin:teal-orange", "Teal", 0.8f),
                effects = listOf(
                    VideoEffect("g", VideoEffectType.GLOW),
                    VideoEffect("b", VideoEffectType.GAUSSIAN_BLUR, params = mapOf("radius" to 4f)),
                    VideoEffect("f", VideoEffectType.FILM_GRAIN),
                ),
                transform = ClipTransform(rotation = 3f, scale = 1.05f),
            )
            engine.video.load(project("V1" to clip(asset, heavy), assets = listOf(asset)))
            // Rechenzeit eines Full-HD-Bilds mit allen Effekten (Standbild, inkl. Auslesen)
            val fullHdStart = android.os.SystemClock.elapsedRealtime()
            engine.video.snapshot(1_000_000, 1920, 1080)
            val fullHdMs = android.os.SystemClock.elapsedRealtime() - fullHdStart
            // Ausgabefläche in Größe der Vorschau im Hochformat
            val readerThread = HandlerThread("Ausgabe").apply { start() }
            val reader = ImageReader.newInstance(640, 360, PixelFormat.RGBA_8888, 3, HardwareBuffer.USAGE_GPU_COLOR_OUTPUT or HardwareBuffer.USAGE_CPU_READ_RARELY)
            reader.setOnImageAvailableListener({ it.acquireLatestImage()?.close() }, Handler(readerThread.looper))
            val surface = reader.surface
            val target = object : RenderTarget { override val handle: Any = surface }
            engine.video.attach(target, 640, 360)

            suspend fun playFor(look: ClipLook, label: String): Long {
                val p = project("V1" to clip(asset, look), assets = listOf(asset))
                engine.playback.load(p)
                engine.audio.load(p)
                engine.video.load(p)
                engine.playback.seekTo(0)
                delay(600)
                val before = engine.video.stats.value.framesRendered
                engine.playback.play()
                delay(3_000)
                val stats = engine.video.stats.value
                engine.playback.pause()
                val rendered = stats.framesRendered - before
                log("Wiedergabe 640×360, $label: $rendered Bilder in 3 s, ${"%.1f".format(stats.fps)} fps, ${"%.1f".format(stats.frameMs)} ms/Bild")
                assertTrue("GPU aktiv (${stats.error})", stats.gpu && stats.error == null)
                return rendered
            }
            val colourOnly = playFor(ClipLook(adjust = heavy.adjust, wheels = heavy.wheels, curves = heavy.curves, lut = heavy.lut), "Farbkorrektur + Kurven + LUT")
            val everything = playFor(heavy, "dazu Glow, Blur, Korn, Transformation")
            log("Ein Full-HD-Bild mit allen Effekten: $fullHdMs ms; ${engine.video.stats.value.renderer}")
            assertTrue("Vorschau läuft mit (nur Farbe $colourOnly Bilder)", colourOnly >= 6)
            assertTrue("Vorschau läuft mit (alle Effekte $everything Bilder)", everything >= 3)
            engine.video.detach(target)
            reader.close()
            readerThread.quitSafely()
        }
    }
}
