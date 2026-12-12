package com.fatih.photoeditor.engine

import android.graphics.Bitmap
import com.fatih.photoeditor.domain.RetouchOp

class BitmapSurface(private val bmp: Bitmap) : PixelSurface {
    override val width: Int get() = bmp.width
    override val height: Int get() = bmp.height
    override fun read(x: Int, y: Int, w: Int, h: Int, out: IntArray) = bmp.getPixels(out, 0, w, x, y, w, h)
    override fun write(x: Int, y: Int, w: Int, h: Int, data: IntArray) = bmp.setPixels(data, 0, w, x, y, w, h)
}

object RetouchEngine {
    /** Applies [ops] to a copy of [src]. Returns [src] when there is nothing to do, null if cancelled. */
    fun apply(src: Bitmap, ops: List<RetouchOp>, cancelled: () -> Boolean = { false }): Bitmap? {
        if (ops.isEmpty()) return src
        val out = src.copy(Bitmap.Config.ARGB_8888, true) ?: return null
        if (!applyInPlace(out, ops, cancelled)) {
            out.recycle()
            return null
        }
        return out
    }

    /** [bmp] must be mutable. Returns false if cancelled. */
    fun applyInPlace(bmp: Bitmap, ops: List<RetouchOp>, cancelled: () -> Boolean = { false }): Boolean {
        val surface = BitmapSurface(bmp)
        for (op in ops) {
            if (cancelled()) return false
            RetouchMath.apply(surface, op, cancelled)
        }
        return !cancelled()
    }
}
