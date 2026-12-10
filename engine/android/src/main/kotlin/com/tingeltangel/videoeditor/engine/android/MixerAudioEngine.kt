package com.tingeltangel.videoeditor.engine.android

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTimestamp
import android.media.AudioTrack
import android.os.Process
import android.util.Log
import com.tingeltangel.videoeditor.core.model.Clip
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.TrackType
import com.tingeltangel.videoeditor.engine.api.AudioEngine
import com.tingeltangel.videoeditor.engine.api.AudioMeter
import com.tingeltangel.videoeditor.engine.api.AudioStatus
import com.tingeltangel.videoeditor.engine.api.AudioTrackState
import com.tingeltangel.videoeditor.engine.api.audio.AudioMixer
import com.tingeltangel.videoeditor.engine.api.audio.AudioSourceKey
import com.tingeltangel.videoeditor.engine.api.audio.MixPlan
import com.tingeltangel.videoeditor.engine.api.audio.MixerMeters
import com.tingeltangel.videoeditor.engine.api.audio.SourceLookup
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong

/** Steuerung der Audioausgabe durch die Timeline-Uhr. */
interface AudioTransport {
    fun start(positionUs: Long)
    fun stop()
    fun seek(positionUs: Long)

    /**
     * Timeline-Position, die gerade hörbar ist (Master-Uhr), oder null, wenn keine Audioausgabe
     * läuft. Bild und Abspielkopf richten sich danach – so bleiben Bild und Ton synchron.
     */
    fun clockUs(): Long?
}

/**
 * Professionelle Echtzeit-Audio-Engine.
 *
 * - **Aufbereitung**: [AudioConformer] wandelt jede Quelle einmal in 48-kHz-Stereo-PCM um.
 * - **Mischung**: ein eigener Audio-Thread (höchste Audio-Priorität) rechnet mit [AudioMixer]
 *   Blöcke von 5 ms aus allen Spuren und schreibt sie in einen einzigen [AudioTrack] im
 *   Low-Latency-Modus (Float-PCM). Der Puffer startet klein (2 Bursts des Geräts, mind. 20 ms) und
 *   wächst nur, wenn das Gerät Aussetzer meldet – so niedrig wie möglich, so groß wie nötig. Keine Sperren und keine Speicheranforderungen im Echtzeitpfad;
 *   Projektänderungen kommen als neuer [MixPlan] (eine volatile Referenz) und wirken ab dem nächsten
 *   Block – geglättet, ohne Knacken.
 * - **Synchronisation**: Die Engine ist die Master-Uhr. [clockUs] liefert die tatsächlich hörbare
 *   Position aus dem Zeitstempel des Ausgabegeräts (AudioTimestamp), umgerechnet über eine Tabelle
 *   „geschriebener Frame → Timeline-Frame“, die auch Sprünge während der Wiedergabe abbildet.
 *
 * Steuerung ([start], [stop], [seek], [load]) vom Main-Thread.
 */
