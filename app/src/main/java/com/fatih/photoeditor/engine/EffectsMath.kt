package com.fatih.photoeditor.engine

import com.fatih.photoeditor.domain.CropRect
import com.fatih.photoeditor.domain.Effects
import java.util.stream.IntStream
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Pure spatial effects on ARGB pixel arrays. Radii scale with image size so the preview
 * and the full-resolution export look the same. Order:
 * noise reduction -> dehaze -> clarity -> texture -> sharpness -> vignette -> grain.
 */
object EffectsMath {

    private fun smoothstep(e0: Float, e1: Float, x: Float): Float {
        val t = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /** Returns false if [cancelled] became true. [frame] is the crop area (vignette is relative to it). */
    fun apply(
        px: IntArray,
        w: Int,
        h: Int,
        e: Effects,
        frame: CropRect = CropRect.FULL,
        cancelled: () -> Boolean = { false },
    ): Boolean {
        if (e.isNeutral || w < 2 || h < 2) return true
        val n = w * h
        val m = max(w, h)
        val spatial = e.noiseReduction > 0f || e.dehaze != 0f || e.clarity != 0f || e.texture != 0f || e.sharpness > 0f
        if (spatial) {
            val luma = ByteArray(n)
            val blur = ByteArray(n)
            val work = ByteArray(n)
            val needChan = e.noiseReduction > 0f || e.dehaze > 0f
            val chan = if (needChan) ByteArray(n) else ByteArray(0)
            val chanBlur = if (needChan) ByteArray(n) else ByteArray(0)

            if (e.noiseReduction > 0f) {
                fillLuma(px, luma, w, h)
                val r = max(1, (0.0015f * m).roundToInt())
                boxBlur(luma, work, blur, w, h, r)
                val strength = e.noiseReduction / 100f * 0.9f
                for (c in 0..2) {
                    if (cancelled()) return false
                    val shift = 16 - 8 * c
                    IntStream.range(0, h).parallel().forEach { y ->
                        for (i in y * w until (y + 1) * w) chan[i] = ((px[i] shr shift) and 0xFF).toByte()
                    }
                    boxBlur(chan, work, chanBlur, w, h, r)
                    val keep = (0xFF shl shift).inv()
                    IntStream.range(0, h).parallel().forEach { y ->
                        for (i in y * w until (y + 1) * w) {
                            val yd = abs((luma[i].toInt() and 0xFF) - (blur[i].toInt() and 0xFF))
                            val k = strength * (1f - smoothstep(4f, 30f, yd.toFloat()))
                            val cv = (px[i] shr shift) and 0xFF
                            val bv = chanBlur[i].toInt() and 0xFF
                            val nv = (cv + (bv - cv) * k + 0.5f).toInt().coerceIn(0, 255)
                            px[i] = (px[i] and keep) or (nv shl shift)
                        }
                    }
                }
            }

            if (e.dehaze != 0f) {
                if (cancelled()) return false
                val d = e.dehaze / 100f
                if (d > 0f) {
                    IntStream.range(0, h).parallel().forEach { y ->
                        for (i in y * w until (y + 1) * w) {
                            val p = px[i]
                            val mn = min((p shr 16) and 0xFF, min((p shr 8) and 0xFF, p and 0xFF))
                            chan[i] = mn.toByte()
                        }
                    }
                    boxBlur(chan, work, chanBlur, w, h, max(2, (0.02f * m).roundToInt()))
                    IntStream.range(0, h).parallel().forEach { y ->
                        for (i in y * w until (y + 1) * w) {
                            val dark = (chanBlur[i].toInt() and 0xFF) / 255f
                            val t = max(0.25f, 1f - 0.9f * d * dark / 0.95f)
                            val p = px[i]
                            var out = p and -16777216
                            for (c in 0..2) {
                                val shift = 16 - 8 * c
                                val v = ((p shr shift) and 0xFF).toFloat()
                                val j = ((v - 242f) / t + 242f + 0.5f).toInt().coerceIn(0, 255)
                                out = out or (j shl shift)
                            }
                            px[i] = out
                        }
                    }
                } else {
                    val k = -d * 0.45f
                    IntStream.range(0, h).parallel().forEach { y ->
                        for (i in y * w until (y + 1) * w) {
                            val p = px[i]
                            var out = p and -16777216
                            for (c in 0..2) {
                                val shift = 16 - 8 * c
                                val v = ((p shr shift) and 0xFF).toFloat()
                                out = out or (((v * (1f - k) + 242f * k + 0.5f).toInt().coerceIn(0, 255)) shl shift)
                            }
                            px[i] = out
                        }
                    }
                }
            }

            if (e.clarity != 0f) {
                if (cancelled()) return false
                unsharp(px, luma, blur, work, w, h, max(2, (0.012f * m).roundToInt()), e.clarity / 100f, true, 60f)
            }
            if (e.texture != 0f) {
                if (cancelled()) return false
                unsharp(px, luma, blur, work, w, h, max(1, (0.003f * m).roundToInt()), e.texture / 100f * 1.4f, false, 50f)
            }
            if (e.sharpness > 0f) {
                if (cancelled()) return false
                unsharp(px, luma, blur, work, w, h, max(1, (0.0012f * m).roundToInt()), e.sharpness / 100f * 2f, false, 40f)
            }
        }

        if (e.vignette != 0f || e.grain > 0f) {
            if (cancelled()) return false
            val fx0 = frame.left * w
            val fy0 = frame.top * h
            val cx = (fx0 + frame.right * w) / 2f
            val cy = (fy0 + frame.bottom * h) / 2f
            val hx = max(1f, (frame.right - frame.left) * w / 2f)
            val hy = max(1f, (frame.bottom - frame.top) * h / 2f)
            val v = e.vignette / 100f
            val cell = max(1, ceil(m / 1600f).toInt())
            val grainAmp = e.grain / 100f * 40f
            IntStream.range(0, h).parallel().forEach { y ->
                for (x in 0 until w) {
                    val i = y * w + x
                    val p = px[i]
                    var r = ((p shr 16) and 0xFF).toFloat()
                    var g = ((p shr 8) and 0xFF).toFloat()
                    var b = (p and 0xFF).toFloat()
                    if (v != 0f) {
                        val d = hypot((x - cx) / hx, (y - cy) / hy) / 1.4142f
                        val s = smoothstep(0.35f, 1.05f, d)
                        val wv = s * sqrt(s)
                        if (v < 0f) {
                            val f = 1f - (-v) * 0.9f * wv
                            r *= f; g *= f; b *= f
                        } else {
                            val f = v * 0.8f * wv
                            r += (255f - r) * f; g += (255f - g) * f; b += (255f - b) * f
                        }
                    }
                    if (grainAmp > 0f) {
                        val yl = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
                        val mid = 1f - (2f * yl - 1f) * (2f * yl - 1f)
                        val delta = noise(x / cell, y / cell) * grainAmp * (0.45f + 0.55f * mid)
                        r += delta; g += delta; b += delta
                    }
                    px[i] = (p and -16777216) or
                        ((r + 0.5f).toInt().coerceIn(0, 255) shl 16) or
                        ((g + 0.5f).toInt().coerceIn(0, 255) shl 8) or
                        (b + 0.5f).toInt().coerceIn(0, 255)
                }
            }
        }
        return true
    }

    private fun noise(x: Int, y: Int): Float {
        var hsh = x * 374761393 + y * 668265263
        hsh = (hsh xor (hsh ushr 13)) * 1274126177
        hsh = hsh xor (hsh ushr 16)
        return (hsh and 0xFFFF) / 32767.5f - 1f
    }

    private fun fillLuma(px: IntArray, luma: ByteArray, w: Int, h: Int) {
        IntStream.range(0, h).parallel().forEach { y ->
            for (i in y * w until (y + 1) * w) {
                val p = px[i]
                luma[i] = ((299 * ((p shr 16) and 0xFF) + 587 * ((p shr 8) and 0xFF) + 114 * (p and 0xFF)) / 1000).toByte()
            }
        }
    }

    private fun unsharp(
        px: IntArray, luma: ByteArray, blur: ByteArray, work: ByteArray,
        w: Int, h: Int, radius: Int, gain: Float, midWeighted: Boolean, clampDelta: Float,
    ) {
        fillLuma(px, luma, w, h)
        boxBlur(luma, work, blur, w, h, radius)
        IntStream.range(0, h).parallel().forEach { y ->
            for (i in y * w until (y + 1) * w) {
                val yl = luma[i].toInt() and 0xFF
                val yd = (yl - (blur[i].toInt() and 0xFF)).toFloat()
                val wgt = if (midWeighted) {
                    val q = 2f * yl / 255f - 1f
                    1f - q * q
                } else 1f
                val delta = (yd * gain * wgt).coerceIn(-clampDelta, clampDelta)
                val p = px[i]
                px[i] = (p and -16777216) or
                    ((((p shr 16) and 0xFF) + delta + 0.5f).toInt().coerceIn(0, 255) shl 16) or
                    ((((p shr 8) and 0xFF) + delta + 0.5f).toInt().coerceIn(0, 255) shl 8) or
                    ((p and 0xFF) + delta + 0.5f).toInt().coerceIn(0, 255)
            }
        }
    }

    /** Two-pass separable box blur (approximates a Gaussian). [src] is untouched; result in [out]. */
    fun boxBlur(src: ByteArray, work: ByteArray, out: ByteArray, w: Int, h: Int, radius: Int) {
        val r = radius.coerceIn(1, max(1, (min(w, h) - 1) / 2))
        blurH(src, work, w, h, r)
        blurV(work, out, w, h, r)
        blurH(out, work, w, h, r)
        blurV(work, out, w, h, r)
    }

    private fun blurH(src: ByteArray, dst: ByteArray, w: Int, h: Int, r: Int) {
        val div = 2 * r + 1
        IntStream.range(0, h).parallel().forEach { y ->
            val o = y * w
            var sum = 0
            for (i in -r..r) sum += src[o + i.coerceIn(0, w - 1)].toInt() and 0xFF
            for (x in 0 until w) {
                dst[o + x] = ((sum + div / 2) / div).toByte()
                val add = min(x + r + 1, w - 1)
                val rem = max(x - r, 0)
                sum += (src[o + add].toInt() and 0xFF) - (src[o + rem].toInt() and 0xFF)
            }
        }
    }

    private fun blurV(src: ByteArray, dst: ByteArray, w: Int, h: Int, r: Int) {
        val div = 2 * r + 1
        IntStream.range(0, (w + 31) / 32).parallel().forEach { blk ->
            val x0 = blk * 32
            val x1 = min(w, x0 + 32)
            for (x in x0 until x1) {
                var sum = 0
                for (i in -r..r) sum += src[i.coerceIn(0, h - 1) * w + x].toInt() and 0xFF
                for (y in 0 until h) {
                    dst[y * w + x] = ((sum + div / 2) / div).toByte()
                    val add = min(y + r + 1, h - 1)
                    val rem = max(y - r, 0)
                    sum += (src[add * w + x].toInt() and 0xFF) - (src[rem * w + x].toInt() and 0xFF)
                }
            }
        }
    }
}
