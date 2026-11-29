package com.isscdev.aerocam.settings

import android.content.Context

class AppSettings(context: Context) {
    private val prefs = context.getSharedPreferences("aerocam", Context.MODE_PRIVATE)

    var grid: Boolean
        get() = prefs.getBoolean("grid", false)
        set(v) = prefs.edit().putBoolean("grid", v).apply()

    var haptic: Boolean
        get() = prefs.getBoolean("haptic", true)
        set(v) = prefs.edit().putBoolean("haptic", v).apply()

    var audio: Boolean
        get() = prefs.getBoolean("audio", true)
        set(v) = prefs.edit().putBoolean("audio", v).apply()

    /** 0 = mati, 1 = aktif, 2 = otomatis (disimpan hanya jika ada gerakan). */
    var liveMode: Int
        get() = prefs.getInt("live_mode", 0)
        set(v) = prefs.edit().putInt("live_mode", v).apply()

    /** Target total durasi klip dalam milidetik, dibagi rata sebelum dan sesudah shutter. */
    var liveDurationMs: Int
        get() = prefs.getInt("live_duration", 3000)
        set(v) = prefs.edit().putInt("live_duration", v).apply()

    var liveAudio: Boolean
        get() = prefs.getBoolean("live_audio", true)
        set(v) = prefs.edit().putBoolean("live_audio", v).apply()

    /** "LEBARxTINGGI"; kosong berarti otomatis. Disimpan per kamera dan rasio. */
    fun liveSize(front: Boolean, wide: Boolean): String =
        prefs.getString("live_size_${front}_$wide", "") ?: ""
    fun setLiveSize(front: Boolean, wide: Boolean, v: String) =
        prefs.edit().putString("live_size_${front}_$wide", v).apply()

    var timerSeconds: Int
        get() = prefs.getInt("timer", 0)
        set(v) = prefs.edit().putInt("timer", v).apply()

    /** Format "LEBARxTINGGI"; kosong berarti otomatis (tertinggi). Disimpan per kamera. */
    fun photoSize(front: Boolean): String = prefs.getString("photo_size_$front", "") ?: ""
    fun setPhotoSize(front: Boolean, v: String) = prefs.edit().putString("photo_size_$front", v).apply()

    /** Tinggi video yang diinginkan: 720, 1080, atau 2160. */
    var videoHeight: Int
        get() = prefs.getInt("video_height", 1080)
        set(v) = prefs.edit().putInt("video_height", v).apply()

    var videoFps: Int
        get() = prefs.getInt("video_fps", 30)
        set(v) = prefs.edit().putInt("video_fps", v).apply()
}
