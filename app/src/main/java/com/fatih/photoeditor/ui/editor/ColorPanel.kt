package com.fatih.photoeditor.ui.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.fatih.photoeditor.domain.CurveChannel
import com.fatih.photoeditor.domain.CurvePoint
import com.fatih.photoeditor.domain.Curves
import com.fatih.photoeditor.domain.HslBand
import com.fatih.photoeditor.domain.HslMode
import com.fatih.photoeditor.domain.RangeBalance
import com.fatih.photoeditor.domain.TonalRange
import com.fatih.photoeditor.domain.Wheel
import com.fatih.photoeditor.engine.CurveMath
import com.fatih.photoeditor.ui.ColorSection
import com.fatih.photoeditor.ui.EditorUiState
import com.fatih.photoeditor.ui.EditorViewModel
import com.fatih.photoeditor.ui.theme.PP
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
internal fun <T> ChipRow(vertical: Boolean, list: List<T>, key: (T) -> String, chip: @Composable (T, Modifier) -> Unit) {
    if (vertical) {
        list.forEach { chip(it, Modifier.fillMaxWidth()) }
    } else {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(list, key = key) { chip(it, Modifier) }
        }
    }
}

@Composable
internal fun LabeledSlider(
    label: String,
    value: Float,
    onChange: (Float) -> Unit,
    onFinish: () -> Unit,
    onReset: () -> Unit,
    range: ClosedFloatingPointRange<Float> = -100f..100f,
    resetValue: Float = 0f,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label.uppercase(), style = MaterialTheme.typography.labelMedium, color = PP.TextDim, modifier = Modifier.weight(1f))
            val changed = value != resetValue
            Text(
                if (changed) "${value.roundToInt()}  ↺" else "${value.roundToInt()}",
                style = MaterialTheme.typography.titleSmall,
                color = if (changed) PP.Lime else PP.Text,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(enabled = changed, onClick = onReset)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
        Slider(
            value = value,
            onValueChange = { onChange(it.roundToInt().toFloat()) },
            onValueChangeFinished = onFinish,
            valueRange = range,
        )
    }
}

@Composable
fun ColorPanel(state: EditorUiState, vm: EditorViewModel, vertical: Boolean, onImportLut: () -> Unit) {
    ChipRow(vertical, ColorSection.entries.toList(), { it.name }) { s, m ->
        FilterChip(selected = state.colorSection == s, onClick = { vm.selectColorSection(s) }, label = { Text(s.label) }, modifier = m)
    }
    when (state.colorSection) {
        ColorSection.HSL -> HslSection(state, vm, vertical)
        ColorSection.CURVES -> CurvesSection(state, vm, vertical)
        ColorSection.WHEELS -> WheelsSection(state, vm, vertical)
        ColorSection.BALANCE -> BalanceSection(state, vm, vertical)
        ColorSection.LUT -> LutSection(state, vm, vertical, onImportLut)
    }
}

// ---------------- HSL ----------------

@Composable
private fun HslSection(state: EditorUiState, vm: EditorViewModel, vertical: Boolean) {
    val grade = state.effectiveParams.grade
    val band = state.hslBand
    val mode = state.hslMode
    ChipRow(vertical, HslBand.entries.toList(), { it.name }) { b, m ->
        FilterChip(
            selected = band == b,
            onClick = { vm.selectHslBand(b) },
            label = { Text(b.label) },
            leadingIcon = { Box(Modifier.size(10.dp).clip(CircleShape).background(Color(b.rgb))) },
            modifier = m,
        )
    }
    ChipRow(vertical, HslMode.entries.toList(), { it.name }) { md, m ->
        FilterChip(selected = mode == md, onClick = { vm.selectHslMode(md) }, label = { Text(md.label) }, modifier = m)
    }
    LabeledSlider(
        label = "${band.label} ${mode.label}",
        value = grade.hsl(mode, band),
        onChange = { v -> vm.updateGrade { it.withHsl(mode, band, v) } },
        onFinish = vm::commitLive,
        onReset = { vm.applyNow { it.copy(grade = it.grade.withHsl(mode, band, 0f)) } },
    )
    if (grade.hasHsl) {
        TextButton(onClick = { vm.applyNow { it.copy(grade = it.grade.resetHsl()) } }) { Text("Reset all HSL") }
    }
}

