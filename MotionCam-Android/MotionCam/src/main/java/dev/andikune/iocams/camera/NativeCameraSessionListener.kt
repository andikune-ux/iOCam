package dev.andikune.iocams.camera

interface NativeCameraSessionListener {
    fun onCameraDisconnected()
    fun onCameraError(error: Int)
    fun onCameraSessionStateChanged(state: Int)
    fun onCameraExposureStatus(iso: Int, exposureTime: Long)
    fun onCameraAutoFocusStateChanged(state: Int)
    fun onCameraAutoExposureStateChanged(state: Int)
    fun onCameraHdrImageCaptureProgress(progress: Int)
    fun onCameraHdrImageCaptureFailed()
    fun onCameraHdrImageCaptureCompleted()
}
