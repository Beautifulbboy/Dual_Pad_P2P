package com.example.p2p.wired.ethernet

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import com.example.p2p.model.LogCategory
import com.example.p2p.wired.EthernetAddressInfo
import com.example.p2p.wired.EthernetLinkSnapshot
import java.net.Inet4Address
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Monitors Android TRANSPORT_ETHERNET networks (including offline USB-C / OTG Ethernet
 * links with NO internet or validation capability). Never binds the entire process.
 */
class EthernetNetworkMonitor(
  context: Context,
  private val onLog: (LogCategory, String) -> Unit
) {
  private val connectivityManager =
    context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

  private val trackedNetworks = ConcurrentHashMap<Long, TrackedNetworkEntry>()
  private var registeredCallback: ConnectivityManager.NetworkCallback? = null

  private val _linkSnapshot = MutableStateFlow(EthernetLinkSnapshot())
  val linkSnapshot: StateFlow<EthernetLinkSnapshot> = _linkSnapshot.asStateFlow()

  @Volatile var activeNetwork: Network? = null
    private set

  private data class TrackedNetworkEntry(
    val network: Network,
    val linkProperties: LinkProperties? = null,
    val capabilities: NetworkCapabilities? = null
  )

  fun start() {
    val cm = connectivityManager
    if (cm == null) {
      onLog(LogCategory.ERR, "ConnectivityManager unavailable")
      return
    }
    if (registeredCallback != null) {
      publishBestSnapshot()
      return
    }

    val request =
      NetworkRequest.Builder()
        .addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET)
        .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        .removeCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        .build()

    val callback =
      object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
          val lp = runCatching { cm.getLinkProperties(network) }.getOrNull()
          val caps = runCatching { cm.getNetworkCapabilities(network) }.getOrNull()
          trackedNetworks[network.networkHandle] = TrackedNetworkEntry(network, lp, caps)
          onLog(
            LogCategory.SOCK,
            "Ethernet network available: handle=${network.networkHandle}, iface=${lp?.interfaceName ?: "pending"}"
          )
          publishBestSnapshot()
        }

        override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
          val prev = trackedNetworks[network.networkHandle]
          trackedNetworks[network.networkHandle] =
            TrackedNetworkEntry(
              network = network,
              linkProperties = linkProperties,
              capabilities = prev?.capabilities ?: runCatching { cm.getNetworkCapabilities(network) }.getOrNull()
            )
          val ipv4s =
            linkProperties.linkAddresses
              .filter { it.address is Inet4Address && !it.address.isLoopbackAddress }
              .joinToString { "${it.address.hostAddress}/${it.prefixLength}" }
          onLog(
            LogCategory.SOCK,
            "Ethernet LinkProperties changed: iface=${linkProperties.interfaceName}, ipv4=[$ipv4s]"
          )
          publishBestSnapshot()
        }

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
          val prev = trackedNetworks[network.networkHandle]
          trackedNetworks[network.networkHandle] =
            TrackedNetworkEntry(
              network = network,
              linkProperties = prev?.linkProperties ?: runCatching { cm.getLinkProperties(network) }.getOrNull(),
              capabilities = networkCapabilities
            )
          publishBestSnapshot()
        }

        override fun onLost(network: Network) {
          val removed = trackedNetworks.remove(network.networkHandle)
          onLog(
            LogCategory.SOCK,
            "Ethernet network lost: handle=${network.networkHandle}, iface=${removed?.linkProperties?.interfaceName ?: "-"}"
          )
          publishBestSnapshot()
        }
      }

    try {
      cm.registerNetworkCallback(request, callback)
      registeredCallback = callback
      onLog(LogCategory.SOCK, "Registered ConnectivityManager TRANSPORT_ETHERNET NetworkCallback")
    } catch (e: SecurityException) {
      onLog(LogCategory.ERR, "Missing network state permission for Ethernet monitor: ${e.message}")
    } catch (e: Exception) {
      onLog(LogCategory.ERR, "Failed to register Ethernet NetworkCallback: ${e.message}")
    }
  }

  fun refreshSnapshot() {
    val cm = connectivityManager ?: return
    trackedNetworks.entries.forEach { (handle, entry) ->
      val lp = runCatching { cm.getLinkProperties(entry.network) }.getOrNull()
      val caps = runCatching { cm.getNetworkCapabilities(entry.network) }.getOrNull()
      if (lp != null || caps != null) {
        trackedNetworks[handle] = entry.copy(linkProperties = lp ?: entry.linkProperties, capabilities = caps ?: entry.capabilities)
      }
    }
    publishBestSnapshot()
  }

  fun stop() {
    val cm = connectivityManager
    val cb = registeredCallback
    registeredCallback = null
    if (cm != null && cb != null) {
      runCatching { cm.unregisterNetworkCallback(cb) }
      onLog(LogCategory.SOCK, "Unregistered Ethernet NetworkCallback")
    }
    trackedNetworks.clear()
    activeNetwork = null
    _linkSnapshot.value = EthernetLinkSnapshot()
  }

  private fun publishBestSnapshot() {
    val entries = trackedNetworks.values.toList()
    if (entries.isEmpty()) {
      activeNetwork = null
      _linkSnapshot.value = EthernetLinkSnapshot(available = false)
      return
    }

    val best =
      entries.maxByOrNull { entry ->
        val hasIpv4 =
          entry.linkProperties?.linkAddresses?.any {
            it.address is Inet4Address && !it.address.isLoopbackAddress
          } == true
        if (hasIpv4) 2 else 1
      } ?: entries.first()

    activeNetwork = best.network
    val lp = best.linkProperties
    val ipv4List =
      lp?.linkAddresses
        ?.mapNotNull { la ->
          val addr = la.address
          if (addr is Inet4Address && !addr.isLoopbackAddress) {
            val host = addr.hostAddress
            if (!host.isNullOrBlank()) EthernetAddressInfo(host, la.prefixLength) else null
          } else {
            null
          }
        }
        ?: emptyList()

    val routes =
      lp?.routes
        ?.mapNotNull { route ->
          val dst = route.destination?.toString()
          val gw = route.gateway?.hostAddress
          if (dst != null) if (gw != null) "$dst via $gw" else dst else null
        }
        ?.take(3)
        ?.joinToString("; ")
        ?.ifBlank { null }

    val hasInternet =
      best.capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true

    _linkSnapshot.value =
      EthernetLinkSnapshot(
        available = true,
        interfaceName = lp?.interfaceName,
        ipv4Addresses = ipv4List,
        routesSummary = routes,
        hasInternetCapability = hasInternet,
        networkHandle = best.network.networkHandle
      )
  }
}
