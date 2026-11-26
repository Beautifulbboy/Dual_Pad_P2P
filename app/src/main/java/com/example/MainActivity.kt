package com.example

import android.content.Intent
import android.hardware.usb.UsbAccessory
import android.hardware.usb.UsbManager
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.core.content.IntentCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.p2p.model.DeviceRole
import com.example.p2p.model.TransportMode
import com.example.p2p.wifi.P2pSystemChecker
import com.example.ui.ControllerScreen
import com.example.ui.DisplayScreen
import com.example.ui.HomeScreen
import com.example.ui.MainViewModel
import com.example.ui.WiredControllerScreen
import com.example.ui.WiredDisplayScreen
import com.example.ui.theme.DualPadTheme

class MainActivity : ComponentActivity() {
  private val viewModel: MainViewModel by viewModels()

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    handleUsbAccessoryIntent(intent)

    setContent {
      DualPadTheme {
        val selectedMode by viewModel.selectedMode.collectAsStateWithLifecycle()
        val supportInfo by viewModel.supportInfo.collectAsStateWithLifecycle()
        val connectionState by viewModel.connectionState.collectAsStateWithLifecycle()
        val peers by viewModel.discoveredPeers.collectAsStateWithLifecycle()
        val telemetry by viewModel.telemetry.collectAsStateWithLifecycle()
        val displayedCommand by viewModel.displayedCommand.collectAsStateWithLifecycle()
        val logs by viewModel.logs.collectAsStateWithLifecycle()

        val wiredState by viewModel.wiredState.collectAsStateWithLifecycle()
        val ethernetPeers by viewModel.ethernetPeers.collectAsStateWithLifecycle()
        val wiredTelemetry by viewModel.wiredTelemetry.collectAsStateWithLifecycle()
        val wiredDisplayedCommand by viewModel.wiredDisplayedCommand.collectAsStateWithLifecycle()
        val wiredLogs by viewModel.wiredLogs.collectAsStateWithLifecycle()

        val permissionLauncher =
          rememberLauncherForActivityResult(
            contract = ActivityResultContracts.RequestMultiplePermissions()
          ) {
            viewModel.refreshSystemStatus()
          }

        val lifecycleOwner = LocalLifecycleOwner.current
        DisposableEffect(lifecycleOwner) {
          val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
              viewModel.refreshSystemStatus()
            }
          }
          lifecycleOwner.lifecycle.addObserver(observer)
          onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }

        val requestP2pPermissions: () -> Unit = {
          permissionLauncher.launch(P2pSystemChecker.requiredPermissions().toTypedArray())
        }

        val openWifiSettings: () -> Unit = {
          startActivity(Intent(Settings.ACTION_WIFI_SETTINGS))
        }

        val openLocationSettings: () -> Unit = {
          startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
        }

