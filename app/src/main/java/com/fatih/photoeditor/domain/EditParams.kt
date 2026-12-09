package com.fatih.photoeditor.domain

data class Orientation(val turns: Int = 0, val flipH: Boolean = false, val flipV: Boolean = false)

/**
 * Non-destructive edit description. The original photo is never modified;
 * transform = rotate (clockwise quarter turns) -> flips -> crop.
 */
data class EditParams(
    val rotationTurns: Int = 0,
    val flipH: Boolean = false,
    val flipV: Boolean = false,
    val crop: CropRect = CropRect.FULL,
) {
    val orientation: Orientation get() = Orientation(rotationTurns, flipH, flipV)
    val isDefault: Boolean get() = orientation == Orientation() && crop.isFull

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
