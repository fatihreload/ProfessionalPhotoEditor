package com.fatih.photoeditor.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.PointF
import android.media.FaceDetector
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.fatih.photoeditor.data.GalleryAccess
import com.fatih.photoeditor.data.GalleryPhoto
import com.fatih.photoeditor.data.GalleryRepository
import com.fatih.photoeditor.domain.AdjustParam
import com.fatih.photoeditor.domain.Adjustments
import com.fatih.photoeditor.domain.AspectOption
import com.fatih.photoeditor.domain.ColorGrade
import com.fatih.photoeditor.domain.CropMath
import com.fatih.photoeditor.domain.CropRect
import com.fatih.photoeditor.domain.CurveChannel
import com.fatih.photoeditor.domain.EditParams
import com.fatih.photoeditor.domain.EffectParam
import com.fatih.photoeditor.domain.HistoryState
import com.fatih.photoeditor.domain.HslBand
import com.fatih.photoeditor.domain.HslMode
import com.fatih.photoeditor.domain.Orientation
import com.fatih.photoeditor.domain.Retouch
import com.fatih.photoeditor.domain.RetouchOp
import com.fatih.photoeditor.domain.RetouchPoint
import com.fatih.photoeditor.domain.RetouchTool
import com.fatih.photoeditor.domain.TonalRange
import com.fatih.photoeditor.engine.AdjustmentEngine
import com.fatih.photoeditor.engine.BuiltInLuts
import com.fatih.photoeditor.engine.CubeParser
import com.fatih.photoeditor.engine.Filters
import com.fatih.photoeditor.engine.ImageLoader
import com.fatih.photoeditor.engine.ImageProcessor
import com.fatih.photoeditor.engine.Lut3D
import com.fatih.photoeditor.engine.RetouchEngine
import com.fatih.photoeditor.export.ExportEngine
import com.fatih.photoeditor.export.ExportFormat
import com.fatih.photoeditor.export.ExportState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

enum class Screen { HOME, GALLERY, EDITOR }

enum class EditorTab { EDIT, ADJUST, COLOR, FILTERS, EFFECTS, RETOUCH }

enum class ColorSection(val label: String) {
    HSL("HSL"), CURVES("Curves"), WHEELS("Wheels"), BALANCE("Balance"), LUT("LUT")
}

data class LutEntry(val id: String, val name: String)

private data class RenderRequest(val base: Bitmap?, val params: EditParams, val lut: Lut3D?)

data class EditorUiState(
    val screen: Screen = Screen.HOME,
    val loading: Boolean = false,
    val message: String? = null,
    val hasAccess: Boolean = false,
    val photos: List<GalleryPhoto> = emptyList(),
    val selectedAlbum: String? = null,
    val photoName: String = "",
    val sourceUri: Uri? = null,
    val fullWidth: Int = 0,
    val fullHeight: Int = 0,
    val preview: Bitmap? = null,
    val history: HistoryState<EditParams> = HistoryState(present = EditParams()),
    val savedParams: EditParams? = null,
    val cropMode: Boolean = false,
    val cropDraft: CropRect = CropRect.FULL,
    val cropAspect: AspectOption = AspectOption.FREE,
    val export: ExportState = ExportState.Hidden,
    val confirmExit: Boolean = false,
    val tab: EditorTab = EditorTab.EDIT,
    val selectedParam: AdjustParam = AdjustParam.EXPOSURE,
    val colorSection: ColorSection = ColorSection.HSL,
    val hslBand: HslBand = HslBand.RED,
    val hslMode: HslMode = HslMode.HUE,
    val curveChannel: CurveChannel = CurveChannel.RGB,
    val wheelRange: TonalRange = TonalRange.SHADOWS,
    val selectedEffect: EffectParam = EffectParam.CLARITY,
    val retouchTool: RetouchTool = RetouchTool.SMOOTH,
    val brushPercent: Float = RetouchTool.SMOOTH.defaultPercent,
    val brushStrength: Float = RetouchTool.SMOOTH.defaultStrength,
    val pickingSource: Boolean = false,
    /** Clone/heal source point and the aligned offset, both in source-image space. */
    val cloneSource: RetouchPoint? = null,
    val cloneOffset: RetouchPoint? = null,
    /** Small preview per filter id ("none" = original) for the filter strip. */
    val filterThumbs: Map<String, Bitmap> = emptyMap(),
    val luts: List<LutEntry> = BuiltInLuts.all.map { LutEntry(it.id, it.name) },
    /** Params being changed by a slider/gesture that is still in progress (not yet in history). */
    val liveParams: EditParams? = null,
    /** Adjusted/graded version of [preview] (null = no pixel edits, show [preview]). */
    val adjusted: Bitmap? = null,
) {
    val params: EditParams get() = history.present
    val effectiveParams: EditParams get() = liveParams ?: params
    val effectiveAdjust: Adjustments get() = effectiveParams.adjust
    val hasUnsavedEdits: Boolean get() = params != (savedParams ?: EditParams())
}

