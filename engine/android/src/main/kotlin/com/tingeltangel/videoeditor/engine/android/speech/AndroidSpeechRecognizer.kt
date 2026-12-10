package com.tingeltangel.videoeditor.engine.android.speech

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.provider.OpenableColumns
import android.util.Log
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.TrackType
import com.tingeltangel.videoeditor.engine.android.AudioConformer
import com.tingeltangel.videoeditor.engine.android.NativeLibraries
import com.tingeltangel.videoeditor.engine.api.audio.AudioMixer
import com.tingeltangel.videoeditor.engine.api.audio.MixPlan
import com.tingeltangel.videoeditor.engine.api.audio.SourceLookup
import com.tingeltangel.videoeditor.engine.api.audio.StereoResampler
import com.tingeltangel.videoeditor.engine.api.text.ModelDownload
import com.tingeltangel.videoeditor.engine.api.text.ModelResult
import com.tingeltangel.videoeditor.engine.api.text.SpeechModel
import com.tingeltangel.videoeditor.engine.api.text.SpeechRecognizer
import com.tingeltangel.videoeditor.engine.api.text.TranscriptResult
import com.tingeltangel.videoeditor.engine.api.text.TranscriptSegment
import com.tingeltangel.videoeditor.engine.api.text.TranscriptionPhase
import com.tingeltangel.videoeditor.engine.api.text.TranscriptionRequest
import com.tingeltangel.videoeditor.engine.api.text.TranscriptionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sqrt

/**
 * Spracherkennung auf dem Gerät mit whisper.cpp. Der Ton kommt aus demselben Mix wie Wiedergabe
 * und Export (alle hörbaren Spuren oder eine gewählte Spur), wird auf 16 kHz Mono gebracht und in
 * Abschnitten von höchstens [CHUNK_SECONDS] s (an leisen Stellen geschnitten) erkannt – so bleibt
 * der Speicherbedarf auch bei langen Videos klein. Zeitstempel sind Timeline-Zeiten.
 *
 * Datenschutz: Es werden keine Tondaten übertragen. Aus dem Netz kommt nur das Sprachmodell
 * (Hugging Face, ggerganov/whisper.cpp), und nur, wenn der Nutzer dem Download zugestimmt hat.
 */
class AndroidSpeechRecognizer private constructor(context: Context) : SpeechRecognizer {
    private val context = context.applicationContext
    private val dir = File(this.context.filesDir, "speech-models").apply { mkdirs() }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val busy = AtomicBoolean(false)
    private val cancelRequested = AtomicBoolean(false)
    private val downloadCancelled = AtomicBoolean(false)

    override val isAvailable: Boolean get() = NativeLibraries.speechProblem == null

    /** Grund, warum die Erkennung fehlt (null = verfügbar). */
    val problem: String? get() = NativeLibraries.speechProblem

    private val _models = MutableStateFlow(scan())
    override val models: StateFlow<List<SpeechModel>> = _models.asStateFlow()
    private val _download = MutableStateFlow<ModelDownload?>(null)
    override val download: StateFlow<ModelDownload?> = _download.asStateFlow()
    private val _state = MutableStateFlow<TranscriptionState>(TranscriptionState.Idle)
    override val state: StateFlow<TranscriptionState> = _state.asStateFlow()

    /** Ein Modell aus dem Katalog: Datei auf Hugging Face, ungefähre Größe. */
    data class CatalogEntry(val id: String, val label: String, val file: String, val approxBytes: Long, val description: String)

    private fun scan(): List<SpeechModel> {
        val catalog = CATALOG.map { e ->
            val f = File(dir, e.file)
            SpeechModel(e.id, e.label, e.description, if (f.exists()) f.length() else e.approxBytes, installed = f.exists())
        }
        val known = CATALOG.map { it.file }.toSet()
        val imported = dir.listFiles().orEmpty().filter { it.isFile && it.name.endsWith(".bin") && it.name !in known }.sortedBy { it.name }.map { f ->
            SpeechModel(IMPORTED_PREFIX + f.name, f.nameWithoutExtension, "Importierte Modelldatei", f.length(), installed = true, imported = true)
        }
        return catalog + imported
    }

    private fun fileFor(id: String): File? =
        CATALOG.firstOrNull { it.id == id }?.let { File(dir, it.file) } ?: if (id.startsWith(IMPORTED_PREFIX)) File(dir, id.removePrefix(IMPORTED_PREFIX)) else null

    // region Modelle

