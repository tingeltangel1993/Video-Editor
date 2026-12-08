package com.tingeltangel.videoeditor

import android.graphics.Bitmap
import android.graphics.Color
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.MediaStore
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tingeltangel.videoeditor.core.model.AnimTarget
import com.tingeltangel.videoeditor.core.model.AspectRatioPreset
import com.tingeltangel.videoeditor.core.model.AudioEffect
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
import com.tingeltangel.videoeditor.core.model.LutSelection
import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.core.model.MediaType
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.ProjectSettings
import com.tingeltangel.videoeditor.core.model.Timeline
import com.tingeltangel.videoeditor.core.model.TimelineOps
import com.tingeltangel.videoeditor.core.model.Transition
import com.tingeltangel.videoeditor.core.model.TransitionType
import com.tingeltangel.videoeditor.core.model.VideoCodec
import com.tingeltangel.videoeditor.core.model.VideoEffect
import com.tingeltangel.videoeditor.core.model.VideoEffectType
import com.tingeltangel.videoeditor.engine.android.AndroidMediaProbe
import com.tingeltangel.videoeditor.engine.android.AudioConformer
import com.tingeltangel.videoeditor.engine.android.BuiltInLutLibrary
import com.tingeltangel.videoeditor.engine.android.PreviewEditorEngine
import com.tingeltangel.videoeditor.engine.android.export.AndroidExportEngine
import com.tingeltangel.videoeditor.engine.android.export.EncoderSelector
import com.tingeltangel.videoeditor.engine.api.ExportPhase
import com.tingeltangel.videoeditor.engine.api.ExportResult
import com.tingeltangel.videoeditor.engine.api.ExportState
import com.tingeltangel.videoeditor.engine.api.ProbeResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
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
 * Export auf dem Gerät: ein Projekt mit drei Video- und vier Audiospuren (Überlagerung,
 * Übergänge, Farbe/LUT, Effekte, Keyframes, Audioeffekte, Hüllkurven, stumme Spur) wird als MP4
 * exportiert und die fertige Datei wieder dekodiert – Bild für Bild mit der Vorschau und Ton mit
 * dem Mix der Wiedergabe verglichen. Dazu alle Bildraten, Seitenverhältnisse, H.264/H.265, 4K,
 * Abbruch, Fehlerfälle und die Mediathek.
 */
@RunWith(AndroidJUnit4::class)
class ExportDeviceTest {

    private val context = TestMedia.targetContext
    private val probe = AndroidMediaProbe(context)
    private val rate = AudioConformer.MIX_SAMPLE_RATE

    private fun log(line: String) = Log.i("DeviceTest", "Export: $line")

    private fun asset(file: String): MediaAsset = runBlocking {
        (probe.probe(TestMedia.copy(file).toString()) as? ProbeResult.Success)?.asset ?: throw AssertionError("Probe $file")
    }

    private fun image(name: String, pixel: (Int, Int) -> Int): MediaAsset {
        val pixels = IntArray(640 * 360) { pixel(it % 640, it / 640) }
        val bitmap = Bitmap.createBitmap(pixels, 640, 360, Bitmap.Config.ARGB_8888)
        val file = File(File(context.cacheDir, "test-media").apply { mkdirs() }, name)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return runBlocking { (probe.probe(Uri.fromFile(file).toString()) as? ProbeResult.Success)?.asset } ?: throw AssertionError("Probe $name")
    }

    private val video by lazy { asset("clip.mp4") }
    private val photo by lazy { asset("photo.jpg") }
    private val logo by lazy { asset("logo.png") }
    private val red by lazy { image("e_red.png") { x, y -> if ((x / 40 + y / 40) % 2 == 0) Color.RED else Color.YELLOW } }
    private val tones by lazy { mapOf("A1" to asset("mix_300.wav"), "A2" to asset("mix_700.mp3"), "A3" to asset("mix_1100.aac"), "A4" to asset("mix_1900.wav")) }
    private val freqs = mapOf("A1" to 300.0, "A2" to 700.0, "A3" to 1100.0, "A4" to 1900.0)

