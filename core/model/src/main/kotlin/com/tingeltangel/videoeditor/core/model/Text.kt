package com.tingeltangel.videoeditor.core.model

import kotlinx.serialization.Serializable
import kotlin.math.roundToInt

/**
 * Text und Untertitel.
 *
 * Ein Text ist ein Clip vom Typ [MediaType.TEXT] (ohne Mediendatei) auf einer Textspur
 * ([TrackType.TEXT]) oder der Untertitelspur ([TrackType.SUBTITLE]). Inhalt, Schrift und
 * Animation stehen in [Clip.text]; Position, Größe, Drehung und Deckkraft in [Clip.look]
 * ([ClipLook.transform]) – damit gelten dieselben Keyframes ([Clip.keyframes]) wie bei Videos.
 *
 * Untertitel mit [TextContent.useGlobalStyle] übernehmen Schrift und Position aus
 * [Timeline.subtitleStyle]; einzeln formatierte Untertitel nutzen ihren eigenen Stil.
 *
 * Gezeichnet wird über allen Videospuren: zuerst die Textspuren (unterste zuerst), dann die
 * Untertitel – in Vorschau und Export gleich.
 */

/** Ausrichtung mehrzeiliger Texte. */
@Serializable
enum class TextAlign(val label: String) {
    LEFT("Links"),
    CENTER("Mitte"),
    RIGHT("Rechts"),
}

/** Ein- und Ausblendeffekte eines Textes. */
@Serializable
enum class TextAnimation(val label: String) {
    NONE("Keine"),
    FADE("Blende"),
    SLIDE_UP("Von unten"),
    SLIDE_DOWN("Von oben"),
    ZOOM("Zoom"),
    TYPEWRITER("Schreibmaschine"),
}

/**
 * Schrift und Gestaltung. Größen in Punkt bezogen auf ein Bild mit 1080 px kurzer Seite
 * (bei 4K doppelt so viele Pixel, in der kleinen Vorschau entsprechend weniger – überall
 * dasselbe Bild). Farben als ARGB.
 */
@Serializable
data class TextStyle(
    val fontId: String = Fonts.DEFAULT,
    val sizePt: Float = 72f,
    val color: Int = WHITE,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val align: TextAlign = TextAlign.CENTER,
    /** Hintergrundbox hinter dem Text. */
    val background: Boolean = false,
    val backgroundColor: Int = 0x99000000.toInt(),
    /** Umrandung in Punkt (0 = aus). */
    val outlineWidth: Float = 0f,
    val outlineColor: Int = BLACK,
    val shadow: Boolean = false,
    val shadowColor: Int = 0xCC000000.toInt(),
    /** Weichheit des Schattens in Punkt. */
    val shadowBlur: Float = 6f,
    /** Versatz des Schattens in Punkt (nach rechts unten). */
    val shadowOffset: Float = 3f,
    /** Zeilenabstand als Vielfaches der Schrifthöhe. */
    val lineSpacing: Float = 1f,
    /** Zeichenabstand in em (0 = normal). */
    val letterSpacing: Float = 0f,
    /** Größte Zeilenbreite als Anteil der Bildbreite; längere Zeilen werden umbrochen. */
    val maxWidth: Float = 0.9f,
) {
    fun clamped(): TextStyle = copy(
        sizePt = sizePt.coerceIn(MIN_SIZE, MAX_SIZE),
        outlineWidth = outlineWidth.coerceIn(0f, MAX_OUTLINE),
        shadowBlur = shadowBlur.coerceIn(0f, 40f),
        shadowOffset = shadowOffset.coerceIn(-40f, 40f),
        lineSpacing = lineSpacing.coerceIn(MIN_LINE_SPACING, MAX_LINE_SPACING),
        letterSpacing = letterSpacing.coerceIn(MIN_LETTER_SPACING, MAX_LETTER_SPACING),
        maxWidth = maxWidth.coerceIn(0.2f, 1f),
    )

    companion object {
        const val WHITE = 0xFFFFFFFF.toInt()
        const val BLACK = 0xFF000000.toInt()
        const val MIN_SIZE = 8f
        const val MAX_SIZE = 400f
        const val MAX_OUTLINE = 20f
        const val MIN_LINE_SPACING = 0.6f
        const val MAX_LINE_SPACING = 3f
        const val MIN_LETTER_SPACING = -0.2f
        const val MAX_LETTER_SPACING = 1f

        /** Vorgabe für Untertitel: weiß auf halbtransparenter Box, gut lesbar auf jedem Bild. */
        val SUBTITLE = TextStyle(sizePt = 46f, background = true, backgroundColor = 0x99000000.toInt(), maxWidth = 0.86f)
    }
}

