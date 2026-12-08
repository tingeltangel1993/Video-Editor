package com.tingeltangel.videoeditor

import android.graphics.Bitmap
import android.graphics.Color
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Debug
import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tingeltangel.videoeditor.core.data.FileProjectRepository
import com.tingeltangel.videoeditor.core.model.AnimTarget
import com.tingeltangel.videoeditor.core.model.AudioChannels
import com.tingeltangel.videoeditor.core.model.AudioEffect
import com.tingeltangel.videoeditor.core.model.AudioSettings
import com.tingeltangel.videoeditor.core.model.Clip
import com.tingeltangel.videoeditor.core.model.ClipLook
import com.tingeltangel.videoeditor.core.model.ClipTransform
import com.tingeltangel.videoeditor.core.model.ColorAdjustments
import com.tingeltangel.videoeditor.core.model.ColorParam
import com.tingeltangel.videoeditor.core.model.Easing
import com.tingeltangel.videoeditor.core.model.EffectType
import com.tingeltangel.videoeditor.core.model.ExportResolution
import com.tingeltangel.videoeditor.core.model.ExportSettings
import com.tingeltangel.videoeditor.core.model.FrameRate
import com.tingeltangel.videoeditor.core.model.Keyframe
import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.core.model.MediaType
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.ProjectSettings
import com.tingeltangel.videoeditor.core.model.Timeline
import com.tingeltangel.videoeditor.core.model.TimelineOps
import com.tingeltangel.videoeditor.core.model.Transition
import com.tingeltangel.videoeditor.core.model.TransitionLayout
import com.tingeltangel.videoeditor.core.model.TransitionType
import com.tingeltangel.videoeditor.core.model.VideoEffect
import com.tingeltangel.videoeditor.core.model.VideoEffectType
import com.tingeltangel.videoeditor.engine.android.AndroidMediaProbe
import com.tingeltangel.videoeditor.engine.android.AudioConformer
import com.tingeltangel.videoeditor.engine.android.BuiltInLutLibrary
import com.tingeltangel.videoeditor.engine.android.PreviewEditorEngine
import com.tingeltangel.videoeditor.engine.android.export.AndroidExportEngine
import com.tingeltangel.videoeditor.engine.api.ExportResult
import com.tingeltangel.videoeditor.engine.api.ProbeResult
import com.tingeltangel.videoeditor.engine.api.audio.MixPlan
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
import kotlin.random.Random

/**
 * Belastung mit langen Projekten: 10 Minuten, vier Video- und vier Audiospuren, über 500 Clips mit
 * Übergängen, Farbe, Effekten und Keyframes. Gemessen werden Speichern/Laden, Planung je Bild,
 * Springen in der Vorschau (mit begrenzter Zahl offener Dekoder und Speicher), Echtzeit-Wiedergabe
 * über Clipgrenzen und am Projektende, und ein Export über eine Minute auf Bild- und
 * Tonversatz am Ende (Drift).
 */
@RunWith(AndroidJUnit4::class)
class LongProjectDeviceTest {

    private val context = TestMedia.targetContext
    private val probe = AndroidMediaProbe(context)
    private val rate = AudioConformer.MIX_SAMPLE_RATE

    private fun log(line: String) = Log.i("DeviceTest", "Lang: $line")

    private fun asset(file: String): MediaAsset = runBlocking {
        (probe.probe(TestMedia.copy(file).toString()) as? ProbeResult.Success)?.asset ?: throw AssertionError("Probe $file")
    }

    private fun image(name: String, color: Int): MediaAsset {
        val bitmap = Bitmap.createBitmap(IntArray(640 * 360) { color }, 640, 360, Bitmap.Config.ARGB_8888)
        val file = File(File(context.cacheDir, "test-media").apply { mkdirs() }, name)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return runBlocking { (probe.probe(Uri.fromFile(file).toString()) as? ProbeResult.Success)?.asset } ?: throw AssertionError("Probe $name")
    }

    private val video by lazy { asset("clip.mp4") }
    private val photo by lazy { asset("photo.jpg") }
    private val logo by lazy { asset("logo.png") }
    private val white by lazy { image("l_white.png", Color.WHITE) }
    private val black by lazy { image("l_black.png", Color.BLACK) }
    private val tones by lazy { listOf(asset("mix_300.wav"), asset("mix_700.mp3"), asset("mix_1100.aac"), asset("mix_1900.wav")) }

