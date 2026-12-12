package com.tingeltangel.videoeditor.core.model

import kotlinx.serialization.Serializable

/**
 * Die Timeline. Spuren sind von oben nach unten sortiert, so wie sie angezeigt werden:
 * Videospuren oben (höchste Spur zuerst, sie liegt im Bild vorne), Audiospuren darunter.
 * Jede Spur ist eine eigenständige Einheit mit eigenen Clips und eigenen Zuständen
 * (stumm, solo, gesperrt, sichtbar, Lautstärke). Alle Zeiten sind Mikrosekunden.
 */
@Serializable
data class Timeline(
    val tracks: List<Track> = emptyList(),
    /** Master-Bus: Summe aller Audiospuren. */
    val master: MasterBus = MasterBus(),
    /** Gemeinsamer Stil aller Untertitel ohne eigene Formatierung (Teil der Bearbeitung: Rückgängig). */
    val subtitleStyle: SubtitleStyle = SubtitleStyle(),
) {
    val durationUs: Long get() = tracks.maxOfOrNull { it.endUs } ?: 0L
    val isEmpty: Boolean get() = tracks.all { it.clips.isEmpty() }

    fun track(id: String): Track? = tracks.firstOrNull { it.id == id }

    fun findClip(clipId: String): Clip? {
        for (track in tracks) {
            val clip = track.clips.firstOrNull { it.id == clipId }
            if (clip != null) return clip
        }
        return null
    }

    /** Hauptvideospur (unterste Videospur, „V1“). */
    fun primaryVideoTrack(): Track? = tracks.lastOrNull { it.type == TrackType.VIDEO }

    /** Erste Audiospur („A1“), nimmt den Originalton von Videos auf. */
    fun primaryAudioTrack(): Track? = tracks.firstOrNull { it.type == TrackType.AUDIO }

    /** Zweite Audiospur („A2“), für Musik und reine Audiodateien. */
    fun secondaryAudioTrack(): Track? = tracks.filter { it.type == TrackType.AUDIO }.getOrNull(1)

    fun replaceTrack(track: Track): Timeline = copy(tracks = tracks.map { if (it.id == track.id) track else it })

    val videoTracks: List<Track> get() = tracks.filter { it.type == TrackType.VIDEO }
    val audioTracks: List<Track> get() = tracks.filter { it.type == TrackType.AUDIO }
    val textTracks: List<Track> get() = tracks.filter { it.type == TrackType.TEXT }
    val subtitleTrack: Track? get() = tracks.firstOrNull { it.type == TrackType.SUBTITLE }

    fun trackOf(clipId: String): Track? = tracks.firstOrNull { track -> track.clips.any { it.id == clipId } }

    /** Der Clip, den der Zuschauer an dieser Stelle sieht: oberste sichtbare Videospur gewinnt. */
    fun topVisibleVideoClipAt(positionUs: Long): Clip? = videoLayersAt(positionUs).firstOrNull()

    /** Alle sichtbaren Videoebenen an einer Position, oberste zuerst (Überlagerung). */
    fun videoLayersAt(positionUs: Long): List<Clip> =
        tracks.filter { it.type == TrackType.VIDEO && it.isVisible }.mapNotNull { it.clipAt(positionUs) }

    /** Solo hat Vorrang: Ist irgendeine Audiospur solo, sind nur Solo-Spuren hörbar. */
    fun isAudible(track: Track): Boolean {
        if (track.type != TrackType.AUDIO || track.isMuted) return false
        val anySolo = tracks.any { it.type == TrackType.AUDIO && it.isSolo }
        return !anySolo || track.isSolo
    }

    val audibleAudioTracks: List<Track> get() = audioTracks.filter(::isAudible)

    companion object {
        const val DEFAULT_VIDEO_TRACKS = 4
        const val DEFAULT_AUDIO_TRACKS = 4

        /** V4 … V1 oben, A1 … A4 unten. */
        fun default(): Timeline = Timeline(
            (DEFAULT_VIDEO_TRACKS downTo 1).map { Track(id = "V$it", type = TrackType.VIDEO, name = "V$it") } +
                (1..DEFAULT_AUDIO_TRACKS).map { Track(id = "A$it", type = TrackType.AUDIO, name = "A$it") },
        )
    }
}

