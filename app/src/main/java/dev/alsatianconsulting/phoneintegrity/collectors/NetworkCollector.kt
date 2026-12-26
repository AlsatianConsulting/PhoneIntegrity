package dev.alsatianconsulting.phoneintegrity.collectors

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import dev.alsatianconsulting.phoneintegrity.data.repository.IntegrityRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class NetworkCollector(context: Context, repository: IntegrityRepository) : BaseCollector(context, repository) {
    override val name = "NetworkCollector"
    private var callback: ConnectivityManager.NetworkCallback? = null

    override fun start(scope: CoroutineScope) {
        runCatching {
            val cm = context.getSystemService(ConnectivityManager::class.java)
            callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) = emit(scope, "network_available", network)
                override fun onLost(network: Network) = emit(scope, "network_lost", network)
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    emit(scope, "network_capabilities", network, caps, cm.getLinkProperties(network))
                }
            }
            cm.registerNetworkCallback(NetworkRequest.Builder().build(), callback!!)
        }.onFailure { error ->
            scope.launchCollector { logCollectorFailure(error, "collector_registration_failed") }
        }
    }

    override fun stop() {
        callback?.let { context.getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(it) }
        callback = null
        super.stop()
    }

    private fun emit(
        scope: CoroutineScope,
        type: String,
        network: Network,
        caps: NetworkCapabilities? = null,
        linkProperties: LinkProperties? = null
    ) {
        scope.launchCollector {
            repository.activeSession()?.let {
                repository.appendEvent(it, "Network Actions", type, name, buildJsonObject {
                    put("network", network.toString())
                    put("wifi", caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true)
                    put("cellular", caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true)
                    put("ethernet", caps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true)
                    put("vpn", caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true)
                    put("metered", caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) == false)
                    put("validated", caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true)
                    put("internet", caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true)
                    put("interfaceName", linkProperties?.interfaceName ?: "")
                    put("dnsServers", linkProperties?.dnsServers?.joinToString(",") { address -> address.hostAddress.orEmpty() } ?: "")
                })
            }
        }
    }
}
