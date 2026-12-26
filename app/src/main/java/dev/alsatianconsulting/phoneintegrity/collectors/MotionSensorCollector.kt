package dev.alsatianconsulting.phoneintegrity.collectors

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import dev.alsatianconsulting.phoneintegrity.data.repository.IntegrityRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.math.sqrt

class MotionSensorCollector(context: Context, repository: IntegrityRepository) : BaseCollector(context, repository), SensorEventListener {
    override val name = "MotionSensorCollector"
    private val sensorManager = context.getSystemService(SensorManager::class.java)
    private var scope: CoroutineScope? = null
    private var accelerometerMagnitude: Float? = null
    private var gyroscopeMagnitude: Float? = null
    private var lastEmissionElapsedRealtime = 0L
    private var lastState: String? = null

    override fun start(scope: CoroutineScope) {
        this.scope = scope
        val accelerometer = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val gyroscope = sensorManager?.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
        if (accelerometer == null && gyroscope == null) {
            scope.log("Movement Actions", "motion_sensor_unavailable", buildJsonObject {
                put("note", "Accelerometer and gyroscope are unavailable on this device")
                put("approximate", true)
                put("routeDerived", false)
            }, evidence = "Unavailable")
            return
        }
        accelerometer?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL)
        }
        gyroscope?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL)
        }
        scope.log("Movement Actions", "motion_sensor_backup_ready", buildJsonObject {
            put("note", "Accelerometer-derived movement is approximate and inferred when used")
            put("accelerometerAvailable", accelerometer != null)
            put("gyroscopeAvailable", gyroscope != null)
            put("approximate", true)
            put("routeDerived", false)
        }, evidence = "Inferred")
    }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_ACCELEROMETER -> accelerometerMagnitude = event.values.magnitude()
            Sensor.TYPE_GYROSCOPE -> gyroscopeMagnitude = event.values.magnitude()
            else -> return
        }
        maybeEmitEvidence()
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    override fun stop() {
        sensorManager?.unregisterListener(this)
        scope = null
        super.stop()
    }

    private fun maybeEmitEvidence() {
        val currentScope = scope ?: return
        val evidence = MotionEvidenceClassifier.classify(accelerometerMagnitude, gyroscopeMagnitude)
        if (evidence.state == "unavailable") return
        val now = SystemClock.elapsedRealtime()
        val stateChanged = evidence.state != lastState
        if (!stateChanged && now - lastEmissionElapsedRealtime < SAMPLE_INTERVAL_MS) return
        lastState = evidence.state
        lastEmissionElapsedRealtime = now
        currentScope.log(
            "Movement Actions",
            "motion_sensor_evidence",
            buildJsonObject {
                put("state", evidence.state)
                put("reason", evidence.reason)
                put("accelerometerMagnitude", accelerometerMagnitude ?: -1f)
                put("gyroscopeMagnitude", gyroscopeMagnitude ?: -1f)
                put("approximate", true)
                put("routeDerived", false)
                put("note", "Accelerometer/gyroscope backup evidence only; no route or distance is derived from sensors")
            },
            evidence = "Inferred",
            confidence = evidence.confidence
        )
    }

    private fun FloatArray.magnitude(): Float =
        sqrt(fold(0f) { sum, value -> sum + value * value })

    companion object {
        private const val SAMPLE_INTERVAL_MS = 30_000L
    }
}
