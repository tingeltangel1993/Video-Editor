package com.tingeltangel.videoeditor.feature.projects

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tingeltangel.videoeditor.core.designsystem.AspectRatioGlyph
import com.tingeltangel.videoeditor.core.designsystem.AsyncFileImage
import com.tingeltangel.videoeditor.core.designsystem.VeColors
import com.tingeltangel.videoeditor.core.designsystem.VeFormat
import com.tingeltangel.videoeditor.core.designsystem.VeTextStyles
import com.tingeltangel.videoeditor.core.model.AspectRatioPreset
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.ProjectNames
import com.tingeltangel.videoeditor.core.model.Timecode

/** Menü-Aktionen eines Projekts. */
class ProjectActions(
    val onOpen: () -> Unit = {},
    val onRename: () -> Unit = {},
    /** Vollständige, unabhängige Kopie anlegen. */
    val onDuplicate: () -> Unit = {},
    val onOpenSettings: () -> Unit = {},
    val onDelete: () -> Unit = {},
    /** Nur bei einem im Editor gewählten Vorschaubild. */
    val onResetPoster: (() -> Unit)? = null,
)

/** „16:9 · 1080p · 30 fps“ – kurz genug für Kacheln. */
fun Project.formatLabel(): String {
    val aspect = AspectRatioPreset.matching(settings.resolution)?.label
    val quality = "${settings.resolution.shortSide}p"
    return listOfNotNull(aspect, quality, settings.frameRate.label).joinToString(" · ")
}

/** Kachel für die Projektübersicht: Vorschaubild, Name, Format, letzte Bearbeitung, Dauer. */
@Composable
fun ProjectCard(
    project: Project,
    actions: ProjectActions,
    modifier: Modifier = Modifier,
    poster: ProjectPosterRef? = null,
) {
    val shape = MaterialTheme.shapes.large
    Column(
        modifier = modifier
            .clip(shape)
            .background(VeColors.SurfaceRaised)
            .border(1.dp, VeColors.Outline, shape)
            .clickable(onClick = actions.onOpen)
            .semantics(mergeDescendants = false) { contentDescription = "Projekt ${project.name}" }
            .testTag("project_card_${project.id}"),
    ) {
        ProjectThumbnail(project, Modifier.fillMaxWidth().aspectRatio(16f / 10f), poster = poster)
        Row(
            modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    project.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = VeColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    project.formatLabel(),
                    style = MaterialTheme.typography.labelSmall,
                    color = VeColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "Bearbeitet ${VeFormat.relativeTime(project.modifiedAt)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = VeColors.TextTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            ProjectMenu(project.name, actions)
        }
    }
}

/** Kompakte Listenzeile für den Projektbrowser. */
@Composable
fun ProjectListRow(
    project: Project,
    actions: ProjectActions,
    modifier: Modifier = Modifier,
    poster: ProjectPosterRef? = null,
) {
    val shape = MaterialTheme.shapes.medium
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(VeColors.SurfaceRaised)
            .border(1.dp, VeColors.Outline, shape)
            .clickable(onClick = actions.onOpen)
            .padding(start = 10.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ProjectThumbnail(
            project,
            Modifier
                .width(96.dp)
                .aspectRatio(16f / 10f)
                .clip(MaterialTheme.shapes.small),
            compact = true,
            poster = poster,
        )
        Spacer(Modifier.size(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(project.name, style = MaterialTheme.typography.titleSmall, color = VeColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(project.formatLabel(), style = MaterialTheme.typography.labelSmall, color = VeColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "Bearbeitet ${VeFormat.relativeTime(project.modifiedAt)} · ${project.clipCount} Clips · ${Timecode.formatDuration(project.durationUs)}",
                style = MaterialTheme.typography.labelSmall,
                color = VeColors.TextTertiary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        ProjectMenu(project.name, actions)
    }
}

/**
 * Vorschaubild: gespeichertes Bild aus dem ersten Videoclip (bzw. gewähltes Projektbild), sonst ein
 * neutraler Platzhalter mit dem Seitenverhältnis des Projekts. Darauf Dauer und Format.
 */
@Composable
fun ProjectThumbnail(project: Project, modifier: Modifier = Modifier, compact: Boolean = false, poster: ProjectPosterRef? = null) {
    Box(modifier = modifier.background(Brush.verticalGradient(listOf(VeColors.SurfaceHighest, VeColors.Surface)))) {
        val placeholder: @Composable () -> Unit = {
            AspectRatioGlyph(
                ratio = project.settings.resolution.aspectRatio,
                color = VeColors.Accent.copy(alpha = 0.75f),
                filled = true,
                modifier = Modifier
                    .align(Alignment.Center)
                    .fillMaxSize(if (compact) 0.6f else 0.42f),
            )
        }
        if (poster != null) {
            AsyncFileImage(
                key = "poster:${project.id}:${poster.version}:${poster.path.hashCode()}",
                loadPath = { poster.path },
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("project_poster_${project.id}"),
                placeholder = { Box(Modifier.fillMaxSize()) { placeholder() } },
            )
            // Unten leicht abdunkeln, damit die Einblendungen lesbar bleiben
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Brush.verticalGradient(0.55f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.55f))),
            )
        } else {
            Box(Modifier.fillMaxSize().testTag("project_placeholder_${project.id}")) { placeholder() }
        }
        if (!compact) {
            Text(
                text = if (project.durationUs > 0) Timecode.formatDuration(project.durationUs) else "Leer",
                style = VeTextStyles.TimecodeSmall,
                color = VeColors.TextPrimary,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp)
                    .clip(MaterialTheme.shapes.extraSmall)
                    .background(Color.Black.copy(alpha = 0.6f))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
            AspectRatioPreset.matching(project.settings.resolution)?.let { aspect ->
                Text(
                    text = aspect.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                        .clip(MaterialTheme.shapes.extraSmall)
                        .background(Color.Black.copy(alpha = 0.55f))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
    }
}

@Composable
fun ProjectMenu(projectName: String, actions: ProjectActions) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(Icons.Rounded.MoreVert, contentDescription = "Optionen für $projectName", tint = VeColors.TextSecondary)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text("Öffnen") },
                leadingIcon = { Icon(Icons.Rounded.PlayArrow, contentDescription = null) },
                onClick = { expanded = false; actions.onOpen() },
            )
            DropdownMenuItem(
                text = { Text("Umbenennen") },
                leadingIcon = { Icon(Icons.Rounded.DriveFileRenameOutline, contentDescription = null) },
                onClick = { expanded = false; actions.onRename() },
            )
            DropdownMenuItem(
                text = { Text("Projekt duplizieren") },
                leadingIcon = { Icon(Icons.Rounded.ContentCopy, contentDescription = null) },
                onClick = { expanded = false; actions.onDuplicate() },
            )
            DropdownMenuItem(
                text = { Text("Projekteinstellungen") },
                leadingIcon = { Icon(Icons.Rounded.Settings, contentDescription = null) },
                onClick = { expanded = false; actions.onOpenSettings() },
            )
            actions.onResetPoster?.let { reset ->
                DropdownMenuItem(
                    text = { Text("Automatisches Vorschaubild") },
                    leadingIcon = { Icon(Icons.Rounded.AutoAwesome, contentDescription = null) },
                    onClick = { expanded = false; reset() },
                )
            }
            HorizontalDivider(color = VeColors.Outline)
            DropdownMenuItem(
                text = { Text("Löschen") },
                leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null) },
                colors = MenuDefaults.itemColors(textColor = VeColors.Danger, leadingIconColor = VeColors.Danger),
                onClick = { expanded = false; actions.onDelete() },
            )
        }
    }
}

