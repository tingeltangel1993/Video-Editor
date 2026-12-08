package com.tingeltangel.videoeditor.engine.api.audio.fx

import com.tingeltangel.videoeditor.core.model.AudioEffect
import com.tingeltangel.videoeditor.core.model.EffectType
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Ein Effekt im Echtzeitpfad. [process] arbeitet blockweise in-place auf verschachteltem Stereo,
 * ohne Speicheranforderung. [configure] übernimmt neue Einstellungen (Zustand bleibt erhalten –
 * kein Knacken beim Drehen an Reglern).
 */
abstract class AudioProcessor(protected val sampleRate: Int) {
    var config: AudioEffect? = null
        private set

    /** Verzögerung durch Vorausschau/Blockverarbeitung; wird im Mixer ausgeglichen. */
    open val latencyFrames: Int get() = 0

    /** Effekt klingt nach (Hall, Echo): auch ohne Eingangssignal weiterrechnen. */
    open val hasTail: Boolean get() = false

    /** Stärkste Pegelreduktion seit dem letzten Abruf (dB, ≤ 0) für die Anzeige. */
    protected var reduction = 1f

    fun takeReductionDb(): Float {
        val r = reduction
        reduction = 1f
        return if (r >= 1f) 0f else 20f * kotlin.math.log10(max(r, 1e-6f))
    }

    open val reportsReduction: Boolean get() = false

    fun configure(effect: AudioEffect) {
        config = effect
        onConfigure(effect)
    }

    protected abstract fun onConfigure(effect: AudioEffect)
    abstract fun process(buf: FloatArray, frames: Int)
    open fun reset() {}

    protected fun coefficient(ms: Float): Float = if (ms <= 0f) 0f else exp(-1.0 / (ms * 0.001 * sampleRate)).toFloat()

    protected fun dbToLin(db: Float): Float = exp(db * DB_TO_LN)

    protected fun linToDb(lin: Float): Float = if (lin <= 1e-9f) -180f else ln(lin) * LN_TO_DB

    companion object {
        private const val DB_TO_LN = (2.302585093 / 20).toFloat()
        private const val LN_TO_DB = (20 / 2.302585093).toFloat()

        fun create(type: EffectType, sampleRate: Int): AudioProcessor = when (type) {
            EffectType.EQUALIZER -> EqProcessor(sampleRate)
            EffectType.COMPRESSOR -> CompressorProcessor(sampleRate)
            EffectType.LIMITER -> LimiterProcessor(sampleRate)
            EffectType.NOISE_GATE -> GateProcessor(sampleRate)
            EffectType.NOISE_REDUCTION -> NoiseReductionProcessor(sampleRate)
            EffectType.REVERB -> ReverbProcessor(sampleRate)
            EffectType.DELAY -> DelayProcessor(sampleRate)
            EffectType.DISTORTION -> DistortionProcessor(sampleRate)
            EffectType.STEREO_WIDTH -> WidthProcessor(sampleRate)
            EffectType.DE_ESSER -> DeEsserProcessor(sampleRate)
        }
    }
}

/**
 * Parametrischer EQ: Kaskade der Biquads aller aktiven Bänder. Jedes Band hat feste Filterstufen,
 * damit beim Regeln (auch über 0 dB hinweg) kein Filterzustand zwischen Bändern „springt“.
 */
class EqProcessor(sampleRate: Int) : AudioProcessor(sampleRate) {
    private var stages = Array(MAX_BANDS * SLOTS) { StereoBiquad() }
    private val active = IntArray(MAX_BANDS * SLOTS)
    private var count = 0

    override fun onConfigure(effect: AudioEffect) {
        val bands = effect.eq?.bands.orEmpty().take(MAX_BANDS)
        val wasActive = BooleanArray(stages.size).also { for (i in 0 until count) it[active[i]] = true }
        count = 0
        bands.forEachIndexed { b, band ->
            val sections = EqDesign.sections(band, sampleRate)
            for (s in 0 until SLOTS) {
                val slot = b * SLOTS + s
                if (s < sections.size) {
                    if (!wasActive[slot]) stages[slot].reset()
                    stages[slot].coefficients = sections[s]
                    active[count++] = slot
                }
            }
        }
    }

