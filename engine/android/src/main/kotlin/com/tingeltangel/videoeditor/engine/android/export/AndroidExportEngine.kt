package com.tingeltangel.videoeditor.engine.android.export

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaScannerConnection
import android.net.Uri
import android.opengl.EGLSurface
import android.opengl.GLES30
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.StatFs
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Log
import android.view.Surface
import com.tingeltangel.videoeditor.core.model.AudioCodec
import com.tingeltangel.videoeditor.core.model.AudioFileFormat
import com.tingeltangel.videoeditor.core.model.ExportKind
import com.tingeltangel.videoeditor.core.model.ExportPlan
import com.tingeltangel.videoeditor.core.model.ExportSettings
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.Srt
import com.tingeltangel.videoeditor.core.model.SubtitleEdits
import com.tingeltangel.videoeditor.core.model.TrackType
import com.tingeltangel.videoeditor.core.model.VideoCodec
import com.tingeltangel.videoeditor.core.model.VideoContainer
import com.tingeltangel.videoeditor.engine.android.text.AndroidSubtitleFiles
import com.tingeltangel.videoeditor.engine.api.audio.WavWriter
import com.tingeltangel.videoeditor.engine.android.AudioConformer
import com.tingeltangel.videoeditor.engine.android.video.EglCore
import com.tingeltangel.videoeditor.engine.android.video.Framebuffer
import com.tingeltangel.videoeditor.engine.android.video.Gl
import com.tingeltangel.videoeditor.engine.android.video.GlProgram
import com.tingeltangel.videoeditor.engine.android.video.GlShaders
import com.tingeltangel.videoeditor.engine.android.video.GlException
import com.tingeltangel.videoeditor.engine.android.video.TimelineRenderer
import com.tingeltangel.videoeditor.engine.api.EncoderInfo
import com.tingeltangel.videoeditor.engine.api.ExportCapabilities
import com.tingeltangel.videoeditor.engine.api.ExportEngine
import com.tingeltangel.videoeditor.engine.api.ExportPhase
import com.tingeltangel.videoeditor.engine.api.ExportResult
import com.tingeltangel.videoeditor.engine.api.ExportState
import com.tingeltangel.videoeditor.engine.api.audio.AudioMixer
import com.tingeltangel.videoeditor.engine.api.audio.MixPlan
import com.tingeltangel.videoeditor.engine.api.audio.SourceLookup
import com.tingeltangel.videoeditor.engine.api.audio.StereoResampler
import com.tingeltangel.videoeditor.engine.api.video.LutLibrary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Export auf dem Gerät. Bild: derselbe [TimelineRenderer] wie die Vorschau (GPU, OpenGL ES 3)
 * zeichnet jedes Bild direkt in die Eingabefläche des Video-Encoders (MediaCodec, Hardware
 * bevorzugt; H.264, H.265, VP9, AV1). Ton: derselbe [AudioMixer] wie die Wiedergabe (alle Spuren,
 * Effekte, Hüllkurven) → AAC bzw. Opus (WebM). Container: MP4/MOV/WebM über MediaMuxer, MKV über
 * den eigenen Matroska-Writer ([ExportMuxer]). Nur Ton: derselbe Mix → MP3 (LAME) oder WAV.
 * Das Ergebnis wird in die Mediathek kopiert (Filme bzw. Musik /VideoEditor).
 */
class AndroidExportEngine(context: Context, private val luts: LutLibrary?) : ExportEngine {
    private val context = context.applicationContext
    private val _state = MutableStateFlow<ExportState>(ExportState.Idle)
    override val state: StateFlow<ExportState> = _state.asStateFlow()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val busy = AtomicBoolean(false)

    @Volatile private var cancelRequested = false

    init {
        // Reste eines abgebrochenen Prozesses (z. B. App beendet während eines Exports) aufräumen
        scope.launch(Dispatchers.IO) { File(context.cacheDir, "export").listFiles()?.forEach { if (!busy.get()) it.delete() } }
    }

    override fun capabilities(): ExportCapabilities = EncoderSelector.capabilities()

    override fun check(settings: ExportSettings): String? = settings.validate() ?: EncoderSelector.check(settings)

    override fun start(project: Project, settings: ExportSettings): Boolean {
        if (busy.get()) return false
        scope.launch { export(project, settings) }
        return true
    }

    override fun cancel() {
        cancelRequested = true
    }

    override fun acknowledge() {
        if (_state.value is ExportState.Done) _state.value = ExportState.Idle
    }

