package com.fatih.photoeditor.engine

import com.fatih.photoeditor.domain.CurvePoint
import kotlin.math.sqrt

/** Monotone cubic (Fritsch–Carlson) curve through user points; no overshoot. */
object CurveMath {

    fun buildLut(points: List<CurvePoint>): IntArray {
        val s = Spline(points)
        return IntArray(256) { i -> (s.eval(i / 255f).coerceIn(0f, 1f) * 255f + 0.5f).toInt() }
    }

    class Spline(points: List<CurvePoint>) {
        private val xs: FloatArray
        private val ys: FloatArray
        private val t: FloatArray

        init {
            val px = ArrayList<Float>()
            val py = ArrayList<Float>()
            for (p in points.sortedBy { it.x }) {
                if (px.isEmpty() || p.x - px.last() > 1e-4f) {
                    px.add(p.x)
                    py.add(p.y)
                }
            }
            if (px.size < 2) {
                px.clear(); py.clear()
                px.add(0f); px.add(1f); py.add(0f); py.add(1f)
            }
            xs = px.toFloatArray()
            ys = py.toFloatArray()
            val n = xs.size
            val m = FloatArray(n - 1) { (ys[it + 1] - ys[it]) / (xs[it + 1] - xs[it]) }
            val tan = FloatArray(n)
            tan[0] = m[0]
            tan[n - 1] = m[n - 2]
            for (k in 1 until n - 1) tan[k] = if (m[k - 1] * m[k] <= 0f) 0f else (m[k - 1] + m[k]) / 2f
            for (k in 0 until n - 1) {
                if (m[k] == 0f) {
                    tan[k] = 0f
                    tan[k + 1] = 0f
                } else {
                    val a = tan[k] / m[k]
                    val b = tan[k + 1] / m[k]
                    val s = a * a + b * b
                    if (s > 9f) {
                        val tau = 3f / sqrt(s)
                        tan[k] = tau * a * m[k]
                        tan[k + 1] = tau * b * m[k]
                    }
                }
            }
            t = tan
        }

        fun eval(x: Float): Float {
            if (x <= xs[0]) return ys[0]
            if (x >= xs[xs.size - 1]) return ys[ys.size - 1]
            var k = 0
            while (k < xs.size - 2 && x > xs[k + 1]) k++
            val h = xs[k + 1] - xs[k]
            val u = (x - xs[k]) / h
            val u2 = u * u
            val u3 = u2 * u
            return (2 * u3 - 3 * u2 + 1) * ys[k] + (u3 - 2 * u2 + u) * h * t[k] +
                (-2 * u3 + 3 * u2) * ys[k + 1] + (u3 - u2) * h * t[k + 1]
        }
    }
}
