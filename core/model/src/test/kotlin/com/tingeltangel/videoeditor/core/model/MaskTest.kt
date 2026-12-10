package com.tingeltangel.videoeditor.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

class MaskTest {
    private val asset = MediaAsset("a", "file://v.mp4", "Video", MediaType.VIDEO, 10_000_000, width = 1920, height = 1080)
    private val aspect = 16f / 9f

    private fun timeline(): Pair<Timeline, String> {
        var n = 0
        val t = TimelineOps.appendAsset(Timeline.default(), asset) { "c${n++}" }
        return t to t.track("V1")!!.clips.first().id
    }

    private fun Timeline.mask(clipId: String, maskId: String) = findClip(clipId)!!.look.masks.first { it.id == maskId }

    private fun withMask(shape: MaskShape, id: String = "m1"): Pair<Timeline, String> {
        val (t, clipId) = timeline()
        val mask = MaskEdits.create(shape, id, aspect, emptyList())
        return MaskEdits.add(t, clipId, mask)!! to clipId
    }

    @Test
    fun rectangleCornersMoveIndependentlyIntoAnIrregularQuad() {
        var (t, c) = withMask(MaskShape.RECTANGLE)
        val m = t.mask(c, "m1")
        assertEquals(4, m.points.size)
        assertEquals(0.6f * aspect, m.width, 1e-5f)
        assertTrue(MaskGeometry.inside(m, 0f, 0f))
        assertTrue(MaskGeometry.inside(m, 0.5f, 0.25f))
        assertFalse(MaskGeometry.inside(m, 0.6f, 0.35f))
        // Ecke rechts unten weit nach außen ziehen → unregelmäßiges Viereck
        t = MaskEdits.edit(t, c, "m1", 0) { mask ->
            mask.copy(points = mask.points.mapIndexed { i, p -> if (i == 2) p.copy(x = 0.9f, y = 0.8f) else p })
        }!!
        val quad = t.mask(c, "m1")
        assertEquals(0.9f, quad.points[2].x, 0f)
        assertEquals(-0.5f, quad.points[1].y, 0f) // andere Ecken unverändert
        val corner = MaskGeometry.toLayer(quad, 0.9f, 0.8f)
        assertTrue(MaskGeometry.inside(quad, corner[0] - 0.03f, corner[1] - 0.04f))
        assertTrue(MaskGeometry.inside(quad, 0.6f, 0.35f))
        // Gegenüberliegende Ecke bleibt: dort weiterhin draußen
        assertFalse(MaskGeometry.inside(quad, -0.6f, -0.35f))
        // Gerade Kanten zwischen Ecken (Anfasser 0)
        val outline = MaskGeometry.outline(quad)
        assertEquals(2 + 6 * 4, outline.size)
        assertEquals(outline[0], outline[2], 1e-6f)
    }

    @Test
    fun skewDistortsAndInverseMappingRoundTrips() {
        var (t, c) = withMask(MaskShape.RECTANGLE)
        t = MaskEdits.edit(t, c, "m1", 0) { it.copy(skewX = 0.4f, rotation = 30f, centerX = 0.2f, centerY = -0.1f) }!!
        val m = t.mask(c, "m1")
        assertEquals(0.4f, m.skewX, 0f)
        for ((x, y) in listOf(0.3f to -0.2f, -0.5f to 0.5f, 0.1f to 0.1f)) {
            val layer = MaskGeometry.toLayer(m, x, y)
            val back = MaskGeometry.toLocal(m, layer[0], layer[1])!!
            assertEquals(x, back[0], 1e-4f)
            assertEquals(y, back[1], 1e-4f)
        }
    }

    @Test
    fun circleIsRoundAndBecomesAnEllipseWhenStretched() {
        var (t, c) = withMask(MaskShape.CIRCLE)
        val circle = t.mask(c, "m1")
        assertEquals(8, circle.points.size)
        assertEquals(circle.width, circle.height, 0f)
        // Umriss liegt (Bezier-Näherung) höchstens 0,1 % neben dem echten Kreis
        val r = circle.width / 2
        val poly = MaskGeometry.flatten(MaskGeometry.outline(circle), 24)
        var worst = 0f
        for (i in poly.indices step 2) worst = max(worst, abs(hypot(poly[i], poly[i + 1]) - r) / r)
        assertTrue("Abweichung $worst", worst < 0.001f)
        assertEquals(MaskShape.CIRCLE, circle.displayShape)
        // Breite unabhängig von der Höhe ändern → Ellipse
        t = MaskEdits.edit(t, c, "m1", 0) { it.copy(width = it.width * 2f) }!!
        val ellipse = t.mask(c, "m1")
        assertEquals(MaskShape.ELLIPSE, ellipse.shape)
        assertEquals(circle.height, ellipse.height, 0f)
        assertTrue(MaskGeometry.inside(ellipse, r * 1.8f, 0f))
        assertFalse(MaskGeometry.inside(ellipse, 0f, r * 1.2f))
    }

