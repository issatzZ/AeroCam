package com.isscdev.aerocam.settings

import android.app.Activity
import android.app.AlertDialog
import com.isscdev.aerocam.camera.CameraCapabilities

/** Daftar pengaturan dibangun dari kemampuan kamera aktif: opsi tak didukung tidak muncul. */
class SettingsDialog(
    private val activity: Activity,
    private val settings: AppSettings,
    private val caps: CameraCapabilities,
    private val front: Boolean,
    private val liveAvailable: Boolean,
    private val widePhoto: Boolean,
    /** Ukuran klip yang benar-benar diberikan kamera saat ini, jika Live aktif. */
    private val activeLiveSize: String?,
    private val onChanged: () -> Unit
) {
    private class Item(val title: String, val open: () -> Unit)

    fun show() {
        val items = mutableListOf<Item>()

        if (caps.photoSizes.isNotEmpty()) {
            val keys = listOf("") + caps.photoSizes.map { "${it.width}x${it.height}" }
            val labels = listOf("Otomatis (tertinggi)") + caps.photoSizes.map {
                "${it.width} x ${it.height}  (%.1f MP)".format(it.width * it.height / 1_000_000f)
            }
            val current = keys.indexOf(settings.photoSize(front)).coerceAtLeast(0)
            items += Item("Resolusi foto: ${labels[current]}") {
                choose("Resolusi foto", labels, current) { settings.setPhotoSize(front, keys[it]) }
            }
        }
        if (caps.videoHeights.isNotEmpty()) {
            val labels = caps.videoHeights.map { heightLabel(it) }
            val active = caps.resolveHeight(settings.videoHeight)
            items += Item("Resolusi video: ${heightLabel(active)}") {
                choose("Resolusi video", labels, caps.videoHeights.indexOf(active)) {
                    settings.videoHeight = caps.videoHeights[it]
                }
            }
            val fps = caps.fpsFor(active)
            if (fps.isNotEmpty()) {
                val selected = fps.indexOf(settings.videoFps)
                val text = if (selected >= 0) "${fps[selected]} fps" else "otomatis"
                items += Item("Target FPS: $text") {
                    choose("Target FPS", fps.map { "$it fps" }, selected) { settings.videoFps = fps[it] }
                }
            }
        }
        if (liveAvailable) {
            val modes = listOf("Mati", "Aktif", "Otomatis (saat ada gerakan)")
            val mode = settings.liveMode.coerceIn(0, 2)
            items += Item("Live Photo: ${modes[mode]}") {
                choose("Live Photo", modes, mode) { settings.liveMode = it }
            }
            val durations = listOf(1500, 3000, 4000)
            val durationLabels = listOf("1,5 detik", "3 detik", "4 detik")
            val index = durations.indexOf(settings.liveDurationMs).coerceAtLeast(0)
            items += Item("Durasi Live Photo: ${durationLabels[index]}") {
                choose("Durasi Live Photo", durationLabels, index) { settings.liveDurationMs = durations[it] }
            }
            val sizes = caps.liveSizesFor(widePhoto)
            if (sizes.isNotEmpty()) {
                val keys = listOf("") + sizes.map { "${it.width}x${it.height}" }
                val names = listOf("Otomatis (disarankan)") + sizes.map {
                    val heavy = if (it.height > 960) "  (lebih berat)" else ""
                    "${it.width} x ${it.height}$heavy"
                }
                val chosen = keys.indexOf(settings.liveSize(front, widePhoto)).coerceAtLeast(0)
                items += Item("Resolusi klip Live: ${names[chosen]}") {
                    choose("Resolusi klip Live", names, chosen) {
                        settings.setLiveSize(front, widePhoto, keys[it])
                    }
                }
            }
            if (activeLiveSize != null) items += Item("Resolusi klip aktif: $activeLiveSize") {}
            items += toggle("Suara Live Photo", settings.liveAudio) { settings.liveAudio = !settings.liveAudio }
        } else {
            items += Item("Live Photo: tidak didukung kamera ini") {}
        }
        val timers = listOf(0, 3, 10)
        val timerLabels = listOf("Mati", "3 detik", "10 detik")
        val timerIndex = timers.indexOf(settings.timerSeconds).coerceAtLeast(0)
        items += Item("Timer foto: ${timerLabels[timerIndex]}") {
            choose("Timer foto", timerLabels, timerIndex) { settings.timerSeconds = timers[it] }
        }
        items += toggle("Grid", settings.grid) { settings.grid = !settings.grid }
        items += toggle("Rekam audio", settings.audio) { settings.audio = !settings.audio }
        items += toggle("Getaran tombol", settings.haptic) { settings.haptic = !settings.haptic }
        items += Item("Lokasi simpan: DCIM/AeroCam") {}

        AlertDialog.Builder(activity)
            .setTitle("Pengaturan")
            .setItems(items.map { it.title }.toTypedArray()) { _, i -> items[i].open() }
            .setNegativeButton("Tutup", null)
            .show()
    }

    private fun toggle(name: String, on: Boolean, flip: () -> Unit) =
        Item("$name: ${if (on) "Aktif" else "Mati"}") {
            flip()
            onChanged()
            show()
        }

    private fun choose(title: String, labels: List<String>, selected: Int, apply: (Int) -> Unit) {
        AlertDialog.Builder(activity)
            .setTitle(title)
            .setSingleChoiceItems(labels.toTypedArray(), selected) { dialog, i ->
                apply(i)
                dialog.dismiss()
                onChanged()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun heightLabel(h: Int) = if (h == 2160) "4K" else "${h}p"
}