class EditorViewModel(application: Application) : AndroidViewModel(application) {

    private val app: Application get() = getApplication()
    private val _state = MutableStateFlow(EditorUiState())
    val state: StateFlow<EditorUiState> = _state.asStateFlow()

    /** Down-sampled, EXIF-corrected preview source. The original file is never modified. */
    private var source: Bitmap? = null

    /** [source] with all retouch strokes applied (null = no retouch). Orientation/filters are applied on top. */
    private var retouched: Bitmap? = null
    private var retouchJob: Job? = null

    /** Small copy of the oriented preview used for fast slider feedback. */
    private var proxy: Bitmap? = null
    private val renderRequests = MutableStateFlow(RenderRequest(null, EditParams(), null))
    private val lutLibrary = HashMap<String, Lut3D>()

    init {
        viewModelScope.launch(Dispatchers.Default) {
            renderRequests.collectLatest { render(it) }
        }
    }

    // ---------- rendering ----------
    private suspend fun render(req: RenderRequest) {
        val base = req.base
        if (base == null || !req.params.hasPixelEdits) {
            _state.update { if (it.adjusted == null) it else it.copy(adjusted = null) }
            return
        }
        val job = currentCoroutineContext()[Job]
        val out = try {
            AdjustmentEngine.apply(base, req.params, req.lut, req.params.crop) { job?.isActive == false }
        } catch (e: OutOfMemoryError) {
            null
        }
        if (out != null && job?.isActive != false) _state.update { it.copy(adjusted = out) }
    }

    private fun makeProxy(b: Bitmap): Bitmap {
        val m = maxOf(b.width, b.height)
        if (m <= PROXY_MAX_SIDE) return b
        val k = PROXY_MAX_SIDE.toFloat() / m
        return Bitmap.createScaledBitmap(
            b, (b.width * k).roundToInt().coerceAtLeast(1), (b.height * k).roundToInt().coerceAtLeast(1), true,
        )
    }

    private fun lutFor(id: String?): Lut3D? {
        if (id == null) return null
        lutLibrary[id]?.let { return it }
        val created = BuiltInLuts.create(id) ?: return null
        lutLibrary[id] = created
        return created
    }

    private fun requestRender(full: Boolean) {
        val s = _state.value
        val base = if (full) s.preview else (proxy ?: s.preview)
        val p = s.effectiveParams
        renderRequests.value = RenderRequest(base, p, lutFor(p.grade.lutId))
    }

    // ---------- navigation ----------
    fun navigate(screen: Screen) = _state.update { it.copy(screen = screen) }

    fun onBack() {
        val s = _state.value
        when {
            s.export is ExportState.Working -> Unit
            s.export !is ExportState.Hidden -> dismissExport()
            s.screen == Screen.EDITOR && s.cropMode -> cancelCrop()
            s.screen == Screen.EDITOR && s.hasUnsavedEdits -> _state.update { it.copy(confirmExit = true) }
            s.screen == Screen.EDITOR -> closeEditor()
            s.screen == Screen.GALLERY -> navigate(Screen.HOME)
        }
    }

    fun dismissExitConfirm() = _state.update { it.copy(confirmExit = false) }

    fun closeEditor() {
        retouchJob?.cancel()
        retouched = null
        source = null
        proxy = null
        renderRequests.value = RenderRequest(null, EditParams(), null)
        _state.update {
            it.copy(
                screen = Screen.HOME, preview = null, sourceUri = null, cropMode = false,
                confirmExit = false, export = ExportState.Hidden, savedParams = null,
                history = HistoryState(present = EditParams()),
                adjusted = null, liveParams = null, tab = EditorTab.EDIT, filterThumbs = emptyMap(),
                pickingSource = false, cloneSource = null, cloneOffset = null,
            )
        }
    }

