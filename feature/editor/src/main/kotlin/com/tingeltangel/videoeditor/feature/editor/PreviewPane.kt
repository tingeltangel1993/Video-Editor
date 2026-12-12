package com.tingeltangel.videoeditor.feature.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.tingeltangel.videoeditor.feature.editor.timeline.FilmstripImage
import com.tingeltangel.videoeditor.feature.editor.timeline.TimelineMedia
import kotlin.math.roundToInt
import com.tingeltangel.videoeditor.core.designsystem.VeColors
import com.tingeltangel.videoeditor.core.designsystem.VeTextStyles
import com.tingeltangel.videoeditor.core.model.Clip
import com.tingeltangel.videoeditor.core.model.FrameRate
import com.tingeltangel.videoeditor.core.model.MediaType
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.Timecode
import com.tingeltangel.videoeditor.engine.api.PlaybackState

/** Semantik des Vorschaubilds: was die Engine zuletzt ausgegeben hat. */
val PreviewFrameKey = SemanticsPropertyKey<PreviewFrameInfo>("PreviewFrame")

data class PreviewFrameInfo(val positionUs: Long, val settled: Boolean, val framesRendered: Long)

/**
 * Vorschaufenster (Viewer). Das Bild hat immer das Seitenverhältnis des Projekts und wird
 * in die verfügbare Fläche eingepasst. Mit GPU-Engine ([LocalVideoSurface]) zeigt es das fertig
 * berechnete Bild; ohne (Bildschirmfotos, Geräte ohne OpenGL ES 3) Filmstreifen-Einzelbilder.
 */
