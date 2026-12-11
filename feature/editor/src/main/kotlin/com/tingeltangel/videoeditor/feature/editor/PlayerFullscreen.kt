package com.tingeltangel.videoeditor.feature.editor

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.tingeltangel.videoeditor.core.designsystem.VeColors
import com.tingeltangel.videoeditor.core.designsystem.VeTextStyles
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.Timecode
import com.tingeltangel.videoeditor.engine.api.PlaybackState
import com.tingeltangel.videoeditor.feature.editor.timeline.TimelineMedia
import kotlinx.coroutines.delay

/** Bedienelemente blenden sich während der Wiedergabe nach dieser Zeit ohne Berührung aus. */
private const val CONTROLS_HIDE_MS = 3_000L

/** Gedrückt halten: erste Wiederholung nach … ms, danach alle … ms ein Bild. */
private const val STEP_REPEAT_DELAY_MS = 400L
private const val STEP_REPEAT_INTERVAL_MS = 90L

/**
 * Vollbild-Wiedergabe des bearbeiteten Videos: dasselbe GPU-Bild wie im Vorschaufenster (alle
 * Spuren, Farbe, Effekte, Texte, Übergänge, Stabilisierung), randlos im Projektformat.
 *
 * Bedienung: Tippen ins Bild zeigt/verbirgt die Bedienelemente (während der Wiedergabe blenden sie sich
 * nach 3 s aus, in der Pause bleiben sie stehen). „−“ und „+“ gehen ein Bild zurück bzw. vor (während
 * der Wiedergabe halten sie zuerst an); gedrückt halten wiederholt. Schieberegler zum Springen,
 * Positionsanzeige mit Timecode und Bildnummer. Schließen über das X oder die Zurück-Geste.
 */
@Composable
internal fun FullscreenPlayer(
    project: Project,
    playback: PlaybackState,
    media: TimelineMedia,
    actions: EditorActions,
    modifier: Modifier = Modifier,
) {
    var controlsVisible by remember { mutableStateOf(true) }
    // Jede Bedienung startet die Ausblende-Zeit neu
    var interactions by remember { mutableIntStateOf(0) }
    fun touched() {
        interactions++
        controlsVisible = true
    }
    LaunchedEffect(playback.isPlaying) { if (!playback.isPlaying) controlsVisible = true }
    LaunchedEffect(controlsVisible, playback.isPlaying, interactions) {
        if (controlsVisible && playback.isPlaying) {
            delay(CONTROLS_HIDE_MS)
            controlsVisible = false
        }
    }

    Box(
        modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag("player_fullscreen")
            // Tippen ins Bild: Bedienelemente ein/aus. Als äußerster Empfänger im letzten Durchgang:
            // nur ein echter Tipp (ohne Bewegung), den kein Bedienelement verarbeitet hat (Schaltflächen,
            // Schieberegler), schaltet um – unabhängig davon, wie die Berührung auf die Ebenen verteilt wird.
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Final)
                    var handled = down.isConsumed
                    var moved = false
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Final)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (change.isConsumed) handled = true
                        if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) moved = true
                        if (!change.pressed) break
                    }
                    if (!handled && !moved) {
                        interactions++
                        controlsVisible = !controlsVisible
                    }
                }
            },
    ) {
        PreviewPane(
            project = project,
            playback = playback,
            showSafeAreas = false,
            media = media,
            padding = 0.dp,
            showInfo = false,
            framed = false,
            modifier = Modifier.fillMaxSize(),
        )
        // Bildfläche (Ziel für Tipps ins Bild; ausgewertet am äußeren Rahmen)
        Box(
            Modifier
                .fillMaxSize()
                .testTag("player_surface"),
        )
        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize(),
        ) {
            PlayerControls(project, playback, actions, onInteraction = ::touched)
        }
    }
}

