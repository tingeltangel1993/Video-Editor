package com.tingeltangel.videoeditor

import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tingeltangel.videoeditor.core.model.AudioFileFormat
import com.tingeltangel.videoeditor.core.model.Clip
import com.tingeltangel.videoeditor.core.model.ExportKind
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
import com.tingeltangel.videoeditor.core.model.WavEncoding
import com.tingeltangel.videoeditor.engine.android.AndroidMediaProbe
import com.tingeltangel.videoeditor.engine.android.PreviewEditorEngine
import com.tingeltangel.videoeditor.engine.android.export.AndroidExportEngine
import com.tingeltangel.videoeditor.engine.api.ExportResult
import com.tingeltangel.videoeditor.engine.api.ProbeResult
import com.tingeltangel.videoeditor.engine.api.video.VideoSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sqrt

/**
 * Tempo auf dem Gerät: Bild bei 2× = Quellbild zur doppelten Zeit, Export-Länge halbiert;
 * Ton bei 2× mit „Tonhöhe erhalten“ bleibt bei 700 Hz (Time-Stretch), ohne bei 1400 Hz
 * (Varispeed) – gemessen an exportierten WAV-Dateien über dieselbe Aufbereitung wie die Wiedergabe.
 */
@RunWith(AndroidJUnit4::class)
class SpeedDeviceTest {
    private val context = TestMedia.targetContext
    private val probe = AndroidMediaProbe(context)
    private fun log(line: String) = Log.i("DeviceTest", "Tempo: $line")

    private fun asset(file: String, name: String): MediaAsset = runBlocking {
        (probe.probe(TestMedia.copy(file, name).toString()) as? ProbeResult.Success)?.asset ?: throw AssertionError("Probe $file")
    }

    private fun export(project: Project, settings: ExportSettings): ExportResult.Success = runBlocking {
        val result = AndroidExportEngine(context, null).export(project, settings)
        (result as? ExportResult.Success) ?: throw AssertionError("Export fehlgeschlagen: $result")
    }

    private fun goertzel(x: FloatArray, rate: Int, freq: Double, from: Int, to: Int): Double {
        val c = 2 * cos(2 * PI * freq / rate)
        var s1 = 0.0
        var s2 = 0.0
        for (i in from until to) {
            val s = x[i] + c * s1 - s2
            s2 = s1
            s1 = s
        }
        return sqrt(s1 * s1 + s2 * s2 - c * s1 * s2) / (to - from) * 2
    }

    /** Linker Kanal einer 16-Bit-WAV-Datei und ihre Rate. */
    private fun readWav(uri: String): Pair<FloatArray, Int> {
        val bytes = context.contentResolver.openInputStream(Uri.parse(uri))!!.use { it.readBytes() }
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        var p = 12
        var channels = 2
        var rate = 48_000
        while (p + 8 <= bytes.size) {
            val id = String(bytes, p, 4)
            val size = bb.getInt(p + 4)
            if (id == "fmt ") { channels = bb.getShort(p + 10).toInt(); rate = bb.getInt(p + 12) }
            if (id == "data") {
                val frames = size / 2 / channels
                return FloatArray(frames) { bb.getShort(p + 8 + it * 2 * channels) / 32768f } to rate
            }
            p += 8 + size + (size and 1)
        }
        throw AssertionError("kein data-Chunk")
    }