    fun showMessage(text: String) = _state.update { it.copy(message = text) }
    fun consumeMessage() = _state.update { it.copy(message = null) }

    // ---------- gallery ----------
    fun refreshGallery() {
        if (!GalleryAccess.hasAccess(app)) {
            _state.update { it.copy(hasAccess = false, photos = emptyList()) }
            return
        }
        viewModelScope.launch {
            val photos = withContext(Dispatchers.IO) { GalleryRepository.loadPhotos(app) }
            _state.update { it.copy(hasAccess = true, photos = photos) }
        }
    }

    fun selectAlbum(album: String?) = _state.update { it.copy(selectedAlbum = album) }

    // ---------- open photo ----------
    fun openPhoto(uri: Uri, name: String? = null) {
        if (_state.value.loading) return
        _state.update { it.copy(loading = true) }
        viewModelScope.launch {
            try {
                val (loaded, displayName) = withContext(Dispatchers.IO) {
                    ImageLoader.load(app, uri, PREVIEW_MAX_SIDE) to (name ?: ImageLoader.displayName(app, uri))
                }
                retouchJob?.cancel()
                retouched = null
                source = loaded.bitmap
                proxy = makeProxy(loaded.bitmap)
                _state.update {
                    it.copy(
                        loading = false, screen = Screen.EDITOR, sourceUri = uri, photoName = displayName,
                        fullWidth = loaded.fullWidth, fullHeight = loaded.fullHeight, preview = loaded.bitmap,
                        history = HistoryState(present = EditParams()), savedParams = null,
                        cropMode = false, cropDraft = CropRect.FULL, cropAspect = AspectOption.FREE,
                        export = ExportState.Hidden, confirmExit = false,
                        adjusted = null, liveParams = null, tab = EditorTab.EDIT,
                        selectedParam = AdjustParam.EXPOSURE,
                        pickingSource = false, cloneSource = null, cloneOffset = null,
                    )
                }
                requestRender(full = true)
                rebuildThumbs()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _state.update { it.copy(loading = false, message = "Unable to open this image. Try a JPEG, PNG or WebP photo.") }
            }
        }
    }

    // ---------- geometry edits ----------
    fun rotate(clockwise: Boolean) = commit(_state.value.params.rotated(clockwise))
    fun flipHorizontal() = commit(_state.value.params.flippedHorizontally())
    fun flipVertical() = commit(_state.value.params.flippedVertically())
    fun reset() = commit(EditParams())

    fun undo() = applyHistory(_state.value.history.undo())
    fun redo() = applyHistory(_state.value.history.redo())

    private fun commit(newParams: EditParams) {
        val s = _state.value
        val h = s.history.push(newParams)
        if (h === s.history) return
        applyHistory(h)
    }

    private fun applyHistory(history: HistoryState<EditParams>) {
        val s = _state.value
        if (history === s.history) return
        try {
            val orientChanged = s.history.present.orientation != history.present.orientation
            val retouchChanged = s.history.present.retouch != history.present.retouch
            val preview = if (!orientChanged) s.preview else (retouched ?: source)?.let { ImageProcessor.orient(it, history.present) }
            if (orientChanged) proxy = preview?.let { makeProxy(it) }
            _state.value = s.copy(
                history = history,
                preview = preview,
                liveParams = null,
                adjusted = if (orientChanged) null else s.adjusted,
            )
            requestRender(full = true)
            if (orientChanged) rebuildThumbs()
            if (retouchChanged) rebuildRetouch()
        } catch (e: OutOfMemoryError) {
            showMessage("Not enough memory to update the preview.")
        }
    }

    // ---------- generic live editing ----------
    /** Live change: previews on a small proxy; history is untouched until [commitLive]. */
    fun updateLive(transform: (EditParams) -> EditParams) {
        val cur = _state.value.effectiveParams
        val next = transform(cur)
        if (next == cur) return
        _state.update { it.copy(liveParams = next) }
        requestRender(full = false)
    }

    fun updateGrade(transform: (ColorGrade) -> ColorGrade) = updateLive { it.copy(grade = transform(it.grade)) }

