package com.tingeltangel.videoeditor

import android.app.Activity
import android.os.Build
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.MotionEvent
import android.view.WindowInsets
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tingeltangel.videoeditor.core.model.Clip
import com.tingeltangel.videoeditor.core.model.FrameRate
import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.core.model.ProjectSettings
import com.tingeltangel.videoeditor.core.model.Resolution
import com.tingeltangel.videoeditor.core.model.Timeline
import com.tingeltangel.videoeditor.core.model.TimelineOps
import com.tingeltangel.videoeditor.engine.api.ProbeResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/**
 * Vollbild-Wiedergabe aus dem Vorschaufenster: öffnen, Format und Ausrichtung, Bild für Bild mit
 * „−“/„+“ (auch gedrückt halten), Wiedergabe mit Ausblenden der Bedienelemente, Schieberegler,
 * Schließen über X und Zurück – Position und Projekt bleiben erhalten.
 */
@RunWith(AndroidJUnit4::class)
class PlayerFullscreenUiTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val container get() = (TestMedia.targetContext.applicationContext as VideoEditorApplication).container

    private fun log(line: String) = Log.i("DeviceTest", "Vollbild-Wiedergabe: $line")

    private fun asset(file: String, name: String): MediaAsset = runBlocking {
        (container.mediaServices.probe.probe(TestMedia.copy(file, name).toString()) as ProbeResult.Success).asset
    }

    private fun seed(name: String, resolution: Resolution, rate: FrameRate): String = runBlocking {
        val video = asset("drone_facade.mp4", "VB${resolution.width}.mp4")
        val photo = asset("photo.jpg", "VB${resolution.width}.jpg")
        var t = Timeline.default()
        t = TimelineOps.updateTrack(t, "V1") {
            it.copy(clips = listOf(
                Clip("v", video.id, "Drohne", video.type, 0, 3_500_000L),
                Clip("p", photo.id, "Foto", photo.type, 3_500_000L, 2_500_000L),
            ))
        }
        val repository = container.projectRepository
        val project = repository.createProject(name, ProjectSettings(resolution = resolution, frameRate = rate))
        repository.saveProject(project.copy(timeline = t, mediaPool = listOf(video, photo)).revised())
        project.id
    }

    private fun stored(id: String) = runBlocking { container.projectRepository.getProject(id) }!!

    private fun open(name: String) {
        compose.waitUntil(20_000) { compose.onAllNodes(hasScrollToNodeAction()).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(name))
        compose.onNodeWithText(name).performClick()
        compose.waitFor(hasTestTag("timeline_tracks"), 20_000)
        Thread.sleep(800)
        compose.waitForIdle()
    }

    private fun frame(): Long = compose.text("player_frame").filter { it.isDigit() }.toLong()

    private fun awaitFrame(expected: Long) {
        compose.waitUntil(5_000) { frame() == expected }
    }

    private fun systemBarsHidden(scenario: ActivityScenario<MainActivity>): Boolean {
        var hidden = false
        scenario.onActivity { activity: Activity ->
            val decor = activity.window.decorView
            hidden = if (Build.VERSION.SDK_INT >= 30) {
                decor.rootWindowInsets?.isVisible(WindowInsets.Type.statusBars()) == false
            } else {
                @Suppress("DEPRECATION")
                (decor.systemUiVisibility and android.view.View.SYSTEM_UI_FLAG_FULLSCREEN) != 0
            }
        }
        return hidden
    }

    /** Tippen ohne Compose-Synchronisierung (während der Wiedergabe wird Compose nie „idle“). */
    private fun rawTap(scenario: ActivityScenario<MainActivity>, at: Offset) {
        val origin = IntArray(2)
        scenario.onActivity { it.window.decorView.getLocationOnScreen(origin) }
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val t = SystemClock.uptimeMillis()
        for ((action, time) in listOf(MotionEvent.ACTION_DOWN to t, MotionEvent.ACTION_UP to t + 60)) {
            val event = MotionEvent.obtain(t, time, action, at.x + origin[0], at.y + origin[1], 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN }
            automation.injectInputEvent(event, true)
            event.recycle()
        }
    }

    /** Schaltfläche gedrückt halten (Test-Uhr und reale Zeit, siehe Wiedergabe). */
    private fun hold(tag: String, ms: Long) {
        compose.onNodeWithTag(tag).performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(ms)
        Thread.sleep(ms)
        compose.onNodeWithTag(tag).performTouchInput { up() }
    }

    @Test
    fun fullscreenPlaybackWithFrameStepping() {
        val rate = FrameRate.FPS_30
        val id = seed("E2E Vollbild 16x9", Resolution(1920, 1080), rate)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            open("E2E Vollbild 16x9")
            val before = stored(id)
            // Abspielkopf auf 1 s (Bild 30), dann Vollbild aus dem Vorschaufenster
            repeat(30) { compose.onNodeWithContentDescription("Ein Bild vor").performClick() }
            compose.waitUntil(5_000) { compose.text("playback_timecode") == "00:00:01:00" }
            compose.onNodeWithContentDescription("Vorschau im Vollbild").performClick()
            compose.waitFor(hasTestTag("player_fullscreen"))
            Thread.sleep(1_800) // Drehen ins Querformat, Leisten ausblenden
            compose.waitForIdle()
            assertTrue("Editor ruht", compose.onAllNodes(hasTestTag("timeline_tracks")).fetchSemanticsNodes().isEmpty())
            val root = compose.onRoot().fetchSemanticsNode().size
            log("Bildschirm ${root.width}×${root.height}")
            assertTrue("16:9-Projekt quer", root.width > root.height)
            assertTrue("System-Leisten aus", systemBarsHidden(scenario))
            // Bild randlos im Projektformat, über die volle Höhe bzw. Breite
            val frameSize = compose.onNodeWithTag("viewer_frame", useUnmergedTree = true).fetchSemanticsNode().size
            log("Bild ${frameSize.width}×${frameSize.height}")
            assertTrue("füllt die Höhe oder Breite", abs(frameSize.height - root.height) <= 2 || abs(frameSize.width - root.width) <= 2)
            assertEquals("Seitenverhältnis 16:9", 16.0 / 9.0, frameSize.width.toDouble() / frameSize.height, 0.01)
            assertEquals("Position übernommen", 30L, frame())
            assertEquals("00:00:01:00", compose.text("player_timecode"))
            TestMedia.screenshot("130_vollbild_wiedergabe")

            // Bild für Bild: + + + − → 32
            repeat(3) { i ->
                compose.onNodeWithTag("player_step_forward").performClick()
                awaitFrame(31L + i)
            }
            compose.onNodeWithTag("player_step_back").performClick()
            awaitFrame(32L)
            assertEquals("00:00:01:02", compose.text("player_timecode"))
            assertEquals("Positionsanzeige = Bild 32", "00:00:01:02", compose.text("player_timecode"))
            // Gedrückt halten: wiederholt
            hold("player_step_forward", 1_400)
            compose.waitForIdle()
            Thread.sleep(300)
            val held = frame()
            log("+ 1,4 s gehalten: Bild 32 → $held")
            assertTrue("Halten wiederholt (${held - 32} Bilder)", held - 32 >= 5)
            hold("player_step_back", 1_400)
            compose.waitForIdle()
            Thread.sleep(300)
            assertTrue("− gehalten zurück", frame() < held - 4)
            // Am Anfang nicht unter Bild 0
            compose.onNodeWithTag("player_seek").performTouchInput { swipe(centerLeft + Offset(40f, 0f), centerLeft + Offset(2f, 0f), 200) }
            compose.waitForIdle()
            awaitFrame(0L)
            compose.onNodeWithTag("player_step_back").performClick()
            compose.waitForIdle()
            assertEquals(0L, frame())

            // Schieberegler: am Griff (linkes Ende) packen und zur Mitte ziehen ≈ 3 s
            compose.onNodeWithTag("player_seek").performTouchInput { swipe(centerLeft + Offset(40f, 0f), center, 400) }
            compose.waitForIdle()
            Thread.sleep(300)
            fun present(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
            log("nach Regler: Vollbild ${present("player_fullscreen")}, Bedienelemente ${present("player_controls")}, Editor ${present("timeline_tracks")}")
            if (!present("player_controls")) TestMedia.screenshot("133_vollbild_nach_regler")
            assertTrue("Vollbild bleibt beim Ziehen am Regler offen", present("player_fullscreen"))
            assertTrue("Bedienelemente bleiben beim Ziehen am Regler sichtbar", present("player_controls"))
            val mid = frame()
            log("Schieberegler Mitte → Bild $mid (${compose.text("player_timecode")})")
            assertTrue("Mitte ≈ 3 s ($mid)", mid in 75L..105L)
            // Tipp auf den Regler bei drei Vierteln ≈ 4,5 s
            compose.onNodeWithTag("player_seek").performTouchInput { click(Offset(width * 0.75f, height / 2f)) }
            compose.waitForIdle()
            Thread.sleep(300)
            val threeQuarter = frame()
            log("Tipp auf 3/4 → Bild $threeQuarter")
            assertTrue("3/4 ≈ 4,5 s ($threeQuarter)", threeQuarter in 120L..150L)
            assertTrue("Tipp auf den Regler schaltet nicht um", compose.onAllNodes(hasTestTag("player_controls")).fetchSemanticsNodes().isNotEmpty())

            // Wiedergabe ab dem Anfang: Bedienelemente blenden sich nach 3 s aus; Tipp ins Bild zeigt sie
            // wieder, dann Pause. (Während der Wiedergabe wird Compose nie „idle“: rohe Tipps, und die
            // Wartezeit sowohl auf der Test-Uhr als auch real – je nachdem, welche die App gerade nutzt.)
            compose.onNodeWithTag("player_seek").performTouchInput { swipe(centerLeft + Offset(40f, 0f), centerLeft + Offset(2f, 0f), 200) }
            awaitFrame(0L)
            val playBounds = compose.onNodeWithTag("player_play", useUnmergedTree = true).fetchSemanticsNode().boundsInWindow
            compose.onNodeWithTag("player_play").performClick()
            compose.mainClock.advanceTimeBy(3_600)
            Thread.sleep(3_600)
            TestMedia.screenshot("131_vollbild_ohne_bedienelemente")
            // Wären die Bedienelemente noch sichtbar, würde dieser Tipp sie ausblenden und der folgende
            // Tipp auf „Pause“ ins Leere gehen – das Ausblenden wird damit mitgeprüft.
            rawTap(scenario, Offset(root.width / 2f, root.height * 0.4f))
            compose.mainClock.advanceTimeBy(400)
            Thread.sleep(400)
            rawTap(scenario, playBounds.center) // Pause
            compose.waitFor(hasContentDescription("Wiedergabe"), 10_000)
            val played = frame()
            log("Wiedergabe ab Bild 0 bis Pause: Bild $played")
            assertTrue("Wiedergabe lief ($played Bilder)", played >= 60L)
            assertTrue("Bedienelemente nach Pause sichtbar", compose.onAllNodes(hasTestTag("player_controls")).fetchSemanticsNodes().isNotEmpty())
            // Ziehen über das Bild ist kein Tipp: Bedienelemente bleiben
            compose.onNodeWithTag("player_surface").performTouchInput { swipe(Offset(width * 0.3f, height * 0.4f), Offset(width * 0.6f, height * 0.45f), 250) }
            compose.waitForIdle()
            assertTrue("Ziehen schaltet nicht um", compose.onAllNodes(hasTestTag("player_controls")).fetchSemanticsNodes().isNotEmpty())
            // Tipp ins Bild in der Pause: aus und wieder ein
            compose.onNodeWithTag("player_surface").performTouchInput { click(Offset(width / 2f, height * 0.4f)) }
            compose.waitUntil(3_000) { compose.onAllNodes(hasTestTag("player_controls")).fetchSemanticsNodes().isEmpty() }
            compose.onNodeWithTag("player_surface").performTouchInput { click(Offset(width / 2f, height * 0.4f)) }
            compose.waitFor(hasTestTag("player_controls"))

            // Schließen über X: zurück im Editor (Hochformat, Leisten sichtbar), Position bleibt, Projekt unverändert
            val position = compose.text("player_timecode")
            compose.onNodeWithContentDescription("Vollbild-Wiedergabe beenden").performClick()
            compose.waitFor(hasTestTag("timeline_tracks"), 10_000)
            Thread.sleep(1_800)
            compose.waitForIdle()
            val back = compose.onRoot().fetchSemanticsNode().size
            assertTrue("wieder hoch", back.height > back.width)
            assertTrue("Leisten wieder da", !systemBarsHidden(scenario))
            assertEquals("Position bleibt", position, compose.text("playback_timecode"))
            assertEquals("Projekt unverändert", before.timeline, stored(id).timeline)

            // Zurück-Geste schließt nur die Vollbild-Wiedergabe
            compose.onNodeWithContentDescription("Vorschau im Vollbild").performClick()
            compose.waitFor(hasTestTag("player_fullscreen"))
            Thread.sleep(1_200)
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            compose.waitFor(hasTestTag("timeline_tracks"), 10_000)
            assertTrue("Editor offen", compose.onAllNodes(hasTestTag("player_fullscreen")).fetchSemanticsNodes().isEmpty())
            Thread.sleep(1_500)
        }
    }

    @Test
    fun portraitProjectStaysPortrait() {
        seed("E2E Vollbild 9x16", Resolution(1080, 1920), FrameRate.FPS_25)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            open("E2E Vollbild 9x16")
            compose.onNodeWithContentDescription("Vorschau im Vollbild").performClick()
            compose.waitFor(hasTestTag("player_fullscreen"))
            Thread.sleep(1_500)
            compose.waitForIdle()
            val root = compose.onRoot().fetchSemanticsNode().size
            val frameSize = compose.onNodeWithTag("viewer_frame", useUnmergedTree = true).fetchSemanticsNode().size
            log("9:16: Bildschirm ${root.width}×${root.height}, Bild ${frameSize.width}×${frameSize.height}")
            assertTrue("9:16-Projekt hoch", root.height > root.width)
            assertEquals("Seitenverhältnis 9:16", 9.0 / 16.0, frameSize.width.toDouble() / frameSize.height, 0.01)
            assertTrue("füllt Breite oder Höhe", abs(frameSize.width - root.width) <= 2 || abs(frameSize.height - root.height) <= 2)
            assertTrue(systemBarsHidden(scenario))
            // 25 fps: 25 × „+“ = 00:00:01:00
            repeat(25) { compose.onNodeWithTag("player_step_forward").performClick() }
            awaitFrame(25L)
            assertEquals("00:00:01:00", compose.text("player_timecode"))
            TestMedia.screenshot("132_vollbild_hochformat")
            compose.onNodeWithContentDescription("Vollbild-Wiedergabe beenden").performClick()
            compose.waitFor(hasTestTag("timeline_tracks"), 10_000)
            assertEquals("00:00:01:00", compose.text("playback_timecode"))
        }
    }

    private fun ComposeTestRule.text(tag: String): String =
        onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode()
            .config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }.orEmpty()

    private fun ComposeTestRule.waitFor(matcher: SemanticsMatcher, timeoutMs: Long = 10_000) {
        waitUntil(timeoutMs) { onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
    }
}