    override fun process(buf: FloatArray, frames: Int) {
        for (i in 0 until count) stages[active[i]].process(buf, frames)
    }

    override fun reset() = stages.forEach { it.reset() }

    private companion object {
        const val MAX_BANDS = 12
        const val SLOTS = 4
    }
}

/** Kompressor: Feed-forward, Stereo verkoppelt, Spitzenwert-Detektor, weiches Knie, Make-up. */
class CompressorProcessor(sampleRate: Int) : AudioProcessor(sampleRate) {
    private var threshold = -18f
    private var ratio = 4f
    private var knee = 6f
    private var makeup = 0f
    private var attack = 0f
    private var release = 0f
    private var envelope = 0f // aktuelle Reduktion in dB (≤ 0)
    private var detector = 0f // Spitzenwert-Hüllkurve (linear), 25 ms Rücklauf
    private val detectorRelease = exp(-1.0 / (0.025 * sampleRate)).toFloat()

    override val reportsReduction get() = true

    override fun onConfigure(effect: AudioEffect) {
        threshold = effect.value("threshold")
        ratio = effect.value("ratio").coerceAtLeast(1f)
        knee = effect.value("knee")
        makeup = effect.value("makeup")
        attack = coefficient(effect.value("attack"))
        release = coefficient(effect.value("release"))
    }

    /** Statische Kennlinie: Ausgangspegel minus Eingangspegel (dB). */
    fun gainDb(levelDb: Float): Float {
        val over = levelDb - threshold
        return when {
            2 * over < -knee -> 0f
            knee > 0f && 2 * abs(over) <= knee -> (1f / ratio - 1f) * (over + knee / 2) * (over + knee / 2) / (2 * knee)
            else -> threshold + over / ratio - levelDb
        }
    }

    override fun process(buf: FloatArray, frames: Int) {
        var env = envelope
        var minGain = reduction
        for (i in 0 until frames) {
            val l = buf[i * 2]
            val r = buf[i * 2 + 1]
            val peak = max(abs(l), abs(r))
            detector = if (peak > detector) peak else detector * detectorRelease
            val target = if (detector < 1e-6f) 0f else gainDb(linToDb(detector))
            env = if (target < env) target + (env - target) * attack else target + (env - target) * release
            val g = dbToLin(env + makeup)
            buf[i * 2] = l * g
            buf[i * 2 + 1] = r * g
            val reductionLin = dbToLin(env)
            if (reductionLin < minGain) minGain = reductionLin
        }
        envelope = env
        reduction = minGain
    }

    override fun reset() {
        envelope = 0f
        detector = 0f
    }
}

/**
 * Brickwall-Limiter mit 1,5 ms Vorausschau: Die Pegelabsenkung beginnt, bevor die Spitze ankommt,
 * und erreicht sie rechtzeitig; eine letzte harte Begrenzung garantiert die Obergrenze.
 */
class LimiterProcessor(sampleRate: Int) : AudioProcessor(sampleRate) {
    private val lookahead = max(1, (sampleRate * 0.0015).roundToInt())
    private val delayL = FloatArray(lookahead)
    private val delayR = FloatArray(lookahead)
    private val window = lookahead + 1
    private val required = FloatArray(window) { 1f }
    private var pos = 0
    private var windowPos = 0
    private var minRequired = 1f
    private var minAge = 0
    private var gain = 1f
    private var inputGain = 1f
    private var ceiling = 0.89f
    private var releaseCoeff = 0f
    private val attackCoeff = exp(-1.0 / (lookahead / 3.0)).toFloat()

    override val latencyFrames get() = lookahead
    override val reportsReduction get() = true