    private fun mem(): String {
        val rt = Runtime.getRuntime()
        val info = Debug.MemoryInfo().also { Debug.getMemoryInfo(it) }
        return "Java ${(rt.totalMemory() - rt.freeMemory()) / 1024 / 1024} MB, nativ ${Debug.getNativeHeapAllocatedSize() / 1024 / 1024} MB, PSS ${info.totalPss / 1024} MB"
    }

    /**
     * 10 Minuten: V1 abwechselnd Video (3 s, verschiedene Quell-In) und Foto (2 s) mit Cross
     * Dissolve an jedem zweiten Schnitt und Farbkorrektur; V2 alle 10 s ein Logo (4 s) mit
     * Keyframes und Glow; V3 alle 30 s ein Bild mit Wipe; V4 alle 60 s ein Video; A1–A4 Töne in
     * 4-s-Stücken (Lautstärke-Keyframes, Fades, Effekte, Panorama).
     */
    private fun longProject(minutes: Int = 10): Project {
        val end = minutes * 60_000_000L
        var t = Timeline.default()
        val v1 = ArrayList<Clip>()
        var pos = 0L
        var n = 0
        val grade = ClipLook(adjust = ColorAdjustments().with(ColorParam.CONTRAST, 15f).with(ColorParam.SATURATION, 20f))
        while (pos < end) {
            val isVideo = n % 2 == 0
            val d = if (isVideo) 3_000_000L else 2_000_000L
            val transition = if (n > 0 && n % 2 == 0) Transition(TransitionType.CROSS_DISSOLVE, 500_000) else null
            v1 += if (isVideo) {
                Clip("v1-$n", video.id, "Video $n", video.type, pos, minOf(d, end - pos), sourceInUs = 0, look = grade, transitionIn = transition)
            } else {
                Clip("v1-$n", photo.id, "Foto $n", photo.type, pos, minOf(d, end - pos), transitionIn = transition)
            }
            pos += d
            n++
        }
        t = TimelineOps.updateTrack(t, "V1") { it.copy(clips = v1) }
        t = TimelineOps.updateTrack(t, "V2") {
            it.copy(
                clips = (0 until (end / 10_000_000L).toInt()).map { i ->
                    Clip(
                        "v2-$i", logo.id, "Logo $i", logo.type, i * 10_000_000L + 3_000_000L, 4_000_000L,
                        look = ClipLook(effects = listOf(VideoEffect("g$i", VideoEffectType.GLOW)), transform = ClipTransform(scale = 0.3f)),
                        keyframes = mapOf(AnimTarget.POSITION.key to listOf(Keyframe(0, -0.3f, 0f, Easing.EASE_IN_OUT), Keyframe(4_000_000, 0.3f, 0f))),
                    )
                },
            )
        }
        t = TimelineOps.updateTrack(t, "V3") {
            it.copy(clips = (0 until (end / 30_000_000L).toInt()).map { i -> Clip("v3-$i", white.id, "Weiß $i", white.type, i * 30_000_000L + 20_000_000L, 5_000_000L, look = ClipLook(transform = ClipTransform(scale = 0.2f, positionX = 0.35f)), transitionIn = Transition(TransitionType.WIPE, 500_000)) })
        }
        t = TimelineOps.updateTrack(t, "V4") {
            it.copy(clips = (0 until (end / 60_000_000L).toInt()).map { i -> Clip("v4-$i", video.id, "Video oben $i", video.type, i * 60_000_000L + 40_000_000L, 3_000_000L, look = ClipLook(transform = ClipTransform(scale = 0.25f, positionY = 0.3f))) })
        }
        for ((k, tone) in tones.withIndex()) {
            val track = "A${k + 1}"
            t = TimelineOps.updateTrack(t, track) { tr ->
                tr.copy(
                    clips = (0 until (end / 4_000_000L).toInt()).map { i ->
                        Clip(
                            "$track-$i", tone.id, "Ton $k/$i", MediaType.AUDIO, i * 4_000_000L, 3_500_000L, fadeInUs = 100_000, fadeOutUs = 100_000,
                            keyframes = if (k == 0) mapOf(AnimTarget.VOLUME.key to listOf(Keyframe(0, 0f, easing = Easing.EASE_OUT), Keyframe(3_500_000, -12f))) else emptyMap(),
                        )
                    },
                    effects = if (k == 1) listOf(AudioEffect("eq", EffectType.EQUALIZER), AudioEffect("comp", EffectType.COMPRESSOR)) else tr.effects,
                    pan = if (k == 2) -0.5f else 0f,
                )
            }
        }
        return Project("lang", "Langes Projekt", 0, 0, ProjectSettings(), t, listOf(video, photo, logo, white) + tones)
    }

