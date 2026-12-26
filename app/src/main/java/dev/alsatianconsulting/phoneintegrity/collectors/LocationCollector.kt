package dev.alsatianconsulting.phoneintegrity.collectors

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import dev.alsatianconsulting.phoneintegrity.data.model.GpsFix
import dev.alsatianconsulting.phoneintegrity.data.repository.IntegrityRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class LocationCollector(context: Context, repository: IntegrityRepository) : BaseCollector(context, repository) {
    override val name = "LocationCollector"
    private val client = LocationServices.getFusedLocationProviderClient(context)
    private var callback: LocationCallback? = null

    override fun start(scope: CoroutineScope) {
        val fineGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val backgroundGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED
        when (LocationPermissionAvailability.classify(fineGranted, backgroundGranted)) {
            LocationPermissionAvailability.State.MISSING_FINE -> {
                scope.log("Movement Actions", "location_permission_missing", buildJsonObject {
                    put("permission", "ACCESS_FINE_LOCATION")
                    put("fineLocation", false)
                    put("backgroundLocation", backgroundGranted)
                    put("collectionLimited", true)
                    put("note", "GPS route collection is unavailable without foreground/fine location permission")
                }, "Unavailable")
                return
            }
            LocationPermissionAvailability.State.MISSING_BACKGROUND -> {
                scope.log("Movement Actions", "background_location_permission_missing", buildJsonObject {
                    put("permission", "ACCESS_BACKGROUND_LOCATION")
                    put("fineLocation", true)
                    put("backgroundLocation", false)
                    put("collectionLimited", true)
                    put("note", "Foreground-service GPS fixes may still be available while Android allows, but background location is not granted")
                }, "Unavailable")
            }
            LocationPermissionAvailability.State.AVAILABLE -> Unit
        }
        callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                scope.launchCollector {
                    val session = repository.activeSession() ?: return@launchCollector
                    result.locations.forEach { location ->
                        val fix = GpsFix(
                            timestampUtc = dev.alsatianconsulting.phoneintegrity.util.Time.utcNow(),
                            latitude = location.latitude,
                            longitude = location.longitude,
                            accuracyMeters = location.accuracy,
                            provider = location.provider
                        )
                        repository.insertGpsFix(session.id, fix)
                        repository.appendEvent(session, "Movement Actions", "gps_fix", name, buildJsonObject {
                            put("latitude", location.latitude)
                            put("longitude", location.longitude)
                            put("accuracyMeters", location.accuracy)
                            put("provider", location.provider ?: "")
                        })
                    }
                }
            }
        }
        val request = LocationRequest.Builder(Priority.PRIORITY_BALANCED_POWER_ACCURACY, 30_000L)
            .setMinUpdateIntervalMillis(10_000L)
            .build()
        runCatching { client.requestLocationUpdates(request, callback!!, android.os.Looper.getMainLooper()) }
            .onFailure { error ->
                scope.launchCollector { logCollectorFailure(error, "collector_registration_failed") }
            }
    }

    override fun stop() {
        callback?.let { client.removeLocationUpdates(it) }
        callback = null
        super.stop()
    }
}

object LocationPermissionAvailability {
    enum class State {
        MISSING_FINE,
        MISSING_BACKGROUND,
        AVAILABLE
    }

    fun classify(fineLocation: Boolean, backgroundLocation: Boolean): State =
        when {
            !fineLocation -> State.MISSING_FINE
            !backgroundLocation -> State.MISSING_BACKGROUND
            else -> State.AVAILABLE
        }
}
