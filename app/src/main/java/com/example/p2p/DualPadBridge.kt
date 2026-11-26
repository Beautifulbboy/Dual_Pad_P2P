package com.example.p2p

import com.example.p2p.model.ConnectionState
import com.example.p2p.model.P2pEvent
import com.example.p2p.model.SupportInfo
import kotlinx.coroutines.flow.SharedFlow

/**
 * Clean decoupling boundary for P2P communication, modeled to match the
 * uni-app UTS / Android Native Plugin DualPadBridge contract.
 */
interface DualPadBridge {
  val events: SharedFlow<P2pEvent>

  fun checkSupport(): SupportInfo
  suspend fun startWaiting()
  suspend fun startDiscovery()
  suspend fun stopDiscovery()
  suspend fun connect(deviceId: String)
  suspend fun disconnect()
  suspend fun send(message: String): Boolean
  fun getConnectionState(): ConnectionState
}
