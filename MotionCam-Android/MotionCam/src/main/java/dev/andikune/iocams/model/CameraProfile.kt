package dev.andikune.iocams.model

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class CameraProfile private constructor() {
    companion object {
        private const val CAPTURE_OUTPUT_PATH_NAME = "motionCam"
        private val OUTPUT_DATE_FORMAT = SimpleDateFormat(
            "yyyyMMdd_HHmmss",
            Locale.forLanguageTag("en-US")
        )

        private fun generateFilename(): String =
            String.format(Locale.getDefault(), "IMG_%s.zip", OUTPUT_DATE_FORMAT.format(Date()))

        @JvmStatic
        fun getRootOutputPath(context: Context): File {
            val root = File(context.filesDir.path + File.separator + CAPTURE_OUTPUT_PATH_NAME)
            if (!root.exists() && !root.mkdirs()) {
                throw IllegalStateException("Can't create output directory")
            }
            return root
        }

        @JvmStatic
        fun generateCaptureFile(context: Context): File =
            File(getRootOutputPath(context), generateFilename())

        const val DEFAULT_JPEG_QUALITY = 95

        // Light
        const val DEFAULT_CONTRAST = 50
        const val DEFAULT_WHITE_POINT = 50

        // Saturation
        const val DEFAULT_SATURATION = 60
        const val DEFAULT_GREENS = 50
        const val DEFAULT_BLUES = 50

        // Detail
        const val DEFAULT_SHARPNESS = 40
        const val DEFAULT_DETAIL = 25
    }
}
