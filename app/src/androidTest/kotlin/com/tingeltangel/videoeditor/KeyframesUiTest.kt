package com.tingeltangel.videoeditor

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.util.Log
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tingeltangel.videoeditor.core.model.AnimTarget
import com.tingeltangel.videoeditor.core.model.Clip
import com.tingeltangel.videoeditor.core.model.Easing
import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.core.model.MediaType
import com.tingeltangel.videoeditor.core.model.ProjectSettings
import com.tingeltangel.videoeditor.core.model.Timeline
import com.tingeltangel.videoeditor.core.model.TimelineOps
import com.tingeltangel.videoeditor.core.model.keys
import com.tingeltangel.videoeditor.engine.api.ProbeResult
import com.tingeltangel.videoeditor.feature.editor.timeline.TimelineMappingKey
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs

/**
 * Keyframes per Touch: setzen (Raute und Werte-Regler), Verlauf wählen, Keyframe in der Spur
 * verschieben, kopieren und in einen anderen Clip einfügen, löschen und rückgängig machen,
 * Lautstärke-Keyframes eines Musikclips – und die Vorschau zeigt die Animation (per
 * Bildschirmfoto gemessen).
 *
 * V1: Rot [0, 4 s), Blau [4 s, 8 s); A1: Musik [0, 4 s).
 */
