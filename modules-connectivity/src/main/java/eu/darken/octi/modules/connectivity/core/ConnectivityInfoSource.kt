package eu.darken.octi.modules.connectivity.core

import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Network
import android.os.Build
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import eu.darken.octi.common.debug.logging.Logging.Priority.WARN
import eu.darken.octi.common.debug.logging.asLog
import eu.darken.octi.common.debug.logging.log
import eu.darken.octi.common.debug.logging.logTag
import eu.darken.octi.common.network.NetworkStateProvider
import eu.darken.octi.module.core.ModuleInfoSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.net.Inet4Address
import java.net.Inet6Address
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ConnectivityInfoSource @Inject constructor(
    private val networkStateProvider: NetworkStateProvider,
    private val publicIpProvider: PublicIpProvider,
    private val connectivityManager: ConnectivityManager,
) : ModuleInfoSource<ConnectivityInfo> {

    // The general network request can exclude virtual networks.
    private val vpnState = callbackFlow<Boolean?> {
        fun refresh() {
            try {
                val network = connectivityManager.activeNetwork
                trySend(if (network == null) false else connectivityManager.getNetworkCapabilities(network)
                    ?.hasTransport(NetworkCapabilities.TRANSPORT_VPN))
            } catch (_: SecurityException) {
                trySend(null)
            }
        }

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = refresh()
            override fun onLost(network: Network) = refresh()
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) = refresh()
        }
        val registered = try {
            if (Build.VERSION.SDK_INT >= 24) {
                connectivityManager.registerDefaultNetworkCallback(callback)
            } else {
                val request = android.net.NetworkRequest.Builder()
                    .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN).build()
                connectivityManager.registerNetworkCallback(request, callback)
            }
            true
        } catch (e: RuntimeException) {
            log(TAG, WARN) { "VPN callback unavailable: ${e.asLog()}" }
            false
        }
        refresh()
        awaitClose {
            if (registered) runCatching { connectivityManager.unregisterNetworkCallback(callback) }
        }
    }.distinctUntilChanged()

    override val info: Flow<ConnectivityInfo> = combine(
        networkStateProvider.networkState,
        publicIpProvider.publicIp,
        vpnState,
    ) { _, publicIp, vpn ->
        val connectionType = determineConnectionType()
        val linkProperties = try {
            connectivityManager.activeNetwork?.let { connectivityManager.getLinkProperties(it) }
        } catch (e: Exception) {
            log(TAG, WARN) { "Failed to get link properties: ${e.asLog()}" }
            null
        }

        val localIpv4 = linkProperties?.linkAddresses
            ?.firstOrNull { it.address is Inet4Address }
            ?.address?.hostAddress

        val localIpv6 = linkProperties?.linkAddresses
            ?.firstOrNull { it.address is Inet6Address && !it.address.isLinkLocalAddress }
            ?.address?.hostAddress

        val gateway = linkProperties?.routes
            ?.firstOrNull { it.isDefaultRoute && it.gateway != null }
            ?.gateway?.hostAddress

        val dnsServers = linkProperties?.dnsServers
            ?.mapNotNull { it.hostAddress }

        ConnectivityInfo(
            connectionType = connectionType,
            publicIp = publicIp,
            localAddressIpv4 = localIpv4,
            localAddressIpv6 = localIpv6,
            gatewayIp = gateway,
            dnsServers = dnsServers,
            vpnActive = vpn,
        )
    }

    private fun determineConnectionType(): ConnectivityInfo.ConnectionType {
        val network = connectivityManager.activeNetwork ?: return ConnectivityInfo.ConnectionType.NONE
        val capabilities = try {
            connectivityManager.getNetworkCapabilities(network)
        } catch (e: Exception) {
            log(TAG, WARN) { "Failed to get capabilities: ${e.asLog()}" }
            null
        } ?: return ConnectivityInfo.ConnectionType.NONE

        return when {
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> ConnectivityInfo.ConnectionType.WIFI
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> ConnectivityInfo.ConnectionType.CELLULAR
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> ConnectivityInfo.ConnectionType.ETHERNET
            else -> ConnectivityInfo.ConnectionType.NONE
        }
    }

    companion object {
        private val TAG = logTag("Module", "Connectivity", "InfoSource")
    }
}
