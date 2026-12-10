package com.fatih.photoeditor.ui.editor

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.fatih.photoeditor.domain.CropHandle
import com.fatih.photoeditor.domain.CropMath
import com.fatih.photoeditor.domain.CropRect
import com.fatih.photoeditor.ui.theme.PP
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

private fun fitRect(contentW: Float, contentH: Float, boxW: Float, boxH: Float, padding: Float): Rect {
    val availW = maxOf(1f, boxW - 2 * padding)
    val availH = maxOf(1f, boxH - 2 * padding)
    val s = min(availW / contentW, availH / contentH)
    val w = contentW * s
    val h = contentH * s
    return Rect(Offset((boxW - w) / 2f, (boxH - h) / 2f), Size(w, h))
}

private fun draftToRect(d: CropRect, fit: Rect) = Rect(
    fit.left + d.left * fit.width,
    fit.top + d.top * fit.height,
    fit.left + d.right * fit.width,
    fit.top + d.bottom * fit.height,
)

private fun hitTest(rect: Rect, p: Offset, slop: Float): CropHandle? {
    val s = min(slop, min(rect.width, rect.height) / 3f)
    val nearL = abs(p.x - rect.left) <= s
    val nearR = abs(p.x - rect.right) <= s
    val nearT = abs(p.y - rect.top) <= s
    val nearB = abs(p.y - rect.bottom) <= s
    val inX = p.x >= rect.left - s && p.x <= rect.right + s
    val inY = p.y >= rect.top - s && p.y <= rect.bottom + s
    return when {
        nearL && nearT -> CropHandle.TOP_LEFT
        nearR && nearT -> CropHandle.TOP_RIGHT
        nearL && nearB -> CropHandle.BOTTOM_LEFT
        nearR && nearB -> CropHandle.BOTTOM_RIGHT
        nearL && inY -> CropHandle.LEFT
        nearR && inY -> CropHandle.RIGHT
        nearT && inX -> CropHandle.TOP
        nearB && inX -> CropHandle.BOTTOM
        rect.contains(p) -> CropHandle.MOVE
        else -> null
    }
}

/**
 * Photo viewport: pinch-zoom / pan / double-tap in view mode, interactive crop overlay in crop mode.
 * The crop is applied by drawing a sub-rect of the oriented bitmap, so no extra bitmaps are allocated.
 */
