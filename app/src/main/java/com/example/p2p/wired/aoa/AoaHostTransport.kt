package com.example.p2p.wired.aoa

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import com.example.p2p.model.LogCategory
import com.example.p2p.protocol.ProtocolCodec
import com.example.p2p.protocol.ProtocolConstants
import com.example.p2p.protocol.ProtocolMessage
import com.example.p2p.transport.LineFrameReader
import com.example.p2p.wired.AoaStage
import com.example.p2p.wired.UsbPhysicalRole
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

interface AoaTransportCallbacks {
  fun onAoaStageChanged(stage: AoaStage, physicalRole: UsbPhysicalRole)
  fun onAoaStreamConnected(physicalRole: UsbPhysicalRole, detail: String)
  fun onAoaLineReceived(rawLine: String)
  fun onAoaDisconnected(reason: String)
  fun onAoaError(code: String, message: String)
  fun onAoaProbeRefreshRequested()
  fun onAoaLog(category: LogCategory, message: String)
}

/**
 * Implements AOSP Android Open Accessory (AOA 1.0) Host side using Android UsbManager:
 * permission request -> GET_PROTOCOL (51) -> SEND_STRING (52) -> START (53) ->
 * wait for real re-enumeration (0x18D1:0x2D00..0x2D05) -> claim bulk IN/OUT endpoints ->
 * UTF-8 LF JSON framing.
 */
