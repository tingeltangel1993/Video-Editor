package com.tingeltangel.videoeditor

import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tingeltangel.videoeditor.core.model.Clip
import com.tingeltangel.videoeditor.core.model.MasterBus
import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.core.model.MediaType
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.ProjectSettings
import com.tingeltangel.videoeditor.core.model.Timeline
import com.tingeltangel.videoeditor.core.model.TimelineOps
import com.tingeltangel.videoeditor.core.model.AnimProperty
import com.tingeltangel.videoeditor.core.model.Keyframe
import com.tingeltangel.videoeditor.engine.android.AndroidMediaProbe
import com.tingeltangel.videoeditor.engine.android.AudioConformer
import com.tingeltangel.videoeditor.engine.android.PreviewEditorEngine
import com.tingeltangel.videoeditor.engine.api.ProbeResult
import com.tingeltangel.videoeditor.engine.api.audio.ChannelMeter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * Audio-Engine auf dem Gerät mit vier Testtönen unterschiedlicher Frequenz und Herkunft:
 * A1 300 Hz (WAV 44,1 kHz mono → Resampling), A2 700 Hz (MP3), A3 1100 Hz (AAC), A4 1900 Hz
 * (WAV 48 kHz). Jede Frequenz wird im Mix einzeln gemessen (Goertzel) – so lässt sich jede Spur
 * im fertigen Signal nachweisen und jede Einstellung (stumm, solo, Lautstärke, Panorama, Fades,
 * Keyframes, Master) am echten Ausgangssignal prüfen. Dazu Echtzeit-Wiedergabe: Master-Uhr,
 * Synchronisation, Pegel, Latenz, Änderungen und Sprünge während der Wiedergabe.
 * Der Master läuft hier ohne Effektkette (reiner Mischpfad); Effekte: [AudioEffectsDeviceTest].
 */
@RunWith(AndroidJUnit4::class)
class AudioEngineDeviceTest {

    private val context = TestMedia.targetContext
    private val probe = AndroidMediaProbe(context)
    private val rate = AudioConformer.MIX_SAMPLE_RATE
    private val freqs = mapOf("A1" to 300.0, "A2" to 700.0, "A3" to 1100.0, "A4" to 1900.0)

    private fun asset(file: String): MediaAsset = runBlocking {
        (probe.probe(TestMedia.copy(file).toString()) as? ProbeResult.Success)?.asset ?: throw AssertionError("Probe $file")
    }

    private val assets by lazy {
        mapOf("A1" to asset("mix_300.wav"), "A2" to asset("mix_700.mp3"), "A3" to asset("mix_1100.aac"), "A4" to asset("mix_1900.wav"))
    }

    private fun clip(trackId: String, startUs: Long = 0L, configure: (Clip) -> Clip = { it }): Clip {
        val a = assets.getValue(trackId)
        return configure(Clip("c-$trackId", a.id, a.name, MediaType.AUDIO, startUs, 3_500_000))
    }

    private fun project(
        clips: Map<String, Clip> = freqs.keys.associateWith { clip(it) },
        master: MasterBus = MasterBus(effects = emptyList()),
        tracks: (Timeline) -> Timeline = { it },
    ): Project {
        var t = Timeline.default().copy(master = master)
        for ((id, c) in clips) t = TimelineOps.updateTrack(t, id) { it.copy(clips = listOf(c)) }
        return Project("p", "Audio", 0, 0, ProjectSettings(), tracks(t), assets.values.toList())
    }

    /** Amplitude einer Frequenz (Goertzel) in einem Zeitfenster, Kanal 0 = links, 1 = rechts. */
    private fun amplitude(samples: FloatArray, freq: Double, fromS: Double, toS: Double, channel: Int = 0): Double {
        val from = (fromS * rate).toInt()
        val to = (toS * rate).toInt()
        val n = to - from
        val coeff = 2 * cos(2 * PI * freq / rate)
        var s1 = 0.0
        var s2 = 0.0
        for (i in from until to) {
            val s0 = samples[i * 2 + channel] + coeff * s1 - s2
            s2 = s1
            s1 = s0
        }
        val power = s1 * s1 + s2 * s2 - coeff * s1 * s2
        return 2 * sqrt(power.coerceAtLeast(0.0)) / n
    }

    private fun db(x: Double) = if (x <= 1e-9) -180.0 else 20 * log10(x)

    private fun near(what: String, expectedDb: Double, actualDb: Double, tolerance: Double = 0.5) =
        assertTrue("$what: erwartet ${"%.1f".format(expectedDb)} dB, gemessen ${"%.1f".format(actualDb)} dB", abs(expectedDb - actualDb) <= tolerance)

    private suspend fun <T> onMain(block: suspend (PreviewEditorEngine) -> T): T = withContext(Dispatchers.Main) {
        val engine = PreviewEditorEngine(context)
        try {
            block(engine)
        } finally {
            engine.release()
        }
    }

