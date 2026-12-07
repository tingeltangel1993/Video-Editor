package com.tingeltangel.videoeditor

import android.graphics.BitmapFactory
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.core.model.MediaFileFormat
import com.tingeltangel.videoeditor.core.model.MediaType
import com.tingeltangel.videoeditor.engine.android.AndroidMediaProbe
import com.tingeltangel.videoeditor.engine.android.AndroidThumbnailProvider
import com.tingeltangel.videoeditor.engine.android.Media3PreviewPlayer
import com.tingeltangel.videoeditor.engine.api.PlayerStatus
import com.tingeltangel.videoeditor.engine.api.PreviewPlayerState
import com.tingeltangel.videoeditor.engine.api.ProbeResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs
import kotlin.math.max

/**
 * Prüft die Medien-Engine auf einem echten Android-System mit echten Dateien in allen
 * unterstützten Formaten: Analyse, Vorschaubilder und Wiedergabe inkl. Ton.
 */
@RunWith(AndroidJUnit4::class)
class MediaEngineDeviceTest {

    private val context = TestMedia.targetContext
    private val probe = AndroidMediaProbe(context)

    private data class Expected(
        val file: String,
        val format: MediaFileFormat,
        val type: MediaType,
        val durationMs: Long,
        val width: Int? = null,
        val height: Int? = null,
        val sampleRate: Int? = null,
        val channels: Int? = null,
        val frameRate: Float? = null,
        val audioCodec: String? = null,
    )

    private val expectations = listOf(
        Expected("clip.mp4", MediaFileFormat.MP4, MediaType.VIDEO, 3_000, 640, 360, 44_100, 2, 25f, "audio/mp4a-latm"),
        Expected("clip.mov", MediaFileFormat.MOV, MediaType.VIDEO, 3_000, 360, 640, 48_000, 2, 30f, "audio/mp4a-latm"),
        Expected("tone.wav", MediaFileFormat.WAV, MediaType.AUDIO, 3_000, sampleRate = 48_000, channels = 2, audioCodec = "audio/raw"),
        Expected("song.mp3", MediaFileFormat.MP3, MediaType.AUDIO, 3_000, sampleRate = 44_100, channels = 2, audioCodec = "audio/mpeg"),
        Expected("voice.aac", MediaFileFormat.AAC, MediaType.AUDIO, 3_000, sampleRate = 44_100, channels = 1, audioCodec = "audio/mp4a-latm"),
        Expected("photo.jpg", MediaFileFormat.JPEG, MediaType.IMAGE, 5_000, 1600, 1200),
        Expected("logo.png", MediaFileFormat.PNG, MediaType.IMAGE, 5_000, 800, 800),
    )

    private fun probeAsset(file: String): MediaAsset = runBlocking {
        when (val result = probe.probe(TestMedia.copy(file).toString())) {
            is ProbeResult.Success -> result.asset
            else -> throw AssertionError("$file: $result")
        }
    }

    @Test
    fun probeReadsAllSupportedFormats() {
        for (e in expectations) {
            val asset = probeAsset(e.file)
            Log.i("DeviceTest", "Probe ${e.file}: $asset")
            assertEquals(e.file, e.format, asset.format)
            assertEquals(e.file, e.type, asset.type)
            assertTrue("${e.file} Dauer ${asset.durationUs}", abs(asset.durationUs / 1000 - e.durationMs) <= 150)
            e.width?.let { assertEquals("${e.file} Breite", it, asset.width) }
            e.height?.let { assertEquals("${e.file} Höhe", it, asset.height) }
            e.sampleRate?.let { assertEquals("${e.file} Abtastrate", it, asset.sampleRate) }
            e.channels?.let { assertEquals("${e.file} Kanäle", it, asset.channelCount) }
            e.audioCodec?.let { assertEquals("${e.file} Audio-Codec", it, asset.audioCodec) }
            e.frameRate?.let { expected ->
                val fps = asset.frameRate
                assertNotNull("${e.file} Bildrate", fps)
                assertTrue("${e.file} Bildrate $fps", abs(fps!! - expected) < 0.6f)
            }
            if (e.type == MediaType.VIDEO) {
                assertEquals("video/avc", asset.videoCodec)
                assertTrue(asset.hasAudio)
            }
            assertTrue("${e.file} Dateigröße", (asset.fileSizeBytes ?: 0) > 0)
        }
    }