    override fun onConfigure(effect: AudioEffect) {
        inputGain = dbToLin(effect.value("input"))
        ceiling = dbToLin(effect.value("ceiling"))
        releaseCoeff = coefficient(effect.value("release"))
    }

    override fun process(buf: FloatArray, frames: Int) {
        var minGain = reduction
        for (i in 0 until frames) {
            val l = buf[i * 2] * inputGain
            val r = buf[i * 2 + 1] * inputGain
            val peak = max(abs(l), abs(r))
            val need = if (peak > ceiling) ceiling / peak else 1f
            // Minimum der benötigten Absenkung im Vorausschau-Fenster
            required[windowPos] = need
            windowPos = (windowPos + 1) % window
            if (need <= minRequired) {
                minRequired = need
                minAge = 0
            } else if (++minAge >= window) {
                minRequired = 1f
                for (v in required) if (v < minRequired) minRequired = v
                minAge = 0
            }
            gain = if (minRequired < gain) minRequired + (gain - minRequired) * attackCoeff else minRequired + (gain - minRequired) * releaseCoeff
            val outL = delayL[pos] * gain
            val outR = delayR[pos] * gain
            delayL[pos] = l
            delayR[pos] = r
            pos = (pos + 1) % lookahead
            buf[i * 2] = outL.coerceIn(-ceiling, ceiling)
            buf[i * 2 + 1] = outR.coerceIn(-ceiling, ceiling)
            if (gain < minGain) minGain = gain
        }
        reduction = minGain
    }

    override fun reset() {
        delayL.fill(0f); delayR.fill(0f); required.fill(1f)
        minRequired = 1f; gain = 1f; minAge = 0; pos = 0; windowPos = 0
    }
}

/**
 * Noise Gate: schließt unterhalb der Schwelle (nach der Haltezeit) und dämpft dann um „Dämpfung“.
 * Attack/Release sind die Zeiten für vollständiges Öffnen bzw. Schließen (Rampe in dB).
 */
class GateProcessor(sampleRate: Int) : AudioProcessor(sampleRate) {
    private var threshold = 0f
    private var rangeDb = -60f
    private var attackStep = 1f
    private var releaseStep = 1f
    private var holdFrames = 0
    private var envelope = 0f
    private val envelopeRelease = exp(-1.0 / (0.01 * sampleRate)).toFloat()
    private var holdCounter = 0
    private var gainDb = 0f

    override val reportsReduction get() = true

    override fun onConfigure(effect: AudioEffect) {
        threshold = dbToLin(effect.value("threshold"))
        rangeDb = effect.value("range").coerceAtMost(0f)
        attackStep = -rangeDb / max(1f, effect.value("attack") * 0.001f * sampleRate)
        releaseStep = -rangeDb / max(1f, effect.value("release") * 0.001f * sampleRate)
        holdFrames = (effect.value("hold") * 0.001f * sampleRate).toInt()
    }

    override fun process(buf: FloatArray, frames: Int) {
        var minGain = reduction
        var g = gainDb
        for (i in 0 until frames) {
            val l = buf[i * 2]
            val r = buf[i * 2 + 1]
            val peak = max(abs(l), abs(r))
            envelope = if (peak > envelope) peak else envelope * envelopeRelease
            val open = if (envelope >= threshold) {
                holdCounter = holdFrames
                true
            } else if (holdCounter > 0) {
                holdCounter--
                true
            } else {
                false
            }
            g = if (open) min(0f, g + attackStep) else max(rangeDb, g - releaseStep)
            val gain = if (g == 0f) 1f else dbToLin(g)
            buf[i * 2] = l * gain
            buf[i * 2 + 1] = r * gain
            if (gain < minGain) minGain = gain
        }
        gainDb = g
        reduction = minGain
    }

    override fun reset() {
        envelope = 0f; holdCounter = 0; gainDb = 0f
    }
}

