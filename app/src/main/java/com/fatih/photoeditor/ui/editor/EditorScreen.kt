package com.fatih.photoeditor.ui.editor

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.RotateLeft
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.foundation.clickable
import androidx.compose.material3.Slider
import androidx.compose.ui.text.style.TextAlign
import com.fatih.photoeditor.domain.AdjustParam
import com.fatih.photoeditor.ui.EditorTab
import kotlin.math.roundToInt
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.fatih.photoeditor.domain.AspectOption
import com.fatih.photoeditor.export.ExportFormat
import com.fatih.photoeditor.export.ExportState
import com.fatih.photoeditor.ui.EditorUiState
import com.fatih.photoeditor.ui.EditorViewModel
import com.fatih.photoeditor.ui.components.ToolButton
import com.fatih.photoeditor.ui.components.isLandscape
import com.fatih.photoeditor.ui.theme.PP

@Composable
fun EditorScreen(state: EditorUiState, vm: EditorViewModel) {
    val landscape = isLandscape()
    val context = LocalContext.current

    var pendingExport by remember { mutableStateOf<Pair<ExportFormat, Int>?>(null) }
    val writePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val pending = pendingExport
        pendingExport = null
        if (granted && pending != null) vm.startExport(pending.first, pending.second)
        else vm.showMessage("Storage permission is required to save on this Android version.")
    }
    fun requestExport(format: ExportFormat, quality: Int) {
        val needsPermission = Build.VERSION.SDK_INT <= 28 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
        if (needsPermission) {
            pendingExport = format to quality
            writePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        } else {
            vm.startExport(format, quality)
        }
    }

    val lutPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importLut(uri)
    }
    val onImportLut = { lutPicker.launch(arrayOf("*/*")) }

    val outSize = remember(state.params, state.cropMode, state.cropDraft, state.fullWidth, state.fullHeight) {
        if (state.fullWidth <= 0 || state.fullHeight <= 0) {
            0 to 0
        } else {
            val (w, h) = state.params.orientedSize(state.fullWidth, state.fullHeight)
            val r = (if (state.cropMode) state.cropDraft else state.params.crop).toPixelRect(w, h)
            r.width to r.height
        }
    }

    Column(Modifier.fillMaxSize()) {
        TopBar(state, vm)
        if (landscape) {
            Row(Modifier.weight(1f).fillMaxWidth()) {
                Preview(state, vm, outSize, Modifier.weight(1f).fillMaxHeight())
                Surface(
                    color = PP.Panel,
                    shape = RoundedCornerShape(topStart = 22.dp, bottomStart = 22.dp),
                    modifier = Modifier
                        .width(panelWidth(state))
                        .fillMaxHeight(),
                ) {
                    Column(Modifier.verticalScroll(rememberScrollState()).padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        ToolPanel(state, vm, vertical = true, onImportLut = onImportLut)
                    }
                }
            }
        } else {
            Column(Modifier.weight(1f).fillMaxWidth()) {
                Preview(state, vm, outSize, Modifier.weight(1f).fillMaxWidth())
                Surface(
                    color = PP.Panel,
                    shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        ToolPanel(state, vm, vertical = false, onImportLut = onImportLut)
                    }
                }
            }
        }
    }

    if (state.export !is ExportState.Hidden) {
        ExportDialog(
            state = state.export,
            outputWidth = outSize.first,
            outputHeight = outSize.second,
            onExport = { f, q -> requestExport(f, q) },
            onDismiss = vm::dismissExport,
        )
    }

    if (state.confirmExit) {
        AlertDialog(
            onDismissRequest = vm::dismissExitConfirm,
            containerColor = PP.Panel,
            title = { Text("Discard edits?") },
            text = { Text("Your changes have not been exported. The original photo stays untouched either way.") },
            confirmButton = { Button(onClick = vm::closeEditor) { Text("Discard") } },
            dismissButton = { TextButton(onClick = vm::dismissExitConfirm) { Text("Keep editing") } },
        )
    }
}

