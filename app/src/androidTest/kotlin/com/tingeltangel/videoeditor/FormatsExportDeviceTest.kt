package com.tingeltangel.videoeditor

import android.graphics.Color
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tingeltangel.videoeditor.core.model.AnimTarget
import com.tingeltangel.videoeditor.core.model.AudioChannels
import com.tingeltangel.videoeditor.core.model.AudioEffect
import com.tingeltangel.videoeditor.core.model.AudioFileFormat
import com.tingeltangel.videoeditor.core.model.Clip
import com.tingeltangel.videoeditor.core.model.EffectType
import com.tingeltangel.videoeditor.core.model.ExportKind
import com.tingeltangel.videoeditor.core.model.ExportResolution
import com.tingeltangel.videoeditor.core.model.ExportSettings
import com.tingeltangel.videoeditor.core.model.FrameRate
import com.tingeltangel.videoeditor.core.model.Keyframe
import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.core.model.MediaType
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.ProjectSettings
import com.tingeltangel.videoeditor.core.model.Srt
import com.tingeltangel.videoeditor.core.model.SubtitleEdits
import com.tingeltangel.videoeditor.core.model.SubtitleStyle
import com.tingeltangel.videoeditor.core.model.TextEdits
import com.tingeltangel.videoeditor.core.model.TextStyle
import com.tingeltangel.videoeditor.core.model.Timeline
import com.tingeltangel.videoeditor.core.model.TimelineOps
import com.tingeltangel.videoeditor.core.model.VideoCodec
import com.tingeltangel.videoeditor.core.model.VideoContainer
import com.tingeltangel.videoeditor.core.model.WavEncoding
import com.tingeltangel.videoeditor.engine.android.AndroidMediaProbe
import com.tingeltangel.videoeditor.engine.android.AudioConformer
import com.tingeltangel.videoeditor.engine.android.export.AndroidExportEngine
import com.tingeltangel.videoeditor.engine.api.ExportResult
import com.tingeltangel.videoeditor.engine.api.ProbeResult
import com.tingeltangel.videoeditor.engine.api.audio.AudioMixer
import com.tingeltangel.videoeditor.engine.api.audio.MixPlan
import com.tingeltangel.videoeditor.engine.api.audio.SourceLookup
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * Exportformate auf dem Gerät: jede angebotene Container/Codec-Kombination (MP4, MOV, MKV, WebM ×
 * H.264/H.265/VP9/AV1) wird exportiert und mit dem System-Demuxer/-Decoder wieder gelesen; reiner
 * Audio-Export als MP3 und WAV (alle Bittiefen, Abtastraten, Kanäle), Vergleich mit dem Mix der
 * Wiedergabe (Lautstärke, Hüllkurve, Effekte, stumme Spur), Texte/Untertitel eingebrannt, SRT.
 */
@RunWith(AndroidJUnit4::class)
class FormatsExportDeviceTest {
    private val context = TestMedia.targetContext
    private val probe = AndroidMediaProbe(context)

    private fun log(line: String) = Log.i("DeviceTest", "Formate: $line")

    private fun asset(file: String, name: String = file): MediaAsset = runBlocking {
        (probe.probe(TestMedia.copy(file, name).toString()) as? ProbeResult.Success)?.asset ?: throw AssertionError("Probe $file")
    }

    private val video by lazy { asset("clip.mp4", "fmt_clip.mp4") }
    private val tone300 by lazy { asset("mix_300.wav", "fmt_300.wav") }
    private val tone700 by lazy { asset("mix_700.mp3", "fmt_700.mp3") }

    /** 2 s: Video auf V1, 300-Hz-Ton auf A1, darüber ein Text. */
    private fun videoProject(): Project {
        var t = TimelineOps.updateTrack(Timeline.default(), "V1") { it.copy(clips = listOf(Clip("v", video.id, video.name, video.type, 0, 2_000_000))) }
        t = TimelineOps.updateTrack(t, "A1") { it.copy(clips = listOf(Clip("a", tone300.id, "Ton", MediaType.AUDIO, 0, 2_000_000))) }
        t = TextEdits.addText(t, "Format", 0, TextStyle(sizePt = 90f, bold = true), 2_000_000) { "t" }.first
        return Project("fmt", "Formate", 0, 0, ProjectSettings(), t, listOf(video, tone300))
    }

