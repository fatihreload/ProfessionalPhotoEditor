package com.fatih.photoeditor.engine

import com.fatih.photoeditor.domain.Adjustments
import com.fatih.photoeditor.domain.ColorGrade
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class FiltersTest {
    private fun sample(id: String, r: Float, g: Float, b: Float): FloatArray {
        val o = FloatArray(3)
        Filters.lut(id)!!.sample(r, g, b, o)
        return o
    }

    @Test
    fun idsAreUniqueAndLutsBuild() {
        assertEquals(Filters.all.size, Filters.all.map { it.id }.toSet().size)
        Filters.all.forEach { f ->
            assertNotNull(Filters.lut(f.id))
            val o = sample(f.id, 0.3f, 0.6f, 0.9f)
            o.forEach { assertTrue(it in 0f..1f) }
        }
    }

    @Test
    fun blackAndWhiteProducesGray() {
        val o = sample("bw", 0.8f, 0.3f, 0.2f)
        assertTrue(abs(o[0] - o[1]) < 0.01f && abs(o[1] - o[2]) < 0.01f)
    }

    @Test
    fun warmAndCoolShiftBalance() {
        val warm = sample("warm", 0.5f, 0.5f, 0.5f)
        assertTrue(warm[0] > warm[2])
        val cool = sample("cool", 0.5f, 0.5f, 0.5f)
        assertTrue(cool[2] > cool[0])
    }

    @Test
    fun matteLiftsBlacks() {
        assertTrue(sample("matte", 0f, 0f, 0f)[0] > 0.08f)
    }

    @Test
    fun unknownFilterHasNoLut() {
        assertTrue(Filters.lut("nope") == null && Filters.byId("nope") == null)
    }

    private fun run(px: Int, mix: Float): Int {
        val dst = IntArray(1)
        val plan = AdjustmentMath.Plan(Adjustments(), ColorGrade(), null, Filters.lut("warm"), mix)
        AdjustmentMath.processRows(intArrayOf(px), dst, 1, 1, plan)
        return dst[0]
    }

    @Test
    fun filterStageRespectsIntensity() {
        val gray = (0xFF shl 24) or (128 shl 16) or (128 shl 8) or 128
        val full = run(gray, 1f)
        assertTrue(((full shr 16) and 0xFF) > (full and 0xFF))
        val none = run(gray, 0f)
        assertTrue(abs(((none shr 16) and 0xFF) - 128) <= 1)
        val half = run(gray, 0.5f)
        assertTrue(((half shr 16) and 0xFF) in (((none shr 16) and 0xFF))..(((full shr 16) and 0xFF)))
    }
}
