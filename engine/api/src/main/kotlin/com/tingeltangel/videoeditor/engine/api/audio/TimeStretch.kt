package com.tingeltangel.videoeditor.engine.api.audio

import com.tingeltangel.videoeditor.core.model.Clip
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sqrt

/**
 * Schlüssel der Tonquelle eines Clips: normales Tempo = die Aufbereitung des Mediums selbst
 * ([Clip.assetId]), sonst eine eigene, einmal berechnete Fassung mit Tempo und Tonhöhen-Modus.
 * Das Tempo wird auf Tausendstel gerundet – dieselbe Rundung für die Umrechnung der Zeiten.
 */
object AudioSourceKey {
    fun speedMilli(clip: Clip): Int = (clip.speed * 1000f).roundToInt().coerceIn(100, 10_000)

    fun isStretched(clip: Clip): Boolean = speedMilli(clip) != 1000

    fun of(clip: Clip): String = if (!isStretched(clip)) clip.assetId else variant(clip.assetId, speedMilli(clip), clip.preservePitch)

    fun variant(assetId: String, speedMilli: Int, preservePitch: Boolean) = "$assetId@$speedMilli${if (preservePitch) "p" else "v"}"

    /** Tempo, mit dem die Fassung berechnet ist. */
    fun speed(clip: Clip): Double = speedMilli(clip) / 1000.0
}

/**
 * Tempoänderung von Stereo-PCM, offline und deterministisch (einmal je Medium, Tempo und Modus):
 *
 * - **Tonhöhe erhalten** ([wsola]): WSOLA (Waveform Similarity Overlap-Add). Die Ausgabe wird aus
 *   Hann-gefensterten Stücken (2048 Frames, 50 % Überlappung) zusammengesetzt; jedes Stück stammt
 *   von der Sollposition Ausgabezeit × Tempo, um höchstens ±10 ms so verschoben, dass es am
 *   besten an die natürliche Fortsetzung des vorigen Stücks anschließt (normierte
 *   Kreuzkorrelation, grob/fein). So bleiben Tonhöhe und Klangfarbe, der Ton läuft schneller bzw.
 *   langsamer – ohne Drift. Kurze Einschwingvorgänge (Klicks, Konsonanten) können dabei um bis zu
 *   eine Stücklänge (≈ 43 ms) verwischen bzw. früher einsetzen – typisch für WSOLA.
 * - **Tonhöhe ändert sich mit** ([varispeed]): Abtastratenwandlung um den Faktor Tempo
 *   (Sinc-Interpolation mit Anti-Aliasing) – wie ein schneller laufendes Band.
 *
 * Ausgabe: round(Eingabeframes / Tempo) Frames; Frame n der Ausgabe gehört zur Quellzeit n · Tempo.
 */
object TimeStretch {
    const val HOP = 1024
    const val WINDOW = HOP * 2
    const val TOLERANCE = 480

    fun outputFrames(inputFrames: Long, speed: Double): Long = (inputFrames / speed).roundToLong()

    /**
     * Rechnet [source] mit [speed] um und gibt die Ausgabe stückweise an [emit] (verschachtelt
     * L/R, Frames). [progress] bekommt 0…1, [cancelled] bricht ab (Ergebnis false).
     */
    fun process(
        source: PcmSource,
        speed: Double,
        preservePitch: Boolean,
        sampleRate: Int,
        emit: (FloatArray, Int) -> Unit,
        progress: (Float) -> Unit = {},
        cancelled: () -> Boolean = { false },
    ): Boolean = if (preservePitch) wsola(source, speed, emit, progress, cancelled) else varispeed(source, speed, sampleRate, emit, progress, cancelled)