class AoaHostTransport(
  context: Context,
  private val scope: CoroutineScope,
  private val callbacks: AoaTransportCallbacks
) {
  private val appContext = context.applicationContext
  private val usbManager = appContext.getSystemService(Context.USB_SERVICE) as? UsbManager
  private val writeMutex = Mutex()
  private val isClosed = AtomicBoolean(true)

  @Volatile private var receiverRegistered = false
  @Volatile private var activeConnection: UsbDeviceConnection? = null
  @Volatile private var activeInterface: UsbInterface? = null
  @Volatile private var activeDeviceName: String? = null
  @Volatile private var inEndpoint: UsbEndpoint? = null
  @Volatile private var outEndpoint: UsbEndpoint? = null
  @Volatile private var lastInboundActivityMs: Long = 0L
  @Volatile private var activeSessionIdProvider: () -> String = { "" }

  private var connectJob: Job? = null
  private var readerJob: Job? = null
  private var heartbeatJob: Job? = null

  @Volatile private var permissionDeferred: CompletableDeferred<Boolean>? = null
  @Volatile private var permissionTargetDeviceName: String? = null
  @Volatile private var reenumDeferred: CompletableDeferred<UsbDevice>? = null

  private val usbReceiver =
    object : BroadcastReceiver() {
      override fun onReceive(ctx: Context, intent: Intent) {
        when (intent.action) {
          AoaConstants.ACTION_USB_PERMISSION_HOST -> {
            val device =
              IntentCompat.getParcelableExtra(intent, UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
            val extraGranted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
            val verifiedGranted =
              device != null && extraGranted && (usbManager?.hasPermission(device) == true)
            callbacks.onAoaLog(
              LogCategory.P2P,
              "USB Host permission result: device=${device?.deviceName} granted=$verifiedGranted"
            )
            if (device != null &&
              (permissionTargetDeviceName == null || permissionTargetDeviceName == device.deviceName)
            ) {
              permissionDeferred?.complete(verifiedGranted)
            }
            callbacks.onAoaProbeRefreshRequested()
          }

          UsbManager.ACTION_USB_DEVICE_ATTACHED -> {
            val device =
              IntentCompat.getParcelableExtra(intent, UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
            callbacks.onAoaLog(
              LogCategory.P2P,
              "USB_DEVICE_ATTACHED: ${device?.deviceName} (${device?.let { String.format("0x%04X:0x%04X", it.vendorId, it.productId) }})"
            )
            if (device != null && AoaConstants.isAoaDevice(device)) {
              reenumDeferred?.complete(device)
            }
            callbacks.onAoaProbeRefreshRequested()
          }

          UsbManager.ACTION_USB_DEVICE_DETACHED -> {
            val device =
              IntentCompat.getParcelableExtra(intent, UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
            callbacks.onAoaLog(LogCategory.P2P, "USB_DEVICE_DETACHED: ${device?.deviceName}")
            if (device != null && device.deviceName == activeDeviceName && !isClosed.get()) {
              stopInternal(notifyDisconnect = true, reason = "USB 数据线或对端设备已拔出")
            }
            callbacks.onAoaProbeRefreshRequested()
          }
        }
      }
    }

  fun registerReceiver() {
    if (receiverRegistered) return
    val filter =
      IntentFilter().apply {
        addAction(AoaConstants.ACTION_USB_PERMISSION_HOST)
        addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
        addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
      }
    ContextCompat.registerReceiver(appContext, usbReceiver, filter, ContextCompat.RECEIVER_EXPORTED)
    receiverRegistered = true
  }

  fun unregisterReceiver() {
    if (!receiverRegistered) return
    runCatching { appContext.unregisterReceiver(usbReceiver) }
    receiverRegistered = false
  }

  fun connectAsHost(deviceName: String, sessionIdProvider: () -> String) {
    val mgr = usbManager
    if (mgr == null) {
      callbacks.onAoaStageChanged(AoaStage.FAILED, UsbPhysicalRole.NONE)
      callbacks.onAoaError("USB_UNAVAILABLE", "系统 UsbManager 不可用")
      return
    }
    registerReceiver()
    stopInternal(notifyDisconnect = false, reason = "Restarting AOA host")
    isClosed.set(false)
    activeSessionIdProvider = sessionIdProvider

    connectJob =
      scope.launch(Dispatchers.IO) {
        try {
          val initialDevice =
            mgr.deviceList[deviceName]
              ?: mgr.deviceList.values.firstOrNull { AoaConstants.isAoaDevice(it) }
          if (initialDevice == null) {
            failStage(
              AoaStage.FAILED,
              "USB_DEVICE_NOT_FOUND",
              "未找到目标 USB 设备 ($deviceName)。请检查数据线及系统 USB 角色"
            )
            return@launch
          }

          if (!ensurePermission(mgr, initialDevice)) {
            return@launch
          }

          val aoaDevice =
            if (AoaConstants.isAoaDevice(initialDevice)) {
              callbacks.onAoaLog(
                LogCategory.P2P,
                "Target device already in AOA mode (${String.format("0x%04X:0x%04X", initialDevice.vendorId, initialDevice.productId)})"
              )
              initialDevice
            } else {
              switchToAoaAndWait(mgr, initialDevice) ?: return@launch
            }

          if (!isActive || isClosed.get()) return@launch
          if (!ensurePermission(mgr, aoaDevice)) {
            return@launch
          }

          openBulkStream(mgr, aoaDevice)
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          if (!isClosed.get()) {
            failStage(AoaStage.FAILED, "AOA_HOST_EXCEPTION", "AOA Host 异常: ${e.message}")
          }
        }
      }
  }

  private suspend fun ensurePermission(mgr: UsbManager, device: UsbDevice): Boolean {
    if (mgr.hasPermission(device)) return true
    callbacks.onAoaStageChanged(AoaStage.WAITING_PERMISSION, UsbPhysicalRole.HOST)
    callbacks.onAoaLog(
      LogCategory.P2P,
      "Requesting USB Host permission for ${device.deviceName} (${String.format("0x%04X:0x%04X", device.vendorId, device.productId)})"
    )
    val deferred = CompletableDeferred<Boolean>()
    permissionTargetDeviceName = device.deviceName
    permissionDeferred = deferred

    val pi =
      AoaConstants.createPermissionPendingIntent(
        appContext,
        AoaConstants.ACTION_USB_PERMISSION_HOST,
        101
      )
    mgr.requestPermission(device, pi)

    val granted = withTimeoutOrNull(30_000L) { deferred.await() } ?: mgr.hasPermission(device)
    permissionDeferred = null
    permissionTargetDeviceName = null
    if (!granted || !mgr.hasPermission(device)) {
      failStage(
        AoaStage.PERMISSION_DENIED,
        "USB_PERMISSION_DENIED",
        "用户拒绝或未完成 USB 设备授权 (${device.deviceName})"
      )
      return false
    }
    return true
  }

  private suspend fun switchToAoaAndWait(mgr: UsbManager, device: UsbDevice): UsbDevice? {
    callbacks.onAoaStageChanged(AoaStage.CHECKING_AOA_PROTOCOL, UsbPhysicalRole.HOST)
    val conn = mgr.openDevice(device)
    if (conn == null) {
      failStage(
        AoaStage.FAILED,
        "USB_OPEN_FAILED",
        "无法打开 USB 设备 (${device.deviceName})，可能被系统功能占用或供电不足"
      )
      return null
    }

    try {
      val protoBuf = ByteArray(2)
      val protoRet =
        conn.controlTransfer(
          AoaConstants.USB_REQ_IN_VENDOR,
          AoaConstants.AOA_GET_PROTOCOL,
          0,
          0,
          protoBuf,
          protoBuf.size,
          AoaConstants.AOA_CONTROL_TIMEOUT_MS
        )
      if (protoRet < 2) {
        failStage(
          AoaStage.FAILED,
          "AOA_GET_PROTOCOL_FAILED",
          "AOA GET_PROTOCOL (51) 返回 $protoRet：对端设备未处于可协商的 Android Accessory 目标状态（或当前仅处于充电/非开放接口模式）"
        )
        return null
      }
      val protocolVersion =
        (protoBuf[0].toInt() and 0xFF) or ((protoBuf[1].toInt() and 0xFF) shl 8)
      callbacks.onAoaLog(LogCategory.P2P, "AOA GET_PROTOCOL version=$protocolVersion")
      if (protocolVersion < 1) {
        failStage(
          AoaStage.FAILED,
          "AOA_UNSUPPORTED_VERSION",
          "对端返回的 AOA 协议版本不受支持: $protocolVersion"
        )
        return null
      }

      callbacks.onAoaStageChanged(AoaStage.SENDING_AOA_IDENTITY, UsbPhysicalRole.HOST)
      for ((index, value) in AoaConstants.identityStrings()) {
        val nulBytes = (value + "\u0000").toByteArray(Charsets.UTF_8)
        val ret =
          conn.controlTransfer(
            AoaConstants.USB_REQ_OUT_VENDOR,
            AoaConstants.AOA_SEND_STRING,
            0,
            index,
            nulBytes,
            nulBytes.size,
            AoaConstants.AOA_CONTROL_TIMEOUT_MS
          )
        if (ret < 0) {
          failStage(
            AoaStage.FAILED,
            "AOA_SEND_STRING_FAILED",
            "AOA SEND_STRING (52) index=$index 失败 (ret=$ret)"
          )
          return null
        }
      }

      val startRet =
        conn.controlTransfer(
          AoaConstants.USB_REQ_OUT_VENDOR,
          AoaConstants.AOA_START,
          0,
          0,
          null,
          0,
          AoaConstants.AOA_CONTROL_TIMEOUT_MS
        )
      if (startRet < 0) {
        failStage(
          AoaStage.FAILED,
          "AOA_START_FAILED",
          "AOA START (53) 失败 (ret=$startRet)"
        )
        return null
      }
      callbacks.onAoaLog(
        LogCategory.P2P,
        "AOA START (53) accepted; awaiting real USB re-enumeration (0x18D1:0x2D00..0x2D05)..."
      )
    } finally {
      runCatching { conn.close() }
    }

    callbacks.onAoaStageChanged(AoaStage.WAITING_REENUMERATION, UsbPhysicalRole.HOST)
    val deferred = CompletableDeferred<UsbDevice>()
    reenumDeferred = deferred

    val deadline = System.currentTimeMillis() + AoaConstants.AOA_REENUM_TIMEOUT_MS
    var found: UsbDevice? = null
    while (System.currentTimeMillis() < deadline && !isClosed.get()) {
      val immediate = mgr.deviceList.values.firstOrNull { AoaConstants.isAoaDevice(it) }
      if (immediate != null) {
        found = immediate
        break
      }
      val awaited = withTimeoutOrNull(350L) { deferred.await() }
      if (awaited != null && AoaConstants.isAoaDevice(awaited)) {
        found = awaited
        break
      }
    }
    reenumDeferred = null

    if (found == null) {
      failStage(
        AoaStage.FAILED,
        "AOA_REENUMERATION_TIMEOUT",
        "发送 AOA START 后 8 秒内未观察到对端重枚举为 0x18D1:0x2D00/0x2D01（该组合可能不支持 Android-to-Android AOA 或总线供电/角色被系统重置）"
      )
      return null
    }
    callbacks.onAoaProbeRefreshRequested()
    return found
  }

  private fun openBulkStream(mgr: UsbManager, aoaDevice: UsbDevice) {
    callbacks.onAoaStageChanged(AoaStage.OPENING_CHANNEL, UsbPhysicalRole.HOST)
    val endpointTriple = AoaConstants.findBulkEndpoints(aoaDevice)
    if (endpointTriple == null) {
      failStage(
        AoaStage.FAILED,
        "AOA_NO_BULK_ENDPOINTS",
        "重枚举设备 ${aoaDevice.deviceName} 未暴露成对 Bulk IN/OUT 端点"
      )
      return
    }
    val (intf, bulkIn, bulkOut) = endpointTriple
    val conn = mgr.openDevice(aoaDevice)
    if (conn == null) {
      failStage(
        AoaStage.FAILED,
        "AOA_OPEN_FAILED",
        "无法打开 AOA 设备 ${aoaDevice.deviceName}"
      )
      return
    }
    if (!conn.claimInterface(intf, true)) {
      runCatching { conn.close() }
      failStage(
        AoaStage.FAILED,
        "AOA_CLAIM_INTERFACE_FAILED",
        "claimInterface(${intf.id}) 失败"
      )
      return
    }

    activeConnection = conn
    activeInterface = intf
    activeDeviceName = aoaDevice.deviceName
    inEndpoint = bulkIn
    outEndpoint = bulkOut
    lastInboundActivityMs = System.currentTimeMillis()

    val detail =
      "USB Host AOA (${String.format("0x%04X:0x%04X", aoaDevice.vendorId, aoaDevice.productId)}, iface=${intf.id})"
    callbacks.onAoaLog(LogCategory.SOCK, "Opened $detail")
    callbacks.onAoaStageChanged(AoaStage.STREAM_READY, UsbPhysicalRole.HOST)
    callbacks.onAoaStreamConnected(UsbPhysicalRole.HOST, detail)

    startHeartbeat(conn)
    startBulkReader(mgr, aoaDevice, conn, bulkIn)
  }

  private fun startBulkReader(
    mgr: UsbManager,
    device: UsbDevice,
    conn: UsbDeviceConnection,
    bulkIn: UsbEndpoint
  ) {
    readerJob?.cancel()
    readerJob =
      scope.launch(Dispatchers.IO) {
        val reader = LineFrameReader(ProtocolConstants.MAX_FRAME_BYTES)
        val packetSize = AoaConstants.AOA_PACKET_BUFFER_BYTES
        val buffer = ByteArray(packetSize)
        var reason = "AOA Host stream closed"
        try {
          while (isActive && !isClosed.get() && activeConnection === conn) {
            val read = conn.bulkTransfer(bulkIn, buffer, buffer.size, 300)
            if (read > 0) {
              lastInboundActivityMs = System.currentTimeMillis()
              for (event in reader.feed(buffer, read)) {
                when (event) {
                  is LineFrameReader.FrameEvent.Line -> callbacks.onAoaLineReceived(event.text)
                  is LineFrameReader.FrameEvent.OversizedError -> {
                    callbacks.onAoaError("FRAME_TOO_LARGE", "Incoming USB frame exceeded 16 KiB")
                    reason = "Oversized USB frame"
                    return@launch
                  }
                }
              }
            } else if (read < 0) {
              // bulkTransfer returns -1 both on timeout and on unplug/error
              if (!mgr.deviceList.containsKey(device.deviceName)) {
                reason = "USB device detached from deviceList"
                break
              }
            }
          }
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          if (!isClosed.get()) {
            reason = e.message ?: "AOA Host bulk read exception"
          }
        } finally {
          if (!isClosed.get()) {
            stopInternal(notifyDisconnect = true, reason = reason)
          }
        }
      }
  }

  private fun startHeartbeat(conn: UsbDeviceConnection) {
    heartbeatJob?.cancel()
    heartbeatJob =
      scope.launch(Dispatchers.IO) {
        while (isActive && !isClosed.get() && activeConnection === conn) {
          delay(ProtocolConstants.HEARTBEAT_INTERVAL_MS)
          if (isClosed.get() || activeConnection !== conn) break

          val sessionId = activeSessionIdProvider()
          if (sessionId.isNotBlank()) {
            sendRawLine(
              ProtocolCodec.encodeLine(
                ProtocolMessage.Ping(sessionId = sessionId, messageId = UUID.randomUUID().toString())
              )
            )
          }

          val idleMs = System.currentTimeMillis() - lastInboundActivityMs
          if (idleMs > ProtocolConstants.HEARTBEAT_TIMEOUT_MS) {
            callbacks.onAoaLog(LogCategory.ERR, "AOA Host heartbeat timeout (${idleMs}ms)")
            callbacks.onAoaError("HEARTBEAT_TIMEOUT", "USB AOA 连续 3 次心跳超时 (6s)")
            stopInternal(notifyDisconnect = true, reason = "USB AOA 心跳超时")
            break
          }
        }
      }
  }

  suspend fun sendMessage(message: ProtocolMessage): Boolean {
    return sendRawLine(ProtocolCodec.encodeLine(message))
  }

  suspend fun sendRawLine(lineWithNewline: String): Boolean {
    val line = if (lineWithNewline.endsWith("\n")) lineWithNewline else "$lineWithNewline\n"
    val bytes = line.toByteArray(Charsets.UTF_8)
    if (bytes.size > ProtocolConstants.MAX_FRAME_BYTES + 1) {
      callbacks.onAoaError("OUTBOUND_FRAME_TOO_LARGE", "Outbound USB frame exceeded 16 KiB")
      return false
    }
    return withContext(Dispatchers.IO) {
      writeMutex.withLock {
        val conn = activeConnection
        val ep = outEndpoint
        if (conn == null || ep == null || isClosed.get()) {
          false
        } else {
          var offset = 0
          while (offset < bytes.size) {
            val len = bytes.size - offset
            val written = conn.bulkTransfer(ep, bytes, offset, len, AoaConstants.AOA_CONTROL_TIMEOUT_MS)
            if (written <= 0) {
              callbacks.onAoaLog(LogCategory.ERR, "AOA bulkTransfer write failed: ret=$written")
              return@withLock false
            }
            offset += written
          }
          true
        }
      }
    }
  }

  private fun failStage(stage: AoaStage, code: String, message: String) {
    callbacks.onAoaLog(LogCategory.ERR, "[$code] $message")
    callbacks.onAoaStageChanged(stage, UsbPhysicalRole.NONE)
    callbacks.onAoaError(code, message)
  }

  fun isStreamActive(): Boolean = !isClosed.get() && activeConnection != null

  fun stop() {
    stopInternal(notifyDisconnect = false, reason = "Stopped by user")
  }

  private fun stopInternal(notifyDisconnect: Boolean, reason: String) {
    val wasClosed = isClosed.getAndSet(true)
    connectJob?.cancel()
    connectJob = null
    readerJob?.cancel()
    readerJob = null
    heartbeatJob?.cancel()
    heartbeatJob = null
    permissionDeferred?.cancel()
    permissionDeferred = null
    reenumDeferred?.cancel()
    reenumDeferred = null

    val conn = activeConnection
    val intf = activeInterface
    activeConnection = null
    activeInterface = null
    activeDeviceName = null
    inEndpoint = null
    outEndpoint = null

    if (conn != null) {
      scope.launch(Dispatchers.IO + NonCancellable) {
        if (intf != null) {
          runCatching { conn.releaseInterface(intf) }
        }
        runCatching { conn.close() }
      }
    }
    if (notifyDisconnect && !wasClosed) {
      callbacks.onAoaDisconnected(reason)
    }
  }
}
