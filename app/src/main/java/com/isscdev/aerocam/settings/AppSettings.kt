package com.isscdev.aerocam.settings

import android.app.ActivityManager
import android.content.Context
import com.isscdev.aerocam.camera.PhotoFilter
import com.isscdev.aerocam.camera.PhotoRatio
import com.isscdev.aerocam.camera.StampSpec
import com.isscdev.aerocam.camera.StampStyle

class AppSettings(context: Context) {
    private val prefs = context.getSharedPreferences("aerocam", Context.MODE_PRIVATE)
    /** Perangkat ber-RAM rendah langsung memakai tampilan ringan sampai diubah pengguna. */
    private val lowRamDevice =
        (context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)?.isLowRamDevice == true

    /** 0 = tipis, 1 = sedang, 2 = pekat. */
    var glassIntensity: Int
        get() = prefs.getInt("glass_intensity", 1)
        set(v) = prefs.edit().putInt("glass_intensity", v).apply()

    var lightweight: Boolean
        get() = prefs.getBoolean("lightweight", lowRamDevice)
        set(v) = prefs.edit().putBoolean("lightweight", v).apply()

    var animations: Boolean
        get() = prefs.getBoolean("animations", true)
        set(v) = prefs.edit().putBoolean("animations", v).apply()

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

    /** true: jepretan lebih cepat selama Live aktif agar klip tidak tersendat. */
    var liveSmooth: Boolean
        get() = prefs.getBoolean("live_smooth", true)
        set(v) = prefs.edit().putBoolean("live_smooth", v).apply()

    /** Ringkasan kelancaran klip Live terakhir; kosong jika belum ada. */
    var lastClipStats: String
        get() = prefs.getString("last_clip_stats", "") ?: ""
        set(v) = prefs.edit().putString("last_clip_stats", v).apply()

    var liveAudio: Boolean
        get() = prefs.getBoolean("live_audio", true)
        set(v) = prefs.edit().putBoolean("live_audio", v).apply()

    /** "LEBARxTINGGI"; kosong berarti otomatis. Disimpan per kamera dan rasio. */
    fun liveSize(front: Boolean, wide: Boolean, lens: String? = null): String =
        prefs.getString("live_size_${slot(front, lens)}_$wide", "") ?: ""
    fun setLiveSize(front: Boolean, wide: Boolean, v: String, lens: String? = null) =
        prefs.edit().putString("live_size_${slot(front, lens)}_$wide", v).apply()

    var timerSeconds: Int
        get() = prefs.getInt("timer", 0)
        set(v) = prefs.edit().putInt("timer", v).apply()

    /** Rasio foto pilihan pengguna, berlaku untuk semua kamera. */
    var photoRatio: PhotoRatio
        get() = PhotoRatio.fromName(prefs.getString("photo_ratio", null)) ?: ratioFromOldChoice()
        set(v) = prefs.edit().putString("photo_ratio", v.name).apply()

    /** Sebelum 0.6.0 rasio mengikuti resolusi yang dipilih; pilihan itu dipertahankan. */
    private fun ratioFromOldChoice(): PhotoRatio =
        if (isWideKey(prefs.getString("photo_size_false", ""))) PhotoRatio.WIDE else PhotoRatio.STANDARD

    private fun isWideKey(key: String?): Boolean {
        val parts = key.orEmpty().split("x").mapNotNull { it.toIntOrNull() }
        return parts.size == 2 && PhotoRatio.WIDE.accepts(parts[0], parts[1])
    }

    /**
     * Format "LEBARxTINGGI"; kosong berarti otomatis. Disimpan per kamera, terpisah untuk
     * 16:9 ([wide]) dan 4:3. Rasio 1:1 memakai pilihan 4:3.
     */
    fun photoSize(front: Boolean, lens: String?, wide: Boolean): String {
        val base = "photo_size_${slot(front, lens)}"
        if (!wide) return prefs.getString(base, "") ?: ""
        return prefs.getString("${base}_wide", null)
            // Pilihan 16:9 dari versi lama tersimpan di kunci tanpa akhiran.
            ?: prefs.getString(base, "").takeIf { isWideKey(it) } ?: ""
    }

    fun setPhotoSize(front: Boolean, v: String, lens: String?, wide: Boolean) {
        val base = "photo_size_${slot(front, lens)}"
        prefs.edit().putString(if (wide) "${base}_wide" else base, v).apply()
    }

    /** Lensa tambahan menyimpan pilihannya sendiri; kunci kamera utama tidak berubah. */
    private fun slot(front: Boolean, lens: String?) = if (lens == null) "$front" else "${front}_lens$lens"

    /** Tinggi video yang diinginkan: 720, 1080, atau 2160. */
    var videoHeight: Int
        get() = prefs.getInt("video_height", 1080)
        set(v) = prefs.edit().putInt("video_height", v).apply()

    /** Nilai [com.isscdev.aerocam.camera.Stabilization]; bawaan otomatis. */
    var stabilization: Int
        get() = prefs.getInt("stabilization", 1)
        set(v) = prefs.edit().putInt("stabilization", v).apply()

    /** Filter warna foto yang dipilih di baris alat; bawaan tanpa filter. */
    var photoFilter: PhotoFilter
        get() = PhotoFilter.fromKey(prefs.getString("photo_filter", null))
        set(v) = prefs.edit().putString("photo_filter", v.key).apply()

    /** Cap info di foto: mati sampai dinyalakan pengguna. */
    var stampOn: Boolean
        get() = prefs.getBoolean("stamp_on", false)
        set(v) = prefs.edit().putBoolean("stamp_on", v).apply()

    /** Nama di kapsul; kosong berarti nama perangkat. */
    var stampName: String
        get() = prefs.getString("stamp_name", "") ?: ""
        set(v) = prefs.edit().putString("stamp_name", v).apply()

    var stampStyle: StampStyle
        get() = StampStyle.fromKey(prefs.getString("stamp_style", null))
        set(v) = prefs.edit().putString("stamp_style", v.key).apply()

    var stampExposure: Boolean
        get() = prefs.getBoolean("stamp_exposure", true)
        set(v) = prefs.edit().putBoolean("stamp_exposure", v).apply()

    var stampDate: Boolean
        get() = prefs.getBoolean("stamp_date", true)
        set(v) = prefs.edit().putBoolean("stamp_date", v).apply()

    val stampSpec: StampSpec
        get() = StampSpec(stampName, stampStyle, stampExposure, stampDate)

    var videoFps: Int
        get() = prefs.getInt("video_fps", 30)
        set(v) = prefs.edit().putInt("video_fps", v).apply()
}
