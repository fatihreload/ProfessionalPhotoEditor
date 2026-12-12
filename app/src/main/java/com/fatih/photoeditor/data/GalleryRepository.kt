package com.fatih.photoeditor.data

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore

data class GalleryPhoto(val uri: Uri, val name: String, val album: String)

object GalleryRepository {
    /** Newest-first images from MediaStore, including formats such as HEIF/HEIC and AVIF. */
    fun loadPhotos(context: Context, limit: Int = 1500): List<GalleryPhoto> {
        val collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.BUCKET_DISPLAY_NAME,
        )
        // Include every image MIME type instead of maintaining a short format allow-list.
        // Some media providers leave MIME_TYPE null, so those rows are included as well.
        val selection = "(${MediaStore.Images.Media.MIME_TYPE} LIKE ? OR ${MediaStore.Images.Media.MIME_TYPE} IS NULL)"
        val args = arrayOf("image/%")
        val sort = "${MediaStore.Images.Media.DATE_ADDED} DESC"
        val result = ArrayList<GalleryPhoto>()
        try {
            context.contentResolver.query(collection, projection, selection, args, sort)?.use { c ->
                val idCol = c.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                val nameCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
                val albumCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
                while (c.moveToNext() && result.size < limit) {
                    val id = c.getLong(idCol)
                    result.add(
                        GalleryPhoto(
                            uri = ContentUris.withAppendedId(collection, id),
                            name = c.getString(nameCol) ?: "Photo",
                            album = c.getString(albumCol) ?: "Other",
                        ),
                    )
                }
            }
        } catch (e: Exception) {
            // SecurityException or provider failure: show an empty gallery instead of crashing.
        }
        return result
    }
}
