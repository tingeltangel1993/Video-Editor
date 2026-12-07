package com.tingeltangel.videoeditor.engine.android

import android.content.Context
import com.tingeltangel.videoeditor.engine.api.MediaProbe
import com.tingeltangel.videoeditor.engine.api.MediaServices
import com.tingeltangel.videoeditor.engine.api.PreviewPlayer
import com.tingeltangel.videoeditor.engine.api.ThumbnailProvider

/** Android-Implementierung der Mediendienste: Bordmittel für Analyse/Vorschaubilder, Media3 für die Wiedergabe. */
class AndroidMediaServices(context: Context) : MediaServices {
    private val appContext = context.applicationContext

    override val probe: MediaProbe = AndroidMediaProbe(appContext)
    override val thumbnails: ThumbnailProvider = AndroidThumbnailProvider(appContext)

    override fun createPlayer(): PreviewPlayer = Media3PreviewPlayer(appContext)
}