/**
 * Projektname eingeben (neues Projekt, umbenennen). OK ist gesperrt, solange der Name leer ist;
 * Abbrechen ändert nichts.
 */
@Composable
fun ProjectNameDialog(
    title: String,
    initial: String = "",
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    var touched by remember { mutableStateOf(false) }
    val valid = ProjectNames.clean(text) != null
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = VeColors.SurfaceRaised,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = {
                    text = it.take(ProjectNames.MAX_LENGTH)
                    touched = true
                },
                placeholder = { Text("Projektname eingeben") },
                singleLine = true,
                isError = touched && !valid,
                supportingText = { if (touched && !valid) Text("Der Projektname darf nicht leer sein") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (valid) onConfirm(text) else touched = true }),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focus)
                    .testTag("project_name_field"),
            )
        },
        confirmButton = { TextButton(onClick = { onConfirm(text) }, enabled = valid) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

@Composable
fun DeleteProjectDialog(projectName: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = VeColors.SurfaceRaised,
        title = { Text("Projekt löschen?") },
        text = {
            Text(
                "„$projectName“ wird dauerhaft entfernt. Deine Originaldateien bleiben erhalten.",
                color = VeColors.TextSecondary,
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text("Löschen", color = VeColors.Danger) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Abbrechen") }
        },
    )
}

/**
 * Wohin mit den gewählten bzw. geteilten Medien? Neues Projekt (Name, Format vom ersten Video)
 * oder eines der zuletzt bearbeiteten Projekte.
 */
@Composable
fun ImportTargetDialog(
    count: Int,
    projects: List<Project>,
    suggestedName: String,
    onConfirm: (ImportTarget) -> Unit,
    onDismiss: () -> Unit,
    /** Vorgewähltes Projekt (z. B. das beim Teilen geöffnete); null = neues Projekt. */
    initialProjectId: String? = null,
) {
    var target by remember { mutableStateOf(initialProjectId?.takeIf { id -> projects.any { it.id == id } }) } // null = neues Projekt
    var name by remember { mutableStateOf(suggestedName) }
    val valid = target != null || ProjectNames.clean(name) != null
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = VeColors.SurfaceRaised,
        title = { Text(if (count == 1) "1 Medium übernehmen" else "$count Medien übernehmen") },
        text = {
            Column(
                Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                TargetRow(selected = target == null, title = "Neues Projekt", subtitle = "Format und Bildrate vom ersten Video", tag = "import_target_new") { target = null }
                if (target == null) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it.take(ProjectNames.MAX_LENGTH) },
                        placeholder = { Text("Projektname eingeben") },
                        singleLine = true,
                        isError = ProjectNames.clean(name) == null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 40.dp, bottom = 6.dp)
                            .testTag("import_project_name"),
                    )
                }
                if (projects.isNotEmpty()) {
                    Text(
                        "IN EIN VORHANDENES PROJEKT",
                        style = VeTextStyles.SectionLabel,
                        color = VeColors.TextTertiary,
                        modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
                    )
                }
                projects.forEach { project ->
                    TargetRow(
                        selected = target == project.id,
                        title = project.name,
                        subtitle = "${project.formatLabel()} · ${VeFormat.relativeTime(project.modifiedAt)}",
                        tag = "import_target_${project.id}",
                    ) { target = project.id }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(target?.let { ImportTarget.Existing(it) } ?: ImportTarget.NewProject(name)) },
                enabled = valid,
            ) { Text("Übernehmen") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

@Composable
private fun TargetRow(selected: Boolean, title: String, subtitle: String, tag: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .selectable(selected = selected, onClick = onClick, role = Role.RadioButton)
            .padding(vertical = 4.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null, colors = RadioButtonDefaults.colors(selectedColor = VeColors.Accent))
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, color = VeColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = VeColors.TextTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
