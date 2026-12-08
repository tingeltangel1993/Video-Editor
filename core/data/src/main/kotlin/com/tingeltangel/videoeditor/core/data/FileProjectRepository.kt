package com.tingeltangel.videoeditor.core.data

import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.ProjectMigrations
import com.tingeltangel.videoeditor.core.model.ProjectSettings
import com.tingeltangel.videoeditor.core.model.Timeline
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID

/**
 * Speichert jedes Projekt als eigene JSON-Datei in [directory] (nur Projektdaten und Verweise
 * auf die Medien – die Videodateien selbst werden nicht kopiert).
 *
 * Sicheres Schreiben: Der neue Stand wird erst vollständig in eine temporäre Datei geschrieben,
 * zur Probe wieder eingelesen und mit `fsync` auf den Datenträger gebracht; dann wird der
 * bisherige Stand als Sicherung (`.bak`) abgelegt und die temporäre Datei atomar an die Stelle
 * der Projektdatei umbenannt. Bei einem Absturz oder Stromausfall bleibt so immer eine
 * vollständige Datei übrig. Ist die Projektdatei beim Laden beschädigt oder fehlt sie, wird die
 * Sicherung geladen ([recoveredFromBackup]). Schreibvorgänge werden nicht abgebrochen, wenn der
 * aufrufende Bildschirm geschlossen wird.
 */
class FileProjectRepository(
    private val directory: File,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val idGenerator: () -> String = { UUID.randomUUID().toString() },
) : ProjectRepository {

    private val mutex = Mutex()
    private val cache = MutableStateFlow<Map<String, Project>?>(null)
    private val recovered = java.util.Collections.synchronizedSet(LinkedHashSet<String>())

    override fun observeProjects(): Flow<List<Project>> = flow {
        ensureLoaded()
        emitAll(
            cache.filterNotNull().map { projects -> projects.values.sortedByDescending { it.modifiedAt } },
        )
    }

    override fun observeProject(id: String): Flow<Project?> =
        observeProjects().map { projects -> projects.firstOrNull { it.id == id } }.distinctUntilChanged()

    override suspend fun getProject(id: String): Project? {
        ensureLoaded()
        return cache.value?.get(id)
    }

    override suspend fun createProject(name: String, settings: ProjectSettings): Project {
        val now = clock()
        val project = Project(
            id = idGenerator(),
            name = name.trim().ifEmpty { DEFAULT_NAME },
            createdAt = now,
            modifiedAt = now,
            settings = settings,
            timeline = Timeline.default(),
        )
        saveProject(project)
        return project
    }

    override suspend fun saveProject(project: Project) = withContext(NonCancellable) {
        ensureLoaded()
        mutex.withLock {
            withContext(ioDispatcher) { write(project) }
            cache.update { (it ?: emptyMap()) + (project.id to project) }
        }
    }

    override suspend fun recoveredFromBackup(): Set<String> {
        ensureLoaded()
        return recovered.toSet()
    }

    override suspend fun deleteProject(id: String) = withContext(NonCancellable) {
        ensureLoaded()
        mutex.withLock {
            withContext(ioDispatcher) {
                fileFor(id).delete()
                backupFor(id).delete()
                tempFor(id).delete()
            }
            cache.update { it?.minus(id) }
        }
    }

    private suspend fun ensureLoaded() {
        if (cache.value != null) return
        mutex.withLock {
            if (cache.value != null) return
            cache.value = withContext(ioDispatcher) { readAll() }
        }
    }

    private fun readAll(): Map<String, Project> {
        if (!directory.exists()) directory.mkdirs()
        val names = directory.listFiles { file -> file.isFile && (file.name.endsWith(EXTENSION) || file.name.endsWith(EXTENSION + BACKUP)) }.orEmpty()
            .map { it.name.removeSuffix(BACKUP).removeSuffix(EXTENSION) }
            .toSortedSet()
        val result = LinkedHashMap<String, Project>()
        for (id in names) {
            val main = read(fileFor(id))
            val project = main ?: read(backupFor(id))?.also { recovered += it.id } ?: continue
            result[project.id] = project
        }
        return result
    }

    private fun read(file: File): Project? {
        if (!file.isFile || file.length() == 0L) return null
        return runCatching { ProjectMigrations.migrate(json.decodeFromString(Project.serializer(), file.readText())) }.getOrNull()
    }

    private fun write(project: Project) {
        if (!directory.exists() && !directory.mkdirs()) throw IOException("Projektordner kann nicht angelegt werden")
        val target = fileFor(project.id)
        val temp = tempFor(project.id)
        val text = json.encodeToString(Project.serializer(), project)
        // Probe: was geschrieben wird, muss sich wieder lesen lassen – sonst bleibt der alte Stand
        json.decodeFromString(Project.serializer(), text)
        val bytes = text.toByteArray(Charsets.UTF_8)
        FileOutputStream(temp).use { out ->
            out.write(bytes)
            out.flush()
            out.fd.sync()
        }
        if (temp.length() != bytes.size.toLong()) {
            temp.delete()
            throw IOException("Projektdatei unvollständig geschrieben (Speicher voll?)")
        }
        // Bisherigen Stand als Sicherung behalten (die Projektdatei selbst bleibt dabei unangetastet)
        if (target.isFile && target.length() > 0) {
            runCatching { target.copyTo(backupFor(project.id), overwrite = true) }
        }
        if (!temp.renameTo(target)) {
            temp.copyTo(target, overwrite = true)
            temp.delete()
        }
    }

    private fun fileFor(id: String) = File(directory, "$id$EXTENSION")
    private fun backupFor(id: String) = File(directory, "$id$EXTENSION$BACKUP")
    private fun tempFor(id: String) = File(directory, "$id$EXTENSION.tmp")

    private companion object {
        const val EXTENSION = ".vep.json"
        const val BACKUP = ".bak"
        const val DEFAULT_NAME = "Unbenanntes Projekt"

        /**
         * Kompakt: Standardwerte werden nicht geschrieben (ein Clip ohne Bearbeitung braucht so
         * wenige Bytes statt eines vollständigen Looks) – kleinere Dateien, schnelleres Laden und
         * Speichern. Ältere, ausführliche Dateien lesen sich unverändert.
         */
        val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = false
            prettyPrint = false
        }
    }
}
