package com.tingeltangel.videoeditor.core.data

import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.core.model.SfxLibrary
import com.tingeltangel.videoeditor.core.model.SfxLibraryOps
import com.tingeltangel.videoeditor.core.model.SoundEffect
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.io.InputStream
import java.util.UUID

/** Ergebnis eines einzelnen Imports. */
sealed interface SfxImportOutcome {
    val fileName: String

    data class Imported(val effect: SoundEffect) : SfxImportOutcome {
        override val fileName: String get() = effect.originalName
    }

    /** Dieselbe Datei (Name und Größe) ist schon in der Bibliothek. */
    data class Duplicate(override val fileName: String, val existing: SoundEffect) : SfxImportOutcome

    data class Unsupported(override val fileName: String) : SfxImportOutcome

    data class Unreadable(override val fileName: String, val reason: String) : SfxImportOutcome
}

/**
 * Projektübergreifende SFX-Bibliothek. Jeder Soundeffekt ist eine Kopie im SFX-Ordner der App;
 * die Originaldatei wird beim Import nur gelesen. Das Inhaltsverzeichnis (`library.json`) wird
 * atomar geschrieben und überdauert App-Neustarts.
 *
 * Löschen entfernt nur den Bibliothekseintrag. Die Audiodatei bleibt liegen, damit Projekte, die
 * den Soundeffekt schon verwenden (oder ihn per Rückgängig zurückholen), weiter funktionieren;
 * [collectGarbage] entfernt beim App-Start nur Dateien, auf die kein Projekt mehr verweist.
 */
interface SfxRepository {
    val library: StateFlow<SfxLibrary>

    /** Ordner der Kopien. */
    val directory: File

    /** file://-URI der Kopie (für Wiedergabe, Wellenform und Projekte). */
    fun uriOf(effect: SoundEffect): String

    /**
     * Kopiert eine Audiodatei in die Bibliothek. [open] liefert den Inhalt des Originals,
     * [describe] liest Dauer und Tonformat der Kopie (Engine-Probe).
     */
    suspend fun import(
        originalName: String,
        mimeType: String?,
        open: () -> InputStream,
        describe: suspend (uri: String) -> MediaAsset?,
    ): SfxImportOutcome

    suspend fun rename(id: String, name: String)

    suspend fun setCategory(id: String, category: String?)

    suspend fun addCategory(name: String)

    suspend fun removeCategory(name: String)

    /** Entfernt den Eintrag; die Datei bleibt bis zum nächsten Aufräumen erhalten. */
    suspend fun delete(id: String)

    /**
     * Löscht Dateien im SFX-Ordner, die weder in der Bibliothek stehen noch von einem Projekt
     * ([referencedUris]) verwendet werden, sowie abgebrochene Importe. Liefert die Anzahl.
     */
    suspend fun collectGarbage(referencedUris: Set<String>): Int
}

/** Importiert die im Dateimanager gewählten Dateien (URIs) nacheinander in die Bibliothek. */
fun interface SfxImporter {
    suspend fun import(uris: List<String>, onProgress: (done: Int, total: Int) -> Unit): List<SfxImportOutcome>
}

