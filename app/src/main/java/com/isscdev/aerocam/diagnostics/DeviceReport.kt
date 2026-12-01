package com.isscdev.aerocam.diagnostics

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.os.Build
import com.isscdev.aerocam.settings.AppSettings
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Menyusun laporan yang bisa dibaca manusia. Tidak memuat nomor seri, ID perangkat,
 * lokasi, akun, atau daftar file. Panggil di background thread.
 */
object DeviceReport {
    fun build(context: Context): String = buildString {
        appendLine("LAPORAN AEROCAM ${CrashLog.appVersion(context)}")
        section("PERANGKAT") {
            appendLine("${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val memory = ActivityManager.MemoryInfo().also { manager.getMemoryInfo(it) }
            appendLine(
                String.format(
                    Locale.US, "RAM %.1f GB, batas memori aplikasi %d MB, RAM rendah: %s",
                    memory.totalMem / 1_000_000_000.0, manager.memoryClass, yes(manager.isLowRamDevice)
                )
            )
        }
        section("PENGATURAN") {
            val s = AppSettings(context)
            appendLine("Video ${s.videoHeight}p ${s.videoFps} fps, stabilisasi pilihan ${s.stabilization}")
            appendLine("Live mode ${s.liveMode}, durasi ${s.liveDurationMs} ms, mulus ${yes(s.liveSmooth)}")
            appendLine("Klip terakhir: ${s.lastClipStats.ifEmpty { "belum ada" }}")
            appendLine("Mode ringan ${yes(s.lightweight)}")
        }
        section("KAMERA MENURUT SISTEM") { cameras(context) }
        section("CRASH TERAKHIR") { list(CrashLog.crashes(context)) }
        section("MASALAH KAMERA") { list(CrashLog.notes(context)) }
        if (Build.VERSION.SDK_INT >= 30) {
            section("PROSES BERHENTI MENURUT ANDROID") { exits(context) }
        }
    }

    /** Satu bagian yang gagal dibaca tidak menggagalkan seluruh laporan. */
    private fun StringBuilder.section(title: String, body: StringBuilder.() -> Unit) {
        appendLine()
        appendLine("== $title")
        try {
            body()
        } catch (e: Exception) {
            appendLine("Tidak terbaca: ${e.javaClass.simpleName}")
        }
    }

    private fun StringBuilder.list(entries: List<String>) {
        if (entries.isEmpty()) appendLine("Tidak ada catatan.")
        entries.asReversed().forEach {
            appendLine(it)
            appendLine("--")
        }
    }

    private fun StringBuilder.cameras(context: Context) {
        val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val ids = manager.cameraIdList
        if (ids.isEmpty()) appendLine("Tidak ada kamera yang dilaporkan.")
        ids.forEach { id ->
            try {
                camera(id, manager.getCameraCharacteristics(id))
            } catch (e: Exception) {
                appendLine("Kamera $id: tidak terbaca (${e.javaClass.simpleName})")
            }
        }
    }

    private fun StringBuilder.camera(id: String, c: CameraCharacteristics) {
        val facing = when (c.get(CameraCharacteristics.LENS_FACING)) {
            CameraMetadata.LENS_FACING_BACK -> "belakang"
            CameraMetadata.LENS_FACING_FRONT -> "depan"
            else -> "lain"
        }
        appendLine("Kamera $id ($facing), level hardware ${c.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)}")
        val sensor = c.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
        appendLine(
            "  fokal mm ${c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.joinToString()}" +
                ", sensor mm ${sensor?.width} x ${sensor?.height}"
        )
        val map = c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val largest = map?.getOutputSizes(ImageFormat.JPEG)?.maxByOrNull { it.width.toLong() * it.height }
        appendLine("  foto terbesar ${largest?.width} x ${largest?.height}")
        if (Build.VERSION.SDK_INT >= 30) {
            val zoom = c.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)
            appendLine("  rentang zoom ${zoom?.lower} - ${zoom?.upper}")
        } else {
            appendLine("  zoom digital maksimum ${c.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM)}")
        }
        if (Build.VERSION.SDK_INT >= 28 && c.physicalCameraIds.isNotEmpty()) {
            appendLine("  gabungan kamera fisik ${c.physicalCameraIds.joinToString()}")
        }
        appendLine(
            "  flash ${yes(c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true)}" +
                ", fokus terdekat ${c.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE)}"
        )
        appendLine(
            "  mode OIS ${c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION)?.joinToString()}" +
                ", mode stabilisasi video " +
                "${c.get(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES)?.joinToString()}"
        )
        appendLine(
            "  rentang FPS " +
                "${c.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)?.joinToString()}"
        )
    }

    private fun StringBuilder.exits(context: Context) {
        if (Build.VERSION.SDK_INT < 30) return
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val format = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        val found = manager.getHistoricalProcessExitReasons(context.packageName, 0, 20).mapNotNull {
            val reason = when (it.reason) {
                ApplicationExitInfo.REASON_ANR -> "tidak merespons (ANR)"
                ApplicationExitInfo.REASON_CRASH -> "crash"
                ApplicationExitInfo.REASON_CRASH_NATIVE -> "crash native"
                ApplicationExitInfo.REASON_LOW_MEMORY -> "dihentikan karena memori rendah"
                ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "dihentikan karena pemakaian berlebih"
                else -> return@mapNotNull null
            }
            val detail = ReportText.scrub(it.description.orEmpty())
            "${format.format(Date(it.timestamp))}  $reason  $detail".trim()
        }
        if (found.isEmpty()) appendLine("Tidak ada catatan.")
        found.take(5).forEach { appendLine(it) }
    }

    private fun yes(value: Boolean) = if (value) "ya" else "tidak"
}
