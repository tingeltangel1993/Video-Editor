package com.tingeltangel.videoeditor.feature.editor

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.tingeltangel.videoeditor.core.designsystem.VeColors
import com.tingeltangel.videoeditor.core.model.AspectRatioPreset
import com.tingeltangel.videoeditor.core.model.AudioChannels
import com.tingeltangel.videoeditor.core.model.OriginalSourceResult
import com.tingeltangel.videoeditor.core.model.ExportQuality
import com.tingeltangel.videoeditor.core.model.ExportResolution
import com.tingeltangel.videoeditor.core.model.ExportSettings
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.VideoCodec
import com.tingeltangel.videoeditor.engine.api.ExportCapabilities
import com.tingeltangel.videoeditor.engine.api.ExportResult
import com.tingeltangel.videoeditor.engine.api.ExportState
import java.util.Locale

/** Aktionen des Export-Dialogs. */
class ExportActions(
    val onClose: () -> Unit = {},
    val onUpdate: ((ExportSettings) -> ExportSettings) -> Unit = {},
    val onStart: () -> Unit = {},
    val onCancel: () -> Unit = {},
    val onAcknowledge: () -> Unit = {},
    /** Export-Einstellungen von der Originalquelle (Hauptvideo) übernehmen. */
    val onOriginalSource: () -> Unit = {},
)

fun formatDuration(ms: Long): String {
    val s = (ms + 500) / 1000
    return if (s >= 3600) String.format(Locale.GERMANY, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) else String.format(Locale.GERMANY, "%d:%02d", s / 60, s % 60)
}

fun formatBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024 * 1024 -> String.format(Locale.GERMANY, "%.2f GB", bytes / (1024.0 * 1024 * 1024))
    bytes >= 1024L * 1024 -> String.format(Locale.GERMANY, "%.1f MB", bytes / (1024.0 * 1024))
    else -> String.format(Locale.GERMANY, "%d KB", bytes / 1024)
}

private fun mbit(bits: Int) = String.format(Locale.GERMANY, "%.1f Mbit/s", bits / 1_000_000.0)

/**
 * Export: Einstellungen (Auflösung, Seitenverhältnis, Bildrate, Codec, Qualität, Audio), dann
 * Fortschritt mit Restzeit und Abbrechen, dann Ergebnis (in der Mediathek) oder Fehler.
 */