@Composable
fun PhotoCanvas(
    bitmap: Bitmap,
    crop: CropRect,
    cropMode: Boolean,
    resetKey: Any,
    cropDraft: CropRect,
    aspect: Float?,
    onCropDraftChange: (CropRect) -> Unit,
    modifier: Modifier = Modifier,
) {
    val image = remember(bitmap) { bitmap.asImageBitmap() }
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    LaunchedEffect(resetKey, crop, cropMode) {
        zoom = 1f
        pan = Offset.Zero
    }

    val padPx = with(LocalDensity.current) { 22.dp.toPx() }
    val srcPx = remember(bitmap, crop) { crop.toPixelRect(bitmap.width, bitmap.height) }
    val fit = remember(boxSize, srcPx, cropMode, bitmap) {
        when {
            boxSize == IntSize.Zero -> Rect.Zero
            cropMode -> fitRect(bitmap.width.toFloat(), bitmap.height.toFloat(), boxSize.width.toFloat(), boxSize.height.toFloat(), padPx)
            else -> fitRect(srcPx.width.toFloat(), srcPx.height.toFloat(), boxSize.width.toFloat(), boxSize.height.toFloat(), padPx / 2f)
        }
    }
    val fitState by rememberUpdatedState(fit)
    val draftState by rememberUpdatedState(cropDraft)
    val aspectState by rememberUpdatedState(aspect)
    val onChangeState by rememberUpdatedState(onCropDraftChange)
    val bitmapState by rememberUpdatedState(bitmap)

    fun transformBy(centroid: Offset, panChange: Offset, zoomChange: Float) {
        val f = fitState
        val newZoom = (zoom * zoomChange).coerceIn(1f, 8f)
        val gz = newZoom / zoom
        val c = centroid - Offset(boxSize.width / 2f, boxSize.height / 2f)
        val np = c - (c - pan) * gz + panChange
        val maxX = maxOf(0f, (f.width * newZoom - boxSize.width) / 2f)
        val maxY = maxOf(0f, (f.height * newZoom - boxSize.height) / 2f)
        zoom = newZoom
        pan = if (newZoom <= 1f) Offset.Zero else Offset(np.x.coerceIn(-maxX, maxX), np.y.coerceIn(-maxY, maxY))
    }

    Box(
        modifier
            .onSizeChanged { boxSize = it }
            .clipToBounds()
            .pointerInput(cropMode) {
                if (!cropMode) detectTransformGestures { centroid, panChange, zoomChange, _ ->
                    transformBy(centroid, panChange, zoomChange)
                }
            }
            .pointerInput(cropMode) {
                if (!cropMode) detectTapGestures(onDoubleTap = { o ->
                    if (zoom > 1.01f) {
                        zoom = 1f
                        pan = Offset.Zero
                    } else {
                        transformBy(o, Offset.Zero, 2.5f)
                    }
                })
            }
            .pointerInput(cropMode) {
                if (cropMode) {
                    var active: CropHandle? = null
                    val slop = 32.dp.toPx()
                    detectDragGestures(
                        onDragStart = { pos -> active = hitTest(draftToRect(draftState, fitState), pos, slop) },
                        onDragEnd = { active = null },
                        onDragCancel = { active = null },
                        onDrag = { change, drag ->
                            val h = active
                            val f = fitState
                            if (h != null && f.width > 0f && f.height > 0f) {
                                change.consume()
                                onChangeState(
                                    CropMath.resize(
                                        draftState, h, drag.x / f.width, drag.y / f.height,
                                        aspectState, bitmapState.width, bitmapState.height,
                                    ),
                                )
                            }
                        },
                    )
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            if (fit.width <= 0f || fit.height <= 0f) return@Canvas
            if (!cropMode) {
                withTransform({
                    translate(pan.x, pan.y)
                    scale(zoom, zoom, pivot = Offset(size.width / 2f, size.height / 2f))
                }) {
                    drawImage(
                        image,
                        srcOffset = IntOffset(srcPx.x, srcPx.y),
                        srcSize = IntSize(srcPx.width, srcPx.height),
                        dstOffset = IntOffset(fit.left.roundToInt(), fit.top.roundToInt()),
                        dstSize = IntSize(fit.width.roundToInt(), fit.height.roundToInt()),
                        filterQuality = FilterQuality.High,
                    )
                }
            } else {
                drawImage(
                    image,
                    dstOffset = IntOffset(fit.left.roundToInt(), fit.top.roundToInt()),
                    dstSize = IntSize(fit.width.roundToInt(), fit.height.roundToInt()),
                    filterQuality = FilterQuality.High,
                )
                val cr = draftToRect(cropDraft, fit)
                val dim = Color(0x99000000)
                drawRect(dim, Offset(fit.left, fit.top), Size(fit.width, cr.top - fit.top))
                drawRect(dim, Offset(fit.left, cr.bottom), Size(fit.width, fit.bottom - cr.bottom))
                drawRect(dim, Offset(fit.left, cr.top), Size(cr.left - fit.left, cr.height))
                drawRect(dim, Offset(cr.right, cr.top), Size(fit.right - cr.right, cr.height))
                drawRect(Color.White, cr.topLeft, cr.size, style = Stroke(1.5.dp.toPx()))

                val grid = Color(0x55FFFFFF)
                val g = 1.dp.toPx()
                for (i in 1..2) {
                    val x = cr.left + cr.width * i / 3f
                    val y = cr.top + cr.height * i / 3f
                    drawLine(grid, Offset(x, cr.top), Offset(x, cr.bottom), g)
                    drawLine(grid, Offset(cr.left, y), Offset(cr.right, y), g)
                }
                val len = 22.dp.toPx()
                val sw = 4.dp.toPx()
                val c = PP.Lime
                drawLine(c, cr.topLeft, Offset(cr.left + len, cr.top), sw)
                drawLine(c, cr.topLeft, Offset(cr.left, cr.top + len), sw)
                drawLine(c, cr.topRight, Offset(cr.right - len, cr.top), sw)
                drawLine(c, cr.topRight, Offset(cr.right, cr.top + len), sw)
                drawLine(c, cr.bottomLeft, Offset(cr.left + len, cr.bottom), sw)
                drawLine(c, cr.bottomLeft, Offset(cr.left, cr.bottom - len), sw)
                drawLine(c, cr.bottomRight, Offset(cr.right - len, cr.bottom), sw)
                drawLine(c, cr.bottomRight, Offset(cr.right, cr.bottom - len), sw)
            }
        }
    }
}
