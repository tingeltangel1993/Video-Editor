package com.tingeltangel.videoeditor.feature.media

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tingeltangel.videoeditor.core.designsystem.InfoRow
import com.tingeltangel.videoeditor.core.designsystem.SettingsGroup
import com.tingeltangel.videoeditor.core.designsystem.VeColors
import com.tingeltangel.videoeditor.core.designsystem.VeFormat
import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.core.model.MediaInfo
import com.tingeltangel.videoeditor.core.model.MediaType
import com.tingeltangel.videoeditor.core.model.Timecode

internal val MediaType.icon: ImageVector
    get() = when (this) {
        MediaType.VIDEO -> Icons.Rounded.Movie
        MediaType.AUDIO -> Icons.Rounded.MusicNote
        MediaType.IMAGE, MediaType.TEXT -> Icons.Rounded.Image
    }

internal val MediaType.tint: Color
    get() = when (this) {
        MediaType.VIDEO -> VeColors.ClipVideo
        MediaType.AUDIO -> VeColors.ClipAudio
        MediaType.IMAGE, MediaType.TEXT -> VeColors.ClipImage
    }

internal val MediaType.label: String
    get() = when (this) {
        MediaType.VIDEO -> "Video"
        MediaType.AUDIO -> "Audio"
        MediaType.IMAGE -> "Bild"
        MediaType.TEXT -> "Text"
    }

/** Platzhalter, solange kein Vorschaubild vorliegt (oder Audio ohne Cover). */
@Composable
fun MediaPlaceholder(type: MediaType, modifier: Modifier = Modifier, iconSize: Dp = 28.dp) {
    Box(
        modifier = modifier.background(
            Brush.linearGradient(listOf(type.tint.copy(alpha = 0.55f), VeColors.Surface)),
        ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(type.icon, contentDescription = null, tint = Color.White.copy(alpha = 0.75f), modifier = Modifier.size(iconSize))
    }
}

/** Kleines Etikett auf Vorschaubildern, z. B. Format oder Dauer. */
@Composable
internal fun Badge(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, background: Color = Color.Black.copy(alpha = 0.6f)) {
    Row(
        modifier = modifier
            .clip(MaterialTheme.shapes.extraSmall)
            .background(background)
            .padding(horizontal = 5.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(11.dp))
        Text(text, style = MaterialTheme.typography.labelSmall, color = Color.White, maxLines = 1)
    }
}

/** Vollständige Dateiinformationen eines Mediums. */
@Composable
fun MediaInfoPanel(asset: MediaAsset, usageCount: Int, isAvailable: Boolean, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(20.dp)) {
        SettingsGroup("Datei") {
            InfoRow("Name", asset.name)
            InfoRow("Format", listOfNotNull(asset.format?.label, asset.mimeType).distinct().joinToString(" · ").ifEmpty { "Unbekannt" })
            InfoRow("Typ", asset.type.label)
            asset.fileSizeBytes?.let { InfoRow("Dateigröße", MediaInfo.fileSize(it)) }
            if (asset.importedAt > 0) InfoRow("Importiert", VeFormat.dateTime(asset.importedAt))
            InfoRow("Status", if (isAvailable) "Verfügbar" else "Offline – Datei nicht gefunden")
            InfoRow("In der Timeline", if (usageCount == 0) "nicht verwendet" else "$usageCount× verwendet")
        }
        if (asset.type == MediaType.VIDEO || asset.type == MediaType.IMAGE) {
            SettingsGroup(if (asset.type == MediaType.VIDEO) "Video" else "Bild") {
                MediaInfo.resolution(asset)?.let { InfoRow("Auflösung", it) }
                if (asset.type == MediaType.VIDEO) {
                    InfoRow("Dauer", Timecode.formatDuration(asset.durationUs))
                    asset.frameRate?.let { InfoRow("Bildrate", MediaInfo.frameRate(it)) }
                    MediaInfo.codecLabel(asset.videoCodec)?.let { InfoRow("Codec", it) }
                    asset.bitrate?.let { InfoRow("Bitrate", MediaInfo.bitrate(it)) }
                }
            }
        }
        if (asset.type == MediaType.AUDIO || asset.hasAudio) {
            SettingsGroup("Audio") {
                if (asset.type == MediaType.AUDIO) {
                    InfoRow("Dauer", Timecode.formatDuration(asset.durationUs))
                    asset.bitrate?.let { InfoRow("Bitrate", MediaInfo.bitrate(it)) }
                }
                MediaInfo.codecLabel(asset.audioCodec)?.let { InfoRow("Codec", it) }
                asset.sampleRate?.let { InfoRow("Abtastrate", MediaInfo.sampleRate(it)) }
                asset.channelCount?.let { InfoRow("Kanäle", MediaInfo.channels(it)) }
            }
        }
    }
}

/** Zweizeilige Beschriftung unter einer Medienkachel. */
@Composable
internal fun MediaCaption(asset: MediaAsset, usageCount: Int, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            asset.name,
            style = MaterialTheme.typography.titleSmall,
            color = VeColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            MediaInfo.summary(asset),
            style = MaterialTheme.typography.labelSmall,
            color = VeColors.TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            listOfNotNull(
                asset.fileSizeBytes?.let(MediaInfo::fileSize),
                if (usageCount > 0) "$usageCount× in Timeline" else null,
            ).joinToString(" · ").ifEmpty { " " },
            style = MaterialTheme.typography.labelSmall,
            color = if (usageCount > 0) VeColors.Accent else VeColors.TextTertiary,
            maxLines = 1,
        )
    }
}

@Composable
internal fun MediaThumbnailFrame(
    asset: MediaAsset,
    modifier: Modifier = Modifier,
    thumbnail: @Composable (MediaAsset, Modifier) -> Unit,
) {
    Box(modifier) {
        thumbnail(asset, Modifier.fillMaxSize())
    }
}
