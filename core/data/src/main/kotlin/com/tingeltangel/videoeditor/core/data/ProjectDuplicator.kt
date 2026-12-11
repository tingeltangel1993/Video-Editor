package com.tingeltangel.videoeditor.core.data

import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.core.model.MediaType
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.ProjectNames
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import java.io.IOException
import java.util.UUID

/** Ergebnis von [ProjectDuplicator.duplicate]. */
sealed interface DuplicateResult {
    /**
     * Kopie gespeichert. [missingMedia]: Mediendateien, die schon im Original fehlen (die Kopie
     * verweist wie das Original darauf und lässt sich genauso neu zuordnen); [danglingClips]:
     * Clips, deren Medium im Projekt nicht (mehr) eingetragen ist – unverändert mitkopiert.
     */
    data class Success(val project: Project, val missingMedia: List<MediaAsset> = emptyList(), val danglingClips: Int = 0) : DuplicateResult

    data class Failure(val reason: String) : DuplicateResult
}

/**
 * Dupliziert ein Projekt vollständig und unabhängig vom Original.
 *
 * Was ein Projekt ausmacht, steht vollständig in seiner Projektdatei: Spuren samt Reihenfolge,
 * Clips mit Position, Schnitt und Trimmung, Tempo und Zwischenbildern, Lautstärke, Audioeffekte
 * und EQ, Übergänge, Videoeffekte, Farbe und LUT-Zuweisungen, Masken, Texte, Keyframes,
 * Medienpool, Projekteinstellungen und die gespeicherte Ansicht. Die Kopie ist eine eigene Datei
 * mit neuer Projekt-ID; ihre Daten werden über einen vollständigen Schreib-/Lesedurchlauf neu
 * aufgebaut, es gibt keine gemeinsam genutzten veränderbaren Objekte. IDs von Clips, Spuren und
 * Medien gelten nur innerhalb ihrer Projektdatei und bleiben gleich (Verknüpfungen, Keyframe- und
 * Maskenverweise bleiben so gültig).
 *
 * Gemeinsam genutzt werden nur die unveränderten Mediendateien (Videos, Bilder, Ton; auch die bei
 * einem Import in den App-Speicher kopierten – sie werden beim Löschen eines Projekts nicht
 * gelöscht) sowie abgeleitete, schreibgeschützte Zwischenspeicher (Filmstreifen, Wellenformen,
 * Tonfassungen). Ein im Editor gewähltes Vorschaubild wird als eigene Datei kopiert.
 */
class ProjectDuplicator(
    private val repository: ProjectRepository,
    private val thumbnails: ProjectThumbnails = NoProjectThumbnails,
    /** Ist die Mediendatei lesbar? (nur für den Hinweis; die Kopie entsteht trotzdem) */
    private val mediaAvailable: suspend (MediaAsset) -> Boolean = { true },
    /** Freier Platz im Projektordner in Byte. */
    private val freeBytes: () -> Long = { Long.MAX_VALUE },
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val idGenerator: () -> String = { UUID.randomUUID().toString() },
) {
    suspend fun duplicate(projectId: String): DuplicateResult {
        val original = try {
            repository.getProject(projectId)
        } catch (e: Exception) {
            null
        } ?: return DuplicateResult.Failure("Das Projekt konnte nicht gelesen werden")

        // Vollständiger Durchlauf durch das Dateiformat: neue, unabhängige Objekte; lässt sich das
        // Projekt nicht schreiben und wieder lesen, wird keine halbe Kopie angelegt
        val text = try {
            json.encodeToString(Project.serializer(), original)
        } catch (e: Exception) {
            return DuplicateResult.Failure("Die Projektdaten sind unvollständig und lassen sich nicht kopieren")
        }
        val needed = text.toByteArray(Charsets.UTF_8).size.toLong()
        // Projektdatei + Sicherung + Probe, dazu Reserve
        if (freeBytes() < needed * 3 + RESERVE_BYTES) {
            return DuplicateResult.Failure("Nicht genug freier Speicher für die Kopie")
        }
        val existing = runCatching { repository.observeProjects().first() }.getOrDefault(emptyList())
        val names = existing.map { it.name }
        val ids = existing.mapTo(HashSet()) { it.id }
        val now = clock()
        val copy = try {
            json.decodeFromString(Project.serializer(), text)
        } catch (e: Exception) {
            return DuplicateResult.Failure("Die Projektdaten sind unvollständig und lassen sich nicht kopieren")
        }.copy(
            id = generateSequence { idGenerator() }.first { it != original.id && it !in ids },
            name = ProjectNames.copyName(original.name, names),
            createdAt = now,
            modifiedAt = now,
            revision = 0L,
        )
        try {
            repository.saveProject(copy)
        } catch (e: IOException) {
            return DuplicateResult.Failure("Die Kopie konnte nicht gespeichert werden: ${e.message ?: "Schreibfehler"}")
        } catch (e: Exception) {
            return DuplicateResult.Failure("Die Kopie konnte nicht gespeichert werden")
        }
        // Gespeicherter Stand muss genau der Kopie entsprechen
        val stored = repository.getProject(copy.id)
        if (stored == null || stored.timeline != copy.timeline || stored.mediaPool != copy.mediaPool || stored.settings != copy.settings) {
            runCatching { repository.deleteProject(copy.id) }
            return DuplicateResult.Failure("Die Kopie ließ sich nicht vollständig speichern")
        }
        if (thumbnails.isCustom(original.id)) runCatching { thumbnails.copyCustom(original.id, copy.id) }

        val poolIds = copy.mediaPool.mapTo(HashSet()) { it.id }
        val dangling = copy.timeline.tracks.sumOf { t -> t.clips.count { it.type != MediaType.TEXT && it.assetId !in poolIds } }
        val missing = copy.mediaPool.filter { asset -> runCatching { !mediaAvailable(asset) }.getOrDefault(false) }
        return DuplicateResult.Success(copy, missing, dangling)
    }

    private companion object {
        const val RESERVE_BYTES = 1L * 1024 * 1024

        /** Dieselben Regeln wie die Projektdateien: Standardwerte werden mitgelesen. */
        val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
    }
}
