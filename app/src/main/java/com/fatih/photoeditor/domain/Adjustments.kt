package com.fatih.photoeditor.domain

enum class AdjustParam(val label: String) {
    EXPOSURE("Exposure"),
    BRIGHTNESS("Brightness"),
    CONTRAST("Contrast"),
    HIGHLIGHTS("Highlights"),
    SHADOWS("Shadows"),
    WHITES("Whites"),
    BLACKS("Blacks"),
    TEMPERATURE("Temperature"),
    TINT("Tint"),
    SATURATION("Saturation"),
    VIBRANCE("Vibrance"),
}

/** All values use a -100..100 scale; 0 is neutral. */
data class Adjustments(
    val exposure: Float = 0f,
    val brightness: Float = 0f,
    val contrast: Float = 0f,
    val highlights: Float = 0f,
    val shadows: Float = 0f,
    val whites: Float = 0f,
    val blacks: Float = 0f,
    val temperature: Float = 0f,
    val tint: Float = 0f,
    val saturation: Float = 0f,
    val vibrance: Float = 0f,
) {
    val isNeutral: Boolean get() = AdjustParam.entries.all { this[it] == 0f }

    operator fun get(p: AdjustParam): Float = when (p) {
        AdjustParam.EXPOSURE -> exposure
        AdjustParam.BRIGHTNESS -> brightness
        AdjustParam.CONTRAST -> contrast
        AdjustParam.HIGHLIGHTS -> highlights
        AdjustParam.SHADOWS -> shadows
        AdjustParam.WHITES -> whites
        AdjustParam.BLACKS -> blacks
        AdjustParam.TEMPERATURE -> temperature
        AdjustParam.TINT -> tint
        AdjustParam.SATURATION -> saturation
        AdjustParam.VIBRANCE -> vibrance
    }

    fun with(p: AdjustParam, v: Float): Adjustments = when (p) {
        AdjustParam.EXPOSURE -> copy(exposure = v)
        AdjustParam.BRIGHTNESS -> copy(brightness = v)
        AdjustParam.CONTRAST -> copy(contrast = v)
        AdjustParam.HIGHLIGHTS -> copy(highlights = v)
        AdjustParam.SHADOWS -> copy(shadows = v)
        AdjustParam.WHITES -> copy(whites = v)
        AdjustParam.BLACKS -> copy(blacks = v)
        AdjustParam.TEMPERATURE -> copy(temperature = v)
        AdjustParam.TINT -> copy(tint = v)
        AdjustParam.SATURATION -> copy(saturation = v)
        AdjustParam.VIBRANCE -> copy(vibrance = v)
    }
}