    fun commitLive() {
        val s = _state.value
        val live = s.liveParams ?: return
        val h = s.history.push(live)
        if (h === s.history) {
            _state.update { it.copy(liveParams = null) }
            requestRender(full = true)
        } else {
            applyHistory(h)
        }
    }

    /** Immediate, single-step change (buttons, resets, LUT choice). */
    fun applyNow(transform: (EditParams) -> EditParams) = commit(transform(_state.value.params))

    // ---------- Stage 2: adjustments ----------
    fun selectTab(tab: EditorTab) = _state.update { it.copy(tab = tab) }
    fun selectParam(param: AdjustParam) = _state.update { it.copy(selectedParam = param) }

    fun setAdjustment(param: AdjustParam, value: Float) {
        val v = value.roundToInt().coerceIn(-100, 100).toFloat()
        updateLive { it.copy(adjust = it.adjust.with(param, v)) }
    }

    fun commitAdjustment() = commitLive()

    fun resetParam(param: AdjustParam) = applyNow { it.copy(adjust = it.adjust.with(param, 0f)) }

    // ---------- Stage 3: color grading ----------
    fun selectColorSection(s: ColorSection) = _state.update { it.copy(colorSection = s) }
    fun selectHslBand(b: HslBand) = _state.update { it.copy(hslBand = b) }
    fun selectHslMode(m: HslMode) = _state.update { it.copy(hslMode = m) }
    fun selectCurveChannel(c: CurveChannel) = _state.update { it.copy(curveChannel = c) }
    fun selectWheelRange(r: TonalRange) = _state.update { it.copy(wheelRange = r) }

    fun importLut(uri: Uri) {
        viewModelScope.launch {
            try {
                val (name, lut) = withContext(Dispatchers.IO) {
                    val bytes = app.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: throw IOException("Cannot open file")
                    if (bytes.size > MAX_LUT_BYTES) throw IOException("LUT file is too large")
                    ImageLoader.displayName(app, uri).removeSuffix(".cube") to CubeParser.parse(String(bytes))
                }
                val id = "import:${_state.value.luts.size}:$name"
                lutLibrary[id] = lut
                _state.update { it.copy(luts = it.luts + LutEntry(id, name)) }
                applyNow { it.copy(grade = it.grade.copy(lutId = id, lutIntensity = 100f)) }
                showMessage("LUT “$name” imported")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                showMessage("Cannot import LUT: ${e.message ?: "invalid file"}")
            }
        }
    }

    // ---------- Stage 4: filters & effects ----------
    private var thumbJob: Job? = null

    fun selectEffect(p: EffectParam) = _state.update { it.copy(selectedEffect = p) }

    fun setEffect(p: EffectParam, value: Float) {
        val v = value.roundToInt().toFloat().coerceIn(p.min, p.max)
        updateLive { it.copy(effects = it.effects.with(p, v)) }
    }

    /** null = no filter. Selecting a filter resets its intensity to 100%. */
    fun selectFilter(id: String?) = applyNow { it.copy(filterId = id, filterIntensity = 100f) }

