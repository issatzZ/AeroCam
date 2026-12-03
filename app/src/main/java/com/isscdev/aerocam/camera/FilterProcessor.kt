package com.isscdev.aerocam.camera

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.ExifInterface
import android.net.Uri

/**
 * Menerapkan filter ke foto JPEG yang sudah disimpan, dan menulisnya kembali ke berkas yang
 * sama. Dipanggil di background thread. Data EXIF (orientasi, waktu, kamera) dipertahankan.
 * Jika terjadi masalah, berkas asli dibiarkan utuh dan hasilnya ditandai gagal.
 */
object FilterProcessor {
    enum class Result { DONE, SKIPPED_MEMORY, FAILED }

    /** Bitmap ARGB_8888 memakai 4 byte per piksel; hanya dipakai bila muat di sebagian heap. */
    fun fitsInMemory(width: Int, height: Int, maxHeapBytes: Long): Boolean =
        width > 0 && height > 0 && width.toLong() * height * 4L < maxHeapBytes * 45L / 100L

    private val TAGS = arrayOf(
        ExifInterface.TAG_ORIENTATION, ExifInterface.TAG_DATETIME,
        ExifInterface.TAG_DATETIME_ORIGINAL, ExifInterface.TAG_DATETIME_DIGITIZED,
        ExifInterface.TAG_SUBSEC_TIME, ExifInterface.TAG_SUBSEC_TIME_ORIGINAL,
        ExifInterface.TAG_SUBSEC_TIME_DIGITIZED,
        ExifInterface.TAG_MAKE, ExifInterface.TAG_MODEL, ExifInterface.TAG_SOFTWARE,
        ExifInterface.TAG_F_NUMBER, ExifInterface.TAG_EXPOSURE_TIME,
        "PhotographicSensitivity", ExifInterface.TAG_FOCAL_LENGTH,
        ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM, ExifInterface.TAG_WHITE_BALANCE,
        ExifInterface.TAG_FLASH, ExifInterface.TAG_EXPOSURE_BIAS_VALUE, "ISOSpeedRatings"
    )

    /** Memproses foto: filter warna dan/atau cap info. [stamp] null berarti tanpa cap. */
    fun process(
        resolver: ContentResolver, uri: Uri, filter: PhotoFilter,
        stamp: StampSpec?, deviceName: String, heapBytes: Long
    ): Result {
        if (filter.isNone && stamp == null) return Result.DONE
        var bitmap: Bitmap? = null
        try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                ?: return Result.FAILED
            if (!fitsInMemory(bounds.outWidth, bounds.outHeight, heapBytes)) return Result.SKIPPED_MEMORY

            val saved = HashMap<String, String>()
            resolver.openInputStream(uri)?.use { stream ->
                val exif = ExifInterface(stream)
                TAGS.forEach { tag -> exif.getAttribute(tag)?.let { saved[tag] = it } }
            }

            val options = BitmapFactory.Options().apply {
                inMutable = true
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            bitmap = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
                ?: return Result.FAILED
            if (!filter.isNone) filterInPlace(bitmap, filter)
            if (stamp != null) {
                val orientation = saved[ExifInterface.TAG_ORIENTATION]?.toIntOrNull() ?: 1
                val date = StampText.parseExifDate(saved[ExifInterface.TAG_DATETIME_ORIGINAL] ?: saved[ExifInterface.TAG_DATETIME])
                    ?: nowParts()
                val iso = StampText.parseIso(saved["PhotographicSensitivity"] ?: saved["ISOSpeedRatings"])
                val seconds = StampText.parseExposure(saved[ExifInterface.TAG_EXPOSURE_TIME])
                StampPainter.draw(bitmap, orientation, stamp.style, StampText.content(stamp, deviceName, seconds, iso, date))
            }

            // Encode ke memori dulu agar berkas asli tidak rusak bila encode gagal di tengah jalan.
            val encoded = java.io.ByteArrayOutputStream(bitmap.byteCount / 6)
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 95, encoded)) return Result.FAILED
            bitmap.recycle()
            bitmap = null
            val bytes = encoded.toByteArray()
            resolver.openOutputStream(uri, "wt")?.use { it.write(bytes) } ?: return Result.FAILED

            if (saved.isNotEmpty()) {
                // Foto sudah terfilter; kegagalan menulis ulang EXIF tidak membatalkannya.
                runCatching {
                    resolver.openFileDescriptor(uri, "rw")?.use { fd ->
                        val exif = ExifInterface(fd.fileDescriptor)
                        saved.forEach { (tag, value) -> exif.setAttribute(tag, value) }
                        exif.saveAttributes()
                    }
                }
            }
            return Result.DONE
        } catch (e: OutOfMemoryError) {
            return Result.SKIPPED_MEMORY
        } catch (e: Exception) {
            return Result.FAILED
        } finally {
            bitmap?.recycle()
        }
    }

    private fun nowParts(): IntArray {
        val c = java.util.Calendar.getInstance()
        return intArrayOf(
            c.get(java.util.Calendar.YEAR), c.get(java.util.Calendar.MONTH) + 1,
            c.get(java.util.Calendar.DAY_OF_MONTH), c.get(java.util.Calendar.HOUR_OF_DAY),
            c.get(java.util.Calendar.MINUTE)
        )
    }

    /** Memproses bitmap per blok baris agar memori tambahan kecil. */
    fun filterInPlace(bitmap: Bitmap, filter: PhotoFilter) {
        val width = bitmap.width
        val height = bitmap.height
        val rows = maxOf(1, 262_144 / width)
        val buffer = IntArray(width * rows)
        var y = 0
        while (y < height) {
            val count = minOf(rows, height - y)
            bitmap.getPixels(buffer, 0, width, 0, y, width, count)
            FilterMath.applyAll(filter.coefficients, buffer, width * count)
            bitmap.setPixels(buffer, 0, width, 0, y, width, count)
            y += count
        }
    }
}
