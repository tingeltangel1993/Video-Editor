package com.tingeltangel.videoeditor.feature.editor

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.testTag as semanticsTestTag
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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

/** Rot einer laufenden Aufnahme. */
internal val RecordRed = Color(0xFFFF3B30)

/**
 * Rückmeldung für „Speichern“ wie bei einer Kameraaufnahme: ein dünner Rahmen blitzt um die
 * Vorschau auf, oben rechts leuchtet ein roter Aufnahmepunkt. Solange tatsächlich gespeichert wird,
 * pulsiert der Punkt (auch bei langen Vorgängen); ist der Stand auf dem Datenträger, blitzt der
 * Rahmen ein zweites Mal und beides blendet aus. Schlägt das Speichern fehl, blendet die Animation
 * ohne diese Bestätigung aus (der Fehler steht am Speichern-Knopf und als Hinweis).
 *
 * Reine Zeichenebene: kein Abdunkeln, kein Text, keine Berührungen (darunter bleibt alles
 * bedienbar), keine Neuzusammensetzung je Bild – die Werte werden nur beim Zeichnen gelesen.
 */
@Composable
internal fun SaveFeedbackOverlay(feedback: SaveFeedback?, onFinished: (Long) -> Unit, modifier: Modifier = Modifier) {
    var finishedId by remember { mutableLongStateOf(-1L) }
    val current = feedback?.takeIf { it.id != finishedId } ?: return
    // Vorschau/Bildschirmfotos (ohne laufende Uhr): Höhepunkt der Animation als Standbild
    val still = LocalInspectionMode.current
    val frame = remember(current.id) { Animatable(if (still) 1f else 0f) }
    val dot = remember(current.id) { Animatable(if (still) 1f else 0f) }
    val glow = remember(current.id) { Animatable(if (still) 0.8f else 0f) }
    val startedAt = remember(current.id) { System.currentTimeMillis() }

    if (!still) LaunchedEffect(current.id) {
        // Auftakt: Rahmen blitzt auf und bleibt schwach stehen, der Punkt leuchtet auf
        launch {
            frame.animateTo(1f, tween(110, easing = LinearOutSlowInEasing))
            frame.animateTo(0.45f, tween(260))
        }
        dot.animateTo(1f, tween(140))
    }
    if (!still) LaunchedEffect(current.id, current.phase) {
        when (current.phase) {
            SaveFeedback.Phase.SAVING -> {
                // Pulsieren, solange gespeichert wird
                delay(140)
                while (true) {
                    glow.animateTo(1f, tween(380, easing = FastOutSlowInEasing))
                    glow.animateTo(0.15f, tween(380, easing = FastOutSlowInEasing))
                }
            }
            SaveFeedback.Phase.SAVED -> {
                // Auch sehr schnelles Speichern ist als ganze Bewegung zu sehen
                delay((SAVE_FEEDBACK_MIN_MS - (System.currentTimeMillis() - startedAt)).coerceAtLeast(0L))
                coroutineScope {
                    launch { glow.animateTo(1f, tween(140)) }
                    frame.animateTo(1f, tween(90))
                }
                coroutineScope {
                    launch { frame.animateTo(0f, tween(380)) }
                    launch { glow.animateTo(0f, tween(380)) }
                    dot.animateTo(0f, tween(320, delayMillis = 80))
                }
                finishedId = current.id
                onFinished(current.id)
            }
            SaveFeedback.Phase.FAILED -> {
                coroutineScope {
                    launch { frame.animateTo(0f, tween(160)) }
                    launch { glow.animateTo(0f, tween(160)) }
                    dot.animateTo(0f, tween(160))
                }
                finishedId = current.id
                onFinished(current.id)
            }
        }
    }

    val phaseText = when (current.phase) {
        SaveFeedback.Phase.SAVING -> "Speichern läuft"
        SaveFeedback.Phase.SAVED -> "Gespeichert"
        SaveFeedback.Phase.FAILED -> "Speichern fehlgeschlagen"
    }
    Box(
        modifier
            .clearAndSetSemantics {
                semanticsTestTag = "save_feedback"
                stateDescription = phaseText
                liveRegion = LiveRegionMode.Polite
            }
            .drawBehind {
                val stroke = 1.5.dp.toPx()
                val f = frame.value
                if (f > 0.01f) {
                    drawRect(
                        color = Color.White.copy(alpha = 0.9f * f),
                        topLeft = Offset(stroke / 2, stroke / 2),
                        size = Size(size.width - stroke, size.height - stroke),
                        style = Stroke(stroke),
                    )
                }
                val d = dot.value
                if (d > 0.01f) {
                    val radius = 4.5.dp.toPx()
                    val center = Offset(size.width - 14.dp.toPx(), 14.dp.toPx())
                    val g = glow.value
                    // Leuchten um den Punkt (pulsiert), dann der kräftige Punkt selbst
                    drawCircle(RecordRed.copy(alpha = 0.35f * g * d), radius = radius + 5.dp.toPx() * g, center = center)
                    drawCircle(RecordRed.copy(alpha = d), radius = radius, center = center)
                }
            },
    )
}

/** Mindestdauer der Animation bis zur Bestätigung (ms). */
private const val SAVE_FEEDBACK_MIN_MS = 600L