    override suspend fun downloadModel(id: String): ModelResult = withContext(Dispatchers.IO) {
        val entry = CATALOG.firstOrNull { it.id == id } ?: return@withContext ModelResult.Failure("Unbekanntes Modell")
        if (_download.value != null) return@withContext ModelResult.Failure("Es läuft bereits ein Download")
        downloadCancelled.set(false)
        val target = File(dir, entry.file)
        val part = File(dir, entry.file + ".part")
        _download.value = ModelDownload(id, 0, entry.approxBytes)
        try {
            var url = URL(BASE_URL + entry.file)
            var connection: HttpURLConnection
            var redirects = 0
            // Hugging Face leitet auf einen CDN-Server um (auch zwischen Hosts)
            while (true) {
                connection = (url.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 20_000; readTimeout = 30_000; instanceFollowRedirects = false
                    setRequestProperty("User-Agent", "VideoEditor-Android")
                }
                val code = connection.responseCode
                if (code in 300..399 && redirects++ < 8) {
                    val location = connection.getHeaderField("Location") ?: throw IOException("Weiterleitung ohne Ziel")
                    url = URL(url, location)
                    connection.disconnect()
                    continue
                }
                if (code != 200) throw IOException("Server antwortet mit $code")
                break
            }
            val total = connection.contentLengthLong.takeIf { it > 0 } ?: entry.approxBytes
            var received = 0L
            var lastUpdate = 0L
            connection.inputStream.use { input ->
                part.outputStream().use { out ->
                    val buffer = ByteArray(1 shl 16)
                    while (true) {
                        if (downloadCancelled.get()) throw DownloadCancelled()
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        received += n
                        if (received - lastUpdate > 256 * 1024) {
                            _download.value = ModelDownload(id, received, total)
                            lastUpdate = received
                        }
                    }
                }
            }
            connection.disconnect()
            if (connection.contentLengthLong > 0 && received != connection.contentLengthLong) throw IOException("Download unvollständig ($received von ${connection.contentLengthLong} Byte)")
            if (!isModelFile(part)) throw IOException("Die geladene Datei ist kein Whisper-Modell")
            if (!part.renameTo(target)) throw IOException("Modell konnte nicht gespeichert werden")
            _models.value = scan()
            Log.i(TAG, "Modell ${entry.file} geladen: ${received / 1024} KB")
            ModelResult.Success(_models.value.first { it.id == id })
        } catch (e: DownloadCancelled) {
            part.delete()
            ModelResult.Cancelled
        } catch (t: Throwable) {
            part.delete()
            Log.w(TAG, "Modell-Download fehlgeschlagen", t)
            ModelResult.Failure("Download fehlgeschlagen: ${t.message ?: t.javaClass.simpleName}")
        } finally {
            _download.value = null
        }
    }

    override fun cancelDownload() = downloadCancelled.set(true)

