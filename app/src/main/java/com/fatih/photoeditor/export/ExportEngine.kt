package com.fatih.photoeditor.export

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.fatih.photoeditor.domain.CropRect
import com.fatih.photoeditor.domain.EditParams
import com.fatih.photoeditor.engine.AdjustmentEngine
import com.fatih.photoeditor.engine.ImageLoader
import com.fatih.photoeditor.engine.ImageProcessor
import com.fatih.photoeditor.engine.RetouchEngine
import com.fatih.photoeditor.engine.Lut3D
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class ExportFormat(
    val label: String,
    val mime: String,
    val extension: String,
    val compressFormat: Bitmap.CompressFormat,
) {
    JPEG("JPEG", "image/jpeg", "jpg", Bitmap.CompressFormat.JPEG),
    PNG("PNG", "image/png", "png", Bitmap.CompressFormat.PNG),
}

data class ExportResult(val uri: Uri, val width: Int, val height: Int, val path: String)

sealed interface ExportState {
    data object Hidden : ExportState
    data object Idle : ExportState
    data class Working(val progress: Float) : ExportState
    data class Success(val result: ExportResult) : ExportState
    data class Failed(val message: String) : ExportState
}

object ExportEngine {
    private const val FOLDER = "ProfessionalPhotoEditor"

    /** Blocking; call from a background dispatcher. The original file is only read, never written. */
    fun export(
        context: Context,
        sourceUri: Uri,
        params: EditParams,
        lut: Lut3D?,
        format: ExportFormat,
        quality: Int,
        onProgress: (Float) -> Unit,
    ): ExportResult {
        onProgress(0.05f)
        val loaded = ImageLoader.load(context, sourceUri, maxSide = null)
        onProgress(0.35f)
        var base = loaded.bitmap
        if (!params.retouch.isNeutral) {
            if (!base.isMutable) {
                val copy = base.copy(Bitmap.Config.ARGB_8888, true) ?: throw IOException("Not enough memory to retouch")
                base.recycle()
                base = copy
            }
            RetouchEngine.applyInPlace(base, params.retouch.ops)
        }
        onProgress(0.25f)
        var bitmap = ImageProcessor.render(base, params)
        if (bitmap !== base) base.recycle()
        onProgress(0.45f)
        try {
            if (params.hasPixelEdits) {
                val adjusted = AdjustmentEngine.apply(bitmap, params, lut, CropRect.FULL)
                    ?: throw IOException("Adjustment cancelled")
                if (adjusted !== bitmap) {
                    bitmap.recycle()
                    bitmap = adjusted
                }
            }
            onProgress(0.6f)
            onProgress(0.65f)
            if (format == ExportFormat.JPEG && bitmap.hasAlpha()) {
                val flat = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
                Canvas(flat).apply {
                    drawColor(Color.WHITE)
                    drawBitmap(bitmap, 0f, 0f, null)
                }
                bitmap.recycle()
                bitmap = flat
            }
            val width = bitmap.width
            val height = bitmap.height
            onProgress(0.7f)
            val saved = save(context, bitmap, format, quality.coerceIn(1, 100))
            onProgress(1f)
            return ExportResult(saved.first, width, height, saved.second)
        } finally {
            bitmap.recycle()
        }
    }

    @Suppress("DEPRECATION")
    private fun save(context: Context, bitmap: Bitmap, format: ExportFormat, quality: Int): Pair<Uri, String> {
        val resolver = context.contentResolver
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val name = "PPE_$stamp.${format.extension}"
        val collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, format.mime)
        }
        if (Build.VERSION.SDK_INT >= 29) {
            values.put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/$FOLDER")
            values.put(MediaStore.Images.Media.IS_PENDING, 1)
        } else {
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), FOLDER)
            if (!dir.exists() && !dir.mkdirs()) throw IOException("Cannot create output folder")
            values.put(MediaStore.Images.Media.DATA, File(dir, name).absolutePath)
        }
        val uri = resolver.insert(collection, values) ?: throw IOException("Cannot create gallery entry")
        try {
            val out = resolver.openOutputStream(uri) ?: throw IOException("Cannot open output stream")
            out.use {
                if (!bitmap.compress(format.compressFormat, quality, it)) throw IOException("Encoding failed")
            }
            if (Build.VERSION.SDK_INT >= 29) {
                val done = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                resolver.update(uri, done, null, null)
            }
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
        return uri to "Pictures/$FOLDER/$name"
    }
}