/**
 * Spurtyp. Reihenfolge in der Timeline von oben: Untertitel (S1), Textspuren (T…), Videospuren
 * (V…), Audiospuren (A…). Text- und Untertitelspuren entstehen erst mit dem ersten Text.
 */
@Serializable
enum class TrackType(val prefix: String) {
    VIDEO("V"),
    AUDIO("A"),
    TEXT("T"),
    SUBTITLE("S"),
    ;

    /** Spuren mit Bildinhalt (Video, Text, Untertitel). */
    val isVisual: Boolean get() = this != AUDIO

    /** Text oder Untertitel. */
    val isText: Boolean get() = this == TEXT || this == SUBTITLE
}

/** Lautstärkepunkt des alten Formats (bis 0.9) – beim Laden in [Clip.keyframes] überführt. */
@Serializable
data class VolumeKeyframe(val sourceUs: Long, val gainDb: Float)

/**
 * Master-Audiospur: Über sie laufen alle Audiospuren. Signalweg: Summe → [gainDb] (Master-Fader)
 * → [effects] (Master-Kette: EQ, Compressor, Limiter …) → Ausgangsschutz [limiter] (−0,3 dBFS).
 */
@Serializable
data class MasterBus(
    val gainDb: Float = 0f,
    val isMuted: Boolean = false,
    /** Ausgangsschutz: verhindert digitale Übersteuerung am Ende der Kette. */
    val limiter: Boolean = true,
    val effects: List<AudioEffect> = AudioEffect.DEFAULT_MASTER_CHAIN,
)

@Serializable
data class Track(
    val id: String,
    val type: TrackType,
    val name: String,
    val clips: List<Clip> = emptyList(),
    val isMuted: Boolean = false,
    val isLocked: Boolean = false,
    val isVisible: Boolean = true,
    val isSolo: Boolean = false,
    /** Lineare Lautstärke der Spur, 0 … 2 (= −∞ … +6 dB, nur Audiospuren). */
    val volume: Float = 1f,
    /** Stereo-Position −1 (links) … 0 (Mitte) … +1 (rechts), nur Audiospuren. */
    val pan: Float = 0f,
    /** Effektkette (Insert, vor Lautstärke und Panorama), in Signalreihenfolge. Nur Audiospuren. */
    val effects: List<AudioEffect> = AudioEffect.DEFAULT_TRACK_CHAIN,
) {
    val endUs: Long get() = clips.maxOfOrNull { it.endUs } ?: 0L

    fun clipAt(positionUs: Long): Clip? =
        clips.firstOrNull { positionUs >= it.startUs && positionUs < it.endUs }
}

/**
 * Ein Clip auf der Timeline.
 * @param startUs Position auf der Timeline
 * @param sourceInUs Startpunkt innerhalb der Quelldatei
 * @param linkId Clips mit gleicher linkId (Bild + Originalton) werden gemeinsam bearbeitet.
 */