    @Test
    fun probeRejectsUnsupportedAndBrokenFiles() = runBlocking {
        val mkv = probe.probe(TestMedia.copy("clip.mp4", "film.mkv").toString())
        assertTrue("MKV: $mkv", mkv is ProbeResult.Unsupported)

        val broken = probe.probe(TestMedia.garbage("kaputt.mp4").toString())
        assertTrue("Defekte Datei: $broken", broken is ProbeResult.Unreadable)

        val missing = TestMedia.copy("song.mp3", "weg.mp3")
        File(missing.path!!).delete()
        assertFalse(probe.isAvailable(missing.toString()))
        assertTrue(probe.isAvailable(TestMedia.copy("song.mp3").toString()))
    }

    @Test
    fun thumbnailsAreSmallAndCached() = runBlocking {
        val cacheDir = File(context.cacheDir, "thumbnails-test").apply { deleteRecursively() }
        val thumbnails = AndroidThumbnailProvider(context, cacheDir)
        val size = 320

        for (file in listOf("clip.mp4", "clip.mov", "photo.jpg", "logo.png")) {
            val asset = probeAsset(file)
            val path = thumbnails.thumbnail(asset, size)
            assertNotNull("$file Vorschaubild", path)
            assertEquals("$file aus Cache", path, thumbnails.thumbnail(asset, size))
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path!!, bounds)
            Log.i("DeviceTest", "Thumbnail $file: ${bounds.outWidth}x${bounds.outHeight}, ${File(path).length()} B")
            assertTrue("$file Größe", max(bounds.outWidth, bounds.outHeight) in 1..size)
            when (file) {
                "clip.mov" -> assertTrue("Hochformat bleibt Hochformat", bounds.outHeight > bounds.outWidth)
                "clip.mp4", "photo.jpg" -> assertTrue("Querformat", bounds.outWidth > bounds.outHeight)
            }
            assertTrue("$file klein", File(path).length() < 60_000)
        }

        // Audio ohne Cover liefert kein Bild, aber auch keinen Fehler.
        assertNull(thumbnails.thumbnail(probeAsset("song.mp3"), size))
    }

    @Test
    fun playerPlaysVideoAndAudioFormatsWithSound() = runBlocking {
        for (file in listOf("clip.mp4", "clip.mov", "tone.wav", "song.mp3", "voice.aac")) {
            val asset = probeAsset(file)
            withContext(Dispatchers.Main) {
                val player = Media3PreviewPlayer(context)
                try {
                    player.open(asset, playWhenReady = true)
                    val playing = player.await("$file spielt") { it.isPlaying && it.status == PlayerStatus.READY }
                    assertTrue("$file hat Tonspur", playing.hasAudio)
                    if (asset.type == MediaType.VIDEO) assertTrue("$file hat Bildspur", playing.hasVideo)
                    assertTrue("$file Dauer", abs(playing.durationUs - asset.durationUs) < 300_000)

                    // Die Position läuft nur weiter, wenn die Tonausgabe (Audio-Clock) arbeitet.
                    player.await("$file Position läuft") { it.positionUs >= 700_000 }

                    player.pause()
                    val paused = player.await("$file pausiert") { !it.isPlaying }
                    delay(400)
                    assertTrue("$file steht", abs(player.state.value.positionUs - paused.positionUs) < 80_000)

                    player.seekTo(2_000_000, exact = true)
                    player.await("$file gesprungen") { abs(it.positionUs - 2_000_000) < 120_000 && it.status == PlayerStatus.READY }

                    player.setMuted(true)
                    assertTrue(player.state.value.isMuted)
                    player.setMuted(false)

                    player.play()
                    player.await("$file Ende erreicht", timeoutMs = 6_000) { it.status == PlayerStatus.ENDED }
                    Log.i("DeviceTest", "Wiedergabe $file ok")
                } finally {
                    player.release()
                }
            }
        }
    }

    @Test
    fun brokenFileReportsPlaybackError() = runBlocking {
        val asset = MediaAsset("x", TestMedia.garbage("defekt.mp4").toString(), "defekt", MediaType.VIDEO, 1_000_000)
        withContext(Dispatchers.Main) {
            val player = Media3PreviewPlayer(context)
            try {
                player.open(asset)
                val failed = player.await("Fehler gemeldet") { it.status == PlayerStatus.ERROR }
                assertNotNull(failed.error)
            } finally {
                player.release()
            }
        }
    }

    private suspend fun Media3PreviewPlayer.await(
        what: String,
        timeoutMs: Long = 10_000,
        condition: (PreviewPlayerState) -> Boolean,
    ): PreviewPlayerState = try {
        withTimeout(timeoutMs) { state.first(condition) }
    } catch (e: Exception) {
        throw AssertionError("$what – Zeitüberschreitung, letzter Zustand: ${state.value}", e)
    }
}
