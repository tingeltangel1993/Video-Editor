package com.tingeltangel.videoeditor

import android.graphics.BitmapFactory
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tingeltangel.videoeditor.core.model.Clip
import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.core.model.MediaType
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.ProjectSettings
import com.tingeltangel.videoeditor.core.model.Timeline
import com.tingeltangel.videoeditor.core.model.TimelineOps
import com.tingeltangel.videoeditor.engine.android.AndroidMediaProbe
import com.tingeltangel.videoeditor.engine.android.AndroidThumbnailProvider
import com.tingeltangel.videoeditor.engine.android.AndroidWaveformProvider
import com.tingeltangel.videoeditor.engine.android.MultiTrackAudioEngine
import com.tingeltangel.videoeditor.engine.android.PreviewEditorEngine
import com.tingeltangel.videoeditor.engine.api.ProbeResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs

/**
 * Mehrspur-Engine auf dem Gerät: vier Audiospuren spielen gleichzeitig und unabhängig
 * (stumm/solo/Lautstärke je Spur), dazu echte Wellenformen und Filmstreifen.
 */
@RunWith(AndroidJUnit4::class)
class MultitrackEngineDeviceTest {

    private val context = TestMedia.targetContext
    private val probe = AndroidMediaProbe(context)

    private fun asset(file: String): MediaAsset = runBlocking {
        (probe.probe(TestMedia.copy(file).toString()) as? ProbeResult.Success)?.asset ?: throw AssertionError("Probe $file")
    }

    private fun Timeline.place(trackId: String, asset: MediaAsset, startUs: Long): Timeline =
        TimelineOps.updateTrack(this, trackId) {
            it.copy(clips = it.clips + Clip("c-$trackId-${it.clips.size}", asset.id, asset.name, MediaType.AUDIO, startUs, asset.durationUs))
        }

    @Test
    fun fourAudioTracksPlaySimultaneouslyAndIndependently() = runBlocking {
        val wav = asset("tone.wav")
        val mp3 = asset("song.mp3")
        val aac = asset("voice.aac")
        val mp4 = asset("clip.mp4")
        val timeline = Timeline.default()
            .place("A1", wav, 0)
            .place("A2", mp3, 500_000)
            .place("A3", aac, 0)
            .place("A4", mp4, 1_000_000) // Originalton eines Videos, ohne Bilddekodierung
        var project = Project("p", "Mehrspur", 0, 0, ProjectSettings(), timeline, listOf(wav, mp3, aac, mp4))

        withContext(Dispatchers.Main) {
            val engine = PreviewEditorEngine(context)
            val mixer = engine.audio as MultiTrackAudioEngine
            try {
                engine.playback.load(project)
                engine.audio.load(project)
                assertEquals(setOf("A1", "A2", "A3", "A4"), engine.audio.tracks.value.keys)

                engine.playback.play()
                delay(1_800)
                // Unter Last startet eine Spur ggf. verspätet und wird nachgeführt; nach dem Nachführen
                // puffert sie kurz. Bis zu 1 s warten, bis alle Spuren laufen und synchron sind.
                var clock: Long
                var states: Map<String, com.tingeltangel.videoeditor.engine.api.AudioTrackState>
                val deadline = android.os.SystemClock.uptimeMillis() + 1_000
                while (true) {
                    clock = engine.playback.state.value.positionUs
                    mixer.sync(clock)
                    states = engine.audio.tracks.value
                    val settled = states.values.all { it.isPlaying && abs(it.positionUs - clock) < 250_000 }
                    if (settled || android.os.SystemClock.uptimeMillis() > deadline) break
                    delay(100)
                }
                Log.i("DeviceTest", "Mehrspur bei ${clock / 1000} ms: $states")
                for (id in listOf("A1", "A2", "A3", "A4")) {
                    val state = states.getValue(id)
                    assertTrue("$id spielt", state.isPlaying)
                    assertTrue("$id synchron (${state.positionUs} vs $clock)", abs(state.positionUs - clock) < 250_000)
                    assertEquals("$id volle Lautstärke", 1f, state.volume, 0.001f)
                }

                // A2 stumm: nur A2 wird leise, die anderen laufen unverändert weiter.
                project = project.copy(timeline = TimelineOps.updateTrack(project.timeline, "A2") { it.copy(isMuted = true) })
                engine.audio.load(project)
                var now = engine.audio.tracks.value
                assertFalse(now.getValue("A2").audible)
                assertEquals(0f, now.getValue("A2").volume, 0.001f)
                assertEquals(1f, now.getValue("A1").volume, 0.001f)
                assertTrue("Andere Spuren spielen weiter", now.getValue("A1").isPlaying && now.getValue("A3").isPlaying)

                // A3 solo: nur A3 hörbar.
                project = project.copy(timeline = TimelineOps.updateTrack(project.timeline, "A3") { it.copy(isSolo = true) })
                engine.audio.load(project)
                now = engine.audio.tracks.value
                assertEquals(listOf("A3"), now.values.filter { it.audible }.map { it.trackId })

                // Lautstärke je Spur
                project = project.copy(
                    timeline = TimelineOps.updateTrack(project.timeline, "A3") { it.copy(volume = 0.4f) },
                )
                engine.audio.load(project)
                assertEquals(0.4f, engine.audio.tracks.value.getValue("A3").volume, 0.001f)

                engine.playback.pause()
                delay(200)
                assertTrue("Alle pausiert", engine.audio.tracks.value.values.none { it.isPlaying })

                // Sprung und erneuter Start: alle Spuren setzen an derselben Stelle an.
                engine.playback.seekTo(2_200_000)
                engine.playback.play()
                delay(600)
                val clock2 = engine.playback.state.value.positionUs
                mixer.sync(clock2)
                engine.audio.tracks.value.values.forEach {
                    assertTrue("${it.trackId} nach Sprung (${it.positionUs} vs $clock2)", abs(it.positionUs - clock2) < 250_000)
                }
            } finally {
                engine.release()
            }
        }
    }

