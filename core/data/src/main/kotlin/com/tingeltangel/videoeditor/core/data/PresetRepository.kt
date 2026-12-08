package com.tingeltangel.videoeditor.core.data

import com.tingeltangel.videoeditor.core.model.EffectPreset
import com.tingeltangel.videoeditor.core.model.EffectType
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Eigene Effekt-Presets (EQ-Kurven, Kompressor-Einstellungen …), projektübergreifend gespeichert.
 * Werkspresets kommen aus [com.tingeltangel.videoeditor.core.model.BuiltInPresets].
 */
interface PresetRepository {
    val presets: StateFlow<List<EffectPreset>>

    /** Speichert (oder ersetzt gleichnamig, je Effekttyp) ein Preset. */
    suspend fun save(preset: EffectPreset)

    suspend fun delete(type: EffectType, name: String)
}

/** Im Speicher (Tests, Vorschau). */
class InMemoryPresetRepository(initial: List<EffectPreset> = emptyList()) : PresetRepository {
    private val state = MutableStateFlow(initial)
    override val presets: StateFlow<List<EffectPreset>> = state.asStateFlow()

    override suspend fun save(preset: EffectPreset) = state.update { PresetList.upsert(it, preset) }

    override suspend fun delete(type: EffectType, name: String) = state.update { PresetList.remove(it, type, name) }
}

/** Alle eigenen Presets in einer JSON-Datei (atomar geschrieben). */
class FilePresetRepository(
    private val file: File,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : PresetRepository {
    private val mutex = Mutex()
    private val state = MutableStateFlow(read())
    override val presets: StateFlow<List<EffectPreset>> = state.asStateFlow()

    override suspend fun save(preset: EffectPreset) = change { PresetList.upsert(it, preset) }

    override suspend fun delete(type: EffectType, name: String) = change { PresetList.remove(it, type, name) }

    private suspend fun change(transform: (List<EffectPreset>) -> List<EffectPreset>) = withContext(NonCancellable) {
        mutex.withLock {
            val next = transform(state.value)
            withContext(ioDispatcher) { write(next) }
            state.value = next
        }
    }

    private fun read(): List<EffectPreset> =
        runCatching { if (file.exists()) json.decodeFromString(serializer, file.readText()) else emptyList() }.getOrDefault(emptyList())

    private fun write(presets: List<EffectPreset>) {
        file.parentFile?.mkdirs()
        val temp = File(file.parentFile, file.name + ".tmp")
        temp.writeText(json.encodeToString(serializer, presets))
        if (!temp.renameTo(file)) {
            temp.copyTo(file, overwrite = true)
            temp.delete()
        }
    }

    private companion object {
        val serializer = ListSerializer(EffectPreset.serializer())
        val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            prettyPrint = true
        }
    }
}

internal object PresetList {
    fun upsert(list: List<EffectPreset>, preset: EffectPreset): List<EffectPreset> {
        val clean = preset.copy(name = preset.name.trim(), builtIn = false)
        if (clean.name.isEmpty()) return list
        val index = list.indexOfFirst { it.type == clean.type && it.name.equals(clean.name, ignoreCase = true) }
        return if (index >= 0) list.toMutableList().apply { set(index, clean) } else list + clean
    }

    fun remove(list: List<EffectPreset>, type: EffectType, name: String) =
        list.filterNot { it.type == type && it.name.equals(name, ignoreCase = true) }
}
