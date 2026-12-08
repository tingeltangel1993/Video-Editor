package com.tingeltangel.videoeditor

import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tingeltangel.videoeditor.core.model.AudioEffect
import com.tingeltangel.videoeditor.core.model.Clip
import com.tingeltangel.videoeditor.core.model.EffectTargets
import com.tingeltangel.videoeditor.core.model.EffectType
import com.tingeltangel.videoeditor.core.model.EqBand
import com.tingeltangel.videoeditor.core.model.EqBandType
import com.tingeltangel.videoeditor.core.model.Equalizer
import com.tingeltangel.videoeditor.core.model.MasterBus
import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.core.model.MediaType
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.ProjectSettings
import com.tingeltangel.videoeditor.core.model.Timeline
import com.tingeltangel.videoeditor.core.model.TimelineOps
import com.tingeltangel.videoeditor.engine.android.AndroidMediaProbe
import com.tingeltangel.videoeditor.engine.android.AudioConformer
import com.tingeltangel.videoeditor.engine.android.PreviewEditorEngine
import com.tingeltangel.videoeditor.engine.api.ProbeResult
import com.tingeltangel.videoeditor.engine.api.audio.MixerMeters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * Effekte am echten Signal der Audio-Engine: aufbereitete Testdateien (WAV/MP3/AAC) werden mit
 * Effektketten gemischt und gemessen (Goertzel/RMS) – jeder Effekt muss das Signal nachweisbar
 * verändern. Dazu Reihenfolge, Latenzausgleich, Master-Kette, Rechenzeit schwerer Ketten und
 * Echtzeit-Wiedergabe mit Effekten ohne Aussetzer, auch während an Reglern gedreht wird.
 */
@RunWith(AndroidJUnit4::class)
class AudioEffectsDeviceTest {

    private val context = TestMedia.targetContext
    private val probe = AndroidMediaProbe(context)
    private val rate = AudioConformer.MIX_SAMPLE_RATE
    private val freqs = mapOf("A1" to 300.0, "A2" to 700.0, "A3" to 1100.0, "A4" to 1900.0)
    private val dry = MasterBus(effects = emptyList())

    private fun asset(file: String): MediaAsset = runBlocking {
        (probe.probe(TestMedia.copy(file).toString()) as? ProbeResult.Success)?.asset ?: throw AssertionError("Probe $file")
    }

    private val assets by lazy {
        mapOf(
            "A1" to asset("mix_300.wav"), "A2" to asset("mix_700.mp3"), "A3" to asset("mix_1100.aac"), "A4" to asset("mix_1900.wav"),
            "noisy" to asset("fx_noisy_voice.wav"), "sibilant" to asset("fx_sibilant.wav"),
        )
    }

    private fun clip(trackId: String, asset: String = trackId, startUs: Long = 0L, durationUs: Long = 3_500_000): Clip {
        val a = assets.getValue(asset)
        return Clip("c-$trackId", a.id, a.name, MediaType.AUDIO, startUs, durationUs)
    }

    private fun project(
        clips: Map<String, Clip> = freqs.keys.associateWith { clip(it) },
        master: MasterBus = dry,
        effects: Map<String, List<AudioEffect>> = emptyMap(),
    ): Project {
        var t = Timeline.default().copy(master = master)
        for ((id, c) in clips) t = TimelineOps.updateTrack(t, id) { it.copy(clips = listOf(c), effects = effects[id] ?: emptyList()) }
        return Project("p", "Effekte", 0, 0, ProjectSettings(), t, assets.values.toList())
    }

    private fun amplitude(samples: FloatArray, freq: Double, fromS: Double, toS: Double, channel: Int = 0): Double {
        val from = (fromS * rate).toInt()
        val to = (toS * rate).toInt()
        val coeff = 2 * cos(2 * PI * freq / rate)
        var s1 = 0.0
        var s2 = 0.0
        for (i in from until to) {
            val s0 = samples[i * 2 + channel] + coeff * s1 - s2
            s2 = s1
            s1 = s0
        }
        val power = s1 * s1 + s2 * s2 - coeff * s1 * s2
        return 2 * sqrt(power.coerceAtLeast(0.0)) / (to - from)
    }

