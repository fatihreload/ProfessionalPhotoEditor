package com.fatih.photoeditor.engine

import kotlin.math.min
import kotlin.math.pow

/** 3D color LUT. data layout: R varies fastest, then G, then B; 3 floats (0..1) per entry. */
class Lut3D(val size: Int, val data: FloatArray) {
    init {
        require(size in 2..65) { "Unsupported LUT size $size" }
        require(data.size == size * size * size * 3) { "Invalid LUT data" }
    }

    /** Trilinear sample. [out] receives r,g,b. */
    fun sample(r: Float, g: Float, b: Float, out: FloatArray) {
        val m = size - 1
        val x = r.coerceIn(0f, 1f) * m
        val y = g.coerceIn(0f, 1f) * m
        val z = b.coerceIn(0f, 1f) * m
        val x0 = min(x.toInt(), m - 1)
        val y0 = min(y.toInt(), m - 1)
        val z0 = min(z.toInt(), m - 1)
        val fx = x - x0
        val fy = y - y0
        val fz = z - z0
        val s = size
        val i000 = ((z0 * s + y0) * s + x0) * 3
        val i100 = i000 + 3
        val i010 = i000 + s * 3
        val i110 = i010 + 3
        val zs = s * s * 3
        val d = data
        for (c in 0..2) {
            val c00 = d[i000 + c] * (1 - fx) + d[i100 + c] * fx
            val c10 = d[i010 + c] * (1 - fx) + d[i110 + c] * fx
            val c01 = d[i000 + zs + c] * (1 - fx) + d[i100 + zs + c] * fx
            val c11 = d[i010 + zs + c] * (1 - fx) + d[i110 + zs + c] * fx
            val c0 = c00 * (1 - fy) + c10 * fy
            val c1 = c01 * (1 - fy) + c11 * fy
            out[c] = c0 * (1 - fz) + c1 * fz
        }
    }

    companion object {
        fun generate(size: Int, f: (Float, Float, Float, FloatArray) -> Unit): Lut3D {
            val d = FloatArray(size * size * size * 3)
            val o = FloatArray(3)
            val k = (size - 1).toFloat()
            var i = 0
            for (b in 0 until size) for (g in 0 until size) for (r in 0 until size) {
                f(r / k, g / k, b / k, o)
                d[i++] = o[0].coerceIn(0f, 1f)
                d[i++] = o[1].coerceIn(0f, 1f)
                d[i++] = o[2].coerceIn(0f, 1f)
            }
            return Lut3D(size, d)
        }

        fun identity(size: Int = 17): Lut3D = generate(size) { r, g, b, o -> o[0] = r; o[1] = g; o[2] = b }
    }
}

/** Parser for Adobe/Resolve .cube 3D LUT files. */
object CubeParser {
    fun parse(text: String): Lut3D {
        var size = 0
        var values: FloatArray? = null
        var count = 0
        var dmin = 0f
        var dmax = 1f
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            val parts = line.split(Regex("\\s+"))
            when (parts[0].uppercase()) {
                "TITLE" -> {}
                "LUT_1D_SIZE" -> throw IllegalArgumentException("Only 3D .cube LUTs are supported")
                "LUT_3D_SIZE" -> {
                    size = parts[1].toInt()
                    require(size in 2..65) { "Unsupported LUT size $size" }
                    values = FloatArray(size * size * size * 3)
                }
                "DOMAIN_MIN" -> dmin = parts[1].toFloat()
                "DOMAIN_MAX" -> dmax = parts[1].toFloat()
                else -> {
                    val v = values ?: throw IllegalArgumentException("LUT_3D_SIZE missing")
                    require(parts.size >= 3) { "Invalid LUT line" }
                    require(count + 3 <= v.size) { "Too many LUT entries" }
                    val range = if (dmax - dmin == 0f) 1f else dmax - dmin
                    for (k in 0..2) v[count + k] = ((parts[k].toFloat() - dmin) / range).coerceIn(0f, 1f)
                    count += 3
                }
            }
        }
        val v = values ?: throw IllegalArgumentException("Not a valid .cube file")
        require(count == v.size) { "Incomplete LUT data" }
        return Lut3D(size, v)
    }
}

/** Procedurally generated starter looks so the LUT feature works without importing files. */
object BuiltInLuts {
    data class Info(val id: String, val name: String)

    val all = listOf(
        Info("builtin:teal_orange", "Teal & Orange"),
        Info("builtin:warm_film", "Warm Film"),
        Info("builtin:cool_moody", "Cool Moody"),
        Info("builtin:mono", "Mono Contrast"),
    )

    private fun curve(x: Float, k: Float) = x * (1 - k) + (x * x * (3 - 2 * x)) * k
    private fun luma(r: Float, g: Float, b: Float) = 0.299f * r + 0.587f * g + 0.114f * b

    fun create(id: String): Lut3D? = when (id) {
        "builtin:teal_orange" -> Lut3D.generate(17) { r, g, b, o ->
            val y = luma(r, g, b)
            o[0] = curve(r + 0.07f * y - 0.05f * (1 - y), 0.3f)
            o[1] = curve(g + 0.01f, 0.3f)
            o[2] = curve(b - 0.06f * y + 0.06f * (1 - y), 0.3f)
        }
        "builtin:warm_film" -> Lut3D.generate(17) { r, g, b, o ->
            val y = luma(r, g, b)
            fun c(v: Float) = 0.04f + (y + (v - y) * 0.88f) * 0.94f
            o[0] = c(r) * 1.04f
            o[1] = c(g)
            o[2] = c(b) * 0.94f
        }
        "builtin:cool_moody" -> Lut3D.generate(17) { r, g, b, o ->
            val y = luma(r, g, b)
            fun c(v: Float) = curve(y + (v - y) * 0.8f, 0.4f) * 0.95f
            o[0] = c(r) * 0.92f
            o[1] = c(g)
            o[2] = c(b) * 1.06f
        }
        "builtin:mono" -> Lut3D.generate(17) { r, g, b, o ->
            val y = curve(luma(r, g, b), 0.5f)
            o[0] = y; o[1] = y; o[2] = y
        }
        else -> null
    }
}