    fun wsola(source: PcmSource, speed: Double, emit: (FloatArray, Int) -> Unit, progress: (Float) -> Unit = {}, cancelled: () -> Boolean = { false }): Boolean {
        val total = outputFrames(source.frames, speed)
        if (total <= 0) return true
        val window = FloatArray(WINDOW) { (0.5 - 0.5 * cos(2.0 * PI * it / WINDOW)).toFloat() }
        val grain = FloatArray(WINDOW * 2)
        val search = FloatArray((WINDOW + 2 * TOLERANCE) * 2)
        val target = FloatArray(WINDOW * 2)
        val searchMono = FloatArray(WINDOW + 2 * TOLERANCE)
        val targetMono = FloatArray(WINDOW)
        // Ausgabepuffer: Überlappung des vorigen Stücks (HOP Frames) + aktuelles Stück
        val acc = FloatArray(WINDOW * 2)
        val out = FloatArray(HOP * 2)
        var emitted = 0L
        var previous = 0L // Quellposition des vorigen Stücks
        var k = 0L
        while (emitted < total) {
            if (cancelled()) return false
            val nominal = (k * HOP * speed).roundToLong()
            val position = if (k == 0L) 0L else {
                // Natürliche Fortsetzung des vorigen Stücks
                source.read(previous + HOP, target, 0, WINDOW)
                val from = nominal - TOLERANCE
                source.read(from, search, 0, WINDOW + 2 * TOLERANCE)
                for (i in 0 until WINDOW) targetMono[i] = target[i * 2] + target[i * 2 + 1]
                for (i in searchMono.indices) searchMono[i] = search[i * 2] + search[i * 2 + 1]
                val best = bestOffset(searchMono, targetMono)
                max(0L, from + best)
            }
            source.read(position, grain, 0, WINDOW)
            // Stück gefenstert addieren; das erste Stück beginnt ohne Einblendung
            for (i in 0 until WINDOW) {
                val w = if (k == 0L && i < HOP) 1f else window[i]
                acc[i * 2] += grain[i * 2] * w
                acc[i * 2 + 1] += grain[i * 2 + 1] * w
            }
            // Die ersten HOP Frames sind fertig
            val n = min(HOP.toLong(), total - emitted).toInt()
            System.arraycopy(acc, 0, out, 0, n * 2)
            emit(out, n)
            emitted += n
            // Puffer um HOP weiterschieben
            System.arraycopy(acc, HOP * 2, acc, 0, HOP * 2)
            java.util.Arrays.fill(acc, HOP * 2, WINDOW * 2, 0f)
            previous = position
            k++
            if (k % 64 == 0L) progress((emitted.toFloat() / total).coerceIn(0f, 1f))
        }
        progress(1f)
        return true
    }

    /**
     * Verschiebung (0 … 2·TOLERANCE) im Suchbereich, deren Ausschnitt am besten zu [target] passt:
     * grob in 8er-Schritten mit jedem 4. Sample, dann fein um das Grobergebnis.
     */
    internal fun bestOffset(search: FloatArray, target: FloatArray): Int {
        val span = 2 * TOLERANCE
        var best = TOLERANCE
        var bestScore = Double.NEGATIVE_INFINITY
        fun score(offset: Int, step: Int): Double {
            var dot = 0.0
            var energy = 1e-9
            var i = 0
            while (i < WINDOW) {
                val s = search[offset + i]
                dot += s * target[i]
                energy += s * s
                i += step
            }
            return dot / sqrt(energy)
        }
        var o = 0
        while (o <= span) {
            val sc = score(o, 4)
            if (sc > bestScore) { bestScore = sc; best = o }
            o += 8
        }
        val coarse = best
        bestScore = Double.NEGATIVE_INFINITY
        for (f in max(0, coarse - 8)..min(span, coarse + 8)) {
            val sc = score(f, 2)
            if (sc > bestScore) { bestScore = sc; best = f }
        }
        return best
    }

    fun varispeed(source: PcmSource, speed: Double, sampleRate: Int, emit: (FloatArray, Int) -> Unit, progress: (Float) -> Unit = {}, cancelled: () -> Boolean = { false }): Boolean {
        // Eingaberate = Mixrate · Tempo: die Wandlung auf die Mixrate läuft die Quelle schneller ab
        val resampler = StereoResampler((sampleRate * speed).roundToInt(), sampleRate)
        val total = outputFrames(source.frames, speed)
        var written = 0L
        val sink: (FloatArray, Int) -> Unit = { buf, n ->
            val take = min(n.toLong(), total - written).toInt()
            if (take > 0) emit(buf, take)
            written += take
        }
        val block = 8192
        val buffer = FloatArray(block * 2)
        var frame = 0L
        while (frame < source.frames) {
            if (cancelled()) return false
            val n = min(block.toLong(), source.frames - frame).toInt()
            source.read(frame, buffer, 0, n)
            resampler.process(buffer, n, sink)
            frame += n
            if ((frame / block) % 32 == 0L) progress((frame.toFloat() / source.frames).coerceIn(0f, 1f))
        }
        resampler.finish(sink)
        // Rundung: fehlende Frames mit Stille auffüllen
        if (written < total) {
            val zeros = FloatArray(2 * 1024)
            while (written < total) sink(zeros, min(1024L, total - written).toInt())
        }
        progress(1f)
        return true
    }
}
