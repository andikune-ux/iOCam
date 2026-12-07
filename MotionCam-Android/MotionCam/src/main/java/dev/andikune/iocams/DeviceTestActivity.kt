package dev.andikune.iocams

import android.graphics.ImageFormat
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.params.StreamConfigurationMap
import android.os.Build
import android.os.Bundle
import android.util.Range
import android.util.Size
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.annotation.Nullable
import androidx.appcompat.app.AppCompatActivity
import java.util.Locale

/** Read-only Camera2 capability diagnostics. Does not open or modify the camera. */
class DeviceTestActivity : AppCompatActivity() {
    private lateinit var content: LinearLayout
    private lateinit var summary: TextView

    override fun onCreate(@Nullable savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = "Uji Perangkat"
        val scroll = ScrollView(this)
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val padding = dp(16)
            setPadding(padding, padding, padding, padding)
        }
        scroll.addView(content)
        setContentView(scroll)

        content.addView(text("DIAGNOSTIK KAMERA", 20, true))
        content.addView(
            text(
                "${Build.MANUFACTURER} ${Build.MODEL}\nAndroid ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
                14,
                false
            )
        )
        summary = text("", 15, true).apply {
            setPadding(0, dp(12), 0, dp(8))
        }
        content.addView(summary)

        content.addView(Button(this).apply {
            setText("UJI ULANG PERANGKAT")
            setOnClickListener { runDiagnostics() }
        })

