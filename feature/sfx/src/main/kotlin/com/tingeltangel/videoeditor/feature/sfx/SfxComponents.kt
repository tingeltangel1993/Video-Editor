package com.tingeltangel.videoeditor.feature.sfx

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tingeltangel.videoeditor.core.designsystem.VeColors
import com.tingeltangel.videoeditor.core.model.SfxLibraryOps
import com.tingeltangel.videoeditor.core.model.SoundEffect
import com.tingeltangel.videoeditor.engine.api.Waveform
import java.util.Locale

/** Farbe der Soundeffekte (in Bibliothek und Ziehvorschau). */
val SfxColor = Color(0xFF3DDC97)

/** „0,8 s“ bzw. „1:05“ */
fun formatSfxDuration(us: Long): String {
    val seconds = us / 1_000_000.0
    return if (seconds < 60) String.format(Locale.GERMAN, "%.1f s", seconds) else String.format(Locale.GERMAN, "%d:%02d", (seconds / 60).toInt(), (seconds % 60).toInt())
}

/** Wellenformen der Bibliothek, einmal geladen und über die Bildschirme hinweg im Speicher gehalten. */
class SfxWaveforms(private val load: suspend (SoundEffect) -> Waveform?) {
    private val cache = mutableStateMapOf<String, Waveform>()
    private val missing = mutableStateMapOf<String, Boolean>()

    operator fun get(effect: SoundEffect): Waveform? = cache[effect.id]

    fun isMissing(effect: SoundEffect) = missing[effect.id] == true

    /** Fertige Wellenform eintragen (Bildschirmfotos, Tests). */
    fun put(effectId: String, waveform: Waveform) {
        cache[effectId] = waveform
    }

    suspend fun ensure(effect: SoundEffect) {
        if (effect.id in cache || missing[effect.id] == true) return
        val waveform = runCatching { load(effect) }.getOrNull()
        if (waveform != null && waveform.peaks.isNotEmpty()) cache[effect.id] = waveform else missing[effect.id] = true
    }
}

/**
 * Wellenform eines Soundeffekts. [progress] (0…1) markiert die Abspielposition; ohne geladene
 * Wellenform ein ruhiger Platzhalter.
 */
@Composable
fun SfxWaveform(waveform: Waveform?, progress: Float?, modifier: Modifier = Modifier, color: Color = SfxColor) {
    Canvas(
        modifier
            .clip(RoundedCornerShape(4.dp))
            .background(VeColors.SurfaceHigh)
            .semantics { stateDescription = if (waveform != null) "Wellenform geladen" else "Wellenform lädt" },
    ) {
        val bars = (size.width / 3f).toInt().coerceAtLeast(1)
        val mid = size.height / 2f
        if (waveform == null || waveform.peaks.isEmpty()) {
            drawLine(color.copy(alpha = 0.35f), Offset(0f, mid), Offset(size.width, mid), 1.5f)
            return@Canvas
        }
        val duration = waveform.durationUs.coerceAtLeast(1L)
        val played = progress?.coerceIn(0f, 1f)
        for (i in 0 until bars) {
            val from = duration * i / bars
            val to = duration * (i + 1) / bars
            val level = waveform.maxIn(from, to).coerceAtLeast(0.04f)
            val x = i * 3f + 1f
            val h = level * (size.height - 4f) / 2f
            val tint = if (played != null && i.toFloat() / bars <= played) Color.White else color
            drawLine(tint, Offset(x, mid - h), Offset(x, mid + h), 2f)
        }
        if (played != null) {
            val x = played * size.width
            drawLine(Color.White, Offset(x, 0f), Offset(x, size.height), 1.5f)
        }
    }
}

/**
 * Eine Zeile der Bibliothek: Abspielen/Pause, Name, Dauer · Format · Kategorie, Wellenform.
 * [onClick] (Antippen der Zeile) und [trailing] (z. B. Menü) legt der Aufrufer fest.
 */
@Composable
fun SfxRow(
    effect: SoundEffect,
    waveform: Waveform?,
    playing: Boolean,
    progress: Float?,
    onTogglePlay: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    trailing: @Composable () -> Unit = {},
) {
    Row(
        modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = if (compact) 4.dp else 7.dp)
            .testTag("sfx_row_${effect.id}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilledIconButton(
            onClick = onTogglePlay,
            modifier = Modifier.size(if (compact) 32.dp else 38.dp),
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = if (playing) SfxColor else VeColors.SurfaceHigh,
                contentColor = if (playing) Color.Black else VeColors.TextPrimary,
            ),
        ) {
            Icon(
                if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = if (playing) "${effect.name} pausieren" else "${effect.name} anhören",
                modifier = Modifier.size(20.dp),
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                effect.name,
                style = MaterialTheme.typography.bodyMedium,
                color = VeColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                listOfNotNull(formatSfxDuration(effect.durationUs), effect.formatLabel, effect.category).joinToString(" · "),
                style = MaterialTheme.typography.labelSmall,
                color = VeColors.TextTertiary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        SfxWaveform(
            waveform = waveform,
            progress = if (playing || (progress != null && progress > 0f)) progress else null,
            modifier = Modifier
                .width(if (compact) 72.dp else 96.dp)
                .height(if (compact) 26.dp else 32.dp)
                .testTag("sfx_wave_${effect.id}"),
        )
        trailing()
    }
}

