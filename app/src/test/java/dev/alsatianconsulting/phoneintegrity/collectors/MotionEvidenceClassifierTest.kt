package dev.alsatianconsulting.phoneintegrity.collectors

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MotionEvidenceClassifierTest {
    @Test
    fun classifiesAccelerometerMovementAsInferredMoving() {
        val evidence = MotionEvidenceClassifier.classify(
            accelerometerMagnitude = 12.0f,
            gyroscopeMagnitude = 0.0f
        )

        assertEquals("moving", evidence.state)
        assertEquals(0.55, evidence.confidence, 0.001)
        assertTrue(evidence.reason.contains("Accelerometer"))
    }

    @Test
    fun classifiesGyroscopeMovementAsInferredMoving() {
        val evidence = MotionEvidenceClassifier.classify(
            accelerometerMagnitude = 9.8f,
            gyroscopeMagnitude = 0.6f
        )

        assertEquals("moving", evidence.state)
        assertEquals(0.5, evidence.confidence, 0.001)
        assertTrue(evidence.reason.contains("Gyroscope"))
    }

    @Test
    fun classifiesQuietSamplesAsStationary() {
        val evidence = MotionEvidenceClassifier.classify(
            accelerometerMagnitude = 9.8f,
            gyroscopeMagnitude = 0.02f
        )

        assertEquals("stationary", evidence.state)
        assertEquals(0.45, evidence.confidence, 0.001)
    }

    @Test
    fun classifiesMissingSamplesAsUnavailable() {
        val evidence = MotionEvidenceClassifier.classify(
            accelerometerMagnitude = null,
            gyroscopeMagnitude = null
        )

        assertEquals("unavailable", evidence.state)
        assertEquals(0.0, evidence.confidence, 0.001)
    }
}
