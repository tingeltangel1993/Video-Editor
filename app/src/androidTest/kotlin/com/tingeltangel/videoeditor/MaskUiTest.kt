package com.tingeltangel.videoeditor

import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.util.Log
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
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
import com.tingeltangel.videoeditor.core.model.MaskDraft
import com.tingeltangel.videoeditor.core.model.MaskDrafts
import com.tingeltangel.videoeditor.core.model.MaskGeometry
import com.tingeltangel.videoeditor.core.model.MaskShape
import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.core.model.ProjectSettings
import com.tingeltangel.videoeditor.core.model.Timeline
import com.tingeltangel.videoeditor.core.model.TimelineOps
import com.tingeltangel.videoeditor.core.model.keys
import com.tingeltangel.videoeditor.core.model.maskAt
import com.tingeltangel.videoeditor.engine.api.ProbeResult
import com.tingeltangel.videoeditor.feature.editor.MaskEditKey
import com.tingeltangel.videoeditor.feature.editor.MaskEditState
import com.tingeltangel.videoeditor.feature.editor.timeline.TimelineMappingKey
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs

/**
 * Masken per Touch in der echten App („Maske erstellen“ mit Vorschau und Häkchen).
 *
 * 1. Bearbeiten: Rechteck anlegen und an einer Ecke zum Viereck ziehen, Kreis über den Seitengriff
 *    zur Ellipse ziehen, Freihand malen und radieren (Strich zurück), weiche Kante und Härte,
 *    Positions-Keyframes (Maske wandert), duplizieren/löschen, Querformat – alles nur im Entwurf,
 *    dabei bleibt das Originalbild vollständig sichtbar; Häkchen übernimmt, App schließen und neu
 *    öffnen.
 * 2. Vorschau und Bestätigen: Vorschau-Knopf zeigt das Ergebnis (Spur darunter bzw. Schachbrett),
 *    erneutes Antippen führt zurück, beliebig oft ohne Verlust; dynamische Maske über mehrere Bilder;
 *    Verlassen ohne Bestätigung fragt nach und wendet nichts an; eine bestätigte Maske bleibt, bis
 *    eine neue Bearbeitung bestätigt wird; Abbrechen löscht sie nicht.
 *
 * Das Vorschaubild wird per Bildschirmfoto geprüft.
 */
