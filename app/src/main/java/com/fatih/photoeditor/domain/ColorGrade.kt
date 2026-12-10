package com.fatih.photoeditor.domain

enum class HslBand(val label: String, val centerDeg: Float, val rgb: Int) {
    RED("Red", 0f, 0xFFE53935.toInt()),
    ORANGE("Orange", 30f, 0xFFFB8C00.toInt()),
    YELLOW("Yellow", 60f, 0xFFFDD835.toInt()),
    GREEN("Green", 120f, 0xFF43A047.toInt()),
    AQUA("Aqua", 180f, 0xFF00ACC1.toInt()),
    BLUE("Blue", 240f, 0xFF1E88E5.toInt()),
    PURPLE("Purple", 275f, 0xFF8E24AA.toInt()),
    MAGENTA("Magenta", 320f, 0xFFD81B60.toInt()),
}

enum class HslMode(val label: String) { HUE("Hue"), SATURATION("Sat"), LUMINANCE("Lum") }
enum class TonalRange(val label: String) { SHADOWS("Shadows"), MIDTONES("Midtones"), HIGHLIGHTS("Highlights") }
enum class CurveChannel(val label: String) { RGB("RGB"), RED("R"), GREEN("G"), BLUE("B") }

data class CurvePoint(val x: Float, val y: Float)

data class Curves(
    val rgb: List<CurvePoint> = IDENTITY,
    val red: List<CurvePoint> = IDENTITY,
    val green: List<CurvePoint> = IDENTITY,
    val blue: List<CurvePoint> = IDENTITY,
) {
    operator fun get(c: CurveChannel): List<CurvePoint> = when (c) {
        CurveChannel.RGB -> rgb
        CurveChannel.RED -> red
        CurveChannel.GREEN -> green
        CurveChannel.BLUE -> blue
    }

    fun with(c: CurveChannel, pts: List<CurvePoint>): Curves = when (c) {
        CurveChannel.RGB -> copy(rgb = pts)
        CurveChannel.RED -> copy(red = pts)
        CurveChannel.GREEN -> copy(green = pts)
        CurveChannel.BLUE -> copy(blue = pts)
    }

    fun isNeutral(c: CurveChannel): Boolean = this[c].all { kotlin.math.abs(it.x - it.y) < 0.001f }
    val isNeutral: Boolean get() = CurveChannel.entries.all { isNeutral(it) }

    companion object {
        val IDENTITY = listOf(CurvePoint(0f, 0f), CurvePoint(1f, 1f))
    }
}

/** hue 0..360, amount 0..100 */
data class Wheel(val hue: Float = 0f, val amount: Float = 0f)

/** Photoshop-style color balance, each -100..100 */
data class RangeBalance(val cyanRed: Float = 0f, val magentaGreen: Float = 0f, val yellowBlue: Float = 0f) {
    val isNeutral: Boolean get() = cyanRed == 0f && magentaGreen == 0f && yellowBlue == 0f
}

private val ZEROS = List(8) { 0f }

/** Non-destructive color grading state: HSL, curves, wheels, balance and an optional 3D LUT. */
data class ColorGrade(
    val hslHue: List<Float> = ZEROS,
    val hslSat: List<Float> = ZEROS,
    val hslLum: List<Float> = ZEROS,
    val curves: Curves = Curves(),
    val wheelShadows: Wheel = Wheel(),
    val wheelMidtones: Wheel = Wheel(),
    val wheelHighlights: Wheel = Wheel(),
    val balanceShadows: RangeBalance = RangeBalance(),
    val balanceMidtones: RangeBalance = RangeBalance(),
    val balanceHighlights: RangeBalance = RangeBalance(),
    val lutId: String? = null,
    val lutIntensity: Float = 100f,
) {
    val hasHsl: Boolean get() = (hslHue + hslSat + hslLum).any { it != 0f }
    val hasToning: Boolean
        get() = TonalRange.entries.any { wheel(it).amount != 0f || !balance(it).isNeutral }
    val isNeutral: Boolean get() = !hasHsl && !hasToning && curves.isNeutral && lutId == null

    fun hsl(mode: HslMode, band: HslBand): Float = when (mode) {
        HslMode.HUE -> hslHue
        HslMode.SATURATION -> hslSat
        HslMode.LUMINANCE -> hslLum
    }[band.ordinal]

    fun withHsl(mode: HslMode, band: HslBand, v: Float): ColorGrade {
        fun upd(l: List<Float>) = l.toMutableList().also { it[band.ordinal] = v }
        return when (mode) {
            HslMode.HUE -> copy(hslHue = upd(hslHue))
            HslMode.SATURATION -> copy(hslSat = upd(hslSat))
            HslMode.LUMINANCE -> copy(hslLum = upd(hslLum))
        }
    }

    fun resetHsl(): ColorGrade = copy(hslHue = ZEROS, hslSat = ZEROS, hslLum = ZEROS)

    fun wheel(r: TonalRange): Wheel = when (r) {
        TonalRange.SHADOWS -> wheelShadows
        TonalRange.MIDTONES -> wheelMidtones
        TonalRange.HIGHLIGHTS -> wheelHighlights
    }

    fun withWheel(r: TonalRange, w: Wheel): ColorGrade = when (r) {
        TonalRange.SHADOWS -> copy(wheelShadows = w)
        TonalRange.MIDTONES -> copy(wheelMidtones = w)
        TonalRange.HIGHLIGHTS -> copy(wheelHighlights = w)
    }

    fun balance(r: TonalRange): RangeBalance = when (r) {
        TonalRange.SHADOWS -> balanceShadows
        TonalRange.MIDTONES -> balanceMidtones
        TonalRange.HIGHLIGHTS -> balanceHighlights
    }

    fun withBalance(r: TonalRange, b: RangeBalance): ColorGrade = when (r) {
        TonalRange.SHADOWS -> copy(balanceShadows = b)
        TonalRange.MIDTONES -> copy(balanceMidtones = b)
        TonalRange.HIGHLIGHTS -> copy(balanceHighlights = b)
    }
}
