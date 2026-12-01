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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.core.content.IntentCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.p2p.DisplayLockController
import com.example.p2p.model.DeviceRole
import com.example.p2p.model.SystemLockMode
import com.example.p2p.model.TransportMode
import com.example.p2p.wifi.P2pSystemChecker
import kotlinx.coroutines.delay
import com.example.ui.ControllerScreen
import com.example.ui.DisplayScreen
import com.example.ui.HomeScreen
import com.example.ui.MainViewModel
import com.example.ui.WiredControllerScreen
import com.example.ui.WiredDisplayScreen
import com.example.ui.theme.DualPadTheme

class MainActivity : ComponentActivity() {
  private val viewModel: MainViewModel by viewModels()
  @Volatile private var isDisplayLockedNow: Boolean = false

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
        val questionTelemetry by viewModel.questionTelemetry.collectAsStateWithLifecycle()
        val displayedQuestion by viewModel.displayedQuestion.collectAsStateWithLifecycle()
        val submittedAnswer by viewModel.submittedAnswer.collectAsStateWithLifecycle()
        val drawingTelemetry by viewModel.drawingTelemetry.collectAsStateWithLifecycle()
        val displayDrawingState by viewModel.displayDrawingState.collectAsStateWithLifecycle()
        val voiceTelemetry by viewModel.voiceTelemetry.collectAsStateWithLifecycle()
        val displayVoiceState by viewModel.displayVoiceState.collectAsStateWithLifecycle()
        val cancellationTelemetry by viewModel.cancellationTelemetry.collectAsStateWithLifecycle()
        val displayCancellationState by viewModel.displayCancellationState.collectAsStateWithLifecycle()
        val controllerLockState by viewModel.controllerLockState.collectAsStateWithLifecycle()
        val displayLockState by viewModel.displayLockState.collectAsStateWithLifecycle()
        val displayContentMode by viewModel.displayContentMode.collectAsStateWithLifecycle()
        val logs by viewModel.logs.collectAsStateWithLifecycle()

        val wiredState by viewModel.wiredState.collectAsStateWithLifecycle()
        val ethernetPeers by viewModel.ethernetPeers.collectAsStateWithLifecycle()
        val wiredTelemetry by viewModel.wiredTelemetry.collectAsStateWithLifecycle()
        val wiredDisplayedCommand by viewModel.wiredDisplayedCommand.collectAsStateWithLifecycle()
        val wiredQuestionTelemetry by viewModel.wiredQuestionTelemetry.collectAsStateWithLifecycle()
        val wiredDisplayedQuestion by viewModel.wiredDisplayedQuestion.collectAsStateWithLifecycle()
        val wiredSubmittedAnswer by viewModel.wiredSubmittedAnswer.collectAsStateWithLifecycle()
        val wiredDrawingTelemetry by viewModel.wiredDrawingTelemetry.collectAsStateWithLifecycle()
        val wiredDisplayDrawingState by viewModel.wiredDisplayDrawingState.collectAsStateWithLifecycle()
        val wiredVoiceTelemetry by viewModel.wiredVoiceTelemetry.collectAsStateWithLifecycle()
        val wiredDisplayVoiceState by viewModel.wiredDisplayVoiceState.collectAsStateWithLifecycle()
        val wiredCancellationTelemetry by viewModel.wiredCancellationTelemetry.collectAsStateWithLifecycle()
        val wiredDisplayCancellationState by viewModel.wiredDisplayCancellationState.collectAsStateWithLifecycle()
        val wiredControllerLockState by viewModel.wiredControllerLockState.collectAsStateWithLifecycle()
        val wiredDisplayLockState by viewModel.wiredDisplayLockState.collectAsStateWithLifecycle()
        val wiredDisplayContentMode by viewModel.wiredDisplayContentMode.collectAsStateWithLifecycle()
        val wiredLogs by viewModel.wiredLogs.collectAsStateWithLifecycle()

        val effectiveDisplayLocked =
          when (selectedMode) {
            TransportMode.WIFI_DIRECT ->
              connectionState.role == DeviceRole.DISPLAY && displayLockState.isLocked
            TransportMode.ETHERNET,
            TransportMode.USB_AOA ->
              wiredState.role == DeviceRole.DISPLAY && wiredDisplayLockState.isLocked
          }

        val reportDisplayLockMode: (SystemLockMode) -> Unit = { mode ->
          if (selectedMode == TransportMode.WIFI_DIRECT) {
            viewModel.reportDisplaySystemLockMode(mode)
          } else {
            viewModel.reportWiredDisplaySystemLockMode(mode)
          }
        }

        SideEffect {
          isDisplayLockedNow = effectiveDisplayLocked
        }

