package com.isscdev.aerocam.gallery

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import com.isscdev.aerocam.livephoto.LiveLink
import com.isscdev.aerocam.livephoto.LiveStore

data class MediaItem(
    val uri: Uri,
    val isVideo: Boolean,
    val dateAdded: Long,
    val durationMs: Long,
    val name: String = "",
    /** Terisi untuk Live Photo: klip pendamping dan metadatanya. */
    val motion: Motion? = null
)

data class Motion(val video: Uri, val link: LiveLink)

/**
 * Membaca media di DCIM/AeroCam. Di Android 10+ tanpa izin media, sistem hanya
 * mengembalikan file yang dibuat oleh instalasi aplikasi ini. Panggil di background thread.
 */
object MediaRepository {
    fun load(context: Context, newestFirst: Boolean = true): List<MediaItem> {
        val items = query(context, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, false) +
            query(context, MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true)
        val ascending = pair(context, items).sortedWith(compareBy<MediaItem> { it.dateAdded }.thenBy { it.uri.lastPathSegment?.toLongOrNull() })
        return if (newestFirst) ascending.reversed() else ascending
    }

    /** Media terbaru saja, untuk thumbnail kamera. Tidak memuat seluruh daftar. */
    fun latest(context: Context): MediaItem? = listOfNotNull(
        query(context, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, false, 1).firstOrNull(),
        query(context, MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, 1).firstOrNull()
    ).maxByOrNull { it.dateAdded }

    /** Tandai foto yang punya salinan klip sebagai Live Photo. */
    private fun pair(context: Context, items: List<MediaItem>): List<MediaItem> {
        val store = LiveStore.get(context)
        val links = runCatching { store.all() }.getOrDefault(emptyMap())
        if (links.isEmpty()) return items
        return items.map { item ->
            val link = if (item.isVideo) null else links[ContentUris.parseId(item.uri)]
            // Nama dicocokkan karena ID MediaStore bisa dipakai ulang.
            if (link == null || link.photoName != item.name) return@map item
            val clip = store.clipFile(link)
            if (clip.isFile) item.copy(motion = Motion(Uri.fromFile(clip), link)) else item
        }
    }

    /** [limit] membatasi baris yang dibaca, dimulai dari yang terbaru. */
    private fun query(context: Context, collection: Uri, video: Boolean, limit: Int = Int.MAX_VALUE): List<MediaItem> {
        @Suppress("DEPRECATION")
        val pathColumn = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.MediaColumns.RELATIVE_PATH
        } else {
            MediaStore.MediaColumns.DATA
        }
        val pattern = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) "DCIM/AeroCam/%" else "%/DCIM/AeroCam/%"
        val projection = mutableListOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DATE_ADDED,
            MediaStore.MediaColumns.DISPLAY_NAME
        )
        if (video) projection += MediaStore.Video.Media.DURATION

        val result = mutableListOf<MediaItem>()
        val order = "${MediaStore.MediaColumns.DATE_ADDED} DESC, ${MediaStore.MediaColumns._ID} DESC"
        context.contentResolver.query(
            collection, projection.toTypedArray(), "$pathColumn LIKE ?", arrayOf(pattern), order
        )?.use { cursor ->
            while (result.size < limit && cursor.moveToNext()) {
                result += MediaItem(
                    uri = ContentUris.withAppendedId(collection, cursor.getLong(0)),
                    isVideo = video,
                    dateAdded = cursor.getLong(1),
                    durationMs = if (video) cursor.getLong(3) else 0L,
                    name = cursor.getString(2).orEmpty()
                )
            }
        }
        return result
    }
}
