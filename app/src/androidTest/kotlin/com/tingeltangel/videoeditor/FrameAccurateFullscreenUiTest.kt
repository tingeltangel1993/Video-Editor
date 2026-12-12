package com.tingeltangel.videoeditor

import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.Color
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.MotionEvent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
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
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tingeltangel.videoeditor.core.model.Clip
import com.tingeltangel.videoeditor.core.model.ClipLook
import com.tingeltangel.videoeditor.core.model.ClipTransform
import com.tingeltangel.videoeditor.core.model.ColorAdjustments
import com.tingeltangel.videoeditor.core.model.ColorParam
import com.tingeltangel.videoeditor.core.model.FrameRate
import com.tingeltangel.videoeditor.core.model.FrameStep
import com.tingeltangel.videoeditor.core.model.Keyframe
import com.tingeltangel.videoeditor.core.model.LutSelection
import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.core.model.MediaType
import com.tingeltangel.videoeditor.core.model.ProjectSettings
import com.tingeltangel.videoeditor.core.model.Resolution
import com.tingeltangel.videoeditor.core.model.TextEdits
import com.tingeltangel.videoeditor.core.model.TextStyle
import com.tingeltangel.videoeditor.core.model.Timecode
import com.tingeltangel.videoeditor.core.model.Timeline
import com.tingeltangel.videoeditor.core.model.TimelineOps
import com.tingeltangel.videoeditor.core.model.Transition
import com.tingeltangel.videoeditor.core.model.TransitionType
import com.tingeltangel.videoeditor.core.model.TrackType
import com.tingeltangel.videoeditor.core.model.VideoEffect
import com.tingeltangel.videoeditor.core.model.VideoEffectType
import com.tingeltangel.videoeditor.engine.api.ProbeResult
import com.tingeltangel.videoeditor.feature.editor.PreviewFrameInfo
import com.tingeltangel.videoeditor.feature.editor.PreviewFrameKey
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs
import kotlin.math.floor

/**
 * Bildgenaue Steuerung im Vollbild, am Bildschirm nachgeprüft. Das Testvideo `frame_code.mp4`
 * (1920 × 1080, 30 fps) trägt in jedem Bild seine Nummer als Blockcode; nach jedem Schritt wird das
 * Bildschirmfoto gelesen und mit dem Quellbild verglichen, das sich aus Timeline-Bild, Clipstart,
 * Quell-In und Tempo ergibt. Das Projekt hat zwei Video- und zwei Audiospuren, Text, Farbkorrektur,
 * LUT, Glow, Keyframe-Animation, Übergang und einen Clip mit 200 % Tempo.
 */