@Composable
fun ExportPanel(
    project: Project,
    state: EditorUiState,
    exportState: ExportState,
    actions: ExportActions,
    modifier: Modifier = Modifier,
) {
    // Bildschirm bleibt während des Exports an
    val view = LocalView.current
    val running = exportState is ExportState.Running
    DisposableEffect(running) {
        view.keepScreenOn = running
        onDispose { view.keepScreenOn = false }
    }
    Column(modifier.background(VeColors.Surface).testTag("export_dialog")) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.FileUpload, contentDescription = null, tint = VeColors.Accent)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("Exportieren", style = MaterialTheme.typography.titleMedium, color = VeColors.TextPrimary)
                Text(project.name, style = MaterialTheme.typography.labelSmall, color = VeColors.TextTertiary, maxLines = 1)
            }
            IconButton(onClick = actions.onClose) { Icon(Icons.Rounded.Close, contentDescription = "Export-Dialog schließen", tint = VeColors.TextSecondary) }
        }
        Column(
            Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
        ) {
            when (exportState) {
                is ExportState.Running -> ProgressSection(exportState, actions)
                is ExportState.Done -> ResultSection(exportState.result, actions)
                ExportState.Idle -> {
                    OriginalSourceSection(state.exportSettings, state.exportOriginal, state.exportOriginalBusy, actions)
                    OptionsSection(project, state.exportSettings, state.exportCapabilities, state.exportProblem, actions)
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Choices(title: String, content: @Composable () -> Unit) {
    Text(title.uppercase(), style = MaterialTheme.typography.labelSmall, color = VeColors.TextTertiary, modifier = Modifier.padding(top = 12.dp, bottom = 6.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { content() }
}

@Composable
private fun Choice(label: String, description: String, selected: Boolean, enabled: Boolean = true, detail: String? = null, onClick: () -> Unit) {
    Column(
        Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) VeColors.Accent.copy(alpha = 0.22f) else VeColors.SurfaceHigh)
            .clickable(enabled = enabled, onClick = onClick)
            .semantics {
                contentDescription = description
                this.selected = selected
            }
            .padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = when {
                !enabled -> VeColors.TextTertiary
                selected -> VeColors.TextPrimary
                else -> VeColors.TextSecondary
            },
        )
        if (detail != null) Text(detail, style = MaterialTheme.typography.labelSmall, color = VeColors.TextTertiary)
    }
}

@Composable
private fun OptionsSection(project: Project, settings: ExportSettings, caps: ExportCapabilities, problem: String?, actions: ExportActions) {
    val update = actions.onUpdate
    Choices("Auflösung") {
        ExportResolution.entries.forEach { r ->
            Choice(r.label, "Auflösung ${r.label}", settings.resolution == r) { update { it.copy(resolution = r) } }
        }
    }
    if (settings.resolution == ExportResolution.CUSTOM) {
        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            SizeField("Breite", settings.customWidth, Modifier.weight(1f)) { v -> update { it.copy(customWidth = v) } }
            Text("×", color = VeColors.TextSecondary, modifier = Modifier.padding(horizontal = 8.dp))
            SizeField("Höhe", settings.customHeight, Modifier.weight(1f)) { v -> update { it.copy(customHeight = v) } }
        }
    }
    Choices("Seitenverhältnis") {
        ExportSettings.ASPECTS.forEach { a ->
            val selected = if (settings.resolution == ExportResolution.CUSTOM) AspectRatioPreset.matching(settings.size) == a else settings.aspect == a
            Choice(a.label, "Seitenverhältnis ${a.label}", selected, detail = a.description) {
                update { s ->
                    if (s.resolution == ExportResolution.CUSTOM) {
                        // Individuell: Höhe aus der Breite
                        s.copy(aspect = a, customHeight = (s.customWidth * a.heightRatio / a.widthRatio.toDouble()).toInt())
                    } else {
                        s.copy(aspect = a)
                    }
                }
            }
        }
    }
    Choices("Bildrate") {
        ExportSettings.FRAME_RATES.forEach { f ->
            val label = if (f.denominator == 1) "${f.numerator}" else String.format(Locale.GERMANY, "%.3f", f.fps).trimEnd('0')
            Choice(label, "Bildrate ${f.label}", settings.frameRate == f, detail = "fps") { update { it.copy(frameRate = f) } }
        }
    }
    Choices("Videoformat") {
        VideoCodec.entries.forEach { c ->
            val encoder = caps.best(c)
            val supported = caps.encoders.isEmpty() || encoder != null
            Choice(
                c.label,
                "Codec ${c.label}",
                settings.codec == c,
                enabled = supported,
                detail = when {
                    caps.encoders.isEmpty() -> null
                    encoder == null -> "nicht unterstützt"
                    encoder.hardware -> "Hardware"
                    else -> "Software"
                },
            ) { update { it.copy(codec = c) } }
        }
    }
    Choices("Qualität") {
        // Feste Bitrate (z. B. von der Originalquelle): eigene Wahl; eine Stufe antippen ersetzt sie
        settings.videoBitrateKbps?.let { kbps ->
            Choice("Wie Quelle", "Qualität wie Quelle", true, detail = mbit(kbps * 1000)) { }
        }
        ExportQuality.entries.forEach { q ->
            Choice(q.label, "Qualität ${q.label}", settings.videoBitrateKbps == null && settings.quality == q, detail = mbit(settings.copy(quality = q, videoBitrateKbps = null).videoBitrate)) {
                update { it.copy(quality = q, videoBitrateKbps = null) }
            }
        }
    }
    val audio = project.settings.audio
    val rate = settings.audioSampleRateFor(audio)
    val channels = settings.audioChannelsFor(audio)
    Choices("Audio · AAC · Abtastrate") {
        ExportSettings.AUDIO_SAMPLE_RATES.forEach { r ->
            Choice(if (r == 44_100) "44,1" else "${r / 1000}", if (r == 44_100) "Abtastrate 44,1 kHz" else "Abtastrate ${r / 1000} kHz", rate == r, detail = "kHz") { update { it.copy(audioSampleRate = r) } }
        }
        AudioChannels.entries.forEach { c ->
            Choice(c.label, "Audiokanäle ${c.label}", channels == c) { update { it.copy(audioChannels = c) } }
        }
    }
    Choices("Audio-Bitrate") {
        ExportSettings.AUDIO_BITRATES.forEach { b ->
            Choice("$b", "Audio $b kbit/s", settings.audioBitrateKbps == b, detail = "kbit/s") { update { it.copy(audioBitrateKbps = b) } }
        }
    }
    OutlinedTextField(
        value = settings.fileName,
        onValueChange = { v -> update { it.copy(fileName = v.take(80)) } },
        label = { Text("Dateiname (optional)") },
        placeholder = { Text(project.name) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp).testTag("export_file_name"),
    )

    // Zusammenfassung
    val size = settings.size
    val duration = project.timeline.durationUs
    val projectAspect = AspectRatioPreset.matching(project.settings.resolution)
    Column(
        Modifier.fillMaxWidth().padding(top = 14.dp).clip(RoundedCornerShape(10.dp)).background(VeColors.SurfaceRaised).padding(12.dp),
    ) {
        Text("${size.width} × ${size.height} · ${settings.frameRate.label} · ${settings.codec.label} ${mbit(settings.videoBitrate)}", style = MaterialTheme.typography.bodyMedium, color = VeColors.TextPrimary, modifier = Modifier.testTag("export_summary"))
        Text(
            "AAC ${settings.audioBitrateKbps} kbit/s ${if (rate == 44_100) "44,1" else "${rate / 1000}"} kHz ${channels.label} · Länge ${formatDuration(duration / 1000)} · ca. ${formatBytes(settings.estimatedBytes(duration))}",
            style = MaterialTheme.typography.bodySmall,
            color = VeColors.TextSecondary,
        )
        caps.best(settings.codec)?.let { e ->
            Text("Encoder: ${e.name} (${if (e.hardware) "Hardware" else "Software"}) · Bildberechnung auf der GPU", style = MaterialTheme.typography.labelSmall, color = VeColors.TextTertiary, modifier = Modifier.testTag("export_encoder"))
        }
        if (projectAspect != null && AspectRatioPreset.matching(size) != projectAspect) {
            Text("Projekt ist ${projectAspect.label}: das Bild wird eingepasst (Ränder).", style = MaterialTheme.typography.labelSmall, color = WarningColor)
        }
        Text("Speicherort: Mediathek · Filme/VideoEditor", style = MaterialTheme.typography.labelSmall, color = VeColors.TextTertiary)
    }
    if (problem != null) {
        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = VeColors.Danger)
            Spacer(Modifier.width(8.dp))
            Text(problem, style = MaterialTheme.typography.bodySmall, color = VeColors.Danger, modifier = Modifier.testTag("export_problem"))
        }
    }
    Button(
        onClick = actions.onStart,
        enabled = problem == null && duration > 0,
        modifier = Modifier.fillMaxWidth().padding(top = 14.dp).height(48.dp).semantics { contentDescription = "Export starten" },
    ) {
        Icon(Icons.Rounded.FileUpload, contentDescription = null)
        Spacer(Modifier.width(8.dp))
        Text("Exportieren")
    }
}

