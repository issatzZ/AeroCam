package com.isscdev.aerocam.diagnostics

import android.content.Context
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Catatan error yang disimpan di penyimpanan privat aplikasi. Tidak ada yang dikirim
 * otomatis; pengguna membaca lalu membagikannya sendiri dari halaman laporan.
 */
object CrashLog {
    private const val TAG = "CrashLog"
    private const val CRASHES = "crash.txt"
    private const val NOTES = "notes.txt"
    private const val UNSEEN = "unseen"

    /** Dipanggil sekali saat proses dimulai. Penanganan crash bawaan sistem tetap berjalan. */
    fun install(context: Context) {
        val app = context.applicationContext ?: context
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            // Pencatat tidak boleh menimbulkan masalah baru saat aplikasi sedang crash.
            try {
                val entry = entry("Crash di thread ${thread.name}", error, appVersion(app))
                write(app, CRASHES, entry, 3)
                File(directory(app), UNSEEN).writeText("1")
            } catch (e: Throwable) {
                Log.e(TAG, "Crash tidak bisa dicatat", e)
            }
            previous?.uncaughtException(thread, error)
        }
    }

    /** Masalah yang tidak membuat aplikasi berhenti, misalnya kamera menolak konfigurasi. */
    fun note(context: Context, title: String, error: Throwable?) {
        try {
            val entry = entry(title, error, appVersion(context))
            val last = ReportText.entries(read(context, NOTES)).lastOrNull()
            if (last != null && ReportText.signature(last) == ReportText.signature(entry)) return
            write(context, NOTES, entry, 5)
        } catch (e: Exception) {
            Log.w(TAG, "Catatan tidak bisa disimpan", e)
        }
    }

    fun crashes(context: Context): List<String> = ReportText.entries(read(context, CRASHES))

    fun notes(context: Context): List<String> = ReportText.entries(read(context, NOTES))

    /** true satu kali setelah ada crash baru. */
    fun consumeUnseen(context: Context): Boolean = File(directory(context), UNSEEN).delete()

    fun clear(context: Context) {
        listOf(CRASHES, NOTES, UNSEEN).forEach { File(directory(context), it).delete() }
    }

    fun appVersion(context: Context): String = try {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "?"
    } catch (e: Exception) {
        "?"
    }

    private fun entry(title: String, error: Throwable?, version: String): String {
        val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        val trace = error?.stackTraceToString().orEmpty()
        val text = "$time  AeroCam $version\n$title\n$trace"
        return ReportText.shorten(ReportText.scrub(text), 6000)
    }

    private fun directory(context: Context) = File(context.filesDir, "diagnostics").apply { mkdirs() }

    private fun read(context: Context, name: String): String {
        val file = File(directory(context), name)
        return if (file.isFile) runCatching { file.readText() }.getOrDefault("") else ""
    }

    @Synchronized
    private fun write(context: Context, name: String, entry: String, keep: Int) {
        File(directory(context), name).writeText(ReportText.append(read(context, name), entry, keep))
    }
}
