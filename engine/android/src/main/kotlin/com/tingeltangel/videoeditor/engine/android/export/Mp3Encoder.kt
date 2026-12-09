package com.tingeltangel.videoeditor.engine.android.export

import com.tingeltangel.videoeditor.engine.android.NativeLibraries
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile

/**
 * MP3-Datei mit LAME 3.100 (nativ, LGPL): konstante Bitrate, Mono oder Joint-Stereo, Qualität 2.
 * Am Ende wird der LAME/Info-Kopf ins erste Bild geschrieben – Player kennen damit Länge und
 * Encoder-Verzögerung und spielen lückenlos und synchron ab.
 */
internal class Mp3Encoder(private val file: File, sampleRate: Int, private val channels: Int, bitrateKbps: Int) {
    private val handle: Long
    private val out = FileOutputStream(file)
    private var buffer = ByteArray(16 * 1024)

    init {
        if (!NativeLibraries.mp3) throw IOException("Der MP3-Encoder (LAME) ist auf diesem Gerät nicht verfügbar")
        handle = Mp3Native.nativeOpen(sampleRate, channels, bitrateKbps)
        if (handle == 0L) {
            out.close()
            throw IOException("Der MP3-Encoder unterstützt $sampleRate Hz / $bitrateKbps kbit/s nicht")
        }
    }

    /** [frames] Frames verschachtelter Samples (−1…1, [channels] je Frame). */
    fun write(pcm: FloatArray, frames: Int) {
        // LAME: höchstens 1,25 × Samples + 7200 Byte je Aufruf
        val need = (frames * 5 / 4) + 7200
        if (buffer.size < need) buffer = ByteArray(need)
        val n = Mp3Native.nativeEncode(handle, pcm, frames, buffer)
        if (n < 0) throw IOException("MP3-Kodierung fehlgeschlagen ($n)")
        out.write(buffer, 0, n)
    }

    /** Rest kodieren, Info-Kopf eintragen, schließen. */
    fun finish() {
        val tail = ByteArray(7200)
        val n = Mp3Native.nativeFlush(handle, tail)
        if (n > 0) out.write(tail, 0, n)
        out.close()
        val tag = ByteArray(2880)
        val t = Mp3Native.nativeTag(handle, tag)
        if (t in 1..tag.size) RandomAccessFile(file, "rw").use { it.seek(0); it.write(tag, 0, t) }
        Mp3Native.nativeClose(handle)
    }

    fun abort() {
        runCatching { out.close() }
        Mp3Native.nativeClose(handle)
    }

    companion object {
        /** LAME-Version (für Anzeige/Status), null ohne Bibliothek. */
        fun version(): String? = if (NativeLibraries.mp3) runCatching { "LAME ${Mp3Native.nativeVersion()}" }.getOrNull() else null
    }
}

/** JNI-Brücke zu mp3_encoder.c (Funktionsnamen Java_…_Mp3Native_*). */
internal object Mp3Native {
    @JvmStatic external fun nativeOpen(rate: Int, channels: Int, kbps: Int): Long
    @JvmStatic external fun nativeEncode(handle: Long, pcm: FloatArray, frames: Int, out: ByteArray): Int
    @JvmStatic external fun nativeFlush(handle: Long, out: ByteArray): Int
    @JvmStatic external fun nativeTag(handle: Long, out: ByteArray): Int
    @JvmStatic external fun nativeDelay(handle: Long): Int
    @JvmStatic external fun nativeClose(handle: Long)
    @JvmStatic external fun nativeVersion(): String
}
