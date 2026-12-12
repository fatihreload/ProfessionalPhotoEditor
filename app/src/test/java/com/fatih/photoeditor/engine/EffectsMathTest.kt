package com.fatih.photoeditor.engine

import com.fatih.photoeditor.domain.Effects
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class EffectsMathTest {
    private fun rgb(v: Int) = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
    private fun red(p: Int) = (p shr 16) and 0xFF
    private fun flat(w: Int, h: Int, v: Int) = IntArray(w * h) { rgb(v) }
    private fun halves(w: Int, h: Int, left: Int, right: Int) =
        IntArray(w * h) { rgb(if (it % w < w / 2) left else right) }

    private fun std(px: IntArray): Double {
        val m = px.map { red(it) }.average()
        return Math.sqrt(px.map { (red(it) - m) * (red(it) - m) }.average())
    }

    @Test
    fun neutralEffectsKeepPixels() {
        val px = halves(16, 16, 40, 200)
        val copy = px.copyOf()
        assertTrue(EffectsMath.apply(px, 16, 16, Effects()))
        assertTrue(px.contentEquals(copy))
    }

    @Test
    fun negativeVignetteDarkensCornersNotCenter() {
        val px = flat(64, 64, 128)
        EffectsMath.apply(px, 64, 64, Effects(vignette = -100f))
        assertTrue(abs(red(px[32 * 64 + 32]) - 128) <= 1)
        assertTrue(red(px[0]) < 100)
    }

    @Test
    fun positiveVignetteLightensCorners() {
        val px = flat(64, 64, 100)
        EffectsMath.apply(px, 64, 64, Effects(vignette = 100f))
        assertTrue(red(px[0]) > 120)
    }

    @Test
    fun grainAddsVariation() {
        val px = flat(64, 64, 128)
        EffectsMath.apply(px, 64, 64, Effects(grain = 100f))
        assertTrue(px.map { red(it) }.toSet().size > 5)
    }

    @Test
    fun sharpnessBoostsEdgeContrast() {
        val px = halves(32, 32, 100, 150)
        EffectsMath.apply(px, 32, 32, Effects(sharpness = 100f))
        assertTrue(red(px[10 * 32 + 16]) > 150)
        assertTrue(red(px[10 * 32 + 15]) < 100)
    }

    @Test
    fun clarityBoostsMidtoneEdge() {
        val px = halves(32, 32, 110, 140)
        EffectsMath.apply(px, 32, 32, Effects(clarity = 100f))
        assertTrue(red(px[10 * 32 + 16]) > 140)
        assertTrue(red(px[10 * 32 + 15]) < 110)
    }

    @Test
    fun noiseReductionReducesVariance() {
        val px = IntArray(32 * 32) { rgb(if ((it % 32 + it / 32) % 2 == 0) 108 else 148) }
        val before = std(px)
        EffectsMath.apply(px, 32, 32, Effects(noiseReduction = 100f))
        assertTrue(std(px) < before)
    }

    @Test
    fun dehazeIncreasesContrastOfHazyImage() {
        val px = halves(32, 32, 180, 200)
        EffectsMath.apply(px, 32, 32, Effects(dehaze = 100f))
        val diff = red(px[10 * 32 + 29]) - red(px[10 * 32 + 2])
        assertTrue(diff > 40)
    }

    @Test
    fun negativeDehazeAddsHaze() {
        val px = flat(16, 16, 50)
        EffectsMath.apply(px, 16, 16, Effects(dehaze = -100f))
        assertTrue(red(px[0]) > 50)
    }

    @Test
    fun cancellationStopsProcessing() {
        val px = halves(32, 32, 100, 150)
        assertFalse(EffectsMath.apply(px, 32, 32, Effects(clarity = 50f), cancelled = { true }))
    }

    @Test
    fun boxBlurKeepsFlatImagesFlat() {
        val src = ByteArray(20 * 20) { 77 }
        val work = ByteArray(20 * 20)
        val out = ByteArray(20 * 20)
        EffectsMath.boxBlur(src, work, out, 20, 20, 3)
        out.forEach { assertEquals(77, it.toInt() and 0xFF) }
    }
}
