package com.tingeltangel.videoeditor.core.model

import kotlinx.serialization.Serializable

/** Filtertyp eines EQ-Bands. */
@Serializable
enum class EqBandType(val label: String) {
    LOW_CUT("Low Cut"),
    LOW_SHELF("Low Shelf"),
    PEAK("Mitten"),
    HIGH_SHELF("High Shelf"),
    HIGH_CUT("High Cut"),
    ;

    /** Cut-Filter haben keine Verstärkung, nur eine Flankensteilheit. */
    val hasGain: Boolean get() = this == LOW_SHELF || this == PEAK || this == HIGH_SHELF
}

/**
 * Ein EQ-Band.
 * @param q Güte (Bandbreite) bei Mitten, Steilheit des Übergangs bei Shelves, Resonanz bei 12-dB-Cuts
 * @param slope Flankensteilheit der Cut-Filter in dB/Oktave (12, 24 oder 48)
 */
@Serializable
data class EqBand(
    val type: EqBandType,
    val frequency: Float,
    val gainDb: Float = 0f,
    val q: Float = 0.71f,
    val slope: Int = 12,
    val enabled: Boolean = true,
)

/** Parametrischer EQ: Low Cut, Low Shelf, drei parametrische Mitten, High Shelf, High Cut. */
@Serializable
data class Equalizer(val bands: List<EqBand> = DEFAULT_BANDS) {
    companion object {
        const val MIN_FREQ = 20f
        const val MAX_FREQ = 20_000f
        const val MAX_GAIN_DB = 18f
        const val MIN_Q = 0.1f
        const val MAX_Q = 18f

        val DEFAULT_BANDS = listOf(
            EqBand(EqBandType.LOW_CUT, 80f, enabled = false),
            EqBand(EqBandType.LOW_SHELF, 150f),
            EqBand(EqBandType.PEAK, 400f, q = 1f),
            EqBand(EqBandType.PEAK, 1_500f, q = 1f),
            EqBand(EqBandType.PEAK, 4_500f, q = 1f),
            EqBand(EqBandType.HIGH_SHELF, 9_000f),
            EqBand(EqBandType.HIGH_CUT, 16_000f, enabled = false),
        )

        /** Anzeigenamen der Standard-Bänder. */
        fun bandName(index: Int, band: EqBand): String = when (band.type) {
            EqBandType.PEAK -> "Mitten ${index - 1}".takeIf { index in 2..4 } ?: "Mitten"
            else -> band.type.label
        }
    }
}

/** Einstellbarer Parameter eines Effekts (Bereich, Vorgabe, Einheit, logarithmische Skala). */
data class EffectParam(
    val key: String,
    val label: String,
    val min: Float,
    val max: Float,
    val default: Float,
    val unit: String = "",
    val logarithmic: Boolean = false,
    val step: Float = 0f,
)

