package com.tingeltangel.videoeditor.engine.android.video

import android.opengl.GLES11Ext
import android.opengl.GLES30
import com.tingeltangel.videoeditor.core.model.ClipLook
import com.tingeltangel.videoeditor.core.model.ClipMask
import com.tingeltangel.videoeditor.core.model.MaskGeometry
import com.tingeltangel.videoeditor.core.model.MaskMode
import com.tingeltangel.videoeditor.core.model.Mat3
import com.tingeltangel.videoeditor.core.model.TrackingGeometry
import com.tingeltangel.videoeditor.core.model.ClipTransform
import com.tingeltangel.videoeditor.core.model.ColorParam
import com.tingeltangel.videoeditor.core.model.CutoutSettings
import com.tingeltangel.videoeditor.core.model.CutoutShading
import com.tingeltangel.videoeditor.core.motion.Box
import com.tingeltangel.videoeditor.core.motion.SoftMask
import com.tingeltangel.videoeditor.core.model.ResolvedTransition
import com.tingeltangel.videoeditor.core.model.TransitionType
import com.tingeltangel.videoeditor.core.model.VideoEffect
import com.tingeltangel.videoeditor.core.model.VideoEffectType
import com.tingeltangel.videoeditor.engine.api.video.ColorPipeline
import com.tingeltangel.videoeditor.engine.api.video.EffectScale
import com.tingeltangel.videoeditor.engine.api.video.GradeSetup
import com.tingeltangel.videoeditor.engine.api.video.LutLibrary
import java.nio.FloatBuffer
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Bildverarbeitung einer Ebene auf der GPU und Zusammensetzen ins Ausgabebild:
 *
 * Quelle (Video-OES/Bitmap) → Fläche in Ausgabegröße → Farbkorrektur (ein Shader aus den aktiven
 * Stufen der Farb-Pipeline) → Schärfe → Effekte in Listenreihenfolge (je 1–3 Pässe) →
 * Masken (Alpha, [buildMask]) → Komposition mit Position/Drehung/Größe, Vignette und Deckkraft.
 *
 * Nur auf dem GL-Thread benutzen.
 */
