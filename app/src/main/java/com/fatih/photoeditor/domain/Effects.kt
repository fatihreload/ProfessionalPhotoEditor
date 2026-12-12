package com.fatih.photoeditor.domain

enum class EffectParam(val label: String, val min: Float) {
    CLARITY("Clarity", -100f),
    TEXTURE("Texture", -100f),
    DEHAZE("Dehaze", -100f),
    SHARPNESS("Sharpness", 0f),
    NOISE_REDUCTION("Noise reduction", 0f),
    VIGNETTE("Vignette", -100f),
    GRAIN("Grain", 0f);

    val max: Float get() = 100f
}

/** Spatial / stylistic effects. Ranges: see [EffectParam]. 0 is neutral. */
data class Effects(
    val clarity: Float = 0f,
    val texture: Float = 0f,
    val dehaze: Float = 0f,
    val sharpness: Float = 0f,
    val noiseReduction: Float = 0f,
    val vignette: Float = 0f,
    val grain: Float = 0f,
) {
    val isNeutral: Boolean get() = EffectParam.entries.all { this[it] == 0f }

    operator fun get(p: EffectParam): Float = when (p) {
        EffectParam.CLARITY -> clarity
        EffectParam.TEXTURE -> texture
        EffectParam.DEHAZE -> dehaze
        EffectParam.SHARPNESS -> sharpness
        EffectParam.NOISE_REDUCTION -> noiseReduction
        EffectParam.VIGNETTE -> vignette
        EffectParam.GRAIN -> grain
    }

    fun with(p: EffectParam, v: Float): Effects = when (p) {
        EffectParam.CLARITY -> copy(clarity = v)
        EffectParam.TEXTURE -> copy(texture = v)
        EffectParam.DEHAZE -> copy(dehaze = v)
        EffectParam.SHARPNESS -> copy(sharpness = v)
        EffectParam.NOISE_REDUCTION -> copy(noiseReduction = v)
        EffectParam.VIGNETTE -> copy(vignette = v)
        EffectParam.GRAIN -> copy(grain = v)
    }

    /** this + other * k, clamped to each parameter's range. */
    fun mix(other: Effects, k: Float): Effects {
        var r = this
        for (p in EffectParam.entries) r = r.with(p, (this[p] + other[p] * k).coerceIn(p.min, p.max))
        return r
    }
}
