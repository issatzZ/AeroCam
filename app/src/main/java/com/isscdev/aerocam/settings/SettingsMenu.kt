package com.isscdev.aerocam.settings

import com.isscdev.aerocam.camera.PhotoRatio
import com.isscdev.aerocam.camera.StampStyle
import com.isscdev.aerocam.camera.StampText
import com.isscdev.aerocam.R
import com.isscdev.aerocam.camera.CameraCapabilities
import com.isscdev.aerocam.camera.Stabilization
import com.isscdev.aerocam.camera.StabilizationMode
import java.util.Locale

/** Kondisi kamera saat ini yang menentukan opsi apa saja yang boleh ditampilkan. */
class CameraSnapshot(
    val caps: CameraCapabilities,
    val front: Boolean,
    val liveAvailable: Boolean,
    val widePhoto: Boolean,
    /** Ukuran klip yang benar-benar diberikan kamera, jika Live sedang berjalan. */
    val activeLiveSize: String?,
    /** Mode yang terpasang saat ini; null bila kamera tidak sedang di mode video. */
    val activeStabilization: StabilizationMode?,
    /** Lensa tambahan yang aktif; null berarti kamera utama atau depan. */
    val lensId: String?,
    val lensSummary: String,
    val photoRatio: PhotoRatio,
    val photoRatios: List<PhotoRatio>
)

/** Menyusun kategori pengaturan. Opsi yang tidak didukung perangkat tidak dibuat. */
class SettingsMenu(private val settings: AppSettings) {

    fun build(
        camera: CameraSnapshot,
        freeBytes: Long,
        openGallery: () -> Unit,
        version: String,
        openReport: () -> Unit
    ): List<SettingCategory> = listOf(
        photo(camera), video(camera), live(camera), appearance(),
        storage(freeBytes, openGallery), about(version, openReport)
    )

    private fun about(version: String, openReport: () -> Unit) = SettingCategory(
        "about", "Tentang", "Versi $version", R.drawable.ic_info,
        listOf(
            SettingRow.Info("Versi", version),
            SettingRow.Info("Jaringan", "Tanpa izin internet"),
            SettingRow.Action("Laporan perangkat", openReport)
        )
    )

    private fun photo(camera: CameraSnapshot): SettingCategory {
        val rows = mutableListOf<SettingRow>()
        var summary = "Timer"
        val ratio = camera.photoRatio
        if (camera.photoRatios.size > 1) {
            rows += SettingRow.Choice(
                "Rasio", camera.photoRatios.map { it.label }, camera.photoRatios.indexOf(ratio), rebind = true
            ) { settings.photoRatio = camera.photoRatios[it] }
        }
        val wide = ratio == PhotoRatio.WIDE
        val sizes = camera.caps.photoSizesFor(ratio)
        if (sizes.isNotEmpty()) {
            val keys = listOf("") + sizes.map { "${it.width}x${it.height}" }
            // Yang ditampilkan adalah ukuran hasil foto, setelah dipotong bila 1:1.
            val outputs = sizes.map { ratio.outputOf(it.width, it.height) }
            val auto = if (ratio == PhotoRatio.SQUARE) "Otomatis" else "Otomatis (tertinggi)"
            val labels = listOf(auto) + outputs.map { (w, h) ->
                String.format(Locale.US, "%d x %d  (%.1f MP)", w, h, w * h / 1_000_000f)
            }
            val saved = settings.photoSize(camera.front, camera.lensId, wide)
            val current = keys.indexOf(saved).coerceAtLeast(0)
            summary = if (current == 0) "${ratio.label}, resolusi otomatis"
            else "${ratio.label}, ${outputs[current - 1].first} x ${outputs[current - 1].second}"
            rows += SettingRow.Choice("Resolusi", labels, current, rebind = true) {
                settings.setPhotoSize(camera.front, keys[it], camera.lensId, wide)
            }
        }
        if (!camera.front) rows += SettingRow.Info("Lensa belakang", camera.lensSummary)
        val timers = listOf(0, 3, 10)
        rows += SettingRow.Choice(
            "Timer", listOf("Mati", "3 detik", "10 detik"),
            timers.indexOf(settings.timerSeconds).coerceAtLeast(0), rebind = false
        ) { settings.timerSeconds = timers[it] }
        rows += SettingRow.Toggle("Cap info", settings.stampOn, rebind = true) { settings.stampOn = !settings.stampOn }
        if (settings.stampOn) {
            rows += SettingRow.Text(
                "Nama di cap", settings.stampName, "Otomatis (${android.os.Build.MODEL})", StampText.MAX_NAME
            ) { settings.stampName = it }
            val styles = StampStyle.entries
            rows += SettingRow.Choice(
                "Warna latar cap", styles.map { it.label }, styles.indexOf(settings.stampStyle), rebind = false
            ) { settings.stampStyle = styles[it] }
            rows += SettingRow.Toggle("Cap: shutter dan ISO", settings.stampExposure, rebind = false) {
                settings.stampExposure = !settings.stampExposure
            }
            rows += SettingRow.Toggle("Cap: tanggal dan jam", settings.stampDate, rebind = false) {
                settings.stampDate = !settings.stampDate
            }
            rows += SettingRow.Info("Live Photo", "Dijeda saat cap aktif")
        }
        return SettingCategory("photo", "Foto", summary, R.drawable.ic_photo, rows)
    }

