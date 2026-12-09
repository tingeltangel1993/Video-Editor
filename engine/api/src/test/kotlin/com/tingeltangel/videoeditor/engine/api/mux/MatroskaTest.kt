package com.tingeltangel.videoeditor.engine.api.mux

import com.tingeltangel.videoeditor.engine.api.audio.WavWriter
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class MatroskaTest {
    /** Minimaler EBML-Leser für die Prüfung: (ID, Datenbeginn, Größe) der Kinder eines Bereichs. */
    private fun children(b: ByteArray, from: Int, to: Int): List<Triple<Long, Int, Long>> {
        val result = ArrayList<Triple<Long, Int, Long>>()
        var p = from
        while (p < to) {
            val first = b[p].toInt() and 0xFF
            val idLen = Integer.numberOfLeadingZeros(first) - 23
            var id = 0L
            repeat(idLen) { id = (id shl 8) or (b[p + it].toLong() and 0xFF) }
            p += idLen
            val s0 = b[p].toInt() and 0xFF
            val sizeLen = Integer.numberOfLeadingZeros(s0) - 23
            var size = (s0 and (0xFF shr sizeLen)).toLong()
            for (k in 1 until sizeLen) size = (size shl 8) or (b[p + k].toLong() and 0xFF)
            p += sizeLen
            result += Triple(id, p, size)
            p += size.toInt()
        }
        return result
    }

    @Test
    fun writesAValidMatroskaStructureWithCuesAndDuration() {
        val file = File.createTempFile("test", ".mkv")
        val w = MatroskaWriter(file)
        val sps = byteArrayOf(0x67, 0x42, 0xC0.toByte(), 0x1E, 0x11)
        val pps = byteArrayOf(0x68, 0xCE.toByte(), 0x3C, 0x80.toByte())
        val avcC = NalUnits.avcFromCsd(byteArrayOf(0, 0, 0, 1) + sps, byteArrayOf(0, 0, 0, 1) + pps)
        val v = w.addTrack(MatroskaWriter.VideoTrack("V_MPEG4/ISO/AVC", avcC, 640, 360, 40_000_000))
        val a = w.addTrack(MatroskaWriter.AudioTrack("A_AAC", byteArrayOf(0x11, 0x90.toByte()), 48_000, 2))
        w.start()
        for (i in 0 until 100) {
            val frame = NalUnits.toLengthPrefixed(byteArrayOf(0, 0, 0, 1, if (i % 25 == 0) 0x65 else 0x41, i.toByte()), 0, 6)
            w.writeSample(v, frame, 0, frame.size, i * 40_000L, i % 25 == 0)
            w.writeSample(a, byteArrayOf(1, 2, 3), 0, 3, i * 40_000L + 1000, true)
        }
        w.finish(4_000_000)
        val bytes = file.readBytes()
        val top = children(bytes, 0, bytes.size)
        assertEquals(listOf(MatroskaWriter.EBML, MatroskaWriter.SEGMENT), top.map { it.first })
        val segment = top[1]
        assertEquals("Segmentgröße bis Dateiende", bytes.size.toLong(), segment.second + segment.third)
        val parts = children(bytes, segment.second, bytes.size)
        val ids = parts.map { it.first }
        assertEquals(MatroskaWriter.SEEK_HEAD, ids[0])
        assertTrue(MatroskaWriter.INFO in ids && MatroskaWriter.TRACKS in ids && MatroskaWriter.CUES in ids)
        assertEquals("ein Cluster je Schlüsselbild", 4, ids.count { it == MatroskaWriter.CLUSTER })
        // Dauer = 4000 ms
        val info = parts.first { it.first == MatroskaWriter.INFO }
        val duration = children(bytes, info.second, info.second + info.third.toInt()).first { it.first == MatroskaWriter.DURATION }
        assertEquals(4000.0, ByteBuffer.wrap(bytes, duration.second, 8).double, 0.001)
        // Cues zeigen auf Cluster
        val cues = parts.first { it.first == MatroskaWriter.CUES }
        assertEquals(4, children(bytes, cues.second, cues.second + cues.third.toInt()).size)
        file.delete()
    }

    @Test
    fun annexBBecomesLengthPrefixedAndConfigRecordsAreBuilt() {
        val annexB = byteArrayOf(0, 0, 0, 1, 0x67, 1, 2, 0, 0, 1, 0x68, 3, 0, 0, 0, 1, 0x65, 9, 9)
        val nals = NalUnits.split(annexB)
        assertEquals(3, nals.size)
        assertArrayEquals(byteArrayOf(0x67, 1, 2), nals[0])
        val lp = NalUnits.toLengthPrefixed(annexB, 0, annexB.size)
        assertArrayEquals(byteArrayOf(0, 0, 0, 3, 0x67, 1, 2, 0, 0, 0, 2, 0x68, 3, 0, 0, 0, 3, 0x65, 9, 9), lp)
        // Schon längen-präfixiert: unverändert
        assertArrayEquals(lp, NalUnits.toLengthPrefixed(lp, 0, lp.size))
        assertArrayEquals(byteArrayOf(0, 0, 1, 2, 0, 3), NalUnits.unescape(byteArrayOf(0, 0, 3, 1, 2, 0, 3)))

        val avc = NalUnits.avcC(listOf(byteArrayOf(0x67, 0x64, 0, 0x28)), listOf(byteArrayOf(0x68, 1)))
        assertEquals(1, avc[0].toInt())
        assertEquals(0x64, avc[1].toInt()) // High-Profil aus dem SPS
        assertEquals(0x28, avc[3].toInt())
        val sps = byteArrayOf(0x42, 0x01, 0x01, 0x01, 0x60, 0, 0, 0, 0x90.toByte(), 0, 0, 0, 0, 0, 93, 0x10)
        val hvc = NalUnits.hvcC(listOf(byteArrayOf(0x40, 0x01, 0x0C)), listOf(sps), listOf(byteArrayOf(0x44, 0x01, 0xC1.toByte())))
        assertEquals(0x01, hvc[1].toInt()) // Main-Profil
        assertEquals(93, hvc[12].toInt()) // Stufe 3.1
        assertEquals(3, hvc[22].toInt()) // VPS, SPS, PPS
        assertEquals(0x81, NalUnits.av1C(byteArrayOf(0x0A, 0x0B))[0].toInt() and 0xFF)
    }

    @Test
    fun wavHeadersMatchTheSampleFormat() {
        for ((bits, float) in listOf(16 to false, 24 to false, 32 to true)) {
            val file = File.createTempFile("test", ".wav")
            val w = WavWriter(file, 44_100, 2, bits, float)
            w.write(floatArrayOf(0.5f, -0.5f, 1.5f, -1f), 2)
            w.close()
            val b = ByteBuffer.wrap(file.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
            assertEquals("RIFF", String(file.readBytes(), 0, 4))
            assertEquals(file.length() - 8, b.getInt(4).toLong())
            assertEquals(if (float) 3 else 1, b.getShort(20).toInt())
            assertEquals(2, b.getShort(22).toInt())
            assertEquals(44_100, b.getInt(24))
            assertEquals(bits, b.getShort(34).toInt())
            val dataPos = if (float) 58 else 44
            assertEquals("data", String(file.readBytes(), dataPos - 8, 4))
            assertEquals(4 * bits / 8, b.getInt(dataPos - 4))
            when (bits) {
                16 -> { assertEquals(16384, b.getShort(dataPos).toInt()); assertEquals(32767, b.getShort(dataPos + 4).toInt()) }
                24 -> assertEquals(0x400000, (b.get(dataPos).toInt() and 0xFF) or ((b.get(dataPos + 1).toInt() and 0xFF) shl 8) or (b.get(dataPos + 2).toInt() shl 16))
                32 -> { assertEquals(1.5f, b.getFloat(dataPos + 8), 0f); assertEquals(2, b.getInt(dataPos - 8 - 4)) }
            }
            file.delete()
        }
    }
}
