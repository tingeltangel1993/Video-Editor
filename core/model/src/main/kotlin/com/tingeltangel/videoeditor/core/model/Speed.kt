package com.tingeltangel.videoeditor.core.model

import kotlin.math.abs
import kotlin.math.max

/**
 * Tempo von Video- und Tonclips ([Clip.speed]). Der benutzte Quellabschnitt bleibt gleich, die
 * Länge auf der Timeline ändert sich (doppeltes Tempo = halbe Länge). Spätere Clips derselben
 * Spur rücken um die Längenänderung nach (Ripple), damit nichts überlappt und Lücken erhalten
 * bleiben. Keyframes hängen an der Quellzeit und bleiben am Inhalt.
 */
object SpeedEdits {
    const val MIN_SPEED = 0.25f
    const val MAX_SPEED = 4f
    val PRESETS = listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f, 3f, 4f)

    /** Tempo gibt es für Video und Ton (Bilder und Texte haben keine Zeitachse). */
    fun supports(clip: Clip): Boolean = clip.type == MediaType.VIDEO || clip.type == MediaType.AUDIO

    /**
     * Setzt das Tempo der Clips [clipIds] (der Aufrufer erweitert um verknüpfte Partner) auf
     * [speed]; [preservePitch] = null lässt die Tonhöhen-Einstellung unverändert. Die neue Länge
     * wird auf Bildgrenzen gerundet. Null, wenn nichts geändert wurde oder eine Spur gesperrt ist.
     */
    fun setSpeed(timeline: Timeline, clipIds: Set<String>, speed: Float, frameRate: FrameRate, preservePitch: Boolean? = null): Timeline? {
        val target = speed.coerceIn(MIN_SPEED, MAX_SPEED)
        val frame = frameRate.frameDurationUs.coerceAtLeast(1L)
        var changed = false
        val tracks = timeline.tracks.map { track ->
            val hits = track.clips.filter { it.id in clipIds && supports(it) }
            if (hits.isEmpty()) return@map track
            if (track.isLocked) return null
            // Von hinten nach vorn: Verschiebungen späterer Clips summieren sich korrekt
            var clips = track.clips.sortedBy { it.startUs }
            for (hit in hits.sortedByDescending { it.startUs }) {
                val clip = clips.first { it.id == hit.id }
                val pitch = preservePitch ?: clip.preservePitch
                if (abs(clip.speed - target) < 1e-4f && pitch == clip.preservePitch) continue
                val source = clip.sourceDurationUs
                val raw = Math.round(source / target.toDouble())
                // Ende auf eine Bildgrenze (wie alle Schnittkanten), mindestens ein Bild
                val end = Timecode.snapToFrame(clip.startUs + raw, frameRate)
                val duration = max(frame, end - clip.startUs)
                val delta = duration - clip.durationUs
                val oldEnd = clip.endUs
                clips = clips.map { c ->
                    when {
                        c.id == clip.id -> c.copy(durationUs = duration, speed = target, preservePitch = pitch).clampFades()
                        c.startUs >= oldEnd && delta != 0L -> c.copy(startUs = c.startUs + delta)
                        else -> c
                    }
                }
                changed = true
            }
            track.copy(clips = clips)
        }
        return if (changed) timeline.copy(tracks = tracks) else null
    }

    /** Anzeige wie „1,5×“. */
    fun label(speed: Float): String {
        val rounded = Math.round(speed * 100f) / 100f
        val text = if (rounded == rounded.toInt().toFloat()) rounded.toInt().toString() else rounded.toString().trimEnd('0')
        return text.replace('.', ',') + "×"
    }
}