    private fun settings(container: VideoContainer, codec: VideoCodec, name: String) = ExportSettings(
        resolution = ExportResolution.CUSTOM, customWidth = 640, customHeight = 360, frameRate = FrameRate.FPS_30,
        container = container, codec = codec, fileName = name,
    )

    private fun export(project: Project, settings: ExportSettings): ExportResult.Success = runBlocking {
        val result = AndroidExportEngine(context, null).export(project, settings)
        (result as? ExportResult.Success) ?: throw AssertionError("Export ${settings.summary} fehlgeschlagen: $result")
    }

    private fun delete(uri: String) = runCatching { context.contentResolver.delete(Uri.parse(uri), null, null) }

    private fun copyLocal(uri: String, name: String): File {
        val f = File(context.cacheDir, name)
        context.contentResolver.openInputStream(Uri.parse(uri))!!.use { input -> f.outputStream().use { input.copyTo(it) } }
        return f
    }

    private fun trackMimes(uri: Uri): List<String> {
        val e = MediaExtractor()
        e.setDataSource(context, uri, null)
        val mimes = (0 until e.trackCount).map { e.getTrackFormat(it).getString(MediaFormat.KEY_MIME)!! }
        e.release()
        return mimes
    }

    // region Video-Container und Codecs

    @Test
    fun everyOfferedContainerAndCodecIsReallyWrittenAndReadable() {
        val engine = AndroidExportEngine(context, null)
        val caps = engine.capabilities()
        log("Gerät: API ${Build.VERSION.SDK_INT}, Encoder ${caps.encoders.map { "${it.codec.label}:${it.name}${if (it.hardware) "(HW)" else ""}" }}, Opus ${caps.opusEncoder}, MP3 ${caps.mp3Encoder}")
        log("Angeboten: ${VideoContainer.entries.joinToString { c -> "${c.label}=${caps.codecsFor(c).joinToString("/") { it.label }}" }}")
        // Pflicht: H.264 in MP4, MOV und MKV (jedes Gerät hat einen H.264-Encoder)
        assertTrue(caps.supports(VideoContainer.MP4, VideoCodec.H264))
        assertTrue(caps.supports(VideoContainer.MOV, VideoCodec.H264))
        assertTrue(caps.supports(VideoContainer.MKV, VideoCodec.H264))
        val project = videoProject()
        for (container in VideoContainer.entries) {
            for (codec in caps.codecsFor(container)) {
                val started = System.currentTimeMillis()
                val r = export(project, settings(container, codec, "Format ${container.label} ${codec.label}"))
                val uri = Uri.parse(r.uri)
                assertTrue(r.displayName, r.displayName.endsWith(".${container.extension}"))
                val mimes = trackMimes(uri)
                assertTrue("$container/$codec Videospur: $mimes", mimes.any { it.equals(codec.mime, ignoreCase = true) })
                val audio = if (container.audioCodec.name == "OPUS") "audio/opus" else "audio/mp4a-latm"
                assertTrue("$container/$codec Tonspur: $mimes", mimes.any { it.equals(audio, ignoreCase = true) })
                // Ein Bild in der Mitte dekodieren
                val retriever = MediaMetadataRetriever()
                retriever.setDataSource(context, uri)
                val frame = retriever.getFrameAtTime(1_000_000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: -1
                retriever.release()
                assertNotNull("$container/$codec Bild dekodierbar", frame)
                assertTrue("$container/$codec Dauer $durationMs ms", abs(durationMs - 2000) <= 150)
                // MOV: QuickTime-Kennung im Dateikopf
                if (container == VideoContainer.MOV) {
                    val local = copyLocal(r.uri, "check.mov")
                    val head = ByteArray(12).also { b -> RandomAccessFile(local, "r").use { it.readFully(b) } }
                    assertEquals("ftyp", String(head, 4, 4, Charsets.ISO_8859_1))
                    assertEquals("qt  ", String(head, 8, 4, Charsets.ISO_8859_1))
                    local.delete()
                }
                if (container == VideoContainer.MKV) {
                    val local = copyLocal(r.uri, "check.mkv")
                    val head = ByteArray(4).also { b -> RandomAccessFile(local, "r").use { it.readFully(b) } }
                    assertEquals("EBML-Kopf", 0x1A45DFA3, ByteBuffer.wrap(head).int)
                    local.delete()
                }
                log("${container.label}/${codec.label}: ${r.displayName} ${r.sizeBytes / 1024} KB, Spuren $mimes, ${durationMs} ms, Encoder ${r.encoder}, ${System.currentTimeMillis() - started} ms")
                delete(r.uri)
            }
        }
        // Nicht passende Kombination wird abgewiesen
        val problem = engine.check(settings(VideoContainer.WEBM, VideoCodec.H264, "x"))
        assertNotNull(problem)
        log("WebM + H.264 abgewiesen: $problem")
    }

    // endregion

    // region Nur Audio

    /** Dekodiert eine Audiodatei (Systemdecoder) zu verschachteltem Float. */
    private fun decode(uri: Uri): Triple<FloatArray, Int, Int> {
        val extractor = MediaExtractor()
        extractor.setDataSource(context, uri, null)
        val index = (0 until extractor.trackCount).first { extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)!!.startsWith("audio/") }
        extractor.selectTrack(index)
        val format = extractor.getTrackFormat(index)
        val codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
        codec.configure(format, null, null, 0)
        codec.start()
        val out = ArrayList<Float>()
        val info = MediaCodec.BufferInfo()
        var inputDone = false
        var rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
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
            if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                rate = codec.outputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                channels = codec.outputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            }
            if (o >= 0) {
                val buffer = codec.getOutputBuffer(o)!!.order(ByteOrder.LITTLE_ENDIAN)
                buffer.position(info.offset)
                val shorts = buffer.asShortBuffer()
                for (k in 0 until info.size / 2) out += shorts.get(k) / 32768f
                codec.releaseOutputBuffer(o, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
            }
        }
        codec.stop(); codec.release(); extractor.release()
        return Triple(out.toFloatArray(), rate, channels)
    }

    private class Wav(val format: Int, val channels: Int, val rate: Int, val bits: Int, val data: ByteArray) {
        val frames get() = data.size / (channels * bits / 8)
        fun sample(frame: Int, channel: Int): Float {
            val bb = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
            val pos = (frame * channels + channel) * (bits / 8)
            return when {
                format == 3 -> bb.getFloat(pos)
                bits == 16 -> bb.getShort(pos) / 32768f
                else -> ((data[pos].toInt() and 0xFF) or ((data[pos + 1].toInt() and 0xFF) shl 8) or (data[pos + 2].toInt() shl 16)) / 8_388_608f
            }
        }
    }

    private fun readWav(uri: String): Wav {
        val bytes = context.contentResolver.openInputStream(Uri.parse(uri))!!.use { it.readBytes() }
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals("RIFF", String(bytes, 0, 4))
        assertEquals("WAVE", String(bytes, 8, 4))
        assertEquals("RIFF-Größe", bytes.size - 8, bb.getInt(4))
        var p = 12
        var fmt: IntArray? = null
        while (p + 8 <= bytes.size) {
            val id = String(bytes, p, 4)
            val size = bb.getInt(p + 4)
            if (id == "fmt ") fmt = intArrayOf(bb.getShort(p + 8).toInt(), bb.getShort(p + 10).toInt(), bb.getInt(p + 12), bb.getShort(p + 22).toInt())
            if (id == "data") return Wav(fmt!![0], fmt[1], fmt[2], fmt[3], bytes.copyOfRange(p + 8, p + 8 + size))
            p += 8 + size + (size and 1)
        }
        throw AssertionError("kein data-Chunk")
    }

    private fun amplitude(get: (Int) -> Float, rate: Int, freq: Double, from: Int, to: Int): Double {
        val coeff = 2 * cos(2 * PI * freq / rate)
        var s1 = 0.0
        var s2 = 0.0
        for (i in from until to) {
            val s0 = get(i) + coeff * s1 - s2
            s2 = s1; s1 = s0
        }
        return 2 * sqrt((s1 * s1 + s2 * s2 - coeff * s1 * s2).coerceAtLeast(0.0)) / (to - from)
    }

    private fun db(x: Double) = if (x <= 1e-9) -180.0 else 20 * log10(x)

    /**
     * 3 s Ton, keine Videospur: A1 300 Hz mit −6 dB und Hüllkurve (0 → −12 dB ab 1,5 s), Kompressor
     * und EQ auf der Spur; A2 700 Hz stumm; Master −2 dB.
     */
    private fun audioProject(): Project {
        var t = TimelineOps.updateTrack(Timeline.default(), "A1") {
            it.copy(
                clips = listOf(
                    Clip(
                        "a1", tone300.id, "300 Hz", MediaType.AUDIO, 0, 3_000_000, gainDb = -6f,
                        keyframes = mapOf(AnimTarget.VOLUME.key to listOf(Keyframe(1_500_000, 0f), Keyframe(2_000_000, -12f))),
                    ),
                ),
                effects = listOf(AudioEffect("eq", EffectType.EQUALIZER), AudioEffect("comp", EffectType.COMPRESSOR)),
            )
        }
        t = TimelineOps.updateTrack(t, "A2") { it.copy(clips = listOf(Clip("a2", tone700.id, "700 Hz", MediaType.AUDIO, 0, 3_000_000)), isMuted = true) }
        t = t.copy(master = t.master.copy(gainDb = -2f))
        return Project("aud", "Nur Ton", 0, 0, ProjectSettings(), t, listOf(tone300, tone700))
    }

    @Test
    fun wavExportIsSampleExactlyThePlaybackMix() {
        val project = audioProject()
        val r = export(project, ExportSettings(kind = ExportKind.AUDIO, audioFormat = AudioFileFormat.WAV, wavEncoding = WavEncoding.FLOAT_32, audioSampleRate = 48_000, audioChannels = AudioChannels.STEREO, fileName = "Mix Referenz"))
        assertTrue(r.audioOnly)
        assertTrue(r.location, r.location.startsWith("Music"))
        val wav = readWav(r.uri)
        assertEquals(3, wav.format)
        assertEquals(32, wav.bits)
        assertEquals(48_000, wav.rate)
        assertEquals(2, wav.channels)
        assertEquals("Länge = Timeline", 3 * 48_000, wav.frames)
        // Derselbe Mix wie bei der Wiedergabe (AudioMixer + MixPlan), Sample für Sample
        val conformer = AudioConformer.shared(context)
        runBlocking { project.mediaPool.forEach { conformer.prepare(it) } }
        val mixer = AudioMixer(48_000, 1024)
        val plan = MixPlan.build(project, 48_000)
        val block = FloatArray(2048)
        var maxDiff = 0f
        var frame = 0
        while (frame < wav.frames) {
            val n = minOf(1024, wav.frames - frame)
            mixer.render(plan, SourceLookup { conformer.source(it) }, frame.toLong(), block, n)
            for (i in 0 until n) for (c in 0 until 2) maxDiff = maxOf(maxDiff, abs(block[i * 2 + c] - wav.sample(frame + i, c)))
            frame += n
        }
        log("WAV 32 Bit Float = Wiedergabe-Mix: größte Abweichung $maxDiff")
        assertTrue("Abweichung zum Wiedergabe-Mix $maxDiff", maxDiff < 1e-5f)
        // Lautstärke und Hüllkurve: vor 1,5 s vs. nach 2 s ≈ 12 dB leiser; 700 Hz (stumm) fehlt
        val l = { i: Int -> wav.sample(i, 0) }
        val early = db(amplitude(l, 48_000, 300.0, 24_000, 72_000))
        val late = db(amplitude(l, 48_000, 300.0, 100_000, 140_000))
        val muted = db(amplitude(l, 48_000, 700.0, 24_000, 72_000))
        log("300 Hz: ${"%.1f".format(early)} dB → ${"%.1f".format(late)} dB (Hüllkurve), 700 Hz stumm: ${"%.1f".format(muted)} dB")
        assertTrue("Hüllkurve −12 dB", (early - late) in 9.0..15.0)
        assertTrue("stumme Spur fehlt", muted < early - 50)
        delete(r.uri)
    }

    @Test
    fun wavAndMp3InAllFormatsWithoutVideo() {
        val project = audioProject()
        assertTrue("keine Videospur belegt", project.timeline.videoTracks.all { it.clips.isEmpty() })
        val reference = export(project, ExportSettings(kind = ExportKind.AUDIO, audioFormat = AudioFileFormat.WAV, wavEncoding = WavEncoding.PCM_16, audioSampleRate = 48_000, fileName = "Ton Referenz"))
        val ref = readWav(reference.uri)
        val refAmp = db(amplitude({ ref.sample(it, 0) }, 48_000, 300.0, 24_000, 72_000))
        delete(reference.uri)
        for ((encoding, rate, channels) in listOf(
            Triple(WavEncoding.PCM_16, 44_100, AudioChannels.STEREO),
            Triple(WavEncoding.PCM_24, 48_000, AudioChannels.MONO),
            Triple(WavEncoding.FLOAT_32, 44_100, AudioChannels.MONO),
        )) {
            val r = export(project, ExportSettings(kind = ExportKind.AUDIO, audioFormat = AudioFileFormat.WAV, wavEncoding = encoding, audioSampleRate = rate, audioChannels = channels, fileName = "Ton ${encoding.name} $rate"))
            val wav = readWav(r.uri)
            assertEquals(encoding.bitsPerSample, wav.bits)
            assertEquals(if (encoding.isFloat) 3 else 1, wav.format)
            assertEquals(rate, wav.rate)
            assertEquals(channels.count, wav.channels)
            assertEquals(3L * rate, wav.frames.toLong())
            val amp = db(amplitude({ wav.sample(it, 0) }, rate, 300.0, rate / 2, rate * 3 / 2))
            log("WAV ${encoding.label} ${rate} Hz ${channels.label}: ${r.sizeBytes / 1024} KB, 300 Hz ${"%.1f".format(amp)} dB (Referenz ${"%.1f".format(refAmp)} dB)")
            assertTrue("Pegel wie Referenz", abs(amp - refAmp) < 0.5)
            delete(r.uri)
        }
        for ((kbps, rate, channels) in listOf(Triple(128, 44_100, AudioChannels.STEREO), Triple(320, 48_000, AudioChannels.STEREO), Triple(192, 48_000, AudioChannels.MONO))) {
            val r = export(project, ExportSettings(kind = ExportKind.AUDIO, audioFormat = AudioFileFormat.MP3, mp3BitrateKbps = kbps, audioSampleRate = rate, audioChannels = channels, fileName = "Ton MP3 $kbps"))
            assertTrue(r.displayName.endsWith(".mp3"))
            val uri = Uri.parse(r.uri)
            assertEquals(listOf("audio/mpeg"), trackMimes(uri))
            val (pcm, decodedRate, decodedChannels) = decode(uri)
            assertEquals(rate, decodedRate)
            assertEquals(channels.count, decodedChannels)
            val seconds = pcm.size / decodedChannels / decodedRate.toDouble()
            val amp = db(amplitude({ pcm[it * decodedChannels] }, rate, 300.0, rate / 2, rate * 3 / 2))
            val bitrate = r.sizeBytes * 8 / 3.0 / 1000
            log("MP3 $kbps kbit/s $rate Hz ${channels.label}: ${r.sizeBytes / 1024} KB (≈ ${"%.0f".format(bitrate)} kbit/s), dekodiert ${"%.3f".format(seconds)} s, 300 Hz ${"%.1f".format(amp)} dB, ${r.encoder}")
            assertTrue("Länge ${seconds}", seconds in 2.95..3.15)
            assertTrue("Bitrate", abs(bitrate - kbps) < kbps * 0.1)
            assertTrue("Pegel wie Referenz", abs(amp - refAmp) < 1.0)
            delete(r.uri)
        }
    }

    // endregion

    // region Texte und Untertitel im Export

    private fun brightCount(pixels: IntArray, w: Int, x0: Int, y0: Int, x1: Int, y1: Int, test: (Int) -> Boolean): Int {
        var n = 0
        for (y in y0 until y1) for (x in x0 until x1) if (test(pixels[y * w + x])) n++
        return n
    }

    @Test
    fun textAndSubtitlesAreBurnedInAndSrtIsWritten() {
        // Schwarzes Bild (keine Videospur), weißer Text in der Mitte, gelber Untertitel unten
        var t = TextEdits.addText(Timeline.default(), "MITTE", 0, TextStyle(sizePt = 120f, bold = true), 2_000_000) { "text" }.first
        t = SubtitleEdits.addSegments(t, listOf(SubtitleEdits.Segment(0, 2_000_000, "Gelber Untertitel"))) { "sub" }!!.first
        t = t.copy(subtitleStyle = SubtitleStyle(TextStyle.SUBTITLE.copy(color = 0xFFFFFF00.toInt(), background = false, sizePt = 80f, bold = true)))
        t = TimelineOps.updateTrack(t, "A1") { it.copy(clips = listOf(Clip("a", tone300.id, "Ton", MediaType.AUDIO, 0, 2_000_000))) }
        val project = Project("txt", "Text Export", 0, 0, ProjectSettings(), t, listOf(tone300))
        fun frame(r: ExportResult.Success): Pair<IntArray, Int> {
            val retriever = MediaMetadataRetriever()
            retriever.setDataSource(context, Uri.parse(r.uri))
            val bmp = retriever.getFrameAtTime(1_000_000, MediaMetadataRetriever.OPTION_CLOSEST)!!
            retriever.release()
            val px = IntArray(bmp.width * bmp.height)
            bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
            return px to bmp.width
        }
        val white = { p: Int -> Color.red(p) > 200 && Color.green(p) > 200 && Color.blue(p) > 200 }
        val yellow = { p: Int -> Color.red(p) > 180 && Color.green(p) > 180 && Color.blue(p) < 90 }
        val burned = export(project, settings(VideoContainer.MP4, VideoCodec.H264, "Untertitel eingebrannt").copy(burnSubtitles = true, exportSrt = true))
        val (a, w) = frame(burned)
        val h = a.size / w
        val textPx = brightCount(a, w, w / 4, h / 3, w * 3 / 4, h * 2 / 3, white)
        val subPx = brightCount(a, w, 0, h * 3 / 4, w, h, yellow)
        log("Eingebrannt: Text $textPx weiße Pixel in der Mitte, Untertitel $subPx gelbe Pixel unten, zusätzlich ${burned.extraFiles}")
        assertTrue("Text im Bild", textPx > 500)
        assertTrue("Untertitel im Bild", subPx > 100)
        val plain = export(project, settings(VideoContainer.MP4, VideoCodec.H264, "Untertitel nicht eingebrannt").copy(burnSubtitles = false))
        val (b, _) = frame(plain)
        val subPlain = brightCount(b, w, 0, h * 3 / 4, w, h, yellow)
        log("Nicht eingebrannt: $subPlain gelbe Pixel unten (Text in der Mitte bleibt: ${brightCount(b, w, w / 4, h / 3, w * 3 / 4, h * 2 / 3, white)})")
        assertTrue("ohne Einbrennen kein Untertitel", subPlain < 20)
        // SRT im Download-Ordner
        assertEquals(1, burned.extraFiles.size)
        val srtName = burned.extraFiles.single().substringAfterLast('/')
        assertTrue(srtName, srtName.endsWith(".srt"))
        if (Build.VERSION.SDK_INT >= 29) {
            val uri = context.contentResolver.query(
                MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), arrayOf(MediaStore.Downloads._ID),
                "${MediaStore.Downloads.DISPLAY_NAME} = ?", arrayOf(srtName), null,
            )?.use { c -> if (c.moveToFirst()) Uri.withAppendedPath(MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), c.getLong(0).toString()) else null }
            assertNotNull("SRT in der Mediathek", uri)
            val text = context.contentResolver.openInputStream(uri!!)!!.use { String(it.readBytes(), Charsets.UTF_8) }.removePrefix("﻿")
            log("SRT-Inhalt: ${text.replace("\r\n", " | ")}")
            assertEquals(Srt.format(SubtitleEdits.subtitles(t)), text)
            context.contentResolver.delete(uri, null, null)
        }
        delete(burned.uri)
        delete(plain.uri)
    }

    // endregion
}