@Composable
fun PreviewPane(
    project: Project,
    playback: PlaybackState,
    showSafeAreas: Boolean,
    media: TimelineMedia,
    modifier: Modifier = Modifier,
    padding: androidx.compose.ui.unit.Dp = 10.dp,
    /** Clipname und Format einblenden (im Vorschau-Editor aus: dort steht beides in der Kopfzeile). */
    showInfo: Boolean = true,
    /** Zusätzliche Ebene über dem Bild (genau in Bildgröße), z. B. die Vergleichslinie. */
    overlay: (@Composable BoxScope.() -> Unit)? = null,
    /** „Speichern“ von Hand: Aufnahme-Animation über dem Bild. */
    saveFeedback: SaveFeedback? = null,
    onSaveFeedbackShown: (Long) -> Unit = {},
    /** Vollbild-Wiedergabe öffnen (Schaltfläche oben rechts im Bild); null = keine Schaltfläche. */
    onFullscreen: (() -> Unit)? = null,
    /** false: randlos auf Schwarz (Vollbild-Wiedergabe) statt mit Rahmen auf dem Viewer-Hintergrund. */
    framed: Boolean = true,
    /** Vergrößerte Ansicht (Bild und Bearbeitungs-Ebenen gemeinsam), null = normal. */
    zoom: PreviewZoom? = null,
) {
    val ratio = project.settings.resolution.aspectRatio
    val layers = project.timeline.videoLayersAt(playback.positionUs)
    val clip = layers.firstOrNull()

    BoxWithConstraints(
        modifier = modifier
            .background(if (framed) VeColors.ViewerBackground else Color.Black)
            .padding(padding),
        contentAlignment = Alignment.Center,
    ) {
        if (maxWidth.value <= 0f || maxHeight.value <= 0f) return@BoxWithConstraints
        val containerRatio = maxWidth / maxHeight
        val frameWidth = if (containerRatio > ratio) maxHeight * ratio else maxWidth
        val frameHeight = if (containerRatio > ratio) maxHeight else maxWidth / ratio
        // Sehr kleiner Viewer (Einzelspur-Ansicht im Querformat): Einblendungen nicht übereinanderlegen.
        val showLabel = showInfo && frameWidth >= 120.dp && frameHeight >= 48.dp
        val showFormat = showInfo && frameWidth >= 200.dp && frameHeight >= 100.dp

        val videoStats by LocalVideoStats.current.collectAsState()
        Box(
            modifier = Modifier
                .size(frameWidth, frameHeight)
                .background(Color.Black)
                .then(if (framed) Modifier.border(1.dp, VeColors.Outline) else Modifier)
                .testTag("viewer_frame")
                // Zuletzt ausgegebenes Bild (Position, vollständig) – Bedienungshilfen ignorieren es,
                // Gerätetests prüfen damit, dass jeder Bildschritt wirklich ein neues Bild gerendert hat
                .semantics { this[PreviewFrameKey] = PreviewFrameInfo(videoStats.positionUs, videoStats.settled, videoStats.framesRendered) }
                .clipToBounds(),
        ) {
          // Bild und Bearbeitungs-Ebenen (Masken, Tracking, Freistellung) werden gemeinsam vergrößert
          Box(
              Modifier
                  .matchParentSize()
                  .then(
                      if (zoom != null && zoom.scale > 1.001f) {
                          Modifier
                              .graphicsLayer {
                                  scaleX = zoom.scale
                                  scaleY = zoom.scale
                                  // Mittelpunkt der Ansicht → Bildmitte
                                  translationX = (0.5f - zoom.centerX) * size.width * zoom.scale
                                  translationY = (0.5f - zoom.centerY) * size.height * zoom.scale
                              }
                              .testTag("viewer_zoomed")
                      } else Modifier,
                  ),
          ) {
            // Ohne GPU (Fehler beim Start) bleibt es bei Filmstreifen-Einzelbildern
            val surface = LocalVideoSurface.current.takeIf { videoStats.gpu || videoStats.error == null }
            when {
                // GPU-Vorschau: echtes Bild aller Ebenen mit Farbkorrektur, Effekten und Transformation
                surface != null && !project.timeline.isEmpty -> {
                    surface(Modifier.matchParentSize())
                    if (clip == null && !hasTextAt(project, playback.positionUs)) ViewerMessage(Icons.Rounded.Movie, "Kein Bild an dieser Position", null)
                }
                clip != null -> {
                    val strip = media.filmstrips[clip.assetId]
                    if (strip != null) {
                        val sourceUs = clip.sourceInUs + clip.sourceOffset(playback.positionUs - clip.startUs)
                        val assetDuration = project.asset(clip.assetId)?.durationUs ?: clip.durationUs
                        ViewerFrame(strip, strip.frameIndexAt(sourceUs, assetDuration))
                    } else {
                        ClipPlaceholder(clip)
                    }
                }
                project.timeline.isEmpty -> ViewerMessage(Icons.Rounded.VideoLibrary, "Noch keine Medien", "Öffne „Medien“, um Videos, Audio oder Bilder hinzuzufügen")
                else -> ViewerMessage(Icons.Rounded.Movie, "Kein Bild an dieser Position", null)
            }
            if (showSafeAreas) SafeAreaOverlay(Modifier.matchParentSize())
            overlay?.invoke(this)
          }
            if (clip != null && showLabel) {
                Text(
                    text = if (layers.size > 1) "${clip.name} · ${layers.size} Ebenen" else clip.name,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    maxLines = 1,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .clip(MaterialTheme.shapes.extraSmall)
                        .background(Color.Black.copy(alpha = 0.6f))
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                        .testTag("viewer_layers"),
                )
            }
            if (showFormat) Text(
                text = "${project.settings.resolution.label} · ${project.settings.frameRate.label}",
                style = VeTextStyles.TimecodeSmall,
                color = VeColors.TextSecondary,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(6.dp)
                    .clip(MaterialTheme.shapes.extraSmall)
                    .background(Color.Black.copy(alpha = 0.6f))
                    .padding(horizontal = 5.dp, vertical = 2.dp),
            )
            if (onFullscreen != null && frameWidth >= 96.dp && frameHeight >= 54.dp) {
                // Über den Bearbeitungs-Ebenen, damit der Tipp nicht vom Text-/Masken-/Tracking-Ziehen geschluckt wird
                IconButton(
                    onClick = onFullscreen,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .size(34.dp)
                        .testTag("viewer_fullscreen"),
                ) {
                    Box(
                        Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.55f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.Fullscreen, contentDescription = "Vorschau im Vollbild", tint = Color.White, modifier = Modifier.size(22.dp))
                    }
                }
            }
            // Über allem, ohne Berührungen abzufangen
            SaveFeedbackOverlay(saveFeedback, onSaveFeedbackShown, Modifier.matchParentSize())
        }
    }
}

/**
 * Einzelbild aus dem Filmstreifen an der aktuellen Quellzeit – bewegt sich beim Scrubben und
 * Abspielen mit, bis die Video-Engine echte Bilder liefert.
 */
@Composable
private fun ViewerFrame(strip: FilmstripImage, frameIndex: Int) {
    Canvas(Modifier.fillMaxSize()) {
        val frameAspect = strip.frameWidth.toFloat() / strip.frameHeight
        val (w, h) = if (size.width / size.height > frameAspect) {
            size.height * frameAspect to size.height
        } else {
            size.width to size.width / frameAspect
        }
        drawImage(
            image = strip.image,
            srcOffset = IntOffset(frameIndex * strip.frameWidth, 0),
            srcSize = IntSize(strip.frameWidth, strip.frameHeight),
            dstOffset = IntOffset(((size.width - w) / 2).roundToInt(), ((size.height - h) / 2).roundToInt()),
            dstSize = IntSize(w.roundToInt(), h.roundToInt()),
        )
    }
}

@Composable
private fun ClipPlaceholder(clip: Clip) {
    val tint = if (clip.type == MediaType.IMAGE) VeColors.ClipImage else VeColors.ClipVideo
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.radialGradient(listOf(tint.copy(alpha = 0.45f), Color.Black))),
        contentAlignment = Alignment.Center,
    ) {
        ViewerMessage(
            icon = if (clip.type == MediaType.IMAGE) Icons.Rounded.Image else Icons.Rounded.Movie,
            title = clip.name,
            subtitle = "Keine GPU-Vorschau auf diesem Gerät",
        )
    }
}

