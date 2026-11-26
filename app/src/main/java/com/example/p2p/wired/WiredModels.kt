package com.example.p2p.wired

import com.example.p2p.model.DeviceRole
import com.example.p2p.model.TransportMode
import com.example.p2p.protocol.ProtocolConstants

/**
 * Unified transport states matching Section 5 of the wired PoC specification.
 */
enum class UnifiedTransportState(val wireValue: String, val labelZh: String) {
  IDLE("idle", "空闲"),
  DETECTING("detecting", "正在探测链路/设备"),
  PERMISSION_REQUIRED("permission_required", "需要系统权限/USB授权"),
  CONNECTING("connecting", "正在建立通道"),
  HANDSHAKING("handshaking", "正在执行 HELLO 握手"),
  CONNECTED("connected", "已连接"),
  RECONNECTING("reconnecting", "正在自动重连"),
  DISCONNECTED("disconnected", "连接已断开"),
  UNSUPPORTED("unsupported", "当前设备/环境不支持"),
  ERROR("error", "连接异常")
}

data class EthernetAddressInfo(
  val ipv4: String,
  val prefixLength: Int
) {
  val cidr: String
    get() = "$ipv4/$prefixLength"
}

data class EthernetLinkSnapshot(
  val available: Boolean = false,
  val interfaceName: String? = null,
  val ipv4Addresses: List<EthernetAddressInfo> = emptyList(),
  val routesSummary: String? = null,
  val hasInternetCapability: Boolean = false,
  val networkHandle: Long? = null
) {
  val primaryIpv4: String?
    get() = ipv4Addresses.firstOrNull()?.ipv4

  val hasUsableIpv4: Boolean
    get() = available && ipv4Addresses.isNotEmpty()
}

data class EthernetPeer(
  val serviceName: String,
  val displayName: String,
  val hostIp: String,
  val port: Int,
  val role: String? = null,
  val version: Int? = null,
  val instanceId: String? = null
)

enum class UsbPhysicalRole(val labelZh: String) {
  NONE("未确立"),
  HOST("USB Host (控制端供电/枚举)"),
  ACCESSORY("USB Accessory (外设模式)")
}

enum class AoaStage(val labelZh: String) {
  IDLE("未启动"),
  PROBING("正在探测 USB 接口与角色"),
  WAITING_PERMISSION("等待用户确认系统 USB 授权弹窗"),
  PERMISSION_DENIED("USB 授权被拒绝"),
  CHECKING_AOA_PROTOCOL("正在发送 AOA GET_PROTOCOL (51)"),
  SENDING_AOA_IDENTITY("正在发送 AOA SEND_STRING (52) 与 START (53)"),
  WAITING_REENUMERATION("等待对端重枚举为 AOA 模式 (0x18D1:0x2D00/2D01)"),
  OPENING_CHANNEL("正在打开 USB Bulk / Accessory 数据通道"),
  STREAM_READY("USB 字节流通道就绪，等待 HELLO 握手"),
  FAILED("AOA 握手/通道阶段失败")
}

data class ProbedUsbDevice(
  val deviceName: String,
  val vendorId: Int,
  val productId: Int,
  val productName: String?,
  val manufacturerName: String?,
  val deviceClass: Int,
  val interfaceCount: Int,
  val hasBulkEndpoints: Boolean,
  val isAoaDevice: Boolean,
  val hasPermission: Boolean
) {
  val vidPidHex: String
    get() = String.format("0x%04X:0x%04X", vendorId, productId)
}

data class ProbedUsbAccessory(
  val key: String,
  val manufacturer: String?,
  val model: String?,
  val description: String?,
  val version: String?,
  val matchesAppFilter: Boolean,
  val hasPermission: Boolean
)

data class UsbProbeReport(
  val hasUsbHostFeature: Boolean = false,
  val hasUsbAccessoryFeature: Boolean = false,
  val devices: List<ProbedUsbDevice> = emptyList(),
  val accessories: List<ProbedUsbAccessory> = emptyList(),
  val timestampMs: Long = 0L
)

data class WiredConnectionState(
  val mode: TransportMode = TransportMode.ETHERNET,
  val state: UnifiedTransportState = UnifiedTransportState.IDLE,
  val role: DeviceRole? = null,
  val localDeviceName: String = "",
  val peerName: String? = null,
  val remoteEndpointLabel: String? = null,
  val sessionId: String? = null,
  val transportRoleLabel: String = "未建立",
  val ethernetLink: EthernetLinkSnapshot = EthernetLinkSnapshot(),
  val targetIp: String = "",
  val targetPort: Int = ProtocolConstants.SERVICE_PORT,
  val nsdStatus: String = "未启动",
  val usbPhysicalRole: UsbPhysicalRole = UsbPhysicalRole.NONE,
  val aoaStage: AoaStage = AoaStage.IDLE,
  val usbProbeReport: UsbProbeReport = UsbProbeReport(),
  val linkConnected: Boolean = false,
  val reconnectAttempt: Int = 0,
  val lastError: String? = null
)
