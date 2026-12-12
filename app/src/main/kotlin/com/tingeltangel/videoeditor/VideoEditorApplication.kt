package com.tingeltangel.videoeditor

import android.app.Application
import android.content.Context
import android.util.Log
import com.tingeltangel.videoeditor.core.data.FileSfxRepository
import com.tingeltangel.videoeditor.core.data.IncomingMedia
import com.tingeltangel.videoeditor.core.data.ProjectMediaImporter
import com.tingeltangel.videoeditor.core.data.EditorSessions
import com.tingeltangel.videoeditor.core.data.ProjectThumbnails
import com.tingeltangel.videoeditor.core.data.SfxImporter
import com.tingeltangel.videoeditor.core.data.SfxRepository
import com.tingeltangel.videoeditor.core.model.SfxUsage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import com.tingeltangel.videoeditor.core.data.FileLutRepository
import com.tingeltangel.videoeditor.core.data.FilePresetRepository
import com.tingeltangel.videoeditor.core.data.LutRepository
import com.tingeltangel.videoeditor.core.data.FileProjectRepository
import com.tingeltangel.videoeditor.core.data.PresetRepository
import com.tingeltangel.videoeditor.core.data.ProjectRepository
import com.tingeltangel.videoeditor.engine.android.AndroidEditorEngineFactory
import com.tingeltangel.videoeditor.engine.android.AndroidMediaServices
import com.tingeltangel.videoeditor.engine.api.EditorEngineFactory
import com.tingeltangel.videoeditor.engine.api.ExportEngine
import com.tingeltangel.videoeditor.engine.api.MediaServices
import java.io.File

class VideoEditorApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        // Läuft ein Export, hält ein Vordergrund-Dienst die App mit Fortschritt in der Benachrichtigung am Leben.
        ExportService.observe(this, container.exporter)
        // SFX-Ordner aufräumen: nur Dateien, die weder in der Bibliothek stehen noch von einem Projekt
        // verwendet werden (z. B. gelöschte Soundeffekte, die inzwischen kein Projekt mehr braucht).
        // Beim Start gibt es noch keinen Rückgängig-Verlauf, der auf solche Dateien zeigen könnte.
        appScope.launch {
            runCatching {
                val projects = container.projectRepository.observeProjects().first()
                val removed = container.sfxRepository.collectGarbage(SfxUsage.referencedUris(projects))
                if (removed > 0) Log.i("SfxLibrary", "$removed nicht mehr verwendete SFX-Dateien entfernt")
                // Maskendateien der KI-Freistellung, die kein Projekt mehr verwendet (gelöschte Projekte,
                // ersetzte Berechnungen) – Projektkopien teilen sich Dateien, daher über alle Projekte
                val masks = projects.flatMapTo(HashSet()) { com.tingeltangel.videoeditor.core.model.CutoutEdits.maskFiles(it) }
                com.tingeltangel.videoeditor.engine.android.cutout.CutoutMaskStore.cleanUp(this@VideoEditorApplication, masks)
            }
        }
    }

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
}

/**
 * Manuelle Dependency Injection: die einzige Stelle, an der konkrete Implementierungen
 * gewählt werden. Eine neue Engine (z. B. Media3) wird hier eingetauscht – sonst nirgends.
 */
class AppContainer(context: Context) {
    private val projectsDir = File(context.filesDir, "projects")

    val projectRepository: ProjectRepository =
        FileProjectRepository(projectsDir)

    /** Eigene Effekt-Presets, projektübergreifend. */
    val presetRepository: PresetRepository =
        FilePresetRepository(File(context.filesDir, "presets/effects.json"))

    /** Eingebaute und importierte LUTs (.cube). */
    val lutRepository: LutRepository = FileLutRepository(File(context.filesDir, "luts"))

    private val androidEngines = AndroidEditorEngineFactory(context) { id -> lutRepository.load(id) }

    val engineFactory: EditorEngineFactory = androidEngines

    /** Ein Export für die ganze App (läuft weiter, wenn der Editor geschlossen wird). */
    val exporter: ExportEngine get() = androidEngines.exporter

    val mediaServices: MediaServices =
        AndroidMediaServices(context)

    /** Projektübergreifende SFX-Bibliothek: Kopien in files/sfx, Inhaltsverzeichnis library.json. */
    val sfxRepository: SfxRepository = FileSfxRepository(File(context.filesDir, "sfx"))

    val sfxImporter: SfxImporter = AndroidSfxImporter(context, sfxRepository, mediaServices.probe)

    /** Dauerhafte Projekt-Vorschaubilder (files/thumbnails/projects). */
    val projectThumbnails: ProjectThumbnails =
        AndroidProjectThumbnails(context, File(context.filesDir, "thumbnails/projects"), mediaServices.thumbnails)

    /** Projekte duplizieren (Startseite, Projektübersicht): eigene Datei, gemeinsame Mediendateien. */
    val projectDuplicator = com.tingeltangel.videoeditor.core.data.ProjectDuplicator(
        repository = projectRepository,
        thumbnails = projectThumbnails,
        mediaAvailable = { asset -> mediaServices.probe.isAvailable(asset.uri) },
        freeBytes = { projectsDir.apply { mkdirs() }.usableSpace },
    )

    /** Medien in ein Projekt übernehmen (Startseite, Teilen aus der Galerie). */
    val mediaImporter: ProjectMediaImporter = AndroidProjectMediaImporter(context, projectRepository, mediaServices.probe)

    /** Aus anderen Apps geteilte Medien, bis die Startseite sie einem Projekt zuordnet. */
    val incomingMedia = IncomingMedia()

    /** Schriften (mitgeliefert und importiert), Spracherkennung (Whisper, auf dem Gerät), SRT-Dateien. */
    val fonts: com.tingeltangel.videoeditor.engine.api.text.FontCatalog =
        com.tingeltangel.videoeditor.engine.android.text.AndroidFontRepository.shared(context)
    val speech = com.tingeltangel.videoeditor.engine.android.speech.AndroidSpeechRecognizer.shared(context)
    val subtitleFiles: com.tingeltangel.videoeditor.engine.api.text.SubtitleFiles =
        com.tingeltangel.videoeditor.engine.android.text.AndroidSubtitleFiles(context)

    /**
     * Welches Projekt im Editor offen ist – erkennt beim nächsten Start eine unterbrochene Bearbeitung.
     * Austauschbar, damit Gerätetests einen Neustart nach Absturz nachstellen können.
     */
    var editorSessions: EditorSessions = SharedPreferencesEditorSessions(context)
}

/**
 * [EditorSessions] in den SharedPreferences, synchron geschrieben (`commit`), damit der Eintrag
 * auch einen Absturz direkt danach übersteht. Beim Anlegen (= App-Start) wird ein noch stehender
 * Eintrag als unterbrochene Bearbeitung übernommen.
 */
class SharedPreferencesEditorSessions(context: Context) : EditorSessions {
    private val prefs = context.getSharedPreferences("editor_session", Context.MODE_PRIVATE)
    @Volatile private var interrupted: String? = prefs.getString(KEY_OPEN, null)

    override fun opened(projectId: String) {
        prefs.edit().putString(KEY_OPEN, projectId).commit()
    }

    override fun closed(projectId: String) {
        if (prefs.getString(KEY_OPEN, null) == projectId) prefs.edit().remove(KEY_OPEN).commit()
    }

    override fun takeInterrupted(): String? = interrupted.also { interrupted = null }

    override fun current(): String? = prefs.getString(KEY_OPEN, null)

    private companion object {
        const val KEY_OPEN = "open_project"
    }
}
