package com.tingeltangel.videoeditor.engine.android.text

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import com.tingeltangel.videoeditor.core.model.Fonts
import com.tingeltangel.videoeditor.engine.api.text.FontCatalog
import com.tingeltangel.videoeditor.engine.api.text.FontImportResult
import com.tingeltangel.videoeditor.engine.api.text.FontInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Schriften: mitgelieferte (assets/fonts/<id>/regular|bold|italic|bolditalic.ttf, alle unter der
 * SIL Open Font License) und importierte (files/fonts). Liefert [Typeface]s für die Textebene –
 * fehlt eine Schnittart, wird sie beim Zeichnen nachgebildet (siehe [TextBitmapRenderer]).
 */
class AndroidFontRepository private constructor(context: Context) : FontCatalog {
    private val context = context.applicationContext
    private val dir = File(this.context.filesDir, "fonts").apply { mkdirs() }
    private val cache = HashMap<String, Typeface?>()
    private val state = MutableStateFlow(scan())
    override val fonts: StateFlow<List<FontInfo>> = state.asStateFlow()

    /** Eine Schnittart: Schrift und ob Fett/Kursiv echt vorhanden ist (sonst nachbilden). */
    class Face(val typeface: Typeface, val realBold: Boolean, val realItalic: Boolean)

    private fun scan(): List<FontInfo> {
        val builtin = Fonts.BUILTIN.map { b ->
            val files = runCatching { context.assets.list("fonts/${b.id}")?.toSet() }.getOrNull().orEmpty()
            FontInfo(
                id = b.id, label = b.label, note = b.note, assetPath = "fonts/${b.id}/regular.ttf",
                hasBold = "bold.ttf" in files, hasItalic = "italic.ttf" in files,
            )
        }
        val user = dir.listFiles().orEmpty().filter { it.isFile && it.extension.lowercase() in EXTENSIONS }.sortedBy { it.name.lowercase() }.map { f ->
            FontInfo(id = Fonts.userId(f.name), label = f.nameWithoutExtension, note = "Eigene Schrift", isUser = true, filePath = f.absolutePath, hasBold = false, hasItalic = false)
        }
        return builtin + user
    }

    /**
     * Schnitt für [fontId] (unbekannt oder gelöscht → Roboto). [bold]/[italic]: gewünschte
     * Schnittart; [Face.realBold]/[Face.realItalic] sagen, ob sie als eigene Datei vorliegt.
     */
    fun face(fontId: String, bold: Boolean, italic: Boolean): Face {
        if (Fonts.isUser(fontId)) {
            val file = File(dir, fontId.removePrefix(Fonts.USER_PREFIX))
            val tf = load("file:${file.path}") { Typeface.Builder(file).build() }
            if (tf != null) return Face(tf, realBold = false, realItalic = false)
            return face(Fonts.DEFAULT, bold, italic)
        }
        val id = Fonts.builtin(fontId)?.id ?: Fonts.DEFAULT
        val files = assetFiles(id)
        fun asset(variant: String): Typeface? =
            if ("$variant.ttf" in files) load("asset:$id/$variant") { Typeface.createFromAsset(context.assets, "fonts/$id/$variant.ttf") } else null
        val variant = when {
            bold && italic -> "bolditalic"
            bold -> "bold"
            italic -> "italic"
            else -> "regular"
        }
        asset(variant)?.let { return Face(it, realBold = bold, realItalic = italic) }
        // Schnittart fehlt (z. B. Bebas Neue nur normal, Oswald ohne Kursiv): nächstbeste nehmen
        if (bold) asset("bold")?.let { return Face(it, realBold = true, realItalic = false) }
        if (italic) asset("italic")?.let { return Face(it, realBold = false, realItalic = true) }
        return Face(asset("regular") ?: Typeface.DEFAULT, realBold = false, realItalic = false)
    }

    private val assetLists = HashMap<String, Set<String>>()

    private fun assetFiles(id: String): Set<String> = synchronized(assetLists) {
        assetLists.getOrPut(id) { runCatching { context.assets.list("fonts/$id")?.toSet() }.getOrNull().orEmpty() }
    }