class VideoCompositor(luts: LutLibrary?) {
    private val lutCache = HashMap<String, com.tingeltangel.videoeditor.core.model.CubeLut?>()
    private val luts = LutLibrary { id -> lutCache.getOrPut(id) { runCatching { luts?.lut(id) }.getOrNull() } }
    private val textures = TextureCache()
    private val pool = FramebufferPool()
    private val fullQuad: FloatBuffer = Gl.floatBuffer(floatArrayOf(-1f, -1f, 0f, 0f, 1f, -1f, 1f, 0f, -1f, 1f, 0f, 1f, 1f, 1f, 1f, 1f))
    private val layerQuad: FloatBuffer = Gl.floatBuffer(FloatArray(16))
    private val setups = object : LinkedHashMap<ClipLook, GradeSetup>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<ClipLook, GradeSetup>?) = size > 48
    }
    private val gradePrograms = HashMap<String, GlProgram>()

    private val inputOes = GlProgram(GlShaders.VERTEX_OES, GlShaders.INPUT_OES)
    private val inputBitmap = GlProgram(GlShaders.VERTEX, GlShaders.INPUT_BITMAP)
    private val blur = GlProgram(GlShaders.VERTEX, GlShaders.BLUR)
    private val motion = GlProgram(GlShaders.VERTEX, GlShaders.MOTION_BLUR)
    private val bright = GlProgram(GlShaders.VERTEX, GlShaders.BRIGHT_PASS)
    private val glowCombine = GlProgram(GlShaders.VERTEX, GlShaders.GLOW_COMBINE)
    private val sharpen = GlProgram(GlShaders.VERTEX, GlShaders.SHARPEN)
    private val chroma = GlProgram(GlShaders.VERTEX, GlShaders.CHROMATIC)
    private val rgbSplit = GlProgram(GlShaders.VERTEX, GlShaders.RGB_SPLIT)
    private val blackWhite = GlProgram(GlShaders.VERTEX, GlShaders.BLACK_WHITE)
    private val sepia = GlProgram(GlShaders.VERTEX, GlShaders.SEPIA)
    private val grain = GlProgram(GlShaders.VERTEX, GlShaders.GRAIN)
    private val composite = GlProgram(GlShaders.VERTEX, GlShaders.COMPOSITE)
    private val transition = GlProgram(GlShaders.VERTEX, GlShaders.TRANSITION)
    private val textOverlay = GlProgram(GlShaders.VERTEX, GlShaders.TEXT_OVERLAY)
    private val maskInput = GlProgram(GlShaders.VERTEX, GlShaders.MASK_INPUT)
    private val inputOesStab = GlProgram(GlShaders.VERTEX_OES_STAB, GlShaders.INPUT_OES_STAB)
    private val inputBitmapStab = GlProgram(GlShaders.VERTEX, GlShaders.INPUT_BITMAP_STAB)
    private val compositeProj = GlProgram(GlShaders.VERTEX_PROJ, GlShaders.COMPOSITE)
    private val textProj = GlProgram(GlShaders.VERTEX_PROJ, GlShaders.TEXT_OVERLAY)
    private val occlusionPlace = GlProgram(GlShaders.VERTEX, GlShaders.OCCLUSION_PLACE)
    private val projQuad: FloatBuffer = Gl.floatBuffer(FloatArray(20))
    private val maskCombine = GlProgram(GlShaders.VERTEX, GlShaders.MASK_COMBINE)
    private val maskRaster = MaskRaster()
    private val cutoutSample = GlProgram(GlShaders.VERTEX, GlShaders.CUTOUT_SAMPLE)
    private val cutoutRefine = GlProgram(GlShaders.VERTEX, GlShaders.CUTOUT_REFINE)
    private val cutoutShape = GlProgram(GlShaders.VERTEX, GlShaders.CUTOUT_SHAPE)
    private val cutoutFinal = GlProgram(GlShaders.VERTEX, GlShaders.CUTOUT_FINAL)
    private val checker = GlProgram(GlShaders.VERTEX, GlShaders.CHECKER)

    /** Hochgeladene Objektmasken (Schlüssel Datei#Bild → Textur), wenige zuletzt benutzte. */
    private val cutoutTextures = object : LinkedHashMap<String, Int>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Int>): Boolean {
            if (size > 6) { Gl.deleteTexture(eldest.value); return true }
            return false
        }
    }

    /** Freigestellte Ebenen im letzten Bild und insgesamt (Tests, Statistik). */
    var cutoutLayers = 0
        private set
    var cutoutLayersTotal = 0
        private set

    /** Stabilisierte bzw. an ein Tracking gekoppelte Ebenen und Verdeckungen insgesamt (Tests, Statistik). */
    var stabilizedLayers = 0
        private set
    var trackedLayers = 0
        private set
    var occludedFrames = 0
        private set

    /** Maskierte Ebenen im letzten Bild und Rasterungen insgesamt (Tests, Statistik). */
    var maskedLayers = 0
        private set
    val maskRasterCount: Int get() = maskRaster.rasterCount

    /** Anzahl der GPU-Pässe des letzten Bilds (Statistik/Tests). */
    var passes = 0
        private set

    fun beginFrame() {
        passes = 0
        maskedLayers = 0
        cutoutLayers = 0
    }

    /** LUT-Daten neu laden (nach Import/Löschen). */
    fun invalidateLuts() {
        lutCache.clear()
        setups.clear()
    }

    /**
     * Farbstufen hängen nur von der Farbkorrektur ab – Schlüssel ohne Effekte und Transformation,
     * damit animierte Clips (neuer Look in jedem Bild) den Cache nicht ständig neu füllen.
     */
    fun setupFor(look: ClipLook): GradeSetup {
        val key = if (look.effects.isEmpty() && look.transform.isNeutral && look.masks.isEmpty()) look else look.copy(effects = emptyList(), transform = ClipTransform(), masks = emptyList())
        return setups.getOrPut(key) { GradeSetup(key, luts) }
    }

    private fun draw(buffer: FloatBuffer) {
        buffer.position(0)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 16, buffer)
        buffer.position(2)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 2, GLES30.GL_FLOAT, false, 16, buffer)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        passes++
    }

    /** Viereck mit homogenen Koordinaten (x, y, w, u, v) zeichnen – perspektivisch korrekt. */
    private fun drawProjective(buffer: FloatBuffer) {
        buffer.position(0)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 20, buffer)
        buffer.position(3)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 2, GLES30.GL_FLOAT, false, 20, buffer)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        passes++
    }

    /**
     * Ecken [rest] (Ausgabepixel, y nach unten: oben links, oben rechts, unten rechts, unten links)
     * mit der Homographie [g] abbilden und als homogene Eckpunkte ablegen. false, wenn eine Ecke
     * hinter die Kamera fiele (dann wird nicht gezeichnet).
     */
    private fun fillProjQuad(rest: DoubleArray, g: Mat3, outW: Int, outH: Int): Boolean {
        val order = intArrayOf(3, 2, 0, 1) // Streifen: unten links, unten rechts, oben links, oben rechts
        val uv = arrayOf(floatArrayOf(0f, 0f), floatArrayOf(1f, 0f), floatArrayOf(0f, 1f), floatArrayOf(1f, 1f))
        val data = FloatArray(20)
        for (i in 0..3) {
            val c = order[i]
            val h = g.mapHomogeneous(rest[c * 2], rest[c * 2 + 1])
            val w = h[2]
            if (!(w > 1e-9) || !h[0].isFinite() || !h[1].isFinite()) return false
            data[i * 5] = (h[0] * 2 / outW - w).toFloat()
            data[i * 5 + 1] = (w - h[1] * 2 / outH).toFloat()
            data[i * 5 + 2] = w.toFloat()
            data[i * 5 + 3] = uv[i][0]
            data[i * 5 + 4] = uv[i][1]
        }
        projQuad.position(0)
        projQuad.put(data)
        return true
    }

    /** Eingangsbild-Ecken einer Ebene im Ausgabebild (Lage, Größe, Drehung aus [t]). */
    private fun restCorners(w: Float, h: Float, t: ClipTransform, outW: Int, outH: Int): DoubleArray =
        TrackingGeometry.rect(outW * (0.5 + t.positionX), outH * (0.5 - t.positionY), (w * t.scale).toDouble(), (h * t.scale).toDouble(), t.rotation.toDouble())

    private fun occlusionUniforms(program: GlProgram, occlusion: Int, outW: Int, outH: Int) {
        if (occlusion != 0) program.texture("uOcclude", GLES30.GL_TEXTURE_2D, occlusion, 2)
        else program.texture("uOcclude", GLES30.GL_TEXTURE_2D, blankTexture(), 2)
        program.int("uUseOcclude", if (occlusion != 0) 1 else 0)
        program.vec2("uOutSize", outW.toFloat(), outH.toFloat())
    }

    /** Ein Pass: [program] liest [input] und schreibt in eine neue Fläche gleicher Größe. */
    private inline fun pass(program: GlProgram, input: Framebuffer, setUniforms: (GlProgram) -> Unit): Framebuffer {
        val out = pool.obtain(input.width, input.height)
        out.bind()
        program.use()
        program.texture("uTex", GLES30.GL_TEXTURE_2D, input.texture, 0)
        program.vec2("uTexel", 1f / input.width, 1f / input.height)
        setUniforms(program)
        draw(fullQuad)
        return out
    }

    private fun replace(old: Framebuffer, new: Framebuffer): Framebuffer {
        pool.recycle(old)
        return new
    }

    /**
     * Liest das aktuelle Bild von [source] auf [w]×[h] skaliert (linear gefiltert) als RGBA nach [out]
     * – unten beginnend (GL-Ausrichtung), ohne Look. Für die Bildinterpolation.
     */
    fun readFrame(source: FrameSource, w: Int, h: Int, out: java.nio.ByteBuffer) {
        GLES30.glDisable(GLES30.GL_BLEND)
        val fb = pool.obtain(w, h)
        fb.bind()
        if (source.isExternal) {
            inputOes.use()
            inputOes.texture("uTex", GLES11Ext.GL_TEXTURE_EXTERNAL_OES, source.texture, 0)
            inputOes.mat4("uTexMatrix", source.texMatrix)
        } else {
            inputBitmap.use()
            inputBitmap.texture("uTex", GLES30.GL_TEXTURE_2D, source.texture, 0)
        }
        draw(fullQuad)
        out.position(0)
        GLES30.glPixelStorei(GLES30.GL_PACK_ALIGNMENT, 1)
        GLES30.glReadPixels(0, 0, w, h, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, out)
        Gl.check("Bild auslesen")
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        pool.recycle(fb)
        out.position(0)
    }

    /**
     * Liest den Ausschnitt [crop] (normiert x0, y0, x1, y1 im Quellbild, y nach unten) des aktuellen
     * Videobilds von [source] in voller Quellauflösung abgetastet auf [w]×[h] als RGBA nach [out] –
     * unten beginnend (GL-Ausrichtung). Für die Segmentierung: das Objekt wird groß und scharf gesehen.
     */
    fun readFrameRegion(source: FrameSource, crop: Box, w: Int, h: Int, out: java.nio.ByteBuffer) {
        GLES30.glDisable(GLES30.GL_BLEND)
        val fb = pool.obtain(w, h)
        fb.bind()
        // Textur-Koordinaten (GL: t nach oben) des Ausschnitts, dann die Matrix der SurfaceTexture
        val region = floatArrayOf(
            crop.width, 0f, 0f, 0f,
            0f, crop.height, 0f, 0f,
            0f, 0f, 1f, 0f,
            crop.x0, 1f - crop.y1, 0f, 1f,
        )
        if (source.isExternal) {
            val m = FloatArray(16)
            android.opengl.Matrix.multiplyMM(m, 0, source.texMatrix, 0, region, 0)
            inputOes.use()
            inputOes.texture("uTex", GLES11Ext.GL_TEXTURE_EXTERNAL_OES, source.texture, 0)
            inputOes.mat4("uTexMatrix", m)
            draw(fullQuad)
        } else {
            // Bitmap (Zeile 0 oben): über die Stabilisierungs-Variante mit Ausschnitt-Matrix
            inputBitmapStab.use()
            inputBitmapStab.texture("uTex", GLES30.GL_TEXTURE_2D, source.texture, 0)
            inputBitmapStab.mat3("uStab", floatArrayOf(crop.width, 0f, 0f, 0f, crop.height, 0f, crop.x0, 1f - crop.y1, 1f))
            draw(fullQuad)
        }
        out.position(0)
        GLES30.glPixelStorei(GLES30.GL_PACK_ALIGNMENT, 1)
        GLES30.glReadPixels(0, 0, w, h, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, out)
        Gl.check("Ausschnitt auslesen")
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        pool.recycle(fb)
        out.position(0)
    }

    /**
     * Objektmaske eines Bilds für die Freistellung: [key] eindeutig je gespeicherter Maske (Datei#Bild),
     * [crop] Ausschnitt (normiert, y nach unten), [mask] null = Objekt in diesem Bild nicht sichtbar.
     */
    class CutoutLayer(val key: String, val crop: Box, val mask: SoftMask?, val settings: CutoutSettings)

    private fun cutoutTexture(layer: CutoutLayer): Int {
        cutoutTextures[layer.key]?.let { return it }
        val m = layer.mask ?: return 0
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + 13)
        val tex = Gl.createTexture()
        GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1)
        val buf = java.nio.ByteBuffer.allocateDirect(m.data.size).order(java.nio.ByteOrder.nativeOrder())
        buf.put(m.data).position(0)
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_R8, m.width, m.height, 0, GLES30.GL_RED, GLES30.GL_UNSIGNED_BYTE, buf)
        GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 4)
        Gl.check("Objektmaske hochladen")
        cutoutTextures[layer.key] = tex
        return tex
    }

    /**
     * Deckung der Freistellung in Ebenengröße (GL-Ausrichtung): Maske abtasten (über [stab] korrekt
     * zur Quelle), weichzeichnen und Schwelle (Glätten, Erweitern/Verkleinern, Kontrast), Kanten am
     * Bild [image] verfeinern, weiche Kante. Werte aus [CutoutShading] – relativ zur Ebenenhöhe,
     * daher in Vorschau und Export gleich.
     */
    private fun buildCutout(layer: CutoutLayer, image: Framebuffer, lw: Int, lh: Int, stab: Mat3?): Framebuffer {
        val tex = cutoutTexture(layer)
        val m = layer.mask
        val upsample = if (m == null) 1f else layer.crop.height * lh / m.height
        val shading = CutoutShading.of(layer.settings, lh, upsample)
        var cov = pool.obtain(lw, lh)
        cov.bind()
        cutoutSample.use()
        cutoutSample.texture("uTex", GLES30.GL_TEXTURE_2D, if (tex != 0) tex else blankTexture(), 0)
        cutoutSample.vec2("uTexel", 1f / lw, 1f / lh)
        cutoutSample.vec4("uCrop", layer.crop.x0, layer.crop.y0, layer.crop.x1, layer.crop.y1)
        cutoutSample.mat3("uStab", (stab ?: Mat3.IDENTITY).toGlColumnMajor())
        cutoutSample.int("uHas", if (tex != 0) 1 else 0)
        draw(fullQuad)
        if (tex == 0) return cov
        if (shading.blurSigma > 0f) cov = replace(cov, gaussian(cov, shading.blurSigma))
        if (shading.refineAmount > 0f) {
            cov = replace(cov, pass(cutoutRefine, cov) { p ->
                p.texture("uImage", GLES30.GL_TEXTURE_2D, image.texture, 1)
                p.float("uRadius", shading.refineRadius)
                p.float("uAmount", shading.refineAmount)
            })
        }
        cov = replace(cov, pass(cutoutShape, cov) { p ->
            p.float("uThreshold", shading.threshold)
            p.float("uWidth", shading.width)
        })
        if (shading.featherSigma >= 0.3f) cov = replace(cov, gaussian(cov, shading.featherSigma))
        return cov
    }

    /** Schachbrett als Hintergrund (zeigt durchsichtige Bereiche), Feldgröße relativ zur Bildhöhe. */
    fun drawChecker(outW: Int, outH: Int, targetFbo: Int) {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, targetFbo)
        GLES30.glViewport(0, 0, outW, outH)
        GLES30.glDisable(GLES30.GL_BLEND)
        checker.use()
        checker.float("uCell", max(4f, outH / 24f))
        draw(fullQuad)
    }

    /** Deckkraft der Freistellung und Verrechnung mit den übrigen Masken [prev]. */
    private fun finishCutout(cov: Framebuffer, prev: Framebuffer?, opacity: Float): Framebuffer {
        val out = pass(cutoutFinal, cov) { p ->
            p.texture("uPrev", GLES30.GL_TEXTURE_2D, prev?.texture ?: blankTexture(), 1)
            p.int("uUsePrev", if (prev != null) 1 else 0)
            p.float("uOpacity", opacity)
        }
        pool.recycle(cov)
        prev?.let { pool.recycle(it) }
        return out
    }

    /**
     * Zeichnet eine Ebene in den gebundenen Ziel-Framebuffer [targetFbo] (Größe [outW]×[outH]).
     * [frameIndex] variiert das Filmkorn von Bild zu Bild.
     */
    fun drawLayer(
        source: FrameSource,
        look: ClipLook,
        outW: Int,
        outH: Int,
        targetFbo: Int,
        frameIndex: Long,
        /** Stabilisierung: Ebenen-UV → Quell-UV (y nach unten), null = keine. */
        stab: Mat3? = null,
        /** Tracking-Kopplung: Ausgabebild → Ausgabebild (perspektivisch), null = keine. */
        motion: Mat3? = null,
        /** Verdeckung durch den Vordergrund (Textur in Ausgabegröße, 0 = keine). */
        occlusion: Int = 0,
        /** Automatisches Ausschneiden: Objektmaske dieses Bilds, null = keine. */
        cutout: CutoutLayer? = null,
    ) {
        GLES30.glDisable(GLES30.GL_BLEND)
        val fit = min(outW / source.width.toFloat(), outH / source.height.toFloat())
        val lw = max(1, (source.width * fit).roundToInt()).coerceAtMost(MAX_LAYER)
        val lh = max(1, (source.height * fit).roundToInt()).coerceAtMost(MAX_LAYER)
        val scale = outH / EffectScale.REFERENCE_HEIGHT

        // 1. Quelle in eine Fläche (GL-Ausrichtung), bei Stabilisierung korrigiert abgetastet
        var current = pool.obtain(lw, lh)
        current.bind()
        if (stab != null) {
            GLES30.glClearColor(0f, 0f, 0f, 0f)
            GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
            // Matrix in GL-Ausrichtung (v nach oben): F·M·F mit F(u, v) = (u, 1 − v)
            val flip = Mat3.of(1.0, 0.0, 0.0, 0.0, -1.0, 1.0, 0.0, 0.0, 1.0)
            val glStab = (flip * stab * flip).toGlColumnMajor()
            if (source.isExternal) {
                inputOesStab.use()
                inputOesStab.texture("uTex", GLES11Ext.GL_TEXTURE_EXTERNAL_OES, source.texture, 0)
                inputOesStab.mat4("uTexMatrix", source.texMatrix)
                inputOesStab.mat3("uStab", glStab)
            } else {
                inputBitmapStab.use()
                inputBitmapStab.texture("uTex", GLES30.GL_TEXTURE_2D, source.texture, 0)
                inputBitmapStab.mat3("uStab", glStab)
            }
            stabilizedLayers++
        } else if (source.isExternal) {
            inputOes.use()
            inputOes.texture("uTex", GLES11Ext.GL_TEXTURE_EXTERNAL_OES, source.texture, 0)
            inputOes.mat4("uTexMatrix", source.texMatrix)
        } else {
            inputBitmap.use()
            inputBitmap.texture("uTex", GLES30.GL_TEXTURE_2D, source.texture, 0)
        }
        draw(fullQuad)

        // 2. Farbkorrektur in einem Pass
        val setup = setupFor(look)
        if (setup.activeStages.isNotEmpty()) {
            val program = gradePrograms.getOrPut(ColorPipeline.key(setup.activeStages)) {
                GlProgram(GlShaders.VERTEX, ColorPipeline.fragmentShader(setup.activeStages), textures)
            }
            current = replace(current, pass(program, current) { p -> setup.activeStages.forEach { it.bind(setup, p) } })
        }

        // 3. Schärfe (Korrektur-Regler)
        val sharpness = look.adjust[ColorParam.SHARPNESS]
        if (sharpness > 0f) {
            current = replace(current, pass(sharpen, current) { p ->
                p.float("uAmount", sharpness / 100f * 1.5f)
                p.float("uRadius", max(0.75f, scale))
            })
        }

        // 3b. Automatisches Ausschneiden: Deckung aus der Objektmaske, Kanten am (farbkorrigierten)
        // Bild vor den Effekten verfeinert
        val cutoutCov = cutout?.let { buildCutout(it, current, lw, lh, stab) }

        // 4. Effekte in Listenreihenfolge
        for (effect in look.effects) {
            if (!effect.isActive) continue
            current = applyEffect(effect, current, scale, frameIndex)
        }

        // 5. Masken: Deckung je Bildpunkt der Ebene (vor dem Binden des Ziels – eigene Pässe)
        var mask = if (look.hasMasks) buildMask(look.masks, lw, lh) else null
        if (mask != null) maskedLayers++
        if (cutoutCov != null) {
            mask = finishCutout(cutoutCov, mask, cutout.settings.opacity.coerceIn(0f, 1f))
            cutoutLayers++
            cutoutLayersTotal++
        }

        // 6. Komposition
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, targetFbo)
        GLES30.glViewport(0, 0, outW, outH)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        val t = look.transform
        val projective = motion != null && fillProjQuad(restCorners(lw.toFloat(), lh.toFloat(), t, outW, outH), motion, outW, outH)
        if (motion != null && !projective) {
            // Ecke hinter der Kamera: Ebene in diesem Bild nicht sichtbar
            GLES30.glDisable(GLES30.GL_BLEND)
            pool.recycle(current)
            mask?.let { pool.recycle(it) }
            return
        }
        if (!projective) fillLayerQuad(lw * t.scale, lh * t.scale, t.rotation, outW / 2f + t.positionX * outW, outH / 2f + t.positionY * outH, outW, outH)
        val program = if (projective) compositeProj else composite
        program.use()
        program.texture("uTex", GLES30.GL_TEXTURE_2D, current.texture, 0)
        program.vec2("uTexel", 1f / current.width, 1f / current.height)
        program.float("uOpacity", t.opacity)
        program.float("uVignette", look.adjust[ColorParam.VIGNETTE] / 100f)
        program.texture("uMask", GLES30.GL_TEXTURE_2D, mask?.texture ?: blankTexture(), 1)
        program.int("uUseMask", if (mask != null) 1 else 0)
        occlusionUniforms(program, occlusion, outW, outH)
        if (projective) { drawProjective(projQuad); trackedLayers++ } else draw(layerQuad)
        GLES30.glDisable(GLES30.GL_BLEND)
        pool.recycle(current)
        mask?.let { pool.recycle(it) }
    }

    /**
     * Alle aktiven Masken einer Ebene zu einer Deckungsfläche (Wert in allen Kanälen, GL-Ausrichtung)
     * verrechnen: Form rastern (zwischengespeichert), weiche Kante als Gauß-Weichzeichnung auf der
     * GPU, Härte/Umkehren/Deckkraft/Modus im Kombinations-Pass. null = keine aktive Maske.
     */
    private fun buildMask(masks: List<ClipMask>, lw: Int, lh: Int): Framebuffer? {
        val active = masks.filter { it.enabled && !it.occluder }
        if (active.isEmpty()) return null
        val f = min(1f, MaskRaster.MAX_SIZE / max(lw, lh).toFloat())
        val mw = max(1, (lw * f).roundToInt())
        val mh = max(1, (lh * f).roundToInt())
        // Beginnt die Kette mit Abziehen oder Schnittmenge, ist zunächst alles sichtbar
        val init = if (active.first().mode == MaskMode.ADD) 0f else 1f
        var acc: Framebuffer? = null
        for (m in active) {
            val shape = maskRaster.texture(m, mw, mh)
            var coverage = pool.obtain(mw, mh)
            coverage.bind()
            maskInput.use()
            maskInput.texture("uTex", GLES30.GL_TEXTURE_2D, shape, 0)
            draw(fullQuad)
            val sigmaPx = MaskGeometry.sigma(m.feather) * mh
            if (sigmaPx >= 0.3f) coverage = replace(coverage, gaussian(coverage, sigmaPx))
            val out = pool.obtain(mw, mh)
            out.bind()
            maskCombine.use()
            maskCombine.texture("uTex", GLES30.GL_TEXTURE_2D, coverage.texture, 0)
            maskCombine.texture("uAcc", GLES30.GL_TEXTURE_2D, acc?.texture ?: blankTexture(), 1)
            maskCombine.int("uFirst", if (acc == null) 1 else 0)
            maskCombine.float("uInit", init)
            maskCombine.int("uMode", m.mode.ordinal)
            maskCombine.int("uInvert", if (m.inverted) 1 else 0)
            // Ohne weiche Kante bleibt die Kantenglättung der Rasterung unangetastet
            maskCombine.float("uHardK", if (m.feather > 0f) 1f / max(0.02f, 1f - m.hardness.coerceIn(0f, 1f) * 0.98f) else 1f)
            maskCombine.float("uOpacity", m.opacity.coerceIn(0f, 1f))
            draw(fullQuad)
            pool.recycle(coverage)
            acc?.let { pool.recycle(it) }
            acc = out
        }
        return acc
    }

    /**
     * Legt eine fertige Textur ([texture], [w] × [h] Pixel, vormultipliziert) mit Position,
     * Größe, Drehung und Deckkraft aus [t] über das Bild – für Texte und Untertitel.
     */
    fun drawOverlay(texture: Int, w: Int, h: Int, t: ClipTransform, outW: Int, outH: Int, targetFbo: Int, motion: Mat3? = null, occlusion: Int = 0) {
        if (t.opacity <= 0f) return
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, targetFbo)
        GLES30.glViewport(0, 0, outW, outH)
        val projective = motion != null && fillProjQuad(restCorners(w.toFloat(), h.toFloat(), t, outW, outH), motion, outW, outH)
        if (motion != null && !projective) return
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        if (!projective) fillLayerQuad(w * t.scale, h * t.scale, t.rotation, outW / 2f + t.positionX * outW, outH / 2f + t.positionY * outH, outW, outH)
        val program = if (projective) textProj else textOverlay
        program.use()
        program.texture("uTex", GLES30.GL_TEXTURE_2D, texture, 0)
        program.float("uOpacity", t.opacity.coerceIn(0f, 1f))
        occlusionUniforms(program, occlusion, outW, outH)
        if (projective) { drawProjective(projQuad); trackedLayers++ } else draw(layerQuad)
        GLES30.glDisable(GLES30.GL_BLEND)
    }

    /**
     * Verdeckungsmasken ([ClipMask.occluder]) eines Clips als Deckungsfläche im Ausgabebild: Masken
     * in der Ebene des Clips rastern (wie normale Masken: Form, weiche Kante, Deckkraft) und mit Lage,
     * Größe und Drehung des Clips ins Ausgabebild setzen. Aufrufer gibt die Fläche mit
     * [recycleOcclusion] zurück. null = keine aktive Verdeckungsmaske.
     */
    fun buildOcclusion(masks: List<ClipMask>, sourceAspect: Float, t: ClipTransform, outW: Int, outH: Int): Framebuffer? {
        val active = masks.filter { it.enabled && it.occluder }.map { it.copy(occluder = false) }
        if (active.isEmpty()) return null
        val fit = min(outW / sourceAspect, outH.toFloat())
        val lw = max(1, (fit * sourceAspect).roundToInt()).coerceAtMost(MAX_LAYER)
        val lh = max(1, fit.roundToInt()).coerceAtMost(MAX_LAYER)
        val coverage = buildMask(active, lw, lh) ?: return null
        val out = pool.obtain(outW, outH)
        out.bind()
        GLES30.glClearColor(0f, 0f, 0f, 0f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
        GLES30.glDisable(GLES30.GL_BLEND)
        fillLayerQuad(lw * t.scale, lh * t.scale, t.rotation, outW / 2f + t.positionX * outW, outH / 2f + t.positionY * outH, outW, outH)
        occlusionPlace.use()
        occlusionPlace.texture("uTex", GLES30.GL_TEXTURE_2D, coverage.texture, 0)
        draw(layerQuad)
        pool.recycle(coverage)
        occludedFrames++
        return out
    }

    fun recycleOcclusion(fb: Framebuffer) = pool.recycle(fb)

    /** Eine Seite eines Übergangs: Quelle mit Look, durchsichtig (null) oder schwarz. */
    class BlendSide(val source: FrameSource?, val look: ClipLook, val black: Boolean, val stab: Mat3? = null, val motion: Mat3? = null, val cutout: CutoutLayer? = null)

    /**
     * Übergang auf einer Spur: beide Seiten werden vollständig (mit Farbe, Effekten, Transformation)
     * in je eine durchsichtige Fläche in Ausgabegröße gezeichnet und dann vom Übergangs-Shader
     * gemischt und über die Ebenen darunter gelegt.
     */
    fun drawTransition(
        from: BlendSide,
        to: BlendSide,
        resolved: ResolvedTransition,
        progress: Float,
        outW: Int,
        outH: Int,
        targetFbo: Int,
        frameIndex: Long,
    ) {
        fun layer(side: BlendSide): Framebuffer? {
            val source = side.source ?: return null
            val fb = pool.obtain(outW, outH)
            fb.bind()
            GLES30.glClearColor(0f, 0f, 0f, 0f)
            GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
            drawLayer(source, side.look, outW, outH, fb.fbo, frameIndex, side.stab, side.motion, cutout = side.cutout)
            return fb
        }
        val a = layer(from)
        val b = layer(to)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, targetFbo)
        GLES30.glViewport(0, 0, outW, outH)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        val t = resolved.transition
        val type = t.type
        val angle = t.value("angle") * PI.toFloat() / 180f
        transition.use()
        transition.texture("uA", GLES30.GL_TEXTURE_2D, a?.texture ?: blankTexture(), 0)
        transition.texture("uB", GLES30.GL_TEXTURE_2D, b?.texture ?: blankTexture(), 1)
        transition.vec2("uTexel", 1f / outW, 1f / outH)
        transition.float("uP", progress)
        transition.int(
            "uType",
            when (type) {
                TransitionType.CROSS_DISSOLVE, TransitionType.FADE_IN, TransitionType.FADE_OUT -> 0
                TransitionType.DIP_TO_BLACK, TransitionType.DIP_TO_WHITE -> 1
                TransitionType.WIPE -> 2
                TransitionType.SLIDE -> 3
                TransitionType.ZOOM -> 4
                TransitionType.BLUR -> 5
            },
        )
        transition.vec2("uDir", cos(angle), sin(angle))
        transition.float("uSoft", t.value("softness") / 100f * 0.25f)
        transition.float("uPush", t.value("push"))
        transition.float("uZoom", t.value("strength") / 100f)
        transition.float("uBlur", t.value("radius") * outH / EffectScale.REFERENCE_HEIGHT)
        transition.int("uABlack", if (from.black) 1 else 0)
        transition.int("uBBlack", if (to.black) 1 else 0)
        transition.int("uAEmpty", if (a == null) 1 else 0)
        transition.int("uBEmpty", if (b == null) 1 else 0)
        val white = if (type == TransitionType.DIP_TO_WHITE) 1f else 0f
        transition.vec3("uDip", white, white, white)
        draw(fullQuad)
        GLES30.glDisable(GLES30.GL_BLEND)
        a?.let { pool.recycle(it) }
        b?.let { pool.recycle(it) }
    }

    private var blank = 0

    /** 1×1 durchsichtig – Platzhalter für eine fehlende Seite. */
    private fun blankTexture(): Int {
        if (blank == 0) {
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + 14)
            blank = Gl.createTexture()
            val buffer = java.nio.ByteBuffer.allocateDirect(4).order(java.nio.ByteOrder.nativeOrder())
            GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, 1, 1, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, buffer)
        }
        return blank
    }

    /** Eckpunkte (unten links, unten rechts, oben links, oben rechts) mit Drehung im Uhrzeigersinn. */
    private fun fillLayerQuad(w: Float, h: Float, rotationDeg: Float, cx: Float, cy: Float, outW: Int, outH: Int) {
        val a = -rotationDeg * PI.toFloat() / 180f
        val c = cos(a)
        val s = sin(a)
        val corners = arrayOf(floatArrayOf(-w / 2, -h / 2, 0f, 0f), floatArrayOf(w / 2, -h / 2, 1f, 0f), floatArrayOf(-w / 2, h / 2, 0f, 1f), floatArrayOf(w / 2, h / 2, 1f, 1f))
        val data = FloatArray(16)
        corners.forEachIndexed { i, (x, y, u, v) ->
            val px = cx + x * c - y * s
            val py = cy + x * s + y * c
            data[i * 4] = px / outW * 2f - 1f
            data[i * 4 + 1] = py / outH * 2f - 1f
            data[i * 4 + 2] = u
            data[i * 4 + 3] = v
        }
        layerQuad.position(0)
        layerQuad.put(data)
    }

    private fun gaussian(input: Framebuffer, sigmaPx: Float): Framebuffer {
        val sigma = max(0.3f, sigmaPx)
        val reach = ceil(3f * sigma)
        val step = max(1f, reach / 64f)
        val radius = ceil(reach / step).toInt().coerceIn(1, 64)
        val horizontal = pass(blur, input) { p ->
            p.vec2("uDir", 1f, 0f); p.float("uSigma", sigma); p.int("uRadius", radius); p.float("uStep", step)
        }
        val vertical = pass(blur, horizontal) { p ->
            p.vec2("uDir", 0f, 1f); p.float("uSigma", sigma); p.int("uRadius", radius); p.float("uStep", step)
        }
        pool.recycle(horizontal)
        return vertical
    }

    private fun applyEffect(effect: VideoEffect, input: Framebuffer, scale: Float, frameIndex: Long): Framebuffer {
        fun v(key: String) = effect.value(key)
        return when (effect.type) {
            VideoEffectType.GAUSSIAN_BLUR -> replace(input, gaussian(input, v("radius") * scale / 2f))
            VideoEffectType.MOTION_BLUR -> {
                val length = v("length") * scale
                val angle = v("angle") * PI.toFloat() / 180f
                replace(input, pass(motion, input) { p ->
                    p.vec2("uOffset", cos(angle) * length, sin(angle) * length)
                    p.int("uSamples", ceil(length).toInt().coerceIn(2, 64))
                })
            }
            VideoEffectType.GLOW -> {
                val highlights = pass(bright, input) { p -> p.float("uThreshold", v("threshold") / 100f) }
                val blurred = gaussian(highlights, v("radius") * scale / 2f)
                pool.recycle(highlights)
                val out = pool.obtain(input.width, input.height)
                out.bind()
                glowCombine.use()
                glowCombine.texture("uTex", GLES30.GL_TEXTURE_2D, input.texture, 0)
                glowCombine.texture("uGlow", GLES30.GL_TEXTURE_2D, blurred.texture, 1)
                glowCombine.vec2("uTexel", 1f / input.width, 1f / input.height)
                glowCombine.float("uIntensity", v("intensity") / 100f)
                draw(fullQuad)
                pool.recycle(blurred)
                replace(input, out)
            }
            VideoEffectType.FILM_GRAIN -> replace(input, pass(grain, input) { p ->
                p.float("uAmount", v("amount") / 100f)
                p.float("uSize", max(1f, v("size") * scale))
                p.float("uSeed", (frameIndex % 997) * 0.6180339f)
            })
            VideoEffectType.SHARPEN -> replace(input, pass(sharpen, input) { p ->
                p.float("uAmount", v("amount") / 100f)
                p.float("uRadius", max(0.5f, v("radius") * scale))
            })
            VideoEffectType.CHROMATIC_ABERRATION -> replace(input, pass(chroma, input) { p -> p.float("uAmount", v("amount") / 100f * 0.02f) })
            VideoEffectType.RGB_SPLIT -> {
                val offset = v("offset") * scale
                val angle = v("angle") * PI.toFloat() / 180f
                replace(input, pass(rgbSplit, input) { p -> p.vec2("uOffset", cos(angle) * offset, sin(angle) * offset) })
            }
            VideoEffectType.BLACK_WHITE -> replace(input, pass(blackWhite, input) { p -> p.float("uAmount", v("amount") / 100f) })
            VideoEffectType.SEPIA -> replace(input, pass(sepia, input) { p -> p.float("uAmount", v("amount") / 100f) })
        }
    }

    fun trim() = pool.trim()

    fun release() {
        listOf(inputOes, inputBitmap, blur, motion, bright, glowCombine, sharpen, chroma, rgbSplit, blackWhite, sepia, grain, composite, transition, textOverlay, maskInput, maskCombine, inputOesStab, inputBitmapStab, compositeProj, textProj, occlusionPlace, cutoutSample, cutoutRefine, cutoutShape, cutoutFinal, checker).forEach { it.release() }
        cutoutTextures.values.forEach { Gl.deleteTexture(it) }
        cutoutTextures.clear()
        maskRaster.release()
        gradePrograms.values.forEach { it.release() }
        gradePrograms.clear()
        textures.release()
        pool.release()
        if (blank != 0) Gl.deleteTexture(blank)
    }

    companion object {
        const val MAX_LAYER = 4096
    }
}