/** Gemeinsamer Stil aller Untertitel ohne eigene Formatierung, samt Position im Bild. */
@Serializable
data class SubtitleStyle(
    val style: TextStyle = TextStyle.SUBTITLE,
    /** Mittelpunkt als Anteil der Bildbreite/-höhe ab Bildmitte (+Y = nach oben). */
    val positionX: Float = 0f,
    val positionY: Float = -0.38f,
) {
    val transform: ClipTransform get() = ClipTransform(positionX = positionX, positionY = positionY)
}

/** Inhalt eines Text- oder Untertitelclips. */
@Serializable
data class TextContent(
    val text: String,
    val style: TextStyle = TextStyle(),
    /** Nur Untertitel: Stil und Position aus [Timeline.subtitleStyle]. */
    val useGlobalStyle: Boolean = false,
    val animationIn: TextAnimation = TextAnimation.NONE,
    val animationInUs: Long = DEFAULT_ANIMATION_US,
    val animationOut: TextAnimation = TextAnimation.NONE,
    val animationOutUs: Long = DEFAULT_ANIMATION_US,
) {
    companion object {
        const val DEFAULT_ANIMATION_US = 500_000L
        const val MAX_ANIMATION_US = 5_000_000L
        const val MAX_LENGTH = 2_000
    }
}

/** Schriften: mitgelieferte (Asset) und vom Nutzer importierte (TTF/OTF). */
object Fonts {
    const val USER_PREFIX = "user:"
    const val DEFAULT = "roboto"

    /** Mitgelieferte Schriften in Anzeige-Reihenfolge: ID, Name, Hinweis. */
    data class Builtin(val id: String, val label: String, val note: String = "", val hasBold: Boolean = true)

    val BUILTIN = listOf(
        // Arial selbst darf nicht mitgeliefert werden: Arimo hat exakt dieselben Zeichenbreiten
        Builtin("arial", "Arial", "als Arimo (gleiche Laufweite)"),
        Builtin("roboto", "Roboto"),
        Builtin("montserrat", "Montserrat"),
        Builtin("opensans", "Open Sans"),
        Builtin("lato", "Lato"),
        Builtin("oswald", "Oswald"),
        Builtin("bebasneue", "Bebas Neue", "nur eine Stärke", hasBold = false),
        Builtin("poppins", "Poppins"),
    )

    fun builtin(id: String): Builtin? = BUILTIN.firstOrNull { it.id == id }

    fun isUser(id: String) = id.startsWith(USER_PREFIX)

    fun userId(fileName: String) = USER_PREFIX + fileName
}

// region Auswertung

/** Zustand eines Textes in einem Bild: Deckkraft, Versatz, Größe und sichtbare Zeichen. */
data class TextFrame(
    val text: String,
    val style: TextStyle,
    val transform: ClipTransform,
    /** Clip, aus dem der Text stammt (Tracking-Kopplung). */
    val clipId: String? = null,
)

object TextRendering {
    /** Pixel je Punkt bei einem Bild von [width] × [height]. */
    fun pxPerPt(width: Int, height: Int): Float = minOf(width, height) / 1080f