class FileSfxRepository(
    override val directory: File,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val idGenerator: () -> String = { "sfx-" + UUID.randomUUID().toString().take(8) },
    /** Dateien, die jünger sind, übergeht das Aufräumen (ein Import könnte gerade laufen). */
    private val recentGraceMs: Long = 10 * 60 * 1000L,
) : SfxRepository {
    private val mutex = Mutex()
    private val indexFile = File(directory, INDEX)
    private val state = MutableStateFlow(read())
    override val library: StateFlow<SfxLibrary> = state.asStateFlow()

    override fun uriOf(effect: SoundEffect): String = "file://" + File(directory, effect.fileName).absolutePath

    private fun read(): SfxLibrary {
        if (!indexFile.exists()) return SfxLibrary()
        val parsed = runCatching { json.decodeFromString(SfxLibrary.serializer(), indexFile.readText()) }.getOrNull() ?: return SfxLibrary()
        // Einträge ohne Datei (z. B. von Hand gelöscht) nicht anzeigen
        return parsed.copy(effects = parsed.effects.filter { File(directory, it.fileName).isFile })
    }

    private fun write(library: SfxLibrary) {
        directory.mkdirs()
        val temp = File(directory, "$INDEX.tmp")
        temp.writeText(json.encodeToString(SfxLibrary.serializer(), library))
        if (!temp.renameTo(indexFile)) {
            temp.copyTo(indexFile, overwrite = true)
            temp.delete()
        }
    }

    private suspend fun update(transform: (SfxLibrary) -> SfxLibrary) = withContext(NonCancellable) {
        mutex.withLock {
            val next = transform(state.value)
            if (next != state.value) {
                withContext(ioDispatcher) { write(next) }
                state.value = next
            }
        }
    }

    override suspend fun import(
        originalName: String,
        mimeType: String?,
        open: () -> InputStream,
        describe: suspend (uri: String) -> MediaAsset?,
    ): SfxImportOutcome = withContext(NonCancellable) {
        val format = SfxLibraryOps.formatOf(originalName, mimeType) ?: return@withContext SfxImportOutcome.Unsupported(originalName)
        val extension = originalName.substringAfterLast('.', "").lowercase().takeIf { it in SfxLibraryOps.supportedExtensions }
            ?: format.extensions.first()
        val id = idGenerator()
        val fileName = "$id.$extension"
        val target = File(directory, fileName)
        val temp = File(directory, "$fileName$PARTIAL")
        // 1) Kopieren (das Original wird nur gelesen)
        val size = try {
            withContext(ioDispatcher) {
                directory.mkdirs()
                open().use { input -> temp.outputStream().use { output -> input.copyTo(output, 64 * 1024) } }
                temp.length()
            }
        } catch (t: Throwable) {
            temp.delete()
            return@withContext SfxImportOutcome.Unreadable(originalName, t.message ?: "Datei konnte nicht gelesen werden")
        }
        if (size <= 0L) {
            temp.delete()
            return@withContext SfxImportOutcome.Unreadable(originalName, "Datei ist leer")
        }
        state.value.effects.firstOrNull { it.originalName == originalName && it.fileSizeBytes == size }?.let { existing ->
            temp.delete()
            return@withContext SfxImportOutcome.Duplicate(originalName, existing)
        }
        withContext(ioDispatcher) {
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
        }
        // 2) Prüfen: lässt sich die Kopie als Audio lesen?
        val uri = "file://" + target.absolutePath
        val info = runCatching { describe(uri) }.getOrNull()
        if (info == null || info.durationUs <= 0L || (!info.hasAudio && info.audioCodec == null && info.sampleRate == null)) {
            withContext(ioDispatcher) { target.delete() }
            return@withContext SfxImportOutcome.Unreadable(originalName, "Kein lesbarer Ton")
        }
        val effect = SoundEffect(
            id = id,
            name = SfxLibraryOps.displayName(originalName),
            fileName = fileName,
            originalName = originalName,
            format = format,
            durationUs = info.durationUs,
            fileSizeBytes = size,
            sampleRate = info.sampleRate,
            channelCount = info.channelCount,
            audioCodec = info.audioCodec,
            bitrate = info.bitrate,
            importedAt = clock(),
        )
        update { it.copy(effects = it.effects + effect) }
        SfxImportOutcome.Imported(effect)
    }

    override suspend fun rename(id: String, name: String) = update { SfxLibraryOps.rename(it, id, name) }

    override suspend fun setCategory(id: String, category: String?) = update { SfxLibraryOps.setCategory(it, id, category) }

    override suspend fun addCategory(name: String) = update { SfxLibraryOps.addCategory(it, name) }

    override suspend fun removeCategory(name: String) = update { SfxLibraryOps.removeCategory(it, name) }

    override suspend fun delete(id: String) = update { SfxLibraryOps.remove(it, id) }

    override suspend fun collectGarbage(referencedUris: Set<String>): Int = withContext(NonCancellable) {
        mutex.withLock {
            withContext(ioDispatcher) {
                val keep = state.value.effects.mapTo(mutableSetOf()) { it.fileName }
                val files = directory.listFiles { f -> f.isFile && f.name != INDEX }.orEmpty()
                var removed = 0
                val now = System.currentTimeMillis()
                for (file in files) {
                    // Gerade laufende Importe (frische Dateien) nie anfassen
                    if (recentGraceMs > 0 && now - file.lastModified() in 0 until recentGraceMs) continue
                    val partial = file.name.endsWith(PARTIAL) || file.name.endsWith(".tmp")
                    val referenced = "file://" + file.absolutePath in referencedUris
                    if (partial || (file.name !in keep && !referenced)) {
                        if (file.delete()) removed++
                    }
                }
                removed
            }
        }
    }

    private companion object {
        const val INDEX = "library.json"
        const val PARTIAL = ".part"
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = false; prettyPrint = false }
    }
}
