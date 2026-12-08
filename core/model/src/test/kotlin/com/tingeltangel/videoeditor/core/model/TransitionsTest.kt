package com.tingeltangel.videoeditor.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TransitionsTest {

    private fun clip(id: String, start: Long, duration: Long, sourceIn: Long = 0) = Clip(id, "a-$id", id, MediaType.VIDEO, start, duration, sourceIn)

    /** V1: A [0,2s) B [2s,4s) – C [5s,7s); V2: D [1s,3s) */
    private fun timeline(): Timeline {
        var t = Timeline.default()
        t = TimelineOps.updateTrack(t, "V1") { it.copy(clips = listOf(clip("A", 0, 2_000_000), clip("B", 2_000_000, 2_000_000, 500_000), clip("C", 5_000_000, 2_000_000))) }
        t = TimelineOps.updateTrack(t, "V2") { it.copy(clips = listOf(clip("D", 1_000_000, 2_000_000))) }
        return t
    }

    @Test
    fun cutTransitionIsCentredAndStoredOnTheIncomingClip() {
        val r = TransitionEdits.set(timeline(), "A", TransitionEdge.OUT, TransitionType.CROSS_DISSOLVE, 1_000_000)!!
        assertEquals(TransitionRef("B", TransitionEdge.IN), r.ref)
        assertNull(r.timeline.findClip("A")!!.transitionOut)
        val resolved = TransitionLayout.resolve(r.timeline.track("V1")!!).single()
        assertEquals(TransitionKind.CUT, resolved.kind)
        assertEquals(1_500_000L, resolved.startUs)
        assertEquals(2_500_000L, resolved.endUs)
        // Mitten im Übergang: A läuft über sein Ende hinaus (Handles), B beginnt vor seinem Anfang
        val plan = TransitionLayout.layersAt(r.timeline, 2_250_000).filterIsInstance<LayerPlan.Blend>().single()
        assertEquals(0.75f, plan.progress, 1e-4f)
        assertEquals("A", plan.from!!.id)
        assertEquals(2_250_000L, plan.fromSourceUs)
        assertEquals("B", plan.to!!.id)
        assertEquals(750_000L, plan.toSourceUs)
        assertTrue(TransitionLayout.layersAt(r.timeline, 1_400_000).all { it is LayerPlan.Single })
    }

    @Test
    fun durationIsClampedAndIndividuallyAdjustable() {
        var r = TransitionEdits.set(timeline(), "B", TransitionEdge.IN, TransitionType.WIPE, 9_000_000)!!
        assertEquals(2_000_000L, TransitionEdits.get(r.timeline, r.ref)!!.durationUs)
        val shorter = TransitionEdits.setDuration(r.timeline, r.ref, 400_000)!!
        assertEquals(400_000L, TransitionEdits.get(shorter, r.ref)!!.durationUs)
        val p = TransitionEdits.setParam(shorter, r.ref, "angle", 100f)!!
        assertEquals(90f, TransitionEdits.get(p, r.ref)!!.value("angle"))
        // Art wechseln: Dauer bleibt
        r = TransitionEdits.set(p, "B", TransitionEdge.IN, TransitionType.DIP_TO_WHITE)!!
        assertEquals(400_000L, TransitionEdits.get(r.timeline, r.ref)!!.durationUs)
        assertEquals(TransitionType.DIP_TO_WHITE, TransitionEdits.get(r.timeline, r.ref)!!.type)
    }

    @Test
    fun edgeTransitionsAndFades() {
        var t = TransitionEdits.set(timeline(), "A", TransitionEdge.IN, TransitionType.FADE_IN, 500_000)!!.timeline
        t = TransitionEdits.set(t, "C", TransitionEdge.OUT, TransitionType.FADE_OUT, 700_000)!!.timeline
        assertNull("Fade In nur am Anfang", TransitionEdits.set(t, "C", TransitionEdge.OUT, TransitionType.FADE_IN))
        // C hat keinen Nachbarn: ein Cross Dissolve am Anfang blendet aus den Ebenen darunter ein
        t = TransitionEdits.set(t, "C", TransitionEdge.IN, TransitionType.CROSS_DISSOLVE, 600_000)!!.timeline
        val all = TransitionLayout.resolve(t.track("V1")!!)
        assertEquals(listOf(TransitionKind.IN, TransitionKind.IN, TransitionKind.OUT), all.map { it.kind })
        val fadeIn = TransitionLayout.layersAt(t, 250_000).filterIsInstance<LayerPlan.Blend>().single()
        assertTrue(fadeIn.fromBlack && fadeIn.from == null && fadeIn.to!!.id == "A")
        assertEquals(0.5f, fadeIn.progress, 1e-4f)
        val fadeOut = TransitionLayout.layersAt(t, 6_650_000).filterIsInstance<LayerPlan.Blend>().single()
        assertTrue(fadeOut.toBlack && fadeOut.from!!.id == "C")
        // Zwei Randübergänge desselben Clips überschneiden sich nie
        val long = TransitionEdits.setDuration(t, TransitionRef("C", TransitionEdge.IN), 5_000_000)!!
        val c = TransitionLayout.resolve(long.track("V1")!!).filter { it.ref.clipId == "C" }
        assertTrue(c.sumOf { it.durationUs } <= 2_000_000)
    }

    @Test
    fun transitionsAcrossTracksBlendWithTheLayersBelow() {
        val t = TransitionEdits.set(timeline(), "D", TransitionEdge.IN, TransitionType.CROSS_DISSOLVE, 1_000_000)!!.timeline
        val layers = TransitionLayout.layersAt(t, 1_500_000)
        assertEquals(2, layers.size)
        assertTrue("V1 unten, normal", layers[0] is LayerPlan.Single && layers[0].trackId == "V1")
        val blend = layers[1] as LayerPlan.Blend
        assertEquals("V2", blend.trackId)
        assertTrue(blend.from == null && !blend.fromBlack && blend.to!!.id == "D")
        assertEquals(0.5f, blend.progress, 1e-4f)
    }

    @Test
    fun splitMoveRemoveAndApplyToAll() {
        var t = TransitionEdits.set(timeline(), "A", TransitionEdge.IN, TransitionType.FADE_IN)!!.timeline
        t = TransitionEdits.set(t, "A", TransitionEdge.OUT, TransitionType.FADE_OUT, 300_000)!!.timeline
        var n = 0
        val split = TimelineOps.splitAt(t, 1_000_000, setOf("A")) { "neu${n++}" }
        val parts = split.track("V1")!!.clips.sortedBy { it.startUs }.take(2)
        assertNotNull(parts[0].transitionIn); assertNull(parts[0].transitionOut)
        assertNull(parts[1].transitionIn); assertNotNull(parts[1].transitionOut)

        // Auseinandergeschoben: aus dem Schnittübergang wird ein Randübergang
        val cut = TransitionEdits.set(timeline(), "B", TransitionEdge.IN, TransitionType.SLIDE)!!.timeline
        val moved = TimelineOps.updateTrack(cut, "V1") { tr -> tr.copy(clips = tr.clips.map { if (it.id == "B") it.copy(startUs = 2_500_000) else it }) }
        assertEquals(TransitionKind.IN, TransitionLayout.resolve(moved.track("V1")!!).single().kind)

        assertNull(TransitionEdits.remove(cut, TransitionRef("B", TransitionEdge.IN))!!.findClip("B")!!.transitionIn)

        // Auf alle Schnitte: V1 hat nur einen Schnitt (A|B); C steht frei
        var three = TimelineOps.updateTrack(timeline(), "V1") { it.copy(clips = it.clips + clip("E", 7_000_000, 1_000_000)) }
        three = TransitionEdits.applyToAllCuts(three, "V1", Transition(TransitionType.DIP_TO_BLACK, 400_000))!!
        val cuts = TransitionLayout.resolve(three.track("V1")!!)
        assertEquals(2, cuts.size)
        assertTrue(cuts.all { it.kind == TransitionKind.CUT && it.transition.type == TransitionType.DIP_TO_BLACK && it.durationUs == 400_000L })
    }
}
