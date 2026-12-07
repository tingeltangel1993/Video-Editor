package com.tingeltangel.videoeditor

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tingeltangel.videoeditor.core.model.Clip
import com.tingeltangel.videoeditor.core.model.ClipEdits
import com.tingeltangel.videoeditor.core.model.FrameRate
import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.core.model.MediaType
import com.tingeltangel.videoeditor.core.model.ProjectSettings
import com.tingeltangel.videoeditor.core.model.Timecode
import com.tingeltangel.videoeditor.core.model.Timeline
import com.tingeltangel.videoeditor.core.model.TimelineOps
import com.tingeltangel.videoeditor.core.model.TrackType
import com.tingeltangel.videoeditor.core.model.TrimEdge
import com.tingeltangel.videoeditor.engine.api.ProbeResult
import com.tingeltangel.videoeditor.feature.editor.EditorTool
import com.tingeltangel.videoeditor.feature.editor.EditorViewModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/**
 * Prüft alle Schnittfunktionen über das echte EditorViewModel – mit echter Engine, echtem
 * Projektspeicher und echten Mediendateien. Jede Bearbeitung muss gespeichert werden und
 * rückgängig gemacht werden können. Bildrate 30 fps.
 *
 * Ausgangslage: Strand (MP4, 3,023 s) auf V1+A1 ab 0, Hochkant (MOV, 3,021 s) auf V1+A1 direkt
 * dahinter, Musik (MP3, 3,03 s) auf A2 ab 0.
 */