        when (selectedMode) {
          TransportMode.WIFI_DIRECT -> {
            when (connectionState.role) {
              null -> {
                HomeScreen(
                  selectedMode = selectedMode,
                  onSelectMode = viewModel::selectMode,
                  deviceName = connectionState.localDeviceName,
                  onDeviceNameChange = viewModel::updateLocalDeviceName,
                  supportInfo = supportInfo,
                  wiredState = wiredState,
                  onSelectRole = { role ->
                    if (!supportInfo.hasRequiredPermissions) {
                      requestP2pPermissions()
                    }
                    viewModel.selectRole(role, connectionState.localDeviceName)
                  },
                  onRequestPermissions = requestP2pPermissions,
                  onOpenWifiSettings = openWifiSettings,
                  onOpenLocationSettings = openLocationSettings,
                  onRefreshSupport = viewModel::refreshSystemStatus,
                  onRefreshEthernetLink = viewModel::refreshEthernetLink,
                  onRefreshUsbProbe = viewModel::refreshUsbProbe
                )
              }
              DeviceRole.CONTROLLER -> {
                ControllerScreen(
                  connectionState = connectionState,
                  supportInfo = supportInfo,
                  peers = peers,
                  telemetry = telemetry,
                  logs = logs,
                  onBack = viewModel::exitRole,
                  onStartDnsSdDiscovery = viewModel::startDnsSdDiscovery,
                  onStartFallbackPeerDiscovery = viewModel::startFallbackPeerDiscovery,
                  onStopDiscovery = viewModel::stopDiscovery,
                  onConnectPeer = viewModel::connectToPeer,
                  onCancelConnect = viewModel::cancelConnect,
                  onDisconnect = viewModel::disconnect,
                  onReconnect = viewModel::reconnectController,
                  onResetP2p = viewModel::resetP2pState,
                  onSendImage = viewModel::sendShowImage,
                  onClearLogs = viewModel::clearLogs,
                  onRequestPermissions = requestP2pPermissions,
                  onOpenWifiSettings = openWifiSettings,
                  onOpenLocationSettings = openLocationSettings,
                  onRefreshSupport = viewModel::refreshSystemStatus
                )
              }
              DeviceRole.DISPLAY -> {
                DisplayScreen(
                  connectionState = connectionState,
                  supportInfo = supportInfo,
                  displayedCommand = displayedCommand,
                  logs = logs,
                  onExit = viewModel::exitRole,
                  onDisconnect = viewModel::disconnect,
                  onRestartWaiting = viewModel::restartDisplayWaiting,
                  onImageRendered = viewModel::confirmImageDisplayed,
                  onClearLogs = viewModel::clearLogs,
                  onRequestPermissions = requestP2pPermissions,
                  onOpenWifiSettings = openWifiSettings,
                  onOpenLocationSettings = openLocationSettings,
                  onRefreshSupport = viewModel::refreshSystemStatus
                )
              }
            }
          }

          TransportMode.ETHERNET,
          TransportMode.USB_AOA -> {
            when (wiredState.role) {
              null -> {
                HomeScreen(
                  selectedMode = selectedMode,
                  onSelectMode = viewModel::selectMode,
                  deviceName = wiredState.localDeviceName.ifBlank { connectionState.localDeviceName },
                  onDeviceNameChange = viewModel::updateLocalDeviceName,
                  supportInfo = supportInfo,
                  wiredState = wiredState,
                  onSelectRole = { role ->
                    viewModel.selectRole(
                      role,
                      wiredState.localDeviceName.ifBlank { connectionState.localDeviceName }
                    )
                  },
                  onRequestPermissions = requestP2pPermissions,
                  onOpenWifiSettings = openWifiSettings,
                  onOpenLocationSettings = openLocationSettings,
                  onRefreshSupport = viewModel::refreshSystemStatus,
                  onRefreshEthernetLink = viewModel::refreshEthernetLink,
                  onRefreshUsbProbe = viewModel::refreshUsbProbe
                )
              }
              DeviceRole.CONTROLLER -> {
                WiredControllerScreen(
                  wiredState = wiredState,
                  ethernetPeers = ethernetPeers,
                  telemetry = wiredTelemetry,
                  logs = wiredLogs,
                  onBack = viewModel::exitRole,
                  onRefreshEthernetLink = viewModel::refreshEthernetLink,
                  onStartEthernetNsd = viewModel::startEthernetNsdDiscovery,
                  onConnectEthernetManual = viewModel::connectEthernetManual,
                  onConnectEthernetPeer = viewModel::connectEthernetPeer,
                  onRefreshUsbProbe = viewModel::refreshUsbProbe,
                  onConnectUsbHost = viewModel::connectUsbHost,
                  onOpenUsbAccessory = viewModel::openUsbAccessory,
                  onRetry = viewModel::retryWired,
                  onDisconnect = viewModel::disconnectWired,
                  onSendImage = viewModel::sendWiredImage,
                  onClearLogs = viewModel::clearWiredLogs
                )
              }
              DeviceRole.DISPLAY -> {
                WiredDisplayScreen(
                  wiredState = wiredState,
                  displayedCommand = wiredDisplayedCommand,
                  logs = wiredLogs,
                  onExit = viewModel::exitRole,
                  onRetry = viewModel::retryWired,
                  onDisconnect = viewModel::disconnectWired,
                  onRefreshEthernetLink = viewModel::refreshEthernetLink,
                  onRefreshUsbProbe = viewModel::refreshUsbProbe,
                  onConnectUsbHost = viewModel::connectUsbHost,
                  onOpenUsbAccessory = viewModel::openUsbAccessory,
                  onImageRendered = viewModel::confirmWiredImageDisplayed,
                  onClearLogs = viewModel::clearWiredLogs
                )
              }
            }
          }
        }
      }
    }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    handleUsbAccessoryIntent(intent)
  }

  private fun handleUsbAccessoryIntent(intent: Intent?) {
    if (intent?.action == UsbManager.ACTION_USB_ACCESSORY_ATTACHED) {
      val accessory =
        IntentCompat.getParcelableExtra(intent, UsbManager.EXTRA_ACCESSORY, UsbAccessory::class.java)
      if (accessory != null) {
        viewModel.onUsbAccessoryAttached(accessory)
      }
    }
  }
}