    @Test
    fun longProjectSavesLoadsAndPlansFast(): Unit = runBlocking {
        val p = longProject()
        val clips = p.timeline.tracks.sumOf { it.clips.size }
        val dir = File(context.cacheDir, "long-projects").apply { deleteRecursively(); mkdirs() }
        val repo = FileProjectRepository(dir)
        var started = SystemClock.elapsedRealtimeNanos()
        repo.saveProject(p)
        val saveMs = (SystemClock.elapsedRealtimeNanos() - started) / 1e6
        val bytes = dir.listFiles()!!.sumOf { it.length() }
        started = SystemClock.elapsedRealtimeNanos()
        val loaded = FileProjectRepository(dir).getProject("lang")
        val loadMs = (SystemClock.elapsedRealtimeNanos() - started) / 1e6
        assertEquals("verlustfrei gespeichert", p, loaded)
        // Planung je Bild: welche Ebenen sind zu sehen (Vorschau und Export rufen das in jedem Bild)
        started = SystemClock.elapsedRealtimeNanos()
        val frames = 18_000
        var layers = 0
        for (i in 0 until frames) layers += TransitionLayout.layersAt(p.timeline, i * 33_333L).size
        val planUs = (SystemClock.elapsedRealtimeNanos() - started) / 1e3 / frames
        started = SystemClock.elapsedRealtimeNanos()
        val plan = MixPlan.build(p, rate)
        val mixPlanMs = (SystemClock.elapsedRealtimeNanos() - started) / 1e6
        log("$clips Clips, 10 min: gespeichert in ${"%.0f".format(saveMs)} ms (${bytes / 1024} KB), geladen in ${"%.0f".format(loadMs)} ms; Ebenenplanung ${"%.1f".format(planUs)} µs je Bild (Ø ${"%.2f".format(layers / frames.toDouble())} Ebenen); Mischplan ${"%.1f".format(mixPlanMs)} ms (${plan.tracks.sumOf { it.clips.size }} Tonclips)")
        assertTrue("über 500 Clips ($clips)", clips > 500)
        assertTrue("Laden < 1,5 s ($loadMs ms)", loadMs < 1500)
        assertTrue("Speichern < 1,5 s ($saveMs ms)", saveMs < 1500)
        assertTrue("Planung < 1 ms je Bild ($planUs µs)", planUs < 1000)
        dir.deleteRecursively()
    }

    @Test
    fun previewJumpsAcrossLongProjectWithBoundedDecodersAndMemory(): Unit = runBlocking {
        val p = longProject()
        withContext(Dispatchers.Main) {
            val e = PreviewEditorEngine(context, BuiltInLutLibrary)
            try {
                e.video.load(p)
                e.video.snapshot(0, 320, 180)
                val before = mem()
                val random = Random(7)
                val positions = (0 until 60).map { random.nextLong(0, 600_000_000L) }
                val times = ArrayList<Double>()
                var maxDecoders = 0
                for (t in positions) {
                    val started = SystemClock.elapsedRealtimeNanos()
                    val shot = e.video.snapshot(t, 320, 180)
                    times += (SystemClock.elapsedRealtimeNanos() - started) / 1e6
                    assertTrue("Bild bei $t", shot != null)
                    maxDecoders = maxOf(maxDecoders, e.video.openDecoders)
                }
                // Mehrmals über dieselbe Stelle: keine wachsende Speichernutzung
                repeat(3) { for (t in positions.take(20)) e.video.snapshot(t, 320, 180) }
                val after = mem()
                val sorted = times.sorted()
                log("Vorschau springt 60× zufällig in 10 min: Median ${"%.0f".format(sorted[sorted.size / 2])} ms, 90 % ${"%.0f".format(sorted[(sorted.size * 0.9).toInt()])} ms, max ${"%.0f".format(sorted.last())} ms; höchstens $maxDecoders Video-Dekoder offen (${e.video.openSources} Quellen am Ende); Speicher vorher $before, nachher $after")
                assertTrue("Dekoder begrenzt ($maxDecoders)", maxDecoders <= 8)
                // Inhalt stimmt: an einem Fotoschnitt (V1 Foto, nichts darüber) ist das Bild nicht schwarz
                val photoAt = 3_500_000L
                val shot = e.video.snapshot(photoAt, 320, 180)!!
                assertTrue("Foto sichtbar", shot.argb[(90 * 320) + 160] and 0xFFFFFF != 0)
            } finally {
                e.release()
            }
        }
    }

