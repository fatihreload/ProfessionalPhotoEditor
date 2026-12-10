package com.fatih.photoeditor.engine

import com.fatih.photoeditor.domain.Adjustments
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class AdjustmentMathTest {
    private fun rgb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    private fun r(p: Int) = (p shr 16) and 0xFF
    private fun g(p: Int) = (p shr 8) and 0xFF
    private fun b(p: Int) = p and 0xFF

    private fun run(pixel: Int, a: Adjustments): Int {
        val dst = IntArray(1)
        AdjustmentMath.processRows(intArrayOf(pixel), dst, 1, 1, AdjustmentMath.Plan(a))
        return dst[0]
    }

    @Test
    fun neutralLutsAreIdentity() {
        val luts = AdjustmentMath.buildLuts(Adjustments())
        for (c in 0..2) for (i in 0..255) assertTrue(abs(luts[c][i] - i) <= 1)
    }

    @Test
    fun neutralKeepsPixelsAndAlpha() {
        val px = (0x80 shl 24) or (10 shl 16) or (200 shl 8) or 77
        val out = run(px, Adjustments())
        assertEquals(0x80, (out shr 24) and 0xFF)
        assertTrue(abs(r(out) - 10) <= 1 && abs(g(out) - 200) <= 1 && abs(b(out) - 77) <= 1)
    }

    @Test
    fun exposureBrightensAndDarkens() {
        val mid = rgb(100, 100, 100)
        assertTrue(r(run(mid, Adjustments(exposure = 50f))) > 100)
        assertTrue(r(run(mid, Adjustments(exposure = -50f))) < 100)
    }

    @Test
    fun brightnessAndContrastBehave() {
        val mid = rgb(100, 100, 100)
        assertTrue(r(run(mid, Adjustments(brightness = 60f))) > 100)
        val dark = rgb(60, 60, 60)
        val bright = rgb(200, 200, 200)
        assertTrue(r(run(dark, Adjustments(contrast = 50f))) < 60)
        assertTrue(r(run(bright, Adjustments(contrast = 50f))) > 200)
    }

    @Test
    fun saturationMinusHundredGivesGray() {
        val out = run(rgb(200, 100, 50), Adjustments(saturation = -100f))
        assertEquals(r(out), g(out))
        assertEquals(g(out), b(out))
    }

    @Test
    fun warmTemperatureAddsRedRemovesBlue() {
        val out = run(rgb(128, 128, 128), Adjustments(temperature = 50f))
        assertTrue(r(out) > b(out))
        val cool = run(rgb(128, 128, 128), Adjustments(temperature = -50f))
        assertTrue(b(cool) > r(cool))
    }

    @Test
    fun negativeHighlightsOnlyAffectBrightAreas() {
        val a = Adjustments(highlights = -80f)
        assertTrue(r(run(rgb(230, 230, 230), a)) < 230)
        assertTrue(abs(r(run(rgb(20, 20, 20), a)) - 20) <= 1)
    }

    @Test
    fun shadowsLiftDarkAreas() {
        assertTrue(r(run(rgb(50, 50, 50), Adjustments(shadows = 80f))) > 50)
    }

    @Test
    fun vibranceBoostsMutedMoreThanVivid() {
        val a = Adjustments(vibrance = 100f)
        val muted = run(rgb(130, 120, 110), a)
        assertTrue((r(muted) - b(muted)) > 20)
        val vivid = run(rgb(255, 0, 0), a)
        assertEquals(255, r(vivid))
        assertEquals(0, g(vivid))
    }
}