/**
 * „Originalquelle“: ganz oben, gut sichtbar. Darunter, was übernommen wurde – exakt (✓) oder als
 * nächstbeste unterstützte Einstellung (≈ mit Begründung).
 */
@Composable
private fun OriginalSourceSection(settings: ExportSettings, result: OriginalSourceResult?, busy: Boolean, actions: ExportActions) {
    Button(
        onClick = actions.onOriginalSource,
        enabled = !busy,
        colors = ButtonDefaults.buttonColors(containerColor = VeColors.AccentMuted, contentColor = VeColors.OnAccentMuted),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .height(48.dp)
            .semantics { contentDescription = "Originalquelle" },
    ) {
        Icon(Icons.Rounded.Movie, contentDescription = null)
        Spacer(Modifier.width(8.dp))
        Text(if (busy) "Quelle wird gelesen …" else "Originalquelle", style = MaterialTheme.typography.titleSmall)
    }
    if (result == null) {
        Text(
            "Übernimmt Auflösung, Bildrate, Codec, Bitrate und Ton der Datei des Hauptvideos.",
            style = MaterialTheme.typography.labelSmall,
            color = VeColors.TextTertiary,
            modifier = Modifier.padding(top = 4.dp),
        )
        return
    }
    val changed = settings != result.settings
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(VeColors.SurfaceRaised)
            .padding(12.dp)
            .testTag("export_original"),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text("Quelle: ${result.sourceName}", style = MaterialTheme.typography.labelLarge, color = VeColors.TextPrimary, modifier = Modifier.testTag("export_original_source"))
        Text(result.reason + if (changed) " · danach von Hand geändert" else "", style = MaterialTheme.typography.labelSmall, color = VeColors.TextTertiary)
        result.items.forEach { item ->
            Row(verticalAlignment = Alignment.Top, modifier = Modifier.semantics(mergeDescendants = true) {}.testTag("export_original_${item.label}")) {
                Text(
                    if (item.exact) "✓" else "≈",
                    color = if (item.exact) VeColors.Success else WarningColor,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.width(18.dp),
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        "${item.label}: ${item.source}" + if (item.exact) "" else " → ${item.export}",
                        style = MaterialTheme.typography.bodySmall,
                        color = VeColors.TextPrimary,
                    )
                    item.note?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = VeColors.TextTertiary) }
                }
            }
        }
    }
}

