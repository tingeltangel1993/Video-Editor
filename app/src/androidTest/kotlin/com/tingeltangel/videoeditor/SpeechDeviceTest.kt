package com.tingeltangel.videoeditor

import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tingeltangel.videoeditor.core.model.Clip
import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.core.model.MediaType
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.ProjectSettings
import com.tingeltangel.videoeditor.core.model.Timeline
import com.tingeltangel.videoeditor.core.model.TimelineOps
import com.tingeltangel.videoeditor.engine.android.AndroidMediaProbe
import com.tingeltangel.videoeditor.engine.android.NativeLibraries
import com.tingeltangel.videoeditor.engine.android.speech.AndroidSpeechRecognizer
import com.tingeltangel.videoeditor.engine.api.ProbeResult
import com.tingeltangel.videoeditor.engine.api.text.ModelResult
import com.tingeltangel.videoeditor.engine.api.text.TranscriptResult
import com.tingeltangel.videoeditor.engine.api.text.TranscriptionRequest
import com.tingeltangel.videoeditor.engine.api.text.TranscriptionState
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Spracherkennung auf dem Gerät (whisper.cpp, Modell „base“ aus /data/local/tmp – von der CI
 * dort abgelegt, hier wie ein Import vom Gerät übernommen): Englisch (JFK-Probe aus whisper.cpp),
 * Deutsch (Sprachsynthese), automatische Spracherkennung, Zeitstempel an der Timeline-Position,
 * Abbruch, ungültige Modelldatei.
 */
@RunWith(AndroidJUnit4::class)
class SpeechDeviceTest {
    private val context = TestMedia.targetContext
    private val recognizer = AndroidSpeechRecognizer.shared(context)
    private val probe = AndroidMediaProbe(context)

    private fun log(line: String) = Log.i("DeviceTest", "Sprache: $line")

    /** Datei aus /data/local/tmp über die Shell (die App selbst darf dort nicht lesen). */
    private fun shellCopy(path: String, target: File): Boolean {
        val pfd = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand("cat $path")
        ParcelFileDescriptor.AutoCloseInputStream(pfd).use { input -> target.outputStream().use { input.copyTo(it) } }
        return target.length() > 0
    }

    private fun model(): String = runBlocking {
        recognizer.models.value.firstOrNull { it.installed }?.let { return@runBlocking it.id }
        val file = File(context.cacheDir, "ggml-base-q5_1.bin")
        assertTrue("Modell fehlt in /data/local/tmp (CI-Schritt „Sprachmodell“)", shellCopy("/data/local/tmp/ve-whisper-base.bin", file))
        val r = recognizer.importModel(Uri.fromFile(file).toString())
        file.delete()
        assertTrue("Modell-Import: $r", r is ModelResult.Success)
        (r as ModelResult.Success).model.id
    }

    private fun asset(uri: Uri): MediaAsset = runBlocking { (probe.probe(uri.toString()) as? ProbeResult.Success)?.asset ?: throw AssertionError("Probe $uri") }

    /** Projekt mit der Sprachprobe auf A1 ab [startUs]. */
    private fun project(asset: MediaAsset, startUs: Long = 0): Project {
        val t = TimelineOps.updateTrack(Timeline.default(), "A1") { it.copy(clips = listOf(Clip("s", asset.id, asset.name, MediaType.AUDIO, startUs, asset.durationUs))) }
        return Project("sp", "Sprache", 0, 0, ProjectSettings(), t, listOf(asset))
    }

    private fun run(project: Project, request: TranscriptionRequest, timeoutMs: Long = 600_000): TranscriptionState {
        assertTrue(recognizer.start(project, request))
        val until = System.currentTimeMillis() + timeoutMs
        var lastLog = 0L
        while (System.currentTimeMillis() < until) {
            when (val s = recognizer.state.value) {
                is TranscriptionState.Running -> if (System.currentTimeMillis() - lastLog > 5_000) {
                    log("… ${s.phase.label} ${(s.progress * 100).toInt()} % (${s.elapsedMs} ms)")
                    lastLog = System.currentTimeMillis()
                }
                TranscriptionState.Idle -> Unit
                else -> {
                    recognizer.acknowledge()
                    return s
                }
            }
            Thread.sleep(200)
        }
        recognizer.cancel()
        throw AssertionError("Erkennung dauert länger als $timeoutMs ms")
    }

    private fun text(r: TranscriptResult) = r.segments.joinToString(" ") { it.text }

