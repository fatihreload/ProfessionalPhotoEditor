package com.fatih.photoeditor.engine

import com.fatih.photoeditor.domain.Effects
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.pow

/** Procedural color look: a per-pixel color function baked into a 3D LUT. */
class Look(
    val temp: Float = 0f,
    val gamma: Float = 1f,
    val contrast: Float = 0f,
    val sat: Float = 1f,
    val lift: Float = 0f,
    val gain: Float = 1f,
    val shadowTint: FloatArray = ZERO,
    val highlightTint: FloatArray = ZERO,
    val mono: FloatArray? = null,
    val monoTint: FloatArray? = null,
) {
    fun apply(r: Float, g: Float, b: Float, o: FloatArray) {
        var rr = (r * (1f + 0.12f * temp)).coerceIn(0f, 1f)
        var gg = (g * (1f + 0.02f * temp)).coerceIn(0f, 1f)
        var bb = (b * (1f - 0.12f * temp)).coerceIn(0f, 1f)
        if (gamma != 1f) {
            rr = rr.pow(gamma); gg = gg.pow(gamma); bb = bb.pow(gamma)
        }
        var y = 0.299f * rr + 0.587f * gg + 0.114f * bb
        if (mono != null) {
            val m = (rr * mono[0] + gg * mono[1] + bb * mono[2]).coerceIn(0f, 1f)
            rr = m; gg = m; bb = m; y = m
            if (monoTint != null) {
                rr *= monoTint[0]; gg *= monoTint[1]; bb *= monoTint[2]
            }
        } else if (sat != 1f) {
            rr = y + (rr - y) * sat
            gg = y + (gg - y) * sat
            bb = y + (bb - y) * sat
        }
        val ws = 1f - y
        rr += shadowTint[0] * ws + highlightTint[0] * y
        gg += shadowTint[1] * ws + highlightTint[1] * y
        bb += shadowTint[2] * ws + highlightTint[2] * y
        if (contrast != 0f) {
            rr = curve(rr.coerceIn(0f, 1f)); gg = curve(gg.coerceIn(0f, 1f)); bb = curve(bb.coerceIn(0f, 1f))
        }
        o[0] = lift + rr * (gain - lift)
        o[1] = lift + gg * (gain - lift)
        o[2] = lift + bb * (gain - lift)
    }

    private fun curve(x: Float) = x * (1f - contrast) + (x * x * (3f - 2f * x)) * contrast

    companion object {
        private val ZERO = floatArrayOf(0f, 0f, 0f)
    }
}

class FilterDef(val id: String, val name: String, val look: Look, val effects: Effects = Effects())

object Filters {
    private fun t(r: Float, g: Float, b: Float) = floatArrayOf(r, g, b)

    val all: List<FilterDef> = listOf(
        FilterDef("cinematic", "Cinematic",
            Look(contrast = 0.3f, sat = 0.9f, gamma = 1.05f, shadowTint = t(-0.03f, 0.01f, 0.045f), highlightTint = t(0.045f, 0.015f, -0.03f)),
            Effects(vignette = -20f, clarity = 10f)),
        FilterDef("cinematic_teal", "Teal & Orange",
            Look(contrast = 0.35f, sat = 1.05f, shadowTint = t(-0.05f, 0.015f, 0.07f), highlightTint = t(0.07f, 0.025f, -0.05f)),
            Effects(vignette = -25f)),
        FilterDef("portrait_soft", "Portrait Soft",
            Look(temp = 0.2f, gamma = 0.92f, contrast = -0.1f, sat = 0.95f, lift = 0.02f),
            Effects(clarity = -15f, noiseReduction = 20f)),
        FilterDef("portrait_warm", "Portrait Warm",
            Look(temp = 0.4f, gamma = 0.95f, sat = 1.05f, contrast = 0.05f),
            Effects(clarity = -8f)),
        FilterDef("vintage", "Vintage",
            Look(temp = 0.3f, sat = 0.75f, contrast = -0.1f, lift = 0.06f, gain = 0.95f, shadowTint = t(0.02f, 0.01f, -0.01f)),
            Effects(grain = 25f, vignette = -30f)),
        FilterDef("vintage_fade", "Faded Vintage",
            Look(temp = 0.15f, sat = 0.65f, contrast = -0.2f, lift = 0.12f, gain = 0.96f),
            Effects(grain = 15f, vignette = -15f)),
        FilterDef("film_warm", "Film Warm",
            Look(temp = 0.25f, sat = 1.1f, contrast = 0.2f, lift = 0.02f),
            Effects(grain = 30f)),
        FilterDef("film_cool", "Film Cool",
            Look(temp = -0.15f, sat = 1.05f, contrast = 0.2f, shadowTint = t(-0.01f, 0.02f, 0.01f)),
            Effects(grain = 25f)),
        FilterDef("bw", "Black & White",
            Look(mono = floatArrayOf(0.30f, 0.59f, 0.11f), contrast = 0.2f)),
        FilterDef("bw_contrast", "B&W Contrast",
            Look(mono = floatArrayOf(0.5f, 0.4f, 0.1f), contrast = 0.6f),
            Effects(clarity = 25f, vignette = -20f)),
        FilterDef("bw_film", "B&W Film",
            Look(mono = floatArrayOf(0.35f, 0.55f, 0.10f), contrast = 0.05f, lift = 0.05f),
            Effects(grain = 35f)),
        FilterDef("landscape", "Landscape",
            Look(sat = 1.25f, contrast = 0.25f, gamma = 0.98f),
            Effects(clarity = 20f, dehaze = 15f)),
        FilterDef("hdr", "HDR",
            Look(contrast = 0.15f, sat = 1.2f),
            Effects(clarity = 45f, texture = 25f, dehaze = 20f)),
        FilterDef("warm", "Warm", Look(temp = 0.5f, sat = 1.05f)),
        FilterDef("cool", "Cool", Look(temp = -0.5f)),
        FilterDef("matte", "Matte",
            Look(lift = 0.1f, gain = 0.95f, contrast = -0.15f, sat = 0.9f)),
        FilterDef("pro_clean", "Pro Clean",
            Look(contrast = 0.1f, sat = 1.05f),
            Effects(sharpness = 25f, noiseReduction = 10f)),
        FilterDef("pro_punch", "Pro Punch",
            Look(contrast = 0.35f, sat = 1.2f),
            Effects(clarity = 20f, sharpness = 30f)),
        FilterDef("pro_moody", "Pro Moody",
            Look(contrast = 0.3f, sat = 0.8f, gamma = 1.12f, shadowTint = t(-0.015f, 0.01f, 0.03f)),
            Effects(vignette = -35f)),
    )

    private val byId = all.associateBy { it.id }
    private val luts = ConcurrentHashMap<String, Lut3D>()

    fun byId(id: String): FilterDef? = byId[id]

    fun lut(id: String): Lut3D? {
        val def = byId[id] ?: return null
        return luts.getOrPut(id) { Lut3D.generate(21) { r, g, b, o -> def.look.apply(r, g, b, o) } }
    }
}