    /**
     * Was von einem Text- oder Untertitelclip an [timelineUs] zu sehen ist (null = nichts):
     * Stil (global oder eigen), Transformation samt Keyframes und Ein-/Ausblendung.
     */
    fun frameAt(clip: Clip, timelineUs: Long, subtitles: SubtitleStyle): TextFrame? {
        val content = clip.text ?: return null
        if (timelineUs < clip.startUs || timelineUs >= clip.endUs) return null
        val global = content.useGlobalStyle
        val style = if (global) subtitles.style else content.style
        val base = if (global) subtitles.transform else clip.lookAtTimeline(timelineUs).transform
        var opacity = base.opacity
        var scale = base.scale
        var dy = 0f
        var text = content.text
        val intoClip = timelineUs - clip.startUs
        val untilEnd = clip.endUs - timelineUs
        fun progress(elapsed: Long, length: Long) = if (length <= 0) 1f else (elapsed.toFloat() / length).coerceIn(0f, 1f)
        // Ein- und Ausblendung höchstens über die halbe Cliplänge, damit sie sich nicht überlappen
        val half = clip.durationUs / 2
        if (content.animationIn != TextAnimation.NONE) {
            val p = progress(intoClip, minOf(content.animationInUs, half))
            when (content.animationIn) {
                TextAnimation.FADE -> opacity *= p
                TextAnimation.SLIDE_UP -> { dy -= (1f - smooth(p)) * SLIDE; opacity *= p }
                TextAnimation.SLIDE_DOWN -> { dy += (1f - smooth(p)) * SLIDE; opacity *= p }
                TextAnimation.ZOOM -> { scale *= 0.5f + 0.5f * smooth(p); opacity *= p }
                TextAnimation.TYPEWRITER -> text = text.take((text.length * p).roundToInt())
                TextAnimation.NONE -> Unit
            }
        }
        if (content.animationOut != TextAnimation.NONE) {
            val p = progress(untilEnd, minOf(content.animationOutUs, half))
            when (content.animationOut) {
                TextAnimation.FADE -> opacity *= p
                TextAnimation.SLIDE_UP -> { dy += (1f - smooth(p)) * SLIDE; opacity *= p }
                TextAnimation.SLIDE_DOWN -> { dy -= (1f - smooth(p)) * SLIDE; opacity *= p }
                TextAnimation.ZOOM -> { scale *= 0.5f + 0.5f * smooth(p); opacity *= p }
                TextAnimation.TYPEWRITER -> text = text.take((text.length * p).roundToInt())
                TextAnimation.NONE -> Unit
            }
        }
        if (opacity <= 0f || text.isBlank()) return null
        return TextFrame(text, style, base.copy(opacity = opacity.coerceIn(0f, 1f), scale = scale, positionY = base.positionY + dy))
    }

    /** Alle Texte an [timelineUs] in Zeichenreihenfolge: Textspuren von unten nach oben, dann Untertitel. */
    fun layersAt(project: Project, timelineUs: Long): List<TextFrame> {
        val result = ArrayList<TextFrame>()
        for (type in listOf(TrackType.TEXT, TrackType.SUBTITLE)) {
            for (track in project.timeline.tracks.asReversed()) {
                if (track.type != type || !track.isVisible) continue
                val clip = track.clipAt(timelineUs) ?: continue
                frameAt(clip, timelineUs, project.timeline.subtitleStyle)?.let { result += it.copy(clipId = clip.id) }
            }
        }
        return result
    }

    private fun smooth(t: Float) = 1f - (1f - t) * (1f - t)

    /** Weg einer Gleit-Animation als Anteil der Bildhöhe. */
    const val SLIDE = 0.08f
}

// endregion

// region Bearbeitung

/** Text- und Untertitelbearbeitung – rein funktional, gesperrte Spuren bleiben unverändert (null). */
object TextEdits {
    const val TEXT_TRACK_PREFIX = "T"
    const val SUBTITLE_TRACK_ID = "S1"
    const val DEFAULT_DURATION_US = 3_000_000L
    const val MIN_DURATION_US = 100_000L

    fun isText(clip: Clip) = clip.type == MediaType.TEXT

    /** Name eines Textclips in der Timeline: erste Zeile, gekürzt. */
    fun clipName(text: String): String = text.lineSequence().firstOrNull { it.isNotBlank() }?.trim()?.take(40)?.ifEmpty { null } ?: "Text"

    /** Textspur (oberhalb der Videospuren) – vorhanden oder neu angelegt. */
    fun ensureTextTrack(timeline: Timeline): Pair<Timeline, Track> {
        timeline.tracks.lastOrNull { it.type == TrackType.TEXT }?.let { return timeline to it }
        val added = TimelineOps.addTrack(timeline, TrackType.TEXT)
        return added to added.tracks.first { it.type == TrackType.TEXT }
    }

    /** Untertitelspur (ganz oben) – vorhanden oder neu angelegt. */
    fun ensureSubtitleTrack(timeline: Timeline): Pair<Timeline, Track> {
        timeline.tracks.firstOrNull { it.type == TrackType.SUBTITLE }?.let { return timeline to it }
        val added = TimelineOps.addTrack(timeline, TrackType.SUBTITLE)
        return added to added.tracks.first { it.type == TrackType.SUBTITLE }
    }

