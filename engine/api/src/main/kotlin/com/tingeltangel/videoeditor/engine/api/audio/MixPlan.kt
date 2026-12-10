package com.tingeltangel.videoeditor.engine.api.audio

import com.tingeltangel.videoeditor.core.model.AudioEffect
import com.tingeltangel.videoeditor.core.model.AudioMath
import com.tingeltangel.videoeditor.core.model.Clip
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.TrackType

/**
 * Stereo-PCM-Quelle im Mixformat (Float, verschachtelt L/R, Rate des Mixers).
 * Lesen außerhalb der Quelle liefert Stille. Muss aus dem Audio-Thread ohne Sperren und ohne
 * Speicheranforderung lesbar sein.
 */
interface PcmSource {
    val frames: Long

    /** Liest [count] Stereo-Frames ab [frame] nach [dst] ab Frame-Index [dstFrame]. */
    fun read(frame: Long, dst: FloatArray, dstFrame: Int, count: Int)
}

/** PCM im Speicher (Tests, kurze Quellen). */
class FloatArrayPcmSource(private val samples: FloatArray) : PcmSource {
    override val frames: Long = samples.size / 2L

    override fun read(frame: Long, dst: FloatArray, dstFrame: Int, count: Int) {
        for (i in 0 until count) {
            val f = frame + i
            val o = (dstFrame + i) * 2
            if (f < 0 || f >= frames) {
                dst[o] = 0f; dst[o + 1] = 0f
            } else {
                dst[o] = samples[(f * 2).toInt()]; dst[o + 1] = samples[(f * 2 + 1).toInt()]
            }
        }
    }
}

fun interface SourceLookup {
    fun source(assetId: String): PcmSource?
}

/**
 * Ein Clip in Sample-Frames des Mixers. [sourceKey] wählt die Tonquelle (bei geändertem Tempo
 * eine umgerechnete Fassung, siehe [AudioSourceKey]); [sourceStartFrame] zählt in dieser Quelle.
 */
class PlanClip(
    val clip: Clip,
    val startFrame: Long,
    val endFrame: Long,
    val sourceStartFrame: Long,
    val sourceKey: String = clip.assetId,
)

/**
 * Eine Audiospur: Effektkette (vor dem Fader), Verstärkung (Lautstärke, 0 wenn stumm/nicht solo)
 * und Panorama.
 */
class PlanTrack(
    val id: String,
    val gain: Float,
    val panLeft: Float,
    val panRight: Float,
    val clips: List<PlanClip>,
    val effects: List<AudioEffect> = emptyList(),
)

/**
 * Unveränderlicher Mischplan – aus dem Projekt abgeleitet und dem Audio-Thread als Ganzes
 * übergeben (keine geteilten veränderlichen Daten zwischen Oberfläche und Echtzeit-Thread).
 */
class MixPlan(
    val sampleRate: Int,
    val tracks: List<PlanTrack>,
    val masterGain: Float,
    val limiter: Boolean,
    val durationFrames: Long,
    val masterEffects: List<AudioEffect> = emptyList(),
) {
    fun framesToUs(frames: Long): Long = frames * 1_000_000L / sampleRate

    companion object {
        fun usToFrames(us: Long, sampleRate: Int): Long = Math.round(us * sampleRate / 1_000_000.0)

        fun empty(sampleRate: Int) = MixPlan(sampleRate, emptyList(), 1f, true, 0L)

        fun build(project: Project, sampleRate: Int): MixPlan {
            val timeline = project.timeline
            val tracks = timeline.tracks.filter { it.type == TrackType.AUDIO }.map { track ->
                val (left, right) = AudioMath.panGains(track.pan)
                PlanTrack(
                    id = track.id,
                    gain = if (timeline.isAudible(track)) track.volume.coerceIn(0f, AudioMath.MAX_TRACK_GAIN) else 0f,
                    panLeft = left,
                    panRight = right,
                    clips = track.clips.map { clip ->
                        PlanClip(
                            clip = clip,
                            startFrame = usToFrames(clip.startUs, sampleRate),
                            endFrame = usToFrames(clip.endUs, sampleRate),
                            // Umgerechnete Fassung: Frame n gehört zur Quellzeit n · Tempo
                            sourceStartFrame = if (AudioSourceKey.isStretched(clip)) {
                                Math.round(usToFrames(clip.sourceInUs, sampleRate) / AudioSourceKey.speed(clip))
                            } else {
                                usToFrames(clip.sourceInUs, sampleRate)
                            },
                            sourceKey = AudioSourceKey.of(clip),
                        )
                    },
                    effects = track.effects,
                )
            }
            val master = timeline.master
            return MixPlan(
                sampleRate = sampleRate,
                tracks = tracks,
                masterGain = if (master.isMuted) 0f else AudioMath.dbToGain(master.gainDb),
                limiter = master.limiter,
                durationFrames = usToFrames(timeline.durationUs, sampleRate),
                masterEffects = master.effects,
            )
        }
    }
}