// ---------------- Curves ----------------

private fun channelColor(c: CurveChannel) = when (c) {
    CurveChannel.RGB -> Color.White
    CurveChannel.RED -> Color(0xFFFF5252)
    CurveChannel.GREEN -> Color(0xFF69F0AE)
    CurveChannel.BLUE -> Color(0xFF448AFF)
}

@Composable
private fun CurvesSection(state: EditorUiState, vm: EditorViewModel, vertical: Boolean) {
    val curves = state.effectiveParams.grade.curves
    val ch = state.curveChannel
    ChipRow(vertical, CurveChannel.entries.toList(), { it.name }) { c, m ->
        FilterChip(selected = ch == c, onClick = { vm.selectCurveChannel(c) }, label = { Text(c.label) }, modifier = m)
    }
    CurveEditor(
        points = curves[ch],
        color = channelColor(ch),
        onChange = { pts -> vm.updateGrade { it.copy(curves = it.curves.with(ch, pts)) } },
        onFinish = vm::commitLive,
        modifier = Modifier.widthIn(max = 240.dp).fillMaxWidth(),
    )
    Text("Drag points · tap empty space to add · double-tap a point to remove", style = MaterialTheme.typography.labelSmall, color = PP.TextDim)
    if (!curves.isNeutral(ch)) {
        TextButton(onClick = { vm.applyNow { it.copy(grade = it.grade.copy(curves = it.grade.curves.with(ch, Curves.IDENTITY))) } }) {
            Text("Reset ${ch.label} curve")
        }
    }
}

@Composable
private fun CurveEditor(
    points: List<CurvePoint>,
    color: Color,
    onChange: (List<CurvePoint>) -> Unit,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pts by rememberUpdatedState(points)
    val change by rememberUpdatedState(onChange)
    val finish by rememberUpdatedState(onFinish)
    val minGap = 0.02f

    fun nearest(p: List<CurvePoint>, o: Offset, w: Float, h: Float, slop: Float): Int {
        var best = -1
        var bestD = slop
        p.forEachIndexed { i, pt ->
            val d = hypot(pt.x * w - o.x, (1f - pt.y) * h - o.y)
            if (d < bestD) { bestD = d; best = i }
        }
        return best
    }

    Canvas(
        modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(16.dp))
            .background(PP.Canvas)
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = { o ->
                    val i = nearest(pts, o, size.width.toFloat(), size.height.toFloat(), 28.dp.toPx())
                    if (i in 1 until pts.size - 1) {
                        change(pts.toMutableList().also { it.removeAt(i) })
                        finish()
                    }
                })
            }
            .pointerInput(Unit) {
                var active = -1
                detectDragGestures(
                    onDragStart = { o ->
                        val w = size.width.toFloat()
                        val h = size.height.toFloat()
                        var i = nearest(pts, o, w, h, 28.dp.toPx())
                        if (i < 0) {
                            val x = (o.x / w).coerceIn(0f, 1f)
                            val y = (1f - o.y / h).coerceIn(0f, 1f)
                            val idx = pts.indexOfFirst { it.x > x }.let { if (it < 0) pts.size else it }
                            val okLeft = idx == 0 || x - pts[idx - 1].x >= minGap
                            val okRight = idx >= pts.size || pts[idx].x - x >= minGap
                            if (okLeft && okRight && idx in 1 until pts.size) {
                                change(pts.toMutableList().also { it.add(idx, CurvePoint(x, y)) })
                                i = idx
                            }
                        }
                        active = i
                    },
                    onDrag = { c, _ ->
                        c.consume()
                        val i = active
                        val cur = pts
                        if (i in cur.indices) {
                            val w = size.width.toFloat()
                            val h = size.height.toFloat()
                            val y = (1f - c.position.y / h).coerceIn(0f, 1f)
                            val x = when (i) {
                                0 -> 0f
                                cur.size - 1 -> 1f
                                else -> (c.position.x / w).coerceIn(cur[i - 1].x + minGap, cur[i + 1].x - minGap)
                            }
                            change(cur.toMutableList().also { it[i] = CurvePoint(x, y) })
                        }
                    },
                    onDragEnd = { active = -1; finish() },
                    onDragCancel = { active = -1; finish() },
                )
            },
    ) {
        val w = size.width
        val h = size.height
        val grid = Color(0x33FFFFFF)
        for (i in 1..3) {
            drawLine(grid, Offset(w * i / 4f, 0f), Offset(w * i / 4f, h), 1.dp.toPx())
            drawLine(grid, Offset(0f, h * i / 4f), Offset(w, h * i / 4f), 1.dp.toPx())
        }
        drawLine(Color(0x44FFFFFF), Offset(0f, h), Offset(w, 0f), 1.dp.toPx())
        val lut = CurveMath.buildLut(points)
        val path = Path()
        for (i in 0..255) {
            val x = w * i / 255f
            val y = h * (1f - lut[i] / 255f)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, color, style = Stroke(2.dp.toPx()))
        points.forEach { p ->
            val c = Offset(p.x * w, (1f - p.y) * h)
            drawCircle(color, 7.dp.toPx(), c)
            drawCircle(PP.Charcoal, 7.dp.toPx(), c, style = Stroke(2.dp.toPx()))
        }
    }
}