/**
 * Spektrale Rauschminderung (STFT, 512 Punkte, 75 % Überlappung, Hann-Fenster): Der Rauschboden
 * jedes Frequenzbands wird laufend geschätzt (Minimum-Verfolgung) und per spektraler Subtraktion
 * mit zeitlicher Glättung abgesenkt. Latenz 512 Samples (10,7 ms), im Mixer ausgeglichen.
 */
class NoiseReductionProcessor(sampleRate: Int) : AudioProcessor(sampleRate) {
    private val n = 512
    private val hop = n / 4
    private val latency = n - hop
    private val bins = n / 2 + 1
    private val fft = Fft(n)
    private val window = FloatArray(n) { (0.5 - 0.5 * kotlin.math.cos(2 * PI * it / n)).toFloat() }
    private val inL = FloatArray(n)
    private val inR = FloatArray(n)
    private val outL = FloatArray(n)
    private val outR = FloatArray(n)
    private val accL = FloatArray(n * 2)
    private val accR = FloatArray(n * 2)
    private val reL = FloatArray(n)
    private val imL = FloatArray(n)
    private val noise = FloatArray(bins)
    private val smoothedPower = FloatArray(bins)

    // Minimum-Statistik: Minimum des geglätteten Spektrums über 8 Teilfenster à 48 Frames (≈ 1 s)
    private val subMinima = Array(SUB_WINDOWS) { FloatArray(bins) { Float.MAX_VALUE } }
    private val currentMin = FloatArray(bins) { Float.MAX_VALUE }
    private var subFrame = 0
    private var subIndex = 0
    private var framesSeen = 0
    private val gains = FloatArray(bins) { 1f }
    private var noiseInitialized = false
    private var rover = latency

    // Hann² mit 75 % Überlappung summiert sich zu 1,5
    private val synthesisScale = 1f / (1.5f * n)
    private var floor = 0.18f
    private var oversubtraction = 4f
    private var smoothing = 0.5f

    override val latencyFrames get() = n // Ausgabe nach vollständiger Überlappung
    override val reportsReduction get() = true

    override fun onConfigure(effect: AudioEffect) {
        floor = dbToLin(-effect.value("reduction"))
        oversubtraction = dbToLin(effect.value("sensitivity")) // 6 dB → doppelter Rauschboden wird abgezogen
        smoothing = (effect.value("smoothing") / 100f * 0.9f).coerceIn(0f, 0.9f)
    }

    override fun process(buf: FloatArray, frames: Int) {
        for (i in 0 until frames) {
            inL[rover] = buf[i * 2]
            inR[rover] = buf[i * 2 + 1]
            buf[i * 2] = outL[rover - latency]
            buf[i * 2 + 1] = outR[rover - latency]
            rover++
            if (rover >= n) {
                rover = latency
                processFrame()
            }
        }
    }