    override suspend fun importModel(uri: String): ModelResult = withContext(Dispatchers.IO) {
        val parsed = Uri.parse(uri)
        val name = runCatching {
            context.contentResolver.query(parsed, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.getOrNull() ?: parsed.lastPathSegment?.substringAfterLast('/') ?: "modell.bin"
        val safe = name.substringBeforeLast('.').map { if (it.isLetterOrDigit() || it == '-' || it == '_' || it == '.') it else '_' }.joinToString("").ifEmpty { "modell" }.take(60) + ".bin"
        val part = File(dir, "$safe.part")
        try {
            context.contentResolver.openInputStream(parsed)?.use { input -> part.outputStream().use { input.copyTo(it, 1 shl 16) } }
                ?: return@withContext ModelResult.Failure("Die Datei lässt sich nicht öffnen")
            if (!isModelFile(part)) {
                part.delete()
                return@withContext ModelResult.Failure("„$name“ ist kein Whisper-Modell (ggml-*.bin)")
            }
            val target = File(dir, safe)
            target.delete()
            part.renameTo(target)
            _models.value = scan()
            val model = _models.value.firstOrNull { fileFor(it.id) == target } ?: return@withContext ModelResult.Failure("Modell nicht gefunden")
            ModelResult.Success(model)
        } catch (t: Throwable) {
            part.delete()
            ModelResult.Failure("Import fehlgeschlagen: ${t.message ?: t.javaClass.simpleName}")
        }
    }

    override suspend fun deleteModel(id: String) {
        withContext(Dispatchers.IO) { fileFor(id)?.delete() }
        _models.value = scan()
    }

    // endregion

    // region Erkennung

    override fun start(project: Project, request: TranscriptionRequest): Boolean {
        if (!isAvailable || !busy.compareAndSet(false, true)) return false
        cancelRequested.set(false)
        _state.value = TranscriptionState.Running(TranscriptionPhase.PREPARING_AUDIO, 0f)
        scope.launch {
            val result = try {
                transcribe(project, request)
            } catch (e: Cancelled) {
                TranscriptionState.Cancelled
            } catch (t: Throwable) {
                Log.e(TAG, "Spracherkennung fehlgeschlagen", t)
                TranscriptionState.Failed(t.message ?: t.javaClass.simpleName)
            }
            if (result is TranscriptionState.Cancelled) Log.i(TAG, "Spracherkennung abgebrochen")
            _state.value = result
            busy.set(false)
        }
        return true
    }

    override fun cancel() = cancelRequested.set(true)

    override fun acknowledge() {
        if (_state.value !is TranscriptionState.Running) _state.value = TranscriptionState.Idle
    }

    private fun checkCancel() {
        if (cancelRequested.get()) throw Cancelled()
    }

    private suspend fun transcribe(project: Project, request: TranscriptionRequest): TranscriptionState {
        val started = SystemClock.elapsedRealtime()
        val modelFile = fileFor(request.modelId)?.takeIf { it.exists() } ?: return TranscriptionState.Failed("Das Sprachmodell ist nicht installiert")
        val duration = project.timeline.durationUs
        val range = request.rangeUs ?: (0L..duration)
        if (range.last - range.first < 200_000) return TranscriptionState.Failed("Der Bereich ist zu kurz für eine Erkennung")

        // Nur die gewählte Spur hörbar (oder alle hörbaren)
        val source = if (request.trackId == null) project else project.copy(
            timeline = project.timeline.copy(tracks = project.timeline.tracks.map {
                if (it.type == TrackType.AUDIO) it.copy(isMuted = it.id != request.trackId, isSolo = false) else it
            }),
        )
        val audible = source.timeline.audibleAudioTracks.filter { it.clips.isNotEmpty() }
        if (audible.isEmpty()) return TranscriptionState.Failed("Keine hörbare Audiospur mit Clips – nichts zu erkennen")
        val conformer = AudioConformer.shared(context)
        for (clip in audible.flatMap { it.clips }.distinctBy { com.tingeltangel.videoeditor.engine.api.audio.AudioSourceKey.of(it) }) {
            checkCancel()
            val asset = source.asset(clip.assetId) ?: continue
            conformer.prepare(asset, clip) ?: return TranscriptionState.Failed("Der Ton von „${asset.name}“ konnte nicht gelesen werden")
        }
        checkCancel()
        _state.value = TranscriptionState.Running(TranscriptionPhase.LOADING_MODEL, 0.02f)
        val handle = WhisperNative.nativeOpen(modelFile.path)
        if (handle == 0L) return TranscriptionState.Failed("Das Sprachmodell „${modelFile.name}“ konnte nicht geladen werden (Datei beschädigt?)")
        try {
            if (request.language != null && request.language != "en" && !WhisperNative.nativeMultilingual(handle)) {
                return TranscriptionState.Failed("Dieses Modell kennt nur Englisch – ein mehrsprachiges Modell wählen")
            }
            val mixRate = AudioConformer.MIX_SAMPLE_RATE
            val plan = MixPlan.build(source, mixRate)
            val audio = MonoStream(plan, SourceLookup { conformer.source(it) }, mixRate, MixPlan.usToFrames(range.first, mixRate))
            val totalSamples = ((range.last - range.first) * RATE / 1_000_000).toInt()
            val segments = ArrayList<TranscriptSegment>()
            val languages = HashMap<String, Int>()
            val threads = Runtime.getRuntime().availableProcessors().let { if (it >= 6) 4 else it.coerceIn(1, 4) }
            var offset = 0 // Samples ab Bereichsbeginn
            var carry = FloatArray(0)
            Log.i(TAG, "Erkennung: ${modelFile.name}, ${totalSamples / RATE} s, Sprache ${request.language ?: "auto"}, $threads Threads, ${WhisperNative.nativeSystemInfo()}")
            while (offset < totalSamples) {
                checkCancel()
                // Abschnitt füllen: Rest des letzten + neue Samples
                val want = minOf(CHUNK_SECONDS * RATE, totalSamples - offset)
                val chunk = FloatArray(want)
                val fromCarry = minOf(carry.size, want)
                System.arraycopy(carry, 0, chunk, 0, fromCarry)
                if (want > fromCarry) audio.read(chunk, fromCarry, want - fromCarry)
                val isLast = offset + want >= totalSamples
                val cut = if (isLast) want else quietCut(chunk, want)
                carry = chunk.copyOfRange(cut, want)
                val chunkStart = offset
                val progressBase = chunkStart.toFloat() / totalSamples
                val progressSpan = cut.toFloat() / totalSamples
                _state.value = TranscriptionState.Running(TranscriptionPhase.RECOGNIZING, 0.05f + 0.95f * progressBase, languages.maxByOrNull { it.value }?.key, segments.size, SystemClock.elapsedRealtime() - started)
                if (cut >= RATE / 5) {
                    val listener = object : WhisperNative.Listener {
                        override fun onProgress(percent: Int) {
                            _state.value = TranscriptionState.Running(
                                TranscriptionPhase.RECOGNIZING, 0.05f + 0.95f * (progressBase + progressSpan * percent / 100f),
                                languages.maxByOrNull { it.value }?.key, segments.size, SystemClock.elapsedRealtime() - started,
                            )
                        }

                        override fun isCancelled() = cancelRequested.get()
                    }
                    val rc = WhisperNative.nativeTranscribe(handle, chunk, cut, request.language ?: "auto", request.maxChars, threads, listener)
                    if (rc == WhisperNative.CANCELLED || cancelRequested.get()) throw Cancelled()
                    if (rc < 0) return TranscriptionState.Failed("Die Spracherkennung ist fehlgeschlagen (Fehler $rc)")
                    val lang = WhisperNative.nativeLanguage(handle)
                    if (lang.isNotEmpty()) languages[lang] = (languages[lang] ?: 0) + 1
                    val chunkUs = range.first + chunkStart.toLong() * 1_000_000 / RATE
                    val chunkEndUs = range.first + (chunkStart + cut).toLong() * 1_000_000 / RATE
                    for (i in 0 until rc) {
                        val text = clean(decodeUtf8(WhisperNative.nativeText(handle, i))) ?: continue
                        // Whisper-Zeiten sind in Stille oft zu weit gefasst (z. B. ab 0 bei Ton, der später
                        // beginnt): auf den hörbaren Teil des Segments eingrenzen
                        val s0 = (WhisperNative.nativeStartMs(handle, i) * RATE / 1000).toInt().coerceIn(0, cut)
                        val s1 = (WhisperNative.nativeEndMs(handle, i) * RATE / 1000).toInt().coerceIn(s0, cut)
                        val (a, b) = audible(chunk, s0, s1)
                        val start = (chunkUs + a.toLong() * 1_000_000 / RATE).coerceIn(chunkUs, chunkEndUs)
                        val end = (chunkUs + b.toLong() * 1_000_000 / RATE).coerceIn(start, chunkEndUs)
                        if (end > start) segments += TranscriptSegment(start, end, text)
                    }
                }
                offset += cut
            }
            val language = request.language ?: languages.maxByOrNull { it.value }?.key ?: "?"
            val elapsed = SystemClock.elapsedRealtime() - started
            Log.i(TAG, "Erkennung fertig: ${segments.size} Segmente, Sprache $language, ${elapsed} ms für ${totalSamples / RATE} s Ton")
            return TranscriptionState.Done(TranscriptResult(language, segments, range.last - range.first, elapsed, request.modelId, range))
        } finally {
            WhisperNative.nativeClose(handle)
        }
    }

    /**
     * Hörbarer Teil von [from, to): erstes und letztes 20-ms-Fenster über der Schwelle (15 % des
     * lautesten Fensters, mindestens −46 dBFS), mit 80 ms Rand. Ohne Ton bleibt der Bereich.
     */
    private fun audible(pcm: FloatArray, from: Int, to: Int): Pair<Int, Int> {
        val window = RATE / 50
        if (to - from < window * 2) return from to to
        val levels = ArrayList<Double>()
        var p = from
        while (p + window <= to) {
            var sum = 0.0
            for (i in p until p + window) sum += pcm[i] * pcm[i]
            levels += sqrt(sum / window)
            p += window
        }
        val threshold = maxOf(0.005, (levels.maxOrNull() ?: 0.0) * 0.15)
        val first = levels.indexOfFirst { it > threshold }
        val last = levels.indexOfLast { it > threshold }
        if (first < 0) return from to to
        val pad = RATE * 8 / 100
        val a = (from + first * window - pad).coerceIn(from, to)
        val b = (from + (last + 1) * window + pad).coerceIn(a, to)
        return a to b
    }

    /** Leiseste Stelle (50-ms-Fenster) in den letzten [SEARCH_SECONDS] s als Schnitt. */
    private fun quietCut(chunk: FloatArray, length: Int): Int {
        val window = RATE / 20
        val from = maxOf(0, length - SEARCH_SECONDS * RATE)
        var best = length
        var bestEnergy = Double.MAX_VALUE
        var p = from
        while (p + window <= length) {
            var sum = 0.0
            for (i in p until p + window) sum += chunk[i] * chunk[i]
            val rms = sqrt(sum / window)
            if (rms < bestEnergy) {
                bestEnergy = rms
                best = p + window / 2
            }
            p += window
        }
        return best.coerceIn(RATE, length)
    }

    // endregion

    private class Cancelled : RuntimeException()
    private class DownloadCancelled : RuntimeException()

    /** Mix → 16 kHz Mono, fortlaufend. */
    private class MonoStream(private val plan: MixPlan, private val sources: SourceLookup, mixRate: Int, startFrame: Long) {
        private val mixer = AudioMixer(mixRate, BLOCK)
        private val block = FloatArray(BLOCK * 2)
        private val resampler = StereoResampler(mixRate, RATE)
        private var position = startFrame
        private var fifo = FloatArray(BLOCK * 4)
        private var fifoSize = 0

        fun read(dst: FloatArray, at: Int, count: Int) {
            var written = 0
            while (written < count) {
                if (fifoSize == 0) {
                    mixer.render(plan, sources, position, block, BLOCK)
                    position += BLOCK
                    resampler.process(block, BLOCK) { buf, n ->
                        if (fifoSize + n > fifo.size) fifo = fifo.copyOf(maxOf(fifo.size * 2, fifoSize + n))
                        for (i in 0 until n) fifo[fifoSize + i] = (buf[i * 2] + buf[i * 2 + 1]) * 0.5f
                        fifoSize += n
                    }
                    if (fifoSize == 0) continue
                }
                val n = minOf(fifoSize, count - written)
                System.arraycopy(fifo, 0, dst, at + written, n)
                System.arraycopy(fifo, n, fifo, 0, fifoSize - n)
                fifoSize -= n
                written += n
            }
        }

        companion object {
            const val BLOCK = 1024
        }
    }

    companion object {
        private const val TAG = "Speech"
        const val RATE = 16_000
        const val CHUNK_SECONDS = 120
        const val SEARCH_SECONDS = 8
        const val IMPORTED_PREFIX = "file:"
        const val BASE_URL = "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/"

        /** Mehrsprachige Whisper-Modelle (Deutsch, Englisch und ~95 weitere), 5-Bit-quantisiert. */
        val CATALOG = listOf(
            CatalogEntry("tiny", "Tiny", "ggml-tiny-q5_1.bin", 32_200_000L, "Sehr schnell, für klare Sprache"),
            CatalogEntry("base", "Base", "ggml-base-q5_1.bin", 59_700_000L, "Empfohlen: guter Kompromiss"),
            CatalogEntry("small", "Small", "ggml-small-q5_1.bin", 190_100_000L, "Genauer, deutlich langsamer"),
        )

        /** ggml-Modelldatei: beginnt mit der Kennung „lmgg“ (0x67676d6c, little endian). */
        fun isModelFile(file: File): Boolean = runCatching {
            file.length() > 1024 && file.inputStream().use { val b = ByteArray(4); it.read(b) == 4 && String(b, Charsets.ISO_8859_1) == "lmgg" }
        }.getOrDefault(false)

        /** Whisper liefert Bytes; ungültige UTF-8-Folgen (Token mitten im Zeichen) ersetzen. */
        fun decodeUtf8(bytes: ByteArray): String = String(bytes, Charsets.UTF_8).replace("\uFFFD", "")

        private val ANNOTATION = Regex("""^[\[(*♪].*[\])*♪]$""")

        /** Leer oder nur Geräuschhinweis („[Musik]“, „(Applaus)“, „♪“) → null. */
        fun clean(text: String): String? {
            val t = text.trim().replace(Regex("\\s+"), " ")
            if (t.isEmpty() || ANNOTATION.matches(t) || t.all { !it.isLetterOrDigit() }) return null
            return t
        }

        @Volatile private var instance: AndroidSpeechRecognizer? = null

        fun shared(context: Context): AndroidSpeechRecognizer =
            instance ?: synchronized(this) { instance ?: AndroidSpeechRecognizer(context).also { instance = it } }
    }
}
