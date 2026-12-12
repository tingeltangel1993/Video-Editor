package com.tingeltangel.videoeditor.engine.android.cutout

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.tingeltangel.videoeditor.core.motion.Detection
import com.tingeltangel.videoeditor.core.motion.SamGeometry
import com.tingeltangel.videoeditor.core.motion.YoloDecoder
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Die KI-Modelle der Freistellung in ONNX Runtime (auf dem Gerät, offline):
 *
 * - **YOLO11n-seg** (Ultralytics, AGPL-3.0): Objekterkennung, 80 COCO-Klassen – liefert die
 *   Kandidaten und je Bild die Rahmen für die Verfolgung.
 * - **MobileSAM** (Apache-2.0, Encoder TinyViT + SAM-Decoder): Segmentierung des Objekts im
 *   Bildausschnitt aus Rahmen, Punkten und der Maske des vorigen Bilds (zeitliche Fortführung).
 *
 * Alle Modelle in voller Genauigkeit (fp32) – eine int8-Fassung war in der Prüfung sichtbar
 * schlechter (IoU bis 0,54 gegenüber fp32). Ausführung auf der CPU mit XNNPACK (ARM-NEON-optimiert),
 * Rückfall auf die Standard-CPU-Ausführung. Nur auf einem Thread benutzen.
 */