@Serializable
data class Clip(
    val id: String,
    val assetId: String,
    val name: String,
    val type: MediaType,
    val startUs: Long,
    val durationUs: Long,
    val sourceInUs: Long = 0L,
    val linkId: String? = null,
    /** Clip-Lautstärke in dB (0 = unverändert). Wirkt nur auf Audio. */
    val gainDb: Float = 0f,
    /** Länge der Ein- und Ausblendung. */
    val fadeInUs: Long = 0L,
    val fadeOutUs: Long = 0L,
    /** Nur zum Lesen alter Projekte (siehe [ProjectMigrations]); neue Keyframes stehen in [keyframes]. */
    val volumeKeyframes: List<VolumeKeyframe> = emptyList(),
    /** Bild: Farbkorrektur, Kurven, LUT, Effekte und Transformation. Wirkt nur auf Video und Bilder. */
    val look: ClipLook = ClipLook(),
    /** Übergang am Anfang (bei einem direkt anschließenden Vorgänger: Schnittübergang) und am Ende. */
    val transitionIn: Transition? = null,
    val transitionOut: Transition? = null,
    /**
     * Keyframe-Animationen je Eigenschaft ([AnimTarget.key] → nach Quellzeit sortierte Keyframes):
     * Position, Skalierung, Rotation, Transparenz, Effektintensität (Bild) und Lautstärke (Ton,
     * in dB zur Clip-Lautstärke addiert).
     */
    val keyframes: Map<String, List<Keyframe>> = emptyMap(),
    /** Nur Text- und Untertitelclips ([MediaType.TEXT]): Inhalt, Schrift, Animation. */
    val text: TextContent? = null,
    /**
     * Tempo (Video und Ton): 1 = 100 % (Standard), 2 = doppelt so schnell (halbe Länge auf der
     * Timeline), 0,5 = halb so schnell. Die Quelle wird mit dieser Rate durchlaufen – siehe
     * [sourceOffset]. Gespeichert wird genau der gewählte Wert (z. B. 2,0 für 200 %).
     */
    val speed: Float = 1f,
    /**
     * Genauer Quellabschnitt beim letzten Tempowechsel (die Länge auf der Timeline ist auf Bilder
     * gerundet, Länge × Tempo weicht daher um Bruchteile eines Bilds ab). So führt 100 % → 33 % →
     * 100 % wieder genau zur Ausgangslänge. Nur gültig, solange er zur Länge passt (nach Trimmen
     * oder Teilen nicht mehr) – siehe [SpeedEdits.setSpeed].
     */
    val sourceSpanUs: Long? = null,
    /** Ton: bei geändertem Tempo Tonhöhe erhalten (Time-Stretch) statt mitzuändern. */
    val preservePitch: Boolean = true,
    /**
     * Bild: bei Zeitlupe (Tempo unter 100 %) fehlende Bilder per KI-Interpolation (RIFE) berechnen
     * statt Quellbilder mehrfach zu zeigen. Ändert weder Tempo noch Ton.
     */
    val interpolateFrames: Boolean = false,
    /** Bild: digitale Stabilisierung (Einstellungen und gemessene Kamerabewegung), null = aus. */
    val stabilization: Stabilization? = null,
    /** Video: Motion-Tracking-Ergebnisse dieses Clips (mehrere möglich). */
    val motionTracks: List<MotionTrack> = emptyList(),
    /** Text/Bild/Video: an ein Tracking-Ergebnis gekoppelt (folgt dessen Bewegung). */
    val trackLink: TrackLink? = null,
    /** Automatisches Ausschneiden (KI-Freistellung), null = keine. */
    val cutout: Cutout? = null,
) {
    val endUs: Long get() = startUs + durationUs

    /** Länge des benutzten Quellabschnitts (Timeline-Länge × Tempo). */
    val sourceDurationUs: Long get() = sourceOffset(durationUs)

    /*
     * Zeitabbildung Timeline ↔ Quelle. Alle Stellen (Vorschau, Export, Ton, Schnitt, Keyframes,
     * Filmstreifen, Wellenform) rechnen ausschließlich über diese beiden Funktionen. Heute ist das
     * Tempo konstant; für Speed Ramping (Tempo-Keyframes) werden nur sie durch das Integral bzw.
     * die Umkehrung der Tempokurve ersetzt.
     */

    /** Quellzeit, die einer Timeline-Strecke [timelineUs] ab Clipanfang entspricht. */
    fun sourceOffset(timelineUs: Long): Long = if (speed == 1f) timelineUs else Math.round(timelineUs * speed.toDouble())

    /** Timeline-Strecke ab Clipanfang, die einer Quellstrecke [sourceUs] entspricht. */
    fun timelineOffset(sourceUs: Long): Long = if (speed == 1f) sourceUs else Math.round(sourceUs / speed.toDouble())

    /** true, wenn [positionUs] echt innerhalb des Clips liegt (nicht auf einer Kante). */
    fun strictlyContains(positionUs: Long): Boolean = positionUs > startUs && positionUs < endUs
}
