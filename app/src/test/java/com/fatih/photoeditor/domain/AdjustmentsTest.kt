package com.fatih.photoeditor.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdjustmentsTest {
    @Test
    fun getAndWithRoundTripForEveryParam() {
        AdjustParam.entries.forEach { p ->
            val a = Adjustments().with(p, 42f)
            assertEquals(42f, a[p], 0f)
            assertFalse(a.isNeutral)
            assertTrue(a.with(p, 0f).isNeutral)
        }
    }

    @Test
    fun adjustmentsAffectDefaultDetection() {
        assertTrue(EditParams().isDefault)
        assertFalse(EditParams(adjust = Adjustments(exposure = 10f)).isDefault)
    }

    @Test
    fun geometryOpsKeepAdjustments() {
        val p = EditParams(adjust = Adjustments(contrast = 30f)).rotated(true).flippedHorizontally()
        assertEquals(30f, p.adjust.contrast, 0f)
    }
}