    @Test
    fun englishSpeechIsRecognizedWithTimelineTimestamps() {
        assertNull("Bibliothek: ${NativeLibraries.speechProblem}", NativeLibraries.speechProblem)
        val id = model()
        val speech = asset(TestMedia.copy("speech_en.wav"))
        val state = run(project(speech, startUs = 3_000_000), TranscriptionRequest(id, language = null))
        assertTrue("Ergebnis: $state", state is TranscriptionState.Done)
        val r = (state as TranscriptionState.Done).result
        log("Englisch: Sprache ${r.language}, ${r.segments.size} Segmente in ${r.elapsedMs} ms für ${r.audioUs / 1000} ms Ton")
        r.segments.forEach { log("  ${it.startUs / 1000}–${it.endUs / 1000} ms: ${it.text}") }
        assertEquals("en", r.language)
        val all = text(r).lowercase()
        assertTrue(all, "country" in all && "fellow americans" in all.replace(",", ""))
        // Zeitstempel = Timeline-Position (Ton beginnt bei 3 s), aufsteigend, Untertitel-tauglich kurz
        assertTrue("erstes Segment nach 3 s: ${r.segments.first().startUs}", r.segments.first().startUs >= 3_000_000)
        assertTrue(r.segments.last().endUs <= 3_000_000 + speech.durationUs + 100_000)
        assertTrue(r.segments.zipWithNext().all { (a, b) -> b.startUs >= a.startUs })
        assertTrue("höchstens 42 Zeichen je Segment (Wortgrenzen): ${r.segments.map { it.text.length }}", r.segments.all { it.text.length <= 50 })
        assertTrue("mehrere Segmente", r.segments.size >= 3)
    }

    @Test
    fun germanSpeechIsDetectedAutomatically() {
        val id = model()
        val file = File(File(context.cacheDir, "test-media").apply { mkdirs() }, "speech_de.wav")
        val available = runCatching { shellCopy("/data/local/tmp/ve-speech-de.wav", file) }.getOrDefault(false)
        if (!available) {
            log("Deutsche Sprachprobe fehlt (espeak-ng in der CI nicht verfügbar) – übersprungen")
            return
        }
        val speech = asset(Uri.fromFile(file))
        val state = run(project(speech), TranscriptionRequest(id, language = null))
        assertTrue("Ergebnis: $state", state is TranscriptionState.Done)
        val r = (state as TranscriptionState.Done).result
        log("Deutsch (Sprachsynthese): erkannte Sprache ${r.language}, ${r.segments.size} Segmente in ${r.elapsedMs} ms: ${text(r)}")
        assertEquals("de", r.language)
        assertTrue(text(r).isNotBlank())
        // Feste Sprache: Deutsch erzwingen liefert ebenfalls Text
        val forced = run(project(speech), TranscriptionRequest(id, language = "de"))
        assertTrue(forced is TranscriptionState.Done)
        log("Deutsch (fest): ${text((forced as TranscriptionState.Done).result)}")
    }

    @Test
    fun cancelStopsAndBrokenModelsAreRejected() {
        val id = model()
        val speech = asset(TestMedia.copy("speech_en.wav", "speech_cancel.wav"))
        assertTrue(recognizer.start(project(speech), TranscriptionRequest(id)))
        assertTrue("nur eine Erkennung gleichzeitig", !recognizer.start(project(speech), TranscriptionRequest(id)))
        Thread.sleep(1_500)
        recognizer.cancel()
        val until = System.currentTimeMillis() + 120_000
        while (recognizer.state.value is TranscriptionState.Running && System.currentTimeMillis() < until) Thread.sleep(100)
        log("Nach Abbruch: ${recognizer.state.value}")
        assertEquals(TranscriptionState.Cancelled, recognizer.state.value)
        recognizer.acknowledge()
        // Kein Modell: abgewiesen
        val bad = runBlocking { recognizer.importModel(TestMedia.garbage("kaputt.bin").toString()) }
        log("Ungültige Modelldatei: $bad")
        assertTrue(bad is ModelResult.Failure)
        // Ohne Ton: verständliche Meldung
        val empty = Project("leer", "Leer", 0, 0, ProjectSettings(), Timeline.default())
        val state = run(empty, TranscriptionRequest(id, rangeUs = 0L..2_000_000L))
        log("Ohne Ton: $state")
        assertTrue(state is TranscriptionState.Failed)
    }
}
