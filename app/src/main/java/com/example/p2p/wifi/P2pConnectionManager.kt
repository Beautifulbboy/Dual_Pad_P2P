package com.example.p2p.wifi

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.wifi.WpsInfo
import android.net.wifi.p2p.WifiP2pConfig
import android.net.wifi.p2p.WifiP2pDevice
import android.net.wifi.p2p.WifiP2pGroup
import android.net.wifi.p2p.WifiP2pInfo
import android.net.wifi.p2p.WifiP2pManager
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import com.example.p2p.model.GroupNetworkInfo
import com.example.p2p.model.LogCategory

interface P2pConnectionCallbacks {
  fun onP2pStateChanged(enabled: Boolean)
  fun onPeersBroadcastReceived()
  fun onGroupConnectionUpdated(info: GroupNetworkInfo)
  fun onThisDeviceUpdated(deviceName: String?)
  fun onConnectRequestAccepted(deviceAddress: String)
  fun onConnectRequestFailed(code: String, message: String)
  fun onGroupRemoved()
  fun onLog(category: LogCategory, message: String)
}

/**
 * Wraps WifiP2pManager, Channel, BroadcastReceiver lifecycle, group connection info,
 * and connect/disconnect calls.
 */
class P2pConnectionManager(
  private val context: Context,
  private val callbacks: P2pConnectionCallbacks
) {
  val wifiP2pManager: WifiP2pManager? =
    context.applicationContext.getSystemService(Context.WIFI_P2P_SERVICE) as? WifiP2pManager

  var channel: WifiP2pManager.Channel? = null
    private set

  @Volatile private var receiverRegistered = false
  @Volatile private var lastKnownGroupInfo: WifiP2pGroup? = null

  private val intentFilter =
    IntentFilter().apply {
      addAction(WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION)
      addAction(WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION)
      addAction(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION)
      addAction(WifiP2pManager.WIFI_P2P_THIS_DEVICE_CHANGED_ACTION)
    }

  private val receiver =
    object : BroadcastReceiver() {
      override fun onReceive(ctx: Context, intent: Intent) {
        when (intent.action) {
          WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION -> {
            val state = intent.getIntExtra(WifiP2pManager.EXTRA_WIFI_STATE, -1)
            val enabled = state == WifiP2pManager.WIFI_P2P_STATE_ENABLED
            callbacks.onLog(LogCategory.P2P, "WIFI_P2P_STATE_CHANGED: enabled=$enabled")
            callbacks.onP2pStateChanged(enabled)
          }
          WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION -> {
            callbacks.onPeersBroadcastReceived()
          }
          WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION -> {
            callbacks.onLog(LogCategory.P2P, "WIFI_P2P_CONNECTION_CHANGED received")
            refreshConnectionInfo()
          }
          WifiP2pManager.WIFI_P2P_THIS_DEVICE_CHANGED_ACTION -> {
            val device =
              IntentCompat.getParcelableExtra(
                intent,
                WifiP2pManager.EXTRA_WIFI_P2P_DEVICE,
                WifiP2pDevice::class.java
              )
            callbacks.onThisDeviceUpdated(
              device?.let { "${it.deviceName} (${it.deviceAddress}, status=${it.status})" }
            )
          }
        }
      }
    }

  fun initializeAndRegister() {
    val mgr = wifiP2pManager
    if (mgr == null) {
      callbacks.onLog(LogCategory.ERR, "WifiP2pManager system service unavailable")
      callbacks.onP2pStateChanged(false)
      return
    }
    if (channel == null) {
      channel =
        mgr.initialize(context.applicationContext, context.mainLooper) {
          callbacks.onLog(LogCategory.ERR, "WifiP2pManager channel disconnected")
        }
    }
    if (!receiverRegistered) {
      ContextCompat.registerReceiver(
        context.applicationContext,
        receiver,
        intentFilter,
        ContextCompat.RECEIVER_EXPORTED
      )
      receiverRegistered = true
      callbacks.onLog(LogCategory.P2P, "Registered WifiP2p BroadcastReceiver (EXPORTED)")
    }
    refreshConnectionInfo()
  }

  fun unregister() {
    if (receiverRegistered) {
      runCatching { context.applicationContext.unregisterReceiver(receiver) }
      receiverRegistered = false
      callbacks.onLog(LogCategory.P2P, "Unregistered WifiP2p BroadcastReceiver")
    }
  }

  private val mainHandler = android.os.Handler(context.mainLooper)
  @Volatile private var pendingConnectCancelled = false

  @SuppressLint("MissingPermission")
  fun connect(deviceAddress: String) {
    val mgr = wifiP2pManager
    val ch = channel
    if (mgr == null || ch == null) {
      callbacks.onConnectRequestFailed("P2P_UNAVAILABLE", "WifiP2pManager not initialized")
      return
    }
    pendingConnectCancelled = false

    // Inspect active framework group & peer table before calling connect().
    // Importantly, do NOT call stopPeerDiscovery() right before connect():
    // on many Android chipsets that aborts p2p_find and causes connect() to fail with INTERNAL_ERROR(0).
    mgr.requestGroupInfo(ch) { group ->
      if (pendingConnectCancelled) return@requestGroupInfo
      mgr.requestPeers(ch) { peerList ->
        if (pendingConnectCancelled) return@requestPeers
        val peersSummary =
          peerList.deviceList.joinToString("; ") {
            "${it.deviceName}@${it.deviceAddress}(${P2pDiscoveryManager.p2pDeviceStatusLabel(it.status)})"
          }
        callbacks.onLog(
          LogCategory.P2P,
          "Pre-connect state: group=${group?.networkName ?: "none"}(isGO=${group?.isGroupOwner}, clients=${group?.clientList?.size ?: 0}), mPeers(${peerList.deviceList.size})=[$peersSummary]"
        )

        if (group != null) {
          val alreadyInGroup =
            group.owner?.deviceAddress.equals(deviceAddress, ignoreCase = true) ||
              group.clientList?.any { it.deviceAddress.equals(deviceAddress, ignoreCase = true) } == true
          if (alreadyInGroup) {
            callbacks.onLog(
              LogCategory.P2P,
              "Target $deviceAddress is already in active P2P group; refreshing connection info"
            )
            refreshConnectionInfo()
            return@requestPeers
          }

          callbacks.onLog(
            LogCategory.P2P,
            "Removing stale local P2P group (${group.networkName}) before connecting to $deviceAddress"
          )
          mgr.removeGroup(
            ch,
            object : WifiP2pManager.ActionListener {
              override fun onSuccess() {
                mainHandler.postDelayed(
                  {
                    if (!pendingConnectCancelled) {
                      ensurePeerAndConnect(mgr, ch, deviceAddress, peerList)
                    }
                  },
                  400L
                )
              }

              override fun onFailure(reason: Int) {
                callbacks.onLog(
                  LogCategory.P2P,
                  "Stale removeGroup code=$reason (${P2pDiscoveryManager.p2pReasonName(reason)})"
                )
                if (!pendingConnectCancelled) {
                  ensurePeerAndConnect(mgr, ch, deviceAddress, peerList)
                }
              }
            }
          )
        } else {
          ensurePeerAndConnect(mgr, ch, deviceAddress, peerList)
        }
      }
    }
  }

  @SuppressLint("MissingPermission")
  private fun ensurePeerAndConnect(
    mgr: WifiP2pManager,
    ch: WifiP2pManager.Channel,
    deviceAddress: String,
    peerList: android.net.wifi.p2p.WifiP2pDeviceList
  ) {
    if (pendingConnectCancelled) return
    val matchedPeer =
      peerList.deviceList.firstOrNull { it.deviceAddress.equals(deviceAddress, ignoreCase = true) }

    when (matchedPeer?.status) {
      WifiP2pDevice.CONNECTED -> {
        callbacks.onLog(
          LogCategory.P2P,
          "Peer $deviceAddress already shows CONNECTED in mPeers; refreshing connection info"
        )
        refreshConnectionInfo()
      }
      WifiP2pDevice.INVITED -> {
        callbacks.onLog(
          LogCategory.P2P,
          "Peer $deviceAddress is in INVITED state; cancelling previous invite before re-connecting"
        )
        mgr.cancelConnect(
          ch,
          object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
              mainHandler.postDelayed(
                { if (!pendingConnectCancelled) executeRawConnect(mgr, ch, deviceAddress, attempt = 0) },
                450L
              )
            }

            override fun onFailure(reason: Int) {
              mainHandler.postDelayed(
                { if (!pendingConnectCancelled) executeRawConnect(mgr, ch, deviceAddress, attempt = 0) },
                450L
              )
            }
          }
        )
      }
      null -> {
        callbacks.onLog(
          LogCategory.P2P,
          "Target $deviceAddress not in framework mPeers; running discoverPeers() refresh before connect..."
        )
        mgr.discoverPeers(
          ch,
          object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
              mainHandler.postDelayed(
                { if (!pendingConnectCancelled) executeRawConnect(mgr, ch, deviceAddress, attempt = 0) },
                1200L
              )
            }

            override fun onFailure(reason: Int) {
              callbacks.onLog(
                LogCategory.P2P,
                "Pre-connect discoverPeers code=$reason; attempting connect anyway"
              )
              if (!pendingConnectCancelled) {
                executeRawConnect(mgr, ch, deviceAddress, attempt = 0)
              }
            }
          }
        )
      }
      else -> executeRawConnect(mgr, ch, deviceAddress, attempt = 0)
    }
  }

  @SuppressLint("MissingPermission")
  private fun executeRawConnect(
    mgr: WifiP2pManager,
    ch: WifiP2pManager.Channel,
    deviceAddress: String,
    attempt: Int
  ) {
    if (pendingConnectCancelled) return
    val config =
      WifiP2pConfig().apply {
        this.deviceAddress = deviceAddress
        wps.setup = WpsInfo.PBC
      }
    callbacks.onLog(
      LogCategory.P2P,
      "Calling WifiP2pManager.connect(addr=$deviceAddress, attempt=${attempt + 1})"
    )
    mgr.connect(
      ch,
      config,
      object : WifiP2pManager.ActionListener {
        override fun onSuccess() {
          callbacks.onLog(
            LogCategory.P2P,
            "connect() request accepted by framework; awaiting peer confirmation & group formation"
          )
          callbacks.onConnectRequestAccepted(deviceAddress)
        }

        override fun onFailure(reason: Int) {
          if (pendingConnectCancelled) return
          if (reason == WifiP2pManager.BUSY && attempt == 0) {
            callbacks.onLog(LogCategory.P2P, "connect() returned BUSY(2); retrying in 700ms...")
            mainHandler.postDelayed(
              { if (!pendingConnectCancelled) executeRawConnect(mgr, ch, deviceAddress, attempt = 1) },
              700L
            )
            return
          }
          if (reason == WifiP2pManager.ERROR && attempt == 0) {
            callbacks.onLog(
              LogCategory.P2P,
              "connect() returned INTERNAL_ERROR(0); recovering (cancelConnect + clearServiceRequests + discoverPeers) before retry..."
            )
            recoverAndRetryConnect(mgr, ch, deviceAddress)
            return
          }
          val reasonStr = P2pDiscoveryManager.p2pReasonName(reason)
          val hint =
            if (reason == WifiP2pManager.ERROR) {
              "（常见原因：1.平板开启了个人热点/WLAN共享请先关闭；2.系统WLAN直连存在残留组网，请在系统设置断开并在两端点击「重置 P2P/重置广播」；3.展示端需停留在等待连接界面）"
            } else {
              ""
            }
          val msg = "WifiP2pManager.connect() failed: $reasonStr ($reason)$hint"
          callbacks.onLog(LogCategory.ERR, msg)
          callbacks.onConnectRequestFailed("P2P_CONNECT_FAILED", msg)
        }
      }
    )
  }

  @SuppressLint("MissingPermission")
  private fun recoverAndRetryConnect(
    mgr: WifiP2pManager,
    ch: WifiP2pManager.Channel,
    deviceAddress: String
  ) {
    mgr.cancelConnect(
      ch,
      object : WifiP2pManager.ActionListener {
        override fun onSuccess() = clearReqAndRediscover()
        override fun onFailure(reason: Int) = clearReqAndRediscover()

        private fun clearReqAndRediscover() {
          if (pendingConnectCancelled) return
          mgr.clearServiceRequests(
            ch,
            object : WifiP2pManager.ActionListener {
              override fun onSuccess() = rediscoverThenRetry()
              override fun onFailure(reason: Int) = rediscoverThenRetry()
            }
          )
        }

        private fun rediscoverThenRetry() {
          if (pendingConnectCancelled) return
          mgr.discoverPeers(
            ch,
            object : WifiP2pManager.ActionListener {
              override fun onSuccess() {
                mainHandler.postDelayed(
                  {
                    if (!pendingConnectCancelled) {
                      executeRawConnect(mgr, ch, deviceAddress, attempt = 1)
                    }
                  },
                  1200L
                )
              }

              override fun onFailure(reason: Int) {
                mainHandler.postDelayed(
                  {
                    if (!pendingConnectCancelled) {
                      executeRawConnect(mgr, ch, deviceAddress, attempt = 1)
                    }
                  },
                  800L
                )
              }
            }
          )
        }
      }
    )
  }

  @SuppressLint("MissingPermission")
  fun refreshConnectionInfo() {
    val mgr = wifiP2pManager ?: return
    val ch = channel ?: return
    mgr.requestGroupInfo(ch) { group ->
      lastKnownGroupInfo = group
      mgr.requestConnectionInfo(ch) { info: WifiP2pInfo? ->
        val groupFormed = info?.groupFormed == true
        val isGo = info?.isGroupOwner == true
        val goAddress = info?.groupOwnerAddress?.hostAddress
        val networkInfo =
          GroupNetworkInfo(
            groupFormed = groupFormed,
            isGroupOwner = isGo,
            groupOwnerAddress = goAddress,
            interfaceName = group?.`interface`,
            networkName = group?.networkName
          )
        callbacks.onLog(
          LogCategory.P2P,
          "requestConnectionInfo: groupFormed=$groupFormed isGO=$isGo goAddr=$goAddress iface=${group?.`interface`} clients=${group?.clientList?.size ?: 0}"
        )
        callbacks.onGroupConnectionUpdated(networkInfo)
      }
    }
  }

  fun cancelConnect() {
    pendingConnectCancelled = true
    mainHandler.removeCallbacksAndMessages(null)
    val mgr = wifiP2pManager ?: return
    val ch = channel ?: return
    mgr.cancelConnect(
      ch,
      object : WifiP2pManager.ActionListener {
        override fun onSuccess() {
          callbacks.onLog(LogCategory.P2P, "Cancelled pending P2P connection")
        }

        override fun onFailure(reason: Int) {
          callbacks.onLog(LogCategory.P2P, "cancelConnect code=$reason")
        }
      }
    )
  }

  fun removeGroup() {
    pendingConnectCancelled = true
    mainHandler.removeCallbacksAndMessages(null)
    val mgr = wifiP2pManager ?: return
    val ch = channel ?: return
    mgr.removeGroup(
      ch,
      object : WifiP2pManager.ActionListener {
        override fun onSuccess() {
          callbacks.onLog(LogCategory.P2P, "Removed Wi-Fi Direct group")
          callbacks.onGroupRemoved()
        }

        override fun onFailure(reason: Int) {
          callbacks.onLog(
            LogCategory.P2P,
            "removeGroup code=$reason (${P2pDiscoveryManager.p2pReasonName(reason)})"
          )
          callbacks.onGroupRemoved()
        }
      }
    )
  }
}