@Composable
private fun ViewerMessage(icon: ImageVector, title: String, subtitle: String?) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, contentDescription = null, tint = VeColors.TextSecondary, modifier = Modifier.size(28.dp))
        Text(
            title,
            style = MaterialTheme.typography.labelLarge,
            color = VeColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 6.dp),
        )
        if (subtitle != null) {
            Text(
                subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = VeColors.TextTertiary,
                maxLines = 2,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** Drittel-Raster sowie Action-Safe (90 %) und Title-Safe (80 %). */
@Composable
private fun SafeAreaOverlay(modifier: Modifier) {
    Canvas(modifier) {
        val line = Color.White.copy(alpha = 0.22f)
        val stroke = 1.dp.toPx()
        for (i in 1..2) {
            val x = size.width * i / 3f
            val y = size.height * i / 3f
            drawLine(line, Offset(x, 0f), Offset(x, size.height), stroke)
            drawLine(line, Offset(0f, y), Offset(size.width, y), stroke)
        }
        val dash = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))
        listOf(0.9f to 0.45f, 0.8f to 0.3f).forEach { (scale, alpha) ->
            val w = size.width * scale
            val h = size.height * scale
            drawRect(
                color = Color.White.copy(alpha = alpha),
                topLeft = Offset((size.width - w) / 2f, (size.height - h) / 2f),
                size = Size(w, h),
                style = Stroke(width = stroke, pathEffect = dash),
            )
        }
    }
}

/** Transportleiste: Timecode, Bildschritt, Wiedergabe, Sprungmarken. */
@Composable
fun TransportBar(
    playback: PlaybackState,
    frameRate: FrameRate,
    showSafeAreas: Boolean,
    actions: EditorActions,
    compact: Boolean,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(if (compact) 44.dp else 56.dp)
            .background(VeColors.Surface)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                Timecode.format(playback.positionUs, frameRate),
                style = VeTextStyles.Timecode,
                color = VeColors.TextPrimary,
                maxLines = 1,
                modifier = Modifier.testTag("playback_timecode"),
            )
            Text(
                "/ " + Timecode.format(playback.durationUs, frameRate),
                style = VeTextStyles.TimecodeSmall,
                color = VeColors.TextTertiary,
                maxLines = 1,
            )
        }
        TransportButton(Icons.Rounded.SkipPrevious, "Zum Anfang", actions.onJumpToStart)
        TransportButton(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Ein Bild zurück") { actions.onStepFrame(-1) }
        FilledIconButton(
            onClick = actions.onTogglePlayback,
            modifier = Modifier
                .padding(horizontal = 4.dp)
                .size(if (compact) 36.dp else 42.dp),
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = VeColors.TextPrimary,
                contentColor = VeColors.Background,
            ),
        ) {
            Icon(
                if (playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = if (playback.isPlaying) "Pause" else "Wiedergabe",
            )
        }
        TransportButton(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Ein Bild vor") { actions.onStepFrame(1) }
        TransportButton(Icons.Rounded.SkipNext, "Zum Ende", actions.onJumpToEnd)
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            // Master-Pegel (Stereo) – zeigt in Echtzeit, was gerade ausgegeben wird
            StereoMeter(trackId = null, horizontal = true, modifier = Modifier.width(if (compact) 40.dp else 34.dp).height(10.dp))
            Spacer(Modifier.width(4.dp))
            IconButton(onClick = actions.onToggleSafeAreas, modifier = Modifier.size(36.dp)) {
                Icon(
                    Icons.Rounded.GridOn,
                    contentDescription = "Hilfslinien",
                    tint = if (showSafeAreas) VeColors.Accent else VeColors.TextSecondary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun TransportButton(icon: ImageVector, description: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(36.dp)) {
        Icon(icon, contentDescription = description, tint = VeColors.TextPrimary, modifier = Modifier.size(22.dp))
    }
}

/**
 * Vergrößerte Vorschau: [scale] ≥ 1, Mittelpunkt der Ansicht [centerX], [centerY] (normiert im
 * Bild, 0,5 = Mitte). Nur Anzeige – das Projekt bleibt unverändert.
 */
data class PreviewZoom(val scale: Float = 1f, val centerX: Float = 0.5f, val centerY: Float = 0.5f) {
    /** Mittelpunkt so begrenzt, dass die Ansicht im Bild bleibt. */
    fun clamped(): PreviewZoom {
        val s = scale.coerceIn(1f, MAX)
        val half = 0.5f / s
        return PreviewZoom(s, centerX.coerceIn(half, 1f - half), centerY.coerceIn(half, 1f - half))
    }

    companion object {
        const val MAX = 6f
    }
}
