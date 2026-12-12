package com.fatih.photoeditor.engine

import com.fatih.photoeditor.domain.Adjustments
import com.fatih.photoeditor.domain.ColorGrade
import com.fatih.photoeditor.domain.HslBand
import com.fatih.photoeditor.domain.RangeBalance
import com.fatih.photoeditor.domain.TonalRange
import com.fatih.photoeditor.domain.Wheel
import java.util.stream.IntStream
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Pure (Android-free) pixel math. Pipeline per pixel:
 * 1. per-channel LUT (white balance, exposure, tone, then curves)
 * 2. saturation / vibrance
 * 3. HSL per-band hue/sat/lum
 * 4. color wheels + color balance (shadow/mid/highlight weighted)
 * 5. 3D LUT with intensity
 */
object AdjustmentMath {

    class Plan(
        a: Adjustments,
        g: ColorGrade = ColorGrade(),
        lutData: Lut3D? = null,
        filterLutData: Lut3D? = null,
        filterMixValue: Float = 0f,
    ) {
        val luts: Array<IntArray> = applyCurves(buildLuts(a), g)
        val saturation: Float = 1f + a.saturation / 100f
        val vibrance: Float = a.vibrance / 100f
        val needsColor: Boolean = a.saturation != 0f || a.vibrance != 0f

        val hueTab: FloatArray? = if (g.hasHsl) hslTable(g.hslHue, 30f) else null
        val satTab: FloatArray? = if (g.hasHsl) hslTable(g.hslSat, 1f) else null
        val lumTab: FloatArray? = if (g.hasHsl) hslTable(g.hslLum, 0.25f) else null

        val needsToning: Boolean = g.hasToning
        val offShadows: FloatArray = offsets(g.wheelShadows, g.balanceShadows)
        val offMids: FloatArray = offsets(g.wheelMidtones, g.balanceMidtones)
        val offHighs: FloatArray = offsets(g.wheelHighlights, g.balanceHighlights)

        val lut: Lut3D? = if (g.lutId != null && g.lutIntensity > 0f) lutData else null
        val lutMix: Float = g.lutIntensity / 100f

        val filterLut: Lut3D? = if (filterMixValue > 0f) filterLutData else null
        val filterMix: Float = filterMixValue

        val needsPost: Boolean = hueTab != null || needsToning || lut != null || filterLut != null
    }

