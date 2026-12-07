package com.tingeltangel.videoeditor.engine.android

import android.content.Context
import android.os.SystemClock
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ConcatenatingMediaSource2
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.SilenceMediaSource
import androidx.media3.extractor.DefaultExtractorsFactory
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.engine.api.AudioEngine
import com.tingeltangel.videoeditor.engine.api.AudioMeter
import com.tingeltangel.videoeditor.engine.api.AudioTrackState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs
import kotlin.math.pow

/**
 * Mehrspur-Audio: Jede Audiospur mit Clips bekommt einen eigenen ExoPlayer, der die Clips
 * der Spur als durchgehende Sequenz abspielt (Lücken = Stille, Clips auf Quell-In/Out
 * beschnitten). Die Spuren laufen damit technisch unabhängig und gleichzeitig; Android mischt
 * sie. Alle Spuren folgen der Timeline-Uhr der [TimelinePlaybackEngine] und werden bei
 * Abweichung nachgeführt.
 *
 * Effizienz: Spuren ohne Clips haben keinen Player; Videodekodierung ist abgeschaltet
 * (Originalton von Videos wird ohne Bild gelesen); Puffer sind klein.
 * Alle Aufrufe auf dem Main-Thread.
 */
@androidx.annotation.OptIn(UnstableApi::class)
class MultiTrackAudioEngine(context: Context) : AudioEngine {

