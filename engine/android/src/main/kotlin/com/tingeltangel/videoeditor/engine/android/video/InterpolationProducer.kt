package com.tingeltangel.videoeditor.engine.android.video

import android.content.Context
import android.util.Log
import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.engine.android.vfi.FrameInterpolator
import com.tingeltangel.videoeditor.engine.android.vfi.SourceTimestamps
import com.tingeltangel.videoeditor.engine.api.video.FrameChoice
import com.tingeltangel.videoeditor.engine.api.video.InterpolationTiming
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Erzeugt Ausgabebilder eines Videos für beliebige Quellzeiten: Quellbilder unverändert, dazwischen
 * KI-Zwischenbilder (RIFE). Dekodiert über denselben Weg wie die Vorschau ([DecoderFrameSource],
 * GPU-Farbumrechnung) und liest die beiden umgebenden Quellbilder in der Rechengröße aus; beim
 * fortlaufenden Abspielen/Export wird jedes Quellbild nur einmal dekodiert und ausgelesen.
 * Nur auf einem GL-Thread mit aktuellem Kontext benutzen.
 */
class InterpolationProducer(
    context: Context,
    val asset: MediaAsset,
    private val compositor: VideoCompositor,
    private val interpolator: FrameInterpolator,
    /** Bereits geöffneter Dekoder (Vorschau teilt ihn), sonst ein eigener. */
    decoder: DecoderFrameSource? = null,
) {
    private val ownsDecoder = decoder == null
    val decoder: DecoderFrameSource = decoder ?: DecoderFrameSource(context, asset, FrameCallbacks.handler)
    val pts: LongArray = SourceTimestamps.of(context, asset.uri)

    private var bufW = 0
    private var bufH = 0
    /** Zwei Plätze für das umgebende Quellbild-Paar (Index −1 = leer). */
    private val slots = arrayOfNulls<ByteBuffer>(2)
    private val slotIndex = intArrayOf(-1, -1)
    private var cutPair = -1L
    private var renders = 0

    /** Rechengröße für eine größte Kante [maxEdge] (gerade Maße, Seitenverhältnis wie die Quelle). */
    fun size(maxEdge: Int): Pair<Int, Int> {
        val w = decoder.width
        val h = decoder.height
        val f = minOf(1f, maxEdge / max(w, h).toFloat())
        val pw = max(2, ((w * f) / 2f).roundToInt() * 2)
        val ph = max(2, ((h * f) / 2f).roundToInt() * 2)
        return pw to ph
    }

    /**
     * Bild für [choice] in [w]×[h] nach [out] (RGBA, oben beginnend). Liefert die Art des Bilds:
     * Quellbild, Zwischenbild, oder bei Szenenwechsel/Fehler das nächste Quellbild; null, wenn die
     * Quelle nicht lesbar war.
     */
    fun render(choice: FrameChoice, w: Int, h: Int, out: ByteBuffer): Rendered? {
        if (pts.isEmpty()) return null
        ensureBuffers(w, h)
        return when (choice) {
            is FrameChoice.Original -> {
                val buf = frame(choice.index, keep = -1) ?: return null
                interpolator.flipCopy(buf, out, w, h)
                Rendered.ORIGINAL
            }
            is FrameChoice.Between -> {
                val a = frame(choice.first, keep = choice.second) ?: return null
                val b = frame(choice.second, keep = choice.first) ?: return null
                val pairKey = choice.first.toLong() shl 32 or choice.second.toLong()
                val difference = if (pairKey == cutPair) null else interpolator.compare(a, b, w, h)
                val cut = pairKey == cutPair || difference?.let { InterpolationTiming.isSceneCut(it) } == true
                if (renders++ < LOGGED_RENDERS) {
                    Log.i("Interpolation", "${asset.name} ${w}×$h: $choice, Quellen ${pts[choice.first]}/${pts[choice.second]} µs, Unterschied $difference, Schnitt $cut")
                }
                if (cut) {
                    if (cutPair != pairKey) interpolator.countSceneCut()
                    cutPair = pairKey
                    // Keine Bewegung zwischen zwei Szenen: zeitlich nächstes Quellbild statt Mischbild
                    interpolator.flipCopy(if (choice.t < 0.5f) a else b, out, w, h)
                    Rendered.SCENE_CUT
                } else if (interpolator.interpolate(a, b, w, h, choice.t, out)) {
                    Rendered.INTERPOLATED
                } else {
                    interpolator.flipCopy(if (choice.t < 0.5f) a else b, out, w, h)
                    Rendered.FAILED
                }
            }
        }
    }

    /**
     * Quellbild [index] in der Rechengröße (unten beginnend), aus einem Platz oder neu dekodiert;
     * der Platz mit [keep] (anderes Bild des Paars) wird dabei nicht überschrieben.
     */
    private fun frame(index: Int, keep: Int): ByteBuffer? {
        for (s in 0..1) if (slotIndex[s] == index) return slots[s]
        val s = when {
            slotIndex[0] == -1 -> 0
            slotIndex[1] == -1 -> 1
            slotIndex[0] == keep -> 1
            slotIndex[1] == keep -> 0
            // Fortlaufend vorwärts: das ältere Bild ersetzen
            else -> if (slotIndex[0] < slotIndex[1]) 0 else 1
        }
        slotIndex[s] = -1
        if (!decode(pts[index])) return null
        compositor.readFrame(decoder, bufW, bufH, slots[s]!!)
        slotIndex[s] = index
        return slots[s]
    }

    private fun decode(ptsUs: Long): Boolean {
        repeat(DECODE_ATTEMPTS) { attempt ->
            val ready = decoder.prepare(ptsUs, TimelineRenderer.EXACT_BUDGET_MS)
            if (decoder.isAt(ptsUs)) return true
            Log.w("Interpolation", "Quellbild $ptsUs µs, Versuch ${attempt + 1}: Dekoder bei ${decoder.debugPosition()} (bereit $ready)")
        }
        Log.w("Interpolation", "Quellbild bei $ptsUs µs nicht dekodierbar (${asset.name})")
        return false
    }

    private fun ensureBuffers(w: Int, h: Int) {
        if (w == bufW && h == bufH && slots[0] != null) return
        bufW = w
        bufH = h
        for (s in 0..1) {
            slots[s] = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder())
            slotIndex[s] = -1
        }
        cutPair = -1
    }

    fun release() {
        if (ownsDecoder) decoder.release()
        slots.fill(null)
        slotIndex.fill(-1)
    }

    enum class Rendered { ORIGINAL, INTERPOLATED, SCENE_CUT, FAILED }

    private companion object {
        const val DECODE_ATTEMPTS = 8

        /** Die ersten Zwischenbilder jeder Quelle protokollieren (Fehlersuche). */
        const val LOGGED_RENDERS = 4
    }
}
