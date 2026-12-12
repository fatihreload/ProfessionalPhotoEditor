package com.fatih.photoeditor.domain

data class Orientation(val turns: Int = 0, val flipH: Boolean = false, val flipV: Boolean = false) {
    /** Source-normalized position -> position in the rotated/flipped (displayed) image. */
    fun toOriented(x: Float, y: Float): Pair<Float, Float> {
        var px = x
        var py = y
        repeat(Math.floorMod(turns, 4)) {
            val nx = 1f - py
            val ny = px
            px = nx
            py = ny
        }
        if (flipH) px = 1f - px
        if (flipV) py = 1f - py
        return px to py
    }

    /** Inverse of [toOriented]. */
    fun toSource(x: Float, y: Float): Pair<Float, Float> {
        var px = x
        var py = y
        if (flipV) py = 1f - py
        if (flipH) px = 1f - px
        repeat(Math.floorMod(turns, 4)) {
            val nx = py
            val ny = 1f - px
            px = nx
            py = ny
        }
        return px to py
    }
}

/**
 * Non-destructive edit description. The original photo is never modified;
 * pipeline = rotate (clockwise quarter turns) -> flips -> crop -> tonal/color adjustments -> color grading.
 */
data class EditParams(
    val rotationTurns: Int = 0,
    val flipH: Boolean = false,
    val flipV: Boolean = false,
    val crop: CropRect = CropRect.FULL,
    val adjust: Adjustments = Adjustments(),
    val grade: ColorGrade = ColorGrade(),
    val effects: Effects = Effects(),
    val filterId: String? = null,
    val filterIntensity: Float = 100f,
    val retouch: Retouch = Retouch(),
) {
    val orientation: Orientation get() = Orientation(rotationTurns, flipH, flipV)
    val isDefault: Boolean get() = orientation == Orientation() && crop.isFull && adjust.isNeutral && grade.isNeutral &&
        effects.isNeutral && filterId == null && retouch.isNeutral
    val hasPixelEdits: Boolean
        get() = !adjust.isNeutral || !grade.isNeutral || !effects.isNeutral || filterId != null

    /** Rotation in display space. Flips swap axes because R90 o Fh == Fv o R90. */
    fun rotated(clockwise: Boolean) = copy(
        rotationTurns = Math.floorMod(rotationTurns + if (clockwise) 1 else -1, 4),
        flipH = flipV,
        flipV = flipH,
        crop = if (clockwise) crop.rotatedClockwise() else crop.rotatedCounterClockwise(),
    )

    fun flippedHorizontally() = copy(flipH = !flipH, crop = crop.flippedHorizontally())
    fun flippedVertically() = copy(flipV = !flipV, crop = crop.flippedVertically())

    /** Size of the image after rotation (before crop). */
    fun orientedSize(width: Int, height: Int): Pair<Int, Int> =
        if (rotationTurns % 2 == 1) height to width else width to height
}
