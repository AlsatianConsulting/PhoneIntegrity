package dev.alsatianconsulting.phoneintegrity.collectors

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.NetworkCapabilities
import dev.alsatianconsulting.phoneintegrity.data.repository.IntegrityRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class VpnStateCollector(context: Context, repository: IntegrityRepository) : BaseCollector(context, repository) {
    override val name = "VpnStateCollector"
    private var running = true
    private var last = false

    override fun start(scope: CoroutineScope) {
        scope.launchCollector {
            val cm = context.getSystemService(ConnectivityManager::class.java)
            while (running) {
                val vpnNetworks = cm.allNetworks.filter { network ->
                    cm.getNetworkCapabilities(network)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
                }
                val active = vpnNetworks.isNotEmpty()
                if (active != last || active) {
                    repository.activeSession()?.let {
                        repository.appendEvent(it, "Network Actions", if (active) "vpn_active" else "vpn_inactive", name, buildJsonObject {
                            put("vpnActive", active)
                            put("networks", vpnNetworks.joinToString(",") { network -> network.toString() })
                            put("interfaces", vpnNetworks.mapNotNull { network -> cm.getLinkProperties(network)?.interfaceName }.joinToString(","))
                            put("localAddresses", vpnNetworks.flatMap { network -> cm.getLinkProperties(network).localAddresses() }.joinToString(","))
                            put("dnsServers", vpnNetworks.flatMap { network -> cm.getLinkProperties(network).dnsServers() }.joinToString(","))
                        })
                    }
                    last = active
                }
                delay(15_000L)
            }
        }
    }

    override fun stop() {
        running = false
        super.stop()
    }

    private fun LinkProperties?.localAddresses(): List<String> =
        this?.linkAddresses?.mapNotNull { it.address.hostAddress }.orEmpty()

    private fun LinkProperties?.dnsServers(): List<String> =
        this?.dnsServers?.mapNotNull { it.hostAddress }.orEmpty()
}
