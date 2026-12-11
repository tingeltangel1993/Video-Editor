package com.tingeltangel.videoeditor

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Log
import androidx.core.content.ContextCompat
import com.tingeltangel.videoeditor.core.data.MediaImportReport
import com.tingeltangel.videoeditor.core.data.ProjectMediaImporter
import com.tingeltangel.videoeditor.core.data.ProjectRepository
import com.tingeltangel.videoeditor.core.data.ProjectThumbnails
import com.tingeltangel.videoeditor.core.model.ImportedProjectSettings
import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.core.model.MediaFileFormat
import com.tingeltangel.videoeditor.core.model.MediaType
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.ProjectPoster
import com.tingeltangel.videoeditor.core.model.ProjectSettings
import com.tingeltangel.videoeditor.core.model.TimelineOps
import com.tingeltangel.videoeditor.engine.api.MediaProbe
import com.tingeltangel.videoeditor.engine.api.ProbeResult
import com.tingeltangel.videoeditor.engine.api.ThumbnailProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlin.math.max

/**
 * Übernimmt Medien in ein Projekt. Damit ein Projekt auch morgen noch funktioniert, braucht jede
 * Datei einen dauerhaften Lesezugriff:
 * 1. Dateimanager (Storage Access Framework): dauerhafte URI-Berechtigung.
 * 2. Mediathek-URI (z. B. aus der Galerie geteilt) und Leseberechtigung für Medien erteilt: der URI genügt.
 * 3. Sonst (geteilte Datei mit nur vorübergehender Freigabe): Kopie in `files/media/imported`.
 * Das Original wird in keinem Fall verändert.
 */