    private fun processFrame() {
        // Beide Kanäle in einer komplexen FFT: links = Realteil, rechts = Imaginärteil. Die
        // Verstärkung je Band ist reell und spiegelsymmetrisch – sie wirkt auf beide Kanäle getrennt.
        for (k in 0 until n) {
            reL[k] = inL[k] * window[k]
            imL[k] = inR[k] * window[k]
        }
        fft.transform(reL, imL, inverse = false)
        var minGain = reduction
        for (k in 0 until bins) {
            val mirror = (n - k) and (n - 1)
            // |X_L|² + |X_R|² = (|Z_k|² + |Z_{N−k}|²) / 2; Mittel über beide Kanäle
            val power = (reL[k] * reL[k] + imL[k] * imL[k] + reL[mirror] * reL[mirror] + imL[mirror] * imL[mirror]) * 0.25f + 1e-12f
            // Geglättetes Spektrum (≈ 18 ms); sein Minimum über ≈ 1 s ist der Rauschboden –
            // Sprache hat Pausen, Rauschen nicht. Das Minimum liegt unter dem Mittel → Ausgleichsfaktor
            // (für korreliertes Rauschen, z. B. Mono-Aufnahmen, bemessen).
            val s = if (noiseInitialized) smoothedPower[k] * 0.85f + power * 0.15f else power
            smoothedPower[k] = s
            if (s < currentMin[k]) currentMin[k] = s
            var m = currentMin[k]
            for (w in 0 until SUB_WINDOWS) if (subMinima[w][k] < m) m = subMinima[w][k]
            noise[k] = m * NOISE_BIAS
            // Verstärkung aus Mittel von Momentan- und geglättetem Spektrum: weniger „Musical Noise“,
            // Einsätze bleiben schnell
            val g = max(floor, sqrt(max(0f, 1f - oversubtraction * noise[k] / (0.5f * (power + s)))))
            val smoothed = smoothing * gains[k] + (1f - smoothing) * g
            gains[k] = smoothed
            if (smoothed < minGain) minGain = smoothed
        }
        // Erste Frames (teilweise leerer Puffer) nicht als Rauschboden werten
        noiseInitialized = ++framesSeen > 3
        if (!noiseInitialized) currentMin.fill(Float.MAX_VALUE)
        if (++subFrame >= SUB_FRAMES) {
            subFrame = 0
            System.arraycopy(currentMin, 0, subMinima[subIndex], 0, bins)
            subIndex = (subIndex + 1) % SUB_WINDOWS
            currentMin.fill(Float.MAX_VALUE)
        }
        reduction = minGain
        // Spiegelsymmetrisch anwenden
        for (k in 0 until n) {
            val g = gains[if (k < bins) k else n - k]
            reL[k] *= g; imL[k] *= g
        }
        fft.transform(reL, imL, inverse = true)
        for (k in 0 until n) {
            val w = window[k] * synthesisScale
            accL[k] += reL[k] * w
            accR[k] += imL[k] * w
        }
        for (k in 0 until hop) {
            outL[k] = accL[k]
            outR[k] = accR[k]
        }
        System.arraycopy(accL, hop, accL, 0, n)
        System.arraycopy(accR, hop, accR, 0, n)
        java.util.Arrays.fill(accL, n, n + hop, 0f)
        java.util.Arrays.fill(accR, n, n + hop, 0f)
        System.arraycopy(inL, hop, inL, 0, latency)
        System.arraycopy(inR, hop, inR, 0, latency)
    }

    private companion object {
        const val NOISE_BIAS = 2.8f
        const val SUB_WINDOWS = 8
        const val SUB_FRAMES = 48
    }

    override fun reset() {
        inL.fill(0f); inR.fill(0f); outL.fill(0f); outR.fill(0f); accL.fill(0f); accR.fill(0f)
        gains.fill(1f); noiseInitialized = false; rover = latency; framesSeen = 0; subFrame = 0
        currentMin.fill(Float.MAX_VALUE); subMinima.forEach { it.fill(Float.MAX_VALUE) }
    }
}

/** Hall nach dem Freeverb-Prinzip (8 Kammfilter + 4 Allpässe je Kanal) mit Pre-Delay. */
class ReverbProcessor(sampleRate: Int) : AudioProcessor(sampleRate) {
    private val scale = sampleRate / 44_100.0
    private val combTuning = intArrayOf(1116, 1188, 1277, 1356, 1422, 1491, 1557, 1617)
    private val allpassTuning = intArrayOf(556, 441, 341, 225)
    private val spread = 23
    private val combL = Array(8) { Comb((combTuning[it] * scale).toInt()) }
    private val combR = Array(8) { Comb(((combTuning[it] + spread) * scale).toInt()) }
    private val allL = Array(4) { Allpass((allpassTuning[it] * scale).toInt()) }
    private val allR = Array(4) { Allpass(((allpassTuning[it] + spread) * scale).toInt()) }
    private val preDelay = FloatArray((sampleRate * 0.1).toInt() + 1)
    private var preDelayFrames = 0
    private var preIndex = 0
    private var wet1 = 0f
    private var wet2 = 0f
    private var dry = 1f

    override val hasTail get() = true

