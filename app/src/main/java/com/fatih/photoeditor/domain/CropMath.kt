package com.fatih.photoeditor.domain

import kotlin.math.abs

enum class AspectOption(val label: String, private val fixedRatio: Float?) {
    FREE("Free", null),
    ORIGINAL("Original", null),
    SQUARE("1:1", 1f),
    R4_3("4:3", 4f / 3f),
    R3_4("3:4", 3f / 4f),
    R16_9("16:9", 16f / 9f),
    R9_16("9:16", 9f / 16f),
    R3_2("3:2", 1.5f);

    /** Width/height ratio in pixels, or null for a free crop. */
    fun resolve(imageWidth: Int, imageHeight: Int): Float? = when (this) {
        FREE -> null
        ORIGINAL -> imageWidth.toFloat() / imageHeight.toFloat()
        else -> fixedRatio
    }
}

enum class CropHandle { TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT, LEFT, TOP, RIGHT, BOTTOM, MOVE }

val CropHandle.isCorner: Boolean
    get() = this == CropHandle.TOP_LEFT || this == CropHandle.TOP_RIGHT ||
        this == CropHandle.BOTTOM_LEFT || this == CropHandle.BOTTOM_RIGHT
val CropHandle.movesLeft: Boolean
    get() = this == CropHandle.TOP_LEFT || this == CropHandle.BOTTOM_LEFT || this == CropHandle.LEFT
val CropHandle.movesRight: Boolean
    get() = this == CropHandle.TOP_RIGHT || this == CropHandle.BOTTOM_RIGHT || this == CropHandle.RIGHT
val CropHandle.movesTop: Boolean
    get() = this == CropHandle.TOP_LEFT || this == CropHandle.TOP_RIGHT || this == CropHandle.TOP
val CropHandle.movesBottom: Boolean
    get() = this == CropHandle.BOTTOM_LEFT || this == CropHandle.BOTTOM_RIGHT || this == CropHandle.BOTTOM

object CropMath {
    const val MIN_SIZE = 0.08f

    private fun clamp(v: Float, lo: Float, hi: Float) = minOf(maxOf(v, lo), hi)

    /** Largest centred rectangle with the given pixel aspect ratio inside the image. */
    fun fitAspect(aspect: Float, imageWidth: Int, imageHeight: Int): CropRect {
        val imageAspect = imageWidth.toFloat() / imageHeight.toFloat()
        return if (aspect >= imageAspect) {
            val h = imageAspect / aspect
            CropRect(0f, (1f - h) / 2f, 1f, (1f + h) / 2f)
        } else {
            val w = aspect / imageAspect
            CropRect((1f - w) / 2f, 0f, (1f + w) / 2f, 1f)
        }
    }

    fun move(r: CropRect, dx: Float, dy: Float): CropRect {
        val w = r.width
        val h = r.height
        val l = clamp(r.left + dx, 0f, 1f - w)
        val t = clamp(r.top + dy, 0f, 1f - h)
        return CropRect(l, t, l + w, t + h)
    }

    /** dx/dy are normalised deltas. [aspect] (pixel w/h) locks the ratio; null = free. */
    fun resize(
        r: CropRect,
        handle: CropHandle,
        dx: Float,
        dy: Float,
        aspect: Float?,
        imageWidth: Int,
        imageHeight: Int,
    ): CropRect {
        if (handle == CropHandle.MOVE) return move(r, dx, dy)
        if (aspect == null) {
            var l = r.left
            var t = r.top
            var rr = r.right
            var b = r.bottom
            if (handle.movesLeft) l = clamp(l + dx, 0f, rr - MIN_SIZE)
            if (handle.movesRight) rr = clamp(rr + dx, l + MIN_SIZE, 1f)
            if (handle.movesTop) t = clamp(t + dy, 0f, b - MIN_SIZE)
            if (handle.movesBottom) b = clamp(b + dy, t + MIN_SIZE, 1f)
            return CropRect(l, t, rr, b)
        }
        if (!handle.isCorner) return move(r, dx, dy)

        val k = imageWidth.toFloat() / (aspect * imageHeight.toFloat()) // normalised h = w * k
        val ax = if (handle.movesLeft) r.right else r.left
        val ay = if (handle.movesTop) r.bottom else r.top
        val cx = (if (handle.movesLeft) r.left else r.right) + dx
        val cy = (if (handle.movesTop) r.top else r.bottom) + dy
        var w = maxOf(abs(cx - ax), abs(cy - ay) / k)
        val maxW = minOf(
            if (handle.movesLeft) ax else 1f - ax,
            (if (handle.movesTop) ay else 1f - ay) / k,
        )
        w = minOf(maxOf(w, MIN_SIZE), maxW)
        val h = w * k
        val nl = if (handle.movesLeft) ax - w else ax
        val nt = if (handle.movesTop) ay - h else ay
        return CropRect(nl, nt, nl + w, nt + h)
    }
}
