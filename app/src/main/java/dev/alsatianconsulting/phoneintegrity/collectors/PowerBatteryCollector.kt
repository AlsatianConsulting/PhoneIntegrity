package dev.alsatianconsulting.phoneintegrity.collectors

import android.content.Context
import android.content.Intent
import android.os.BatteryManager
import dev.alsatianconsulting.phoneintegrity.data.repository.IntegrityRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class PowerBatteryCollector(context: Context, repository: IntegrityRepository) : BaseCollector(context, repository) {
    override val name = "PowerBatteryCollector"
    override fun start(scope: CoroutineScope) {
        register(scope, listOf(Intent.ACTION_POWER_CONNECTED, Intent.ACTION_POWER_DISCONNECTED, Intent.ACTION_BATTERY_CHANGED)) { intent ->
            repository.activeSession()?.let {
                repository.appendEvent(it, "Phone Actions", "power_battery_event", name, buildJsonObject {
                    put("action", intent.action ?: "")
                    put("level", intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1))
                    put("status", intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1))
                    put("plugged", intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0))
                })
            }
        }
    }
}