    /**
     * Neuer Text an [atUs] mit [durationUs] auf der ersten Textspur, auf der dort Platz ist;
     * sonst auf einer neuen Textspur. Liefert die Timeline und die ID des neuen Clips.
     */
    fun addText(
        timeline: Timeline,
        text: String,
        atUs: Long,
        style: TextStyle = TextStyle(),
        durationUs: Long = DEFAULT_DURATION_US,
        newId: () -> String,
    ): Pair<Timeline, String> {
        var t = ensureTextTrack(timeline).first
        val start = atUs.coerceAtLeast(0L)
        val duration = durationUs.coerceAtLeast(MIN_DURATION_US)
        val ascending = ClipEdits.tracksOfTypeAscending(t, TrackType.TEXT)
        var track = ascending.firstOrNull { !it.isLocked && TimelineOps.isFree(it, start, duration) }
        if (track == null) {
            t = TimelineOps.addTrack(t, TrackType.TEXT)
            track = ClipEdits.tracksOfTypeAscending(t, TrackType.TEXT).last()
        }
        val id = newId()
        val clip = textClip(id, text, start, duration, TextContent(text.take(TextContent.MAX_LENGTH), style.clamped()))
        return TimelineOps.updateTrack(t, track.id) { it.copy(clips = (it.clips + clip).sortedBy { c -> c.startUs }) } to id
    }

    fun textClip(id: String, text: String, startUs: Long, durationUs: Long, content: TextContent) = Clip(
        id = id, assetId = "", name = clipName(text), type = MediaType.TEXT, startUs = startUs, durationUs = durationUs, text = content,
    )

    /** Inhalt eines Textclips ändern (Name folgt dem Text). */
    fun update(timeline: Timeline, clipIds: Set<String>, transform: (TextContent) -> TextContent): Timeline? {
        var changed = false
        val tracks = timeline.tracks.map { track ->
            if (track.clips.none { it.id in clipIds && it.text != null }) return@map track
            if (track.isLocked) return null
            track.copy(clips = track.clips.map { clip ->
                val content = clip.text
                if (clip.id !in clipIds || content == null) return@map clip
                val next = transform(content).let { it.copy(text = it.text.take(TextContent.MAX_LENGTH), style = it.style.clamped()) }
                if (next == content) clip else {
                    changed = true
                    clip.copy(text = next, name = clipName(next.text))
                }
            })
        }
        return if (changed) timeline.copy(tracks = tracks) else null
    }

    fun setText(timeline: Timeline, clipId: String, text: String) = update(timeline, setOf(clipId)) { it.copy(text = text) }

    fun setStyle(timeline: Timeline, clipIds: Set<String>, transform: (TextStyle) -> TextStyle) =
        update(timeline, clipIds) { it.copy(style = transform(it.style)) }

    /** Ein- oder Ausblendung setzen. */
    fun setAnimation(timeline: Timeline, clipIds: Set<String>, entering: Boolean, animation: TextAnimation, durationUs: Long? = null) =
        update(timeline, clipIds) {
            val d = durationUs?.coerceIn(0L, TextContent.MAX_ANIMATION_US)
            if (entering) it.copy(animationIn = animation, animationInUs = d ?: it.animationInUs)
            else it.copy(animationOut = animation, animationOutUs = d ?: it.animationOutUs)
        }

    /** Position/Größe/Drehung/Deckkraft eines Textes ohne Keyframes. */
    fun setTransform(timeline: Timeline, clipIds: Set<String>, transform: (ClipTransform) -> ClipTransform): Timeline? {
        var changed = false
        val tracks = timeline.tracks.map { track ->
            if (track.clips.none { it.id in clipIds && it.text != null }) return@map track
            if (track.isLocked) return null
            track.copy(clips = track.clips.map { clip ->
                if (clip.id !in clipIds || clip.text == null) return@map clip
                val next = transform(clip.look.transform).clamped()
                if (next == clip.look.transform) clip else {
                    changed = true
                    clip.copy(look = clip.look.copy(transform = next))
                }
            })
        }
        return if (changed) timeline.copy(tracks = tracks) else null
    }
}

/**
 * Untertitel bearbeiten: hinzufügen, Zeiten ändern, teilen, zusammenführen, verschieben, Stil.
 * Untertitel liegen auf der Untertitelspur und überlappen sich nicht.
 */
