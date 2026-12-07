package dev.andikune.iocams.processor

import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.ResultReceiver
import android.util.Log
import java.io.File

class ProcessorReceiver(handler: Handler) : ResultReceiver(handler) {

    interface Receiver {
        fun onPreviewSaved(outputPath: String?)
        fun onProcessingStarted()
        fun onProcessingProgress(progress: Int)
        fun onProcessingCompleted(internalPath: File, contentUri: Uri)
    }

    private var receiver: Receiver? = null

    fun setReceiver(receiver: Receiver?) {
        this.receiver = receiver
    }

    override fun onReceiveResult(resultCode: Int, resultData: Bundle) {
        val callback = receiver ?: return

        Log.d(ProcessorService.TAG, "onReceiveResult($resultCode)")

        when (resultCode) {
            PROCESS_CODE_STARTED -> callback.onProcessingStarted()

            PROCESS_CODE_PREVIEW_READY -> {
                val outputPath = resultData.getString(PROCESS_CODE_OUTPUT_FILE_PATH_KEY)
                callback.onPreviewSaved(outputPath)
            }

            PROCESS_CODE_PROGRESS -> {
                val progress = resultData.getInt(PROCESS_CODE_PROGRESS_VALUE_KEY, 0)
                callback.onProcessingProgress(progress)
            }

            PROCESS_CODE_COMPLETED -> {
                val outputPath = resultData.getString(PROCESS_CODE_OUTPUT_FILE_PATH_KEY)
                val contentUri = resultData.getString(PROCESS_CODE_CONTENT_URI_KEY)
                callback.onProcessingCompleted(File(outputPath!!), Uri.parse(contentUri!!))
            }
        }
    }

    companion object {
        const val PROCESS_CODE_STARTED = 1000
        const val PROCESS_CODE_PROGRESS = 1001
        const val PROCESS_CODE_PREVIEW_READY = 1002
        const val PROCESS_CODE_COMPLETED = 1003

        const val PROCESS_CODE_OUTPUT_FILE_PATH_KEY = "outputFilePath"
        const val PROCESS_CODE_CONTENT_URI_KEY = "contentUri"
        const val PROCESS_CODE_PROGRESS_VALUE_KEY = "progressValue"
    }
}
