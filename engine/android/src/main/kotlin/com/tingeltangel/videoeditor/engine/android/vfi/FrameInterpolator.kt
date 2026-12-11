package com.tingeltangel.videoeditor.engine.android.vfi

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.util.Log
import com.tingeltangel.videoeditor.engine.api.video.FrameDifference
import com.tingeltangel.videoeditor.engine.api.video.InterpolationStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.nio.ByteBuffer

/**
 * KI-Bildinterpolation mit **RIFE v4.6** (Real-Time Intermediate Flow Estimation, neuronales Netz,
 * das den optischen Fluss zwischen zwei Bildern schätzt und das Zwischenbild daraus synthetisiert),
 * ausgeführt mit **ncnn**: auf der GPU über Vulkan (z. B. Adreno 740 im S23 Ultra), sonst auf den
 * großen CPU-Kernen. Die NPU wird nicht genutzt (ncnn hat keinen NPU-Zugang).
 *
 * Eine Instanz für die ganze App; Aufrufe werden serialisiert (Vorschau, Hintergrund, Export).
 * Das Modell (flownet.param/.bin, 10,6 MB) liegt in den Assets und wird einmalig in den
 * App-Speicher entpackt.
 */
class FrameInterpolator private constructor(private val context: Context) {
    private var handle = 0L
    private var loadTried = false
    private val _status = MutableStateFlow(InterpolationStatus())
    val status: StateFlow<InterpolationStatus> = _status.asStateFlow()
    private var totalMs = 0.0

    /** Lädt Bibliothek und Modell beim ersten Aufruf. false, wenn nicht verfügbar (Grund in [status]). */
    @Synchronized
    fun ensureLoaded(): Boolean {
        if (handle != 0L) return true
        if (loadTried) return false
        loadTried = true
        val problem = runCatching { load() }.getOrElse { "Interpolation nicht ladbar: ${it.message}" }
        if (problem != null) {
            Log.e(TAG, problem)
            _status.update { it.copy(available = false, problem = problem) }
        }
        return handle != 0L
    }

    private fun load(): String? {
        val abi = Build.SUPPORTED_ABIS.firstOrNull().orEmpty()
        if (abi != "arm64-v8a" && abi != "x86_64") return "Die Interpolation ist nur für 64-Bit-Geräte gebaut (dieses Gerät: $abi)"
        try {
            System.loadLibrary("vevfi")
        } catch (t: Throwable) {
            return "Bibliothek libvevfi.so nicht ladbar: ${t.message}"
        }
        val dir = extractModel() ?: return "Das Modell konnte nicht entpackt werden"
        val info = arrayOfNulls<String>(1)
        val started = SystemClock.elapsedRealtime()
        // GPU (Vulkan) bevorzugen; Software-Vulkan (Emulator) zählt nicht als GPU
        handle = RifeNative.nativeCreate(dir.absolutePath, preferGpu, 0, info)
        if (handle == 0L) return "Das Modell RIFE v4.6 konnte nicht geladen werden"
        val backend = info[0].orEmpty()
        Log.i(TAG, "RIFE v4.6 bereit in ${SystemClock.elapsedRealtime() - started} ms: $backend")
        _status.update { it.copy(available = true, backend = backend, problem = null) }
        return null
    }

    private fun extractModel(): File? {
        val dir = File(context.filesDir, "models/$MODEL")
        dir.mkdirs()
        for (name in listOf("flownet.param", "flownet.bin")) {
            val target = File(dir, name)
            val size = runCatching { context.assets.openFd("$MODEL/$name").use { it.length } }.getOrNull()
            if (target.exists() && (size == null || target.length() == size)) continue
            val tmp = File(dir, "$name.tmp")
            context.assets.open("$MODEL/$name").use { input -> tmp.outputStream().use { input.copyTo(it, 1 shl 16) } }
            if (!tmp.renameTo(target)) return null
        }
        return dir
    }

    /** Läuft die Berechnung auf der GPU? */
    val usesGpu: Boolean
        @Synchronized get() = handle != 0L && RifeNative.nativeUsesGpu(handle)

    /**
     * Größte Kantenlänge, mit der gerechnet wird: Export auf der GPU bis 1920, auf der CPU bis
     * 1280 (Speicher: ~1,3 GB bei 1080p auf der CPU gemessen); Vorschau 960 (GPU) bzw. 640 (CPU).
     */
    fun maxEdge(export: Boolean): Int = when {
        export && usesGpu -> 1920
        export -> 1280
        usesGpu -> 960
        else -> 640
    }

    /**
     * Zwischenbild zur Zeit [t] zwischen [a] und [b] (RGBA, [w]×[h], unten beginnend wie von der
     * GPU gelesen) nach [out] – dort oben beginnend (Textur-Ausrichtung). false bei Fehler.
     */
    @Synchronized
    fun interpolate(a: ByteBuffer, b: ByteBuffer, w: Int, h: Int, t: Float, out: ByteBuffer): Boolean {
        if (handle == 0L) return false
        val started = SystemClock.elapsedRealtimeNanos()
        val result = RifeNative.nativeInterpolate(handle, a, b, w, h, t, out, true)
        if (result != 0) {
            Log.e(TAG, "Interpolation fehlgeschlagen ($result) bei ${w}×$h")
            return false
        }
        val ms = (SystemClock.elapsedRealtimeNanos() - started) / 1e6
        totalMs += ms
        _status.update { val n = it.framesComputed + 1; it.copy(framesComputed = n, averageMs = (totalMs / n).toFloat()) }
        return true
    }

    fun compare(a: ByteBuffer, b: ByteBuffer, w: Int, h: Int): FrameDifference? {
        val values = FloatArray(2)
        return if (RifeNative.nativeCompare(a, b, w, h, values)) FrameDifference(values[0], values[1]) else null
    }

    fun flipCopy(src: ByteBuffer, dst: ByteBuffer, w: Int, h: Int) = RifeNative.nativeFlipCopy(src, dst, w, h)

    fun countSceneCut() = _status.update { it.copy(sceneCutFallbacks = it.sceneCutFallbacks + 1) }

    fun countFallback() = _status.update { it.copy(sourceFallbacks = it.sourceFallbacks + 1) }

    internal fun publishPreviewProgress(progress: Map<String, Float>) = _status.update { it.copy(previewProgress = progress) }

    companion object {
        private const val TAG = "Interpolation"
        const val MODEL = "rife-v4.6"

        /** Für Tests: GPU verbieten (z. B. Vergleich CPU/GPU). Nur vor dem ersten Laden wirksam. */
        @Volatile var preferGpu = true

        @Volatile private var instance: FrameInterpolator? = null

        fun shared(context: Context): FrameInterpolator =
            instance ?: synchronized(this) { instance ?: FrameInterpolator(context.applicationContext).also { instance = it } }
    }
}
