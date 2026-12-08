package com.tingeltangel.videoeditor

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.tingeltangel.videoeditor.core.data.SfxImportOutcome
import com.tingeltangel.videoeditor.core.data.SfxImporter
import com.tingeltangel.videoeditor.core.data.SfxRepository
import com.tingeltangel.videoeditor.engine.api.MediaProbe
import com.tingeltangel.videoeditor.engine.api.ProbeResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * Liest gewählte Dateien über den ContentResolver (nur lesend – das Original bleibt unverändert)
 * und legt Kopien in der SFX-Bibliothek an. Dauer und Tonformat liefert die Engine-Probe der Kopie.
 */
class AndroidSfxImporter(
    context: Context,
    private val repository: SfxRepository,
    private val probe: MediaProbe,
) : SfxImporter {
    private val resolver = context.applicationContext.contentResolver

    override suspend fun import(uris: List<String>, onProgress: (done: Int, total: Int) -> Unit): List<SfxImportOutcome> {
        val results = ArrayList<SfxImportOutcome>()
        uris.forEachIndexed { index, raw ->
            onProgress(index, uris.size)
            val uri = Uri.parse(raw)
            val name = withContext(Dispatchers.IO) { displayName(uri) } ?: uri.lastPathSegment?.substringAfterLast('/') ?: "Soundeffekt"
            val mime = runCatching { resolver.getType(uri) }.getOrNull()
            results += repository.import(
                originalName = name,
                mimeType = mime,
                open = { resolver.openInputStream(uri) ?: throw IOException("Datei kann nicht geöffnet werden") },
                describe = { copy -> (probe.probe(copy) as? ProbeResult.Success)?.asset },
            )
        }
        onProgress(uris.size, uris.size)
        return results
    }

    private fun displayName(uri: Uri): String? = runCatching {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }.getOrNull()
}