@Composable
private fun PlayerControls(project: Project, playback: PlaybackState, actions: EditorActions, onInteraction: () -> Unit) {
    val frameRate = project.settings.frameRate
    Box(
        Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .testTag("player_controls"),
    ) {
        // Oben: Schließen, Projektname
        Row(
            Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.55f), Color.Transparent)))
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { onInteraction(); actions.onClosePlayer() }, modifier = Modifier.size(44.dp)) {
                Icon(Icons.Rounded.Close, contentDescription = "Vollbild-Wiedergabe beenden", tint = Color.White)
            }
            Text(
                project.name,
                style = MaterialTheme.typography.titleSmall,
                color = Color.White,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
            Text(
                "${project.settings.resolution.label} · ${frameRate.label}",
                style = VeTextStyles.TimecodeSmall,
                color = Color.White.copy(alpha = 0.7f),
                maxLines = 1,
                modifier = Modifier.padding(end = 8.dp),
            )
        }
        // Unten: Position, Schieberegler, − Wiedergabe +
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f))))
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    Timecode.format(playback.positionUs, frameRate),
                    style = VeTextStyles.Timecode,
                    color = Color.White,
                    maxLines = 1,
                    modifier = Modifier.testTag("player_timecode"),
                )
                Text(
                    "  Bild ${Timecode.frameIndex(playback.positionUs, frameRate)}",
                    style = VeTextStyles.TimecodeSmall,
                    color = Color.White.copy(alpha = 0.75f),
                    maxLines = 1,
                    modifier = Modifier.weight(1f).testTag("player_frame"),
                )
                Text(
                    Timecode.format(playback.durationUs, frameRate),
                    style = VeTextStyles.TimecodeSmall,
                    color = Color.White.copy(alpha = 0.75f),
                    maxLines = 1,
                )
            }
            val duration = playback.durationUs.coerceAtLeast(1L)
            Slider(
                value = (playback.positionUs.toFloat() / duration).coerceIn(0f, 1f),
                onValueChange = {
                    onInteraction()
                    actions.onSeek((it.toDouble() * duration).toLong())
                },
                colors = SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = VeColors.Playhead,
                    inactiveTrackColor = Color.White.copy(alpha = 0.3f),
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 900.dp)
                    // Der Regler reicht bis nah an den Bildschirmrand: bei Gestennavigation soll ein Ziehen
                    // vom linken Ende den Regler bewegen, nicht die System-Zurück-Geste auslösen
                    .systemGestureExclusion()
                    .testTag("player_seek"),
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(28.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FrameStepButton("−", "Ein Bild zurück", "player_step_back") { onInteraction(); actions.onStepFrame(-1) }
                Box(
                    Modifier
                        .size(68.dp)
                        .clip(CircleShape)
                        .background(Color.White),
                    contentAlignment = Alignment.Center,
                ) {
                    IconButton(onClick = { onInteraction(); actions.onTogglePlayback() }, modifier = Modifier.fillMaxSize().testTag("player_play")) {
                        Icon(
                            if (playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (playback.isPlaying) "Pause" else "Wiedergabe",
                            tint = Color.Black,
                            modifier = Modifier.size(38.dp),
                        )
                    }
                }
                FrameStepButton("+", "Ein Bild vor", "player_step_forward") { onInteraction(); actions.onStepFrame(1) }
            }
        }
    }
}

/**
 * Bildschritt-Schaltfläche „−“/„+“: ein Tipp = ein Bild; gedrückt halten wiederholt (nach 0,4 s
 * etwa 11 Bilder je Sekunde), bis losgelassen wird.
 */
@Composable
private fun FrameStepButton(label: String, description: String, tag: String, onStep: () -> Unit) {
    val step by rememberUpdatedState(onStep)
    Box(
        Modifier
            .size(60.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.16f))
            .border(1.5.dp, Color.White.copy(alpha = 0.55f), CircleShape)
            .testTag(tag)
            .semantics {
                role = Role.Button
                contentDescription = description
                onClick { step(); true }
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown().consume()
                    step()
                    // Unit = losgelassen/abgebrochen, null = Zeit abgelaufen (noch gedrückt)
                    var result: Any? = withTimeoutOrNull(STEP_REPEAT_DELAY_MS) { waitForUpOrCancellation() ?: Unit }
                    while (result == null) {
                        step()
                        result = withTimeoutOrNull(STEP_REPEAT_INTERVAL_MS) { waitForUpOrCancellation() ?: Unit }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Medium)
    }
}

/**
 * Systemseitige Einstellungen der Vollbild-Wiedergabe: Leisten aus, Bildschirm bleibt an, Ausrichtung
 * nach dem Projektformat (Querformat-Projekte quer, Hochformat-Projekte hoch, quadratisch frei).
 * Beim Verlassen wird alles zurückgesetzt.
 */
@Composable
internal fun PlayerSystemUi(active: Boolean, aspectRatio: Float) {
    if (!active) return
    val view = LocalView.current
    val activity = LocalContext.current.findHostActivity() ?: return
    DisposableEffect(activity, view) {
        val controller = WindowCompat.getInsetsController(activity.window, view)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
        val keepOn = view.keepScreenOn
        view.keepScreenOn = true
        onDispose {
            controller.show(WindowInsetsCompat.Type.systemBars())
            view.keepScreenOn = keepOn
        }
    }
    DisposableEffect(activity, aspectRatio) {
        val previous = activity.requestedOrientation
        activity.requestedOrientation = when {
            aspectRatio > 1.05f -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            aspectRatio < 0.95f -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            else -> previous
        }
        onDispose { activity.requestedOrientation = previous }
    }
}

private tailrec fun Context.findHostActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findHostActivity()
    else -> null
}
