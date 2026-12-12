package com.tingeltangel.videoeditor.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Entwurf der Maskenbearbeitung („Maske erstellen“ mit Vorschau und Häkchen): Der Entwurf ist vom
 * Projekt getrennt, Vorschau und Übernehmen ergeben denselben Clip, die Bearbeitungsansicht zeigt
 * das unveränderte Originalbild, Verwerfen lässt die bestätigte Maske stehen.
 */
class MaskDraftTest {
    private val asset = MediaAsset("a", "file://v.mp4", "Video", MediaType.VIDEO, 10_000_000, width = 1920, height = 1080)
    private val aspect = 16f / 9f

    private fun timeline(): Pair<Timeline, String> {
        var n = 0
        val t = TimelineOps.appendAsset(Timeline.default(), asset) { "c${n++}" }
        return t to t.track("V1")!!.clips.first().id
    }

    /** Bearbeitung wie im Editor: auf der Timeline „Projekt + Entwurf“ rechnen, Ergebnis zurück in den Entwurf. */
    private fun edit(project: Timeline, draft: MaskDraft, change: (Timeline) -> Timeline?): MaskDraft {
        val working = MaskDrafts.apply(project, draft)!!
        return MaskDrafts.extract(change(working)!!, draft.clipId)!!
    }

    @Test
    fun captureAndApplyRoundTripLeavesEverythingElseAlone() {
        var (t, c) = timeline()
        // Clip mit Farbe, Transformation, eigener Position-Animation und einer Maske samt Keyframe
        t = TimelineOps.updateTrack(t, "V1") { track ->
            track.copy(clips = track.clips.map { it.copy(look = it.look.copy(transform = ClipTransform(scale = 0.5f, positionX = 0.2f), adjust = ColorAdjustments(mapOf("exposure" to 0.4f)))) })
        }
        t = KeyframeEdits.setKey(t, c, AnimTarget.POSITION, 0, 0.1f, 0f)!!
        t = MaskEdits.add(t, c, MaskEdits.create(MaskShape.CIRCLE, "m1", aspect, emptyList()))!!
        t = KeyframeEdits.setKey(t, c, AnimTarget.mask(AnimProperty.MASK_POSITION, "m1"), 1_000_000, 0.2f, 0.1f)!!
        val clip = t.findClip(c)!!
        val draft = MaskDrafts.capture(clip)
        assertEquals(1, draft.masks.size)
        assertEquals(setOf("mask:m1:pos"), draft.keyframes.keys)
        // Unveränderter Entwurf: derselbe Clip
        assertSame(clip, MaskDrafts.applyTo(clip, draft))
        // Leerer Entwurf entfernt nur Masken und Masken-Keyframes
        val cleared = MaskDrafts.applyTo(clip, MaskDraft(c))
        assertTrue(cleared.look.masks.isEmpty())
        assertEquals(setOf(AnimProperty.POSITION.key), cleared.keyframes.keys)
        assertEquals(clip.look.transform, cleared.look.transform)
        assertEquals(clip.look.adjust, cleared.look.adjust)
        assertFalse(MaskDrafts.changed(draft, draft))
        assertTrue(MaskDrafts.changed(MaskDraft(c), draft))
    }

    @Test
    fun draftEditsNeverTouchTheProjectUntilApplied() {
        val (project, c) = timeline()
        val base = MaskDrafts.extract(project, c)!!
        // Zeichnen, Form ändern, Keyframe setzen – alles nur im Entwurf
        var draft = edit(project, base) { MaskEdits.add(it, c, MaskEdits.create(MaskShape.RECTANGLE, "m1", aspect, emptyList())) }
        draft = edit(project, draft) { MaskEdits.edit(it, c, "m1", 0) { m -> m.copy(points = m.points.mapIndexed { i, p -> if (i == 2) p.copy(x = 0.8f, y = 0.7f) else p }) } }
        draft = edit(project, draft) { KeyframeEdits.addAt(it, c, AnimTarget.mask(AnimProperty.MASK_POSITION, "m1"), 0) }
        draft = edit(project, draft) { MaskEdits.add(it, c, MaskEdits.create(MaskShape.FREEHAND, "m2", aspect, emptyList())) }
        draft = edit(project, draft) { MaskEdits.addStroke(it, c, "m2", 0, listOf(-0.4f, 0f, 0.4f, 0f), 0.05f, erase = false) }
        assertEquals(2, draft.masks.size)
        assertEquals(1, draft.masks[1].strokes.size)
        assertTrue(MaskDrafts.changed(draft, base))
        // Projekt (Speichern, Export, normale Vorschau) unverändert
        assertTrue(project.findClip(c)!!.look.masks.isEmpty())
        assertTrue(project.findClip(c)!!.keyframes.isEmpty())
        // Erst Übernehmen schreibt den Entwurf in den Clip
        val applied = MaskDrafts.apply(project, draft)!!
        assertEquals(draft.masks, applied.findClip(c)!!.look.masks)
        assertEquals(draft.keyframes, applied.findClip(c)!!.keyframes)
        // Verwerfen = Ausgangsstand: nichts ändert sich
        assertEquals(project, MaskDrafts.apply(project, base))
    }

