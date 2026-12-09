package com.fatih.photoeditor.domain

import kotlin.math.roundToInt

/** Crop rectangle normalised (0..1) in the coordinate space of the oriented (rotated/flipped) image. */
data class CropRect(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    val isFull: Boolean
        get() = left <= EPS && top <= EPS && right >= 1f - EPS && bottom >= 1f - EPS

    fun rotatedClockwise() = CropRect(1f - bottom, left, 1f - top, right)
    fun rotatedCounterClockwise() = CropRect(top, 1f - right, bottom, 1f - left)
    fun flippedHorizontally() = CropRect(1f - right, top, 1f - left, bottom)
    fun flippedVertically() = CropRect(left, 1f - bottom, right, 1f - top)

    fun toPixelRect(imageWidth: Int, imageHeight: Int): PixelRect {
        val w = maxOf(1, imageWidth)
        val h = maxOf(1, imageHeight)
        val l = (left * w).roundToInt().coerceIn(0, w - 1)
        val t = (top * h).roundToInt().coerceIn(0, h - 1)
        val r = (right * w).roundToInt().coerceIn(l + 1, w)
        val b = (bottom * h).roundToInt().coerceIn(t + 1, h)
        return PixelRect(l, t, r - l, b - t)
    }

    companion object {
        private const val EPS = 0.0005f
        val FULL = CropRect(0f, 0f, 1f, 1f)
    }
}

data class PixelRect(val x: Int, val y: Int, val width: Int, val height: Int)
