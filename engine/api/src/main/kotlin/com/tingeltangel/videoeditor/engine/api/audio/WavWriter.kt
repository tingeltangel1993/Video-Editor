package com.tingeltangel.videoeditor.engine.api.audio

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

/**
 * Schreibt WAV-Dateien (RIFF/WAVE): 16 oder 24 Bit Ganzzahl (PCM) bzw. 32 Bit Float
 * (IEEE, mit fact-Chunk). Eingabe sind verschachtelte Float-Samples −1…1; Werte darüber werden
 * bei Ganzzahl begrenzt, bei Float unverändert gespeichert. Die Größenfelder werden in [close]
 * eingetragen; Dateien über 4 GB sind im WAV-Format nicht möglich ([MAX_DATA_BYTES]).
 */
class WavWriter(file: File, val sampleRate: Int, val channels: Int, val bitsPerSample: Int, val isFloat: Boolean) {
    private val out = RandomAccessFile(file, "rw")
    private val bytesPerSample = bitsPerSample / 8
    private var dataBytes = 0L
    private var buffer = ByteBuffer.allocate(0).order(ByteOrder.LITTLE_ENDIAN)
    private val headerSize: Int

    init {
        require(channels in 1..8)
        require(if (isFloat) bitsPerSample == 32 else bitsPerSample == 16 || bitsPerSample == 24)
        out.setLength(0)
        val header = ByteBuffer.allocate(64).order(ByteOrder.LITTLE_ENDIAN)
        header.put("RIFF".toByteArray()); header.putInt(0); header.put("WAVE".toByteArray())
        header.put("fmt ".toByteArray())
        header.putInt(if (isFloat) 18 else 16)
        header.putShort((if (isFloat) FORMAT_FLOAT else FORMAT_PCM).toShort())
        header.putShort(channels.toShort())
        header.putInt(sampleRate)
        header.putInt(sampleRate * channels * bytesPerSample)
        header.putShort((channels * bytesPerSample).toShort())
        header.putShort(bitsPerSample.toShort())
        if (isFloat) {
            header.putShort(0) // cbSize
            header.put("fact".toByteArray()); header.putInt(4); header.putInt(0)
        }
        header.put("data".toByteArray()); header.putInt(0)
        headerSize = header.position()
        out.write(header.array(), 0, headerSize)
    }

    /** [frames] Frames aus [pcm] (verschachtelt, [channels] Werte je Frame). */
    fun write(pcm: FloatArray, frames: Int) {
        val n = frames * channels
        val bytes = n * bytesPerSample
        if (dataBytes + bytes > MAX_DATA_BYTES) throw java.io.IOException("WAV-Dateien können höchstens 4 GB groß sein – kürzer exportieren oder MP3 wählen")
        if (buffer.capacity() < bytes) buffer = ByteBuffer.allocate(bytes).order(ByteOrder.LITTLE_ENDIAN)
        buffer.clear()
        when {
            isFloat -> for (i in 0 until n) buffer.putFloat(pcm[i])
            bitsPerSample == 16 -> for (i in 0 until n) buffer.putShort((pcm[i].coerceIn(-1f, 1f) * 32767f).roundToInt().toShort())
            else -> for (i in 0 until n) {
                val v = (pcm[i].coerceIn(-1f, 1f) * 8_388_607f).roundToInt()
                buffer.put(v.toByte()); buffer.put((v shr 8).toByte()); buffer.put((v shr 16).toByte())
            }
        }
        out.write(buffer.array(), 0, bytes)
        dataBytes += bytes
    }

    val frames: Long get() = dataBytes / (channels * bytesPerSample)

    /** Größen eintragen und schließen. */
    fun close() {
        // Ungerade Datenlänge: Füllbyte (RIFF-Regel)
        if (dataBytes % 2 == 1L) out.write(0)
        val riffSize = out.length() - 8
        out.seek(4); out.write(le32(riffSize))
        if (isFloat) {
            out.seek(headerSize - 12L); out.write(le32(frames))
        }
        out.seek(headerSize - 4L); out.write(le32(dataBytes))
        out.close()
    }

    fun abort() = runCatching { out.close() }

    private fun le32(v: Long) = byteArrayOf(v.toByte(), (v shr 8).toByte(), (v shr 16).toByte(), (v shr 24).toByte())

    companion object {
        const val FORMAT_PCM = 1
        const val FORMAT_FLOAT = 3
        const val MAX_DATA_BYTES = 0xFFFF_FFFFL - 100
    }
}
