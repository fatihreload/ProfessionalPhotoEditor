package com.fatih.photoeditor.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fatih.photoeditor.domain.EffectParam
import com.fatih.photoeditor.engine.FilterDef
import com.fatih.photoeditor.engine.Filters
import com.fatih.photoeditor.ui.EditorUiState
import com.fatih.photoeditor.ui.EditorViewModel
import com.fatih.photoeditor.ui.theme.PP

@Composable
fun FiltersPanel(state: EditorUiState, vm: EditorViewModel, vertical: Boolean) {
    val p = state.effectiveParams
    val entries = remember { listOf<FilterDef?>(null) + Filters.all }

    @Composable
    fun thumb(f: FilterDef?) {
        val id = f?.id ?: "none"
        FilterThumb(
            name = f?.name ?: "Original",
            bitmap = state.filterThumbs[id],
            selected = p.filterId == f?.id,
            vertical = vertical,
        ) { vm.selectFilter(f?.id) }
    }

    @Composable
    fun intensity() {
        if (p.filterId != null) {
            LabeledSlider(
                label = "Intensity",
                value = p.filterIntensity,
                onChange = { v -> vm.updateLive { it.copy(filterIntensity = v) } },
                onFinish = vm::commitLive,
                onReset = { vm.applyNow { it.copy(filterIntensity = 100f) } },
                range = 0f..100f,
                resetValue = 100f,
            )
        }
    }

    if (vertical) {
        intensity()
        entries.forEach { thumb(it) }
    } else {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(entries, key = { it?.id ?: "none" }) { thumb(it) }
        }
        intensity()
    }
}

@Composable
private fun FilterThumb(
    name: String,
    bitmap: android.graphics.Bitmap?,
    selected: Boolean,
    vertical: Boolean,
    onClick: () -> Unit,
) {
    val size = if (vertical) 52.dp else 72.dp
    val border = if (selected) Modifier.border(2.dp, PP.Lime, RoundedCornerShape(14.dp)) else Modifier
    val image: @Composable () -> Unit = {
        Box(
            Modifier.size(size).clip(RoundedCornerShape(14.dp)).background(PP.PanelHigh).then(border),
            contentAlignment = Alignment.Center,
        ) {
            if (bitmap != null) {
                val img = remember(bitmap) { bitmap.asImageBitmap() }
                Image(img, contentDescription = name, contentScale = ContentScale.Crop, modifier = Modifier.size(size).clip(RoundedCornerShape(14.dp)))
            }
        }
    }
    val label: @Composable () -> Unit = {
        Text(
            name,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) PP.Lime else PP.Text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
    if (vertical) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            image()
            Box(Modifier.weight(1f)) { label() }
        }
    } else {
        Column(
            Modifier.width(size).clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            image()
            label()
        }
    }
}

@Composable
fun EffectsPanel(state: EditorUiState, vm: EditorViewModel, vertical: Boolean) {
    val eff = state.effectiveParams.effects
    val sel = state.selectedEffect

    @Composable
    fun slider() {
        LabeledSlider(
            label = sel.label,
            value = eff[sel],
            onChange = { v -> vm.setEffect(sel, v) },
            onFinish = vm::commitLive,
            onReset = { vm.applyNow { it.copy(effects = it.effects.with(sel, 0f)) } },
            range = sel.min..sel.max,
        )
    }

    @Composable
    fun chips() {
        ChipRow(vertical, EffectParam.entries.toList(), { it.name }) { p, m ->
            FilterChip(
                selected = sel == p,
                onClick = { vm.selectEffect(p) },
                label = { Text(if (eff[p] != 0f) "${p.label} •" else p.label) },
                modifier = m,
            )
        }
    }

    if (vertical) {
        slider()
        chips()
    } else {
        chips()
        slider()
    }
}
