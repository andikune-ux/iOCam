package dev.andikune.iocams

import android.Manifest
import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.RectF
import android.graphics.Rect
import android.view.MotionEvent
import android.hardware.camera2.params.MeteringRectangle
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.TotalCaptureResult
import android.media.ImageReader
import android.media.MediaRecorder
import java.io.FileInputStream
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.HandlerThread
import android.provider.MediaStore
import android.provider.Settings
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.WindowManager
import android.util.Range
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * Standard JPEG camera implementation. This replaces the former JNI-backed
 * MotionCam capture path; no native library is loaded by this Activity.
 */
class MainActivity : AppCompatActivity() {
    private lateinit var cameraManager: CameraManager
    private lateinit var previewView: TextureView
    private lateinit var captureButton: ImageView
    private lateinit var switchCameraButton: View
    private lateinit var capturePreview: ImageView
    private lateinit var flashButton: TextView
    private lateinit var cameraGrid: View
    private lateinit var timerQuickButton: TextView
    private lateinit var resolutionQuickButton: TextView
    private lateinit var gridQuickButton: TextView
    private lateinit var nightModeButton: TextView
    private lateinit var burstModeButton: TextView
    private lateinit var videoModeButton: TextView
    private lateinit var portraitModeButton: TextView
    private lateinit var livePhotoButton: TextView
    private lateinit var manualControlSwitch: Switch
    private lateinit var manualShutterSeekBar: SeekBar
    private lateinit var manualIsoSeekBar: SeekBar
    private lateinit var manualShutterText: TextView
    private lateinit var manualIsoText: TextView
    private lateinit var exposureCompSeekBar: SeekBar
    private var exposureCompRange: Range<Int>? = null
    private var exposureCompensation = 0
    private var manualSensorSupported = false
    private var sensitivityRange: Range<Int>? = null
    private var exposureTimeRange: Range<Long>? = null
    private var manualExposureEnabled = false
    private var manualIso = 100
    private var manualExposureTimeNs = 10_000_000L
    private var lastConfiguredResolution: String? = null
    private val settings by lazy { getSharedPreferences(CameraSettings.PREFS, Context.MODE_PRIVATE) }
    private val timerHandler = Handler()

    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private var previewBuilder: CaptureRequest.Builder? = null
    private var imageReader: ImageReader? = null
    private var backgroundThread: HandlerThread? = null
    private var backgroundHandler: Handler? = null
    private var previewSurface: Surface? = null
    private var selectedCameraId: String? = null
    private var lensFacing = CameraCharacteristics.LENS_FACING_BACK
    private var flashAvailable = false
    private var activeSensorArray: Rect? = null
    private var maxAfRegions = 0
    private var maxAeRegions = 0
    private var torchEnabled = false
    private var nightSceneSupported = false
    private var portraitSceneSupported = false
    private var portraitModeEnabled = false
    private var nightModeEnabled = false
    private var burstModeEnabled = false
    private var burstCaptureInProgress = false
    private var videoModeEnabled = false
    private var videoRecording = false
    private var livePhotoEnabled = false
    @Volatile private var livePhotoPending = false
    private val livePhotoAssetLock = Any()
    private var pendingLivePhotoJpeg: ByteArray? = null
    private var pendingLivePhotoClip: File? = null
    private var pendingLivePhotoPresentationUs: Long? = null
    private var livePhotoRecorder: LivePhotoRecorder? = null
    private var mediaRecorder: MediaRecorder? = null
    private var videoOutputFile: File? = null
    private var videoWidth = 1280
    private var videoHeight = 720
    private var videoFrameRate = 30
    private var videoFpsRange: Range<Int>? = null
    private var videoBitRate = 6_000_000
    private var videoUseHevc = false
    private var videoRecordAudio = true
    private var videoStabilizationSupported = false
    private var opticalStabilizationSupported = false

    private fun isVideoStabilizationEffective(): Boolean {
        val withinConservativeProfile = videoWidth.toLong() * videoHeight.toLong() <= 1920L * 1080L &&
            maxOf(videoWidth, videoHeight) <= 1920 && minOf(videoWidth, videoHeight) <= 1080 && videoFrameRate <= 30
        return settings.getBoolean(CameraSettings.VIDEO_STABILIZATION, false) &&
            videoStabilizationSupported && withinConservativeProfile
    }
    private var activeJpegSize: android.util.Size? = null
    private var openingCamera = false
    private var capturing = false
    private var previewWidth = 1280
    private var previewHeight = 960
    private var lastPhotoUri: Uri? = null
    private var modeSwipeStartX = 0f
    private var modeSessionGeneration = 0