    /**
     * 5 s, drei Videospuren, vier Audiospuren:
     * V1 Video (Farbe + LUT) → Cross Dissolve → Foto; V2 Logo mit Keyframes (Position Ease In/Out,
     * Transparenz) und Glow; V3 Muster mit Wipe-Einblendung, Rotation und Blur-Intensität per Keyframes.
     * A1 300 Hz mit Lautstärke 0 → −12 dB (Ease Out), A2 700 Hz −6 dB mit Compressor auf der Spur,
     * A3 1100 Hz ganz links mit Fade In, A4 1900 Hz stumm.
     */
    private fun multitrack(): Project {
        var t = Timeline.default()
        val look = ClipLook(
            adjust = ColorAdjustments().with(ColorParam.SATURATION, 30f).with(ColorParam.TEMPERATURE, 20f).with(ColorParam.CONTRAST, 10f),
            lut = LutSelection("builtin:teal-orange", "Teal & Orange", 0.5f),
        )
        t = TimelineOps.updateTrack(t, "V1") {
            it.copy(
                clips = listOf(
                    Clip("v", video.id, video.name, video.type, 0, 3_000_000, look = look),
                    Clip("f", photo.id, photo.name, photo.type, 3_000_000, 2_000_000, transitionIn = Transition(TransitionType.CROSS_DISSOLVE, 1_000_000)),
                ),
            )
        }
        t = TimelineOps.updateTrack(t, "V2") {
            it.copy(
                clips = listOf(
                    Clip(
                        "logo", logo.id, logo.name, logo.type, 500_000, 4_000_000,
                        look = ClipLook(effects = listOf(VideoEffect("glow", VideoEffectType.GLOW)), transform = ClipTransform(scale = 0.35f)),
                        keyframes = mapOf(
                            AnimTarget.POSITION.key to listOf(Keyframe(0, -0.3f, 0.2f, Easing.EASE_IN_OUT), Keyframe(4_000_000, 0.3f, -0.2f)),
                            AnimTarget.OPACITY.key to listOf(Keyframe(0, 0f), Keyframe(500_000, 1f)),
                        ),
                    ),
                ),
            )
        }
        t = TimelineOps.updateTrack(t, "V3") {
            it.copy(
                clips = listOf(
                    Clip(
                        "muster", red.id, red.name, red.type, 1_500_000, 2_000_000,
                        look = ClipLook(effects = listOf(VideoEffect("blur", VideoEffectType.GAUSSIAN_BLUR, params = mapOf("radius" to 24f))), transform = ClipTransform(scale = 0.3f, positionY = -0.25f)),
                        transitionIn = Transition(TransitionType.WIPE, 500_000, TransitionType.WIPE.defaults),
                        keyframes = mapOf(
                            AnimTarget.ROTATION.key to listOf(Keyframe(0, 0f), Keyframe(2_000_000, 180f)),
                            AnimTarget.effect("blur").key to listOf(Keyframe(0, 0f, easing = Easing.EASE_IN), Keyframe(2_000_000, 1f)),
                        ),
                    ),
                ),
            )
        }
        fun tone(track: String, start: Long, end: Long, configure: (Clip) -> Clip = { it }): Clip {
            val a = tones.getValue(track)
            return configure(Clip("c-$track", a.id, a.name, MediaType.AUDIO, start, end - start))
        }
        t = TimelineOps.updateTrack(t, "A1") {
            it.copy(clips = listOf(tone("A1", 500_000, 4_500_000) { c -> c.copy(keyframes = mapOf(AnimTarget.VOLUME.key to listOf(Keyframe(0, 0f, easing = Easing.EASE_OUT), Keyframe(4_000_000, -12f)))) }))
        }
        t = TimelineOps.updateTrack(t, "A2") {
            it.copy(
                clips = listOf(tone("A2", 500_000, 4_000_000) { c -> c.copy(gainDb = -6f) }),
                effects = listOf(AudioEffect("eq", EffectType.EQUALIZER), AudioEffect("comp", EffectType.COMPRESSOR)),
            )
        }
        t = TimelineOps.updateTrack(t, "A3") { it.copy(clips = listOf(tone("A3", 1_000_000, 4_500_000) { c -> c.copy(fadeInUs = 500_000) }), pan = -1f) }
        t = TimelineOps.updateTrack(t, "A4") { it.copy(clips = listOf(tone("A4", 500_000, 4_500_000)), isMuted = true) }
        return Project("export", "Export Mehrspur", 0, 0, ProjectSettings(), t, listOf(video, photo, logo, red) + tones.values)
    }