class AndroidProjectMediaImporter(
    context: Context,
    private val repository: ProjectRepository,
    private val probe: MediaProbe,
) : ProjectMediaImporter {
    private val context = context.applicationContext
    private val resolver get() = context.contentResolver
    private val copies = File(context.filesDir, "media/imported")

    override suspend fun probe(uris: List<String>): List<MediaAsset> =
        uris.mapNotNull { (probe.probe(it) as? ProbeResult.Success)?.asset }

    override suspend fun settingsFor(uris: List<String>): ProjectSettings = ImportedProjectSettings.forMedia(probe(uris.take(6)))

    override suspend fun prepare(
        uris: List<String>,
        known: Set<String>,
        onProgress: (done: Int, total: Int) -> Unit,
    ): MediaImportReport = withContext(NonCancellable + Dispatchers.IO) {
        val seen = HashSet(known)
        val imported = ArrayList<MediaAsset>()
        val unsupported = ArrayList<String>()
        val unreadable = ArrayList<String>()
        var duplicates = 0
        var copied = 0
        uris.forEachIndexed { index, raw ->
            onProgress(index, uris.size)
            if (raw in seen) {
                duplicates++
                return@forEachIndexed
            }
            val uri = Uri.parse(raw)
            val name = displayName(uri) ?: uri.lastPathSegment?.substringAfterLast('/') ?: "Datei"
            val mime = runCatching { resolver.getType(uri) }.getOrNull()
            if (MediaFileFormat.detect(mime, name) == null) {
                unsupported += name
                return@forEachIndexed
            }
            val (durable, isCopy) = try {
                durableUri(raw, uri, name, mime)
            } catch (e: Exception) {
                unreadable += name
                return@forEachIndexed
            }
            when (val result = probe.probe(durable)) {
                is ProbeResult.Success -> {
                    val base = name.substringBeforeLast('.').ifBlank { name }
                    imported += result.asset.copy(name = base)
                    seen += raw
                    seen += durable
                    if (isCopy) copied++
                }
                is ProbeResult.Unsupported -> {
                    unsupported += result.fileName
                    if (isCopy) File(Uri.parse(durable).path ?: "").delete()
                }
                is ProbeResult.Unreadable -> {
                    unreadable += name
                    if (isCopy) File(Uri.parse(durable).path ?: "").delete()
                }
            }
        }
        onProgress(uris.size, uris.size)
        MediaImportReport(imported, duplicates, unsupported, unreadable, copied)
    }

    override suspend fun importInto(
        projectId: String,
        uris: List<String>,
        addToTimeline: Boolean,
        onProgress: (done: Int, total: Int) -> Unit,
    ): MediaImportReport = withContext(NonCancellable + Dispatchers.IO) {
        val project = repository.getProject(projectId) ?: return@withContext MediaImportReport(unreadable = listOf("Projekt nicht gefunden"))
        val report = prepare(uris, project.mediaPool.mapTo(HashSet()) { it.uri }, onProgress)
        if (report.imported.isNotEmpty()) {
            val latest = repository.getProject(projectId) ?: project
            var timeline = latest.timeline
            if (addToTimeline) report.imported.forEach { timeline = TimelineOps.appendAsset(timeline, it) { UUID.randomUUID().toString() } }
            repository.saveProject(latest.copy(mediaPool = latest.mediaPool + report.imported, timeline = timeline).revised())
        }
        report
    }

    private fun durableUri(raw: String, uri: Uri, name: String, mime: String?): Pair<String, Boolean> {
        if (uri.scheme == "file") return raw to false
        // 1) Dateimanager: dauerhafte Berechtigung
        if (probe.retainAccess(raw) && resolver.persistedUriPermissions.any { it.uri == uri && it.isReadPermission }) return raw to false
        // 2) Mediathek mit Leseberechtigung
        if (uri.authority == MediaStore.AUTHORITY && hasMediaPermission(mime ?: "")) return raw to false
        // 3) Kopie im App-Speicher
        copies.mkdirs()
        val extension = name.substringAfterLast('.', "").lowercase().takeIf { it.isNotEmpty() && it.length <= 5 }
            ?: MediaFileFormat.detect(mime, name)?.extensions?.first() ?: "bin"
        val target = File(copies, "${UUID.randomUUID().toString().take(12)}.$extension")
        val partial = File(copies, "${target.name}.part")
        try {
            val input = resolver.openInputStream(uri) ?: throw IOException("Datei kann nicht geöffnet werden")
            input.use { stream -> partial.outputStream().use { stream.copyTo(it, 256 * 1024) } }
            if (!partial.renameTo(target)) throw IOException("Kopie fehlgeschlagen")
        } catch (e: Exception) {
            partial.delete()
            target.delete()
            throw e
        }
        Log.i(TAG, "„$name“ hat keine dauerhafte Freigabe – in den App-Speicher kopiert (${target.length() / 1024} KB)")
        return "file://" + target.absolutePath to true
    }

    private fun hasMediaPermission(mime: String): Boolean {
        val permission = when {
            Build.VERSION.SDK_INT < 33 -> Manifest.permission.READ_EXTERNAL_STORAGE
            mime.startsWith("image/") -> Manifest.permission.READ_MEDIA_IMAGES
            mime.startsWith("audio/") -> Manifest.permission.READ_MEDIA_AUDIO
            else -> Manifest.permission.READ_MEDIA_VIDEO
        }
        return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    }

    private fun displayName(uri: Uri): String? = runCatching {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    }.getOrNull()

    private companion object {
        const val TAG = "MediaImport"
    }
}

/**
 * Vorschaubilder als `files/thumbnails/projects/<id>.jpg`, daneben `<id>.key`: woraus das Bild
 * stammt (Datei und Quellzeit des ersten Videoclips) oder `custom` für ein im Editor gewähltes Bild.
 * Ein Bild wird nur neu erzeugt, wenn sich diese Quelle ändert.
 */
