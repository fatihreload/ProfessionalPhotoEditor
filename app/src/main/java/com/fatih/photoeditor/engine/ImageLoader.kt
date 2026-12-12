package com.fatih.photoeditor.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.ImageDecoder
import android.os.Build
import android.net.Uri
import android.provider.OpenableColumns
import androidx.exifinterface.media.ExifInterface
import java.io.IOException

data class LoadedImage(val bitmap: Bitmap, val fullWidth: Int, val fullHeight: Int)

object ImageLoader {

    /**
     * Decodes [uri] with EXIF orientation applied. With [maxSide] the image is down-sampled
     * (memory-efficient preview); with null it is decoded at full resolution, falling back to
     * a lower sample size if memory runs out.
     */
    fun load(context: Context, uri: Uri, maxSide: Int?): LoadedImage {
        val resolver = context.contentResolver
        val orientation = readOrientation(context, uri)

        // BitmapFactory is fast for common formats. Some providers/codecs (HEIF/AVIF,
        // cloud-backed documents, etc.) are better handled by ImageDecoder.
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        try {
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        } catch (_: Exception) {
            // Try the platform ImageDecoder below.
        }

        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            return decodeFallback(context, uri, maxSide)
        }

        val swap = orientation in 5..8
        val fullW = if (swap) bounds.outHeight else bounds.outWidth
        val fullH = if (swap) bounds.outWidth else bounds.outHeight

        var sample = 1
        if (maxSide != null) {
            while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxSide) sample *= 2
        }
        while (true) {
            try {
                val opts = BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                    inMutable = true
                }
                val raw = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
                if (raw != null) return LoadedImage(applyExif(raw, orientation), fullW, fullH)
                // A valid header but unsupported decoder is not a terminal failure.
                return decodeFallback(context, uri, maxSide)
            } catch (e: OutOfMemoryError) {
                if (sample >= 32) {
                    if (Build.VERSION.SDK_INT >= 28) return decodeWithImageDecoder(context, uri, maxSide)
                    throw e
                }
                sample *= 2
            } catch (e: Exception) {
                if (Build.VERSION.SDK_INT >= 28) return decodeWithImageDecoder(context, uri, maxSide)
                throw IOException("Cannot decode image", e)
            }
        }
    }

    private fun decodeFallback(context: Context, uri: Uri, maxSide: Int?): LoadedImage {
        if (Build.VERSION.SDK_INT >= 28) return decodeWithImageDecoder(context, uri, maxSide)
        throw IOException("Unsupported image format on this Android version")
    }

    @androidx.annotation.RequiresApi(28)
    private fun decodeWithImageDecoder(context: Context, uri: Uri, maxSide: Int?): LoadedImage {
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        var originalWidth = 0
        var originalHeight = 0
        val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            originalWidth = info.size.width
            originalHeight = info.size.height
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.isMutableRequired = true
            if (maxSide != null) {
                val largest = maxOf(originalWidth, originalHeight)
                if (largest > maxSide) {
                    val scale = maxSide.toFloat() / largest
                    decoder.setTargetSize(
                        (originalWidth * scale).toInt().coerceAtLeast(1),
                        (originalHeight * scale).toInt().coerceAtLeast(1),
                    )
                }
            }
        }
        if (originalWidth <= 0 || originalHeight <= 0) {
            throw IOException("Unsupported image dimensions")
        }
        // ImageDecoder applies the image's encoded orientation itself.
        return LoadedImage(bitmap, originalWidth, originalHeight)
    }

    fun displayName(context: Context, uri: Uri): String {
        val name = try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        } catch (e: Exception) {
            null
        }
        return name ?: "Photo"
    }

    private fun readOrientation(context: Context, uri: Uri): Int = try {
        context.contentResolver.openInputStream(uri)?.use {
            ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        } ?: ExifInterface.ORIENTATION_NORMAL
    } catch (e: Exception) {
        ExifInterface.ORIENTATION_NORMAL
    }

    private fun applyExif(src: Bitmap, orientation: Int): Bitmap {
        val m = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> m.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> m.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> m.setScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { m.setRotate(90f); m.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_90 -> m.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> { m.setRotate(-90f); m.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_270 -> m.setRotate(-90f)
            else -> return src
        }
        val out = Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
        if (out !== src) src.recycle()
        return out
    }
}