@RunWith(AndroidJUnit4::class)
class MaskUiTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val container get() = (TestMedia.targetContext.applicationContext as VideoEditorApplication).container
    private val context = TestMedia.targetContext
    private lateinit var projectId: String
    private var name = "E2E Maske"

    private fun log(line: String) = Log.i("DeviceTest", "Masken-UI: $line")

    private fun image(file: String, color: Int): MediaAsset {
        val bitmap = Bitmap.createBitmap(IntArray(640 * 360) { color }, 640, 360, Bitmap.Config.ARGB_8888)
        val f = File(File(context.cacheDir, "test-media").apply { mkdirs() }, file)
        f.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return runBlocking { (container.mediaServices.probe.probe(Uri.fromFile(f).toString()) as? ProbeResult.Success)?.asset } ?: throw AssertionError(file)
    }

    /** Rot (Clip „rot“, 6 s) auf [redTrack]; optional Blau (Clip „blau“, 0–3 s) auf V1 darunter. */
    private fun seed(projectName: String, redTrack: String = "V1", blueBelow: Boolean = false) = runBlocking {
        name = projectName
        val red = image("MRot.png", Color.RED)
        var t = TimelineOps.updateTrack(Timeline.default(), redTrack) { it.copy(clips = listOf(Clip("rot", red.id, "Rot", red.type, 0, 6_000_000))) }
        val pool = mutableListOf(red)
        if (blueBelow) {
            val blue = image("MBlau.png", Color.BLUE)
            t = TimelineOps.updateTrack(t, "V1") { it.copy(clips = listOf(Clip("blau", blue.id, "Blau", blue.type, 0, 3_000_000))) }
            pool += blue
        }
        val repository = container.projectRepository
        val project = repository.createProject(name, ProjectSettings())
        repository.saveProject(project.copy(timeline = t, mediaPool = pool).revised())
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

    // region Entwurf (offene Maskenbearbeitung, über die Semantik des Bedienfelds gelesen)

    private fun edit(): MaskEditState? =
        compose.onAllNodes(hasTestTag("mask_edit_bar"), useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()?.config?.getOrNull(MaskEditKey)

    private fun draft(): MaskDraft = edit()?.draft ?: throw AssertionError("Keine Maskenbearbeitung offen")
    private fun draftMasks(): List<ClipMask> = draft().masks

    /** Clip „rot“ so, wie er mit dem Entwurf aussähe (für Keyframes und Auswertung). */
    private fun draftClip(): Clip = MaskDrafts.applyTo(stored().findClip("rot")!!, draft())

    private fun waitDraft(what: String, condition: (MaskDraft) -> Boolean) {
        try {
            compose.waitUntil(8_000) { edit()?.draft?.let(condition) == true }
        } catch (e: Throwable) {
            throw AssertionError("$what – Entwurf: ${edit()?.draft}", e)
        }
    }

    // endregion

    private fun ComposeTestRule.exists(matcher: SemanticsMatcher) = onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun ComposeTestRule.waitFor(matcher: SemanticsMatcher, timeoutMs: Long = 10_000) = waitUntil(timeoutMs) { exists(matcher) }
    private fun ComposeTestRule.waitGone(matcher: SemanticsMatcher, timeoutMs: Long = 10_000) = waitUntil(timeoutMs) { !exists(matcher) }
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

    private fun selectClip(trackId: String = "V1", seconds: Double = 2.0) {
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithTag("timeline_tracks").performTouchInput { click(lanePoint(trackId, seconds)) }
        compose.waitFor(hasText("1 Clip"))
    }

    private fun seek(seconds: Double) {
        val (scrollX, pps) = compose.onNodeWithTag("timeline_tracks").fetchSemanticsNode().config[TimelineMappingKey]
        compose.onNodeWithTag("timeline_ruler").performTouchInput { click(Offset(((seconds + 0.016) * pps - scrollX).toFloat(), height / 2f)) }
        compose.waitForIdle()
        Thread.sleep(500)
    }

    private fun openMaskPanel() {
        compose.onAllNodes(hasText("Maske") and hasClickAction()).onFirst().performClick()
        compose.waitFor(hasTestTag("mask_panel"))
        compose.waitUntil(5_000) { edit() != null }
    }

    /** Werkzeug „Maske“ in der Leiste erneut antippen (schließt das Bedienfeld bzw. fragt nach). */
    private fun tapMaskTool() {
        compose.onAllNodes(hasText("Maske") and hasClickAction()).onFirst().performClick()
        compose.waitForIdle()
    }

    private fun preview(on: Boolean) {
        if (edit()?.preview != on) tag("mask_preview")
        // Ohne erneutes Antippen: ein verlorener Tipp soll auffallen. Auf dem Emulator (Software-Grafik)
        // kann das Umschalten samt neuer Bildberechnung länger als 3 s dauern (Lauf 169).
        runCatching { compose.waitUntil(8_000) { edit()?.preview == on } }.onFailure {
            log("Vorschau nicht umgeschaltet: gewünscht $on, Zustand ${edit()?.let { e -> "preview=${e.preview}, dirty=${e.dirty}" }}")
            TestMedia.screenshot("maske_umschalten_fehler")
            throw it
        }
        val state = compose.onNodeWithTag("mask_preview", useUnmergedTree = true).fetchSemanticsNode().config[SemanticsProperties.StateDescription]
        assertEquals(if (on) "Vorschau an" else "Vorschau aus", state)
        compose.waitUntil(8_000) {
            compose.onAllNodes(hasTestTag("mask_mode_badge"), useUnmergedTree = true).fetchSemanticsNodes()
                .any { it.config.getOrNull(SemanticsProperties.StateDescription) == if (on) "Vorschau" else "Bearbeiten" }
        }
        Thread.sleep(400)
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

    /**
     * Anteile im Vorschaubild (echtes Bildschirmfoto, Raster): Rot, abgedunkeltes Rot (Überlagerung
     * der Maskenbearbeitung), Blau (Spur darunter), Grau (Schachbrett) und x-Schwerpunkt des Rots.
     * [original] = Anteil der Pixel mit rotem Farbton (hell oder abgedunkelt – das Originalbild ist zu
     * sehen) unter allen Pixeln, die nicht zum Umriss/zu den Griffen gehören ([deco]: Akzentblau und
     * Weiß). Der Umriss ist gewollt (Kontur über dem Bild); gemessen wird, ob das Bild darunter überall
     * zu sehen ist. [blueHue] = blauer Farbton, auch unter den halbtransparenten Bildbeschriftungen.
     */
    private data class Shot(
        val red: Float, val dimRed: Float, val blue: Float, val gray: Float, val redCenterX: Float,
        val original: Float, val blueHue: Float, val deco: Float, val other: String,
    )

    private fun shot(label: String? = null): Shot {
        // Gemessen wird das Bild – erst, wenn keine Meldung mehr darüber liegt (Lauf 168, 170)
        waitMessagesGone()
        Thread.sleep(700)
        val b = compose.bounds("video_surface")
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        var red = 0
        var dim = 0
        var blue = 0
        var gray = 0
        var hue = 0
        var blueHue = 0
        var deco = 0
        var all = 0
        var sumX = 0.0
        val others = HashMap<Int, Int>()
        var y = b.top + 2
        while (y < b.bottom - 2) {
            var x = b.left + 2
            while (x < b.right - 2) {
                val p = bitmap.getPixel(x.toInt(), y.toInt())
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val bl = p and 0xFF
                when {
                    r > 25 && r > 2 * g + 10 && r > 2 * bl + 10 -> hue++
                    bl > 25 && bl > 2 * r + 10 && bl > 2 * g + 10 -> blueHue++
                    (bl > r + 40 && g > 70) || minOf(r, g, bl) > 170 -> deco++
                }
                when {
                    r > 150 && g < 90 && bl < 90 -> { red++; sumX += (x - b.left) / b.width }
                    r in 60..150 && g < 50 && bl < 50 -> dim++
                    bl > 150 && r < 90 && g < 90 -> blue++
                    abs(r - g) < 14 && abs(g - bl) < 14 && r in 90..175 -> gray++
                    else -> (((r shr 5) shl 6) or ((g shr 5) shl 3) or (bl shr 5)).let { k -> others[k] = (others[k] ?: 0) + 1 }
                }
                all++
                x += 6
            }
            y += 6
        }
        bitmap.recycle()
        val n = all.toFloat()
        // Häufigste übrige Farben (je Kanal in Achteln) – zeigt, was das Bild sonst bedeckt
        val other = others.entries.sortedByDescending { it.value }.take(4).joinToString { (k, c) ->
            "(${(k shr 6) * 32},${((k shr 3) and 7) * 32},${(k and 7) * 32})=${"%.3f".format(c / n)}"
        }
        val result = Shot(
            red / n, dim / n, blue / n, gray / n, if (red > 0) (sumX / red).toFloat() else Float.NaN,
            hue / (n - deco).coerceAtLeast(1f), blueHue / n, deco / n, other,
        )
        if (label != null) {
            log("$label: Rot ${"%.3f".format(result.red)}, abgedunkelt ${"%.3f".format(result.dimRed)}, Original ${"%.3f".format(result.original)} (Umriss/Griffe ${"%.3f".format(result.deco)}), Blau ${"%.3f".format(result.blue)} (Farbton ${"%.3f".format(result.blueHue)}), Grau ${"%.3f".format(result.gray)}; sonst $other")
            TestMedia.screenshot("maske_$label".replace(' ', '_'))
        }
        return result
    }

    private fun redFraction(): Float = shot().red

    /** Meldungen der Maskenbearbeitung liegen über der Vorschau, bis sie ablaufen – vor Messungen abwarten. */
    private fun waitMessagesGone() {
        compose.waitUntil(15_000) { MESSAGES.none { compose.exists(hasText(it, substring = true)) } }
        Thread.sleep(500)
    }

    private companion object {
        /**
         * Erlaubte Abweichung des sichtbaren Originalbilds gegenüber dem Ausgangsbild, Umriss und
         * Griffe (Akzentblau, Weiß) herausgerechnet. [OPEN_TOLERANCE] ohne Maske (nur das Kennzeichen
         * „Bearbeiten“; Lauf 168: 0,970 von 0,981). [EDIT_TOLERANCE] mit gezeichneter Maske: dazu
         * Kantenglättung von Umriss und Griffen (≈ 2 %) und Beschriftung (≈ 1 %) – Lauf 168: 0,951–0,953
         * von 0,982. Verdeckte, schwarze oder fremde Bildteile lägen weit darüber.
         */
        const val OPEN_TOLERANCE = 0.03f
        /** Feste Teile der Meldungen der Maskenbearbeitung (sie liegen oben über der Vorschau). */
        val MESSAGES = listOf("Maske übernommen", "verworfen", "Keine Änderungen", "gelöscht")
        const val EDIT_TOLERANCE = 0.05f
    }

    @Test
    fun masksByTouchInPreviewPanelAndAfterReopening() {
        seed("E2E Maske")
        var savedMasks: List<ClipMask>
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            open()
            selectClip()
            seek(1.0)
            // Ausgangswert: ganzer Clip ohne Maske (Ebenen-Info und Auflösung liegen über dem Bild)
            val full = shot("normal ohne Maske").original
            openMaskPanel()

            // 1. Rechteck anlegen und an der Ecke unten rechts zum unregelmäßigen Viereck ziehen
            tag("mask_add_rectangle")
            waitDraft("Rechteck angelegt") { it.masks.singleOrNull()?.shape == MaskShape.RECTANGLE }
            val rect = draftMasks().single()
            assertTrue("Projekt noch ohne Maske", masks().isEmpty())
            val editing = shot("Bearbeiten Rechteck")
            assertTrue("Originalbild vollständig sichtbar (${editing.original} von $full)", editing.original > full - EDIT_TOLERANCE)
            assertTrue("außerhalb abgedunkelt", editing.dimRed > 0.35f)
            preview(on = true)
            val rectRed = shot("Vorschau Rechteck").red
            log("Rot ohne Maske ${"%.3f".format(full)}, Rechteck (Vorschau) ${"%.3f".format(rectRed)}")
            assertTrue("Rechteck maskiert (0,6 × 0,6 der Fläche)", abs(rectRed - 0.36f) < 0.06f && full > 0.9f)
            preview(on = false)
            val corner = overlayPoint(rect, 0.5f, 0.5f)
            val b = compose.bounds("mask_overlay")
            drag(corner, corner + Offset(b.width * 0.12f, b.height * 0.15f))
            waitDraft("Ecke verschoben") { d -> d.masks.single().points.let { p -> p[2].x > 0.6f && p[2].y > 0.6f && p[0].x == -0.5f && p[0].y == -0.5f && p[1].x == 0.5f } }
            shot("Bearbeiten Viereck").let { assertTrue("Originalbild auch beim Anpassen vollständig (${it.original})", it.original > full - EDIT_TOLERANCE) }
            preview(on = true)
            val quadRed = redFraction()
            log("Viereck: Rot ${"%.3f".format(quadRed)}, Ecke ${draftMasks().single().points[2]}")
            assertTrue("größere Fläche nach dem Ziehen", quadRed > rectRed + 0.02f)
            TestMedia.screenshot("92_maske_viereck_vorschau")
            preview(on = false)
            TestMedia.screenshot("92_maske_viereck_bearbeiten")

            // 2. Kreis anlegen und am rechten Seitengriff zur Ellipse ziehen
            tag("mask_add_circle")
            waitDraft("Kreis angelegt") { it.masks.size == 2 && it.masks[1].shape == MaskShape.CIRCLE }
            val circle = draftMasks()[1]
            // Seitengriff liegt 18 dp außerhalb des Felds (der Kontrollpunkt auf der Kante bleibt frei)
            val edge = overlayPoint(circle, 0.5f, 0f) + Offset(18f * context.resources.displayMetrics.density, 0f)
            drag(edge, edge + Offset(b.width * 0.15f, 0f))
            waitDraft("Ellipse") { it.masks[1].let { m -> m.shape == MaskShape.ELLIPSE && m.width > m.height * 1.3f } }
            assertEquals(circle.height, draftMasks()[1].height, 1e-4f)
            TestMedia.screenshot("93_maske_ellipse")

            // 3. Freihand: malen, zweiter Bereich, radieren, letzten Strich zurück
            tag("mask_add_freehand")
            waitDraft("Freihand angelegt") { it.masks.size == 3 && it.masks[2].shape == MaskShape.FREEHAND }
            compose.waitFor(hasTestTag("mask_stroke_info"))
            drag(Offset(b.width * 0.15f, b.height * 0.85f), Offset(b.width * 0.85f, b.height * 0.85f), steps = 20)
            drag(Offset(b.width * 0.1f, b.height * 0.1f), Offset(b.width * 0.1f, b.height * 0.5f), steps = 10)
            waitDraft("Zwei Pinselstriche") { it.masks[2].strokes.size == 2 && it.masks[2].strokes.none { s -> s.erase } }
            tag("mask_tool_eraser")
            drag(Offset(b.width * 0.5f, b.height * 0.75f), Offset(b.width * 0.5f, b.height * 0.95f), steps = 8)
            waitDraft("Radiert") { it.masks[2].strokes.size == 3 && it.masks[2].strokes.last().erase }
            val fh = draftMasks()[2]
            // Radierte Stelle liegt wirklich in der Mitte des ersten Strichs
            assertTrue(MaskGeometry.inside(fh, -0.5f, 0.35f) && !MaskGeometry.inside(fh, 0f, 0.35f))
            TestMedia.screenshot("94_maske_freihand")
            tag("mask_stroke_undo")
            waitDraft("Strich zurück") { it.masks[2].strokes.size == 2 }
            tag("mask_tool_brush")
            tag("mask_stroke_clear")
            waitDraft("Maskierung gelöscht") { it.masks[2].strokes.isEmpty() }
            drag(Offset(b.width * 0.2f, b.height * 0.2f), Offset(b.width * 0.4f, b.height * 0.25f), steps = 8)
            waitDraft("neu gezeichnet") { it.masks[2].strokes.size == 1 }

            // 4. Weiche Kante und Härte am Rechteck
            tag("mask_chip_${rect.id}")
            tag("mask_tab_edge")
            setProgress("Maske weiche Kante", 30f)
            setProgress("Maske Kantenhärte", 70f)
            waitDraft("Kante") { it.masks[0].let { m -> abs(m.feather - 0.15f) < 0.01f && abs(m.hardness - 0.7f) < 0.01f } }
            TestMedia.screenshot("95_maske_kante")

            // 5. Animation: Positions-Keyframe bei 1 s, bei 4 s Maske verschieben → zweiter Keyframe
            val pos = AnimTarget.mask(AnimProperty.MASK_POSITION, rect.id)
            tag("mask_tab_shape")
            tag("mask_kf_pos")
            waitDraft("Keyframe 1") { it.keyframes[pos.key]?.size == 1 }
            seek(4.0)
            val m4 = draftClip().let { c -> c.maskAt(c.look.masks[0], 4_000_000) }
            val body = overlayPoint(m4, -0.25f, -0.25f)
            drag(body, body + Offset(-b.width * 0.15f, 0f))
            waitDraft("Keyframe 2") { it.keyframes[pos.key]?.size == 2 }
            val clip = draftClip()
            val at1 = clip.maskAt(clip.look.masks[0], 1_000_000).centerX
            val at4 = clip.maskAt(clip.look.masks[0], 4_000_000).centerX
            val mid = clip.maskAt(clip.look.masks[0], 2_500_000).centerX
            log("Animation: Mitte x bei 1 s $at1, 2,5 s $mid, 4 s $at4")
            assertTrue(at4 < at1 - 0.2f && abs(mid - (at1 + at4) / 2f) < 0.01f)

            // 6. Duplizieren und löschen
            tag("mask_chip_${circle.id}")
            tag("mask_duplicate")
            waitDraft("dupliziert") { it.masks.size == 4 }
            tag("mask_delete")
            waitDraft("gelöscht") { it.masks.size == 3 }

            // Querformat: Bedienfeld, Vorschau-Bearbeitung und Entwurf bleiben erhalten
            scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
            // Die Meldung „… gelöscht“ liegt oben über der Vorschau, bis sie verschwindet
            Thread.sleep(4_500)
            compose.waitForIdle()
            compose.waitFor(hasTestTag("mask_panel"))
            compose.waitFor(hasTestTag("mask_overlay"))
            assertEquals(3, draftMasks().size)
            tag("mask_chip_${rect.id}")
            val lb = compose.bounds("mask_overlay")
            val before = draftMasks()[0]
            val cNow = draftClip().let { c -> c.maskAt(c.look.masks[0], 4_000_000) }
            val p = Offset(lb.width / 2f + MaskGeometry.toLayer(cNow, -0.3f, 0.3f)[0] * lb.height, lb.height / 2f + MaskGeometry.toLayer(cNow, -0.3f, 0.3f)[1] * lb.height)
            drag(p, p + Offset(0f, -lb.height * 0.1f))
            waitDraft("Querformat: verschoben") { d -> d.keyframes[pos.key].orEmpty().any { k -> abs(k.valueY - before.centerY) > 0.05f } }
            TestMedia.screenshot("96_maske_querformat")
            scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
            Thread.sleep(1_200)
            compose.waitFor(hasTestTag("mask_edit_bar"))

            // 7. Bis hierher nichts im Projekt – erst das Häkchen übernimmt alles
            assertTrue("vor dem Bestätigen keine Maske gespeichert", masks().isEmpty())
            val confirmed = draft()
            tag("mask_confirm")
            waitStored("übernommen") { t -> t.findClip("rot")!!.let { c -> c.look.masks == confirmed.masks && MaskDrafts.capture(c).keyframes == confirmed.keyframes } }
            compose.waitGone(hasTestTag("mask_panel"))
            savedMasks = masks()
        }
        // 8. App zu, Projekt neu öffnen: alle Masken wieder da, die Bearbeitung beginnt mit ihnen
        val beforeReopen = stored()
        ActivityScenario.launch(MainActivity::class.java).use {
            open()
            selectClip()
            seek(1.0)
            openMaskPanel()
            for (m in savedMasks) compose.waitFor(hasTestTag("mask_chip_${m.id}"))
            assertEquals(savedMasks, draftMasks())
            assertFalse(edit()!!.dirty)
            assertEquals(beforeReopen, stored())
            log("Nach dem Öffnen: ${savedMasks.map { "${it.name} ${it.displayShape.label}" }}")
            TestMedia.screenshot("97_maske_wieder_geoeffnet")
        }
    }

    @Test
    fun previewToggleConfirmAndLeavingWithoutConfirmation() {
        // Rot auf V2 über Blau auf V1 (nur 0–3 s): bei 1 s scheint Blau durch, bei 4 s das Schachbrett
        seed("E2E Maskenvorschau", redTrack = "V2", blueBelow = true)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            open()
            selectClip("V2", 2.0)
            seek(1.0)
            val baseline = shot("normal Rot über Blau")
            val full = baseline.original

            // Test 1: Maskenbearbeitung öffnen → vollständiges Originalbild, Modus „Bearbeiten“
            openMaskPanel()
            assertFalse(edit()!!.preview)
            preview(on = false)
            val opened = shot("geoeffnet")
            assertTrue("Originalbild vollständig (${opened.original} von $full)", opened.original > full - OPEN_TOLERANCE)

            // Test 2: Maske zeichnen → Originalbild bleibt vollständig sichtbar, Projekt unverändert
            tag("mask_add_rectangle")
            waitDraft("Rechteck") { it.masks.size == 1 }
            val rect = draftMasks().single()
            val b = compose.bounds("mask_overlay")
            val corner = overlayPoint(rect, 0.5f, 0.5f)
            drag(corner, corner + Offset(b.width * 0.05f, b.height * 0.05f))
            waitDraft("angepasst") { it.masks.single().points[2].x > 0.55f }
            val drawn = shot("gezeichnet")
            assertTrue("Originalbild bleibt vollständig (${drawn.original} von $full)", drawn.original > full - EDIT_TOLERANCE)
            assertTrue("Spur darunter nicht sichtbar beim Bearbeiten", drawn.blue < 0.05f)
            assertTrue("Projekt noch ohne Maske", masks().isEmpty())
            TestMedia.screenshot("98_maske_bearbeiten_original")

            // Test 3: Vorschau → nur der maskierte Bereich, außen die Spur darunter
            preview(on = true)
            val shown = shot("Vorschau Rot ueber Blau")
            assertTrue("nur maskierter Bereich sichtbar", shown.red in 0.3f..0.5f && shown.dimRed < 0.02f)
            assertTrue("Spur darunter scheint durch (${shown.blueHue})", shown.blueHue > 0.45f && shown.red + shown.blueHue > 0.9f)
            TestMedia.screenshot("98_maske_vorschau")

            // Test 4: Vorschau erneut antippen → zurück zur Bearbeitung
            preview(on = false)
            assertTrue("wieder Originalbild", shot("zurueck").let { it.original > full - EDIT_TOLERANCE && it.blue < 0.05f })

            // Test 5: mehrfach umschalten – der Entwurf bleibt
            val kept = draft()
            repeat(4) { i -> preview(on = i % 2 == 0) }
            assertFalse(edit()!!.preview)
            assertEquals(kept, draft())
            assertTrue(masks().isEmpty())

            // Test 9: dynamische Maske – Keyframe bei 1 s, bei 4 s nach links verschoben
            val pos = AnimTarget.mask(AnimProperty.MASK_POSITION, rect.id)
            tag("mask_kf_pos")
            waitDraft("Keyframe 1") { it.keyframes[pos.key]?.size == 1 }
            seek(4.0)
            val m4 = draftClip().let { c -> c.maskAt(c.look.masks[0], 4_000_000) }
            val body = overlayPoint(m4, -0.2f, -0.2f)
            drag(body, body + Offset(-b.width * 0.2f, 0f))
            waitDraft("Keyframe 2") { it.keyframes[pos.key]?.size == 2 }
            preview(on = true)
            val late = shot("dynamisch 4s")
            seek(1.0)
            val early = shot("dynamisch 1s")
            seek(2.5)
            val middle = shot("dynamisch 2_5s")
            log("Dynamisch: Schwerpunkt x 1 s ${early.redCenterX}, 2,5 s ${middle.redCenterX}, 4 s ${late.redCenterX}; Schachbrett bei 4 s ${"%.3f".format(late.gray)}, Blau ${"%.3f".format(late.blue)}")
            assertTrue("Maske wandert mit", early.redCenterX > middle.redCenterX + 0.03f && middle.redCenterX > late.redCenterX + 0.03f)
            assertTrue("ohne Spur darunter: Schachbrett", late.gray > 0.3f && late.blue < 0.02f)
            TestMedia.screenshot("98_maske_vorschau_dynamisch")
            preview(on = false)

            // Test 7: Verlassen ohne Bestätigung – anderer Clip: Rückfrage, weiter bearbeiten
            compose.onNodeWithTag("timeline_tracks").performTouchInput { click(lanePoint("V1", 1.0)) }
            compose.waitFor(hasTestTag("mask_leave_dialog"))
            TestMedia.screenshot("99_maske_rueckfrage")
            tag("mask_leave_continue")
            compose.waitGone(hasTestTag("mask_leave_dialog"))
            compose.waitFor(hasTestTag("mask_panel"))
            assertEquals(2, draft().keyframes[pos.key]?.size)
            // Werkzeug schließen: Rückfrage, verwerfen → nichts angewendet
            tapMaskTool()
            compose.waitFor(hasTestTag("mask_leave_dialog"))
            tag("mask_leave_discard")
            compose.waitGone(hasTestTag("mask_panel"))
            waitMessagesGone()
            assertTrue("Entwurf nicht angewendet", masks().isEmpty() && stored().findClip("rot")!!.keyframes.isEmpty())
            assertTrue("Clip unverändert sichtbar", shot("verworfen normal").red > baseline.red - 0.03f)

            // Test 6: Häkchen → Maske übernommen, normale Vorschau und Projekt zeigen sie
            openMaskPanel()
            assertTrue(draftMasks().isEmpty())
            tag("mask_add_rectangle")
            waitDraft("neues Rechteck") { it.masks.size == 1 }
            tag("mask_confirm")
            waitStored("Häkchen übernimmt") { masks(it).size == 1 }
            compose.waitGone(hasTestTag("mask_panel"))
            val applied = masks().single()
            waitMessagesGone()
            val normal = shot("uebernommen normal")
            assertTrue("normale Vorschau mit Maske", normal.red in 0.3f..0.45f && normal.blueHue > 0.45f)

            // Test 8: vorhandene Maske bearbeiten – die alte bleibt bis zur Bestätigung aktiv
            openMaskPanel()
            assertEquals(listOf(applied), draftMasks())
            assertFalse(edit()!!.dirty)
            assertTrue("Bearbeiten zeigt wieder das ganze Original", shot("vorhandene Maske bearbeiten").let { it.original > full - EDIT_TOLERANCE && it.blue < 0.05f })
            tag("mask_delete")
            waitDraft("im Entwurf gelöscht") { it.masks.isEmpty() }
            assertEquals(listOf(applied), masks())
            preview(on = true)
            // Ganzer Clip sichtbar (roter Farbton – die Bildbeschriftungen dunkeln Teile nur ab; bei offenem
            // Bedienfeld ist die Vorschau kleiner, sie decken also mehr ab als im Ausgangsbild), nichts durchsichtig
            shot("Vorschau ohne Maske").let { v ->
                assertTrue("Vorschau ohne Maske: ganzer Clip (${v.original} von $full, Schachbrett ${v.gray})", v.original > full - OPEN_TOLERANCE && v.gray < 0.02f && v.blueHue < 0.02f)
            }
            // Abbrechen: bestätigte Maske bleibt
            tag("mask_cancel")
            compose.waitGone(hasTestTag("mask_panel"))
            assertEquals(listOf(applied), masks())
            waitMessagesGone()
            assertTrue("bestätigte Maske weiter aktiv", shot("abgebrochen normal").red in 0.3f..0.45f)

            // Zurück mit unbestätigter Änderung: Rückfrage, „Übernehmen“ wendet sie an
            openMaskPanel()
            tag("mask_delete")
            waitDraft("gelöscht") { it.masks.isEmpty() }
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            compose.waitFor(hasTestTag("mask_leave_dialog"))
            assertNotNull(edit())
            tag("mask_leave_apply")
            waitStored("über die Rückfrage übernommen") { masks(it).isEmpty() }
            compose.waitGone(hasTestTag("mask_panel"))
        }
    }
}