    override fun onConfigure(effect: AudioEffect) {
        val feedback = effect.value("size") / 100f * 0.28f + 0.7f
        val damp = effect.value("damping") / 100f * 0.4f
        for (c in combL + combR) {
            c.feedback = feedback
            c.damp = damp
        }
        val width = effect.value("width") / 100f
        val mix = effect.value("mix") / 100f
        val wet = mix * 3f
        wet1 = wet * (width / 2f + 0.5f)
        wet2 = wet * ((1f - width) / 2f)
        dry = 1f - mix
        preDelayFrames = (effect.value("predelay") * 0.001f * sampleRate).toInt().coerceIn(0, preDelay.size - 1)
    }

    override fun process(buf: FloatArray, frames: Int) {
        for (i in 0 until frames) {
            val l = buf[i * 2]
            val r = buf[i * 2 + 1]
            preDelay[preIndex] = (l + r) * 0.015f
            val readIndex = (preIndex - preDelayFrames + preDelay.size) % preDelay.size
            val input = preDelay[readIndex]
            preIndex = (preIndex + 1) % preDelay.size
            var outL = 0f
            var outR = 0f
            for (c in 0 until 8) {
                outL += combL[c].process(input)
                outR += combR[c].process(input)
            }
            for (a in 0 until 4) {
                outL = allL[a].process(outL)
                outR = allR[a].process(outR)
            }
            buf[i * 2] = l * dry + outL * wet1 + outR * wet2
            buf[i * 2 + 1] = r * dry + outR * wet1 + outL * wet2
        }
    }

    override fun reset() {
        (combL + combR).forEach { it.clear() }
        (allL + allR).forEach { it.clear() }
        preDelay.fill(0f)
    }

    private class Comb(size: Int) {
        private val buffer = FloatArray(size)
        private var index = 0
        private var store = 0f
        var feedback = 0.84f
        var damp = 0.2f

        fun process(input: Float): Float {
            val output = buffer[index]
            store = output * (1 - damp) + store * damp
            if (abs(store) < 1e-18f) store = 0f
            buffer[index] = input + store * feedback
            index = (index + 1) % buffer.size
            return output
        }

        fun clear() {
            buffer.fill(0f); store = 0f
        }
    }

    private class Allpass(size: Int) {
        private val buffer = FloatArray(size)
        private var index = 0

        fun process(input: Float): Float {
            val buffered = buffer[index]
            buffer[index] = input + buffered * 0.5f
            index = (index + 1) % buffer.size
            return buffered - input
        }

        fun clear() = buffer.fill(0f)
    }
}

/** Stereo-Delay mit Feedback, Höhendämpfung im Rückkopplungszweig und Ping-Pong. */
class DelayProcessor(sampleRate: Int) : AudioProcessor(sampleRate) {
    private val bufferL = FloatArray((sampleRate * 2.05).toInt())
    private val bufferR = FloatArray(bufferL.size)
    private var index = 0
    private var delayFrames = 1
    private var feedback = 0f
    private var mix = 0f
    private var pingPong = false
    private var toneCoeff = 0f
    private var lpL = 0f
    private var lpR = 0f

    override val hasTail get() = true

    override fun onConfigure(effect: AudioEffect) {
        delayFrames = (effect.value("time") * 0.001f * sampleRate).toInt().coerceIn(1, bufferL.size - 1)
        feedback = effect.value("feedback") / 100f
        mix = effect.value("mix") / 100f
        pingPong = effect.value("pingpong") >= 0.5f
        toneCoeff = exp(-2.0 * PI * effect.value("tone") / sampleRate).toFloat()
    }