/** Alle Effekttypen mit ihren Parametern. */
@Serializable
enum class EffectType(val label: String, val params: List<EffectParam>) {
    EQUALIZER("Equalizer", emptyList()),
    COMPRESSOR(
        "Compressor",
        listOf(
            EffectParam("threshold", "Schwelle", -60f, 0f, -18f, "dB"),
            EffectParam("ratio", "Ratio", 1f, 20f, 4f, ":1", logarithmic = true),
            EffectParam("attack", "Attack", 0.1f, 100f, 10f, "ms", logarithmic = true),
            EffectParam("release", "Release", 10f, 1_000f, 120f, "ms", logarithmic = true),
            EffectParam("knee", "Knie", 0f, 12f, 6f, "dB"),
            EffectParam("makeup", "Make-up", 0f, 24f, 0f, "dB"),
        ),
    ),
    LIMITER(
        "Limiter",
        listOf(
            EffectParam("input", "Eingang", 0f, 24f, 0f, "dB"),
            EffectParam("ceiling", "Obergrenze", -12f, 0f, -1f, "dB"),
            EffectParam("release", "Release", 10f, 500f, 60f, "ms", logarithmic = true),
        ),
    ),
    NOISE_GATE(
        "Noise Gate",
        listOf(
            EffectParam("threshold", "Schwelle", -80f, 0f, -45f, "dB"),
            EffectParam("range", "Dämpfung", -80f, 0f, -60f, "dB"),
            EffectParam("attack", "Attack", 0.1f, 50f, 1f, "ms", logarithmic = true),
            EffectParam("hold", "Hold", 0f, 500f, 50f, "ms"),
            EffectParam("release", "Release", 5f, 1_000f, 120f, "ms", logarithmic = true),
        ),
    ),
    NOISE_REDUCTION(
        "Noise Reduction",
        listOf(
            EffectParam("reduction", "Reduktion", 0f, 40f, 15f, "dB"),
            EffectParam("sensitivity", "Empfindlichkeit", -10f, 20f, 6f, "dB"),
            EffectParam("smoothing", "Glättung", 0f, 100f, 50f, "%"),
        ),
    ),
    REVERB(
        "Reverb",
        listOf(
            EffectParam("size", "Raumgröße", 0f, 100f, 60f, "%"),
            EffectParam("damping", "Dämpfung", 0f, 100f, 40f, "%"),
            EffectParam("predelay", "Pre-Delay", 0f, 100f, 10f, "ms"),
            EffectParam("width", "Breite", 0f, 100f, 100f, "%"),
            EffectParam("mix", "Mix", 0f, 100f, 25f, "%"),
        ),
    ),
    DELAY(
        "Delay",
        listOf(
            EffectParam("time", "Zeit", 1f, 2_000f, 350f, "ms", logarithmic = true),
            EffectParam("feedback", "Feedback", 0f, 95f, 35f, "%"),
            EffectParam("tone", "Höhen", 1_000f, 20_000f, 8_000f, "Hz", logarithmic = true),
            EffectParam("pingpong", "Ping-Pong", 0f, 1f, 0f, step = 1f),
            EffectParam("mix", "Mix", 0f, 100f, 25f, "%"),
        ),
    ),
    DISTORTION(
        "Distortion",
        listOf(
            EffectParam("drive", "Drive", 0f, 40f, 12f, "dB"),
            EffectParam("tone", "Ton", 500f, 16_000f, 5_000f, "Hz", logarithmic = true),
            EffectParam("output", "Ausgang", -24f, 6f, -6f, "dB"),
            EffectParam("mix", "Mix", 0f, 100f, 100f, "%"),
        ),
    ),
    STEREO_WIDTH(
        "Stereo Width",
        listOf(
            EffectParam("width", "Breite", 0f, 200f, 130f, "%"),
        ),
    ),
    DE_ESSER(
        "De-Esser",
        listOf(
            EffectParam("frequency", "Frequenz", 2_000f, 12_000f, 6_500f, "Hz", logarithmic = true),
            EffectParam("threshold", "Schwelle", -60f, 0f, -30f, "dB"),
            EffectParam("range", "Max. Reduktion", 0f, 24f, 12f, "dB"),
        ),
    ),
    ;

    fun param(key: String): EffectParam? = params.firstOrNull { it.key == key }

    val defaults: Map<String, Float> get() = params.associate { it.key to it.default }
}

/**
 * Ein Effekt in einer Effektkette. Parameter als Schlüssel/Wert (siehe [EffectType.params]),
 * beim Equalizer zusätzlich die Bänder.
 */
@Serializable
data class AudioEffect(
    val id: String,
    val type: EffectType,
    val enabled: Boolean = true,
    val params: Map<String, Float> = type.defaults,
    val eq: Equalizer? = if (type == EffectType.EQUALIZER) Equalizer() else null,
) {
    /** Parameterwert (fehlende Werte → Vorgabe). */
    fun value(key: String): Float = params[key] ?: type.param(key)?.default ?: 0f

    /** Effekt verändert das Signal nicht (flacher EQ, 100 % Stereobreite). */
    val isNeutral: Boolean
        get() = when (type) {
            EffectType.EQUALIZER -> eq?.bands.orEmpty().none { it.enabled && (!it.type.hasGain || it.gainDb != 0f) }
            EffectType.STEREO_WIDTH -> value("width") == 100f
            else -> false
        }

    /** Eingeschaltet und klanglich wirksam. */
    val isAudible: Boolean get() = enabled && !isNeutral

    companion object {
        fun create(id: String, type: EffectType) = AudioEffect(id, type)

        /** Kette einer neuen Audiospur: ein neutraler Equalizer. */
        val DEFAULT_TRACK_CHAIN = listOf(AudioEffect("eq", EffectType.EQUALIZER))

        /** Master-Kette: Equalizer → Compressor (aus) → Limiter. */
        val DEFAULT_MASTER_CHAIN = listOf(
            AudioEffect("master-eq", EffectType.EQUALIZER),
            AudioEffect("master-comp", EffectType.COMPRESSOR, enabled = false, params = EffectType.COMPRESSOR.defaults + mapOf("threshold" to -12f, "ratio" to 2f, "attack" to 20f, "release" to 200f)),
            AudioEffect("master-limiter", EffectType.LIMITER, params = EffectType.LIMITER.defaults + mapOf("ceiling" to -1f)),
        )
    }
}

