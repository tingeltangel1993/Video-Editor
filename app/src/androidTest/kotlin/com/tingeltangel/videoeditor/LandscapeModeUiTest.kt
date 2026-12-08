package com.tingeltangel.videoeditor

import android.app.Activity
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.core.model.ProjectSettings
import com.tingeltangel.videoeditor.core.model.Resolution
import com.tingeltangel.videoeditor.core.model.Timeline
import com.tingeltangel.videoeditor.core.model.TimelineOps
import com.tingeltangel.videoeditor.engine.api.ProbeResult
import com.tingeltangel.videoeditor.feature.editor.timeline.TimelineMappingKey
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/**
 * Querformat-Schnittmodus in der echten App: automatischer Wechsel beim Drehen, Anordnung für
 * Hochkant- (9:16) und Querformat-Projekte (16:9), Einzelspur in beiden Ausrichtungen, manuelles
 * Vollbild aus dem Hochformat, Erhalt von Position, Auswahl, Zoom, Bedienfeld und Bearbeitungen –
 * und dasselbe auf einem kleinen Handy und einem Tablet (per `wm size`/`wm density`).
 */
@RunWith(AndroidJUnit4::class)
class LandscapeModeUiTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val container get() = (TestMedia.targetContext.applicationContext as VideoEditorApplication).container
    private val ids = HashMap<String, String>()

    private fun log(line: String) = Log.i("DeviceTest", "Quer: $line")

    private fun asset(source: String, name: String): MediaAsset = runBlocking {
        (container.mediaServices.probe.probe(TestMedia.copy(source, name).toString()) as ProbeResult.Success).asset
    }

    /** Zwei Projekte: „E2E Hochkant“ (1080 × 1920) und „E2E Quer“ (1920 × 1080), je Video mit Ton, Hochkant-Video und Musik. */
    /** Projektnamen je Test eindeutig (alle Gerätetests teilen sich die App-Daten). */
    private var suffix = ""
    private fun n(name: String) = "$name$suffix"

    private fun seed(tag: String) = runBlocking {
        suffix = " $tag"
        val strand = asset("clip.mp4", "QStrand.mp4")
        val hoch = asset("clip.mov", "QHochkant.mov")
        val musik = asset("song.mp3", "QMusik.mp3")
        for ((name, resolution) in listOf("E2E Hochkant" to Resolution(1080, 1920), "E2E Quer" to Resolution(1920, 1080))) {
            var counter = 0
            val id = { "q${counter++}" }
            var t = TimelineOps.appendAsset(Timeline.default(), strand, id)
            t = TimelineOps.appendAsset(t, hoch, id)
            t = TimelineOps.appendAsset(t, musik, id)
            val repository = container.projectRepository
            val project = repository.createProject(n(name), ProjectSettings(resolution = resolution))
            repository.saveProject(project.copy(timeline = t, mediaPool = listOf(strand, hoch, musik)).revised())
            ids[name] = project.id
        }
    }

    private fun stored(name: String): Timeline = runBlocking { container.projectRepository.getProject(ids.getValue(name)) }!!.timeline

    private fun open(scenario: ActivityScenario<MainActivity>, name: String) {
        // Startseite: zuletzt bearbeitete Projekte als (scrollbares) Raster
        compose.waitFor(hasScrollToNodeAction())
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(n(name)))
        compose.onNodeWithText(n(name)).performClick()
        compose.waitFor(hasTestTag("timeline_tracks"), 20_000)
        Thread.sleep(800)
    }

    private fun rotate(scenario: ActivityScenario<MainActivity>, orientation: Int) {
        scenario.onActivity { it.requestedOrientation = orientation }
        Thread.sleep(1_800)
        compose.waitForIdle()
    }

    private fun root(): Rect {
        val size = compose.onRoot().fetchSemanticsNode().size
        return Rect(0f, 0f, size.width.toFloat(), size.height.toFloat())
    }

    private fun systemBarsHidden(scenario: ActivityScenario<MainActivity>): Boolean {
        var hidden = false
        scenario.onActivity { activity: Activity ->
            val decor = activity.window.decorView
            hidden = if (Build.VERSION.SDK_INT >= 30) {
                decor.rootWindowInsets?.isVisible(WindowInsets.Type.statusBars()) == false
            } else {
                @Suppress("DEPRECATION")
                decor.systemUiVisibility and View.SYSTEM_UI_FLAG_FULLSCREEN != 0
            }
        }
        return hidden
    }

    /**
     * Prüft die Anordnung im Querformat: Schnittfläche links, Vorschau ganz rechts, Bild im
     * Projektformat vollständig sichtbar, Schnittfläche mit dem größten Teil der Breite.
     */
    private fun checkLandscape(label: String, ratio: Float, tall: Boolean) {
        compose.waitFor(hasTestTag(if (tall) "landscape_mode_tall" else "landscape_mode_stacked"))
        val screen = root()
        val edit = compose.bounds("landscape_edit_area")
        val column = compose.bounds("landscape_preview_column")
        val frame = compose.bounds("viewer_frame")
        val focus = !compose.exists(hasTestTag("timeline_tracks"))
        val tracks = compose.bounds(if (focus) "focus_track_area" else "timeline_tracks")
        val dp = compose.density.density
        log(
            "$label: Bildschirm ${(screen.width / dp).toInt()}×${(screen.height / dp).toInt()} dp, Schnittfläche ${(edit.width / dp).toInt()} dp " +
                "(${(edit.width * 100 / screen.width).toInt()} %), Vorschau-Spalte ${(column.width / dp).toInt()} dp, Bild ${(frame.width / dp).toInt()}×${(frame.height / dp).toInt()} dp, " +
                "Spurfläche ${(tracks.width / dp).toInt()}×${(tracks.height / dp).toInt()} dp",
        )
        assertTrue("$label: Schnittfläche links (${edit.left})", edit.left <= 2f + 48 * dp)
        assertTrue("$label: Vorschau ganz rechts (${column.right} von ${screen.width})", column.right >= screen.width - 2f - 48 * dp && column.left >= edit.right - 2f)
        assertTrue("$label: Schnittfläche ≥ 55 % (${edit.width})", edit.width >= screen.width * 0.55f)
        assertEquals("$label: Seitenverhältnis des Bildes", ratio, frame.width / frame.height, ratio * 0.03f)
        assertTrue("$label: Bild vollständig in der Spalte", frame.left >= column.left - 1f && frame.right <= column.right + 1f && frame.top >= column.top - 1f && frame.bottom <= column.bottom + 1f)
        if (tall) {
            assertTrue("$label: Hochkant-Vorschau über fast die volle Höhe (${frame.height} von ${screen.height})", frame.height >= screen.height * 0.85f)
        } else {
            assertTrue("$label: Querformat-Vorschau nicht zu breit (${column.width})", column.width <= screen.width * 0.46f)
            assertTrue("$label: Bild oben in der Spalte", frame.top - column.top <= 24 * dp)
        }
        // Übersicht: mehrere Spuren sichtbar; Einzelspur: eine große Spur (auch auf dem kleinen Handy)
        val minHeight = if (focus) 90 else 120
        // Mit geöffnetem Bedienfeld (Audio, Farbe …) teilt sich die Schnittfläche Bedienfeld und Timeline
        val minWidth = if (compose.exists(hasTestTag("landscape_inspector"))) 0.25f else 0.4f
        assertTrue("$label: Spurfläche groß genug (${tracks.width / dp}×${tracks.height / dp} dp)", tracks.height >= minHeight * dp && tracks.width >= screen.width * minWidth)
    }

    @Test
    fun rotationSwitchesLayoutsAndKeepsEverything() {
        seed("A")
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            open(scenario, "E2E Hochkant")

            // Ausgangszustand im Hochformat: Position 2 s, Clip auf V1 gewählt, Kategorie Audio, eigener Zoom
            seek(2.0)
            tapTrack("V1", 1.0)
            compose.waitFor(hasText("2 Clips"))
            compose.onNode(hasText("Audio") and hasClickAction()).performClick()
            val timecode = compose.text("playback_timecode")
            val zoom = compose.text("timeline_zoom")
            assertTrue("System-Leisten im Hochformat sichtbar", !systemBarsHidden(scenario))
            log("Hochformat: Position $timecode, Zoom $zoom")

            // Drehen → Querformat-Schnittmodus (Hochkant-Projekt: Vorschau über die volle Höhe rechts)
            rotate(scenario, ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE)
            checkLandscape("9:16 quer", 9f / 16f, tall = true)
            assertTrue("System-Leisten im Vollbild ausgeblendet", systemBarsHidden(scenario))
            assertEquals("Position bleibt", timecode, compose.text("playback_timecode"))
            assertEquals("Zoom bleibt", zoom, compose.text("timeline_zoom"))
            assertTrue("Auswahl bleibt", compose.exists(hasText("2 Clips")))
            assertTrue("Audio-Bedienfeld bleibt offen", compose.exists(hasTestTag("landscape_inspector")))
            TestMedia.screenshot("43_quer_hochkantprojekt_audio")
            assertPreviewVisible("9:16 quer")

            // Bedienfeld schließen (Kategorie erneut antippen) → Schnittwerkzeuge unter der Timeline; Teilen im Querformat
            compose.onNode(hasContentDescription("Audio") and hasClickAction()).performClick()
            compose.waitUntil(5_000) { !compose.exists(hasTestTag("landscape_inspector")) }
            val before = stored("E2E Hochkant").track("V1")!!.clips.size
            compose.onNode(hasText("Teilen") and hasClickAction()).performClick()
            compose.waitUntil(5_000) { stored("E2E Hochkant").track("V1")!!.clips.size == before + 1 }
            TestMedia.screenshot("44_quer_hochkantprojekt")
            assertPreviewVisible("9:16 quer nach Teilen")

            // Einzelspur im Querformat: Spur links, Vorschau rechts; zurück zur Übersicht
            compose.onNodeWithContentDescription("V1 vergrößern").performClick()
            compose.waitFor(hasTestTag("focus_pane"))
            checkLandscape("9:16 Einzelspur quer", 9f / 16f, tall = true)
            assertEquals("Position bleibt in der Einzelspur", timecode, compose.text("playback_timecode"))
            TestMedia.screenshot("45_quer_einzelspur")
            assertPreviewVisible("9:16 Einzelspur quer")

            // Zurück ins Hochformat: Einzelspur bleibt, Vorschau darüber, Spur groß; Leisten wieder sichtbar
            rotate(scenario, ActivityInfo.SCREEN_ORIENTATION_PORTRAIT)
            compose.waitFor(hasTestTag("focus_pane"))
            val screen = root()
            val viewer = compose.bounds("viewer_frame")
            val focus = compose.bounds("focus_pane")
            log("Einzelspur hoch: Vorschau unten ${viewer.bottom}, Spur ${focus.top}–${focus.bottom} von ${screen.height}")
            assertTrue("Vorschau oberhalb der Spur", viewer.bottom <= focus.top + 2f)
            assertTrue("Spur groß (${focus.height} von ${screen.height})", focus.height >= screen.height * 0.38f)
            assertTrue("System-Leisten wieder sichtbar", !systemBarsHidden(scenario))
            assertEquals("Position bleibt nach zwei Drehungen", timecode, compose.text("playback_timecode"))
            TestMedia.screenshot("46_hoch_einzelspur")
            assertPreviewVisible("Einzelspur hoch")
            compose.onNodeWithContentDescription("Übersicht anzeigen").performClick()
            compose.waitFor(hasTestTag("track_header_V1"))

            // Bearbeitung übersteht die Drehungen und lässt sich rückgängig machen
            assertEquals("geteilter Clip bleibt", before + 1, stored("E2E Hochkant").track("V1")!!.clips.size)
            compose.onNodeWithContentDescription("Rückgängig").performClick()
            compose.waitUntil(5_000) { stored("E2E Hochkant").track("V1")!!.clips.size == before }
            scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
        }
    }

    @Test
    fun landscapeProjectAndManualFullscreen() {
        seed("B")
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            open(scenario, "E2E Quer")
            seek(1.5)
            val timecode = compose.text("playback_timecode")

            // Manuell aus dem Hochformat: Querformat wird erzwungen
            compose.onNodeWithContentDescription("Vollbild-Schnittmodus").performClick()
            Thread.sleep(2_000)
            checkLandscape("16:9 manuell", 16f / 9f, tall = false)
            assertTrue("System-Leisten ausgeblendet", systemBarsHidden(scenario))
            assertEquals("Position bleibt", timecode, compose.text("playback_timecode"))
            Thread.sleep(1_500)
            TestMedia.screenshot("47_quer_querformatprojekt")
            assertPreviewVisible("16:9 quer")

            // Werkzeuge unter der Vorschau: Teilen, Wiedergabe in der Kopfzeile
            val before = stored("E2E Quer").track("V1")!!.clips.size
            tapTrack("V1", 1.0)
            compose.waitFor(hasText("2 Clips"))
            compose.onNode(hasText("Teilen") and hasClickAction()).performClick()
            compose.waitUntil(5_000) { stored("E2E Quer").track("V1")!!.clips.size == before + 1 }
            // Während der Wiedergabe wird Compose nie „idle“ – Pause daher als rohes Tippen auf dieselbe Stelle
            val play = compose.onNodeWithContentDescription("Wiedergabe").fetchSemanticsNode().boundsInWindow
            val origin = IntArray(2)
            scenario.onActivity { a -> a.window.decorView.getLocationOnScreen(origin) }
            compose.onNodeWithContentDescription("Wiedergabe").performClick()
            Thread.sleep(1_000)
            rawTap(Offset(play.center.x + origin[0], play.center.y + origin[1]))
            compose.waitFor(hasContentDescription("Wiedergabe"))
            assertTrue("Wiedergabe lief im Querformat", compose.text("playback_timecode") > timecode)

            // Vollbild beenden → zurück ins Hochformat mit allen Änderungen
            compose.onNodeWithContentDescription("Vollbild beenden").performClick()
            Thread.sleep(2_000)
            compose.waitFor(hasTestTag("track_header_V1"))
            val screen = root()
            assertTrue("wieder Hochformat (${screen.width}×${screen.height})", screen.height > screen.width)
            assertTrue("System-Leisten wieder sichtbar", !systemBarsHidden(scenario))
            assertEquals("geteilter Clip bleibt", before + 1, stored("E2E Quer").track("V1")!!.clips.size)
            assertTrue("normaler Editor", compose.exists(hasContentDescription("Vollbild-Schnittmodus")))
        }
    }

    @Test
    fun layoutsOnSmallPhoneAndTablet() {
        seed("C")
        val sizes = listOf(
            Triple("kleines Handy", "720x1280", 320), // 360 × 640 dp
            Triple("Tablet", "1600x2560", 320), // 800 × 1280 dp
        )
        try {
            for ((label, size, density) in sizes) {
                shell("wm size $size")
                shell("wm density $density")
                Thread.sleep(1_500)
                ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                    for ((name, ratio) in listOf("E2E Hochkant" to 9f / 16f, "E2E Quer" to 16f / 9f)) {
                        open(scenario, name)
                        rotate(scenario, ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE)
                        checkLandscape("$label $name", ratio, tall = ratio < 1f)
                        TestMedia.screenshot("48_${if (label == "Tablet") "tablet" else "klein"}_${if (ratio < 1f) "9x16" else "16x9"}")
                        // Einzelspur auch hier: Spur links, Vorschau rechts
                        compose.onNodeWithContentDescription("V1 vergrößern").performClick()
                        compose.waitFor(hasTestTag("focus_pane"))
                        checkLandscape("$label $name Einzelspur", ratio, tall = ratio < 1f)
                        compose.onNodeWithContentDescription("Übersicht anzeigen").performClick()
                        compose.waitFor(hasTestTag("timeline_tracks"))
                        rotate(scenario, ActivityInfo.SCREEN_ORIENTATION_PORTRAIT)
                        compose.waitFor(hasTestTag("track_header_V1"))
                        // Hochformat: Vorschau oben, Timeline darunter, keine Überlappung
                        val viewer = compose.bounds("viewer_frame")
                        val tracks = compose.bounds("timeline_tracks")
                        assertTrue("$label $name hoch: Vorschau über der Timeline", viewer.bottom <= tracks.top)
                        scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
                        compose.onNodeWithContentDescription("Zurück").performClick()
                        compose.waitFor(hasText(n(name)))
                    }
                }
            }
        } finally {
            shell("wm size reset")
            shell("wm density reset")
            Thread.sleep(1_500)
        }
    }

    // region Hilfen

    /** Mittlere Helligkeit (0–255) mitten im Vorschaubild laut Bildschirmfoto – schwarz wäre ≈ 0. */
    private fun previewBrightness(): Double {
        compose.waitForIdle()
        Thread.sleep(600)
        val frame = compose.onNodeWithTag("viewer_frame", useUnmergedTree = true).fetchSemanticsNode().boundsInWindow
        val shot = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot() ?: return -1.0
        val bitmap = shot.copy(Bitmap.Config.ARGB_8888, false)
        shot.recycle()
        var sum = 0.0
        var count = 0
        val y0 = (frame.top + frame.height * 0.45f).toInt()
        val y1 = (frame.top + frame.height * 0.55f).toInt()
        for (y in y0..y1 step 3) for (x in (frame.left + frame.width * 0.2f).toInt()..(frame.left + frame.width * 0.8f).toInt() step 3) {
            if (x !in 0 until bitmap.width || y !in 0 until bitmap.height) continue
            val c = bitmap.getPixel(x, y)
            sum += 0.299 * ((c shr 16) and 0xFF) + 0.587 * ((c shr 8) and 0xFF) + 0.114 * (c and 0xFF)
            count++
        }
        bitmap.recycle()
        return if (count == 0) -1.0 else sum / count
    }

    private fun assertPreviewVisible(label: String) {
        val brightness = previewBrightness()
        log("$label: Helligkeit im Vorschaubild ${"%.0f".format(brightness)}")
        assertTrue("$label: Vorschau zeigt ein Bild (Helligkeit $brightness)", brightness > 30.0)
    }

    private fun rawTap(at: Offset) {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val t = SystemClock.uptimeMillis()
        for ((action, time) in listOf(MotionEvent.ACTION_DOWN to t, MotionEvent.ACTION_UP to t + 60)) {
            val event = MotionEvent.obtain(t, time, action, at.x, at.y, 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN }
            automation.injectInputEvent(event, true)
            event.recycle()
        }
    }

    private fun shell(command: String) {
        val pfd: ParcelFileDescriptor = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        ParcelFileDescriptor.AutoCloseInputStream(pfd).use { it.readBytes() }
    }

    private fun seek(seconds: Double) {
        val (scrollX, pps) = compose.onNodeWithTag("timeline_tracks").fetchSemanticsNode().config[TimelineMappingKey]
        compose.onNodeWithTag("timeline_ruler").performTouchInput { click(Offset(((seconds + 0.02) * pps - scrollX).toFloat(), height / 2f)) }
        compose.waitForIdle()
    }

    private fun tapTrack(trackId: String, seconds: Double) {
        val tracks = compose.bounds("timeline_tracks")
        val lane = compose.bounds("track_header_$trackId")
        val (scrollX, pps) = compose.onNodeWithTag("timeline_tracks").fetchSemanticsNode().config[TimelineMappingKey]
        val x = (seconds * pps - scrollX).toFloat()
        val y = (maxOf(lane.top, tracks.top) + minOf(lane.bottom, tracks.bottom)) / 2f - tracks.top - 10f
        compose.onNodeWithTag("timeline_tracks").performTouchInput { click(Offset(x, y)) }
        compose.waitForIdle()
    }

    private fun ComposeTestRule.bounds(tag: String) =
        onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    private fun ComposeTestRule.text(tag: String): String =
        onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode()
            .config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }.orEmpty()

    private fun ComposeTestRule.exists(matcher: SemanticsMatcher) =
        onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun ComposeTestRule.waitFor(matcher: SemanticsMatcher, timeoutMs: Long = 10_000) {
        waitUntil(timeoutMs) { onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
    }

    // endregion
}
