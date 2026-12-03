package com.isscdev.aerocam.camera

import android.Manifest
import android.annotation.SuppressLint
import android.os.SystemClock
import android.app.ActivityManager
import android.os.Handler
import android.os.Looper
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import android.net.Uri
import android.util.Log
import android.util.Rational
import android.util.Range
import android.util.Size
import androidx.activity.ComponentActivity
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraFilter
import androidx.camera.core.CameraInfo
import androidx.camera.core.CameraSelector
import androidx.camera.core.CameraState
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.UseCase
import androidx.camera.core.UseCaseGroup
import androidx.camera.core.ViewPort
import androidx.camera.core.ZoomState
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.Observer
import com.isscdev.aerocam.diagnostics.CrashLog
import com.isscdev.aerocam.livephoto.ClipStats
import com.isscdev.aerocam.livephoto.LiveAudioBuffer
import com.isscdev.aerocam.livephoto.LiveCrop
import com.isscdev.aerocam.livephoto.LiveFrameEncoder
import com.isscdev.aerocam.livephoto.LivePhotoSession
import com.isscdev.aerocam.livephoto.LiveResult
import com.isscdev.aerocam.permissions.Permissions
import com.isscdev.aerocam.settings.AppSettings
import com.isscdev.aerocam.storage.MediaStorage
import java.util.concurrent.TimeUnit

/** CINEMA adalah rekaman video yang dipotong 2,39:1 (lihat [CinemaFormat]). */
enum class CaptureMode { PHOTO, VIDEO, CINEMA }

/**
 * Pemilik tunggal sesi CameraX. Hanya use case untuk mode aktif yang diikat
 * (Preview+ImageCapture atau Preview+VideoCapture) supaya ringan di perangkat lemah.
 * ImageAnalysis ditambahkan hanya saat Live Photo aktif.
 * Seluruh pemanggilan dilakukan dari main thread.
 */
