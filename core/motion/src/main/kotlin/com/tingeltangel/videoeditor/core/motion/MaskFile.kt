package com.tingeltangel.videoeditor.core.motion

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.util.zip.Deflater
import java.util.zip.Inflater

/**
 * Maske eines Quellbilds: weiche Maske [mask] über dem Ausschnitt [crop] (normiert 0 … 1 im
 * Quellbild, y nach unten), dazu der Objektrahmen [box] (normiert, für die Übertragung von
 * Korrekturen). [mask] null = Objekt in diesem Bild nicht sichtbar (verdeckt/außerhalb).
 */
class FrameMask(val timeUs: Long, val crop: Box, val box: Box, val mask: SoftMask?) {
    val visible get() = mask != null
}

/**
 * Masken-Datei der Freistellung („.vecm“): je Quellbild ein Datensatz (Zeit, Ausschnitt, Rahmen,
 * deflate-komprimierte 8-Bit-Maske), am Ende ein Inhaltsverzeichnis. Datensätze dürfen in beliebiger
 * Reihenfolge geschrieben werden (vorwärts und rückwärts analysiert); spätere Datensätze derselben
 * Zeit ersetzen frühere (Neuberechnung nach Korrektur). Die Datei wird nach [Writer.finish] nicht
 * mehr verändert – eine Neuberechnung schreibt eine neue Datei.
 */
object MaskFile {
    private const val MAGIC = 0x5645434D // "VECM"
    private const val VERSION = 1
    private const val TRAILER = 16
    /** Zeit (8) + Ausschnitt und Rahmen (8 × 4) vor der Maskenbreite. */
    private const val HEADER_BYTES = 40

    private class Entry(val timeUs: Long, val offset: Long, val length: Int)

    class Writer(private val file: File) : AutoCloseable {
        private val raf = RandomAccessFile(file, "rw").also { it.setLength(0); it.writeInt(MAGIC); it.writeInt(VERSION) }
        private val entries = LinkedHashMap<Long, Entry>()
        private val deflater = Deflater(6)
        private var done = false

        val count get() = entries.size
        fun has(timeUs: Long) = entries.containsKey(timeUs)

        fun write(frame: FrameMask) {
            val bytes = encode(frame, deflater)
            val off = raf.length()
            raf.seek(off)
            raf.write(bytes)
            entries[frame.timeUs] = Entry(frame.timeUs, off, bytes.size)
        }

        /** Übernimmt einen Datensatz unverändert aus einer anderen Datei (Fortsetzen ohne Neurechnung). */
        fun copyFrom(reader: Reader, timeUs: Long) {
            val raw = reader.raw(timeUs) ?: return
            val off = raf.length()
            raf.seek(off)
            raf.write(raw)
            entries[timeUs] = Entry(timeUs, off, raw.size)
        }

        fun finish() {
            if (done) return
            val indexAt = raf.length()
            raf.seek(indexAt)
            val sorted = entries.values.sortedBy { it.timeUs }
            raf.writeInt(sorted.size)
            for (e in sorted) { raf.writeLong(e.timeUs); raf.writeLong(e.offset); raf.writeInt(e.length) }
            raf.writeLong(indexAt)
            raf.writeInt(sorted.size)
            raf.writeInt(MAGIC)
            raf.close()
            deflater.end()
            done = true
        }

        override fun close() {
            if (!done) finish()
        }
    }

    class Reader(file: File) : AutoCloseable {
        private val raf = RandomAccessFile(file, "r")
        private val times: LongArray
        private val offsets: LongArray
        private val lengths: IntArray
        private val inflater = Inflater()

        init {
            val len = raf.length()
            require(len >= 8 + TRAILER) { "Maskendatei zu kurz" }
            raf.seek(0)
            require(raf.readInt() == MAGIC) { "keine Maskendatei" }
            raf.seek(len - TRAILER)
            val indexAt = raf.readLong()
            val n = raf.readInt()
            require(raf.readInt() == MAGIC) { "Maskendatei unvollständig" }
            raf.seek(indexAt)
            require(raf.readInt() == n)
            times = LongArray(n); offsets = LongArray(n); lengths = IntArray(n)
            for (i in 0 until n) { times[i] = raf.readLong(); offsets[i] = raf.readLong(); lengths[i] = raf.readInt() }
        }