    override suspend fun export(project: Project, settings: ExportSettings): ExportResult {
        if (!busy.compareAndSet(false, true)) return ExportResult.Failure("Es läuft bereits ein Export")
        cancelRequested = false
        val started = SystemClock.elapsedRealtime()
        val name = displayName(project, settings)
        val temp = File(File(context.cacheDir, "export").apply { mkdirs() }, "export-${System.currentTimeMillis()}.${settings.extension}")
        val audioOnly = settings.kind == ExportKind.AUDIO
        // Untertitel nicht einbrennen: Untertitelspur für das Bild ausblenden
        val rendered = if (!settings.burnSubtitles) project.copy(
            timeline = project.timeline.copy(tracks = project.timeline.tracks.map { if (it.type == TrackType.SUBTITLE) it.copy(isVisible = false) else it }),
        ) else project
        fun running(phase: ExportPhase, done: Long = 0, total: Long = 0, encoder: String = "", hardware: Boolean = false, renderer: String = "") {
            val elapsed = SystemClock.elapsedRealtime() - started
            val remaining = if (total > 0) ExportPlan.remainingMs(elapsed, done.toDouble() / total) else null
            _state.value = ExportState.Running(project.name, settings, phase, done, total, elapsed, remaining, encoder, hardware, renderer)
        }
        running(ExportPhase.PREPARING)
        val dispatcher = Executors.newSingleThreadExecutor { Thread(it, "Export").apply { priority = Thread.NORM_PRIORITY + 1 } }.asCoroutineDispatcher()
        val result: ExportResult = try {
            val problem = check(settings) ?: preflight(project, settings)
            if (problem != null) {
                ExportResult.Failure(problem)
            } else {
                // Ton aufbereiten (wie für die Wiedergabe), dann rendern
                val conformer = AudioConformer.shared(context)
                // inkl. Tempo-Fassungen (einmal berechnet, wie für die Wiedergabe)
                val missing = conformer.prepareAll(project, audibleAudioClips(project))
                if (missing != null) {
                    ExportResult.Failure("Der Ton von „$missing“ konnte nicht gelesen werden")
                } else {
                    val stats = withContext(dispatcher) {
                        val sources = SourceLookup { conformer.source(it) }
                        if (audioOnly) {
                            AudioOnlyJob(project, settings, temp, sources) { cancelRequested || !isActive }
                                .execute { job, phase, done, total -> running(phase, done, total, job.encoder) }
                        } else {
                            val job = ExportJob(context, luts, rendered, settings, temp, sources) { cancelRequested || !isActive }
                            job.execute { phase, done, total -> running(phase, done, total, job.encoderName, job.hardware, job.rendererName) }
                        }
                    }
                    running(ExportPhase.SAVING, stats.frames, stats.frames, stats.encoder, stats.hardware)
                    val file = "$name.${settings.extension}"
                    val (uri, location) = withContext(Dispatchers.IO) {
                        if (audioOnly) MediaLibrary.saveAudio(context, temp, name, settings, stats) else MediaLibrary.save(context, temp, name, settings, stats)
                    }
                    // Untertitel zusätzlich als SRT (Download/VideoEditor)
                    val extra = ArrayList<String>()
                    if (settings.exportSrt && !audioOnly) {
                        val subs = SubtitleEdits.subtitles(project.timeline)
                        if (subs.isNotEmpty()) {
                            runCatching { withContext(Dispatchers.IO) { AndroidSubtitleFiles(context).saveSrt(name, Srt.format(subs)) } }
                                .onSuccess { extra += "${it.location}/${it.displayName}" }
                                .onFailure { Log.w(TAG, "SRT nicht gespeichert", it) }
                        }
                    }
                    Log.i(TAG, "Export fertig: $location/$file, ${stats.frames} ${if (audioOnly) "Samples" else "Bilder"}, ${temp.length() / 1024} KB, ${stats.encoder} (Hardware ${stats.hardware}), ${stats.inexactFrames} ungenaue Bilder, ${SystemClock.elapsedRealtime() - started} ms${if (extra.isNotEmpty()) ", zusätzlich $extra" else ""}")
                    ExportResult.Success(
                        uri = uri.toString(), displayName = file, location = location, sizeBytes = temp.length(),
                        durationUs = stats.durationUs, width = stats.width, height = stats.height, frames = stats.frames,
                        encoder = stats.encoder, hardware = stats.hardware, elapsedMs = SystemClock.elapsedRealtime() - started,
                        extraFiles = extra, audioOnly = audioOnly,
                    )
                }
            }
        } catch (e: ExportCancelled) {
            ExportResult.Cancelled
        } catch (e: CancellationException) {
            _state.value = ExportState.Done(ExportResult.Cancelled)
            temp.delete()
            dispatcher.close()
            busy.set(false)
            throw e
        } catch (t: Throwable) {
            Log.e(TAG, "Export fehlgeschlagen", t)
            failure(t)
        }
        temp.delete()
        dispatcher.close()
        busy.set(false)
        if (result is ExportResult.Cancelled) Log.i(TAG, "Export abgebrochen")
        _state.value = ExportState.Done(result)
        return result
    }

    /** Leere Timeline, fehlende Medien, zu wenig Speicher. */
    private fun preflight(project: Project, settings: ExportSettings): String? {
        val duration = project.timeline.durationUs
        if (duration <= 0) return "Die Timeline ist leer – es gibt nichts zu exportieren"
        val audioOnly = settings.kind == ExportKind.AUDIO
        if (audioOnly && project.timeline.audibleAudioTracks.none { it.clips.isNotEmpty() }) return "Keine hörbare Audiospur – alle Spuren sind leer oder stummgeschaltet"
        val used = project.timeline.tracks.filter { (!audioOnly && it.type == TrackType.VIDEO && it.isVisible) || (it.type == TrackType.AUDIO && project.timeline.isAudible(it)) }
            .flatMap { track -> track.clips.map { it.assetId } }.distinct()
        for (id in used) {
            val asset = project.asset(id) ?: return "Ein Clip verweist auf ein Medium, das nicht mehr im Projekt ist"
            val readable = runCatching { context.contentResolver.openAssetFileDescriptor(Uri.parse(asset.uri), "r")?.use { true } ?: false }.getOrDefault(false)
            if (!readable) return "„${asset.name}“ ist nicht mehr verfügbar (gelöscht, verschoben oder ohne Berechtigung)"
        }
        val needed = settings.estimatedBytes(duration, project.settings.audio) * 2 + 20L * 1024 * 1024 // temporäre Datei + Kopie in die Mediathek
        val free = runCatching { StatFs(context.cacheDir.path).availableBytes }.getOrDefault(Long.MAX_VALUE)
        if (free < needed) return "Nicht genug freier Speicher: etwa ${needed / (1024 * 1024)} MB nötig, ${free / (1024 * 1024)} MB frei"
        return null
    }

