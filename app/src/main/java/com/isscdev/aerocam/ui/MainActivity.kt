package com.isscdev.aerocam.ui

import android.Manifest
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.CountDownTimer
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.OrientationEventListener
import android.view.ScaleGestureDetector
import android.view.Surface
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.Button
import android.widget.FrameLayout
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
import com.isscdev.aerocam.camera.PhotoFilter
import com.isscdev.aerocam.camera.Lenses
import com.isscdev.aerocam.camera.PhotoRatio
import com.isscdev.aerocam.camera.ZoomStop
import com.isscdev.aerocam.diagnostics.CrashLog
import com.isscdev.aerocam.diagnostics.ReportActivity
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
import java.util.Locale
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
    private lateinit var flashButton: CameraToggle
    private lateinit var ratioButton: CameraToggle
    private lateinit var toolsButton: CameraToggle
    private lateinit var timerButton: Button
    private lateinit var gridButton: Button
    private lateinit var toolTray: View
    private lateinit var adjustDone: Button
    private lateinit var popup: TogglePopup
    private var toolsOpen = false
    private var zoomSliderOpen = false
    private var zoomHintShown = false
    private var statusInset = 0
    private var navigationInset = 0
    /** Batas bawah bar atas dan tepi atas area 4:3, diukur dari atas layar. */
    private var barBottom = 0
    private var frameTop = 0
    private lateinit var focusButton: Button
    private lateinit var stabButton: Button
    private lateinit var exposureButton: Button
    private lateinit var settingsButton: CameraToggle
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
    private lateinit var modeCinema: TextView
    private lateinit var filterButton: Button
    private var appliedFilter: PhotoFilter? = null
    private lateinit var permissionPanel: View

    private var countdown: CountDownTimer? = null
    private var capturing = false
    private var photoPending = false
    private var liveCollecting = false
    private var livePulse: ObjectAnimator? = null
    private lateinit var liveButton: CameraToggle
    private lateinit var liveBadge: TextView
    private var thumbnailJob: Job? = null
    private var paused = false
    private var started = false
    private var zoomState: ZoomState? = null
    private var zoomStops: List<ZoomStop> = emptyList()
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

    /** Tombol Back menutup baris alat atau penggeser lebih dulu. */
    private val trayBack = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            if (adjusting != Adjust.NONE) toggleAdjust(adjusting)
            toolsOpen = false
            updateUi()
        }
    }

    private val panelHost = object : SettingsPanel.Host {
        override fun categories(): List<SettingCategory> = SettingsMenu(settings).build(
            CameraSnapshot(
                engine.capabilities, engine.front, engine.liveAvailable,
                engine.widePhoto, engine.activeLiveSize,
                if (engine.recordsVideo) engine.activeStabilization else null,
                engine.lensId, engine.lensSummary, engine.photoRatio, engine.photoRatios
            ),
            storage.freeBytes(),
            ::openGallery,
            CrashLog.appVersion(this@MainActivity),
            ::openReport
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
        // Filter pada preview memakai lapisan warna pada TextureView, yang hanya dipakai mode ini.
        previewView.implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        // Daftar codec dibaca di background sambil penyedia kamera disiapkan.
        Thread({ LiveFrameEncoder.warmUp() }, "codec-warmup").start()
        storage = MediaStorage(this)
        engine = CameraEngine(this, previewView, settings, storage, this)
        // Yang didaftarkan terakhir ditangani lebih dulu: panel pengaturan di atas baris alat.
        onBackPressedDispatcher.addCallback(this, trayBack)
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
        if (CrashLog.consumeUnseen(this)) {
            Toast.makeText(this, R.string.crash_notice, Toast.LENGTH_LONG).show()
        }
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
        ratioButton = findViewById(R.id.ratioButton)
        toolsButton = findViewById(R.id.toolsButton)
        timerButton = findViewById(R.id.timerButton)
        gridButton = findViewById(R.id.gridButton)
        toolTray = findViewById(R.id.toolTray)
        adjustDone = findViewById(R.id.adjustDone)
        popup = findViewById(R.id.popup)
        flashButton.setIcon(R.drawable.ic_flash)
        findViewById<CameraToggle>(R.id.liveButton).setIcon(R.drawable.ic_motion)
        toolsButton.setIcon(R.drawable.ic_tools)
        findViewById<CameraToggle>(R.id.settingsButton).setIcon(R.drawable.ic_settings)
        // Bingkai preview dihitung ulang saat ukuran layar berubah.
        val root = previewView.parent as View
        root.addOnLayoutChangeListener { _, l, t, r, b, oldL, oldT, oldR, oldB ->
            if (r - l != oldR - oldL || b - t != oldB - oldT) root.post { applyFrame() }
        }
        findViewById<View>(R.id.modeTrack).addOnLayoutChangeListener { view, l, _, r, _, oldL, _, oldR, _ ->
            if (r - l != oldR - oldL) view.post {
                modeBubbleTarget = -1f
                moveModeBubble(engine.mode)
            }
        }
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
        modeCinema = findViewById(R.id.modeCinema)
        filterButton = findViewById(R.id.filterButton)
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
            statusInset = bars.top
            navigationInset = bars.bottom
            view.post { applyFrame() }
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
            spin(it, 380)
            cancelCountdown()
            resetAdjustments()
            closeOverlays()
            engine.flipCamera()
        }
        modePhoto.setOnClickListener { selectMode(CaptureMode.PHOTO) }
        modeVideo.setOnClickListener { selectMode(CaptureMode.VIDEO) }
        modeCinema.setOnClickListener { selectMode(CaptureMode.CINEMA) }
        filterButton.setOnClickListener {
            if (capturing || countdown != null) return@setOnClickListener
            haptic(it)
            val before = settings.photoFilter
            val chosen = PhotoFilter.next(before)
            settings.photoFilter = chosen
            // Live bergantung pada ada-tidaknya filter, jadi sesi kamera disesuaikan.
            if (settings.liveMode != 0 && before.isNone != chosen.isNone) engine.bind()
            updateUi()
            showPopup(getString(R.string.filter_title, filterName(chosen)), !chosen.isNone)
        }
        flashButton.setOnClickListener {
            haptic(it)
            engine.cycleFlash()
            updateUi()
            showFlashPopup()
        }
        liveButton.setOnClickListener {
            if (capturing || countdown != null) return@setOnClickListener
            haptic(it)
            if (!settings.photoFilter.isNone || settings.stampOn) {
                showPopup(getString(R.string.filter_live_paused), false)
                return@setOnClickListener
            }
            settings.liveMode = (settings.liveMode + 1) % 3
            resetAdjustments()
            engine.bind()
            updateUi()
            ensureLiveMic()
            // Jika kamera menolak Live, pesan penolakan sudah ditampilkan.
            if (engine.liveAvailable) showLivePopup()
        }
        ratioButton.setOnClickListener {
            if (capturing || countdown != null || engine.isRecording) return@setOnClickListener
            haptic(it)
            val wanted = PhotoRatio.next(engine.photoRatio, engine.photoRatios)
            settings.photoRatio = wanted
            resetAdjustments()
            engine.bind()
            updateUi()
            // Jika kamera menolak rasio itu, engine sudah kembali ke rasio lain.
            if (engine.photoRatio == wanted) showRatioPopup(wanted)
        }
        toolsButton.setOnClickListener {
            haptic(it)
            // Menutup panel penyesuaian dulu supaya tidak bertumpuk dengan baris alat.
            if (adjusting != Adjust.NONE) toggleAdjust(adjusting)
            toolsOpen = !toolsOpen
            zoomSliderOpen = false
            popup.dismiss()
            updateUi()
        }
        timerButton.setOnClickListener {
            if (countdown != null) return@setOnClickListener
            haptic(it)
            val choices = listOf(0, 3, 10)
            val seconds = choices[(choices.indexOf(settings.timerSeconds) + 1) % choices.size]
            settings.timerSeconds = seconds
            updateUi()
            val title = if (seconds == 0) getString(R.string.timer_off_title)
            else getString(R.string.timer_on_title, seconds)
            showPopup(title, seconds != 0)
        }
        gridButton.setOnClickListener {
            haptic(it)
            settings.grid = !settings.grid
            grid.visibility = if (settings.grid) View.VISIBLE else View.GONE
            updateUi()
            showPopup(
                getString(if (settings.grid) R.string.grid_on_title else R.string.grid_off_title),
                settings.grid
            )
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
            showPopup(
                getString(R.string.stab_title, stabilizationValue()),
                engine.activeStabilization != StabilizationMode.OFF
            )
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
        adjustDone.setOnClickListener { toggleAdjust(adjusting) }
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

    private fun openReport() {
        startActivity(Intent(this, ReportActivity::class.java))
    }

    private fun openGallery() {
        startActivity(Intent(this, GalleryActivity::class.java))
    }

    private fun openSettings() {
        // Kamera tidak boleh diikat ulang saat foto atau klip Live masih diproses.
        if (capturing || engine.isRecording) return
        cancelCountdown()
        resetAdjustments()
        closeOverlays()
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

        glass(findViewById(R.id.topBar), 24f, GlassDrawable.Kind.CHIP)
        glass(zoomButtons, 20f, GlassDrawable.Kind.CHIP)
        glass(findViewById(R.id.modeTrack), 20f, GlassDrawable.Kind.CHIP)
        glass(modeBubble, 17f, GlassDrawable.Kind.PILL)
        glass(toolTray, 26f, GlassDrawable.Kind.PANEL)
        glass(adjustPanel, 26f, GlassDrawable.Kind.PANEL)
        glass(statusText, 22f, GlassDrawable.Kind.PANEL)
        glass(liveBadge, 16f, GlassDrawable.Kind.PANEL)

        listOf(
            adjustDone, switchButton, pauseButton, galleryButton,
            findViewById<View>(R.id.grantButton), findViewById<View>(R.id.openSettingsButton)
        ).forEach {
            glass(it, 41f, GlassDrawable.Kind.CHIP)
            it.setLiquidPress(look.animate)
        }
        // Petak alat hanya diberi kaca saat aktif atau ditekan.
        listOf(timerButton, gridButton, exposureButton, focusButton, filterButton, stabButton).forEach {
            glass(it, 22f, GlassDrawable.Kind.BUBBLE)
            it.setLiquidPress(look.animate)
        }
        // Ikon di dalam bar atas dan shutter tidak diberi latar sendiri.
        listOf(flashButton, liveButton, ratioButton, toolsButton, settingsButton, shutter).forEach {
            it.setLiquidPress(look.animate)
        }
        // Thumbnail menutupi latar, jadi kilau tepinya digambar lagi di atasnya.
        galleryButton.foreground =
            GlassDrawable(resources.displayMetrics.density, 41f, look, GlassDrawable.Kind.RIM)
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
        glass(button, 18f, GlassDrawable.Kind.LENS)
        button.setLiquidPress(look.animate)
    }

    /** Mode yang tampil di pemilih, urut dari kiri ke kanan. */
    private fun modeCells(): List<CaptureMode> =
        listOfNotNull(CaptureMode.CINEMA.takeIf { engine.cinemaAvailable }, CaptureMode.VIDEO, CaptureMode.PHOTO)

    private fun moveModeBubble(mode: CaptureMode) {
        val track = findViewById<View>(R.id.modeTrack)
        val cells = modeCells()
        val cell = (track.width - track.paddingLeft - track.paddingRight) / cells.size
        // Sebelum layout selesai lebarnya belum diketahui; listener layout memanggil lagi.
        if (cell <= 0) return
        val params = modeBubble.layoutParams
        if (params.width != cell) {
            params.width = cell
            modeBubble.layoutParams = params
        }
        val target = (cell * cells.indexOf(mode).coerceAtLeast(0)).toFloat()
        if (target == modeBubbleTarget) return
        val first = modeBubbleTarget < 0f
        modeBubbleTarget = target
        modeBubble.animate().cancel()
        if (first || !look.animate) {
            modeBubble.translationX = target
        } else {
            modeBubble.animate().translationX(target)
                .setInterpolator(OvershootInterpolator(1.2f)).setDuration(260).start()
            // Gelembung melar sebentar selagi bergeser, seperti cairan.
            ObjectAnimator.ofFloat(modeBubble, View.SCALE_X, 1f, 1.14f, 1f).setDuration(260).start()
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
        var downX = 0f
        var downY = 0f
        val tapSlop = ViewConfiguration.get(this).scaledTouchSlop * 2
        val swipeDistance = 64 * resources.displayMetrics.density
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
                MotionEvent.ACTION_DOWN -> {
                    multiTouch = false
                    downX = event.x
                    downY = event.y
                }
                MotionEvent.ACTION_POINTER_DOWN -> multiTouch = true
                MotionEvent.ACTION_UP -> if (!multiTouch) {
                    val dx = event.x - downX
                    val dy = event.y - downY
                    val quick = event.eventTime - event.downTime < SWIPE_MS
                    if (quick && abs(dx) > swipeDistance && abs(dx) > abs(dy) * 2) {
                        // Urutan di layar: Sinematik, Video, Foto. Geser ke kiri menuju Foto.
                        val cells = modeCells()
                        val index = cells.indexOf(engine.mode) + if (dx < 0) 1 else -1
                        cells.getOrNull(index)?.let { selectMode(it) }
                    } else if (abs(dx) <= tapSlop && abs(dy) <= tapSlop) {
                        onPreviewTap(event.x, event.y)
                    }
                }
            }
            true
        }
    }

    private fun onPreviewTap(x: Float, y: Float) {
        if (!toolsOpen) {
            focusAt(x, y)
            return
        }
        toolsOpen = false
        popup.dismiss()
        updateUi()
    }

    private fun spin(view: View, millis: Long) {
        if (!look.animate) return
        ObjectAnimator.ofFloat(view, View.ROTATION, 0f, 360f).apply {
            duration = millis
            interpolator = DecelerateInterpolator()
            start()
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
        closeOverlays()
        engine.switchMode(mode)
        updateUi()
        if (engine.mode == CaptureMode.CINEMA) {
            val fps = engine.cinemaFps
            showPopup(
                if (fps != null) getString(R.string.cinema_title_fps, fps) else getString(R.string.cinema_title),
                true
            )
        }
    }

    private fun onShutter() {
        popup.dismiss()
        if (toolsOpen) {
            toolsOpen = false
            updateUi()
        }
        if (engine.recordsVideo) {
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
        // Cincin shutter berputar sekali, seperti hembusan angin.
        spin(shutter, 520)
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
        applyFrame()
        // Kamera bisa mengirim data zoom sebelum fungsi ini dipanggil; datanya jangan dibuang.
        val latest = engine.camera?.cameraInfo?.zoomState?.value ?: zoomState
        zoomStops = emptyList()
        zoomButtons.removeAllViews()
        latest?.let { onZoomChanged(it) }
        updateUi()
        settingsPanel.refresh()
        controls.removeCallbacks(zoomCheck)
        controls.postDelayed(zoomCheck, 700)
    }

    /** Jaring pengaman: jika tombol zoom masih kosong sesaat setelah kamera siap, bangun ulang. */
    private val zoomCheck = Runnable {
        if (zoomStops.isNotEmpty() || isFinishing || isDestroyed) return@Runnable
        val state = engine.camera?.cameraInfo?.zoomState?.value
        if (state != null) {
            onZoomChanged(state)
            updateUi()
        } else {
            CrashLog.note(this, "Tombol zoom kosong: kamera belum memberi data zoom", null)
        }
    }

    private fun onZoomStop(view: View, stop: ZoomStop) {
        if (stop.lensId == engine.lensId) {
            val current = zoomState?.zoomRatio
            if (view.isSelected && current != null && abs(current - stop.zoom) <= 0.05f) {
                // Mengetuk angka yang sudah aktif membuka atau menutup penggeser zoom.
                zoomSliderOpen = !zoomSliderOpen
                popup.dismiss()
                updateZoomSlider()
            } else {
                engine.setZoom(stop.zoom)
                if (!zoomHintShown) {
                    zoomHintShown = true
                    showPopup(getString(R.string.zoom_hint), false, aboveZoomTop())
                }
            }
            return
        }
        if (engine.isRecording) {
            toast(getString(R.string.lens_recording))
            return
        }
        // Mengganti lensa mengikat ulang kamera, jadi tunggu foto selesai diproses.
        if (capturing || countdown != null) return
        haptic(view)
        resetAdjustments()
        engine.selectLens(stop.lensId, stop.zoom)
        updateUi()
    }

    override fun onCinemaUnavailable() {
        toast(getString(R.string.cinema_unavailable))
        applyFrame()
        updateUi()
    }

    override fun onFilterNotApplied(memory: Boolean) {
        toast(getString(if (memory) R.string.filter_memory else R.string.filter_failed))
    }

    override fun onRatioUnavailable() {
        toast(getString(R.string.ratio_unavailable))
        applyFrame()
        updateUi()
        settingsPanel.refresh()
    }

    /** Preview, grid, sudut, dan kilatan shutter menempati bingkai yang sama sesuai rasio aktif. */
    private fun applyFrame() {
        val root = previewView.parent as View
        if (root.width <= 0 || root.height <= 0) return
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
        barBottom = statusInset + dp(10 + 48)

        val dock = findViewById<View>(R.id.dock)
        val margin = dp(Placement.bottomMargin((root.height / density).toInt()))
        // Di layar lebar (tablet) kontrol bawah tidak direntangkan.
        val width = if (root.width > dp(440)) dp(440) else ViewGroup.LayoutParams.MATCH_PARENT
        val dockParams = dock.layoutParams as ViewGroup.MarginLayoutParams
        if (dockParams.width != width || dockParams.bottomMargin != margin) {
            dockParams.width = width
            dockParams.bottomMargin = margin
            dock.layoutParams = dockParams
        }

        // Tepi atas pemilih mode: tinggi shutter 84 + jarak 12 + pemilih 40.
        val modeTop = root.height - navigationInset - margin - dp(136)
        val top = barBottom + dp(8)
        val bottom = modeTop - dp(8)
        val frame = Placement.preview(root.width, root.height, top, bottom, engine.framePortrait)
        grid.contentRatio = frame.height / frame.width.toFloat()
        listOf<View>(previewView, grid, shutterFlash, findViewById(R.id.corners)).forEach { view ->
            val params = view.layoutParams as FrameLayout.LayoutParams
            if (params.width != frame.width || params.height != frame.height ||
                params.leftMargin != frame.left || params.topMargin != frame.top
            ) {
                params.width = frame.width
                params.height = frame.height
                params.leftMargin = frame.left
                params.topMargin = frame.top
                view.layoutParams = params
            }
        }

        // Posisi lain mengikuti area 4:3 agar tidak melompat saat rasio diganti.
        val standard = Placement.preview(root.width, root.height, top, bottom, 4f / 3f)
        frameTop = standard.top
        // Kapsul zoom ditaruh di dalam tepi bawah gambar. Posisi asalnya 8 di atas pemilih mode.
        val zoomShift = minOf(0, standard.top + standard.height - dp(10) - bottom).toFloat()
        zoomButtons.translationY = zoomShift
        zoomSlider.translationY = zoomShift
        toolTray.translationY = (barBottom + dp(10) - statusInset).toFloat()
        val badgeTop = (maxOf(frameTop, top) + dp(14) - statusInset).toFloat()
        liveBadge.translationY = badgeTop
        recordTime.translationY = badgeTop
    }

    /** Popup diberi jarak dari bar atas, dan turun jika baris alat atau waktu rekam tampil. */
    private fun currentPopupTop(): Int {
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
        // Tinggi baris alat 68, ditambah sela di atas dan di bawahnya.
        if (toolsOpen) return barBottom + dp(10 + 68 + 16)
        val base = maxOf(frameTop, barBottom + dp(8)) + dp(18)
        return if (engine.isRecording) base + dp(40) else base
    }

    private fun closeOverlays() {
        toolsOpen = false
        zoomSliderOpen = false
        popup.dismiss()
    }

    private fun showPopup(message: String, active: Boolean, top: Int = currentPopupTop()) {
        popup.show(message, active, look, top)
    }

    /** Posisi popup tepat di atas deretan angka zoom. */
    private fun aboveZoomTop(): Int {
        val zoomAt = IntArray(2)
        val hostAt = IntArray(2)
        zoomButtons.getLocationInWindow(zoomAt)
        controls.getLocationInWindow(hostAt)
        return zoomAt[1] - hostAt[1] - (42 * resources.displayMetrics.density).toInt()
    }

    private fun showFlashPopup() {
        if (engine.recordsVideo) {
            val on = engine.torchOn
            showPopup(getString(if (on) R.string.torch_on else R.string.torch_off), on)
            return
        }
        val title = when (engine.flashMode) {
            ImageCapture.FLASH_MODE_ON -> R.string.flash_on
            ImageCapture.FLASH_MODE_AUTO -> R.string.flash_auto
            else -> R.string.flash_off
        }
        showPopup(getString(title), engine.flashMode != ImageCapture.FLASH_MODE_OFF)
    }

    private fun showLivePopup() {
        val on = settings.liveMode != 0
        val title = getString(
            when (settings.liveMode) {
                1 -> R.string.live_on
                2 -> R.string.live_auto
                else -> R.string.live_off
            }
        )
        showPopup(title, on)
    }

    private fun showRatioPopup(ratio: PhotoRatio) {
        showPopup(getString(R.string.ratio_title, ratio.label), true)
    }

    private fun stabilizationValue(): String {
        val caps = engine.capabilities
        val preference = Stabilization.effectivePreference(
            settings.stabilization, caps.videoStabilization, caps.previewStabilization
        )
        return getString(
            when {
                preference == Stabilization.PREF_OFF -> R.string.value_off
                // Pilihan pengguna ada, tetapi kamera menolaknya di sesi ini.
                engine.activeStabilization == StabilizationMode.OFF -> R.string.value_off
                preference == Stabilization.PREF_STANDARD -> R.string.value_standard
                preference == Stabilization.PREF_ENHANCED &&
                    engine.activeStabilization == StabilizationMode.ENHANCED -> R.string.value_enhanced
                preference == Stabilization.PREF_ENHANCED -> R.string.value_standard
                else -> R.string.value_auto
            }
        )
    }

    private fun filterName(filter: PhotoFilter): String = getString(
        when (filter) {
            PhotoFilter.NONE -> R.string.filter_none
            PhotoFilter.DRAMATIC -> R.string.filter_dramatic
            PhotoFilter.WARM -> R.string.filter_warm
            PhotoFilter.COOL -> R.string.filter_cool
            PhotoFilter.MONO -> R.string.filter_mono
        }
    )

    /**
     * Preview memakai matriks warna yang sama dengan penyimpan foto. Lapisan hanya dipasang
     * saat filter aktif supaya tanpa filter tidak ada beban tambahan.
     */
    private fun applyPreviewFilter(filter: PhotoFilter) {
        if (filter == appliedFilter) return
        appliedFilter = filter
        if (filter.isNone) {
            previewView.setLayerType(View.LAYER_TYPE_NONE, null)
        } else {
            val paint = android.graphics.Paint().apply {
                colorFilter = android.graphics.ColorMatrixColorFilter(filter.matrix)
            }
            previewView.setLayerType(View.LAYER_TYPE_HARDWARE, paint)
        }
    }

    /** Teks petak alat: nama di baris atas, nilai berwarna di baris bawah. */
    private fun tile(button: Button, name: Int, value: String, active: Boolean) {
        val title = getString(name)
        val text = SpannableString("$title\n$value")
        text.setSpan(
            ForegroundColorSpan(getColor(R.color.accent)), title.length + 1, text.length,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        button.text = text
        button.isSelected = active
    }

    override fun onLensUnavailable() {
        toast(getString(R.string.lens_unavailable))
        updateUi()
        settingsPanel.refresh()
    }

    /** Tombol zoom hanya dibuat untuk rasio yang benar-benar dilaporkan hardware. */
    override fun onZoomChanged(state: ZoomState) {
        zoomState = state
        val stops = engine.zoomStops(state)
        if (stops != zoomStops) {
            zoomStops = stops
            zoomButtons.removeAllViews()
            stops.forEach { stop ->
                val button = layoutInflater.inflate(R.layout.zoom_button, zoomButtons, false) as TextView
                button.setOnClickListener { onZoomStop(it, stop) }
                if (stop.lensId != null) {
                    val name = if (stop.ratio < 1f) R.string.lens_ultrawide else R.string.lens_tele
                    button.contentDescription = getString(name, Format.zoom(stop.ratio))
                }
                styleZoomButton(button)
                zoomButtons.addView(button)
            }
        }
        val active = Lenses.activeIndex(zoomStops, engine.lensId, state.zoomRatio)
        // Angka di layar selalu relatif terhadap lensa utama.
        val shown = state.zoomRatio * engine.lensRatio
        zoomStops.forEachIndexed { i, stop ->
            val button = zoomButtons.getChildAt(i) as? TextView ?: return@forEachIndexed
            val current = i == active && abs(shown - stop.ratio) > 0.05f
            val number = Format.zoom(if (current) shown else stop.ratio).removeSuffix("x")
            val label = if (i == active) "$number\u00D7" else number
            if (button.text.toString() != label) button.text = label
            button.isSelected = i == active
        }
        updateZoomButtons()
        updateZoomSlider()
        val zoomable = state.maxZoomRatio > state.minZoomRatio
        // Posisi slider tidak ditimpa selagi digeser pengguna.
        if (zoomable && !zoomSlider.isPressed) {
            val t = ln(state.zoomRatio / state.minZoomRatio) / ln(state.maxZoomRatio / state.minZoomRatio)
            zoomSlider.progress = (t * zoomSlider.max).roundToInt()
        }
    }

    /** Kapsul disembunyikan saat kosong agar tidak tersisa latar kecil. */
    private fun updateZoomButtons() {
        zoomButtons.visibility =
            if (adjusting != Adjust.NONE || zoomStops.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun updateZoomSlider() {
        val state = zoomState
        val show = zoomSliderOpen && !toolsOpen && adjusting == Adjust.NONE &&
            state != null && state.maxZoomRatio > state.minZoomRatio
        zoomSlider.visibility = if (show) View.VISIBLE else View.GONE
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
            toolsOpen = false
            popup.dismiss()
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
        val video = engine.recordsVideo
        val recording = engine.isRecording
        val caps = engine.capabilities

        showTopButton(flashButton, caps.hasFlash)
        val flashLevel = when {
            video -> if (engine.torchOn) CameraToggle.Level.ON else CameraToggle.Level.OFF
            engine.flashMode == ImageCapture.FLASH_MODE_ON -> CameraToggle.Level.ON
            engine.flashMode == ImageCapture.FLASH_MODE_AUTO -> CameraToggle.Level.AUTO
            else -> CameraToggle.Level.OFF
        }
        flashButton.show(
            flashLevel,
            mark = if (flashLevel == CameraToggle.Level.AUTO) "A" else "",
            slashed = flashLevel == CameraToggle.Level.OFF
        )
        flashButton.contentDescription = getString(
            when {
                video && engine.torchOn -> R.string.torch_on
                video -> R.string.torch_off
                flashLevel == CameraToggle.Level.ON -> R.string.flash_on
                flashLevel == CameraToggle.Level.AUTO -> R.string.flash_auto
                else -> R.string.flash_off
            }
        )

        showTopButton(liveButton, !video && engine.liveAvailable)
        // Selama filter atau cap info dipakai Live dijeda, jadi tombolnya tampil mati.
        val liveShown = if (settings.photoFilter.isNone && !settings.stampOn) settings.liveMode else 0
        when (liveShown) {
            1 -> liveButton.show(CameraToggle.Level.ON)
            2 -> liveButton.show(CameraToggle.Level.AUTO, mark = "A")
            else -> liveButton.show(CameraToggle.Level.OFF)
        }
        liveButton.contentDescription = getString(
            when (liveShown) {
                1 -> R.string.live_on
                2 -> R.string.live_auto
                else -> R.string.live_off
            }
        )

        showTopButton(ratioButton, !video && engine.photoRatios.size > 1)
        ratioButton.show(CameraToggle.Level.OFF, label = engine.photoRatio.label)
        ratioButton.contentDescription = getString(R.string.ratio_button, engine.photoRatio.label)

        // Angka timer tetap terlihat walau baris alat ditutup.
        val timer = settings.timerSeconds
        toolsButton.show(
            if (toolsOpen) CameraToggle.Level.ON else CameraToggle.Level.OFF,
            mark = if (!video && timer > 0) timer.toString() else ""
        )
        toolsButton.contentDescription = getString(R.string.tools)

        timerButton.visibility = if (video) View.GONE else View.VISIBLE
        tile(
            timerButton, R.string.tool_timer,
            if (timer == 0) getString(R.string.value_off) else getString(R.string.value_seconds, timer),
            timer != 0
        )
        tile(
            gridButton, R.string.tool_grid,
            getString(if (settings.grid) R.string.value_on else R.string.value_off), settings.grid
        )
        val exposureState = engine.camera?.cameraInfo?.exposureState
        val exposure = exposureState?.isExposureCompensationSupported == true
        exposureButton.visibility = if (exposure) View.VISIBLE else View.GONE
        if (exposureState != null && exposure) {
            val ev = exposureState.exposureCompensationIndex * exposureState.exposureCompensationStep.toFloat()
            tile(
                exposureButton, R.string.tool_exposure, String.format(Locale.US, "%+.1f", ev),
                exposureState.exposureCompensationIndex != 0
            )
        }
        focusButton.visibility = if (caps.minFocusDistance > 0f) View.VISIBLE else View.GONE
        tile(
            focusButton, R.string.tool_focus,
            getString(if (manualFocus != null) R.string.value_manual else R.string.value_auto),
            manualFocus != null
        )
        filterButton.visibility = if (video) View.GONE else View.VISIBLE
        val filter = settings.photoFilter
        tile(filterButton, R.string.tool_filter, filterName(filter), !filter.isNone)
        applyPreviewFilter(if (video) PhotoFilter.NONE else filter)
        val stabChoices = Stabilization.choices(caps.videoStabilization, caps.previewStabilization)
        stabButton.visibility = if (video && stabChoices.isNotEmpty()) View.VISIBLE else View.GONE
        tile(
            stabButton, R.string.tool_stab, stabilizationValue(),
            engine.activeStabilization != StabilizationMode.OFF
        )
        stabButton.isEnabled = !recording

        toolTray.visibility = if (toolsOpen) View.VISIBLE else View.GONE
        adjustPanel.visibility = if (adjusting == Adjust.NONE) View.GONE else View.VISIBLE
        adjustDone.text = getString(
            if (adjusting == Adjust.FOCUS) R.string.adjust_autofocus else R.string.adjust_done
        )
        updateZoomButtons()
        updateZoomSlider()
        trayBack.isEnabled = toolsOpen || adjusting != Adjust.NONE

        showTopButton(settingsButton, !recording, keepSpace = true)
        switchButton.visibility = if (recording) View.GONE else View.VISIBLE
        pauseButton.visibility = if (recording) View.VISIBLE else View.GONE
        pauseButton.text = getString(if (paused) R.string.resume else R.string.pause)
        galleryButton.isEnabled = !recording
        val cinema = engine.mode == CaptureMode.CINEMA
        modePhoto.isSelected = !video
        modeVideo.isSelected = video && !cinema
        modeCinema.isSelected = cinema
        modePhoto.isEnabled = !recording
        modeVideo.isEnabled = !recording
        modeCinema.isEnabled = !recording
        modeCinema.visibility = if (engine.cinemaAvailable) View.VISIBLE else View.GONE
        val track = findViewById<View>(R.id.modeTrack)
        track.alpha = if (recording) 0.4f else 1f
        val trackWidth = ((if (engine.cinemaAvailable) 255 else 172) * resources.displayMetrics.density).toInt()
        if (track.layoutParams.width != trackWidth) {
            track.layoutParams = track.layoutParams.also { it.width = trackWidth }
        }
        moveModeBubble(engine.mode)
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

    /** Menyembunyikan wadah tombol agar tombol lain tersebar rata. */
    private fun showTopButton(button: View, visible: Boolean, keepSpace: Boolean = false) {
        val slot = button.parent as ViewGroup
        slot.visibility = when {
            visible -> View.VISIBLE
            keepSpace -> View.INVISIBLE
            else -> View.GONE
        }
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

    private companion object {
        /** Geseran yang lebih lama dari ini tidak dianggap mengganti mode. */
        const val SWIPE_MS = 500L
    }
}
