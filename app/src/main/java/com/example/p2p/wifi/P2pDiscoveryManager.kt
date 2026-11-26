package com.example.p2p.wifi

import android.annotation.SuppressLint
import android.net.wifi.p2p.WifiP2pDevice
import android.net.wifi.p2p.WifiP2pDeviceList
import android.net.wifi.p2p.WifiP2pManager
import android.net.wifi.p2p.nsd.WifiP2pDnsSdServiceInfo
import android.net.wifi.p2p.nsd.WifiP2pDnsSdServiceRequest
import android.os.Build
import com.example.p2p.model.DiscoveredDevice
import com.example.p2p.model.DiscoverySource
import com.example.p2p.model.LogCategory
import com.example.p2p.protocol.ProtocolConstants
import java.util.concurrent.ConcurrentHashMap

/**
 * Manages Wi-Fi Direct DNS-SD service advertising (Display side) and
 * service/peer discovery (Controller side), decoupled from UI.
 */
class P2pDiscoveryManager(
  private val manager: WifiP2pManager?,
  private val channel: WifiP2pManager.Channel?,
  private val onPeersChanged: (List<DiscoveredDevice>) -> Unit,
  private val onLog: (LogCategory, String) -> Unit,
  private val onError: (String, String) -> Unit
) {
  private val discoveredByAddress = ConcurrentHashMap<String, DiscoveredDevice>()
  private var serviceRequest: WifiP2pDnsSdServiceRequest? = null
  private var localServiceInfo: WifiP2pDnsSdServiceInfo? = null

  @SuppressLint("MissingPermission")
  fun registerDisplayService(
    localName: String,
    instanceId: String,
    onResult: (Boolean) -> Unit
  ) {
    val mgr = manager
    val ch = channel
    if (mgr == null || ch == null) {
      onError("P2P_UNAVAILABLE", "WifiP2pManager unavailable")
      onResult(false)
      return
    }

    // Use strict ASCII instanceName for Bonjour/wpa_supplicant compatibility;
    // keep human-readable/Unicode device name inside TXT record.
    val safeAsciiInstance = "dualpad_${instanceId.filter { it.isLetterOrDigit() }.take(8)}"
    val txtRecord =
      mapOf(
        "role" to "display",
        "version" to ProtocolConstants.PROTOCOL_VERSION.toString(),
        "name" to localName.ifBlank { "DualPadDisplay" }.take(32),
        "instanceId" to instanceId
      )
    val serviceInfo =
      WifiP2pDnsSdServiceInfo.newInstance(
        safeAsciiInstance,
        ProtocolConstants.SERVICE_TYPE,
        txtRecord
      )
    localServiceInfo = serviceInfo

    mgr.clearLocalServices(
      ch,
      object : WifiP2pManager.ActionListener {
        override fun onSuccess() {
          addServiceAndEnsureDiscoverable(mgr, ch, serviceInfo, localName, instanceId, onResult)
        }

        override fun onFailure(reason: Int) {
          onLog(
            LogCategory.DISC,
            "clearLocalServices code=$reason (${p2pReasonName(reason)}), continuing addLocalService"
          )
          addServiceAndEnsureDiscoverable(mgr, ch, serviceInfo, localName, instanceId, onResult)
        }
      }
    )
  }

  @SuppressLint("MissingPermission")
  private fun addServiceAndEnsureDiscoverable(
    mgr: WifiP2pManager,
    ch: WifiP2pManager.Channel,
    serviceInfo: WifiP2pDnsSdServiceInfo,
    localName: String,
    instanceId: String,
    onResult: (Boolean) -> Unit
  ) {
    mgr.addLocalService(
      ch,
      serviceInfo,
      object : WifiP2pManager.ActionListener {
        override fun onSuccess() {
          onLog(
            LogCategory.DISC,
            "Registered DNS-SD service ${ProtocolConstants.SERVICE_TYPE} (name=$localName, id=$instanceId)"
          )
          pulseDisplayDiscoverable()
          onResult(true)
        }

        override fun onFailure(reason: Int) {
          val msg = "addLocalService failed: ${p2pReasonName(reason)} ($reason)"
          onLog(LogCategory.ERR, msg)
          onError("LOCAL_SERVICE_FAILED", msg)
          onResult(false)
        }
      }
    )
  }

  /**
   * Keeps the Display device discoverable. On Android 13+ uses startListening()
   * so the radio stays in passive P2P Listen mode without interrupting GAS/SD or
   * incoming connect invitations; on older Android falls back to discoverPeers().
   */
  @SuppressLint("MissingPermission")
  fun pulseDisplayDiscoverable() {
    val mgr = manager ?: return
    val ch = channel ?: return
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      mgr.startListening(
        ch,
        object : WifiP2pManager.ActionListener {
          override fun onSuccess() {
            onLog(LogCategory.DISC, "Display P2P listening active (startListening)")
          }

          override fun onFailure(reason: Int) {
            onLog(
              LogCategory.DISC,
              "startListening code=$reason (${p2pReasonName(reason)}), fallback discoverPeers"
            )
            callDiscoverPeersForDisplay(mgr, ch)
          }
        }
      )
    } else {
      callDiscoverPeersForDisplay(mgr, ch)
    }
  }

  @SuppressLint("MissingPermission")
  private fun callDiscoverPeersForDisplay(mgr: WifiP2pManager, ch: WifiP2pManager.Channel) {
    mgr.discoverPeers(
      ch,
      object : WifiP2pManager.ActionListener {
        override fun onSuccess() {
          onLog(LogCategory.DISC, "Display P2P discoverable pulse active (discoverPeers)")
        }

        override fun onFailure(reason: Int) {
          onLog(
            LogCategory.DISC,
            "Display discoverPeers pulse code=$reason (${p2pReasonName(reason)})"
          )
        }
      }
    )
  }

  @SuppressLint("MissingPermission")
  fun unregisterLocalServices() {
    val mgr = manager ?: return
    val ch = channel ?: return
    localServiceInfo = null
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      mgr.stopListening(
        ch,
        object : WifiP2pManager.ActionListener {
          override fun onSuccess() {
            onLog(LogCategory.DISC, "Stopped P2P listening")
          }

          override fun onFailure(reason: Int) {}
        }
      )
    }
    mgr.clearLocalServices(
      ch,
      object : WifiP2pManager.ActionListener {
        override fun onSuccess() {
          onLog(LogCategory.DISC, "Cleared local DNS-SD services")
        }

        override fun onFailure(reason: Int) {
          onLog(LogCategory.DISC, "clearLocalServices code=$reason")
        }
      }
    )
  }

  @SuppressLint("MissingPermission")
  fun startDnsSdDiscovery(clearPrevious: Boolean = true) {
    val mgr = manager
    val ch = channel
    if (mgr == null || ch == null) {
      onError("P2P_UNAVAILABLE", "WifiP2pManager unavailable")
      return
    }
    if (clearPrevious) {
      discoveredByAddress.clear()
      emitSortedPeers()
    } else {
      pruneStalePeers()
    }

    mgr.setDnsSdResponseListeners(
      ch,
      { instanceName, registrationType, srcDevice ->
        if (registrationType.contains(ProtocolConstants.SERVICE_TYPE, ignoreCase = true)) {
          val address = srcDevice.deviceAddress ?: return@setDnsSdResponseListeners
          val existing = discoveredByAddress[address]
          val resolvedName =
            existing?.displayName?.takeIf { existing.role != null }
              ?: srcDevice.deviceName?.takeIf { it.isNotBlank() }
              ?: instanceName
          val updated =
            DiscoveredDevice(
              deviceAddress = address,
              displayName = resolvedName,
              role = existing?.role,
              version = existing?.version,
              instanceId = existing?.instanceId,
              source = DiscoverySource.DNS_SD,
              p2pStatus = srcDevice.status,
              lastSeenMs = System.currentTimeMillis()
            )
          discoveredByAddress[address] = updated
          onLog(
            LogCategory.DISC,
            "DNS-SD service found: $resolvedName ($registrationType) addr=$address"
          )
          emitSortedPeers()
        }
      },
      { fullDomainName, record, srcDevice ->
        if (fullDomainName.contains(ProtocolConstants.SERVICE_TYPE, ignoreCase = true)) {
          val address = srcDevice.deviceAddress ?: return@setDnsSdResponseListeners
          val txtName = record["name"]?.takeIf { it.isNotBlank() }
          val txtRole = record["role"]
          val txtVersion = record["version"]?.toIntOrNull()
          val txtInstance = record["instanceId"]
          val resolvedName =
            txtName ?: srcDevice.deviceName?.takeIf { it.isNotBlank() } ?: "DualPad Display"
          discoveredByAddress[address] =
            DiscoveredDevice(
              deviceAddress = address,
              displayName = resolvedName,
              role = txtRole,
              version = txtVersion,
              instanceId = txtInstance,
              source = DiscoverySource.DNS_SD,
              p2pStatus = srcDevice.status,
              lastSeenMs = System.currentTimeMillis()
            )
          onLog(
            LogCategory.DISC,
            "DNS-SD TXT record: name=$resolvedName role=$txtRole v=$txtVersion id=$txtInstance"
          )
          emitSortedPeers()
        }
      }
    )

    // Standard wildcard DNS-SD request receives both PTR service and TXT record responses
    val req = WifiP2pDnsSdServiceRequest.newInstance()
    serviceRequest = req

    mgr.stopPeerDiscovery(
      ch,
      object : WifiP2pManager.ActionListener {
        override fun onSuccess() = proceedWithServiceRequest(mgr, ch, req)
        override fun onFailure(reason: Int) = proceedWithServiceRequest(mgr, ch, req)
      }
    )
  }

  @SuppressLint("MissingPermission")
  private fun proceedWithServiceRequest(
    mgr: WifiP2pManager,
    ch: WifiP2pManager.Channel,
    req: WifiP2pDnsSdServiceRequest
  ) {
    mgr.clearServiceRequests(
      ch,
      object : WifiP2pManager.ActionListener {
        override fun onSuccess() = addRequestAndDiscoverServices(mgr, ch, req)
        override fun onFailure(reason: Int) {
          onLog(LogCategory.DISC, "clearServiceRequests code=$reason; proceeding")
          addRequestAndDiscoverServices(mgr, ch, req)
        }
      }
    )
  }

  @SuppressLint("MissingPermission")
  private fun addRequestAndDiscoverServices(
    mgr: WifiP2pManager,
    ch: WifiP2pManager.Channel,
    req: WifiP2pDnsSdServiceRequest
  ) {
    mgr.addServiceRequest(
      ch,
      req,
      object : WifiP2pManager.ActionListener {
        override fun onSuccess() {
          mgr.discoverServices(
            ch,
            object : WifiP2pManager.ActionListener {
              override fun onSuccess() {
                onLog(
                  LogCategory.DISC,
                  "DNS-SD discoverServices started (${ProtocolConstants.SERVICE_TYPE})"
                )
              }

              override fun onFailure(reason: Int) {
                val msg =
                  "DNS-SD discoverServices failed: ${p2pReasonName(reason)} ($reason)，自动切换 P2P 扫描"
                onLog(LogCategory.ERR, msg)
                startFallbackPeerDiscovery()
              }
            }
          )
        }

        override fun onFailure(reason: Int) {
          val msg = "addServiceRequest failed: ${p2pReasonName(reason)} ($reason)"
          onLog(LogCategory.ERR, msg)
          onError("SERVICE_REQUEST_FAILED", msg)
        }
      }
    )
  }

  @SuppressLint("MissingPermission")
  fun startFallbackPeerDiscovery() {
    val mgr = manager
    val ch = channel
    if (mgr == null || ch == null) {
      onError("P2P_UNAVAILABLE", "WifiP2pManager unavailable")
      return
    }
    pruneStalePeers()
    mgr.discoverPeers(
      ch,
      object : WifiP2pManager.ActionListener {
        override fun onSuccess() {
          onLog(LogCategory.DISC, "P2P discoverPeers started")
          requestPeersSnapshot()
        }

        override fun onFailure(reason: Int) {
          val msg = "discoverPeers failed: ${p2pReasonName(reason)} ($reason)"
          onLog(LogCategory.ERR, msg)
          onError("PEER_DISCOVERY_FAILED", msg)
        }
      }
    )
  }

  @SuppressLint("MissingPermission")
  fun requestPeersSnapshot() {
    val mgr = manager ?: return
    val ch = channel ?: return
    mgr.requestPeers(ch) { peerList: WifiP2pDeviceList ->
      val now = System.currentTimeMillis()
      for (device: WifiP2pDevice in peerList.deviceList) {
        val address = device.deviceAddress ?: continue
        val existing = discoveredByAddress[address]
        if (existing != null && existing.source == DiscoverySource.DNS_SD) {
          discoveredByAddress[address] =
            existing.copy(p2pStatus = device.status, lastSeenMs = now)
        } else {
          discoveredByAddress[address] =
            DiscoveredDevice(
              deviceAddress = address,
              displayName = device.deviceName?.takeIf { it.isNotBlank() } ?: address,
              role = existing?.role,
              version = existing?.version,
              instanceId = existing?.instanceId,
              source = DiscoverySource.PEER_FALLBACK,
              p2pStatus = device.status,
              lastSeenMs = now
            )
        }
      }
      onLog(LogCategory.DISC, "Peer snapshot updated: ${peerList.deviceList.size} device(s)")
      emitSortedPeers()
    }
  }

  /**
   * Stops discovery cleanly and invokes [onComplete] after the framework finishes
   * stopping discovery, preventing BUSY/race failures when calling connect() right after.
   */
  @SuppressLint("MissingPermission")
  fun stopDiscoveryThen(onComplete: () -> Unit) {
    val mgr = manager
    val ch = channel
    if (mgr == null || ch == null) {
      onComplete()
      return
    }
    mgr.stopPeerDiscovery(
      ch,
      object : WifiP2pManager.ActionListener {
        override fun onSuccess() {
          onLog(LogCategory.DISC, "Stopped peer discovery before connect")
          onComplete()
        }

        override fun onFailure(reason: Int) {
          onLog(LogCategory.DISC, "stopPeerDiscovery code=$reason; continuing")
          onComplete()
        }
      }
    )
  }

  @SuppressLint("MissingPermission")
  fun stopDiscovery() {
    val mgr = manager ?: return
    val ch = channel ?: return
    mgr.stopPeerDiscovery(
      ch,
      object : WifiP2pManager.ActionListener {
        override fun onSuccess() {
          onLog(LogCategory.DISC, "Stopped peer discovery")
        }

        override fun onFailure(reason: Int) {
          onLog(LogCategory.DISC, "stopPeerDiscovery code=$reason")
        }
      }
    )
    mgr.clearServiceRequests(
      ch,
      object : WifiP2pManager.ActionListener {
        override fun onSuccess() {}
        override fun onFailure(reason: Int) {}
      }
    )
  }

  fun clearDiscoveredPeers() {
    discoveredByAddress.clear()
    emitSortedPeers()
  }

  private fun pruneStalePeers(maxAgeMs: Long = 45_000L) {
    val cutoff = System.currentTimeMillis() - maxAgeMs
    val iterator = discoveredByAddress.entries.iterator()
    while (iterator.hasNext()) {
      val entry = iterator.next()
      if (entry.value.lastSeenMs < cutoff) {
        iterator.remove()
      }
    }
  }

  private fun emitSortedPeers() {
    val sorted =
      discoveredByAddress.values.sortedWith(
        compareBy<DiscoveredDevice> { it.source != DiscoverySource.DNS_SD }
          .thenBy { it.role != "display" }
          .thenByDescending { it.lastSeenMs }
      )
    onPeersChanged(sorted)
  }

  companion object {
    fun p2pReasonName(reason: Int): String =
      when (reason) {
        WifiP2pManager.P2P_UNSUPPORTED -> "P2P_UNSUPPORTED"
        WifiP2pManager.ERROR -> "INTERNAL_ERROR"
        WifiP2pManager.BUSY -> "BUSY"
        WifiP2pManager.NO_SERVICE_REQUESTS -> "NO_SERVICE_REQUESTS"
        else -> "UNKNOWN"
      }

    fun p2pDeviceStatusLabel(status: Int): String =
      when (status) {
        WifiP2pDevice.CONNECTED -> "已连接"
        WifiP2pDevice.INVITED -> "已发送邀请"
        WifiP2pDevice.FAILED -> "连接失败"
        WifiP2pDevice.AVAILABLE -> "可用"
        WifiP2pDevice.UNAVAILABLE -> "不可用"
        else -> "状态($status)"
      }
  }
}