    private fun audibleAudioClips(project: Project) =
        project.timeline.tracks.filter { it.type == TrackType.AUDIO && project.timeline.isAudible(it) }
            .flatMap { it.clips }.distinctBy { com.tingeltangel.videoeditor.engine.api.audio.AudioSourceKey.of(it) }

    private fun failure(t: Throwable): ExportResult.Failure = when (t) {
        is MediaCodec.CodecException -> ExportResult.Failure("Der Encoder hat einen Fehler gemeldet", t.diagnosticInfo)
        is GlException -> ExportResult.Failure("Die Bildberechnung (GPU) ist fehlgeschlagen", t.message)
        is IOException -> ExportResult.Failure("Die Datei konnte nicht geschrieben werden", t.message)
        is OutOfMemoryError -> ExportResult.Failure("Zu wenig Arbeitsspeicher für diesen Export – eine kleinere Auflösung wählen")
        is IllegalStateException, is IllegalArgumentException -> ExportResult.Failure("Der Encoder konnte nicht gestartet werden", t.message)
        else -> ExportResult.Failure("Der Export ist fehlgeschlagen", t.message ?: t.javaClass.simpleName)
    }

    private fun displayName(project: Project, settings: ExportSettings): String {
        val base = settings.fileName.ifBlank { "${project.name} ${SimpleDateFormat("yyyy-MM-dd HH-mm-ss", Locale.GERMANY).format(Date())}" }
        return ExportPlan.safeFileName(base)
    }

    companion object {
        const val TAG = "Export"
    }
}

internal class ExportCancelled : RuntimeException("abgebrochen")

internal class ExportStats(
    val frames: Long,
    val durationUs: Long,
    val width: Int,
    val height: Int,
    val encoder: String,
    val hardware: Boolean,
    val inexactFrames: Int,
)

/** Encoder des Geräts: Auswahl (Hardware zuerst) und Prüfung von Größe und Bildrate. */
object EncoderSelector {
    private val list by lazy { MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter { it.isEncoder } }

    fun isHardware(info: MediaCodecInfo): Boolean =
        if (Build.VERSION.SDK_INT >= 29) {
            info.isHardwareAccelerated && !info.isSoftwareOnly
        } else {
            val n = info.name.lowercase(Locale.ROOT)
            !n.startsWith("omx.google.") && !n.startsWith("c2.android.") && !n.contains(".sw.")
        }

    fun candidates(codec: VideoCodec): List<MediaCodecInfo> =
        list.filter { info -> info.supportedTypes.any { it.equals(codec.mime, ignoreCase = true) } }
            .sortedByDescending { isHardware(it) }

    private fun videoCaps(info: MediaCodecInfo, codec: VideoCodec) = runCatching { info.getCapabilitiesForType(codec.mime).videoCapabilities }.getOrNull()

    fun capabilities(): ExportCapabilities {
        val encoders = VideoCodec.entries.flatMap { codec ->
            candidates(codec).mapNotNull { info ->
                val caps = videoCaps(info, codec) ?: return@mapNotNull null
                EncoderInfo(codec, info.name, isHardware(info), caps.supportedWidths.upper, caps.supportedHeights.upper, runCatching { caps.bitrateRange.upper }.getOrDefault(0))
            }
        }
        val audio = list.firstOrNull { info -> info.supportedTypes.any { it.equals(MediaFormat.MIMETYPE_AUDIO_AAC, ignoreCase = true) } }?.name
        return ExportCapabilities(encoders, audio, opusEncoder = hasOpus(), sdk = Build.VERSION.SDK_INT, mp3Encoder = Mp3Encoder.version())
    }

    fun hasOpus(): Boolean = Build.VERSION.SDK_INT >= 29 && list.any { info -> info.supportedTypes.any { it.equals(MediaFormat.MIMETYPE_AUDIO_OPUS, ignoreCase = true) } }

    /** Ein Encoder und ob das Bild gedreht gespeichert wird (Hochkant über einen Querformat-Encoder). */
    class Choice(val info: MediaCodecInfo, val rotated: Boolean)

    /**
     * Encoder, die Größe und Bildrate schaffen – Hardware zuerst. Kann ein Encoder ein Hochkant-
     * format nur quer, wird quer kodiert und als 90° gedreht markiert (Player drehen es zurück).
     */
    fun plan(settings: ExportSettings): List<Choice> {
        val s = settings.size
        val fps = settings.frameRate.fps
        // Gedreht speichern geht nur in MP4/MOV (Orientierungs-Kennung)
        val canRotate = settings.container == VideoContainer.MP4 || settings.container == VideoContainer.MOV
        return candidates(settings.codec).mapNotNull { info ->
            val caps = videoCaps(info, settings.codec) ?: return@mapNotNull null
            fun ok(w: Int, h: Int) = runCatching { caps.areSizeAndRateSupported(w, h, fps) }.getOrDefault(false)
            when {
                ok(s.width, s.height) -> Choice(info, rotated = false)
                canRotate && ok(s.height, s.width) -> Choice(info, rotated = true)
                else -> null
            }
        }
    }

    fun usable(settings: ExportSettings): List<MediaCodecInfo> = plan(settings).map { it.info }