    private fun simple(durationUs: Long = 1_000_000): Project {
        var t = TimelineOps.updateTrack(Timeline.default(), "V1") { it.copy(clips = listOf(Clip("v", video.id, video.name, video.type, 0, durationUs))) }
        t = TimelineOps.updateTrack(t, "V2") {
            it.copy(clips = listOf(Clip("m", red.id, red.name, red.type, 0, durationUs, look = ClipLook(transform = ClipTransform(scale = 0.25f)))))
        }
        t = TimelineOps.updateTrack(t, "A1") { it.copy(clips = listOf(Clip("a", tones.getValue("A2").id, "Ton", MediaType.AUDIO, 0, durationUs))) }
        return Project("simple", "Export kurz", 0, 0, ProjectSettings(), t, listOf(video, red, tones.getValue("A2")))
    }

    private fun custom(w: Int, h: Int, fps: FrameRate = FrameRate.FPS_30, codec: VideoCodec = VideoCodec.H264, name: String) =
        ExportSettings(resolution = ExportResolution.CUSTOM, customWidth = w, customHeight = h, frameRate = fps, codec = codec, fileName = name)

    // region Datei untersuchen

    private class TrackInfo(val format: MediaFormat, val samples: Int, val firstPts: Long, val lastPts: Long, val syncFrames: Int) {
        val mime: String get() = format.getString(MediaFormat.KEY_MIME)!!
    }

    private fun tracks(uri: Uri): List<TrackInfo> {
        val count = MediaExtractor().run { setDataSource(context, uri, null); trackCount.also { release() } }
        return (0 until count).map { i ->
            val extractor = MediaExtractor()
            extractor.setDataSource(context, uri, null)
            extractor.selectTrack(i)
            var n = 0
            var first = Long.MAX_VALUE
            var last = 0L
            var sync = 0
            while (extractor.sampleTrackIndex == i) {
                val pts = extractor.sampleTime
                if (pts < first) first = pts
                if (pts > last) last = pts
                if (extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) sync++
                n++
                if (!extractor.advance()) break
            }
            TrackInfo(extractor.getTrackFormat(i), n, first, last, sync).also { extractor.release() }
        }
    }

