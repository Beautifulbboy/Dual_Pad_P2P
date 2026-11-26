package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.p2p.DemoSession
import com.example.p2p.model.ConnectionState
import com.example.p2p.model.ControllerTelemetry
import com.example.p2p.model.DeviceRole
import com.example.p2p.model.DiscoveredDevice
import com.example.p2p.model.DisplayedImageCommand
import com.example.p2p.model.ImageId
import com.example.p2p.model.LogEntry
import com.example.p2p.model.SupportInfo
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class MainViewModel(application: Application) : AndroidViewModel(application) {
  private val session = DemoSession(application, viewModelScope)

  val supportInfo: StateFlow<SupportInfo> = session.supportInfo
  val connectionState: StateFlow<ConnectionState> = session.connectionState
  val discoveredPeers: StateFlow<List<DiscoveredDevice>> = session.discoveredPeers
  val telemetry: StateFlow<ControllerTelemetry> = session.telemetry
  val displayedCommand: StateFlow<DisplayedImageCommand?> = session.displayedCommand
  val logs: StateFlow<List<LogEntry>> = session.logs

  init {
    session.initialize()
  }

  fun refreshSystemStatus() {
    val info = session.refreshSupport()
    val state = session.connectionState.value
    if (state.role == com.example.p2p.model.DeviceRole.DISPLAY &&
      state.phase == com.example.p2p.model.ConnectionPhase.ERROR &&
      info.isReadyForP2p
    ) {
      viewModelScope.launch { session.startWaiting() }
    }
  }

  fun resetP2pState() {
    viewModelScope.launch { session.resetP2pState() }
  }

  fun updateLocalDeviceName(name: String) {
    session.setLocalDeviceName(name)
  }

  fun selectRole(role: DeviceRole, deviceName: String) {
    when (role) {
      DeviceRole.CONTROLLER -> session.enterController(deviceName)
      DeviceRole.DISPLAY -> session.enterDisplay(deviceName)
    }
  }

  fun exitRole() {
    session.exitRole()
  }

  fun startDnsSdDiscovery() {
    viewModelScope.launch { session.startDiscovery() }
  }

  fun startFallbackPeerDiscovery() {
    session.startFallbackPeerDiscovery()
  }

  fun stopDiscovery() {
    viewModelScope.launch { session.stopDiscovery() }
  }

  fun connectToPeer(deviceAddress: String) {
    viewModelScope.launch { session.connect(deviceAddress) }
  }

  fun cancelConnect() {
    session.cancelPendingConnect()
  }

  fun disconnect() {
    viewModelScope.launch { session.disconnect() }
  }

  fun reconnectController() {
    viewModelScope.launch { session.reconnectController() }
  }

  fun restartDisplayWaiting() {
    viewModelScope.launch { session.restartDisplayWaiting() }
  }

  fun sendShowImage(imageId: ImageId) {
    session.sendShowImage(imageId)
  }

  fun confirmImageDisplayed(command: DisplayedImageCommand) {
    session.confirmImageDisplayed(command)
  }

  fun clearLogs() {
    session.clearLogs()
  }

  override fun onCleared() {
    super.onCleared()
    session.release()
  }
}