    fun check(settings: ExportSettings): String? {
        if (settings.kind == ExportKind.AUDIO) {
            return if (settings.audioFormat == AudioFileFormat.MP3 && Mp3Encoder.version() == null) "Der MP3-Encoder (LAME) ist auf diesem Gerät nicht verfügbar – WAV wählen" else null
        }
        val device = capabilities()
        if (!device.supports(settings.container, settings.codec)) {
            return when {
                settings.codec !in settings.container.codecs -> "${settings.codec.label} passt nicht in ${settings.container.label}"
                !device.supports(settings.codec) -> "${settings.codec.label} wird von diesem Gerät nicht unterstützt (kein Encoder)"
                settings.container == VideoContainer.WEBM -> "WebM braucht einen Opus-Encoder – auf diesem Gerät nicht vorhanden"
                else -> "${settings.codec.label} in ${settings.container.label} geht erst ab Android 14"
            }
        }
        val all = candidates(settings.codec)
        if (all.isEmpty()) return "${settings.codec.label} wird von diesem Gerät nicht unterstützt"
        if (usable(settings).isNotEmpty()) return null
        val s = settings.size
        val caps = all.mapNotNull { videoCaps(it, settings.codec) }
        val maxW = caps.maxOfOrNull { it.supportedWidths.upper } ?: 0
        val maxH = caps.maxOfOrNull { it.supportedHeights.upper } ?: 0
        return "${s.width} × ${s.height} bei ${settings.frameRate.label} wird vom ${settings.codec.label}-Encoder dieses Geräts nicht unterstützt (höchstens $maxW × $maxH)"
    }
}

/**
 * Ein Exportlauf, vollständig auf einem Thread (GL-Kontext, Encoder, Muxer). Bild für Bild:
 * Timeline zeichnen → Zeitstempel → an den Encoder; dazwischen Ton bis zur Bildzeit mischen
 * und kodieren.
 */
