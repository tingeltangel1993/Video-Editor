package com.tingeltangel.videoeditor.engine.android.vfi

import java.nio.ByteBuffer

/**
 * JNI zur nativen Bildinterpolation (libvevfi.so: RIFE v4.6 über ncnn). Bilder als direkte
 * ByteBuffer, RGBA, dicht gepackt. Nicht threadsicher je Handle – [FrameInterpolator] serialisiert.
 */
internal object RifeNative {
    @JvmStatic external fun nativeCreate(modelDir: String, preferGpu: Boolean, threads: Int, info: Array<String?>): Long

    @JvmStatic external fun nativeUsesGpu(handle: Long): Boolean

    /** 0 = erfolgreich. [flipOut]: Ausgabe zeilenweise umgekehrt (unten→oben). */
    @JvmStatic external fun nativeInterpolate(handle: Long, a: ByteBuffer, b: ByteBuffer, w: Int, h: Int, t: Float, out: ByteBuffer, flipOut: Boolean): Int

    /** [result] = (Histogramm-Abstand, mittlere Differenz). */
    @JvmStatic external fun nativeCompare(a: ByteBuffer, b: ByteBuffer, w: Int, h: Int, result: FloatArray): Boolean

    @JvmStatic external fun nativeFlipCopy(src: ByteBuffer, dst: ByteBuffer, w: Int, h: Int): Boolean

    @JvmStatic external fun nativeRelease(handle: Long)
}