/** Gespeichertes Preset eines Effekts (Name + Einstellungen ohne ID). */
@Serializable
data class EffectPreset(
    val name: String,
    val type: EffectType,
    val params: Map<String, Float> = emptyMap(),
    val eq: Equalizer? = null,
    val builtIn: Boolean = false,
)

/** Werkspresets. */
object BuiltInPresets {
    private fun eq(name: String, vararg changes: Pair<Int, EqBand.() -> EqBand>): EffectPreset {
        val bands = Equalizer.DEFAULT_BANDS.toMutableList()
        for ((index, change) in changes) bands[index] = bands[index].change()
        return EffectPreset(name, EffectType.EQUALIZER, eq = Equalizer(bands), builtIn = true)
    }

    val equalizer: List<EffectPreset> = listOf(
        EffectPreset("Neutral", EffectType.EQUALIZER, eq = Equalizer(), builtIn = true),
        eq(
            "Stimme klar",
            0 to { copy(frequency = 90f, enabled = true, slope = 24) },
            2 to { copy(frequency = 300f, gainDb = -3f, q = 1.2f) },
            4 to { copy(frequency = 3_500f, gainDb = 3f, q = 0.9f) },
            5 to { copy(frequency = 10_000f, gainDb = 2f) },
        ),
        eq("Bass-Boost", 1 to { copy(frequency = 100f, gainDb = 6f) }, 2 to { copy(frequency = 300f, gainDb = -2f) }),
        eq(
            "Telefon",
            0 to { copy(frequency = 400f, enabled = true, slope = 24) },
            3 to { copy(frequency = 1_800f, gainDb = 4f, q = 1.5f) },
            6 to { copy(frequency = 3_200f, enabled = true, slope = 24) },
        ),
        eq("Präsenz", 4 to { copy(frequency = 5_000f, gainDb = 4f, q = 1.4f) }, 5 to { copy(frequency = 12_000f, gainDb = 2f) }),
        eq("Rumpeln entfernen", 0 to { copy(frequency = 100f, enabled = true, slope = 48) }),
        eq("Mumpf weg", 2 to { copy(frequency = 350f, gainDb = -5f, q = 1.4f) }),
    )

    val others: List<EffectPreset> = listOf(
        EffectPreset("Sprache", EffectType.COMPRESSOR, mapOf("threshold" to -22f, "ratio" to 3f, "attack" to 8f, "release" to 150f, "knee" to 6f, "makeup" to 4f), builtIn = true),
        EffectPreset("Glue (Master)", EffectType.COMPRESSOR, mapOf("threshold" to -12f, "ratio" to 2f, "attack" to 30f, "release" to 250f, "knee" to 8f, "makeup" to 1f), builtIn = true),
        EffectPreset("Kleiner Raum", EffectType.REVERB, mapOf("size" to 30f, "damping" to 60f, "predelay" to 5f, "width" to 80f, "mix" to 18f), builtIn = true),
        EffectPreset("Halle", EffectType.REVERB, mapOf("size" to 90f, "damping" to 30f, "predelay" to 30f, "width" to 100f, "mix" to 35f), builtIn = true),
        EffectPreset("Slapback", EffectType.DELAY, mapOf("time" to 110f, "feedback" to 10f, "tone" to 6_000f, "pingpong" to 0f, "mix" to 25f), builtIn = true),
        EffectPreset("Ping-Pong 1/4", EffectType.DELAY, mapOf("time" to 500f, "feedback" to 45f, "tone" to 7_000f, "pingpong" to 1f, "mix" to 30f), builtIn = true),
    )

    fun forType(type: EffectType): List<EffectPreset> = (equalizer + others).filter { it.type == type }
}

/** Ziel einer Effektkette: Audiospur oder Master. */
object EffectTargets {
    const val MASTER = "master"
}

