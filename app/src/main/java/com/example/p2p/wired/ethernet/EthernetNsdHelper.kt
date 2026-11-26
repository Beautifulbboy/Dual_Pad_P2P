package com.example.p2p.wired.ethernet

import android.content.Context
import android.net.Network
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import com.example.p2p.model.LogCategory
import com.example.p2p.protocol.ProtocolConstants
import com.example.p2p.wired.EthernetPeer
import java.net.Inet4Address
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Wraps NsdManager (_dualpadwired._tcp) for optional automatic peer discovery on
 * the wired Ethernet network. Always keeps manual IP entry independent so NSD
 * issues never block baseline TCP testing.
 */
class EthernetNsdHelper(
  context: Context,
  private val onPeersChanged: (List<EthernetPeer>) -> Unit,
  private val onStatusChanged: (String) -> Unit,
  private val onLog: (LogCategory, String) -> Unit
) {
  private val nsdManager = context.applicationContext.getSystemService(Context.NSD_SERVICE) as? NsdManager
  private val executor = Executors.newSingleThreadExecutor()
  private val peersByKey = ConcurrentHashMap<String, EthernetPeer>()
  private val pendingResolveQueue = ArrayDeque<NsdServiceInfo>()
  private var resolving = false

  private var registrationListener: NsdManager.RegistrationListener? = null
  private var discoveryListener: NsdManager.DiscoveryListener? = null
  @Volatile private var registeredServiceName: String? = null
  @Volatile private var activeInstanceId: String? = null

  fun registerDisplayService(
    localName: String,
    instanceId: String,
    port: Int,
    ethernetNetwork: Network?,
    localIpv4: String?
  ) {
    val mgr = nsdManager
    if (mgr == null) {
      onStatusChanged("NsdManager 不可用")
      return
    }
    unregisterService()
    activeInstanceId = instanceId

    val safeAlias = localName.filter { it.isLetterOrDigit() || it == '-' || it == '_' }.take(16)
      .ifBlank { "PadDisplay" }
    val serviceName = "DualPadWired_${safeAlias}_${instanceId.take(4)}"

    val info =
      NsdServiceInfo().apply {
        this.serviceName = serviceName
        this.serviceType = ProtocolConstants.WIRED_NSD_SERVICE_TYPE
        this.port = port
        setAttribute("role", "display")
        setAttribute("version", ProtocolConstants.PROTOCOL_VERSION.toString())
        setAttribute("name", localName.ifBlank { "DualPad Display" }.take(32))
        setAttribute("instanceId", instanceId)
        if (!localIpv4.isNullOrBlank()) {
          setAttribute("ethIp", localIpv4)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && ethernetNetwork != null) {
          this.network = ethernetNetwork
        }
      }

    val listener =
      object : NsdManager.RegistrationListener {
        override fun onServiceRegistered(nsdServiceInfo: NsdServiceInfo) {
          registeredServiceName = nsdServiceInfo.serviceName
          onStatusChanged("NSD 已广播: ${nsdServiceInfo.serviceName}")
          onLog(
            LogCategory.DISC,
            "Ethernet NSD registered: ${nsdServiceInfo.serviceName}.${ProtocolConstants.WIRED_NSD_SERVICE_TYPE} port=$port"
          )
        }

        override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
          registrationListener = null
          onStatusChanged("NSD 广播失败 (code=$errorCode)")
          onLog(LogCategory.ERR, "Ethernet NSD registration failed: errorCode=$errorCode")
        }

        override fun onServiceUnregistered(arg0: NsdServiceInfo) {
          onLog(LogCategory.DISC, "Ethernet NSD unregistered: ${arg0.serviceName}")
        }

        override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
          onLog(LogCategory.DISC, "Ethernet NSD unregister code=$errorCode")
        }
      }

    registrationListener = listener
    try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        mgr.registerService(info, NsdManager.PROTOCOL_DNS_SD, executor, listener)
      } else {
        mgr.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
      }
    } catch (e: Exception) {
      registrationListener = null
      onStatusChanged("NSD 广播异常: ${e.message}")
      onLog(LogCategory.ERR, "Ethernet NSD register exception: ${e.message}")
    }
  }

  fun startDiscovery(ethernetNetwork: Network?, localIpv4: String?) {
    val mgr = nsdManager
    if (mgr == null) {
      onStatusChanged("NsdManager 不可用（可直接使用手动 IP）")
      return
    }
    stopDiscovery()
    peersByKey.clear()
    onPeersChanged(emptyList())

    val listener =
      object : NsdManager.DiscoveryListener {
        override fun onDiscoveryStarted(regType: String) {
          onStatusChanged("正在通过 NSD 搜索 $regType …")
          onLog(LogCategory.DISC, "Ethernet NSD discovery started ($regType)")
        }

        override fun onServiceFound(serviceInfo: NsdServiceInfo) {
          if (!serviceInfo.serviceType.contains(ProtocolConstants.WIRED_NSD_SERVICE_TYPE, ignoreCase = true)) {
            return
          }
          if (serviceInfo.serviceName == registeredServiceName) {
            return
          }
          enqueueResolve(mgr, serviceInfo, ethernetNetwork, localIpv4)
        }

        override fun onServiceLost(serviceInfo: NsdServiceInfo) {
          val removed = peersByKey.remove(serviceInfo.serviceName)
          if (removed != null) {
            onLog(LogCategory.DISC, "Ethernet NSD service lost: ${serviceInfo.serviceName}")
            onPeersChanged(peersByKey.values.toList())
          }
        }

        override fun onDiscoveryStopped(serviceType: String) {
          onStatusChanged("NSD 搜索已停止")
          onLog(LogCategory.DISC, "Ethernet NSD discovery stopped")
        }

        override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
          discoveryListener = null
          onStatusChanged("NSD 启动失败 ($errorCode)，请使用手动输入 IP")
          onLog(LogCategory.ERR, "Ethernet NSD startDiscovery failed: code=$errorCode")
        }

        override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
          onLog(LogCategory.DISC, "Ethernet NSD stopDiscovery code=$errorCode")
        }
      }

    discoveryListener = listener
    try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && ethernetNetwork != null) {
        mgr.discoverServices(
          ProtocolConstants.WIRED_NSD_SERVICE_TYPE,
          NsdManager.PROTOCOL_DNS_SD,
          ethernetNetwork,
          executor,
          listener
        )
      } else {
        mgr.discoverServices(
          ProtocolConstants.WIRED_NSD_SERVICE_TYPE,
          NsdManager.PROTOCOL_DNS_SD,
          listener
        )
      }
    } catch (e: Exception) {
      discoveryListener = null
      onStatusChanged("NSD 搜索异常: ${e.message}")
      onLog(LogCategory.ERR, "Ethernet NSD discoverServices exception: ${e.message}")
    }
  }

  private fun enqueueResolve(
    mgr: NsdManager,
    serviceInfo: NsdServiceInfo,
    ethernetNetwork: Network?,
    localIpv4: String?
  ) {
    synchronized(pendingResolveQueue) {
      pendingResolveQueue.addLast(serviceInfo)
      if (!resolving) {
        resolving = true
        resolveNext(mgr, ethernetNetwork, localIpv4)
      }
    }
  }

  private fun resolveNext(mgr: NsdManager, ethernetNetwork: Network?, localIpv4: String?) {
    val next =
      synchronized(pendingResolveQueue) {
        if (pendingResolveQueue.isEmpty()) {
          resolving = false
          return
        }
        pendingResolveQueue.removeFirst()
      }

    val resolveListener =
      object : NsdManager.ResolveListener {
        override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
          onLog(LogCategory.DISC, "NSD resolve failed (${serviceInfo.serviceName}): code=$errorCode")
          resolveNext(mgr, ethernetNetwork, localIpv4)
        }

        override fun onServiceResolved(resolved: NsdServiceInfo) {
          handleResolvedService(resolved, ethernetNetwork, localIpv4)
          resolveNext(mgr, ethernetNetwork, localIpv4)
        }
      }

    try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        mgr.resolveService(next, executor, resolveListener)
      } else {
        @Suppress("DEPRECATION")
        mgr.resolveService(next, resolveListener)
      }
    } catch (e: Exception) {
      onLog(LogCategory.DISC, "NSD resolve exception: ${e.message}")
      resolveNext(mgr, ethernetNetwork, localIpv4)
    }
  }

  private fun handleResolvedService(
    resolved: NsdServiceInfo,
    ethernetNetwork: Network?,
    localIpv4: String?
  ) {
    val attrs = resolved.attributes
    val txtRole = attrs["role"]?.decodeToString()
    val txtName = attrs["name"]?.decodeToString()?.takeIf { it.isNotBlank() }
    val txtVersion = attrs["version"]?.decodeToString()?.toIntOrNull()
    val txtInstance = attrs["instanceId"]?.decodeToString()
    val txtEthIp = attrs["ethIp"]?.decodeToString()?.takeIf { it.isNotBlank() }

    if (txtInstance != null && txtInstance == activeInstanceId) return

    // If API 33+ returned network on resolved info and it doesn't match Ethernet, ignore it
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && ethernetNetwork != null) {
      val resolvedNet = resolved.network
      if (resolvedNet != null && resolvedNet.networkHandle != ethernetNetwork.networkHandle) {
        onLog(LogCategory.DISC, "Ignored non-Ethernet NSD response for ${resolved.serviceName}")
        return
      }
    }

    val candidateIps = mutableListOf<String>()
    if (!txtEthIp.isNullOrBlank()) {
      candidateIps.add(txtEthIp)
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
      resolved.hostAddresses.forEach { addr ->
        if (addr is Inet4Address && !addr.isLoopbackAddress) {
          addr.hostAddress?.let { candidateIps.add(it) }
        }
      }
    }
    @Suppress("DEPRECATION")
    val legacyHost = resolved.host
    if (legacyHost is Inet4Address && !legacyHost.isLoopbackAddress) {
      legacyHost.hostAddress?.let { candidateIps.add(it) }
    }

    val resolvedIp = candidateIps.firstOrNull { it != localIpv4 } ?: candidateIps.firstOrNull()
    if (resolvedIp.isNullOrBlank()) {
      onLog(LogCategory.DISC, "NSD service ${resolved.serviceName} has no IPv4 address")
      return
    }

    val peer =
      EthernetPeer(
        serviceName = resolved.serviceName,
        displayName = txtName ?: resolved.serviceName,
        hostIp = resolvedIp,
        port = resolved.port.takeIf { it > 0 } ?: ProtocolConstants.SERVICE_PORT,
        role = txtRole,
        version = txtVersion,
        instanceId = txtInstance
      )
    peersByKey[resolved.serviceName] = peer
    onLog(
      LogCategory.DISC,
      "Ethernet NSD resolved: ${peer.displayName} @ ${peer.hostIp}:${peer.port} (role=${peer.role})"
    )
    onPeersChanged(peersByKey.values.toList())
  }

  fun unregisterService() {
    val mgr = nsdManager ?: return
    val listener = registrationListener ?: return
    registrationListener = null
    registeredServiceName = null
    runCatching { mgr.unregisterService(listener) }
  }

  fun stopDiscovery() {
    synchronized(pendingResolveQueue) {
      pendingResolveQueue.clear()
      resolving = false
    }
    val mgr = nsdManager ?: return
    val listener = discoveryListener ?: return
    discoveryListener = null
    runCatching { mgr.stopServiceDiscovery(listener) }
  }

  fun dispose() {
    stopDiscovery()
    unregisterService()
    runCatching { executor.shutdownNow() }
  }
}