    private val appContext = context.applicationContext
    private val mediaSourceFactory = DefaultMediaSourceFactory(
        appContext,
        DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)
            .setConstantBitrateSeekingAlwaysEnabled(true),
    )

    private val _meter = MutableStateFlow(AudioMeter())
    override val meter: StateFlow<AudioMeter> = _meter.asStateFlow()

    private val _tracks = MutableStateFlow<Map<String, AudioTrackState>>(emptyMap())
    override val tracks: StateFlow<Map<String, AudioTrackState>> = _tracks.asStateFlow()

    private val players = LinkedHashMap<String, TrackPlayer>()
    private var project: Project? = null
    private var running = false
    private var masterGain = 1f
    private var released = false

    /** Aktuelle Timeline-Position; wird von der Playback-Engine gesetzt. */
    internal var clock: () -> Long = { 0L }

    override fun load(project: Project) {
        if (released) return
        this.project = project
        val uris = project.mediaPool.associate { it.id to it.uri }
        val timeline = project.timeline
        val wanted = timeline.audioTracks.filter { it.clips.isNotEmpty() }.map { it.id }.toSet()

        players.keys.filter { it !in wanted }.forEach { players.remove(it)?.release() }
        for (track in timeline.audioTracks) {
            if (track.id !in wanted) continue
            val player = players.getOrPut(track.id) { TrackPlayer() }
            val segments = track.clips.sortedBy { it.startUs }.mapNotNull { clip ->
                uris[clip.assetId]?.let { Segment(it, clip.startUs, clip.sourceInUs, clip.durationUs) }
            }
            if (segments != player.segments) {
                player.setSegments(segments)
                if (running) player.startAt(clock()) else player.seekTo(clock())
            }
            player.audible = timeline.isAudible(track)
            player.trackVolume = track.volume
            player.clipCount = track.clips.size
            player.applyVolume()
        }
        publish()
    }

    /** Startet alle Spuren synchron an [positionUs]. */
    fun start(positionUs: Long) {
        running = true
        players.values.forEach { it.startAt(positionUs) }
        publish()
    }

    fun stop() {
        running = false
        players.values.forEach { it.pause() }
        publish()
    }

    /** Im Stillstand nichts tun – [start] springt ohnehin an die Position (schont Decoder beim Scrubben). */
    fun seek(positionUs: Long) {
        if (!running) return
        players.values.forEach { it.startAt(positionUs) }
        publish()
    }

    /** Führt Spuren nach, die mehr als die Toleranz von der Timeline-Uhr abweichen. */
    fun sync(positionUs: Long) {
        if (running) players.values.forEach { it.resyncIfDrifted(positionUs) }
        publish()
    }

    override fun setMasterGainDb(gainDb: Float) {
        masterGain = 10f.pow(gainDb / 20f).coerceIn(0f, 1f)
        players.values.forEach { it.applyVolume() }
        publish()
    }

    override fun release() {
        released = true
        running = false
        players.values.forEach { it.release() }
        players.clear()
        _tracks.value = emptyMap()
    }

    private fun publish() {
        val timeline = project?.timeline ?: return
        _tracks.value = timeline.audioTracks.associate { track ->
            val player = players[track.id]
            track.id to AudioTrackState(
                trackId = track.id,
                clipCount = track.clips.size,
                audible = timeline.isAudible(track),
                volume = player?.effectiveVolume ?: 0f,
                isPlaying = player?.isPlaying == true,
                positionUs = player?.positionUs ?: 0L,
            )
        }
    }

    private data class Segment(val uri: String, val startUs: Long, val sourceInUs: Long, val durationUs: Long)

    private inner class TrackPlayer {
        var segments: List<Segment> = emptyList()
            private set
        var audible = true
        var trackVolume = 1f
        var clipCount = 0
        private var lastResyncMs = 0L

        private val exo: ExoPlayer = ExoPlayer.Builder(appContext)
            .setMediaSourceFactory(mediaSourceFactory)
            .setLoadControl(
                DefaultLoadControl.Builder().setBufferDurationsMs(1_500, 8_000, 250, 500).build(),
            )
            // Kein Audiofokus pro Spur – sonst würden sich die Spuren gegenseitig pausieren.
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
                false,
            )
            .build()
            .also { player ->
                player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true)
                    .setTrackTypeDisabled(C.TRACK_TYPE_IMAGE, true)
                    .build()
            }

        val effectiveVolume: Float get() = if (audible) (trackVolume * masterGain).coerceIn(0f, 1f) else 0f
        val isPlaying: Boolean get() = exo.isPlaying
        val positionUs: Long get() = exo.currentPosition * 1_000

        fun setSegments(list: List<Segment>) {
            segments = list
            val builder = ConcatenatingMediaSource2.Builder()
            var cursor = 0L
            var parts = 0
            for (segment in list) {
                var start = segment.startUs
                var sourceIn = segment.sourceInUs
                var duration = segment.durationUs
                if (start < cursor) { // Überlappung (ältere Daten): Anfang abschneiden
                    val cut = cursor - start
                    start = cursor
                    sourceIn += cut
                    duration -= cut
                }
                if (duration < 1_000) continue
                if (start - cursor >= 1_000) {
                    builder.add(SilenceMediaSource(start - cursor), (start - cursor) / 1_000)
                    parts++
                }
                val item = MediaItem.Builder()
                    .setUri(segment.uri)
                    .setClippingConfiguration(
                        MediaItem.ClippingConfiguration.Builder()
                            .setStartPositionMs(sourceIn / 1_000)
                            .setEndPositionMs((sourceIn + duration) / 1_000)
                            .build(),
                    )
                    .build()
                builder.add(mediaSourceFactory.createMediaSource(item), duration / 1_000)
                parts++
                cursor = start + duration
            }
            if (parts == 0) {
                exo.clearMediaItems()
                return
            }
            exo.setMediaSource(builder.build())
            exo.prepare()
        }

        fun startAt(positionUs: Long) {
            exo.seekTo(positionUs / 1_000)
            exo.playWhenReady = true
            lastResyncMs = SystemClock.elapsedRealtime()
        }

        fun seekTo(positionUs: Long) {
            exo.playWhenReady = false
            exo.seekTo(positionUs / 1_000)
        }

        fun pause() {
            exo.pause()
        }

        fun resyncIfDrifted(timelineUs: Long) {
            val now = SystemClock.elapsedRealtime()
            if (now - lastResyncMs < RESYNC_INTERVAL_MS) return
            val endUs = segments.maxOfOrNull { it.startUs + it.durationUs } ?: 0L
            if (exo.playbackState == Player.STATE_ENDED && timelineUs < endUs - DRIFT_TOLERANCE_US) {
                startAt(timelineUs)
                return
            }
            if (!exo.isPlaying) return
            if (abs(positionUs - timelineUs) > DRIFT_TOLERANCE_US) {
                exo.seekTo(timelineUs / 1_000)
                lastResyncMs = now
            }
        }

        fun applyVolume() {
            exo.volume = effectiveVolume
        }

        fun release() {
            exo.release()
        }
    }

    private companion object {
        const val DRIFT_TOLERANCE_US = 120_000L
        const val RESYNC_INTERVAL_MS = 1_000L
    }
}
