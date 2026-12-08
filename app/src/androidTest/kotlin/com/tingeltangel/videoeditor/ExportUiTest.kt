package com.tingeltangel.videoeditor

import android.graphics.Bitmap
import android.graphics.Color
import android.media.MediaMetadataRetriever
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
import com.tingeltangel.videoeditor.core.model.Clip
import com.tingeltangel.videoeditor.core.model.ClipLook
import com.tingeltangel.videoeditor.core.model.ClipTransform
import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.core.model.MediaType
import com.tingeltangel.videoeditor.core.model.ProjectSettings
import com.tingeltangel.videoeditor.core.model.Timeline
import com.tingeltangel.videoeditor.core.model.TimelineOps
import com.tingeltangel.videoeditor.engine.api.ProbeResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs

/**
 * Export per Touch: Dialog öffnen, Seitenverhältnis, Bildrate, Qualität, Audio-Bitrate und
 * Dateiname wählen, exportieren (Fortschritt und Restzeit sichtbar), Ergebnis in der Mediathek
 * prüfen; zweiter Export im Hintergrund (Dialog zu, Leiste im Editor) und Abbrechen.
 */
@RunWith(AndroidJUnit4::class)
class ExportUiTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val container get() = (TestMedia.targetContext.applicationContext as VideoEditorApplication).container
    private val context = TestMedia.targetContext

    private fun log(line: String) = Log.i("DeviceTest", "Export-UI: $line")

    private fun image(name: String, color: Int): MediaAsset {
        val bitmap = Bitmap.createBitmap(IntArray(640 * 360) { color }, 640, 360, Bitmap.Config.ARGB_8888)
        val file = File(File(context.cacheDir, "test-media").apply { mkdirs() }, name)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return runBlocking { (container.mediaServices.probe.probe(Uri.fromFile(file).toString()) as? ProbeResult.Success)?.asset } ?: throw AssertionError(name)
    }

    private fun seed() = runBlocking {
        val red = image("XRot.png", Color.RED)
        val blue = image("XBlau.png", Color.BLUE)
        val music = (container.mediaServices.probe.probe(TestMedia.copy("mix_700.mp3", "XMusik.mp3").toString()) as ProbeResult.Success).asset
        var t = TimelineOps.updateTrack(Timeline.default(), "V1") { it.copy(clips = listOf(Clip("rot", red.id, "Rot", red.type, 0, 2_000_000))) }
        t = TimelineOps.updateTrack(t, "V2") { it.copy(clips = listOf(Clip("blau", blue.id, "Blau", blue.type, 500_000, 1_500_000, look = ClipLook(transform = ClipTransform(scale = 0.4f))))) }
        t = TimelineOps.updateTrack(t, "A1") { it.copy(clips = listOf(Clip("musik", music.id, "Musik", MediaType.AUDIO, 0, 2_000_000))) }
        val repository = container.projectRepository
        val project = repository.createProject("E2E Export", ProjectSettings())
        repository.saveProject(project.copy(timeline = t, mediaPool = listOf(red, blue, music)).revised())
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

    @Test
    fun exportWithOptionsProgressResultAndCancel() {
        seed()
        findInMediaStore("E2E Export UI.mp4")?.let { context.contentResolver.delete(it, null, null) }
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitFor(hasText("E2E Export"))
            compose.onNodeWithText("E2E Export").performClick()
            compose.waitFor(hasTestTag("timeline_tracks"))
            Thread.sleep(800)

            // Dialog öffnen und einstellen
            compose.onNode(hasText("Export") and hasClickAction()).performClick()
            compose.waitFor(hasTestTag("export_dialog"))
            compose.waitFor(hasTestTag("export_encoder"))
            click("Seitenverhältnis 1:1")
            click("Bildrate 25 fps")
            click("Qualität Niedrig")
            click("Audio 128 kbit/s")
            compose.onNodeWithTag("export_file_name").performScrollTo().performTextReplacement("E2E Export UI")
            compose.waitForIdle()
            val summary = compose.text("export_summary")
            log("Einstellungen: $summary · ${compose.text("export_encoder")}")
            assertTrue(summary, summary.startsWith("1080 × 1080 · 25 fps · H.264"))
            TestMedia.screenshot("38_export_einstellungen")

            // Exportieren: Fortschritt und Restzeit
            click("Export starten")
            compose.waitFor(hasTestTag("export_percent"), 20_000)
            var remaining = ""
            val seen = mutableSetOf<String>()
            val until = System.currentTimeMillis() + 120_000
            var shot = false
            while (System.currentTimeMillis() < until) {
                if (compose.exists(hasText("In der Mediathek gespeichert"))) break
                runCatching {
                    seen += compose.text("export_percent")
                    val r = compose.text("export_remaining")
                    if (r.contains("ca.")) remaining = r
                    if (!shot && r.contains("ca.")) {
                        TestMedia.screenshot("39_export_fortschritt")
                        shot = true
                    }
                }
                Thread.sleep(150)
            }
            log("Fortschritt gesehen: ${seen.sortedBy { it.removeSuffix(" %").trim().toIntOrNull() ?: 0 }}; Restzeit-Anzeige z. B. „$remaining“")
            assertTrue("Ergebnis angezeigt", compose.exists(hasText("In der Mediathek gespeichert")))
            assertTrue("mehrere Fortschrittsstufen", seen.size >= 3)
            assertTrue("Restzeit angezeigt", remaining.contains("Rest ca."))
            TestMedia.screenshot("40_export_fertig")

            // In der Mediathek: 1080 × 1080, 2 s
            val uri = findInMediaStore("E2E Export UI.mp4")
            assertTrue("in der Mediathek", uri != null)
            val retriever = MediaMetadataRetriever().apply { setDataSource(context, uri) }
            val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)!!.toInt()
            val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)!!.toInt()
            val ms = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong()
            val audio = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO)
            retriever.release()
            log("Datei in der Mediathek: ${w}×$h, $ms ms, Ton $audio")
            assertEquals(1080, w)
            assertEquals(1080, h)
            assertTrue("Dauer $ms ms", abs(ms - 2000) <= 60)
            assertEquals("yes", audio)
            context.contentResolver.delete(uri!!, null, null)

            // Zweiter Export im Hintergrund, Dialog schließen, über die Leiste zurück, abbrechen
            compose.onNode(hasText("Neuer Export") and hasClickAction()).performScrollTo().performClick()
            compose.waitFor(hasTestTag("export_summary"))
            click("Export starten")
            compose.waitFor(hasTestTag("export_percent"), 20_000)
            click("Export-Dialog schließen")
            compose.waitFor(hasTestTag("export_banner"))
            TestMedia.screenshot("41_export_hintergrund")
            compose.onNodeWithTag("export_banner").performClick()
            compose.waitFor(hasTestTag("export_dialog"))
            click("Export abbrechen")
            compose.waitFor(hasText("Export abgebrochen"), 20_000)
            log("Abbruch im Dialog angezeigt")
        }
    }

    private fun ComposeTestRule.text(tag: String): String =
        onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode()
            .config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }.orEmpty()

    private fun ComposeTestRule.exists(matcher: SemanticsMatcher) = onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun ComposeTestRule.waitFor(matcher: SemanticsMatcher, timeoutMs: Long = 10_000) {
        waitUntil(timeoutMs) { exists(matcher) }
    }
}