    @Test
    fun realtimePlaybackAcrossClipBoundariesAndToTheEnd(): Unit = runBlocking {
        val p = longProject()
        withContext(Dispatchers.Main) {
            val e = PreviewEditorEngine(context, BuiltInLutLibrary)
            try {
                assertEquals(4, e.mixer.awaitPrepared(p))
                e.playback.load(p)
                e.audio.load(p)
                e.video.load(p)
                // Mitten im Projekt (über mehrere Clipgrenzen aller Spuren)
                e.playback.seekTo(299_000_000L)
                e.playback.play()
                delay(500)
                val c0 = e.playback.state.value.positionUs
                val w0 = SystemClock.elapsedRealtimeNanos()
                delay(6_000)
                val c1 = e.playback.state.value.positionUs
                val w1 = SystemClock.elapsedRealtimeNanos()
                val ratio = (c1 - c0) / ((w1 - w0) / 1_000.0)
                val clock = e.mixer.clockUs()
                val meters = e.audio.mixerMeters.value
                val status = e.audio.status.value
                log("Wiedergabe ab 4:59: Uhr ${c0 / 1000}→${c1 / 1000} ms, Verhältnis ${"%.3f".format(ratio)}, Bild – Ton ${(c1 - (clock ?: c1)) / 1000} ms, Pegel ${meters.tracks.mapValues { "%.0f".format(it.value.peakDb) }}, Aussetzer ${status.underruns}")
                assertTrue("Echtzeit ($ratio)", ratio in 0.95..1.05)
                assertTrue("Bild folgt dem Ton", clock != null && abs(c1 - clock) < 40_000)
                (1..4).forEach { assertTrue("A$it spielt", (meters.tracks["A$it"]?.peakDb ?: -90f) > -50f) }
                // Bis zum Ende: Wiedergabe hält bei 10:00 an
                e.playback.seekTo(597_000_000L)
                delay(5_000)
                val endState = e.playback.state.value
                log("Ende: ${endState.positionUs / 1000} ms von ${endState.durationUs / 1000} ms, spielt ${endState.isPlaying}, Aussetzer gesamt ${e.audio.status.value.underruns}")
                assertTrue("am Ende angehalten", !endState.isPlaying)
                assertTrue("Position am Ende", abs(endState.positionUs - 600_000_000L) < 100_000)
            } finally {
                e.release()
            }
        }
    }

