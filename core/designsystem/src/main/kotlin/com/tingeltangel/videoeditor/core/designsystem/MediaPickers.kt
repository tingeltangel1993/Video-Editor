package com.tingeltangel.videoeditor.core.designsystem

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Collections
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat

/** Wege, Medien auszuwählen. */
enum class MediaSource(val label: String, val description: String) {
    /** `ACTION_GET_CONTENT` mit Auswahl der App: Samsung-Galerie, Google Fotos, Dateien … */
    GALLERY("Galerie", "Galerie-App des Smartphones (z. B. Samsung Galerie, Google Fotos) – Videos und Fotos, Mehrfachauswahl"),

    /** Android-Fotoauswahl (Photo Picker), ohne Berechtigung, Zugriff bleibt dauerhaft. */
    PHOTO_PICKER("Fotoauswahl", "Android-Fotoauswahl – Videos und Fotos aus allen Alben, Mehrfachauswahl"),

    /** `ACTION_OPEN_DOCUMENT` (Storage Access Framework): auch Audio, Downloads, Cloud. */
    FILES("Dateien", "Dateimanager – Videos, Fotos und Audio, auch Downloads und Cloud-Speicher"),
}

/** MIME-Typen, die die App übernehmen kann. */
val ImportMimeTypes = arrayOf("video/*", "image/*", "audio/*")

/**
 * `ACTION_GET_CONTENT` über die App-Auswahl des Systems, damit die Galerie-App des Herstellers
 * (Samsung Galerie) wählbar ist; Mehrfachauswahl über `EXTRA_ALLOW_MULTIPLE`. Das Ergebnis enthält
 * die gewählten Inhalte mit vorübergehender Leseberechtigung.
 */
class GalleryContentContract : ActivityResultContract<Unit, List<Uri>>() {
    override fun createIntent(context: Context, input: Unit): Intent {
        val pick = Intent(Intent.ACTION_GET_CONTENT).apply {
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("video/*", "image/*"))
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            putExtra(Intent.EXTRA_LOCAL_ONLY, false)
        }
        return Intent.createChooser(pick, "Videos und Fotos auswählen mit …")
    }

    override fun parseResult(resultCode: Int, intent: Intent?): List<Uri> {
        if (resultCode != Activity.RESULT_OK || intent == null) return emptyList()
        val uris = LinkedHashSet<Uri>()
        intent.clipData?.let { clip -> for (i in 0 until clip.itemCount) clip.getItemAt(i).uri?.let(uris::add) }
        intent.data?.let(uris::add)
        return uris.toList()
    }
}

/** Öffnet die Quellenwahl; nach der Auswahl (und ggf. Leseberechtigung) kommen die URIs. */
class MediaImportLauncher internal constructor(private val visible: MutableState<Boolean>) {
    fun open() {
        visible.value = true
    }
}

/**
 * Medienauswahl mit drei Wegen ([MediaSource]). Mediathek-URIs (Galerie) werden nur dann dauerhaft
 * verwendbar, wenn die App Medien lesen darf – dann wird die Berechtigung erfragt, bevor die
 * Auswahl weitergereicht wird (ohne sie kopiert der Import die Dateien in den App-Speicher).
 */
@Composable
fun rememberMediaImportLauncher(onPicked: (List<Uri>) -> Unit): MediaImportLauncher {
    val context = LocalContext.current
    val visible = remember { mutableStateOf(false) }
    val deliver by rememberUpdatedState(onPicked)
    var waiting by remember { mutableStateOf<List<Uri>>(emptyList()) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val uris = waiting
        waiting = emptyList()
        if (uris.isNotEmpty()) deliver(uris)
    }
    val handle: (List<Uri>) -> Unit = { uris ->
        if (uris.isNotEmpty()) {
            val missing = missingMediaPermissions(context, uris)
            if (missing.isEmpty()) {
                deliver(uris)
            } else {
                waiting = uris
                permission.launch(missing.toTypedArray())
            }
        }
    }
    val gallery = rememberLauncherForActivityResult(GalleryContentContract(), handle)
    val photos = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(), handle)
    val files = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments(), handle)

    if (visible.value) {
        MediaSourceDialog(
            onPick = { source ->
                visible.value = false
                launch(source, gallery, photos, files)
            },
            onDismiss = { visible.value = false },
        )
    }
    return remember { MediaImportLauncher(visible) }
}

private fun launch(
    source: MediaSource,
    gallery: ActivityResultLauncher<Unit>,
    photos: ActivityResultLauncher<PickVisualMediaRequest>,
    files: ActivityResultLauncher<Array<String>>,
) {
    when (source) {
        MediaSource.GALLERY -> gallery.launch(Unit)
        MediaSource.PHOTO_PICKER -> photos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
        MediaSource.FILES -> files.launch(ImportMimeTypes)
    }
}

/**
 * Leseberechtigungen, die für dauerhafte Mediathek-Verweise fehlen. Fotoauswahl-URIs
 * (`content://media/picker/…`) brauchen keine – sie bekommen eine dauerhafte URI-Freigabe.
 */
fun missingMediaPermissions(context: Context, uris: List<Uri>): List<String> {
    val fromMediaStore = uris.any { it.authority == "media" && it.pathSegments.firstOrNull() != "picker" }
    if (!fromMediaStore) return emptyList()
    val needed = if (Build.VERSION.SDK_INT >= 33) {
        listOf(Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_AUDIO)
    } else {
        listOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }
    return needed.filter { ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED }
}

/** Auswahl der Quelle: Galerie, Fotoauswahl oder Dateien. */
@Composable
fun MediaSourceDialog(onPick: (MediaSource) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Medien importieren") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.testTag("media_source_dialog")) {
                MediaSource.entries.forEach { source ->
                    SourceRow(
                        icon = when (source) {
                            MediaSource.GALLERY -> Icons.Rounded.Collections
                            MediaSource.PHOTO_PICKER -> Icons.Rounded.PhotoLibrary
                            MediaSource.FILES -> Icons.Rounded.FolderOpen
                        },
                        title = source.label,
                        subtitle = source.description,
                        onClick = { onPick(source) },
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

@Composable
private fun SourceRow(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(VeColors.SurfaceHigh)
            .clickable(onClick = onClick)
            .semantics { contentDescription = "Importieren aus $title" }
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(VeColors.AccentMuted),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = VeColors.OnAccentMuted)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = VeColors.TextPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = VeColors.TextSecondary)
        }
    }
}
