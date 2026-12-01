package com.example.ui

import android.app.Application
import android.hardware.usb.UsbAccessory
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.p2p.DemoSession
import com.example.p2p.model.CancellationQuestion
import com.example.p2p.model.ConnectionState
import com.example.p2p.model.ControllerCancellationTelemetry
import com.example.p2p.model.ControllerDisplayLockState
import com.example.p2p.model.ControllerDrawingTelemetry
import com.example.p2p.model.ControllerQuestionTelemetry
import com.example.p2p.model.ControllerTelemetry
import com.example.p2p.model.ControllerVoiceTelemetry
import com.example.p2p.model.DemoQuestion
import com.example.p2p.model.DeviceRole
import com.example.p2p.model.DiscoveredDevice
import com.example.p2p.model.DisplayCancellationState
import com.example.p2p.model.DisplayContentMode
import com.example.p2p.model.DisplayDrawingState
import com.example.p2p.model.DisplayLockState
import com.example.p2p.model.DisplayVoiceState
import com.example.p2p.model.DisplayedCancellationCommand
import com.example.p2p.model.DisplayedDrawingCommand
import com.example.p2p.model.DisplayedImageCommand
import com.example.p2p.model.DisplayedQuestionCommand
import com.example.p2p.model.DrawingPoint
import com.example.p2p.model.DrawingQuestion
import com.example.p2p.model.ImageId
import com.example.p2p.model.LogEntry
import com.example.p2p.model.QuestionOption
import com.example.p2p.model.SubmittedAnswerState
import com.example.p2p.model.SupportInfo
import com.example.p2p.model.SystemLockMode
import com.example.p2p.model.TransportMode
import com.example.p2p.model.VoiceQuestion
import com.example.p2p.transport.ConnectionTarget
import com.example.p2p.wired.EthernetPeer
import com.example.p2p.wired.WiredConnectionState
import com.example.p2p.wired.WiredSession
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class MainViewModel(application: Application) : AndroidViewModel(application) {
  private val session = DemoSession(application, viewModelScope)
  private val wiredSession = WiredSession(application, viewModelScope)

  private val _selectedMode = MutableStateFlow(TransportMode.WIFI_DIRECT)
  val selectedMode: StateFlow<TransportMode> = _selectedMode.asStateFlow()

  // Wi-Fi Direct state
  val supportInfo: StateFlow<SupportInfo> = session.supportInfo
  val connectionState: StateFlow<ConnectionState> = session.connectionState
  val discoveredPeers: StateFlow<List<DiscoveredDevice>> = session.discoveredPeers
  val telemetry: StateFlow<ControllerTelemetry> = session.telemetry
  val displayedCommand: StateFlow<DisplayedImageCommand?> = session.displayedCommand
  val questionTelemetry: StateFlow<ControllerQuestionTelemetry> = session.questionTelemetry
  val displayedQuestion: StateFlow<DisplayedQuestionCommand?> = session.displayedQuestion
  val submittedAnswer: StateFlow<SubmittedAnswerState?> = session.submittedAnswer
  val drawingTelemetry: StateFlow<ControllerDrawingTelemetry> = session.drawingTelemetry
  val displayDrawingState: StateFlow<DisplayDrawingState> = session.displayDrawingState
  val voiceTelemetry: StateFlow<ControllerVoiceTelemetry> = session.voiceTelemetry
  val displayVoiceState: StateFlow<DisplayVoiceState> = session.displayVoiceState
  val cancellationTelemetry: StateFlow<ControllerCancellationTelemetry> = session.cancellationTelemetry
  val displayCancellationState: StateFlow<DisplayCancellationState> = session.displayCancellationState
  val controllerLockState: StateFlow<ControllerDisplayLockState> = session.controllerLockState
  val displayLockState: StateFlow<DisplayLockState> = session.displayLockState
  val displayContentMode: StateFlow<DisplayContentMode> = session.displayContentMode
  val logs: StateFlow<List<LogEntry>> = session.logs

  // Wired state (Ethernet / USB AOA)
  val wiredState: StateFlow<WiredConnectionState> = wiredSession.connectionState
  val ethernetPeers: StateFlow<List<EthernetPeer>> = wiredSession.ethernetPeers
  val wiredTelemetry: StateFlow<ControllerTelemetry> = wiredSession.telemetry
  val wiredDisplayedCommand: StateFlow<DisplayedImageCommand?> = wiredSession.displayedCommand
  val wiredQuestionTelemetry: StateFlow<ControllerQuestionTelemetry> = wiredSession.questionTelemetry
  val wiredDisplayedQuestion: StateFlow<DisplayedQuestionCommand?> = wiredSession.displayedQuestion
  val wiredSubmittedAnswer: StateFlow<SubmittedAnswerState?> = wiredSession.submittedAnswer
  val wiredDrawingTelemetry: StateFlow<ControllerDrawingTelemetry> = wiredSession.drawingTelemetry
  val wiredDisplayDrawingState: StateFlow<DisplayDrawingState> = wiredSession.displayDrawingState
  val wiredVoiceTelemetry: StateFlow<ControllerVoiceTelemetry> = wiredSession.voiceTelemetry
  val wiredDisplayVoiceState: StateFlow<DisplayVoiceState> = wiredSession.displayVoiceState
  val wiredCancellationTelemetry: StateFlow<ControllerCancellationTelemetry> = wiredSession.cancellationTelemetry
  val wiredDisplayCancellationState: StateFlow<DisplayCancellationState> = wiredSession.displayCancellationState
  val wiredControllerLockState: StateFlow<ControllerDisplayLockState> = wiredSession.controllerLockState
  val wiredDisplayLockState: StateFlow<DisplayLockState> = wiredSession.displayLockState
  val wiredDisplayContentMode: StateFlow<DisplayContentMode> = wiredSession.displayContentMode
  val wiredLogs: StateFlow<List<LogEntry>> = wiredSession.logs

  init {
    session.initialize()
  }

  fun selectMode(mode: TransportMode) {
    if (_selectedMode.value == mode &&
      connectionState.value.role == null &&
      wiredState.value.role == null
    ) {
      wiredSession.probeHomeReadiness(mode)
      return
    }
    // Mutually exclusive teardown before switching
    session.exitRole()
    wiredSession.exitRole()
    _selectedMode.value = mode
    wiredSession.probeHomeReadiness(mode)
  }

  fun refreshSystemStatus() {
    val info = session.refreshSupport()
    session.refreshVoiceMicPermission()
    wiredSession.refreshVoiceMicPermission()
    val state = session.connectionState.value
    if (_selectedMode.value == TransportMode.WIFI_DIRECT &&
      state.role == DeviceRole.DISPLAY &&
      state.phase == com.example.p2p.model.ConnectionPhase.ERROR &&
      info.isReadyForP2p
    ) {
      viewModelScope.launch { session.startWaiting() }
    }
    if (_selectedMode.value == TransportMode.ETHERNET) {
      wiredSession.refreshEthernetLink()
    } else if (_selectedMode.value == TransportMode.USB_AOA) {
      wiredSession.refreshUsbProbe()
    }
  }

  fun resetP2pState() {
    viewModelScope.launch { session.resetP2pState() }
  }

  fun updateLocalDeviceName(name: String) {
    session.setLocalDeviceName(name)
    wiredSession.setLocalDeviceName(name)
  }

  fun selectRole(role: DeviceRole, deviceName: String) {
    when (_selectedMode.value) {
      TransportMode.WIFI_DIRECT -> {
        wiredSession.exitRole()
        when (role) {
          DeviceRole.CONTROLLER -> session.enterController(deviceName)
          DeviceRole.DISPLAY -> session.enterDisplay(deviceName)
        }
      }
      TransportMode.ETHERNET,
      TransportMode.USB_AOA -> {
        session.exitRole()
        wiredSession.enterSession(_selectedMode.value, role, deviceName)
      }
    }
  }

  fun exitRole() {
    session.exitRole()
    wiredSession.exitRole()
    wiredSession.probeHomeReadiness(_selectedMode.value)
  }

  // ---- Wi-Fi Direct Actions ----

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

  fun sendShowQuestion(question: DemoQuestion) {
    session.sendShowQuestion(question)
  }

  fun confirmQuestionDisplayed(command: DisplayedQuestionCommand) {
    session.confirmQuestionDisplayed(command)
  }

  fun submitAnswer(option: QuestionOption) {
    session.submitAnswer(option)
  }

  fun submitAnswers(options: List<QuestionOption>) {
    session.submitAnswers(options)
  }

  fun resetCurrentQuestionAnswer() {
    session.resetCurrentQuestionAnswer()
  }

  fun retrySubmitAnswer() {
    session.retrySubmitAnswer()
  }

  fun clearAnswerRecords() {
    session.clearAnswerRecords()
  }

  fun sendShowDrawing(question: DrawingQuestion) {
    session.sendShowDrawing(question)
  }

  fun confirmDrawingDisplayed(command: DisplayedDrawingCommand) {
    session.confirmDrawingDisplayed(command)
  }

  fun startDrawingStroke(
    point: DrawingPoint,
    colorHex: String,
    strokeWidthNorm: Float,
    pointerType: String
  ): Long? = session.startDrawingStroke(point, colorHex, strokeWidthNorm, pointerType)

  fun appendDrawingPoints(strokeId: Long, points: List<DrawingPoint>) {
    session.appendDrawingPoints(strokeId, points)
  }

  fun endDrawingStroke(strokeId: Long) {
    session.endDrawingStroke(strokeId)
  }

  fun undoDrawingStroke() {
    session.undoDrawingStroke()
  }

  fun clearDrawingCanvas() {
    session.clearDrawingCanvas()
  }

  fun setDrawingStylusOnly(stylusOnly: Boolean) {
    session.setDrawingStylusOnly(stylusOnly)
  }

  fun recordRejectedDrawingTouch() {
    session.recordRejectedDrawingTouch()
  }

  fun retrySubmitDrawingFinish() {
    session.retrySubmitDrawingFinish()
  }

  fun clearSavedDrawings() {
    session.clearSavedDrawings()
  }

  fun sendShowVoicePrompt(question: VoiceQuestion) {
    session.sendShowVoicePrompt(question)
  }

  fun gradeAndStopVoiceRecording(isCorrect: Boolean) {
    session.gradeAndStopVoiceRecording(isCorrect)
  }

  fun togglePlayVoiceRecording(recordingId: String) {
    session.togglePlayVoiceRecording(recordingId)
  }

  fun clearVoiceRecords() {
    session.clearVoiceRecords()
  }

  fun onVoiceMicPermissionUpdated() {
    session.refreshVoiceMicPermission()
    session.retryVoiceRecordingAfterPermission()
  }

  fun sendShowCancellation(question: CancellationQuestion) {
    session.sendShowCancellation(question)
  }

  fun confirmCancellationDisplayed(command: DisplayedCancellationCommand) {
    session.confirmCancellationDisplayed(command)
  }

  fun startCancellationStroke(
    point: DrawingPoint,
    colorHex: String,
    strokeWidthNorm: Float,
    pointerType: String
  ): Long? = session.startCancellationStroke(point, colorHex, strokeWidthNorm, pointerType)

  fun appendCancellationPoints(strokeId: Long, points: List<DrawingPoint>) {
    session.appendCancellationPoints(strokeId, points)
  }

  fun endCancellationStroke(strokeId: Long) {
    session.endCancellationStroke(strokeId)
  }

  fun undoCancellationStroke() {
    session.undoCancellationStroke()
  }

  fun clearCancellationCanvas() {
    session.clearCancellationCanvas()
  }

  fun setCancellationStylusOnly(stylusOnly: Boolean) {
    session.setCancellationStylusOnly(stylusOnly)
  }

  fun recordRejectedCancellationTouch() {
    session.recordRejectedCancellationTouch()
  }

  fun retrySubmitCancellationFinish() {
    session.retrySubmitCancellationFinish()
  }

  fun toggleCancellationTileAdjustment(tileIndex: Int) {
    session.toggleCancellationTileAdjustment(tileIndex)
  }

  fun resetCancellationManualAdjustments() {
    session.resetCancellationManualAdjustments()
  }

  fun adjustCancellationFinalScore(delta: Int) {
    session.adjustCancellationFinalScore(delta)
  }

  fun confirmCancellationFinalGrade() {
    session.confirmCancellationFinalGrade()
  }

  fun clearCancellationRecords() {
    session.clearCancellationRecords()
  }

  fun toggleDisplayLock() {
    session.toggleDisplayLock()
  }

  fun reportDisplaySystemLockMode(mode: SystemLockMode) {
    session.reportDisplaySystemLockMode(mode)
  }

  fun clearLogs() {
    session.clearLogs()
  }

  // ---- Wired Actions (Ethernet & USB AOA) ----

  fun refreshEthernetLink() {
    wiredSession.refreshEthernetLink()
  }

  fun startEthernetNsdDiscovery() {
    wiredSession.startEthernetNsdDiscovery()
  }

  fun connectEthernetManual(host: String, port: Int) {
    wiredSession.setTargetIp(host)
    viewModelScope.launch {
      wiredSession.connect(ConnectionTarget.EthernetEndpoint(host, port))
    }
  }

  fun connectEthernetPeer(peer: EthernetPeer) {
    wiredSession.setTargetIp(peer.hostIp)
    viewModelScope.launch {
      wiredSession.connect(ConnectionTarget.EthernetEndpoint(peer.hostIp, peer.port))
    }
  }

  fun refreshUsbProbe() {
    wiredSession.refreshUsbProbe()
  }

  fun connectUsbHost(deviceName: String) {
    viewModelScope.launch {
      wiredSession.connect(ConnectionTarget.UsbHostDevice(deviceName))
    }
  }

  fun openUsbAccessory(key: String) {
    viewModelScope.launch {
      wiredSession.connect(ConnectionTarget.UsbAccessoryTarget(key))
    }
  }

  fun onUsbAccessoryAttached(accessory: UsbAccessory) {
    wiredSession.onUsbAccessoryAttachedFromIntent(accessory)
  }

  fun retryWired() {
    wiredSession.retryConnection()
  }

  fun disconnectWired() {
    viewModelScope.launch { wiredSession.disconnect() }
  }

  fun sendWiredImage(imageId: ImageId) {
    wiredSession.sendShowImage(imageId)
  }

  fun confirmWiredImageDisplayed(command: DisplayedImageCommand) {
    wiredSession.confirmImageDisplayed(command)
  }

  fun sendWiredQuestion(question: DemoQuestion) {
    wiredSession.sendShowQuestion(question)
  }

  fun confirmWiredQuestionDisplayed(command: DisplayedQuestionCommand) {
    wiredSession.confirmQuestionDisplayed(command)
  }

  fun submitWiredAnswer(option: QuestionOption) {
    wiredSession.submitAnswer(option)
  }

  fun submitWiredAnswers(options: List<QuestionOption>) {
    wiredSession.submitAnswers(options)
  }

  fun resetWiredQuestionAnswer() {
    wiredSession.resetCurrentQuestionAnswer()
  }

  fun retryWiredSubmitAnswer() {
    wiredSession.retrySubmitAnswer()
  }

  fun clearWiredAnswerRecords() {
    wiredSession.clearAnswerRecords()
  }

  fun sendWiredDrawing(question: DrawingQuestion) {
    wiredSession.sendShowDrawing(question)
  }

  fun confirmWiredDrawingDisplayed(command: DisplayedDrawingCommand) {
    wiredSession.confirmDrawingDisplayed(command)
  }

  fun startWiredDrawingStroke(
    point: DrawingPoint,
    colorHex: String,
    strokeWidthNorm: Float,
    pointerType: String
  ): Long? = wiredSession.startDrawingStroke(point, colorHex, strokeWidthNorm, pointerType)

  fun appendWiredDrawingPoints(strokeId: Long, points: List<DrawingPoint>) {
    wiredSession.appendDrawingPoints(strokeId, points)
  }

  fun endWiredDrawingStroke(strokeId: Long) {
    wiredSession.endDrawingStroke(strokeId)
  }

  fun undoWiredDrawingStroke() {
    wiredSession.undoDrawingStroke()
  }

  fun clearWiredDrawingCanvas() {
    wiredSession.clearDrawingCanvas()
  }

  fun setWiredDrawingStylusOnly(stylusOnly: Boolean) {
    wiredSession.setDrawingStylusOnly(stylusOnly)
  }

  fun recordRejectedWiredDrawingTouch() {
    wiredSession.recordRejectedDrawingTouch()
  }

  fun retrySubmitWiredDrawingFinish() {
    wiredSession.retrySubmitDrawingFinish()
  }

  fun clearWiredSavedDrawings() {
    wiredSession.clearSavedDrawings()
  }

  fun sendWiredVoicePrompt(question: VoiceQuestion) {
    wiredSession.sendShowVoicePrompt(question)
  }

  fun gradeAndStopWiredVoiceRecording(isCorrect: Boolean) {
    wiredSession.gradeAndStopVoiceRecording(isCorrect)
  }

  fun togglePlayWiredVoiceRecording(recordingId: String) {
    wiredSession.togglePlayVoiceRecording(recordingId)
  }

  fun clearWiredVoiceRecords() {
    wiredSession.clearVoiceRecords()
  }

  fun onWiredVoiceMicPermissionUpdated() {
    wiredSession.refreshVoiceMicPermission()
    wiredSession.retryVoiceRecordingAfterPermission()
  }

  fun sendWiredCancellation(question: CancellationQuestion) {
    wiredSession.sendShowCancellation(question)
  }

  fun confirmWiredCancellationDisplayed(command: DisplayedCancellationCommand) {
    wiredSession.confirmCancellationDisplayed(command)
  }

  fun startWiredCancellationStroke(
    point: DrawingPoint,
    colorHex: String,
    strokeWidthNorm: Float,
    pointerType: String
  ): Long? = wiredSession.startCancellationStroke(point, colorHex, strokeWidthNorm, pointerType)

  fun appendWiredCancellationPoints(strokeId: Long, points: List<DrawingPoint>) {
    wiredSession.appendCancellationPoints(strokeId, points)
  }

  fun endWiredCancellationStroke(strokeId: Long) {
    wiredSession.endCancellationStroke(strokeId)
  }

  fun undoWiredCancellationStroke() {
    wiredSession.undoCancellationStroke()
  }

  fun clearWiredCancellationCanvas() {
    wiredSession.clearCancellationCanvas()
  }

  fun setWiredCancellationStylusOnly(stylusOnly: Boolean) {
    wiredSession.setCancellationStylusOnly(stylusOnly)
  }

  fun recordRejectedWiredCancellationTouch() {
    wiredSession.recordRejectedCancellationTouch()
  }

  fun retrySubmitWiredCancellationFinish() {
    wiredSession.retrySubmitCancellationFinish()
  }

  fun toggleWiredCancellationTileAdjustment(tileIndex: Int) {
    wiredSession.toggleCancellationTileAdjustment(tileIndex)
  }

  fun resetWiredCancellationManualAdjustments() {
    wiredSession.resetCancellationManualAdjustments()
  }

  fun adjustWiredCancellationFinalScore(delta: Int) {
    wiredSession.adjustCancellationFinalScore(delta)
  }

  fun confirmWiredCancellationFinalGrade() {
    wiredSession.confirmCancellationFinalGrade()
  }

  fun clearWiredCancellationRecords() {
    wiredSession.clearCancellationRecords()
  }

  fun toggleWiredDisplayLock() {
    wiredSession.toggleDisplayLock()
  }

  fun reportWiredDisplaySystemLockMode(mode: SystemLockMode) {
    wiredSession.reportDisplaySystemLockMode(mode)
  }

  fun clearWiredLogs() {
    wiredSession.clearLogs()
  }

  override fun onCleared() {
    super.onCleared()
    session.release()
    wiredSession.dispose()
  }
}