    override fun process(buf: FloatArray, frames: Int) {
        val size = bufferL.size
        for (i in 0 until frames) {
            val l = buf[i * 2]
            val r = buf[i * 2 + 1]
            val read = (index - delayFrames + size) % size
            val dl = bufferL[read]
            val dr = bufferR[read]
            lpL = dl + (lpL - dl) * toneCoeff
            lpR = dr + (lpR - dr) * toneCoeff
            if (pingPong) {
                bufferL[index] = (l + r) * 0.5f + lpR * feedback
                bufferR[index] = lpL * feedback
            } else {
                bufferL[index] = l + lpL * feedback
                bufferR[index] = r + lpR * feedback
            }
            index = (index + 1) % size
            buf[i * 2] = l * (1 - mix) + dl * mix
            buf[i * 2 + 1] = r * (1 - mix) + dr * mix
        }
        if (abs(lpL) < 1e-18f) lpL = 0f
        if (abs(lpR) < 1e-18f) lpR = 0f
    }

    override fun reset() {
        bufferL.fill(0f); bufferR.fill(0f); lpL = 0f; lpR = 0f
    }
}

/** Sättigung/Verzerrung: Drive → Kennlinie (tanh-Näherung) → Tonfilter → Ausgang, mit Mischung. */
class DistortionProcessor(sampleRate: Int) : AudioProcessor(sampleRate) {
    private var drive = 1f
    private var output = 1f
    private var mix = 1f
    private val tone = StereoBiquad()

    override fun onConfigure(effect: AudioEffect) {
        drive = dbToLin(effect.value("drive"))
        output = dbToLin(effect.value("output"))
        mix = effect.value("mix") / 100f
        tone.coefficients = Biquad.lowPass(effect.value("tone").toDouble(), 0.707, sampleRate)
    }

    private fun shape(x: Float): Float {
        if (x > 3f) return 1f
        if (x < -3f) return -1f
        val x2 = x * x
        return x * (27f + x2) / (27f + 9f * x2)
    }

    override fun process(buf: FloatArray, frames: Int) {
        // Trockenes Signal im Puffer halten wäre eine Speicheranforderung – daher Mischung pro Sample:
        // erst Kennlinie, dann Tonfilter auf den Effektanteil.
        val samples = frames * 2
        if (mix >= 0.999f) {
            for (i in 0 until samples) buf[i] = shape(buf[i] * drive)
            tone.process(buf, frames)
            for (i in 0 until samples) buf[i] *= output
            return
        }
        if (dryBuffer.size < samples) dryBuffer = FloatArray(samples)
        System.arraycopy(buf, 0, dryBuffer, 0, samples)
        for (i in 0 until samples) buf[i] = shape(buf[i] * drive)
        tone.process(buf, frames)
        for (i in 0 until samples) buf[i] = dryBuffer[i] * (1 - mix) + buf[i] * output * mix
    }

    private var dryBuffer = FloatArray(4096)

    override fun reset() = tone.reset()
}

/** Stereobreite über Mitte/Seite: 0 % = mono, 100 % = unverändert, 200 % = doppelt so breit. */
class WidthProcessor(sampleRate: Int) : AudioProcessor(sampleRate) {
    private var width = 1f

    override fun onConfigure(effect: AudioEffect) {
        width = effect.value("width") / 100f
    }

    override fun process(buf: FloatArray, frames: Int) {
        if (width == 1f) return
        for (i in 0 until frames) {
            val l = buf[i * 2]
            val r = buf[i * 2 + 1]
            val mid = (l + r) * 0.5f
            val side = (l - r) * 0.5f * width
            buf[i * 2] = mid + side
            buf[i * 2 + 1] = mid - side
        }
    }
}

/**
 * De-Esser: Ein Bandpass um die Zischfrequenz steuert die Absenkung, die nur oberhalb der
 * Frequenz wirkt (geteiltes Band) – Stimme und Tiefen bleiben unberührt.
 */
class DeEsserProcessor(sampleRate: Int) : AudioProcessor(sampleRate) {
    private val detector = MonoBiquad()
    private val split = StereoBiquad()
    private var threshold = 0.03f
    private var maxReductionDb = 12f
    private var envelope = 0f
    private val attack = exp(-1.0 / (0.001 * sampleRate)).toFloat()
    private val release = exp(-1.0 / (0.06 * sampleRate)).toFloat()
    private var high = FloatArray(4096)