    private fun video(camera: CameraSnapshot): SettingCategory {
        val rows = mutableListOf<SettingRow>()
        var summary = "Audio"
        val heights = camera.caps.videoHeights
        if (heights.isNotEmpty()) {
            val active = camera.caps.resolveHeight(settings.videoHeight)
            summary = heightLabel(active)
            rows += SettingRow.Choice(
                "Resolusi", heights.map { heightLabel(it) }, heights.indexOf(active), rebind = true
            ) { settings.videoHeight = heights[it] }
            val fps = camera.caps.fpsFor(active)
            if (fps.isNotEmpty()) {
                val selected = fps.indexOf(settings.videoFps)
                if (selected >= 0) summary += ", ${fps[selected]} fps"
                rows += SettingRow.Choice("Target FPS", fps.map { "$it fps" }, selected, rebind = true) {
                    settings.videoFps = fps[it]
                }
            }
        }
        addStabilization(rows, camera)
        rows += SettingRow.Toggle("Rekam audio", settings.audio, rebind = false) {
            settings.audio = !settings.audio
        }
        return SettingCategory("video", "Video", summary, R.drawable.ic_video, rows)
    }

    private fun addStabilization(rows: MutableList<SettingRow>, camera: CameraSnapshot) {
        val standard = camera.caps.videoStabilization
        val enhanced = camera.caps.previewStabilization
        val choices = Stabilization.choices(standard, enhanced)
        if (choices.isEmpty()) {
            rows += SettingRow.Info("Stabilisasi elektronik", "Tidak didukung kamera ini")
        } else {
            val current = Stabilization.effectivePreference(settings.stabilization, standard, enhanced)
            rows += SettingRow.Choice(
                "Stabilisasi", choices.map { stabilizationLabel(it) }, choices.indexOf(current), rebind = true
            ) { settings.stabilization = choices[it] }
            camera.activeStabilization?.let {
                val text = when (it) {
                    StabilizationMode.OFF -> "Mati"
                    StabilizationMode.STANDARD -> "Standar"
                    StabilizationMode.ENHANCED -> "Enhanced"
                }
                rows += SettingRow.Info("Mode terpasang", text)
            }
        }
        // Hanya melaporkan apa yang dinyatakan hardware; AeroCam tidak mengatur OIS.
        rows += SettingRow.Info(
            "OIS (optik)", if (camera.caps.opticalStabilization) "Terdeteksi" else "Tidak dilaporkan"
        )
    }

    private fun stabilizationLabel(preference: Int) = when (preference) {
        Stabilization.PREF_AUTO -> "Otomatis"
        Stabilization.PREF_STANDARD -> "Standar"
        Stabilization.PREF_ENHANCED -> "Enhanced"
        else -> "Mati"
    }

