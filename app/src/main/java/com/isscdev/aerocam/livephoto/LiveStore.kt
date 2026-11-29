package com.isscdev.aerocam.livephoto

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import java.io.File

/** Metadata penghubung foto dengan salinan klipnya di penyimpanan privat aplikasi. */
data class LiveLink(
    val photoId: Long,
    val photoName: String,
    val clipName: String,
    val stillUs: Long,
    val durationUs: Long
)

class LiveStore private constructor(private val context: Context) :
    SQLiteOpenHelper(context, "live_motion.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE live (photo_id INTEGER PRIMARY KEY, photo_name TEXT NOT NULL, " +
                "clip_name TEXT NOT NULL, still_us INTEGER NOT NULL, " +
                "duration_us INTEGER NOT NULL, created INTEGER NOT NULL)"
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    fun clipDirectory(): File = File(context.filesDir, "live").apply { mkdirs() }

    fun clipFile(link: LiveLink) = File(clipDirectory(), link.clipName)

    fun put(link: LiveLink) {
        val values = ContentValues().apply {
            put("photo_id", link.photoId)
            put("photo_name", link.photoName)
            put("clip_name", link.clipName)
            put("still_us", link.stillUs)
            put("duration_us", link.durationUs)
            put("created", System.currentTimeMillis())
        }
        check(writableDatabase.insertWithOnConflict("live", null, values, SQLiteDatabase.CONFLICT_REPLACE) >= 0)
    }

    fun all(): Map<Long, LiveLink> {
        val result = HashMap<Long, LiveLink>()
        readableDatabase.rawQuery(
            "SELECT photo_id, photo_name, clip_name, still_us, duration_us FROM live", null
        ).use { c ->
            while (c.moveToNext()) {
                result[c.getLong(0)] =
                    LiveLink(c.getLong(0), c.getString(1), c.getString(2), c.getLong(3), c.getLong(4))
            }
        }
        return result
    }

    /** Menghapus tautan beserta salinan klipnya. */
    fun remove(photoId: Long) {
        all()[photoId]?.let { clipFile(it).delete() }
        writableDatabase.delete("live", "photo_id = ?", arrayOf(photoId.toString()))
    }

    /**
     * Bersihkan klip milik foto yang sudah dihapus permanen lewat aplikasi lain.
     * Foto di tempat sampah sistem masih dihitung ada. Panggil di background thread.
     */
    fun removeOrphans() {
        for (link in all().values) {
            val uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, link.photoId)
            val columns = arrayOf(MediaStore.MediaColumns._ID)
            val cursor = if (Build.VERSION.SDK_INT >= 30) {
                val args = Bundle().apply {
                    putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_INCLUDE)
                }
                context.contentResolver.query(uri, columns, args, null)
            } else {
                context.contentResolver.query(uri, columns, null, null, null)
            }
            // Hanya hapus bila query berhasil dan hasilnya benar-benar kosong.
            if (cursor?.use { it.count == 0 } == true) remove(link.photoId)
        }
    }

    companion object {
        @Volatile
        private var instance: LiveStore? = null

        fun get(context: Context): LiveStore = instance ?: synchronized(this) {
            instance ?: LiveStore(context.applicationContext).also { instance = it }
        }
    }
}