object SubtitleEdits {
    /** Ein erkanntes oder importiertes Segment (Timeline-Zeiten). */
    data class Segment(val startUs: Long, val endUs: Long, val text: String)

    fun subtitleTrack(timeline: Timeline): Track? = timeline.tracks.firstOrNull { it.type == TrackType.SUBTITLE }

    fun subtitles(timeline: Timeline): List<Clip> = subtitleTrack(timeline)?.clips.orEmpty().sortedBy { it.startUs }

    /**
     * Segmente als Untertitel einfügen. [replaceRange]: vorhandene Untertitel, die in diesem
     * Bereich beginnen, werden ersetzt (erneute Erkennung). Überlappungen werden aufgelöst,
     * indem ein Untertitel spätestens beim Beginn des nächsten endet.
     */
    fun addSegments(timeline: Timeline, segments: List<Segment>, replaceRange: LongRange? = null, newId: () -> String): Pair<Timeline, List<String>>? {
        val (t, track) = TextEdits.ensureSubtitleTrack(timeline)
        if (track.isLocked) return null
        val kept = track.clips.filter { replaceRange == null || it.startUs !in replaceRange }
        val cleaned = segments
            .map { segment -> segment.copy(text = segment.text.lines().map { it.trim().replace(Regex("[ \\t]+"), " ") }.filter { it.isNotEmpty() }.joinToString("\n")) }
            .filter { it.text.isNotEmpty() && it.endUs > it.startUs && it.startUs >= 0 }
            .sortedBy { it.startUs }
        val added = ArrayList<Clip>()
        for ((index, segment) in cleaned.withIndex()) {
            val nextStart = cleaned.getOrNull(index + 1)?.startUs ?: Long.MAX_VALUE
            val blockers = kept.filter { it.startUs >= segment.startUs }.minOfOrNull { it.startUs } ?: Long.MAX_VALUE
            val previousEnd = (kept + added).filter { it.startUs <= segment.startUs }.maxOfOrNull { it.endUs } ?: 0L
            val start = maxOf(segment.startUs, previousEnd)
            val end = minOf(segment.endUs, nextStart, blockers)
            if (end - start < TextEdits.MIN_DURATION_US) continue
            added += subtitleClip(newId(), segment.text, start, end - start)
        }
        if (added.isEmpty()) return null
        val result = TimelineOps.updateTrack(t, track.id) { it.copy(clips = (kept + added).sortedBy { c -> c.startUs }) }
        return result to added.map { it.id }
    }

    fun subtitleClip(id: String, text: String, startUs: Long, durationUs: Long) =
        TextEdits.textClip(id, text, startUs, durationUs, TextContent(text, TextStyle.SUBTITLE, useGlobalStyle = true))

    /** Neuer, leerer Untertitel an [atUs] (bis zum nächsten Untertitel, höchstens [durationUs]). */
    fun addAt(timeline: Timeline, atUs: Long, text: String, durationUs: Long = 2_000_000L, newId: () -> String): Pair<Timeline, String>? {
        val (t, track) = TextEdits.ensureSubtitleTrack(timeline)
        if (track.isLocked) return null
        if (track.clipAt(atUs) != null) return null
        val next = track.clips.filter { it.startUs > atUs }.minOfOrNull { it.startUs } ?: Long.MAX_VALUE
        val end = minOf(atUs + durationUs, next)
        if (end - atUs < TextEdits.MIN_DURATION_US) return null
        val id = newId()
        val clip = subtitleClip(id, text, atUs, end - atUs)
        return TimelineOps.updateTrack(t, track.id) { it.copy(clips = (it.clips + clip).sortedBy { c -> c.startUs }) } to id
    }

