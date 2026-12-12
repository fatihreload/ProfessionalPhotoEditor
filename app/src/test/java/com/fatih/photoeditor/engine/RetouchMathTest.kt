package com.fatih.photoeditor.engine

import com.fatih.photoeditor.domain.RetouchOp
import com.fatih.photoeditor.domain.RetouchPoint
import com.fatih.photoeditor.domain.RetouchTool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class RetouchMathTest {
    private fun rgb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    private fun r(p: Int) = (p shr 16) and 0xFF
    private fun g(p: Int) = (p shr 8) and 0xFF
    private fun b(p: Int) = p and 0xFF

    private fun surface(w: Int, h: Int, f: (Int, Int) -> Int): ArraySurface {
        val s = ArraySurface(w, h)
        for (y in 0 until h) for (x in 0 until w) s.data[y * w + x] = f(x, y)
        return s
    }

    private fun op(tool: RetouchTool, nx: Float, ny: Float, radius: Float, strength: Float = 100f, ox: Float = 0f, oy: Float = 0f) =
        RetouchOp(tool, listOf(RetouchPoint(nx, ny)), radius, strength, 0.5f, ox, oy)

    @Test
    fun dabsAreSpacedAlongThePath() {
        val (xs, ys) = RetouchMath.dabsAlong(floatArrayOf(0f, 10f), floatArrayOf(0f, 0f), 2.5f)
        assertEquals(5, xs.size)
        assertEquals(7.5f, xs[3], 1e-4f)
        assertEquals(0f, ys[3], 1e-4f)
        assertEquals(1, RetouchMath.dabsAlong(floatArrayOf(3f), floatArrayOf(4f), 2f).first.size)
    }

    @Test
    fun falloffIsOneInsideAndZeroOutside() {
        assertEquals(1f, RetouchMath.falloff(1f, 10f, 0.5f), 1e-6f)
        assertEquals(0f, RetouchMath.falloff(10f, 10f, 0.5f), 1e-6f)
        val mid = RetouchMath.falloff(7.5f, 10f, 0.5f)
        assertTrue(mid > 0f && mid < 1f)
    }

    @Test
    fun cloneCopiesFromTheSourceOffset() {
        val s = surface(40, 40) { x, _ -> if (x < 20) rgb(255, 0, 0) else rgb(0, 0, 255) }
        RetouchMath.apply(s, op(RetouchTool.CLONE, 0.75f, 0.5f, 0.1f, ox = -0.5f))
        val p = s.data[20 * 40 + 30]
        assertTrue(r(p) > 240 && b(p) < 15)
        val far = s.data[5 * 40 + 36]
        assertEquals(255, b(far))
    }

    @Test
    fun healKeepsTheTargetColor() {
        val s = surface(40, 40) { x, _ -> if (x < 20) rgb(255, 0, 0) else rgb(0, 0, 255) }
        RetouchMath.apply(s, op(RetouchTool.HEAL, 0.75f, 0.5f, 0.1f, ox = -0.5f))
        val p = s.data[20 * 40 + 30]
        assertTrue(b(p) > 235 && r(p) < 20)
    }

    @Test
    fun spotHealRemovesABlemish() {
        val skin = rgb(200, 150, 130)
        val s = surface(60, 60) { x, y -> if (x in 29..31 && y in 29..31) rgb(120, 60, 60) else skin }
        RetouchMath.apply(s, op(RetouchTool.BLEMISH, 0.5f, 0.5f, 0.05f))
        for ((x, y) in listOf(30 to 30, 29 to 29, 30 to 29, 29 to 30)) {
            val p = s.data[y * 60 + x]
            assertTrue("pixel $x,$y was ${r(p)}", abs(r(p) - 200) <= 6 && abs(g(p) - 150) <= 6)
        }
    }

    @Test
    fun eraserFillsTheHoleFromItsSurroundings() {
        val s = surface(64, 64) { x, y ->
            if (x in 27..36 && y in 27..36) rgb(0, 0, 0) else rgb(x * 4, 100, 50)
        }
        RetouchMath.apply(s, op(RetouchTool.ERASER, 0.5f, 0.5f, 0.2f))
        val p = s.data[32 * 64 + 32]
        assertTrue("center red was ${r(p)}", r(p) in 80..180)
        assertTrue(g(p) in 70..130)
    }

    @Test
    fun skinSmoothingReducesLocalContrastOnSkinTones() {
        val s = surface(48, 48) { x, y -> if ((x + y) % 2 == 0) rgb(190, 140, 110) else rgb(210, 160, 130) }
        val before = abs(r(s.data[24 * 48 + 24]) - r(s.data[24 * 48 + 25]))
        RetouchMath.apply(s, op(RetouchTool.SMOOTH, 0.5f, 0.5f, 0.4f))
        val after = abs(r(s.data[24 * 48 + 24]) - r(s.data[24 * 48 + 25]))
        assertEquals(20, before)
        assertTrue("after=$after", after < 12)
    }

    @Test
    fun smoothingLeavesPixelsOutsideTheBrushAlone() {
        val s = surface(100, 100) { x, y -> if ((x + y) % 2 == 0) rgb(190, 140, 110) else rgb(210, 160, 130) }
        val corner = s.data[2 * 100 + 2]
        RetouchMath.apply(s, op(RetouchTool.SMOOTH, 0.5f, 0.5f, 0.05f))
        assertEquals(corner, s.data[2 * 100 + 2])
    }

    @Test
    fun wrinkleToolSoftensADarkLine() {
        val skin = rgb(200, 150, 130)
        val line = rgb(170, 120, 100)
        val s = surface(80, 80) { _, y -> if (y == 40) line else skin }
        RetouchMath.apply(s, op(RetouchTool.WRINKLE, 0.5f, 0.5f, 0.3f))
        val p = s.data[40 * 80 + 40]
        assertTrue("line red was ${r(p)}", r(p) > 170)
    }

    @Test
    fun teethWhiteningRemovesYellowButNotLips() {
        val s = surface(20, 20) { x, _ -> if (x < 10) rgb(225, 215, 170) else rgb(200, 60, 70) }
        RetouchMath.apply(s, op(RetouchTool.TEETH, 0.5f, 0.5f, 0.6f))
        val tooth = s.data[10 * 20 + 5]
        assertTrue("tooth blue was ${b(tooth)}", b(tooth) > 190)
        val lip = s.data[10 * 20 + 15]
        assertTrue(abs(r(lip) - 200) <= 1 && abs(g(lip) - 60) <= 1 && abs(b(lip) - 70) <= 1)
    }

    @Test
    fun eyeToolAddsLocalContrastAtEdges() {
        val s = surface(40, 20) { x, _ -> if (x < 20) rgb(100, 100, 100) else rgb(160, 160, 160) }
        RetouchMath.apply(s, op(RetouchTool.EYES, 0.5f, 0.5f, 0.2f))
        assertTrue(r(s.data[10 * 40 + 20]) > 160)
        assertTrue(r(s.data[10 * 40 + 19]) < 100)
    }

    @Test
    fun zeroStrengthChangesNothing() {
        val s = surface(30, 30) { x, y -> rgb(x * 8, y * 8, 60) }
        val copy = s.data.copyOf()
        for (tool in RetouchTool.entries) {
            RetouchMath.apply(s, op(tool, 0.5f, 0.5f, 0.2f, strength = 0f, ox = 0.1f))
        }
        for (i in copy.indices) {
            assertTrue(abs(r(copy[i]) - r(s.data[i])) <= 1 && abs(b(copy[i]) - b(s.data[i])) <= 1)
        }
    }

    @Test
    fun strokesNearTheBorderDoNotCrash() {
        val s = surface(50, 50) { x, y -> rgb(x * 5, y * 5, 90) }
        for (tool in RetouchTool.entries) {
            RetouchMath.apply(s, RetouchOp(tool, listOf(RetouchPoint(0f, 0f), RetouchPoint(1f, 1f)), 0.1f, 80f, 0.5f, 0.3f, -0.2f))
            RetouchMath.apply(s, op(tool, 1f, 1f, 0.2f, ox = 0.5f, oy = 0.5f))
        }
        assertEquals(2500, s.data.size)
    }

    @Test
    fun inpaintGridFillsUnknownCellsWithinTheKnownRange() {
        val w = 20
        val h = 20
        val color = FloatArray(w * h * 3)
        val known = BooleanArray(w * h) { i -> (i % w) < 6 || (i % w) > 13 }
        for (i in 0 until w * h) {
            val v = if (i % w < 6) 50f else 200f
            color[i * 3] = v; color[i * 3 + 1] = v; color[i * 3 + 2] = v
        }
        val out = RetouchMath.inpaintGrid(color, known, w, h)
        val mid = out[(10 * w + 10) * 3]
        assertTrue("mid=$mid", mid in 50f..200f)
    }
}