@Composable
private fun SizeField(label: String, value: Int, modifier: Modifier, onChange: (Int) -> Unit) {
    OutlinedTextField(
        value = value.toString(),
        onValueChange = { text -> text.filter(Char::isDigit).take(5).toIntOrNull()?.let(onChange) },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = modifier.testTag("export_$label"),
    )
}

@Composable
private fun ProgressSection(state: ExportState.Running, actions: ExportActions) {
    val percent = (state.fraction * 100).toInt()
    Spacer(Modifier.height(12.dp))
    Text(state.phase.label, style = MaterialTheme.typography.titleSmall, color = VeColors.TextPrimary)
    Text(state.settings.summary, style = MaterialTheme.typography.labelSmall, color = VeColors.TextTertiary)
    Spacer(Modifier.height(16.dp))
    LinearProgressIndicator(
        progress = { state.fraction },
        modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).testTag("export_progress_bar"),
        color = VeColors.Accent,
        trackColor = VeColors.SurfaceHigh,
    )
    Spacer(Modifier.height(10.dp))
    Row(Modifier.fillMaxWidth()) {
        Text("$percent %", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold, color = VeColors.TextPrimary, modifier = Modifier.weight(1f).testTag("export_percent"))
        Column(horizontalAlignment = Alignment.End) {
            Text("Bild ${state.framesDone} von ${state.framesTotal}", style = MonoSmall, color = VeColors.TextSecondary, modifier = Modifier.testTag("export_frames"))
            Text(
                "Vergangen ${formatDuration(state.elapsedMs)} · Rest " + (state.remainingMs?.let { "ca. ${formatDuration(it)}" } ?: "wird berechnet …"),
                style = MonoSmall,
                color = VeColors.TextSecondary,
                modifier = Modifier.testTag("export_remaining"),
            )
        }
    }
    if (state.encoder.isNotEmpty()) {
        Text(
            "Encoder ${state.encoder} (${if (state.hardware) "Hardware" else "Software"})" + if (state.renderer.isNotEmpty()) " · GPU ${state.renderer}" else "",
            style = MaterialTheme.typography.labelSmall,
            color = VeColors.TextTertiary,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
    Text("Der Export läuft weiter, wenn du diesen Dialog schließt.", style = MaterialTheme.typography.labelSmall, color = VeColors.TextTertiary, modifier = Modifier.padding(top = 8.dp))
    OutlinedButton(
        onClick = actions.onCancel,
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp).height(48.dp).semantics { contentDescription = "Export abbrechen" },
        colors = ButtonDefaults.outlinedButtonColors(contentColor = VeColors.Danger),
    ) { Text("Abbrechen") }
}