    @Test
    fun existingMaskStaysActiveWhileANewVersionIsDrafted() {
        var (project, c) = timeline()
        project = MaskEdits.add(project, c, MaskEdits.create(MaskShape.CIRCLE, "old", aspect, emptyList()))!!
        val confirmed = project.findClip(c)!!.look.masks
        val base = MaskDrafts.extract(project, c)!!
        var draft = edit(project, base) { MaskEdits.remove(it, c, "old") }
        draft = edit(project, draft) { MaskEdits.add(it, c, MaskEdits.create(MaskShape.SQUARE, "new", aspect, emptyList())) }
        assertEquals(listOf("new"), draft.masks.map { it.id })
        // Die bisher aktive Maske bleibt, bis der Entwurf bestätigt wird
        assertEquals(confirmed, project.findClip(c)!!.look.masks)
        assertEquals(listOf("new"), MaskDrafts.apply(project, draft)!!.findClip(c)!!.look.masks.map { it.id })
    }

    @Test
    fun previewAndConfirmedClipAreIdenticalForAnimatedMasksOnEveryFrame() {
        val (project, c) = timeline()
        val base = MaskDrafts.extract(project, c)!!
        var draft = edit(project, base) { MaskEdits.add(it, c, MaskEdits.create(MaskShape.ELLIPSE, "m1", aspect, emptyList())) }
        val pos = AnimTarget.mask(AnimProperty.MASK_POSITION, "m1")
        val size = AnimTarget.mask(AnimProperty.MASK_SIZE, "m1")
        // Dynamische Maske: wandert und wächst über den Clip
        draft = edit(project, draft) { KeyframeEdits.setKey(it, c, pos, 0, -0.5f, 0f) }
        draft = edit(project, draft) { KeyframeEdits.setKey(it, c, pos, 8_000_000, 0.5f, 0.2f) }
        draft = edit(project, draft) { KeyframeEdits.setKey(it, c, size, 0, 0.3f, 0.2f) }
        draft = edit(project, draft) { KeyframeEdits.setKey(it, c, size, 8_000_000, 0.9f, 0.6f) }
        // Vorschau (Timeline „Projekt + Entwurf“) und der Clip, den „Übernehmen“ ins Projekt schreibt
        val preview = MaskDrafts.apply(project, draft)!!.findClip(c)!!
        val confirmed = MaskDrafts.applyTo(project.findClip(c)!!, draft)
        var previous: ClipMask? = null
        for (frame in 0..200 step 7) {
            val us = frame * 40_000L
            val a = preview.lookAt(us).masks.single()
            assertEquals(a, confirmed.lookAt(us).masks.single())
            // Die Maske ändert sich wirklich von Bild zu Bild
            previous?.let { assertNotEquals(it.centerX, a.centerX) }
            previous = a
        }
        assertEquals(-0.5f, preview.lookAt(0).masks.single().centerX, 1e-5f)
        assertEquals(0.5f, preview.lookAt(8_000_000).masks.single().centerX, 1e-5f)
        assertEquals(0f, preview.lookAt(4_000_000).masks.single().centerX, 1e-4f)
    }

    @Test
    fun editViewShowsTheWholeUnchangedOriginalAlone() {
        var (t, c) = timeline()
        val other = MediaAsset("b", "file://b.png", "Bild", MediaType.IMAGE, 0, width = 800, height = 800)
        // Darüber ein Bild auf V2 und ein Text, der Clip selbst verkleinert, gedreht, eingefärbt,
        // maskiert, freigestellt und mit Übergang
        t = TimelineOps.updateTrack(t, "V2") { it.copy(clips = listOf(Clip("over", other.id, "Bild", MediaType.IMAGE, 0, 5_000_000))) }
        t = TextEdits.addText(t, "Titel", 0, durationUs = 2_000_000) { "txt" }.first
        t = TimelineOps.updateTrack(t, "V1") { track ->
            track.copy(clips = track.clips.map {
                it.copy(
                    look = it.look.copy(transform = ClipTransform(scale = 0.4f, rotation = 20f, opacity = 0.5f), adjust = ColorAdjustments(mapOf("exposure" to 1f))),
                    transitionIn = Transition(TransitionType.FADE_IN),
                    cutout = Cutout(target = CutoutTarget(CutoutCategory.PERSON, "Person 1", 0, 0, listOf(0f, 0f, 1f, 1f))),
                )
            })
        }
        t = KeyframeEdits.setKey(t, c, AnimTarget.SCALE, 0, 0.3f)!!
        t = MaskEdits.add(t, c, MaskEdits.create(MaskShape.CIRCLE, "m1", aspect, emptyList()))!!
        val view = MaskDrafts.editView(t, c)!!
        val shown = view.findClip(c)!!
        assertTrue(shown.look.masks.isEmpty())
        assertTrue(shown.look.isNeutral && shown.look.transform.isNeutral)
        assertTrue(shown.keyframes.isEmpty())
        assertNull(shown.transitionIn)
        assertFalse(shown.cutout!!.enabled)
        // Lage, Länge und Quelle bleiben (bildgenaue Zuordnung)
        assertEquals(t.findClip(c)!!.startUs, shown.startUs)
        assertEquals(t.findClip(c)!!.durationUs, shown.durationUs)
        assertEquals(t.findClip(c)!!.sourceInUs, shown.sourceInUs)
        // Nichts darüber oder darunter: andere Bild- und Textspuren ausgeblendet, nur der Clip auf seiner Spur
        assertEquals(listOf(c), view.videoLayersAt(1_000_000).map { it.id })
        view.tracks.filter { it.type != TrackType.AUDIO && it.id != "V1" }.forEach { assertFalse(it.id, it.isVisible) }
        assertEquals(listOf(c), view.track("V1")!!.clips.map { it.id })
        // Das Projekt selbst bleibt unverändert
        assertEquals(1, t.findClip(c)!!.look.masks.size)
        assertNull(MaskDrafts.editView(t, "fehlt"))
        assertNull(MaskDrafts.apply(t, MaskDraft("fehlt")))
    }
}
