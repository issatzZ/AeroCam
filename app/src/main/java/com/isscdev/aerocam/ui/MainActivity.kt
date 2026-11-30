package com.isscdev.aerocam.ui

import android.Manifest
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.CountDownTimer
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.OrientationEventListener
import android.view.ScaleGestureDetector
import android.view.Surface
import android.view.View
import android.view.WindowManager
import android.view.animation.OvershootInterpolator
import android.widget.Button
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.ImageCapture
import androidx.camera.core.ZoomState
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.isscdev.aerocam.R
import com.isscdev.aerocam.camera.CameraCapabilities
import com.isscdev.aerocam.camera.CameraEngine
import com.isscdev.aerocam.camera.CaptureMode
import com.isscdev.aerocam.camera.Stabilization
import com.isscdev.aerocam.camera.StabilizationMode
import com.isscdev.aerocam.gallery.GalleryActivity
import com.isscdev.aerocam.gallery.Images
import com.isscdev.aerocam.gallery.MediaRepository
import com.isscdev.aerocam.livephoto.LiveFrameEncoder
import com.isscdev.aerocam.livephoto.LiveResult
import com.isscdev.aerocam.permissions.Permissions
import com.isscdev.aerocam.settings.AppSettings
import com.isscdev.aerocam.settings.CameraSnapshot
import com.isscdev.aerocam.settings.SettingCategory
import com.isscdev.aerocam.settings.SettingsMenu
import com.isscdev.aerocam.settings.SettingsPanel
import com.isscdev.aerocam.storage.MediaStorage
import com.isscdev.aerocam.utils.Format
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

class MainActivity : ComponentActivity(), CameraEngine.Listener {

    private lateinit var settings: AppSettings
    private lateinit var engine: CameraEngine
    private lateinit var orientation: OrientationEventListener

    private lateinit var previewView: PreviewView
    private lateinit var grid: GridOverlayView
    private lateinit var shutterFlash: View
    private lateinit var focusRing: View
    private lateinit var countdownText: TextView
    private lateinit var recordTime: TextView
    private lateinit var statusText: TextView
    private lateinit var flashButton: Button
    private lateinit var focusButton: Button
    private lateinit var stabButton: Button
    private lateinit var exposureButton: Button
    private lateinit var settingsButton: ImageButton
    private lateinit var adjustPanel: LinearLayout
    private lateinit var adjustLabel: TextView
    private lateinit var adjustSlider: SeekBar
    private lateinit var zoomButtons: LinearLayout
    private lateinit var zoomSlider: SeekBar
    private lateinit var galleryButton: ImageView
    private lateinit var shutter: ImageButton
    private lateinit var switchButton: ImageButton
    private lateinit var pauseButton: Button
    private lateinit var modePhoto: TextView
    private lateinit var modeVideo: TextView
    private lateinit var permissionPanel: View

    private var countdown: CountDownTimer? = null
    private var capturing = false
    private var photoPending = false
    private var liveCollecting = false
    private var livePulse: ObjectAnimator? = null
    private lateinit var liveButton: Button
    private lateinit var liveBadge: TextView
    private var thumbnailJob: Job? = null
    private var paused = false
    private var started = false
    private var zoomState: ZoomState? = null
    private var zoomStops: List<Float> = emptyList()
    private var adjusting = Adjust.NONE
    private lateinit var storage: MediaStorage
    private lateinit var controls: View
    private lateinit var settingsPanel: SettingsPanel
    private lateinit var modeBubble: View
    private var look = GlassLook(1, lightweight = false, animations = true)
    /** Posisi tujuan gelembung mode; negatif berarti belum pernah dipasang. */
    private var modeBubbleTarget = -1f