    @Test
    fun squareAndEllipseDefaults() {
        val square = MaskEdits.create(MaskShape.SQUARE, "s", aspect, emptyList())
        assertEquals(square.width, square.height, 0f)
        assertEquals("Quadrat 1", square.name)
        val ellipse = MaskEdits.create(MaskShape.ELLIPSE, "e", aspect, listOf(square))
        assertTrue(ellipse.width > ellipse.height)
        assertTrue(ellipse.points.all { it.smooth })
        assertEquals("Ellipse 1", ellipse.name)
    }

    @Test
    fun controlPointsCanBeAddedRemovedAndToggled() {
        var (t, c) = withMask(MaskShape.RECTANGLE)
        t = MaskEdits.insertPoint(t, c, "m1", 1)!!
        val five = t.mask(c, "m1")
        assertEquals(5, five.points.size)
        // Neuer Punkt in der Mitte der rechten Kante
        assertEquals(0.5f, five.points[2].x, 1e-5f)
        assertEquals(0f, five.points[2].y, 1e-5f)
        t = MaskEdits.toggleSmooth(t, c, "m1", 2)!!
        assertTrue(t.mask(c, "m1").points[2].smooth)
        t = MaskEdits.removePoint(t, c, "m1", 2)!!
        t = MaskEdits.removePoint(t, c, "m1", 0)!!
        assertEquals(3, t.mask(c, "m1").points.size)
        // Mindestens drei Punkte
        assertNull(MaskEdits.removePoint(t, c, "m1", 0))
    }

    @Test
    fun freehandBrushAddsAndEraserRemovesAreas() {
        var (t, c) = withMask(MaskShape.FREEHAND)
        // Waagrechter Strich durch die Mitte
        t = MaskEdits.addStroke(t, c, "m1", 0, listOf(-0.4f, 0f, 0f, 0f, 0.4f, 0f), 0.05f, erase = false)!!
        var m = t.mask(c, "m1")
        assertTrue(MaskGeometry.inside(m, -0.2f, 0f))
        assertTrue(MaskGeometry.inside(m, 0.2f, 0.04f))
        assertFalse(MaskGeometry.inside(m, 0.2f, 0.1f))
        // Zweiter Bereich hinzufügen
        t = MaskEdits.addStroke(t, c, "m1", 0, listOf(0f, -0.3f, 0f, 0.3f), 0.03f, erase = false)!!
        assertTrue(MaskGeometry.inside(t.mask(c, "m1"), 0f, 0.25f))
        // Radiergummi nimmt die Mitte weg
        t = MaskEdits.addStroke(t, c, "m1", 0, listOf(-0.1f, 0f, 0.1f, 0f), 0.08f, erase = true)!!
        m = t.mask(c, "m1")
        assertFalse(MaskGeometry.inside(m, 0f, 0f))
        assertTrue(MaskGeometry.inside(m, -0.3f, 0f))
        // Letzten Strich zurück → Mitte wieder da
        t = MaskEdits.undoStroke(t, c, "m1")!!
        assertTrue(MaskGeometry.inside(t.mask(c, "m1"), 0f, 0f))
        assertEquals(2, t.mask(c, "m1").strokes.size)
        // Alles löschen und neu zeichnen
        t = MaskEdits.clearStrokes(t, c, "m1")!!
        assertFalse(MaskGeometry.inside(t.mask(c, "m1"), -0.2f, 0f))
        t = MaskEdits.addStroke(t, c, "m1", 0, listOf(0.3f, 0.3f), 0.05f, erase = false)!!
        assertTrue(MaskGeometry.inside(t.mask(c, "m1"), 0.32f, 0.3f))
    }

