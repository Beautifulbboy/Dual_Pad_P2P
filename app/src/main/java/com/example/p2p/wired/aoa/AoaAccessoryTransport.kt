package com.example.p2p.wired.aoa

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbAccessory
import android.hardware.usb.UsbManager
import android.os.ParcelFileDescriptor
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import com.example.p2p.model.LogCategory
import com.example.p2p.protocol.ProtocolCodec
import com.example.p2p.protocol.ProtocolConstants
import com.example.p2p.protocol.ProtocolMessage
import com.example.p2p.transport.LineFrameReader
import com.example.p2p.wired.AoaStage
import com.example.p2p.wired.UsbPhysicalRole
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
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

/**
 * Implements AOSP Android Open Accessory (AOA 1.0) Accessory side using
 * UsbManager.openAccessory() + ParcelFileDescriptor streams on Dispatchers.IO.
 */
class AoaAccessoryTransport(
  context: Context,
  private val scope: CoroutineScope,
  private val callbacks: AoaTransportCallbacks
) {
  private val appContext = context.applicationContext
  private val usbManager = appContext.getSystemService(Context.USB_SERVICE) as? UsbManager
  private val writeMutex = Mutex()
  private val isClosed = AtomicBoolean(true)

  @Volatile private var receiverRegistered = false
  @Volatile private var activeAccessory: UsbAccessory? = null
  @Volatile private var fileDescriptor: ParcelFileDescriptor? = null
  @Volatile private var inputStream: FileInputStream? = null
  @Volatile private var outputStream: FileOutputStream? = null
  @Volatile private var lastInboundActivityMs: Long = 0L
  @Volatile private var activeSessionIdProvider: () -> String = { "" }

  private var openJob: Job? = null
  private var readerJob: Job? = null
  private var heartbeatJob: Job? = null
  @Volatile private var permissionDeferred: CompletableDeferred<Boolean>? = null

  private val accessoryReceiver =
    object : BroadcastReceiver() {
      override fun onReceive(ctx: Context, intent: Intent) {
        when (intent.action) {
          AoaConstants.ACTION_USB_PERMISSION_ACCESSORY -> {
            val acc =
              IntentCompat.getParcelableExtra(
                intent,
                UsbManager.EXTRA_ACCESSORY,
                UsbAccessory::class.java
              )
            val extraGranted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
            val verifiedGranted =
              acc != null && extraGranted && (usbManager?.hasPermission(acc) == true)
            callbacks.onAoaLog(
              LogCategory.P2P,
              "USB Accessory permission result: acc=${acc?.model} granted=$verifiedGranted"
            )
            permissionDeferred?.complete(verifiedGranted)
            callbacks.onAoaProbeRefreshRequested()
          }

          UsbManager.ACTION_USB_ACCESSORY_ATTACHED -> {
            val acc =
              IntentCompat.getParcelableExtra(
                intent,
                UsbManager.EXTRA_ACCESSORY,
                UsbAccessory::class.java
              )
            callbacks.onAoaLog(
              LogCategory.P2P,
              "USB_ACCESSORY_ATTACHED: ${acc?.manufacturer}/${acc?.model}"
            )
            callbacks.onAoaProbeRefreshRequested()
          }

          UsbManager.ACTION_USB_ACCESSORY_DETACHED -> {
            val acc =
              IntentCompat.getParcelableExtra(
                intent,
                UsbManager.EXTRA_ACCESSORY,
                UsbAccessory::class.java
              )
            callbacks.onAoaLog(
              LogCategory.P2P,
              "USB_ACCESSORY_DETACHED: ${acc?.manufacturer}/${acc?.model}"
            )
            if (!isClosed.get() && (activeAccessory == null || acc == activeAccessory || acc?.model == activeAccessory?.model)) {
              stopInternal(notifyDisconnect = true, reason = "USB Accessory 已断开/拔线")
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
        addAction(AoaConstants.ACTION_USB_PERMISSION_ACCESSORY)
        addAction(UsbManager.ACTION_USB_ACCESSORY_ATTACHED)
        addAction(UsbManager.ACTION_USB_ACCESSORY_DETACHED)
      }
    ContextCompat.registerReceiver(appContext, accessoryReceiver, filter, ContextCompat.RECEIVER_EXPORTED)
    receiverRegistered = true
  }

  fun unregisterReceiver() {
    if (!receiverRegistered) return
    runCatching { appContext.unregisterReceiver(accessoryReceiver) }
    receiverRegistered = false
  }

  fun openAccessory(
    targetAccessory: UsbAccessory? = null,
    sessionIdProvider: () -> String
  ) {
    val mgr = usbManager
    if (mgr == null) {
      callbacks.onAoaStageChanged(AoaStage.FAILED, UsbPhysicalRole.NONE)
      callbacks.onAoaError("USB_UNAVAILABLE", "系统 UsbManager 不可用")
      return
    }
    registerReceiver()
    stopInternal(notifyDisconnect = false, reason = "Restarting AOA accessory")
    isClosed.set(false)
    activeSessionIdProvider = sessionIdProvider

    openJob =
      scope.launch(Dispatchers.IO) {
        try {
          val accessory =
            targetAccessory
              ?: mgr.accessoryList?.firstOrNull {
                it.manufacturer == AoaConstants.MANUFACTURER && it.model == AoaConstants.MODEL
              }
              ?: mgr.accessoryList?.firstOrNull()

          if (accessory == null) {
            failStage(
              AoaStage.FAILED,
              "NO_USB_ACCESSORY",
              "getAccessoryList() 为空：对端尚未通过 AOA START 将本机切换为 Accessory 模式"
            )
            return@launch
          }

          if (!mgr.hasPermission(accessory)) {
            callbacks.onAoaStageChanged(AoaStage.WAITING_PERMISSION, UsbPhysicalRole.ACCESSORY)
            callbacks.onAoaLog(
              LogCategory.P2P,
              "Requesting USB Accessory permission for ${accessory.manufacturer}/${accessory.model}"
            )
            val deferred = CompletableDeferred<Boolean>()
            permissionDeferred = deferred
            val pi =
              AoaConstants.createPermissionPendingIntent(
                appContext,
                AoaConstants.ACTION_USB_PERMISSION_ACCESSORY,
                102
              )
            mgr.requestPermission(accessory, pi)

            val granted =
              withTimeoutOrNull(30_000L) { deferred.await() } ?: mgr.hasPermission(accessory)
            permissionDeferred = null
            if (!granted || !mgr.hasPermission(accessory)) {
              failStage(
                AoaStage.PERMISSION_DENIED,
                "USB_ACCESSORY_PERMISSION_DENIED",
                "用户拒绝或未完成 USB Accessory 授权"
              )
              return@launch
            }
          }

          callbacks.onAoaStageChanged(AoaStage.OPENING_CHANNEL, UsbPhysicalRole.ACCESSORY)
          val pfd = mgr.openAccessory(accessory)
          if (pfd == null) {
            failStage(
              AoaStage.FAILED,
              "OPEN_ACCESSORY_FAILED",
              "UsbManager.openAccessory() 返回 null（可能已关闭、被另一进程占用或未保持附件连接）"
            )
            return@launch
          }

          val fd = pfd.fileDescriptor
          val inStream = FileInputStream(fd)
          val outStream = FileOutputStream(fd)

          activeAccessory = accessory
          fileDescriptor = pfd
          inputStream = inStream
          outputStream = outStream
          lastInboundActivityMs = System.currentTimeMillis()

          val detail =
            "USB Accessory (${accessory.manufacturer ?: "?"}/${accessory.model ?: "?"})"
          callbacks.onAoaLog(LogCategory.SOCK, "Opened $detail")
          callbacks.onAoaStageChanged(AoaStage.STREAM_READY, UsbPhysicalRole.ACCESSORY)
          callbacks.onAoaStreamConnected(UsbPhysicalRole.ACCESSORY, detail)

          startHeartbeat(pfd)
          startReader(pfd, inStream)
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          if (!isClosed.get()) {
            failStage(AoaStage.FAILED, "AOA_ACCESSORY_EXCEPTION", "AOA Accessory 异常: ${e.message}")
          }
        }
      }
  }

  private fun startReader(pfd: ParcelFileDescriptor, inStream: FileInputStream) {
    readerJob?.cancel()
    readerJob =
      scope.launch(Dispatchers.IO) {
        val reader = LineFrameReader(ProtocolConstants.MAX_FRAME_BYTES)
        val buffer = ByteArray(AoaConstants.AOA_PACKET_BUFFER_BYTES)
        var reason = "USB Accessory stream closed"
        try {
          while (isActive && !isClosed.get() && fileDescriptor === pfd) {
            val read = inStream.read(buffer)
            if (read == -1) {
              reason = "EOF on USB Accessory fd"
              break
            }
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
            }
          }
        } catch (e: IOException) {
          if (!isClosed.get()) {
            reason = e.message ?: "USB Accessory read IOException"
          }
        } finally {
          if (!isClosed.get()) {
            stopInternal(notifyDisconnect = true, reason = reason)
          }
        }
      }
  }

  private fun startHeartbeat(pfd: ParcelFileDescriptor) {
    heartbeatJob?.cancel()
    heartbeatJob =
      scope.launch(Dispatchers.IO) {
        while (isActive && !isClosed.get() && fileDescriptor === pfd) {
          delay(ProtocolConstants.HEARTBEAT_INTERVAL_MS)
          if (isClosed.get() || fileDescriptor !== pfd) break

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
            callbacks.onAoaLog(LogCategory.ERR, "AOA Accessory heartbeat timeout (${idleMs}ms)")
            callbacks.onAoaError("HEARTBEAT_TIMEOUT", "USB Accessory 连续 3 次心跳超时 (6s)")
            stopInternal(notifyDisconnect = true, reason = "USB Accessory 心跳超时")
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
        val out = outputStream
        if (out == null || isClosed.get()) {
          false
        } else {
          try {
            out.write(bytes)
            out.flush()
            true
          } catch (e: IOException) {
            callbacks.onAoaLog(LogCategory.ERR, "AOA Accessory write failed: ${e.message}")
            false
          }
        }
      }
    }
  }

  private fun failStage(stage: AoaStage, code: String, message: String) {
    callbacks.onAoaLog(LogCategory.ERR, "[$code] $message")
    callbacks.onAoaStageChanged(stage, UsbPhysicalRole.NONE)
    callbacks.onAoaError(code, message)
  }

  fun isStreamActive(): Boolean = !isClosed.get() && fileDescriptor != null

  fun stop() {
    stopInternal(notifyDisconnect = false, reason = "Stopped by user")
  }

  private fun stopInternal(notifyDisconnect: Boolean, reason: String) {
    val wasClosed = isClosed.getAndSet(true)
    openJob?.cancel()
    openJob = null
    readerJob?.cancel()
    readerJob = null
    heartbeatJob?.cancel()
    heartbeatJob = null
    permissionDeferred?.cancel()
    permissionDeferred = null

    val pfd = fileDescriptor
    val inStr = inputStream
    val outStr = outputStream
    activeAccessory = null
    fileDescriptor = null
    inputStream = null
    outputStream = null

    // Close ParcelFileDescriptor to immediately unblock any blocking FileInputStream.read()
    if (pfd != null || inStr != null || outStr != null) {
      scope.launch(Dispatchers.IO + NonCancellable) {
        runCatching { outStr?.close() }
        runCatching { inStr?.close() }
        runCatching { pfd?.close() }
      }
    }
    if (notifyDisconnect && !wasClosed) {
      callbacks.onAoaDisconnected(reason)
    }
  }
}
