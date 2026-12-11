package com.fatih.photoeditor.data

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore

 data class GalleryPhoto(val uri: Uri, val name: String, val album: String)

object GalleryRepository {
    /** Loads all image types exposed by MediaStore, including HEIC/HEIF/AVIF where supported. */
    fun loadPhotos(context: Context, limit: Int = 1500): List<GalleryPhoto> {
        val collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.BUCKET_DISPLAY_NAME,
        )
        val sort = "${MediaStore.Images.Media.DATE_ADDED} DESC"
        val result = ArrayList<GalleryPhoto>()
        try {
            // Do not hard-code JPEG/PNG/WebP: modern phones also store HEIC, AVIF and other formats.
            context.contentResolver.query(collection, projection, null, null, sort)?.use { c ->
                val idCol = c.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                val nameCol = c.getColumnIndex(MediaStore.Images.Media.DISPLAY_NAME)
                val albumCol = c.getColumnIndex(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
                while (c.moveToNext() && result.size < limit) {
                    val id = c.getLong(idCol)
                    result.add(
                        GalleryPhoto(
                            uri = ContentUris.withAppendedId(collection, id),
                            name = if (nameCol >= 0) c.getString(nameCol) ?: "Photo" else "Photo",
                            album = if (albumCol >= 0) c.getString(albumCol) ?: "Other" else "Other",
                        ),
                    )
                }
            }
        } catch (_: Exception) {
            // Permission/provider failures should not crash the gallery.
        }
        return result
    }
}