    private fun live(camera: CameraSnapshot): SettingCategory {
        if (!camera.liveAvailable) {
            return SettingCategory(
                "live", "Live Photo", "Tidak didukung", R.drawable.ic_motion,
                listOf(SettingRow.Info("Status", "Tidak didukung kamera ini"))
            )
        }
        val rows = mutableListOf<SettingRow>()
        val modes = listOf("Mati", "Aktif", "Otomatis")
        val mode = settings.liveMode.coerceIn(0, 2)
        rows += SettingRow.Choice("Mode", modes, mode, rebind = true) { settings.liveMode = it }
        rows += SettingRow.Choice(
            "Prioritas", listOf("Gerakan mulus", "Kualitas foto"),
            if (settings.liveSmooth) 0 else 1, rebind = true
        ) { settings.liveSmooth = it == 0 }

        val durations = listOf(1500, 3000, 4000)
        rows += SettingRow.Choice(
            "Durasi", listOf("1,5 detik", "3 detik", "4 detik"),
            durations.indexOf(settings.liveDurationMs).coerceAtLeast(0), rebind = true
        ) { settings.liveDurationMs = durations[it] }

        val sizes = camera.caps.liveSizesFor(camera.widePhoto)
        if (sizes.isNotEmpty()) {
            val keys = listOf("") + sizes.map { "${it.width}x${it.height}" }
            val labels = listOf("Otomatis") + sizes.map {
                val heavy = if (it.height > 960) "  (lebih berat)" else ""
                // Pada rasio 1:1 klip dipotong persegi dari ukuran stream ini.
                val note = if (camera.photoRatio == PhotoRatio.SQUARE) "  (dipotong 1:1)" else ""
                "${it.width} x ${it.height}$note$heavy"
            }
            val saved = settings.liveSize(camera.front, camera.widePhoto, camera.lensId)
            val chosen = keys.indexOf(saved).coerceAtLeast(0)
            rows += SettingRow.Choice("Resolusi klip", labels, chosen, rebind = true) {
                settings.setLiveSize(camera.front, camera.widePhoto, keys[it], camera.lensId)
            }
        }
        camera.activeLiveSize?.let { rows += SettingRow.Info("Klip aktif", it) }
        rows += SettingRow.Toggle("Suara", settings.liveAudio, rebind = true) {
            settings.liveAudio = !settings.liveAudio
        }
        if (settings.lastClipStats.isNotEmpty()) {
            rows += SettingRow.Info("Klip terakhir", settings.lastClipStats)
        }
        return SettingCategory("live", "Live Photo", modes[mode], R.drawable.ic_motion, rows)
    }

    private fun appearance(): SettingCategory {
        val levels = listOf("Tipis", "Sedang", "Pekat")
        val level = settings.glassIntensity.coerceIn(0, 2)
        val rows = mutableListOf<SettingRow>()
        rows += SettingRow.Choice("Intensitas kaca", levels, level, rebind = false) {
            settings.glassIntensity = it
        }
        rows += SettingRow.Toggle("Mode ringan", settings.lightweight, rebind = false) {
            settings.lightweight = !settings.lightweight
        }
        // Animasi sudah mati di mode ringan, jadi sakelarnya disembunyikan.
        if (!settings.lightweight) {
            rows += SettingRow.Toggle("Animasi", settings.animations, rebind = false) {
                settings.animations = !settings.animations
            }
        }
        rows += SettingRow.Toggle("Grid", settings.grid, rebind = false) { settings.grid = !settings.grid }
        rows += SettingRow.Toggle("Getaran tombol", settings.haptic, rebind = false) {
            settings.haptic = !settings.haptic
        }
        val summary = if (settings.lightweight) "Mode ringan" else "Kaca ${levels[level].lowercase(Locale.US)}"
        return SettingCategory("look", "Tampilan", summary, R.drawable.ic_look, rows)
    }

    private fun storage(freeBytes: Long, openGallery: () -> Unit): SettingCategory {
        val free = if (freeBytes == Long.MAX_VALUE) "Tidak terbaca"
        else String.format(Locale.US, "%.1f GB", freeBytes / 1_000_000_000.0)
        return SettingCategory(
            "storage", "Penyimpanan", "Kosong $free", R.drawable.ic_storage,
            listOf(
                SettingRow.Info("Lokasi simpan", "DCIM/AeroCam"),
                SettingRow.Info("Ruang kosong", free),
                SettingRow.Action("Buka galeri", openGallery)
            )
        )
    }

    private fun heightLabel(h: Int) = if (h == 2160) "4K" else "${h}p"
}