    /**
     * Anfang und Ende eines Untertitels setzen; Nachbarn begrenzen den Bereich (keine
     * Überlappung), Mindestlänge [TextEdits.MIN_DURATION_US].
     */
    fun setTimes(timeline: Timeline, clipId: String, startUs: Long, endUs: Long): Timeline? {
        val track = timeline.trackOf(clipId) ?: return null
        if (track.isLocked) return null
        val clip = track.clips.first { it.id == clipId }
        val others = track.clips.filter { it.id != clipId }
        val prevEnd = others.filter { it.startUs < clip.startUs }.maxOfOrNull { it.endUs } ?: 0L
        val nextStart = others.filter { it.startUs > clip.startUs }.minOfOrNull { it.startUs } ?: Long.MAX_VALUE
        val start = startUs.coerceIn(prevEnd, maxOf(prevEnd, nextStart - TextEdits.MIN_DURATION_US))
        val end = endUs.coerceIn(start + TextEdits.MIN_DURATION_US, nextStart.coerceAtLeast(start + TextEdits.MIN_DURATION_US))
        if (start == clip.startUs && end == clip.endUs) return null
        // Keyframes hängen an der Quellzeit: beim Verschieben des Anfangs die Quelle mitziehen
        val moved = clip.copy(startUs = start, durationUs = end - start, sourceInUs = clip.sourceInUs + (start - clip.startUs).coerceAtLeast(-clip.sourceInUs))
        return TimelineOps.updateTrack(timeline, track.id) { it.copy(clips = (others + moved).sortedBy { c -> c.startUs }) }
    }

    /** Verschiebt Untertitel zeitlich um [deltaUs] (ohne Überlappung mit anderen; sonst null). */
    fun shift(timeline: Timeline, clipIds: Set<String>, deltaUs: Long): Timeline? {
        if (deltaUs == 0L) return null
        val track = subtitleTrack(timeline) ?: return null
        if (track.isLocked) return null
        val moving = track.clips.filter { it.id in clipIds }
        if (moving.isEmpty()) return null
        if (moving.any { it.startUs + deltaUs < 0 }) return null
        val moved = moving.map { it.copy(startUs = it.startUs + deltaUs) }
        val staying = track.clips.filter { it.id !in clipIds }
        if (moved.any { m -> staying.any { it.startUs < m.endUs && m.startUs < it.endUs } }) return null
        return TimelineOps.updateTrack(timeline, track.id) { it.copy(clips = (staying + moved).sortedBy { c -> c.startUs }) }
    }

    /**
     * Teilt einen Untertitel bei [atUs]. Der Text wird an der Wortgrenze geteilt, die zeitlich
     * am besten passt ([textSplit] = Zeichenposition überschreibt das). Liefert die IDs beider Teile.
     */
    fun split(timeline: Timeline, clipId: String, atUs: Long, textSplit: Int? = null, newId: () -> String): Pair<Timeline, Pair<String, String>>? {
        val track = timeline.trackOf(clipId) ?: return null
        if (track.isLocked) return null
        val clip = track.clips.first { it.id == clipId }
        val content = clip.text ?: return null
        if (atUs - clip.startUs < TextEdits.MIN_DURATION_US || clip.endUs - atUs < TextEdits.MIN_DURATION_US) return null
        val fraction = (atUs - clip.startUs).toDouble() / clip.durationUs
        val index = (textSplit ?: wordBoundary(content.text, fraction)).coerceIn(0, content.text.length)
        val firstText = content.text.substring(0, index).trim()
        val secondText = content.text.substring(index).trim()
        val secondId = newId()
        val first = clip.copy(durationUs = atUs - clip.startUs, text = content.copy(text = firstText.ifEmpty { content.text }), name = TextEdits.clipName(firstText.ifEmpty { content.text }))
        val second = clip.copy(
            id = secondId, startUs = atUs, durationUs = clip.endUs - atUs, sourceInUs = clip.sourceInUs + (atUs - clip.startUs),
            text = content.copy(text = secondText.ifEmpty { content.text }), name = TextEdits.clipName(secondText.ifEmpty { content.text }),
        )
        val clips = track.clips.filter { it.id != clipId } + first + second
        return TimelineOps.updateTrack(timeline, track.id) { it.copy(clips = clips.sortedBy { c -> c.startUs }) } to (clip.id to secondId)
    }

    /** Wortgrenze, die am nächsten am Anteil [fraction] des Textes liegt. */
    fun wordBoundary(text: String, fraction: Double): Int {
        val target = (text.length * fraction).roundToInt()
        val spaces = text.indices.filter { text[it] == ' ' || text[it] == '\n' }
        return spaces.minByOrNull { kotlin.math.abs(it - target) } ?: target
    }

