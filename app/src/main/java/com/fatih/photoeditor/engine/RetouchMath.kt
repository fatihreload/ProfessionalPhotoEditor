package com.fatih.photoeditor.engine

import com.fatih.photoeditor.domain.RetouchOp
import com.fatih.photoeditor.domain.RetouchTool
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** Rectangular pixel access (ARGB ints). A Bitmap or a plain array can back it. */
interface PixelSurface {
    val width: Int
    val height: Int
    fun read(x: Int, y: Int, w: Int, h: Int, out: IntArray)
    fun write(x: Int, y: Int, w: Int, h: Int, data: IntArray)
}

class ArraySurface(override val width: Int, override val height: Int, val data: IntArray = IntArray(width * height)) :
    PixelSurface {
    override fun read(x: Int, y: Int, w: Int, h: Int, out: IntArray) {
        for (j in 0 until h) System.arraycopy(data, (y + j) * width + x, out, j * w, w)
    }

    override fun write(x: Int, y: Int, w: Int, h: Int, data: IntArray) {
        for (j in 0 until h) System.arraycopy(data, j * w, this.data, (y + j) * width + x, w)
    }
}

/**
 * Pure retouch algorithms. Every operation works on small regions around the brush, so memory stays low
 * even for full-resolution photos. Radii are derived from the image size, which keeps preview and
 * full-resolution export visually identical.
 */
object RetouchMath {

    fun apply(s: PixelSurface, op: RetouchOp, cancelled: () -> Boolean = { false }) {
        if (op.points.isEmpty() || s.width < 1 || s.height < 1) return
        val w = s.width
        val h = s.height
        val side = max(w, h).toFloat()
        val r = max(1.5f, op.radius * side)
        val px = FloatArray(op.points.size) { op.points[it].x * w }
        val py = FloatArray(op.points.size) { op.points[it].y * h }
        var len = 0f
        for (i in 1 until px.size) len += hypot(px[i] - px[i - 1], py[i] - py[i - 1])
        val base = when (op.tool) {
            RetouchTool.ACNE, RetouchTool.BLEMISH -> max(r * 0.8f, len / 60f)
            RetouchTool.CLONE, RetouchTool.HEAL -> r * 0.25f
            else -> r * 0.2f
        }
        val spacing = max(1f, max(base, len / 4000f))
        val (xs, ys) = dabsAlong(px, py, spacing)
        when (op.tool) {
            RetouchTool.CLONE, RetouchTool.HEAL -> clone(s, op, xs, ys, r, cancelled)
            RetouchTool.ACNE, RetouchTool.BLEMISH -> spot(s, op, xs, ys, r, cancelled)
            RetouchTool.ERASER -> erase(s, op, xs, ys, r, cancelled)
            else -> maskFilter(s, op, xs, ys, r, cancelled)
        }
    }

    // ---------------------------------------------------------------- helpers

    /** Points spaced [spacing] apart along the polyline; always includes the first point. */
    fun dabsAlong(px: FloatArray, py: FloatArray, spacing: Float): Pair<FloatArray, FloatArray> {
        val xs = ArrayList<Float>()
        val ys = ArrayList<Float>()
        xs.add(px[0])
        ys.add(py[0])
        var carry = 0f
        for (i in 1 until px.size) {
            val dx = px[i] - px[i - 1]
            val dy = py[i] - py[i - 1]
            val len = hypot(dx, dy)
            if (len < 1e-6f) continue
            var d = spacing - carry
            while (d <= len) {
                val t = d / len
                xs.add(px[i - 1] + dx * t)
                ys.add(py[i - 1] + dy * t)
                d += spacing
            }
            carry = len - (d - spacing)
        }
        return xs.toFloatArray() to ys.toFloatArray()
    }

