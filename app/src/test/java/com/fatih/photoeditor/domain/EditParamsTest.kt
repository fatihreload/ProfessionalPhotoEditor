package com.fatih.photoeditor.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EditParamsTest {
    private val eps = 1e-5f

    private fun assertRect(e: CropRect, a: CropRect) {
        assertEquals(e.left, a.left, eps)
        assertEquals(e.top, a.top, eps)
        assertEquals(e.right, a.right, eps)
        assertEquals(e.bottom, a.bottom, eps)
    }

    @Test
    fun fourClockwiseRotationsAreIdentity() {
        val crop = CropRect(0.1f, 0.2f, 0.6f, 0.9f)
        var p = EditParams(crop = crop)
        repeat(4) { p = p.rotated(true) }
        assertEquals(0, p.rotationTurns)
        assertRect(crop, p.crop)
    }

    @Test
    fun rotateThenCounterClockwiseIsIdentity() {
        val crop = CropRect(0.1f, 0.2f, 0.6f, 0.9f)
        val p = EditParams(crop = crop).rotated(true).rotated(false)
        assertEquals(0, p.rotationTurns)
        assertRect(crop, p.crop)
    }

    @Test
    fun flipsTwiceAreIdentity() {
        val crop = CropRect(0.1f, 0.2f, 0.6f, 0.9f)
        val p = EditParams(crop = crop).flippedHorizontally().flippedHorizontally().flippedVertically().flippedVertically()
        assertFalse(p.flipH)
        assertFalse(p.flipV)
        assertRect(crop, p.crop)
    }

    @Test
    fun rotationSwapsFlipAxes() {
        val p = EditParams().flippedHorizontally().rotated(true)
        assertEquals(1, p.rotationTurns)
        assertFalse(p.flipH)
        assertTrue(p.flipV)
    }

    @Test
    fun clockwiseCropMapping() {
        val r = CropRect(0f, 0f, 0.5f, 0.25f).rotatedClockwise()
        assertRect(CropRect(0.75f, 0f, 1f, 0.5f), r)
    }

    @Test
    fun orientedSizeSwapsOnOddTurns() {
        assertEquals(300 to 400, EditParams(rotationTurns = 1).orientedSize(400, 300))
        assertEquals(400 to 300, EditParams(rotationTurns = 2).orientedSize(400, 300))
    }

    @Test
    fun defaultDetection() {
        assertTrue(EditParams().isDefault)
        assertFalse(EditParams().rotated(true).isDefault)
        assertFalse(EditParams(crop = CropRect(0.1f, 0.1f, 0.9f, 0.9f)).isDefault)
    }

    @Test
    fun pixelRectIsClampedAndNonEmpty() {
        assertEquals(PixelRect(0, 0, 100, 50), CropRect.FULL.toPixelRect(100, 50))
        val tiny = CropRect(0.5f, 0.5f, 0.5f, 0.5f).toPixelRect(100, 100)
        assertTrue(tiny.width >= 1 && tiny.height >= 1)
    }
}