    @Test
    fun conformsAllFormatsToMixRate(): Unit = runBlocking {
        val conformer = AudioConformer.shared(context)
        val files = listOf("mix_300.wav", "mix_700.mp3", "mix_1100.aac", "mix_1900.wav", "clip.mp4", "voice.aac", "song.mp3", "tone.wav")
        for (file in files) {
            val a = asset(file)
            val started = SystemClock.elapsedRealtime()
            val source = conformer.prepare(a)
            assertNotNull("$file aufbereitet", source)
            val seconds = source!!.frames.toDouble() / rate
            Log.i("DeviceTest", "Aufbereitet $file: ${source.frames} Frames = ${"%.3f".format(seconds)} s (Datei ${a.durationUs / 1000} ms) in ${SystemClock.elapsedRealtime() - started} ms")
            assertTrue("$file Länge ($seconds s vs ${a.durationUs / 1e6} s)", abs(seconds - a.durationUs / 1e6) < 0.06)
        }
    }

    @Test
    fun offlineMixContainsEveryTrackAndRespectsEverySetting(): Unit = runBlocking {
        onMain { engine ->
            val mixer = engine.mixer
            assertEquals(4, mixer.awaitPrepared(project()))
            // Referenz: jede Spur allein
            val reference = freqs.mapValues { (id, f) ->
                val solo = mixer.renderOffline(project(clips = mapOf(id to clip(id))), 0, 3_000_000)
                db(amplitude(solo, f, 1.0, 2.0))
            }
            Log.i("DeviceTest", "Referenzpegel: $reference")
            reference.forEach { (id, level) -> assertTrue("$id hörbar ($level dB)", level > -30) }

            fun levels(p: Project, from: Double = 1.0, to: Double = 2.0, channel: Int = 0): Map<String, Double> {
                val out = mixer.renderOffline(p, 0, 3_600_000)
                return freqs.mapValues { (_, f) -> db(amplitude(out, f, from, to, channel)) }
            }

            // Alle vier gleichzeitig: jede Frequenz in voller Höhe im Mix
            val mix = levels(project())
            freqs.keys.forEach { near("Mix $it", reference.getValue(it), mix.getValue(it)) }
            Log.i("DeviceTest", "Vier Spuren gleichzeitig: $mix")

            // Stumm: nur A2 verschwindet
            val muted = levels(project { TimelineOps.updateTrack(it, "A2") { t -> t.copy(isMuted = true) } })
            assertTrue("A2 stumm (${muted["A2"]})", muted.getValue("A2") < reference.getValue("A2") - 60)
            listOf("A1", "A3", "A4").forEach { near("$it unverändert bei A2 stumm", reference.getValue(it), muted.getValue(it)) }

            // Solo: nur A3
            val solo = levels(project { TimelineOps.updateTrack(it, "A3") { t -> t.copy(isSolo = true) } })
            near("A3 solo", reference.getValue("A3"), solo.getValue("A3"))
            listOf("A1", "A2", "A4").forEach { assertTrue("$it bei Solo A3 still", solo.getValue(it) < reference.getValue(it) - 60) }

            // Spur-Lautstärke und Clip-Lautstärke
            val volume = levels(
                project(clips = freqs.keys.associateWith { id -> if (id == "A1") clip(id) { it.copy(gainDb = -12f) } else clip(id) }) {
                    TimelineOps.updateTrack(it, "A4") { t -> t.copy(volume = 0.5f) }
                },
            )
            near("A4 Spur 50 %", reference.getValue("A4") - 6.02, volume.getValue("A4"), 0.3)
            near("A1 Clip −12 dB", reference.getValue("A1") - 12, volume.getValue("A1"), 0.3)
            near("A2 unverändert", reference.getValue("A2"), volume.getValue("A2"))

            // Panorama: A1 ganz links → rechts still, links voll
            val panned = project { TimelineOps.updateTrack(it, "A1") { t -> t.copy(pan = -1f) } }
            val left = levels(panned, channel = 0)
            val right = levels(panned, channel = 1)
            near("A1 links", reference.getValue("A1"), left.getValue("A1"))
            assertTrue("A1 rechts still (${right["A1"]})", right.getValue("A1") < reference.getValue("A1") - 60)
            near("A2 rechts unverändert", reference.getValue("A2"), right.getValue("A2"))

            // Master: −6 dB auf alles, stumm = Stille
            val master = levels(project(master = MasterBus(gainDb = -6f, effects = emptyList())))
            freqs.keys.forEach { near("Master −6 dB $it", reference.getValue(it) - 6, master.getValue(it), 0.3) }
            val silent = mixer.renderOffline(project(master = MasterBus(isMuted = true)), 0, 1_000_000)
            assertTrue("Master stumm", silent.all { it == 0f })

            // Fade-In (1 s) auf A4: am Anfang leise, danach voll
            val faded = project(clips = mapOf("A4" to clip("A4") { it.copy(fadeInUs = 1_000_000, fadeOutUs = 500_000) }))
            val fadeStart = levels(faded, 0.05, 0.15).getValue("A4")
            val fadeFull = levels(faded, 1.5, 2.5).getValue("A4")
            val fadeEnd = levels(faded, 3.4, 3.48).getValue("A4")
            Log.i("DeviceTest", "Fade A4: Anfang $fadeStart, Mitte $fadeFull, Ende $fadeEnd dB")
            assertTrue("Fade-In leise am Anfang", fadeStart < reference.getValue("A4") - 12)
            near("nach Fade-In voll", reference.getValue("A4"), fadeFull)
            assertTrue("Fade-Out leise am Ende", fadeEnd < reference.getValue("A4") - 10)

            // Keyframes auf A1: 0 dB bis 1 s, Rampe auf −20 dB bei 1,5 s, danach gehalten
            val keyed = project(
                clips = mapOf("A1" to clip("A1") { it.copy(keyframes = mapOf(AnimProperty.VOLUME.key to listOf(Keyframe(1_000_000, 0f), Keyframe(1_500_000, -20f)))) }),
            )
            near("Keyframe vorher", reference.getValue("A1"), levels(keyed, 0.2, 0.9).getValue("A1"))
            near("Keyframe −20 dB", reference.getValue("A1") - 20, levels(keyed, 2.0, 2.8).getValue("A1"), 0.5)

            // Samplegenauer Start: A4 (WAV, ohne Encoder-Vorlauf) beginnt bei genau 0,5 s
            val late = mixer.renderOffline(project(clips = mapOf("A4" to clip("A4", startUs = 500_000))), 0, 1_000_000)
            val first = (0 until late.size / 2).first { abs(late[it * 2 + 1]) > 1e-4f }
            Log.i("DeviceTest", "Erstes Sample von A4: Frame $first (erwartet ${rate / 2})")
            assertTrue("Start bei Frame ${rate / 2} ± 2 (war $first)", abs(first - rate / 2) <= 2)
        }
    }

