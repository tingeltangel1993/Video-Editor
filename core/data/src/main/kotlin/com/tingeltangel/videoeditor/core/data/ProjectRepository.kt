package com.tingeltangel.videoeditor.core.data

import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.ProjectSettings
import kotlinx.coroutines.flow.Flow

/**
 * Zugriff auf gespeicherte Projekte. Die UI hängt nur an dieser Schnittstelle;
 * die Speicherform (heute JSON-Dateien, später evtl. Room/SQLite) ist austauschbar.
 */
interface ProjectRepository {
    /** Alle Projekte, zuletzt geänderte zuerst. */
    fun observeProjects(): Flow<List<Project>>

    fun observeProject(id: String): Flow<Project?>

    suspend fun getProject(id: String): Project?

    suspend fun createProject(name: String, settings: ProjectSettings): Project

    suspend fun saveProject(project: Project)

    suspend fun deleteProject(id: String)

    /** Projekte, deren Datei beschädigt war und die aus der Sicherung geladen wurden. */
    suspend fun recoveredFromBackup(): Set<String> = emptySet()
}
