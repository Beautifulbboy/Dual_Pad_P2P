package com.example.p2p.model

enum class DeviceRole(val wireValue: String, val labelZh: String) {
  CONTROLLER("controller", "主控端"),
  DISPLAY("display", "展示端");

  companion object {
    fun fromWire(value: String?): DeviceRole? =
      entries.firstOrNull { it.wireValue.equals(value, ignoreCase = true) }
  }
}

enum class ConnectionPhase(val labelZh: String) {
  IDLE("空闲"),
  DISCOVERING("正在搜索设备"),
  WAITING("等待连接"),
  CONNECTING("正在发起 P2P 连接"),
  GROUP_FORMED("已组网，准备建立通道"),
  SOCKET_CONNECTING("正在连接 TCP Socket"),
  HANDSHAKING("正在执行协议握手"),
  READY("已连接"),
  DISCONNECTED("连接中断"),
  ERROR("连接异常")
}

enum class ImageId(val code: String) {
  A("A"),
  B("B"),
  C("C");

  companion object {
    fun fromCode(code: String?): ImageId? =
      entries.firstOrNull { it.code.equals(code, ignoreCase = false) }
  }
}

enum class DiscoverySource(val label: String) {
  DNS_SD("DNS-SD"),
  PEER_FALLBACK("P2P 备用扫描")
}

data class DiscoveredDevice(
  val deviceAddress: String,
  val displayName: String,
  val role: String?,
  val version: Int?,
  val instanceId: String?,
  val source: DiscoverySource,
  val p2pStatus: Int,
  val lastSeenMs: Long
)

data class SupportInfo(
  val wifiDirectSupported: Boolean,
  val wifiEnabled: Boolean,
  val p2pEnabled: Boolean?,
  val hasRequiredPermissions: Boolean,
  val missingPermissions: List<String>,
  val locationRequired: Boolean,
  val locationEnabled: Boolean,
  val sdkInt: Int,
  val targetSdk: Int
) {
  val isReadyForP2p: Boolean
    get() =
      wifiDirectSupported &&
        wifiEnabled &&
        (p2pEnabled != false) &&
        hasRequiredPermissions &&
        (!locationRequired || locationEnabled)
}

data class GroupNetworkInfo(
  val groupFormed: Boolean,
  val isGroupOwner: Boolean,
  val groupOwnerAddress: String?,
  val interfaceName: String?,
  val networkName: String?
)

data class ConnectionState(
  val phase: ConnectionPhase = ConnectionPhase.IDLE,
  val role: DeviceRole? = null,
  val localDeviceName: String = "",
  val peerName: String? = null,
  val peerAddress: String? = null,
  val sessionId: String? = null,
  val groupInfo: GroupNetworkInfo? = null,
  val socketConnected: Boolean = false,
  val lastError: String? = null
)

enum class LogCategory(val tag: String) {
  DISC("DISC"),
  P2P("P2P"),
  SOCK("SOCK"),
  PROTO("PROTO"),
  SESSION("SESSION"),
  ERR("ERR")
}

data class LogEntry(
  val id: Long,
  val timestampMs: Long,
  val category: LogCategory,
  val message: String
)

enum class AckStatus(val labelZh: String) {
  NONE("未发送"),
  PENDING("等待展示端确认…"),
  RETRYING("超时重试中…"),
  DISPLAYED("已确认显示"),
  FAILED("确认失败/超时")
}

data class DisplayedImageCommand(
  val sessionId: String,
  val messageId: String,
  val seq: Long,
  val imageId: ImageId,
  val receivedAtMs: Long
)

enum class TransportMode(val wireValue: String, val labelZh: String) {
  WIFI_DIRECT("wifi_direct", "Wi-Fi Direct 无线直连"),
  ETHERNET("ethernet", "有线 Ethernet (TCP)"),
  USB_AOA("usb_aoa", "USB 数据线直连 (AOA)")
}

data class ControllerTelemetry(
  val targetImageId: ImageId? = null,
  val lastSentSeq: Long = 0L,
  val lastSentMessageId: String? = null,
  val lastSentAtMs: Long? = null,
  val ackStatus: AckStatus = AckStatus.NONE,
  val lastAckedImageId: ImageId? = null,
  val lastAckedSeq: Long = 0L,
  val lastRttMs: Long? = null,
  val rttSamplesMs: List<Long> = emptyList(),
  val totalCommandsSent: Int = 0,
  val totalAcksReceived: Int = 0
) {
  val averageRttMs: Long?
    get() = if (rttSamplesMs.isEmpty()) null else rttSamplesMs.sum() / rttSamplesMs.size

  val medianRttMs: Long?
    get() {
      if (rttSamplesMs.isEmpty()) return null
      val sorted = rttSamplesMs.sorted()
      return sorted[sorted.size / 2]
    }

  val p95RttMs: Long?
    get() {
      if (rttSamplesMs.isEmpty()) return null
      val sorted = rttSamplesMs.sorted()
      val index = ((sorted.size * 0.95).toInt()).coerceIn(0, sorted.lastIndex)
      return sorted[index]
    }

  val maxRttMs: Long?
    get() = rttSamplesMs.maxOrNull()
}

sealed interface P2pEvent {
  data class PeersUpdated(val peers: List<DiscoveredDevice>) : P2pEvent
  data class ConnectionStateChanged(val state: ConnectionState) : P2pEvent
  data class MessageReceived(val rawJson: String) : P2pEvent
  data class ImageCommandApplied(val command: DisplayedImageCommand) : P2pEvent
  data class ErrorOccurred(val code: String, val message: String) : P2pEvent
  data class LogAppended(val entry: LogEntry) : P2pEvent
}