    private fun rmsDb(samples: FloatArray, fromS: Double, toS: Double): Double {
        var sum = 0.0
        val from = (fromS * rate).toInt()
        val to = (toS * rate).toInt()
        for (i in from * 2 until to * 2) sum += samples[i] * samples[i]
        return 10 * log10((sum / ((to - from) * 2)).coerceAtLeast(1e-18))
    }

    private fun db(x: Double) = if (x <= 1e-9) -180.0 else 20 * log10(x)

    private fun f1(x: Double) = "%.1f".format(x)

    private fun near(what: String, expectedDb: Double, actualDb: Double, tolerance: Double) =
        assertTrue("$what: erwartet ${f1(expectedDb)} dB, gemessen ${f1(actualDb)} dB", abs(expectedDb - actualDb) <= tolerance)

    private suspend fun <T> onMain(block: suspend (PreviewEditorEngine) -> T): T = withContext(Dispatchers.Main) {
        val engine = PreviewEditorEngine(context)
        try {
            block(engine)
        } finally {
            engine.release()
        }
    }

    private fun fx(type: EffectType, id: String = type.name.lowercase(), vararg params: Pair<String, Float>) =
        AudioEffect(id, type, params = type.defaults + params.toMap())

    @Test
    fun everyEffectChangesTheRealSignal(): Unit = runBlocking {
        onMain { engine ->
            val mixer = engine.mixer
            mixer.awaitPrepared(project(clips = assets.keys.filter { it in freqs }.associateWith { clip(it) }))
            mixer.awaitPrepared(project(clips = mapOf("A1" to clip("A1", "noisy"), "A2" to clip("A2", "sibilant"))))
            fun log(line: String) = Log.i("DeviceTest", "Effekte: $line")
            fun levels(p: Project, from: Double = 1.0, to: Double = 2.0, channel: Int = 0): Map<String, Double> {
                val out = mixer.renderOffline(p, 0, 3_600_000)
                return freqs.mapValues { (_, f) -> db(amplitude(out, f, from, to, channel)) }
            }
            val reference = levels(project())
            log("Referenz ohne Effekte: ${reference.mapValues { f1(it.value) }}")

            // EQ: Glocke −12 dB bei 1100 Hz auf A3, Low Cut 1 kHz/48 dB auf A1 – A2/A4 unberührt
            val eqA3 = AudioEffect("eq", EffectType.EQUALIZER, eq = Equalizer(listOf(EqBand(EqBandType.PEAK, 1_100f, gainDb = -12f, q = 2f))))
            val eqA1 = AudioEffect("eq", EffectType.EQUALIZER, eq = Equalizer(listOf(EqBand(EqBandType.LOW_CUT, 1_000f, slope = 48))))
            val eq = levels(project(effects = mapOf("A3" to listOf(eqA3), "A1" to listOf(eqA1))))
            log("EQ: A3 −12 dB-Glocke → ${f1(eq.getValue("A3") - reference.getValue("A3"))} dB, A1 Low Cut → ${f1(eq.getValue("A1") - reference.getValue("A1"))} dB")
            near("EQ-Glocke A3", reference.getValue("A3") - 12, eq.getValue("A3"), 1.0)
            assertTrue("Low Cut A1 (${eq["A1"]})", eq.getValue("A1") < reference.getValue("A1") - 40)
            near("A2 unverändert", reference.getValue("A2"), eq.getValue("A2"), 0.5)
            near("A4 unverändert", reference.getValue("A4"), eq.getValue("A4"), 0.5)

            // Compressor auf A2: Pegel über −30 dB wird 4:1 verringert
            val comp = levels(project(effects = mapOf("A2" to listOf(fx(EffectType.COMPRESSOR, "c", "threshold" to -30f, "ratio" to 4f, "knee" to 0f)))))
            val over = reference.getValue("A2") + 30
            log("Compressor A2: Eingang ${f1(reference.getValue("A2"))} dB → ${f1(comp.getValue("A2"))} dB (erwartet ${f1(-30 + over / 4)})")
            near("Compressor 4:1", -30 + over / 4, comp.getValue("A2"), 1.5)

            // Distortion auf A2: 3. Harmonische (2100 Hz) entsteht
            val distOut = mixer.renderOffline(project(clips = mapOf("A2" to clip("A2")), effects = mapOf("A2" to listOf(fx(EffectType.DISTORTION, "d", "drive" to 24f)))), 0, 3_000_000)
            val dryOut = mixer.renderOffline(project(clips = mapOf("A2" to clip("A2"))), 0, 3_000_000)
            val h3 = db(amplitude(distOut, 2_100.0, 1.0, 2.0)) - db(amplitude(distOut, 700.0, 1.0, 2.0))
            val h3Dry = db(amplitude(dryOut, 2_100.0, 1.0, 2.0)) - db(amplitude(dryOut, 700.0, 1.0, 2.0))
            log("Distortion A2: 3. Harmonische ${f1(h3)} dB (ohne Effekt ${f1(h3Dry)} dB)")
            assertTrue("Oberwellen", h3 > -25 && h3Dry < -50)

            // Stereo Width 0 % im Master: ganz links gepanntes A1 wird mono (links = rechts)
            val wide = project(clips = mapOf("A1" to clip("A1")), master = MasterBus(effects = listOf(fx(EffectType.STEREO_WIDTH, "w", "width" to 0f))))
            val monoMaster = wide.copy(timeline = TimelineOps.updateTrack(wide.timeline, "A1") { t -> t.copy(pan = -1f) })
            val ml = levels(monoMaster, channel = 0).getValue("A1")
            val mr = levels(monoMaster, channel = 1).getValue("A1")
            log("Stereo Width 0 % im Master nach Panorama ganz links: L ${f1(ml)} dB, R ${f1(mr)} dB")
            near("Master-Breite 0 %: L = R", ml, mr, 0.1)
            near("Mono-Summe −6 dB je Seite", reference.getValue("A1") - 6.02, ml, 0.5)

            // Reverb: Hallfahne nach dem Clipende (A4 endet bei 1,5 s)
            val reverb = project(clips = mapOf("A4" to clip("A4", durationUs = 1_500_000)), effects = mapOf("A4" to listOf(fx(EffectType.REVERB, "r", "size" to 85f, "mix" to 40f))))
            val tail = rmsDb(mixer.renderOffline(reverb, 0, 3_000_000), 1.65, 2.2)
            val noTail = rmsDb(mixer.renderOffline(project(clips = mapOf("A4" to clip("A4", durationUs = 1_500_000))), 0, 3_000_000), 1.65, 2.2)
            log("Reverb: Pegel 0,15–0,7 s nach Clipende ${f1(tail)} dB (ohne Hall ${f1(noTail)} dB)")
            assertTrue("Hallfahne", tail > -55 && noTail < -100)

            // Delay 500 ms, 50 % Mix, kein Feedback: Echo nach Clipende mit halber Amplitude
            val delayP = project(
                clips = mapOf("A4" to clip("A4", durationUs = 1_000_000)),
                effects = mapOf("A4" to listOf(fx(EffectType.DELAY, "e", "time" to 500f, "feedback" to 0f, "mix" to 50f, "tone" to 20_000f))),
            )
            val delayed = mixer.renderOffline(delayP, 0, 2_500_000)
            val direct = db(amplitude(delayed, 1_900.0, 0.2, 0.45))
            val echo = db(amplitude(delayed, 1_900.0, 1.1, 1.4))
            val after = db(amplitude(delayed, 1_900.0, 1.6, 2.4))
            log("Delay 500 ms: direkt ${f1(direct)} dB, Echo nach Clipende ${f1(echo)} dB, danach ${f1(after)} dB")
            near("Echo = Direktsignal (je 50 %)", direct, echo, 1.0)
            assertTrue("nach dem Echo still", after < direct - 60)

            // Noise Reduction und Noise Gate an verrauschter Sprache (Rauschen −37 dBFS, Silben ab 2 s)
            fun noisy(vararg effects: AudioEffect) =
                mixer.renderOffline(project(clips = mapOf("A1" to clip("A1", "noisy", durationUs = 4_000_000)), effects = mapOf("A1" to effects.toList())), 0, 4_000_000)
            val raw = noisy()
            val nr = noisy(fx(EffectType.NOISE_REDUCTION, "n", "reduction" to 20f))
            val gate = noisy(fx(EffectType.NOISE_GATE, "g", "threshold" to -30f, "range" to -40f))
            val noiseRaw = rmsDb(raw, 1.2, 1.9)
            val noiseNr = rmsDb(nr, 1.2, 1.9)
            val noiseGate = rmsDb(gate, 1.2, 1.9)
            val toneRaw = db(amplitude(raw, 1_100.0, 3.05, 3.2))
            val toneNr = db(amplitude(nr, 1_100.0, 3.05, 3.2))
            val toneGate = db(amplitude(gate, 1_100.0, 3.05, 3.2))
            log("Noise Reduction: Rauschen ${f1(noiseRaw)} → ${f1(noiseNr)} dB, Ton ${f1(toneRaw)} → ${f1(toneNr)} dB")
            log("Noise Gate: Rauschen ${f1(noiseRaw)} → ${f1(noiseGate)} dB, Ton ${f1(toneRaw)} → ${f1(toneGate)} dB")
            assertTrue("NR senkt Rauschen ≥ 12 dB", noiseNr < noiseRaw - 12)
            near("NR erhält Sprache", toneRaw, toneNr, 2.0)
            assertTrue("Gate senkt Rauschen ≥ 30 dB", noiseGate < noiseRaw - 30)
            near("Gate erhält Sprache", toneRaw, toneGate, 1.0)

            // De-Esser: 7-kHz-Zischen in jedem zweiten Viertelsekundenabschnitt, 200-Hz-Stimme
            fun sib(vararg effects: AudioEffect) =
                mixer.renderOffline(project(clips = mapOf("A2" to clip("A2", "sibilant", durationUs = 3_000_000)), effects = mapOf("A2" to effects.toList())), 0, 3_000_000)
            val sRaw = sib()
            val sDe = sib(fx(EffectType.DE_ESSER, "s", "frequency" to 7_000f, "threshold" to -35f, "range" to 12f))
            val essRaw = db(amplitude(sRaw, 7_000.0, 1.3, 1.45))
            val essDe = db(amplitude(sDe, 7_000.0, 1.3, 1.45))
            val bodyRaw = db(amplitude(sRaw, 200.0, 1.0, 1.25))
            val bodyDe = db(amplitude(sDe, 200.0, 1.0, 1.25))
            log("De-Esser: Zischlaut ${f1(essRaw)} → ${f1(essDe)} dB, Stimme ohne Zischen ${f1(bodyRaw)} → ${f1(bodyDe)} dB")
            assertTrue("Zischlaut ≥ 6 dB leiser", essDe < essRaw - 6)
            near("Stimme unverändert", bodyRaw, bodyDe, 0.5)

            // Master-Kette: Compressor senkt die Summe, Limiter hält die Obergrenze (−6 dBFS)
            val masterChain = MasterBus(
                effects = listOf(
                    fx(EffectType.EQUALIZER, "master-eq"),
                    fx(EffectType.COMPRESSOR, "master-comp", "threshold" to -24f, "ratio" to 3f),
                    fx(EffectType.LIMITER, "master-limiter", "ceiling" to -6f, "input" to 6f),
                ),
            )
            val mastered = mixer.renderOffline(project(master = masterChain), 0, 3_600_000)
            val peak = (mastered.size / 4 until mastered.size).maxOf { abs(mastered[it]) }
            log("Master-Kette: Spitze ${f1(db(peak.toDouble()))} dBFS (Grenze −6 dBFS)")
            assertTrue("Limiter-Grenze", peak <= 0.5013f)

            // Reihenfolge: Distortion → Gate öffnet, Gate → Distortion bleibt still (A2 leise)
            val quietA2 = project(clips = mapOf("A2" to clip("A2")))
            val quiet = quietA2.copy(timeline = TimelineOps.updateTrack(quietA2.timeline, "A2") { it.copy(clips = it.clips.map { c -> c.copy(gainDb = -24f) }) })
            fun order(vararg effects: AudioEffect) = quiet.copy(timeline = TimelineOps.updateTrack(quiet.timeline, "A2") { it.copy(effects = effects.toList()) })
            val d = fx(EffectType.DISTORTION, "d", "drive" to 30f, "output" to 0f)
            val g = fx(EffectType.NOISE_GATE, "g", "threshold" to -20f, "range" to -80f)
            val distFirst = db(amplitude(mixer.renderOffline(order(d, g), 0, 2_000_000), 700.0, 1.0, 1.8))
            val gateFirst = db(amplitude(mixer.renderOffline(order(g, d), 0, 2_000_000), 700.0, 1.0, 1.8))
            log("Reihenfolge: Distortion→Gate ${f1(distFirst)} dB, Gate→Distortion ${f1(gateFirst)} dB")
            assertTrue("Reihenfolge wirkt", distFirst > gateFirst + 40)

            // Latenzausgleich: Noise Reduction (512) + Limiter (72) – A4 beginnt trotzdem bei 0,5 s
            val pdc = project(
                clips = mapOf("A4" to clip("A4", startUs = 500_000)),
                master = MasterBus(),
                effects = mapOf("A4" to listOf(fx(EffectType.NOISE_REDUCTION, "n", "reduction" to 0f))),
            )
            val late = mixer.renderOffline(pdc, 0, 1_000_000)
            val first = (0 until late.size / 2).first { abs(late[it * 2 + 1]) > 1e-3f }
            log("Latenzausgleich: erstes Sample bei Frame $first (Clipstart ${rate / 2}, Effektlatenz 584 Frames)")
            assertTrue("Start trotz Effektlatenz bei 0,5 s (±64 Frames): $first", abs(first - rate / 2) <= 64)
        }
    }