private class ExportJob(
    private val context: Context,
    private val luts: LutLibrary?,
    private val project: Project,
    private val settings: ExportSettings,
    private val output: File,
    private val audioSources: SourceLookup,
    private val isCancelled: () -> Boolean,
) {
    var encoderName = ""
        private set
    var hardware = false
        private set
    var rendererName = ""
        private set
    var rotated = false
        private set
    var primingFrames = 0
        private set

    private val info = MediaCodec.BufferInfo()
    private var muxer: ExportMuxer? = null
    private var videoTrack = -1
    private var audioTrack = -1
    private var videoFormat: MediaFormat? = null
    private var audioFormat: MediaFormat? = null
    private var muxerStarted = false
    private val pending = ArrayList<Triple<Boolean, ByteArray, MediaCodec.BufferInfo>>()
    private var videoDone = false
    private var audioDone = false

    fun execute(progress: (ExportPhase, Long, Long) -> Unit): ExportStats {
        val size = settings.size
        val w = size.width
        val h = size.height
        val fps = settings.frameRate
        val totalFrames = ExportPlan.frameCount(project.timeline.durationUs, fps)
        val videoDurationUs = ExportPlan.frameTimeUs(totalFrames, fps)
        val rate = AudioConformer.MIX_SAMPLE_RATE
        // Ton der Datei nach den Export-Einstellungen (z. B. von der Originalquelle) bzw. den
        // Projekteinstellungen (Abtastrate, Kanäle); gemischt wird mit 48 kHz Stereo
        val audioCodecKind = settings.container.audioCodec
        // Opus (WebM) immer mit 48 kHz
        val outRate = if (audioCodecKind == AudioCodec.OPUS) 48_000 else settings.audioSampleRateFor(project.settings.audio).takeIf { it == 44_100 || it == 48_000 } ?: rate
        val outChannels = settings.audioChannelsFor(project.settings.audio).count.coerceIn(1, 2)
        val audioTotal = ExportPlan.audioFrames(videoDurationUs, outRate)

        var video: MediaCodec? = null
        var audio: MediaCodec? = null
        var inputSurface: Surface? = null
        var egl: EglCore? = null
        var window: EGLSurface? = null
        var renderer: TimelineRenderer? = null
        var portrait: Framebuffer? = null
        var blit: RotatedBlit? = null
        var inexact = 0
        try {
            // Video-Encoder: Hardware zuerst, bei Fehlern der nächste
            val format = MediaFormat.createVideoFormat(settings.codec.mime, w, h).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, settings.videoBitrate)
                // Ganzzahlig, wo möglich: manche Encoder lesen die Bildrate nur so (Schlüsselbild-Abstand)
                if (fps.denominator == 1) setInteger(MediaFormat.KEY_FRAME_RATE, fps.numerator) else setFloat(MediaFormat.KEY_FRAME_RATE, fps.fps.toFloat())
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }
            var lastError: Throwable? = null
            for (choice in EncoderSelector.plan(settings)) {
                val candidate = choice.info
                try {
                    val codec = MediaCodec.createByCodecName(candidate.name)
                    try {
                        val caps = candidate.getCapabilitiesForType(settings.codec.mime)
                        val f = MediaFormat(format)
                        if (choice.rotated) {
                            f.setInteger(MediaFormat.KEY_WIDTH, h)
                            f.setInteger(MediaFormat.KEY_HEIGHT, w)
                        }
                        if (caps.encoderCapabilities?.isBitrateModeSupported(MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR) == true) {
                            f.setInteger(MediaFormat.KEY_BITRATE_MODE, MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR)
                        }
                        codec.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                        inputSurface = codec.createInputSurface()
                        codec.start()
                        video = codec
                        rotated = choice.rotated
                        encoderName = candidate.name
                        hardware = EncoderSelector.isHardware(candidate)
                        break
                    } catch (t: Throwable) {
                        runCatching { codec.release() }
                        throw t
                    }
                } catch (t: Throwable) {
                    Log.w(AndroidExportEngine.TAG, "Encoder ${candidate.name} nicht nutzbar", t)
                    lastError = t
                }
            }
            val videoCodec = video ?: throw lastError ?: IllegalStateException("Kein passender ${settings.codec.label}-Encoder")

            // Audio-Encoder (AAC-LC bzw. Opus für WebM)
            val audioFormat = if (audioCodecKind == AudioCodec.OPUS) {
                MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_OPUS, outRate, outChannels).apply {
                    setInteger(MediaFormat.KEY_BIT_RATE, settings.audioBitrate)
                    setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, AUDIO_BLOCK * 2 * outChannels)
                }
            } else {
                MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, outRate, outChannels).apply {
                    setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                    setInteger(MediaFormat.KEY_BIT_RATE, settings.audioBitrate)
                    setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, AUDIO_BLOCK * 2 * outChannels)
                }
            }
            // Vorlauf des AAC-Encoders (Priming) messen und ausgleichen: Ton und Bild liegen dann genau übereinander.
            // Opus vermerkt seinen Vorlauf im Datenstrom (Pre-Skip), den die Decoder selbst abziehen.
            primingFrames = if (audioCodecKind == AudioCodec.AAC) AacPriming.measure(audioFormat) else 0
            val audioCodec = MediaCodec.createEncoderByType(audioFormat.getString(MediaFormat.KEY_MIME)!!)
            audio = audioCodec
            audioCodec.configure(audioFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            audioCodec.start()
            Log.i(AndroidExportEngine.TAG, "Export ${settings.container.label} ${w}×$h${if (rotated) " (quer kodiert, 90° gedreht)" else ""}, ${fps.label}, ${settings.codec.label} ${settings.videoBitrate / 1000} kbit/s über $encoderName (Hardware $hardware), ${audioCodecKind.label} ${settings.audioBitrateKbps} kbit/s ${outRate / 1000.0} kHz ${if (outChannels == 1) "Mono" else "Stereo"} über ${audioCodec.name} (Vorlauf $primingFrames Samples ausgeglichen), $totalFrames Bilder")

            // GPU: dieselbe Bildberechnung wie die Vorschau, direkt in die Encoder-Fläche
            egl = EglCore(recordable = true)
            window = egl.createWindowSurface(inputSurface!!)
            egl.makeCurrent(window)
            renderer = TimelineRenderer(context, luts)
            // KI-Zwischenbilder in Ausgabegröße (höchstens 1920 bzw. 1280 auf der CPU) neu rechnen
            renderer.exportEdge = maxOf(w, h)
            rendererName = GLES30.glGetString(GLES30.GL_RENDERER) ?: ""
            if (rotated) {
                portrait = Framebuffer(w, h)
                blit = RotatedBlit()
            }

            muxer = ExportMuxer.create(settings.container, output, rotated, 1_000_000_000L * fps.denominator / fps.numerator)
            // Der Encoder schiebt primingFrames Stille vor das Signal: Mix um so viel vorziehen
            val sound = ExportAudio(MixPlan.build(project, rate), audioSources, rate, outRate, (primingFrames.toLong() * rate + outRate / 2) / outRate)
            val pcm = FloatArray(AUDIO_BLOCK * 2)
            var audioFed = 0L
            var audioEos = false

            fun feedAudio(untilFrame: Long) {
                val target = minOf(untilFrame, audioTotal)
                while (!audioEos) {
                    if (audioFed >= target && audioFed < audioTotal) return
                    val index = audioCodec.dequeueInputBuffer(5_000)
                    if (index < 0) {
                        drain(audioCodec, isVideo = false, endOfStream = false)
                        continue
                    }
                    val buffer = audioCodec.getInputBuffer(index)!!
                    if (audioFed >= audioTotal) {
                        audioCodec.queueInputBuffer(index, 0, 0, audioFed * 1_000_000L / outRate, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        audioEos = true
                        return
                    }
                    val n = minOf(AUDIO_BLOCK.toLong(), audioTotal - audioFed, buffer.capacity() / (2L * outChannels)).toInt()
                    sound.read(pcm, n)
                    buffer.clear()
                    buffer.order(ByteOrder.LITTLE_ENDIAN)
                    for (i in 0 until n) {
                        val l = pcm[i * 2]
                        val r = pcm[i * 2 + 1]
                        if (outChannels == 1) {
                            buffer.putShort(((l + r) * 0.5f * 32767f).roundToInt().coerceIn(-32768, 32767).toShort())
                        } else {
                            buffer.putShort((l * 32767f).roundToInt().coerceIn(-32768, 32767).toShort())
                            buffer.putShort((r * 32767f).roundToInt().coerceIn(-32768, 32767).toShort())
                        }
                    }
                    audioCodec.queueInputBuffer(index, 0, n * 2 * outChannels, audioFed * 1_000_000L / outRate, 0)
                    audioFed += n
                }
            }

            progress(ExportPhase.RENDERING, 0, totalFrames)
            for (i in 0 until totalFrames) {
                if (isCancelled()) throw ExportCancelled()
                drain(videoCodec, isVideo = true, endOfStream = false)
                val t = ExportPlan.frameTimeUs(i, fps)
                egl.makeCurrent(window)
                // Ein Schlüsselbild je Sekunde (Springen im Player), auch wenn der Encoder das Intervall nicht beachtet
                if (i > 0 && i % fps.nominalFps == 0L) videoCodec.setParameters(Bundle().apply { putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0) })
                val target = portrait
                if (target != null) {
                    if (!renderer.renderExact(project, t, w, h, target.fbo)) inexact++
                    blit!!.draw(target.texture, h, w)
                } else if (!renderer.renderExact(project, t, w, h, 0)) {
                    inexact++
                }
                egl.setPresentationTime(window, t * 1_000L + 500L) // Mitte der Mikrosekunde: Encoder runden unterschiedlich
                egl.swap(window)
                drain(videoCodec, isVideo = true, endOfStream = false)
                feedAudio(MixPlan.usToFrames(t + AUDIO_AHEAD_US, outRate))
                drain(audioCodec, isVideo = false, endOfStream = false)
                progress(ExportPhase.RENDERING, i + 1, totalFrames)
            }
            progress(ExportPhase.FINISHING, totalFrames, totalFrames)
            videoCodec.signalEndOfInputStream()
            feedAudio(audioTotal)
            drain(videoCodec, isVideo = true, endOfStream = true)
            drain(audioCodec, isVideo = false, endOfStream = true)
            if (!muxerStarted) throw IllegalStateException("Der Encoder hat keine Daten geliefert")
            muxer!!.stop()
            return ExportStats(totalFrames, videoDurationUs, w, h, encoderName, hardware, inexact)
        } finally {
            runCatching { blit?.release() }
            runCatching { portrait?.release() }
            runCatching { renderer?.release() }
            runCatching { window?.let { egl?.releaseSurface(it) } }
            runCatching { egl?.release() }
            runCatching { video?.stop() }
            runCatching { video?.release() }
            runCatching { inputSurface?.release() }
            runCatching { audio?.stop() }
            runCatching { audio?.release() }
            runCatching { muxer?.release() }
        }
    }

    /** Fertige Pakete an den Muxer; bei [endOfStream] bis zum Ende warten. */
    private fun drain(codec: MediaCodec, isVideo: Boolean, endOfStream: Boolean) {
        var idleSince = SystemClock.elapsedRealtime()
        while (true) {
            if (isVideo && videoDone || !isVideo && audioDone) return
            val index = codec.dequeueOutputBuffer(info, if (endOfStream) 10_000 else 0)
            when {
                index == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!endOfStream) return
                    if (isCancelled()) throw ExportCancelled()
                    if (SystemClock.elapsedRealtime() - idleSince > DRAIN_TIMEOUT_MS) throw IllegalStateException("Der Encoder antwortet nicht mehr")
                }
                index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> addTrack(isVideo, codec.outputFormat)
                index >= 0 -> {
                    idleSince = SystemClock.elapsedRealtime()
                    val buffer = codec.getOutputBuffer(index)
                    val config = info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
                    if (buffer != null && info.size > 0 && !config) write(isVideo, buffer, info)
                    codec.releaseOutputBuffer(index, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                        if (isVideo) videoDone = true else audioDone = true
                        return
                    }
                }
            }
        }
    }

    private fun addTrack(isVideo: Boolean, format: MediaFormat) {
        val m = muxer ?: return
        if (isVideo) videoFormat = format else audioFormat = format
        val v = videoFormat
        val a = audioFormat
        if (v != null && a != null && !muxerStarted) {
            // Feste Reihenfolge (Bild = Spur 1, Ton = Spur 2), unabhängig davon, welcher Encoder zuerst fertig war
            videoTrack = m.addTrack(v)
            audioTrack = m.addTrack(a)
            m.start()
            muxerStarted = true
            for ((video, data, i) in pending) m.write(if (video) videoTrack else audioTrack, ByteBuffer.wrap(data), i)
            pending.clear()
        }
    }

    private fun write(isVideo: Boolean, buffer: ByteBuffer, info: MediaCodec.BufferInfo) {
        buffer.position(info.offset)
        buffer.limit(info.offset + info.size)
        if (muxerStarted) {
            muxer!!.write(if (isVideo) videoTrack else audioTrack, buffer, info)
        } else {
            // Bis beide Formate bekannt sind (Muxer-Start) zwischenspeichern
            val data = ByteArray(info.size)
            buffer.get(data)
            val copy = MediaCodec.BufferInfo().apply { set(0, info.size, info.presentationTimeUs, info.flags) }
            pending += Triple(isVideo, data, copy)
        }
    }

    companion object {
        const val AUDIO_BLOCK = 1024
        /** Ton läuft dem Bild etwas voraus, damit der Muxer gleichmäßig verschachteln kann. */
        const val AUDIO_AHEAD_US = 200_000L
        const val DRAIN_TIMEOUT_MS = 10_000L
    }
}

