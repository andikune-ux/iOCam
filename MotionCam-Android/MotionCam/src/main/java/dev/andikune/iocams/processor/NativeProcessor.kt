package dev.andikune.iocams.processor

class NativeProcessor {
    fun processInMemory(
        outputPath: String,
        listener: NativeProcessorProgressListener
    ): Boolean = ProcessInMemory(outputPath, listener)

    fun processFile(
        inputPath: String,
        outputPath: String,
        listener: NativeProcessorProgressListener
    ) {
        ProcessFile(inputPath, outputPath, listener)
    }

    private external fun ProcessInMemory(
        outputPath: String,
        progressListener: NativeProcessorProgressListener
    ): Boolean

    private external fun ProcessFile(
        inputPath: String,
        outputPath: String,
        progressListener: NativeProcessorProgressListener
    ): Boolean

    private external fun GetLastError(): String?
}