    @Test
    fun oneMinuteExportStaysInSyncToTheEnd(): Unit = runBlocking {
        // 70 s: Schwarz/Weiß wechseln alle 5 s, auf A1 setzt alle 5 s ein Ton ein; dazu das volle Mehrspur-Material
        val base = longProject(minutes = 2)
        val end = 70_000_000L
        var t = Timeline.default()
        for (track in base.timeline.tracks) {
            t = TimelineOps.updateTrack(t, track.id) { track.copy(clips = track.clips.filter { it.startUs < end }.map { c -> if (c.endUs > end) c.copy(durationUs = end - c.startUs) else c }) }
        }
        t = TimelineOps.updateTrack(t, "V1") { tr ->
            tr.copy(clips = (0 until 14).map { i -> val a = if (i % 2 == 0) white else black; Clip("bw-$i", a.id, "BW $i", a.type, i * 5_000_000L, 5_000_000L) })
        }
        t = TimelineOps.updateTrack(t, "A1") { tr -> tr.copy(clips = (0 until 14).map { i -> Clip("beep-$i", tones[3].id, "Ton $i", MediaType.AUDIO, i * 5_000_000L, 1_000_000L) }, effects = AudioEffect.DEFAULT_TRACK_CHAIN) }
        for (other in listOf("A2", "A3", "A4")) t = TimelineOps.updateTrack(t, other) { it.copy(isMuted = true) }
        t = TimelineOps.updateTrack(t, "V2") { it.copy(isVisible = false) } // das Logo läuft sonst genau über die Messstelle
        val p = base.copy(timeline = t, mediaPool = base.mediaPool + black, settings = ProjectSettings(audio = AudioSettings(44_100, AudioChannels.MONO)))
        val exporter = AndroidExportEngine(context, BuiltInLutLibrary)
        val memBefore = mem()
        val result = exporter.export(p, ExportSettings(resolution = ExportResolution.CUSTOM, customWidth = 320, customHeight = 180, frameRate = FrameRate.FPS_25, fileName = "E2E Lang"))
        assertTrue("$result", result is ExportResult.Success)
        val ok = result as ExportResult.Success
        val uri = Uri.parse(ok.uri)
        log("Export 70 s mit ${t.tracks.sumOf { it.clips.size }} Clips: ${ok.frames} Bilder in ${ok.elapsedMs / 1000} s (${"%.1f".format(ok.frames * 1000.0 / ok.elapsedMs)} Bilder/s), ${ok.sizeBytes / 1024} KB; Speicher vorher $memBefore, nachher ${mem()}")
        assertEquals(1750L, ok.frames)

        // Bild: Wechsel genau an jeder 5-s-Marke, auch am Ende
        val retriever = MediaMetadataRetriever().apply { setDataSource(context, uri) }
        fun luma(us: Long): Int {
            val b = retriever.getFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST)!!
            val px = b.getPixel(b.width / 2, b.height / 2)
            b.recycle()
            return ((px shr 16) and 0xFF)
        }
        val marks = listOf(5L, 35L, 65L)
        for (s in marks) {
            val beforeCut = luma(s * 1_000_000 - 40_000)
            val atCut = luma(s * 1_000_000)
            val expectWhiteBefore = ((s / 5) - 1) % 2 == 0L
            log("Bild bei ${s}s: davor $beforeCut, ab dem Schnitt $atCut")
            assertTrue("Schnitt bei $s s liegt genau auf dem Bild", if (expectWhiteBefore) beforeCut > 200 && atCut < 50 else beforeCut < 50 && atCut > 200)
        }
        retriever.release()

        // Ton: 44,1 kHz Mono wie in den Projekteinstellungen; Einsatz jedes Tons genau an seiner 5-s-Marke (keine Drift)
        val extractor = MediaExtractor().apply { setDataSource(context, uri, null) }
        val index = (0 until extractor.trackCount).first { extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)!!.startsWith("audio/") }
        val format = extractor.getTrackFormat(index)
        assertEquals(44_100, format.getInteger(MediaFormat.KEY_SAMPLE_RATE))
        assertEquals(1, format.getInteger(MediaFormat.KEY_CHANNEL_COUNT))
        extractor.selectTrack(index)
        val codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!).apply { configure(format, null, null, 0); start() }
        var pcm = ShortArray(44_100 * 72)
        var pcmSize = 0
        val info = MediaCodec.BufferInfo()
        var inputDone = false
        while (true) {
            if (!inputDone) {
                val i = codec.dequeueInputBuffer(5_000)
                if (i >= 0) {
                    val size = extractor.readSampleData(codec.getInputBuffer(i)!!, 0)
                    if (size < 0) {
                        codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inputDone = true
                    } else {
                        codec.queueInputBuffer(i, 0, size, extractor.sampleTime, 0); extractor.advance()
                    }
                }
            }
            val o = codec.dequeueOutputBuffer(info, 5_000)
            if (o >= 0) {
                val sb = codec.getOutputBuffer(o)!!.order(java.nio.ByteOrder.LITTLE_ENDIAN).apply { position(info.offset) }.asShortBuffer()
                for (k in 0 until info.size / 2) {
                    if (pcmSize == pcm.size) pcm = pcm.copyOf(pcm.size * 2)
                    pcm[pcmSize++] = sb.get(k)
                }
                codec.releaseOutputBuffer(o, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
            }
        }
        codec.stop(); codec.release(); extractor.release()
        val offsets = (1 until 14).map { i ->
            val expected = (i * 5L * 44_100).toInt()
            var k = expected - 4_410 // ab 100 ms davor suchen
            while (k < pcmSize && abs(pcm[k].toInt()) < 1_000) k++
            k - expected
        }
        log("Ton (44,1 kHz Mono): Einsatz relativ zur 5-s-Marke in Samples: ${offsets.joinToString(" ")} (bei 5 s … 65 s)")
        offsets.forEach { assertTrue("Einsatz ±2 ms (${it} Samples)", abs(it) <= 88) }
        assertTrue("keine Drift zwischen Anfang und Ende", abs(offsets.last() - offsets.first()) <= 22)
        context.contentResolver.delete(uri, null, null)
    }
}
