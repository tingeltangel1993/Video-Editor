package com.tingeltangel.videoeditor.engine.android.video

import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES30
import android.view.Surface
import com.tingeltangel.videoeditor.engine.api.video.QuantizedLut
import com.tingeltangel.videoeditor.engine.api.video.UniformSink
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.IdentityHashMap

class GlException(message: String) : RuntimeException(message)

private const val EGL_RECORDABLE_ANDROID = 0x3142

/**
 * EGL-Umgebung mit OpenGL-ES-3-Kontext; Fenster- oder Offscreen-Flächen. [recordable]: die
 * Konfiguration eignet sich für die Eingabefläche eines Video-Encoders (Export).
 */
class EglCore(recordable: Boolean = false) {
    val display: EGLDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
    val config: EGLConfig
    val context: EGLContext
    private val pbuffer: EGLSurface

    init {
        if (display == EGL14.EGL_NO_DISPLAY) throw GlException("Kein EGL-Display")
        val version = IntArray(2)
        if (!EGL14.eglInitialize(display, version, 0, version, 1)) throw GlException("eglInitialize fehlgeschlagen")
        val attribs = intArrayOf(
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGLExt.EGL_OPENGL_ES3_BIT_KHR,
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT or EGL14.EGL_PBUFFER_BIT,
        ) + (if (recordable) intArrayOf(EGL_RECORDABLE_ANDROID, 1) else intArrayOf()) + intArrayOf(EGL14.EGL_NONE)
        val configs = arrayOfNulls<EGLConfig>(1)
        val count = IntArray(1)
        if (!EGL14.eglChooseConfig(display, attribs, 0, configs, 0, 1, count, 0) || count[0] == 0) throw GlException("Keine EGL-Konfiguration für OpenGL ES 3")
        config = configs[0]!!
        context = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0)
        if (context == EGL14.EGL_NO_CONTEXT) throw GlException("OpenGL-ES-3-Kontext nicht verfügbar")
        pbuffer = EGL14.eglCreatePbufferSurface(display, config, intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0)
        makeCurrent(pbuffer)
    }

    fun createWindowSurface(surface: Surface): EGLSurface {
        val s = EGL14.eglCreateWindowSurface(display, config, surface, intArrayOf(EGL14.EGL_NONE), 0)
        if (s == EGL14.EGL_NO_SURFACE) throw GlException("Fensterfläche nicht erstellbar (${EGL14.eglGetError()})")
        return s
    }

    fun makeCurrent(surface: EGLSurface) {
        if (!EGL14.eglMakeCurrent(display, surface, surface, context)) throw GlException("eglMakeCurrent: ${EGL14.eglGetError()}")
    }

    fun makeOffscreenCurrent() = makeCurrent(pbuffer)

    /** Tatsächliche Größe der Fläche (folgt der TextureView erst beim nächsten Bild). */
    fun surfaceSize(surface: EGLSurface): Pair<Int, Int> {
        val v = IntArray(1)
        EGL14.eglQuerySurface(display, surface, EGL14.EGL_WIDTH, v, 0)
        val w = v[0]
        EGL14.eglQuerySurface(display, surface, EGL14.EGL_HEIGHT, v, 0)
        return w to v[0]
    }

    fun swap(surface: EGLSurface): Boolean = EGL14.eglSwapBuffers(display, surface)

    /** Zeitstempel des nächsten Bilds einer Encoder-Fläche (Nanosekunden). */
    fun setPresentationTime(surface: EGLSurface, nanos: Long) {
        EGLExt.eglPresentationTimeANDROID(display, surface, nanos)
    }

    fun releaseSurface(surface: EGLSurface) {
        makeOffscreenCurrent()
        EGL14.eglDestroySurface(display, surface)
    }

    fun release() {
        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        EGL14.eglDestroySurface(display, pbuffer)
        EGL14.eglDestroyContext(display, context)
        EGL14.eglReleaseThread()
        EGL14.eglTerminate(display)
    }
}

object Gl {
    fun check(op: String) {
        val error = GLES30.glGetError()
        if (error != GLES30.GL_NO_ERROR) throw GlException("$op: GL-Fehler 0x${Integer.toHexString(error)}")
    }

    fun floatBuffer(values: FloatArray): FloatBuffer =
        ByteBuffer.allocateDirect(values.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(values); position(0) }

