package com.tingeltangel.videoeditor.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioEffectsTest {

    private val t = Timeline.default()

    @Test
    fun everyAudioTrackHasAnEqualizerAndMasterHasEqCompressorLimiter() {
        t.tracks.filter { it.type == TrackType.AUDIO }.forEach {
            assertEquals(listOf(EffectType.EQUALIZER), it.effects.map { e -> e.type })
            assertEquals(7, it.effects.single().eq!!.bands.size)
        }
        assertEquals(listOf(EffectType.EQUALIZER, EffectType.COMPRESSOR, EffectType.LIMITER), t.master.effects.map { it.type })
        val bands = Equalizer.DEFAULT_BANDS.map { it.type }
        assertEquals(listOf(EqBandType.LOW_CUT, EqBandType.LOW_SHELF, EqBandType.PEAK, EqBandType.PEAK, EqBandType.PEAK, EqBandType.HIGH_SHELF, EqBandType.HIGH_CUT), bands)
        assertEquals("Mitten 2", Equalizer.bandName(3, Equalizer.DEFAULT_BANDS[3]))
    }

    @Test
    fun chainAddRemoveReorderToggle() {
        var x = AudioEffectEdits.add(t, "A1", EffectType.COMPRESSOR, "comp")!!
        x = AudioEffectEdits.add(x, "A1", EffectType.REVERB, "rev")!!
        x = AudioEffectEdits.add(x, "A1", EffectType.DELAY, "dly")!!
        assertEquals(listOf("eq", "comp", "rev", "dly"), AudioEffectEdits.chain(x, "A1")!!.map { it.id })
        x = AudioEffectEdits.move(x, "A1", "dly", -2)!!
        assertEquals(listOf("eq", "dly", "comp", "rev"), AudioEffectEdits.chain(x, "A1")!!.map { it.id })
        x = AudioEffectEdits.move(x, "A1", "eq", 10)!!
        assertEquals("ans Ende", "eq", AudioEffectEdits.chain(x, "A1")!!.last().id)
        assertNull("nichts zu verschieben", AudioEffectEdits.move(x, "A1", "eq", 1))
        x = AudioEffectEdits.setEnabled(x, "A1", "comp", false)!!
        assertFalse(AudioEffectEdits.chain(x, "A1")!!.first { it.id == "comp" }.enabled)
        x = AudioEffectEdits.remove(x, "A1", "rev")!!
        assertEquals(listOf("dly", "comp", "eq"), AudioEffectEdits.chain(x, "A1")!!.map { it.id })
        // Andere Spuren unberührt
        assertEquals(listOf("eq"), AudioEffectEdits.chain(x, "A2")!!.map { it.id })
        // Master-Kette
        val m = AudioEffectEdits.move(t, EffectTargets.MASTER, "master-limiter", -1)!!
        assertEquals(listOf("master-eq", "master-limiter", "master-comp"), m.master.effects.map { it.id })
        // Videospur hat keine Audiokette, gesperrte Spur ist geschützt
        assertNull(AudioEffectEdits.add(t, "V1", EffectType.REVERB, "r"))
        val locked = TimelineOps.updateTrack(t, "A1") { it.copy(isLocked = true) }
        assertNull(AudioEffectEdits.add(locked, "A1", EffectType.REVERB, "r"))
    }

    @Test
    fun paramsAreClampedAndStepped() {
        var x = AudioEffectEdits.add(t, "A1", EffectType.COMPRESSOR, "comp")!!
        x = AudioEffectEdits.setParam(x, "A1", "comp", "ratio", 100f)!!
        assertEquals(20f, AudioEffectEdits.chain(x, "A1")!!.first { it.id == "comp" }.value("ratio"))
        x = AudioEffectEdits.add(x, "A1", EffectType.DELAY, "d")!!
        x = AudioEffectEdits.setParam(x, "A1", "d", "pingpong", 0.7f)!!
        assertEquals(1f, AudioEffectEdits.chain(x, "A1")!!.first { it.id == "d" }.value("pingpong"))
        assertNull("unbekannter Parameter ändert nichts", AudioEffectEdits.setParam(x, "A1", "d", "nope", 1f))
        assertEquals(-18f, AudioEffect.create("c", EffectType.COMPRESSOR).value("threshold"))
    }

    @Test
    fun eqBandEditsAreClamped() {
        val x = AudioEffectEdits.setBand(t, "A2", "eq", 3, EqBand(EqBandType.PEAK, 50_000f, 40f, 0f))!!
        val band = AudioEffectEdits.chain(x, "A2")!!.single().eq!!.bands[3]
        assertEquals(20_000f, band.frequency)
        assertEquals(18f, band.gainDb)
        assertEquals(0.1f, band.q)
        val cut = AudioEffectEdits.setBand(t, "A2", "eq", 0, EqBand(EqBandType.LOW_CUT, 120f, slope = 30))!!
        assertEquals(24, AudioEffectEdits.chain(cut, "A2")!!.single().eq!!.bands[0].slope)
    }

    @Test
    fun presetsApplyAndRoundTrip() {
        val voice = BuiltInPresets.forType(EffectType.EQUALIZER).first { it.name == "Stimme klar" }
        val x = AudioEffectEdits.applyPreset(t, "A1", "eq", voice)!!
        val eq = AudioEffectEdits.chain(x, "A1")!!.single()
        assertEquals(voice.eq, eq.eq)
        val saved = AudioEffectEdits.toPreset(eq, "  Mein EQ ")
        assertEquals("Mein EQ", saved.name)
        assertEquals(eq.eq, saved.eq)
        assertFalse(saved.builtIn)
        // Preset eines anderen Typs wird nicht angewendet
        assertNull(AudioEffectEdits.applyPreset(t, "A1", "eq", BuiltInPresets.others.first()))
        assertTrue(BuiltInPresets.forType(EffectType.REVERB).size >= 2)
    }
}
