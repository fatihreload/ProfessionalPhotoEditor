package com.fatih.photoeditor.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.exifinterface.media.ExifInterface
import java.io.IOException

 data class LoadedImage(val bitmap: Bitmap, val fullWidth: Int, val fullHeight: Int)

object ImageLoader {
    /**
     * Decodes images from MediaStore, the Android Photo Picker and document providers.
     * ImageDecoder (Android 9+) supports device codecs such as JPEG, PNG, WebP, HEIF/HEIC
     * and AVIF when the OS provides a decoder. BitmapFactory remains the Android 8 fallback.
     */
    fun load(context: Context, uri: Uri, maxSide: Int?): LoadedImage {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                return loadWithImageDecoder(context, uri, maxSide)
            } catch (e: OutOfMemoryError) {
                throw e
            } catch (_: Exception) {
                // Some document providers expose streams that ImageDecoder cannot consume;
                // retry through the stream-based decoder below.
            }
        }
        return loadWithBitmapFactory(context, uri, maxSide)
    }

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.P)
    private fun loadWithImageDecoder(context: Context, uri: Uri, maxSide: Int?): LoadedImage {
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        var fullWidth = 0
        var fullHeight = 0
        val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            val w = info.size.width
            val h = info.size.height
            if (w <= 0 || h <= 0) throw IOException("Unsupported or empty image")
            fullWidth = w
            fullHeight = h
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.isMutableRequired = false
            if (maxSide != null) {
                val longest = maxOf(w, h)
                if (longest > maxSide) {
                    val scale = maxSide.toFloat() / longest
                    decoder.setTargetSize((w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1))
                }
            }
        }
        return LoadedImage(bitmap, fullWidth, fullHeight)
    }

    private fun loadWithBitmapFactory(context: Context, uri: Uri, maxSide: Int?): LoadedImage {
        val resolver = context.contentResolver
        val orientation = readOrientation(context, uri)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            ?: throw IOException("Cannot open image")
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException("Unsupported image format")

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
                }
                val raw = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
                    ?: throw IOException("Cannot decode image")
                return LoadedImage(applyExif(raw, orientation), fullW, fullH)
            } catch (e: OutOfMemoryError) {
                if (sample >= 32) throw e
                sample *= 2
            }
        }
    }

    fun displayName(context: Context, uri: Uri): String {
        val name = try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        } catch (_: Exception) { null }
        return name ?: "Photo"
    }

    private fun readOrientation(context: Context, uri: Uri): Int = try {
        context.contentResolver.openInputStream(uri)?.use {
            ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        } ?: ExifInterface.ORIENTATION_NORMAL
    } catch (_: Exception) { ExifInterface.ORIENTATION_NORMAL }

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
