package com.tingeltangel.videoeditor.core.data

import com.tingeltangel.videoeditor.core.model.BuiltInLuts
import com.tingeltangel.videoeditor.core.model.CubeLut
import com.tingeltangel.videoeditor.core.model.CubeParseException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** Eintrag der LUT-Bibliothek. */
data class LutInfo(val id: String, val name: String, val size: Int, val builtIn: Boolean)

/**
 * LUT-Bibliothek: eingebaute LUTs und importierte .cube-Dateien (projektübergreifend).
 * [load] ist threadsicher und schnell (Cache) – die Render-Engine liest darüber.
 */
interface LutRepository {
    val luts: StateFlow<List<LutInfo>>

    /** Prüft und speichert eine .cube-Datei; Fehler mit verständlicher Meldung. */
    suspend fun import(fileName: String, text: String): Result<LutInfo>

    suspend fun delete(id: String)

    fun load(id: String): CubeLut?
}

/** Jede importierte LUT liegt als `<id>.cube` in [directory], der Name in der ersten TITLE-Zeile. */
class FileLutRepository(
    private val directory: File,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : LutRepository {
    private val mutex = Mutex()
    private val cache = ConcurrentHashMap<String, CubeLut>()
    private val builtIns = BuiltInLuts.entries.map { LutInfo(it.id, it.name, 33, builtIn = true) }
    private val state = MutableStateFlow(builtIns + scan())
    override val luts: StateFlow<List<LutInfo>> = state.asStateFlow()

    private fun scan(): List<LutInfo> {
        val files = directory.listFiles { f -> f.isFile && f.name.endsWith(EXTENSION) }.orEmpty().sortedBy { it.lastModified() }
        return files.mapNotNull { file ->
            val id = file.name.removeSuffix(EXTENSION)
            val header = runCatching { file.useLines { lines -> lines.take(4).toList() } }.getOrNull() ?: return@mapNotNull null
            val title = header.firstOrNull { it.startsWith("TITLE") }?.substringAfter("TITLE")?.trim()?.trim('"') ?: id
            val size = header.firstOrNull { it.startsWith("LUT_3D_SIZE") }?.substringAfter("LUT_3D_SIZE")?.trim()?.toIntOrNull() ?: 0
            LutInfo(id, title, size, builtIn = false)
        }
    }

    override suspend fun import(fileName: String, text: String): Result<LutInfo> = withContext(NonCancellable) {
        val name = fileName.substringAfterLast('/').substringBeforeLast('.').ifBlank { "LUT" }
        val lut = try {
            withContext(ioDispatcher) { CubeLut.parse(text, name) }
        } catch (e: CubeParseException) {
            return@withContext Result.failure(e)
        } catch (e: IllegalArgumentException) {
            return@withContext Result.failure(CubeParseException(e.message ?: "Ungültige LUT"))
        }
        // Dateiname ist der Anzeigename (TITLE in Fremddateien ist oft leer oder kryptisch)
        val named = CubeLut(name, lut.size, lut.data, lut.domainMin, lut.domainMax)
        val id = "lut-" + UUID.randomUUID().toString().take(8)
        mutex.withLock {
            withContext(ioDispatcher) {
                directory.mkdirs()
                val temp = File(directory, "$id$EXTENSION.tmp")
                temp.writeText(named.toCubeText())
                if (!temp.renameTo(File(directory, "$id$EXTENSION"))) {
                    temp.copyTo(File(directory, "$id$EXTENSION"), overwrite = true)
                    temp.delete()
                }
            }
            cache[id] = named
            val info = LutInfo(id, name, named.size, builtIn = false)
            state.value = state.value + info
            Result.success(info)
        }
    }

    override suspend fun delete(id: String) = withContext(NonCancellable) {
        if (id.startsWith(BUILTIN_PREFIX)) return@withContext
        mutex.withLock {
            withContext(ioDispatcher) { File(directory, "$id$EXTENSION").delete() }
            cache.remove(id)
            state.value = state.value.filterNot { it.id == id }
        }
    }

    override fun load(id: String): CubeLut? {
        cache[id]?.let { return it }
        val lut = if (id.startsWith(BUILTIN_PREFIX)) {
            BuiltInLuts.find(id)?.make()
        } else {
            val file = File(directory, "$id$EXTENSION")
            if (!file.exists()) null else runCatching { CubeLut.parse(file.readText(), id) }.getOrNull()
        } ?: return null
        cache[id] = lut
        return lut
    }

    private companion object {
        const val EXTENSION = ".cube"
        const val BUILTIN_PREFIX = "builtin:"
    }
}