    @Test
    fun realtimePlaybackOfFourTracksIsSynchronousAndLive(): Unit = runBlocking {
        onMain { engine ->
            val mixer = engine.mixer
            var p = project()
            mixer.awaitPrepared(p)
            engine.playback.load(p)
            engine.audio.load(p)

            engine.playback.play()
            delay(400)
            val c0 = engine.playback.state.value.positionUs
            val w0 = SystemClock.elapsedRealtimeNanos()
            delay(1_500)
            val c1 = engine.playback.state.value.positionUs
            val w1 = SystemClock.elapsedRealtimeNanos()
            val ratio = (c1 - c0) / ((w1 - w0) / 1_000.0)
            val meters = engine.audio.mixerMeters.value
            val status = engine.audio.status.value
            val clock = mixer.clockUs()
            Log.i("DeviceTest", "Echtzeit: Uhr ${c0 / 1000}→${c1 / 1000} ms, Verhältnis ${"%.3f".format(ratio)}, Pegel ${meters.tracks.mapValues { "%.1f".format(it.value.peakDb) }}, Master ${"%.1f".format(meters.master.peakDb)}, Status $status")
            assertTrue("Uhr läuft in Echtzeit ($ratio)", ratio in 0.93..1.07)
            freqs.keys.forEach { id -> assertTrue("$id spielt (${meters.tracks[id]?.peakDb})", (meters.tracks[id]?.peakDb ?: -90f) > -40f) }
            assertTrue("Master-Pegel", meters.master.peakDb > -30f)
            assertTrue("läuft", status.running)
            assertTrue("Latenz gemessen (${status.outputLatencyMs} ms)", status.outputLatencyMs in 1..300)
            assertNotNull(clock)
            assertTrue("Bild folgt der Audio-Uhr", abs(engine.playback.state.value.positionUs - clock!!) < 40_000)

            // A2 während der Wiedergabe stumm schalten: nur A2 verstummt
            p = project { TimelineOps.updateTrack(it, "A2") { t -> t.copy(isMuted = true) } }
            engine.audio.load(p)
            delay(250)
            val afterMute = engine.audio.mixerMeters.value
            Log.i("DeviceTest", "Nach Stummschalten A2: ${afterMute.tracks.mapValues { "%.1f".format(it.value.peakDb) }}")
            assertTrue("A2 still", (afterMute.tracks["A2"]?.peakDb ?: -90f) <= ChannelMeter.SILENCE_DB + 1)
            assertTrue("A1 spielt weiter", (afterMute.tracks["A1"]?.peakDb ?: -90f) > -40f)

            // Sprung während der Wiedergabe
            engine.playback.seekTo(500_000)
            delay(150)
            val afterSeek = engine.playback.state.value.positionUs
            Log.i("DeviceTest", "Nach Sprung auf 500 ms: ${afterSeek / 1000} ms")
            assertTrue("Sprung übernommen ($afterSeek)", afterSeek in 450_000..800_000)

            // Pause hält die Uhr an
            engine.playback.pause()
            val paused = engine.playback.state.value.positionUs
            delay(300)
            assertEquals(paused, engine.playback.state.value.positionUs)
            assertTrue("gestoppt", !engine.audio.status.value.running)
            Log.i("DeviceTest", "Aussetzer insgesamt: ${engine.audio.status.value.underruns}")
        }
    }
}
