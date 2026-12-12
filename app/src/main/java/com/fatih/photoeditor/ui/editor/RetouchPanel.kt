package com.fatih.photoeditor.ui.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.fatih.photoeditor.domain.RetouchTool
import com.fatih.photoeditor.ui.EditorUiState
import com.fatih.photoeditor.ui.EditorViewModel
import com.fatih.photoeditor.ui.theme.PP

@Composable
fun RetouchPanel(state: EditorUiState, vm: EditorViewModel, vertical: Boolean) {
    val tool = state.retouchTool
    ChipRow(vertical, RetouchTool.entries.toList(), { it.name }) { t, m ->
        FilterChip(selected = tool == t, onClick = { vm.selectRetouchTool(t) }, label = { Text(t.label) }, modifier = m)
    }
    Text(tool.hint, style = MaterialTheme.typography.labelSmall, color = PP.TextDim)

    if (tool.needsSource) {
        val label = when {
            state.pickingSource -> "Tap the photo to pick the source…"
            state.cloneSource == null -> "Set source"
            else -> "Change source"
        }
        if (state.pickingSource) {
            Button(onClick = vm::togglePickSource, modifier = if (vertical) Modifier.fillMaxWidth() else Modifier) { Text(label) }
        } else {
            OutlinedButton(onClick = vm::togglePickSource, modifier = if (vertical) Modifier.fillMaxWidth() else Modifier) { Text(label) }
        }
    }

    LabeledSlider(
        label = "Brush size",
        value = state.brushPercent,
        onChange = vm::setBrushPercent,
        onFinish = {},
        onReset = { vm.setBrushPercent(tool.defaultPercent) },
        range = 1f..12f,
        resetValue = tool.defaultPercent,
    )
    LabeledSlider(
        label = "Strength",
        value = state.brushStrength,
        onChange = vm::setBrushStrength,
        onFinish = {},
        onReset = { vm.setBrushStrength(tool.defaultStrength) },
        range = 0f..100f,
        resetValue = tool.defaultStrength,
    )

    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = vm::autoFace) { Text("Auto face") }
        val count = state.params.retouch.ops.size
        if (count > 0) TextButton(onClick = vm::clearRetouch) { Text("Clear ($count)") }
    }
}
