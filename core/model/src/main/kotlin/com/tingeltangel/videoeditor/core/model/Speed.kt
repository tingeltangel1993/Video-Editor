package com.tingeltangel.videoeditor.core.model

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Tempo von Video- und Tonclips ([Clip.speed]), 10 % bis 400 %, Standard 100 %. Der benutzte
 * Quellabschnitt bleibt gleich, die Länge auf der Timeline ändert sich (50 % = doppelte Länge,
 * 200 % = halbe, 400 % = ein Viertel). Keyframes hängen an der Quellzeit und bleiben am Inhalt.
 *
 * Schnittlogik (Ripple): Spätere Clips derselben Spur rücken um die Längenänderung nach, damit
 * nichts überschrieben wird und Lücken erhalten bleiben. Liegt ein nachrückender Clip mit einem
 * Partner auf einer anderen Spur verknüpft (Bild + Ton), rückt diese Spur ab derselben Stelle mit –
 * Bild und Ton bleiben synchron. Clips auf anderen Spuren bleiben stehen; Überlagerungen zwischen
 * Spuren werden nicht aufgelöst. Würden Clips sich überlappen oder liegt eine betroffene Spur
 * gesperrt, wird nichts geändert.
 */
object SpeedEdits {
    const val MIN_SPEED = 0.1f
    const val MAX_SPEED = 4f
    const val DEFAULT_SPEED = 1f

    /** Direkt wählbare Stufen: 10, 20, 25, 33, 50, 75, 100, 125, 150, 200, 300, 400 %. */
    val PRESETS = listOf(0.1f, 0.2f, 0.25f, 1f / 3f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f, 3f, 4f)

    /** Tempo gibt es für Video und Ton (Bilder und Texte haben keine Zeitachse). */
    fun supports(clip: Clip): Boolean = clip.type == MediaType.VIDEO || clip.type == MediaType.AUDIO

    /** KI-Zwischenbilder gibt es nur für Videoclips. */
    fun supportsInterpolation(clip: Clip): Boolean = clip.type == MediaType.VIDEO

    /** Gleiche Stufe (Anzeige, Hervorhebung): auf 0,5 % genau. */
    fun same(a: Float, b: Float): Boolean = abs(a - b) <= 0.005f * max(a, b)

    /** Liegt der Clip auf Normaltempo (100 %)? */
    fun isNormal(clip: Clip): Boolean = clip.speed == 1f

