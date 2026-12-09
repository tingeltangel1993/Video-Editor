package com.tingeltangel.videoeditor.feature.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tingeltangel.videoeditor.core.designsystem.VeColors
import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.core.model.MediaType
import com.tingeltangel.videoeditor.core.model.Project
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Text zum Speicherstand, z. B. „Gespeichert 14:03:12“. */
fun saveStatusText(status: SaveStatus): String = when {
    status.error != null -> "Nicht gespeichert: ${status.error}"
    status.saving -> "Wird gespeichert …"
    status.unsaved -> "Ungespeicherte Änderungen"
    status.lastSavedAt != null -> "Gespeichert " + SimpleDateFormat("HH:mm:ss", Locale.GERMANY).format(Date(status.lastSavedAt))
    else -> "Noch nicht gespeichert"
}

/**
 * „Speichern“ mit Statuspunkt: grün = alles gespeichert, gelb = Änderungen werden gleich
 * automatisch gespeichert, rot = Speichern fehlgeschlagen.
 */
@Composable
internal fun SaveButton(status: SaveStatus, onSave: () -> Unit, size: Dp = 40.dp) {
    val dot = when {
        status.error != null -> VeColors.Danger
        status.saving || status.unsaved -> WarningColor
        else -> VeColors.Success
    }
    IconButton(
        onClick = onSave,
        modifier = Modifier
            .size(size)
            .testTag("save_button")
            .semantics { stateDescription = saveStatusText(status) },
    ) {
        Box {
            Icon(
                if (status.saving) Icons.Rounded.Sync else Icons.Rounded.Save,
                contentDescription = "Speichern",
                tint = if (status.error != null) VeColors.Danger else VeColors.TextPrimary,
            )
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dot),
            )
        }
    }
}

/** Hinweis oben im Editor: Mediendateien fehlen → „Neu zuordnen“. */
@Composable
internal fun MissingMediaBanner(missing: List<MediaAsset>, actions: EditorActions) {
    Row(
        Modifier
            .widthIn(max = 560.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF3A2A12))
            .clickable { actions.onShowMissingMedia(true) }
            .semantics { contentDescription = "Fehlende Medien neu zuordnen" }
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag("missing_media_banner"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.LinkOff, contentDescription = null, tint = WarningColor, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                if (missing.size == 1) "1 Mediendatei fehlt" else "${missing.size} Mediendateien fehlen",
                style = MaterialTheme.typography.labelLarge,
                color = VeColors.TextPrimary,
            )
            Text(
                missing.joinToString { it.name },
                style = MaterialTheme.typography.labelSmall,
                color = VeColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text("Neu zuordnen", style = MaterialTheme.typography.labelLarge, color = WarningColor)
    }
}

/** Liste der fehlenden Dateien mit „Datei wählen“ je Eintrag. */
@Composable
internal fun MissingMediaDialog(project: Project, missing: List<MediaAsset>, actions: EditorActions) {
    AlertDialog(
        onDismissRequest = { actions.onShowMissingMedia(false) },
        title = { Text("Fehlende Mediendateien") },
        text = {
            Column(
                Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState())
                    .testTag("missing_media_dialog"),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    "Diese Dateien wurden verschoben, gelöscht oder der Zugriff wurde entzogen. Wähle die Datei erneut – Clips, Schnitte und Einstellungen bleiben erhalten.",
                    style = MaterialTheme.typography.bodySmall,
                    color = VeColors.TextSecondary,
                )
                missing.forEach { asset ->
                    val clips = project.timeline.tracks.sumOf { t -> t.clips.count { it.assetId == asset.id } }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(VeColors.SurfaceHigh)
                            .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(asset.name, style = MaterialTheme.typography.labelLarge, color = VeColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${typeName(asset.type)} · in $clips Clip${if (clips == 1) "" else "s"} verwendet",
                                style = MaterialTheme.typography.labelSmall,
                                color = VeColors.TextTertiary,
                            )
                        }
                        TextButton(
                            onClick = { actions.onRelinkMedia(asset) },
                            modifier = Modifier.semantics { contentDescription = "Datei wählen für ${asset.name}" },
                        ) { Text("Datei wählen") }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { actions.onShowMissingMedia(false) }) { Text("Schließen") } },
    )
}

private fun typeName(type: MediaType) = when (type) {
    MediaType.VIDEO -> "Video"
    MediaType.IMAGE -> "Bild"
    MediaType.AUDIO -> "Audio"
    MediaType.TEXT -> "Text"
}

/** Fortschritt beim Import ins geöffnete Projekt. */
@Composable
internal fun ImportStatusBanner(text: String) {
    Column(
        Modifier
            .widthIn(max = 560.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(VeColors.SurfaceRaised)
            .padding(12.dp)
            .testTag("editor_import_status"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = VeColors.TextPrimary)
        LinearProgressIndicator(color = VeColors.Accent, trackColor = VeColors.SurfaceHigh, modifier = Modifier.fillMaxWidth())
    }
}