// ---------------- Wheels ----------------

@Composable
private fun WheelsSection(state: EditorUiState, vm: EditorViewModel, vertical: Boolean) {
    val grade = state.effectiveParams.grade
    val range = state.wheelRange
    val wheel = grade.wheel(range)
    ChipRow(vertical, TonalRange.entries.toList(), { it.name }) { r, m ->
        FilterChip(selected = range == r, onClick = { vm.selectWheelRange(r) }, label = { Text(r.label) }, modifier = m)
    }
    ColorWheel(
        hue = wheel.hue,
        amount = wheel.amount,
        onChange = { h, a -> vm.updateGrade { it.withWheel(range, Wheel(h, a)) } },
        onFinish = vm::commitLive,
        modifier = Modifier.widthIn(max = 200.dp).fillMaxWidth(),
    )
    Text(
        "Hue ${wheel.hue.roundToInt()}° · Amount ${wheel.amount.roundToInt()}",
        style = MaterialTheme.typography.labelSmall,
        color = PP.TextDim,
    )
    if (wheel.amount != 0f) {
        TextButton(onClick = { vm.applyNow { it.copy(grade = it.grade.withWheel(range, Wheel())) } }) { Text("Reset ${range.label.lowercase()}") }
    }
}

@Composable
private fun ColorWheel(
    hue: Float,
    amount: Float,
    onChange: (Float, Float) -> Unit,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val change by rememberUpdatedState(onChange)
    val finish by rememberUpdatedState(onFinish)
    val sweep = List(13) { Color.hsv((it * 30f) % 360f, 1f, 1f) }

    fun report(o: Offset, w: Float, h: Float) {
        val dx = o.x - w / 2f
        val dy = o.y - h / 2f
        val deg = (atan2(dy, dx) * 180f / PI.toFloat() + 360f) % 360f
        val amt = min(hypot(dx, dy) / (min(w, h) / 2f), 1f) * 100f
        change(deg.roundToInt().toFloat(), amt.roundToInt().toFloat())
    }

    Canvas(
        modifier
            .aspectRatio(1f)
            .pointerInput(Unit) {
                detectTapGestures(onTap = { o ->
                    report(o, size.width.toFloat(), size.height.toFloat())
                    finish()
                })
            }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { o -> report(o, size.width.toFloat(), size.height.toFloat()) },
                    onDrag = { c, _ ->
                        c.consume()
                        report(c.position, size.width.toFloat(), size.height.toFloat())
                    },
                    onDragEnd = { finish() },
                    onDragCancel = { finish() },
                )
            },
    ) {
        val r = size.minDimension / 2f
        val c = center
        drawCircle(Brush.sweepGradient(sweep, center = c), radius = r, center = c)
        drawCircle(Brush.radialGradient(listOf(Color(0xFF808080), Color.Transparent), center = c, radius = r), radius = r, center = c)
        val rad = hue * PI.toFloat() / 180f
        val d = r * amount / 100f
        val t = Offset(c.x + cos(rad) * d, c.y + sin(rad) * d)
        drawCircle(Color.White, 11.dp.toPx(), t, style = Stroke(3.dp.toPx()))
        drawCircle(Color.hsv(hue, 1f, 1f), 8.dp.toPx(), t)
    }
}

