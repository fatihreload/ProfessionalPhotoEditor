package com.fatih.photoeditor.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EffectsTest {
    @Test
    fun getWithRoundTrip() {
        EffectParam.entries.forEach { p ->
            val e = Effects().with(p, 30f)
            assertEquals(30f, e[p], 0f)
            assertFalse(e.isNeutral)
            assertTrue(e.with(p, 0f).isNeutral)
        }
    }

    @Test
    fun mixAddsAndClamps() {
        val m = Effects(clarity = 80f, grain = 10f).mix(Effects(clarity = 50f, grain = 40f, vignette = -20f), 1f)
        assertEquals(100f, m.clarity, 0f)
        assertEquals(50f, m.grain, 0f)
        assertEquals(-20f, m.vignette, 0f)
        assertEquals(Effects(), Effects().mix(Effects(clarity = 50f), 0f))
    }

    @Test
    fun mixClampsUnsignedParamsAtZero() {
        assertEquals(0f, Effects(sharpness = 10f).mix(Effects(sharpness = -50f), 1f).sharpness, 0f)
    }

    @Test
    fun editParamsAccountForFilterAndEffects() {
        assertTrue(EditParams().isDefault)
        assertFalse(EditParams(filterId = "warm").isDefault)
        assertTrue(EditParams(filterId = "warm").hasPixelEdits)
        assertFalse(EditParams(effects = Effects(grain = 5f)).isDefault)
        val p = EditParams(filterId = "warm", effects = Effects(grain = 5f)).rotated(true).flippedHorizontally()
        assertEquals("warm", p.filterId)
        assertEquals(5f, p.effects.grain, 0f)
    }
}
