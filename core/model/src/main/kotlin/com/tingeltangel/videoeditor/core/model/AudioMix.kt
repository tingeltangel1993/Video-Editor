package com.tingeltangel.videoeditor.core.model

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Audio-Mathematik, die Mixer (Echtzeit) und Oberfläche (Wellenform, Anzeige) gemeinsam nutzen –
 * so hört man genau das, was die Timeline zeigt.
 */
object AudioMath {
    /** Unterhalb davon gilt ein Pegel als stumm. */
    const val MIN_DB = -60f
    const val MAX_CLIP_DB = 12f
    const val MAX_TRACK_GAIN = 2f // +6 dB

    fun dbToGain(db: Float): Float = if (db <= MIN_DB) 0f else 10f.pow(db / 20f)

    fun gainToDb(gain: Float): Float = if (gain <= 0f) Float.NEGATIVE_INFINITY else 20f * log10(gain)

    /**
     * Stereo-Balance mit konstanter Leistung und Einheitsverstärkung in der Mitte: bei 0 bleiben
     * beide Seiten unverändert, ganz links/rechts verstummt die Gegenseite.
     * @return Verstärkung links, rechts
     */
    fun panGains(pan: Float): Pair<Float, Float> {
        val p = pan.coerceIn(-1f, 1f)
        val theta = (p + 1f) * (PI.toFloat() / 4f)
        val left = (cos(theta) * SQRT2).coerceAtMost(1f)
        val right = (sin(theta) * SQRT2).coerceAtMost(1f)
        return left to right
    }

    /** Fade-Kurve (Sinus, gleiche Leistung): 0 → 1 für x 0 → 1. */
    fun fadeCurve(x: Float): Float = when {
        x <= 0f -> 0f
        x >= 1f -> 1f
        else -> sin(x * PI.toFloat() / 2f)
    }

    private val SQRT2 = sqrt(2f)
}

/** Keyframe-Hüllkurve in dB an der Timeline-Position (0 dB ohne Keyframes). */
fun Clip.envelopeDbAt(timelineUs: Long): Float {
    if (volumeKeyframes.isEmpty()) return 0f
    val source = sourceInUs + (timelineUs - startUs)
    val keys = volumeKeyframes
    if (source <= keys.first().sourceUs) return keys.first().gainDb
    if (source >= keys.last().sourceUs) return keys.last().gainDb
    val index = keys.indexOfLast { it.sourceUs <= source }
    val a = keys[index]
    val b = keys[index + 1]
    val t = (source - a.sourceUs).toFloat() / (b.sourceUs - a.sourceUs).coerceAtLeast(1L)
    return a.gainDb + (b.gainDb - a.gainDb) * t
}

/** Verstärkung durch Ein- und Ausblendung an der Timeline-Position. */
fun Clip.fadeGainAt(timelineUs: Long): Float {
    var gain = 1f
    if (fadeInUs > 0) gain *= AudioMath.fadeCurve((timelineUs - startUs).toFloat() / fadeInUs)
    if (fadeOutUs > 0) gain *= AudioMath.fadeCurve((endUs - timelineUs).toFloat() / fadeOutUs)
    return gain
}

/** Gesamtverstärkung des Clips (Lautstärke + Keyframes + Fades), linear. */
fun Clip.gainAt(timelineUs: Long): Float =
    AudioMath.dbToGain(gainDb + envelopeDbAt(timelineUs)) * fadeGainAt(timelineUs)

/** Fades so begrenzen, dass sie zusammen nicht länger als der Clip sind. */
fun Clip.clampFades(): Clip {
    val fadeIn = fadeInUs.coerceIn(0L, durationUs)
    val fadeOut = fadeOutUs.coerceIn(0L, durationUs)
    if (fadeIn + fadeOut <= durationUs) {
        return if (fadeIn == fadeInUs && fadeOut == fadeOutUs) this else copy(fadeInUs = fadeIn, fadeOutUs = fadeOut)
    }
    // Beide anteilig kürzen
    val scale = durationUs.toDouble() / (fadeIn + fadeOut)
    return copy(fadeInUs = (fadeIn * scale).toLong(), fadeOutUs = durationUs - (fadeIn * scale).toLong())
}

/**
 * Audio-Bearbeitungen: Clip-Lautstärke, Fades, Keyframes, Spur-Panorama und Master. Wie
 * [ClipEdits] rein funktional; gesperrte Spuren bleiben unverändert (Ergebnis null).
 */
object AudioEdits {

    fun setClipGain(timeline: Timeline, clipIds: Set<String>, gainDb: Float): Timeline? =
        updateClips(timeline, clipIds) { it.copy(gainDb = gainDb.coerceIn(AudioMath.MIN_DB, AudioMath.MAX_CLIP_DB)) }

