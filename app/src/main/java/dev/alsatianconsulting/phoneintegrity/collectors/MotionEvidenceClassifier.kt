package dev.alsatianconsulting.phoneintegrity.collectors

import kotlin.math.abs

data class MotionEvidence(
    val state: String,
    val confidence: Double,
    val reason: String
)

object MotionEvidenceClassifier {
    private const val EARTH_GRAVITY = 9.80665f
    private const val MOVING_LINEAR_ACCELERATION_THRESHOLD = 1.25f
    private const val MOVING_GYRO_THRESHOLD = 0.35f

    fun classify(accelerometerMagnitude: Float?, gyroscopeMagnitude: Float?): MotionEvidence {
        val linearAcceleration = accelerometerMagnitude?.let { abs(it - EARTH_GRAVITY) }
        return when {
            linearAcceleration != null && linearAcceleration >= MOVING_LINEAR_ACCELERATION_THRESHOLD ->
                MotionEvidence("moving", 0.55, "Accelerometer magnitude changed from gravity by ${linearAcceleration.formatOne()} m/s^2")
            gyroscopeMagnitude != null && gyroscopeMagnitude >= MOVING_GYRO_THRESHOLD ->
                MotionEvidence("moving", 0.5, "Gyroscope rotation magnitude was ${gyroscopeMagnitude.formatOne()} rad/s")
            linearAcceleration != null || gyroscopeMagnitude != null ->
                MotionEvidence("stationary", 0.45, "Recent accelerometer/gyroscope samples stayed below movement thresholds")
            else ->
                MotionEvidence("unavailable", 0.0, "No accelerometer or gyroscope sample is available")
        }
    }

    private fun Float.formatOne(): String = "%.1f".format(this)
}