/**
 * Ton für den Encoder: derselbe Mixer wie die Wiedergabe (48 kHz Stereo) ab [startMixFrame],
 * bei Bedarf auf [outRate] umgerechnet (zeitgenau, Sinc). Liefert immer Stereo; Mono mischt der
 * Aufrufer.
 */
internal class ExportAudio(
    private val plan: MixPlan,
    private val sources: SourceLookup,
    mixRate: Int,
    outRate: Int,
    startMixFrame: Long,
) {
    private val mixer = AudioMixer(mixRate, BLOCK)
    private val block = FloatArray(BLOCK * 2)
    private val resampler = if (outRate != mixRate) StereoResampler(mixRate, outRate) else null
    private var fifo = FloatArray(BLOCK * 8)
    private var fifoFrames = 0
    private var mixPosition = startMixFrame

    fun read(dst: FloatArray, frames: Int) {
        while (fifoFrames < frames) {
            mixer.render(plan, sources, mixPosition, block, BLOCK)
            mixPosition += BLOCK
            if (resampler != null) resampler.process(block, BLOCK) { buf, n -> append(buf, n) } else append(block, BLOCK)
        }
        System.arraycopy(fifo, 0, dst, 0, frames * 2)
        System.arraycopy(fifo, frames * 2, fifo, 0, (fifoFrames - frames) * 2)
        fifoFrames -= frames
    }

    private fun append(src: FloatArray, frames: Int) {
        if ((fifoFrames + frames) * 2 > fifo.size) fifo = fifo.copyOf(maxOf(fifo.size * 2, (fifoFrames + frames) * 2))
        System.arraycopy(src, 0, fifo, fifoFrames * 2, frames * 2)
        fifoFrames += frames
    }

    companion object {
        const val BLOCK = 1024
    }
}

