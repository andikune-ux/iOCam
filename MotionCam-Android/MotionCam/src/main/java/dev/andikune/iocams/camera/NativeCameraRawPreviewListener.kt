package dev.andikune.iocams.camera

import android.graphics.Bitmap

interface NativeCameraRawPreviewListener {
    fun onRawPreviewBitmapNeeded(width: Int, height: Int): Bitmap
    fun onRawPreviewUpdated()
}