    private fun load(key: String, create: () -> Typeface?): Typeface? = synchronized(cache) {
        if (cache.containsKey(key)) return cache[key]
        val tf = runCatching { create() }.onFailure { Log.w(TAG, "Schrift $key nicht ladbar", it) }.getOrNull()
        cache[key] = tf
        tf
    }

    override suspend fun importFont(uri: String): FontImportResult = withContext(Dispatchers.IO) {
        val parsed = Uri.parse(uri)
        val resolver = context.contentResolver
        val name = runCatching {
            resolver.query(parsed, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.getOrNull() ?: parsed.lastPathSegment?.substringAfterLast('/') ?: "Schrift"
        val bytes = try {
            resolver.openInputStream(parsed)?.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(1 shl 16)
                var total = 0L
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    total += n
                    if (total > MAX_BYTES) return@withContext FontImportResult.Failure("Die Datei ist größer als ${MAX_BYTES / (1024 * 1024)} MB – keine Schriftdatei?")
                    out.write(buffer, 0, n)
                }
                out.toByteArray()
            } ?: return@withContext FontImportResult.Failure("Die Datei lässt sich nicht öffnen")
        } catch (t: Throwable) {
            return@withContext FontImportResult.Failure("Die Datei lässt sich nicht lesen: ${t.message ?: t.javaClass.simpleName}")
        }
        val kind = FontFiles.kind(bytes) ?: return@withContext FontImportResult.Failure("„$name“ ist keine TTF- oder OTF-Schrift")
        val base = name.substringBeforeLast('.').map { if (it.isLetterOrDigit() || it == '-' || it == '_' || it == ' ') it else '_' }.joinToString("").trim().ifEmpty { "Schrift" }.take(60)
        var file = File(dir, "$base.$kind")
        var n = 2
        while (file.exists()) file = File(dir, "$base ($n).$kind").also { n++ }
        val temp = File(dir, ".import.tmp")
        temp.writeBytes(bytes)
        // Android muss die Schrift wirklich laden können (beschädigte Dateien abweisen)
        val loaded = runCatching { Typeface.Builder(temp).build() }.getOrNull()
        if (loaded == null) {
            temp.delete()
            return@withContext FontImportResult.Failure("„$name“ lässt sich nicht als Schrift laden (Datei beschädigt?)")
        }
        if (!temp.renameTo(file)) {
            temp.delete()
            return@withContext FontImportResult.Failure("Die Schrift konnte nicht gespeichert werden")
        }
        state.value = scan()
        val info = state.value.first { it.id == Fonts.userId(file.name) }
        Log.i(TAG, "Schrift importiert: ${file.name} (${bytes.size / 1024} KB, $kind)")
        FontImportResult.Success(info)
    }

    override suspend fun deleteFont(id: String): Boolean = withContext(Dispatchers.IO) {
        if (!Fonts.isUser(id)) return@withContext false
        val file = File(dir, id.removePrefix(Fonts.USER_PREFIX))
        val ok = file.delete()
        synchronized(cache) { cache.remove("file:${file.path}") }
        state.value = scan()
        ok
    }

    companion object {
        private const val TAG = "Fonts"
        const val MAX_BYTES = 30L * 1024 * 1024
        val EXTENSIONS = setOf("ttf", "otf")

        @Volatile private var instance: AndroidFontRepository? = null

        fun shared(context: Context): AndroidFontRepository =
            instance ?: synchronized(this) { instance ?: AndroidFontRepository(context).also { instance = it } }
    }
}

/** Erkennung von Schriftdateien an den ersten Bytes (nicht an der Endung). */
object FontFiles {
    /** "ttf", "otf" oder null. */
    fun kind(bytes: ByteArray): String? {
        if (bytes.size < 12) return null
        val tag = String(bytes, 0, 4, Charsets.ISO_8859_1)
        return when {
            bytes[0] == 0.toByte() && bytes[1] == 1.toByte() && bytes[2] == 0.toByte() && bytes[3] == 0.toByte() -> "ttf"
            tag == "true" -> "ttf"
            tag == "OTTO" -> "otf"
            else -> null
        }
    }
}
