package org.mewx.nc.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.mewx.nc.engine.SocketProvider
import java.io.Closeable
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.Socket

data class LanConnectionStatus(
    val isLanConnected: Boolean = false,
    val transportLabel: String = "Offline",
    val localIpv4: String? = null,
    val subnetCidr: String? = null,
    val localIpv6: String? = null
)

/**
 * Tracks active Wi-Fi / Ethernet LAN [Network] instances without requiring Location permissions,
 * and implements [SocketProvider] to force BOTH TCP and UDP private LAN traffic over Wi-Fi even
 * when cellular data is active alongside an internet-less local router.
 */
class LocalNetworkBinder(context: Context) : SocketProvider, Closeable {

    private val connectivityManager =
        context.applicationContext.getSystemService(ConnectivityManager::class.java)

    private val _status = MutableStateFlow(LanConnectionStatus())
    val status: StateFlow<LanConnectionStatus> = _status.asStateFlow()

    @Volatile
    private var preferredLanNetwork: Network? = null

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            updateNetwork(network)
        }

        override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
            updateNetwork(network, linkProperties)
        }

        override fun onLost(network: Network) {
            if (preferredLanNetwork == network) {
                preferredLanNetwork = null
                refreshFromActiveNetwork()
            }
        }
    }

    init {
        refreshFromActiveNetwork()
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET)
            .build()
        runCatching { connectivityManager.registerNetworkCallback(request, callback) }
    }

    fun refreshFromActiveNetwork() {
        val active = connectivityManager.activeNetwork
        if (active != null && isLanTransport(connectivityManager.getNetworkCapabilities(active))) {
            updateNetwork(active)
        } else if (preferredLanNetwork == null) {
            _status.value = LanConnectionStatus()
        }
    }

    override fun createSocket(host: String, bindToWifiLan: Boolean): Socket {
        if (bindToWifiLan && PrivateLanSubnet.isPrivateLanHost(host)) {
            val lanNet = preferredLanNetwork
            if (lanNet != null) {
                return runCatching { lanNet.socketFactory.createSocket() }.getOrElse { Socket() }
            }
        }
        return Socket()
    }

    override fun createDatagramSocket(host: String, bindToWifiLan: Boolean): DatagramSocket {
        val ds = DatagramSocket()
        if (bindToWifiLan && PrivateLanSubnet.isPrivateLanHost(host)) {
            val lanNet = preferredLanNetwork
            if (lanNet != null) {
                runCatching { lanNet.bindSocket(ds) }
            }
        }
        return ds
    }

    override fun close() {
        runCatching { connectivityManager.unregisterNetworkCallback(callback) }
    }

    private fun isLanTransport(caps: NetworkCapabilities?): Boolean {
        if (caps == null) return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }

    private fun updateNetwork(network: Network, explicitProps: LinkProperties? = null) {
        val caps = connectivityManager.getNetworkCapabilities(network)
        val props = explicitProps ?: connectivityManager.getLinkProperties(network)
        val label = when {
            caps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true -> "Ethernet"
            caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true -> "Wi-Fi"
            else -> "LAN"
        }
        val addresses = props?.linkAddresses?.map { it.address }.orEmpty()
        val ipv4 = addresses
            .firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
            ?.hostAddress
        val ipv6Candidates = addresses.filterIsInstance<Inet6Address>().filterNot { it.isLoopbackAddress }
        val ipv6 = (ipv6Candidates.firstOrNull { !it.isLinkLocalAddress } ?: ipv6Candidates.firstOrNull())
            ?.hostAddress
            ?.substringBefore('%')

        preferredLanNetwork = network
        _status.value = LanConnectionStatus(
            isLanConnected = true,
            transportLabel = label,
            localIpv4 = ipv4,
            subnetCidr = ipv4?.let { PrivateLanSubnet.formatSlash24Cidr(it) },
            localIpv6 = ipv6
        )
    }
}