    fun createTexture(target: Int = GLES30.GL_TEXTURE_2D, filter: Int = GLES30.GL_LINEAR): Int {
        val ids = IntArray(1)
        GLES30.glGenTextures(1, ids, 0)
        GLES30.glBindTexture(target, ids[0])
        GLES30.glTexParameteri(target, GLES30.GL_TEXTURE_MIN_FILTER, filter)
        GLES30.glTexParameteri(target, GLES30.GL_TEXTURE_MAG_FILTER, filter)
        GLES30.glTexParameteri(target, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(target, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        if (target == GLES30.GL_TEXTURE_3D) GLES30.glTexParameteri(target, GLES30.GL_TEXTURE_WRAP_R, GLES30.GL_CLAMP_TO_EDGE)
        return ids[0]
    }

    fun createOesTexture(): Int = createTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES)

    fun deleteTexture(id: Int) = GLES30.glDeleteTextures(1, intArrayOf(id), 0)
}

/** Shader-Programm mit Uniform-Cache; dient zugleich als [UniformSink] für die Farb-Pipeline. */
class GlProgram(vertexSource: String, fragmentSource: String, private val textures: TextureCache? = null) : UniformSink {
    val id: Int
    private val locations = HashMap<String, Int>()
    private var nextUnit = 0

    init {
        val vs = compile(GLES30.GL_VERTEX_SHADER, vertexSource)
        val fs = compile(GLES30.GL_FRAGMENT_SHADER, fragmentSource)
        id = GLES30.glCreateProgram()
        GLES30.glAttachShader(id, vs)
        GLES30.glAttachShader(id, fs)
        GLES30.glBindAttribLocation(id, 0, "aPos")
        GLES30.glBindAttribLocation(id, 1, "aUv")
        GLES30.glLinkProgram(id)
        val status = IntArray(1)
        GLES30.glGetProgramiv(id, GLES30.GL_LINK_STATUS, status, 0)
        GLES30.glDeleteShader(vs)
        GLES30.glDeleteShader(fs)
        if (status[0] == 0) {
            val log = GLES30.glGetProgramInfoLog(id)
            GLES30.glDeleteProgram(id)
            throw GlException("Shader-Programm: $log")
        }
    }

    private fun compile(type: Int, source: String): Int {
        val shader = GLES30.glCreateShader(type)
        GLES30.glShaderSource(shader, source)
        GLES30.glCompileShader(shader)
        val status = IntArray(1)
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            val log = GLES30.glGetShaderInfoLog(shader)
            GLES30.glDeleteShader(shader)
            throw GlException("Shader: $log\n$source")
        }
        return shader
    }

    fun use() {
        GLES30.glUseProgram(id)
        nextUnit = 1 // Einheit 0 = Eingangsbild
    }

    fun loc(name: String): Int = locations.getOrPut(name) { GLES30.glGetUniformLocation(id, name) }

    override fun float(name: String, value: Float) = GLES30.glUniform1f(loc(name), value)
    fun int(name: String, value: Int) = GLES30.glUniform1i(loc(name), value)
    fun vec2(name: String, x: Float, y: Float) = GLES30.glUniform2f(loc(name), x, y)
    fun vec4(name: String, x: Float, y: Float, z: Float, w: Float) = GLES30.glUniform4f(loc(name), x, y, z, w)
    override fun vec3(name: String, x: Float, y: Float, z: Float) = GLES30.glUniform3f(loc(name), x, y, z)
    fun mat4(name: String, m: FloatArray) = GLES30.glUniformMatrix4fv(loc(name), 1, false, m, 0)
    fun mat3(name: String, m: FloatArray) = GLES30.glUniformMatrix3fv(loc(name), 1, false, m, 0)

    /** Textur an eine Einheit binden und den Sampler setzen. */
    fun texture(name: String, target: Int, texture: Int, unit: Int = nextUnit++) {
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + unit)
        GLES30.glBindTexture(target, texture)
        int(name, unit)
    }

    override fun curveTable(name: String, table: ByteArray) =
        texture(name, GLES30.GL_TEXTURE_2D, textures!!.curve(table))

    override fun lut3d(name: String, lut: QuantizedLut) =
        texture(name, GLES30.GL_TEXTURE_3D, textures!!.lut(lut))

    fun release() = GLES30.glDeleteProgram(id)
}

/** Kurven- und LUT-Texturen, je Datenobjekt einmal hochgeladen. */
class TextureCache {
    private val curves = IdentityHashMap<ByteArray, Int>()
    private val luts = HashMap<Int, Pair<QuantizedLut, Int>>()
    private var lutsByContent = HashMap<String, Int>()