class AndroidProjectThumbnails(
    context: Context,
    private val directory: File,
    private val images: ThumbnailProvider,
) : ProjectThumbnails {
    private val context = context.applicationContext
    private val mutex = Mutex()
    private val state = MutableStateFlow<Map<String, Long>>(emptyMap())
    override val versions: StateFlow<Map<String, Long>> = state.asStateFlow()

    private fun jpg(id: String) = File(directory, "$id.jpg")
    private fun keyFile(id: String) = File(directory, "$id.key")

    private fun bump(id: String) = state.update { it + (id to (it[id] ?: 0L) + 1) }

    override fun isCustom(projectId: String): Boolean = runCatching { keyFile(projectId).readText() == CUSTOM }.getOrDefault(false)

    override suspend fun ensure(project: Project): String? = withContext(Dispatchers.IO) {
        mutex.withLock {
            val image = jpg(project.id)
            val key = keyFile(project.id)
            val stored = if (key.exists()) runCatching { key.readText() }.getOrNull() else null
            if (stored == CUSTOM && image.exists()) return@withLock image.path
            val source = ProjectPoster.source(project)
            if (source == null) {
                if (image.delete() or key.delete()) bump(project.id)
                return@withLock null
            }
            if (stored == source.key && image.exists()) return@withLock image.path
            val bitmap = runCatching { render(source) }.onFailure { Log.w(TAG, "Vorschaubild für ${project.name}", it) }.getOrNull()
                ?: return@withLock image.takeIf { it.exists() }?.path
            write(project.id, bitmap, source.key)
            image.path
        }
    }

    override suspend fun setCustom(projectId: String, width: Int, height: Int, argb: IntArray): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            runCatching {
                val bitmap = Bitmap.createBitmap(argb, width, height, Bitmap.Config.ARGB_8888)
                write(projectId, bitmap, CUSTOM)
                true
            }.getOrDefault(false)
        }
    }

    override suspend fun resetToAutomatic(projectId: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            keyFile(projectId).delete()
            jpg(projectId).delete()
            bump(projectId)
        }
    }

    override suspend fun copyCustom(fromId: String, toId: String): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            val image = jpg(fromId)
            if (keyFile(fromId).takeIf { it.exists() }?.readText() != CUSTOM || !image.isFile) return@withLock false
            runCatching {
                directory.mkdirs()
                val temp = File(directory, "$toId.jpg.tmp")
                image.copyTo(temp, overwrite = true)
                if (!temp.renameTo(jpg(toId))) {
                    temp.copyTo(jpg(toId), overwrite = true)
                    temp.delete()
                }
                keyFile(toId).writeText(CUSTOM)
                bump(toId)
                true
            }.getOrDefault(false)
        }
    }

    override suspend fun retainOnly(projectIds: Set<String>) = withContext(Dispatchers.IO) {
        mutex.withLock {
            directory.listFiles().orEmpty().forEach { file ->
                val id = file.name.substringBeforeLast('.').removeSuffix(".jpg")
                if (id !in projectIds) file.delete()
            }
        }
    }

    private fun write(id: String, bitmap: Bitmap, key: String) {
        directory.mkdirs()
        val temp = File(directory, "$id.jpg.tmp")
        temp.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        if (!temp.renameTo(jpg(id))) {
            temp.copyTo(jpg(id), overwrite = true)
            temp.delete()
        }
        keyFile(id).writeText(key)
        bitmap.recycle()
        bump(id)
    }

    private suspend fun render(source: ProjectPoster.Source): Bitmap? = when (source.asset.type) {
        MediaType.VIDEO -> videoFrame(source.asset, source.sourceUs)
        MediaType.IMAGE -> images.thumbnail(source.asset, MAX_SIDE)?.let { BitmapFactory.decodeFile(it) }
        MediaType.AUDIO, MediaType.TEXT -> null
    }

    private fun videoFrame(asset: MediaAsset, atUs: Long): Bitmap? {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, Uri.parse(asset.uri))
            val frame = if (Build.VERSION.SDK_INT >= 27) {
                retriever.getScaledFrameAtTime(atUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, MAX_SIDE, MAX_SIDE)
            } else {
                retriever.getFrameAtTime(atUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            } ?: retriever.getFrameAtTime(0)
            return frame?.let { scaled(it) }
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun scaled(bitmap: Bitmap): Bitmap {
        val longest = max(bitmap.width, bitmap.height)
        if (longest <= MAX_SIDE) return bitmap
        val factor = MAX_SIDE.toFloat() / longest
        return Bitmap.createScaledBitmap(bitmap, (bitmap.width * factor).toInt().coerceAtLeast(1), (bitmap.height * factor).toInt().coerceAtLeast(1), true)
            .also { if (it !== bitmap) bitmap.recycle() }
    }

    private companion object {
        const val TAG = "ProjectThumbnails"
        const val CUSTOM = "custom"
        const val MAX_SIDE = 640
    }
}