    @Test
    fun waveformsAreComputedFromRealAudio() = runBlocking {
        val dir = File(context.cacheDir, "waveforms-test").apply { deleteRecursively() }
        val provider = AndroidWaveformProvider(context, dir)
        for (file in listOf("tone.wav", "song.mp3", "voice.aac", "clip.mp4")) {
            val asset = asset(file)
            val waveform = provider.waveform(asset)
            assertNotNull("$file Wellenform", waveform)
            waveform!!
            val mean = waveform.peaks.map { (it.toInt() and 0xFF) / 255f }.average()
            Log.i("DeviceTest", "Wellenform $file: ${waveform.peaks.size} Werte, Mittel $mean")
            assertTrue("$file Länge ${waveform.peaks.size}", abs(waveform.peaks.size - 150) <= 6)
            // ffmpeg-Sinus mit Amplitude 1/8 ≈ 0,125
            assertTrue("$file Pegel $mean", mean in 0.07..0.2)
            assertSame("$file aus Speicher-Cache", waveform, provider.waveform(asset))
        }
        // Aus dem Datei-Cache (neue Instanz)
        assertNotNull(AndroidWaveformProvider(context, dir).waveform(asset("tone.wav")))
        assertNull("Bild hat keine Wellenform", provider.waveform(asset("photo.jpg")))
    }

    @Test
    fun filmstripsShowDifferentFramesOverTime() = runBlocking {
        val provider = AndroidThumbnailProvider(context, File(context.cacheDir, "strip-test").apply { deleteRecursively() })
        val strip = provider.filmstrip(asset("clip.mp4"), frameCount = 8, frameHeightPx = 90)
        assertNotNull(strip)
        strip!!
        assertEquals(8, strip.frameCount)
        assertEquals(160, strip.frameWidth)
        val bitmap = BitmapFactory.decodeFile(strip.path)
        assertEquals(strip.frameWidth * 8, bitmap.width)
        assertEquals(90, bitmap.height)

        // Erstes und letztes Feld unterscheiden sich (Testbild bewegt sich).
        var diff = 0L
        for (y in 0 until 90 step 3) for (x in 0 until 160 step 3) {
            val a = bitmap.getPixel(x, y)
            val b = bitmap.getPixel(7 * 160 + x, y)
            diff += abs((a shr 16 and 0xFF) - (b shr 16 and 0xFF)) + abs((a shr 8 and 0xFF) - (b shr 8 and 0xFF)) + abs((a and 0xFF) - (b and 0xFF))
        }
        Log.i("DeviceTest", "Filmstreifen-Unterschied: $diff")
        assertTrue("Einzelbilder unterscheiden sich", diff > 20_000)

        assertEquals(1, provider.filmstrip(asset("photo.jpg"), 8, 90)!!.frameCount)
        assertNull(provider.filmstrip(asset("song.mp3"), 8, 90))
    }
}