    private val surfaceListener = object : TextureView.SurfaceTextureListener {
        override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
            openCamera()
        }
        override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) = configureTransform(width, height)
        override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean = true
        override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Screen-on behavior is controlled by the saved camera preference.
        hideSystemUi()
        // Start the camera worker before the TextureView can report that its
        // surface is ready. This prevents an early surface callback from being
        // discarded because backgroundHandler is still null.
        startBackgroundThread()
        setContentView(R.layout.camera_activity)

        cameraManager = getSystemService(Context.CAMERA_SERVICE) as CameraManager
        previewView = findViewById(R.id.rawCameraPreview)
        previewView.setOnTouchListener { view, event ->
            if (event.action == MotionEvent.ACTION_UP) {
                focusAtPoint(event.x, event.y, view.width, view.height)
                view.performClick()
            }
            true
        }
        previewView.isClickable = true
        captureButton = findViewById(R.id.captureBtn)
        switchCameraButton = findViewById(R.id.switchCameraBtn)
        capturePreview = findViewById(R.id.capturePreview)
        flashButton = findViewById(R.id.flashBtn)
        cameraGrid = findViewById(R.id.cameraGrid)
        timerQuickButton = findViewById(R.id.timerQuickBtn)
        resolutionQuickButton = findViewById(R.id.resolutionQuickBtn)
        gridQuickButton = findViewById(R.id.gridQuickBtn)
        nightModeButton = findViewById(R.id.nightModeBtn)
        burstModeButton = findViewById(R.id.burstModeBtn)
        findViewById<TextView>(R.id.moreCameraControlsBtn).setOnClickListener { showMoreCameraControls() }
        videoModeButton = findViewById(R.id.videoModeBtn)
        portraitModeButton = findViewById(R.id.portraitModeBtn)
        livePhotoButton = findViewById(R.id.livePhotoBtn)
        manualControlSwitch = findViewById(R.id.manualControlSwitch)
        manualShutterSeekBar = findViewById(R.id.manualControlShutterSpeedSeekBar)
        manualIsoSeekBar = findViewById(R.id.manualControlIsoSeekBar)
        manualShutterText = findViewById(R.id.manualControlShutterSpeedText)
        manualIsoText = findViewById(R.id.manualControlIsoText)
        exposureCompSeekBar = findViewById(R.id.exposureSeekBar)
        findViewById<View>(R.id.shadowsLayout).visibility = View.GONE
        findViewById<View>(R.id.settingsBtn).setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
        }
        applyDisplaySettings()

        captureButton.setOnClickListener { if (videoModeEnabled) { if (videoRecording) stopVideoRecording(true) else requestVideoRecording() } else capturePhoto() }
        switchCameraButton.setOnClickListener { switchCamera() }
        flashButton.setOnClickListener { toggleTorch() }
        nightModeButton.setOnClickListener { toggleNightMode() }
        burstModeButton.setOnClickListener { toggleBurstMode() }
        videoModeButton.setOnClickListener { selectVideoMode() }
        findViewById<View>(R.id.zslModeBtn).setOnClickListener { selectPhotoMode() }
        portraitModeButton.setOnClickListener { selectPortraitMode() }
        val modeSwipeListener = View.OnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> modeSwipeStartX = event.x
                MotionEvent.ACTION_UP -> {
                    val delta = event.x - modeSwipeStartX
                    if (abs(delta) > 64f) {
                        if (delta < 0f) {
                            when {
                                videoModeEnabled -> selectPhotoMode()
                                portraitModeEnabled -> selectVideoMode()
                                else -> selectPortraitMode()
                            }
                        } else {
                            when {
                                videoModeEnabled -> selectPortraitMode()
                                portraitModeEnabled -> selectPhotoMode()
                                else -> selectVideoMode()
                            }
                        }
                    }
                }
            }
            false
        }
        videoModeButton.setOnTouchListener(modeSwipeListener)
        findViewById<View>(R.id.zslModeBtn).setOnTouchListener(modeSwipeListener)
        portraitModeButton.setOnTouchListener(modeSwipeListener)
        findViewById<View>(R.id.panoramaModeBtn).setOnTouchListener(modeSwipeListener)
        livePhotoButton.setOnClickListener { toggleLivePhotoMode() }
        timerQuickButton.setOnClickListener { cycleTimerSetting() }
        resolutionQuickButton.setOnClickListener { cycleResolutionSetting() }
        gridQuickButton.setOnClickListener {
            val enabled = !settings.getBoolean(CameraSettings.GRID, true)
            settings.edit().putBoolean(CameraSettings.GRID, enabled).apply()
            applyDisplaySettings()
        }
        capturePreview.visibility = View.VISIBLE
        capturePreview.setOnClickListener { openGallery() }
        refreshLatestMediaThumbnail()
        manualControlSwitch.setOnCheckedChangeListener { _, checked ->
            if (checked && !manualSensorSupported) {
                manualControlSwitch.isChecked = false
                Toast.makeText(this, "Sensor manual tidak didukung kamera ini.", Toast.LENGTH_SHORT).show()
            } else {
                manualExposureEnabled = checked
                if (checked) nightModeEnabled = false
                updateCaptureModeUi()
                exposureCompSeekBar.isEnabled = !checked
                findViewById<View>(R.id.cameraManualControlFrame).visibility = if (checked) View.VISIBLE else View.GONE
                updateExposureLabels()
                updatePreviewExposure()
            }
        }
        manualShutterSeekBar.setOnSeekBarChangeListener(exposureSeekListener(true))
        manualIsoSeekBar.setOnSeekBarChangeListener(exposureSeekListener(false))
        exposureCompSeekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                val range = exposureCompRange ?: return
                exposureCompensation = range.lower + progress
                exposureCompSeekBar.contentDescription = "Kompensasi eksposur ${exposureCompensation}"
                updatePreviewExposure()
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })

        // Kontrol manual Camera2 hanya aktif bila sensor mendukung MANUAL_SENSOR.
        findViewById<View>(R.id.manualControlsFrame).visibility = View.VISIBLE
        findViewById<View>(R.id.previewAdjustments).visibility = View.GONE
        findViewById<View>(R.id.rawEnableBtn).visibility = View.GONE
        findViewById<View>(R.id.hdrEnableBtn).visibility = View.GONE
        findViewById<View>(R.id.settingsBtn).visibility = View.VISIBLE
        findViewById<View>(R.id.nightModeBtn).visibility = View.VISIBLE
        findViewById<View>(R.id.burstModeBtn).visibility = View.VISIBLE
        findViewById<View>(R.id.videoModeBtn).visibility = View.VISIBLE
        findViewById<View>(R.id.livePhotoBtn).visibility = View.VISIBLE
        findViewById<TextView>(R.id.zslModeBtn).text = getString(R.string.photo_mode)
        findViewById<View>(R.id.preview).visibility = View.GONE
        findViewById<View>(R.id.preview_frame).visibility = View.VISIBLE

        previewView.surfaceTextureListener = surfaceListener
        requestCameraPermission()
        // Cover devices where the TextureView surface was already created
        // before the listener was attached.
        previewView.post {
            if (previewView.isAvailable && hasCameraPermission()) openCamera()
        }
    }

    override fun onResume() {
        super.onResume()
        startBackgroundThread()
        applyDisplaySettings()
        val selectedResolution = settings.getString(CameraSettings.PHOTO_RESOLUTION, settings.getString(CameraSettings.RESOLUTION, "max"))
        if (lastConfiguredResolution != null && lastConfiguredResolution != selectedResolution) {
            closeCamera()
        }
        if (::previewView.isInitialized && previewView.isAvailable && hasCameraPermission()) {
            openCamera()
        }
    }

    override fun onPause() {
        closeCamera()
        stopBackgroundThread()
        super.onPause()
    }

    private fun hideSystemUi() {
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            )
    }

    private fun startBackgroundThread() {
        if (backgroundThread != null) return
        backgroundThread = HandlerThread("iOCam-Camera").also {
            it.start()
            backgroundHandler = Handler(it.looper)
        }
    }

    private fun stopBackgroundThread() {
        val thread = backgroundThread ?: return
        thread.quitSafely()
        try {
            thread.join()
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
        backgroundThread = null
        backgroundHandler = null
    }

    private fun hasCameraPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED

    private fun requestCameraPermission() {
        val missing = mutableListOf(Manifest.permission.CAMERA)
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) missing.add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        val permissions = missing.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }.toTypedArray()
        if (permissions.isEmpty()) {
            if (previewView.isAvailable) openCamera()
            return
        }
        val askedBefore = settings.getBoolean(PERMISSION_REQUESTED, false)
        if (permissions.any { shouldShowRequestPermissionRationale(it) }) {
            val cameraMissing = permissions.contains(Manifest.permission.CAMERA)
            AlertDialog.Builder(this)
                .setTitle(if (cameraMissing) "Izin kamera diperlukan" else "Izin penyimpanan diperlukan")
                .setMessage(
                    if (cameraMissing) "iOCam memerlukan izin kamera untuk menampilkan preview dan mengambil foto."
                    else "Pada Android lama, iOCam memerlukan izin penyimpanan untuk menyimpan foto ke DCIM."
                )
                .setNegativeButton("Nanti", null)
                .setPositiveButton("Lanjut") { _, _ -> requestMissingPermissions(permissions) }
                .show()
        } else if (askedBefore) {
            showPermissionSettingsDialog()
        } else {
            requestMissingPermissions(permissions)
        }
    }

    private fun requestMissingPermissions(permissions: Array<String>) {
        settings.edit().putBoolean(PERMISSION_REQUESTED, true).apply()
        requestPermissions(permissions, REQUEST_CAMERA)
    }

    private fun showPermissionSettingsDialog() {
        val cameraMissing = !hasCameraPermission()
        AlertDialog.Builder(this)
            .setTitle(if (cameraMissing) "Izin kamera diblokir" else "Izin penyimpanan diblokir")
            .setMessage(
                if (cameraMissing) "Izin kamera ditolak secara permanen. Aktifkan izin Kamera pada Pengaturan Aplikasi agar iOCam dapat digunakan."
                else "Izin penyimpanan ditolak secara permanen. Pada Android lama, aktifkan izin Penyimpanan agar foto dapat disimpan ke DCIM."
            )
            .setNegativeButton("Tutup", null)
            .setPositiveButton("Pengaturan") { _, _ ->
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
                startActivity(intent)
            }
            .show()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_AUDIO) { if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) startVideoRecording() else Toast.makeText(this, "Izin mikrofon ditolak.", Toast.LENGTH_LONG).show(); return }
        if (requestCode == REQUEST_LIVE_AUDIO) { if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) enableLivePhotoMode() else Toast.makeText(this, "Live Photo memerlukan izin mikrofon untuk merekam audio.", Toast.LENGTH_LONG).show(); return }
        if (requestCode != REQUEST_CAMERA) return
        val results = permissions.indices.associate {
            permissions[it] to (grantResults.getOrNull(it) == PackageManager.PERMISSION_GRANTED)
        }
        val cameraGranted = hasCameraPermission()
        val storageDenied = results[Manifest.permission.WRITE_EXTERNAL_STORAGE] == false
        if (cameraGranted) {
            if (storageDenied) Toast.makeText(this, "Izin penyimpanan ditolak. Pada Android lama, penyimpanan foto ke DCIM mungkin gagal.", Toast.LENGTH_LONG).show()
            if (previewView.isAvailable) openCamera()
        } else if (permissions.any { shouldShowRequestPermissionRationale(it) }) {
            val cameraMissing = !cameraGranted
            AlertDialog.Builder(this)
                .setTitle(if (cameraMissing) "Izin kamera belum diberikan" else "Izin penyimpanan belum diberikan")
                .setMessage(
                    if (cameraMissing) "Tanpa izin kamera, iOCam tidak dapat digunakan."
                    else "Tanpa izin penyimpanan, foto mungkin tidak dapat disimpan ke DCIM pada Android lama."
                )
                .setNegativeButton("Tutup", null)
                .setPositiveButton("Coba lagi") { _, _ -> requestCameraPermission() }
                .show()
        } else {
            showPermissionSettingsDialog()
        }
    }

    @SuppressLint("MissingPermission")
    private fun openCamera() {
        if (isFinishing || !hasCameraPermission() || cameraDevice != null || openingCamera) return
        val handler = backgroundHandler ?: return
        try {
            val cameraId = findCameraId(lensFacing) ?: run {
                Toast.makeText(this, "Kamera tidak tersedia.", Toast.LENGTH_LONG).show()
                return
            }
            selectedCameraId = cameraId
            val characteristics = cameraManager.getCameraCharacteristics(cameraId)
            activeSensorArray = characteristics.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE)
            maxAfRegions = characteristics.get(CameraCharacteristics.CONTROL_MAX_REGIONS_AF) ?: 0
            maxAeRegions = characteristics.get(CameraCharacteristics.CONTROL_MAX_REGIONS_AE) ?: 0
            manualSensorSupported = characteristics.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)
                ?.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR) == true
            sensitivityRange = characteristics.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
            exposureTimeRange = characteristics.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
            exposureCompRange = characteristics.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE)
            exposureCompensation = 0
            val compensationRange = exposureCompRange
            exposureCompSeekBar.isEnabled = compensationRange != null && !manualExposureEnabled
            if (compensationRange != null) {
                exposureCompSeekBar.max = compensationRange.upper - compensationRange.lower
                exposureCompSeekBar.progress = (0 - compensationRange.lower).coerceIn(0, exposureCompSeekBar.max)
            } else {
                exposureCompSeekBar.max = 0
                exposureCompSeekBar.progress = 0
            }
            manualSensorSupported = manualSensorSupported && sensitivityRange != null && exposureTimeRange != null
            manualControlSwitch.isEnabled = manualSensorSupported
            manualControlSwitch.alpha = if (manualSensorSupported) 1f else 0.45f
            if (!manualSensorSupported) {
                manualExposureEnabled = false
                manualControlSwitch.isChecked = false
                findViewById<View>(R.id.cameraManualControlFrame).visibility = View.GONE
            }
            configureManualExposureRanges()
            flashAvailable = characteristics.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            videoStabilizationSupported = characteristics.get(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES)
                ?.contains(CameraCharacteristics.CONTROL_VIDEO_STABILIZATION_MODE_ON) == true
            opticalStabilizationSupported = characteristics.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION)
                ?.contains(CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON) == true
            val availableScenes = characteristics.get(CameraCharacteristics.CONTROL_AVAILABLE_SCENE_MODES)?.toSet().orEmpty()
            nightSceneSupported = availableScenes.contains(CaptureRequest.CONTROL_SCENE_MODE_NIGHT)
            portraitSceneSupported = availableScenes.contains(CaptureRequest.CONTROL_SCENE_MODE_PORTRAIT)
            nightModeButton.isEnabled = nightSceneSupported
            portraitModeButton.isEnabled = portraitSceneSupported
            portraitModeButton.alpha = if (portraitSceneSupported) 1f else 0.45f
            nightModeButton.alpha = if (nightSceneSupported) 1f else 0.45f
            flashButton.visibility = if (flashAvailable) View.VISIBLE else View.GONE
            chooseOutputSizes(characteristics)
            openingCamera = true
            cameraManager.openCamera(cameraId, object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    openingCamera = false
                    if (selectedCameraId != cameraId || isFinishing) {
                        camera.close()
                        return
                    }
                    cameraDevice = camera
                    createPreviewSession()
                }

                override fun onDisconnected(camera: CameraDevice) {
                    openingCamera = false
                    camera.close()
                    if (cameraDevice === camera) cameraDevice = null
                }

                override fun onError(camera: CameraDevice, error: Int) {
                    openingCamera = false
                    camera.close()
                    if (cameraDevice === camera) cameraDevice = null
                    runOnUiThread {
                        Toast.makeText(this@MainActivity, "Kamera gagal dibuka ($error).", Toast.LENGTH_LONG).show()
                    }
                }
            }, handler)
        } catch (error: CameraAccessException) {
            openingCamera = false
            Toast.makeText(this, "Tidak dapat mengakses kamera: ${error.message}", Toast.LENGTH_LONG).show()
        } catch (error: SecurityException) {
            openingCamera = false
            Toast.makeText(this, "Izin kamera belum diberikan.", Toast.LENGTH_LONG).show()
        }
    }

    private fun findCameraId(facing: Int): String? {
        for (id in cameraManager.cameraIdList) {
            val info = cameraManager.getCameraCharacteristics(id)
            if (info.get(CameraCharacteristics.LENS_FACING) == facing) return id
        }
        return null
    }

    private fun chooseOutputSizes(characteristics: CameraCharacteristics) {
        val map = characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP) ?: return
        val previews = map.getOutputSizes(SurfaceTexture::class.java)
        val preview = previews
            .filter { it.width > 0 && it.height > 0 }
            .minByOrNull { size ->
                val ratioPenalty = abs(size.width.toFloat() / size.height - 4f / 3f) * 10000
                ratioPenalty + abs(size.width - 1280) + abs(size.height - 960)
            }
        if (preview != null) {
            previewWidth = preview.width
            previewHeight = preview.height
        }

        val allRecorderSizes = map.getOutputSizes(MediaRecorder::class.java)
            ?.filter { it.width >= 320 && it.height >= 240 }
            .orEmpty()
        val wideRecorderSizes = allRecorderSizes.filter {
            it.width.toFloat() / it.height in 1.70f..1.80f
        }
        val recorderSizes = wideRecorderSizes.ifEmpty { allRecorderSizes }
        val videoResolution = settings.getString(CameraSettings.VIDEO_RESOLUTION, "720") ?: "720"
        val videoMaxPixels = when (videoResolution) {
            "1080" -> 1920L * 1080L
            "720" -> 1280L * 720L
            "480" -> 854L * 480L
            else -> Long.MAX_VALUE
        }
        val videoCandidates = recorderSizes.filter {
            it.width.toLong() * it.height.toLong() <= videoMaxPixels
        }
        val chosenVideo = if (videoResolution == "max") {
            recorderSizes.maxByOrNull { it.width.toLong() * it.height.toLong() }
        } else {
            videoCandidates.maxByOrNull { it.width.toLong() * it.height.toLong() }
                ?: recorderSizes.minByOrNull {
                    kotlin.math.abs(it.width.toLong() * it.height.toLong() - videoMaxPixels)
                }
        }
        if (chosenVideo != null) { videoWidth = chosenVideo.width; videoHeight = chosenVideo.height }

        val requestedFps = settings.getInt(CameraSettings.VIDEO_FPS, 30)
        val fpsRanges = characteristics.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
            ?.filter { it.upper >= requestedFps && it.lower <= requestedFps }
            .orEmpty()
        videoFpsRange = fpsRanges.minByOrNull { it.upper - it.lower }
            ?: characteristics.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
                ?.minByOrNull { kotlin.math.abs(it.upper - requestedFps) }
        videoFrameRate = when {
            videoFpsRange?.contains(requestedFps) == true -> requestedFps
            videoFpsRange != null -> videoFpsRange!!.upper
            else -> 30
        }

        // Pastikan profil yang dipilih benar-benar dapat dikodekan oleh encoder AVC.
        // Jika kombinasi resolusi/FPS tidak tersedia, pilih kombinasi terdekat yang didukung.
        val availableCameraFps = characteristics.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES).orEmpty()
        val fpsCandidates = listOf(requestedFps, 30, 25, 24, 48, 50, 60)
            .distinct()
            .filter { rate -> availableCameraFps.any { it.contains(rate) } }
            .sortedBy { kotlin.math.abs(it - requestedFps) }
        val compatibleFps = fpsCandidates.firstOrNull { rate ->
            recorderSizes.any { size ->
                isVideoEncoderAvailable("video/avc", size.width, size.height, rate) &&
                    (videoResolution == "max" || size.width.toLong() * size.height.toLong() <= videoMaxPixels)
            } || recorderSizes.any { size ->
                isVideoEncoderAvailable("video/avc", size.width, size.height, rate)
            }
        }
        if (compatibleFps != null) {
            videoFrameRate = compatibleFps
            videoFpsRange = availableCameraFps.filter { it.contains(compatibleFps) }
                .minByOrNull { it.upper - it.lower }
            val encoderCompatibleSizes = recorderSizes.filter { size ->
                isVideoEncoderAvailable("video/avc", size.width, size.height, compatibleFps)
            }
            val preferredSizes = if (videoResolution == "max") encoderCompatibleSizes else
                encoderCompatibleSizes.filter { it.width.toLong() * it.height.toLong() <= videoMaxPixels }
            val chosenCompatibleSize = if (preferredSizes.isNotEmpty()) {
                preferredSizes.maxByOrNull { it.width.toLong() * it.height.toLong() }
            } else {
                encoderCompatibleSizes.minByOrNull {
                    kotlin.math.abs(it.width.toLong() * it.height.toLong() - videoMaxPixels)
                }
            }
            if (chosenCompatibleSize != null) {
                videoWidth = chosenCompatibleSize.width
                videoHeight = chosenCompatibleSize.height
            }
        }

        videoBitRate = settings.getInt(CameraSettings.VIDEO_BITRATE, 6_000_000)
            .coerceIn(1_000_000, 40_000_000)
        videoUseHevc = settings.getString(CameraSettings.VIDEO_CODEC, "h264") == "hevc" &&
            Build.VERSION.SDK_INT >= 24 && isVideoEncoderAvailable("video/hevc", videoWidth, videoHeight, videoFrameRate)
        videoRecordAudio = settings.getBoolean(CameraSettings.VIDEO_AUDIO, true)

        val jpegSizes = map.getOutputSizes(ImageFormat.JPEG)
        val selectedResolution = settings.getString(
            CameraSettings.PHOTO_RESOLUTION,
            settings.getString(CameraSettings.RESOLUTION, "max")
        ) ?: "max"
        lastConfiguredResolution = selectedResolution
        val pixelLimit = when (selectedResolution) {
            "12" -> 12_000_000L
            "8" -> 8_000_000L
            "5" -> 5_000_000L
            else -> MAX_JPEG_PIXELS
        }
        val aspect = settings.getString(CameraSettings.PHOTO_ASPECT, "4:3") ?: "4:3"
        val ratio = when (aspect) {
            "16:9" -> 16f / 9f
            "1:1" -> 1f
            else -> 4f / 3f
        }
        val ratioSizes = jpegSizes.filter { kotlin.math.abs(it.width.toFloat() / it.height - ratio) < 0.035f }
        val candidates = ratioSizes.ifEmpty { jpegSizes.toList() }
        val allowedSizes = candidates.filter { it.width.toLong() * it.height.toLong() <= pixelLimit }
        val jpeg = (allowedSizes.ifEmpty { candidates }).maxByOrNull { it.width.toLong() * it.height.toLong() }
        val output = jpeg ?: return
        activeJpegSize = output
        imageReader?.close()
        imageReader = ImageReader.newInstance(output.width, output.height, ImageFormat.JPEG, 8).also { reader ->
            reader.setOnImageAvailableListener({ source ->
                val image = source.acquireNextImage() ?: return@setOnImageAvailableListener
                try {
                    val buffer = image.planes[0].buffer
                    val bytes = ByteArray(buffer.remaining())
                    buffer.get(bytes)
                    if (livePhotoPending) acceptLivePhotoJpeg(bytes) else savePhoto(bytes)
                } finally {
                    image.close()
                }
            }, backgroundHandler)
        }
    }

    private fun isVideoEncoderAvailable(mime: String, width: Int, height: Int, fps: Int): Boolean {
        return try {
            android.media.MediaCodecList(android.media.MediaCodecList.REGULAR_CODECS).codecInfos.any { info ->
                if (!info.isEncoder) return@any false
                val type = info.supportedTypes.firstOrNull { it.equals(mime, ignoreCase = true) }
                    ?: return@any false
                val caps = info.getCapabilitiesForType(type).videoCapabilities ?: return@any false
                caps.areSizeAndRateSupported(width, height, fps.toDouble())
            }
        } catch (_: Exception) { false }
    }

    /**
     * Rebuilds the active Camera2 session for the selected capture mode.
     * Photo keeps the JPEG/Live Photo outputs; Video uses a dedicated
     * RECORD-template preview pipeline and adds the encoder only when recording.
     */
    private fun createPreviewSession() {
        val camera = cameraDevice ?: return
        val texture = previewView.surfaceTexture ?: return
        if (!texture.isReleased) {
            // The TextureView owns the SurfaceTexture; only the Surface wrapper is managed here.
        }
        try {
            texture.setDefaultBufferSize(previewWidth, previewHeight)
            configureTransform(previewView.width, previewView.height)
            val surface = previewSurface?.takeIf { it.isValid } ?: Surface(texture).also { previewSurface = it }
            val generation = ++modeSessionGeneration
            captureSession?.close()
            captureSession = null

            val videoSession = videoModeEnabled
            val liveRecorder = if (videoSession) null else livePhotoRecorder
            val outputs = mutableListOf(surface)
            if (videoSession) {
                // Video preview is configured independently from the still-capture pipeline.
            } else {
                val readerSurface = imageReader?.surface ?: return
                outputs.add(readerSurface)
                liveRecorder?.inputSurface?.let { outputs.add(it) }
            }

            val request = camera.createCaptureRequest(
                if (videoSession) CameraDevice.TEMPLATE_RECORD else CameraDevice.TEMPLATE_PREVIEW
            ).apply {
                addTarget(surface)
                if (videoSession) {
                    set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO)
                    set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO)
                    videoFpsRange?.let { set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, it) }
                    val stabilize = isVideoStabilizationEffective()
                    set(
                        CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
                        if (stabilize) CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_ON
                        else CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_OFF
                    )
                    if (stabilize && opticalStabilizationSupported) {
                        set(CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE, CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_OFF)
                    }
                } else {
                    liveRecorder?.inputSurface?.let { addTarget(it) }
                    applySceneMode(this)
                    applyExposureControls(this)
                    set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                }
                set(CaptureRequest.FLASH_MODE, if (torchEnabled && flashAvailable) CaptureRequest.FLASH_MODE_TORCH else CaptureRequest.FLASH_MODE_OFF)
            }
            previewBuilder = request
            camera.createCaptureSession(
                outputs,
                object : CameraCaptureSession.StateCallback() {
                    override fun onConfigured(session: CameraCaptureSession) {
                        if (cameraDevice !== camera || generation != modeSessionGeneration ||
                            videoSession != videoModeEnabled || liveRecorder !== if (videoSession) null else livePhotoRecorder
                        ) {
                            session.close()
                            return
                        }
                        captureSession = session
                        try {
                            session.setRepeatingRequest(request.build(), null, backgroundHandler)
                        } catch (error: CameraAccessException) {
                            session.close()
                            if (captureSession === session) captureSession = null
                            runOnUiThread {
                                Toast.makeText(this@MainActivity, "Preview kamera gagal dimulai.", Toast.LENGTH_LONG).show()
                            }
                        }
                    }

                    override fun onConfigureFailed(session: CameraCaptureSession) {
                        session.close()
                        if (generation != modeSessionGeneration) return
                        if (liveRecorder != null && liveRecorder === livePhotoRecorder) {
                            livePhotoRecorder?.abort()
                            livePhotoRecorder = null
                            livePhotoEnabled = false
                            runOnUiThread {
                                livePhotoButton.text = "LIVE PHOTO OFF"
                                livePhotoButton.setTextColor(getColor(R.color.white))
                                Toast.makeText(this@MainActivity, "Live Photo tidak didukung bersama output kamera yang tersedia.", Toast.LENGTH_LONG).show()
                            }
                            createPreviewSession()
                        } else {
                            runOnUiThread {
                                Toast.makeText(
                                    this@MainActivity,
                                    if (videoSession) "Konfigurasi preview video tidak didukung perangkat." else "Konfigurasi preview foto gagal.",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                    }
                },
                backgroundHandler
            )
        } catch (error: Exception) {
            Toast.makeText(this, "Gagal menyiapkan preview: ${error.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun focusAtPoint(x: Float, y: Float, viewWidth: Int, viewHeight: Int) {
        showFocusIndicator(x, y)
        val session = captureSession ?: return
        val builder = previewBuilder ?: return
        val sensor = activeSensorArray ?: return
        if (viewWidth <= 0 || viewHeight <= 0 || maxAfRegions <= 0) return
        val nx = (x / viewWidth).coerceIn(0f, 1f)
        val ny = (y / viewHeight).coerceIn(0f, 1f)
        val centerX = (sensor.left + nx * sensor.width()).toInt().coerceIn(sensor.left, sensor.right - 1)
        val centerY = (sensor.top + ny * sensor.height()).toInt().coerceIn(sensor.top, sensor.bottom - 1)
        val half = (sensor.width().coerceAtMost(sensor.height()) * 0.06f).toInt().coerceAtLeast(24)
        val rect = Rect((centerX - half).coerceAtLeast(sensor.left), (centerY - half).coerceAtLeast(sensor.top), (centerX + half).coerceAtMost(sensor.right), (centerY + half).coerceAtMost(sensor.bottom))
        val region = MeteringRectangle(rect, MeteringRectangle.METERING_WEIGHT_MAX)
        try {
            builder.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_AUTO)
            builder.set(CaptureRequest.CONTROL_AF_REGIONS, arrayOf(region))
            if (maxAeRegions > 0) builder.set(CaptureRequest.CONTROL_AE_REGIONS, arrayOf(region))
            builder.set(CaptureRequest.CONTROL_AF_TRIGGER, CaptureRequest.CONTROL_AF_TRIGGER_START)
            session.capture(builder.build(), null, backgroundHandler)
            builder.set(CaptureRequest.CONTROL_AF_TRIGGER, CaptureRequest.CONTROL_AF_TRIGGER_IDLE)
            backgroundHandler?.postDelayed({
                try {
                    val current = previewBuilder ?: return@postDelayed
                    current.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                    current.set(CaptureRequest.CONTROL_AF_REGIONS, null)
                    if (maxAeRegions > 0) current.set(CaptureRequest.CONTROL_AE_REGIONS, null)
                    current.set(CaptureRequest.CONTROL_AF_TRIGGER, CaptureRequest.CONTROL_AF_TRIGGER_IDLE)
                    captureSession?.setRepeatingRequest(current.build(), null, backgroundHandler)
                } catch (_: CameraAccessException) { }
            }, 1800L)
        } catch (_: CameraAccessException) {
            Toast.makeText(this, "Fokus sentuh gagal diterapkan.", Toast.LENGTH_SHORT).show()
        }
    }
    private fun showFocusIndicator(x: Float, y: Float) {
        val indicator = findViewById<View>(R.id.focusLockPointFrame)
        val params = indicator.layoutParams as FrameLayout.LayoutParams
        params.leftMargin = (x - indicator.width / 2f).toInt().coerceAtLeast(0)
        params.topMargin = (y - indicator.height / 2f).toInt().coerceAtLeast(0)
        indicator.layoutParams = params
        indicator.animate().cancel()
        indicator.alpha = 1f
        indicator.visibility = View.VISIBLE
        indicator.postDelayed({
            indicator.animate().alpha(0f).setDuration(250L).withEndAction { indicator.visibility = View.INVISIBLE }
        }, 900L)
    }
    private fun configureManualExposureRanges() {
        val isoRange = sensitivityRange ?: return
        val timeRange = exposureTimeRange ?: return
        manualIso = manualIso.coerceIn(isoRange.lower, isoRange.upper)
        manualExposureTimeNs = manualExposureTimeNs.coerceIn(timeRange.lower, timeRange.upper)
        manualIsoSeekBar.max = 100
        manualShutterSeekBar.max = 100
        manualIsoSeekBar.progress = isoToProgress(manualIso, isoRange)
        manualShutterSeekBar.progress = exposureToProgress(manualExposureTimeNs, timeRange)
        updateExposureLabels()
    }

    private fun isoToProgress(value: Int, range: Range<Int>): Int {
        val span = (range.upper - range.lower).coerceAtLeast(1)
        return (((value - range.lower).toFloat() / span) * 100f).toInt().coerceIn(0, 100)
    }

    private fun exposureToProgress(value: Long, range: Range<Long>): Int {
        val low = range.lower.toDouble().coerceAtLeast(1.0)
        val high = range.upper.toDouble().coerceAtLeast(low + 1.0)
        val ratio = kotlin.math.ln(value.toDouble().coerceIn(low, high) / low) / kotlin.math.ln(high / low)
        return (ratio * 100.0).toInt().coerceIn(0, 100)
    }

    private fun exposureSeekListener(isShutter: Boolean) = object : SeekBar.OnSeekBarChangeListener {
        override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
            if (!fromUser) return
            if (isShutter) {
                val range = exposureTimeRange ?: return
                val low = range.lower.toDouble().coerceAtLeast(1.0)
                val high = range.upper.toDouble().coerceAtLeast(low + 1.0)
                manualExposureTimeNs = (low * kotlin.math.exp(kotlin.math.ln(high / low) * progress / 100.0)).toLong().coerceIn(range.lower, range.upper)
            } else {
                val range = sensitivityRange ?: return
                manualIso = (range.lower + ((range.upper - range.lower) * progress / 100f).toInt()).coerceIn(range.lower, range.upper)
            }
            updateExposureLabels()
            updatePreviewExposure()
        }
        override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
        override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
    }

    private fun updateExposureLabels() {
        if (!::manualShutterText.isInitialized) return
        val seconds = manualExposureTimeNs / 1_000_000_000.0
        val shutter = if (seconds >= 1.0) String.format(Locale.US, "%.1fs", seconds) else "1/${(1.0 / seconds).toInt().coerceAtLeast(1)}"
        manualShutterText.text = "Rana  $shutter"
        manualIsoText.text = "ISO  $manualIso"
        findViewById<TextView>(R.id.infoShutterSpeedText).text = shutter
        findViewById<TextView>(R.id.infoIsoText).text = "ISO $manualIso"
    }

    private fun applyExposureControls(builder: CaptureRequest.Builder) {
        if (manualExposureEnabled && manualSensorSupported) {
            builder.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF)
            builder.set(CaptureRequest.SENSOR_SENSITIVITY, manualIso)
            builder.set(CaptureRequest.SENSOR_EXPOSURE_TIME, manualExposureTimeNs)
        } else {
            builder.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
            if (exposureCompRange != null) {
                builder.set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, exposureCompensation)
            }
        }
    }

    private fun updatePreviewExposure() {
        val request = previewBuilder ?: return
        val session = captureSession ?: return
        try {
            applySceneMode(request)
            applyExposureControls(request)
            session.setRepeatingRequest(request.build(), null, backgroundHandler)
        } catch (_: CameraAccessException) {
            Toast.makeText(this, "Pengaturan kamera gagal diterapkan.", Toast.LENGTH_SHORT).show()
        }
    }
    private fun applySceneMode(builder: CaptureRequest.Builder) {
        val scene = when {
            portraitModeEnabled && portraitSceneSupported -> CaptureRequest.CONTROL_SCENE_MODE_PORTRAIT
            nightModeEnabled && nightSceneSupported && !manualExposureEnabled -> CaptureRequest.CONTROL_SCENE_MODE_NIGHT
            else -> CaptureRequest.CONTROL_SCENE_MODE_DISABLED
        }
        if (scene != CaptureRequest.CONTROL_SCENE_MODE_DISABLED) {
            builder.set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_USE_SCENE_MODE)
            builder.set(CaptureRequest.CONTROL_SCENE_MODE, scene)
        } else {
            builder.set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO)
            builder.set(CaptureRequest.CONTROL_SCENE_MODE, CaptureRequest.CONTROL_SCENE_MODE_DISABLED)
        }
    }

    private fun toggleNightMode() {
        if (manualExposureEnabled) {
            Toast.makeText(this, "Matikan kontrol manual untuk memakai mode malam.", Toast.LENGTH_SHORT).show()
            return
        }
        if (!nightSceneSupported) {
            Toast.makeText(this, "Mode malam tidak didukung oleh kamera ini.", Toast.LENGTH_SHORT).show()
            return
        }
        nightModeEnabled = !nightModeEnabled
        val request = previewBuilder ?: return
        val session = captureSession ?: return
        try {
            applySceneMode(request)
            session.setRepeatingRequest(request.build(), null, backgroundHandler)
            refreshQuickControls()
            Toast.makeText(
                this,
                if (nightModeEnabled) "Mode malam sensor aktif" else "Mode malam dimatikan",
                Toast.LENGTH_SHORT
            ).show()
        } catch (error: CameraAccessException) {
            nightModeEnabled = false
            refreshQuickControls()
            Toast.makeText(this, "Mode malam gagal diaktifkan.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun toggleBurstMode() {
        if (livePhotoEnabled) {
            Toast.makeText(this, "Matikan Live Photo sebelum memakai Burst.", Toast.LENGTH_SHORT).show()
            return
        }
        burstModeEnabled = !burstModeEnabled
        refreshQuickControls()
        Toast.makeText(
            this,
            if (burstModeEnabled) "Burst aktif: 5 foto berurutan" else "Burst dimatikan",
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun toggleTorch() {
        if (!flashAvailable) return
        torchEnabled = !torchEnabled
        flashButton.text = if (torchEnabled) "FLASH ON" else "FLASH OFF"
        nightModeButton.text = if (nightModeEnabled) "NIGHT ON" else "NIGHT"
        burstModeButton.text = if (burstModeEnabled) "BURST ON" else "BURST"
        burstModeButton.setTextColor(if (burstModeEnabled) getColor(R.color.accentText) else getColor(R.color.white))
        nightModeButton.setTextColor(if (nightModeEnabled) getColor(R.color.accentText) else getColor(R.color.white))
        refreshQuickControls()
        val session = captureSession ?: return
        val request = previewBuilder ?: return
        try {
            request.set(
                CaptureRequest.FLASH_MODE,
                if (torchEnabled) CaptureRequest.FLASH_MODE_TORCH else CaptureRequest.FLASH_MODE_OFF
            )
            session.setRepeatingRequest(request.build(), null, backgroundHandler)
        } catch (error: CameraAccessException) {
            Toast.makeText(this, "Flash tidak dapat diubah.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun canChangeCaptureMode(): Boolean {
        if (videoRecording) {
            Toast.makeText(this, "Hentikan rekaman sebelum mengganti mode.", Toast.LENGTH_SHORT).show()
            return false
        }
        if (livePhotoPending) {
            Toast.makeText(this, "Tunggu Motion Photo selesai disimpan.", Toast.LENGTH_SHORT).show()
            return false
        }
        return true
    }

    private fun stopPhotoOnlyFeaturesForModeSwitch() {
        if (livePhotoEnabled) {
            // The pending shutter asset is guarded by canChangeCaptureMode().
            captureSession?.close()
            captureSession = null
            livePhotoRecorder?.abort()
            livePhotoRecorder = null
            livePhotoEnabled = false
            livePhotoButton.text = "LIVE PHOTO OFF"
            livePhotoButton.setTextColor(getColor(R.color.white))
        }
        if (burstModeEnabled) burstModeEnabled = false
        if (nightModeEnabled) nightModeEnabled = false
        if (manualExposureEnabled) {
            manualExposureEnabled = false
            if (::manualControlSwitch.isInitialized) manualControlSwitch.isChecked = false
            if (::exposureCompSeekBar.isInitialized) exposureCompSeekBar.isEnabled = true
            if (::cameraManualControlFrame.isInitialized) findViewById<View>(R.id.cameraManualControlFrame).visibility = View.GONE
        }
        refreshQuickControls()
    }

    private fun selectVideoMode() {
        if (!canChangeCaptureMode()) return
        val changed = !videoModeEnabled
        stopPhotoOnlyFeaturesForModeSwitch()
        videoModeEnabled = true
        portraitModeEnabled = false
        updateCaptureModeUi()
        if (changed) createPreviewSession()
    }

    private fun selectPhotoMode() {
        if (!canChangeCaptureMode()) return
        val changed = videoModeEnabled || portraitModeEnabled
        videoModeEnabled = false
        portraitModeEnabled = false
        updateCaptureModeUi()
        if (changed) createPreviewSession() else updatePreviewExposure()
    }

    private fun selectPortraitMode() {
        if (!canChangeCaptureMode()) return
        if (!portraitSceneSupported) {
            Toast.makeText(this, "Mode Potret tidak didukung sensor kamera ini.", Toast.LENGTH_SHORT).show()
            return
        }
        val changed = !portraitModeEnabled || videoModeEnabled
        stopPhotoOnlyFeaturesForModeSwitch()
        videoModeEnabled = false
        portraitModeEnabled = true
        updateCaptureModeUi()
        if (changed) createPreviewSession()
    }

    private fun updateCaptureModeUi() {
        nightModeButton.isEnabled = nightSceneSupported && !videoModeEnabled && !portraitModeEnabled && !manualExposureEnabled
        burstModeButton.isEnabled = !videoModeEnabled && !portraitModeEnabled
        livePhotoButton.isEnabled = !videoModeEnabled && !portraitModeEnabled
        manualControlSwitch.isEnabled = manualSensorSupported && !videoModeEnabled && !portraitModeEnabled
        videoModeButton.setTextColor(if (videoModeEnabled) getColor(R.color.accentText) else getColor(R.color.white))
        findViewById<TextView>(R.id.zslModeBtn).setTextColor(if (!videoModeEnabled && !portraitModeEnabled) getColor(R.color.accentText) else getColor(R.color.white))
        portraitModeButton.setTextColor(if (portraitModeEnabled) getColor(R.color.accentText) else getColor(R.color.white))
        animateModeTab(videoModeButton, videoModeEnabled)
        animateModeTab(findViewById(R.id.zslModeBtn), !videoModeEnabled && !portraitModeEnabled)
        animateModeTab(portraitModeButton, portraitModeEnabled)
        captureButton.contentDescription = if (videoModeEnabled) "Mulai rekaman video" else if (portraitModeEnabled) "Ambil foto potret" else "Ambil foto"
    }

    private fun animateModeTab(view: View, selected: Boolean) {
        view.animate().cancel()
        view.animate()
            .alpha(if (selected) 1f else 0.72f)
            .scaleX(if (selected) 1.06f else 1f)
            .scaleY(if (selected) 1.06f else 1f)
            .setDuration(160L)
            .start()
    }

    private fun refreshLatestMediaThumbnail() {
        if (!::capturePreview.isInitialized) return
        try {
            data class LatestMedia(val uri: Uri, val date: Long)
            val candidates = mutableListOf<LatestMedia>()
            val collections = listOf(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            )
            collections.forEach { collection ->
                val projection = arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DATE_ADDED)
                val selection: String
                val args: Array<String>
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    selection = "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?"
                    val folder = settings.getString(CameraSettings.FOLDER, "iOCam") ?: "iOCam"
                    args = arrayOf("%DCIM/$folder/%")
                } else {
                    selection = "${MediaStore.MediaColumns.DATA} LIKE ?"
                    args = arrayOf("%/DCIM/%")
                }
                contentResolver.query(collection, projection, selection, args, "${MediaStore.MediaColumns.DATE_ADDED} DESC")?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val id = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID))
                        val date = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED))
                        candidates.add(LatestMedia(Uri.withAppendedPath(collection, id.toString()), date))
                    }
                }
            }
            val latest = candidates.maxByOrNull { it.date } ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                capturePreview.setImageBitmap(contentResolver.loadThumbnail(latest.uri, android.util.Size(160, 160), null))
            } else {
                capturePreview.setImageURI(latest.uri)
            }
            if (latest.uri.toString().contains("/images/")) lastPhotoUri = latest.uri
        } catch (_: Exception) {
            // Keep the gallery shortcut visible if the media index is unavailable.
        }
    }

    private fun openGallery() {
        try {
            data class GalleryMedia(val uri: Uri, val mimeType: String, val date: Long)
            val candidates = mutableListOf<GalleryMedia>()
            val collections = listOf(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI to "image/*",
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI to "video/*"
            )
            val folder = settings.getString(CameraSettings.FOLDER, "iOCam") ?: "iOCam"
            collections.forEach { (collection, mimeType) ->
                val projection = arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DATE_ADDED)
                val selection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?"
                } else {
                    "${MediaStore.MediaColumns.DATA} LIKE ?"
                }
                val args = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    arrayOf("%DCIM/$folder/%")
                } else {
                    arrayOf("%/DCIM/$folder/%")
                }
                contentResolver.query(collection, projection, selection, args,
                    "${MediaStore.MediaColumns.DATE_ADDED} DESC")?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val id = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID))
                        val date = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED))
                        candidates.add(GalleryMedia(Uri.withAppendedPath(collection, id.toString()), mimeType, date))
                    }
                }
            }
            val latest = candidates.maxByOrNull { it.date }
            if (latest == null) {
                val picker = Intent(Intent.ACTION_GET_CONTENT).apply {
                    type = "*/*"
                    putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/*", "video/*"))
                    addCategory(Intent.CATEGORY_OPENABLE)
                }
                startActivity(Intent.createChooser(picker, "Buka aplikasi galeri"))
                return
            }
            val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(latest.uri, latest.mimeType)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(viewIntent, "Buka dengan aplikasi galeri"))
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
        } catch (_: android.content.ActivityNotFoundException) {
            Toast.makeText(this, "Tidak ada aplikasi galeri yang tersedia.", Toast.LENGTH_LONG).show()
        } catch (error: Exception) {
            Toast.makeText(this, "Galeri tidak dapat dibuka: ${error.message}", Toast.LENGTH_LONG).show()
        }
    }
    private fun toggleLivePhotoMode() {
        if (videoRecording || videoModeEnabled) { Toast.makeText(this, "Live Photo hanya tersedia pada mode foto.", Toast.LENGTH_SHORT).show(); return }
        if (livePhotoPending) {
            Toast.makeText(this, "Tunggu Motion Photo selesai disimpan.", Toast.LENGTH_SHORT).show()
            return
        }
        if (livePhotoEnabled) {
            captureSession?.close()
            captureSession = null
            livePhotoRecorder?.abort()
            livePhotoRecorder = null
            livePhotoEnabled = false
            livePhotoButton.text = "LIVE PHOTO OFF"
            livePhotoButton.setTextColor(getColor(R.color.white))
            createPreviewSession()
            Toast.makeText(this, "Live Photo dimatikan", Toast.LENGTH_SHORT).show()
            return
        }
        if (burstModeEnabled) {
            burstModeEnabled = false
            refreshQuickControls()
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST_LIVE_AUDIO)
        } else enableLivePhotoMode()
    }

    private fun enableLivePhotoMode() {
        if (cameraDevice == null || livePhotoEnabled) return
        try {
            livePhotoEnabled = true
            startLivePhotoBuffer()
            livePhotoButton.text = "LIVE PHOTO ON"
            livePhotoButton.setTextColor(getColor(R.color.accentText))
            captureSession?.close()
            captureSession = null
            createPreviewSession()
            Toast.makeText(this, "Live Photo aktif: buffer sebelum dan sesudah rana, termasuk audio.", Toast.LENGTH_LONG).show()
        } catch (error: Exception) {
            livePhotoRecorder?.abort()
            livePhotoRecorder = null
            livePhotoEnabled = false
            livePhotoButton.text = "LIVE PHOTO OFF"
            livePhotoButton.setTextColor(getColor(R.color.white))
            Toast.makeText(this, "Live Photo tidak dapat dimulai: " + error.message, Toast.LENGTH_LONG).show()
        }
    }

    private fun startLivePhotoBuffer() {
        val file = File(cacheDir, "iocam_live_" + System.currentTimeMillis() + ".mp4")
        var recorder: LivePhotoRecorder? = null
        val newRecorder = LivePhotoRecorder(videoWidth, videoHeight, jpegOrientation(), file,
            hasAudioPermission = { androidx.core.content.ContextCompat.checkSelfPermission(this, android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED },
            onPostrollComplete = {
                if (livePhotoRecorder === recorder) {
                    captureSession?.close()
                    captureSession = null
                }
            },
            onComplete = { clip, presentationTimestampUs -> runOnUiThread {
                acceptLivePhotoClip(clip, presentationTimestampUs)
                if (livePhotoEnabled && livePhotoRecorder === recorder && !isFinishing && !isDestroyed) {
                    captureSession?.close()
                    captureSession = null
                    livePhotoRecorder = null
                    try {
                        startLivePhotoBuffer()
                        createPreviewSession()
                    } catch (error: Exception) {
                        livePhotoEnabled = false
                        livePhotoRecorder?.abort()
                        livePhotoRecorder = null
                        livePhotoButton.text = "LIVE PHOTO OFF"
                        livePhotoButton.setTextColor(getColor(R.color.white))
                        Toast.makeText(this, "Live Photo dihentikan: " + error.message, Toast.LENGTH_LONG).show()
                    }
                }
            } },
            onError = { message -> runOnUiThread {
                clearPendingLivePhotoAssets()
                livePhotoPending = false
                captureButton.isEnabled = true
                Toast.makeText(this, "Live Photo gagal: $message", Toast.LENGTH_LONG).show()
                if (livePhotoEnabled && livePhotoRecorder === recorder && !isFinishing && !isDestroyed) {
                    captureSession?.close()
                    captureSession = null
                    livePhotoRecorder = null
                    try {
                        startLivePhotoBuffer()
                        createPreviewSession()
                    } catch (_: Exception) {
                        livePhotoRecorder?.abort()
                        livePhotoRecorder = null
                        livePhotoEnabled = false
                        livePhotoButton.text = "LIVE PHOTO OFF"
                        livePhotoButton.setTextColor(getColor(R.color.white))
                    }
                }
                livePhotoPending = false
                captureButton.isEnabled = true
            } }
        )
        recorder = newRecorder
        livePhotoRecorder = newRecorder
        newRecorder.start()
    }

    private fun requestVideoRecording() {
        if (videoRecordAudio && ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST_AUDIO)
        } else {
            startVideoRecording()
        }
    }
    @SuppressLint("MissingPermission")
    private fun startVideoRecording() {
        val camera = cameraDevice ?: return; val preview = previewSurface ?: return; if (videoRecording || isFinishing) return
        val file = File(cacheDir, "iocam_video_" + System.currentTimeMillis() + ".mp4")
        val recorder = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(this) else MediaRecorder()
        try {
            if (videoRecordAudio) recorder.setAudioSource(MediaRecorder.AudioSource.MIC)
            recorder.setVideoSource(MediaRecorder.VideoSource.SURFACE)
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            recorder.setOutputFile(file.absolutePath)
            recorder.setVideoEncodingBitRate(videoBitRate)
            recorder.setVideoFrameRate(videoFrameRate)
            recorder.setVideoSize(videoWidth, videoHeight)
            recorder.setVideoEncoder(
                if (videoUseHevc) MediaRecorder.VideoEncoder.HEVC else MediaRecorder.VideoEncoder.H264
            )
            if (videoRecordAudio) {
                recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                recorder.setAudioEncodingBitRate(settings.getInt(CameraSettings.VIDEO_AUDIO_BITRATE, 128_000))
                recorder.setAudioSamplingRate(48_000)
            }
            recorder.setOrientationHint(jpegOrientation())
            recorder.prepare()
            val encoder = recorder.surface; captureSession?.close(); captureSession = null
            camera.createCaptureSession(listOf(preview, encoder), object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(session: CameraCaptureSession) {
                    if (cameraDevice !== camera || isFinishing) { session.close(); recorder.release(); file.delete(); return }
                    try {
                        val req = camera.createCaptureRequest(CameraDevice.TEMPLATE_RECORD).apply {
                            addTarget(preview)
                            addTarget(encoder)
                            set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO)
                            videoFpsRange?.let { set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, it) }
                            val stabilize = isVideoStabilizationEffective()
                            set(CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE, if (stabilize) CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_ON else CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_OFF)
                            if (stabilize && opticalStabilizationSupported) set(CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE, CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_OFF)
                            set(CaptureRequest.FLASH_MODE, if (torchEnabled && flashAvailable) CaptureRequest.FLASH_MODE_TORCH else CaptureRequest.FLASH_MODE_OFF)
                        }
                        session.setRepeatingRequest(req.build(), null, backgroundHandler); recorder.start(); mediaRecorder = recorder; videoOutputFile = file; videoRecording = true; captureSession = session
                        runOnUiThread { captureButton.isEnabled = true; captureButton.contentDescription = "Hentikan rekaman"; Toast.makeText(this@MainActivity, "Merekam video…", Toast.LENGTH_SHORT).show() }
                    } catch (e: Exception) { session.close(); recorder.release(); file.delete(); createPreviewSession(); runOnUiThread { Toast.makeText(this@MainActivity, "Gagal memulai video: " + e.message, Toast.LENGTH_LONG).show() } }
                }
                override fun onConfigureFailed(session: CameraCaptureSession) { session.close(); recorder.release(); file.delete(); createPreviewSession(); runOnUiThread { Toast.makeText(this@MainActivity, "Konfigurasi video tidak didukung.", Toast.LENGTH_LONG).show() } }
            }, backgroundHandler)
        } catch (e: Exception) { recorder.release(); file.delete(); createPreviewSession(); Toast.makeText(this, "Tidak dapat memulai video: " + e.message, Toast.LENGTH_LONG).show() }
    }
    private fun stopVideoRecording(save: Boolean) {
        if (!videoRecording) return; videoRecording = false; val recorder = mediaRecorder; val file = videoOutputFile; mediaRecorder = null; videoOutputFile = null; var valid = true
        try { recorder?.stop() } catch (_: RuntimeException) { valid = false; Toast.makeText(this, "Video terlalu singkat.", Toast.LENGTH_SHORT).show() }
        finally { try { recorder?.reset() } catch (_: Exception) { }; recorder?.release(); captureSession?.close(); captureSession = null }
        if (save && valid && file != null && file.exists() && file.length() > 0L) saveVideo(file) else file?.delete()
        if (!isFinishing && !isDestroyed && cameraDevice != null && previewView.isAvailable) createPreviewSession()
    }
    private fun saveVideo(file: File) {
        var uri: Uri? = null
        try {
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date()); val folder = settings.getString(CameraSettings.FOLDER, "iOCam") ?: "iOCam"
            val values = ContentValues().apply { put(MediaStore.Video.Media.DISPLAY_NAME, "iOCam_" + stamp + ".mp4"); put(MediaStore.Video.Media.MIME_TYPE, "video/mp4"); put(MediaStore.Video.Media.DATE_ADDED, System.currentTimeMillis() / 1000); if (Build.VERSION.SDK_INT >= 29) { put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_DCIM + "/" + folder); put(MediaStore.Video.Media.IS_PENDING, 1) } }
            val dest = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: throw IllegalStateException("Gagal membuat video")
            uri = dest; contentResolver.openOutputStream(dest)?.use { out -> FileInputStream(file).use { input -> input.copyTo(out) } } ?: throw IllegalStateException("Gagal menulis video")
            if (Build.VERSION.SDK_INT >= 29) contentResolver.update(dest, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
            Toast.makeText(this, "Video tersimpan di DCIM/" + folder, Toast.LENGTH_LONG).show()
        } catch (e: Exception) { uri?.let { contentResolver.delete(it, null, null) }; Toast.makeText(this, "Gagal menyimpan video: " + e.message, Toast.LENGTH_LONG).show() } finally { file.delete() }
    }
    private fun capturePhoto() {
        val seconds = settings.getString(CameraSettings.TIMER, "0")?.toLongOrNull() ?: 0L
        if (seconds > 0L && !capturing) {
            capturing = true
            captureButton.isEnabled = false
            Toast.makeText(this, "Foto dalam " + seconds + " detik", Toast.LENGTH_SHORT).show()
            timerHandler.postDelayed({
                capturing = false
                captureButton.isEnabled = true
                capturePhotoNow()
            }, seconds * 1000L)
            return
        }
        capturePhotoNow()
    }

    private fun capturePhotoNow() {
        val camera = cameraDevice ?: run {
            Toast.makeText(this, "Kamera belum siap.", Toast.LENGTH_SHORT).show()
            return
        }
        val session = captureSession ?: return
        val readerSurface = imageReader?.surface ?: return
        if (capturing) return
        try {
            capturing = true
            captureButton.isEnabled = false
            val request = camera.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
                addTarget(readerSurface)
                applySceneMode(this)
                applyExposureControls(this)
                set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                set(CaptureRequest.JPEG_ORIENTATION, jpegOrientation())
                set(CaptureRequest.JPEG_QUALITY, settings.getInt(CameraSettings.JPEG_QUALITY, 95).coerceIn(50, 100).toByte())
                set(CaptureRequest.FLASH_MODE, if (torchEnabled && flashAvailable) CaptureRequest.FLASH_MODE_TORCH else CaptureRequest.FLASH_MODE_OFF)
            }
            val captureCallback = object : CameraCaptureSession.CaptureCallback() {
                override fun onCaptureStarted(
                    session: CameraCaptureSession,
                    request: CaptureRequest,
                    timestamp: Long,
                    frameNumber: Long
                ) {
                    if (livePhotoEnabled) {
                        livePhotoPending = true
                        runOnUiThread { captureButton.isEnabled = false }
                        livePhotoRecorder?.markShutter(timestamp)
                    }
                }

                override fun onCaptureCompleted(
                    session: CameraCaptureSession,
                    request: CaptureRequest,
                    result: TotalCaptureResult
                ) {
                    try {
                        previewBuilder?.let { session.setRepeatingRequest(it.build(), null, backgroundHandler) }
                    } catch (_: CameraAccessException) { }
                }

                override fun onCaptureFailed(
                    session: CameraCaptureSession,
                    request: CaptureRequest,
                    failure: android.hardware.camera2.CaptureFailure
                ) {
                    burstCaptureInProgress = false
                    if (livePhotoPending) {
                        livePhotoRecorder?.abort()
                        livePhotoRecorder = null
                        livePhotoEnabled = false
                        livePhotoPending = false
                        clearPendingLivePhotoAssets()
                        runOnUiThread {
                            captureSession?.close()
                            captureSession = null
                            livePhotoButton.text = "LIVE PHOTO OFF"
                            livePhotoButton.setTextColor(getColor(R.color.white))
                            createPreviewSession()
                        }
                    }
                    resetCaptureButton()
                    runOnUiThread {
                        Toast.makeText(this@MainActivity, "Pengambilan foto gagal.", Toast.LENGTH_LONG).show()
                    }
                }

                override fun onCaptureSequenceCompleted(
                    session: CameraCaptureSession,
                    sequenceId: Int,
                    frameNumber: Long
                ) {
                    burstCaptureInProgress = false
                    resetCaptureButton()
                    runOnUiThread {
                        if (burstModeEnabled) Toast.makeText(this@MainActivity, "Burst selesai.", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            if (burstModeEnabled) {
                burstCaptureInProgress = true
                val requests = List(5) { request.build() }
                session.captureBurst(requests, captureCallback, backgroundHandler)
            } else {
                session.capture(request.build(), captureCallback, backgroundHandler)
            }
        } catch (error: CameraAccessException) {
            resetCaptureButton()
            Toast.makeText(this, "Gagal mengambil foto: ${error.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun jpegOrientation(): Int {
        val id = selectedCameraId ?: return 0
        val sensor = cameraManager.getCameraCharacteristics(id)
            .get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 0
        val rotation = windowManager.defaultDisplay.rotation
        val degrees = when (rotation) {
            Surface.ROTATION_90 -> 90
            Surface.ROTATION_180 -> 180
            Surface.ROTATION_270 -> 270
            else -> 0
        }
        return if (lensFacing == CameraCharacteristics.LENS_FACING_FRONT) {
            (sensor - degrees + 360) % 360
        } else {
            (sensor + degrees) % 360
        }
    }

    private fun acceptLivePhotoJpeg(bytes: ByteArray) {
        synchronized(livePhotoAssetLock) {
            pendingLivePhotoJpeg = bytes
        }
        completeLivePhotoIfReady()
    }

    private fun acceptLivePhotoClip(file: File, presentationTimestampUs: Long) {
        synchronized(livePhotoAssetLock) {
            pendingLivePhotoClip = file
            pendingLivePhotoPresentationUs = presentationTimestampUs
        }
        completeLivePhotoIfReady()
    }

    private fun completeLivePhotoIfReady() {
        val assets = synchronized(livePhotoAssetLock) {
            val jpeg = pendingLivePhotoJpeg
            val clip = pendingLivePhotoClip
            val presentationUs = pendingLivePhotoPresentationUs
            if (jpeg == null || clip == null || presentationUs == null) {
                null
            } else {
                pendingLivePhotoJpeg = null
                pendingLivePhotoClip = null
                pendingLivePhotoPresentationUs = null
                Triple(jpeg, clip, presentationUs)
            }
        } ?: return

        val output = File(cacheDir, "iocam_motion_" + System.currentTimeMillis() + "_MP.jpg")
        Thread({
            try {
                MotionPhotoMuxer.write(assets.first, assets.second, output, assets.third)
                assets.second.delete()
                saveMotionPhotoFile(output)
            } catch (error: Exception) {
                output.delete()
                assets.second.delete()
                runOnUiThread {
                    livePhotoPending = false
                    captureButton.isEnabled = true
                    Toast.makeText(
                        this,
                        "Gagal membuat Motion Photo: ${error.message ?: "error"}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }, "iOCam-MotionPhotoMux").start()
    }

    private fun saveMotionPhotoFile(file: File) {
        Thread({
            var uri: Uri? = null
            try {
                val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
                val folder = settings.getString(CameraSettings.FOLDER, "iOCam") ?: "iOCam"
                val name = "iOCam_${timestamp}_MP.jpg"
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, name)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    put(MediaStore.Images.Media.DATE_ADDED, System.currentTimeMillis() / 1000)
                    put(MediaStore.Images.Media.DATE_TAKEN, System.currentTimeMillis())
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_DCIM + "/" + folder)
                        put(MediaStore.Images.Media.IS_PENDING, 1)
                    } else {
                        val directory = File(
                            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM),
                            folder
                        )
                        if (!directory.exists() && !directory.mkdirs()) {
                            throw IllegalStateException("Folder DCIM/iOCam tidak dapat dibuat.")
                        }
                        put(MediaStore.Images.Media.DATA, File(directory, name).absolutePath)
                    }
                }
                val savedUri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: throw IllegalStateException("Tidak dapat membuat file Motion Photo.")
                uri = savedUri
                contentResolver.openOutputStream(savedUri)?.use { output ->
                    FileInputStream(file).use { input -> input.copyTo(output) }
                } ?: throw IllegalStateException("Tidak dapat menulis Motion Photo.")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    contentResolver.update(
                        savedUri,
                        ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) },
                        null,
                        null
                    )
                }
                runOnUiThread {
                    lastPhotoUri = savedUri
                    capturePreview.setImageURI(savedUri)
                    capturePreview.visibility = View.VISIBLE
                    Toast.makeText(this, "Motion Photo tersimpan di DCIM/$folder.", Toast.LENGTH_LONG).show()
                    livePhotoPending = false
                    captureButton.isEnabled = true
                }
            } catch (error: Exception) {
                uri?.let { contentResolver.delete(it, null, null) }
                runOnUiThread {
                    livePhotoPending = false
                    captureButton.isEnabled = true
                    Toast.makeText(
                        this,
                        "Gagal menyimpan Motion Photo: ${error.message ?: "error"}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            } finally {
                file.delete()
            }
        }, "iOCam-MotionPhotoSave").start()
    }

    private fun clearPendingLivePhotoAssets() {
        synchronized(livePhotoAssetLock) {
            pendingLivePhotoJpeg = null
            pendingLivePhotoClip?.delete()
            pendingLivePhotoClip = null
            pendingLivePhotoPresentationUs = null
        }
    }

    private fun savePhoto(bytes: ByteArray) {
        var uri: Uri? = null
        try {
            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
            val folder = settings.getString(CameraSettings.FOLDER, "iOCam") ?: "iOCam"
            val name = "iOCam_$timestamp.jpg"
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, name)
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.DATE_ADDED, System.currentTimeMillis() / 1000)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_DCIM + "/" + folder)
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                } else {
                    val directory = File(
                        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM),
                        folder
                    )
                    if (!directory.exists() && !directory.mkdirs()) {
                        throw IllegalStateException("Folder DCIM/iOCam tidak dapat dibuat.")
                    }
                    put(MediaStore.Images.Media.DATA, File(directory, name).absolutePath)
                }
            }
            val savedUri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Tidak dapat membuat file foto.")
            uri = savedUri
            contentResolver.openOutputStream(savedUri)?.use { it.write(bytes) }
                ?: throw IllegalStateException("Tidak dapat menulis file foto.")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                contentResolver.update(savedUri, ContentValues().apply {
                    put(MediaStore.Images.Media.IS_PENDING, 0)
                }, null, null)
            }
            runOnUiThread {
                lastPhotoUri = savedUri
                capturePreview.setImageURI(savedUri)
                capturePreview.visibility = View.VISIBLE
                Toast.makeText(this, "Foto tersimpan di DCIM/$folder.", Toast.LENGTH_SHORT).show()
                if (!burstCaptureInProgress) resetCaptureButton()
            }
        } catch (error: Exception) {
            uri?.let { contentResolver.delete(it, null, null) }
            runOnUiThread {
                Toast.makeText(this, "Gagal menyimpan foto: ${error.message ?: "error"}", Toast.LENGTH_LONG).show()
                resetCaptureButton()
            }
        }
    }

    private fun resetCaptureButton() {
        runOnUiThread {
            capturing = false
            captureButton.isEnabled = !livePhotoPending
        }
    }

    private fun openLastPhoto() {
        val uri = lastPhotoUri ?: return
        try {
            startActivity(Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "image/jpeg")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            })
        } catch (_: Exception) {
            Toast.makeText(this, "Tidak ada aplikasi untuk membuka foto.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun switchCamera() {
        if (capturing || burstCaptureInProgress || livePhotoPending || videoRecording) {
            Toast.makeText(this, "Tunggu proses kamera selesai sebelum berganti kamera.", Toast.LENGTH_SHORT).show()
            return
        }

        val targetFacing = if (lensFacing == CameraCharacteristics.LENS_FACING_BACK) {
            CameraCharacteristics.LENS_FACING_FRONT
        } else {
            CameraCharacteristics.LENS_FACING_BACK
        }
        val targetCameraId = try {
            findCameraId(targetFacing)
        } catch (error: CameraAccessException) {
            Toast.makeText(this, "Daftar kamera tidak dapat dibaca.", Toast.LENGTH_SHORT).show()
            return
        }

        if (targetCameraId == null) {
            val targetName = if (targetFacing == CameraCharacteristics.LENS_FACING_FRONT) "depan" else "belakang"
            Toast.makeText(this, "Kamera $targetName tidak tersedia pada perangkat ini.", Toast.LENGTH_SHORT).show()
            return
        }

        lensFacing = targetFacing
        closeCamera()
        if (previewView.isAvailable && hasCameraPermission()) openCamera()
    }

    private fun configureTransform(viewWidth: Int, viewHeight: Int) {
        if (viewWidth == 0 || viewHeight == 0 || !::previewView.isInitialized) return
        val rotation = windowManager.defaultDisplay.rotation
        val matrix = Matrix()
        val viewRect = RectF(0f, 0f, viewWidth.toFloat(), viewHeight.toFloat())
        val bufferRect = RectF(0f, 0f, previewHeight.toFloat(), previewWidth.toFloat())
        val centerX = viewRect.centerX()
        val centerY = viewRect.centerY()
        if (rotation == Surface.ROTATION_90 || rotation == Surface.ROTATION_270) {
            bufferRect.offset(centerX - bufferRect.centerX(), centerY - bufferRect.centerY())
            matrix.setRectToRect(viewRect, bufferRect, Matrix.ScaleToFit.FILL)
            val scale = maxOf(
                viewHeight.toFloat() / previewHeight,
                viewWidth.toFloat() / previewWidth
            )
            matrix.postScale(scale, scale, centerX, centerY)
            matrix.postRotate(90f * (rotation - 2), centerX, centerY)
        } else if (rotation == Surface.ROTATION_180) {
            matrix.postRotate(180f, centerX, centerY)
        }
        previewView.setTransform(matrix)
    }

    private fun cycleTimerSetting() {
        val values = listOf("0", "3", "5", "10")
        val current = settings.getString(CameraSettings.TIMER, "0") ?: "0"
        val next = values[(values.indexOf(current).coerceAtLeast(0) + 1) % values.size]
        settings.edit().putString(CameraSettings.TIMER, next).apply()
        refreshQuickControls()
        Toast.makeText(this, if (next == "0") "Timer dimatikan" else "Timer $next detik", Toast.LENGTH_SHORT).show()
    }

    private fun cycleResolutionSetting() {
        val values = listOf("max", "12", "8", "5")
        val current = settings.getString(CameraSettings.PHOTO_RESOLUTION, settings.getString(CameraSettings.RESOLUTION, "max")) ?: "max"
        val next = values[(values.indexOf(current).coerceAtLeast(0) + 1) % values.size]
        settings.edit().putString(CameraSettings.PHOTO_RESOLUTION, next).apply()
        refreshQuickControls()
        closeCamera()
        if (previewView.isAvailable && hasCameraPermission()) openCamera()
        Toast.makeText(this, "Resolusi: ${resolutionShortLabel(next)}", Toast.LENGTH_SHORT).show()
    }

    private fun resolutionShortLabel(value: String): String = when (value) {
        "12" -> "12 MP"
        "8" -> "8 MP"
        "5" -> "5 MP"
        else -> "MAX"
    }

    private fun refreshQuickControls() {
        if (!::timerQuickButton.isInitialized) return
        val seconds = settings.getString(CameraSettings.TIMER, "0") ?: "0"
        timerQuickButton.text = if (seconds == "0") "TIMER OFF" else "TIMER ${seconds}s"
        val resolution = settings.getString(CameraSettings.PHOTO_RESOLUTION, settings.getString(CameraSettings.RESOLUTION, "max")) ?: "max"
        resolutionQuickButton.text = resolutionShortLabel(resolution)
        val gridEnabled = settings.getBoolean(CameraSettings.GRID, true)
        gridQuickButton.text = if (gridEnabled) "GRID ON" else "GRID OFF"
        gridQuickButton.setBackgroundResource(if (gridEnabled) R.drawable.bg_control_pill_active else R.drawable.bg_control_pill)
        gridQuickButton.setTextColor(if (gridEnabled) getColor(R.color.accentText) else getColor(R.color.white))
        flashButton.text = if (torchEnabled) "FLASH ON" else "FLASH OFF"
        flashButton.setBackgroundResource(if (torchEnabled) R.drawable.bg_control_pill_active else R.drawable.bg_control_pill)
    }

    private fun showMoreCameraControls() {
        if (videoModeEnabled) {
            val codec = if (videoUseHevc) "H.265 / HEVC" else "H.264 / AVC"
            val audio = if (videoRecordAudio) "Audio AAC ${settings.getInt(CameraSettings.VIDEO_AUDIO_BITRATE, 128_000) / 1000} kbps" else "Tanpa audio"
            val stabilization = when {
                !settings.getBoolean(CameraSettings.VIDEO_STABILIZATION, false) -> "Stabilisasi EIS: mati"
                isVideoStabilizationEffective() -> "Stabilisasi EIS: aktif"
                else -> "Stabilisasi EIS: tidak tersedia untuk profil ini"
            }
            val details = "Profil rekam saat ini\n${videoWidth} × ${videoHeight} px · ${videoFrameRate} fps\n${videoBitRate / 1_000_000f} Mbps · $codec\n$audio\n$stabilization"
            AlertDialog.Builder(this)
                .setTitle("Kontrol video")
                .setMessage(details)
                .setPositiveButton("Pengaturan video") { _, _ ->
                    startActivity(Intent(this, SettingsActivity::class.java))
                    overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
                }
                .setNegativeButton("Tutup", null)
                .show()
            return
        }
        val timerLabel = if ((settings.getString(CameraSettings.TIMER, "0") ?: "0") == "0") "Timer: nonaktif" else "Timer: aktif"
        val gridLabel = if (settings.getBoolean(CameraSettings.GRID, true)) "Garis komposisi: aktif" else "Garis komposisi: nonaktif"
        val resolutionLabel = "Resolusi: " + resolutionShortLabel(settings.getString(CameraSettings.PHOTO_RESOLUTION, settings.getString(CameraSettings.RESOLUTION, "max")) ?: "max")
        val options = arrayOf(timerLabel, resolutionLabel, gridLabel)
        AlertDialog.Builder(this)
            .setTitle("Kontrol kamera lainnya")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> timerQuickButton.performClick()
                    1 -> resolutionQuickButton.performClick()
                    2 -> gridQuickButton.performClick()
                }
            }
            .setNegativeButton("Tutup", null)
            .show()
    }

    private fun applyDisplaySettings() {
        if (!::cameraGrid.isInitialized) return
        val gridEnabled = settings.getBoolean(CameraSettings.GRID, true)
        cameraGrid.visibility = if (gridEnabled) View.VISIBLE else View.GONE
        refreshQuickControls()
        if (settings.getBoolean(CameraSettings.KEEP_SCREEN, true)) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private fun closeCamera() {
        timerHandler.removeCallbacksAndMessages(null)
        if (videoRecording) stopVideoRecording(false)
        mediaRecorder?.release(); mediaRecorder = null; videoOutputFile?.delete(); videoOutputFile = null
        captureSession?.close()
        captureSession = null
        livePhotoRecorder?.abort()
        livePhotoRecorder = null
        livePhotoEnabled = false
        livePhotoPending = false
        clearPendingLivePhotoAssets()
        if (::livePhotoButton.isInitialized) {
            livePhotoButton.text = "LIVE PHOTO OFF"
            livePhotoButton.setTextColor(getColor(R.color.white))
        }
        cameraDevice?.close()
        cameraDevice = null
        imageReader?.close()
        imageReader = null
        previewSurface?.release()
        previewSurface = null
        previewBuilder = null
        openingCamera = false
        capturing = false
    }

    override fun onDestroy() {
        closeCamera()
        super.onDestroy()
    }

    companion object {
        private const val REQUEST_CAMERA = 100
        private const val REQUEST_AUDIO = 101
        private const val REQUEST_LIVE_AUDIO = 102
        private const val PERMISSION_REQUESTED = "camera_permission_requested"
        private const val MAX_JPEG_PIXELS = 16_000_000L
    }
}
