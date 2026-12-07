package dev.andikune.iocams

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import dev.andikune.iocams.camera.NativeCameraBuffer
import org.apache.commons.math3.stat.descriptive.DescriptiveStatistics
import kotlin.math.abs
import kotlin.math.round

class SensorEventManager(
    context: Context,
    private val listener: SensorEventHandler
) : SensorEventListener {

    companion object {
        private const val WINDOW_SIZE = 16
    }

    private val sensorManager =
        context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager

    private val accelerometerReading = FloatArray(3)
    private val magnetometerReading = FloatArray(3)
    private val rotationMatrix = FloatArray(9)
    private val orientationAngles = FloatArray(3)

    private val orientationPitch = DescriptiveStatistics(WINDOW_SIZE)
    private val orientationRoll = DescriptiveStatistics(WINDOW_SIZE)

    var orientation: NativeCameraBuffer.ScreenOrientation? = null
        private set

    interface SensorEventHandler {
        fun onOrientationChanged(orientation: NativeCameraBuffer.ScreenOrientation)
    }

    fun enable() {
        sensorManager?.let { manager ->
            manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { accelerometer ->
                manager.registerListener(
                    this,
                    accelerometer,
                    SensorManager.SENSOR_DELAY_UI,
                    SensorManager.SENSOR_DELAY_UI
                )
            }

            manager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)?.let { magneticField ->
                manager.registerListener(
                    this,
                    magneticField,
                    SensorManager.SENSOR_DELAY_UI,
                    SensorManager.SENSOR_DELAY_UI
                )
            }
        }
    }

    fun disable() {
        sensorManager?.unregisterListener(this)
    }

    private fun detectOrientation() {
        SensorManager.getRotationMatrix(
            rotationMatrix,
            null,
            accelerometerReading,
            magnetometerReading
        )
        SensorManager.getOrientation(rotationMatrix, orientationAngles)

        var pitch = round(Math.toDegrees(orientationAngles[1].toDouble())).toInt()
        var roll = round(Math.toDegrees(orientationAngles[2].toDouble())).toInt()

        orientationRoll.addValue(roll.toDouble())
        orientationPitch.addValue(pitch.toDouble())

        if (orientationRoll.n < WINDOW_SIZE || orientationPitch.n < WINDOW_SIZE) return

        roll = round(orientationRoll.mean).toInt()
        pitch = round(orientationPitch.mean).toInt()

        val currentOrientation = orientation
        if (
            (currentOrientation == NativeCameraBuffer.ScreenOrientation.PORTRAIT ||
                currentOrientation == NativeCameraBuffer.ScreenOrientation.REVERSE_PORTRAIT) &&
            roll > -30 && roll < 30
        ) {
            if (pitch > 0) {
                setOrientation(NativeCameraBuffer.ScreenOrientation.REVERSE_PORTRAIT)
            } else {
                setOrientation(NativeCameraBuffer.ScreenOrientation.PORTRAIT)
            }
        } else {
            if (abs(pitch) >= 30) {
                if (pitch > 0) {
                    setOrientation(NativeCameraBuffer.ScreenOrientation.REVERSE_PORTRAIT)
                } else {
                    setOrientation(NativeCameraBuffer.ScreenOrientation.PORTRAIT)
                }
            } else {
                if (roll > 0) {
                    setOrientation(NativeCameraBuffer.ScreenOrientation.REVERSE_LANDSCAPE)
                } else {
                    setOrientation(NativeCameraBuffer.ScreenOrientation.LANDSCAPE)
                }
            }
        }
    }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_ACCELEROMETER ->
                System.arraycopy(event.values, 0, accelerometerReading, 0, accelerometerReading.size)
            Sensor.TYPE_MAGNETIC_FIELD ->
                System.arraycopy(event.values, 0, magnetometerReading, 0, magnetometerReading.size)
        }
        detectOrientation()
    }

    private fun setOrientation(screenOrientation: NativeCameraBuffer.ScreenOrientation) {
        if (orientation == screenOrientation) return
        orientation = screenOrientation
        listener.onOrientationChanged(screenOrientation)
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
}