    @Test
    fun audioAtDoubleSpeedKeepsPitchOrShiftsIt() {
        val tone = asset("mix_700.mp3", "speed_700.mp3")
        val length = minOf(tone.durationUs, 4_000_000)
        fun project(preserve: Boolean): Project {
            var t = TimelineOps.updateTrack(Timeline.default(), "A1") { it.copy(clips = listOf(Clip("ton", tone.id, "Ton", MediaType.AUDIO, 0, length))) }
            t = SpeedEdits.setSpeed(t, setOf("ton"), 2f, FrameRate.FPS_30, preservePitch = preserve)!!
            return Project("speed", "Tempo", 0, 0, ProjectSettings(), t, listOf(tone))
        }
        val settings = ExportSettings(kind = ExportKind.AUDIO, audioFormat = AudioFileFormat.WAV, wavEncoding = WavEncoding.PCM_16, audioSampleRate = 48_000, fileName = "Tempo")
        for (preserve in listOf(true, false)) {
            val started = System.currentTimeMillis()
            val r = export(project(preserve), settings.copy(fileName = "Tempo ${if (preserve) "Tonhoehe" else "Varispeed"}"))
            val (x, rate) = readWav(r.uri)
            val seconds = x.size / rate.toDouble()
            val from = x.size / 4
            val to = x.size * 3 / 4
            val at700 = goertzel(x, rate, 700.0, from, to)
            val at1400 = goertzel(x, rate, 1400.0, from, to)
            log("2× ${if (preserve) "Tonhöhe erhalten" else "Varispeed"}: ${"%.3f".format(seconds)} s (Quelle ${length / 1e6} s), 700 Hz ${"%.3f".format(at700)}, 1400 Hz ${"%.3f".format(at1400)}, ${System.currentTimeMillis() - started} ms")
            assertTrue("halbe Länge", abs(seconds - length / 2e6) < 0.05)
            if (preserve) assertTrue("Tonhöhe bleibt", at700 > 0.05 && at1400 < at700 * 0.2)
            else assertTrue("Tonhöhe verdoppelt", at1400 > 0.05 && at700 < at1400 * 0.2)
            runCatching { context.contentResolver.delete(Uri.parse(r.uri), null, null) }
        }
    }

    private fun diff(a: VideoSnapshot, b: VideoSnapshot): Double {
        var sum = 0L
        for (i in a.argb.indices step 7) {
            val p = a.argb[i]
            val q = b.argb[i]
            for (c in 0..2) sum += abs(((p shr (c * 8)) and 0xFF) - ((q shr (c * 8)) and 0xFF))
        }
        return sum.toDouble() / (a.argb.size / 7 * 3)
    }

    @Test
    fun videoAtDoubleSpeedShowsTheSourceAtTwiceTheTimeAndExportsHalfAsLong() = runBlocking {
        val video = asset("clip.mp4", "speed_clip.mp4")
        val base = Timeline.default()
        val normal = TimelineOps.updateTrack(base, "V1") { it.copy(clips = listOf(Clip("v", video.id, video.name, MediaType.VIDEO, 0, video.durationUs))) }
        val fast = SpeedEdits.setSpeed(normal, setOf("v"), 2f, FrameRate.FPS_30)!!
        val pNormal = Project("n", "1×", 0, 0, ProjectSettings(), normal, listOf(video))
        val pFast = Project("f", "2×", 0, 0, ProjectSettings(), fast, listOf(video))
        withContext(Dispatchers.Main) {
            val engine = PreviewEditorEngine(context)
            try {
                for (at in listOf(400_000L, 900_000L)) {
                    engine.video.load(pNormal)
                    val reference = engine.video.snapshot(at * 2, 320, 180)!!
                    val wrong = engine.video.snapshot(at, 320, 180)!!
                    engine.video.load(pFast)
                    val shown = engine.video.snapshot(at, 320, 180)!!
                    val d = diff(shown, reference)
                    val other = diff(shown, wrong)
                    log("Bild bei ${at / 1000} ms (2×): Abweichung zur Quelle bei ${at * 2 / 1000} ms ${"%.1f".format(d)}, zur Quelle bei ${at / 1000} ms ${"%.1f".format(other)}")
                    assertTrue("2× zeigt die Quelle zur doppelten Zeit", d < 3.0 && d < other)
                }
            } finally {
                engine.release()
            }
        }
        val r = export(pFast, ExportSettings(resolution = ExportResolution.CUSTOM, customWidth = 320, customHeight = 180, frameRate = FrameRate.FPS_30, fileName = "Tempo Video"))
        val retriever = MediaMetadataRetriever()
        retriever.setDataSource(context, Uri.parse(r.uri))
        val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong()
        retriever.release()
        log("Export 2×: $durationMs ms (Quelle ${video.durationUs / 1000} ms, Clip ${fast.findClip("v")!!.durationUs / 1000} ms)")
        assertEquals(fast.findClip("v")!!.durationUs / 1000.0, durationMs.toDouble(), 80.0)
        runCatching { context.contentResolver.delete(Uri.parse(r.uri), null, null) }
        Unit
    }
}
