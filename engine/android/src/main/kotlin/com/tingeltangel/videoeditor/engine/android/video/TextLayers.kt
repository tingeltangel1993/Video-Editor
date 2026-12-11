package com.tingeltangel.videoeditor.engine.android.video

import android.content.Context
import android.opengl.GLES30
import android.opengl.GLUtils
import android.util.Log
import com.tingeltangel.videoeditor.core.model.Mat3
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.TextFrame
import com.tingeltangel.videoeditor.core.model.TextRendering
import com.tingeltangel.videoeditor.core.model.TextStyle
import com.tingeltangel.videoeditor.engine.android.text.AndroidFontRepository
import com.tingeltangel.videoeditor.engine.android.text.TextBitmapRenderer

/**
 * Texte und Untertitel auf der GPU: jeder Text wird einmal (je Inhalt, Stil und Bildgröße) per
 * [TextBitmapRenderer] gezeichnet, als Textur hochgeladen und dann mit Position, Größe, Drehung
 * und Deckkraft über das Bild gelegt. Ändern sich nur Transformation oder Deckkraft (Keyframes,
 * Blenden), wird nichts neu gezeichnet. Nur auf dem GL-Thread benutzen.
 */
class TextLayers(context: Context) {
    private val renderer = TextBitmapRenderer(AndroidFontRepository.shared(context))

    private data class Key(val text: String, val style: TextStyle, val width: Int, val height: Int)
    private class Entry(val texture: Int, val width: Int, val height: Int, var lastUsed: Long)

    private val cache = LinkedHashMap<Key, Entry>()
    private var tick = 0L

    /** Anzahl gezeichneter Texte im letzten Bild (Tests, Statistik). */
    var lastCount = 0
        private set

    /**
     * [linked]: für gekoppelte Texte Bewegung (Ausgabebild → Ausgabebild) und Verdeckungsfläche
     * (wird nach dem Zeichnen zurückgegeben); null = ohne Kopplung.
     */
    fun draw(
        project: Project,
        positionUs: Long,
        compositor: VideoCompositor,
        outW: Int,
        outH: Int,
        fbo: Int,
        linked: (String) -> Pair<Mat3?, Framebuffer?>? = { null },
    ) {
        val frames = TextRendering.layersAt(project, positionUs)
        lastCount = 0
        val now = ++tick
        for (frame in frames) {
            val entry = entryFor(frame, outW, outH) ?: continue
            entry.lastUsed = now
            val link = frame.clipId?.let(linked)
            compositor.drawOverlay(entry.texture, entry.width, entry.height, frame.transform, outW, outH, fbo, link?.first, link?.second?.texture ?: 0)
            link?.second?.let { compositor.recycleOcclusion(it) }
            lastCount++
        }
        if (cache.size > MAX_ENTRIES) trim(now)
    }

    private fun entryFor(frame: TextFrame, outW: Int, outH: Int): Entry? {
        val key = Key(frame.text, frame.style, outW, outH)
        cache[key]?.let { return it }
        val rendered = try {
            renderer.render(frame.text, frame.style, outW, outH)
        } catch (t: Throwable) {
            Log.e("VideoPreview", "Text nicht darstellbar", t)
            null
        } ?: return null
        val texture = Gl.createTexture()
        GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, rendered.bitmap, 0)
        Gl.check("Text hochladen")
        rendered.bitmap.recycle()
        return Entry(texture, rendered.width, rendered.height, tick).also { cache[key] = it }
    }

    /** Lange nicht benutzte Texturen freigeben (Schreibmaschinen-Animation erzeugt viele). */
    private fun trim(now: Long) {
        val iterator = cache.entries.iterator()
        while (iterator.hasNext() && cache.size > MAX_ENTRIES / 2) {
            val (_, entry) = iterator.next()
            if (entry.lastUsed < now) {
                Gl.deleteTexture(entry.texture)
                iterator.remove()
            }
        }
    }

    fun release() {
        cache.values.forEach { Gl.deleteTexture(it.texture) }
        cache.clear()
    }

    companion object {
        const val MAX_ENTRIES = 48
    }
}