    private fun frameAt(uri: Uri, us: Long): IntArray {
        val retriever = MediaMetadataRetriever()
        retriever.setDataSource(context, uri)
        val bitmap = retriever.getFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST) ?: throw AssertionError("kein Bild bei $us")
        retriever.release()
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        bitmap.recycle()
        return pixels
    }

    /** Mittlere Abweichung je Kanal (0…255). */
    private fun diff(a: IntArray, b: IntArray): Double {
        var sum = 0L
        for (i in a.indices) {
            val p = a[i]
            val q = b[i]
            sum += abs(((p shr 16) and 0xFF) - ((q shr 16) and 0xFF)) + abs(((p shr 8) and 0xFF) - ((q shr 8) and 0xFF)) + abs((p and 0xFF) - (q and 0xFF))
        }
        return sum / (a.size * 3.0)
    }

    /** AAC der Datei als verschachteltes Float-Stereo. */
    private fun decodeAudio(uri: Uri): FloatArray {
        val extractor = MediaExtractor()
        extractor.setDataSource(context, uri, null)
        val index = (0 until extractor.trackCount).first { extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)!!.startsWith("audio/") }
        extractor.selectTrack(index)
        val format = extractor.getTrackFormat(index)
        val codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
        codec.configure(format, null, null, 0)
        codec.start()
        val out = ArrayList<Float>(rate * 12)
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
                for (k in 0 until info.size / 2) out += shorts.get(k) / 32768f
                codec.releaseOutputBuffer(o, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
            }
        }
        codec.stop()
        codec.release()
        extractor.release()
        return out.toFloatArray()
    }

    private fun amplitude(samples: FloatArray, freq: Double, fromS: Double, toS: Double, channel: Int, offsetFrames: Int = 0): Double {
        val from = (fromS * rate).toInt() + offsetFrames
        val to = (toS * rate).toInt() + offsetFrames
        val coeff = 2 * cos(2 * PI * freq / rate)
        var s1 = 0.0
        var s2 = 0.0
        for (i in from until to) {
            val s0 = samples[i * 2 + channel] + coeff * s1 - s2
            s2 = s1
            s1 = s0
        }
        return 2 * sqrt((s1 * s1 + s2 * s2 - coeff * s1 * s2).coerceAtLeast(0.0)) / (to - from)
    }

    private fun db(x: Double) = if (x <= 1e-9) -180.0 else 20 * log10(x)

    /** Erstes Sample über der Schwelle (Einsatz des Tons). */
    private fun onset(samples: FloatArray, threshold: Float = 0.02f): Int {
        for (i in 0 until samples.size / 2) if (abs(samples[i * 2]) > threshold || abs(samples[i * 2 + 1]) > threshold) return i
        return -1
    }

    private fun delete(uri: String) = runCatching { context.contentResolver.delete(Uri.parse(uri), null, null) }

    // endregion

    private suspend fun <T> withEngine(block: suspend (PreviewEditorEngine) -> T): T = withContext(Dispatchers.Main) {
        val engine = PreviewEditorEngine(context, BuiltInLutLibrary)
        try {
            block(engine)
        } finally {
            engine.release()
        }
    }

    @Test
    fun multitrackExportMatchesPreviewFrameByFrameAndSound(): Unit = runBlocking {
        val p = multitrack()
        val exporter = AndroidExportEngine(context, BuiltInLutLibrary)
        val caps = exporter.capabilities()
        log("Encoder des Geräts: ${caps.encoders.joinToString { "${it.codec.label} ${it.name} (${if (it.hardware) "HW" else "SW"}, bis ${it.maxWidth}×${it.maxHeight})" }}, AAC ${caps.audioEncoder}")
        val settings = custom(640, 360, name = "E2E Mehrspur").copy(quality = com.tingeltangel.videoeditor.core.model.ExportQuality.HIGH)
        // Fortschritt mitschreiben
        val updates = mutableListOf<ExportState.Running>()
        val watcher = launch(Dispatchers.Default) { exporter.state.collect { if (it is ExportState.Running) synchronized(updates) { updates += it } } }
        val result = exporter.export(p, settings)
        watcher.cancel()
        assertTrue("Export erfolgreich: $result", result is ExportResult.Success)
        val ok = result as ExportResult.Success
        val uri = Uri.parse(ok.uri)
        log("Mehrspur: ${ok.displayName} in ${ok.location}, ${ok.sizeBytes / 1024} KB, ${ok.frames} Bilder in ${ok.elapsedMs} ms (${"%.1f".format(ok.frames * 1000.0 / ok.elapsedMs)} Bilder/s), Encoder ${ok.encoder} (Hardware ${ok.hardware})")

        // Fortschritt: steigend bis 100 %, Restzeit wird geschätzt, Phasen in Reihenfolge
        val fractions = synchronized(updates) { updates.map { it.fraction } }
        assertTrue("Fortschritt steigt", fractions.zipWithNext().all { (a, b) -> b >= a })
        assertEquals(1f, fractions.last(), 0.0001f)
        val withEta = synchronized(updates) { updates.filter { it.remainingMs != null && it.phase == ExportPhase.RENDERING } }
        assertTrue("Restzeit geschätzt", withEta.isNotEmpty())
        val mid = withEta[withEta.size / 2]
        log("Fortschritt: ${updates.size} Meldungen, Phasen ${updates.map { it.phase }.distinct()}, bei ${(mid.fraction * 100).toInt()} % Restzeit ${mid.remainingMs} ms nach ${mid.elapsedMs} ms")
        val phases = updates.map { it.phase }.distinct()
        assertTrue("Phasen in Reihenfolge: $phases", phases.zipWithNext().all { (x, y) -> x.ordinal < y.ordinal } && ExportPhase.RENDERING in phases && ExportPhase.SAVING in phases)

        // Datei: H.264 640×360, 150 Bilder à 1/30 s, AAC 48 kHz Stereo
        val info = tracks(uri)
        val v = info.first { it.mime.startsWith("video/") }
        val a = info.first { it.mime.startsWith("audio/") }
        log("Spuren: ${v.mime} ${v.format.getInteger(MediaFormat.KEY_WIDTH)}×${v.format.getInteger(MediaFormat.KEY_HEIGHT)} ${v.samples} Bilder (${v.syncFrames} Schlüsselbilder) ${v.firstPts}…${v.lastPts} µs; ${a.mime} ${a.format.getInteger(MediaFormat.KEY_SAMPLE_RATE)} Hz ${a.format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)} Kanäle, ${a.samples} Pakete")
        assertEquals("video/avc", v.mime)
        assertEquals(640, v.format.getInteger(MediaFormat.KEY_WIDTH))
        assertEquals(360, v.format.getInteger(MediaFormat.KEY_HEIGHT))
        assertEquals(150, v.samples)
        assertEquals(0L, v.firstPts)
        assertEquals(4_966_667.0, v.lastPts.toDouble(), 1.0)
        assertTrue("ein Schlüsselbild je Sekunde", v.syncFrames >= 5)
        assertEquals("audio/mp4a-latm", a.mime)
        assertEquals(48_000, a.format.getInteger(MediaFormat.KEY_SAMPLE_RATE))
        assertEquals(2, a.format.getInteger(MediaFormat.KEY_CHANNEL_COUNT))

        // Mediathek
        context.contentResolver.query(uri, arrayOf(MediaStore.Video.Media.DISPLAY_NAME, MediaStore.Video.Media.RELATIVE_PATH, MediaStore.Video.Media.SIZE, MediaStore.Video.Media.MIME_TYPE, MediaStore.Video.Media.IS_PENDING), null, null, null)!!.use { c ->
            assertTrue("Eintrag in der Mediathek", c.moveToFirst())
            log("Mediathek: ${c.getString(0)} in ${c.getString(1)}, ${c.getLong(2)} Byte, ${c.getString(3)}, ausstehend ${c.getInt(4)}")
            assertEquals("E2E Mehrspur.mp4", c.getString(0))
            assertTrue(c.getString(1).startsWith("Movies/VideoEditor"))
            assertEquals(ok.sizeBytes, c.getLong(2))
            assertEquals("video/mp4", c.getString(3))
            assertEquals(0, c.getInt(4))
        }

        withEngine { e ->
            // Bild: Export = Vorschau (dieselbe GPU-Berechnung), gemessen an der dekodierten Datei
            e.video.load(p)
            val frame = 1_000_000L / 30
            // Bildanfänge (30 fps), an denen der Export ein Bild hat
            val times = listOf(0, 8, 23, 45, 53, 75, 90, 98, 120, 143).map { com.tingeltangel.videoeditor.core.model.ExportPlan.frameTimeUs(it.toLong(), FrameRate.FPS_30) }
            val frameRows = mutableListOf<String>()
            val checks = mutableListOf<Triple<Long, Double, Pair<Double, Double>>>()
            for (t in times) {
                val exported = frameAt(uri, t)
                val same = diff(e.video.snapshot(t, 640, 360)!!.argb, exported)
                val before = if (t == 0L) Double.MAX_VALUE else diff(e.video.snapshot(t - frame, 640, 360)!!.argb, exported)
                val after = diff(e.video.snapshot(t + frame, 640, 360)!!.argb, exported)
                frameRows += "%.3f s: %.1f (Nachbarbilder %s / %.1f)".format(t / 1e6, same, if (t == 0L) "–" else "%.1f".format(before), after)
                checks += Triple(t, same, before to after)
            }
            log("Bild Export vs. Vorschau (mittlere Abweichung je Kanal, 0…255): ${frameRows.joinToString("; ")}")
            for ((t, same, n) in checks) {
                // Kompression (H.264, 0,16 bit/Pixel) lässt eine kleine Abweichung; kein Nachbarbild passt besser
                assertTrue("Bild bei $t µs weicht ab: $same", same < 15.0)
                assertTrue("Bild bei $t µs: dieses Bild (${"%.1f".format(same)}) passt schlechter als ein Nachbar (${"%.1f".format(n.first)} / ${"%.1f".format(n.second)})", same <= n.first + 0.05 && same <= n.second + 0.05)
            }
            // Gegenprobe: ein anderes Bild der Vorschau unterscheidet sich deutlich
            val wrong = diff(e.video.snapshot(2_000_000, 640, 360)!!.argb, frameAt(uri, 3_266_667))
            log("Gegenprobe (Vorschau 2,0 s gegen Export 3,27 s): $wrong")
            assertTrue("Gegenprobe unterscheidet sich", wrong > 20)

            // Ton: Export = Mix der Wiedergabe (alle Spuren, Effekte, Hüllkurven, Panorama, stumm)
            val mixer = e.mixer
            assertEquals(4, mixer.awaitPrepared(p))
            val reference = mixer.renderOffline(p, 0, 5_000_000)
            val decoded = decodeAudio(uri)
            val delay = onset(decoded) - onset(reference)
            log("Ton: ${decoded.size / 2} Frames dekodiert (Soll ${reference.size / 2}), Einsatz bei ${onset(reference)} bzw. ${onset(decoded)} → Versatz $delay Samples (${"%.1f".format(delay * 1000.0 / rate)} ms)")
            assertTrue("Ton und Bild synchron (Versatz $delay Samples)", abs(delay) <= rate / 20) // ≤ 50 ms (AAC-Vorlauf)
            assertTrue("Tonlänge", abs(decoded.size / 2 - reference.size / 2) <= rate / 10 + abs(delay))
            val rows = mutableListOf<String>()
            for (window in listOf(0.7, 1.7, 2.7, 3.7)) {
                for ((track, f) in freqs) {
                    for (ch in 0..1) {
                        val ref = db(amplitude(reference, f, window, window + 0.2, ch))
                        val exp = db(amplitude(decoded, f, window, window + 0.2, ch, delay))
                        if (track == "A4") {
                            assertTrue("A4 stumm im Export ($exp dB)", exp < -60)
                            continue
                        }
                        if (track == "A3" && ch == 1) {
                            assertTrue("A3 nur links ($exp dB)", exp < ref.coerceAtLeast(-200.0) + 1 && exp < -50)
                            continue
                        }
                        if (ref < -60) continue
                        rows += "$track@${"%.1f".format(window)}s/${if (ch == 0) "L" else "R"} ${"%.1f".format(ref)}→${"%.1f".format(exp)}"
                        assertTrue("$track bei $window s Kanal $ch: Mix ${"%.2f".format(ref)} dB, Export ${"%.2f".format(exp)} dB", abs(ref - exp) <= 0.7)
                    }
                }
            }
            log("Ton Mix → Export (dB): ${rows.joinToString(", ")}")
        }
        delete(ok.uri)
    }

    @Test
    fun everyFrameRateAspectAndCodec(): Unit = runBlocking {
        val exporter = AndroidExportEngine(context, BuiltInLutLibrary)
        val p = simple(1_000_000)
        val results = mutableListOf<String>()
        suspend fun run(settings: ExportSettings, expectFrames: Int) {
            val problem = exporter.check(settings)
            if (problem != null) {
                results += "${settings.summary}: nicht machbar – $problem"
                assertTrue("verständliche Meldung: $problem", problem.contains("nicht unterstützt"))
                return
            }
            val r = exporter.export(p, settings)
            assertTrue("${settings.summary}: $r", r is ExportResult.Success)
            val ok = r as ExportResult.Success
            val v = tracks(Uri.parse(ok.uri)).first { it.mime.startsWith("video/") }
            val size = settings.size
            assertEquals(settings.codec.mime, v.mime)
            // Hochkant kann quer kodiert und als gedreht markiert sein: angezeigte Größe prüfen
            val rotation = if (v.format.containsKey(MediaFormat.KEY_ROTATION)) v.format.getInteger(MediaFormat.KEY_ROTATION) else 0
            val stored = v.format.getInteger(MediaFormat.KEY_WIDTH) to v.format.getInteger(MediaFormat.KEY_HEIGHT)
            val shown = if (rotation % 180 != 0) stored.second to stored.first else stored
            assertEquals("Größe (gespeichert ${stored.first}×${stored.second}, Drehung $rotation°)", size.width to size.height, shown)
            if (size.height > size.width) {
                // Bild steht richtig: oben im Hochkantbild liegt oben
                val frame = MediaMetadataRetriever().run { setDataSource(context, Uri.parse(ok.uri)); getFrameAtTime(500_000, MediaMetadataRetriever.OPTION_CLOSEST).also { release() } }!!
                assertEquals(size.width, frame.width)
                assertEquals(size.height, frame.height)
                val pixels = IntArray(frame.width * frame.height).also { frame.getPixels(it, 0, frame.width, 0, 0, frame.width, frame.height) }
                frame.recycle()
                val preview = withEngine { e -> e.video.load(p); e.video.snapshot(500_000, size.width, size.height)!!.argb }
                val d = diff(preview, pixels)
                results += "  Hochkant gespeichert ${stored.first}×${stored.second}, Drehung $rotation°, angezeigt ${size.width}×${size.height}, Abweichung zur Vorschau ${"%.1f".format(d)}"
                assertTrue("Hochkantbild steht wie in der Vorschau ($d)", d < 8.0)
            }
            assertEquals("Bilder bei ${settings.frameRate.label}", expectFrames, v.samples)
            val step = (v.lastPts - v.firstPts) / (v.samples - 1).toDouble()
            assertEquals("Bildabstand", 1e6 / settings.frameRate.fps, step, 1.0)
            results += "${settings.summary}: ${v.samples} Bilder, ${ok.sizeBytes / 1024} KB in ${ok.elapsedMs} ms (${ok.encoder}, ${if (ok.hardware) "HW" else "SW"})"
            delete(ok.uri)
        }
        // Bildraten (klein, schnell)
        for (fps in ExportSettings.FRAME_RATES) run(custom(640, 360, fps, name = "E2E ${fps.nominalFps}fps"), fps.nominalFps)
        // Seitenverhältnisse in 1080p
        run(ExportSettings(aspect = AspectRatioPreset.LANDSCAPE_16_9, fileName = "E2E 16x9"), 30)
        run(ExportSettings(aspect = AspectRatioPreset.PORTRAIT_9_16, frameRate = FrameRate.FPS_25, fileName = "E2E 9x16"), 25)
        run(ExportSettings(aspect = AspectRatioPreset.SQUARE_1_1, frameRate = FrameRate.FPS_24, fileName = "E2E 1x1"), 24)
        // H.265, sofern unterstützt
        if (exporter.capabilities().supports(VideoCodec.H265)) {
            run(custom(640, 360, codec = VideoCodec.H265, name = "E2E HEVC"), 30)
            run(ExportSettings(codec = VideoCodec.H265, fileName = "E2E HEVC 1080p"), 30)
        } else {
            val problem = exporter.check(custom(640, 360, codec = VideoCodec.H265, name = "x"))
            results += "H.265: $problem"
            assertTrue("$problem", problem!!.contains("H.265"))
        }
        // 4K, sofern unterstützt (sonst klare Meldung)
        run(ExportSettings(resolution = ExportResolution.UHD, fileName = "E2E 4K"), 30)
        results.forEach { log(it) }
    }

    @Test
    fun cancelErrorsAndBusyState(): Unit = runBlocking {
        val exporter = AndroidExportEngine(context, BuiltInLutLibrary)
        val p = multitrack()
        val tempDir = File(context.cacheDir, "export")

        // Abbrechen mitten im Export: keine Datei, kein Mediathek-Eintrag
        val settings = custom(1280, 720, name = "E2E Abbruch ${System.currentTimeMillis()}")
        val job = async(Dispatchers.Default) { exporter.export(p, settings) }
        withTimeout(60_000) { exporter.state.first { it is ExportState.Running && it.phase == ExportPhase.RENDERING && it.framesDone >= 10 } }
        val at = (exporter.state.value as ExportState.Running).framesDone
        // Ein zweiter Export während des ersten wird abgelehnt
        val second = exporter.export(p, settings)
        assertTrue("zweiter Export abgelehnt: $second", second is ExportResult.Failure && (second as ExportResult.Failure).reason.contains("bereits"))
        assertTrue(!exporter.start(p, settings))
        exporter.cancel()
        val cancelled = withTimeout(30_000) { job.await() }
        log("Abbruch nach $at Bildern → $cancelled")
        assertEquals(ExportResult.Cancelled, cancelled)
        assertEquals(ExportState.Done(ExportResult.Cancelled), exporter.state.value)
        assertTrue("keine Reste im Cache", tempDir.listFiles().orEmpty().none { it.name.endsWith(".mp4") })
        context.contentResolver.query(MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), arrayOf(MediaStore.Video.Media._ID), "${MediaStore.Video.Media.DISPLAY_NAME} = ?", arrayOf("${settings.fileName}.mp4"), null)!!.use {
            assertEquals("kein Eintrag in der Mediathek", 0, it.count)
        }
        exporter.acknowledge()
        assertEquals(ExportState.Idle, exporter.state.value)

        // Abbruch der aufrufenden Coroutine wirkt ebenso
        val job2 = launch(Dispatchers.Default) { exporter.export(p, settings) }
        withTimeout(60_000) { exporter.state.first { it is ExportState.Running && it.framesDone >= 3 } }
        job2.cancel()
        job2.join()
        withTimeout(10_000) { while (exporter.state.value !is ExportState.Done) delay(50) }
        assertEquals(ExportState.Done(ExportResult.Cancelled), exporter.state.value)

        // Fehlerfälle mit verständlicher Meldung
        fun reason(r: ExportResult) = (r as? ExportResult.Failure)?.reason ?: "kein Fehler: $r"
        val empty = exporter.export(p.copy(timeline = Timeline.default()), custom(640, 360, name = "x"))
        val missingAsset = video.copy(id = "weg", uri = Uri.fromFile(File(context.cacheDir, "gibt-es-nicht.mp4")).toString(), name = "Verschwunden.mp4")
        val missing = exporter.export(
            p.copy(
                timeline = TimelineOps.updateTrack(Timeline.default(), "V1") { it.copy(clips = listOf(Clip("x", "weg", "Verschwunden", MediaType.VIDEO, 0, 1_000_000))) },
                mediaPool = listOf(missingAsset),
            ),
            custom(640, 360, name = "x"),
        )
        val tooSmall = exporter.export(p, custom(64, 64, name = "x"))
        val tooBig = exporter.export(p, custom(4096, 4096, FrameRate.FPS_60, name = "x"))
        log("Fehler: leer → „${reason(empty)}“; fehlendes Medium → „${reason(missing)}“; 64×64 → „${reason(tooSmall)}“; 4096×4096@60 → „${reason(tooBig)}“")
        assertTrue(reason(empty).contains("leer"))
        assertTrue(reason(missing).contains("Verschwunden.mp4"))
        assertTrue(reason(tooSmall).contains("mindestens"))
        assertTrue(reason(tooBig).contains("nicht unterstützt"))
        assertTrue("nach Fehlern wieder bereit", exporter.export(simple(300_000), custom(320, 180, name = "E2E bereit")).let { r -> (r as? ExportResult.Success)?.also { delete(it.uri) } != null })
        log("Encoder-Auswahl H.264: ${EncoderSelector.usable(custom(1920, 1080, name = "x")).joinToString { it.name }}")
    }
}
