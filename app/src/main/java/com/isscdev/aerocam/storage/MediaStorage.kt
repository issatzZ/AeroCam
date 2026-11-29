package com.isscdev.aerocam.storage

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import androidx.camera.core.ImageCapture
import androidx.camera.video.MediaStoreOutputOptions
import java.io.File
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Menyiapkan tujuan simpan di DCIM/AeroCam agar terbaca oleh galeri bawaan. */
class MediaStorage(private val context: Context) {

    fun photoOptions(mirrored: Boolean, live: Boolean = false): ImageCapture.OutputFileOptions {
        val values = values("IMG", "jpg", "image/jpeg", if (live) "LivePhotos" else "Photos")
        val metadata = ImageCapture.Metadata().apply { isReversedHorizontal = mirrored }
        return ImageCapture.OutputFileOptions.Builder(
            context.contentResolver, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values
        ).setMetadata(metadata).build()
    }

    fun videoOptions(): MediaStoreOutputOptions =
        MediaStoreOutputOptions.Builder(
            context.contentResolver, MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        ).setContentValues(values("VID", "mp4", "video/mp4", "Videos")).build()

    /** Menyimpan Motion Photo sebagai satu file gambar. Dipanggil di background thread. */
    fun publishPhoto(name: String, folder: String, write: (OutputStream) -> Unit): Uri =
        publish(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, named(name, "image/jpeg", folder), write)

    /** Menyimpan frame pilihan sebagai foto baru. Dipanggil di background thread. */
    fun publishFrame(bitmap: Bitmap): Uri =
        publish(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            values("IMG_FRAME", "jpg", "image/jpeg", "Photos")
        ) { output -> check(bitmap.compress(Bitmap.CompressFormat.JPEG, 95, output)) }

    /** File disembunyikan (IS_PENDING) sampai selesai; hasil gagal langsung dihapus. */
    private fun publish(collection: Uri, values: ContentValues, write: (OutputStream) -> Unit): Uri {
        val resolver = context.contentResolver
        val scoped = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        if (scoped) values.put(MediaStore.MediaColumns.IS_PENDING, 1)
        val uri = resolver.insert(collection, values) ?: error("MediaStore menolak file baru")
        try {
            resolver.openOutputStream(uri)!!.use(write)
            if (scoped) {
                val ready = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                resolver.update(uri, ready, null, null)
            }
            return uri
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
    }

    private fun values(prefix: String, ext: String, mime: String, folder: String): ContentValues {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
        return named("${prefix}_$stamp.$ext", mime, folder)
    }

    private fun named(name: String, mime: String, folder: String): ContentValues {
        return ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.MediaColumns.RELATIVE_PATH, "DCIM/AeroCam/$folder")
            } else {
                @Suppress("DEPRECATION")
                val dcim = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM)
                val dir = File(dcim, "AeroCam/$folder").apply { mkdirs() }
                @Suppress("DEPRECATION")
                put(MediaStore.MediaColumns.DATA, File(dir, name).absolutePath)
            }
        }
    }

    /** Ruang kosong penyimpanan utama; Long.MAX_VALUE jika tidak bisa dibaca. */
    fun freeBytes(): Long = runCatching {
        @Suppress("DEPRECATION")
        StatFs(Environment.getExternalStorageDirectory().absolutePath).availableBytes
    }.getOrDefault(Long.MAX_VALUE)

    companion object {
        const val MIN_PHOTO_BYTES = 50L * 1024 * 1024
        const val MIN_VIDEO_BYTES = 200L * 1024 * 1024
    }
}