/** Kategorie-Filter: Alle, ohne Kategorie, jede Kategorie; optional „+ Kategorie“. */
@Composable
fun SfxCategoryFilter(
    categories: List<String>,
    selected: String?,
    onSelect: (String?) -> Unit,
    modifier: Modifier = Modifier,
    onAddCategory: (() -> Unit)? = null,
) {
    Row(
        modifier
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 10.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilterPill("Alle", selected == null) { onSelect(null) }
        categories.forEach { category -> FilterPill(category, selected == category) { onSelect(category) } }
        FilterPill("Ohne Kategorie", selected == SfxLibraryOps.UNCATEGORIZED) { onSelect(SfxLibraryOps.UNCATEGORIZED) }
        if (onAddCategory != null) {
            Row(
                Modifier
                    .height(28.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(onClick = onAddCategory)
                    .semantics(mergeDescendants = true) { contentDescription = "Kategorie erstellen" }
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, tint = VeColors.Accent, modifier = Modifier.size(16.dp))
                Text("Kategorie", style = MaterialTheme.typography.labelMedium, color = VeColors.Accent)
            }
        }
    }
}

@Composable
private fun FilterPill(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .height(28.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) VeColors.Accent.copy(alpha = 0.22f) else VeColors.SurfaceHigh)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = if (selected) VeColors.TextPrimary else VeColors.TextSecondary, maxLines = 1)
    }
}

/** Eingabedialog (Umbenennen, neue Kategorie). */
@Composable
fun SfxTextDialog(
    title: String,
    label: String,
    initial: String,
    confirm: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = VeColors.SurfaceRaised,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(SfxLibraryOps.MAX_NAME_LENGTH) },
                label = { Text(label) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("sfx_text_field"),
            )
        },
        confirmButton = { TextButton(onClick = { onConfirm(text) }, enabled = text.isNotBlank()) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

/** Kategorie wählen: vorhandene, ohne Kategorie oder neue anlegen. */
@Composable
fun SfxCategoryDialog(
    effect: SoundEffect,
    categories: List<String>,
    onSelect: (String?) -> Unit,
    onNew: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = VeColors.SurfaceRaised,
        title = { Text("Kategorie für „${effect.name}“") },
        text = {
            Column {
                (listOf<String?>(null) + categories).forEach { category ->
                    val selected = category == effect.category
                    Text(
                        category ?: "Ohne Kategorie",
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (selected) VeColors.Accent else VeColors.TextPrimary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(category) }
                            .padding(vertical = 10.dp)
                            .testTag("sfx_category_option_${category ?: "-"}"),
                    )
                }
                Text(
                    "+ Neue Kategorie …",
                    style = MaterialTheme.typography.bodyLarge,
                    color = VeColors.Accent,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onNew)
                        .padding(vertical = 10.dp),
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Schließen") } },
    )
}

/**
 * Löschen bestätigen. [usedIn] = Namen der Projekte, die den Soundeffekt verwenden: Ihre Audiodatei
 * bleibt erhalten, nur der Bibliothekseintrag verschwindet.
 */
@Composable
fun SfxDeleteDialog(effect: SoundEffect, usedIn: List<String>?, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = VeColors.SurfaceRaised,
        title = { Text("„${effect.name}“ löschen?") },
        text = {
            val text = when {
                usedIn == null -> "Verwendung wird geprüft …"
                usedIn.isEmpty() -> "Der Soundeffekt wird aus der Bibliothek entfernt. Kein Projekt verwendet ihn. Die Originaldatei auf deinem Gerät bleibt unverändert."
                else -> "Wird in ${if (usedIn.size == 1) "einem Projekt" else "${usedIn.size} Projekten"} verwendet (${usedIn.joinToString(", ")}). " +
                    "Diese Projekte behalten ihre Kopie der Audiodatei und spielen sie weiter ab – der Soundeffekt verschwindet nur aus der Bibliothek."
            }
            Text(text, color = VeColors.TextSecondary, modifier = Modifier.testTag("sfx_delete_text"))
        },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = usedIn != null) { Text("Löschen", color = VeColors.Danger) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

/** Lädt die Wellenform von [effect], sobald die Zeile sichtbar wird. */
@Composable
fun EnsureWaveform(waveforms: SfxWaveforms, effect: SoundEffect) {
    LaunchedEffect(effect.id) { waveforms.ensure(effect) }
}
