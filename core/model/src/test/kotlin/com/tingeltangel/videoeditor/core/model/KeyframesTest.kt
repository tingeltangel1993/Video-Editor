package com.tingeltangel.videoeditor.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class KeyframesTest {

    private fun near(expected: Float, actual: Float, tolerance: Float = 1e-4f, what: String = "") =
        assertTrue("$what erwartet $expected, war $actual", abs(expected - actual) <= tolerance)

    private val blur = VideoEffect("fx1", VideoEffectType.GAUSSIAN_BLUR, params = mapOf("radius" to 20f))

    /** Video V1 [1 s, 5 s), Quelle ab 2 s; Ton A1 [0, 4 s). */
    private fun timeline(): Timeline {
        val video = Clip("v", "va", "Video", MediaType.VIDEO, 1_000_000, 4_000_000, 2_000_000, look = ClipLook(effects = listOf(blur)))
        val audio = Clip("a", "aa", "Musik", MediaType.AUDIO, 0, 4_000_000)
        var t = TimelineOps.updateTrack(Timeline.default(), "V1") { it.copy(clips = listOf(video)) }
        t = TimelineOps.updateTrack(t, "A1") { it.copy(clips = listOf(audio)) }
        return t
    }

    @Test
    fun easingCurves() {
        for (e in Easing.entries) {
            near(0f, e.apply(0f), what = "$e Anfang")
            near(1f, e.apply(1f), what = "$e Ende")
            near(0f, e.apply(-1f)); near(1f, e.apply(2f))
        }
        near(0.5f, Easing.LINEAR.apply(0.5f))
        near(0.125f, Easing.EASE_IN.apply(0.5f))
        near(0.875f, Easing.EASE_OUT.apply(0.5f))
        near(0.5f, Easing.EASE_IN_OUT.apply(0.5f))
        near(0.0625f, Easing.EASE_IN_OUT.apply(0.25f))
        near(0.9375f, Easing.EASE_IN_OUT.apply(0.75f))
        // monoton steigend
        for (e in Easing.entries) {
            var last = -1f
            for (i in 0..100) {
                val v = e.apply(i / 100f)
                assertTrue("$e monoton", v >= last)
                last = v
            }
        }
    }

    @Test
    fun interpolationHoldsOutsideAndUsesEasingOfSegmentStart() {
        val keys = listOf(
            Keyframe(1_000_000, 0.5f, easing = Easing.EASE_OUT),
            Keyframe(3_000_000, 1.0f, easing = Easing.LINEAR),
            Keyframe(4_000_000, 2.0f),
        )
        near(0.5f, KeyframeMath.sample(keys, 0, 9f))
        near(0.5f, KeyframeMath.sample(keys, 1_000_000, 9f))
        near(0.5f + 0.5f * 0.875f, KeyframeMath.sample(keys, 2_000_000, 9f), what = "Ease Out in der Mitte")
        near(1.0f, KeyframeMath.sample(keys, 3_000_000, 9f))
        near(1.5f, KeyframeMath.sample(keys, 3_500_000, 9f), what = "linear")
        near(2.0f, KeyframeMath.sample(keys, 9_000_000, 9f))
        near(9f, KeyframeMath.sample(emptyList(), 0, 9f))
        assertEquals(-1, KeyframeMath.indexBefore(keys, 999_999))
        assertEquals(1, KeyframeMath.indexBefore(keys, 3_999_999))
    }

    @Test
    fun videoGrowsFromSmallToFullSizeDuringPlayback() {
        // Beispiel: ein Video beginnt klein (40 %) und wird bis zum Ende groß (100 %)
        var t = timeline()
        val v = t.findClip("v")!!
        t = KeyframeEdits.setKey(t, "v", AnimTarget.SCALE, v.sourceAt(1_000_000), 0.4f)!!
        t = KeyframeEdits.setKey(t, "v", AnimTarget.SCALE, v.sourceAt(5_000_000), 1.0f)!!
        val clip = t.findClip("v")!!
        near(0.4f, clip.lookAtTimeline(1_000_000).transform.scale)
        near(0.7f, clip.lookAtTimeline(3_000_000).transform.scale)
        near(1.0f, clip.lookAtTimeline(5_000_000).transform.scale)
        var last = 0f
        for (ms in 1000..5000 step 100) {
            val s = clip.lookAtTimeline(ms * 1000L).transform.scale
            assertTrue("wächst stetig", s >= last)
            last = s
        }
        // Mit Ease In/Out: gleicher Anfang und Ende, sanfter Verlauf
        val eased = KeyframeEdits.setEasing(t, listOf(KeyframeRef("v", "scale", clip.sourceAt(1_000_000))), Easing.EASE_IN_OUT)!!.findClip("v")!!
        near(0.4f + 0.6f * 0.0625f, eased.lookAtTimeline(2_000_000).transform.scale)
        near(0.7f, eased.lookAtTimeline(3_000_000).transform.scale)
        // Ohne Bild-Animation bleibt der Look dieselbe Instanz (Engine-Caches)
        val still = t.findClip("a")!!
        assertSame(still.look, still.lookAtTimeline(1_000_000))
    }

    @Test
    fun musicStartsLoudAndFadesSlowly() {
        // Beispiel: ein Musikclip beginnt laut und wird langsam leiser
        var t = AudioEdits.addKeyframe(timeline(), "a", 0, gainDb = 0f)!!
        t = AudioEdits.addKeyframe(t, "a", 4_000_000, gainDb = -40f)!!
        val keyed = t.findClip("a")!!
        near(0f, keyed.envelopeDbAt(0))
        near(-20f, keyed.envelopeDbAt(2_000_000))
        near(-40f, keyed.envelopeDbAt(4_000_000))
        assertTrue(keyed.gainAt(1_000_000) > keyed.gainAt(3_000_000))
        // Ease In: erst langsam leiser, dann schneller
        val easeIn = KeyframeEdits.setEasing(t, listOf(KeyframeRef("a", "volume", 0)), Easing.EASE_IN)!!.findClip("a")!!
        near(-5f, easeIn.envelopeDbAt(2_000_000), 1e-3f)
    }

    @Test
    fun allPropertiesAnimateAndClamp() {
        var t = timeline()
        val v = t.findClip("v")!!
        val s0 = v.sourceAt(1_000_000)
        val s1 = v.sourceAt(3_000_000)
        t = KeyframeEdits.setKey(t, "v", AnimTarget.POSITION, s0, -0.5f, 0.25f)!!
        t = KeyframeEdits.setKey(t, "v", AnimTarget.POSITION, s1, 0.5f, -0.25f)!!
        t = KeyframeEdits.setKey(t, "v", AnimTarget.ROTATION, s0, 0f)!!
        t = KeyframeEdits.setKey(t, "v", AnimTarget.ROTATION, s1, 360f)!!
        t = KeyframeEdits.setKey(t, "v", AnimTarget.OPACITY, s0, 0f)!!
        t = KeyframeEdits.setKey(t, "v", AnimTarget.OPACITY, s1, 5f)!! // auf 1 begrenzt
        t = KeyframeEdits.setKey(t, "v", AnimTarget.effect("fx1"), s0, 0f)!!
        t = KeyframeEdits.setKey(t, "v", AnimTarget.effect("fx1"), s1, 1f)!!
        val look = t.findClip("v")!!.lookAtTimeline(2_000_000)
        near(0f, look.transform.positionX); near(0f, look.transform.positionY)
        near(180f, look.transform.rotation)
        near(0.5f, look.transform.opacity)
        near(10f, look.effects.single().value("radius"), what = "Blur-Radius 50 % von 20 px")
        assertTrue(look.effects.single().isActive)
        near(0f, t.findClip("v")!!.lookAtTimeline(1_000_000).effects.single().value("radius"))
        assertTrue("Intensität 0 = aus", !t.findClip("v")!!.lookAtTimeline(1_000_000).effects.single().isActive)
        // Nicht animierte Werte kommen aus der Transformation
        val static = LookEdits.setTransform(t, setOf("v"), TransformParam.SCALE, 150f)!!
        near(1.5f, static.findClip("v")!!.lookAtTimeline(2_000_000).transform.scale)
        // Lautstärke gibt es nur am Tonclip, Position nur am Bild
        assertNull(KeyframeEdits.setKey(t, "a", AnimTarget.POSITION, 0, 1f))
        assertNull(KeyframeEdits.setKey(t, "v", AnimTarget.VOLUME, s0, -6f))
        // Gesperrte Spur
        val locked = TimelineOps.updateTrack(t, "V1") { it.copy(isLocked = true) }
        assertNull(KeyframeEdits.setKey(locked, "v", AnimTarget.SCALE, s0, 2f))
    }

    @Test
    fun setReplacesWithinToleranceAndAddAtKeepsCurrentValue() {
        var t = timeline()
        val v = t.findClip("v")!!
        t = KeyframeEdits.setKey(t, "v", AnimTarget.SCALE, v.sourceAt(1_000_000), 0.5f)!!
        t = KeyframeEdits.setKey(t, "v", AnimTarget.SCALE, v.sourceAt(3_000_000), 1.5f)!!
        // Keyframe dazwischen mit dem aktuellen Wert: Bild bleibt gleich
        val before = t.findClip("v")!!.lookAtTimeline(2_000_000).transform.scale
        t = KeyframeEdits.addAt(t, "v", AnimTarget.SCALE, 2_000_000, toleranceUs = 16_000)!!
        assertEquals(3, t.findClip("v")!!.keys(AnimTarget.SCALE).size)
        near(before, t.findClip("v")!!.lookAtTimeline(2_000_000).transform.scale)
        // Innerhalb der Toleranz: ersetzt statt neu
        t = KeyframeEdits.setKey(t, "v", AnimTarget.SCALE, v.sourceAt(2_010_000), 2f, toleranceUs = 16_000)!!
        val keys = t.findClip("v")!!.keys(AnimTarget.SCALE)
        assertEquals(3, keys.size)
        assertEquals(v.sourceAt(2_000_000), keys[1].sourceUs)
        near(2f, keys[1].value)
        assertNotNull(KeyframeEdits.keyAt(t.findClip("v")!!, AnimTarget.SCALE, 2_010_000, 16_000))
        assertEquals(listOf(1_000_000L, 2_000_000L, 3_000_000L), KeyframeEdits.positions(t.findClip("v")!!))
        assertNull("außerhalb", KeyframeEdits.addAt(t, "v", AnimTarget.SCALE, 6_000_000))
    }

    @Test
    fun moveDeleteAndEasing() {
        var t = timeline()
        val v = t.findClip("v")!!
        for ((at, value) in listOf(1_000_000L to 0.5f, 2_000_000L to 1f, 3_000_000L to 2f)) {
            t = KeyframeEdits.setKey(t, "v", AnimTarget.SCALE, v.sourceAt(at), value)!!
        }
        val k2 = KeyframeRef("v", "scale", v.sourceAt(2_000_000))
        // Verschieben um 0,5 s
        val moved = KeyframeEdits.move(t, setOf(k2), 500_000)!!
        assertEquals(500_000L, moved.appliedDeltaUs)
        assertEquals(listOf(1_000_000L, 2_500_000L, 3_000_000L), KeyframeEdits.positions(moved.timeline.findClip("v")!!))
        assertEquals(setOf(KeyframeRef("v", "scale", v.sourceAt(2_500_000))), moved.moved)
        // Auf einen anderen Keyframe geschoben: ersetzt ihn
        val onto = KeyframeEdits.move(t, setOf(k2), 1_000_000, toleranceUs = 16_000)!!.timeline.findClip("v")!!
        assertEquals(2, onto.keys(AnimTarget.SCALE).size)
        near(1f, onto.keys(AnimTarget.SCALE).last().value)
        // Begrenzt auf den Clip: gemeinsam, Abstand bleibt
        val both = setOf(k2, KeyframeRef("v", "scale", v.sourceAt(3_000_000)))
        val clamped = KeyframeEdits.move(t, both, 10_000_000)!!
        assertEquals(2_000_000L, clamped.appliedDeltaUs)
        assertEquals(listOf(1_000_000L, 4_000_000L, 5_000_000L), KeyframeEdits.positions(clamped.timeline.findClip("v")!!))
        // Löschen
        val removed = KeyframeEdits.removeRefs(t, listOf(k2))!!
        assertEquals(listOf(1_000_000L, 3_000_000L), KeyframeEdits.positions(removed.findClip("v")!!))
        val none = KeyframeEdits.removeAll(t, "v", AnimTarget.SCALE)!!.findClip("v")!!
        assertTrue(none.keyframes.isEmpty())
        // Verlauf
        val eased = KeyframeEdits.setEasing(t, listOf(k2), Easing.EASE_OUT)!!.findClip("v")!!
        assertEquals(Easing.EASE_OUT, eased.keys(AnimTarget.SCALE)[1].easing)
        assertEquals(Easing.LINEAR, eased.keys(AnimTarget.SCALE)[0].easing)
        // Neuer Keyframe in einem Ease-Out-Abschnitt übernimmt den Verlauf
        val inherited = KeyframeEdits.setKey(eased.let { c -> t.replaceTrack(t.track("V1")!!.copy(clips = listOf(c))) }, "v", AnimTarget.SCALE, v.sourceAt(2_500_000), 1.5f)!!
        assertEquals(Easing.EASE_OUT, inherited.findClip("v")!!.keys(AnimTarget.SCALE)[2].easing)
        // Wert eines Keyframes ändern
        val valued = KeyframeEdits.setValue(t, k2, 3f)!!
        near(3f, valued.findClip("v")!!.keys(AnimTarget.SCALE)[1].value)
    }

    @Test
    fun copyAndPasteKeepSpacingAndMapTargets() {
        var t = timeline()
        val v = t.findClip("v")!!
        t = KeyframeEdits.setKey(t, "v", AnimTarget.SCALE, v.sourceAt(1_500_000), 0.5f, easing = Easing.EASE_IN)!!
        t = KeyframeEdits.setKey(t, "v", AnimTarget.SCALE, v.sourceAt(2_000_000), 1f)!!
        t = KeyframeEdits.setKey(t, "v", AnimTarget.effect("fx1"), v.sourceAt(2_000_000), 0.25f)!!
        t = AudioEdits.addKeyframe(t, "a", 1_750_000, gainDb = -6f)!!
        val refs = listOf(
            KeyframeRef("v", "scale", v.sourceAt(1_500_000)),
            KeyframeRef("v", "scale", v.sourceAt(2_000_000)),
            KeyframeRef("v", "fx:fx1", v.sourceAt(2_000_000)),
            KeyframeRef("a", "volume", 1_750_000),
        )
        val board = KeyframeEdits.copy(t, refs)
        assertEquals(listOf(0L, 250_000L, 500_000L, 500_000L), board.entries.map { it.offsetUs })
        val (pasted, inserted) = KeyframeEdits.paste(t, listOf("v", "a"), board, 3_000_000)!!
        assertEquals(4, inserted.size)
        val pv = pasted.findClip("v")!!
        assertEquals(listOf(1_500_000L, 2_000_000L, 3_000_000L, 3_500_000L), KeyframeEdits.positions(pv, AnimTarget.SCALE))
        assertEquals(Easing.EASE_IN, pv.keys(AnimTarget.SCALE)[2].easing)
        assertEquals(listOf(2_000_000L, 3_500_000L), KeyframeEdits.positions(pv, AnimTarget.effect("fx1")))
        assertEquals(listOf(1_750_000L, 3_250_000L), AudioEdits.keyframePositions(pasted.findClip("a")!!))
        // In einen anderen Clip mit einem Effekt desselben Typs (andere ID)
        val other = Clip("w", "va", "Video 2", MediaType.VIDEO, 6_000_000, 2_000_000, look = ClipLook(effects = listOf(blur.copy(id = "fx9"))))
        val t2 = TimelineOps.updateTrack(t, "V2") { it.copy(clips = listOf(other)) }
        val (intoOther, _) = KeyframeEdits.paste(t2, listOf("w"), board, 6_000_000)!!
        assertEquals(listOf(6_500_000L), KeyframeEdits.positions(intoOther.findClip("w")!!, AnimTarget.effect("fx9")))
        assertEquals(2, intoOther.findClip("w")!!.keys(AnimTarget.SCALE).size)
        // Nichts passt → null
        assertNull(KeyframeEdits.paste(t, listOf("v"), board, 20_000_000))
    }

    @Test
    fun keyframesFollowSourceWhenTrimmingSplittingAndEffectRemoval() {
        var t = timeline()
        val v = t.findClip("v")!!
        t = KeyframeEdits.setKey(t, "v", AnimTarget.SCALE, v.sourceAt(2_000_000), 0.5f)!!
        t = KeyframeEdits.setKey(t, "v", AnimTarget.SCALE, v.sourceAt(4_000_000), 1.5f)!!
        t = KeyframeEdits.setKey(t, "v", AnimTarget.effect("fx1"), v.sourceAt(2_000_000), 0.5f)!!
        // Trimmen: Keyframes bleiben am Bildinhalt
        val trimmed = ClipEdits.trim(t, setOf("v"), TrimEdge.START, 500_000, FrameRate.FPS_30, ClipEdits.SourceLimits.Unlimited)!!.timeline
        assertEquals(listOf(2_000_000L, 4_000_000L), KeyframeEdits.positions(trimmed.findClip("v")!!, AnimTarget.SCALE))
        // Teilen: beide Teile zeigen an der Schnittstelle dieselbe Größe
        var n = 0
        val split = TimelineOps.splitAt(t, 3_000_000, null) { "s${n++}" }
        val (left, right) = split.track("V1")!!.clips
        near(left.lookAtTimeline(2_999_999).transform.scale, right.lookAtTimeline(3_000_000).transform.scale, 1e-3f)
        near(1.0f, right.lookAtTimeline(3_000_000).transform.scale)
        // Effekt entfernt → seine Keyframes auch
        val noFx = LookEdits.removeEffect(t, setOf("v"), "fx1")!!.findClip("v")!!
        assertTrue(noFx.keyframes.keys == setOf("scale"))
    }

    @Test
    fun oldVolumeKeyframesAreMigrated() {
        val old = Clip("a", "aa", "Musik", MediaType.AUDIO, 0, 4_000_000, volumeKeyframes = listOf(VolumeKeyframe(2_000_000, -12f), VolumeKeyframe(0, 0f)))
        val t = TimelineOps.updateTrack(Timeline.default(), "A1") { it.copy(clips = listOf(old)) }
        val migrated = ProjectMigrations.migrate(Project("p", "P", 0, 0, ProjectSettings(), t)).timeline.findClip("a")!!
        assertTrue(migrated.volumeKeyframes.isEmpty())
        assertEquals(listOf(0L, 2_000_000L), migrated.keys(AnimTarget.VOLUME).map { it.sourceUs })
        near(-6f, migrated.envelopeDbAt(1_000_000))
    }

    @Test
    fun targetKeysRoundTrip() {
        for (target in listOf(AnimTarget.POSITION, AnimTarget.SCALE, AnimTarget.ROTATION, AnimTarget.OPACITY, AnimTarget.VOLUME, AnimTarget.effect("x:y"))) {
            assertEquals(target, AnimTarget.of(target.key))
        }
        assertNull(AnimTarget.of("fx"))
        assertNull(AnimTarget.of("unbekannt"))
    }
}
