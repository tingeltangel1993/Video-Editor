package com.tingeltangel.videoeditor.engine.android.video

import android.opengl.GLES11Ext
import android.opengl.GLES30
import com.tingeltangel.videoeditor.core.model.ClipLook
import com.tingeltangel.videoeditor.core.model.ClipMask
import com.tingeltangel.videoeditor.core.model.MaskGeometry
import com.tingeltangel.videoeditor.core.model.MaskMode
import com.tingeltangel.videoeditor.core.model.ClipTransform
import com.tingeltangel.videoeditor.core.model.ColorParam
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
    private val maskCombine = GlProgram(GlShaders.VERTEX, GlShaders.MASK_COMBINE)
    private val maskRaster = MaskRaster()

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
     * Zeichnet eine Ebene in den gebundenen Ziel-Framebuffer [targetFbo] (Größe [outW]×[outH]).
     * [frameIndex] variiert das Filmkorn von Bild zu Bild.
     */
    fun drawLayer(source: FrameSource, look: ClipLook, outW: Int, outH: Int, targetFbo: Int, frameIndex: Long) {
        GLES30.glDisable(GLES30.GL_BLEND)
        val fit = min(outW / source.width.toFloat(), outH / source.height.toFloat())
        val lw = max(1, (source.width * fit).roundToInt()).coerceAtMost(MAX_LAYER)
        val lh = max(1, (source.height * fit).roundToInt()).coerceAtMost(MAX_LAYER)
        val scale = outH / EffectScale.REFERENCE_HEIGHT

        // 1. Quelle in eine Fläche (GL-Ausrichtung)
        var current = pool.obtain(lw, lh)
        current.bind()
        if (source.isExternal) {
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

        // 4. Effekte in Listenreihenfolge
        for (effect in look.effects) {
            if (!effect.isActive) continue
            current = applyEffect(effect, current, scale, frameIndex)
        }

        // 5. Masken: Deckung je Bildpunkt der Ebene (vor dem Binden des Ziels – eigene Pässe)
        val mask = if (look.hasMasks) buildMask(look.masks, lw, lh) else null
        if (mask != null) maskedLayers++

        // 6. Komposition
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, targetFbo)
        GLES30.glViewport(0, 0, outW, outH)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        val t = look.transform
        fillLayerQuad(lw * t.scale, lh * t.scale, t.rotation, outW / 2f + t.positionX * outW, outH / 2f + t.positionY * outH, outW, outH)
        composite.use()
        composite.texture("uTex", GLES30.GL_TEXTURE_2D, current.texture, 0)
        composite.vec2("uTexel", 1f / current.width, 1f / current.height)
        composite.float("uOpacity", t.opacity)
        composite.float("uVignette", look.adjust[ColorParam.VIGNETTE] / 100f)
        composite.texture("uMask", GLES30.GL_TEXTURE_2D, mask?.texture ?: blankTexture(), 1)
        composite.int("uUseMask", if (mask != null) 1 else 0)
        draw(layerQuad)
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
        val active = masks.filter { it.enabled }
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
    fun drawOverlay(texture: Int, w: Int, h: Int, t: ClipTransform, outW: Int, outH: Int, targetFbo: Int) {
        if (t.opacity <= 0f) return
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, targetFbo)
        GLES30.glViewport(0, 0, outW, outH)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        fillLayerQuad(w * t.scale, h * t.scale, t.rotation, outW / 2f + t.positionX * outW, outH / 2f + t.positionY * outH, outW, outH)
        textOverlay.use()
        textOverlay.texture("uTex", GLES30.GL_TEXTURE_2D, texture, 0)
        textOverlay.float("uOpacity", t.opacity.coerceIn(0f, 1f))
        draw(layerQuad)
        GLES30.glDisable(GLES30.GL_BLEND)
    }

    /** Eine Seite eines Übergangs: Quelle mit Look, durchsichtig (null) oder schwarz. */
    class BlendSide(val source: FrameSource?, val look: ClipLook, val black: Boolean)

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
            drawLayer(source, side.look, outW, outH, fb.fbo, frameIndex)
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
        listOf(inputOes, inputBitmap, blur, motion, bright, glowCombine, sharpen, chroma, rgbSplit, blackWhite, sepia, grain, composite, transition, textOverlay, maskInput, maskCombine).forEach { it.release() }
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
