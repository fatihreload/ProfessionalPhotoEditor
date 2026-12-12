package com.fatih.photoeditor.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RetouchDomainTest {
    @Test
    fun orientationMappingRoundTripsForEveryRotationAndFlip() {
        for (turns in 0..3) for (fh in listOf(false, true)) for (fv in listOf(false, true)) {
            val o = Orientation(turns, fh, fv)
            for ((x, y) in listOf(0.1f to 0.2f, 0.9f to 0.35f, 0.5f to 0.5f)) {
                val (ox, oy) = o.toOriented(x, y)
                val (sx, sy) = o.toSource(ox, oy)
                assertEquals("turns=$turns fh=$fh fv=$fv", x, sx, 1e-5f)
                assertEquals(y, sy, 1e-5f)
            }
        }
    }

    @Test
    fun clockwiseRotationMovesTopLeftToTopRight() {
        val (x, y) = Orientation(turns = 1).toOriented(0f, 0f)
        assertEquals(1f, x, 1e-6f)
        assertEquals(0f, y, 1e-6f)
    }

    @Test
    fun orientationMatchesEditParamsRotationHelpers() {
        // rotating EditParams clockwise must agree with Orientation.toOriented for a source point
        val p = EditParams().flippedHorizontally().rotated(true)
        val (ox, oy) = p.orientation.toOriented(0.2f, 0.7f)
        val (sx, sy) = p.orientation.toSource(ox, oy)
        assertEquals(0.2f, sx, 1e-5f)
        assertEquals(0.7f, sy, 1e-5f)
    }

    @Test
    fun retouchCountsAsAnEditAndSurvivesGeometryChanges() {
        val op = RetouchOp(RetouchTool.SMOOTH, listOf(RetouchPoint(0.5f, 0.5f)), 0.05f, 60f)
        val p = EditParams(retouch = Retouch(listOf(op)))
        assertFalse(p.isDefault)
        assertFalse(p.hasPixelEdits)
        assertEquals(p.retouch, p.rotated(true).flippedVertically().retouch)
        assertTrue(EditParams().isDefault)
    }

    @Test
    fun everyToolHasSaneDefaults() {
        RetouchTool.entries.forEach {
            assertTrue(it.label.isNotBlank() && it.hint.isNotBlank())
            assertTrue(it.defaultPercent in 1f..12f)
            assertTrue(it.defaultStrength in 0f..100f)
        }
        assertTrue(RetouchTool.CLONE.needsSource && RetouchTool.HEAL.needsSource && !RetouchTool.SMOOTH.needsSource)
    }
}
