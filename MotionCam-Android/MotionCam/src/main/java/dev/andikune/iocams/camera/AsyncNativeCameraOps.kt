package dev.andikune.iocams.camera

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.util.Pair
import android.util.Size
import java.io.Closeable
import java.io.IOException
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

class AsyncNativeCameraOps(
    private val cameraSessionBridge: NativeCameraSessionBridge
) : Closeable {

    enum class PreviewSize(val scale: Int) {
        SMALL(8),
        MEDIUM(4),
        LARGE(2)
    }

    private val queuedBackgroundProcessor: ExecutorService = Executors.newSingleThreadExecutor()
    private val backgroundProcessor: ExecutorService = ThreadPoolExecutor(
        1,
        1,
        500,
        TimeUnit.MILLISECONDS,
        ArrayBlockingQueue(2),
        Executors.defaultThreadFactory(),
        ThreadPoolExecutor.DiscardOldestPolicy()
    )

    private val mainHandler = Handler(Looper.getMainLooper())
    private var unscaledSize: Size? = null

    interface PreviewListener {
        fun onPreviewAvailable(buffer: NativeCameraBuffer, image: Bitmap)
    }

    interface PostProcessSettingsListener {
        fun onSettingsEstimated(settings: PostProcessSettings?)
    }

    interface CaptureImageListener {
        fun onCaptured(handle: Long)
    }

    interface SharpnessMeasuredListener {
        fun onSharpnessMeasured(sharpnessList: List<Pair<NativeCameraBuffer, Double>>)
    }

    override fun close() {
        backgroundProcessor.shutdown()
        try {
            if (!backgroundProcessor.awaitTermination(500, TimeUnit.MILLISECONDS)) {
                backgroundProcessor.shutdownNow()
            }
        } catch (e: InterruptedException) {
            e.printStackTrace()
            Thread.currentThread().interrupt()
        }
    }

    fun captureImage(
        bufferHandle: Long,
        numSaveImages: Int,
        settings: PostProcessSettings,
        outputPath: String,
        listener: CaptureImageListener
    ) {
        backgroundProcessor.submit {
            cameraSessionBridge.captureImage(bufferHandle, numSaveImages, settings, outputPath)
            mainHandler.post { listener.onCaptured(bufferHandle) }
        }
    }

    fun estimateSettings(
        basicSettings: Boolean,
        shadowsBias: Float,
        listener: PostProcessSettingsListener
    ) {
        backgroundProcessor.submit {
            try {
                val result = cameraSessionBridge.estimatePostProcessSettings(basicSettings, shadowsBias)
                mainHandler.post { listener.onSettingsEstimated(result) }
            } catch (e: IOException) {
                e.printStackTrace()
            }
        }
    }

    fun measureSharpness(
        buffers: List<NativeCameraBuffer>,
        listener: SharpnessMeasuredListener
    ) {
        if (buffers.isEmpty()) return

        backgroundProcessor.submit {
            val result = ArrayList<Pair<NativeCameraBuffer, Double>>()
            for (buffer in buffers) {
                val sharpness = cameraSessionBridge.measureSharpness(buffer.timestamp)
                result.add(Pair(buffer, sharpness))
            }
            result.sortWith(Comparator { left, right ->
                left.second.compareTo(right.second)
            })
            mainHandler.post { listener.onSharpnessMeasured(result) }
        }
    }

    fun getPreviewSize(generateSize: PreviewSize, buffer: NativeCameraBuffer): Size {
        if (unscaledSize == null) {
            unscaledSize = cameraSessionBridge.getPreviewSize(1)
        }
        val baseSize = unscaledSize ?: return Size(0, 0)

        var width = baseSize.width / generateSize.scale
        var height = baseSize.height / generateSize.scale

        if (buffer.screenOrientation == NativeCameraBuffer.ScreenOrientation.PORTRAIT ||
            buffer.screenOrientation == NativeCameraBuffer.ScreenOrientation.REVERSE_PORTRAIT
        ) {
            val temp = width
            width = height
            height = temp
        }
        return Size(width, height)
    }

    fun generatePreview(
        buffer: NativeCameraBuffer,
        settings: PostProcessSettings,
        generateSize: PreviewSize,
        useBitmap: Bitmap?,
        listener: PreviewListener,
        canSkip: Boolean
    ) {
        val postProcessSettings = settings.clone()
        val executor = if (canSkip) backgroundProcessor else queuedBackgroundProcessor
        executor.submit {
            val size = getPreviewSize(generateSize, buffer)
            val preview = if (useBitmap == null ||
                useBitmap.width != size.width ||
                useBitmap.height != size.height
            ) {
                Bitmap.createBitmap(size.width, size.height, Bitmap.Config.ARGB_8888)
            } else {
                useBitmap
            }

            cameraSessionBridge.createPreviewImage(
                buffer.timestamp,
                postProcessSettings,
                generateSize.scale,
                preview
            )

            val resultBitmap = preview
            mainHandler.post { listener.onPreviewAvailable(buffer, resultBitmap) }
        }
    }
}