        val count get() = times.size
        val timesUs: LongArray get() = times.copyOf()

        /** Index des Datensatzes mit der Zeit am nächsten an [timeUs] (−1 = leer). */
        fun nearest(timeUs: Long): Int {
            if (times.isEmpty()) return -1
            var lo = 0; var hi = times.size - 1
            while (lo < hi) {
                val mid = (lo + hi) ushr 1
                if (times[mid] < timeUs) lo = mid + 1 else hi = mid
            }
            if (lo > 0 && timeUs - times[lo - 1] <= times[lo] - timeUs) lo--
            return lo
        }

        fun timeAt(index: Int): Long = times[index]

        @Synchronized
        fun read(index: Int): FrameMask {
            val buf = ByteArray(lengths[index])
            raf.seek(offsets[index])
            raf.readFully(buf)
            return decode(buf, inflater)
        }

        /** Objekt in diesem Datensatz sichtbar? (liest nur den Kopf, ohne die Maske zu entpacken) */
        @Synchronized
        fun isVisible(index: Int): Boolean {
            raf.seek(offsets[index] + HEADER_BYTES)
            return raf.readInt() != 0
        }

        @Synchronized
        fun raw(timeUs: Long): ByteArray? {
            val i = times.binarySearch(timeUs)
            if (i < 0) return null
            val buf = ByteArray(lengths[i])
            raf.seek(offsets[i]); raf.readFully(buf)
            return buf
        }

        override fun close() {
            raf.close()
            inflater.end()
        }
    }

    private fun encode(f: FrameMask, deflater: Deflater): ByteArray {
        val out = ByteArrayOutputStream()
        fun int(v: Int) { out.write(v ushr 24); out.write(v ushr 16); out.write(v ushr 8); out.write(v) }
        fun long(v: Long) { int((v ushr 32).toInt()); int(v.toInt()) }
        fun float(v: Float) = int(java.lang.Float.floatToIntBits(v))
        long(f.timeUs)
        for (v in floatArrayOf(f.crop.x0, f.crop.y0, f.crop.x1, f.crop.y1, f.box.x0, f.box.y0, f.box.x1, f.box.y1)) float(v)
        val m = f.mask
        if (m == null) { int(0); int(0); return out.toByteArray() }
        int(m.width); int(m.height)
        deflater.reset()
        deflater.setInput(m.data)
        deflater.finish()
        val chunk = ByteArray(8192)
        val packed = ByteArrayOutputStream()
        while (!deflater.finished()) packed.write(chunk, 0, deflater.deflate(chunk))
        int(packed.size())
        packed.writeTo(out)
        return out.toByteArray()
    }

    private fun decode(b: ByteArray, inflater: Inflater): FrameMask {
        var p = 0
        fun int(): Int { val v = ((b[p].toInt() and 0xff) shl 24) or ((b[p + 1].toInt() and 0xff) shl 16) or ((b[p + 2].toInt() and 0xff) shl 8) or (b[p + 3].toInt() and 0xff); p += 4; return v }
        fun long(): Long { val hi = int().toLong(); val lo = int().toLong() and 0xffffffffL; return (hi shl 32) or lo }
        fun float() = java.lang.Float.intBitsToFloat(int())
        val t = long()
        val crop = Box(float(), float(), float(), float())
        val box = Box(float(), float(), float(), float())
        val w = int(); val h = int()
        if (w == 0 || h == 0) return FrameMask(t, crop, box, null)
        val n = int()
        val data = ByteArray(w * h)
        inflater.reset()
        inflater.setInput(b, p, n)
        var got = 0
        while (got < data.size && !inflater.finished()) got += inflater.inflate(data, got, data.size - got)
        return FrameMask(t, crop, box, SoftMask(w, h, data))
    }
}
