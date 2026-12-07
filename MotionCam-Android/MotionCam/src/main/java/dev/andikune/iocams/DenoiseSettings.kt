package dev.andikune.iocams

import kotlin.math.ln
import kotlin.math.max

class DenoiseSettings(
    @Suppress("UNUSED_PARAMETER") noiseProfile: Float,
    ev: Float,
    shadows: Float
) {
    @JvmField var spatialWeight: Float = 0.0f
    @JvmField var numMergeImages: Int = 0

    fun log2(value: Double): Double = ln(value) / ln(2.0)

    private fun estimateFromExposure(ev: Float, shadows: Float) {
        var mergeImages: Int
        var spatialDenoiseWeight: Float

        when {
            ev > 11.99f -> { spatialDenoiseWeight = 0.0f; mergeImages = 2 }
            ev > 9.99f -> { spatialDenoiseWeight = 0.0f; mergeImages = 4 }
            ev > 7.99f -> { spatialDenoiseWeight = 0.5f; mergeImages = 4 }
            ev > 5.99f -> { spatialDenoiseWeight = 1.0f; mergeImages = 4 }
            ev > 3.99f -> { spatialDenoiseWeight = 1.0f; mergeImages = 6 }
            ev > 0.0f -> { spatialDenoiseWeight = 1.0f; mergeImages = 9 }
            else -> { spatialDenoiseWeight = 1.0f; mergeImages = 12 }
        }

        if (shadows > 3.99f) {
            mergeImages += 2
            spatialDenoiseWeight = max(0.5f, spatialDenoiseWeight)
        }
        if (shadows > 7.99f) {
            mergeImages += 2
            spatialDenoiseWeight = max(1.0f, spatialDenoiseWeight)
        }
        numMergeImages = mergeImages
        spatialWeight = spatialDenoiseWeight
    }

    init { estimateFromExposure(ev, shadows) }

    override fun toString(): String =
        "DenoiseSettings{spatialWeight=$spatialWeight, numMergeImages=$numMergeImages}"
}