        content.addView(
            text(
                "Hasil pemeriksaan berasal dari metadata Camera2 yang dilaporkan oleh firmware. " +
                    "Status tidak didukung berarti fitur tidak diumumkan oleh kamera; status info berarti " +
                    "fitur perlu pengujian tambahan atau tidak dapat dipastikan hanya dari metadata.",
                13,
                false
            )
        )
        runDiagnostics()
    }

    private fun runDiagnostics() {
        content.removeViews(4, (content.childCount - 4).coerceAtLeast(0))
        var supported = 0
        var unsupported = 0
        var unknown = 0
        var cameras = 0
        val manager = getSystemService(CAMERA_SERVICE) as CameraManager

        try {
            val ids = manager.cameraIdList
            cameras = ids.size
            if (ids.isEmpty()) {
                addLine("[TIDAK] Tidak ada kamera yang terdeteksi", true)
            }

            for (id in ids) {
                val characteristics = manager.getCameraCharacteristics(id)
                val rows = ArrayList<String>()
                val facing = characteristics.get(CameraCharacteristics.LENS_FACING)
                val level = characteristics.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)
                val caps = characteristics.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)
                val raw = has(caps, CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW)
                val manualSensor = has(caps, CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR)
                val manualPost = has(caps, CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_POST_PROCESSING)
                val burst = has(caps, CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_BURST_CAPTURE)
                val backward = has(caps, CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_BACKWARD_COMPATIBLE)

                val facingName = when (facing) {
                    CameraCharacteristics.LENS_FACING_FRONT -> "Depan"
                    CameraCharacteristics.LENS_FACING_BACK -> "Belakang"
                    CameraCharacteristics.LENS_FACING_EXTERNAL -> "Eksternal"
                    null -> "Tidak diketahui"
                    else -> "Lainnya"
                }
                rows.add("ID kamera: $id • $facingName")
                rows.add("Camera2 hardware level: ${hardwareLevel(level)}")
                rows.add(status("Camera2 / kontrol kamera standar", backward))
                rows.add(status("RAW sensor (DNG/RAW pipeline)", raw))
                rows.add(status("Manual sensor (ISO & shutter)", manualSensor))
                rows.add(status("Manual post-processing", manualPost))
                rows.add(status("Burst capture capability", burst))

                val af = characteristics.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES)
                val ae = characteristics.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_MODES)
                val awb = characteristics.get(CameraCharacteristics.CONTROL_AWB_AVAILABLE_MODES)
                rows.add(
                    status(
                        "Autofocus",
                        contains(af, CaptureRequest.CONTROL_AF_MODE_AUTO) ||
                            contains(af, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                    )
                )
                rows.add(
                    status(
                        "Continuous autofocus",
                        contains(af, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                    )
                )
                rows.add(status("Auto exposure", ae != null && ae.isNotEmpty()))
                rows.add(status("Auto white balance", awb != null && awb.isNotEmpty()))

                val flash = characteristics.get(CameraCharacteristics.FLASH_INFO_AVAILABLE)
                rows.add(status("Flash", flash == true))
                val videoStab = characteristics.get(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES)
                val opticalStab = characteristics.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION)
                rows.add(
                    status(
                        "Video stabilization",
                        contains(videoStab, CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_ON)
                    )
                )
                rows.add(status("Optical stabilization (OIS)", contains(opticalStab, 1)))

                val map: StreamConfigurationMap? =
                    characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                if (map != null) {
                    val jpeg = map.getOutputSizes(ImageFormat.JPEG)
                    val rawSizes = if (raw) map.getOutputSizes(ImageFormat.RAW_SENSOR) else null
                    val yuv = map.getOutputSizes(ImageFormat.YUV_420_888)
                    rows.add(status("Output JPEG", !jpeg.isNullOrEmpty()))
                    rows.add(status("Output YUV_420_888", !yuv.isNullOrEmpty()))
                    rows.add(status("Output RAW_SENSOR", !rawSizes.isNullOrEmpty()))
                    if (!jpeg.isNullOrEmpty()) rows.add("Resolusi JPEG maksimum: ${largest(jpeg)}")
                    if (!rawSizes.isNullOrEmpty()) rows.add("Resolusi RAW maksimum: ${largest(rawSizes)}")
                    if (Build.VERSION.SDK_INT >= 23) {
                        val highSpeed = map.highSpeedVideoSizes
                        rows.add(status("High-speed video stream", !highSpeed.isNullOrEmpty()))
                    }
                } else {
                    rows.add("[INFO] Stream configuration map tidak tersedia")
                }

                val iso: Range<Int>? = characteristics.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
                val exposure: Range<Long>? = characteristics.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
                rows.add(
                    if (iso == null) "[TIDAK] Rentang ISO manual tidak tersedia"
                    else "[DIDUKUNG] Rentang ISO: ${iso.lower}–${iso.upper}"
                )
                rows.add(
                    if (exposure == null) "[TIDAK] Rentang shutter manual tidak tersedia"
                    else String.format(
                        Locale.US,
                        "[DIDUKUNG] Shutter: %.6f–%.3f detik",
                        exposure.lower / 1.0e9,
                        exposure.upper / 1.0e9
                    )
                )

                val focal = characteristics.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
                focal?.let { if (it.isNotEmpty()) rows.add("Focal length: ${join(it)} mm") }
                val sensor = characteristics.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
                val pixels = characteristics.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE)
                if (sensor != null) rows.add("Ukuran sensor: ${sensor.width} × ${sensor.height} mm")
                if (pixels != null) rows.add("Resolusi sensor: ${pixels.width} × ${pixels.height}")

                if (Build.VERSION.SDK_INT >= 28) {
                    rows.add(
                        status(
                            "Logical multi-camera",
                            has(caps, CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_LOGICAL_MULTI_CAMERA)
                        )
                    )
                    rows.add(
                        status(
                            "Depth output",
                            has(caps, CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_DEPTH_OUTPUT)
                        )
                    )
                    rows.add(
                        status(
                            "YUV reprocessing",
                            has(caps, CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_YUV_REPROCESSING)
                        )
                    )
                    rows.add(
                        status(
                            "Private reprocessing",
                            has(caps, CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_PRIVATE_REPROCESSING)
                        )
                    )
                    rows.add("Kamera fisik dalam logical camera: ${characteristics.physicalCameraIds.size}")
                }

                val gcamIndicators = (level == CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_FULL ||
                    level == CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_3) &&
                    raw && manualSensor && manualPost
                rows.add(
                    "[INFO] Indikator kompatibilitas GCam: " +
                        if (gcamIndicators) "cukup lengkap (bukan jaminan semua port GCam berjalan)"
                        else "terbatas; kompatibilitas port GCam tidak bisa dipastikan dari API saja"
                )

                content.addView(
                    text("KAMERA ${id.uppercase(Locale.US)}", 17, true).apply {
                        setPadding(0, dp(18), 0, dp(6))
                    }
                )
                for (row in rows) {
                    content.addView(text(row, 14, row.startsWith("[TIDAK]")))
                    when {
                        row.startsWith("[DIDUKUNG]") -> supported++
                        row.startsWith("[TIDAK]") -> unsupported++
                        row.startsWith("[INFO]") -> unknown++
                    }
                }
            }
        } catch (e: Exception) {
            addLine(
                "[INFO] Pemeriksaan kamera gagal: ${e.javaClass.simpleName}" +
                    (e.message?.let { " — $it" } ?: ""),
                true
            )
            unknown++
        }

        summary.text = "Kamera terdeteksi: $cameras • Didukung: $supported • Tidak didukung: $unsupported • Info/perlu uji: $unknown"
        addLine(
            "Catatan: hasil ini menguji kemampuan yang diumumkan Camera2. " +
                "Dukungan GCam bergantung pada HAL, vendor extensions, pemrosesan ISP, dan port aplikasi; " +
                "tidak ada satu hasil API yang dapat menjamin semua fitur GCam.",
            false
        )
    }

    private fun status(label: String, supported: Boolean) =
        if (supported) "[DIDUKUNG] $label" else "[TIDAK] $label"

    private fun has(values: IntArray?, target: Int) = contains(values, target)

    private fun contains(values: IntArray?, target: Int): Boolean =
        values?.any { it == target } == true

    private fun hardwareLevel(level: Int?): String = when (level) {
        null -> "Tidak diketahui"
        CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY -> "LEGACY"
        CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED -> "LIMITED"
        CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_FULL -> "FULL"
        CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_3 -> "LEVEL_3"
        else -> "EXTERNAL / lainnya ($level)"
    }

    private fun largest(sizes: Array<Size>): String {
        val best = sizes.maxByOrNull { it.width.toLong() * it.height } ?: return "Tidak diketahui"
        return "${best.width} × ${best.height}"
    }

    private fun join(values: FloatArray): String =
        values.joinToString(", ") { String.format(Locale.US, "%.2f", it) }

    private fun addLine(value: String, warning: Boolean) {
        content.addView(text(value, 14, warning).apply {
            setPadding(0, dp(8), 0, dp(8))
        })
    }

    private fun text(value: String, size: Int, bold: Boolean): TextView =
        TextView(this).apply {
            text = value
            textSize = size.toFloat()
            setTextColor(getColor(android.R.color.white))
            if (bold) setTypeface(null, android.graphics.Typeface.BOLD)
            setPadding(0, dp(4), 0, dp(4))
        }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density + 0.5f).toInt()
}