class MixerAudioEngine(
    private val conformer: AudioConformer,
    /** Natürliche Blockgröße des Ausgabegeräts („Burst“), Basis der Puffer-Abstimmung. */
    private val framesPerBurst: Int = 192,
) : AudioEngine, AudioTransport {

    val sampleRate = conformer.sampleRate
    private val blockFrames = BLOCK_FRAMES
    private val mixer = AudioMixer(sampleRate, blockFrames)
    private val lookup = SourceLookup { conformer.source(it) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @Volatile
    private var plan = MixPlan.empty(sampleRate)
    private var project: Project? = null

    private val _meter = MutableStateFlow(AudioMeter())
    override val meter: StateFlow<AudioMeter> = _meter.asStateFlow()
    private val _mixerMeters = MutableStateFlow(MixerMeters.Silent)
    override val mixerMeters: StateFlow<MixerMeters> = _mixerMeters.asStateFlow()
    private val _tracks = MutableStateFlow<Map<String, AudioTrackState>>(emptyMap())
    override val tracks: StateFlow<Map<String, AudioTrackState>> = _tracks.asStateFlow()
    private val _status = MutableStateFlow(AudioStatus(sampleRate = sampleRate, blockMs = blockFrames * 1000f / sampleRate))
    override val status: StateFlow<AudioStatus> = _status.asStateFlow()

    // Ausgabe
    private var track: AudioTrack? = null
    private var thread: Thread? = null

    @Volatile
    private var running = false

    @Volatile
    private var stopRequested = false
    private val pendingSeek = AtomicLong(-1L)

    // Uhr: Tabelle (geschriebener Frame, Timeline-Frame); Audio-Thread hängt bei Sprüngen an.
    private val clockLock = Any()
    private val segments = ArrayList<LongArray>()

    @Volatile
    private var framesWritten = 0L
    private val timestamp = AudioTimestamp()
    private var sessionStartNanos = 0L
    private var lastClockFrame = -1L
    private var latencyMs = 0f
    private var meterJob: Job? = null

    // region Projekt

    override fun load(project: Project) {
        this.project = project
        plan = MixPlan.build(project, sampleRate)
        prepareSources(project)
        publishTracks()
    }

    /** Tonclips mit eigener Tonquelle (je Medium, Tempo und Tonhöhen-Modus einer). */
    private fun audioClips(project: Project): List<Clip> =
        project.timeline.tracks.filter { it.type == TrackType.AUDIO }
            .flatMap { it.clips }
            .distinctBy { AudioSourceKey.of(it) }

    /** Geplante Tempo-Fassungen (Schlüssel → Auftrag); entfallen, wenn das Tempo weitergezogen wird. */
    private val pendingStretch = HashMap<String, Job>()

    private fun prepareSources(project: Project) {
        val clips = audioClips(project)
        val needed = clips.mapTo(mutableSetOf()) { AudioSourceKey.of(it) }
        // Tempo-Regler weitergezogen: nicht mehr gebrauchte Fassungen gar nicht erst rechnen
        pendingStretch.entries.removeAll { (key, job) -> (key !in needed).also { if (it) job.cancel() } }
        for (clip in clips) {
            if (conformer.isReady(clip) || conformer.hasFailed(clip)) continue
            val asset = project.asset(clip.assetId) ?: continue
            if (!AudioSourceKey.isStretched(clip)) {
                scope.launch {
                    conformer.prepare(asset)
                    publishStatus()
                }
                continue
            }
            val key = AudioSourceKey.of(clip)
            if (pendingStretch[key]?.isActive == true) continue
            pendingStretch[key] = scope.launch {
                conformer.prepare(asset) // Grundlage sofort
                delay(STRETCH_DEBOUNCE_MS) // erst rechnen, wenn das Tempo eine Weile steht
                conformer.prepare(asset, clip)
                publishStatus()
            }
        }
        publishStatus()
    }

    /** Wartet, bis alle Tonquellen des Projekts aufbereitet sind (z. B. vor dem Export, in Tests). */
    suspend fun awaitPrepared(project: Project): Int =
        audioClips(project).count { clip -> project.asset(clip.assetId)?.let { conformer.prepare(it, clip) } != null }

    // endregion

    // region Transport

    override fun start(positionUs: Long) {
        val startFrame = MixPlan.usToFrames(positionUs.coerceAtLeast(0L), sampleRate)
        if (running) {
            pendingSeek.set(startFrame)
            return
        }
        val output = ensureTrack() ?: return
        stopRequested = false
        pendingSeek.set(-1L)
        synchronized(clockLock) {
            segments.clear()
            segments += longArrayOf(0L, startFrame)
            framesWritten = 0L
            lastClockFrame = -1L
        }
        mixer.reset()
        mixer.rampIn()
        sessionStartNanos = System.nanoTime()
        running = true
        output.play()
        thread = Thread({ renderLoop(output, startFrame) }, "AudioMixer").apply {
            priority = Thread.MAX_PRIORITY
            start()
        }
        startMetering()
        publishStatus()
    }

    override fun stop() {
        if (!running) return
        stopRequested = true
        thread?.join(STOP_TIMEOUT_MS)
        thread = null
        running = false
        track?.let {
            runCatching { it.pause() }
            runCatching { it.flush() }
        }
        meterJob?.cancel()
        mixer.clearMeters()
        _mixerMeters.value = MixerMeters.Silent
        _meter.value = AudioMeter()
        publishTracks()
        publishStatus()
    }

    override fun seek(positionUs: Long) {
        if (running) pendingSeek.set(MixPlan.usToFrames(positionUs.coerceAtLeast(0L), sampleRate))
    }

    override fun clockUs(): Long? {
        if (!running) return null
        val pending = pendingSeek.get()
        if (pending >= 0) return framesToUs(pending)
        val output = track ?: return null
        val written = framesWritten
        val presented = presentedFrames(output).coerceIn(0L, written)
        val timelineFrame = synchronized(clockLock) {
            val last = segments.last()
            if (presented < last[0]) {
                // Nach einem Sprung: Bis der neue Ton hörbar ist, steht die Uhr auf dem Sprungziel.
                last[1]
            } else {
                last[1] + (presented - last[0])
            }
        }
        val monotonic = if (timelineFrame < lastClockFrame && timelineFrame > lastClockFrame - sampleRate / 10) lastClockFrame else timelineFrame
        lastClockFrame = monotonic
        if (written > 0 && presented > 0) {
            val measured = (written - presented) * 1000f / sampleRate
            latencyMs = if (latencyMs == 0f) measured else latencyMs * 0.9f + measured * 0.1f
        }
        return framesToUs(monotonic)
    }

    /** Hörbare Position in geschriebenen Frames (Zeitstempel des Geräts, hochgerechnet). */
    private fun presentedFrames(output: AudioTrack): Long {
        if (output.getTimestamp(timestamp) && timestamp.nanoTime >= sessionStartNanos) {
            val elapsed = System.nanoTime() - timestamp.nanoTime
            return timestamp.framePosition + elapsed * sampleRate / 1_000_000_000L
        }
        return output.playbackHeadPosition.toLong() and 0xFFFF_FFFFL
    }

    private fun framesToUs(frames: Long) = frames * 1_000_000L / sampleRate

    // endregion

    // region Echtzeit

    private fun renderLoop(output: AudioTrack, startFrame: Long) {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        val buffer = FloatArray(blockFrames * 2)
        var timelineFrame = startFrame
        var written = 0L
        var underruns = output.underrunCount
        try {
            while (true) {
                // Puffer-Abstimmung: bei jedem Aussetzer um einen Burst vergrößern
                val now = output.underrunCount
                if (now > underruns) {
                    underruns = now
                    val grown = minOf(output.bufferCapacityInFrames, output.bufferSizeInFrames + maxOf(framesPerBurst, blockFrames))
                    if (grown > output.bufferSizeInFrames) output.bufferSizeInFrames = grown
                }
                val seek = pendingSeek.get()
                if (seek >= 0) {
                    timelineFrame = seek
                    mixer.rampIn()
                    synchronized(clockLock) { segments += longArrayOf(written, seek) }
                    pendingSeek.compareAndSet(seek, -1L)
                }
                val stopping = stopRequested
                if (stopping) mixer.rampOut()
                mixer.render(plan, lookup, timelineFrame, buffer, blockFrames)
                var offset = 0
                while (offset < blockFrames * 2) {
                    val n = output.write(buffer, offset, blockFrames * 2 - offset, AudioTrack.WRITE_BLOCKING)
                    if (n < 0) {
                        Log.w(TAG, "AudioTrack.write: Fehler $n")
                        return
                    }
                    if (n == 0) break
                    offset += n
                }
                written += blockFrames
                framesWritten = written
                timelineFrame += blockFrames
                if (stopping && mixer.isSilencedAfterRampOut) return
            }
        } catch (e: Throwable) {
            Log.e(TAG, "Audio-Thread beendet", e)
        }
    }

    private fun ensureTrack(): AudioTrack? {
        track?.let { return it }
        return try {
            val minBytes = AudioTrack.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_FLOAT)
            // Kapazität großzügig (Reserve für die Abstimmung), genutzt wird nur bufferSizeInFrames
            val bytes = maxOf(minBytes, blockFrames * 2 * 4 * BUFFER_BLOCKS)
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build(),
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                        .build(),
                )
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setBufferSizeInBytes(bytes)
                .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                .build()
                .also {
                    track = it
                    // Klein anfangen: 2 Bursts, mindestens 20 ms
                    val target = maxOf(framesPerBurst * 2, blockFrames * 4).coerceAtMost(it.bufferCapacityInFrames)
                    it.bufferSizeInFrames = target
                    Log.i(TAG, "Ausgabe: $sampleRate Hz Float-Stereo, Puffer ${it.bufferSizeInFrames}/${it.bufferCapacityInFrames} Frames (Burst $framesPerBurst), Low-Latency=${it.performanceMode == AudioTrack.PERFORMANCE_MODE_LOW_LATENCY}")
                }
        } catch (e: Exception) {
            Log.e(TAG, "AudioTrack nicht verfügbar", e)
            null
        }
    }

    // endregion

    // region Anzeige

    private fun startMetering() {
        meterJob?.cancel()
        meterJob = scope.launch {
            while (isActive && running) {
                val meters = mixer.meters
                _mixerMeters.value = meters
                _meter.value = AudioMeter(meters.master.peakLeftDb, meters.master.peakRightDb)
                publishTracks()
                publishStatus()
                delay(METER_INTERVAL_MS)
            }
        }
    }

    private fun publishTracks() {
        val project = project ?: return
        val timeline = project.timeline
        val position = if (running) clockUs() ?: 0L else 0L
        _tracks.value = timeline.tracks.filter { it.type == TrackType.AUDIO }.associate { track ->
            val audible = timeline.isAudible(track)
            track.id to AudioTrackState(
                trackId = track.id,
                clipCount = track.clips.size,
                audible = audible,
                volume = track.volume,
                pan = track.pan,
                isPlaying = running && audible && track.clipAt(position) != null,
                positionUs = position,
            )
        }
    }

    private fun publishStatus() {
        val project = project
        val clips = project?.let { audioClips(it) }.orEmpty()
        val output = track
        _status.update {
            it.copy(
                outputLatencyMs = latencyMs.toInt(),
                lowLatencyPath = output?.performanceMode == AudioTrack.PERFORMANCE_MODE_LOW_LATENCY,
                underruns = output?.underrunCount ?: 0,
                running = running,
                preparing = clips.count { c -> !conformer.isReady(c) && !conformer.hasFailed(c) },
                prepared = clips.count { c -> conformer.isReady(c) },
            )
        }
    }

    // endregion

    /**
     * Rendert einen Abschnitt offline mit derselben Signalkette (für Tests und später den Export).
     * Liefert verschachteltes Stereo.
     */
    fun renderOffline(project: Project, startUs: Long, durationUs: Long): FloatArray {
        val offline = AudioMixer(sampleRate, blockFrames)
        val offlinePlan = MixPlan.build(project, sampleRate)
        val start = MixPlan.usToFrames(startUs, sampleRate)
        val total = MixPlan.usToFrames(durationUs, sampleRate).toInt()
        val out = FloatArray(total * 2)
        val block = FloatArray(blockFrames * 2)
        var done = 0
        while (done < total) {
            val n = minOf(blockFrames, total - done)
            offline.render(offlinePlan, lookup, start + done, block, n)
            System.arraycopy(block, 0, out, done * 2, n * 2)
            done += n
        }
        return out
    }

    override fun release() {
        stop()
        track?.release()
        track = null
        scope.cancel()
    }

    companion object {
        private const val TAG = "AudioEngine"

        /** Tempo-Fassung erst rechnen, wenn das Tempo so lange unverändert ist (Regler). */
        private const val STRETCH_DEBOUNCE_MS = 350L

        /** 5 ms bei 48 kHz */
        const val BLOCK_FRAMES = 240
        private const val BUFFER_BLOCKS = 16
        private const val STOP_TIMEOUT_MS = 300L
        private const val METER_INTERVAL_MS = 33L
    }
}
