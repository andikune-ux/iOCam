package dev.andikune.iocams.camera

class NativeCameraMetadata(
    @JvmField val sensorOrientation: Int,
    @JvmField val isoMin: Int,
    @JvmField val isoMax: Int,
    @JvmField val exposureTimeMin: Long,
    @JvmField val exposureTimeMax: Long,
    @JvmField val maxAfRegions: Int,
    @JvmField val maxAeRegions: Int,
    @JvmField val cameraApertures: FloatArray
)
