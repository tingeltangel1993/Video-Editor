package com.tingeltangel.videoeditor.engine.android.speech

/** JNI-Brücke zu speech.cpp (whisper.cpp). Nur nach [com.tingeltangel.videoeditor.engine.android.NativeLibraries.speechProblem] == null benutzen. */
internal object WhisperNative {
    /** Rückmeldungen während [nativeTranscribe] (auf dem aufrufenden Thread). */
    interface Listener {
        fun onProgress(percent: Int)
        fun isCancelled(): Boolean
    }

    const val CANCELLED = -1000

    @JvmStatic external fun nativeOpen(path: String): Long
    @JvmStatic external fun nativeMultilingual(handle: Long): Boolean
    @JvmStatic external fun nativeTranscribe(handle: Long, pcm: FloatArray, samples: Int, language: String?, maxLen: Int, threads: Int, listener: Listener): Int
    @JvmStatic external fun nativeSegments(handle: Long): Int
    @JvmStatic external fun nativeStartMs(handle: Long, index: Int): Long
    @JvmStatic external fun nativeEndMs(handle: Long, index: Int): Long
    @JvmStatic external fun nativeText(handle: Long, index: Int): ByteArray
    @JvmStatic external fun nativeLanguage(handle: Long): String
    @JvmStatic external fun nativeClose(handle: Long)
    @JvmStatic external fun nativeSystemInfo(): String
}
