package dev.alsatianconsulting.phoneintegrity.session

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import dev.alsatianconsulting.phoneintegrity.data.repository.IntegrityRepository
import dev.alsatianconsulting.phoneintegrity.util.Permissions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class HeartbeatManager(
    private val context: Context,
    private val repository: IntegrityRepository
) {
    fun start(scope: CoroutineScope): Job = scope.launch {
        while (true) {
            repository.activeSession()?.let { session ->
                val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                val permissions = Permissions.snapshot(context)
                val activeCollectors = CollectorInventory.activeCollectorNames(permissions)
                repository.appendEvent(
                    session = session,
                    category = "Tamper / Integrity",
                    eventType = "heartbeat",
                    sourceCollector = "HeartbeatManager",
                    payload = buildJsonObject {
                        put("elapsedRealtime", android.os.SystemClock.elapsedRealtime())
                        put("batteryStatus", battery?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1)
                        put("batteryLevel", battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1)
                        put("usageAccess", permissions.usageAccess)
                        put("notificationAccess", permissions.notificationAccess)
                        put("postNotifications", permissions.postNotifications)
                        put("fineLocation", permissions.fineLocation)
                        put("backgroundLocation", permissions.backgroundLocation)
                        put("bluetoothConnect", permissions.bluetoothConnect)
                        put("readPhoneState", permissions.readPhoneState)
                        put("microphone", permissions.microphone)
                        put("batteryOptimizationIgnored", permissions.batteryOptimizationIgnored)
                        put("appStandbyBucket", permissions.appStandbyBucket)
                        put("backgroundRestricted", permissions.backgroundRestricted)
                        put("activeCollectors", activeCollectors.joinToString(","))
                        put("activeCollectorNames", JsonArray(activeCollectors.map(::JsonPrimitive)))
                        put("activeCollectorCount", activeCollectors.size)
                    }
                )
            }
            delay(60_000L)
        }
    }
}
