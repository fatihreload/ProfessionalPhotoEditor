package com.fatih.photoeditor.engine

import com.fatih.photoeditor.domain.Adjustments
import com.fatih.photoeditor.domain.ColorGrade
import com.fatih.photoeditor.domain.CurvePoint
import com.fatih.photoeditor.domain.Curves
import com.fatih.photoeditor.domain.HslBand
import com.fatih.photoeditor.domain.HslMode
import com.fatih.photoeditor.domain.RangeBalance
import com.fatih.photoeditor.domain.Wheel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import kotlin.math.abs

class GradingTest {
    private fun rgb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    private fun r(p: Int) = (p shr 16) and 0xFF
    private fun g(p: Int) = (p shr 8) and 0xFF
    private fun b(p: Int) = p and 0xFF

    private fun run(px: Int, grade: ColorGrade, lut: Lut3D? = null): Int {
        val dst = IntArray(1)
        AdjustmentMath.processRows(intArrayOf(px), dst, 1, 1, AdjustmentMath.Plan(Adjustments(), grade, lut))
        return dst[0]
    }

    // ---- HSL ----
    @Test
    fun hslRedHueShiftMovesTowardOrange() {
        val out = run(rgb(200, 50, 50), ColorGrade().withHsl(HslMode.HUE, HslBand.RED, 100f))
        assertTrue(g(out) > 100)
    }

    @Test
    fun hslRedSaturationMinusHundredDesaturatesRed() {
        val out = run(rgb(200, 50, 50), ColorGrade().withHsl(HslMode.SATURATION, HslBand.RED, -100f))
        assertTrue(abs(r(out) - g(out)) <= 2 && abs(g(out) - b(out)) <= 2)
    }

    @Test
    fun hslBlueBandLeavesRedAlone() {
        val px = rgb(200, 50, 50)
        val out = run(px, ColorGrade().withHsl(HslMode.SATURATION, HslBand.BLUE, -100f))
        assertTrue(abs(r(out) - 200) <= 2 && abs(g(out) - 50) <= 2 && abs(b(out) - 50) <= 2)
    }

    @Test
    fun hslLeavesGraysAlone() {
        val out = run(rgb(120, 120, 120), ColorGrade().withHsl(HslMode.LUMINANCE, HslBand.RED, 100f))
        assertEquals(120, r(out))
    }

    // ---- wheels / balance ----
    @Test
    fun shadowWheelTintsShadowsNotHighlights() {
        val grade = ColorGrade(wheelShadows = Wheel(hue = 0f, amount = 100f))
        val dark = run(rgb(30, 30, 30), grade)
        assertTrue(r(dark) > g(dark))
        val bright = run(rgb(240, 240, 240), grade)
        assertTrue(abs(r(bright) - 240) <= 1 && abs(b(bright) - 240) <= 1)
    }

    @Test
    fun highlightBalanceYellowBlueAddsBlueToHighlights() {
        val grade = ColorGrade(balanceHighlights = RangeBalance(yellowBlue = 100f))
        val out = run(rgb(230, 230, 230), grade)
        assertTrue(b(out) > r(out))
    }

    @Test
    fun midtoneBalanceCyanRedAddsRed() {
        val out = run(rgb(128, 128, 128), ColorGrade(balanceMidtones = RangeBalance(cyanRed = 100f)))
        assertTrue(r(out) > 128 && b(out) < 128)
    }

    // ---- curves ----
    @Test
    fun masterCurveRaisesMidtones() {
        val pts = listOf(CurvePoint(0f, 0f), CurvePoint(0.5f, 0.7f), CurvePoint(1f, 1f))
        val out = run(rgb(128, 128, 128), ColorGrade(curves = Curves(rgb = pts)))
        assertTrue(r(out) > 150)
    }

    @Test
    fun redCurveOnlyAffectsRed() {
        val pts = listOf(CurvePoint(0f, 0f), CurvePoint(0.5f, 0.7f), CurvePoint(1f, 1f))
        val out = run(rgb(128, 128, 128), ColorGrade(curves = Curves(red = pts)))
        assertTrue(r(out) > 150)
        assertTrue(abs(g(out) - 128) <= 1 && abs(b(out) - 128) <= 1)
    }

    @Test
    fun curveLutIsMonotoneAndHitsEndpoints() {
        val pts = listOf(CurvePoint(0f, 0.1f), CurvePoint(0.3f, 0.6f), CurvePoint(0.7f, 0.65f), CurvePoint(1f, 0.9f))
        val lut = CurveMath.buildLut(pts)
        for (i in 1..255) assertTrue(lut[i] >= lut[i - 1])
        assertTrue(abs(lut[0] - 26) <= 1)
        assertTrue(abs(lut[255] - 230) <= 1)
    }

    @Test
    fun identityCurveIsIdentity() {
        val lut = CurveMath.buildLut(Curves.IDENTITY)
        for (i in 0..255) assertTrue(abs(lut[i] - i) <= 1)
    }

    // ---- LUT ----
    @Test
    fun cubeParserReadsIdentityLut() {
        val text = """
            # test
            TITLE "id"
            LUT_3D_SIZE 2
            0 0 0
            1 0 0
            0 1 0
            1 1 0
            0 0 1
            1 0 1
            0 1 1
            1 1 1
        """.trimIndent()
        val lut = CubeParser.parse(text)
        val o = FloatArray(3)
        lut.sample(0.25f, 0.5f, 0.75f, o)
        assertEquals(0.25f, o[0], 1e-4f)
        assertEquals(0.5f, o[1], 1e-4f)
        assertEquals(0.75f, o[2], 1e-4f)
    }

    @Test
    fun cubeParserRejectsBadInput() {
        try { CubeParser.parse("LUT_1D_SIZE 4\n0 0 0"); fail() } catch (e: IllegalArgumentException) {}
        try { CubeParser.parse("LUT_3D_SIZE 2\n0 0 0"); fail() } catch (e: IllegalArgumentException) {}
        try { CubeParser.parse("hello"); fail() } catch (e: Exception) {}
    }

    @Test
    fun identityLutKeepsPixels() {
        val px = rgb(40, 130, 220)
        val out = run(px, ColorGrade(lutId = "x"), Lut3D.identity(17))
        assertTrue(abs(r(out) - 40) <= 1 && abs(g(out) - 130) <= 1 && abs(b(out) - 220) <= 1)
    }

    @Test
    fun lutIntensityZeroDoesNothing() {
        val mono = BuiltInLuts.create("builtin:mono")!!
        val px = rgb(200, 50, 50)
        val out = run(px, ColorGrade(lutId = "x", lutIntensity = 0f), mono)
        assertEquals(200, r(out))
        assertEquals(50, g(out))
    }

    @Test
    fun monoBuiltInProducesGray() {
        val mono = BuiltInLuts.create("builtin:mono")!!
        val out = run(rgb(200, 50, 50), ColorGrade(lutId = "x"), mono)
        assertTrue(abs(r(out) - g(out)) <= 1 && abs(g(out) - b(out)) <= 1)
    }

    @Test
    fun allBuiltInLutsExist() {
        BuiltInLuts.all.forEach { assertTrue(BuiltInLuts.create(it.id) != null) }
    }

    @Test
    fun gradeNeutralityRules() {
        assertTrue(ColorGrade().isNeutral)
        assertFalse(ColorGrade(lutId = "x").isNeutral)
        assertFalse(ColorGrade().withHsl(HslMode.HUE, HslBand.BLUE, 5f).isNeutral)
        assertTrue(ColorGrade().withHsl(HslMode.HUE, HslBand.BLUE, 5f).resetHsl().isNeutral)
    }
}
