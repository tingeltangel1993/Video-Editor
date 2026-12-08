package com.tingeltangel.videoeditor.core.model

import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * 3D-LUT im Format „.cube“ (Adobe/Resolve). [data] enthält size³ RGB-Tripel, Rot läuft am
 * schnellsten, dann Grün, dann Blau. 1D-LUTs (LUT_1D_SIZE) werden beim Einlesen in eine 3D-LUT
 * umgerechnet, damit die Engine nur einen Pfad braucht.
 */
class CubeLut(
    val title: String,
    val size: Int,
    val data: FloatArray,
    val domainMin: FloatArray = floatArrayOf(0f, 0f, 0f),
    val domainMax: FloatArray = floatArrayOf(1f, 1f, 1f),
) {
    init {
        require(size in 2..MAX_SIZE) { "LUT-Größe $size außerhalb 2…$MAX_SIZE" }
        require(data.size == size * size * size * 3) { "LUT-Daten unvollständig" }
    }

    private fun index(r: Int, g: Int, b: Int) = ((b * size + g) * size + r) * 3

    /** Trilineare Interpolation (wie die Grafikkarte). Liefert RGB in [out]. */
    fun sample(r: Float, g: Float, b: Float, out: FloatArray) {
        val n = size - 1
        fun norm(v: Float, c: Int) = ((v - domainMin[c]) / (domainMax[c] - domainMin[c])).coerceIn(0f, 1f) * n
        val fr = norm(r, 0)
        val fg = norm(g, 1)
        val fb = norm(b, 2)
        val r0 = min(floor(fr).toInt(), n - 1)
        val g0 = min(floor(fg).toInt(), n - 1)
        val b0 = min(floor(fb).toInt(), n - 1)
        val dr = fr - r0
        val dg = fg - g0
        val db = fb - b0
        for (c in 0..2) {
            fun v(ri: Int, gi: Int, bi: Int) = data[index(ri, gi, bi) + c]
            val c00 = v(r0, g0, b0) * (1 - dr) + v(r0 + 1, g0, b0) * dr
            val c10 = v(r0, g0 + 1, b0) * (1 - dr) + v(r0 + 1, g0 + 1, b0) * dr
            val c01 = v(r0, g0, b0 + 1) * (1 - dr) + v(r0 + 1, g0, b0 + 1) * dr
            val c11 = v(r0, g0 + 1, b0 + 1) * (1 - dr) + v(r0 + 1, g0 + 1, b0 + 1) * dr
            val c0 = c00 * (1 - dg) + c10 * dg
            val c1 = c01 * (1 - dg) + c11 * dg
            out[c] = c0 * (1 - db) + c1 * db
        }
    }

    /** Wieder als .cube-Text (zum Speichern). */
    fun toCubeText(): String = buildString {
        appendLine("TITLE \"${title.replace("\"", "'")}\"")
        appendLine("LUT_3D_SIZE $size")
        appendLine("DOMAIN_MIN ${domainMin.joinToString(" ")}")
        appendLine("DOMAIN_MAX ${domainMax.joinToString(" ")}")
        for (i in 0 until size * size * size) {
            append(fmt(data[i * 3])).append(' ').append(fmt(data[i * 3 + 1])).append(' ').append(fmt(data[i * 3 + 2])).append('\n')
        }
    }

    private fun fmt(v: Float): String = String.format(java.util.Locale.ROOT, "%.6f", v)

    companion object {
        const val MAX_SIZE = 65
        const val MAX_1D_SIZE = 65_536

        /** Liest eine .cube-Datei; wirft [CubeParseException] mit verständlicher Meldung. */
        fun parse(text: String, fallbackTitle: String = "LUT"): CubeLut {
            var title = fallbackTitle
            var size3 = 0
            var size1 = 0
            val min = floatArrayOf(0f, 0f, 0f)
            val max = floatArrayOf(1f, 1f, 1f)
            var values: FloatArray? = null
            var count = 0
            var lineNo = 0
            for (raw in text.lineSequence()) {
                lineNo++
                val line = raw.substringBefore('#').trim()
                if (line.isEmpty()) continue
                val first = line.first()
                if (first.isLetter()) {
                    val keyword = line.substringBefore(' ').uppercase()
                    val rest = line.substringAfter(' ', "").trim()
                    when (keyword) {
                        "TITLE" -> title = rest.trim('"').ifBlank { fallbackTitle }
                        "LUT_3D_SIZE" -> size3 = rest.toIntOrNull() ?: throw CubeParseException("Zeile $lineNo: ungültige LUT_3D_SIZE")
                        "LUT_1D_SIZE" -> size1 = rest.toIntOrNull() ?: throw CubeParseException("Zeile $lineNo: ungültige LUT_1D_SIZE")
                        "DOMAIN_MIN" -> readTriple(rest, lineNo).copyInto(min)
                        "DOMAIN_MAX" -> readTriple(rest, lineNo).copyInto(max)
                        "LUT_3D_INPUT_RANGE", "LUT_1D_INPUT_RANGE" -> {
                            val parts = rest.split(Regex("\\s+")).mapNotNull { it.toFloatOrNull() }
                            if (parts.size == 2) {
                                min.fill(parts[0])
                                max.fill(parts[1])
                            }
                        }
                        else -> Unit // unbekannte Schlüsselwörter (z. B. LUT_IN_VIDEO_RANGE) ignorieren
                    }
                    continue
                }
                if (values == null) {
                    if (size3 == 0 && size1 == 0) throw CubeParseException("Zeile $lineNo: Daten vor LUT_3D_SIZE/LUT_1D_SIZE")
                    if (size3 != 0 && size3 !in 2..MAX_SIZE) throw CubeParseException("LUT_3D_SIZE $size3 wird nicht unterstützt (2…$MAX_SIZE)")
                    if (size3 == 0 && size1 !in 2..MAX_1D_SIZE) throw CubeParseException("LUT_1D_SIZE $size1 wird nicht unterstützt")
                    val entries = if (size3 != 0) size3 * size3 * size3 else size1
                    values = FloatArray(entries * 3)
                }
                val triple = readTriple(line, lineNo)
                if (count * 3 >= values.size) throw CubeParseException("Zeile $lineNo: mehr Werte als angegeben")
                triple.copyInto(values, count * 3)
                count++
            }
            val data = values ?: throw CubeParseException("Keine LUT-Daten gefunden")
            if (count * 3 != data.size) throw CubeParseException("Unvollständig: $count von ${data.size / 3} Einträgen")
            for (c in 0..2) if (max[c] <= min[c]) throw CubeParseException("DOMAIN_MAX muss größer als DOMAIN_MIN sein")
            if (size3 != 0) return CubeLut(title, size3, data, min, max)
            // 1D → 3D (33er-Gitter), je Kanal unabhängig
            val n = 33
            val out = FloatArray(n * n * n * 3)
            fun lookup1d(v: Float, c: Int): Float {
                val f = ((v - min[c]) / (max[c] - min[c])).coerceIn(0f, 1f) * (size1 - 1)
                val i0 = min(floor(f).toInt(), size1 - 2)
                val d = f - i0
                return data[i0 * 3 + c] * (1 - d) + data[(i0 + 1) * 3 + c] * d
            }
            for (b in 0 until n) for (g in 0 until n) for (r in 0 until n) {
                val o = ((b * n + g) * n + r) * 3
                out[o] = lookup1d(min[0] + (max[0] - min[0]) * r / (n - 1f), 0)
                out[o + 1] = lookup1d(min[1] + (max[1] - min[1]) * g / (n - 1f), 1)
                out[o + 2] = lookup1d(min[2] + (max[2] - min[2]) * b / (n - 1f), 2)
            }
            return CubeLut(title, n, out, min, max)
        }

        private fun readTriple(text: String, lineNo: Int): FloatArray {
            val parts = text.split(Regex("\\s+"))
            if (parts.size < 3) throw CubeParseException("Zeile $lineNo: drei Zahlen erwartet")
            return FloatArray(3) { parts[it].toFloatOrNull() ?: throw CubeParseException("Zeile $lineNo: „${parts[it]}“ ist keine Zahl") }
        }

        /** Erzeugt eine LUT aus einer Funktion (für Werks-LUTs und Tests). */
        fun generate(title: String, size: Int, transform: (FloatArray) -> Unit): CubeLut {
            val data = FloatArray(size * size * size * 3)
            val rgb = FloatArray(3)
            for (b in 0 until size) for (g in 0 until size) for (r in 0 until size) {
                rgb[0] = r / (size - 1f)
                rgb[1] = g / (size - 1f)
                rgb[2] = b / (size - 1f)
                transform(rgb)
                val o = ((b * size + g) * size + r) * 3
                for (c in 0..2) data[o + c] = rgb[c].coerceIn(0f, 1f)
            }
            return CubeLut(title, size, data)
        }
    }
}

