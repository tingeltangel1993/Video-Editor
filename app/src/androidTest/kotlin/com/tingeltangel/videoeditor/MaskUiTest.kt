package com.tingeltangel.videoeditor

import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.util.Log
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tingeltangel.videoeditor.core.model.AnimProperty
import com.tingeltangel.videoeditor.core.model.AnimTarget
import com.tingeltangel.videoeditor.core.model.Clip
import com.tingeltangel.videoeditor.core.model.ClipMask
import com.tingeltangel.videoeditor.core.model.MaskGeometry
import com.tingeltangel.videoeditor.core.model.MaskShape
import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.core.model.ProjectSettings
import com.tingeltangel.videoeditor.core.model.Timeline
import com.tingeltangel.videoeditor.core.model.TimelineOps
import com.tingeltangel.videoeditor.core.model.keys
import com.tingeltangel.videoeditor.core.model.maskAt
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
 * Masken per Touch in der echten App: Rechteck anlegen und an einer Ecke zum Viereck ziehen,
 * Kreis über den Seitengriff zur Ellipse ziehen, Freihand malen und radieren (Strich zurück),
 * weiche Kante und Härte, Positions-Keyframes (Maske wandert), duplizieren/löschen, Querformat,
 * App schließen und Projekt neu öffnen. Das Vorschaubild wird per Bildschirmfoto geprüft.
 */
