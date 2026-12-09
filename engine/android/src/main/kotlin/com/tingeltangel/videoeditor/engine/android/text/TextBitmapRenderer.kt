package com.tingeltangel.videoeditor.engine.android.text

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.tingeltangel.videoeditor.core.model.TextAlign
import com.tingeltangel.videoeditor.core.model.TextRendering
import com.tingeltangel.videoeditor.core.model.TextStyle
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Zeichnet einen Text mit Schrift, Größe, Farbe, Fett/Kursiv/Unterstrichen, Umrandung, Schatten,
 * Hintergrundbox, Zeilen- und Zeichenabstand und Ausrichtung in ein Bitmap (vormultipliziertes
 * ARGB). Größen in Punkt bezogen auf 1080 px – für Vorschau (klein) und Export (groß) dasselbe Bild.
 */
class TextBitmapRenderer(private val fonts: AndroidFontRepository) {

    /** Ergebnis: Bild, Größe in Pixeln. */
    class Rendered(val bitmap: Bitmap, val width: Int, val height: Int)

    /** Maße ohne Zeichnen (Auswahlrahmen in der Vorschau, Tests). */
    data class Metrics(val width: Int, val height: Int, val lines: Int)

    private fun paint(style: TextStyle, pxPerPt: Float): TextPaint {
        val face = fonts.face(style.fontId, style.bold, style.italic)
        return TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
            typeface = face.typeface
            textSize = (style.sizePt * pxPerPt).coerceAtLeast(1f)
            color = style.color
            isUnderlineText = style.underline
            letterSpacing = style.letterSpacing
            // Fehlende Schnittarten nachbilden (wie Textprogramme es tun)
            isFakeBoldText = style.bold && !face.realBold
            textSkewX = if (style.italic && !face.realItalic) -0.22f else 0f
        }
    }

    private fun alignment(align: TextAlign) = when (align) {
        TextAlign.LEFT -> Layout.Alignment.ALIGN_NORMAL
        TextAlign.CENTER -> Layout.Alignment.ALIGN_CENTER
        TextAlign.RIGHT -> Layout.Alignment.ALIGN_OPPOSITE
    }

    private fun layout(text: String, paint: TextPaint, width: Int, style: TextStyle): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, paint, max(1, width))
            .setAlignment(alignment(style.align))
            .setLineSpacing(0f, style.lineSpacing)
            .setIncludePad(true)
            .build()

    /** Zeilen umbrechen (höchstens [TextStyle.maxWidth] der Bildbreite), dann auf die längste Zeile verkleinern. */
    private fun fitted(text: String, paint: TextPaint, style: TextStyle, outW: Int): StaticLayout {
        val wrap = max(1, (outW * style.maxWidth).roundToInt())
        val first = layout(text, paint, wrap, style)
        var widest = 0f
        for (i in 0 until first.lineCount) widest = max(widest, first.getLineWidth(i))
        val width = min(wrap, ceil(widest).toInt() + 1)
        return if (width == wrap) first else layout(text, paint, width, style)
    }

    private fun padding(style: TextStyle, paint: TextPaint, pxPerPt: Float): Float {
        val outline = style.outlineWidth * pxPerPt
        val shadow = if (style.shadow) style.shadowBlur * pxPerPt * 1.5f + abs(style.shadowOffset) * pxPerPt else 0f
        val box = if (style.background) boxPadding(paint) else 0f
        // Kursive Schnitte und Unterlängen ragen etwas über den Layout-Rand
        return ceil(outline + shadow + box + paint.textSize * 0.12f)
    }

    private fun boxPadding(paint: TextPaint) = paint.textSize * 0.28f

    fun measure(text: String, style: TextStyle, outW: Int, outH: Int): Metrics {
        val pxPerPt = TextRendering.pxPerPt(outW, outH)
        val paint = paint(style, pxPerPt)
        val layout = fitted(text, paint, style, outW)
        val pad = padding(style, paint, pxPerPt)
        return Metrics((layout.width + 2 * pad).roundToInt(), (layout.height + 2 * pad).roundToInt(), layout.lineCount)
    }

    /** Zeichnet den Text für ein Bild von [outW] × [outH]; null bei leerem Text. */
    fun render(text: String, style: TextStyle, outW: Int, outH: Int): Rendered? {
        if (text.isBlank()) return null
        val pxPerPt = TextRendering.pxPerPt(outW, outH)
        val paint = paint(style, pxPerPt)
        val layout = fitted(text, paint, style, outW)
        val pad = padding(style, paint, pxPerPt)
        val w = (layout.width + 2 * pad).roundToInt().coerceIn(1, MAX_SIDE)
        val h = (layout.height + 2 * pad).roundToInt().coerceIn(1, MAX_SIDE)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.translate(pad, pad)

        // 1. Hintergrundbox je Zeile (abgerundet), wie bei Untertiteln üblich
        if (style.background) {
            val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = style.backgroundColor }
            val bp = boxPadding(paint)
            val radius = paint.textSize * 0.18f
            for (i in 0 until layout.lineCount) {
                val start = layout.getLineStart(i)
                val end = layout.getLineEnd(i)
                if (text.substring(start, end).isBlank()) continue
                val left = layout.getLineLeft(i)
                val right = layout.getLineRight(i)
                val top = layout.getLineTop(i).toFloat()
                val bottom = layout.getLineBottom(i).toFloat()
                // Zeilen berühren sich: keine Lücke zwischen den Boxen
                val rect = RectF(left - bp, top - (if (i == 0) bp * 0.5f else 0f), right + bp, bottom + (if (i == layout.lineCount - 1) bp * 0.5f else 0f))
                canvas.drawRoundRect(rect, radius, radius, boxPaint)
            }
        }

        // 2. Schatten und Umrandung (unter der Füllung), 3. Füllung
        val shadowRadius = (style.shadowBlur * pxPerPt).coerceAtLeast(0.01f)
        val shadowOffset = style.shadowOffset * pxPerPt
        val outline = style.outlineWidth * pxPerPt
        if (outline > 0f) {
            val strokePaint = TextPaint(paint).apply {
                this.style = Paint.Style.STROKE
                strokeWidth = outline * 2f
                strokeJoin = Paint.Join.ROUND
                strokeMiter = 10f
                color = style.outlineColor
                if (style.shadow) setShadowLayer(shadowRadius, shadowOffset, shadowOffset, style.shadowColor)
            }
            StaticLayout.Builder.obtain(text, 0, text.length, strokePaint, layout.width)
                .setAlignment(alignment(style.align)).setLineSpacing(0f, style.lineSpacing).setIncludePad(true).build()
                .draw(canvas)
        } else if (style.shadow) {
            paint.setShadowLayer(shadowRadius, shadowOffset, shadowOffset, style.shadowColor)
        }
        layout.draw(canvas)
        return Rendered(bitmap, w, h)
    }

    companion object {
        const val MAX_SIDE = 8192
    }
}