    private val panelBack = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            settingsPanel.back()
        }
    }

    private val panelHost = object : SettingsPanel.Host {
        override fun categories(): List<SettingCategory> = SettingsMenu(settings).build(
            CameraSnapshot(
                engine.capabilities, engine.front, engine.liveAvailable,
                engine.widePhoto, engine.activeLiveSize,
                if (engine.mode == CaptureMode.VIDEO) engine.activeStabilization else null
            ),
            storage.freeBytes(),
            ::openGallery
        )

        override fun look(): GlassLook = this@MainActivity.look

        override fun onSettingChanged(rebind: Boolean) {
            applyLook()
            grid.visibility = if (settings.grid) View.VISIBLE else View.GONE
            if (rebind) {
                resetAdjustments()
                engine.bind()
                ensureLiveMic()
            }
            updateUi()
        }

        override fun onPanelClosed() {
            panelBack.isEnabled = false
            controls.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        }
    }
    private var manualFocus: Float? = null

    private enum class Adjust { NONE, EXPOSURE, FOCUS }

    private val cameraPermission =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            refreshPermissionState()
        }

    private val micPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            // Tidak langsung merekam: pengguna menekan tombol rekam lagi saat sudah siap.
            if (granted) toast("Mikrofon diizinkan. Tekan tombol rekam.")
            else {
                settings.audio = false
                toast("Mikrofon ditolak. Video akan direkam tanpa suara.")
            }
        }

    private val liveMicPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) engine.resumeLiveAudio()
            else {
                settings.liveAudio = false
                toast(getString(R.string.live_mic_denied))
            }
        }

    /** Dipanggil setelah pengguna mengaktifkan Live atau suaranya. */
    private fun ensureLiveMic() {
        if (engine.liveActive && settings.liveAudio &&
            !Permissions.granted(this, Manifest.permission.RECORD_AUDIO)
        ) {
            liveMicPermission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_main)
        bindViews()

        settings = AppSettings(this)
        previewView.scaleType = PreviewView.ScaleType.FIT_CENTER
        // Daftar codec dibaca di background sambil penyedia kamera disiapkan.
        Thread({ LiveFrameEncoder.warmUp() }, "codec-warmup").start()
        storage = MediaStorage(this)
        engine = CameraEngine(this, previewView, settings, storage, this)
        onBackPressedDispatcher.addCallback(this, panelBack)

        orientation = object : OrientationEventListener(this) {
            override fun onOrientationChanged(degrees: Int) {
                if (degrees == ORIENTATION_UNKNOWN) return
                engine.setRotation(
                    when (degrees) {
                        in 45 until 135 -> Surface.ROTATION_270
                        in 135 until 225 -> Surface.ROTATION_180
                        in 225 until 315 -> Surface.ROTATION_90
                        else -> Surface.ROTATION_0
                    }
                )
            }
        }

        setupControls()
        setupGestures()
        applyLook()
        if (!Permissions.hasRequired(this)) cameraPermission.launch(Permissions.required())
    }

    override fun onStart() {
        super.onStart()
        if (orientation.canDetectOrientation()) orientation.enable()
        refreshPermissionState()
        loadThumbnail()
        updateUi()
    }

    /** Di onResume lifecycle sudah STARTED; di dalam onStart belum. */
    override fun onResume() {
        super.onResume()
        engine.resumeLiveAudio()
    }

    override fun onStop() {
        cancelCountdown()
        engine.stopRecording()
        engine.flushLive()
        engine.pauseLiveAudio()
        orientation.disable()
        super.onStop()
    }

    private fun refreshPermissionState() {
        val ok = Permissions.hasRequired(this)
        permissionPanel.visibility = if (ok) View.GONE else View.VISIBLE
        if (ok && !started) {
            started = true
            engine.start()
        }
    }

    private fun bindViews() {
        previewView = findViewById(R.id.preview)
        grid = findViewById(R.id.grid)
        shutterFlash = findViewById(R.id.shutterFlash)
        focusRing = findViewById(R.id.focusRing)
        countdownText = findViewById(R.id.countdown)
        recordTime = findViewById(R.id.recordTime)
        statusText = findViewById(R.id.status)
        flashButton = findViewById(R.id.flashButton)
        liveButton = findViewById(R.id.liveButton)
        liveBadge = findViewById(R.id.liveBadge)
        focusButton = findViewById(R.id.focusButton)
        stabButton = findViewById(R.id.stabButton)
        exposureButton = findViewById(R.id.exposureButton)
        settingsButton = findViewById(R.id.settingsButton)
        adjustPanel = findViewById(R.id.adjustPanel)
        adjustLabel = findViewById(R.id.adjustLabel)
        adjustSlider = findViewById(R.id.adjustSlider)
        zoomButtons = findViewById(R.id.zoomButtons)
        zoomSlider = findViewById(R.id.zoomSlider)
        galleryButton = findViewById(R.id.galleryButton)
        shutter = findViewById(R.id.shutter)
        switchButton = findViewById(R.id.switchButton)
        pauseButton = findViewById(R.id.pauseButton)
        modePhoto = findViewById(R.id.modePhoto)
        modeVideo = findViewById(R.id.modeVideo)
        permissionPanel = findViewById(R.id.permissionPanel)

        modeBubble = findViewById(R.id.modeBubble)
        settingsPanel = findViewById(R.id.settingsPanel)
        settingsPanel.setIcons(R.drawable.ic_back, R.drawable.ic_close)
        controls = findViewById(R.id.controls)

        ViewCompat.setOnApplyWindowInsetsListener(controls) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            settingsPanel.setBottomInset(bars.bottom)
            insets
        }
        galleryButton.clipToOutline = true
    }

    private fun setupControls() {
        shutter.setOnClickListener {
            haptic(it)
            onShutter()
        }
        switchButton.setOnClickListener {
            // Mengganti kamera saat foto diproses akan membatalkan foto itu.
            if (photoPending) return@setOnClickListener
            haptic(it)
            cancelCountdown()
            resetAdjustments()
            engine.flipCamera()
        }
        modePhoto.setOnClickListener { selectMode(CaptureMode.PHOTO) }
        modeVideo.setOnClickListener { selectMode(CaptureMode.VIDEO) }
        flashButton.setOnClickListener {
            engine.cycleFlash()
            updateUi()
        }
        liveButton.setOnClickListener {
            if (capturing || countdown != null) return@setOnClickListener
            settings.liveMode = (settings.liveMode + 1) % 3
            resetAdjustments()
            engine.bind()
            updateUi()
            ensureLiveMic()
        }
        stabButton.setOnClickListener {
            if (engine.isRecording) return@setOnClickListener
            haptic(it)
            val caps = engine.capabilities
            val choices = Stabilization.choices(caps.videoStabilization, caps.previewStabilization)
            if (choices.isEmpty()) return@setOnClickListener
            val current = Stabilization.effectivePreference(
                settings.stabilization, caps.videoStabilization, caps.previewStabilization
            )
            settings.stabilization = choices[(choices.indexOf(current) + 1) % choices.size]
            resetAdjustments()
            engine.bind()
            updateUi()
        }
        pauseButton.setOnClickListener {
            if (paused) engine.resumeRecording() else engine.pauseRecording()
        }
        settingsButton.setOnClickListener {
            haptic(it)
            openSettings()
        }
        exposureButton.setOnClickListener { toggleAdjust(Adjust.EXPOSURE) }
        focusButton.setOnClickListener { toggleAdjust(Adjust.FOCUS) }
        adjustSlider.setOnSeekBarChangeListener(onUserSeek { progress ->
            val camera = engine.camera
            if (adjusting == Adjust.EXPOSURE && camera != null) {
                val state = camera.cameraInfo.exposureState
                val index = state.exposureCompensationRange.lower + progress
                camera.cameraControl.setExposureCompensationIndex(index)
                showExposureValue(index * state.exposureCompensationStep.toFloat())
            } else if (adjusting == Adjust.FOCUS) {
                val fraction = progress / adjustSlider.max.toFloat()
                manualFocus = fraction
                engine.setManualFocus(fraction)
                adjustLabel.text = getString(R.string.manual_focus)
            }
        })
        // Skala logaritmik agar gerakan slider terasa merata di semua tingkat zoom.
        zoomSlider.setOnSeekBarChangeListener(onUserSeek { progress ->
            val state = zoomState ?: return@onUserSeek
            val t = progress / zoomSlider.max.toFloat()
            engine.setZoom(state.minZoomRatio * (state.maxZoomRatio / state.minZoomRatio).pow(t))
        })
        galleryButton.setOnClickListener { openGallery() }
        findViewById<Button>(R.id.grantButton).setOnClickListener {
            cameraPermission.launch(Permissions.required())
        }
        findViewById<Button>(R.id.openSettingsButton).setOnClickListener {
            startActivity(Permissions.appSettingsIntent(this))
        }
        grid.visibility = if (settings.grid) View.VISIBLE else View.GONE
    }

    private fun openGallery() {
        startActivity(Intent(this, GalleryActivity::class.java))
    }

    private fun openSettings() {
        // Kamera tidak boleh diikat ulang saat foto atau klip Live masih diproses.
        if (capturing || engine.isRecording) return
        cancelCountdown()
        resetAdjustments()
        updateUi()
        // Satu cuplikan preview diburamkan sekali; tidak ada blur yang berjalan terus.
        val frosted = if (look.frostedBackdrop) {
            runCatching { previewView.bitmap }.getOrNull()?.let { Backdrop.frost(it) }
        } else null
        panelBack.isEnabled = true
        controls.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        settingsPanel.open(panelHost, frosted)
    }

    /** Memasang kaca pada semua tombol sesuai pilihan di menu Tampilan. */
    private fun applyLook() {
        look = GlassLook(settings.glassIntensity, settings.lightweight, settings.animations)

        glass(findViewById(R.id.dock), 38f, GlassDrawable.Kind.PANEL)
        glass(zoomButtons, 24f, GlassDrawable.Kind.PANEL)
        glass(adjustPanel, 26f, GlassDrawable.Kind.PANEL)
        glass(statusText, 22f, GlassDrawable.Kind.PANEL)
        glass(liveBadge, 18f, GlassDrawable.Kind.PANEL)
        glass(findViewById(R.id.modeTrack), 24f, GlassDrawable.Kind.CHIP)
        glass(modeBubble, 20f, GlassDrawable.Kind.CHIP)
        modeBubble.isSelected = true

        listOf(
            flashButton, liveButton, stabButton, focusButton, exposureButton, settingsButton,
            switchButton, pauseButton, galleryButton, shutter,
            findViewById<View>(R.id.grantButton), findViewById<View>(R.id.openSettingsButton)
        ).forEach {
            glass(it, 40f, GlassDrawable.Kind.CHIP)
            it.setLiquidPress(look.animate)
        }
        // Thumbnail menutupi latar, jadi kilau tepinya digambar lagi di atasnya.
        galleryButton.foreground =
            GlassDrawable(resources.displayMetrics.density, 40f, look, GlassDrawable.Kind.RIM)
        for (i in 0 until zoomButtons.childCount) styleZoomButton(zoomButtons.getChildAt(i))

        if (!look.animate) {
            livePulse?.cancel()
            livePulse = null
            liveBadge.alpha = 1f
        }
    }

    private fun glass(view: View, radiusDp: Float, kind: GlassDrawable.Kind) {
        view.background = GlassDrawable(resources.displayMetrics.density, radiusDp, look, kind)
    }

    private fun styleZoomButton(button: View) {
        glass(button, 20f, GlassDrawable.Kind.BUBBLE)
        button.setLiquidPress(look.animate)
    }

    private fun moveModeBubble(video: Boolean) {
        val target = if (video) 96f * resources.displayMetrics.density else 0f
        if (target == modeBubbleTarget) return
        val first = modeBubbleTarget < 0f
        modeBubbleTarget = target
        modeBubble.animate().cancel()
        if (first || !look.animate) {
            modeBubble.translationX = target
        } else {
            modeBubble.animate().translationX(target)
                .setInterpolator(OvershootInterpolator(1.4f)).setDuration(320).start()
        }
    }

    private fun onUserSeek(block: (Int) -> Unit) = object : SeekBar.OnSeekBarChangeListener {
        override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
            if (fromUser) block(progress)
        }

        override fun onStartTrackingTouch(bar: SeekBar) = Unit
        override fun onStopTrackingTouch(bar: SeekBar) = Unit
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupGestures() {
        var multiTouch = false
        val pinch = ScaleGestureDetector(
            this,
            object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                override fun onScale(detector: ScaleGestureDetector): Boolean {
                    val current = zoomState?.zoomRatio ?: return false
                    engine.setZoom(current * detector.scaleFactor)
                    return true
                }
            }
        )
        previewView.setOnTouchListener { _, event ->
            pinch.onTouchEvent(event)
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> multiTouch = false
                MotionEvent.ACTION_POINTER_DOWN -> multiTouch = true
                MotionEvent.ACTION_UP -> if (!multiTouch) focusAt(event.x, event.y)
            }
            true
        }
    }

    private fun focusAt(x: Float, y: Float) {
        if (manualFocus != null) return
        val accepted = engine.focusAt(x, y) { success ->
            focusRing.alpha = if (success) 1f else 0.35f
            focusRing.animate().alpha(0f).setStartDelay(600).setDuration(250).start()
        }
        if (!accepted) return
        focusRing.animate().cancel()
        focusRing.x = previewView.x + x - focusRing.width / 2f
        focusRing.y = previewView.y + y - focusRing.height / 2f
        focusRing.alpha = 1f
        focusRing.scaleX = 1.3f
        focusRing.scaleY = 1.3f
        focusRing.visibility = View.VISIBLE
        focusRing.animate().scaleX(1f).scaleY(1f).setStartDelay(0).setDuration(180).start()
    }

    private fun selectMode(mode: CaptureMode) {
        if (engine.isRecording || photoPending) return
        cancelCountdown()
        resetAdjustments()
        engine.switchMode(mode)
        updateUi()
    }

    private fun onShutter() {
        if (engine.mode == CaptureMode.VIDEO) {
            if (engine.isRecording) engine.stopRecording() else startVideo()
            return
        }
        if (countdown != null) {
            cancelCountdown()
            return
        }
        if (capturing) return
        val seconds = settings.timerSeconds
        if (seconds == 0) {
            capture()
            return
        }
        countdownText.visibility = View.VISIBLE
        countdown = object : CountDownTimer(seconds * 1000L, 200L) {
            override fun onTick(left: Long) {
                countdownText.text = ((left + 999) / 1000).toString()
            }

            override fun onFinish() {
                cancelCountdown()
                capture()
            }
        }.start()
    }

    private fun cancelCountdown() {
        countdown?.cancel()
        countdown = null
        countdownText.visibility = View.GONE
    }

    private fun capture() {
        capturing = true
        photoPending = true
        shutter.isEnabled = false
        shutterFlash.alpha = 0.8f
        shutterFlash.animate().alpha(0f).setDuration(220).start()
        engine.takePhoto()
    }

    private fun startVideo() {
        val wantsAudio = settings.audio
        if (wantsAudio && !Permissions.granted(this, Manifest.permission.RECORD_AUDIO)) {
            micPermission.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        val error = engine.startRecording(wantsAudio)
        if (error != null) toast(error)
        updateUi()
    }

    override fun onRecordingEvent(event: VideoRecordEvent) {
        when (event) {
            is VideoRecordEvent.Start -> {
                paused = false
                window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                recordTime.visibility = View.VISIBLE
            }
            is VideoRecordEvent.Pause -> paused = true
            is VideoRecordEvent.Resume -> paused = false
            is VideoRecordEvent.Finalize -> {
                paused = false
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                recordTime.visibility = View.GONE
                val uri = event.outputResults.outputUri
                // Beberapa error (penyimpanan penuh, aplikasi ditutup) tetap menghasilkan file valid.
                val usable = uri != Uri.EMPTY && event.error != VideoRecordEvent.Finalize.ERROR_NO_VALID_DATA
                if (usable) loadThumbnail()
                toast(
                    when (event.error) {
                        VideoRecordEvent.Finalize.ERROR_NONE -> "Video disimpan"
                        VideoRecordEvent.Finalize.ERROR_INSUFFICIENT_STORAGE -> "Penyimpanan penuh. Rekaman dihentikan."
                        VideoRecordEvent.Finalize.ERROR_SOURCE_INACTIVE -> "Rekaman dihentikan karena kamera tidak aktif."
                        VideoRecordEvent.Finalize.ERROR_NO_VALID_DATA -> "Rekaman terlalu singkat, tidak disimpan."
                        else -> "Rekaman berhenti karena kesalahan."
                    }
                )
            }
        }
        if (event !is VideoRecordEvent.Finalize) {
            val time = Format.duration(event.recordingStats.recordedDurationNanos)
            val label = if (paused) getString(R.string.paused_time, time) else getString(R.string.rec_time, time)
            if (recordTime.text.toString() != label) recordTime.text = label
        }
        // Tombol hanya berubah saat keadaan rekaman berubah, bukan pada tiap laporan status.
        if (event is VideoRecordEvent.Start || event is VideoRecordEvent.Pause ||
            event is VideoRecordEvent.Resume || event is VideoRecordEvent.Finalize
        ) {
            updateUi()
        }
    }

    override fun onPhotoSaved(uri: Uri?) {
        photoPending = false
        finishCaptureIfIdle()
        loadThumbnail()
    }

    /** Shutter aktif lagi setelah foto tersimpan DAN klip selesai dikumpulkan. */
    private fun finishCaptureIfIdle() {
        if (photoPending || liveCollecting) return
        capturing = false
        shutter.isEnabled = true
    }

    override fun onLiveCollecting(collecting: Boolean) {
        liveCollecting = collecting
        livePulse?.cancel()
        livePulse = null
        liveBadge.alpha = 1f
        if (collecting) {
            liveBadge.visibility = View.VISIBLE
            if (look.animate) livePulse = ObjectAnimator.ofFloat(liveBadge, View.ALPHA, 1f, 0.35f).apply {
                duration = 500
                repeatCount = ValueAnimator.INFINITE
                repeatMode = ValueAnimator.REVERSE
                start()
            }
        } else {
            liveBadge.visibility = View.GONE
            finishCaptureIfIdle()
        }
    }

    override fun onLiveResult(result: LiveResult) {
        when (result) {
            LiveResult.SAVED -> loadThumbnail()
            LiveResult.SAVED_NO_AUDIO -> {
                loadThumbnail()
                if (settings.liveAudio) toast(getString(R.string.live_no_audio))
            }
            LiveResult.SAVED_UNPACKED -> {
                loadThumbnail()
                toast(getString(R.string.live_unpacked))
            }
            LiveResult.STILL_SCENE -> toast(getString(R.string.live_still))
            LiveResult.FAILED -> toast(getString(R.string.live_failed))
        }
    }

    override fun onLiveReduced() {
        toast(getString(R.string.live_reduced))
    }

    override fun onLiveUnavailable() {
        toast(getString(R.string.live_unavailable))
        updateUi()
    }

    override fun onStabilizationChanged() {
        toast(getString(R.string.stab_changed))
        updateUi()
        settingsPanel.refresh()
    }

    override fun onPhotoFailed(message: String) {
        photoPending = false
        finishCaptureIfIdle()
        toast(message)
    }

    override fun onCameraReady(caps: CameraCapabilities) {
        finishCaptureIfIdle()
        statusText.visibility = View.GONE
        val portraitRatio = if (engine.mode == CaptureMode.VIDEO) 16f / 9f else {
            val parts = settings.photoSize(engine.front).split("x").mapNotNull { it.toFloatOrNull() }
            if (parts.size == 2 && parts[0] / parts[1] > 1.55f) 16f / 9f else 4f / 3f
        }
        grid.contentRatio = portraitRatio
        zoomState = null
        zoomStops = emptyList()
        zoomButtons.removeAllViews()
        engine.camera?.cameraInfo?.zoomState?.value?.let { onZoomChanged(it) }
        updateUi()
        settingsPanel.refresh()
    }

    /** Tombol zoom hanya dibuat untuk rasio yang benar-benar dilaporkan hardware. */
    override fun onZoomChanged(state: ZoomState) {
        zoomState = state
        val stops = buildList {
            if (state.minZoomRatio < 0.95f) add(state.minZoomRatio)
            listOf(1f, 2f, 5f).forEach {
                if (it >= state.minZoomRatio && it <= state.maxZoomRatio) add(it)
            }
        }
        if (stops != zoomStops) {
            zoomStops = stops
            zoomButtons.removeAllViews()
            stops.forEach { stop ->
                val button = layoutInflater.inflate(R.layout.zoom_button, zoomButtons, false) as TextView
                button.setOnClickListener { engine.setZoom(stop) }
                styleZoomButton(button)
                zoomButtons.addView(button)
            }
        }
        val active = zoomStops.indexOfLast { state.zoomRatio >= it - 0.05f }.coerceAtLeast(0)
        zoomStops.forEachIndexed { i, stop ->
            val button = zoomButtons.getChildAt(i) as? TextView ?: return@forEachIndexed
            val current = i == active && abs(state.zoomRatio - stop) > 0.05f
            val label = Format.zoom(if (current) state.zoomRatio else stop)
            if (button.text.toString() != label) button.text = label
            button.isSelected = i == active
        }
        val zoomable = state.maxZoomRatio > state.minZoomRatio
        zoomSlider.visibility = if (zoomable) View.VISIBLE else View.GONE
        // Posisi slider tidak ditimpa selagi digeser pengguna.
        if (zoomable && !zoomSlider.isPressed) {
            val t = ln(state.zoomRatio / state.minZoomRatio) / ln(state.maxZoomRatio / state.minZoomRatio)
            zoomSlider.progress = (t * zoomSlider.max).roundToInt()
        }
    }

    override fun onCameraError(message: String) {
        photoPending = false
        finishCaptureIfIdle()
        statusText.text = message
        statusText.visibility = View.VISIBLE
    }

    override fun onCameraOpen() {
        statusText.visibility = View.GONE
    }

    private fun toggleAdjust(target: Adjust) {
        val camera = engine.camera ?: return
        if (adjusting == target) {
            // Menutup panel fokus mengembalikan autofocus.
            if (target == Adjust.FOCUS) {
                manualFocus = null
                engine.setManualFocus(null)
            }
            adjusting = Adjust.NONE
        } else {
            if (adjusting == Adjust.FOCUS) {
                manualFocus = null
                engine.setManualFocus(null)
            }
            adjusting = target
            if (target == Adjust.EXPOSURE) {
                val state = camera.cameraInfo.exposureState
                val range = state.exposureCompensationRange
                adjustSlider.max = range.upper - range.lower
                adjustSlider.progress = state.exposureCompensationIndex - range.lower
                showExposureValue(state.exposureCompensationIndex * state.exposureCompensationStep.toFloat())
            } else {
                adjustSlider.max = 1000
                adjustSlider.progress = 0
                manualFocus = 0f
                engine.setManualFocus(0f)
                adjustLabel.text = getString(R.string.manual_focus)
            }
        }
        updateUi()
    }

    private fun showExposureValue(ev: Float) {
        adjustLabel.text = getString(R.string.exposure_value, ev)
    }

    /** Dipanggil sebelum kamera diikat ulang: nilai penyesuaian lama tidak berlaku lagi. */
    private fun resetAdjustments() {
        if (manualFocus != null) engine.setManualFocus(null)
        manualFocus = null
        adjusting = Adjust.NONE
    }

    private fun updateUi() {
        val video = engine.mode == CaptureMode.VIDEO
        val recording = engine.isRecording
        val caps = engine.capabilities

        flashButton.visibility = if (caps.hasFlash) View.VISIBLE else View.GONE
        // Label pendek di layar; pembaca layar tetap mendapat nama lengkapnya.
        val (shortLabel, fullLabel) = when {
            video && engine.torchOn -> R.string.state_on to R.string.torch_on
            video -> R.string.state_off to R.string.torch_off
            engine.flashMode == ImageCapture.FLASH_MODE_ON -> R.string.state_on to R.string.flash_on
            engine.flashMode == ImageCapture.FLASH_MODE_AUTO -> R.string.state_auto to R.string.flash_auto
            else -> R.string.state_off to R.string.flash_off
        }
        flashButton.text = getString(shortLabel)
        flashButton.contentDescription = getString(fullLabel)
        flashButton.isSelected = shortLabel != R.string.state_off
        val stabChoices = Stabilization.choices(caps.videoStabilization, caps.previewStabilization)
        stabButton.visibility = if (video && stabChoices.isNotEmpty()) View.VISIBLE else View.GONE
        val stabPreference = Stabilization.effectivePreference(
            settings.stabilization, caps.videoStabilization, caps.previewStabilization
        )
        stabButton.text = getString(
            when {
                stabPreference == Stabilization.PREF_OFF -> R.string.stab_off
                // Pilihan pengguna ada, tetapi kamera menolaknya di sesi ini.
                engine.activeStabilization == StabilizationMode.OFF -> R.string.stab_off
                stabPreference == Stabilization.PREF_STANDARD -> R.string.stab_standard
                stabPreference == Stabilization.PREF_ENHANCED &&
                    engine.activeStabilization == StabilizationMode.ENHANCED -> R.string.stab_enhanced
                stabPreference == Stabilization.PREF_ENHANCED -> R.string.stab_standard
                else -> R.string.stab_auto
            }
        )
        stabButton.isSelected = engine.activeStabilization != StabilizationMode.OFF
        stabButton.isEnabled = !recording
        liveButton.visibility = if (!video && engine.liveAvailable) View.VISIBLE else View.GONE
        liveButton.text = getString(
            when (settings.liveMode) {
                1 -> R.string.live_on
                2 -> R.string.live_auto
                else -> R.string.live_off
            }
        )
        liveButton.isSelected = settings.liveMode != 0
        val exposure = engine.camera?.cameraInfo?.exposureState?.isExposureCompensationSupported == true
        exposureButton.visibility = if (exposure) View.VISIBLE else View.GONE
        focusButton.visibility = if (caps.minFocusDistance > 0f) View.VISIBLE else View.GONE
        focusButton.text = getString(if (manualFocus != null) R.string.focus_manual else R.string.focus_auto)
        focusButton.isSelected = manualFocus != null
        exposureButton.isSelected = adjusting == Adjust.EXPOSURE
        adjustPanel.visibility = if (adjusting == Adjust.NONE) View.GONE else View.VISIBLE

        settingsButton.visibility = if (recording) View.INVISIBLE else View.VISIBLE
        switchButton.visibility = if (recording) View.GONE else View.VISIBLE
        pauseButton.visibility = if (recording) View.VISIBLE else View.GONE
        pauseButton.text = getString(if (paused) R.string.resume else R.string.pause)
        galleryButton.isEnabled = !recording
        modePhoto.isSelected = !video
        modeVideo.isSelected = video
        modePhoto.isEnabled = !recording
        modeVideo.isEnabled = !recording
        findViewById<View>(R.id.modeTrack).alpha = if (recording) 0.4f else 1f
        moveModeBubble(video)
        shutter.setImageResource(
            when {
                recording -> R.drawable.shutter_stop
                video -> R.drawable.shutter_video
                else -> R.drawable.shutter_photo
            }
        )
        shutter.contentDescription = getString(
            when {
                recording -> R.string.stop_recording
                video -> R.string.start_recording
                else -> R.string.take_photo
            }
        )
    }

    /** Selalu membaca MediaStore agar thumbnail tetap benar setelah file dihapus. */
    private fun loadThumbnail() {
        val app = applicationContext
        thumbnailJob?.cancel()
        thumbnailJob = lifecycleScope.launch {
            val bitmap = withContext(Dispatchers.IO) {
                runCatching { MediaRepository.latest(app) }.getOrNull()
                    ?.let { Images.thumbnail(app, it.uri, 192) }
            }
            galleryButton.setImageBitmap(bitmap)
        }
    }

    /** Tombol volume berfungsi sebagai shutter. */
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val volume = keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN
        if (volume && permissionPanel.visibility != View.VISIBLE && !settingsPanel.isOpen) {
            if (event.repeatCount == 0 && shutter.isEnabled) onShutter()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun haptic(view: View) {
        if (settings.haptic) view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
}
