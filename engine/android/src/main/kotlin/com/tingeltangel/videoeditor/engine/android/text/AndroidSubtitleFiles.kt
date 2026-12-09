package com.tingeltangel.videoeditor.engine.android.text

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.tingeltangel.videoeditor.engine.api.text.SavedTextFile
import com.tingeltangel.videoeditor.engine.api.text.SubtitleFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction

/** SRT-Dateien: speichern unter Download/VideoEditor (UTF-8 mit BOM, CRLF), lesen beliebiger Textdateien. */
class AndroidSubtitleFiles(context: Context) : SubtitleFiles {
    private val context = context.applicationContext

    override suspend fun saveSrt(name: String, content: String): SavedTextFile = withContext(Dispatchers.IO) {
        val display = "$name.srt"
        // BOM: ältere Player erkennen UTF-8 (Umlaute) sonst nicht
        val bytes = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + content.toByteArray(Charsets.UTF_8)
        val location = "${Environment.DIRECTORY_DOWNLOADS}/$FOLDER"
        if (Build.VERSION.SDK_INT >= 29) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, display)
                put(MediaStore.Downloads.MIME_TYPE, MIME)
                put(MediaStore.Downloads.RELATIVE_PATH, location)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values)
                ?: throw IOException("Der Download-Ordner hat keinen Eintrag angelegt")
            try {
                resolver.openOutputStream(uri)?.use { it.write(bytes) } ?: throw IOException("Download-Ordner nicht beschreibbar")
                resolver.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
            } catch (t: Throwable) {
                runCatching { resolver.delete(uri, null, null) }
                throw t
            }
            // Tatsächlicher Name (bei Dopplungen hängt Android eine Nummer an)
            val actual = runCatching {
                resolver.query(uri, arrayOf(MediaStore.Downloads.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
            }.getOrNull() ?: display
            return@withContext SavedTextFile(uri.toString(), actual, location)
        }
        @Suppress("DEPRECATION")
        val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), FOLDER)
        if (!dir.exists() && !dir.mkdirs()) throw IOException("Ordner ${dir.path} nicht anlegbar – fehlt die Speicherberechtigung?")
        var target = File(dir, display)
        var n = 1
        while (target.exists()) target = File(dir, "$name (${n++}).srt")
        target.writeBytes(bytes)
        SavedTextFile(Uri.fromFile(target).toString(), target.name, location)
    }

    override suspend fun readText(uri: String): String = withContext(Dispatchers.IO) {
        val bytes = context.contentResolver.openInputStream(Uri.parse(uri))?.use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(1 shl 14)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                out.write(buf, 0, n)
                if (out.size() > MAX_BYTES) throw IOException("Die Datei ist zu groß für Untertitel")
            }
            out.toByteArray()
        } ?: throw IOException("Die Datei lässt sich nicht öffnen")
        decode(bytes)
    }

    companion object {
        const val FOLDER = "VideoEditor"
        const val MIME = "application/x-subrip"
        const val MAX_BYTES = 8 * 1024 * 1024

        /** UTF-8 (mit/ohne BOM), sonst Windows-1252 (ältere SRT-Dateien). */
        fun decode(bytes: ByteArray): String = try {
            Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).decode(java.nio.ByteBuffer.wrap(bytes)).toString()
        } catch (e: CharacterCodingException) {
            String(bytes, charset("windows-1252"))
        }
    }
}
