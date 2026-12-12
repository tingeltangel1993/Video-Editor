package com.tingeltangel.videoeditor.engine.android.video

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.ExifInterface
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.opengl.GLES11Ext
import android.opengl.GLES30
import android.opengl.GLUtils
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import android.view.Surface
import com.tingeltangel.videoeditor.core.model.MediaAsset
import kotlin.math.abs
import kotlin.math.max

/**
 * Bildquelle einer Ebene. Liefert für eine Quellzeit eine Textur (2D oder OES) mit Größe;
 * alle Aufrufe auf dem GL-Thread.
 */
interface FrameSource {
    val width: Int
    val height: Int

    /** true = OES-Textur (Video über SurfaceTexture), sonst 2D (Bitmap, Zeile 0 oben). */
    val isExternal: Boolean
    val texture: Int

    /** Transformationsmatrix der SurfaceTexture (nur [isExternal]). */
    val texMatrix: FloatArray

    /**
     * Bild für [sourceUs] bereitstellen. [budgetMs] begrenzt die Dekodierzeit (Wiedergabe: kurz,
     * Standbild: genau). Liefert false, wenn (noch) kein Bild vorhanden ist.
     */
    fun prepare(sourceUs: Long, budgetMs: Long): Boolean

    /** Quellzeit des Bilds in [texture] (µs), [Long.MIN_VALUE] = unbekannt (dann gilt die angefragte Zeit). */
    val frameUs: Long get() = Long.MIN_VALUE

    fun release()
}

private fun Context.openUri(uri: String): Uri = Uri.parse(uri)

/** Standbild: einmal dekodiert (höchstens 2048 px, EXIF-Drehung angewendet) und hochgeladen. */
class BitmapFrameSource(context: Context, asset: MediaAsset) : FrameSource {
    override val width: Int
    override val height: Int
    override val isExternal = false
    override val texture: Int
    override val texMatrix = FloatArray(16)

    init {
        val bitmap = decode(context, asset.uri) ?: throw GlException("Bild nicht lesbar: ${asset.name}")
        width = bitmap.width
        height = bitmap.height
        texture = Gl.createTexture()
        GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bitmap, 0)
        Gl.check("Bild hochladen")
        bitmap.recycle()
    }

    override fun prepare(sourceUs: Long, budgetMs: Long) = true

    override fun release() = Gl.deleteTexture(texture)

    companion object {
        const val MAX_SIZE = 2048

        fun decode(context: Context, uri: String): Bitmap? {
            val resolver = context.contentResolver
            val u = context.openUri(uri)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0) return null
            var sample = 1
            while (max(bounds.outWidth, bounds.outHeight) / sample > MAX_SIZE) sample *= 2
            val bitmap = resolver.openInputStream(u)?.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = Bitmap.Config.ARGB_8888 })
            } ?: return null
            val orientation = runCatching {
                resolver.openInputStream(u)?.use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) }
            }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL
            val degrees = when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
            if (degrees == 0f) return bitmap
            val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, Matrix().apply { postRotate(degrees) }, true)
            if (rotated !== bitmap) bitmap.recycle()
            return rotated
        }
    }
}

/**
 * Video über MediaCodec direkt in eine OES-Textur (SurfaceTexture) – ohne Umweg über die CPU.
 * Fortlaufendes Dekodieren während der Wiedergabe, Springen über das vorherige Schlüsselbild
 * und bildgenaues Vordekodieren bis zur Zielzeit.
 */
class DecoderFrameSource(context: Context, asset: MediaAsset, private val callbacks: Handler) : FrameSource {
    private val extractor = MediaExtractor()
    private lateinit var codec: MediaCodec
    private lateinit var surfaceTexture: SurfaceTexture
    private lateinit var surface: Surface
    override val texture: Int = Gl.createOesTexture()
    override val isExternal = true
    override val texMatrix = FloatArray(16)
    override var width: Int = 1
        private set
    override var height: Int = 1
        private set
    private var frameDurationUs: Long = 33_333

