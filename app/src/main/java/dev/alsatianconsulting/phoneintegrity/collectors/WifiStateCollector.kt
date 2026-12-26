package dev.alsatianconsulting.phoneintegrity.collectors

import android.content.Context
import android.net.wifi.WifiManager
import dev.alsatianconsulting.phoneintegrity.data.repository.IntegrityRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class WifiStateCollector(context: Context, repository: IntegrityRepository) : BaseCollector(context, repository) {
    override val name = "WifiStateCollector"
    private var running = true
    private var lastBssid: String? = null

    override fun start(scope: CoroutineScope) {
        scope.launchCollector {
            val wifi = context.applicationContext.getSystemService(WifiManager::class.java)
            while (running) {
                val info = wifi.connectionInfo
                val bssid = info?.bssid
                if (!bssid.isNullOrBlank() && bssid != "02:00:00:00:00:00" && bssid != lastBssid) {
                    repository.activeSession()?.let {
                        repository.appendEvent(it, "Network Actions", "wifi_joined", name, buildJsonObject {
                            put("ssid", info.ssid ?: "")
                            put("bssid", bssid)
                            put("rssi", info.rssi)
                            put("linkSpeed", info.linkSpeed)
                        })
                    }
                    lastBssid = bssid
                }
                delay(20_000L)
            }
        }
    }

    override fun stop() {
        running = false
        super.stop()
    }
}