    fun smooth(e0: Float, e1: Float, x: Float): Float {
        val t = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /** 1 inside r*hardness, smooth falloff to 0 at r. */
    fun falloff(d: Float, r: Float, hardness: Float): Float = when {
        d >= r -> 0f
        d <= r * hardness -> 1f
        else -> 1f - smooth(r * hardness, r, d)
    }

    private fun noise(x: Int, y: Int): Float {
        var h = x * 374761393 + y * 668265263
        h = (h xor (h ushr 13)) * 1274126177
        h = h xor (h ushr 16)
        return (h and 0xFFFF) / 32767.5f - 1f
    }

    /** Reads a rectangle that may extend past the image; out-of-range pixels replicate the border. */
    private fun readClamped(s: PixelSurface, x: Int, y: Int, w: Int, h: Int, out: IntArray) {
        val cx0 = x.coerceIn(0, s.width - 1)
        val cy0 = y.coerceIn(0, s.height - 1)
        val cx1 = (x + w - 1).coerceIn(0, s.width - 1)
        val cy1 = (y + h - 1).coerceIn(0, s.height - 1)
        val iw = cx1 - cx0 + 1
        val ih = cy1 - cy0 + 1
        val tmp = IntArray(iw * ih)
        s.read(cx0, cy0, iw, ih, tmp)
        for (j in 0 until h) {
            val sy = (y + j).coerceIn(cy0, cy1) - cy0
            for (i in 0 until w) {
                val sx = (x + i).coerceIn(cx0, cx1) - cx0
                out[j * w + i] = tmp[sy * iw + sx]
            }
        }
    }

    private fun pack(a: Int, r: Float, g: Float, b: Float): Int =
        (a and -16777216) or
            ((r + 0.5f).toInt().coerceIn(0, 255) shl 16) or
            ((g + 0.5f).toInt().coerceIn(0, 255) shl 8) or
            (b + 0.5f).toInt().coerceIn(0, 255)

    // ---------------------------------------------------------------- clone / heal

    private fun clone(s: PixelSurface, op: RetouchOp, xs: FloatArray, ys: FloatArray, r: Float, cancelled: () -> Boolean) {
        val w = s.width
        val h = s.height
        val dx = op.offsetX * w
        val dy = op.offsetY * h
        val heal = op.tool == RetouchTool.HEAL
        val strength = (op.strength / 100f).coerceIn(0f, 1f)
        val size = ceil(2f * r).toInt() + 3
        val dest = IntArray(size * size)
        val src = IntArray(size * size)
        for (k in xs.indices) {
            if (cancelled()) return
            val cx = xs[k]
            val cy = ys[k]
            val x0 = floor(cx - r).toInt() - 1
            val y0 = floor(cy - r).toInt() - 1
            val rx0 = max(0, x0)
            val ry0 = max(0, y0)
            val rw = min(w, x0 + size) - rx0
            val rh = min(h, y0 + size) - ry0
            if (rw <= 0 || rh <= 0) continue
            s.read(rx0, ry0, rw, rh, dest)
            readClamped(s, (rx0 + dx).roundToInt(), (ry0 + dy).roundToInt(), rw, rh, src)
            var oR = 0f
            var oG = 0f
            var oB = 0f
            if (heal) {
                var n = 0
                var dr = 0f; var dg = 0f; var db = 0f
                var sr = 0f; var sg = 0f; var sb = 0f
                for (j in 0 until rh) for (i in 0 until rw) {
                    if (hypot(rx0 + i + 0.5f - cx, ry0 + j + 0.5f - cy) <= r * 0.7f) {
                        val a = dest[j * rw + i]
                        val b = src[j * rw + i]
                        dr += (a shr 16) and 255; dg += (a shr 8) and 255; db += a and 255
                        sr += (b shr 16) and 255; sg += (b shr 8) and 255; sb += b and 255
                        n++
                    }
                }
                if (n > 0) {
                    oR = (dr - sr) / n; oG = (dg - sg) / n; oB = (db - sb) / n
                }
            }
            for (j in 0 until rh) for (i in 0 until rw) {
                val m = falloff(hypot(rx0 + i + 0.5f - cx, ry0 + j + 0.5f - cy), r, op.hardness) * strength
                if (m <= 0f) continue
                val idx = j * rw + i
                val a = dest[idx]
                val b = src[idx]
                val ar = ((a shr 16) and 255).toFloat()
                val ag = ((a shr 8) and 255).toFloat()
                val ab = (a and 255).toFloat()
                val sr = (((b shr 16) and 255) + oR).coerceIn(0f, 255f)
                val sg = (((b shr 8) and 255) + oG).coerceIn(0f, 255f)
                val sb = ((b and 255) + oB).coerceIn(0f, 255f)
                dest[idx] = pack(a, ar + (sr - ar) * m, ag + (sg - ag) * m, ab + (sb - ab) * m)
            }
            s.write(rx0, ry0, rw, rh, dest)
        }
    }

    // ---------------------------------------------------------------- spot heal (acne / blemish)

    private fun spot(s: PixelSurface, op: RetouchOp, xs: FloatArray, ys: FloatArray, r: Float, cancelled: () -> Boolean) {
        val w = s.width
        val h = s.height
        val strength = (op.strength / 100f).coerceIn(0f, 1f)
        val pad = ceil(3.6f * r).toInt() + 1
        val rs = 2 * pad + 1
        val big = IntArray(rs * rs)
        val out = IntArray(rs * rs)
        val step = (PI / 4).toFloat()

        fun sample(x: Float, y: Float): Int =
            big[y.roundToInt().coerceIn(0, rs - 1) * rs + x.roundToInt().coerceIn(0, rs - 1)]

        for (k in xs.indices) {
            if (cancelled()) return
            val cx = xs[k]
            val cy = ys[k]
            val bx0 = cx.roundToInt() - pad
            val by0 = cy.roundToInt() - pad
            readClamped(s, bx0, by0, rs, rs, big)
            val lx = cx - bx0
            val ly = cy - by0

            // mean color of the clean skin surrounding the spot
            var mr = 0f; var mg = 0f; var mb = 0f
            var n = 0
            for (rad in floatArrayOf(1.25f * r, 1.55f * r)) for (a in 0 until 12) {
                val t = a * (2f * PI.toFloat() / 12f)
                val p = sample(lx + cos(t) * rad, ly + sin(t) * rad)
                mr += (p shr 16) and 255; mg += (p shr 8) and 255; mb += p and 255
                n++
            }
            mr /= n; mg /= n; mb /= n

            // pick the neighbouring patch that is closest in color and smoothest
            var best = Float.MAX_VALUE
            var bdx = 0f
            var bdy = 0f
            var bR = 0f; var bG = 0f; var bB = 0f
            for (rad in floatArrayOf(2.2f * r, 3.1f * r)) for (a in 0 until 8) {
                val qx = lx + cos(a * step) * rad
                val qy = ly + sin(a * step) * rad
                var cr = 0f; var cg = 0f; var cb = 0f
                var sl = 0f; var sl2 = 0f
                for (t in 0 until 9) {
                    val ox = if (t == 0) 0f else cos((t - 1) * step) * 0.5f * r
                    val oy = if (t == 0) 0f else sin((t - 1) * step) * 0.5f * r
                    val p = sample(qx + ox, qy + oy)
                    val pr = ((p shr 16) and 255).toFloat()
                    val pg = ((p shr 8) and 255).toFloat()
                    val pb = (p and 255).toFloat()
                    cr += pr; cg += pg; cb += pb
                    val l = 0.299f * pr + 0.587f * pg + 0.114f * pb
                    sl += l; sl2 += l * l
                }
                cr /= 9f; cg /= 9f; cb /= 9f
                val mean = sl / 9f
                val variance = sl2 / 9f - mean * mean
                val er = (cr - mr) / 255f
                val eg = (cg - mg) / 255f
                val eb = (cb - mb) / 255f
                val score = er * er + eg * eg + eb * eb + 6f * variance / (255f * 255f)
                if (score < best) {
                    best = score; bdx = qx - lx; bdy = qy - ly; bR = cr; bG = cg; bB = cb
                }
            }
            val oR = mr - bR
            val oG = mg - bG
            val oB = mb - bB

            val ux0 = max(0, floor(cx - r).toInt() - 1)
            val uy0 = max(0, floor(cy - r).toInt() - 1)
            val uw = min(w, ceil(cx + r).toInt() + 2) - ux0
            val uh = min(h, ceil(cy + r).toInt() + 2) - uy0
            if (uw <= 0 || uh <= 0) continue
            for (j in 0 until uh) for (i in 0 until uw) {
                val ax = ux0 + i
                val ay = uy0 + j
                val lxp = ax - bx0
                val lyp = ay - by0
                val a = big[lyp.coerceIn(0, rs - 1) * rs + lxp.coerceIn(0, rs - 1)]
                val m = falloff(hypot(ax + 0.5f - cx, ay + 0.5f - cy), r, op.hardness) * strength
                if (m <= 0f) {
                    out[j * uw + i] = a
                    continue
                }
                val sp = sample(lxp + bdx, lyp + bdy)
                val ar = ((a shr 16) and 255).toFloat()
                val ag = ((a shr 8) and 255).toFloat()
                val ab = (a and 255).toFloat()
                val sr = (((sp shr 16) and 255) + oR).coerceIn(0f, 255f)
                val sg = (((sp shr 8) and 255) + oG).coerceIn(0f, 255f)
                val sb = ((sp and 255) + oB).coerceIn(0f, 255f)
                out[j * uw + i] = pack(a, ar + (sr - ar) * m, ag + (sg - ag) * m, ab + (sb - ab) * m)
            }
            s.write(ux0, uy0, uw, uh, out)
        }
    }

    // ---------------------------------------------------------------- eraser (inpainting)

    private fun erase(s: PixelSurface, op: RetouchOp, xs: FloatArray, ys: FloatArray, r: Float, cancelled: () -> Boolean) {
        val w = s.width
        val h = s.height
        var minX = Float.MAX_VALUE; var maxX = -Float.MAX_VALUE
        var minY = Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
        for (k in xs.indices) {
            minX = min(minX, xs[k]); maxX = max(maxX, xs[k]); minY = min(minY, ys[k]); maxY = max(maxY, ys[k])
        }
        val margin = ceil(r * 1.5f).toInt() + 2
        val rx0 = max(0, floor(minX - r).toInt() - margin)
        val ry0 = max(0, floor(minY - r).toInt() - margin)
        val rw = min(w, ceil(maxX + r).toInt() + margin + 1) - rx0
        val rh = min(h, ceil(maxY + r).toInt() + margin + 1) - ry0
        if (rw <= 0 || rh <= 0) return
        val pix = IntArray(rw * rh)
        s.read(rx0, ry0, rw, rh, pix)

        val mask = FloatArray(rw * rh)
        for (k in xs.indices) {
            if (cancelled()) return
            val bx0 = max(rx0, floor(xs[k] - r).toInt())
            val bx1 = min(rx0 + rw, ceil(xs[k] + r).toInt() + 1)
            val by0 = max(ry0, floor(ys[k] - r).toInt())
            val by1 = min(ry0 + rh, ceil(ys[k] + r).toInt() + 1)
            for (ay in by0 until by1) for (ax in bx0 until bx1) {
                val m = falloff(hypot(ax + 0.5f - xs[k], ay + 0.5f - ys[k]), r, 0.75f)
                val i = (ay - ry0) * rw + (ax - rx0)
                if (m > mask[i]) mask[i] = m
            }
        }

        // coarse grid of "known" colors around the hole, then solve the hole by diffusion
        val scale = ceil(max(rw, rh) / 96f).toInt().coerceAtLeast(1)
        val cw = (rw + scale - 1) / scale
        val ch = (rh + scale - 1) / scale
        val color = FloatArray(cw * ch * 3)
        val cnt = IntArray(cw * ch)
        for (y in 0 until rh) for (x in 0 until rw) {
            val i = y * rw + x
            if (mask[i] < 0.35f) {
                val ci = (y / scale) * cw + (x / scale)
                val p = pix[i]
                color[ci * 3] += ((p shr 16) and 255).toFloat()
                color[ci * 3 + 1] += ((p shr 8) and 255).toFloat()
                color[ci * 3 + 2] += (p and 255).toFloat()
                cnt[ci]++
            }
        }
        val known = BooleanArray(cw * ch)
        var anyKnown = false
        for (ci in 0 until cw * ch) if (cnt[ci] > 0) {
            known[ci] = true
            anyKnown = true
            color[ci * 3] /= cnt[ci]; color[ci * 3 + 1] /= cnt[ci]; color[ci * 3 + 2] /= cnt[ci]
        }
        if (!anyKnown) return
        val filled = inpaintGrid(color, known, cw, ch)

        // match the surrounding grain so the patch doesn't look airbrushed
        var sumD = 0f
        var nD = 0
        for (y in 0 until rh) for (x in 0 until rw - 1) {
            val i = y * rw + x
            if (mask[i] < 0.05f && mask[i + 1] < 0.05f) {
                sumD += abs(lum255(pix[i]) - lum255(pix[i + 1]))
                nD++
            }
        }
        val amp = if (nD > 0) (sumD / nD) * 1.6f else 0f
        val strength = (op.strength / 100f).coerceIn(0f, 1f)

        for (y in 0 until rh) for (x in 0 until rw) {
            val i = y * rw + x
            val m = mask[i]
            if (m <= 0.1f) continue
            val a = smooth(0.1f, 0.5f, m) * strength
            val gx = ((x + 0.5f) / scale - 0.5f).coerceIn(0f, (cw - 1).toFloat())
            val gy = ((y + 0.5f) / scale - 0.5f).coerceIn(0f, (ch - 1).toFloat())
            val x0 = gx.toInt()
            val y0 = gy.toInt()
            val x1 = min(x0 + 1, cw - 1)
            val y1 = min(y0 + 1, ch - 1)
            val fx = gx - x0
            val fy = gy - y0
            val n = noise(rx0 + x, ry0 + y) * amp
            val p = pix[i]
            val o = FloatArray(3)
            for (c in 0..2) {
                val top = filled[(y0 * cw + x0) * 3 + c] * (1 - fx) + filled[(y0 * cw + x1) * 3 + c] * fx
                val bot = filled[(y1 * cw + x0) * 3 + c] * (1 - fx) + filled[(y1 * cw + x1) * 3 + c] * fx
                val v = top * (1 - fy) + bot * fy + n
                val orig = when (c) {
                    0 -> ((p shr 16) and 255).toFloat()
                    1 -> ((p shr 8) and 255).toFloat()
                    else -> (p and 255).toFloat()
                }
                o[c] = orig + (v - orig) * a
            }
            pix[i] = pack(p, o[0], o[1], o[2])
        }
        s.write(rx0, ry0, rw, rh, pix)
    }

    private fun lum255(p: Int): Float =
        0.299f * ((p shr 16) and 255) + 0.587f * ((p shr 8) and 255) + 0.114f * (p and 255)

    /** Fills unknown cells by multigrid-style diffusion (coarse solve first, then refine). */
    fun inpaintGrid(color: FloatArray, known: BooleanArray, w: Int, h: Int): FloatArray {
        val out = color.copyOf()
        var sr = 0f; var sg = 0f; var sb = 0f
        var n = 0
        for (i in 0 until w * h) if (known[i]) {
            sr += color[i * 3]; sg += color[i * 3 + 1]; sb += color[i * 3 + 2]; n++
        }
        if (n == 0) return out
        if (w > 12 && h > 12) {
            val cw = (w + 1) / 2
            val ch = (h + 1) / 2
            val cc = FloatArray(cw * ch * 3)
            val ck = BooleanArray(cw * ch)
            for (y in 0 until ch) for (x in 0 until cw) {
                var cnt = 0
                var r = 0f; var g = 0f; var b = 0f
                for (dy in 0..1) for (dx in 0..1) {
                    val xx = x * 2 + dx
                    val yy = y * 2 + dy
                    if (xx < w && yy < h && known[yy * w + xx]) {
                        val i = (yy * w + xx) * 3
                        r += color[i]; g += color[i + 1]; b += color[i + 2]; cnt++
                    }
                }
                if (cnt > 0) {
                    ck[y * cw + x] = true
                    cc[(y * cw + x) * 3] = r / cnt; cc[(y * cw + x) * 3 + 1] = g / cnt; cc[(y * cw + x) * 3 + 2] = b / cnt
                }
            }
            val coarse = inpaintGrid(cc, ck, cw, ch)
            for (y in 0 until h) for (x in 0 until w) if (!known[y * w + x]) {
                val ci = ((y / 2) * cw + (x / 2)) * 3
                val i = (y * w + x) * 3
                out[i] = coarse[ci]; out[i + 1] = coarse[ci + 1]; out[i + 2] = coarse[ci + 2]
            }
        } else {
            for (i in 0 until w * h) if (!known[i]) {
                out[i * 3] = sr / n; out[i * 3 + 1] = sg / n; out[i * 3 + 2] = sb / n
            }
        }
        repeat(40) {
            for (y in 0 until h) for (x in 0 until w) {
                val i = y * w + x
                if (known[i]) continue
                val l = y * w + max(x - 1, 0)
                val rr = y * w + min(x + 1, w - 1)
                val u = max(y - 1, 0) * w + x
                val d = min(y + 1, h - 1) * w + x
                for (c in 0..2) out[i * 3 + c] = (out[l * 3 + c] + out[rr * 3 + c] + out[u * 3 + c] + out[d * 3 + c]) * 0.25f
            }
        }
        return out
    }

    // ---------------------------------------------------------------- brush filters

    private fun blurH(src: FloatArray, dst: FloatArray, w: Int, h: Int, r: Int) {
        val inv = 1.0 / (2 * r + 1)
        for (y in 0 until h) {
            val o = y * w
            var sum = 0.0
            for (k in -r..r) sum += src[o + k.coerceIn(0, w - 1)]
            for (x in 0 until w) {
                dst[o + x] = (sum * inv).toFloat()
                sum += src[o + min(x + r + 1, w - 1)] - src[o + max(x - r, 0)]
            }
        }
    }

    private fun blurV(src: FloatArray, dst: FloatArray, w: Int, h: Int, r: Int) {
        val inv = 1.0 / (2 * r + 1)
        val sums = DoubleArray(w)
        for (k in -r..r) {
            val o = k.coerceIn(0, h - 1) * w
            for (x in 0 until w) sums[x] += src[o + x]
        }
        for (y in 0 until h) {
            val o = y * w
            for (x in 0 until w) dst[o + x] = (sums[x] * inv).toFloat()
            val oa = min(y + r + 1, h - 1) * w
            val os = max(y - r, 0) * w
            for (x in 0 until w) sums[x] += src[oa + x] - src[os + x]
        }
    }

    private fun blurTwice(src: FloatArray, out: FloatArray, tmp: FloatArray, w: Int, h: Int, r: Int) {
        blurH(src, tmp, w, h, r); blurV(tmp, out, w, h, r)
        blurH(out, tmp, w, h, r); blurV(tmp, out, w, h, r)
    }

    private fun skin(r: Float, g: Float, b: Float): Float {
        val cb = 128f + 255f * (-0.168736f * r - 0.331264f * g + 0.5f * b)
        val cr = 128f + 255f * (0.5f * r - 0.418688f * g - 0.081312f * b)
        val pcb = smooth(72f, 80f, cb) * (1f - smooth(122f, 132f, cb))
        val pcr = smooth(128f, 137f, cr) * (1f - smooth(168f, 178f, cr))
        return pcb * pcr
    }

    private fun maskFilter(s: PixelSurface, op: RetouchOp, xs: FloatArray, ys: FloatArray, r: Float, cancelled: () -> Boolean) {
        val w = s.width
        val h = s.height
        val side = max(w, h).toFloat()
        val tool = op.tool
        val blurR = when (tool) {
            RetouchTool.SMOOTH -> max(2, (side * 0.004f).roundToInt())
            RetouchTool.WRINKLE -> max(3, (side * 0.007f).roundToInt())
            RetouchTool.EYES -> max(1, (side * 0.0015f).roundToInt())
            else -> 0
        }
        val halo = blurR * 2
        var minX = Float.MAX_VALUE; var maxX = -Float.MAX_VALUE
        var minY = Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
        for (k in xs.indices) {
            minX = min(minX, xs[k]); maxX = max(maxX, xs[k]); minY = min(minY, ys[k]); maxY = max(maxY, ys[k])
        }
        val bx0 = max(0, floor(minX - r).toInt())
        val bx1 = min(w, ceil(maxX + r).toInt() + 1)
        val by0 = max(0, floor(minY - r).toInt())
        val by1 = min(h, ceil(maxY + r).toInt() + 1)
        if (bx1 <= bx0 || by1 <= by0) return
        val cw = bx1 - bx0
        val bandRows = (600_000 / (cw + 2 * halo)).coerceIn(16, 256)
        val st = (op.strength / 100f).coerceIn(0f, 1f)

        var y = by0
        while (y < by1) {
            if (cancelled()) return
            val n = min(bandRows, by1 - y)
            val rx0 = max(0, bx0 - halo)
            val rx1 = min(w, bx1 + halo)
            val ry0 = max(0, y - halo)
            val ry1 = min(h, y + n + halo)
            val rw = rx1 - rx0
            val rh = ry1 - ry0
            val cnt = rw * rh
            val pix = IntArray(cnt)
            s.read(rx0, ry0, rw, rh, pix)
            val fr = FloatArray(cnt)
            val fg = FloatArray(cnt)
            val fb = FloatArray(cnt)
            for (i in 0 until cnt) {
                val p = pix[i]
                fr[i] = ((p shr 16) and 255) / 255f
                fg[i] = ((p shr 8) and 255) / 255f
                fb[i] = (p and 255) / 255f
            }
            val lr: FloatArray
            val lg: FloatArray
            val lb: FloatArray
            if (blurR > 0) {
                lr = FloatArray(cnt); lg = FloatArray(cnt); lb = FloatArray(cnt)
                val tmp = FloatArray(cnt)
                blurTwice(fr, lr, tmp, rw, rh, blurR)
                blurTwice(fg, lg, tmp, rw, rh, blurR)
                blurTwice(fb, lb, tmp, rw, rh, blurR)
            } else {
                lr = fr; lg = fg; lb = fb
            }

            val cx0 = bx0 - rx0
            val cy0 = y - ry0
            val mask = FloatArray(cnt)
            for (k in xs.indices) {
                val ax0 = max(bx0, floor(xs[k] - r).toInt())
                val ax1 = min(bx1, ceil(xs[k] + r).toInt() + 1)
                val ay0 = max(y, floor(ys[k] - r).toInt())
                val ay1 = min(y + n, ceil(ys[k] + r).toInt() + 1)
                for (ay in ay0 until ay1) for (ax in ax0 until ax1) {
                    val m = falloff(hypot(ax + 0.5f - xs[k], ay + 0.5f - ys[k]), r, op.hardness)
                    val idx = (ay - ry0) * rw + (ax - rx0)
                    if (m > mask[idx]) mask[idx] = m
                }
            }

            for (j in 0 until n) for (i in 0 until cw) {
                val idx = (cy0 + j) * rw + cx0 + i
                val m = mask[idx]
                if (m <= 0f) continue
                var r0 = fr[idx]; var g0 = fg[idx]; var b0 = fb[idx]
                val l = 0.299f * r0 + 0.587f * g0 + 0.114f * b0
                when (tool) {
                    RetouchTool.SMOOTH -> {
                        val lbl = 0.299f * lr[idx] + 0.587f * lg[idx] + 0.114f * lb[idx]
                        val edge = 1f - smooth(0.04f, 0.16f, abs(l - lbl))
                        val wgt = m * st * edge * (0.4f + 0.6f * skin(r0, g0, b0))
                        r0 += (lr[idx] + (r0 - lr[idx]) * 0.25f - r0) * wgt
                        g0 += (lg[idx] + (g0 - lg[idx]) * 0.25f - g0) * wgt
                        b0 += (lb[idx] + (b0 - lb[idx]) * 0.25f - b0) * wgt
                    }
                    RetouchTool.WRINKLE -> {
                        val lbl = 0.299f * lr[idx] + 0.587f * lg[idx] + 0.114f * lb[idx]
                        val d = l - lbl
                        val a = 1f - smooth(0.06f, 0.14f, abs(d))
                        val wgt = m * st * a * (if (d < 0f) 1f else 0.25f)
                        r0 += (lr[idx] + (r0 - lr[idx]) * 0.2f - r0) * wgt
                        g0 += (lg[idx] + (g0 - lg[idx]) * 0.2f - g0) * wgt
                        b0 += (lb[idx] + (b0 - lb[idx]) * 0.2f - b0) * wgt
                    }
                    RetouchTool.EYES -> {
                        val k = m * st
                        r0 += (r0 - lr[idx]) * 1.2f * k
                        g0 += (g0 - lg[idx]) * 1.2f * k
                        b0 += (b0 - lb[idx]) * 1.2f * k
                        val bright = smooth(0.55f, 0.85f, l) * k * 0.12f
                        r0 += (1f - r0) * bright; g0 += (1f - g0) * bright; b0 += (1f - b0) * bright
                        val l2 = 0.299f * r0 + 0.587f * g0 + 0.114f * b0
                        val f = 1f + 0.25f * k
                        r0 = l2 + (r0 - l2) * f; g0 = l2 + (g0 - l2) * f; b0 = l2 + (b0 - l2) * f
                        val c = 1f + 0.12f * k
                        r0 = 0.5f + (r0 - 0.5f) * c; g0 = 0.5f + (g0 - 0.5f) * c; b0 = 0.5f + (b0 - 0.5f) * c
                    }
                    RetouchTool.TEETH -> {
                        val tw = smooth(0.25f, 0.5f, l) * (1f - smooth(0.10f, 0.28f, r0 - g0))
                        val k = m * st * tw
                        val target = (r0 + g0) * 0.5f
                        if (b0 < target) b0 += (target - b0) * 0.65f * k
                        r0 += (1f - r0) * 0.10f * k; g0 += (1f - g0) * 0.10f * k; b0 += (1f - b0) * 0.10f * k
                    }
                    else -> {}
                }
                pix[idx] = pack(pix[idx], r0.coerceIn(0f, 1f) * 255f, g0.coerceIn(0f, 1f) * 255f, b0.coerceIn(0f, 1f) * 255f)
            }
            val outBuf = IntArray(cw * n)
            for (j in 0 until n) System.arraycopy(pix, (cy0 + j) * rw + cx0, outBuf, j * cw, cw)
            s.write(bx0, y, cw, n, outBuf)
            y += n
        }
    }
}