    private val lock = Object()
    private var frameAvailable = false
    private var hasFrame = false
    private var currentPts = Long.MIN_VALUE
    override val frameUs: Long get() = currentPts
    /** Ausgegebenes Bild, dessen Ankunft in der Textur noch nicht gemeldet war. */
    private var pendingPts = Long.MIN_VALUE
    private var pendingSince = 0L
    private var inputDone = false
    private var outputDone = false
    private val info = MediaCodec.BufferInfo()

    init {
        try {
            extractor.setDataSource(context, Uri.parse(asset.uri), null)
            val track = (0 until extractor.trackCount).firstOrNull { extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true }
                ?: throw GlException("Keine Videospur in ${asset.name}")
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            val rotation = if (format.containsKey(MediaFormat.KEY_ROTATION)) format.getInteger(MediaFormat.KEY_ROTATION) else 0
            val w = format.getInteger(MediaFormat.KEY_WIDTH)
            val h = format.getInteger(MediaFormat.KEY_HEIGHT)
            if (rotation % 180 != 0) {
                width = h
                height = w
            } else {
                width = w
                height = h
            }
            val fps = if (format.containsKey(MediaFormat.KEY_FRAME_RATE)) runCatching { format.getInteger(MediaFormat.KEY_FRAME_RATE) }.getOrNull() ?: 30 else 30
            frameDurationUs = 1_000_000L / fps.coerceIn(1, 240)
            logSource("Dekoder für ${asset.name}: ${w}×$h, Drehung $rotation°, $fps fps")
            surfaceTexture = SurfaceTexture(texture)
            surfaceTexture.setDefaultBufferSize(w, h)
            surfaceTexture.setOnFrameAvailableListener({
                synchronized(lock) {
                    frameAvailable = true
                    lock.notifyAll()
                }
            }, callbacks)
            surface = Surface(surfaceTexture)
            codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
            codec.configure(format, surface, null, 0)
            codec.start()
        } catch (t: Throwable) {
            if (::codec.isInitialized) runCatching { codec.release() }
            if (::surface.isInitialized) surface.release()
            if (::surfaceTexture.isInitialized) surfaceTexture.release()
            extractor.release()
            Gl.deleteTexture(texture)
            throw t
        }
    }

    override fun prepare(sourceUs: Long, budgetMs: Long): Boolean {
        val half = frameDurationUs / 2
        // Bild, dessen Ankunft beim letzten Mal nicht rechtzeitig gemeldet wurde (ausgelastetes Gerät):
        // nicht verwerfen, sondern jetzt übernehmen – sonst ginge es verloren und der Dekoder liefe am
        // Ziel vorbei bis zum nächsten Bild bzw. müsste erneut ab dem Schlüsselbild dekodieren
        // Liegt das neue Ziel hinter dem ausstehenden Bild oder weit davor, wird ohnehin gesprungen
        if (pendingPts != Long.MIN_VALUE && (sourceUs <= pendingPts - half || sourceUs > pendingPts + SEEK_AHEAD_US)) {
            pendingPts = Long.MIN_VALUE
        }
        if (pendingPts != Long.MIN_VALUE) {
            when {
                latchFrame(pendingPts, budgetMs) -> pendingPts = Long.MIN_VALUE
                // Kommt es gar nicht mehr (Ausnahmefall), nach großzügiger Frist als verloren werten
                SystemClock.elapsedRealtime() - pendingSince > PENDING_GIVE_UP_MS -> pendingPts = Long.MIN_VALUE
                // Solange es aussteht, nicht weiterdekodieren: sonst liefe der Dekoder am Ziel vorbei
                // und müsste ab dem Schlüsselbild neu beginnen
                else -> return hasFrame
            }
        }
        // Gezeigt wird immer das erste Bild mit pts ≥ sourceUs − ½ Bild – beim Springen wie beim
        // fortlaufenden Dekodieren (Wiedergabe, Export). Das aktuelle Bild ist es also genau dann,
        // wenn sourceUs in (pts − ½, pts + ½] liegt.
        if (hasFrame && sourceUs > currentPts - half && sourceUs <= currentPts + half) return true
        if (!hasFrame || sourceUs <= currentPts - half || sourceUs > currentPts + SEEK_AHEAD_US) {
            seek(sourceUs)
        } else if (sourceUs > currentPts + LAG_FRAMES * frameDurationUs && syncBefore(sourceUs) > currentPts + frameDurationUs) {
            // Zurückgefallen (schnelles Tempo, z. B. 400 %): liegt vor dem Ziel ein Schlüsselbild, ist
            // Springen dorthin billiger als alle Bilder dazwischen zu dekodieren
            seek(sourceUs)
        }
        val deadline = SystemClock.elapsedRealtime() + budgetMs
        while (SystemClock.elapsedRealtime() < deadline) {
            feedInput()
            val index = codec.dequeueOutputBuffer(info, 4_000)
            if (index < 0) {
                if (outputDone) break
                continue
            }
            val end = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
            val pts = info.presentationTimeUs
            if (end && info.size == 0) {
                codec.releaseOutputBuffer(index, false)
                outputDone = true
                break
            }
            if (pts + half < sourceUs && !end) {
                codec.releaseOutputBuffer(index, false) // vor der Zielzeit: verwerfen
                continue
            }
            synchronized(lock) { frameAvailable = false }
            codec.releaseOutputBuffer(index, true)
            if (!latchFrame(pts, FRAME_WAIT_MS)) {
                pendingPts = pts
                pendingSince = SystemClock.elapsedRealtime()
            }
            if (end) outputDone = true
            return hasFrame
        }
        return hasFrame
    }

