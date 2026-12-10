package com.tingeltangel.videoeditor

import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File

/** Hilfen für Gerätetests: Testdateien bereitstellen und Bildschirmfotos ablegen. */
object TestMedia {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    val targetContext get() = instrumentation.targetContext

    /** Kopiert eine Datei aus androidTest/assets/media unter neuem Namen in den App-Cache. */
    fun copy(source: String, targetName: String = source): Uri {
        val dir = File(targetContext.cacheDir, "test-media").apply { mkdirs() }
        val out = File(dir, targetName)
        instrumentation.context.assets.open("media/$source").use { input ->
            out.outputStream().use { input.copyTo(it) }
        }
        return Uri.fromFile(out)
    }

    /** Erzeugt eine Datei mit beliebigem Inhalt (für Fehlerfälle). */
    fun garbage(name: String): Uri {
        val dir = File(targetContext.cacheDir, "test-media").apply { mkdirs() }
        val out = File(dir, name)
        out.writeBytes(ByteArray(4096) { (it * 31 % 251).toByte() })
        return Uri.fromFile(out)
    }

    /** Bildschirmfoto des echten Geräts (inkl. Video-Overlay) nach …/files/test-screenshots. */
    fun screenshot(name: String) {
        val bitmap = instrumentation.uiAutomation.takeScreenshot() ?: return
        val dir = File(targetContext.getExternalFilesDir(null), "test-screenshots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        Log.i("DeviceTest", "Screenshot gespeichert: $name")
    }

    /** Bild (z. B. dekodiertes Exportbild) als PNG neben die Bildschirmfotos legen. */
    fun saveBitmap(bitmap: Bitmap, name: String) {
        val dir = File(targetContext.getExternalFilesDir(null), "test-screenshots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        Log.i("DeviceTest", "Bild gespeichert: $name")
    }

    /** Gerendertes Vorschaubild (ARGB, Zeile 0 oben) als PNG ablegen. */
    fun saveSnapshot(snapshot: com.tingeltangel.videoeditor.engine.api.video.VideoSnapshot, name: String) {
        val bitmap = Bitmap.createBitmap(snapshot.argb, snapshot.width, snapshot.height, Bitmap.Config.ARGB_8888)
        saveBitmap(bitmap, name)
        bitmap.recycle()
    }
}
