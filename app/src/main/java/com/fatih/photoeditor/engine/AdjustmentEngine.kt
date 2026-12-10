package com.fatih.photoeditor.engine

import android.graphics.Bitmap
import com.fatih.photoeditor.domain.Adjustments
import com.fatih.photoeditor.domain.ColorGrade

object AdjustmentEngine {
    private const val BAND_ROWS = 256

    /**
     * Returns a new adjusted bitmap (or [src] itself when neutral), processed in row bands to keep
     * memory low. Returns null if [cancelled] turned true. [src] is never modified.
     */
    fun apply(
        src: Bitmap,
        adjust: Adjustments,
        grade: ColorGrade = ColorGrade(),
        lut: Lut3D? = null,
        cancelled: () -> Boolean = { false },
    ): Bitmap? {
        if (adjust.isNeutral && grade.isNeutral) return src
        val w = src.width
        val h = src.height
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setHasAlpha(src.hasAlpha())
        val plan = AdjustmentMath.Plan(adjust, grade, lut)
        val rows = minOf(BAND_ROWS, h)
        val inBuf = IntArray(w * rows)
        val outBuf = IntArray(w * rows)
        var y = 0
        while (y < h) {
            if (cancelled()) {
                out.recycle()
                return null
            }
            val n = minOf(rows, h - y)
            src.getPixels(inBuf, 0, w, 0, y, w, n)
            AdjustmentMath.processRows(inBuf, outBuf, w, n, plan)
            out.setPixels(outBuf, 0, w, 0, y, w, n)
            y += n
        }
        return out
    }
}
