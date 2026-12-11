package com.tingeltangel.videoeditor.core.data

import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.core.model.MediaFileFormat
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.ProjectSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Dauerhaft gespeicherte Vorschaubilder der Projekte (JPEG im App-Speicher). Automatisch aus dem
 * ersten geeigneten Videoclip, oder ein im Editor gewähltes Projektbild.
 */
interface ProjectThumbnails {
    /** Änderungszähler je Projekt (für das Neuladen in der Oberfläche). */
    val versions: StateFlow<Map<String, Long>>

    /**
     * Pfad zum aktuellen Vorschaubild; erzeugt es neu, wenn sich der Inhalt geändert hat.
     * null = das Projekt hat keine geeigneten Medien (Platzhalter anzeigen).
     */
    suspend fun ensure(project: Project): String?

    /** Gewähltes Projektbild (Bildpunkte ARGB) als Vorschaubild festlegen. */
    suspend fun setCustom(projectId: String, width: Int, height: Int, argb: IntArray): Boolean

    /** Wieder automatisch aus dem ersten Videoclip. */
    suspend fun resetToAutomatic(projectId: String)

    /** true, wenn ein im Editor gewähltes Bild verwendet wird. */
    fun isCustom(projectId: String): Boolean

    /** Vorschaubilder gelöschter Projekte entfernen. */
    suspend fun retainOnly(projectIds: Set<String>)

    /**
     * Ein im Editor gewähltes Vorschaubild von [fromId] als eigene Datei für [toId] übernehmen
     * (Duplikat). Automatische Bilder entstehen für das neue Projekt ohnehin neu. false, wenn es
     * nichts zu kopieren gab.
     */
    suspend fun copyCustom(fromId: String, toId: String): Boolean = false
}

/** Ohne Vorschaubilder (Tests, Bildschirmfotos). */
object NoProjectThumbnails : ProjectThumbnails {
    override val versions: StateFlow<Map<String, Long>> = MutableStateFlow(emptyMap())
    override suspend fun ensure(project: Project): String? = null
    override suspend fun setCustom(projectId: String, width: Int, height: Int, argb: IntArray) = false
    override suspend fun resetToAutomatic(projectId: String) = Unit
    override fun isCustom(projectId: String) = false
    override suspend fun retainOnly(projectIds: Set<String>) = Unit
}

/** Ergebnis eines Medienimports in ein Projekt. */
data class MediaImportReport(
    val imported: List<MediaAsset> = emptyList(),
    val duplicates: Int = 0,
    val unsupported: List<String> = emptyList(),
    val unreadable: List<String> = emptyList(),
    /** Davon in den App-Speicher kopiert (Freigabe ohne dauerhaften Zugriff). */
    val copied: Int = 0,
) {
    val summary: String
        get() {
            val parts = mutableListOf<String>()
            if (imported.isNotEmpty()) parts += if (imported.size == 1) "1 Medium übernommen" else "${imported.size} Medien übernommen"
            if (duplicates > 0) parts += "$duplicates bereits im Projekt"
            if (unsupported.isNotEmpty()) parts += "nicht unterstützt (${MediaFileFormat.supportedLabel}): ${unsupported.joinToString()}"
            if (unreadable.isNotEmpty()) parts += "nicht lesbar: ${unreadable.joinToString()}"
            return parts.joinToString(" · ").ifEmpty { "Nichts übernommen" }
        }
}

/**
 * Übernimmt Medien (vom Dateimanager gewählt oder aus der Galerie geteilt) in ein Projekt:
 * dauerhaften Lesezugriff sichern – geht das nicht, wird die Datei in den App-Speicher kopiert –,
 * Medienpool ergänzen und in der gewählten Reihenfolge an die Timeline anhängen.
 */
interface ProjectMediaImporter {
    /** Liest die Medien nur (ohne Import), z. B. um das Format eines neuen Projekts zu wählen. */
    suspend fun probe(uris: List<String>): List<MediaAsset>

    /**
     * Sichert den Zugriff auf die Dateien (dauerhafte Berechtigung, Mediathek-Verweis oder Kopie)
     * und liest sie ein, ohne ein Projekt zu ändern. [known]: bereits vorhandene URIs (Duplikate).
     * Für den Import ins gerade geöffnete Projekt, das der Editor selbst fortschreibt.
     */
    suspend fun prepare(
        uris: List<String>,
        known: Set<String> = emptySet(),
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): MediaImportReport

    suspend fun importInto(
        projectId: String,
        uris: List<String>,
        addToTimeline: Boolean = true,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): MediaImportReport

    /** Neues Projekt mit Format und Bildrate des ersten Videos. */
    suspend fun settingsFor(uris: List<String>): ProjectSettings
}

/**
 * Von außen übergebene Medien (Teilen aus der Galerie). Die Startseite fragt, in welches Projekt
 * sie sollen, und leert danach den Eingang.
 */
class IncomingMedia {
    private val state = MutableStateFlow<List<String>>(emptyList())
    val pending: StateFlow<List<String>> = state.asStateFlow()

    /** Projekt, das beim Teilen im Editor offen war – wird im Zielfenster vorgewählt. */
    @Volatile var preferredProjectId: String? = null

    fun offer(uris: List<String>) {
        if (uris.isNotEmpty()) state.update { (it + uris).distinct() }
    }

    fun clear() {
        state.value = emptyList()
        preferredProjectId = null
    }
}

/**
 * Merkt sich dauerhaft, welches Projekt gerade im Editor offen ist. Steht der Eintrag beim
 * nächsten App-Start noch da, wurde die App mitten in der Bearbeitung beendet (Absturz, vom System
 * beendet, aus den letzten Apps entfernt) – die Startseite bietet dann „Weiter bearbeiten“ an.
 */
interface EditorSessions {
    fun opened(projectId: String)
    fun closed(projectId: String)

    /** Projekt, dessen Bearbeitung beim letzten Lauf unterbrochen wurde – nur einmal, danach null. */
    fun takeInterrupted(): String?

    /** Gerade im Editor offenes Projekt (auch aus einem anderen Fenster der App), sonst null. */
    fun current(): String? = null
}

class InMemoryEditorSessions(private var interrupted: String? = null) : EditorSessions {
    private var open: String? = null
    override fun opened(projectId: String) {
        open = projectId
    }

    override fun closed(projectId: String) {
        if (open == projectId) open = null
    }

    override fun takeInterrupted(): String? = interrupted.also { interrupted = null }

    override fun current(): String? = open
}
