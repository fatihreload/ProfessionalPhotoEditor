package com.fatih.photoeditor.ui.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.fatih.photoeditor.export.ExportFormat
import com.fatih.photoeditor.export.ExportState
import com.fatih.photoeditor.ui.theme.PP
import kotlin.math.roundToInt

@Composable
fun ExportDialog(
    state: ExportState,
    outputWidth: Int,
    outputHeight: Int,
    onExport: (ExportFormat, Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var format by remember { mutableStateOf(ExportFormat.JPEG) }
    var quality by remember { mutableFloatStateOf(92f) }
    val working = state is ExportState.Working

    AlertDialog(
        onDismissRequest = { if (!working) onDismiss() },
        containerColor = PP.Panel,
        title = {
            Text(
                when (state) {
                    is ExportState.Success -> "Saved to gallery"
                    is ExportState.Failed -> "Export failed"
                    is ExportState.Working -> "Exporting…"
                    else -> "Export"
                },
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                when (state) {
                    is ExportState.Working -> {
                        LinearProgressIndicator(progress = { state.progress }, modifier = Modifier.fillMaxWidth())
                        Text("${(state.progress * 100).roundToInt()}%", color = PP.TextDim)
                    }
                    is ExportState.Success -> {
                        Text("${state.result.width} × ${state.result.height} px", style = MaterialTheme.typography.titleSmall)
                        Text(state.result.path, color = PP.TextDim, style = MaterialTheme.typography.bodyMedium)
                        Text("Your original photo was not modified.", color = PP.TextDim, style = MaterialTheme.typography.bodyMedium)
                    }
                    is ExportState.Failed -> Text(state.message, color = PP.Error)
                    else -> {
                        Text("FORMAT", style = MaterialTheme.typography.labelMedium, color = PP.TextDim)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ExportFormat.entries.forEach { f ->
                                FilterChip(selected = format == f, onClick = { format = f }, label = { Text(f.label) })
                            }
                        }
                        if (format == ExportFormat.JPEG) {
                            Text("QUALITY  ${quality.roundToInt()}%", style = MaterialTheme.typography.labelMedium, color = PP.TextDim)
                            Slider(value = quality, onValueChange = { quality = it }, valueRange = 50f..100f)
                        } else {
                            Text("PNG is lossless and keeps transparency.", color = PP.TextDim, style = MaterialTheme.typography.bodyMedium)
                        }
                        Text("Original resolution · $outputWidth × $outputHeight px", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = {
            when (state) {
                is ExportState.Working -> {}
                is ExportState.Success -> TextButton(onClick = onDismiss) { Text("Done") }
                is ExportState.Failed -> Button(onClick = { onExport(format, quality.roundToInt()) }) { Text("Try again") }
                else -> Button(onClick = { onExport(format, quality.roundToInt()) }) { Text("Export") }
            }
        },
        dismissButton = {
            if (state is ExportState.Idle || state is ExportState.Failed) {
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}