// ---------------- Balance ----------------

@Composable
private fun BalanceSection(state: EditorUiState, vm: EditorViewModel, vertical: Boolean) {
    val grade = state.effectiveParams.grade
    val range = state.wheelRange
    val bal = grade.balance(range)
    ChipRow(vertical, TonalRange.entries.toList(), { it.name }) { r, m ->
        FilterChip(selected = range == r, onClick = { vm.selectWheelRange(r) }, label = { Text(r.label) }, modifier = m)
    }
    fun set(t: (RangeBalance) -> RangeBalance) = vm.updateGrade { it.withBalance(range, t(it.balance(range))) }
    fun now(t: (RangeBalance) -> RangeBalance) = vm.applyNow { it.copy(grade = it.grade.withBalance(range, t(it.grade.balance(range)))) }
    LabeledSlider("Cyan ↔ Red", bal.cyanRed, { v -> set { it.copy(cyanRed = v) } }, vm::commitLive, { now { it.copy(cyanRed = 0f) } })
    LabeledSlider("Magenta ↔ Green", bal.magentaGreen, { v -> set { it.copy(magentaGreen = v) } }, vm::commitLive, { now { it.copy(magentaGreen = 0f) } })
    LabeledSlider("Yellow ↔ Blue", bal.yellowBlue, { v -> set { it.copy(yellowBlue = v) } }, vm::commitLive, { now { it.copy(yellowBlue = 0f) } })
}

// ---------------- LUT ----------------

@Composable
private fun LutSection(state: EditorUiState, vm: EditorViewModel, vertical: Boolean, onImportLut: () -> Unit) {
    val grade = state.effectiveParams.grade
    OutlinedButton(onClick = onImportLut, modifier = if (vertical) Modifier.fillMaxWidth() else Modifier) { Text("Import .cube") }
    val options = listOf<com.fatih.photoeditor.ui.LutEntry?>(null) + state.luts
    ChipRow(vertical, options, { it?.id ?: "none" }) { e, m ->
        FilterChip(
            selected = grade.lutId == e?.id,
            onClick = { vm.applyNow { p -> p.copy(grade = p.grade.copy(lutId = e?.id, lutIntensity = 100f)) } },
            label = { Text(e?.name ?: "None") },
            modifier = m,
        )
    }
    if (grade.lutId != null) {
        LabeledSlider(
            label = "Intensity",
            value = grade.lutIntensity,
            onChange = { v -> vm.updateGrade { it.copy(lutIntensity = v) } },
            onFinish = vm::commitLive,
            onReset = { vm.applyNow { it.copy(grade = it.grade.copy(lutIntensity = 100f)) } },
            range = 0f..100f,
            resetValue = 100f,
        )
    }
}