@RunWith(AndroidJUnit4::class)
class KeyframesUiTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val container get() = (TestMedia.targetContext.applicationContext as VideoEditorApplication).container
    private lateinit var projectId: String

    private fun log(line: String) = Log.i("DeviceTest", "Keyframe-UI: $line")

    private fun image(name: String, color: Int): MediaAsset {
        val bitmap = Bitmap.createBitmap(IntArray(640 * 360) { color }, 640, 360, Bitmap.Config.ARGB_8888)
        val file = File(File(TestMedia.targetContext.cacheDir, "test-media").apply { mkdirs() }, name)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return runBlocking { (container.mediaServices.probe.probe(Uri.fromFile(file).toString()) as? ProbeResult.Success)?.asset } ?: throw AssertionError(name)
    }

    private fun seed() = runBlocking {
        val red = image("KRot.png", Color.RED)
        val blue = image("KBlau.png", Color.BLUE)
        val music = (container.mediaServices.probe.probe(TestMedia.copy("mix_700.mp3", "KMusik.mp3").toString()) as ProbeResult.Success).asset
        var t = TimelineOps.updateTrack(Timeline.default(), "V1") {
            it.copy(clips = listOf(Clip("rot", red.id, "Rot", red.type, 0, 4_000_000), Clip("blau", blue.id, "Blau", blue.type, 4_000_000, 4_000_000)))
        }
        t = TimelineOps.updateTrack(t, "A1") { it.copy(clips = listOf(Clip("musik", music.id, "Musik", MediaType.AUDIO, 0, 4_000_000))) }
        val repository = container.projectRepository
        val project = repository.createProject("E2E Keyframes", ProjectSettings())
        repository.saveProject(project.copy(timeline = t, mediaPool = listOf(red, blue, music)).revised())
        projectId = project.id
    }

    private fun stored(): Timeline = runBlocking { container.projectRepository.getProject(projectId) }!!.timeline

    private fun describe(t: Timeline) = listOf("rot", "blau", "musik").joinToString(" | ") { id -> "$id ${t.findClip(id)?.keyframes}" }

    private fun waitStored(what: String, condition: (Timeline) -> Boolean) {
        try {
            compose.waitUntil(5_000) { condition(stored()) }
        } catch (e: Throwable) {
            throw AssertionError("$what – gespeichert: ${describe(stored())}", e)
        }
    }

    private fun click(description: String) {
        runCatching { compose.onNodeWithContentDescription(description).performScrollTo() }
        compose.onNodeWithContentDescription(description).performClick()
        compose.waitForIdle()
    }

    private fun setProgress(description: String, value: Float) {
        runCatching { compose.onNodeWithContentDescription(description).performScrollTo() }
        compose.onNodeWithContentDescription(description).performSemanticsAction(SemanticsActions.SetProgress) { it(value) }
        compose.waitForIdle()
    }

    private fun lanePoint(trackId: String, seconds: Double): Offset {
        val tracks = compose.bounds("timeline_tracks")
        val lane = compose.bounds("track_header_$trackId")
        val (scrollX, pps) = compose.onNodeWithTag("timeline_tracks").fetchSemanticsNode().config[TimelineMappingKey]
        val top = maxOf(lane.top, tracks.top)
        val bottom = minOf(lane.bottom, tracks.bottom)
        assertTrue("$trackId sichtbar", bottom - top > 20f)
        return Offset((seconds * pps - scrollX).toFloat(), (top + bottom) / 2f - tracks.top)
    }

    private fun tapClip(trackId: String, seconds: Double, offsetY: Float = -18f) {
        // Abstand zum vorigen Tippen auf der Testuhr: kein Doppeltippen (das öffnet die Einzelspur)
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithTag("timeline_tracks").performTouchInput { click(lanePoint(trackId, seconds).let { it.copy(y = it.y + offsetY) }) }
        compose.waitForIdle()
    }

    private fun seek(seconds: Double) {
        val (scrollX, pps) = compose.onNodeWithTag("timeline_tracks").fetchSemanticsNode().config[TimelineMappingKey]
        // etwas hinter die Bildgrenze tippen: der Abspielkopf rastet auf den Beginn dieses Bildes
        compose.onNodeWithTag("timeline_ruler").performTouchInput { click(Offset(((seconds + 0.016) * pps - scrollX).toFloat(), height / 2f)) }
        compose.waitForIdle()
        Thread.sleep(500)
    }

    /** x in einer Keyframe-Spur des Editors für eine Timeline-Zeit (Spur = Clip [startS, startS + lengthS]). */
    private fun laneX(width: Float, inset: Float, seconds: Double, startS: Double, lengthS: Double): Float =
        inset + ((seconds - startS) / lengthS).toFloat() * (width - 2 * inset)

    private fun tapLane(tag: String, seconds: Double, startS: Double, lengthS: Double) {
        runCatching { compose.onNodeWithTag(tag).performScrollTo() }
        compose.onNodeWithTag(tag).performTouchInput { click(Offset(laneX(width.toFloat(), 8.dp.toPx(), seconds, startS, lengthS), height / 2f)) }
        compose.waitForIdle()
    }

    /** Anteil der Vorschaubreite, den Rot in der Bildmitte einnimmt (echtes Bildschirmfoto). */
    private fun redWidth(): Float {
        val b = compose.onNodeWithTag("video_surface", useUnmergedTree = true).fetchSemanticsNode().boundsInWindow
        val shot = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        val y = (b.top + b.height / 2f).toInt()
        var n = 0
        val from = b.left.toInt() + 1
        val to = b.right.toInt() - 1
        for (x in from until to) {
            val p = shot.getPixel(x, y)
            if (((p shr 16) and 0xFF) > 150 && ((p shr 8) and 0xFF) < 80 && (p and 0xFF) < 80) n++
        }
        shot.recycle()
        return n / (to - from).toFloat()
    }

    private fun awaitRedWidth(expected: Float, tolerance: Float = 0.03f): Float {
        var width = redWidth()
        val until = System.currentTimeMillis() + 6_000
        while (abs(width - expected) > tolerance && System.currentTimeMillis() < until) {
            Thread.sleep(300)
            width = redWidth()
        }
        return width
    }

    @Test
    fun setMoveEaseCopyPasteDeleteAndVolume() {
        seed()
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitFor(hasText("E2E Keyframes"))
            compose.onNodeWithText("E2E Keyframes").performClick()
            compose.waitFor(hasTestTag("timeline_tracks"))
            compose.waitFor(hasTestTag("video_surface"))
            Thread.sleep(1_000)

            // Musik zuerst (A1 ist nach dem Öffnen sichtbar): laut beginnen, langsam leiser
            tapClip("A1", 2.0, offsetY = 0f)
            compose.waitFor(hasText("1 Clip"))
            compose.onNode(hasText("Keyframes") and hasClickAction()).performClick()
            try {
                compose.waitFor(hasContentDescription("Eigenschaft Lautstärke"))
            } catch (e: Throwable) {
                TestMedia.screenshot("kf_fehler_musik")
                throw AssertionError("Musik nicht ausgewählt (Einzelspur-Ansicht: ${compose.onAllNodes(hasTestTag("focus_pane"), useUnmergedTree = true).fetchSemanticsNodes().size})", e)
            }
            seek(0.0)
            click("Keyframe setzen")
            waitStored("Lautstärke-Keyframe 0 dB") { it.findClip("musik")!!.keys(AnimTarget.VOLUME).map { k -> k.sourceUs to k.value } == listOf(0L to 0f) }
            seek(3.0)
            setProgress("Keyframe-Wert Lautstärke", -30f)
            waitStored("−30 dB bei 3 s") { t -> t.findClip("musik")!!.keys(AnimTarget.VOLUME).let { k -> k.size == 2 && k[1].sourceUs == 3_000_000L && abs(k[1].value + 30f) < 0.01f } }
            tapLane("lane_volume", 0.0, 0.0, 4.0)
            click("Verlauf Ease Out")
            waitStored("Ease Out") { it.findClip("musik")!!.keys(AnimTarget.VOLUME)[0].easing == Easing.EASE_OUT }
            seek(1.5)
            TestMedia.screenshot("37_keyframes_lautstaerke")

            // Ganze Timeline (8 s) einpassen, V1 sichtbar machen, Rot auswählen, Kategorie Keyframes
            click("Timeline einpassen")
            // Keyframe-Bedienfeld schließen (erneut antippen) – mehr Platz für die Timeline
            compose.onNode(hasText("Keyframes") and hasClickAction()).performClick()
            compose.waitForIdle()
            Thread.sleep(500)
            tapClip("V1", 1.0)
            compose.waitFor(hasText("1 Clip"))
            compose.onNode(hasText("Keyframes") and hasClickAction()).performClick()
            compose.waitFor(hasTestTag("keyframe_panel"))
            click("Eigenschaft Skalierung")

            // Klein beginnen: 40 % am Anfang als Keyframe …
            seek(0.0)
            setProgress("Keyframe-Wert Skalierung", 40f)
            waitStored("Größe 40 %") { abs(it.findClip("rot")!!.look.transform.scale - 0.4f) < 0.001f }
            click("Keyframe setzen")
            waitStored("erster Keyframe") { it.findClip("rot")!!.keys(AnimTarget.SCALE).map { k -> k.sourceUs to k.value } == listOf(0L to 0.4f) }
            // … und bei 2 s volle Größe: der Regler setzt den Keyframe selbst (Auto-Keyframe)
            seek(2.0)
            setProgress("Keyframe-Wert Skalierung", 100f)
            waitStored("zweiter Keyframe") { t -> t.findClip("rot")!!.keys(AnimTarget.SCALE).map { it.sourceUs } == listOf(0L, 2_000_000L) }
            assertEquals(1f, stored().findClip("rot")!!.keys(AnimTarget.SCALE)[1].value, 0.001f)

            // Vorschau: bei 1 s (linear) 70 % der Breite
            seek(1.0)
            val linear = awaitRedWidth(0.7f)
            log("Skalierung linear bei 1 s: Breite ${"%.3f".format(linear)} (Ziel 0,700)")
            assertEquals("Vorschau linear", 0.7f, linear, 0.03f)
            TestMedia.screenshot("35_keyframes_skalierung")

            // Verlauf: ersten Keyframe antippen → Ease In/Out
            tapLane("lane_scale", 0.0, 0.0, 4.0)
            compose.waitUntil(5_000) { compose.onAllNodes(hasText("Verlauf"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
            click("Verlauf Ease In/Out")
            waitStored("Ease In/Out") { it.findClip("rot")!!.keys(AnimTarget.SCALE)[0].easing == Easing.EASE_IN_OUT }
            seek(0.5) // 25 % des Abschnitts → 6,25 % der Änderung
            val eased = awaitRedWidth(0.4f + 0.6f * 0.0625f)
            log("Skalierung Ease In/Out bei 0,5 s: Breite ${"%.3f".format(eased)} (Ziel 0,438)")
            assertEquals("Vorschau Ease In/Out", 0.4375f, eased, 0.03f)
            TestMedia.screenshot("36_keyframes_verlauf")

            // Keyframe bei 2 s in der Spur auf 3 s ziehen
            runCatching { compose.onNodeWithTag("lane_scale").performScrollTo() }
            compose.onNodeWithTag("lane_scale").performTouchInput {
                val inset = 8.dp.toPx()
                val y = height / 2f
                swipe(Offset(laneX(width.toFloat(), inset, 2.0, 0.0, 4.0), y), Offset(laneX(width.toFloat(), inset, 3.0, 0.0, 4.0), y), 700L)
            }
            waitStored("verschoben") { t -> t.findClip("rot")!!.keys(AnimTarget.SCALE).map { it.sourceUs } == listOf(0L, 3_000_000L) }

            // Alle Keyframes der Eigenschaft kopieren (leere Stelle antippen hebt die Auswahl auf)
            tapLane("lane_scale", 1.5, 0.0, 4.0)
            click("Keyframes kopieren")
            // In Blau ab 4,5 s einfügen: gleiche Abstände
            tapClip("V1", 6.0)
            compose.waitFor(hasContentDescription("Eigenschaft Skalierung"))
            seek(4.5)
            click("Keyframes einfügen")
            waitStored("eingefügt") { t ->
                val keys = t.findClip("blau")!!.keys(AnimTarget.SCALE)
                keys.size == 2 && abs(keys[0].sourceUs - 500_000) <= 34_000 && keys[1].sourceUs - keys[0].sourceUs == 3_000_000L && keys[0].easing == Easing.EASE_IN_OUT
            }
            val pasted = stored().findClip("blau")!!.keys(AnimTarget.SCALE)
            log("in Blau eingefügt: ${pasted.map { "${it.sourceUs / 1000} ms = ${it.value} (${it.easing.label})" }}")

            // Den zweiten eingefügten Keyframe antippen und löschen, dann rückgängig
            val second = (4_000_000 + pasted[1].sourceUs) / 1e6
            tapLane("lane_scale", second, 4.0, 4.0)
            click("Keyframes löschen")
            waitStored("gelöscht") { it.findClip("blau")!!.keys(AnimTarget.SCALE).size == 1 }
            click("Rückgängig")
            waitStored("wiederhergestellt") { it.findClip("blau")!!.keys(AnimTarget.SCALE).size == 2 }

            log("gespeichert: ${describe(stored())}")
        }
    }

    private fun ComposeTestRule.bounds(tag: String) =
        onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    private fun ComposeTestRule.text(tag: String): String =
        onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode()
            .config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }.orEmpty()

    private fun ComposeTestRule.waitFor(matcher: SemanticsMatcher, timeoutMs: Long = 10_000) {
        waitUntil(timeoutMs) { onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
    }
}
