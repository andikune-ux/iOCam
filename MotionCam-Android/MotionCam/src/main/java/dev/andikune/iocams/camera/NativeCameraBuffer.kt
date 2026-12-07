package dev.andikune.iocams.camera

class NativeCameraBuffer(
    @JvmField val timestamp: Long,
    @JvmField val iso: Int,
    @JvmField val exposureTime: Long,
    screenOrientation: Int,
    @JvmField val width: Int,
    @JvmField val height: Int
) : Comparable<NativeCameraBuffer> {

    @JvmField
    val screenOrientation: ScreenOrientation = ScreenOrientation.fromInt(screenOrientation)

    enum class ScreenOrientation(@JvmField val value: Int, @JvmField val angle: Int) {
        PORTRAIT(0, 0),
        REVERSE_PORTRAIT(1, 180),
        LANDSCAPE(2, 90),
        REVERSE_LANDSCAPE(3, -90);

        companion object {
            @JvmStatic
            fun FromInt(screenOrientation: Int): ScreenOrientation =
                values().firstOrNull { it.value == screenOrientation } ?: LANDSCAPE

            @JvmStatic
            fun FromAngle(angle: Int): ScreenOrientation =
                values().firstOrNull { it.angle == angle } ?: LANDSCAPE

            fun fromInt(screenOrientation: Int): ScreenOrientation = FromInt(screenOrientation)
        }
    }

    override fun compareTo(other: NativeCameraBuffer): Int =
        timestamp.compareTo(other.timestamp)
}
