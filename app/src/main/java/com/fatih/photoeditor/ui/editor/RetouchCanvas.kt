package com.fatih.photoeditor.ui.editor

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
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
import com.fatih.photoeditor.ui.theme.PP
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private fun fitRectR(contentW: Float, contentH: Float, boxW: Float, boxH: Float, padding: Float): Rect {
    val availW = max(1f, boxW - 2 * padding)
    val availH = max(1f, boxH - 2 * padding)
    val s = min(availW / contentW, availH / contentH)
    val w = contentW * s
    val h = contentH * s
    return Rect(Offset((boxW - w) / 2f, (boxH - h) / 2f), Size(w, h))
}

/**
 * Full-image canvas for retouching. One finger paints (or picks the clone source), two fingers pan/zoom.
 * Coordinates handed to the callbacks are normalized (0..1) positions in the displayed image.
 */
@Composable
fun RetouchCanvas(
    bitmap: Bitmap,
    brushNorm: Float,
    pickingSource: Boolean,
    sourceMarker: Offset?,
    resetKey: Any,
    onStroke: (List<Offset>) -> Unit,
    onPickSource: (Offset) -> Unit,
    modifier: Modifier = Modifier,
) {
    val image = remember(bitmap) { bitmap.asImageBitmap() }
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    val stroke = remember { mutableStateListOf<Offset>() }
    var cursor by remember { mutableStateOf<Offset?>(null) }
    LaunchedEffect(resetKey) {
        zoom = 1f
        pan = Offset.Zero
    }
    LaunchedEffect(bitmap) { stroke.clear() }

    val padPx = with(LocalDensity.current) { 12.dp.toPx() }
    val fit = remember(boxSize, bitmap) {
        if (boxSize == IntSize.Zero) Rect.Zero
        else fitRectR(bitmap.width.toFloat(), bitmap.height.toFloat(), boxSize.width.toFloat(), boxSize.height.toFloat(), padPx)
    }
    val fitS by rememberUpdatedState(fit)
    val brushS by rememberUpdatedState(brushNorm)
    val pickS by rememberUpdatedState(pickingSource)
    val bitmapS by rememberUpdatedState(bitmap)
    val onStrokeS by rememberUpdatedState(onStroke)
    val onPickS by rememberUpdatedState(onPickSource)

    fun screenToNorm(s: Offset): Offset {
        val f = fitS
        val c = Offset(boxSize.width / 2f, boxSize.height / 2f)
        val p = c + (s - c - pan) / zoom
        return Offset((p.x - f.left) / f.width, (p.y - f.top) / f.height)
    }

    fun transformBy(centroid: Offset, panChange: Offset, zoomChange: Float) {
        val f = fitS
        val newZoom = (zoom * zoomChange).coerceIn(1f, 10f)
        val gz = newZoom / zoom
        val c = centroid - Offset(boxSize.width / 2f, boxSize.height / 2f)
        val np = c - (c - pan) * gz + panChange
        val maxX = max(0f, (f.width * newZoom - boxSize.width) / 2f)
        val maxY = max(0f, (f.height * newZoom - boxSize.height) / 2f)
        zoom = newZoom
        pan = if (newZoom <= 1f) Offset.Zero else Offset(np.x.coerceIn(-maxX, maxX), np.y.coerceIn(-maxY, maxY))
    }

    Box(
        modifier
            .onSizeChanged { boxSize = it }
            .clipToBounds()
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val picking = pickS
                    val slop = viewConfiguration.touchSlop
                    var multi = false
                    var moved = false
                    stroke.clear()

                    fun addPoint(screen: Offset) {
                        val n = screenToNorm(screen)
                        if (n.x < 0f || n.x > 1f || n.y < 0f || n.y > 1f) return
                        val last = stroke.lastOrNull()
                        if (last != null) {
                            val bw = bitmapS.width
                            val bh = bitmapS.height
                            val gap = hypot((n.x - last.x) * bw, (n.y - last.y) * bh)
                            if (gap < brushS * max(bw, bh) * 0.25f) return
                        }
                        stroke.add(n)
                    }

                    if (!picking) {
                        addPoint(down.position)
                        cursor = down.position
                    }
                    do {
                        val ev = awaitPointerEvent()
                        val pressed = ev.changes.count { it.pressed }
                        if (pressed >= 2) {
                            if (!multi) {
                                multi = true
                                stroke.clear()
                                cursor = null
                            }
                            transformBy(ev.calculateCentroid(), ev.calculatePan(), ev.calculateZoom())
                            ev.changes.forEach { it.consume() }
                        } else if (!multi && pressed == 1) {
                            val c = ev.changes.firstOrNull { it.pressed }
                            if (c != null) {
                                if ((c.position - down.position).getDistance() > slop) moved = true
                                if (!picking) {
                                    addPoint(c.position)
                                    cursor = c.position
                                }
                                c.consume()
                            }
                        }
                    } while (ev.changes.any { it.pressed })
                    cursor = null
                    if (!multi) {
                        if (picking) {
                            if (!moved) onPickS(screenToNorm(down.position))
                        } else if (stroke.isNotEmpty()) {
                            onStrokeS(stroke.toList())
                        }
                    }
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            if (fit.width <= 0f || fit.height <= 0f) return@Canvas
            val center = Offset(size.width / 2f, size.height / 2f)
            withTransform({
                translate(pan.x, pan.y)
                scale(zoom, zoom, pivot = center)
            }) {
                drawImage(
                    image,
                    dstOffset = IntOffset(fit.left.roundToInt(), fit.top.roundToInt()),
                    dstSize = IntSize(fit.width.roundToInt(), fit.height.roundToInt()),
                    filterQuality = FilterQuality.High,
                )
            }
            fun toScreen(n: Offset): Offset {
                val p = Offset(fit.left + n.x * fit.width, fit.top + n.y * fit.height)
                return center + pan + (p - center) * zoom
            }
            val brushPx = brushNorm * max(bitmap.width, bitmap.height) * (fit.width / bitmap.width) * zoom
            val wash = Color(0x33B4F000)
            stroke.forEach { drawCircle(wash, brushPx, toScreen(it)) }
            cursor?.let {
                drawCircle(Color.White, brushPx, it, style = Stroke(1.5.dp.toPx()))
                drawCircle(PP.Lime, brushPx, it, style = Stroke(0.75.dp.toPx()))
            }
            sourceMarker?.let {
                val c = toScreen(it)
                val arm = max(10.dp.toPx(), brushPx)
                drawCircle(PP.Lime, brushPx.coerceAtLeast(6.dp.toPx()), c, style = Stroke(2.dp.toPx()))
                drawLine(PP.Lime, Offset(c.x - arm, c.y), Offset(c.x + arm, c.y), 1.5.dp.toPx())
                drawLine(PP.Lime, Offset(c.x, c.y - arm), Offset(c.x, c.y + arm), 1.5.dp.toPx())
            }
        }
    }
}
