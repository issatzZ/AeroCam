package com.isscdev.aerocam.storage

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract

object MediaExporter {
    /** Dipanggil di background thread. File tujuan yang gagal ditulis akan dibuang. */
    fun copy(context: Context, source: Uri, target: Uri): Boolean = try {
        val resolver = context.contentResolver
        resolver.openInputStream(source)!!.use { input ->
            resolver.openOutputStream(target)!!.use { output -> input.copyTo(output) }
        }
        true
    } catch (e: Exception) {
        runCatching { DocumentsContract.deleteDocument(context.contentResolver, target) }
        false
    }
}
