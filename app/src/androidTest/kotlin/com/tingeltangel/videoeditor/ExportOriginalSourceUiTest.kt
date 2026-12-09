package com.tingeltangel.videoeditor

import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.provider.MediaStore
import android.util.Log
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.core.model.ProjectSettings
import com.tingeltangel.videoeditor.core.model.Timeline
import com.tingeltangel.videoeditor.core.model.TimelineOps
import com.tingeltangel.videoeditor.core.model.VideoCodec
import com.tingeltangel.videoeditor.engine.api.ProbeResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/**
 * Export-Einstellung „Originalquelle“ in der echten App: Hauptvideo bestimmen, seine Datei auslesen,
 * Werte übernehmen und anzeigen, danach von Hand änderbar – und die fertige Datei hat wirklich die
 * Werte der Quelle (per MediaExtractor gemessen).
 */
@RunWith(AndroidJUnit4::class)
class ExportOriginalSourceUiTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val context get() = TestMedia.targetContext
    private val container get() = (context.applicationContext as VideoEditorApplication).container

    private fun log(text: String) = Log.i("DeviceTest", "Originalquelle: $text")

    private fun asset(source: String, name: String): MediaAsset = runBlocking {
        (container.mediaServices.probe.probe(TestMedia.copy(source, name).toString()) as? ProbeResult.Success)?.asset ?: throw AssertionError(name)
    }

    /** Projekt mit [main] (Hauptvideo, längster Anteil) und einem kurzen zweiten Video davor. */
    private fun seed(name: String, main: MediaAsset, other: MediaAsset?): String = runBlocking {
        var n = 0
        var t = Timeline.default()
        if (other != null) t = TimelineOps.appendAsset(t, other.copy(durationUs = minOf(other.durationUs, 500_000))) { "o${n++}" }
        t = TimelineOps.appendAsset(t, main) { "m${n++}" }
        val repository = container.projectRepository
        val project = repository.createProject(name, ProjectSettings()) // 16:9, 30 fps, 48 kHz Stereo
        repository.saveProject(project.copy(timeline = t, mediaPool = listOfNotNull(other, main)).revised())
        project.id
    }

    private fun click(description: String) {
        runCatching { compose.onNodeWithContentDescription(description).performScrollTo() }
        compose.onNodeWithContentDescription(description).performClick()
        compose.waitForIdle()
    }

    private fun findInMediaStore(name: String): Uri? =
        context.contentResolver.query(
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
            arrayOf(MediaStore.Video.Media._ID), "${MediaStore.Video.Media.DISPLAY_NAME} = ?", arrayOf(name), null,
        )?.use { c -> if (c.moveToFirst()) Uri.withAppendedPath(MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), c.getLong(0).toString()) else null }

    private fun MediaFormat.intOrNull(key: String) = if (containsKey(key)) getInteger(key) else null

    private class Measured(val width: Int, val height: Int, val fps: Double, val videoMime: String, val videoBitrate: Int?, val sampleRate: Int, val channels: Int, val audioBitrate: Int?)

    /** Misst die exportierte Datei: Spuren, Bildrate aus den Zeitstempeln, Tonformat. */
    private fun measure(uri: Uri): Measured {
        val extractor = MediaExtractor().apply { setDataSource(context, uri, null) }
        var video: MediaFormat? = null
        var audio: MediaFormat? = null
        var videoIndex = -1
        for (i in 0 until extractor.trackCount) {
            val f = extractor.getTrackFormat(i)
            val mime = f.getString(MediaFormat.KEY_MIME).orEmpty()
            if (mime.startsWith("video/") && video == null) { video = f; videoIndex = i }
            if (mime.startsWith("audio/") && audio == null) audio = f
        }
        // Bildrate aus den Zeitstempeln der ersten Sekunde
        extractor.selectTrack(videoIndex)
        val stamps = ArrayList<Long>()
        while (stamps.size < 40 && extractor.sampleTime >= 0) {
            stamps += extractor.sampleTime
            extractor.advance()
        }
        extractor.release()
        val sorted = stamps.sorted()
        val fps = (sorted.size - 1) * 1_000_000.0 / (sorted.last() - sorted.first())
        val v = video!!
        val a = audio!!
        // Hochkant kann quer kodiert und als gedreht markiert sein (Encoder ohne Hochkant-Größen): angezeigte Größe
        val rotation = v.intOrNull(MediaFormat.KEY_ROTATION) ?: 0
        val w = v.getInteger(MediaFormat.KEY_WIDTH)
        val h = v.getInteger(MediaFormat.KEY_HEIGHT)
        return Measured(
            if (rotation % 180 != 0) h else w, if (rotation % 180 != 0) w else h, fps, v.getString(MediaFormat.KEY_MIME)!!, v.intOrNull(MediaFormat.KEY_BIT_RATE),
            a.getInteger(MediaFormat.KEY_SAMPLE_RATE), a.getInteger(MediaFormat.KEY_CHANNEL_COUNT), a.intOrNull(MediaFormat.KEY_BIT_RATE),
        )
    }

    private fun exportAs(fileName: String): Measured {
        findInMediaStore("$fileName.mp4")?.let { context.contentResolver.delete(it, null, null) }
        compose.onNodeWithTag("export_file_name").performScrollTo().performTextReplacement(fileName)
        compose.waitForIdle()
        click("Export starten")
        compose.waitFor(hasText("In der Mediathek gespeichert"), 240_000)
        val uri = findInMediaStore("$fileName.mp4") ?: throw AssertionError("$fileName nicht in der Mediathek")
        val m = measure(uri)
        context.contentResolver.delete(uri, null, null)
        compose.onNode(hasText("Neuer Export") and hasClickAction()).performScrollTo().performClick()
        compose.waitFor(hasTestTag("export_summary"))
        return m
    }

    private fun item(label: String): String = compose.text("export_original_$label")

    @Test
    fun originalSourceIsTakenOverShownEditableAndReallyExported() {
        val main = asset("src_720p50.mp4", "Sport720.mp4") // H.264 1280×720 50 fps ~4,6 Mbit/s, AAC 48 kHz Mono 128 kbit/s
        val other = asset("clip.mp4", "Kurz.mp4") // 640×360 25 fps, kürzer
        seed("E2E Original", main, other)
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitFor(hasText("E2E Original"))
            compose.onNodeWithText("E2E Original").performClick()
            compose.waitFor(hasTestTag("timeline_tracks"))
            compose.onNode(hasText("Export") and hasClickAction()).performClick()
            compose.waitFor(hasTestTag("export_encoder"))
            val before = compose.text("export_summary")
            assertTrue("Vorgabe aus dem Projekt: $before", before.startsWith("1920 × 1080 · 30 fps"))

            click("Originalquelle")
            compose.waitFor(hasTestTag("export_original"), 15_000)
            val source = compose.text("export_original_source")
            val summary = compose.text("export_summary")
            log("$source · $summary · Auflösung „${item("Auflösung")}“, Bildrate „${item("Bildrate")}“, Codec „${item("Video-Codec")}“, Bitrate „${item("Videobitrate")}“, Ton „${item("Abtastrate")} / ${item("Audiokanäle")} / ${item("Audiobitrate")}“")
            assertEquals("Hauptvideo = größter Anteil", "Quelle: Sport720", source)
            assertTrue(summary, summary.startsWith("1280 × 720 · 50 fps · H.264"))
            assertTrue(item("Auflösung"), item("Auflösung").startsWith("✓"))
            assertTrue(item("Bildrate"), item("Bildrate").startsWith("✓"))
            assertTrue(item("Abtastrate"), item("Abtastrate").contains("48 kHz"))
            assertTrue(item("Audiokanäle"), item("Audiokanäle").contains("Mono"))
            assertTrue("Audiobitrate 128", item("Audiobitrate").contains("128"))
            TestMedia.screenshot("66_export_originalquelle")

            // Export mit den übernommenen Werten: Datei messen
            val m = exportAs("E2E Original 720p50")
            log("Export gemessen: ${m.width}×${m.height}, ${"%.2f".format(m.fps)} fps, ${m.videoMime} ${m.videoBitrate}, Ton ${m.sampleRate} Hz ${m.channels} Kanal/Kanäle ${m.audioBitrate}")
            assertEquals(1280, m.width)
            assertEquals(720, m.height)
            assertEquals(50.0, m.fps, 0.6)
            assertEquals("video/avc", m.videoMime)
            assertEquals(48_000, m.sampleRate)
            assertEquals(1, m.channels)

            // Danach von Hand änderbar: 25 fps, Stereo – und das gilt auch im Export
            click("Bildrate 25 fps")
            click("Audiokanäle Stereo")
            assertTrue(compose.text("export_summary").startsWith("1280 × 720 · 25 fps"))
            assertTrue("als geändert markiert", compose.exists(hasText("danach von Hand geändert", substring = true)))
            val changed = exportAs("E2E Original geaendert")
            log("Nach Änderung: ${changed.width}×${changed.height}, ${"%.2f".format(changed.fps)} fps, ${changed.channels} Kanäle")
            assertEquals(25.0, changed.fps, 0.4)
            assertEquals(2, changed.channels)
        }

        // Hochkant-HEVC 29,97 fps (→ 30 fps), 44,1 kHz Stereo: H.265, wenn das Gerät es kodieren kann, sonst H.264 mit Hinweis
        val hevc = asset("src_hevc_portrait.mp4", "Hochkant_HEVC.mp4")
        seed("E2E Original HEVC", hevc, null)
        val canHevc = container.exporter.capabilities().supports(VideoCodec.H265)
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitFor(hasText("E2E Original HEVC"))
            compose.onNodeWithText("E2E Original HEVC").performClick()
            compose.waitFor(hasTestTag("timeline_tracks"))
            compose.onNode(hasText("Export") and hasClickAction()).performClick()
            compose.waitFor(hasTestTag("export_encoder"))
            click("Originalquelle")
            compose.waitFor(hasTestTag("export_original"), 15_000)
            val summary = compose.text("export_summary")
            log("HEVC: $summary · Codec „${item("Video-Codec")}“ (H.265-Encoder vorhanden: $canHevc) · Bitrate „${item("Videobitrate")}“")
            assertTrue(summary, summary.startsWith("1080 × 1920 · 30 fps"))
            // Android meldet für diese Datei teils genau 30 fps (dann ✓), sonst 29,97 → 30 als Anpassung (≈)
            val rate = item("Bildrate")
            assertTrue(rate, (rate.startsWith("✓") && rate.contains("30 fps")) || (rate.startsWith("≈") && rate.contains("29,97")))
            if (canHevc) {
                assertTrue(item("Video-Codec"), item("Video-Codec").startsWith("✓") || compose.exists(hasTestTag("export_original_Gerät")))
            } else {
                assertTrue("nächstbeste Wahl angezeigt: ${item("Video-Codec")}", item("Video-Codec").startsWith("≈") && item("Video-Codec").contains("H.264"))
            }
            TestMedia.screenshot("67_export_originalquelle_hevc")
            val m = exportAs("E2E Original HEVC")
            log("HEVC-Export gemessen: ${m.width}×${m.height}, ${"%.3f".format(m.fps)} fps, ${m.videoMime}, Ton ${m.sampleRate} Hz ${m.channels} Kanäle")
            assertEquals(1080, m.width)
            assertEquals(1920, m.height)
            assertTrue("30 fps (${m.fps})", abs(m.fps - 30.0) < 0.4)
            // Schafft der H.265-Encoder die Größe nicht, wählt „Gerät“ die nächstbeste Einstellung (H.264)
            assertEquals(if (summary.contains("H.265")) "video/hevc" else "video/avc", m.videoMime)
            assertEquals(44_100, m.sampleRate)
            assertEquals(2, m.channels)
        }
    }

    private fun ComposeTestRule.text(tag: String): String =
        onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().let { node ->
            val own = node.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }
            own ?: node.children.flatMap { c -> c.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } + c.children.flatMap { g -> g.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } } }.joinToString(" ")
        }

    private fun ComposeTestRule.exists(matcher: SemanticsMatcher) = onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun ComposeTestRule.waitFor(matcher: SemanticsMatcher, timeoutMs: Long = 10_000) {
        waitUntil(timeoutMs) { exists(matcher) }
    }
}
