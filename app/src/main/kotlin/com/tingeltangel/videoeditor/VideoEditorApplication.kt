package com.tingeltangel.videoeditor

import android.app.Application
import android.content.Context
import com.tingeltangel.videoeditor.core.data.FileProjectRepository
import com.tingeltangel.videoeditor.core.data.ProjectRepository
import com.tingeltangel.videoeditor.engine.android.AndroidEditorEngineFactory
import com.tingeltangel.videoeditor.engine.api.EditorEngineFactory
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

    val engineFactory: EditorEngineFactory =
        AndroidEditorEngineFactory(context)
}