    @Test
    fun brushStrokesFollowTheMaskWhenItMovesOrScales() {
        var (t, c) = withMask(MaskShape.FREEHAND)
        t = MaskEdits.addStroke(t, c, "m1", 0, listOf(0.1f, 0.1f), 0.02f, erase = false)!!
        t = MaskEdits.edit(t, c, "m1", 0) { it.copy(centerX = 0.3f, width = 2f, height = 2f) }!!
        val m = t.mask(c, "m1")
        // Punkt (0,1|0,1) liegt jetzt bei 0,3 + 0,2 / 0,2, Radius verdoppelt
        assertTrue(MaskGeometry.inside(m, 0.5f, 0.2f))
        assertTrue(MaskGeometry.inside(m, 0.535f, 0.2f))
        assertFalse(MaskGeometry.inside(m, 0.1f, 0.1f))
        // Strich, gezeichnet in die verschobene Maske, landet dort, wo er gezeichnet wurde
        t = MaskEdits.addStroke(t, c, "m1", 0, listOf(-0.4f, -0.3f), 0.03f, erase = false)!!
        assertTrue(MaskGeometry.inside(t.mask(c, "m1"), -0.4f, -0.3f))
    }

    @Test
    fun edgeCurveFromSoftToHard() {
        // Härte 0: Deckung unverändert; Härte 1: Stufe an 0,5 (Formkante)
        assertEquals(0.3f, MaskGeometry.edge(0.3f, 0f), 1e-6f)
        assertEquals(0f, MaskGeometry.edge(0.45f, 1f), 1e-6f)
        assertEquals(1f, MaskGeometry.edge(0.55f, 1f), 1e-6f)
        assertEquals(0.5f, MaskGeometry.edge(0.5f, 0.7f), 1e-6f)
        // Mittlere Härte steiler als weich
        assertTrue(MaskGeometry.edge(0.6f, 0.5f) > MaskGeometry.edge(0.6f, 0f))
        assertEquals(0.05f, MaskGeometry.sigma(0.2f), 1e-6f)
        // Grenzen
        var (t, c) = withMask(MaskShape.CIRCLE)
        t = MaskEdits.edit(t, c, "m1", 0) { it.copy(feather = 3f) }!!
        assertEquals(ClipMask.MAX_FEATHER, t.mask(c, "m1").feather, 0f)
        t = MaskEdits.update(t, c, "m1") { it.copy(hardness = 0.8f, inverted = true, mode = MaskMode.SUBTRACT) }!!
        val m = t.mask(c, "m1")
        assertEquals(0.8f, m.hardness, 0f)
        assertTrue(m.inverted)
        assertEquals(MaskMode.SUBTRACT, m.mode)
    }

    @Test
    fun masksAnimateThroughTheKeyframeSystem() {
        var (t, c) = withMask(MaskShape.RECTANGLE)
        val clip0 = t.findClip(c)!!
        // Alle Masken-Eigenschaften erscheinen als Keyframe-Spuren
        val targets = KeyframeEdits.targets(clip0).filter { it.property.isMask }
        assertEquals(MASK_PROPERTIES.toSet(), targets.map { it.property }.toSet())
        val pos = AnimTarget.mask(AnimProperty.MASK_POSITION, "m1")
        val shape = AnimTarget.mask(AnimProperty.MASK_SHAPE, "m1")
        val feather = AnimTarget.mask(AnimProperty.MASK_FEATHER, "m1")
        assertEquals("mask:m1:pos", pos.key)
        assertEquals(pos, AnimTarget.of(pos.key))
        assertEquals(shape, AnimTarget.of("mask:m1:shape"))
        // Keyframes bei 0 s und 2 s
        t = KeyframeEdits.addAt(t, c, pos, 0)!!
        t = KeyframeEdits.addAt(t, c, shape, 0)!!
        t = KeyframeEdits.addAt(t, c, feather, 0)!!
        t = KeyframeEdits.setKey(t, c, AnimTarget.mask(AnimProperty.MASK_ROTATION, "m1"), 2_000_000, 90f)!!
        // Bearbeiten an 2 s setzt automatisch Keyframes (animierte Eigenschaften)
        t = MaskEdits.edit(t, c, "m1", 2_000_000) { m ->
            m.copy(centerX = 0.4f, centerY = -0.2f, feather = 0.2f, points = m.points.mapIndexed { i, p -> if (i == 0) p.copy(x = -0.9f) else p })
        }!!
        val clip = t.findClip(c)!!
        assertEquals(2, clip.keys(pos).size)
        assertEquals(2, clip.keys(shape).size)
        // Feste Werte unverändert
        assertEquals(0f, clip.look.masks[0].centerX, 0f)
        assertEquals(-0.5f, clip.look.masks[0].points[0].x, 0f)
        // Mitte der Animation
        val mid = clip.maskAt(clip.look.masks[0], 1_000_000)
        assertEquals(0.2f, mid.centerX, 1e-5f)
        assertEquals(-0.1f, mid.centerY, 1e-5f)
        assertEquals(0.1f, mid.feather, 1e-5f)
        assertEquals(-0.7f, mid.points[0].x, 1e-5f)
        assertEquals(90f, mid.rotation, 0f) // ein Keyframe: gehalten
        // lookAt liefert die ausgewerteten Masken (Vorschau = Export)
        assertEquals(mid, clip.lookAt(1_000_000).masks[0])
        // Punkt einfügen ändert alle Form-Keyframes mit
        t = MaskEdits.insertPoint(t, c, "m1", 0)!!
        val keys = t.findClip(c)!!.keys(shape)
        assertTrue(keys.all { it.points!!.size == 10 })
        assertEquals(5, t.findClip(c)!!.maskAt(t.mask(c, "m1"), 1_000_000).points.size)
    }

