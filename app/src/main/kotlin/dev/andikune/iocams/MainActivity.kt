package dev.andikune.iocams

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.SurfaceTexture
import android.graphics.drawable.GradientDrawable
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.Image
import android.media.ImageReader
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.HandlerThread
import android.provider.MediaStore
import android.view.Gravity
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit

class MainActivity : Activity() {
    private lateinit var cameraManager: CameraManager
    private lateinit var previewView: TextureView
    private lateinit var flashButton: TextView
    private lateinit var cameraButton: TextView
    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private var previewRequest: CaptureRequest.Builder? = null
    private var imageReader: ImageReader? = null
    private var backgroundThread: HandlerThread? = null
    private var backgroundHandler: Handler? = null
    private val cameraLock = Semaphore(1)
    private var activeCameraId: String? = null
    private var lensFacing = CameraCharacteristics.LENS_FACING_BACK
    private var flashEnabled = false
    private var flashAvailable = false
    private var previewWidth = 1280
    private var previewHeight = 720
    private var permissionRequestInProgress = false

    private val surfaceListener = object : TextureView.SurfaceTextureListener {
        override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
            openCamera()
        }

        override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) = Unit

        override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean = true

        override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        hideSystemUi()
        cameraManager = getSystemService(Context.CAMERA_SERVICE) as CameraManager
        buildCameraUi()
        requestCameraPermissions()
    }

    private fun buildCameraUi() {
        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
        }

        previewView = TextureView(this)
        root.addView(
            previewView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        previewView.surfaceTextureListener = surfaceListener

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(22), dp(12), dp(22), dp(12))
            background = gradientScrim(true)
        }
        val brand = TextView(this).apply {
            text = "iOCam"
            textSize = 20f
            setTextColor(Color.WHITE)
            letterSpacing = 0.04f
        }
        topBar.addView(brand, LinearLayout.LayoutParams(0, dp(48), 1f))

        flashButton = controlButton("FLASH OFF")
        flashButton.setOnClickListener {
            flashEnabled = !flashEnabled
            updateFlashButton()
            updatePreview()
        }
        topBar.addView(flashButton, LinearLayout.LayoutParams(dp(104), dp(42)))
        root.addView(
            topBar,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, dp(76), Gravity.TOP)
        )

        val bottomBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(18), dp(24), dp(24))
            background = gradientScrim(false)
        }

        val modeLabel = TextView(this).apply {
            text = "FOTO"
            textSize = 12f
            letterSpacing = 0.16f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
        }
        bottomBar.addView(modeLabel, LinearLayout.LayoutParams(0, dp(64), 1f))

        val shutter = FrameLayout(this).apply {
            background = circle(Color.WHITE, Color.WHITE, dp(3))
            isClickable = true
            isFocusable = true
            contentDescription = "Ambil foto"
            setOnClickListener { capturePhoto() }
        }
        val shutterInner = View(this).apply {
            background = circle(Color.WHITE, Color.WHITE, 0)
        }
        shutter.addView(
            shutterInner,
            FrameLayout.LayoutParams(dp(58), dp(58), Gravity.CENTER)
        )
        bottomBar.addView(
            shutter,
            LinearLayout.LayoutParams(dp(76), dp(76)).apply {
                gravity = Gravity.CENTER
                marginStart = dp(12)
                marginEnd = dp(12)
            }
        )

        cameraButton = controlButton("BALIK")
        cameraButton.textSize = 12f
        cameraButton.setOnClickListener { switchCamera() }
        bottomBar.addView(cameraButton, LinearLayout.LayoutParams(0, dp(64), 1f))

        root.addView(
            bottomBar,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, dp(142), Gravity.BOTTOM)
        )
        setContentView(root)
    }

    private fun controlButton(label: String): TextView {
        return TextView(this).apply {
            text = label
            textSize = 11f
            letterSpacing = 0.05f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = roundedPanel()
            isClickable = true
            isFocusable = true
        }
    }

    private fun roundedPanel(): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(24).toFloat()
            setColor(0x55202020)
            setStroke(dp(1), 0x66FFFFFF)
        }

    private fun circle(fill: Int, stroke: Int, strokeWidth: Int): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(fill)
            if (strokeWidth > 0) setStroke(strokeWidth, stroke)
        }

    private fun gradientScrim(top: Boolean): GradientDrawable =
        GradientDrawable(
            if (top) GradientDrawable.Orientation.TOP_BOTTOM else GradientDrawable.Orientation.BOTTOM_TOP,
            intArrayOf(0xCC000000.toInt(), 0x00000000)
        )

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun hideSystemUi() {
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            )
    }

    private fun requestCameraPermissions() {
        val permissions = mutableListOf(Manifest.permission.CAMERA)
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) {
            permissions.add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
        val missing = permissions.filter {
            checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) {
            if (previewView.isAvailable) openCamera()
        } else if (!permissionRequestInProgress) {
            permissionRequestInProgress = true
            requestPermissions(missing.toTypedArray(), REQUEST_CAMERA)
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        permissionRequestInProgress = false
        if (requestCode == REQUEST_CAMERA) {
            if (grantResults.isNotEmpty() && grantResults.all { it == PackageManager.PERMISSION_GRANTED }) {
                if (previewView.isAvailable) openCamera()
            } else {
                Toast.makeText(this, "Izin kamera diperlukan untuk mengambil foto.", Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        startBackgroundThread()
        if (::previewView.isInitialized && previewView.isAvailable) {
            requestCameraPermissions()
        }
    }

    override fun onPause() {
        closeCamera()
        stopBackgroundThread()
        super.onPause()
    }

    private fun startBackgroundThread() {
        if (backgroundThread != null) return
        backgroundThread = HandlerThread("iOCam-Camera").also {
            it.start()
            backgroundHandler = Handler(it.looper)
        }
    }

    private fun stopBackgroundThread() {
        backgroundThread?.quitSafely()
        try {
            backgroundThread?.join()
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
        backgroundThread = null
        backgroundHandler = null
    }

    @SuppressLint("MissingPermission")
    private fun openCamera() {
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) return
        val handler = backgroundHandler ?: return
        try {
            if (!cameraLock.tryAcquire(2500, TimeUnit.MILLISECONDS)) {
                throw RuntimeException("Timeout saat membuka kamera.")
            }
            val selectedId = cameraManager.cameraIdList.firstOrNull { id ->
                cameraManager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.LENS_FACING) == lensFacing
            } ?: cameraManager.cameraIdList.firstOrNull()

            if (selectedId == null) {
                cameraLock.release()
                Toast.makeText(this, "Kamera tidak ditemukan.", Toast.LENGTH_SHORT).show()
                return
            }
            activeCameraId = selectedId
            val characteristics = cameraManager.getCameraCharacteristics(selectedId)
            flashAvailable = characteristics.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            val map = characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
            val sizes = map?.getOutputSizes(SurfaceTexture::class.java)
            val chosen = sizes
                ?.filter { it.width <= 1920 && it.height <= 1080 }
                ?.maxByOrNull { it.width * it.height }
                ?: sizes?.maxByOrNull { it.width * it.height }
            if (chosen != null) {
                previewWidth = chosen.width
                previewHeight = chosen.height
            }

            val jpegSizes = map?.getOutputSizes(android.graphics.ImageFormat.JPEG)
            val jpegSize = jpegSizes?.maxByOrNull { it.width * it.height }
                ?: android.util.Size(1920, 1080)
            imageReader?.close()
            imageReader = ImageReader.newInstance(jpegSize.width, jpegSize.height, android.graphics.ImageFormat.JPEG, 2).apply {
                setOnImageAvailableListener({ reader -> saveImage(reader.acquireLatestImage()) }, handler)
            }

            cameraManager.openCamera(selectedId, object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    cameraLock.release()
                    cameraDevice = camera
                    createPreviewSession()
                    updateFlashButton()
                }

                override fun onDisconnected(camera: CameraDevice) {
                    cameraLock.release()
                    camera.close()
                    cameraDevice = null
                }

                override fun onError(camera: CameraDevice, error: Int) {
                    cameraLock.release()
                    camera.close()
                    cameraDevice = null
                    runOnUiThread {
                        Toast.makeText(this@MainActivity, "Kamera gagal dibuka ($error).", Toast.LENGTH_SHORT).show()
                    }
                }
            }, handler)
        } catch (error: Exception) {
            if (cameraLock.availablePermits() == 0) cameraLock.release()
            Toast.makeText(this, error.message ?: "Tidak dapat membuka kamera.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun createPreviewSession() {
        val camera = cameraDevice ?: return
        val texture = previewView.surfaceTexture ?: return
        val reader = imageReader ?: return
        texture.setDefaultBufferSize(previewWidth, previewHeight)
        val previewSurface = Surface(texture)
        try {
            val builder = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                addTarget(previewSurface)
                set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO)
                set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
            }
            previewRequest = builder
            camera.createCaptureSession(
                listOf(previewSurface, reader.surface),
                object : CameraCaptureSession.StateCallback() {
                    override fun onConfigured(session: CameraCaptureSession) {
                        if (cameraDevice == null) return
                        captureSession = session
                        updatePreview()
                    }

                    override fun onConfigureFailed(session: CameraCaptureSession) {
                        runOnUiThread {
                            Toast.makeText(this@MainActivity, "Gagal menyiapkan preview kamera.", Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                backgroundHandler
            )
        } catch (error: CameraAccessException) {
            Toast.makeText(this, "Preview kamera tidak dapat dimulai.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun updatePreview() {
        val session = captureSession ?: return
        val builder = previewRequest ?: return
        try {
            builder.set(
                CaptureRequest.FLASH_MODE,
                if (flashEnabled && flashAvailable) CaptureRequest.FLASH_MODE_TORCH
                else CaptureRequest.FLASH_MODE_OFF
            )
            session.setRepeatingRequest(builder.build(), null, backgroundHandler)
        } catch (_: CameraAccessException) {
            // The session may be closing while the activity is leaving the screen.
        }
    }

    private fun updateFlashButton() {
        runOnUiThread {
            flashButton.text = when {
                !flashAvailable -> "FLASH —"
                flashEnabled -> "FLASH ON"
                else -> "FLASH OFF"
            }
            flashButton.alpha = if (flashAvailable) 1f else 0.55f
        }
    }

    private fun switchCamera() {
        if (cameraManager.cameraIdList.size < 2) {
            Toast.makeText(this, "Perangkat hanya memiliki satu kamera.", Toast.LENGTH_SHORT).show()
            return
        }
        lensFacing = if (lensFacing == CameraCharacteristics.LENS_FACING_BACK) {
            CameraCharacteristics.LENS_FACING_FRONT
        } else {
            CameraCharacteristics.LENS_FACING_BACK
        }
        flashEnabled = false
        closeCamera()
        updateFlashButton()
        openCamera()
    }

    private fun capturePhoto() {
        val camera = cameraDevice ?: return
        val session = captureSession ?: return
        val reader = imageReader ?: return
        try {
            val builder = camera.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
                addTarget(reader.surface)
                set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO)
                set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                // Keep the torch mode consistent between preview and still capture.
                set(CaptureRequest.FLASH_MODE, if (flashEnabled && flashAvailable) {
                    CaptureRequest.FLASH_MODE_TORCH
                } else {
                    CaptureRequest.FLASH_MODE_OFF
                })
                set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
                set(CaptureRequest.JPEG_ORIENTATION, jpegOrientation())
            }
            session.capture(builder.build(), object : CameraCaptureSession.CaptureCallback() {
                override fun onCaptureCompleted(
                    session: CameraCaptureSession,
                    request: CaptureRequest,
                    result: android.hardware.camera2.TotalCaptureResult
                ) {
                    runOnUiThread {
                        Toast.makeText(this@MainActivity, "Foto diambil.", Toast.LENGTH_SHORT).show()
                    }
                }

                override fun onCaptureFailed(
                    session: CameraCaptureSession,
                    request: CaptureRequest,
                    failure: android.hardware.camera2.CaptureFailure
                ) {
                    runOnUiThread {
                        Toast.makeText(this@MainActivity, "Gagal mengambil foto.", Toast.LENGTH_SHORT).show()
                    }
                }
            }, backgroundHandler)
        } catch (_: CameraAccessException) {
            Toast.makeText(this, "Kamera sedang tidak siap.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun jpegOrientation(): Int {
        val characteristics = activeCameraId?.let { cameraManager.getCameraCharacteristics(it) }
        val sensor = characteristics?.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 90
        val rotation = when (windowManager.defaultDisplay.rotation) {
            Surface.ROTATION_90 -> 90
            Surface.ROTATION_180 -> 180
            Surface.ROTATION_270 -> 270
            else -> 0
        }
        return if (lensFacing == CameraCharacteristics.LENS_FACING_FRONT) {
            (sensor + rotation) % 360
        } else {
            (sensor - rotation + 360) % 360
        }
    }

    private fun saveImage(image: Image?) {
        if (image == null) return
        val bytes = try {
            val buffer = image.planes[0].buffer
            ByteArray(buffer.remaining()).also { buffer.get(it) }
        } finally {
            image.close()
        }
        try {
            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "iOCam_$timestamp.jpg")
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_DCIM + "/iOCam")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                } else {
                    val directory = File(
                        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                        "iOCam"
                    )
                    if (!directory.exists()) directory.mkdirs()
                    put(MediaStore.Images.Media.DATA, File(directory, "iOCam_$timestamp.jpg").absolutePath)
                }
            }
            val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Tidak dapat membuat file foto.")
            try {
                contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                    ?: throw IllegalStateException("Tidak dapat menyimpan foto.")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val complete = ContentValues().apply {
                        put(MediaStore.Images.Media.IS_PENDING, 0)
                    }
                    contentResolver.update(uri, complete, null, null)
                }
                runOnUiThread {
                    Toast.makeText(this, "Foto tersimpan di DCIM/iOCam.", Toast.LENGTH_SHORT).show()
                }
            } catch (writeError: Exception) {
                contentResolver.delete(uri, null, null)
                throw writeError
            }
        } catch (error: Exception) {
            runOnUiThread {
                Toast.makeText(this, "Gagal menyimpan foto: " + (error.message ?: "error"), Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun closeCamera() {
        try {
            cameraLock.acquire()
            captureSession?.close()
            captureSession = null
            cameraDevice?.close()
            cameraDevice = null
            imageReader?.close()
            imageReader = null
            previewRequest = null
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        } finally {
            if (cameraLock.availablePermits() == 0) cameraLock.release()
        }
    }

    companion object {
        private const val REQUEST_CAMERA = 101
    }
}
