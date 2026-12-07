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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tingeltangel.videoeditor.core.designsystem.AspectRatioGlyph
import com.tingeltangel.videoeditor.core.designsystem.VeColors
import com.tingeltangel.videoeditor.core.designsystem.VeFormat
import com.tingeltangel.videoeditor.core.designsystem.VeTextStyles
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.Timecode

/** Kachel für die Projektübersicht. */
@Composable
fun ProjectCard(
    project: Project,
    onOpen: () -> Unit,
    onOpenSettings: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = MaterialTheme.shapes.medium
    Column(
        modifier = modifier
            .clip(shape)
            .background(VeColors.SurfaceRaised)
            .border(1.dp, VeColors.Outline, shape)
            .clickable(onClick = onOpen),
    ) {
        ProjectThumbnail(project, Modifier.fillMaxWidth().aspectRatio(16f / 10f))
        Row(
            modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    project.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = VeColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    project.settings.summary,
                    style = MaterialTheme.typography.labelSmall,
                    color = VeColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    VeFormat.relativeTime(project.modifiedAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = VeColors.TextTertiary,
                    maxLines = 1,
                )
            }
            ProjectMenu(onOpen = onOpen, onOpenSettings = onOpenSettings, onDelete = onDelete)
        }
    }
}

/** Kompakte Listenzeile für den Projektbrowser. */
@Composable
fun ProjectListRow(
    project: Project,
    onOpen: () -> Unit,
    onOpenSettings: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = MaterialTheme.shapes.medium
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(VeColors.SurfaceRaised)
            .border(1.dp, VeColors.Outline, shape)
            .clickable(onClick = onOpen)
            .padding(start = 10.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ProjectThumbnail(
            project,
            Modifier
                .width(84.dp)
                .aspectRatio(16f / 10f)
                .clip(MaterialTheme.shapes.small),
            compact = true,
        )
        Spacer(Modifier.size(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(project.name, style = MaterialTheme.typography.titleSmall, color = VeColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(project.settings.summary, style = MaterialTheme.typography.labelSmall, color = VeColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "${VeFormat.relativeTime(project.modifiedAt)} · ${project.clipCount} Clips · ${Timecode.formatDuration(project.durationUs)}",
                style = MaterialTheme.typography.labelSmall,
                color = VeColors.TextTertiary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        ProjectMenu(onOpen = onOpen, onOpenSettings = onOpenSettings, onDelete = onDelete)
    }
}

/** Platzhalter-Vorschaubild: Seitenverhältnis des Projekts plus Dauer. */
@Composable
fun ProjectThumbnail(project: Project, modifier: Modifier = Modifier, compact: Boolean = false) {
    Box(
        modifier = modifier.background(
            Brush.verticalGradient(listOf(VeColors.SurfaceHighest, VeColors.Surface)),
        ),
    ) {
        AspectRatioGlyph(
            ratio = project.settings.resolution.aspectRatio,
            color = VeColors.Accent,
            filled = true,
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxSize(if (compact) 0.6f else 0.5f),
        )
        if (!compact) {
            Text(
                text = if (project.durationUs > 0) Timecode.formatDuration(project.durationUs) else "Leer",
                style = VeTextStyles.TimecodeSmall,
                color = VeColors.TextPrimary,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp)
                    .clip(MaterialTheme.shapes.extraSmall)
                    .background(Color.Black.copy(alpha = 0.55f))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
            if (project.clipCount > 0) {
                Text(
                    text = "${project.clipCount} Clips",
                    style = MaterialTheme.typography.labelSmall,
                    color = VeColors.TextSecondary,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp),
                )
            }
        }
    }
}

@Composable
fun ProjectMenu(onOpen: () -> Unit, onOpenSettings: () -> Unit, onDelete: () -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(Icons.Rounded.MoreVert, contentDescription = "Projektoptionen", tint = VeColors.TextSecondary)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text("Öffnen") },
                leadingIcon = { Icon(Icons.Rounded.PlayArrow, contentDescription = null) },
                onClick = {
                    expanded = false
                    onOpen()
                },
            )
            DropdownMenuItem(
                text = { Text("Projekteinstellungen") },
                leadingIcon = { Icon(Icons.Rounded.Settings, contentDescription = null) },
                onClick = {
                    expanded = false
                    onOpenSettings()
                },
            )
            HorizontalDivider(color = VeColors.Outline)
            DropdownMenuItem(
                text = { Text("Löschen") },
                leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null) },
                colors = MenuDefaults.itemColors(textColor = VeColors.Danger, leadingIconColor = VeColors.Danger),
                onClick = {
                    expanded = false
                    onDelete()
                },
            )
        }
    }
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
