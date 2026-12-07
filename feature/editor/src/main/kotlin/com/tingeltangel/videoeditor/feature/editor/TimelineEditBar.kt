package com.tingeltangel.videoeditor.feature.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tingeltangel.videoeditor.core.designsystem.VeColors

/**
 * Schnittleiste über der Timeline: Modi für die Touch-Bearbeitung und die aktuelle Auswahl.
 * - Mehrfach: Tippen fügt Clips zur Auswahl hinzu (statt sie zu ersetzen)
 * - Magnet: magnetisches Einrasten an Clipkanten, Abspielkopf und Nullpunkt
 * - Verknüpft: Bild und Originalton gemeinsam auswählen/bearbeiten – aus = unabhängig
 */
@Composable
fun TimelineEditBar(state: EditorUiState, actions: EditorActions, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .height(36.dp)
            .background(VeColors.Surface)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ModeChip("Mehrfach", Icons.Rounded.DoneAll, "Mehrfachauswahl", state.multiSelect, actions.onToggleMultiSelect)
            ModeChip("Magnet", MagnetIcon, "Magnetisches Einrasten", state.snapping, actions.onToggleSnapping)
            ModeChip(
                "Verknüpft",
                if (state.linkedSelection) Icons.Rounded.Link else Icons.Rounded.LinkOff,
                "Verknüpfte Auswahl",
                state.linkedSelection,
                actions.onToggleLinkedSelection,
            )
            if (state.multiSelect) {
                BarIcon(Icons.Rounded.SelectAll, "Alle auswählen", actions.onSelectAll)
            }
        }
        if (state.hasSelection) {
            val count = state.selectedClipIds.size
            Text(
                if (count == 1) "1 Clip" else "$count Clips",
                style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp),
                color = VeColors.TextSecondary,
                maxLines = 1,
                modifier = Modifier
                    .padding(start = 6.dp)
                    .testTag("selection_count"),
            )
            BarIcon(Icons.Rounded.Close, "Auswahl aufheben", actions.onClearSelection)
        }
    }
}

@Composable
private fun ModeChip(label: String, icon: ImageVector, description: String, active: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    val content = if (active) VeColors.Accent else VeColors.TextSecondary
    Row(
        Modifier
            .height(28.dp)
            .clip(shape)
            .background(if (active) VeColors.Accent.copy(alpha = 0.16f) else VeColors.SurfaceHigh)
            .border(1.dp, if (active) VeColors.Accent.copy(alpha = 0.7f) else Color.Transparent, shape)
            .clickable(onClick = onClick)
            .semantics(mergeDescendants = true) {
                contentDescription = description
                stateDescription = if (active) "an" else "aus"
                role = Role.Switch
            }
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(5.dp))
        Text(label, style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp), color = if (active) VeColors.TextPrimary else VeColors.TextSecondary, maxLines = 1)
    }
}

@Composable
private fun BarIcon(icon: ImageVector, description: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(32.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = VeColors.TextSecondary, modifier = Modifier.size(18.dp))
    }
}

/** Hufeisenmagnet (Material Icons enthält keinen). */
private val MagnetIcon: ImageVector by lazy {
    ImageVector.Builder("Magnet", 24.dp, 24.dp, 24f, 24f)
        .addPath(
            pathData = addPathNodes("M5,3h5v8.5a2,2 0 0,0 4,0V3h5v8.5a7,7 0 0,1 -14,0Z"),
            fill = SolidColor(Color.Black),
        )
        .build()
}
