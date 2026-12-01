package com.isscdev.aerocam.camera

import android.graphics.ImageFormat
import android.hardware.camera2.CameraCharacteristics
import android.os.Build
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.CameraInfo
import androidx.camera.core.CameraSelector

/** Hasil pemindaian kamera belakang yang bisa diakses lewat CameraX. */
class BackCameras(val lenses: List<AuxLens>, val mainMinZoom: Float, val mainMaxZoom: Float) {
    companion object {
        val NONE = BackCameras(emptyList(), 1f, 1f)
    }
}

@OptIn(markerClass = [ExperimentalCamera2Interop::class])
object LensScanner {
    /** Kegagalan membaca data satu kamera hanya membuat kamera itu dilewati. */
    fun scan(available: List<CameraInfo>): BackCameras = runCatching {
        val main = CameraSelector.DEFAULT_BACK_CAMERA.filter(available).first()
        val mainCamera = Camera2CameraInfo.from(main)
        var minZoom = 1f
        var maxZoom = mainCamera.getCameraCharacteristic(
            CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM
        ) ?: 1f
        if (Build.VERSION.SDK_INT >= 30) {
            mainCamera.getCameraCharacteristic(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)?.let {
                minZoom = it.lower
                maxZoom = it.upper
            }
        }
        val mainSpec = spec(main)
        val others = available.filter { idOf(it) != idOf(main) }
            .mapNotNull { runCatching { backSpec(it) }.getOrNull() }
        val lenses = if (mainSpec == null) emptyList() else Lenses.pick(mainSpec, others, minZoom)
        BackCameras(lenses, minZoom, maxZoom)
    }.getOrDefault(BackCameras.NONE)

    fun idOf(info: CameraInfo): String = Camera2CameraInfo.from(info).cameraId

    private fun backSpec(info: CameraInfo): LensSpec? {
        val facing = Camera2CameraInfo.from(info).getCameraCharacteristic(CameraCharacteristics.LENS_FACING)
        return if (facing == CameraCharacteristics.LENS_FACING_BACK) spec(info) else null
    }

    private fun spec(info: CameraInfo): LensSpec? {
        val camera = Camera2CameraInfo.from(info)
        val focal = camera.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
            ?.firstOrNull() ?: return null
        val sensor = camera.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
            ?: return null
        val pixels = camera.getCameraCharacteristic(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
            ?.getOutputSizes(ImageFormat.JPEG)
            ?.maxOfOrNull { it.width.toLong() * it.height } ?: return null
        return LensSpec(camera.cameraId, focal, sensor.width, sensor.height, pixels)
    }
}
