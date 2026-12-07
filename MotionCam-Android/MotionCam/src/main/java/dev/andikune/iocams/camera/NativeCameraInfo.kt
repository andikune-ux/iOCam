package dev.andikune.iocams.camera

class NativeCameraInfo(
    @JvmField val cameraId: String,
    @JvmField val isFrontFacing: Boolean,
    @JvmField val exposureCompRangeMin: Int,
    @JvmField val exposureCompRangeMax: Int
)