@RunWith(AndroidJUnit4::class)
class FrameAccurateFullscreenUiTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val container get() = (TestMedia.targetContext.applicationContext as VideoEditorApplication).container

    private fun log(line: String) = Log.i("DeviceTest", "Bildgenau: $line")

    private val latencies = mutableListOf<Long>()

    private fun asset(file: String, name: String): MediaAsset = runBlocking {
        (container.mediaServices.probe.probe(TestMedia.copy(file, name).toString()) as ProbeResult.Success).asset
    }

    /** Volles Projekt (25 fps): Bearbeitungen auf Code-Video, Logo, Text, zwei Tonspuren. */
    private fun seedFull(name: String): String = runBlocking {
        val video = asset("frame_code.mp4", "Code_voll.mp4")
        val logo = asset("logo.png", "Code_Logo.png")
        val tone = asset("mix_300.wav", "Code_Ton.wav")
        val music = asset("song.mp3", "Code_Musik.mp3")
        val look = ClipLook(
            adjust = ColorAdjustments().with(ColorParam.CONTRAST, 20f),
            lut = LutSelection("builtin:teal-orange", "Teal & Orange", 0.6f),
            effects = listOf(VideoEffect("glow", VideoEffectType.GLOW)),
        )
        var t = Timeline.default()
        t = TimelineOps.updateTrack(t, "V1") {
            it.copy(clips = listOf(
                Clip("c1", video.id, "Code 100 %", MediaType.VIDEO, 0, 4_000_000, look = look),
                // 200 % Tempo ab Quellzeit 1 s, Überblendung am Schnitt
                Clip("c2", video.id, "Code 200 %", MediaType.VIDEO, 4_000_000, 2_000_000, sourceInUs = 1_000_000, speed = 2f,
                    transitionIn = Transition(TransitionType.CROSS_DISSOLVE, 400_000)),
            ))
        }
        t = TimelineOps.updateTrack(t, "V2") {
            it.copy(clips = listOf(Clip("logo", logo.id, "Logo", MediaType.IMAGE, 0, 6_000_000,
                look = ClipLook(transform = ClipTransform(scale = 0.15f, positionX = 0.35f, positionY = -0.3f)),
                keyframes = mapOf("scale" to listOf(Keyframe(0, 0.1f), Keyframe(6_000_000, 0.2f))))))
        }
        t = TimelineOps.updateTrack(t, "A1") { it.copy(clips = listOf(Clip("ton", tone.id, "Ton", MediaType.AUDIO, 0, 6_000_000))) }
        t = TimelineOps.updateTrack(t, "A2") { it.copy(clips = listOf(Clip("musik", music.id, "Musik", MediaType.AUDIO, 0, 6_000_000, gainDb = -6f))) }
        t = TextEdits.addText(t, "Vollbild-Test", 0, TextStyle(sizePt = 60f, bold = true), 6_000_000) { "txt" }.first
        val repository = container.projectRepository
        val project = repository.createProject(name, ProjectSettings(resolution = Resolution(1920, 1080), frameRate = FrameRate.FPS_25))
        repository.saveProject(project.copy(timeline = t, mediaPool = listOf(video, logo, tone, music)).revised())
        project.id
    }

    /** Schlichtes Projekt in [rate]: nur das Code-Video (6 s) und eine Tonspur. */
    private fun seedSimple(name: String, rate: FrameRate): String = runBlocking {
        val video = asset("frame_code.mp4", "Code_${rate.numerator}.mp4")
        val tone = asset("mix_700.mp3", "Code_${rate.numerator}.mp3")
        var t = Timeline.default()
        t = TimelineOps.updateTrack(t, "V1") { it.copy(clips = listOf(Clip("c", video.id, "Code", MediaType.VIDEO, 0, 6_000_000))) }
        t = TimelineOps.updateTrack(t, "A1") { it.copy(clips = listOf(Clip("ton", tone.id, "Ton", MediaType.AUDIO, 0, 6_000_000))) }
        val repository = container.projectRepository
        val project = repository.createProject(name, ProjectSettings(resolution = Resolution(1920, 1080), frameRate = rate))
        repository.saveProject(project.copy(timeline = t, mediaPool = listOf(video, tone)).revised())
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

    private fun openFullscreen() {
        compose.onNodeWithContentDescription("Vorschau im Vollbild").performClick()
        compose.waitFor(hasTestTag("player_fullscreen"))
        Thread.sleep(1_800) // Drehen ins Querformat
        compose.waitForIdle()
    }

    private fun shownFrame(): Long = compose.text("player_frame").filter { it.isDigit() }.toLong()

    private fun preview(): PreviewFrameInfo = compose.onNodeWithTag("viewer_frame", useUnmergedTree = true).fetchSemanticsNode().config[PreviewFrameKey]

    /**
     * Quellbilder des Code-Videos (30 fps), die an Timeline-Bild [frame] zu sehen sein müssen:
     * Clip unter dem Abspielkopf, Quellzeit = Quell-In + Versatz × Tempo, nächstes Quellbild. Liegt
     * die Quellzeit fast genau zwischen zwei Bildern (z. B. 60 fps auf 30-fps-Material), sind beide richtig.
     * Leer = im Übergang (Mischbild).
     */
    private fun expectedSource(timeline: Timeline, rate: FrameRate, frame: Long): Set<Long> {
        val t = Timecode.frameStartUs(frame, rate)
        // Hinter dem letzten Bild (Abspielkopf genau am Ende nach der Wiedergabe) liegt kein Clip
        val clip = timeline.tracks.first { it.type == TrackType.VIDEO && it.id == "V1" }.clips.firstOrNull { t >= it.startUs && t < it.startUs + it.durationUs }
            ?: return emptySet()
        val c2 = timeline.findClip("c2")
        if (c2 != null && abs(t - c2.startUs) < 250_000) return emptySet()
        val source = clip.sourceInUs + clip.sourceOffset(t - clip.startUs)
        val exact = source * 30.0 / 1_000_000.0
        val nearest = Math.round(exact)
        return if (abs(exact - floor(exact) - 0.5) < 0.06) setOf(floor(exact).toLong(), floor(exact).toLong() + 1) else setOf(nearest)
    }

    private fun screenshot(): Bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()

    private fun luminance(bitmap: Bitmap, x: Int, y: Int): Double {
        var sum = 0.0
        var n = 0
        for (dy in -4..4) for (dx in -4..4) {
            val c = bitmap.getPixel((x + dx).coerceIn(0, bitmap.width - 1), (y + dy).coerceIn(0, bitmap.height - 1))
            sum += 0.299 * Color.red(c) + 0.587 * Color.green(c) + 0.114 * Color.blue(c)
            n++
        }
        return sum / n
    }

    /** Liest den Blockcode im angezeigten Bild; −1 = nicht lesbar (Mischbild, verdeckt). */
    private fun decode(frameRect: Rect): Long {
        val bmp = screenshot()
        try {
            var value = 0L
            for (b in 0 until 10) {
                val x = (frameRect.left + (b + 0.5f) / 10f * frameRect.width).toInt()
                // Reihe 1 knapp unter der Kopfzeile der Bedienelemente, Reihe 2 darunter
                val r1 = luminance(bmp, x, (frameRect.top + 0.13f * frameRect.height).toInt())
                val r2 = luminance(bmp, x, (frameRect.top + 0.20f * frameRect.height).toInt())
                if (abs(r1 - r2) < 25) return -1
                value = value * 2 + if (r1 > r2) 1 else 0
            }
            return value
        } finally {
            // Bildschirmfoto (≈ 10 MB) immer freigeben – auch wenn der Code nicht lesbar war
            bmp.recycle()
        }
    }

    private fun frameRectOnScreen(scenario: ActivityScenario<MainActivity>): Rect {
        val origin = IntArray(2)
        scenario.onActivity { it.window.decorView.getLocationOnScreen(origin) }
        val b = compose.onNodeWithTag("viewer_frame", useUnmergedTree = true).fetchSemanticsNode().boundsInWindow
        return Rect(b.left + origin[0], b.top + origin[1], b.right + origin[0], b.bottom + origin[1])
    }

    /**
     * Prüft, dass Timeline-Bild [frame] wirklich angezeigt wird: Bildnummer und Timecode der Anzeige,
     * Engine hat genau diesen Bildanfang vollständig gerendert, und das Bildschirmfoto zeigt das
     * erwartete Quellbild. Misst die Zeit vom Antippen bis zum fertigen Bild.
     */
    private fun assertShown(scenario: ActivityScenario<MainActivity>, timeline: Timeline, rate: FrameRate, frame: Long, since: Long = SystemClock.elapsedRealtime()) {
        val startUs = Timecode.frameStartUs(frame, rate)
        val reached = runCatching { compose.waitUntil(12_000) { shownFrame() == frame && preview().let { it.positionUs == startUs && it.settled } } }.isSuccess
        if (!reached) {
            val info = preview()
            log("NICHT ERREICHT: Bild $frame (Anfang $startUs µs) – Anzeige ${compose.text("player_timecode")} / Bild ${shownFrame()}, Vorschau $info")
            TestMedia.screenshot("136_bildgenau_nicht_erreicht")
        }
        assertTrue("Bild $frame vollständig ausgegeben (Vorschau ${preview()}, Anzeige Bild ${shownFrame()})", reached)
        val renderedMs = SystemClock.elapsedRealtime() - since
        latencies += renderedMs
        if (renderedMs > 3_000) log("Bild $frame erst nach $renderedMs ms fertig (Vorschau ${preview()})")
        assertEquals("Timecode Bild $frame", Timecode.format(startUs, rate), compose.text("player_timecode"))
        val expected = expectedSource(timeline, rate, frame)
        if (expected.isEmpty()) return
        val rect = frameRectOnScreen(scenario)
        var decoded = -1L
        val deadline = SystemClock.elapsedRealtime() + 3_000
        while (SystemClock.elapsedRealtime() < deadline) {
            decoded = decode(rect)
            if (decoded in expected) break
            Thread.sleep(60)
        }
        assertTrue("${rate.label}, Timeline-Bild $frame: Bildschirm zeigt Quellbild $decoded, erwartet $expected", decoded in expected)
    }

    private fun step(scenario: ActivityScenario<MainActivity>, timeline: Timeline, rate: FrameRate, forward: Boolean) {
        val before = shownFrame()
        val since = SystemClock.elapsedRealtime()
        compose.onNodeWithTag(if (forward) "player_step_forward" else "player_step_back").performClick()
        val last = FrameStep.lastFrame(timeline.durationUs, rate)
        val expected = (before + if (forward) 1 else -1).coerceIn(0, last)
        assertShown(scenario, timeline, rate, expected, since)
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

    /** Tipp auf den Schieberegler bei [fraction] seiner Breite; die Bedienelemente bleiben sichtbar. */
    private fun seekTap(fraction: Float) {
        compose.onNodeWithTag("player_seek").performTouchInput { click(Offset(width * fraction, height / 2f)) }
        compose.waitForIdle()
        Thread.sleep(300)
        assertTrue("Bedienelemente nach Tipp auf den Regler", compose.onAllNodes(hasTestTag("player_controls")).fetchSemanticsNodes().isNotEmpty())
    }

    private fun latencySummary(): String {
        val sorted = latencies.sorted()
        return if (sorted.isEmpty()) "–" else "Median ${sorted[sorted.size / 2]} ms, höchstens ${sorted.last()} ms (${sorted.size} Schritte)"
    }

    @Test
    fun everyStepShowsTheExactRenderedFrame() {
        val id = seedFull("E2E Bildgenau 25")
        val rate = FrameRate.FPS_25
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            open("E2E Bildgenau 25")
            val timeline = stored(id).timeline
            // Im Editor auf Bild 20 (0,80 s), dann Vollbild: Position wird übernommen
            repeat(20) { compose.onNodeWithContentDescription("Ein Bild vor").performClick() }
            compose.waitUntil(5_000) { compose.text("playback_timecode") == "00:00:00:20" }
            openFullscreen()
            val root = compose.onRoot().fetchSemanticsNode().size
            assertTrue("quer", root.width > root.height)
            assertShown(scenario, timeline, rate, 20)
            TestMedia.screenshot("133_bildgenau_bild_20")

            // Einzeln vor (12×) und zurück (17×): jedes Bild genau einmal, jedes am Bildschirm geprüft
            repeat(12) { step(scenario, timeline, rate, forward = true) }
            assertEquals(32L, shownFrame())
            repeat(17) { step(scenario, timeline, rate, forward = false) }
            assertEquals(15L, shownFrame())
            // Schnell hintereinander: 5 Tipps = genau 5 Bilder
            repeat(5) { compose.onNodeWithTag("player_step_forward").performClick() }
            assertShown(scenario, timeline, rate, 20)
            log("Schritte 25 fps (Glow, LUT, Text, Logo-Keyframes, 2 Tonspuren): ${latencySummary()}")

            // Clip mit 200 % Tempo (ab 4,2 s, hinter der Überblendung): Sprung per Regler auf ≈ 4,5 s
            seekTap(0.75f)
            val fast = shownFrame()
            assertTrue("im 200-%-Clip ($fast)", Timecode.frameStartUs(fast, rate) in 4_250_000L..5_700_000L)
            assertShown(scenario, timeline, rate, fast)
            repeat(3) { step(scenario, timeline, rate, forward = true) }
            repeat(3) { step(scenario, timeline, rate, forward = false) }
            TestMedia.screenshot("134_bildgenau_tempo_200")

            // Ende: über das letzte Bild hinaus bleibt die Position gültig (Bild 149 = 00:00:05:24)
            // (Tipp auf das rechte Reglerende, nicht auf den äußersten Pixel – dort trifft er das Bild)
            seekTap(0.985f)
            repeat(6) { compose.onNodeWithTag("player_step_forward").performClick() }
            val last = FrameStep.lastFrame(timeline.durationUs, rate)
            assertEquals(149L, last)
            assertShown(scenario, timeline, rate, last)
            assertEquals("00:00:05:24", compose.text("player_timecode"))
            step(scenario, timeline, rate, forward = false)
            assertEquals(148L, shownFrame())

            // Anfang: nie vor Bild 0
            seekTap(0.015f)
            assertShown(scenario, timeline, rate, 0)
            step(scenario, timeline, rate, forward = false)
            assertEquals(0L, shownFrame())
            step(scenario, timeline, rate, forward = true)

            // Während der Wiedergabe: „+“ hält nur an (auf dem gezeigten Bild), springt nicht zusätzlich
            val forwardBounds = compose.onNodeWithTag("player_step_forward", useUnmergedTree = true).fetchSemanticsNode().boundsInWindow
            compose.onNodeWithTag("player_play").performClick()
            Thread.sleep(1_500)
            rawTap(scenario, forwardBounds.center)
            compose.waitFor(hasContentDescription("Wiedergabe"), 10_000)
            val paused = shownFrame()
            log("Wiedergabe, „+“ während der Wiedergabe → angehalten auf Bild $paused")
            assertTrue("Wiedergabe lief ($paused)", paused >= 20)
            // Angehalten genau auf einem Bildanfang, und dieses Bild ist zu sehen
            assertShown(scenario, timeline, rate, paused)
            step(scenario, timeline, rate, forward = true)
            assertEquals(paused + 1, shownFrame())
            // Wiedergabe läuft danach normal weiter
            val playBounds = compose.onNodeWithTag("player_play", useUnmergedTree = true).fetchSemanticsNode().boundsInWindow
            compose.onNodeWithTag("player_play").performClick()
            Thread.sleep(1_000)
            rawTap(scenario, playBounds.center)
            compose.waitFor(hasContentDescription("Wiedergabe"), 10_000)
            val resumed = shownFrame()
            assertTrue("weitergespielt ($paused → $resumed)", resumed > paused + 10)
            assertShown(scenario, timeline, rate, resumed)

            // Verlassen über den Vollbild-Knopf: Timeline steht genau auf dem zuletzt gezeigten Bild
            val fullscreenCode = compose.text("player_timecode")
            compose.onNodeWithTag("player_exit").performClick()
            compose.waitFor(hasTestTag("timeline_tracks"), 10_000)
            Thread.sleep(1_500)
            compose.waitForIdle()
            assertEquals("Timeline synchron", fullscreenCode, compose.text("playback_timecode"))
            assertEquals("Vorschau im Editor auf demselben Bild", Timecode.frameStartUs(resumed, rate), preview().positionUs)

            // Querformat-Editor → Vollbild → zurück: bleibt quer, Position bleibt
            scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
            Thread.sleep(1_800)
            compose.waitForIdle()
            openFullscreen()
            assertShown(scenario, timeline, rate, resumed)
            step(scenario, timeline, rate, forward = true)
            compose.onNodeWithContentDescription("Vollbild-Wiedergabe beenden").performClick()
            compose.waitFor(hasTestTag("timeline_tracks"), 10_000)
            Thread.sleep(1_500)
            val landscape = compose.onRoot().fetchSemanticsNode().size
            assertTrue("Editor quer", landscape.width > landscape.height)
            assertEquals(Timecode.format(FrameStep.target(Timecode.frameStartUs(resumed, rate), timeline.durationUs, rate, 1), rate), compose.text("playback_timecode"))
            scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
            Thread.sleep(1_000)
            log("Alle Schritte (1080p-Quelle, Emulator): ${latencySummary()}")
        }
    }

    @Test
    fun framewiseStepsAtDifferentProjectRates() {
        for (rate in listOf(FrameRate.FPS_30, FrameRate.FPS_60, FrameRate.FPS_24, FrameRate.FPS_29_97, FrameRate.FPS_50)) {
            latencies.clear()
            val name = "E2E Bildgenau ${rate.label}"
            val id = seedSimple(name, rate)
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                open(name)
                val timeline = stored(id).timeline
                openFullscreen()
                assertShown(scenario, timeline, rate, 0)
                repeat(8) { step(scenario, timeline, rate, forward = true) }
                repeat(5) { step(scenario, timeline, rate, forward = false) }
                assertEquals(3L, shownFrame())
                // Schrittweite exakt 1/Bildrate
                assertEquals(Timecode.format(Timecode.frameStartUs(3, rate), rate), compose.text("player_timecode"))
                log("${rate.label}: 13 Schritte, ${latencySummary()}")
                if (rate == FrameRate.FPS_60) TestMedia.screenshot("135_bildgenau_60fps")
                compose.onNodeWithTag("player_exit").performClick()
                compose.waitFor(hasTestTag("timeline_tracks"), 10_000)
                assertEquals(Timecode.format(Timecode.frameStartUs(3, rate), rate), compose.text("playback_timecode"))
                Thread.sleep(1_000)
            }
        }
    }

    private fun ComposeTestRule.text(tag: String): String =
        onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode()
            .config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }.orEmpty()

    private fun ComposeTestRule.waitFor(matcher: SemanticsMatcher, timeoutMs: Long = 10_000) {
        waitUntil(timeoutMs) { onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
    }
}
