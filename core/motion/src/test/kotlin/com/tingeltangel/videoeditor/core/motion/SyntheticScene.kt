package com.tingeltangel.videoeditor.core.motion

import com.tingeltangel.videoeditor.core.model.Mat3
import java.util.Random

/**
 * Prüfszene mit bekannter Bewegung: eine strukturierte Fläche (Rechtecke, Kreise, Rauschen) wird mit
 * einer vorgegebenen Homographie in ein Bild abgebildet – so ist für jedes Bild die wahre Lage jedes
 * Punkts bekannt (Grundwahrheit für Stabilisierung und Tracking).
 */
class SyntheticScene(val width: Int = 960, val height: Int = 640, seed: Long = 3L) {
    val texture: GrayImage

    init {
        val rnd = Random(seed)
        val d = FloatArray(width * height) { 110f }
        repeat(260) {
            val w = 6 + rnd.nextInt(60)
            val h = 6 + rnd.nextInt(60)
            val x0 = rnd.nextInt(width - w)
            val y0 = rnd.nextInt(height - h)
            val v = 20f + rnd.nextInt(215)
            val circle = rnd.nextBoolean()
            for (y in y0 until y0 + h) for (x in x0 until x0 + w) {
                if (circle) {
                    val nx = (x - x0 - w / 2f) / (w / 2f); val ny = (y - y0 - h / 2f) / (h / 2f)
                    if (nx * nx + ny * ny > 1f) continue
                }
                d[y * width + x] = v
            }
        }
        for (i in d.indices) d[i] = (d[i] + rnd.nextGaussian().toFloat() * 4f).coerceIn(0f, 255f)
        texture = Pyramid.blur(GrayImage(width, height, d))
    }

    /** Bild [w]×[h]: Bildpunkt p zeigt den Szenenpunkt H⁻¹·p ([sceneToImage] = H). */
    fun render(sceneToImage: Mat3, w: Int, h: Int, background: Float = 0f, occluder: IntArray? = null): GrayImage {
        val inv = sceneToImage.inverse()!!
        val out = FloatArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            val s = inv.map(x.toDouble(), y.toDouble())
            out[y * w + x] = if (s != null && texture.inside(s[0].toFloat(), s[1].toFloat())) texture.sample(s[0].toFloat(), s[1].toFloat()) else background
        }
        // Verdeckendes Objekt (x0, y0, x1, y1) mit eigenem Streifenmuster
        if (occluder != null) {
            for (y in occluder[1] until occluder[3]) for (x in occluder[0] until occluder[2]) {
                if (x in 0 until w && y in 0 until h) out[y * w + x] = if ((x / 6 + y / 6) % 2 == 0) 240f else 30f
            }
        }
        return GrayImage(w, h, out)
    }
}
