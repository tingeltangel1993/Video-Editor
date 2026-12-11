package com.tingeltangel.videoeditor

import android.os.Debug
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.MotionEvent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tingeltangel.videoeditor.core.model.Clip
import com.tingeltangel.videoeditor.core.model.ClipLook
import com.tingeltangel.videoeditor.core.model.ClipTransform
import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.core.model.MediaType
import com.tingeltangel.videoeditor.core.model.ProjectSettings
import com.tingeltangel.videoeditor.core.model.Timeline
import com.tingeltangel.videoeditor.core.model.TimelineOps
import com.tingeltangel.videoeditor.core.model.Transition
import com.tingeltangel.videoeditor.core.model.TransitionType
import com.tingeltangel.videoeditor.engine.api.ProbeResult
import com.tingeltangel.videoeditor.feature.editor.RulerFramesKey
import com.tingeltangel.videoeditor.feature.editor.timeline.TimelineMappingKey
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Langes Projekt in der echten App (10 min, 8 Spuren, über 600 Clips): Öffnen, Einpassen,
 * Scrollen, Springen, Wiedergabe, Clip wählen, Teilen und Rückgängig – mit Zeiten und Speicher.
 */
@RunWith(AndroidJUnit4::class)
class LongProjectUiTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val container get() = (TestMedia.targetContext.applicationContext as VideoEditorApplication).container
    private lateinit var projectId: String

    private fun log(line: String) = Log.i("DeviceTest", "Lang-UI: $line")

    private fun asset(file: String, name: String): MediaAsset = runBlocking {
        (container.mediaServices.probe.probe(TestMedia.copy(file, name).toString()) as ProbeResult.Success).asset
    }

    private fun seed(): Int = runBlocking {
        val video = asset("clip.mp4", "LClip.mp4")
        val photo = asset("photo.jpg", "LFoto.jpg")
        val logo = asset("logo.png", "LLogo.png")
        val tones = listOf(asset("mix_300.wav", "L300.wav"), asset("mix_700.mp3", "L700.mp3"), asset("mix_1100.aac", "L1100.aac"), asset("mix_1900.wav", "L1900.wav"))
        val end = 600_000_000L
        var t = Timeline.default()
        var pos = 0L
        var n = 0
        val v1 = ArrayList<Clip>()
        while (pos < end) {
            val isVideo = n % 2 == 0
            val d = if (isVideo) 3_000_000L else 2_000_000L
            val a = if (isVideo) video else photo
            v1 += Clip("v1-$n", a.id, "${a.name} $n", a.type, pos, d, transitionIn = if (n % 4 == 0 && n > 0) Transition(TransitionType.CROSS_DISSOLVE, 400_000) else null)
            pos += d
            n++
        }
        t = TimelineOps.updateTrack(t, "V1") { it.copy(clips = v1) }
        t = TimelineOps.updateTrack(t, "V2") { it.copy(clips = (0 until 60).map { i -> Clip("v2-$i", logo.id, "Logo $i", logo.type, i * 10_000_000L + 2_000_000L, 4_000_000L, look = ClipLook(transform = ClipTransform(scale = 0.3f))) }) }
        for ((k, tone) in tones.withIndex()) {
            t = TimelineOps.updateTrack(t, "A${k + 1}") { it.copy(clips = (0 until 150).map { i -> Clip("a$k-$i", tone.id, "Ton $i", MediaType.AUDIO, i * 4_000_000L, 3_500_000L) }) }
        }
        val repository = container.projectRepository
        val project = repository.createProject("E2E Lang", ProjectSettings())
        repository.saveProject(project.copy(timeline = t, mediaPool = listOf(video, photo, logo) + tones).revised())
        projectId = project.id
        t.tracks.sumOf { it.clips.size }
    }

    private fun stored(): Timeline = runBlocking { container.projectRepository.getProject(projectId) }!!.timeline

    private fun mem(): String {
        val info = Debug.MemoryInfo().also { Debug.getMemoryInfo(it) }
        return "PSS ${info.totalPss / 1024} MB (Grafik ${(info.getMemoryStat("summary.graphics")?.toIntOrNull() ?: 0) / 1024} MB)"
    }

    private fun seek(seconds: Double) {
        val (scrollX, pps) = compose.onNodeWithTag("timeline_tracks").fetchSemanticsNode().config[TimelineMappingKey]
        compose.onNodeWithTag("timeline_ruler").performTouchInput { click(Offset(((seconds + 0.02) * pps - scrollX).toFloat(), height / 2f)) }
        compose.waitForIdle()
    }

    private fun timecodeSeconds(): Double {
        val text = compose.text("playback_timecode") // HH:MM:SS:FF
        val parts = text.split(":").map { it.trim().toInt() }
        return parts[0] * 3600.0 + parts[1] * 60 + parts[2] + parts[3] / 30.0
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

    @Test
    fun longProjectOpensScrollsPlaysAndEdits() {
        val clips = seed()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.waitFor(hasText("E2E Lang"))
            val started = SystemClock.elapsedRealtime()
            compose.onNodeWithText("E2E Lang").performClick()
            compose.waitFor(hasTestTag("timeline_tracks"), 20_000)
            val openMs = SystemClock.elapsedRealtime() - started
            log("$clips Clips: Editor offen nach $openMs ms, ${mem()}")
            assertTrue("öffnet in < 5 s ($openMs ms)", openMs < 5_000)

            // Ganze 10 Minuten einpassen, dann scrollen
            val fitStart = SystemClock.elapsedRealtime()
            compose.fitTimeline()
            compose.waitForIdle()
            val fitMs = SystemClock.elapsedRealtime() - fitStart
            val (_, ppsFit) = compose.onNodeWithTag("timeline_tracks").fetchSemanticsNode().config[TimelineMappingKey]
            val scrollStart = SystemClock.elapsedRealtime()
            compose.fitTimeline()
            repeat(4) {
                compose.onNodeWithTag("timeline_tracks").performTouchInput { swipeLeft() }
                compose.waitForIdle()
            }
            repeat(2) {
                compose.onNodeWithTag("timeline_tracks").performTouchInput { swipeRight() }
                compose.waitForIdle()
            }
            val scrollMs = SystemClock.elapsedRealtime() - scrollStart
            log("Einpassen ${fitMs} ms (${"%.2f".format(ppsFit)} px/s), 6× Wischen ${scrollMs} ms")
            TestMedia.screenshot("42_langes_projekt")

            // Zoom-Schaltfläche bei 10 min: Gesamtansicht → 2500 % (jedes Bild nummeriert) → zurück
            compose.fitTimeline()
            val toMaxStart = SystemClock.elapsedRealtime()
            compose.onNodeWithTag("timeline_zoom_toggle", useUnmergedTree = true).performClick()
            compose.waitForIdle()
            val toMaxMs = SystemClock.elapsedRealtime() - toMaxStart
            val (_, ppsMax) = compose.onNodeWithTag("timeline_tracks").fetchSemanticsNode().config[TimelineMappingKey]
            val rulerLabels = compose.onNodeWithTag("timeline_ruler").fetchSemanticsNode().config[RulerFramesKey]
            assertTrue("2500 % (${ppsMax / ppsFit}× Einpassen)", ppsMax > ppsFit * 1000)
            assertTrue("Bildnummern bei 10 min ($rulerLabels)", rulerLabels.size >= 3 && rulerLabels.zipWithNext().all { (a, b) -> b.frame - a.frame == 1L })
            assertTrue(rulerLabels.all { it.frame % 30 == 0L || it.text == (it.frame % 30).toString() })
            val toFitStart = SystemClock.elapsedRealtime()
            compose.onNodeWithTag("timeline_zoom_toggle", useUnmergedTree = true).performClick()
            compose.waitForIdle()
            val toFitMs = SystemClock.elapsedRealtime() - toFitStart
            val (_, ppsBack) = compose.onNodeWithTag("timeline_tracks").fetchSemanticsNode().config[TimelineMappingKey]
            assertTrue("zurück zur Gesamtansicht", ppsBack == ppsFit)
            log("Zoom-Schaltfläche: → 2500 % in $toMaxMs ms (${rulerLabels.size} Bildnummern), → Gesamtansicht in $toFitMs ms")

            // Springen auf 5:00 und abspielen
            compose.fitTimeline()
            compose.waitForIdle()
            seek(300.0)
            Thread.sleep(800)
            val atJump = timecodeSeconds()
            log("Sprung auf 5:00 → ${compose.text("playback_timecode")}")
            assertTrue("Sprung ($atJump s)", kotlin.math.abs(atJump - 300.0) < 3.0)
            // Während der Wiedergabe ändert sich die Oberfläche jedes Bild, Compose wird nie „idle“.
            // Pause daher als rohes Tippen auf dieselbe Stelle wie der Wiedergabe-Knopf.
            val playBounds = compose.onNodeWithContentDescription("Wiedergabe").fetchSemanticsNode().boundsInWindow
            val origin = IntArray(2)
            scenario.onActivity { a -> a.window.decorView.getLocationOnScreen(origin) }
            val playCenter = Offset(playBounds.center.x + origin[0], playBounds.center.y + origin[1])
            compose.onNodeWithContentDescription("Wiedergabe").performClick()
            Thread.sleep(3_000)
            rawTap(playCenter)
            compose.waitFor(hasContentDescription("Wiedergabe"), 10_000)
            val played = timecodeSeconds() - atJump
            log("3 s Wiedergabe ab 5:00 → ${"%.2f".format(played)} s weiter, ${mem()}")
            assertTrue("Wiedergabe läuft ($played s)", played in 2.0..4.5)

            // Clip unter dem Abspielkopf auf V1 wählen und teilen, dann Rückgängig
            val before = stored().track("V1")!!.clips.size
            val tracks = compose.onNodeWithTag("timeline_tracks", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            val lane = compose.onNodeWithTag("track_header_V1", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            val (scrollX, pps) = compose.onNodeWithTag("timeline_tracks").fetchSemanticsNode().config[TimelineMappingKey]
            // Mitte des Clips unter dem Abspielkopf antippen (bei „Einpassen“ sind Clips nur wenige Pixel breit)
            var playheadUs = (timecodeSeconds() * 1e6).toLong()
            var target = stored().track("V1")!!.clips.first { playheadUs >= it.startUs && playheadUs < it.endUs }
            // Liegt der Abspielkopf (fast) auf einer Clipgrenze, gäbe es nichts zu teilen: einige Bilder weiter
            if (playheadUs - target.startUs < 200_000 || target.endUs - playheadUs < 200_000) {
                val forward = playheadUs - target.startUs < 200_000
                repeat(8) { compose.onNodeWithContentDescription(if (forward) "Ein Bild vor" else "Ein Bild zurück").performClick() }
                compose.waitForIdle()
                playheadUs = (timecodeSeconds() * 1e6).toLong()
                target = stored().track("V1")!!.clips.first { playheadUs >= it.startUs && playheadUs < it.endUs }
            }
            val x = ((target.startUs + target.endUs) / 2e6 * pps - scrollX).toFloat()
            compose.onNodeWithTag("timeline_tracks").performTouchInput { click(Offset(x, (maxOf(lane.top, tracks.top) + minOf(lane.bottom, tracks.bottom)) / 2f - tracks.top - 12f)) }
            compose.waitFor(hasText("1 Clip"))
            compose.toolbarTool("Teilen")
            compose.waitUntil(5_000) { stored().track("V1")!!.clips.size == before + 1 }
            compose.onNodeWithContentDescription("Rückgängig").performClick()
            compose.waitUntil(5_000) { stored().track("V1")!!.clips.size == before }
            log("Teilen in langem Projekt: $before → ${before + 1} → $before Clips auf V1, ${mem()}")
            compose.waitFor(hasContentDescription("Wiedergabe"))
        }
    }

    private fun ComposeTestRule.text(tag: String): String =
        onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }.orEmpty()

    private fun ComposeTestRule.waitFor(matcher: SemanticsMatcher, timeoutMs: Long = 10_000) {
        waitUntil(timeoutMs) { onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
    }
}
