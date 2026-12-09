package com.fatih.photoeditor.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CropMathTest {
    private val eps = 1e-4f

    @Test
    fun fitSquareInLandscapeImage() {
        val r = CropMath.fitAspect(1f, 4000, 3000)
        assertEquals(0.125f, r.left, eps)
        assertEquals(0f, r.top, eps)
        assertEquals(0.875f, r.right, eps)
        assertEquals(1f, r.bottom, eps)
    }

    @Test
    fun fitWideRatioInLandscapeImage() {
        val r = CropMath.fitAspect(16f / 9f, 4000, 3000)
        assertEquals(0f, r.left, eps)
        assertEquals(1f, r.right, eps)
        assertEquals(0.125f, r.top, eps)
        assertEquals(0.875f, r.bottom, eps)
    }

    @Test
    fun moveStaysInsideImage() {
        val r = CropMath.move(CropRect(0.2f, 0.2f, 0.6f, 0.6f), 1f, 1f)
        assertEquals(0.6f, r.left, eps)
        assertEquals(1f, r.right, eps)
        assertEquals(0.6f, r.top, eps)
        assertEquals(1f, r.bottom, eps)
    }

    @Test
    fun freeResizeKeepsMinimumSize() {
        val r = CropMath.resize(CropRect(0.2f, 0.2f, 0.6f, 0.6f), CropHandle.TOP_LEFT, 5f, 5f, null, 1000, 1000)
        assertTrue(r.width >= CropMath.MIN_SIZE - eps)
        assertTrue(r.height >= CropMath.MIN_SIZE - eps)
        assertEquals(0.6f, r.right, eps)
    }

    @Test
    fun lockedResizeKeepsPixelAspect() {
        val start = CropMath.fitAspect(1f, 4000, 3000)
        val r = CropMath.resize(start, CropHandle.BOTTOM_RIGHT, -0.1f, -0.1f, 1f, 4000, 3000)
        val ratio = (r.width * 4000f) / (r.height * 3000f)
        assertEquals(1f, ratio, 1e-3f)
        assertTrue(r.left >= 0f && r.top >= 0f && r.right <= 1f + eps && r.bottom <= 1f + eps)
    }

    @Test
    fun lockedResizeNeverLeavesImage() {
        val start = CropRect(0.3f, 0.3f, 0.6f, 0.6f)
        val r = CropMath.resize(start, CropHandle.BOTTOM_RIGHT, 3f, 3f, 1f, 1000, 1000)
        assertTrue(r.right <= 1f + eps && r.bottom <= 1f + eps)
    }

    @Test
    fun lockedEdgeHandleActsAsMove() {
        val start = CropRect(0.2f, 0.2f, 0.4f, 0.4f)
        val r = CropMath.resize(start, CropHandle.LEFT, 0.1f, 0f, 1f, 1000, 1000)
        assertEquals(start.width, r.width, eps)
        assertEquals(0.3f, r.left, eps)
    }
}