    private fun smoothstep(e0: Float, e1: Float, x: Float): Float {
        val t = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    private fun bump(y: Float, center: Float, sigma: Float): Float {
        val d = (y - center) / sigma
        return exp(-(d * d))
    }

    private fun toLinear(x: Float): Float =
        if (x <= 0.04045f) x / 12.92f else ((x + 0.055f) / 1.055f).pow(2.4f)

    private fun toSrgb(x: Float): Float =
        if (x <= 0.0031308f) x * 12.92f else 1.055f * x.pow(1f / 2.4f) - 0.055f

    /** Returns [R, G, B] LUTs for exposure / white balance / tone. */
    fun buildLuts(a: Adjustments): Array<IntArray> {
        val expGain = 2f.pow(a.exposure / 100f * 3f) // +/-3 EV
        val t = a.temperature / 100f
        val ti = a.tint / 100f
        val gains = floatArrayOf(1f + 0.35f * t, 1f - 0.30f * ti, 1f - 0.35f * t)
        val br = a.brightness / 100f
        val co = a.contrast / 100f
        val hi = a.highlights / 100f
        val sh = a.shadows / 100f
        val wh = a.whites / 100f
        val bl = a.blacks / 100f

        return Array(3) { c ->
            IntArray(256) { i ->
                var y = toSrgb((toLinear(i / 255f) * gains[c] * expGain).coerceIn(0f, 1f))
                if (br != 0f) y = y.pow(2f.pow(-br))
                if (sh != 0f) y += sh * 0.35f * bump(y, 0.2f, 0.2f)
                if (hi != 0f) y += hi * 0.35f * bump(y, 0.8f, 0.2f)
                if (wh != 0f) y += wh * 0.25f * smoothstep(0.5f, 1f, y)
                if (bl != 0f) y += bl * 0.25f * (1f - smoothstep(0f, 0.5f, y))
                if (co != 0f) y = 0.5f + (y - 0.5f) * (1f + co)
                (y.coerceIn(0f, 1f) * 255f + 0.5f).toInt()
            }
        }
    }

    /** Folds RGB-master and per-channel curves into the tone LUTs. */
    private fun applyCurves(tone: Array<IntArray>, g: ColorGrade): Array<IntArray> {
        if (g.curves.isNeutral) return tone
        val master = CurveMath.buildLut(g.curves.rgb)
        val chan = arrayOf(
            CurveMath.buildLut(g.curves.red),
            CurveMath.buildLut(g.curves.green),
            CurveMath.buildLut(g.curves.blue),
        )
        return Array(3) { c -> IntArray(256) { i -> chan[c][master[tone[c][i]]] } }
    }

    private fun hslTable(v: List<Float>, scale: Float): FloatArray {
        val centers = HslBand.entries.map { it.centerDeg }
        val n = centers.size
        return FloatArray(360) { deg ->
            var k = n - 1
            for (j in 0 until n) if (deg >= centers[j]) k = j
            val c0 = centers[k]
            val c1 = if (k == n - 1) 360f else centers[k + 1]
            val t = (deg - c0) / (c1 - c0)
            (v[k] * (1f - t) + v[(k + 1) % n] * t) / 100f * scale
        }
    }

    private fun hsvToRgb(hue: Float): FloatArray {
        val hh = (((hue % 360f) + 360f) % 360f) / 60f
        val i = hh.toInt()
        val f = hh - i
        return when (i % 6) {
            0 -> floatArrayOf(1f, f, 0f)
            1 -> floatArrayOf(1f - f, 1f, 0f)
            2 -> floatArrayOf(0f, 1f, f)
            3 -> floatArrayOf(0f, 1f - f, 1f)
            4 -> floatArrayOf(f, 0f, 1f)
            else -> floatArrayOf(1f, 0f, 1f - f)
        }
    }

    /** RGB offset (0..1 units) for one tonal range from its wheel and balance sliders. */
    private fun offsets(w: Wheel, b: RangeBalance): FloatArray {
        val o = FloatArray(3)
        if (w.amount != 0f) {
            val c = hsvToRgb(w.hue)
            val luma = 0.299f * c[0] + 0.587f * c[1] + 0.114f * c[2]
            val k = w.amount / 100f * 0.25f
            for (i in 0..2) o[i] += (c[i] - luma) * k
        }
        val kb = 0.12f / 100f
        o[0] += (b.cyanRed - 0.5f * b.magentaGreen - 0.5f * b.yellowBlue) * kb
        o[1] += (b.magentaGreen - 0.5f * b.cyanRed - 0.5f * b.yellowBlue) * kb
        o[2] += (b.yellowBlue - 0.5f * b.cyanRed - 0.5f * b.magentaGreen) * kb
        return o
    }

    private fun hueToRgb(p: Float, q: Float, t0: Float): Float {
        var t = t0
        if (t < 0f) t += 1f
        if (t > 1f) t -= 1f
        return when {
            t < 1f / 6f -> p + (q - p) * 6f * t
            t < 0.5f -> q
            t < 2f / 3f -> p + (q - p) * (2f / 3f - t) * 6f
            else -> p
        }
    }

    /** Processes [rows] rows of ARGB pixels from [src] into [dst] (parallel over rows). */
    fun processRows(src: IntArray, dst: IntArray, width: Int, rows: Int, plan: Plan) {
        val lr = plan.luts[0]
        val lg = plan.luts[1]
        val lb = plan.luts[2]
        val color = plan.needsColor
        val sat = plan.saturation
        val vib = plan.vibrance
        val post = plan.needsPost
        val hueTab = plan.hueTab
        val satTab = plan.satTab
        val lumTab = plan.lumTab
        val toning = plan.needsToning
        val oS = plan.offShadows
        val oM = plan.offMids
        val oH = plan.offHighs
        val lut = plan.lut
        val lutMix = plan.lutMix
        val fLut = plan.filterLut
        val fMix = plan.filterMix
        val inv = 1f / 255f

        IntStream.range(0, rows).parallel().forEach { row ->
            val tmp = FloatArray(3)
            val start = row * width
            val end = start + width
            for (i in start until end) {
                val p = src[i]
                var r = lr[(p shr 16) and 0xFF]
                var g = lg[(p shr 8) and 0xFF]
                var b = lb[p and 0xFF]
                if (color) {
                    val mx = max(r, max(g, b))
                    val mn = min(r, min(g, b))
                    val s = if (mx == 0) 0f else (mx - mn).toFloat() / mx
                    val vf = if (vib >= 0f) 1f + vib * (1f - s) else 1f + vib * (0.5f + 0.5f * s)
                    val f = max(0f, sat * vf)
                    val l = 0.299f * r + 0.587f * g + 0.114f * b
                    r = (l + (r - l) * f + 0.5f).toInt().coerceIn(0, 255)
                    g = (l + (g - l) * f + 0.5f).toInt().coerceIn(0, 255)
                    b = (l + (b - l) * f + 0.5f).toInt().coerceIn(0, 255)
                }
                if (post) {
                    var rf = r * inv
                    var gf = g * inv
                    var bf = b * inv
                    if (hueTab != null && satTab != null && lumTab != null) {
                        val mx = max(rf, max(gf, bf))
                        val mn = min(rf, min(gf, bf))
                        val d = mx - mn
                        if (d > 1e-4f) {
                            val l = (mx + mn) * 0.5f
                            val s = if (l < 0.5f) d / (mx + mn) else d / (2f - mx - mn)
                            var h = when {
                                mx == rf -> (gf - bf) / d
                                mx == gf -> (bf - rf) / d + 2f
                                else -> (rf - gf) / d + 4f
                            } * 60f
                            if (h < 0f) h += 360f
                            val hi = h.toInt() % 360
                            val w = min(1f, s * 3f)
                            val nh = (((h + hueTab[hi] * w) % 360f) + 360f) % 360f / 360f
                            val ns = (s * (1f + satTab[hi] * w)).coerceIn(0f, 1f)
                            val nl = (l + lumTab[hi] * w).coerceIn(0f, 1f)
                            val q = if (nl < 0.5f) nl * (1f + ns) else nl + ns - nl * ns
                            val pp = 2f * nl - q
                            rf = hueToRgb(pp, q, nh + 1f / 3f)
                            gf = hueToRgb(pp, q, nh)
                            bf = hueToRgb(pp, q, nh - 1f / 3f)
                        }
                    }
                    if (toning) {
                        val y = 0.299f * rf + 0.587f * gf + 0.114f * bf
                        val wS = 1f - smoothstep(0.15f, 0.55f, y)
                        val wH = smoothstep(0.45f, 0.85f, y)
                        val wM = max(0f, 1f - wS - wH)
                        rf = (rf + wS * oS[0] + wM * oM[0] + wH * oH[0]).coerceIn(0f, 1f)
                        gf = (gf + wS * oS[1] + wM * oM[1] + wH * oH[1]).coerceIn(0f, 1f)
                        bf = (bf + wS * oS[2] + wM * oM[2] + wH * oH[2]).coerceIn(0f, 1f)
                    }
                    if (lut != null) {
                        lut.sample(rf, gf, bf, tmp)
                        rf += (tmp[0] - rf) * lutMix
                        gf += (tmp[1] - gf) * lutMix
                        bf += (tmp[2] - bf) * lutMix
                    }
                    if (fLut != null) {
                        fLut.sample(rf, gf, bf, tmp)
                        rf += (tmp[0] - rf) * fMix
                        gf += (tmp[1] - gf) * fMix
                        bf += (tmp[2] - bf) * fMix
                    }
                    r = (rf * 255f + 0.5f).toInt().coerceIn(0, 255)
                    g = (gf * 255f + 0.5f).toInt().coerceIn(0, 255)
                    b = (bf * 255f + 0.5f).toInt().coerceIn(0, 255)
                }
                dst[i] = (p and -16777216) or (r shl 16) or (g shl 8) or b
            }
        }
    }
}