    @Test
    fun duplicateCopiesKeyframesAndRemovePrunesThem() {
        var (t, c) = withMask(MaskShape.ELLIPSE)
        t = KeyframeEdits.setKey(t, c, AnimTarget.mask(AnimProperty.MASK_SIZE, "m1"), 0, 0.3f, 0.2f)!!
        t = MaskEdits.duplicate(t, c, "m1", "m2")!!
        val clip = t.findClip(c)!!
        assertEquals(listOf("m1", "m2"), clip.look.masks.map { it.id })
        assertEquals("Ellipse 1 Kopie", clip.look.masks[1].name)
        assertEquals(0.05f, clip.look.masks[1].centerX, 1e-6f)
        assertEquals(0.3f, clip.keys(AnimTarget.mask(AnimProperty.MASK_SIZE, "m2")).single().value, 0f)
        t = MaskEdits.remove(t, c, "m1")!!
        val after = t.findClip(c)!!
        assertEquals(listOf("m2"), after.look.masks.map { it.id })
        assertTrue(after.keyframes.keys.none { it.startsWith("mask:m1:") })
        assertTrue(after.keyframes.containsKey("mask:m2:size"))
        // Reihenfolge
        t = MaskEdits.add(t, c, MaskEdits.create(MaskShape.CIRCLE, "m3", aspect, after.look.masks))!!
        t = MaskEdits.move(t, c, "m3", -1)!!
        assertEquals(listOf("m3", "m2"), t.findClip(c)!!.look.masks.map { it.id })
    }

    @Test
    fun copyAndPasteMaskKeyframes() {
        var (t, c) = withMask(MaskShape.RECTANGLE)
        val shape = AnimTarget.mask(AnimProperty.MASK_SHAPE, "m1")
        t = MaskEdits.edit(t, c, "m1", 0) { m -> m.copy(points = m.points.mapIndexed { i, p -> if (i == 1) p.copy(x = 0.7f) else p }) }!!
        t = KeyframeEdits.addAt(t, c, shape, 500_000)!!
        val clip = t.findClip(c)!!
        val clipboard = KeyframeEdits.copy(t, listOf(KeyframeRef(c, shape.key, clip.sourceAt(500_000))))
        val (pasted, refs) = KeyframeEdits.paste(t, listOf(c), clipboard, 3_000_000)!!
        assertEquals(1, refs.size)
        val keys = pasted.findClip(c)!!.keys(shape)
        assertEquals(2, keys.size)
        assertEquals(0.7f, keys[1].points!![2], 0f)
    }

    @Test
    fun lockedTracksAndAudioClipsAreNotMasked() {
        val (t, c) = withMask(MaskShape.CIRCLE)
        val locked = TimelineOps.updateTrack(t, "V1") { it.copy(isLocked = true) }
        assertNull(MaskEdits.edit(locked, c, "m1", 0) { it.copy(centerX = 0.3f) })
        assertNull(MaskEdits.add(locked, c, MaskEdits.create(MaskShape.SQUARE, "x", aspect, emptyList())))
        val audio = t.track("A1")!!.clips.firstOrNull()
        if (audio != null) assertNull(MaskEdits.add(t, audio.id, MaskEdits.create(MaskShape.SQUARE, "x", aspect, emptyList())))
        // Masken machen den Look nicht neutral; Look-Einfügen behält die Masken des Ziels
        val clip = t.findClip(c)!!
        assertFalse(clip.look.isNeutral)
        val pasted = LookEdits.paste(t, setOf(c), ClipLook(), { "n" })
        assertNull(pasted) // nichts geändert: Masken bleiben
        val reset = LookEdits.reset(LookEdits.setAdjust(t, setOf(c), ColorParam.CONTRAST, 20f)!!, setOf(c), LookSection.ALL)
        assertNotNull(reset)
        assertEquals(1, reset!!.findClip(c)!!.look.masks.size)
        assertEquals(1, LookStudioOps.originalLook(clip.look).masks.size)
    }
}
