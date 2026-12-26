package dev.alsatianconsulting.phoneintegrity.collectors

import android.content.Context
import android.content.pm.ApplicationInfo
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.TrafficStats
import android.os.Build
import dev.alsatianconsulting.phoneintegrity.data.repository.IntegrityRepository
import dev.alsatianconsulting.phoneintegrity.collectors.TrafficStatsValueSanitizer.putTrafficBytes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class TrafficStatsCollector(context: Context, repository: IntegrityRepository) : BaseCollector(context, repository) {
    override val name = "TrafficStatsCollector"
    private var running = true

    override fun start(scope: CoroutineScope) {
        scope.launchCollector {
            while (running) {
                repository.activeSession()?.let {
                    repository.appendEvent(it, "Network Actions", "traffic_totals", name, buildJsonObject {
                        putTrafficBytes("mobileRxBytes", TrafficStats.getMobileRxBytes())
                        putTrafficBytes("mobileTxBytes", TrafficStats.getMobileTxBytes())
                        putTrafficBytes("totalRxBytes", TrafficStats.getTotalRxBytes())
                        putTrafficBytes("totalTxBytes", TrafficStats.getTotalTxBytes())
                    })
                    val interfaceRows = interfaceTrafficRows()
                    repository.appendEvent(it, "Network Actions", "interface_traffic_sample", name, buildJsonObject {
                        put("interfaces", JsonArray(interfaceRows))
                        put("interfaceCount", interfaceRows.size)
                        put("note", "Interface counters are cumulative TrafficStats values for active networks where Android exposes interface names.")
                    })
                    val uidRows = uidTrafficRows()
                    repository.appendEvent(it, "Network Actions", "uid_traffic_sample", name, buildJsonObject {
                        put("apps", JsonArray(uidRows))
                        put("appCount", uidRows.size)
                        put("note", "Per-app counters are cumulative UID TrafficStats values where Android exposes them.")
                    })
                }
                delay(60_000L)
            }
        }
    }

    override fun stop() {
        running = false
        super.stop()
    }

    private fun uidTrafficRows(): List<kotlinx.serialization.json.JsonObject> {
        val apps = if (Build.VERSION.SDK_INT >= 33) {
            context.packageManager.getInstalledApplications(android.content.pm.PackageManager.ApplicationInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getInstalledApplications(0)
        }
        return apps
            .asSequence()
            .mapNotNull { app -> app.uidTrafficRow() }
            .sortedByDescending { row ->
                val rx = row["rxBytes"]?.toString()?.toLongOrNull() ?: 0L
                val tx = row["txBytes"]?.toString()?.toLongOrNull() ?: 0L
                rx + tx
            }
            .toList()
    }

    private fun interfaceTrafficRows(): List<kotlinx.serialization.json.JsonObject> {
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        return connectivity.allNetworks
            .mapNotNull { network ->
                val caps = connectivity.getNetworkCapabilities(network)
                val iface = connectivity.getLinkProperties(network)?.interfaceName ?: return@mapNotNull null
                val rx = TrafficStats.getRxBytes(iface)
                val tx = TrafficStats.getTxBytes(iface)
                if (rx == TrafficStats.UNSUPPORTED.toLong() && tx == TrafficStats.UNSUPPORTED.toLong()) return@mapNotNull null
                buildJsonObject {
                    put("network", network.toString())
                    put("interfaceName", iface)
                    put("transport", caps.transportLabel())
                    putTrafficBytes("rxBytes", rx)
                    putTrafficBytes("txBytes", tx)
                }
            }
            .distinctBy { it["interfaceName"].toString() }
            .sortedBy { it["interfaceName"].toString() }
    }

    private fun ApplicationInfo.uidTrafficRow(): kotlinx.serialization.json.JsonObject? {
        val rx = TrafficStats.getUidRxBytes(uid)
        val tx = TrafficStats.getUidTxBytes(uid)
        if (rx == TrafficStats.UNSUPPORTED.toLong() && tx == TrafficStats.UNSUPPORTED.toLong()) return null
        return buildJsonObject {
            put("packageName", packageName)
            put("uid", uid)
            putTrafficBytes("rxBytes", rx)
            putTrafficBytes("txBytes", tx)
        }
    }

    private fun NetworkCapabilities?.transportLabel(): String = when {
        this == null -> "unknown"
        hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "wifi"
        hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "cellular"
        hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "vpn"
        hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "ethernet"
        else -> "other"
    }
}
