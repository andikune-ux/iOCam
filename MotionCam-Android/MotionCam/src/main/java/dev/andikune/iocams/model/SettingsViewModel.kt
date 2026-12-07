package dev.andikune.iocams.model

import android.content.Context
import android.content.SharedPreferences
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel

class SettingsViewModel : ViewModel() {
    enum class RawMode { RAW10, RAW16 }

    @JvmField val memoryUseMb = MutableLiveData<Int>()
    @JvmField val cameraPreviewQuality = MutableLiveData<Int>()
    @JvmField val raw10 = MutableLiveData<Boolean>()
    @JvmField val raw16 = MutableLiveData<Boolean>()
    @JvmField val jpegQuality = MutableLiveData<Int>()
    @JvmField val autoNightMode = MutableLiveData<Boolean>()
    @JvmField val dualExposureControls = MutableLiveData<Boolean>()

    fun load(context: Context) {
        val prefs = context.getSharedPreferences(CAMERA_SHARED_PREFS, Context.MODE_PRIVATE)

        memoryUseMb.value = prefs.getInt(PREFS_KEY_MEMORY_USE_MBYTES, MINIMUM_MEMORY_USE_MB) - MINIMUM_MEMORY_USE_MB
        cameraPreviewQuality.value = prefs.getInt(PREFS_KEY_CAMERA_PREVIEW_QUALITY, 0)
        jpegQuality.value = prefs.getInt(PREFS_KEY_JPEG_QUALITY, CameraProfile.DEFAULT_JPEG_QUALITY)
        autoNightMode.value = prefs.getBoolean(PREFS_KEY_AUTO_NIGHT_MODE, true)
        dualExposureControls.value = prefs.getBoolean(PREFS_KEY_DUAL_EXPOSURE_CONTROLS, false)

        val rawMode = RawMode.valueOf(
            prefs.getString(PREFS_KEY_CAPTURE_MODE, RawMode.RAW10.name) ?: RawMode.RAW10.name
        )
        raw10.value = rawMode == RawMode.RAW10
        raw16.value = rawMode == RawMode.RAW16
    }

    private fun <T> getSetting(setting: LiveData<T>, defaultValue: T): T =
        setting.value ?: defaultValue

    fun save(context: Context) {
        val prefs = context.getSharedPreferences(CAMERA_SHARED_PREFS, Context.MODE_PRIVATE)
        val editor = prefs.edit()

        editor.putInt(
            PREFS_KEY_MEMORY_USE_MBYTES,
            MINIMUM_MEMORY_USE_MB + getSetting(memoryUseMb, MINIMUM_MEMORY_USE_MB)
        )
        editor.putInt(PREFS_KEY_CAMERA_PREVIEW_QUALITY, getSetting(cameraPreviewQuality, 0))
        editor.putInt(PREFS_KEY_JPEG_QUALITY, getSetting(jpegQuality, CameraProfile.DEFAULT_JPEG_QUALITY))
        editor.putBoolean(PREFS_KEY_AUTO_NIGHT_MODE, getSetting(autoNightMode, true))
        editor.putBoolean(PREFS_KEY_DUAL_EXPOSURE_CONTROLS, getSetting(dualExposureControls, false))

        val rawMode = when {
            getSetting(raw10, false) -> RawMode.RAW10
            getSetting(raw16, false) -> RawMode.RAW16
            else -> RawMode.RAW10
        }
        editor.putString(PREFS_KEY_CAPTURE_MODE, rawMode.name)
        editor.apply()
    }

    companion object {
        const val CAMERA_SHARED_PREFS = "camera_prefs"
        const val MINIMUM_MEMORY_USE_MB = 384
        const val MAXIMUM_MEMORY_USE_MB = 2048

        const val PREFS_KEY_MEMORY_USE_MBYTES = "memory_use_megabytes"
        const val PREFS_KEY_JPEG_QUALITY = "jpeg_quality"
        const val PREFS_KEY_SAVE_DNG = "save_dng"
        const val PREFS_KEY_CAMERA_PREVIEW_QUALITY = "camera_preview_quality"
        const val PREFS_KEY_AUTO_NIGHT_MODE = "auto_night_mode"
        const val PREFS_KEY_DUAL_EXPOSURE_CONTROLS = "dual_exposure_controls"
        const val PREFS_KEY_CAPTURE_MODE = "capture_mode"
        const val PREFS_KEY_HDR_EV = "ev"

        const val PREFS_KEY_IGNORE_CAMERA_IDS = "ignore_camera_ids"
        const val PREFS_KEY_UI_PREVIEW_CONTRAST = "ui_preview_contrast"
        const val PREFS_KEY_UI_PREVIEW_COLOUR = "ui_preview_colour"
        const val PREFS_KEY_UI_PREVIEW_TEMPERATURE_OFFSET = "ui_preview_temperature_offset"
        const val PREFS_KEY_UI_PREVIEW_TINT_OFFSET = "ui_preview_tint_offset"
        const val PREFS_KEY_UI_CAPTURE_MODE = "ui_capture_mode"
        const val PREFS_KEY_UI_SAVE_RAW = "ui_save_raw"
        const val PREFS_KEY_UI_HDR = "ui_hdr"
    }
}
