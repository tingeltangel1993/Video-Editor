package com.tingeltangel.videoeditor.engine.api.audio

import com.tingeltangel.videoeditor.core.model.EffectTargets
import com.tingeltangel.videoeditor.core.model.gainAt
import com.tingeltangel.videoeditor.engine.api.audio.fx.EffectChain
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min

/** Spitzenpegel eines Stereokanals in dBFS. */
data class ChannelMeter(val peakLeftDb: Float = SILENCE_DB, val peakRightDb: Float = SILENCE_DB) {
    val peakDb: Float get() = max(peakLeftDb, peakRightDb)

    companion object {
        const val SILENCE_DB = -90f
        val Silent = ChannelMeter()

        fun ofLinear(left: Float, right: Float) = ChannelMeter(toDb(left), toDb(right))

        fun toDb(linear: Float): Float = if (linear <= 0.0000316f) SILENCE_DB else 20f * log10(linear)
    }
}

/**
 * Pegelanzeige des Mixers: je Spur (nach Lautstärke und Panorama), Master (nach Master-Gain,
 * Master-Effekten und Limiter), Pegelreduktion des Ausgangs-Limiters, ob seit dem letzten Wert
 * übersteuert wurde, und die Pegelreduktion jedes Dynamik-Effekts (Schlüssel [effectKey]).
 */
data class MixerMeters(
    val tracks: Map<String, ChannelMeter> = emptyMap(),
    val master: ChannelMeter = ChannelMeter.Silent,
    val gainReductionDb: Float = 0f,
    val clipped: Boolean = false,
    val effectReductionDb: Map<String, Float> = emptyMap(),
) {
    fun effectReduction(target: String, effectId: String): Float = effectReductionDb[effectKey(target, effectId)] ?: 0f

    companion object {
        val Silent = MixerMeters()

        /** Ziel (Spur-ID oder [EffectTargets.MASTER]) + Effekt-ID. */
        fun effectKey(target: String, effectId: String) = "$target/$effectId"
    }
}

/**
 * Echtzeit-Mixer. Rechnet blockweise (typisch 5–10 ms) aus allen Spuren eines [MixPlan] die
 * Stereosumme:
 *
 * Clip (Lautstärke · Keyframe-Hüllkurve · Fades) → Spur-Effektkette → Spur (Lautstärke ·
 * stumm/solo · Panorama) → Master-Bus (Master-Gain, stumm) → Master-Effektkette → Ausgangs-Limiter
 * → Ausgabe.
 *
 * Latenzausgleich: Effekte mit Vorausschau (Limiter, Rauschminderung) verzögern das Signal. Jede
 * Spur liest ihre Quellen um die Latenz ihrer Kette plus die der Master-Kette früher, sodass die
 * Ausgabe wieder exakt zur Timeline-Position (und damit zum Bild) passt. Hall und Echo klingen
 * nach dem letzten Clip bis zu [TAIL_SECONDS] aus.
 *
 * Sauberer Klang: Verstärkungsänderungen werden über einen Block geglättet (kein „Zipper“-Rauschen
 * beim Ziehen eines Reglers), Start und Sprünge beginnen mit einer 5-ms-Einblendung, Stopp endet
 * mit einer 5-ms-Ausblendung (kein Knacken). Der Limiter hält die Summe unter −0,3 dBFS.
 *
 * Nach der Initialisierung fordert [render] keinen Speicher an (bis auf die Pegel-Momentaufnahme
 * etwa alle 33 ms) und ist damit für einen Echtzeit-Thread geeignet. Nicht threadsicher: nur aus
 * einem Thread aufrufen.
 */
class AudioMixer(val sampleRate: Int, val maxBlockFrames: Int = 2048) {

    private inner class TrackState {
        var gainLeft = 0f
        var gainRight = 0f
        var initialized = false
        var peakLeft = 0f
        var peakRight = 0f
        val chain = EffectChain(sampleRate)
        var tailRemaining = 0L
    }

    private val masterChain = EffectChain(sampleRate)
    private var chainsNeedReset = false
    private val tailFrames = (TAIL_SECONDS * sampleRate).toLong()

    private val trackBuffer = FloatArray(maxBlockFrames * 2)
    private val readBuffer = FloatArray(maxBlockFrames * 2)
    private val states = HashMap<String, TrackState>()

    private var masterGain = -1f
    private var limiterEnvelope = 1f
    private val releaseCoefficient = 1f - exp(-1.0 / (LIMITER_RELEASE_S * sampleRate)).toFloat()
    private val rampFrames = max(1, sampleRate / 200) // 5 ms
    private var rampInRemaining = 0
    private var rampOutRemaining = -1

    private var masterPeakLeft = 0f
    private var masterPeakRight = 0f
    private var minLimiterGain = 1f
    private var clipped = false
    private var framesSinceMeter = 0
    private val meterIntervalFrames = sampleRate / 30

    /** Letzte Pegel-Momentaufnahme (etwa 30-mal pro Sekunde aktualisiert). */
    @Volatile
    var meters: MixerMeters = MixerMeters.Silent
        private set