    /** Zustand für Protokolle: gezeigtes Bild, Ende der Eingabe/Ausgabe. */
    fun debugPosition(): String = "pts $currentPts${if (pendingPts != Long.MIN_VALUE) " (ausstehend $pendingPts)" else ""}, Bild ${if (hasFrame) "da" else "fehlt"}, Eingabe ${if (inputDone) "zu Ende" else "läuft"}, Ausgabe ${if (outputDone) "zu Ende" else "läuft"}"

    /** Liegt das gezeigte Bild an [sourceUs] (± ½ Bild) oder ist das Dateiende erreicht? */
    fun isAt(sourceUs: Long): Boolean {
        val half = frameDurationUs / 2
        return hasFrame && ((sourceUs >= currentPts - half - 1 && sourceUs <= currentPts + half + 1) || (outputDone && sourceUs >= currentPts))
    }

    private fun feedInput() {
        if (inputDone) return
        while (true) {
            val index = codec.dequeueInputBuffer(0)
            if (index < 0) return
            val buffer = codec.getInputBuffer(index) ?: return
            val size = extractor.readSampleData(buffer, 0)
            if (size < 0) {
                codec.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                inputDone = true
                return
            }
            codec.queueInputBuffer(index, 0, size, extractor.sampleTime, 0)
            extractor.advance()
        }
    }

    /** Zweiter Leser nur für die Lage der Schlüsselbilder (stört die laufende Dekodierung nicht). */
    private var index: MediaExtractor? = null
    private val indexSource = asset.uri
    private val appContext = context.applicationContext