@Composable
private fun ResultSection(result: ExportResult, actions: ExportActions) {
    val context = LocalContext.current
    Spacer(Modifier.height(12.dp))
    when (result) {
        is ExportResult.Success -> {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = VeColors.Success)
                Spacer(Modifier.width(8.dp))
                Text("In der Mediathek gespeichert", style = MaterialTheme.typography.titleSmall, color = VeColors.TextPrimary, modifier = Modifier.testTag("export_result"))
            }
            Text("${result.location}/${result.displayName}", style = MaterialTheme.typography.bodySmall, color = VeColors.TextSecondary, modifier = Modifier.padding(top = 6.dp))
            Text(
                "${result.width} × ${result.height} · ${result.frames} Bilder · ${formatDuration(result.durationUs / 1000)} · ${formatBytes(result.sizeBytes)}",
                style = MaterialTheme.typography.bodySmall,
                color = VeColors.TextSecondary,
            )
            Text("Gerechnet in ${formatDuration(result.elapsedMs)} mit ${result.encoder} (${if (result.hardware) "Hardware" else "Software"})", style = MaterialTheme.typography.labelSmall, color = VeColors.TextTertiary)
            Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        val intent = Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(result.uri), "video/mp4").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        runCatching { context.startActivity(intent) }
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                    Text("Ansehen")
                }
                OutlinedButton(
                    onClick = {
                        val send = Intent(Intent.ACTION_SEND).setType("video/mp4").putExtra(Intent.EXTRA_STREAM, Uri.parse(result.uri)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        runCatching { context.startActivity(Intent.createChooser(send, "Video teilen")) }
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = null)
                    Text("Teilen")
                }
            }
            Button(onClick = actions.onAcknowledge, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text("Neuer Export") }
        }
        is ExportResult.Failure -> {
            Row(verticalAlignment = Alignment.Top) {
                Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = VeColors.Danger)
                Spacer(Modifier.width(8.dp))
                Column {
                    Text("Export fehlgeschlagen", style = MaterialTheme.typography.titleSmall, color = VeColors.TextPrimary, modifier = Modifier.testTag("export_result"))
                    Text(result.reason, style = MaterialTheme.typography.bodySmall, color = VeColors.Danger, modifier = Modifier.padding(top = 4.dp).testTag("export_error"))
                    result.detail?.let { Text(it, style = MonoSmall, color = VeColors.TextTertiary, modifier = Modifier.padding(top = 4.dp)) }
                }
            }
            Button(onClick = actions.onAcknowledge, modifier = Modifier.fillMaxWidth().padding(top = 16.dp)) { Text("Zurück zu den Einstellungen") }
        }
        ExportResult.Cancelled -> {
            Text("Export abgebrochen", style = MaterialTheme.typography.titleSmall, color = VeColors.TextPrimary, modifier = Modifier.testTag("export_result"))
            Text("Es wurde keine Datei gespeichert.", style = MaterialTheme.typography.bodySmall, color = VeColors.TextSecondary)
            Button(onClick = actions.onAcknowledge, modifier = Modifier.fillMaxWidth().padding(top = 16.dp)) { Text("Zurück zu den Einstellungen") }
        }
        ExportResult.NotAvailable -> {
            Text("Export ist in dieser Ausführung nicht verfügbar", style = MaterialTheme.typography.titleSmall, color = VeColors.TextPrimary, modifier = Modifier.testTag("export_result"))
            Button(onClick = actions.onAcknowledge, modifier = Modifier.fillMaxWidth().padding(top = 16.dp)) { Text("OK") }
        }
    }
}

/** Schmale Leiste im Editor, solange ein Export im Hintergrund läuft (Dialog geschlossen). */
@Composable
fun ExportBanner(exportState: ExportState, onOpen: () -> Unit) {
    val running = exportState as? ExportState.Running ?: return
    Row(
        Modifier
            .fillMaxWidth()
            .background(VeColors.AccentMuted)
            .clickable(onClick = onOpen)
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .testTag("export_banner"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Export ${(running.fraction * 100).toInt()} %", style = MaterialTheme.typography.labelMedium, color = VeColors.OnAccentMuted)
        Spacer(Modifier.width(10.dp))
        LinearProgressIndicator(progress = { running.fraction }, modifier = Modifier.weight(1f).height(4.dp), color = VeColors.Accent, trackColor = Color.Black.copy(alpha = 0.3f))
        Spacer(Modifier.width(10.dp))
        Text(running.remainingMs?.let { "noch ${formatDuration(it)}" } ?: "", style = MonoSmall, color = VeColors.OnAccentMuted)
    }
}
