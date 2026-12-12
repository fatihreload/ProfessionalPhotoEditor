package com.fatih.photoeditor.engine

import android.graphics.Bitmap
import com.fatih.photoeditor.domain.CropRect
import com.fatih.photoeditor.domain.EditParams

object AdjustmentEngine {
    private const val BAND_ROWS = 256

    /**
     * Applies every pixel-level edit in [params] (tone, grading, filter, effects) and returns a new bitmap
     * (or [src] itself when there is nothing to do). [src] is never modified. Returns null if [cancelled].
     * [frame] is the crop area the bitmap is shown/exported in (used by the vignette): pass the real crop
     * for an uncropped preview bitmap, and [CropRect.FULL] for an already-cropped bitmap.
     */
    fun apply(
        src: Bitmap,
        params: EditParams,
        lut: Lut3D?,
        frame: CropRect = CropRect.FULL,
        cancelled: () -> Boolean = { false },
    ): Bitmap? {
        if (!params.hasPixelEdits) return src
        val def = params.filterId?.let { Filters.byId(it) }
        val mix = (params.filterIntensity / 100f).coerceIn(0f, 1f)
        val effects = if (def != null) params.effects.mix(def.effects, mix) else params.effects
        val colorNeutral = params.adjust.isNeutral && params.grade.isNeutral && def == null
        val plan = if (colorNeutral) null else AdjustmentMath.Plan(
            params.adjust, params.grade, lut, def?.let { Filters.lut(it.id) }, mix,
        )

        val w = src.width
        val h = src.height
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setHasAlpha(src.hasAlpha())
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
            if (plan != null) {
                AdjustmentMath.processRows(inBuf, outBuf, w, n, plan)
                out.setPixels(outBuf, 0, w, 0, y, w, n)
            } else {
                out.setPixels(inBuf, 0, w, 0, y, w, n)
            }
            y += n
        }

        if (!effects.isNeutral) {
            if (cancelled()) {
                out.recycle()
                return null
            }
            val px = IntArray(w * h)
            out.getPixels(px, 0, w, 0, 0, w, h)
            if (!EffectsMath.apply(px, w, h, effects, frame, cancelled)) {
                out.recycle()
                return null
            }
            out.setPixels(px, 0, w, 0, 0, w, h)
        }
        return out
    }
}
