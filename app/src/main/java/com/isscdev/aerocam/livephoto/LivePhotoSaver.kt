package com.isscdev.aerocam.livephoto

import android.content.ContentUris
import android.content.Context
import android.media.MediaCodec
import android.media.MediaMuxer
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Log
import com.isscdev.aerocam.storage.MediaStorage
import java.io.File
import java.nio.ByteBuffer
import java.util.concurrent.Executors

/** Menulis klip ke MP4 dan menautkannya ke foto, di background thread. */
object LivePhotoSaver {
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    /** Hanya disentuh dari thread [io]. */
    private var orphansChecked = false

    fun save(context: Context, photo: Uri, clip: LiveClip, done: (LiveResult) -> Unit) {
        val app = context.applicationContext
        io.execute {
            val result = try {
                write(app, photo, clip)
            } catch (e: Exception) {
                Log.e(TAG, "Klip Live Photo gagal disimpan", e)
                LiveResult.FAILED
            } catch (e: OutOfMemoryError) {
                Log.e(TAG, "Memori tidak cukup untuk Live Photo", e)
                LiveResult.FAILED
            }
            main.post { done(result) }
        }
    }

    /**
     * 1. Mux klip ke penyimpanan privat (dipakai viewer AeroCam).
     * 2. Gabungkan foto + klip menjadi file Motion Photo baru, baru hapus foto lama.
     * Jika langkah 2 gagal, foto asli tidak disentuh.
     */
    private fun write(context: Context, photo: Uri, clip: LiveClip): LiveResult {
        val resolver = context.contentResolver
        val store = LiveStore.get(context)
        // Memeriksa semua tautan butuh satu query per Live Photo, jadi tidak diulang tiap jepretan.
        if (!orphansChecked) {
            orphansChecked = true
            runCatching { store.removeOrphans() }
        }
        val originalName = displayName(context, photo) ?: error("Foto utama tidak ditemukan")
        val base = originalName.substringBeforeLast('.')
        val clipFile = File(store.clipDirectory(), "$base.mp4")
        var linked = false
        try {
            mux(clipFile, clip)
            var finalPhoto = photo
            var packed: Uri? = null
            try {
                val jpeg = resolver.openInputStream(photo)!!.use { it.readBytes() }
                val video = clipFile.readBytes()
                packed = MediaStorage(context).publishPhoto("${base}_MP.jpg", "LivePhotos") {
                    MotionPhoto.write(jpeg, video, clip.stillUs, it)
                }
                finalPhoto = packed
            } catch (e: Exception) {
                Log.w(TAG, "Format Motion Photo tidak bisa dibuat untuk foto ini", e)
            } catch (e: OutOfMemoryError) {
                Log.w(TAG, "Memori tidak cukup untuk Motion Photo", e)
            }
            val name = displayName(context, finalPhoto) ?: error("Foto tersimpan tidak terbaca")
            try {
                store.put(
                    LiveLink(ContentUris.parseId(finalPhoto), name, clipFile.name, clip.stillUs, clip.durationUs)
                )
            } catch (e: Exception) {
                packed?.let { resolver.delete(it, null, null) }
                throw e
            }
            linked = true
            if (packed != null) {
                runCatching { resolver.delete(photo, null, null) }
            }
            return when {
                packed == null -> LiveResult.SAVED_UNPACKED
                !clip.hasAudio -> LiveResult.SAVED_NO_AUDIO
                else -> LiveResult.SAVED
            }
        } finally {
            if (!linked) clipFile.delete()
        }
    }

    private fun displayName(context: Context, uri: Uri): String? =
        context.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }

    private fun mux(file: File, clip: LiveClip) {
        val muxer = MediaMuxer(file.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        try {
            muxer.setOrientationHint(clip.rotationDegrees)
            val videoTrack = muxer.addTrack(clip.format)
            val audioTrack = if (clip.hasAudio) muxer.addTrack(clip.audioFormat!!) else -1
            muxer.start()
            val base = clip.samples.first().ptsUs
            // Video dan audio ditulis berselang-seling sesuai waktu.
            val ordered = (clip.samples.map { videoTrack to it } +
                if (audioTrack >= 0) clip.audio.map { audioTrack to it } else emptyList())
                .sortedBy { it.second.ptsUs }
            val info = MediaCodec.BufferInfo()
            for ((track, sample) in ordered) {
                val flags = if (sample.keyFrame) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
                info.set(0, sample.data.size, sample.ptsUs - base, flags)
                muxer.writeSampleData(track, ByteBuffer.wrap(sample.data), info)
            }
            muxer.stop()
        } finally {
            muxer.release()
        }
    }

    private const val TAG = "LivePhotoSaver"
}