        LaunchedEffect(effectiveDisplayLocked, selectedMode) {
          val initialMode = DisplayLockController.applySystemLock(this@MainActivity, effectiveDisplayLocked)
          if (effectiveDisplayLocked) {
            reportDisplayLockMode(initialMode)
            while (true) {
              delay(500L)
              DisplayLockController.enforceSystemBarsHiddenIfVisible(this@MainActivity)
              val currentSystemMode = DisplayLockController.getSystemLockMode(this@MainActivity)
              reportDisplayLockMode(
                if (currentSystemMode == SystemLockMode.NONE) SystemLockMode.APP_ONLY else currentSystemMode
              )
            }
          }
        }

        val permissionLauncher =
          rememberLauncherForActivityResult(
            contract = ActivityResultContracts.RequestMultiplePermissions()
          ) {
            viewModel.refreshSystemStatus()
          }

        val lifecycleOwner = LocalLifecycleOwner.current
        DisposableEffect(lifecycleOwner, effectiveDisplayLocked, selectedMode) {
          val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
              viewModel.refreshSystemStatus()
              if (effectiveDisplayLocked) {
                val resumedMode = DisplayLockController.applySystemLock(this@MainActivity, true)
                reportDisplayLockMode(resumedMode)
              }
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
                  questionTelemetry = questionTelemetry,
                  drawingTelemetry = drawingTelemetry,
                  voiceTelemetry = voiceTelemetry,
                  cancellationTelemetry = cancellationTelemetry,
                  displayLockState = controllerLockState,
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
                  onSendQuestion = viewModel::sendShowQuestion,
                  onResetQuestionAnswer = viewModel::resetCurrentQuestionAnswer,
                  onClearAnswerRecords = viewModel::clearAnswerRecords,
                  onSendDrawing = viewModel::sendShowDrawing,
                  onClearSavedDrawings = viewModel::clearSavedDrawings,
                  onSendVoicePrompt = viewModel::sendShowVoicePrompt,
                  onGradeVoice = viewModel::gradeAndStopVoiceRecording,
                  onTogglePlayVoiceRecording = viewModel::togglePlayVoiceRecording,
                  onClearVoiceRecords = viewModel::clearVoiceRecords,
                  onStartCancellation = viewModel::sendShowCancellation,
                  onToggleCancellationTileAdjustment = viewModel::toggleCancellationTileAdjustment,
                  onResetCancellationManualAdjustments = viewModel::resetCancellationManualAdjustments,
                  onAdjustCancellationFinalScore = viewModel::adjustCancellationFinalScore,
                  onConfirmCancellationFinalGrade = viewModel::confirmCancellationFinalGrade,
                  onClearCancellationRecords = viewModel::clearCancellationRecords,
                  onToggleDisplayLock = viewModel::toggleDisplayLock,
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
                  displayedQuestion = displayedQuestion,
                  submittedAnswer = submittedAnswer,
                  displayDrawingState = displayDrawingState,
                  displayVoiceState = displayVoiceState,
                  displayCancellationState = displayCancellationState,
                  displayLockState = displayLockState,
                  displayContentMode = displayContentMode,
                  logs = logs,
                  onExit = viewModel::exitRole,
                  onDisconnect = viewModel::disconnect,
                  onRestartWaiting = viewModel::restartDisplayWaiting,
                  onImageRendered = viewModel::confirmImageDisplayed,
                  onQuestionRendered = viewModel::confirmQuestionDisplayed,
                  onSubmitAnswerOptions = viewModel::submitAnswers,
                  onRetrySubmitAnswer = viewModel::retrySubmitAnswer,
                  onDrawingRendered = viewModel::confirmDrawingDisplayed,
                  onStartDrawingStroke = viewModel::startDrawingStroke,
                  onAppendDrawingPoints = viewModel::appendDrawingPoints,
                  onEndDrawingStroke = viewModel::endDrawingStroke,
                  onUndoDrawing = viewModel::undoDrawingStroke,
                  onClearDrawing = viewModel::clearDrawingCanvas,
                  onToggleDrawingStylusOnly = viewModel::setDrawingStylusOnly,
                  onRejectedDrawingTouch = viewModel::recordRejectedDrawingTouch,
                  onRetrySubmitDrawingFinish = viewModel::retrySubmitDrawingFinish,
                  onVoiceMicPermissionUpdated = viewModel::onVoiceMicPermissionUpdated,
                  onCancellationRendered = viewModel::confirmCancellationDisplayed,
                  onStartCancellationStroke = viewModel::startCancellationStroke,
                  onAppendCancellationPoints = viewModel::appendCancellationPoints,
                  onEndCancellationStroke = viewModel::endCancellationStroke,
                  onUndoCancellation = viewModel::undoCancellationStroke,
                  onClearCancellation = viewModel::clearCancellationCanvas,
                  onToggleCancellationStylusOnly = viewModel::setCancellationStylusOnly,
                  onRejectedCancellationTouch = viewModel::recordRejectedCancellationTouch,
                  onRetrySubmitCancellationFinish = viewModel::retrySubmitCancellationFinish,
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
                  questionTelemetry = wiredQuestionTelemetry,
                  drawingTelemetry = wiredDrawingTelemetry,
                  voiceTelemetry = wiredVoiceTelemetry,
                  cancellationTelemetry = wiredCancellationTelemetry,
                  displayLockState = wiredControllerLockState,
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
                  onSendQuestion = viewModel::sendWiredQuestion,
                  onResetQuestionAnswer = viewModel::resetWiredQuestionAnswer,
                  onClearAnswerRecords = viewModel::clearWiredAnswerRecords,
                  onSendDrawing = viewModel::sendWiredDrawing,
                  onClearSavedDrawings = viewModel::clearWiredSavedDrawings,
                  onSendVoicePrompt = viewModel::sendWiredVoicePrompt,
                  onGradeVoice = viewModel::gradeAndStopWiredVoiceRecording,
                  onTogglePlayVoiceRecording = viewModel::togglePlayWiredVoiceRecording,
                  onClearVoiceRecords = viewModel::clearWiredVoiceRecords,
                  onStartCancellation = viewModel::sendWiredCancellation,
                  onToggleCancellationTileAdjustment = viewModel::toggleWiredCancellationTileAdjustment,
                  onResetCancellationManualAdjustments = viewModel::resetWiredCancellationManualAdjustments,
                  onAdjustCancellationFinalScore = viewModel::adjustWiredCancellationFinalScore,
                  onConfirmCancellationFinalGrade = viewModel::confirmWiredCancellationFinalGrade,
                  onClearCancellationRecords = viewModel::clearWiredCancellationRecords,
                  onToggleDisplayLock = viewModel::toggleWiredDisplayLock,
                  onClearLogs = viewModel::clearWiredLogs
                )
              }
              DeviceRole.DISPLAY -> {
                WiredDisplayScreen(
                  wiredState = wiredState,
                  displayedCommand = wiredDisplayedCommand,
                  displayedQuestion = wiredDisplayedQuestion,
                  submittedAnswer = wiredSubmittedAnswer,
                  displayDrawingState = wiredDisplayDrawingState,
                  displayVoiceState = wiredDisplayVoiceState,
                  displayCancellationState = wiredDisplayCancellationState,
                  displayLockState = wiredDisplayLockState,
                  displayContentMode = wiredDisplayContentMode,
                  logs = wiredLogs,
                  onExit = viewModel::exitRole,
                  onRetry = viewModel::retryWired,
                  onDisconnect = viewModel::disconnectWired,
                  onRefreshEthernetLink = viewModel::refreshEthernetLink,
                  onRefreshUsbProbe = viewModel::refreshUsbProbe,
                  onConnectUsbHost = viewModel::connectUsbHost,
                  onOpenUsbAccessory = viewModel::openUsbAccessory,
                  onImageRendered = viewModel::confirmWiredImageDisplayed,
                  onQuestionRendered = viewModel::confirmWiredQuestionDisplayed,
                  onSubmitAnswerOptions = viewModel::submitWiredAnswers,
                  onRetrySubmitAnswer = viewModel::retryWiredSubmitAnswer,
                  onDrawingRendered = viewModel::confirmWiredDrawingDisplayed,
                  onStartDrawingStroke = viewModel::startWiredDrawingStroke,
                  onAppendDrawingPoints = viewModel::appendWiredDrawingPoints,
                  onEndDrawingStroke = viewModel::endWiredDrawingStroke,
                  onUndoDrawing = viewModel::undoWiredDrawingStroke,
                  onClearDrawing = viewModel::clearWiredDrawingCanvas,
                  onToggleDrawingStylusOnly = viewModel::setWiredDrawingStylusOnly,
                  onRejectedDrawingTouch = viewModel::recordRejectedWiredDrawingTouch,
                  onRetrySubmitDrawingFinish = viewModel::retrySubmitWiredDrawingFinish,
                  onVoiceMicPermissionUpdated = viewModel::onWiredVoiceMicPermissionUpdated,
                  onCancellationRendered = viewModel::confirmWiredCancellationDisplayed,
                  onStartCancellationStroke = viewModel::startWiredCancellationStroke,
                  onAppendCancellationPoints = viewModel::appendWiredCancellationPoints,
                  onEndCancellationStroke = viewModel::endWiredCancellationStroke,
                  onUndoCancellation = viewModel::undoWiredCancellationStroke,
                  onClearCancellation = viewModel::clearWiredCancellationCanvas,
                  onToggleCancellationStylusOnly = viewModel::setWiredCancellationStylusOnly,
                  onRejectedCancellationTouch = viewModel::recordRejectedWiredCancellationTouch,
                  onRetrySubmitCancellationFinish = viewModel::retrySubmitWiredCancellationFinish,
                  onClearLogs = viewModel::clearWiredLogs
                )
              }
            }
          }
        }
      }
    }
  }

  override fun onWindowFocusChanged(hasFocus: Boolean) {
    super.onWindowFocusChanged(hasFocus)
    if (hasFocus && isDisplayLockedNow) {
      DisplayLockController.applySystemBarsVisibility(this, hidden = true)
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