class SegmentationModels private constructor(
    private val env: OrtEnvironment,
    private val yolo: OrtSession,
    private val encoder: OrtSession,
    private val decoder: OrtSession,
    val backend: String,
) : AutoCloseable {
    private val yoloInput: FloatBuffer = direct(3 * YoloDecoder.INPUT * YoloDecoder.INPUT)
    private val samInput: FloatBuffer = direct(3 * SamGeometry.INPUT * SamGeometry.INPUT)
    private val emptyPrior: FloatBuffer = direct(SamGeometry.LOW_RES * SamGeometry.LOW_RES)
    private val priorBuffer: FloatBuffer = direct(SamGeometry.LOW_RES * SamGeometry.LOW_RES)
    private val yoloData = FloatArray(3 * YoloDecoder.INPUT * YoloDecoder.INPUT)
    private val samData = FloatArray(3 * SamGeometry.INPUT * SamGeometry.INPUT)

    /** Laufzeiten des letzten Aufrufs (ms) – Statistik und Protokoll. */
    var lastDetectMs = 0L; private set
    var lastEncodeMs = 0L; private set
    var lastDecodeMs = 0L; private set

    /**
     * Objekte im Bild [rgba] ([w] × [h], Zeilen von oben) erkennen; Rahmen in Bildpunkten von [rgba].
     */
    fun detect(rgba: ByteArray, w: Int, h: Int, minConfidence: Float = 0.35f): List<Detection> {
        val t0 = SystemClock.elapsedRealtime()
        val n = YoloDecoder.INPUT
        val scale = YoloDecoder.letterboxScale(w, h)
        val nw = max(1, (w * scale).roundToInt())
        val nh = max(1, (h * scale).roundToInt())
        val plane = n * n
        yoloInput.clear()
        val grey = 114f / 255f
        val data = yoloData
        java.util.Arrays.fill(data, grey)
        // Nächster Nachbar reicht: das Bild ist bereits auf der GPU linear auf ~640 verkleinert
        for (y in 0 until nh) {
            val sy = (y * h / nh).coerceAtMost(h - 1)
            for (x in 0 until nw) {
                val sx = (x * w / nw).coerceAtMost(w - 1)
                val i = (sy * w + sx) * 4
                val o = y * n + x
                data[o] = (rgba[i].toInt() and 0xff) / 255f
                data[plane + o] = (rgba[i + 1].toInt() and 0xff) / 255f
                data[2 * plane + o] = (rgba[i + 2].toInt() and 0xff) / 255f
            }
        }
        yoloInput.put(data).rewind()
        val out = OnnxTensor.createTensor(env, yoloInput, longArrayOf(1, 3, n.toLong(), n.toLong())).use { input ->
            yolo.run(mapOf(yolo.inputNames.first() to input), setOf(yolo.outputNames.first())).use { result ->
                val t = result[0] as OnnxTensor
                val shape = t.info.shape
                val buf = t.floatBuffer
                val arr = FloatArray(buf.remaining()).also { buf.get(it) }
                arr to shape[2].toInt()
            }
        }
        val dets = YoloDecoder.decode(out.first, out.second, scale, w, h, minConfidence)
        lastDetectMs = SystemClock.elapsedRealtime() - t0
        return dets
    }

    /** Bildeinbettung (MobileSAM-Encoder) – wiederverwendbar für mehrere Abfragen desselben Ausschnitts. */
    class Embedding internal constructor(internal val tensor: OnnxTensor) : AutoCloseable {
        override fun close() = tensor.close()
    }

    /**
     * Ausschnitt [rgba] ([w] × [h], Zeilen von oben, längste Seite ≤ 1024) einbetten. Der Rest des
     * 1024²-Eingangs wird mit der Mittelfarbe aufgefüllt (= 0 nach der Normierung im Modell).
     */
    fun encode(rgba: ByteArray, w: Int, h: Int): Embedding {
        val t0 = SystemClock.elapsedRealtime()
        val n = SamGeometry.INPUT
        val plane = n * n
        val data = samData
        java.util.Arrays.fill(data, 0, plane, 123.675f)
        java.util.Arrays.fill(data, plane, 2 * plane, 116.28f)
        java.util.Arrays.fill(data, 2 * plane, 3 * plane, 103.53f)
        val cw = minOf(w, n)
        val ch = minOf(h, n)
        for (y in 0 until ch) {
            var i = y * w * 4
            var o = y * n
            for (x in 0 until cw) {
                data[o] = (rgba[i].toInt() and 0xff).toFloat()
                data[plane + o] = (rgba[i + 1].toInt() and 0xff).toFloat()
                data[2 * plane + o] = (rgba[i + 2].toInt() and 0xff).toFloat()
                i += 4
                o++
            }
        }
        samInput.clear()
        samInput.put(data).rewind()
        val emb = OnnxTensor.createTensor(env, samInput, longArrayOf(1, 3, n.toLong(), n.toLong())).use { input ->
            encoder.run(mapOf("image" to input)).use { result ->
                val t = result[0] as OnnxTensor
                // Kopie außerhalb des Ergebnisses (das Ergebnis gibt seinen Speicher frei)
                val src = t.floatBuffer
                val copy = direct(src.remaining())
                copy.put(src).rewind()
                OnnxTensor.createTensor(env, copy, t.info.shape)
            }
        }
        lastEncodeMs = SystemClock.elapsedRealtime() - t0
        return Embedding(emb)
    }

    /** Ergebnis des Decoders: Logits [maskW] × [maskH] (Zeilen von oben) und geschätzte Güte. */
    class MaskResult(val logits: FloatArray, val maskW: Int, val maskH: Int, val quality: Float)

    /**
     * Maske für einen eingebetteten Ausschnitt. [points]: x, y abwechselnd in Eingangskoordinaten
     * (1024 = längste Ausschnittseite), [labels]: 1 = Objekt, 0 = Hintergrund, 2/3 = Rahmenecken,
     * −1 = Platzhalter. [prior]: Vorwissen 256 × 256 (Logits) oder null. Ausgabe in [maskW] × [maskH]
     * (gleiches Seitenverhältnis wie der Ausschnitt).
     */
    fun decode(embedding: Embedding, points: FloatArray, labels: FloatArray, prior: FloatArray?, maskW: Int, maskH: Int): MaskResult {
        val t0 = SystemClock.elapsedRealtime()
        val np = labels.size.toLong()
        val priorBuf = if (prior != null) priorBuffer.also { it.clear(); it.put(prior); it.rewind() } else emptyPrior.also { it.rewind() }
        val tensors = listOf(
            OnnxTensor.createTensor(env, FloatBuffer.wrap(points), longArrayOf(1, np, 2)),
            OnnxTensor.createTensor(env, FloatBuffer.wrap(labels), longArrayOf(1, np)),
            OnnxTensor.createTensor(env, priorBuf, longArrayOf(1, 1, SamGeometry.LOW_RES.toLong(), SamGeometry.LOW_RES.toLong())),
            OnnxTensor.createTensor(env, FloatBuffer.wrap(floatArrayOf(if (prior != null) 1f else 0f)), longArrayOf(1)),
            OnnxTensor.createTensor(env, FloatBuffer.wrap(floatArrayOf(maskH.toFloat(), maskW.toFloat())), longArrayOf(2)),
        )
        try {
            val inputs = mapOf(
                "image_embeddings" to embedding.tensor,
                "point_coords" to tensors[0],
                "point_labels" to tensors[1],
                "mask_input" to tensors[2],
                "has_mask_input" to tensors[3],
                "orig_im_size" to tensors[4],
            )
            decoder.run(inputs, setOf("masks", "iou_predictions")).use { result ->
                val m = result.get("masks").get() as OnnxTensor
                val shape = m.info.shape
                val buf = m.floatBuffer
                val logits = FloatArray(buf.remaining()).also { buf.get(it) }
                val q = (result.get("iou_predictions").get() as OnnxTensor).floatBuffer.get(0)
                lastDecodeMs = SystemClock.elapsedRealtime() - t0
                return MaskResult(logits, shape[3].toInt(), shape[2].toInt(), q)
            }
        } finally {
            tensors.forEach { it.close() }
        }
    }

    override fun close() {
        runCatching { yolo.close() }
        runCatching { encoder.close() }
        runCatching { decoder.close() }
    }

    companion object {
        private const val TAG = "Freistellung"
        const val ASSET_DIR = "cutout"
        val FILES = listOf("yolo11n-seg.onnx", "sam_encoder.onnx", "sam_decoder.onnx")

        /** Sind die Modelle in der App enthalten? (schnell, ohne Laden) */
        fun bundled(context: Context): Boolean =
            runCatching { context.assets.list(ASSET_DIR)?.toSet()?.containsAll(FILES) == true }.getOrDefault(false)

        /**
         * Modelle laden: beim ersten Mal aus der App in den App-Speicher kopieren (ONNX Runtime liest
         * sie dann direkt aus der Datei, ohne alles im Java-Speicher zu halten).
         */
        fun load(context: Context): SegmentationModels {
            val dir = File(context.filesDir, "cutout-models").apply { mkdirs() }
            val files = FILES.map { name -> copyAsset(context, name, File(dir, name)) }
            val env = OrtEnvironment.getEnvironment()
            val threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)
            fun options(xnnpack: Boolean) = OrtSession.SessionOptions().apply {
                setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
                if (xnnpack) {
                    // XNNPACK verteilt selbst auf Threads; ONNX Runtime selbst dann einfädig
                    addXnnpack(mapOf("intra_op_num_threads" to threads.toString()))
                    setIntraOpNumThreads(1)
                } else {
                    setIntraOpNumThreads(threads)
                }
            }
            fun open(xnnpack: Boolean): Triple<OrtSession, OrtSession, OrtSession> {
                val o = options(xnnpack)
                return Triple(env.createSession(files[0].path, o), env.createSession(files[1].path, o), env.createSession(files[2].path, o))
            }
            val t0 = SystemClock.elapsedRealtime()
            val (sessions, backend) = try {
                open(true) to "CPU (XNNPACK, $threads Threads)"
            } catch (t: Throwable) {
                Log.w(TAG, "XNNPACK nicht verfügbar, Standard-CPU", t)
                open(false) to "CPU ($threads Threads)"
            }
            Log.i(TAG, "Modelle geladen in ${SystemClock.elapsedRealtime() - t0} ms: $backend")
            return SegmentationModels(env, sessions.first, sessions.second, sessions.third, backend)
        }

        /** Erwartete Dateigrößen (wie tools/fetch_ai_models.sh, dort zusätzlich SHA-256 geprüft). */
        private val SIZES = mapOf(
            "yolo11n-seg.onnx" to 11_763_599L,
            "sam_encoder.onnx" to 28_017_293L,
            "sam_decoder.onnx" to 16_501_736L,
        )

        private fun copyAsset(context: Context, name: String, target: File): File {
            val size = SIZES.getValue(name)
            if (target.isFile && target.length() == size) return target
            val tmp = File(target.parentFile, "$name.tmp")
            // Als Datenstrom lesen: funktioniert auch, wenn die Datei in der APK komprimiert liegt
            context.assets.open("$ASSET_DIR/$name").use { input -> tmp.outputStream().use { input.copyTo(it, 1 shl 16) } }
            check(tmp.length() == size) { "Modell $name unvollständig (${tmp.length()} statt $size Byte)" }
            if (!tmp.renameTo(target)) error("Modell $name nicht speicherbar")
            return target
        }

        private fun direct(floats: Int): FloatBuffer =
            ByteBuffer.allocateDirect(floats * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
    }
}