class CameraEngine(
    private val activity: ComponentActivity,
    private val previewView: PreviewView,
    private val settings: AppSettings,
    private val storage: MediaStorage,
    private val listener: Listener
) {
    interface Listener {
        fun onCameraReady(caps: CameraCapabilities)
        fun onZoomChanged(state: ZoomState)
        fun onCameraError(message: String)
        fun onCameraOpen()
        fun onPhotoSaved(uri: Uri?)
        fun onPhotoFailed(message: String)
        fun onRecordingEvent(event: VideoRecordEvent)
        fun onLiveCollecting(collecting: Boolean)
        fun onLiveResult(result: LiveResult)
        fun onLiveUnavailable()
        fun onLiveReduced()
        fun onStabilizationChanged()
        fun onLensUnavailable()
        fun onRatioUnavailable()
        fun onCinemaUnavailable()
        /** Foto tersimpan tanpa filter; [memory] true jika karena memori tidak cukup. */
        fun onFilterNotApplied(memory: Boolean)
    }

    var mode = CaptureMode.PHOTO
        private set
    var front = false
        private set
    var capabilities = CameraCapabilities.EMPTY
        private set
    var flashMode = ImageCapture.FLASH_MODE_OFF
        private set
    var torchOn = false
        private set
    var camera: Camera? = null
        private set
    /** Mode yang dipasang pada sesi video yang sedang berjalan. */
    var activeStabilization = StabilizationMode.OFF
        private set

    /** ID kamera belakang tambahan yang sedang dipakai; null berarti kamera utama atau depan. */
    var lensId: String? = null
        private set

    val isRecording: Boolean get() = recording != null

    /** Kamera atau lensa yang menolak potongan 1:1 di sesi ini. */
    private val squareFailed = mutableSetOf<String>()

    /** Rasio foto yang bisa dipakai kamera aktif. */
    val photoRatios: List<PhotoRatio>
        get() = PhotoRatio.entries.filter {
            when (it) {
                PhotoRatio.STANDARD -> true
                PhotoRatio.WIDE -> capabilities.photoSizesFor(it).isNotEmpty()
                PhotoRatio.SQUARE -> cameraKey !in squareFailed
            }
        }

    /** Pilihan pengguna jika kamera aktif mendukungnya, kalau tidak 4:3. */
    val photoRatio: PhotoRatio
        get() = PhotoRatio.effective(settings.photoRatio, photoRatios)

    /** Tinggi dibagi lebar gambar yang tampil saat HP tegak. */
    val framePortrait: Float
        get() = when (mode) {
            CaptureMode.CINEMA -> CinemaFormat.PORTRAIT
            CaptureMode.VIDEO -> PhotoRatio.WIDE.portrait
            else -> photoRatio.portrait
        }

    /** true untuk mode yang merekam video (Video dan Sinematik). */
    val recordsVideo: Boolean get() = mode != CaptureMode.PHOTO

    /** FPS yang diminta untuk Sinematik di sesi ini; null jika kamera dibiarkan memilih. */
    var cinemaFps: Int? = null
        private set

    /** Kamera atau lensa yang menolak potongan 2,39:1 di sesi ini. */
    private val cinemaFailed = mutableSetOf<String>()
    val cinemaAvailable: Boolean get() = cameraKey !in cinemaFailed

    /** Sinematik dikunci pada orientasi tegak agar bingkai tidak berpindah saat HP diputar. */
    private val captureRotation: Int
        get() = if (mode == CaptureMode.CINEMA) android.view.Surface.ROTATION_0 else rotation

    private val worker = java.util.concurrent.Executors.newSingleThreadExecutor { task ->
        Thread(task, "aerocam-filter").apply { isDaemon = true }
    }

    private var backCameras = BackCameras.NONE
    private var camerasScanned = false
    private var pendingZoom: Float? = null
    /** Lensa tambahan yang ditolak kamera di sesi ini. */
    private val brokenLenses = mutableSetOf<String>()
    private val cameraKey: String
        get() = lensId?.let { "lens$it" } ?: if (front) "front" else "back"
    private val usableLenses: List<AuxLens>
        get() = backCameras.lenses.filter { it.id !in brokenLenses }

    /** Pengali untuk menampilkan zoom relatif terhadap lensa utama. */
    val lensRatio: Float
        get() = backCameras.lenses.firstOrNull { it.id == lensId }?.ratio ?: 1f

    fun zoomStops(state: ZoomState): List<ZoomStop> = when {
        front -> Lenses.stops(state.minZoomRatio, state.maxZoomRatio, emptyList())
        lensId == null -> Lenses.stops(state.minZoomRatio, state.maxZoomRatio, usableLenses)
        else -> Lenses.stops(backCameras.mainMinZoom, backCameras.mainMaxZoom, usableLenses)
    }

    /** Ringkasan lensa belakang yang benar-benar bisa dipakai aplikasi. */
    val lensSummary: String
        get() {
            val parts = mutableListOf("Utama")
            if (backCameras.mainMinZoom < 0.95f) {
                parts += "ultrawide lewat zoom"
            }
            usableLenses.forEach {
                parts += if (it.kind == LensKind.ULTRAWIDE) "ultrawide" else "telephoto"
            }
            return if (parts.size == 1) "Utama saja" else parts.joinToString(", ")
        }

    private var provider: ProcessCameraProvider? = null
    private var preview: Preview? = null
    private var imageCapture: ImageCapture? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var recording: Recording? = null
    private var rotation = android.view.Surface.ROTATION_0
    private var imageAnalysis: ImageAnalysis? = null
    private var liveEncoder: LiveFrameEncoder? = null
    private var liveAudio: LiveAudioBuffer? = null
    private val liveReduced = mutableSetOf<String>()
    /** Kamera atau lensa yang terbukti gagal menjalankan Live Photo di sesi ini. */
    private val liveFailed = mutableSetOf<String>()
    private val handler = Handler(Looper.getMainLooper())
    /** Kemampuan tidak berubah selama aplikasi berjalan, jadi cukup dibaca sekali per kamera. */
    private val capabilityCache = HashMap<String, CameraCapabilities>()
    /** Mode stabilisasi yang gagal di sesi ini, per kamera. */
    private val blockedStabilization = HashMap<String, Set<StabilizationMode>>()

    val liveAvailable: Boolean
        get() = LiveFrameEncoder.deviceSupported && cameraKey !in liveFailed

    /** true hanya jika buffer Live Photo benar-benar sedang berjalan. */
    val liveActive: Boolean get() = liveEncoder != null

    private val zoomObserver = Observer<ZoomState> { listener.onZoomChanged(it) }
    private val stateObserver = Observer<CameraState> { state ->
        val error = state.error
        if (error != null && error.code == CameraState.ERROR_STREAM_CONFIG &&
            activeStabilization != StabilizationMode.OFF && !isRecording
        ) {
            // Sebagian perangkat baru menolak setelah sesi dibuka. Pasang ulang tanpa mode itu.
            blockStabilization(activeStabilization)
            activeStabilization = StabilizationMode.OFF
            handler.post {
                bind()
                listener.onStabilizationChanged()
            }
        } else if (error != null && error.code == CameraState.ERROR_STREAM_CONFIG &&
            mode == CaptureMode.CINEMA && !isRecording
        ) {
            cinemaFailed += cameraKey
            mode = CaptureMode.VIDEO
            handler.post {
                bind()
                listener.onCinemaUnavailable()
            }
        } else if (error != null && error.code == CameraState.ERROR_STREAM_CONFIG &&
            lensId != null && !isRecording
        ) {
            dropLens()
            handler.post {
                bind()
                listener.onLensUnavailable()
            }
        } else if (error != null) listener.onCameraError(describe(error.code))
        else if (state.type == CameraState.Type.OPEN) listener.onCameraOpen()
    }

    fun start() {
        val future = ProcessCameraProvider.getInstance(activity)
        future.addListener({
            try {
                provider = future.get()
                bind()
            } catch (e: Exception) {
                Log.e(TAG, "Inisialisasi kamera gagal", e)
                CrashLog.note(activity, "Inisialisasi kamera gagal", e)
                listener.onCameraError("Kamera tidak dapat dibuka di perangkat ini.")
            }
        }, ContextCompat.getMainExecutor(activity))
    }

    fun bind() {
        val provider = provider ?: return
        if (isRecording || activity.isDestroyed) return

        val back = runCatching { provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) }.getOrDefault(false)
        val hasFront = runCatching { provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) }.getOrDefault(false)
        if (!back && !hasFront) {
            listener.onCameraError("Tidak ada kamera yang terdeteksi.")
            return
        }
        if (front && !hasFront) front = false
        if (!front && !back) front = true
        if (!camerasScanned) {
            backCameras = LensScanner.scan(provider.availableCameraInfos)
            camerasScanned = true
        }
        if (front || lensId in brokenLenses) lensId = null
        val selector = selectorFor(lensId)
        // Kamera ini pernah menolak potongan 2,39:1 di sesi ini.
        val cinemaDropped = mode == CaptureMode.CINEMA && !cinemaAvailable
        if (cinemaDropped) mode = CaptureMode.VIDEO

        release()
        var requested = StabilizationMode.OFF
        try {
            // Baca kemampuan sebelum bind agar resolusi dan FPS yang diminta valid.
            val info = selector.filter(provider.availableCameraInfos).first()
            capabilities = capabilityCache.getOrPut(cameraKey) { CameraCapabilities.read(info) }
            if (recordsVideo) {
                requested = Stabilization.resolve(
                    settings.stabilization, capabilities.videoStabilization,
                    capabilities.previewStabilization, blockedStabilization[cameraKey].orEmpty()
                )
            }

            val ratio = if (!recordsVideo) photoAspect()
                else AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY
            val previewBuilder = Preview.Builder()
                .setResolutionSelector(ResolutionSelector.Builder().setAspectRatioStrategy(ratio).build())
                .setTargetRotation(captureRotation)
            // Berlaku juga untuk rekaman karena keduanya diikat dalam satu sesi.
            if (requested == StabilizationMode.ENHANCED) previewBuilder.setPreviewStabilizationEnabled(true)
            val square = mode == CaptureMode.PHOTO && photoRatio == PhotoRatio.SQUARE
            val newPreview = previewBuilder.build()
            newPreview.surfaceProvider = previewView.surfaceProvider
            preview = newPreview

            val wantLive = mode == CaptureMode.PHOTO && settings.liveMode != 0 && liveAvailable &&
                settings.photoFilter.isNone && !settings.stampOn
            var output: UseCase = if (mode == CaptureMode.PHOTO) {
                buildImageCapture(favorMotion = wantLive && settings.liveSmooth)
            } else buildVideoCapture(requested)
            var liveRejected = false
            var liveLowered = false
            fun bindLive(): Camera? = try {
                bindCases(provider, selector, square, newPreview, output, buildLiveAnalysis())
            } catch (e: Exception) {
                Log.w(TAG, "Kombinasi stream Live Photo ditolak", e)
                closeLive()
                provider.unbindAll()
                null
            }
            var liveBound = if (wantLive) bindLive() else null
            if (wantLive && liveBound == null && liveReduced.add(cameraKey)) {
                liveBound = bindLive()
                liveLowered = liveBound != null
            }
            if (wantLive && liveBound == null) {
                // Tetap tidak bisa: kembali ke kamera normal.
                liveFailed += cameraKey
                liveRejected = true
                CrashLog.note(activity, "Kombinasi Live Photo ditolak kamera", null)
                // Tanpa Live, foto kembali memakai mode kualitas penuh.
                if (mode == CaptureMode.PHOTO) output = buildImageCapture(favorMotion = false)
            }
            val bound = liveBound ?: bindCases(provider, selector, square, newPreview, output)
            resumeLiveAudio()
            camera = bound
            activeStabilization = requested
            torchOn = false
            bound.cameraInfo.zoomState.observe(activity, zoomObserver)
            bound.cameraInfo.cameraState.observe(activity, stateObserver)
            pendingZoom?.let { setZoom(it) }
            pendingZoom = null
            listener.onCameraReady(capabilities)
            if (liveRejected) listener.onLiveUnavailable()
            if (liveLowered) listener.onLiveReduced()
            if (cinemaDropped) listener.onCinemaUnavailable()
        } catch (e: Exception) {
            closeLive()
            Log.e(TAG, "Bind kamera gagal", e)
            CrashLog.note(activity, "Bind kamera gagal ($cameraKey, $mode, stabilisasi $requested)", e)
            if (requested != StabilizationMode.OFF) {
                // Coba mode berikutnya; setiap kegagalan memblokir satu mode sehingga pasti berakhir.
                blockStabilization(requested)
                bind()
                listener.onStabilizationChanged()
                return
            }
            // Gagal juga tanpa stabilisasi: penyebabnya bukan stabilisasi.
            blockedStabilization.remove(cameraKey)
            if (mode == CaptureMode.PHOTO && photoRatio == PhotoRatio.SQUARE) {
                squareFailed += cameraKey
                // Percobaan Live barusan ikut gagal karena potongan itu, jadi boleh dicoba lagi.
                liveFailed -= cameraKey
                liveReduced -= cameraKey
                bind()
                listener.onRatioUnavailable()
                return
            }
            if (mode == CaptureMode.CINEMA) {
                // Potongan 2,39:1 ditolak kamera ini: kembali ke Video biasa.
                cinemaFailed += cameraKey
                mode = CaptureMode.VIDEO
                bind()
                listener.onCinemaUnavailable()
                return
            }
            if (lensId != null) {
                dropLens()
                bind()
                listener.onLensUnavailable()
                return
            }
            listener.onCameraError(
                "Konfigurasi kamera ini tidak didukung. Coba turunkan resolusi atau FPS di Pengaturan."
            )
        }
    }

    /**
     * Untuk 1:1, semua use case diikat dalam satu ViewPort sehingga preview, foto, dan klip
     * Live memakai area potong yang sama. Rasio lain diikat seperti biasa.
     */
    private fun bindCases(
        provider: ProcessCameraProvider, selector: CameraSelector, square: Boolean,
        vararg cases: UseCase
    ): Camera {
        val cinema = mode == CaptureMode.CINEMA
        if (!square && !cinema) return provider.bindToLifecycle(activity, selector, *cases)
        val crop = if (cinema) Rational(CinemaFormat.ASPECT_WIDTH, CinemaFormat.ASPECT_HEIGHT) else Rational(1, 1)
        val group = UseCaseGroup.Builder()
            .setViewPort(ViewPort.Builder(crop, captureRotation).build())
        cases.forEach { group.addUseCase(it) }
        return provider.bindToLifecycle(activity, selector, group.build())
    }

    private fun blockStabilization(failed: StabilizationMode) {
        blockedStabilization[cameraKey] = blockedStabilization[cameraKey].orEmpty() + failed
    }

    private fun dropLens() {
        lensId?.let { brokenLenses += it }
        lensId = null
        pendingZoom = null
    }

    private fun selectorFor(id: String?): CameraSelector {
        if (id == null) {
            return if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
        }
        return CameraSelector.Builder()
            .addCameraFilter(object : CameraFilter {
                override fun filter(cameraInfos: List<CameraInfo>): List<CameraInfo> =
                    cameraInfos.filter { LensScanner.idOf(it) == id }
            })
            .build()
    }

    /** Pindah ke lensa lain (null = utama) lalu pasang [zoom] pada kamera tersebut. */
    fun selectLens(id: String?, zoom: Float) {
        if (isRecording || front) return
        if (id == lensId) return setZoom(zoom)
        lensId = id
        pendingZoom = zoom
        bind()
    }

    private val lowMemory: Boolean by lazy {
        val manager = activity.getSystemService(ActivityManager::class.java)
        manager.isLowRamDevice || manager.memoryClass <= 128
    }

    /** Foto 16:9 memerlukan klip 16:9; 1:1 dipotong dari klip 4:3. */
    val widePhoto: Boolean
        get() = photoRatio == PhotoRatio.WIDE

    /** Ukuran gambar klip, setelah dipotong bila rasionya 1:1. */
    val activeLiveSize: String?
        get() {
            val info = imageAnalysis?.resolutionInfo ?: return null
            val crop = info.cropRect
            val size = info.resolution
            val plan = LiveCrop.of(size.width, size.height, crop.left, crop.top, crop.right, crop.bottom)
            return "${plan.width} x ${plan.height}"
        }

    private fun liveTargetSize(): Size {
        val auto = capabilities.autoLiveSize(widePhoto, lowMemory) ?: Size(640, 480)
        if (cameraKey in liveReduced) return Size(640, 480)
        val key = settings.liveSize(front, widePhoto, lensId)
        return capabilities.liveSizesFor(widePhoto).firstOrNull { "${it.width}x${it.height}" == key } ?: auto
    }

    private fun buildLiveAnalysis(): ImageAnalysis {
        lateinit var encoder: LiveFrameEncoder
        encoder = LiveFrameEncoder(mirror = front) {
            handler.post {
                if (liveEncoder === encoder) {
                    // Coba sekali lagi di resolusi rendah sebelum menyatakan tidak didukung.
                    val retry = liveReduced.add(cameraKey)
                    if (!retry) liveFailed += cameraKey
                    bind()
                    if (retry) listener.onLiveReduced() else listener.onLiveUnavailable()
                }
            }
        }
        encoder.preRollUs = settings.liveDurationMs * 500L
        val analysis = ImageAnalysis.Builder()
            .setResolutionSelector(
                ResolutionSelector.Builder()
                    .setAspectRatioStrategy(photoAspect())
                    .setResolutionStrategy(
                        ResolutionStrategy(
                            liveTargetSize(), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER
                        )
                    )
                    .build()
            )
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setTargetRotation(rotation)
            .build()
        analysis.setAnalyzer(encoder.executor, encoder)
        liveEncoder = encoder
        imageAnalysis = analysis
        return analysis
    }

    /** Mikrofon hanya berjalan saat Live aktif, diizinkan, dan aplikasi terlihat. */
    fun resumeLiveAudio() {
        if (liveEncoder == null || !settings.liveAudio) return
        if (!activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return
        if (!Permissions.granted(activity, Manifest.permission.RECORD_AUDIO)) return
        val buffer = liveAudio ?: LiveAudioBuffer(capabilities.bootTimeClock).also { liveAudio = it }
        buffer.start()
    }

    fun pauseLiveAudio() {
        liveAudio?.stop()
    }

    private fun closeLive() {
        pauseLiveAudio()
        liveAudio = null
        imageAnalysis?.clearAnalyzer()
        imageAnalysis = null
        liveEncoder?.shutdown()
        liveEncoder = null
    }

    /** Dipanggil saat aplikasi ke background: simpan klip dengan frame yang sudah ada. */
    fun flushLive() {
        liveEncoder?.flush()
    }

    private fun release() {
        closeLive()
        camera?.cameraInfo?.let {
            it.zoomState.removeObserver(zoomObserver)
            it.cameraState.removeObserver(stateObserver)
        }
        provider?.unbindAll()
        camera = null
        activeStabilization = StabilizationMode.OFF
        preview = null
        imageCapture = null
        videoCapture = null
    }

    /** Resolusi pilihan pengguna untuk rasio aktif, atau null untuk otomatis. */
    private fun selectedPhotoSize(): Size? {
        val ratio = photoRatio
        val key = settings.photoSize(front, lensId, ratio == PhotoRatio.WIDE)
        return capabilities.photoSizesFor(ratio).firstOrNull { "${it.width}x${it.height}" == key }
    }

    private fun photoAspect(): AspectRatioStrategy =
        if (photoRatio == PhotoRatio.WIDE) AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY
        else AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY

    /**
     * [favorMotion]: mode kualitas maksimum dapat menahan aliran frame saat memotret,
     * tepat di momen yang direkam Live Photo. Karena itu dipakai mode latensi rendah.
     */
    private fun buildImageCapture(favorMotion: Boolean): ImageCapture {
        // Otomatis untuk 1:1 memakai ukuran terbesar yang masih aman dipotong di memori.
        val square = photoRatio == PhotoRatio.SQUARE
        val size = selectedPhotoSize()
            ?: if (square) capabilities.photoSizesFor(PhotoRatio.SQUARE).firstOrNull() ?: Size(4000, 3000)
            else null
        val strategy = when {
            size == null -> ResolutionStrategy.HIGHEST_AVAILABLE_STRATEGY
            square -> ResolutionStrategy(size, ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER)
            else -> ResolutionStrategy(size, ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)
        }
        if (!capabilities.hasFlash) flashMode = ImageCapture.FLASH_MODE_OFF
        val builder = ImageCapture.Builder()
        if (favorMotion) {
            builder.setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).setJpegQuality(97)
        } else {
            builder.setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
        }
        return builder
            .setResolutionSelector(
                ResolutionSelector.Builder()
                    .setAspectRatioStrategy(photoAspect())
                    .setResolutionStrategy(strategy)
                    .build()
            )
            .setFlashMode(flashMode)
            .setTargetRotation(rotation)
            .build()
            .also { imageCapture = it }
    }

    private fun buildVideoCapture(stabilization: StabilizationMode): VideoCapture<Recorder> {
        val height = capabilities.resolveHeight(settings.videoHeight)
        val quality = CameraCapabilities.qualityFor(height)
        val recorder = Recorder.Builder()
            .setQualitySelector(
                QualitySelector.from(quality, FallbackStrategy.lowerQualityOrHigherThan(quality))
            )
            .build()
        val builder = VideoCapture.Builder(recorder).setTargetRotation(captureRotation)
        if (stabilization == StabilizationMode.STANDARD) builder.setVideoStabilizationEnabled(true)
        val available = capabilities.fpsFor(height)
        val fps = if (mode == CaptureMode.CINEMA) CinemaFormat.targetFps(available, settings.videoFps)
            else settings.videoFps.takeIf { it in available }
        cinemaFps = if (mode == CaptureMode.CINEMA) fps else null
        if (fps != null) builder.setTargetFrameRate(Range(fps, fps))
        return builder.build().also { videoCapture = it }
    }

    fun switchMode(newMode: CaptureMode) {
        if (isRecording || newMode == mode) return
        if (newMode == CaptureMode.CINEMA && !cinemaAvailable) return
        mode = newMode
        bind()
    }

    fun flipCamera() {
        if (isRecording) return
        front = !front
        lensId = null
        pendingZoom = null
        bind()
    }

    fun setRotation(value: Int) {
        // Sensor mengirim banyak pembacaan per detik; hanya perubahan yang diteruskan.
        if (value == rotation) return
        rotation = value
        imageCapture?.targetRotation = value
        imageAnalysis?.targetRotation = value
        // Orientasi video dikunci selama satu rekaman berlangsung.
        if (!isRecording && mode != CaptureMode.CINEMA) videoCapture?.targetRotation = value
    }

    /** Foto: OFF -> AUTO -> ON. Video: senter mati/nyala. */
    fun cycleFlash() {
        if (!capabilities.hasFlash) return
        if (recordsVideo) {
            torchOn = !torchOn
            camera?.cameraControl?.enableTorch(torchOn)
        } else {
            flashMode = when (flashMode) {
                ImageCapture.FLASH_MODE_OFF -> ImageCapture.FLASH_MODE_AUTO
                ImageCapture.FLASH_MODE_AUTO -> ImageCapture.FLASH_MODE_ON
                else -> ImageCapture.FLASH_MODE_OFF
            }
            imageCapture?.flashMode = flashMode
        }
    }

    fun takePhoto() {
        val capture = imageCapture ?: return listener.onPhotoFailed("Kamera belum siap.")
        if (storage.freeBytes() < MediaStorage.MIN_PHOTO_BYTES) {
            return listener.onPhotoFailed("Penyimpanan hampir penuh. Hapus beberapa file lalu coba lagi.")
        }
        val encoder = liveEncoder
        val session = encoder?.let { startLiveSession(it) }
        // Filter dipakai pada foto yang disimpan; Live tidak aktif selama filter dipilih.
        val filter = if (session == null) settings.photoFilter else PhotoFilter.NONE
        val stamp = if (session == null && settings.stampOn) settings.stampSpec else null
        capture.takePicture(
            storage.photoOptions(mirrored = front, live = session != null),
            ContextCompat.getMainExecutor(activity),
            object : ImageCapture.OnImageSavedCallback {
                override fun onCaptureStarted() {
                    encoder?.markAnchor()
                }

                override fun onImageSaved(results: ImageCapture.OutputFileResults) {
                    // Cadangan bila perangkat tidak memanggil onCaptureStarted.
                    encoder?.markAnchor()
                    session?.photoSaved(results.savedUri)
                    val saved = results.savedUri
                    if ((filter.isNone && stamp == null) || saved == null) {
                        listener.onPhotoSaved(saved)
                    } else applyFilter(saved, filter, stamp)
                }

                override fun onError(e: ImageCaptureException) {
                    session?.photoFailed()
                    encoder?.cancel()
                    Log.e(TAG, "Pengambilan foto gagal", e)
                    listener.onPhotoFailed(
                        when (e.imageCaptureError) {
                            ImageCapture.ERROR_FILE_IO -> "Foto gagal disimpan. Periksa ruang penyimpanan."
                            ImageCapture.ERROR_CAMERA_CLOSED -> "Kamera tertutup sebelum foto selesai."
                            else -> "Gagal mengambil foto. Coba lagi."
                        }
                    )
                }
            }
        )
    }

    /** Menulis ulang foto yang sudah tersimpan dengan filter, lalu melapor ke UI. */
    private fun applyFilter(uri: Uri, filter: PhotoFilter, stamp: StampSpec?) {
        val resolver = activity.contentResolver
        val heap = Runtime.getRuntime().maxMemory()
        worker.execute {
            val result = FilterProcessor.process(resolver, uri, filter, stamp, android.os.Build.MODEL ?: "Android", heap)
            handler.post {
                if (activity.isDestroyed) return@post
                if (result != FilterProcessor.Result.DONE) {
                    CrashLog.note(activity, "Filter foto tidak diterapkan: $result", null)
                    listener.onFilterNotApplied(result == FilterProcessor.Result.SKIPPED_MEMORY)
                }
                listener.onPhotoSaved(uri)
            }
        }
    }

    private fun startLiveSession(encoder: LiveFrameEncoder): LivePhotoSession {
        val session = LivePhotoSession(activity.applicationContext, settings.liveMode == 2) { result ->
            if (!activity.isDestroyed) listener.onLiveResult(result)
        }
        val halfUs = settings.liveDurationMs * 500L
        val audio = liveAudio
        val bootOffsetUs = (SystemClock.elapsedRealtimeNanos() - System.nanoTime()) / 1000
        listener.onLiveCollecting(true)
        // Jika frame berhenti mengalir, jangan biarkan shutter terkunci.
        val timeout = Runnable { encoder.flush() }
        handler.postDelayed(timeout, 12_000)
        encoder.arm(halfUs, halfUs) { clip ->
            handler.post {
                handler.removeCallbacks(timeout)
                // Encoder audio sedikit tertinggal dari video, jadi tunggu sebentar.
                handler.postDelayed({
                    val complete = if (audio == null) clip
                    else clip?.withAudio(audio.format, audio.snapshot(), bootOffsetUs)
                    complete?.let { c ->
                        ClipStats.of(LongArray(c.samples.size) { c.samples[it].ptsUs })
                            ?.let { settings.lastClipStats = it.describe() }
                    }
                    session.clipReady(complete)
                    if (!activity.isDestroyed) listener.onLiveCollecting(false)
                }, if (audio == null) 0L else 300L)
            }
        }
        return session
    }

    /** Mengembalikan pesan kesalahan, atau null jika rekaman berhasil dimulai. */
    @SuppressLint("MissingPermission")
    fun startRecording(withAudio: Boolean): String? {
        val capture = videoCapture ?: return "Kamera belum siap."
        if (recording != null) return null
        if (storage.freeBytes() < MediaStorage.MIN_VIDEO_BYTES) {
            return "Ruang penyimpanan tidak cukup untuk merekam."
        }
        return try {
            var pending = capture.output.prepareRecording(activity, storage.videoOptions())
            if (withAudio) pending = pending.withAudioEnabled()
            recording = pending.start(ContextCompat.getMainExecutor(activity)) { event ->
                if (event is VideoRecordEvent.Finalize) recording = null
                listener.onRecordingEvent(event)
            }
            null
        } catch (e: Exception) {
            Log.e(TAG, "Rekaman gagal dimulai", e)
            recording = null
            "Rekaman tidak dapat dimulai."
        }
    }

    fun pauseRecording() { recording?.pause() }
    fun resumeRecording() { recording?.resume() }
    fun stopRecording() { recording?.stop() }

    fun setZoom(ratio: Float) {
        val cam = camera ?: return
        val state = cam.cameraInfo.zoomState.value ?: return
        cam.cameraControl.setZoomRatio(ratio.coerceIn(state.minZoomRatio, state.maxZoomRatio))
    }

    /** Ketuk untuk fokus. onResult(false) berarti kamera gagal mengunci fokus. */
    fun focusAt(x: Float, y: Float, onResult: (Boolean) -> Unit): Boolean {
        val cam = camera ?: return false
        val point = previewView.meteringPointFactory.createPoint(x, y)
        val action = FocusMeteringAction.Builder(point).setAutoCancelDuration(4, TimeUnit.SECONDS).build()
        if (!cam.cameraInfo.isFocusMeteringSupported(action)) return false
        val future = cam.cameraControl.startFocusAndMetering(action)
        future.addListener(
            { onResult(runCatching { future.get().isFocusSuccessful }.getOrDefault(false)) },
            ContextCompat.getMainExecutor(activity)
        )
        return true
    }

    /** fraction 0 = tak hingga, 1 = jarak terdekat. null = kembali ke autofocus. */
    @OptIn(markerClass = [ExperimentalCamera2Interop::class])
    fun setManualFocus(fraction: Float?) {
        val cam = camera ?: return
        val control = Camera2CameraControl.from(cam.cameraControl)
        if (fraction == null || capabilities.minFocusDistance <= 0f) {
            control.clearCaptureRequestOptions()
            return
        }
        cam.cameraControl.cancelFocusAndMetering()
        control.setCaptureRequestOptions(
            CaptureRequestOptions.Builder()
                .setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_OFF)
                .setCaptureRequestOption(
                    CaptureRequest.LENS_FOCUS_DISTANCE,
                    capabilities.minFocusDistance * fraction.coerceIn(0f, 1f)
                )
                .build()
        )
    }

    private fun describe(code: Int): String = when (code) {
        CameraState.ERROR_CAMERA_IN_USE -> "Kamera sedang dipakai aplikasi lain."
        CameraState.ERROR_MAX_CAMERAS_IN_USE -> "Terlalu banyak kamera sedang aktif. Tutup aplikasi lain."
        CameraState.ERROR_CAMERA_DISABLED -> "Kamera dinonaktifkan oleh sistem atau kebijakan perangkat."
        CameraState.ERROR_DO_NOT_DISTURB_MODE_ENABLED -> "Matikan mode Jangan Ganggu lalu buka ulang aplikasi."
        CameraState.ERROR_CAMERA_FATAL_ERROR -> "Kamera mengalami gangguan. Mulai ulang perangkat."
        CameraState.ERROR_STREAM_CONFIG -> "Konfigurasi kamera tidak didukung. Ubah resolusi atau FPS."
        else -> "Kamera terganggu. Mencoba memulihkan."
    }

    private companion object {
        const val TAG = "CameraEngine"
    }
}
