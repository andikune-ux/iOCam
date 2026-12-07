package dev.andikune.iocams.processor

interface NativeProcessorProgressListener {
    fun onPreviewSaved(outputPath: String): String
    fun onProgressUpdate(progress: Int): Boolean
    fun onCompleted()
    fun onError(error: String)
}
