package com.tingeltangel.videoeditor

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import com.tingeltangel.videoeditor.feature.editor.timeline.TimelineMappingKey

/**
 * Werkzeug über die kontextabhängige Werkzeugleiste antippen: Steht es nicht in der aktuellen
 * Leiste, liegt es im Bedienfeld „Schnitt“ (bei Auswahl) bzw. in der allgemeinen Leiste (dann wird
 * die Auswahl aufgehoben) – so wie ein Nutzer es finden würde.
 */
fun ComposeTestRule.toolbarTool(label: String) {
    val target = hasText(label) and hasClickAction()
    fun visible() = onAllNodes(target).fetchSemanticsNodes().isNotEmpty()
    if (!visible() && onAllNodes(hasTestTag("toolbar_cut")).fetchSemanticsNodes().isNotEmpty()) {
        onNodeWithTag("toolbar_cut").performClick()
        waitForIdle()
    }
    if (!visible() && onAllNodes(hasContentDescription("Auswahl aufheben")).fetchSemanticsNodes().isNotEmpty()) {
        onNode(hasContentDescription("Auswahl aufheben") and hasClickAction()).performClick()
        waitForIdle()
    }
    runCatching { onNode(target).performScrollTo() }
    onNode(target).performClick()
    waitForIdle()
}

/**
 * Gesamtansicht herstellen. Die Zoom-Schaltfläche wechselt zwischen Gesamtansicht und größter
 * Zoomstufe: Sie heißt „[fitDescription]“, solange nicht eingepasst ist, und „Maximal hineinzoomen“,
 * wenn die Gesamtansicht schon zu sehen ist – dann ist nichts zu tun.
 */
fun ComposeTestRule.fitTimeline(fitDescription: String = "Timeline einpassen") {
    waitForIdle()
    if (onAllNodes(hasContentDescription(fitDescription)).fetchSemanticsNodes().isNotEmpty()) {
        onNode(hasContentDescription(fitDescription)).performClick()
        waitForIdle()
    }
}

/** Clip auf einer Spur zu einer Zeit antippen (Mitte der sichtbaren Spur). */
fun ComposeTestRule.tapTimeline(trackId: String, seconds: Double) {
    fun bounds(tag: String) = onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInWindow
    var tracks = bounds("timeline_tracks")
    var lane = bounds("track_header_$trackId")
    // Spur außerhalb des sichtbaren Bereichs (kleine Timeline im Querformat): senkrecht hinscrollen
    var tries = 0
    while (minOf(lane.bottom, tracks.bottom) - maxOf(lane.top, tracks.top) < 20f && tries++ < 4) {
        val down = lane.top > tracks.bottom - 20f
        onNodeWithTag("timeline_tracks").performTouchInput {
            if (down) swipeUp(startY = height * 0.8f, endY = height * 0.3f, durationMillis = 300) else swipeDown(startY = height * 0.3f, endY = height * 0.8f, durationMillis = 300)
        }
        waitForIdle()
        Thread.sleep(500)
        tracks = bounds("timeline_tracks")
        lane = bounds("track_header_$trackId")
    }
    val (scrollX, pps) = onNodeWithTag("timeline_tracks").fetchSemanticsNode().config[TimelineMappingKey]
    val top = maxOf(lane.top, tracks.top)
    val bottom = minOf(lane.bottom, tracks.bottom)
    val x = (seconds * pps - scrollX).toFloat()
    check(x in 0f..tracks.width) { "$seconds s liegt außerhalb des sichtbaren Bereichs (x=$x, Breite ${tracks.width})" }
    mainClock.advanceTimeBy(1_000)
    onNodeWithTag("timeline_tracks").performTouchInput { click(Offset(x, (top + bottom) / 2f - tracks.top)) }
    waitForIdle()
}