    /** Neue Texturen auf einer freien Einheit anlegen – die Einheiten der laufenden Pässe bleiben unberührt. */
    private fun scratchUnit() = GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + SCRATCH_UNIT)

    fun curve(table: ByteArray): Int {
        curves[table]?.let { return it }
        // Inhaltlich gleiche Tabelle bereits vorhanden?
        val key = table.contentHashCode()
        val existing = curveByHash[key]
        if (existing != null && existing.first.contentEquals(table)) {
            curves[table] = existing.second
            return existing.second
        }
        if (curves.size > 64) clearCurves()
        scratchUnit()
        val tex = Gl.createTexture()
        val buffer = ByteBuffer.allocateDirect(table.size).order(ByteOrder.nativeOrder()).put(table).also { it.position(0) }
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, table.size / 4, 1, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, buffer)
        Gl.check("Kurventextur")
        curves[table] = tex
        curveByHash[key] = table to tex
        return tex
    }

    private val curveByHash = HashMap<Int, Pair<ByteArray, Int>>()

    private fun clearCurves() {
        curves.values.toSet().forEach { Gl.deleteTexture(it) }
        curves.clear()
        curveByHash.clear()
    }

    fun lut(lut: QuantizedLut): Int {
        val key = System.identityHashCode(lut.source)
        luts[key]?.let { (q, tex) -> if (q.source === lut.source) return tex }
        if (luts.size > 8) {
            luts.values.forEach { Gl.deleteTexture(it.second) }
            luts.clear()
        }
        scratchUnit()
        val tex = Gl.createTexture(GLES30.GL_TEXTURE_3D)
        val buffer = ByteBuffer.allocateDirect(lut.rgba.size).order(ByteOrder.nativeOrder()).put(lut.rgba).also { it.position(0) }
        GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1)
        GLES30.glTexImage3D(GLES30.GL_TEXTURE_3D, 0, GLES30.GL_RGBA8, lut.size, lut.size, lut.size, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, buffer)
        Gl.check("LUT-Textur")
        luts[key] = lut to tex
        return tex
    }

    fun release() {
        clearCurves()
        luts.values.forEach { Gl.deleteTexture(it.second) }
        luts.clear()
        lutsByContent.clear()
    }

    private companion object {
        const val SCRATCH_UNIT = 15
    }
}

/** Zeichenfläche (Textur + Framebuffer), RGBA8. */
class Framebuffer(val width: Int, val height: Int) {
    val texture: Int = Gl.createTexture()
    val fbo: Int

    init {
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, width, height, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null)
        val ids = IntArray(1)
        GLES30.glGenFramebuffers(1, ids, 0)
        fbo = ids[0]
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
        GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, texture, 0)
        val status = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        if (status != GLES30.GL_FRAMEBUFFER_COMPLETE) throw GlException("Framebuffer unvollständig: 0x${Integer.toHexString(status)}")
    }

    fun bind() {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
        GLES30.glViewport(0, 0, width, height)
    }

    fun release() {
        GLES30.glDeleteFramebuffers(1, intArrayOf(fbo), 0)
        Gl.deleteTexture(texture)
    }
}

/** Wiederverwendbare Flächen je Größe (Zwischenergebnisse der Effektpässe). */
class FramebufferPool {
    private val free = HashMap<Long, ArrayDeque<Framebuffer>>()
    private val all = ArrayList<Framebuffer>()

    fun obtain(width: Int, height: Int): Framebuffer {
        val key = (width.toLong() shl 32) or height.toLong()
        free[key]?.removeFirstOrNull()?.let { return it }
        return Framebuffer(width, height).also { all += it }
    }

    fun recycle(fb: Framebuffer) {
        val key = (fb.width.toLong() shl 32) or fb.height.toLong()
        free.getOrPut(key) { ArrayDeque() }.addLast(fb)
    }

    /** Alles freigeben, was nicht in Benutzung ist, wenn sich Größen ändern. */
    fun trim(maxFree: Int = 8) {
        val total = free.values.sumOf { it.size }
        if (total <= maxFree) return
        free.values.forEach { queue -> queue.forEach { it.release(); all.remove(it) } }
        free.clear()
    }

    fun release() {
        all.forEach { it.release() }
        all.clear()
        free.clear()
    }
}