/**
 * Vorlauf (Priming) des AAC-Encoders: Encoder schieben einige hundert bis zweitausend Samples vor
 * das Signal. Gemessen mit einem kurzen Klick, der kodiert und wieder dekodiert wird; das Ergebnis
 * wird je Encoder-Format zwischengespeichert. 0, wenn die Messung nicht gelingt.
 */
internal object AacPriming {
    private val cache = HashMap<String, Int>()

    fun measure(format: MediaFormat): Int {
        val key = "${format.getInteger(MediaFormat.KEY_SAMPLE_RATE)}/${format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)}/${format.getInteger(MediaFormat.KEY_BIT_RATE)}"
        synchronized(cache) { cache[key]?.let { return it } }
        val value = runCatching { run(format) }.onFailure { Log.w(AndroidExportEngine.TAG, "AAC-Vorlauf nicht messbar", it) }.getOrDefault(0)
        synchronized(cache) { cache[key] = value }
        return value
    }

    private fun run(format: MediaFormat): Int {
        val channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        val packets = ArrayList<Pair<ByteArray, Long>>()
        var outFormat: MediaFormat? = null
        val info = MediaCodec.BufferInfo()
        try {
            encoder.configure(MediaFormat(format), null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            encoder.start()
            val blocks = 12
            var fed = 0
            var eos = false
            val deadline = SystemClock.elapsedRealtime() + 3_000
            while (SystemClock.elapsedRealtime() < deadline) {
                if (!eos) {
                    val i = encoder.dequeueInputBuffer(2_000)
                    if (i >= 0) {
                        val buffer = encoder.getInputBuffer(i)!!.order(ByteOrder.LITTLE_ENDIAN)
                        buffer.clear()
                        if (fed >= blocks) {
                            encoder.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            eos = true
                        } else {
                            val frames = minOf(1024, buffer.capacity() / (2 * channels))
                            for (f in 0 until frames) {
                                // Klick: die ersten 32 Samples des ersten Blocks
                                val v: Short = if (fed == 0 && f < 32) 26_000 else 0
                                repeat(channels) { buffer.putShort(v) }
                            }
                            encoder.queueInputBuffer(i, 0, frames * 2 * channels, fed * 1_000_000L * 1024 / format.getInteger(MediaFormat.KEY_SAMPLE_RATE), 0)
                            fed++
                        }
                    }
                }
                val o = encoder.dequeueOutputBuffer(info, 2_000)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) outFormat = encoder.outputFormat
                if (o >= 0) {
                    val config = info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
                    if (!config && info.size > 0) {
                        val b = encoder.getOutputBuffer(o)!!
                        b.position(info.offset)
                        b.limit(info.offset + info.size)
                        packets += ByteArray(info.size).also { b.get(it) } to info.presentationTimeUs
                    }
                    encoder.releaseOutputBuffer(o, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                }
            }
        } finally {
            runCatching { encoder.stop() }
            encoder.release()
        }
        val decodeFormat = outFormat ?: return 0
        val decoder = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        val pcm = ArrayList<Short>()
        try {
            decoder.configure(decodeFormat, null, null, 0)
            decoder.start()
            var next = 0
            var eos = false
            val deadline = SystemClock.elapsedRealtime() + 3_000
            while (SystemClock.elapsedRealtime() < deadline) {
                if (!eos) {
                    val i = decoder.dequeueInputBuffer(2_000)
                    if (i >= 0) {
                        if (next >= packets.size) {
                            decoder.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            eos = true
                        } else {
                            val (data, pts) = packets[next++]
                            decoder.getInputBuffer(i)!!.apply { clear(); put(data) }
                            decoder.queueInputBuffer(i, 0, data.size, pts, 0)
                        }
                    }
                }
                val o = decoder.dequeueOutputBuffer(info, 2_000)
                if (o >= 0) {
                    val shorts = decoder.getOutputBuffer(o)!!.order(ByteOrder.LITTLE_ENDIAN).apply { position(info.offset) }.asShortBuffer()
                    for (k in 0 until info.size / 2 step channels) pcm += shorts.get(k)
                    decoder.releaseOutputBuffer(o, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                }
            }
        } finally {
            runCatching { decoder.stop() }
            decoder.release()
        }
        if (pcm.isEmpty()) return 0
        // Mitte des Klicks im dekodierten Signal minus Mitte im Original (16)
        var peak = 0
        for (k in pcm.indices) if (abs(pcm[k].toInt()) > abs(pcm[peak].toInt())) peak = k
        if (abs(pcm[peak].toInt()) < 3_000) return 0
        return (peak - 16).coerceIn(0, 4096)
    }
}

/** Zeichnet eine Fläche um 90° gedreht in die Encoder-Fläche (gespeichert quer, angezeigt hochkant). */
private class RotatedBlit {
    private val program = GlProgram(GlShaders.VERTEX, FRAGMENT)
    private val quad = Gl.floatBuffer(floatArrayOf(-1f, -1f, 0f, 0f, 1f, -1f, 1f, 0f, -1f, 1f, 0f, 1f, 1f, 1f, 1f, 1f))

    fun draw(texture: Int, outW: Int, outH: Int) {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glViewport(0, 0, outW, outH)
        GLES30.glDisable(GLES30.GL_BLEND)
        program.use()
        program.texture("uTex", GLES30.GL_TEXTURE_2D, texture, 0)
        quad.position(0)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 16, quad)
        quad.position(2)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 2, GLES30.GL_FLOAT, false, 16, quad)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
    }

