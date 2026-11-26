package com.example.p2p.transport

import com.example.p2p.model.DeviceRole
import com.example.p2p.model.LogEntry
import com.example.p2p.model.TransportMode
import com.example.p2p.protocol.ProtocolConstants
import com.example.p2p.wired.UnifiedTransportState
import kotlinx.coroutines.flow.SharedFlow

data class TransportOptions(
  val mode: TransportMode,
  val role: DeviceRole,
  val deviceName: String,
  val protocolVersion: Int = ProtocolConstants.PROTOCOL_VERSION,
  val listenPort: Int = ProtocolConstants.SERVICE_PORT,
  val targetHost: String? = null,
  val targetPort: Int = ProtocolConstants.SERVICE_PORT,
  val autoDiscover: Boolean = true
)

sealed interface ConnectionTarget {
  data class EthernetEndpoint(val host: String, val port: Int = ProtocolConstants.SERVICE_PORT) :
    ConnectionTarget

  data class UsbHostDevice(val deviceName: String) : ConnectionTarget
  data class UsbAccessoryTarget(val key: String) : ConnectionTarget
}

sealed interface TransportEvent {
  data class StateChanged(val state: UnifiedTransportState, val detail: String? = null) :
    TransportEvent

  data class LineReceived(val line: String) : TransportEvent
  data class ErrorOccurred(val code: String, val message: String) : TransportEvent
  data class LogAppended(val entry: LogEntry) : TransportEvent
}

/**
 * Unified transport contract aligning the Android native layer with the
 * uni-app UTS km-wired-transport plugin API.
 */
interface DualPadTransport {
  val mode: TransportMode
  val events: SharedFlow<TransportEvent>

  suspend fun start(options: TransportOptions)
  suspend fun connect(target: ConnectionTarget)
  suspend fun sendMessage(message: String): Boolean
  suspend fun disconnect()
  fun getState(): UnifiedTransportState
  fun dispose()
}
