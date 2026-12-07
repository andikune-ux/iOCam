package dev.andikune.iocams.camera

class PostProcessSettings : Cloneable {
    // Denoising
    @JvmField var spatialDenoiseAggressiveness = 1.0f

    // Post processing
    @JvmField var tonemapVariance = 0.25f
    @JvmField var gamma = 2.2f
    @JvmField var shadows = 1.0f
    @JvmField var whitePoint = 1.0f
    @JvmField var contrast = 0.5f
    @JvmField var blacks = 0.0f
    @JvmField var exposure = 0.0f
    @JvmField var noiseSigma = 0.0f
    @JvmField var sceneLuminance = 0.0f
    @JvmField var saturation = 1.05f
    @JvmField var blues = 10.0f
    @JvmField var greens = 10.0f
    @JvmField var temperature = -1.0f
    @JvmField var tint = -1.0f

    @JvmField var sharpen0 = 2.5f
    @JvmField var sharpen1 = 1.3f
    @JvmField var pop = 1.25f

    @JvmField var jpegQuality = 95
    @JvmField var flipped = false
    @JvmField var dng = false

    @JvmField var gpsLatitude = 0.0
    @JvmField var gpsLongitude = 0.0
    @JvmField var gpsAltitude = 0.0
    @JvmField var gpsTime = ""

    @JvmField var captureMode = "ZSL"

    public override fun clone(): PostProcessSettings =
        super.clone() as PostProcessSettings
}
