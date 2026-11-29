package com.isscdev.aerocam.storage

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import com.isscdev.aerocam.livephoto.MotionPhoto
import java.io.File

/** Menyiapkan file yang boleh dibaca aplikasi lain lewat FileProvider. */
object ShareFiles {
    fun contentUri(context: Context, file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.files", file)

    /** Foto biasa dari Motion Photo, disimpan sementara di cache. Panggil di background thread. */
    fun still(context: Context, motionPhoto: Uri, name: String): File {
        val directory = File(context.cacheDir, "share").apply { mkdirs() }
        val bytes = context.contentResolver.openInputStream(motionPhoto)!!.use { it.readBytes() }
        // File lama dibuang hanya jika sudah lewat sehari, agar bagikan sebelumnya tidak terputus.
        val yesterday = System.currentTimeMillis() - 86_400_000
        directory.listFiles()?.filter { it.lastModified() < yesterday }?.forEach { it.delete() }
        return File(directory, name).apply { writeBytes(MotionPhoto.extractStill(bytes)) }
    }
}