    fun release() = program.release()

    companion object {
        // Gespeichertes Bild = angezeigtes Bild 90° gegen den Uhrzeigersinn; der Player dreht um 90° zurück.
        const val FRAGMENT = """#version 300 es
precision mediump float;
in vec2 vUv;
uniform sampler2D uTex;
out vec4 fragColor;
void main() { fragColor = vec4(texture(uTex, vec2(vUv.y, 1.0 - vUv.x)).rgb, 1.0); }
"""
    }
}

/** Speicherung in der Android-Mediathek (Filme/VideoEditor). */
internal object MediaLibrary {
    const val FOLDER = "VideoEditor"

    fun save(context: Context, file: File, name: String, settings: ExportSettings, stats: ExportStats): Pair<Uri, String> {
        val resolver = context.contentResolver
        val ext = settings.extension
        val mime = settings.mime
        if (Build.VERSION.SDK_INT >= 29) {
            val location = "${Environment.DIRECTORY_MOVIES}/$FOLDER"
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, "$name.$ext")
                put(MediaStore.Video.Media.MIME_TYPE, mime)
                put(MediaStore.Video.Media.RELATIVE_PATH, location)
                put(MediaStore.Video.Media.IS_PENDING, 1)
                put(MediaStore.Video.Media.DURATION, stats.durationUs / 1000)
                put(MediaStore.Video.Media.WIDTH, stats.width)
                put(MediaStore.Video.Media.HEIGHT, stats.height)
                put(MediaStore.Video.Media.DATE_TAKEN, System.currentTimeMillis())
            }
            val uri = resolver.insert(MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values)
                ?: throw IOException("Die Mediathek hat keinen Eintrag angelegt")
            try {
                resolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out, 1 shl 16) } } ?: throw IOException("Mediathek nicht beschreibbar")
                resolver.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
            } catch (t: Throwable) {
                runCatching { resolver.delete(uri, null, null) }
                throw t
            }
            return uri to location
        }
        return legacySave(context, file, Environment.DIRECTORY_MOVIES, name, ext, mime)
    }

    /** Nur Ton: Musik/VideoEditor (MediaStore.Audio). */
    fun saveAudio(context: Context, file: File, name: String, settings: ExportSettings, stats: ExportStats): Pair<Uri, String> {
        val resolver = context.contentResolver
        val ext = settings.extension
        val mime = settings.mime
        if (Build.VERSION.SDK_INT >= 29) {
            val location = "${Environment.DIRECTORY_MUSIC}/$FOLDER"
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, "$name.$ext")
                put(MediaStore.Audio.Media.MIME_TYPE, mime)
                put(MediaStore.Audio.Media.RELATIVE_PATH, location)
                put(MediaStore.Audio.Media.IS_PENDING, 1)
                put(MediaStore.Audio.Media.DURATION, stats.durationUs / 1000)
            }
            val uri = resolver.insert(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values)
                ?: throw IOException("Die Mediathek hat keinen Eintrag angelegt")
            try {
                resolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out, 1 shl 16) } } ?: throw IOException("Mediathek nicht beschreibbar")
                resolver.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
            } catch (t: Throwable) {
                runCatching { resolver.delete(uri, null, null) }
                throw t
            }
            return uri to location
        }
        return legacySave(context, file, Environment.DIRECTORY_MUSIC, name, ext, mime)
    }

    /** Android 8/9: öffentlicher Ordner (Speicherberechtigung) + Medienscanner. */
    private fun legacySave(context: Context, file: File, publicDir: String, name: String, ext: String, mime: String): Pair<Uri, String> {
        @Suppress("DEPRECATION")
        val dir = File(Environment.getExternalStoragePublicDirectory(publicDir), FOLDER)
        if (!dir.exists() && !dir.mkdirs()) throw IOException("Ordner ${dir.path} nicht anlegbar – fehlt die Speicherberechtigung?")
        var target = File(dir, "$name.$ext")
        var n = 1
        while (target.exists()) target = File(dir, "$name (${n++}).$ext")
        file.copyTo(target)
        val latch = CountDownLatch(1)
        var scanned: Uri? = null
        MediaScannerConnection.scanFile(context, arrayOf(target.path), arrayOf(mime)) { _, uri ->
            scanned = uri
            latch.countDown()
        }
        latch.await(5, TimeUnit.SECONDS)
        return (scanned ?: Uri.fromFile(target)) to "$publicDir/$FOLDER"
    }
}