    override val reportsReduction get() = true

    override fun onConfigure(effect: AudioEffect) {
        val f = effect.value("frequency").toDouble()
        detector.coefficients = Biquad.bandPass(f, 1.4, sampleRate)
        split.coefficients = Biquad.lowPass(f * 0.6, 0.707, sampleRate)
        threshold = dbToLin(effect.value("threshold"))
        maxReductionDb = effect.value("range")
    }

    override fun process(buf: FloatArray, frames: Int) {
        val samples = frames * 2
        if (high.size < samples) high = FloatArray(samples)
        System.arraycopy(buf, 0, high, 0, samples)
        split.process(high, frames)
        var minGain = reduction
        for (i in 0 until frames) {
            val l = buf[i * 2]
            val r = buf[i * 2 + 1]
            val d = abs(detector.process((l + r) * 0.5f))
            envelope = if (d > envelope) d + (envelope - d) * attack else d + (envelope - d) * release
            var g = 1f
            if (envelope > threshold) {
                val overDb = linToDb(envelope / threshold)
                g = dbToLin(-min(maxReductionDb, overDb * 0.75f))
            }
            // Komplementäre Bandteilung: tief + g·(Signal − tief) – ohne Zischen exakt das Original
            buf[i * 2] = l - (l - high[i * 2]) * (1f - g)
            buf[i * 2 + 1] = r - (r - high[i * 2 + 1]) * (1f - g)
            if (g < minGain) minGain = g
        }
        reduction = minGain
    }

    override fun reset() {
        detector.reset(); split.reset(); envelope = 0f
    }
}

/**
 * Effektkette einer Spur oder des Masters. Hält die Prozessoren (mit ihrem Zustand) über
 * Projektänderungen hinweg; [update] übernimmt eine neue Kette (neue Effekte, Reihenfolge,
 * Einstellungen, an/aus) zum nächsten Block.
 */
class EffectChain(private val sampleRate: Int) {
    private val processors = HashMap<String, AudioProcessor>()
    private var active = arrayOfNulls<AudioProcessor>(16)
    private var activeCount = 0
    private var last: List<AudioEffect>? = null

    var latencyFrames = 0
        private set
    var hasTail = false
        private set
    val isEmpty: Boolean get() = activeCount == 0

    fun update(effects: List<AudioEffect>) {
        if (effects === last) return
        last = effects
        if (active.size < effects.size) active = arrayOfNulls(effects.size * 2)
        val previous = active.copyOf(activeCount)
        activeCount = 0
        var latency = 0
        var tail = false
        for (effect in effects) {
            val key = effect.id + "/" + effect.type.name
            val processor = processors.getOrPut(key) { AudioProcessor.create(effect.type, sampleRate) }
            if (processor.config != effect) processor.configure(effect)
            if (!effect.enabled) continue
            // Wieder eingeschaltet: alten Hall/Echo-Inhalt nicht wieder hörbar machen
            if (previous.none { it === processor }) processor.reset()
            active[activeCount++] = processor
            latency += processor.latencyFrames
            tail = tail || processor.hasTail
        }
        if (processors.size > effects.size) {
            val keep = effects.mapTo(HashSet()) { it.id + "/" + it.type.name }
            processors.keys.retainAll(keep)
        }
        latencyFrames = latency
        hasTail = tail
    }

    fun process(buf: FloatArray, frames: Int) {
        for (i in 0 until activeCount) active[i]!!.process(buf, frames)
    }

    fun reset() = processors.values.forEach { it.reset() }

    /** Pegelreduktion je Effekt-ID (nur Dynamik-Effekte). */
    fun collectReductions(prefix: String, into: MutableMap<String, Float>) {
        for (i in 0 until activeCount) {
            val p = active[i]!!
            if (p.reportsReduction) into[prefix + (p.config?.id ?: continue)] = p.takeReductionDb()
        }
    }

}
