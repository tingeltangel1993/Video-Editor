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
import java.util.UUID

/**
 * Speichert jedes Projekt als eigene JSON-Datei in [directory].
 * Schreibvorgänge sind atomar (temporäre Datei + rename) und werden nicht abgebrochen,
 * wenn der aufrufende Bildschirm geschlossen wird.
 */
class FileProjectRepository(
    private val directory: File,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val idGenerator: () -> String = { UUID.randomUUID().toString() },
) : ProjectRepository {

    private val mutex = Mutex()
    private val cache = MutableStateFlow<Map<String, Project>?>(null)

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

    override suspend fun deleteProject(id: String) = withContext(NonCancellable) {
        ensureLoaded()
        mutex.withLock {
            withContext(ioDispatcher) { fileFor(id).delete() }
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
        val files = directory.listFiles { file -> file.isFile && file.name.endsWith(EXTENSION) }.orEmpty()
        return files
            .mapNotNull { file -> runCatching { ProjectMigrations.migrate(json.decodeFromString(Project.serializer(), file.readText())) }.getOrNull() }
            .associateBy { it.id }
    }

    private fun write(project: Project) {
        if (!directory.exists()) directory.mkdirs()
        val target = fileFor(project.id)
        val temp = File(directory, "${project.id}$EXTENSION.tmp")
        temp.writeText(json.encodeToString(Project.serializer(), project))
        if (!temp.renameTo(target)) {
            temp.copyTo(target, overwrite = true)
            temp.delete()
        }
    }

    private fun fileFor(id: String) = File(directory, "$id$EXTENSION")

    private companion object {
        const val EXTENSION = ".vep.json"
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
