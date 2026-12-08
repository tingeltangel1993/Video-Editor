package com.tingeltangel.videoeditor

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.tingeltangel.videoeditor.core.designsystem.VideoEditorTheme
import com.tingeltangel.videoeditor.navigation.VideoEditorNavHost

class MainActivity : ComponentActivity() {
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        (application as VideoEditorApplication).container.incomingMedia.offer(SharedMedia.uris(intent))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        val container = (application as VideoEditorApplication).container
        // Aus der Galerie geteilt („Teilen“ → Video Editor): einmal übernehmen, nicht nach Wiederherstellung erneut
        if (savedInstanceState == null) container.incomingMedia.offer(SharedMedia.uris(intent))
        setContent {
            VideoEditorTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    VideoEditorNavHost(container)
                }
            }
        }
    }
}

/** Liest geteilte Medien aus ACTION_SEND, ACTION_SEND_MULTIPLE und ACTION_VIEW. */
object SharedMedia {
    fun uris(intent: Intent?): List<String> {
        intent ?: return emptyList()
        val found = LinkedHashSet<Uri>()
        when (intent.action) {
            Intent.ACTION_SEND -> stream(intent)?.let(found::add)
            Intent.ACTION_SEND_MULTIPLE -> found += streams(intent)
            Intent.ACTION_VIEW, Intent.ACTION_EDIT -> intent.data?.let(found::add)
            else -> return emptyList()
        }
        intent.clipData?.let { clip -> for (i in 0 until clip.itemCount) clip.getItemAt(i).uri?.let(found::add) }
        return found.filter { it.scheme == "content" || it.scheme == "file" }.map { it.toString() }
    }

    @Suppress("DEPRECATION")
    private fun stream(intent: Intent): Uri? =
        if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java) else intent.getParcelableExtra(Intent.EXTRA_STREAM)

    @Suppress("DEPRECATION")
    private fun streams(intent: Intent): List<Uri> =
        (if (Build.VERSION.SDK_INT >= 33) intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java) else intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM))
            .orEmpty().filterNotNull()
}