    /** Zeit des letzten Schlüsselbilds bei oder vor [sourceUs] (Long.MIN_VALUE, wenn unbekannt). */
    private fun syncBefore(sourceUs: Long): Long {
        val ex = index ?: runCatching {
            MediaExtractor().apply {
                setDataSource(appContext, Uri.parse(indexSource), null)
                val track = (0 until trackCount).first { getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true }
                selectTrack(track)
            }
        }.getOrNull()?.also { index = it } ?: return Long.MIN_VALUE
        ex.seekTo(max(0L, sourceUs), MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        return ex.sampleTime
    }

    /**
     * Wartet höchstens [timeoutMs], bis das ausgegebene Bild [pts] in der Textur liegt, und übernimmt es.
     * Maßgeblich ist der Zeitstempel der SurfaceTexture (MediaCodec setzt ihn auf die pts des Bildes),
     * nicht nur die Ankunftsmeldung: Unter Last können Meldungen verspätet oder gebündelt eintreffen,
     * und ein früheres Bild darf nicht für das gesuchte gehalten werden. Liefert die Textur keinen
     * Zeitstempel (0), gilt wie bisher die Meldung.
     */
    private fun latchFrame(pts: Long, timeoutMs: Long): Boolean {
        val until = SystemClock.elapsedRealtime() + timeoutMs
        while (true) {
            val signalled = awaitFrame(minOf(20L, max(1L, until - SystemClock.elapsedRealtime())))
            surfaceTexture.updateTexImage()
            val stamp = surfaceTexture.timestamp / 1_000
            val arrived = if (stamp > 0) abs(stamp - pts) <= 1_000 else signalled
            if (arrived) {
                surfaceTexture.getTransformMatrix(texMatrix)
                hasFrame = true
                currentPts = pts
                return true
            }
            if (SystemClock.elapsedRealtime() >= until) {
                // Was jetzt in der Textur liegt, ist ein früheres Bild – so auch vermerken
                if (stamp > 0 && stamp < pts) {
                    surfaceTexture.getTransformMatrix(texMatrix)
                    hasFrame = true
                    currentPts = stamp
                }
                return false
            }
        }
    }

    private fun seek(sourceUs: Long) {
        pendingPts = Long.MIN_VALUE
        extractor.seekTo(max(0L, sourceUs), MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        codec.flush()
        inputDone = false
        outputDone = false
        currentPts = Long.MIN_VALUE
    }

    private fun awaitFrame(timeoutMs: Long): Boolean {
        val until = SystemClock.elapsedRealtime() + timeoutMs
        synchronized(lock) {
            while (!frameAvailable) {
                val left = until - SystemClock.elapsedRealtime()
                if (left <= 0) return false
                lock.wait(left)
            }
            frameAvailable = false
        }
        return true
    }

    override fun release() {
        runCatching { codec.stop() }
        runCatching { codec.release() }
        runCatching { extractor.release() }
        runCatching { index?.release() }
        surface.release()
        surfaceTexture.release()
        Gl.deleteTexture(texture)
    }

    companion object {
        /** So lange wird auf die Ankunft eines ausgegebenen Bilds in der Textur gewartet. */
        const val FRAME_WAIT_MS = 200L

        /** Ein ausgegebenes Bild gilt erst nach so langer Wartezeit als verloren. */
        const val PENDING_GIVE_UP_MS = 3_000L

        /** Weiter voraus als 1,5 s: springen statt durchdekodieren. */
        const val SEEK_AHEAD_US = 1_500_000L

        /** Ab so vielen Bildern Rückstand prüfen, ob ein Schlüsselbild näher am Ziel liegt. */
        const val LAG_FRAMES = 6
    }
}

/**
 * Ersatz, falls kein Hardware-Dekoder die Datei an eine Fläche ausgeben kann: Einzelbilder über
 * MediaMetadataRetriever (langsamer, für Standbilder genau).
 */
class RetrieverFrameSource(context: Context, asset: MediaAsset) : FrameSource {
    private val retriever = MediaMetadataRetriever().apply { setDataSource(context, Uri.parse(asset.uri)) }
    override val isExternal = false
    override val texture: Int = Gl.createTexture()
    override val texMatrix = FloatArray(16)
    override var width: Int = 1
        private set
    override var height: Int = 1
        private set
    private var currentUs = Long.MIN_VALUE

    override fun prepare(sourceUs: Long, budgetMs: Long): Boolean {
        if (currentUs != Long.MIN_VALUE && abs(sourceUs - currentUs) < 20_000) return true
        val bitmap = retriever.getScaledFrameAtTime(sourceUs, MediaMetadataRetriever.OPTION_CLOSEST, 1280, 1280) ?: return currentUs != Long.MIN_VALUE
        width = bitmap.width
        height = bitmap.height
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texture)
        GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bitmap, 0)
        bitmap.recycle()
        currentUs = sourceUs
        return true
    }

    override fun release() {
        runCatching { retriever.release() }
        Gl.deleteTexture(texture)
    }
}

/** Eigener Thread für die Rückmeldung „neues Bild“ der SurfaceTexture (der GL-Thread wartet darauf). */
object FrameCallbacks {
    private val thread = HandlerThread("VideoFrames").apply { start() }
    val handler = Handler(thread.looper)
}

internal fun logSource(message: String) = Log.i("VideoPreview", message)

@Suppress("unused")
private val keepImport = GLES11Ext.GL_TEXTURE_EXTERNAL_OES