    /** Weiche Einblendung beim nächsten Block (Start, Sprung). */
    fun rampIn() {
        rampInRemaining = rampFrames
        rampOutRemaining = -1
        chainsNeedReset = true // Hall/Echo der alten Position nicht mitnehmen
    }

    /** Weiche Ausblendung über die nächsten 5 ms; danach Stille. */
    fun rampOut() {
        rampOutRemaining = rampFrames
    }

    /** true, sobald eine angeforderte Ausblendung vollständig ist. */
    val isSilencedAfterRampOut: Boolean get() = rampOutRemaining == 0

    /**
     * Setzt Glättung, Effektzustände und Limiter zurück (Start). Die Effekt-Prozessoren selbst
     * bleiben erhalten – keine Speicheranforderung im Audio-Thread beim nächsten Start.
     */
    fun reset() {
        for (state in states.values) state.initialized = false
        chainsNeedReset = true
        masterGain = -1f
        limiterEnvelope = 1f
        rampOutRemaining = -1
    }

    /** Gesamte Effektlatenz einer Spur (Spurkette + Masterkette) im zuletzt gerenderten Block. */
    fun latencyFrames(trackId: String): Int = (states[trackId]?.chain?.latencyFrames ?: 0) + masterChain.latencyFrames

    /**
     * Mischt [frames] Stereo-Frames ab Timeline-Frame [startFrame] nach [out] (verschachtelt L/R).
     */
    fun render(plan: MixPlan, sources: SourceLookup, startFrame: Long, out: FloatArray, frames: Int) {
        require(frames <= maxBlockFrames) { "Block zu groß: $frames > $maxBlockFrames" }
        val samples = frames * 2
        java.util.Arrays.fill(out, 0, samples, 0f)
        masterChain.update(plan.masterEffects)
        if (chainsNeedReset) {
            chainsNeedReset = false
            masterChain.reset()
            for (state in states.values) {
                state.chain.reset()
                state.tailRemaining = 0
            }
        }

        for (track in plan.tracks) {
            val state = states.getOrPut(track.id) { TrackState() }
            state.chain.update(track.effects)
            // Latenzausgleich: Quellen früher lesen
            val readStart = startFrame + state.chain.latencyFrames + masterChain.latencyFrames
            val endFrame = readStart + frames
            val targetLeft = track.gain * track.panLeft
            val targetRight = track.gain * track.panRight
            if (!state.initialized) {
                state.gainLeft = targetLeft
                state.gainRight = targetRight
                state.initialized = true
            }
            val silent = targetLeft == 0f && targetRight == 0f && state.gainLeft == 0f && state.gainRight == 0f
            var hasSignal = false
            if (!silent) {
                java.util.Arrays.fill(trackBuffer, 0, samples, 0f)
                for (planClip in track.clips) {
                    if (planClip.endFrame <= readStart || planClip.startFrame >= endFrame) continue
                    val source = sources.source(planClip.clip.assetId) ?: continue
                    val from = max(readStart, planClip.startFrame)
                    val to = min(endFrame, planClip.endFrame)
                    val count = (to - from).toInt()
                    if (count <= 0) continue
                    val offset = (from - readStart).toInt()
                    source.read(planClip.sourceStartFrame + (from - planClip.startFrame), readBuffer, 0, count)
                    // Clip-Verstärkung (Lautstärke · Keyframe-Hüllkurve · Fades) exakt an einem festen
                    // Raster der Timeline (alle GAIN_GRID Frames), dazwischen linear. Das Raster hängt
                    // nicht von der Blockgröße ab: Echtzeit-Wiedergabe und Offline-Export liefern
                    // dieselben Samples.
                    val clip = planClip.clip
                    var i = 0
                    while (i < count) {
                        val frame = from + i
                        val cell = Math.floorDiv(frame, GAIN_GRID)
                        val cellStart = cell * GAIN_GRID
                        val ga = clip.gainAt(plan.framesToUs(cellStart))
                        val gb = clip.gainAt(plan.framesToUs(cellStart + GAIN_GRID))
                        val slope = (gb - ga) / GAIN_GRID
                        val end = min(count.toLong(), cellStart + GAIN_GRID - from).toInt()
                        while (i < end) {
                            val g = ga + slope * (from + i - cellStart)
                            val o = (offset + i) * 2
                            trackBuffer[o] += readBuffer[i * 2] * g
                            trackBuffer[o + 1] += readBuffer[i * 2 + 1] * g
                            i++
                        }
                    }
                    hasSignal = true
                }
                // Effektkette (vor dem Fader). Nach dem letzten Clip läuft sie weiter, bis Hall,
                // Echo und Vorausschau-Puffer ausgeklungen sind.
                if (!state.chain.isEmpty) {
                    if (hasSignal) {
                        state.tailRemaining = if (state.chain.hasTail) tailFrames else state.chain.latencyFrames.toLong() + frames
                    } else if (state.tailRemaining > 0) {
                        state.tailRemaining -= frames
                        hasSignal = true
                    }
                    if (hasSignal) state.chain.process(trackBuffer, frames)
                }
            }
            // Spur-Verstärkung und Panorama, über den Block geglättet
            val stepLeft = (targetLeft - state.gainLeft) / frames
            val stepRight = (targetRight - state.gainRight) / frames
            if (hasSignal) {
                var gl = state.gainLeft
                var gr = state.gainRight
                var peakLeft = state.peakLeft
                var peakRight = state.peakRight
                for (i in 0 until frames) {
                    gl += stepLeft
                    gr += stepRight
                    val l = trackBuffer[i * 2] * gl
                    val r = trackBuffer[i * 2 + 1] * gr
                    out[i * 2] += l
                    out[i * 2 + 1] += r
                    val al = abs(l)
                    val ar = abs(r)
                    if (al > peakLeft) peakLeft = al
                    if (ar > peakRight) peakRight = ar
                }
                state.peakLeft = peakLeft
                state.peakRight = peakRight
            }
            state.gainLeft = targetLeft
            state.gainRight = targetRight
        }

        processMaster(plan, out, frames)
        framesSinceMeter += frames
        if (framesSinceMeter >= meterIntervalFrames) publishMeters(plan)
    }