class CubeParseException(message: String) : IllegalArgumentException(message)

/** Eingebaute LUTs (berechnet, ohne Dateien) – sofort ausprobierbar, Kennung beginnt mit „builtin:“. */
object BuiltInLuts {
    data class Entry(val id: String, val name: String, val make: () -> CubeLut)

    private fun luma(c: FloatArray) = 0.2126f * c[0] + 0.7152f * c[1] + 0.0722f * c[2]

    val entries: List<Entry> = listOf(
        Entry("builtin:teal-orange", "Teal & Orange") {
            CubeLut.generate("Teal & Orange", 33) { c ->
                val l = luma(c)
                // Schatten Richtung Petrol, Hauttöne/Lichter Richtung Orange, leichte S-Kurve
                val s = l * l * (3 - 2 * l)
                c[0] = c[0] + (s - 0.5f) * 0.16f
                c[1] = c[1] + (s - 0.5f) * 0.02f
                c[2] = c[2] - (s - 0.5f) * 0.18f
                for (i in 0..2) c[i] = c[i] * 0.85f + (c[i] * c[i] * (3 - 2 * c[i])) * 0.15f
            }
        },
        Entry("builtin:warm-film", "Warmer Film") {
            CubeLut.generate("Warmer Film", 33) { c ->
                c[0] = 0.04f + c[0] * 0.94f
                c[1] = 0.03f + c[1].pow(1.03f) * 0.92f
                c[2] = 0.05f + c[2].pow(1.1f) * 0.82f
            }
        },
        Entry("builtin:bleach-bypass", "Bleach Bypass") {
            CubeLut.generate("Bleach Bypass", 33) { c ->
                val l = luma(c)
                val contrast = { v: Float -> ((v - 0.5f) * 1.35f + 0.5f).coerceIn(0f, 1f) }
                for (i in 0..2) c[i] = contrast(c[i] * 0.45f + l * 0.55f)
            }
        },
        Entry("builtin:cool-night", "Kühle Nacht") {
            CubeLut.generate("Kühle Nacht", 33) { c ->
                val l = luma(c)
                c[0] = c[0] * 0.78f
                c[1] = c[1] * 0.9f + l * 0.04f
                c[2] = max(c[2], 0f) * 0.95f + 0.07f
            }
        },
    )

    fun find(id: String): Entry? = entries.firstOrNull { it.id == id }
}
