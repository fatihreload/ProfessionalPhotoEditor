package com.fatih.photoeditor.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ColorGradeTest {
    @Test
    fun editParamsDefaultIncludesGrade() {
        assertTrue(EditParams().isDefault)
        assertFalse(EditParams(grade = ColorGrade(lutId = "x")).isDefault)
        assertTrue(EditParams(grade = ColorGrade(lutId = "x")).hasPixelEdits)
    }

    @Test
    fun geometryOpsKeepGrade() {
        val g = ColorGrade(wheelShadows = Wheel(120f, 40f))
        val p = EditParams(grade = g).rotated(true).flippedVertically()
        assertEquals(g, p.grade)
    }

    @Test
    fun wheelAndBalanceAccessorsRoundTrip() {
        TonalRange.entries.forEach { r ->
            val g = ColorGrade().withWheel(r, Wheel(10f, 20f)).withBalance(r, RangeBalance(1f, 2f, 3f))
            assertEquals(Wheel(10f, 20f), g.wheel(r))
            assertEquals(RangeBalance(1f, 2f, 3f), g.balance(r))
            assertFalse(g.isNeutral)
        }
    }

    @Test
    fun curveNeutralityIgnoresOnDiagonalPoints() {
        val c = Curves(rgb = listOf(CurvePoint(0f, 0f), CurvePoint(0.5f, 0.5f), CurvePoint(1f, 1f)))
        assertTrue(c.isNeutral)
        assertFalse(Curves(red = listOf(CurvePoint(0f, 0f), CurvePoint(0.5f, 0.7f), CurvePoint(1f, 1f))).isNeutral)
    }
}
