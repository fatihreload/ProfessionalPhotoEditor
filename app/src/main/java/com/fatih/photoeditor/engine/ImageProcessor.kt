package com.fatih.photoeditor.engine

import android.graphics.Bitmap
import android.graphics.Matrix
import com.fatih.photoeditor.domain.EditParams

/** Pure bitmap transforms driven by [EditParams]. Never mutates the source bitmap. */
object ImageProcessor {

    /** Applies rotation and flips only (crop is handled separately for cheap live preview). */
    fun orient(src: Bitmap, params: EditParams): Bitmap {
        if (params.rotationTurns == 0 && !params.flipH && !params.flipV) return src
        val m = Matrix()
        if (params.rotationTurns != 0) m.postRotate(params.rotationTurns * 90f)
        if (params.flipH) m.postScale(-1f, 1f)
        if (params.flipV) m.postScale(1f, -1f)
        return Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
    }

    /**
     * Full render used for export. May return [src] itself when no edits apply;
     * intermediates are recycled, [src] is not.
     */
    fun render(src: Bitmap, params: EditParams): Bitmap {
        val oriented = orient(src, params)
        val pr = params.crop.toPixelRect(oriented.width, oriented.height)
        if (pr.width == oriented.width && pr.height == oriented.height) return oriented
        val cropped = Bitmap.createBitmap(oriented, pr.x, pr.y, pr.width, pr.height)
        if (oriented !== src && oriented !== cropped) oriented.recycle()
        return cropped
    }
}