    /**
     * Setzt das Tempo der Clips [clipIds] (der Aufrufer erweitert um verknüpfte Partner) auf
     * [speed]. [preservePitch] bzw. [interpolate] = null lassen die Einstellung unverändert. Die
     * neue Länge wird auf Bildgrenzen gerundet; gespeichert wird das genaue Verhältnis von
     * Quellabschnitt zu Länge, damit die Quelle exakt bleibt (100 % → 33 % → 100 % ergibt wieder
     * die Ausgangslänge). Null, wenn nichts geändert wurde, eine Spur gesperrt ist oder Clips sich
     * überlappen würden.
     */
    fun setSpeed(
        timeline: Timeline,
        clipIds: Set<String>,
        speed: Float,
        frameRate: FrameRate,
        preservePitch: Boolean? = null,
        interpolate: Boolean? = null,
    ): Timeline? {
        val target = speed.coerceIn(MIN_SPEED, MAX_SPEED)
        val frame = frameRate.frameDurationUs.coerceAtLeast(1L)

        class Change(val trackId: String, val clip: Clip, val updated: Clip) {
            val delta get() = updated.durationUs - clip.durationUs
        }

        val changes = ArrayList<Change>()
        for (track in timeline.tracks) {
            for (clip in track.clips) {
                if (clip.id !in clipIds || !supports(clip)) continue
                if (track.isLocked) return null
                val pitch = preservePitch ?: clip.preservePitch
                val interp = if (supportsInterpolation(clip)) interpolate ?: clip.interpolateFrames else false
                val sameSpeed = same(clip.speed, target)
                val updated = if (sameSpeed && !(target == 1f && clip.speed != 1f)) {
                    clip.copy(preservePitch = pitch, interpolateFrames = interp)
                } else {
                    val span = clip.sourceDurationUs
                    // Stufe auf 6 Stellen (0,1f ist binär nicht exakt 0,1)
                    val ratio = Math.round(target * 1e6) / 1e6
                    // Ende auf die nächste Bildgrenze (wie alle Schnittkanten), mindestens ein Bild
                    val end = Timecode.snapToFrame(clip.startUs + Math.round(span / ratio) + frame / 2, frameRate)
                    val duration = max(frame, end - clip.startUs)
                    // Genaues Verhältnis speichern (Quelle bleibt exakt); 100 % bleibt exakt 1
                    val exact = if (target == 1f) 1f else (span.toDouble() / duration).toFloat()
                    clip.copy(durationUs = duration, speed = exact, preservePitch = pitch, interpolateFrames = interp).clampFades()
                }
                if (updated != clip) changes += Change(track.id, clip, updated)
            }
        }
        if (changes.isEmpty()) return null

        // Ripple: je Änderung die Spuren, die ab ihrem alten Ende nachrücken (eigene Spur, Spuren
        // verknüpfter Partner der nachrückenden Clips – bis nichts Neues hinzukommt)
        val trackOf = HashMap<String, String>()
        val byLink = HashMap<String, MutableList<Clip>>()
        for (track in timeline.tracks) for (clip in track.clips) {
            trackOf[clip.id] = track.id
            clip.linkId?.let { byLink.getOrPut(it) { ArrayList() } += clip }
        }
        // Je Spur: an welcher Stelle wie viel Zeit eingefügt (+) bzw. entfernt (−) wird. Bild und
        // verknüpfter Ton ergeben dieselbe Einfügung – sie zählt je Spur nur einmal.
        class Insert(val delta: Long, val own: Boolean)
        val inserts = HashMap<String, HashMap<Long, Insert>>()
        val changedIds = changes.associateBy { it.clip.id }
        for (change in changes) {
            val delta = change.delta
            if (delta == 0L) continue
            val cut = change.clip.endUs
            val rippled = linkedSetOf(change.trackId)
            val queue = ArrayDeque(listOf(change.trackId))
            while (queue.isNotEmpty()) {
                val track = timeline.track(queue.removeFirst()) ?: continue
                for (c in track.clips) {
                    if (c.startUs < cut || c.id == change.clip.id) continue
                    val partners = c.linkId?.let { byLink[it] }.orEmpty()
                    for (p in partners) {
                        val t = trackOf[p.id] ?: continue
                        if (rippled.add(t)) queue.addLast(t)
                    }
                }
            }
            for (trackId in rippled) {
                val own = trackId == change.trackId
                val atCut = inserts.getOrPut(trackId) { HashMap() }
                val existing = atCut[cut]
                // Die Änderung eines Clips auf der Spur selbst hat Vorrang vor einer mitgezogenen
                if (existing == null || (own && !existing.own)) atCut[cut] = Insert(delta, own)
            }
        }
        val shift = HashMap<String, Long>()
        for (track in timeline.tracks) {
            val atCut = inserts[track.id] ?: continue
            for (c in track.clips) {
                var s = 0L
                for ((cut, insert) in atCut) if (c.startUs >= cut) s += insert.delta
                if (s != 0L) shift[c.id] = s
            }
        }

        val tracks = timeline.tracks.map { track ->
            val moved = track.clips.any { (shift[it.id] ?: 0L) != 0L }
            val touched = moved || track.clips.any { it.id in changedIds }
            if (!touched) return@map track
            if (track.isLocked) return null
            val clips = track.clips.map { c ->
                val base = changedIds[c.id]?.updated ?: c
                val s = shift[c.id] ?: 0L
                if (s != 0L) base.copy(startUs = base.startUs + s) else base
            }.sortedBy { it.startUs }
            // Nichts darf sich überlappen oder vor 0 rutschen
            if (clips.any { it.startUs < 0 }) return null
            for (i in 1 until clips.size) if (clips[i].startUs < clips[i - 1].endUs) return null
            track.copy(clips = clips)
        }
        return timeline.copy(tracks = tracks)
    }

    /** Schaltet die KI-Zwischenbilder der Videoclips [clipIds] ein oder aus. Null, wenn nichts zu ändern ist. */
    fun setInterpolation(timeline: Timeline, clipIds: Set<String>, enabled: Boolean): Timeline? {
        var changed = false
        val tracks = timeline.tracks.map { track ->
            if (track.clips.none { it.id in clipIds && supportsInterpolation(it) && it.interpolateFrames != enabled }) return@map track
            if (track.isLocked) return null
            changed = true
            track.copy(clips = track.clips.map { if (it.id in clipIds && supportsInterpolation(it)) it.copy(interpolateFrames = enabled) else it })
        }
        return if (changed) timeline.copy(tracks = tracks) else null
    }

    /** Prozent für Anzeige und Eingabe (ganzzahlig, 33 % für ⅓). */
    fun percent(speed: Float): Int = (speed * 100f).roundToInt()

    /** Anzeige wie „150 %“. */
    fun label(speed: Float): String = "${percent(speed)} %"
}