    /**
     * Führt Untertitel zusammen (nach Zeit sortiert): Text mit Leerzeichen verbunden, vom Anfang
     * des ersten bis zum Ende des letzten. Dazwischen liegende andere Untertitel gibt es nicht
     * (alle liegen auf einer Spur); Lücken werden gefüllt.
     */
    fun merge(timeline: Timeline, clipIds: Set<String>): Pair<Timeline, String>? {
        val track = subtitleTrack(timeline) ?: return null
        if (track.isLocked) return null
        val parts = track.clips.filter { it.id in clipIds && it.text != null }.sortedBy { it.startUs }
        if (parts.size < 2) return null
        val first = parts.first()
        val between = track.clips.filter { it.id !in clipIds && it.startUs < parts.last().endUs && it.endUs > first.startUs }
        if (between.isNotEmpty()) return null
        val text = parts.joinToString(" ") { it.text!!.text.trim() }.trim()
        val merged = first.copy(
            durationUs = parts.last().endUs - first.startUs,
            text = first.text!!.copy(text = text),
            name = TextEdits.clipName(text),
        )
        val clips = track.clips.filter { it.id !in clipIds } + merged
        return TimelineOps.updateTrack(timeline, track.id) { it.copy(clips = clips.sortedBy { c -> c.startUs }) } to merged.id
    }

    /** Stil eines Untertitels: global ([global] = true) oder eigener Stil (startet mit dem globalen). */
    fun setUseGlobal(timeline: Timeline, clipIds: Set<String>, global: Boolean, subtitles: SubtitleStyle): Timeline? {
        var changed = false
        val tracks = timeline.tracks.map { track ->
            if (track.clips.none { it.id in clipIds && it.text != null }) return@map track
            if (track.isLocked) return null
            track.copy(clips = track.clips.map { clip ->
                val content = clip.text
                if (clip.id !in clipIds || content == null || content.useGlobalStyle == global) return@map clip
                changed = true
                if (global) clip.copy(text = content.copy(useGlobalStyle = true))
                else clip.copy(
                    text = content.copy(useGlobalStyle = false, style = subtitles.style),
                    look = clip.look.copy(transform = clip.look.transform.copy(positionX = subtitles.positionX, positionY = subtitles.positionY)),
                )
            })
        }
        return if (changed) timeline.copy(tracks = tracks) else null
    }
}

// endregion

// region SRT

/** SubRip (.srt): Untertitel als Text mit Zeitangaben – lesen und schreiben. */
object Srt {
    fun format(clips: List<Clip>): String {
        val sb = StringBuilder()
        clips.filter { it.text != null && it.text.text.isNotBlank() }.sortedBy { it.startUs }.forEachIndexed { i, clip ->
            sb.append(i + 1).append("\r\n")
            sb.append(time(clip.startUs)).append(" --> ").append(time(clip.endUs)).append("\r\n")
            clip.text!!.text.trim().lines().forEach { sb.append(it.trimEnd()).append("\r\n") }
            sb.append("\r\n")
        }
        return sb.toString()
    }

    fun time(us: Long): String {
        val ms = (us + 500) / 1000
        val h = ms / 3_600_000
        val m = ms / 60_000 % 60
        val s = ms / 1000 % 60
        val f = ms % 1000
        return "%02d:%02d:%02d,%03d".format(h, m, s, f)
    }

    private val TIME = Regex("""(\d+):(\d{1,2}):(\d{1,2})[,.](\d{1,3})\s*-->\s*(\d+):(\d{1,2}):(\d{1,2})[,.](\d{1,3})""")

    /** Liest eine SRT-Datei; ungültige Blöcke werden übersprungen. */
    fun parse(text: String): List<SubtitleEdits.Segment> {
        val result = ArrayList<SubtitleEdits.Segment>()
        val blocks = text.replace("﻿", "").replace("\r\n", "\n").replace('\r', '\n').split(Regex("\n\\s*\n"))
        for (block in blocks) {
            val lines = block.trim().lines()
            val timeIndex = lines.indexOfFirst { TIME.containsMatchIn(it) }
            if (timeIndex < 0) continue
            val m = TIME.find(lines[timeIndex])!!.groupValues
            fun us(h: String, mi: String, s: String, f: String) =
                ((h.toLong() * 3600 + mi.toLong() * 60 + s.toLong()) * 1000 + f.padEnd(3, '0').toLong()) * 1000
            val start = us(m[1], m[2], m[3], m[4])
            val end = us(m[5], m[6], m[7], m[8])
            val body = lines.drop(timeIndex + 1).joinToString("\n").replace(Regex("<[^>]+>"), "").trim()
            if (body.isNotEmpty() && end > start) result += SubtitleEdits.Segment(start, end, body)
        }
        return result
    }
}

// endregion