    private fun processMaster(plan: MixPlan, out: FloatArray, frames: Int) {
        val target = plan.masterGain
        if (masterGain < 0f) masterGain = target
        val step = (target - masterGain) / frames
        var gain = masterGain
        for (i in 0 until frames) {
            gain += step
            out[i * 2] *= gain
            out[i * 2 + 1] *= gain
        }
        masterGain = target
        if (!masterChain.isEmpty) masterChain.process(out, frames)

        var envelope = limiterEnvelope
        var peakLeft = masterPeakLeft
        var peakRight = masterPeakRight
        var minGain = minLimiterGain
        for (i in 0 until frames) {
            // Ein-/Ausblendung nach den Master-Effekten: auch Hallfahnen enden beim Stopp weich
            var ramp = 1f
            if (rampInRemaining > 0) {
                ramp = 1f - rampInRemaining.toFloat() / rampFrames
                rampInRemaining--
            }
            if (rampOutRemaining >= 0) {
                ramp *= rampOutRemaining.toFloat() / rampFrames
                if (rampOutRemaining > 0) rampOutRemaining--
            }
            var l = out[i * 2] * ramp
            var r = out[i * 2 + 1] * ramp
            if (plan.limiter) {
                val peak = max(abs(l), abs(r))
                val needed = if (peak * envelope > LIMITER_CEILING) LIMITER_CEILING / peak else 1f
                envelope = if (needed < envelope) needed else envelope + (1f - envelope) * releaseCoefficient
                if (envelope > 1f) envelope = 1f
                l *= envelope
                r *= envelope
                if (envelope < minGain) minGain = envelope
            }
            if (l > 1f || l < -1f || r > 1f || r < -1f) clipped = true
            l = l.coerceIn(-1f, 1f)
            r = r.coerceIn(-1f, 1f)
            out[i * 2] = l
            out[i * 2 + 1] = r
            val al = abs(l)
            val ar = abs(r)
            if (al > peakLeft) peakLeft = al
            if (ar > peakRight) peakRight = ar
        }
        limiterEnvelope = envelope
        masterPeakLeft = peakLeft
        masterPeakRight = peakRight
        minLimiterGain = minGain
    }

    private fun publishMeters(plan: MixPlan) {
        val tracks = HashMap<String, ChannelMeter>(plan.tracks.size * 2)
        val reductions = HashMap<String, Float>()
        for (track in plan.tracks) {
            val state = states[track.id] ?: continue
            tracks[track.id] = ChannelMeter.ofLinear(state.peakLeft, state.peakRight)
            state.peakLeft = 0f
            state.peakRight = 0f
            state.chain.collectReductions(track.id + "/", reductions)
        }
        masterChain.collectReductions(EffectTargets.MASTER + "/", reductions)
        meters = MixerMeters(
            tracks = tracks,
            master = ChannelMeter.ofLinear(masterPeakLeft, masterPeakRight),
            gainReductionDb = if (minLimiterGain >= 1f) 0f else ChannelMeter.toDb(minLimiterGain),
            clipped = clipped,
            effectReductionDb = reductions,
        )
        masterPeakLeft = 0f
        masterPeakRight = 0f
        minLimiterGain = 1f
        clipped = false
        framesSinceMeter = 0
    }

    /** Pegelanzeige auf Stille setzen (nach Stopp). */
    fun clearMeters() {
        meters = MixerMeters.Silent
    }

    companion object {
        /** Raster der Clip-Verstärkung in Frames (≈ 1,3 ms bei 48 kHz). */
        const val GAIN_GRID = 64L

        /** −0,3 dBFS */
        const val LIMITER_CEILING = 0.966f
        const val LIMITER_RELEASE_S = 0.08

        /** Wie lange Hall/Echo nach dem letzten Clip einer Spur weiterberechnet werden. */
        const val TAIL_SECONDS = 10.0
    }
}