    @Test
    fun heavyEffectChainsRunInRealTime(): Unit = runBlocking {
        onMain { engine ->
            val mixer = engine.mixer
            val full = Equalizer(
                listOf(
                    EqBand(EqBandType.LOW_CUT, 60f, slope = 24), EqBand(EqBandType.LOW_SHELF, 150f, gainDb = 2f),
                    EqBand(EqBandType.PEAK, 400f, gainDb = -2f, q = 1f), EqBand(EqBandType.PEAK, 1_500f, gainDb = 1f, q = 1f),
                    EqBand(EqBandType.PEAK, 4_500f, gainDb = 2f, q = 1f), EqBand(EqBandType.HIGH_SHELF, 9_000f, gainDb = 1f),
                    EqBand(EqBandType.HIGH_CUT, 18_000f, slope = 48),
                ),
            )
            fun heavyChain(eqGain: Float = 2f) = listOf(
                AudioEffect("eq", EffectType.EQUALIZER, eq = full.copy(bands = full.bands.mapIndexed { i, b -> if (i == 4) b.copy(gainDb = eqGain) else b })),
                fx(EffectType.NOISE_GATE, "gate", "threshold" to -70f),
                fx(EffectType.NOISE_REDUCTION, "nr", "reduction" to 10f),
                fx(EffectType.COMPRESSOR, "comp", "threshold" to -30f),
                fx(EffectType.DE_ESSER, "deess"),
                fx(EffectType.DISTORTION, "dist", "drive" to 3f, "output" to 0f, "mix" to 30f),
                fx(EffectType.DELAY, "delay", "mix" to 15f),
                fx(EffectType.REVERB, "reverb", "mix" to 15f),
                fx(EffectType.STEREO_WIDTH, "width", "width" to 120f),
            )
            val master = MasterBus(
                effects = listOf(
                    AudioEffect("master-eq", EffectType.EQUALIZER, eq = full),
                    fx(EffectType.COMPRESSOR, "master-comp", "threshold" to -20f),
                    fx(EffectType.LIMITER, "master-limiter"),
                ),
            )
            fun heavy(eqGain: Float = 2f) = project(master = master, effects = freqs.keys.associateWith { heavyChain(eqGain) })
            var p = heavy()
            mixer.awaitPrepared(p)

            // Rechenzeit: 4 Spuren × 9 Effekte + Master-Kette, 10 s offline
            mixer.renderOffline(p, 0, 1_000_000) // Aufwärmen (JIT)
            val started = SystemClock.elapsedRealtimeNanos()
            mixer.renderOffline(p, 0, 10_000_000)
            val elapsedMs = (SystemClock.elapsedRealtimeNanos() - started) / 1e6
            val load = elapsedMs / 10_000.0 * 100
            val dryStarted = SystemClock.elapsedRealtimeNanos()
            mixer.renderOffline(project(), 0, 10_000_000)
            val dryMs = (SystemClock.elapsedRealtimeNanos() - dryStarted) / 1e6
            val line = "Rechenzeit 10 s Audio: mit 4×9 Effekten + Master-Kette ${"%.0f".format(elapsedMs)} ms (CPU-Last ${"%.1f".format(load)} % eines Kerns), ohne Effekte ${"%.0f".format(dryMs)} ms"
            Log.i("DeviceTest", "Effekte: $line")
            assertTrue("Effektkette deutlich schneller als Echtzeit ($load %)", load < 50)

            // Echtzeit-Wiedergabe mit allen Effekten; währenddessen 40 Reglerbewegungen (EQ-Gain)
            engine.playback.load(p)
            engine.audio.load(p)
            val underrunsBefore = engine.audio.status.value.underruns
            engine.playback.play()
            delay(500)
            val c0 = engine.playback.state.value.positionUs
            val w0 = SystemClock.elapsedRealtimeNanos()
            for (i in 0 until 40) {
                p = heavy(eqGain = -6f + (i % 12))
                engine.audio.load(p)
                delay(25)
            }
            delay(400)
            val c1 = engine.playback.state.value.positionUs
            val w1 = SystemClock.elapsedRealtimeNanos()
            val meters: MixerMeters = engine.audio.mixerMeters.value
            val status = engine.audio.status.value
            val ratio = (c1 - c0) / ((w1 - w0) / 1_000.0)
            val reductions = meters.effectReductionDb.filterValues { it < -0.1f }.mapValues { f1(it.value.toDouble()) }
            val rt = "Echtzeit mit Effekten: Uhr-Verhältnis ${"%.3f".format(ratio)}, Aussetzer ${status.underruns - underrunsBefore}, Latenz ${status.outputLatencyMs} ms, Pegelreduktion $reductions"
            Log.i("DeviceTest", "Effekte: $rt")
            engine.playback.pause()
            assertTrue("Uhr läuft in Echtzeit ($ratio)", ratio in 0.93..1.07)
            assertEquals("keine Aussetzer", 0, status.underruns - underrunsBefore)
            assertTrue("Compressor arbeitet hörbar (${meters.effectReductionDb})", meters.effectReduction("A1", "comp") < -1f)
            assertTrue("Master-Compressor gemeldet", meters.effectReductionDb.containsKey(MixerMeters.effectKey(EffectTargets.MASTER, "master-comp")))
        }
    }
}