    /** Setzt Fade-In und/oder Fade-Out (null = unverändert); begrenzt auf die Cliplänge. */
    fun setFades(timeline: Timeline, clipIds: Set<String>, fadeInUs: Long?, fadeOutUs: Long?): Timeline? =
        updateClips(timeline, clipIds) { clip ->
            var fadeIn = (fadeInUs ?: clip.fadeInUs).coerceIn(0L, clip.durationUs)
            var fadeOut = (fadeOutUs ?: clip.fadeOutUs).coerceIn(0L, clip.durationUs)
            // Der neu gesetzte Fade hat Vorrang, der andere wird bei Bedarf kürzer.
            if (fadeIn + fadeOut > clip.durationUs) {
                if (fadeInUs != null) fadeOut = clip.durationUs - fadeIn else fadeIn = clip.durationUs - fadeOut
            }
            clip.copy(fadeInUs = fadeIn, fadeOutUs = fadeOut)
        }

    /**
     * Setzt einen Keyframe an der Timeline-Position [timelineUs] mit dem aktuellen Hüllkurvenwert
     * (oder [gainDb]). Ein Keyframe innerhalb eines Bildes wird ersetzt.
     */
    fun addKeyframe(timeline: Timeline, clipId: String, timelineUs: Long, gainDb: Float? = null, toleranceUs: Long = 0L): Timeline? {
        val clip = timeline.findClip(clipId) ?: return null
        if (timelineUs < clip.startUs || timelineUs > clip.endUs) return null
        val source = clip.sourceInUs + (timelineUs - clip.startUs)
        val value = (gainDb ?: clip.envelopeDbAt(timelineUs)).coerceIn(AudioMath.MIN_DB, AudioMath.MAX_CLIP_DB)
        val keys = clip.volumeKeyframes.filterNot { abs(it.sourceUs - source) <= toleranceUs } + VolumeKeyframe(source, value)
        return updateClips(timeline, setOf(clipId)) { it.copy(volumeKeyframes = keys.sortedBy { k -> k.sourceUs }) }
    }

    /** Keyframe des Clips an der Position (± [toleranceUs]) oder null. */
    fun keyframeAt(clip: Clip, timelineUs: Long, toleranceUs: Long): VolumeKeyframe? {
        val source = clip.sourceInUs + (timelineUs - clip.startUs)
        return clip.volumeKeyframes.filter { abs(it.sourceUs - source) <= toleranceUs }.minByOrNull { abs(it.sourceUs - source) }
    }

    fun removeKeyframe(timeline: Timeline, clipId: String, keyframe: VolumeKeyframe): Timeline? =
        updateClips(timeline, setOf(clipId)) { it.copy(volumeKeyframes = it.volumeKeyframes - keyframe) }

    fun setKeyframeGain(timeline: Timeline, clipId: String, keyframe: VolumeKeyframe, gainDb: Float): Timeline? =
        updateClips(timeline, setOf(clipId)) { clip ->
            clip.copy(
                volumeKeyframes = clip.volumeKeyframes.map {
                    if (it == keyframe) it.copy(gainDb = gainDb.coerceIn(AudioMath.MIN_DB, AudioMath.MAX_CLIP_DB)) else it
                },
            )
        }

    /** Timeline-Positionen aller Keyframes, die innerhalb des Clips liegen. */
    fun keyframePositions(clip: Clip): List<Long> =
        clip.volumeKeyframes.map { clip.startUs + (it.sourceUs - clip.sourceInUs) }.filter { it in clip.startUs..clip.endUs }

    fun setTrackPan(timeline: Timeline, trackId: String, pan: Float): Timeline =
        TimelineOps.updateTrack(timeline, trackId) { it.copy(pan = pan.coerceIn(-1f, 1f)) }

    fun setTrackVolume(timeline: Timeline, trackId: String, volume: Float): Timeline =
        TimelineOps.updateTrack(timeline, trackId) { it.copy(volume = volume.coerceIn(0f, AudioMath.MAX_TRACK_GAIN)) }

    fun setMaster(timeline: Timeline, transform: (MasterBus) -> MasterBus): Timeline {
        val master = transform(timeline.master)
        return timeline.copy(master = master.copy(gainDb = master.gainDb.coerceIn(AudioMath.MIN_DB, 6f)))
    }

    private fun updateClips(timeline: Timeline, clipIds: Set<String>, transform: (Clip) -> Clip): Timeline? {
        if (clipIds.isEmpty()) return null
        if (timeline.tracks.any { track -> track.isLocked && track.clips.any { it.id in clipIds } }) return null
        var changed = false
        val tracks = timeline.tracks.map { track ->
            if (track.clips.none { it.id in clipIds }) return@map track
            track.copy(
                clips = track.clips.map { clip ->
                    if (clip.id !in clipIds) return@map clip
                    val updated = transform(clip)
                    if (updated != clip) changed = true
                    updated
                },
            )
        }
        return if (changed) timeline.copy(tracks = tracks) else null
    }
}
