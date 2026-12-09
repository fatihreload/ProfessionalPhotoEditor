package com.fatih.photoeditor.ui

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.fatih.photoeditor.data.GalleryAccess
import com.fatih.photoeditor.data.GalleryPhoto
import com.fatih.photoeditor.data.GalleryRepository
import com.fatih.photoeditor.domain.AspectOption
import com.fatih.photoeditor.domain.CropMath
import com.fatih.photoeditor.domain.CropRect
import com.fatih.photoeditor.domain.EditParams
import com.fatih.photoeditor.domain.HistoryState
import com.fatih.photoeditor.engine.ImageLoader
import com.fatih.photoeditor.engine.ImageProcessor
import com.fatih.photoeditor.export.ExportEngine
import com.fatih.photoeditor.export.ExportFormat
import com.fatih.photoeditor.export.ExportState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Screen { HOME, GALLERY, EDITOR }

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
) {
    val params: EditParams get() = history.present
    val hasUnsavedEdits: Boolean get() = params != (savedParams ?: EditParams())
}

class EditorViewModel(application: Application) : AndroidViewModel(application) {

    private val app: Application get() = getApplication()
    private val _state = MutableStateFlow(EditorUiState())
    val state: StateFlow<EditorUiState> = _state.asStateFlow()

    /** Down-sampled, EXIF-corrected preview source. The original file is never modified. */
    private var source: Bitmap? = null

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
        source = null
        _state.update {
            it.copy(
                screen = Screen.HOME, preview = null, sourceUri = null, cropMode = false,
                confirmExit = false, export = ExportState.Hidden, savedParams = null,
                history = HistoryState(present = EditParams()),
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
                source = loaded.bitmap
                _state.update {
                    it.copy(
                        loading = false, screen = Screen.EDITOR, sourceUri = uri, photoName = displayName,
                        fullWidth = loaded.fullWidth, fullHeight = loaded.fullHeight, preview = loaded.bitmap,
                        history = HistoryState(present = EditParams()), savedParams = null,
                        cropMode = false, cropDraft = CropRect.FULL, cropAspect = AspectOption.FREE,
                        export = ExportState.Hidden, confirmExit = false,
                    )
                }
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
            val preview = if (s.history.present.orientation == history.present.orientation) {
                s.preview
            } else {
                source?.let { ImageProcessor.orient(it, history.present) }
            }
            _state.value = s.copy(history = history, preview = preview)
        } catch (e: OutOfMemoryError) {
            showMessage("Not enough memory to update the preview.")
        }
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
        _state.update { it.copy(export = ExportState.Working(0f)) }
        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    ExportEngine.export(app, uri, params, format, quality) { p ->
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
    }
}
