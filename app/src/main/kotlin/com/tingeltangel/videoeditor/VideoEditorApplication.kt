package com.tingeltangel.videoeditor

import android.app.Application
import android.content.Context
import com.tingeltangel.videoeditor.core.data.FileLutRepository
import com.tingeltangel.videoeditor.core.data.FilePresetRepository
import com.tingeltangel.videoeditor.core.data.LutRepository
import com.tingeltangel.videoeditor.core.data.FileProjectRepository
import com.tingeltangel.videoeditor.core.data.PresetRepository
import com.tingeltangel.videoeditor.core.data.ProjectRepository
import com.tingeltangel.videoeditor.engine.android.AndroidEditorEngineFactory
import com.tingeltangel.videoeditor.engine.android.AndroidMediaServices
import com.tingeltangel.videoeditor.engine.api.EditorEngineFactory
import com.tingeltangel.videoeditor.engine.api.MediaServices
import java.io.File

class VideoEditorApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}

/**
 * Manuelle Dependency Injection: die einzige Stelle, an der konkrete Implementierungen
 * gewählt werden. Eine neue Engine (z. B. Media3) wird hier eingetauscht – sonst nirgends.
 */
class AppContainer(context: Context) {
    val projectRepository: ProjectRepository =
        FileProjectRepository(File(context.filesDir, "projects"))

    /** Eigene Effekt-Presets, projektübergreifend. */
    val presetRepository: PresetRepository =
        FilePresetRepository(File(context.filesDir, "presets/effects.json"))

    /** Eingebaute und importierte LUTs (.cube). */
    val lutRepository: LutRepository = FileLutRepository(File(context.filesDir, "luts"))

    val engineFactory: EditorEngineFactory =
        AndroidEditorEngineFactory(context) { id -> lutRepository.load(id) }

    val mediaServices: MediaServices =
        AndroidMediaServices(context)
}