@RunWith(AndroidJUnit4::class)
class MaskUiTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val container get() = (TestMedia.targetContext.applicationContext as VideoEditorApplication).container
    private val context = TestMedia.targetContext
    private lateinit var projectId: String
    private val name = "E2E Maske"

    private fun log(line: String) = Log.i("DeviceTest", "Masken-UI: $line")

    private fun image(file: String, color: Int): MediaAsset {
        val bitmap = Bitmap.createBitmap(IntArray(640 * 360) { color }, 640, 360, Bitmap.Config.ARGB_8888)
        val f = File(File(context.cacheDir, "test-media").apply { mkdirs() }, file)
        f.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return runBlocking { (container.mediaServices.probe.probe(Uri.fromFile(f).toString()) as? ProbeResult.Success)?.asset } ?: throw AssertionError(file)
    }

    private fun seed() = runBlocking {
        val red = image("MRot.png", Color.RED)
        val t = TimelineOps.updateTrack(Timeline.default(), "V1") { it.copy(clips = listOf(Clip("rot", red.id, "Rot", red.type, 0, 6_000_000))) }
        val repository = container.projectRepository
        val project = repository.createProject(name, ProjectSettings())
        repository.saveProject(project.copy(timeline = t, mediaPool = listOf(red)).revised())
        projectId = project.id
    }

    private fun stored(): Timeline = runBlocking { container.projectRepository.getProject(projectId) }!!.timeline
    private fun masks(t: Timeline = stored()): List<ClipMask> = t.findClip("rot")!!.look.masks

    private fun waitStored(what: String, condition: (Timeline) -> Boolean) {
        try {
            compose.waitUntil(8_000) { condition(stored()) }
        } catch (e: Throwable) {
            throw AssertionError("$what – gespeichert: ${masks()} ${stored().findClip("rot")?.keyframes}", e)
        }
    }

    private fun ComposeTestRule.exists(matcher: SemanticsMatcher) = onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun ComposeTestRule.waitFor(matcher: SemanticsMatcher, timeoutMs: Long = 10_000) = waitUntil(timeoutMs) { exists(matcher) }
    private fun ComposeTestRule.bounds(tag: String): Rect = onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInWindow

    private fun tag(tag: String) {
        runCatching { compose.onNodeWithTag(tag, useUnmergedTree = true).performScrollTo() }
        compose.onNodeWithTag(tag, useUnmergedTree = true).performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
    }

    private fun setProgress(description: String, value: Float) {
        runCatching { compose.onNodeWithContentDescription(description).performScrollTo() }
        compose.onNodeWithContentDescription(description).performSemanticsAction(SemanticsActions.SetProgress) { it(value) }
        compose.waitForIdle()
    }

    private fun open() {
        compose.waitFor(hasScrollToNodeAction())
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(name))
        compose.onNodeWithText(name).performClick()
        compose.waitFor(hasTestTag("timeline_tracks"), 20_000)
        compose.waitFor(hasTestTag("video_surface"))
        Thread.sleep(1_000)
    }

    private fun lanePoint(trackId: String, seconds: Double): Offset {
        val tracks = compose.bounds("timeline_tracks")
        val lane = compose.bounds("track_header_$trackId")
        val (scrollX, pps) = compose.onNodeWithTag("timeline_tracks").fetchSemanticsNode().config[TimelineMappingKey]
        val top = maxOf(lane.top, tracks.top)
        val bottom = minOf(lane.bottom, tracks.bottom)
        return Offset((seconds * pps - scrollX).toFloat(), (top + bottom) / 2f - tracks.top)
    }

    private fun selectClip() {
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithTag("timeline_tracks").performTouchInput { click(lanePoint("V1", 2.0)) }
        compose.waitFor(hasText("1 Clip"))
    }

    private fun seek(seconds: Double) {
        val (scrollX, pps) = compose.onNodeWithTag("timeline_tracks").fetchSemanticsNode().config[TimelineMappingKey]
        compose.onNodeWithTag("timeline_ruler").performTouchInput { click(Offset(((seconds + 0.016) * pps - scrollX).toFloat(), height / 2f)) }
        compose.waitForIdle()
        Thread.sleep(500)
    }

    /** Ebenen-Punkt der Maske → Punkt in der Vorschau-Ebene (Bild 16:9 im Projekt 16:9: Einheit = Höhe). */
    private fun overlayPoint(m: ClipMask, localX: Float, localY: Float): Offset {
        val b = compose.bounds("mask_overlay")
        val p = MaskGeometry.toLayer(m, localX, localY)
        return Offset(b.width / 2f + p[0] * b.height, b.height / 2f + p[1] * b.height)
    }

    private fun drag(from: Offset, to: Offset, steps: Int = 12) {
        compose.onNodeWithTag("mask_overlay").performTouchInput {
            down(from)
            for (i in 1..steps) moveTo(from + (to - from) * (i / steps.toFloat()))
            up()
        }
        compose.waitForIdle()
        Thread.sleep(300)
    }

    /** Anteil roter Pixel im Vorschaubild (echtes Bildschirmfoto, Raster). */
    private fun redFraction(): Float {
        Thread.sleep(700)
        val b = compose.bounds("video_surface")
        val shot = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        var red = 0
        var all = 0
        var y = b.top + 2
        while (y < b.bottom - 2) {
            var x = b.left + 2
            while (x < b.right - 2) {
                val p = shot.getPixel(x.toInt(), y.toInt())
                if (((p shr 16) and 0xFF) > 150 && ((p shr 8) and 0xFF) < 90) red++
                all++
                x += 6
            }
            y += 6
        }
        shot.recycle()
        return red / all.toFloat()
    }

    @Test
    fun masksByTouchInPreviewPanelAndAfterReopening() {
        seed()
        var savedMasks: List<ClipMask>
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            open()
            selectClip()
            seek(1.0)
            val full = redFraction()
            compose.onAllNodes(hasText("Maske") and hasClickAction()).onFirst().performClick()
            compose.waitFor(hasTestTag("mask_panel"))

            // 1. Rechteck anlegen und an der Ecke unten rechts zum unregelmäßigen Viereck ziehen
            tag("mask_add_rectangle")
            waitStored("Rechteck angelegt") { masks(it).singleOrNull()?.shape == MaskShape.RECTANGLE }
            val rect = masks().single()
            val rectRed = redFraction()
            log("Rot ohne Maske ${"%.3f".format(full)}, Rechteck ${"%.3f".format(rectRed)}")
            assertTrue("Rechteck maskiert (0,6 × 0,6 der Fläche)", abs(rectRed - 0.36f) < 0.06f && full > 0.9f)
            val corner = overlayPoint(rect, 0.5f, 0.5f)
            val b = compose.bounds("mask_overlay")
            drag(corner, corner + Offset(b.width * 0.12f, b.height * 0.15f))
            waitStored("Ecke verschoben") { masks(it).single().points.let { p -> p[2].x > 0.6f && p[2].y > 0.6f && p[0].x == -0.5f && p[0].y == -0.5f && p[1].x == 0.5f } }
            val quadRed = redFraction()
            log("Viereck: Rot ${"%.3f".format(quadRed)}, Ecke ${masks().single().points[2]}")
            assertTrue("größere Fläche nach dem Ziehen", quadRed > rectRed + 0.02f)
            TestMedia.screenshot("92_maske_viereck")

            // 2. Kreis anlegen und am rechten Seitengriff zur Ellipse ziehen
            tag("mask_add_circle")
            waitStored("Kreis angelegt") { masks(it).size == 2 && masks(it)[1].shape == MaskShape.CIRCLE }
            val circle = masks()[1]
            // Seitengriff liegt 18 dp außerhalb des Felds (der Kontrollpunkt auf der Kante bleibt frei)
            val edge = overlayPoint(circle, 0.5f, 0f) + Offset(18f * context.resources.displayMetrics.density, 0f)
            drag(edge, edge + Offset(b.width * 0.15f, 0f))
            waitStored("Ellipse") { masks(it)[1].let { m -> m.shape == MaskShape.ELLIPSE && m.width > m.height * 1.3f } }
            assertEquals(circle.height, masks()[1].height, 1e-4f)
            TestMedia.screenshot("93_maske_ellipse")

            // 3. Freihand: malen, zweiter Bereich, radieren, letzten Strich zurück
            tag("mask_add_freehand")
            waitStored("Freihand angelegt") { masks(it).size == 3 && masks(it)[2].shape == MaskShape.FREEHAND }
            compose.waitFor(hasTestTag("mask_stroke_info"))
            drag(Offset(b.width * 0.15f, b.height * 0.85f), Offset(b.width * 0.85f, b.height * 0.85f), steps = 20)
            drag(Offset(b.width * 0.1f, b.height * 0.1f), Offset(b.width * 0.1f, b.height * 0.5f), steps = 10)
            waitStored("Zwei Pinselstriche") { masks(it)[2].strokes.size == 2 && masks(it)[2].strokes.none { s -> s.erase } }
            tag("mask_tool_eraser")
            drag(Offset(b.width * 0.5f, b.height * 0.75f), Offset(b.width * 0.5f, b.height * 0.95f), steps = 8)
            waitStored("Radiert") { masks(it)[2].strokes.size == 3 && masks(it)[2].strokes.last().erase }
            val fh = masks()[2]
            // Radierte Stelle liegt wirklich in der Mitte des ersten Strichs
            assertTrue(MaskGeometry.inside(fh, -0.5f, 0.35f) && !MaskGeometry.inside(fh, 0f, 0.35f))
            TestMedia.screenshot("94_maske_freihand")
            tag("mask_stroke_undo")
            waitStored("Strich zurück") { masks(it)[2].strokes.size == 2 }
            tag("mask_tool_brush")
            tag("mask_stroke_clear")
            waitStored("Maskierung gelöscht") { masks(it)[2].strokes.isEmpty() }
            drag(Offset(b.width * 0.2f, b.height * 0.2f), Offset(b.width * 0.4f, b.height * 0.25f), steps = 8)
            waitStored("neu gezeichnet") { masks(it)[2].strokes.size == 1 }

            // 4. Weiche Kante und Härte am Rechteck
            tag("mask_chip_${rect.id}")
            tag("mask_tab_edge")
            setProgress("Maske weiche Kante", 30f)
            setProgress("Maske Kantenhärte", 70f)
            waitStored("Kante") { masks(it)[0].let { m -> abs(m.feather - 0.15f) < 0.01f && abs(m.hardness - 0.7f) < 0.01f } }
            TestMedia.screenshot("95_maske_kante")

            // 5. Animation: Positions-Keyframe bei 1 s, bei 4 s Maske verschieben → zweiter Keyframe
            tag("mask_tab_shape")
            tag("mask_kf_pos")
            waitStored("Keyframe 1") { it.findClip("rot")!!.keys(AnimTarget.mask(AnimProperty.MASK_POSITION, rect.id)).size == 1 }
            seek(4.0)
            val m4 = stored().findClip("rot")!!.let { c -> c.maskAt(c.look.masks[0], 4_000_000) }
            val body = overlayPoint(m4, -0.25f, -0.25f)
            drag(body, body + Offset(-b.width * 0.15f, 0f))
            waitStored("Keyframe 2") { it.findClip("rot")!!.keys(AnimTarget.mask(AnimProperty.MASK_POSITION, rect.id)).size == 2 }
            val clip = stored().findClip("rot")!!
            val at1 = clip.maskAt(clip.look.masks[0], 1_000_000).centerX
            val at4 = clip.maskAt(clip.look.masks[0], 4_000_000).centerX
            val mid = clip.maskAt(clip.look.masks[0], 2_500_000).centerX
            log("Animation: Mitte x bei 1 s $at1, 2,5 s $mid, 4 s $at4")
            assertTrue(at4 < at1 - 0.2f && abs(mid - (at1 + at4) / 2f) < 0.01f)

            // 6. Duplizieren und löschen
            tag("mask_chip_${circle.id}")
            tag("mask_duplicate")
            waitStored("dupliziert") { masks(it).size == 4 }
            tag("mask_delete")
            waitStored("gelöscht") { masks(it).size == 3 }

            // Querformat: Bedienfeld und Vorschau-Bearbeitung bleiben erreichbar
            scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
            // Die Meldung „… gelöscht“ liegt oben über der Vorschau, bis sie verschwindet
            Thread.sleep(4_500)
            compose.waitForIdle()
            compose.waitFor(hasTestTag("mask_panel"))
            compose.waitFor(hasTestTag("mask_overlay"))
            tag("mask_chip_${rect.id}")
            val lb = compose.bounds("mask_overlay")
            val before = masks()[0]
            val cNow = stored().findClip("rot")!!.let { c -> c.maskAt(c.look.masks[0], 4_000_000) }
            val p = Offset(lb.width / 2f + MaskGeometry.toLayer(cNow, -0.3f, 0.3f)[0] * lb.height, lb.height / 2f + MaskGeometry.toLayer(cNow, -0.3f, 0.3f)[1] * lb.height)
            drag(p, p + Offset(0f, -lb.height * 0.1f))
            waitStored("Querformat: verschoben") { m -> m.findClip("rot")!!.keys(AnimTarget.mask(AnimProperty.MASK_POSITION, rect.id)).any { k -> abs(k.valueY - before.centerY) > 0.05f } }
            TestMedia.screenshot("96_maske_querformat")
            scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
            Thread.sleep(1_200)
            savedMasks = masks()
        }
        // 7. App zu, Projekt neu öffnen: alle Masken wieder da
        val beforeReopen = stored()
        ActivityScenario.launch(MainActivity::class.java).use {
            open()
            selectClip()
            seek(1.0)
            compose.onAllNodes(hasText("Maske") and hasClickAction()).onFirst().performClick()
            compose.waitFor(hasTestTag("mask_panel"))
            for (m in savedMasks) compose.waitFor(hasTestTag("mask_chip_${m.id}"))
            assertEquals(beforeReopen, stored())
            log("Nach dem Öffnen: ${savedMasks.map { "${it.name} ${it.displayShape.label}" }}")
            TestMedia.screenshot("97_maske_wieder_geoeffnet")
        }
    }
}
