package dev.andikune.iocams

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Switch
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

object CameraSettings {
    const val PREFS = "camera_preferences"
    const val RESOLUTION = "resolution"
    const val PHOTO_RESOLUTION = "photo_resolution"
    const val PHOTO_ASPECT = "photo_aspect"
    const val VIDEO_RESOLUTION = "video_resolution"
    const val VIDEO_FPS = "video_fps"
    const val VIDEO_BITRATE = "video_bitrate"
    const val VIDEO_CODEC = "video_codec"
    const val VIDEO_AUDIO = "video_audio"
    const val VIDEO_AUDIO_BITRATE = "video_audio_bitrate"
    const val VIDEO_STABILIZATION = "video_stabilization"
    const val JPEG_QUALITY = "jpeg_quality"
    const val TIMER = "timer"
    const val GRID = "grid"
    const val KEEP_SCREEN = "keep_screen_on"
    const val FOLDER = "folder"
}

class SettingsActivity : AppCompatActivity() {
    private val prefs by lazy { getSharedPreferences(CameraSettings.PREFS, MODE_PRIVATE) }
    private lateinit var list: LinearLayout
    private var activeContainer: LinearLayout? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(8, 15, 21)
        window.navigationBarColor = Color.rgb(8, 15, 21)
        if (android.os.Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false

        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.rgb(8, 15, 21))
            clipToPadding = false
            isFillViewport = true
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
        }
        list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(24), dp(20), dp(36))
        }
        scroll.addView(list)
        setContentView(scroll)

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        top.addView(TextView(this).apply {
            text = "‹"
            textSize = 34f
            setTextColor(Color.WHITE)
            setPadding(0, 0, dp(18), 0)
            minWidth = dp(48)
            minHeight = dp(48)
            gravity = Gravity.CENTER
            setOnClickListener {
                finish()
                overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
            }
        })
        top.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(TextView(this@SettingsActivity).apply {
                text = "Pengaturan"
                textSize = 28f
                setTextColor(Color.WHITE)
                setTypeface(null, android.graphics.Typeface.BOLD)
            })
            addView(TextView(this@SettingsActivity).apply {
                text = "Kamera sederhana. Kontrol yang tepat."
                textSize = 13f
                setTextColor(Color.rgb(169, 187, 197))
            })
        })
        list.addView(top)
        list.addView(TextView(this).apply {
            text = "iOCam  /  CAMERA"
            textSize = 10f
            letterSpacing = 0.18f
            setTextColor(Color.rgb(93, 226, 208))
            setPadding(dp(2), dp(18), 0, dp(2))
        })
        section("FOTO")
        card {
            choice("Resolusi foto", resolutionLabel(), arrayOf("Maksimal tersedia", "12 MP", "8 MP", "5 MP")) { i ->
                prefs.edit().putString(CameraSettings.PHOTO_RESOLUTION, arrayOf("max", "12", "8", "5")[i]).apply(); recreate()
            }
            divider()
            choice("Rasio foto", prefs.getString(CameraSettings.PHOTO_ASPECT, "4:3") ?: "4:3", arrayOf("4:3", "16:9", "1:1")) { i ->
                prefs.edit().putString(CameraSettings.PHOTO_ASPECT, arrayOf("4:3", "16:9", "1:1")[i]).apply(); recreate()
            }
            divider()
            choice("Kualitas JPEG", "${prefs.getInt(CameraSettings.JPEG_QUALITY, 95)}%", arrayOf("80%", "85%", "90%", "95%", "100%")) { i ->
                prefs.edit().putInt(CameraSettings.JPEG_QUALITY, intArrayOf(80, 85, 90, 95, 100)[i]).apply(); recreate()
            }
            divider()
            choice("Timer foto", timerLabel(), arrayOf("Mati", "3 detik", "5 detik", "10 detik")) { i ->
                prefs.edit().putString(CameraSettings.TIMER, arrayOf("0", "3", "5", "10")[i]).apply(); recreate()
            }
        }
        section("VIDEO")
        card {
            choice("Resolusi video", videoResolutionLabel(), arrayOf("Maksimal tersedia", "1080p Full HD", "720p HD", "480p SD")) { i ->
                prefs.edit().putString(CameraSettings.VIDEO_RESOLUTION, arrayOf("max", "1080", "720", "480")[i]).apply(); recreate()
            }
            divider()
            val fpsOptions = supportedVideoFrameRates()
            val selectedFps = prefs.getInt(CameraSettings.VIDEO_FPS, 30)
            val fpsValues = (fpsOptions + selectedFps).distinct().sorted()
            choice("Frame rate", "${selectedFps} fps", fpsValues.map { "$it fps" }.toTypedArray()) { i ->
                prefs.edit().putInt(CameraSettings.VIDEO_FPS, fpsValues[i]).apply(); recreate()
            }
            divider()
            choice("Bitrate video", videoBitrateLabel(), arrayOf("4 Mbps · Hemat", "6 Mbps · Standar", "10 Mbps · Tinggi", "16 Mbps · Maksimal")) { i ->
                prefs.edit().putInt(CameraSettings.VIDEO_BITRATE, intArrayOf(4_000_000, 6_000_000, 10_000_000, 16_000_000)[i]).apply(); recreate()
            }
            divider()
            val codecOptions = if (isEncoderAvailable("video/hevc")) {
                arrayOf("H.264 / AVC · Kompatibel", "H.265 / HEVC · Hemat ruang")
            } else {
                arrayOf("H.264 / AVC · Kompatibel")
            }
            val selectedCodec = if (prefs.getString(CameraSettings.VIDEO_CODEC, "h264") == "hevc" && codecOptions.size > 1) "H.265 / HEVC" else "H.264 / AVC"
            choice("Codec video", selectedCodec, codecOptions) { i ->
                prefs.edit().putString(CameraSettings.VIDEO_CODEC, if (codecOptions[i].startsWith("H.265")) "hevc" else "h264").apply(); recreate()
            }
            divider()
            toggle("Rekam audio", "Simpan suara dari mikrofon bersama video", CameraSettings.VIDEO_AUDIO, true)
            divider()
            choice("Kualitas audio", videoAudioBitrateLabel(), arrayOf("96 kbps", "128 kbps", "192 kbps")) { i ->
                prefs.edit().putInt(CameraSettings.VIDEO_AUDIO_BITRATE, intArrayOf(96_000, 128_000, 192_000)[i]).apply(); recreate()
            }
            divider()
            toggle("Stabilisasi video", "Aktifkan EIS Camera2 jika didukung kamera. Pada resolusi/FPS tertentu perangkat dapat menonaktifkannya.", CameraSettings.VIDEO_STABILIZATION, false)
        }
        section("TAMPILAN")
        card {
            toggle("Garis grid 3×3", "Bantu komposisi foto", CameraSettings.GRID, true)
            divider()
            toggle("Layar tetap menyala", "Cegah layar mati saat kamera terbuka", CameraSettings.KEEP_SCREEN, true)
        }
        section("PENYIMPANAN")
        card {
            choice("Folder foto", prefs.getString(CameraSettings.FOLDER, "iOCam") ?: "iOCam", arrayOf("iOCam", "Camera", "Pictures")) { i ->
                prefs.edit().putString(CameraSettings.FOLDER, arrayOf("iOCam", "Camera", "Pictures")[i]).apply(); recreate()
            }
        }
        section("KONTROL MANUAL")
        card {
            info("ISO, shutter manual, fokus manual, white balance, dan kompensasi eksposur belum aktif. Kontrol akan ditambahkan setelah kemampuan sensor perangkat diperiksa.")
        }
        section("FITUR LANJUTAN")
        card {
            info("Mode malam memakai scene mode Camera2 bawaan perangkat jika tersedia; hasilnya bergantung pada vendor kamera dan bukan night stacking multi-frame. Burst mengambil 5 foto berurutan. Video standar merekam MP4 H.264 dengan audio AAC. Live Photo menghasilkan satu file Motion Photo JPEG dengan klip H.264/AAC yang disisipkan, buffer sekitar 1,5 detik sebelum dan sesudah rana, serta metadata Motion Photo Android 1.0. Fitur ini memerlukan izin mikrofon dan dukungan kombinasi output kamera; formatnya bukan pasangan Live Photo Apple. HDR komputasional, RAW/DNG, panorama stitching, portrait segmentation, dan slow motion belum diimplementasikan.")
        }
        section("TENTANG iOCam")
        card {
            info("Pembaruan resmi diperiksa melalui GitHub Releases. APK diverifikasi berdasarkan package, versi, dan sertifikat penandatangan sebelum pemasangan.")
            divider()
            actionRow("Cek Update", "Periksa versi terbaru iOCam") {
                UpdateManager.check(this@SettingsActivity)
            }
            divider()
            val versionInfo = try {
                val packageInfo = packageManager.getPackageInfo(packageName, 0)
                val code = if (android.os.Build.VERSION.SDK_INT >= 28) packageInfo.longVersionCode else packageInfo.versionCode.toLong()
                "Versi ${packageInfo.versionName} ($code)"
            } catch (_: Exception) { "Versi tidak diketahui" }
            info(versionInfo)
        }
        list.addView(TextView(this).apply {
            text = "RESET SEMUA PENGATURAN"
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(255, 145, 145))
            setPadding(0, dp(24), 0, dp(18))
            setOnClickListener {
                AlertDialog.Builder(this@SettingsActivity)
                    .setTitle("Reset pengaturan?")
                    .setMessage("Semua pilihan kamera akan dikembalikan ke nilai awal.")
                    .setNegativeButton("Batal", null)
                    .setPositiveButton("Reset") { _, _ -> prefs.edit().clear().apply(); recreate() }
                    .show()
            }
        })
    }

    private fun section(value: String) {
        list.addView(TextView(this).apply {
            text = value
            textSize = 10f
            letterSpacing = 0.18f
            setTextColor(Color.rgb(93, 226, 208))
            setPadding(dp(3), dp(26), 0, dp(12))
        })
    }

    private fun card(content: LinearLayout.() -> Unit) {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(4), dp(16), dp(4))
            background = GradientDrawable().apply {
                setColor(Color.rgb(18, 31, 42))
                cornerRadius = dp(22).toFloat()
                setStroke(dp(1), Color.rgb(48, 72, 85))
            }
        }
        list.addView(panel, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        val previous = activeContainer
        activeContainer = panel
        panel.content()
        activeContainer = previous
    }

    private fun choice(label: String, value: String, options: Array<String>, action: (Int) -> Unit) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(17), 0, dp(17))
            minimumHeight = dp(56)
            isClickable = true
            isFocusable = true
            setBackgroundResource(android.R.drawable.list_selector_background)
        }
        row.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(TextView(this@SettingsActivity).apply {
                text = label; textSize = 15f; setTextColor(Color.WHITE)
            })
        }, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(TextView(this).apply {
            text = value + "   ›"; textSize = 13f; setTextColor(Color.rgb(138, 243, 228))
        })
        row.setOnClickListener {
            AlertDialog.Builder(this).setTitle(label).setItems(options) { _, which -> action(which) }.show()
        }
        activeContainer?.addView(row)
    }

    private fun actionRow(label: String, subtitle: String, action: () -> Unit) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(15), 0, dp(15))
            isClickable = true
            isFocusable = true
            setOnClickListener { action() }
        }
        row.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(TextView(this@SettingsActivity).apply {
                text = label; textSize = 15f; setTextColor(Color.WHITE)
            })
            addView(TextView(this@SettingsActivity).apply {
                text = subtitle; textSize = 11f; setTextColor(Color.rgb(169, 187, 197))
            })
        }, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(TextView(this).apply {
            text = "PERIKSA  ›"; textSize = 12f; setTextColor(Color.rgb(138, 243, 228))
        })
        activeContainer?.addView(row)
    }

    private fun toggle(label: String, subtitle: String, key: String, default: Boolean) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(14), 0, dp(14))
            minimumHeight = dp(60)
        }
        row.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(TextView(this@SettingsActivity).apply {
                text = label; textSize = 15f; setTextColor(Color.WHITE)
            })
            addView(TextView(this@SettingsActivity).apply {
                text = subtitle; textSize = 11f; setTextColor(Color.rgb(169, 187, 197))
            })
        }, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(Switch(this).apply {
            isChecked = prefs.getBoolean(key, default)
            setOnCheckedChangeListener { _, checked -> prefs.edit().putBoolean(key, checked).apply() }
        })
        activeContainer?.addView(row)
    }

    private fun info(value: String) {
        activeContainer?.addView(TextView(this).apply {
            text = value
            textSize = 13f
            setTextColor(Color.rgb(180, 196, 205))
            setPadding(0, dp(15), 0, dp(15))
            setLineSpacing(dp(4).toFloat(), 1f)
        })
    }

    private fun divider() {
        activeContainer?.addView(View(this).apply {
            setBackgroundColor(Color.rgb(42, 62, 74))
            layoutParams = LinearLayout.LayoutParams(-1, dp(1))
        })
    }

    private fun resolutionLabel() = when (prefs.getString(CameraSettings.PHOTO_RESOLUTION, prefs.getString(CameraSettings.RESOLUTION, "max"))) {
        "12" -> "Maks. 12 MP"
        "8" -> "Maks. 8 MP"
        "5" -> "Maks. 5 MP"
        else -> "Maksimal tersedia"
    }

    private fun supportedVideoFrameRates(): List<Int> {
        val supported = linkedSetOf<Int>()
        try {
            val manager = getSystemService(CAMERA_SERVICE) as android.hardware.camera2.CameraManager
            manager.cameraIdList.forEach { id ->
                val ranges = manager.getCameraCharacteristics(id)
                    .get(android.hardware.camera2.CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
                    .orEmpty()
                listOf(24, 25, 30, 48, 50, 60).forEach { fps ->
                    if (ranges.any { it.lower <= fps && it.upper >= fps }) supported.add(fps)
                }
            }
        } catch (_: Exception) { }
        return supported.sorted().ifEmpty { listOf(30) }
    }

    private fun isEncoderAvailable(mime: String): Boolean {
        return try {
            android.media.MediaCodecList(android.media.MediaCodecList.REGULAR_CODECS).codecInfos.any { info ->
                info.isEncoder && info.supportedTypes.any { it.equals(mime, ignoreCase = true) }
            }
        } catch (_: Exception) { false }
    }

    private fun videoResolutionLabel() = when (prefs.getString(CameraSettings.VIDEO_RESOLUTION, "720")) {
        "1080" -> "1080p Full HD"
        "480" -> "480p SD"
        "max" -> "Maksimal tersedia"
        else -> "720p HD"
    }

    private fun videoBitrateLabel() = when (prefs.getInt(CameraSettings.VIDEO_BITRATE, 6_000_000)) {
        4_000_000 -> "4 Mbps · Hemat"
        10_000_000 -> "10 Mbps · Tinggi"
        16_000_000 -> "16 Mbps · Maksimal"
        else -> "6 Mbps · Standar"
    }

    private fun videoAudioBitrateLabel() = "${prefs.getInt(CameraSettings.VIDEO_AUDIO_BITRATE, 128_000) / 1000} kbps"

    private fun timerLabel(): String {
        val seconds = prefs.getString(CameraSettings.TIMER, "0") ?: "0"
        return if (seconds == "0") "Mati" else "$seconds detik"
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}