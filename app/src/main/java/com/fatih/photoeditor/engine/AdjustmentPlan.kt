package com.fatih.photoeditor.engine

import com.fatih.photoeditor.domain.Adjustments
import kotlin.math.pow

/**
 * Pure (no Android) pixel pipeline for [Adjustments]:
 *  1. white balance + exposure in linear light, levels (whites/blacks), shadows/highlights,
 *     brightness (mid-tone gamma) and contrast are baked into one 256-entry LUT per channel;
 *  2. saturation + vibrance run per pixel.
 * Alpha is preserved. Pixels are non-premultiplied ARGB ints.
 */
class AdjustmentPlan(adjustments: Adjustments) {
    private val a = adjustments
    val isIdentity: Boolean = adjustments.isDefault

    private val lutR: IntArray
    private val lutG: IntArray
    private val lutB: IntArray
    private val saturationFactor = 1f + adjustments.saturation / 100f
    private val vibrance = adjustments.vibrance / 100f
    private val colorStage = saturationFactor != 1f || vibrance != 0f

    init {
        val tempEv = a.temperature / 100.0 * 0.35
        val tintEv = a.tint / 100.0 * 0.25
        val tintRb = a.tint / 100.0 * 0.08
        lutR = buildLut(2.0.pow(tempEv + tintRb))
        lutG = buildLut(2.0.pow(-tintEv))
        lutB = buildLut(2.0.pow(-tempEv + tintRb))
    }

    fun lut(channel: Int): IntArray = when (channel) {
        0 -> lutR
        1 -> lutG
        else -> lutB
    }

    private fun buildLut(wbGain: Double): IntArray {
        val gain = wbGain * 2.0.pow(a.exposure / 100.0 * 2.0) // +-2 EV
        val black = -a.blacks / 100.0 * 0.12
        val white = 1.0 - a.whites / 100.0 * 0.12
        val range = maxOf(white - black, 0.2)
        val shadows = a.shadows / 100.0 * 0.30
        val highlights = a.highlights / 100.0 * 0.30
        val brightGamma = 2.0.pow(-a.brightness / 100.0)
        val c = a.contrast / 100.0
        val contrast = if (c >= 0) 1.0 + c else 1.0 + c * 0.9

        val lut = IntArray(256)
        for (x in 0..255) {
            var v = x / 255.0
            if (gain != 1.0) v = (v.pow(2.2) * gain).pow(1.0 / 2.2)
            v = (v - black) / range
            val vc = v.coerceIn(0.0, 1.0)
            v += shadows * (1.0 - vc).pow(2.5) + highlights * vc.pow(2.5)
            v = v.coerceIn(0.0, 1.0).pow(brightGamma)
            v = (v - 0.5) * contrast + 0.5
            lut[x] = (v.coerceIn(0.0, 1.0) * 255.0 + 0.5).toInt()
        }
        return lut
    }

    /** Processes [count] pixels starting at [start], in place. */
    fun processPixels(px: IntArray, start: Int, count: Int) {
        if (isIdentity) return
        val end = start + count
        val alphaMask = 0xFF shl 24
        for (i in start until end) {
            val p = px[i]
            var r = lutR[(p shr 16) and 0xFF]
            var g = lutG[(p shr 8) and 0xFF]
            var b = lutB[p and 0xFF]
            if (colorStage) {
                val mx = maxOf(r, maxOf(g, b))
                val mn = minOf(r, minOf(g, b))
                val l = (r * 77 + g * 150 + b * 29) shr 8
                var f = saturationFactor
                if (vibrance != 0f && mx > 0) {
                    val sat = (mx - mn) / mx.toFloat()
                    f *= if (vibrance >= 0f) 1f + vibrance * (1f - sat) else 1f + vibrance * sat
                }
                if (f != 1f) {
                    r = clamp255(l + (r - l) * f)
                    g = clamp255(l + (g - l) * f)
                    b = clamp255(l + (b - l) * f)
                }
            }
            px[i] = (p and alphaMask) or (r shl 16) or (g shl 8) or b
        }
    }

    private fun clamp255(v: Float): Int {
        val i = (v + 0.5f).toInt()
        return if (i < 0) 0 else if (i > 255) 255 else i
    }
}