@RunWith(AndroidJUnit4::class)
class EditingViewModelDeviceTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val container get() = (TestMedia.targetContext.applicationContext as VideoEditorApplication).container
    private val fps = FrameRate.FPS_30
    private val frameUs = fps.frameDurationUs

    private fun asset(source: String, name: String): MediaAsset = runBlocking {
        val result = container.mediaServices.probe.probe(TestMedia.copy(source, name).toString())
        (result as? ProbeResult.Success)?.asset ?: throw AssertionError("Import $name: $result")
    }

    private fun withEditor(block: Editor.() -> Unit) {
        val strand = asset("clip.mp4", "Strand.mp4")
        val hochkant = asset("clip.mov", "Hochkant.mov")
        val musik = asset("song.mp3", "Musik.mp3")
        var counter = 0
        val id = { "c${counter++}" }
        var timeline = Timeline.default()
        timeline = TimelineOps.appendAsset(timeline, strand, id)
        timeline = TimelineOps.appendAsset(timeline, hochkant, id)
        timeline = TimelineOps.updateTrack(timeline, "A2") {
            it.copy(clips = listOf(Clip("musik", musik.id, musik.name, MediaType.AUDIO, 0, musik.durationUs)))
        }
        val projectId = runBlocking {
            val repository = container.projectRepository
            val project = repository.createProject("E2E Schnitt VM", ProjectSettings())
            repository.saveProject(project.copy(timeline = timeline, mediaPool = listOf(strand, hochkant, musik)).revised())
            project.id
        }
        lateinit var vm: EditorViewModel
        instrumentation.runOnMainSync {
            vm = EditorViewModel(projectId, container.projectRepository, container.engineFactory.create(), container.mediaServices)
        }
        val editor = Editor(vm, projectId)
        editor.waitUntil("Projekt geladen") { vm.uiState.value.project != null }
        try {
            editor.block()
        } finally {
            instrumentation.runOnMainSync { vm.pause() }
        }
    }

    inner class Editor(val vm: EditorViewModel, private val projectId: String) {
        val timeline: Timeline get() = vm.uiState.value.project!!.timeline
        val selection: Set<String> get() = vm.uiState.value.selectedClipIds

        fun main(action: EditorViewModel.() -> Unit) = instrumentation.runOnMainSync { vm.action() }

        fun clip(trackId: String, index: Int): Clip = timeline.track(trackId)!!.clips[index]

        fun waitUntil(what: String, timeoutMs: Long = 5_000, condition: () -> Boolean) {
            val end = System.currentTimeMillis() + timeoutMs
            while (!condition()) {
                if (System.currentTimeMillis() > end) throw AssertionError("Zeitüberschreitung: $what")
                Thread.sleep(20)
            }
        }

        /** Der gespeicherte Stand muss dem angezeigten entsprechen. */
        fun assertSaved() = waitUntil("gespeichert") {
            runBlocking { container.projectRepository.getProject(projectId) }?.timeline == timeline
        }

        fun aligned(us: Long) = Timecode.frameStartUs(Timecode.frameIndex(us, fps), fps) == us
    }

    @Test
    fun selectionSingleMultiLinkedAndAll() = withEditor {
        val strandV = clip("V1", 0)
        val strandA = clip("A1", 0)
        val hochV = clip("V1", 1)
        main { tapClip(strandV.id) }
        assertEquals("Verknüpfte Auswahl nimmt den Ton mit", setOf(strandV.id, strandA.id), selection)
        main { tapClip(hochV.id) }
        assertEquals("Tippen ersetzt die Auswahl", 2, selection.size)
        assertTrue(hochV.id in selection)

        main { toggleMultiSelect() }
        main { tapClip(strandV.id) }
        main { tapClip("musik") }
        assertEquals("Mehrfachauswahl", 5, selection.size)
        main { tapClip(hochV.id) }
        assertEquals("Erneutes Tippen entfernt Clip samt Ton", setOf(strandV.id, strandA.id, "musik"), selection)
        main { tapClip(null) }
        assertEquals("Tippen ins Leere behält Mehrfachauswahl", 3, selection.size)

        main { toggleLinkedSelection() }
        main { clearSelection() }
        main { tapClip(strandV.id) }
        assertEquals("Ohne Verknüpfung nur das Bild", setOf(strandV.id), selection)
        main { selectAll() }
        assertEquals(5, selection.size)
        main { toggleMultiSelect() }
        main { tapClip(null) }
        assertTrue(selection.isEmpty())
        Log.i("DeviceTest", "Auswahl: einzeln, mehrfach, verknüpft, alle – OK")
    }

    @Test
    fun moveGroupAndToOtherTracksWithUndoRedo() = withEditor {
        val original = timeline
        val hochV = clip("V1", 1)
        main { tapClip(hochV.id) }
        val group = selection
        // Hochkant samt Ton 1 s später und zwei Videospuren höher (V3); der Ton bleibt auf A1.
        main { moveClips(group, 1_000_000, 2, TrackType.VIDEO) }
        assertEquals(hochV.startUs + 1_000_000, timeline.findClip(hochV.id)!!.startUs)
        assertEquals("V3", timeline.trackOf(hochV.id)!!.id)
        assertEquals("A1", timeline.trackOf(group.first { it != hochV.id })!!.id)
        assertSaved()

        // Kollision wird abgelehnt
        val before = timeline
        main { moveClips(setOf("musik"), 0, -1, TrackType.AUDIO) } // A2 → A1 (dort liegt Ton)
        assertEquals(before, timeline)

        // Nur Musik eine Audiospur tiefer: Audio unabhängig vom Video
        main { moveClips(setOf("musik"), 500_000, 1, TrackType.AUDIO) }
        assertEquals("A3", timeline.trackOf("musik")!!.id)

        main { undo() }
        main { undo() }
        assertEquals(original, timeline)
        assertFalse(vm.uiState.value.canUndo)
        main { redo() }
        main { redo() }
        assertEquals("V3", timeline.trackOf(hochV.id)!!.id)
        assertEquals("A3", timeline.trackOf("musik")!!.id)
        assertSaved()
    }

    @Test
    fun trimFrameAccurateWithinSourceAndLinked() = withEditor {
        val hochV = clip("V1", 1)
        main { tapClip(hochV.id) }
        val group = selection
        main { trimClips(group, TrimEdge.END, -1_000_123) }
        val shortened = group.map { timeline.findClip(it)!! }
        shortened.forEach { assertTrue("Ende auf Bildgrenze", aligned(it.endUs)) }
        assertEquals("Bild und Ton gleich lang", 1, shortened.map { it.durationUs }.distinct().size)
        assertTrue(abs(shortened[0].endUs - (hochV.endUs - 1_000_123)) <= frameUs / 2 + 1)

        main { trimClips(group, TrimEdge.START, 500_000) }
        val trimmed = timeline.findClip(hochV.id)!!
        assertTrue(aligned(trimmed.startUs))
        assertEquals("Quell-In wandert mit", trimmed.startUs - hochV.startUs, trimmed.sourceInUs)

        // Über die Quelldatei hinaus verlängern geht nur bis zu ihrem Ende
        main { trimClips(group, TrimEdge.END, 10_000_000) }
        val extended = timeline.findClip(hochV.id)!!
        assertEquals("Ende = Quellende", 3_021_000L, extended.sourceInUs + extended.durationUs)
        // Nach vorne nicht in Strand hinein
        main { trimClips(group, TrimEdge.START, -10_000_000) }
        assertEquals(clip("V1", 0).endUs, timeline.findClip(hochV.id)!!.startUs)
        assertEquals(0L, timeline.findClip(hochV.id)!!.sourceInUs)

        // Ohne verknüpfte Auswahl: nur der Ton wird getrimmt
        main { toggleLinkedSelection() }
        val hochA = group.first { it != hochV.id }
        val videoBefore = timeline.findClip(hochV.id)!!
        main { trimClips(vm.trimGroup(hochA), TrimEdge.END, -1_500_000) }
        assertEquals(videoBefore, timeline.findClip(hochV.id))
        assertTrue(timeline.findClip(hochA)!!.durationUs < videoBefore.durationUs)
        assertSaved()
        Log.i("DeviceTest", "Trim: ${timeline.findClip(hochV.id)} / ${timeline.findClip(hochA)}")
    }

    @Test
    fun splitAtPlayheadIsFrameAccurate() = withEditor {
        val strandV = clip("V1", 0)
        main { seekTo(1_234_567) }
        val playhead = vm.playback.value.positionUs
        assertTrue("Abspielkopf auf Bildgrenze ($playhead)", aligned(playhead))
        main { tapClip(strandV.id) }
        main { onToolSelected(EditorTool.SPLIT) }
        assertEquals(3, timeline.track("V1")!!.clips.size)
        assertEquals(3, timeline.track("A1")!!.clips.size)
        val (left, right) = clip("V1", 0) to clip("V1", 1)
        assertEquals(playhead, left.endUs)
        assertEquals(playhead, right.startUs)
        assertEquals(playhead, right.sourceInUs)
        assertEquals("Musik nicht geteilt (nicht ausgewählt)", 1, timeline.track("A2")!!.clips.size)

        // Ohne Auswahl teilt „Teilen“ alles unter dem Abspielkopf
        main { clearSelection() }
        main { seekTo(2_000_000) }
        main { splitAtPlayhead() }
        assertEquals(4, timeline.track("V1")!!.clips.size)
        assertEquals(2, timeline.track("A2")!!.clips.size)
        assertSaved()
    }

    @Test
    fun deleteAndRippleDelete() = withEditor {
        val strandV = clip("V1", 0)
        val hochV = clip("V1", 1)
        main { tapClip(strandV.id) }
        main { onToolSelected(EditorTool.RIPPLE_DELETE) }
        assertNull(timeline.findClip(strandV.id))
        assertEquals("Hochkant rückt auf 0", 0L, timeline.findClip(hochV.id)!!.startUs)
        assertEquals("Ton rückt mit", 0L, clip("A1", 0).startUs)
        assertEquals("Musik (andere Spur) bleibt", 0L, timeline.findClip("musik")!!.startUs)
        assertTrue(selection.isEmpty())

        main { undo() }
        main { tapClip(strandV.id) }
        main { onToolSelected(EditorTool.DELETE) }
        assertNull(timeline.findClip(strandV.id))
        assertEquals("Normales Löschen lässt die Lücke", hochV.startUs, timeline.findClip(hochV.id)!!.startUs)
        assertSaved()
    }

    @Test
    fun copyPasteDuplicate() = withEditor {
        val strandV = clip("V1", 0)
        main { tapClip(strandV.id) }
        main { onToolSelected(EditorTool.COPY) }
        assertTrue(vm.uiState.value.hasClipboard)
        main { jumpToEnd() }
        main { onToolSelected(EditorTool.PASTE) }
        val pasted = selection
        assertEquals(2, pasted.size)
        val end = clip("V1", 1).endUs
        pasted.forEach { assertEquals("Einfügen am Ende auf der nächsten Bildgrenze", ClipEdits.ceilToFrame(end, fps), timeline.findClip(it)!!.startUs) }
        assertEquals(setOf("V1", "A1"), pasted.map { timeline.trackOf(it)!!.id }.toSet())
        val pastedClips = pasted.map { timeline.findClip(it)!! }
        assertNotNull(pastedClips[0].linkId)
        assertEquals("Eingefügte Kopie bleibt verknüpft", pastedClips[0].linkId, pastedClips[1].linkId)
        assertNotEquals(strandV.linkId, pastedClips[0].linkId)

        // Duplizieren: direkt hinter die Auswahl (auf Bildgrenze)
        main { onToolSelected(EditorTool.DUPLICATE) }
        val duplicates = selection.map { timeline.findClip(it)!! }
        assertEquals(2, duplicates.size)
        val expected = pastedClips.maxOf { it.endUs }
        duplicates.forEach {
            assertTrue("Duplikat beginnt am Ende (${it.startUs} vs $expected)", it.startUs >= expected && it.startUs - expected < frameUs + 1)
        }
        assertEquals(4, timeline.track("V1")!!.clips.size)

        // Einfügen an belegter Stelle weicht auf freie Spuren aus
        main { seekTo(0) }
        main { onToolSelected(EditorTool.PASTE) }
        val fallback = selection.map { timeline.trackOf(it)!!.id }.toSet()
        assertEquals(setOf("V2", "A3"), fallback)
        assertSaved()
    }

    @Test
    fun nudgeTrimToPlayheadAndLinking() = withEditor {
        val hochV = clip("V1", 1)
        main { tapClip("musik") }
        main { onToolSelected(EditorTool.NUDGE_FORWARD) }
        assertEquals(Timecode.frameStartUs(1, fps), timeline.findClip("musik")!!.startUs)
        main { onToolSelected(EditorTool.NUDGE_BACK) }
        assertEquals(0L, timeline.findClip("musik")!!.startUs)

        // Anfang/Ende bis zum Abspielkopf
        main { tapClip(hochV.id) }
        main { seekTo(4_000_000) }
        main { onToolSelected(EditorTool.TRIM_START) }
        assertEquals(4_000_000L, timeline.findClip(hochV.id)!!.startUs)
        assertEquals(4_000_000L - hochV.startUs, timeline.findClip(hochV.id)!!.sourceInUs)
        main { seekTo(5_000_000) }
        main { onToolSelected(EditorTool.TRIM_END) }
        assertEquals(1_000_000L, timeline.findClip(hochV.id)!!.durationUs)
        assertEquals("Ton gleich mitgetrimmt", 1_000_000L, selection.map { timeline.findClip(it)!!.durationUs }.distinct().single())

        // Verknüpfung lösen → Bild und Ton einzeln bearbeitbar
        main { onToolSelected(EditorTool.LINK) }
        assertNull(timeline.findClip(hochV.id)!!.linkId)
        main { tapClip(hochV.id) }
        assertEquals(setOf(hochV.id), selection)
        main { onToolSelected(EditorTool.NUDGE_FORWARD) }
        val audio = timeline.track("A1")!!.clips.first { it.assetId == hochV.assetId }
        assertNotEquals("Bild bewegt sich allein", audio.startUs, timeline.findClip(hochV.id)!!.startUs)

        // Wieder verknüpfen (Mehrfachauswahl Bild + Ton)
        main { toggleMultiSelect() }
        main { tapClip(audio.id) }
        main { onToolSelected(EditorTool.LINK) }
        assertNotNull(timeline.findClip(hochV.id)!!.linkId)
        assertEquals(timeline.findClip(hochV.id)!!.linkId, timeline.findClip(audio.id)!!.linkId)
        assertSaved()
    }

    @Test
    fun undoRedoWholeEditingSession() = withEditor {
        val original = timeline
        val strandV = clip("V1", 0)
        main { tapClip(strandV.id) }
        main { seekTo(1_000_000) }
        main { splitAtPlayhead() }
        main { trimClips(selection, TrimEdge.START, 200_000) }
        main { onToolSelected(EditorTool.DUPLICATE) }
        main { onToolSelected(EditorTool.RIPPLE_DELETE) }
        main { tapClip("musik") }
        main { nudgeSelection(3) }
        val final = timeline
        repeat(5) { main { undo() } }
        assertEquals("Fünfmal rückgängig = Ausgangslage", original, timeline)
        repeat(5) { main { redo() } }
        assertEquals("Fünfmal wiederholen = Endstand", final, timeline)
        assertSaved()
        Log.i("DeviceTest", "Undo/Redo über 5 Schritte – OK")
    }
}