@Composable
private fun TopBar(state: EditorUiState, vm: EditorViewModel) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = vm::onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
        Text(
            state.photoName,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = vm::undo, enabled = !state.cropMode && state.history.canUndo) {
            Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo")
        }
        IconButton(onClick = vm::redo, enabled = !state.cropMode && state.history.canRedo) {
            Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "Redo")
        }
        IconButton(onClick = vm::reset, enabled = !state.cropMode && !state.params.isDefault) {
            Icon(Icons.Default.RestartAlt, contentDescription = "Reset")
        }
        Button(
            onClick = vm::openExport,
            enabled = !state.cropMode,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            modifier = Modifier.padding(start = 4.dp, end = 8.dp),
        ) { Text("Export") }
    }
}

@Composable
private fun Preview(state: EditorUiState, vm: EditorViewModel, outSize: Pair<Int, Int>, modifier: Modifier) {
    Box(
        modifier
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(PP.Canvas),
    ) {
        val bitmap = state.preview
        if (bitmap != null) {
            if (state.tab == EditorTab.RETOUCH && !state.cropMode) {
                val o = state.params.orientation
                RetouchCanvas(
                    bitmap = state.adjusted ?: bitmap,
                    brushNorm = state.brushPercent / 100f,
                    pickingSource = state.pickingSource,
                    sourceMarker = state.cloneSource?.let { c ->
                        val (x, y) = o.toOriented(c.x, c.y)
                        Offset(x, y)
                    },
                    resetKey = o,
                    onStroke = { pts -> vm.commitStroke(pts.map { it.x to it.y }) },
                    onPickSource = { vm.pickSource(it.x, it.y) },
                    modifier = Modifier.fillMaxSize(),
                )
            } else PhotoCanvas(
                bitmap = state.adjusted ?: bitmap,
                resetKey = state.params.orientation,
                crop = state.params.crop,
                cropMode = state.cropMode,
                cropDraft = state.cropDraft,
                aspect = state.cropAspect.resolve(bitmap.width, bitmap.height),
                onCropDraftChange = vm::setCropDraft,
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (outSize.first > 0) {
            Surface(
                color = PP.Charcoal.copy(alpha = 0.7f),
                shape = RoundedCornerShape(50),
                modifier = Modifier.align(Alignment.TopCenter).padding(10.dp),
            ) {
                Text(
                    "${outSize.first} × ${outSize.second}",
                    style = MaterialTheme.typography.labelSmall,
                    color = PP.Text,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                )
            }
        }
    }
}

@Composable
private fun ToolPanel(state: EditorUiState, vm: EditorViewModel, vertical: Boolean, onImportLut: () -> Unit) {
    if (state.cropMode) {
        if (vertical) {
            AspectOption.entries.forEach { opt ->
                FilterChip(
                    selected = state.cropAspect == opt,
                    onClick = { vm.selectAspect(opt) },
                    label = { Text(opt.label) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            OutlinedButton(onClick = vm::cancelCrop, modifier = Modifier.fillMaxWidth()) { Text("Cancel") }
            Button(onClick = vm::applyCrop, modifier = Modifier.fillMaxWidth()) { Text("Apply") }
        } else {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(AspectOption.entries.toList(), key = { it.name }) { opt ->
                    FilterChip(
                        selected = state.cropAspect == opt,
                        onClick = { vm.selectAspect(opt) },
                        label = { Text(opt.label) },
                    )
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = vm::cancelCrop, modifier = Modifier.weight(1f)) { Text("Cancel") }
                Button(onClick = vm::applyCrop, modifier = Modifier.weight(1f)) { Text("Apply") }
            }
        }
    } else {
        TabSwitch(state.tab, vm::selectTab, vertical)
        when (state.tab) {
            EditorTab.EDIT -> TransformTools(vm, vertical)
            EditorTab.ADJUST -> AdjustPanel(state, vm, vertical)
            EditorTab.COLOR -> ColorPanel(state, vm, vertical, onImportLut)
            EditorTab.FILTERS -> FiltersPanel(state, vm, vertical)
            EditorTab.EFFECTS -> EffectsPanel(state, vm, vertical)
            EditorTab.RETOUCH -> RetouchPanel(state, vm, vertical)
        }
    }
}

private fun panelWidth(state: EditorUiState) = when {
    state.cropMode -> 132.dp
    state.tab == EditorTab.ADJUST -> 200.dp
    state.tab == EditorTab.COLOR -> 270.dp
    state.tab == EditorTab.RETOUCH -> 230.dp
    state.tab == EditorTab.FILTERS || state.tab == EditorTab.EFFECTS -> 200.dp
    else -> 132.dp
}

@Composable
private fun TabSwitch(tab: EditorTab, onSelect: (EditorTab) -> Unit, vertical: Boolean) {
    val tabs = listOf(
        EditorTab.EDIT to "Edit",
        EditorTab.ADJUST to "Adjust",
        EditorTab.COLOR to "Color",
        EditorTab.FILTERS to "Filters",
        EditorTab.EFFECTS to "Effects",
        EditorTab.RETOUCH to "Retouch",
    )

    @Composable
    fun chip(t: EditorTab, label: String, m: Modifier) = FilterChip(
        selected = tab == t,
        onClick = { onSelect(t) },
        label = { Text(label, Modifier.fillMaxWidth(), textAlign = TextAlign.Center) },
        modifier = m,
    )
    if (vertical) {
        tabs.forEach { chip(it.first, it.second, Modifier.fillMaxWidth()) }
    } else {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(tabs, key = { it.first.name }) { chip(it.first, it.second, Modifier) }
        }
    }
}

@Composable
private fun TransformTools(vm: EditorViewModel, vertical: Boolean) {
    val buttons: @Composable (Modifier) -> Unit = { m ->
        ToolButton(Icons.Default.Crop, "Crop", vm::startCrop, m)
        ToolButton(Icons.Default.RotateLeft, "Rotate L", { vm.rotate(false) }, m)
        ToolButton(Icons.Default.RotateRight, "Rotate R", { vm.rotate(true) }, m)
        ToolButton(Icons.Default.Flip, "Flip H", vm::flipHorizontal, m)
        ToolButton(Icons.Default.Flip, "Flip V", vm::flipVertical, m, iconRotation = 90f)
    }
    if (vertical) {
        buttons(Modifier.fillMaxWidth())
    } else {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            buttons(Modifier.weight(1f))
        }
    }
}

@Composable
private fun AdjustPanel(state: EditorUiState, vm: EditorViewModel, vertical: Boolean) {
    val adj = state.effectiveAdjust
    val param = state.selectedParam
    val value = adj[param]

    @Composable
    fun chip(p: AdjustParam) = FilterChip(
        selected = p == param,
        onClick = { vm.selectParam(p) },
        label = { Text(if (adj[p] != 0f) "${p.label} •" else p.label) },
        modifier = if (vertical) Modifier.fillMaxWidth() else Modifier,
    )

    @Composable
    fun sliderBlock() {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(param.label.uppercase(), style = MaterialTheme.typography.labelMedium, color = PP.TextDim, modifier = Modifier.weight(1f))
                Text(
                    if (value != 0f) "${value.roundToInt()}  ↺" else "0",
                    style = MaterialTheme.typography.titleSmall,
                    color = if (value != 0f) PP.Lime else PP.Text,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(enabled = value != 0f) { vm.resetParam(param) }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
            Slider(
                value = value,
                onValueChange = { vm.setAdjustment(param, it) },
                onValueChangeFinished = vm::commitAdjustment,
                valueRange = -100f..100f,
            )
        }
    }

    if (vertical) {
        sliderBlock()
        AdjustParam.entries.forEach { chip(it) }
    } else {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(AdjustParam.entries.toList(), key = { it.name }) { chip(it) }
        }
        sliderBlock()
    }
}
