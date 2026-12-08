package com.tingeltangel.videoeditor.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LookStudioTest {
    private fun video(id: String, seconds: Long = 10) =
        MediaAsset(id, "content://v/$id", id, MediaType.VIDEO, seconds * 1_000_000, width = 1920, height = 1080, frameRate = 30f, hasAudio = false)

    private fun timeline(): Timeline {
        var n = 0
        var t = TimelineOps.appendAsset(Timeline.default(), video("a", 4), { "c${n++}" })
        t = TimelineOps.appendAsset(t, video("b", 3), { "c${n++}" })
        // Überlagerung auf V2 von 1 s bis 2 s
        t = TimelineOps.updateTrack(t, "V2") { it.copy(clips = listOf(Clip("over", "b", "Titel", MediaType.VIDEO, 1_000_000, 1_000_000))) }
        return t
    }

    private val graded = ClipLook(
        adjust = ColorAdjustments().with(ColorParam.CONTRAST, 30f).with(ColorParam.SATURATION, -100f),
        lut = LutSelection("builtin:teal-orange", "Teal & Orange", 0.5f),
        effects = listOf(VideoEffect("g", VideoEffectType.GLOW)),
        transform = ClipTransform(scale = 1.2f, rotation = 5f),
    )

    @Test
    fun originalKeepsTheTransformButDropsColourAndEffects() {
        val original = LookStudioOps.originalLook(graded)
        assertTrue(original.isColorNeutral)
        assertTrue(original.effects.isEmpty())
        assertEquals("Lage und Größe bleiben (kein Springen im Vergleich)", graded.transform, original.transform)

        val t = TimelineOps.updateTrack(timeline(), "V1") { tr -> tr.copy(clips = tr.clips.map { it.copy(look = graded) }) }
        val first = t.track("V1")!!.clips.first().id
        val o = LookStudioOps.original(t, setOf(first))
        assertTrue(o.findClip(first)!!.look.isColorNeutral)
        assertEquals("andere Clips unverändert", graded, o.track("V1")!!.clips[1].look)
    }

    @Test
    fun soloShowsOnlyTheEditedClipEvenWhenCovered() {
        val t = timeline()
        val first = t.track("V1")!!.clips.first()
        assertTrue("bei 1,5 s liegt V2 darüber", LookStudioOps.isCovered(t, first.id, 1_500_000))
        assertFalse(LookStudioOps.isCovered(t, first.id, 500_000))
        val hidden = TimelineOps.updateTrack(t, "V1") { it.copy(isVisible = false) }
        assertTrue("ausgeblendete Spur gilt als verdeckt", LookStudioOps.isCovered(hidden, first.id, 500_000))

        val solo = LookStudioOps.solo(hidden, setOf(first.id))
        assertEquals(listOf(first.id), solo.videoLayersAt(1_500_000).map { it.id })
        assertTrue(solo.track("V1")!!.isVisible)
        assertEquals("Ton bleibt", t.track("A1"), solo.track("A1"))
        val withTransition = TimelineOps.updateTrack(t, "V1") { tr -> tr.copy(clips = tr.clips.map { it.copy(transitionIn = Transition(TransitionType.CROSS_DISSOLVE, 500_000)) }) }
        assertNull(LookStudioOps.solo(withTransition, setOf(first.id)).findClip(first.id)!!.transitionIn)
    }

    @Test
    fun revertRestoresLookAndKeyframesOnly() {
        val base = timeline()
        val id = base.track("V1")!!.clips.first().id
        val edited = TimelineOps.updateTrack(base, "V1") { tr ->
            tr.copy(clips = tr.clips.map { if (it.id == id) it.copy(look = graded, keyframes = mapOf("x" to listOf(Keyframe(0, 1f)))) else it })
        }
        assertTrue(LookStudioOps.changed(edited, base, setOf(id)))
        assertFalse(LookStudioOps.changed(edited, base, setOf("over")))
        val reverted = LookStudioOps.revert(edited, base, setOf(id))
        assertEquals(base, reverted)
        assertFalse(LookStudioOps.changed(reverted, base, setOf(id)))
    }

    @Test
    fun previewPositionAndClipOrder() {
        val t = timeline()
        val (a, b) = t.track("V1")!!.clips
        assertEquals("Abspielkopf im Clip bleibt", 2_000_000L, LookStudioOps.previewPosition(a, 2_000_000))
        assertEquals("sonst 1 s nach dem Anfang", b.startUs + 1_000_000, LookStudioOps.previewPosition(b, 0))
        val short = a.copy(durationUs = 600_000)
        assertEquals(200_000L, LookStudioOps.previewPosition(short, 5_000_000))

        assertEquals(listOf(a.id, "over", b.id), LookStudioOps.visualClips(t).map { it.id })
        assertEquals("over", LookStudioOps.neighbour(t, a.id, 1)!!.id)
        assertEquals(a.id, LookStudioOps.neighbour(t, "over", -1)!!.id)
        assertNull(LookStudioOps.neighbour(t, b.id, 1))
        assertEquals("over", LookStudioOps.clipFor(t, 1_500_000)!!.id)
        assertEquals(a.id, LookStudioOps.clipFor(t, 60_000_000)!!.id)
    }

    @Test
    fun layoutGivesThePreviewWhatTheFormatCanUse() {
        // Hochformat-Handy (411 dp breit, 600 dp frei): 16:9 braucht nur ~233 dp Höhe
        val wide = StudioLayout.portrait(411f, 600f, 16f / 9f)
        assertEquals(411f - 8f, (wide.preview - 8f) * 16f / 9f, 0.5f)
        assertEquals(600f, wide.preview + wide.controls, 0.01f)
        // 9:16 könnte 722 dp hoch werden – die Regler behalten ihre Mindesthöhe
        val tall = StudioLayout.portrait(411f, 600f, 9f / 16f)
        assertEquals(StudioLayout.MIN_CONTROLS_PORTRAIT, tall.controls, 0.01f)
        assertTrue(tall.preview > wide.preview)
        // Sehr kleiner Bildschirm: mindestens ein Drittel bleibt Vorschau
        assertEquals(100f, StudioLayout.portrait(320f, 300f, 9f / 16f).preview, 0.01f)

        // Querformat (891 × 411 dp): 16:9 füllt die Höhe, die Regler behalten ihre Mindestbreite
        val land = StudioLayout.landscape(891f, 411f, 16f / 9f)
        assertEquals(891f - StudioLayout.MIN_CONTROLS_LANDSCAPE, land.preview, 0.01f)
        assertTrue("Vorschau nimmt den größten Teil ein", land.preview / 891f > 0.6f)
        // 9:16 im Querformat: Regler werden breiter, aber nicht über das Maximum
        val portraitProject = StudioLayout.landscape(891f, 411f, 9f / 16f)
        assertEquals(StudioLayout.MAX_CONTROLS_LANDSCAPE, portraitProject.controls, 0.01f)
        assertTrue(portraitProject.preview >= (411f - 8f) * 9f / 16f + 8f)
        // Tablet quer: Bild passt, Rest als Regler (innerhalb der Grenzen)
        val tablet = StudioLayout.landscape(1280f, 800f, 16f / 9f)
        assertTrue(tablet.controls in StudioLayout.MIN_CONTROLS_LANDSCAPE..StudioLayout.MAX_CONTROLS_LANDSCAPE)
    }
}