    private fun rebuildThumbs() {
        val base = _state.value.preview ?: return
        thumbJob?.cancel()
        thumbJob = viewModelScope.launch(Dispatchers.Default) {
            try {
                val k = THUMB_MAX_SIDE.toFloat() / maxOf(base.width, base.height)
                val small = Bitmap.createScaledBitmap(
                    base, (base.width * k).roundToInt().coerceAtLeast(1), (base.height * k).roundToInt().coerceAtLeast(1), true,
                )
                val map = LinkedHashMap<String, Bitmap>()
                map["none"] = small
                for (f in Filters.all) {
                    ensureActive()
                    AdjustmentEngine.apply(small, EditParams(filterId = f.id), null)?.let { map[f.id] = it }
                }
                _state.update { it.copy(filterThumbs = map) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                // thumbnails are cosmetic; ignore failures
            }
        }
    }

    // ---------- Stage 5: retouch ----------
    fun selectRetouchTool(t: RetouchTool) = _state.update {
        it.copy(retouchTool = t, brushPercent = t.defaultPercent, brushStrength = t.defaultStrength, pickingSource = false)
    }

    fun setBrushPercent(v: Float) = _state.update { it.copy(brushPercent = v.coerceIn(0.5f, 15f)) }
    fun setBrushStrength(v: Float) = _state.update { it.copy(brushStrength = v.coerceIn(0f, 100f)) }
    fun togglePickSource() = _state.update { it.copy(pickingSource = !it.pickingSource) }

    /** [x],[y]: normalized position in the displayed (oriented) image. */
    fun pickSource(x: Float, y: Float) {
        val (sx, sy) = _state.value.params.orientation.toSource(x.coerceIn(0f, 1f), y.coerceIn(0f, 1f))
        _state.update { it.copy(cloneSource = RetouchPoint(sx, sy), cloneOffset = null, pickingSource = false) }
    }

    /** [points]: normalized positions in the displayed (oriented) image. */
    fun commitStroke(points: List<Pair<Float, Float>>) {
        val s = _state.value
        if (points.isEmpty() || s.preview == null) return
        val tool = s.retouchTool
        val o = s.params.orientation
        var src = points.map {
            val (x, y) = o.toSource(it.first.coerceIn(0f, 1f), it.second.coerceIn(0f, 1f))
            RetouchPoint(x, y)
        }
        if (src.size > MAX_STROKE_POINTS) {
            val step = src.size.toFloat() / MAX_STROKE_POINTS
            src = List(MAX_STROKE_POINTS) { src[(it * step).toInt()] } + src.last()
        }
        var offset = s.cloneOffset
        if (tool.needsSource) {
            val cs = s.cloneSource
            if (cs == null) {
                showMessage("Tap “Set source”, then tap the area you want to copy from.")
                return
            }
            if (offset == null) {
                offset = RetouchPoint(cs.x - src.first().x, cs.y - src.first().y)
                _state.update { it.copy(cloneOffset = offset) }
            }
        }
        val op = RetouchOp(
            tool = tool,
            points = src,
            radius = s.brushPercent / 100f,
            strength = s.brushStrength,
            offsetX = offset?.x ?: 0f,
            offsetY = offset?.y ?: 0f,
        )
        applyNow { it.copy(retouch = Retouch(it.retouch.ops + op)) }
    }

    fun clearRetouch() = applyNow { it.copy(retouch = Retouch()) }

    /** Rebuilds [retouched] from the stroke list in the background, then refreshes preview and renders. */
    private fun rebuildRetouch() {
        val src = source ?: return
        retouchJob?.cancel()
        val ops = _state.value.params.retouch.ops
        retouchJob = viewModelScope.launch {
            try {
                val out = withContext(Dispatchers.Default) {
                    val job = currentCoroutineContext()[Job]
                    if (ops.isEmpty()) src else RetouchEngine.apply(src, ops) { job?.isActive == false }
                }
                ensureActive()
                if (out == null) return@launch
                retouched = if (out === src) null else out
                val st = _state.value
                val preview = ImageProcessor.orient(out, st.params)
                proxy = makeProxy(preview)
                _state.update { it.copy(preview = preview, adjusted = null) }
                requestRender(full = true)
                rebuildThumbs()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                showMessage("Retouch failed: ${e.message ?: "not enough memory"}")
            }
        }
    }

    /** Detects upright faces on the displayed image and adds skin smoothing + eye enhancement strokes. */
    fun autoFace() {
        val s = _state.value
        val bmp = s.preview ?: return
        val o = s.params.orientation
        viewModelScope.launch {
            val ops = try {
                withContext(Dispatchers.Default) { detectFaceOps(bmp, o) }
            } catch (e: Throwable) {
                emptyList()
            }
            if (ops.isEmpty()) {
                showMessage("No upright face found. Paint over the area manually.")
            } else {
                applyNow { it.copy(retouch = Retouch(it.retouch.ops + ops)) }
                showMessage("Face retouch applied")
            }
        }
    }

    private fun detectFaceOps(bmp: Bitmap, o: Orientation): List<RetouchOp> {
        val k = minOf(1f, 640f / max(bmp.width, bmp.height))
        var w = (bmp.width * k).roundToInt().coerceAtLeast(2)
        if (w % 2 == 1) w -= 1
        val h = (bmp.height * k).roundToInt().coerceAtLeast(2)
        val small = Bitmap.createScaledBitmap(bmp, w, h, true)
        val rgb = small.copy(Bitmap.Config.RGB_565, false) ?: return emptyList()
        val faces = arrayOfNulls<FaceDetector.Face>(4)
        val count = FaceDetector(w, h, faces.size).findFaces(rgb, faces)
        val side = max(w, h).toFloat()
        val ops = ArrayList<RetouchOp>()

        fun pt(px: Float, py: Float): RetouchPoint {
            val (x, y) = o.toSource((px / w).coerceIn(0f, 1f), (py / h).coerceIn(0f, 1f))
            return RetouchPoint(x, y)
        }

        for (i in 0 until count) {
            val f = faces[i] ?: continue
            if (f.confidence() < 0.4f) continue
            val mid = PointF()
            f.getMidPoint(mid)
            val d = f.eyesDistance()
            if (d < 6f) continue
            val cx = mid.x
            val cy = mid.y + 0.55f * d
            val hw = 1.35f * d
            val hh = 1.8f * d
            val pts = ArrayList<RetouchPoint>()
            var row = 0
            var yy = cy - hh
            while (yy <= cy + hh) {
                val t = (yy - cy) / hh
                val half = hw * sqrt(max(0f, 1f - t * t))
                if (half > 0.3f * d) {
                    val a = pt(cx - half, yy)
                    val b = pt(cx + half, yy)
                    if (row % 2 == 0) { pts.add(a); pts.add(b) } else { pts.add(b); pts.add(a) }
                    row++
                }
                yy += 0.55f * d
            }
            if (pts.isNotEmpty()) {
                ops.add(RetouchOp(RetouchTool.SMOOTH, pts, radius = 0.6f * d / side, strength = 55f))
            }
            for (sign in floatArrayOf(-1f, 1f)) {
                ops.add(RetouchOp(RetouchTool.EYES, listOf(pt(mid.x + sign * d / 2f, mid.y)), radius = 0.28f * d / side, strength = 50f))
            }
        }
        return ops
    }

    // ---------- crop ----------
    fun startCrop() = _state.update {
        it.copy(cropMode = true, cropDraft = it.params.crop, cropAspect = AspectOption.FREE)
    }

    fun cancelCrop() = _state.update { it.copy(cropMode = false) }

    fun setCropDraft(rect: CropRect) = _state.update { it.copy(cropDraft = rect) }

    fun selectAspect(option: AspectOption) {
        val s = _state.value
        val p = s.preview ?: return
        val ratio = option.resolve(p.width, p.height)
        val draft = if (ratio == null) s.cropDraft else CropMath.fitAspect(ratio, p.width, p.height)
        _state.update { it.copy(cropAspect = option, cropDraft = draft) }
    }

    fun applyCrop() {
        val s = _state.value
        val crop = if (s.cropDraft.isFull) CropRect.FULL else s.cropDraft
        _state.update { it.copy(cropMode = false) }
        commit(s.params.copy(crop = crop))
    }

    // ---------- export ----------
    fun openExport() = _state.update { it.copy(export = ExportState.Idle) }

    fun dismissExport() = _state.update {
        if (it.export is ExportState.Working) it else it.copy(export = ExportState.Hidden)
    }

    fun startExport(format: ExportFormat, quality: Int) {
        val s = _state.value
        val uri = s.sourceUri ?: return
        if (s.export is ExportState.Working) return
        val params = s.params
        val lut = lutFor(params.grade.lutId)
        _state.update { it.copy(export = ExportState.Working(0f)) }
        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    ExportEngine.export(app, uri, params, lut, format, quality) { p ->
                        _state.update { st ->
                            if (st.export is ExportState.Working) st.copy(export = ExportState.Working(p)) else st
                        }
                    }
                }
                _state.update { it.copy(export = ExportState.Success(result), savedParams = params) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: OutOfMemoryError) {
                _state.update { it.copy(export = ExportState.Failed("Not enough memory to export this resolution.")) }
            } catch (e: Exception) {
                _state.update { it.copy(export = ExportState.Failed(e.message ?: "Export failed.")) }
            }
        }
    }

    companion object {
        private const val PREVIEW_MAX_SIDE = 2048
        private const val PROXY_MAX_SIDE = 1024
        private const val THUMB_MAX_SIDE = 144
        private const val MAX_LUT_BYTES = 40 * 1024 * 1024
        private const val MAX_STROKE_POINTS = 400
    }
}