/**
 * Bearbeitung von Effektketten (Spuren und Master). Rein funktional, gesperrte Spuren bleiben
 * unverändert (Ergebnis null).
 */
object AudioEffectEdits {

    fun chain(timeline: Timeline, target: String): List<AudioEffect>? =
        if (target == EffectTargets.MASTER) timeline.master.effects else timeline.track(target)?.takeIf { it.type == TrackType.AUDIO }?.effects

    fun updateChain(timeline: Timeline, target: String, transform: (List<AudioEffect>) -> List<AudioEffect>): Timeline? {
        if (target == EffectTargets.MASTER) {
            val next = transform(timeline.master.effects)
            return if (next == timeline.master.effects) null else timeline.copy(master = timeline.master.copy(effects = next))
        }
        val track = timeline.track(target)?.takeIf { it.type == TrackType.AUDIO } ?: return null
        if (track.isLocked) return null
        val next = transform(track.effects)
        if (next == track.effects) return null
        return TimelineOps.updateTrack(timeline, target) { it.copy(effects = next) }
    }

    fun add(timeline: Timeline, target: String, type: EffectType, id: String, index: Int? = null): Timeline? =
        updateChain(timeline, target) { chain ->
            val effect = AudioEffect.create(id, type)
            val at = (index ?: chain.size).coerceIn(0, chain.size)
            chain.toMutableList().apply { add(at, effect) }
        }

    fun remove(timeline: Timeline, target: String, effectId: String): Timeline? =
        updateChain(timeline, target) { chain -> chain.filterNot { it.id == effectId } }

    /** Verschiebt einen Effekt in der Kette um [delta] Plätze (negativ = früher im Signalweg). */
    fun move(timeline: Timeline, target: String, effectId: String, delta: Int): Timeline? =
        updateChain(timeline, target) { chain ->
            val index = chain.indexOfFirst { it.id == effectId }
            if (index < 0) return@updateChain chain
            val to = (index + delta).coerceIn(0, chain.lastIndex)
            chain.toMutableList().apply { add(to, removeAt(index)) }
        }

    fun setEnabled(timeline: Timeline, target: String, effectId: String, enabled: Boolean): Timeline? =
        updateEffect(timeline, target, effectId) { it.copy(enabled = enabled) }

    fun setParam(timeline: Timeline, target: String, effectId: String, key: String, value: Float): Timeline? =
        updateEffect(timeline, target, effectId) { effect ->
            val spec = effect.type.param(key) ?: return@updateEffect effect
            var v = value.coerceIn(spec.min, spec.max)
            if (spec.step > 0f) v = Math.round(v / spec.step) * spec.step
            effect.copy(params = effect.params + (key to v))
        }

    fun setBand(timeline: Timeline, target: String, effectId: String, index: Int, band: EqBand): Timeline? =
        updateEffect(timeline, target, effectId) { effect ->
            val eq = effect.eq ?: return@updateEffect effect
            if (index !in eq.bands.indices) return@updateEffect effect
            val clean = band.copy(
                frequency = band.frequency.coerceIn(Equalizer.MIN_FREQ, Equalizer.MAX_FREQ),
                gainDb = band.gainDb.coerceIn(-Equalizer.MAX_GAIN_DB, Equalizer.MAX_GAIN_DB),
                q = band.q.coerceIn(Equalizer.MIN_Q, Equalizer.MAX_Q),
                slope = when {
                    band.slope >= 48 -> 48
                    band.slope >= 24 -> 24
                    else -> 12
                },
            )
            effect.copy(eq = eq.copy(bands = eq.bands.toMutableList().apply { set(index, clean) }))
        }

    fun applyPreset(timeline: Timeline, target: String, effectId: String, preset: EffectPreset): Timeline? =
        updateEffect(timeline, target, effectId) { effect ->
            if (effect.type != preset.type) return@updateEffect effect
            effect.copy(params = effect.type.defaults + preset.params, eq = preset.eq ?: effect.eq)
        }

    fun toPreset(effect: AudioEffect, name: String): EffectPreset =
        EffectPreset(name.trim(), effect.type, effect.params, effect.eq)

    private fun updateEffect(timeline: Timeline, target: String, effectId: String, transform: (AudioEffect) -> AudioEffect): Timeline? =
        updateChain(timeline, target) { chain -> chain.map { if (it.id == effectId) transform(it) else it } }
}
