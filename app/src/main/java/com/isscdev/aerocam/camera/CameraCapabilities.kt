package com.isscdev.aerocam.camera

import android.graphics.ImageFormat
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraMetadata
import android.media.MediaRecorder
import android.util.Range
import android.util.Size
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.CameraInfo
import androidx.camera.core.DynamicRange
import androidx.camera.core.Preview
import androidx.camera.video.Quality
import androidx.camera.video.Recorder
import com.isscdev.aerocam.livephoto.LiveFrameEncoder

/** Kemampuan nyata satu kamera, dibaca dari hardware. */
class CameraCapabilities(
    val photoSizes: List<Size>,
    val videoHeights: List<Int>,
    private val fpsByHeight: Map<Int, List<Int>>,
    val hasFlash: Boolean,
    /** Dalam dioptri; 0 berarti fokus manual tidak tersedia. */
    val minFocusDistance: Float,
    /** Ukuran stream YUV kamera yang juga sanggup di-encode, maksimal 1080p. */
    val liveSizes: List<Size> = emptyList(),
    /** true jika timestamp sensor memakai jam boottime. */
    val bootTimeClock: Boolean = false,
    /** Lensa melaporkan stabilisasi optik (OIS). */
    val opticalStabilization: Boolean = false,
    val videoStabilization: Boolean = false,
    val previewStabilization: Boolean = false
) {
    /** Pilihan resolusi foto untuk satu rasio, dari yang terbesar. */
    fun photoSizesFor(ratio: PhotoRatio): List<Size> =
        PhotoRatio.choices(photoSizes, ratio, { it.width }, { it.height })

    /** Rasio klip mengikuti foto, supaya sudut pandangnya sama. */
    fun liveSizesFor(wide: Boolean): List<Size> = liveSizes.filter {
        val ratio = it.width.toFloat() / it.height
        if (wide) ratio in 1.70f..1.82f else ratio in 1.30f..1.37f
    }

    /** Otomatis: sekitar 720p, atau 480p di perangkat bermemori kecil. */
    fun autoLiveSize(wide: Boolean, lowMemory: Boolean): Size? {
        val sizes = liveSizesFor(wide)
        val preferred = if (lowMemory) 480 else 720
        return sizes.filter { it.height <= preferred }.maxByOrNull { it.width * it.height }
            ?: sizes.minByOrNull { it.width * it.height }
    }

    fun fpsFor(height: Int): List<Int> = fpsByHeight[height].orEmpty()

    /** Pilihan pengguna jika didukung, kalau tidak resolusi terdekat di bawahnya. */
    fun resolveHeight(wanted: Int): Int =
        videoHeights.filter { it <= wanted }.maxOrNull() ?: videoHeights.minOrNull() ?: wanted

    companion object {
        val EMPTY = CameraCapabilities(emptyList(), emptyList(), emptyMap(), false, 0f)

        private val QUALITIES = mapOf(720 to Quality.HD, 1080 to Quality.FHD, 2160 to Quality.UHD)

        fun qualityFor(height: Int): Quality = QUALITIES[height] ?: Quality.HD

        @OptIn(markerClass = [ExperimentalCamera2Interop::class])
        fun read(info: CameraInfo): CameraCapabilities {
            val c2 = Camera2CameraInfo.from(info)
            val map = c2.getCameraCharacteristic(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)

            val photo = map?.getOutputSizes(ImageFormat.JPEG).orEmpty()
                .filter { it.width * it.height >= 1_900_000 }
                .sortedByDescending { it.width.toLong() * it.height }

            val supported = Recorder.getVideoCapabilities(info).getSupportedQualities(DynamicRange.SDR)
            val heights = QUALITIES.filterValues { it in supported }.keys.sorted()

            // FPS harus tercantum di hardware DAN sanggup dicapai pada resolusi tersebut.
            val ranges: Set<Range<Int>> = info.supportedFrameRateRanges
            val fps = heights.associateWith { h ->
                val size = Size(if (h == 2160) 3840 else if (h == 1080) 1920 else 1280, h)
                val minDuration = runCatching {
                    map?.getOutputMinFrameDuration(MediaRecorder::class.java, size) ?: 0L
                }.getOrDefault(0L)
                listOf(24, 30, 60).filter { f ->
                    Range(f, f) in ranges &&
                        (minDuration == 0L || minDuration <= 1_000_000_000L / f + 100_000L)
                }
            }

            val afModes = c2.getCameraCharacteristic(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES)
            val manualAf = afModes?.contains(CameraMetadata.CONTROL_AF_MODE_OFF) == true
            val minFocus = if (manualAf) {
                c2.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f
            } else 0f

            val live = map?.getOutputSizes(ImageFormat.YUV_420_888).orEmpty()
                .filter { it.width in 640..1920 && it.height in 480..1080 }
                .filter { LiveFrameEncoder.supportsSize(it.width, it.height) }
                .sortedByDescending { it.width * it.height }
            val bootTime = c2.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_TIMESTAMP_SOURCE) ==
                CameraMetadata.SENSOR_INFO_TIMESTAMP_SOURCE_REALTIME

            val optical = c2.getCameraCharacteristic(
                CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION
            )?.contains(CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_ON) == true
            val videoStab = runCatching {
                Recorder.getVideoCapabilities(info).isStabilizationSupported()
            }.getOrDefault(false)
            val previewStab = runCatching {
                Preview.getPreviewCapabilities(info).isStabilizationSupported()
            }.getOrDefault(false)

            return CameraCapabilities(
                photo, heights, fps, info.hasFlashUnit(), minFocus, live, bootTime,
                optical, videoStab, previewStab
            )
        }
    }
}
