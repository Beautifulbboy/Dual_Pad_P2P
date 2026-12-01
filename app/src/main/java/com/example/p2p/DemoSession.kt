package com.example.p2p

import android.content.Context
import android.os.Build
import com.example.p2p.model.AckStatus
import com.example.p2p.model.CancellationQuestion
import com.example.p2p.model.ConnectionPhase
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
import com.example.p2p.model.GroupNetworkInfo
import com.example.p2p.model.ImageId
import com.example.p2p.model.LogCategory
import com.example.p2p.model.LogEntry
import com.example.p2p.model.P2pEvent
import com.example.p2p.model.QuestionOption
import com.example.p2p.model.SubmittedAnswerState
import com.example.p2p.model.SupportInfo
import com.example.p2p.model.SystemLockMode
import com.example.p2p.model.VoiceQuestion
import com.example.p2p.protocol.DecodeResult
import com.example.p2p.protocol.HandshakeValidation
import com.example.p2p.protocol.HandshakeValidator
import com.example.p2p.protocol.ProtocolCodec
import com.example.p2p.protocol.ProtocolConstants
import com.example.p2p.protocol.ProtocolMessage
import com.example.p2p.protocol.SequenceCheckResult
import com.example.p2p.protocol.SessionSequenceGuard
import com.example.p2p.transport.SocketTransport
import com.example.p2p.transport.TransportCallbacks
import com.example.p2p.wifi.P2pConnectionCallbacks
import com.example.p2p.wifi.P2pConnectionManager
import com.example.p2p.wifi.P2pDiscoveryManager
import com.example.p2p.wifi.P2pSystemChecker
import java.net.InetAddress
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Coordinates Wi-Fi Direct discovery, group formation, TCP socket transport,
 * protocol handshake, heartbeat, image sync, and reconnection recovery.
 *
 * Completely decoupled from Activity/Compose UI.
 */
class DemoSession(
  private val context: Context,
  private val scope: CoroutineScope
) : DualPadBridge, P2pConnectionCallbacks, TransportCallbacks {

  private val appContext = context.applicationContext
  private val localDeviceId = UUID.randomUUID().toString().take(8)
  private val logCounter = AtomicLong(0L)
  private val ackedMessageIds: MutableSet<String> = java.util.Collections.synchronizedSet(HashSet())

  private val _events = MutableSharedFlow<P2pEvent>(extraBufferCapacity = 64)
  override val events: SharedFlow<P2pEvent> = _events.asSharedFlow()

  private val _supportInfo = MutableStateFlow(P2pSystemChecker.checkSupport(appContext, null))
  val supportInfo: StateFlow<SupportInfo> = _supportInfo.asStateFlow()

  private val _connectionState =
    MutableStateFlow(
      ConnectionState(
        phase = ConnectionPhase.IDLE,
        localDeviceName = defaultDeviceName()
      )
    )
  val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

  private val _discoveredPeers = MutableStateFlow<List<DiscoveredDevice>>(emptyList())
  val discoveredPeers: StateFlow<List<DiscoveredDevice>> = _discoveredPeers.asStateFlow()

  private val _telemetry = MutableStateFlow(ControllerTelemetry())
  val telemetry: StateFlow<ControllerTelemetry> = _telemetry.asStateFlow()

  private val _displayedCommand = MutableStateFlow<DisplayedImageCommand?>(null)
  val displayedCommand: StateFlow<DisplayedImageCommand?> = _displayedCommand.asStateFlow()

  private val _logs = MutableStateFlow<List<LogEntry>>(emptyList())
  val logs: StateFlow<List<LogEntry>> = _logs.asStateFlow()

  private val connectionManager = P2pConnectionManager(appContext, this)
  private var discoveryManager: P2pDiscoveryManager? = null
  private val transport = SocketTransport(scope, this)
  private val sequenceGuard = SessionSequenceGuard()
  private val questionHelper = QuestionSessionHelper(scope)
  private val drawingHelper = DrawingSessionHelper(scope, appContext)
  private val voiceHelper = VoiceSessionHelper(scope, appContext)
  private val cancellationHelper = CancellationSessionHelper(scope)
  private val lockHelper = DisplayLockSessionHelper(scope)
  private val _displayContentMode = MutableStateFlow(DisplayContentMode.NONE)

  val questionTelemetry: StateFlow<ControllerQuestionTelemetry> = questionHelper.questionTelemetry
  val displayedQuestion: StateFlow<DisplayedQuestionCommand?> = questionHelper.displayedQuestion
  val submittedAnswer: StateFlow<SubmittedAnswerState?> = questionHelper.submittedAnswer
  val drawingTelemetry: StateFlow<ControllerDrawingTelemetry> = drawingHelper.drawingTelemetry
  val displayDrawingState: StateFlow<DisplayDrawingState> = drawingHelper.displayState
  val voiceTelemetry: StateFlow<ControllerVoiceTelemetry> = voiceHelper.voiceTelemetry
  val displayVoiceState: StateFlow<DisplayVoiceState> = voiceHelper.displayVoiceState
  val cancellationTelemetry: StateFlow<ControllerCancellationTelemetry> = cancellationHelper.telemetry
  val displayCancellationState: StateFlow<DisplayCancellationState> = cancellationHelper.displayState
  val controllerLockState: StateFlow<ControllerDisplayLockState> = lockHelper.controllerState
  val displayLockState: StateFlow<DisplayLockState> = lockHelper.displayState
  val displayContentMode: StateFlow<DisplayContentMode> = _displayContentMode.asStateFlow()

  @Volatile private var lastPushedContentMode: DisplayContentMode = DisplayContentMode.NONE

  @Volatile private var p2pEnabledFlag: Boolean? = null
  @Volatile private var initialized = false
  @Volatile private var manualDisconnectInProgress = false
  @Volatile private var lastGroupInfo: GroupNetworkInfo? = null
  @Volatile private var handshakeCompleted = false
  @Volatile private var activeControllerSessionId: String = UUID.randomUUID().toString()
  @Volatile private var currentSeqCounter: Long = 0L
  @Volatile private var pendingSentNanoTime: Long = 0L
  @Volatile private var pendingSelectedPeerName: String? = null
  @Volatile private var pendingSelectedPeerAddress: String? = null

  private var ackTimeoutJob: Job? = null
  private var reconnectJob: Job? = null
  private var connectTimeoutJob: Job? = null
  private var displayKeepAliveJob: Job? = null
  private var discoveryLoopJob: Job? = null
  private var exitJob: Job? = null
  private var activeServerBindIp: String? = null

  fun initialize() {
    if (!initialized) {
      connectionManager.initializeAndRegister()
      discoveryManager =
        P2pDiscoveryManager(
          manager = connectionManager.wifiP2pManager,
          channel = connectionManager.channel,
          onPeersChanged = { peers ->
            _discoveredPeers.value = peers
            emitEvent(P2pEvent.PeersUpdated(peers))
          },
          onLog = { cat, msg -> appendLog(cat, msg) },
          onError = { code, msg -> handleOperationalError(code, msg) }
        )
      initialized = true
    }
    refreshSupport()
  }

  fun release() {
    scope.launch {
      disconnectInternal(removeGroup = true, preserveDisplayImage = false)
    }
    connectionManager.unregister()
    transport.stop()
    voiceHelper.dispose()
    cancellationHelper.cancelTimers()
    lockHelper.cancelTimers()
    initialized = false
  }

  override fun checkSupport(): SupportInfo = refreshSupport()

  fun refreshSupport(): SupportInfo {
    val info = P2pSystemChecker.checkSupport(appContext, p2pEnabledFlag)
    _supportInfo.value = info
    if (initialized) {
      connectionManager.refreshConnectionInfo()
    }
    return info
  }

  fun setLocalDeviceName(name: String) {
    val clean = name.trim().ifBlank { defaultDeviceName() }.take(32)
    _connectionState.update { it.copy(localDeviceName = clean) }
  }

  fun clearLogs() {
    _logs.value = emptyList()
  }

  fun enterController(deviceName: String) {
    exitJob?.cancel()
    exitJob = null
    initialize()
    manualDisconnectInProgress = false
    setLocalDeviceName(deviceName)
    discoveryManager?.unregisterLocalServices()
    transport.stop()
    handshakeCompleted = false
    activeControllerSessionId = UUID.randomUUID().toString()
    currentSeqCounter = 0L
    _telemetry.value = ControllerTelemetry()
    _displayedCommand.value = null
    lastPushedContentMode = DisplayContentMode.NONE
    _displayContentMode.value = DisplayContentMode.NONE
    questionHelper.resetAll(preserveDisplayContent = false)
    drawingHelper.resetAll(preserveDisplayContent = false)
    voiceHelper.resetAll(preserveDisplayContent = false)
    cancellationHelper.resetAll(preserveDisplayContent = false)
    lockHelper.resetAll(preserveLockState = false)
    updateConnectionState {
      it.copy(
        phase = ConnectionPhase.IDLE,
        role = DeviceRole.CONTROLLER,
        sessionId = activeControllerSessionId,
        peerName = null,
        peerAddress = null,
        socketConnected = false,
        lastError = null
      )
    }
    appendLog(
      LogCategory.SESSION,
      "Entered Controller role (sessionId=${activeControllerSessionId.take(8)})"
    )
    connectionManager.refreshConnectionInfo()
  }

  fun enterDisplay(deviceName: String) {
    exitJob?.cancel()
    exitJob = null
    initialize()
    manualDisconnectInProgress = false
    setLocalDeviceName(deviceName)
    handshakeCompleted = false
    sequenceGuard.reset()
    ackedMessageIds.clear()
    _telemetry.value = ControllerTelemetry()
    _displayedCommand.value = null
    lastPushedContentMode = DisplayContentMode.NONE
    _displayContentMode.value = DisplayContentMode.NONE
    questionHelper.resetAll(preserveDisplayContent = false)
    drawingHelper.resetAll(preserveDisplayContent = false)
    voiceHelper.resetAll(preserveDisplayContent = false)
    cancellationHelper.resetAll(preserveDisplayContent = false)
    lockHelper.resetAll(preserveLockState = false)
    updateConnectionState {
      it.copy(
        phase = ConnectionPhase.WAITING,
        role = DeviceRole.DISPLAY,
        sessionId = null,
        peerName = null,
        peerAddress = null,
        socketConnected = false,
        lastError = null
      )
    }
    appendLog(LogCategory.SESSION, "Entered Display role; starting service broadcast")
    scope.launch { startWaiting() }
  }

  fun exitRole() {
    val wasController = _connectionState.value.role == DeviceRole.CONTROLLER
    val wasReady = _connectionState.value.phase == ConnectionPhase.READY
    val sessionIdSnapshot = activeControllerSessionId
    val shouldUnlockBeforeClose = wasController && wasReady && lockHelper.hasActiveOrDesiredLock()

    manualDisconnectInProgress = true
    _displayedCommand.value = null
    _discoveredPeers.value = emptyList()
    lastPushedContentMode = DisplayContentMode.NONE
    _displayContentMode.value = DisplayContentMode.NONE
    questionHelper.resetAll(preserveDisplayContent = false)
    drawingHelper.resetAll(preserveDisplayContent = false)
    voiceHelper.resetAll(preserveDisplayContent = false)
    cancellationHelper.resetAll(preserveDisplayContent = false)
    if (!shouldUnlockBeforeClose) {
      lockHelper.resetAll(preserveLockState = false)
    }
    updateConnectionState {
      it.copy(
        phase = ConnectionPhase.IDLE,
        role = null,
        peerName = null,
        peerAddress = null,
        sessionId = null,
        groupInfo = null,
        socketConnected = false,
        lastError = null
      )
    }
    exitJob?.cancel()
    exitJob =
      scope.launch {
        if (shouldUnlockBeforeClose) {
          lockHelper.unlockBeforeControllerDisconnect(
            nextSeq = { ++currentSeqCounter },
            sessionId = sessionIdSnapshot,
            isConnected = { true },
            sendLine = transport::sendRawLine,
            onLog = ::appendLog,
            timeoutMs = 250L
          )
        }
        disconnectInternal(removeGroup = true, preserveDisplayImage = false)
        appendLog(LogCategory.SESSION, "Returned to role selection")
      }
  }

  override suspend fun startWaiting() {
    initialize()
    val support = refreshSupport()
    if (!support.isReadyForP2p) {
      val reason = buildSupportErrorText(support)
      handleOperationalError("PRECONDITION_FAILED", reason)
      return
    }
    manualDisconnectInProgress = false
    handshakeCompleted = false
    discoveryLoopJob?.cancel()
    displayKeepAliveJob?.cancel()
    updateConnectionState {
      it.copy(
        phase = ConnectionPhase.WAITING,
        role = DeviceRole.DISPLAY,
        lastError = null
      )
    }
    val localName = _connectionState.value.localDeviceName
    discoveryManager?.registerDisplayService(localName, localDeviceId) { ok ->
      if (ok) {
        connectionManager.refreshConnectionInfo()
        startDisplayKeepAliveLoop()
      }
    }
  }

  private fun startDisplayKeepAliveLoop() {
    displayKeepAliveJob?.cancel()
    displayKeepAliveJob =
      scope.launch {
        while (_connectionState.value.role == DeviceRole.DISPLAY &&
          _connectionState.value.phase == ConnectionPhase.WAITING
        ) {
          delay(45_000L)
          if (_connectionState.value.role == DeviceRole.DISPLAY &&
            _connectionState.value.phase == ConnectionPhase.WAITING
          ) {
            discoveryManager?.pulseDisplayDiscoverable()
          }
        }
      }
  }

  override suspend fun startDiscovery() {
    initialize()
    val support = refreshSupport()
    if (!support.isReadyForP2p) {
      val reason = buildSupportErrorText(support)
      handleOperationalError("PRECONDITION_FAILED", reason)
      return
    }
    manualDisconnectInProgress = false
    displayKeepAliveJob?.cancel()
    discoveryLoopJob?.cancel()
    updateConnectionState {
      it.copy(phase = ConnectionPhase.DISCOVERING, lastError = null)
    }
    discoveryManager?.startDnsSdDiscovery(clearPrevious = true)

    discoveryLoopJob =
      scope.launch {
        delay(3_000L)
        if (_connectionState.value.phase != ConnectionPhase.DISCOVERING) return@launch
        discoveryManager?.requestPeersSnapshot()

        delay(4_000L)
        if (_connectionState.value.phase != ConnectionPhase.DISCOVERING) return@launch
        if (_discoveredPeers.value.none { it.source == com.example.p2p.model.DiscoverySource.DNS_SD }) {
          appendLog(
            LogCategory.DISC,
            "No DNS-SD TXT reply after 7s; triggering P2P discoverPeers() fallback"
          )
          discoveryManager?.startFallbackPeerDiscovery()
        }

        while (_connectionState.value.phase == ConnectionPhase.DISCOVERING) {
          delay(15_000L)
          if (_connectionState.value.phase != ConnectionPhase.DISCOVERING) break
          discoveryManager?.requestPeersSnapshot()
          if (_discoveredPeers.value.isEmpty()) {
            discoveryManager?.startDnsSdDiscovery(clearPrevious = false)
          }
        }
      }
  }

  fun startFallbackPeerDiscovery() {
    initialize()
    val support = refreshSupport()
    if (!support.isReadyForP2p) {
      handleOperationalError("PRECONDITION_FAILED", buildSupportErrorText(support))
      return
    }
    manualDisconnectInProgress = false
    discoveryLoopJob?.cancel()
    updateConnectionState {
      it.copy(phase = ConnectionPhase.DISCOVERING, lastError = null)
    }
    discoveryManager?.startFallbackPeerDiscovery()
  }

  suspend fun resetP2pState() {
    val currentRole = _connectionState.value.role
    appendLog(LogCategory.P2P, "Resetting P2P state (clearing requests, groups, and sockets)...")
    disconnectInternal(removeGroup = true, preserveDisplayImage = true)
    _discoveredPeers.value = emptyList()
    delay(350L)
    manualDisconnectInProgress = false
    if (currentRole == DeviceRole.DISPLAY) {
      startWaiting()
    } else if (currentRole == DeviceRole.CONTROLLER) {
      updateConnectionState { it.copy(phase = ConnectionPhase.IDLE, lastError = null) }
    }
  }

  override suspend fun stopDiscovery() {
    discoveryLoopJob?.cancel()
    discoveryLoopJob = null
    discoveryManager?.stopDiscovery()
    if (_connectionState.value.phase == ConnectionPhase.DISCOVERING) {
      updateConnectionState { it.copy(phase = ConnectionPhase.IDLE) }
    }
  }

  override suspend fun connect(deviceId: String) {
    initialize()
    val support = refreshSupport()
    if (!support.isReadyForP2p) {
      handleOperationalError("PRECONDITION_FAILED", buildSupportErrorText(support))
      return
    }
    manualDisconnectInProgress = false
    val peer = _discoveredPeers.value.firstOrNull { it.deviceAddress == deviceId }
    pendingSelectedPeerAddress = deviceId
    pendingSelectedPeerName = peer?.displayName ?: deviceId

    discoveryLoopJob?.cancel()
    discoveryLoopJob = null
    connectTimeoutJob?.cancel()

    updateConnectionState {
      it.copy(
        phase = ConnectionPhase.CONNECTING,
        peerName = pendingSelectedPeerName,
        peerAddress = deviceId,
        lastError = null
      )
    }

    appendLog(LogCategory.P2P, "Preparing P2P connect to $pendingSelectedPeerName ($deviceId)...")
    connectionManager.connect(deviceId)

    connectTimeoutJob =
      scope.launch {
        delay(25_000L)
        if (_connectionState.value.phase == ConnectionPhase.CONNECTING) {
          appendLog(LogCategory.ERR, "P2P connect timed out after 25s for $deviceId")
          connectionManager.cancelConnect()
          updateConnectionState {
            it.copy(
              phase = ConnectionPhase.ERROR,
              lastError = "P2P 连接超时（25秒）。请检查对端展示端是否弹出系统连接确认框，或点击「重置 P2P」后重试"
            )
          }
        }
      }
  }

  fun cancelPendingConnect() {
    connectTimeoutJob?.cancel()
    connectTimeoutJob = null
    connectionManager.cancelConnect()
    appendLog(LogCategory.P2P, "User cancelled pending P2P connection")
    updateConnectionState {
      it.copy(
        phase = ConnectionPhase.IDLE,
        lastError = null
      )
    }
  }

  override suspend fun disconnect() {
    if (_connectionState.value.role == DeviceRole.CONTROLLER) {
      lockHelper.unlockBeforeControllerDisconnect(
        nextSeq = { ++currentSeqCounter },
        sessionId = activeControllerSessionId,
        isConnected = { _connectionState.value.phase == ConnectionPhase.READY },
        sendLine = transport::sendRawLine,
        onLog = ::appendLog
      )
    }
    disconnectInternal(removeGroup = true, preserveDisplayImage = true)
  }

  suspend fun restartDisplayWaiting() {
    disconnectInternal(removeGroup = true, preserveDisplayImage = true)
    delay(250)
    startWaiting()
  }

  suspend fun reconnectController() {
    val state = _connectionState.value
    val group = lastGroupInfo
    if (group?.groupFormed == true) {
      appendLog(LogCategory.P2P, "Reconnecting TCP socket on existing P2P group")
      startSocketForGroup(group)
    } else if (!pendingSelectedPeerAddress.isNullOrBlank()) {
      appendLog(LogCategory.P2P, "Re-initiating P2P connect to $pendingSelectedPeerAddress")
      connect(pendingSelectedPeerAddress!!)
    } else {
      startDiscovery()
    }
  }

  private suspend fun disconnectInternal(removeGroup: Boolean, preserveDisplayImage: Boolean) {
    manualDisconnectInProgress = true
    ackTimeoutJob?.cancel()
    ackTimeoutJob = null
    reconnectJob?.cancel()
    reconnectJob = null
    connectTimeoutJob?.cancel()
    connectTimeoutJob = null
    displayKeepAliveJob?.cancel()
    displayKeepAliveJob = null
    discoveryLoopJob?.cancel()
    discoveryLoopJob = null
    handshakeCompleted = false
    activeServerBindIp = null

    transport.stop()
    discoveryManager?.stopDiscovery()
    if (_connectionState.value.role == DeviceRole.DISPLAY) {
      discoveryManager?.unregisterLocalServices()
    }
    connectionManager.cancelConnect()
    if (removeGroup) {
      connectionManager.removeGroup()
      lastGroupInfo = null
    }
    if (!preserveDisplayImage) {
      _displayedCommand.value = null
      sequenceGuard.reset()
      ackedMessageIds.clear()
      lastPushedContentMode = DisplayContentMode.NONE
      _displayContentMode.value = DisplayContentMode.NONE
    }
    questionHelper.resetAll(preserveDisplayContent = preserveDisplayImage)
    drawingHelper.resetAll(preserveDisplayContent = preserveDisplayImage)
    voiceHelper.resetAll(preserveDisplayContent = preserveDisplayImage)
    cancellationHelper.resetAll(preserveDisplayContent = preserveDisplayImage)
    lockHelper.resetAll(
      preserveLockState = preserveDisplayImage && _connectionState.value.role == DeviceRole.DISPLAY
    )
    val nextPhase =
      if (_connectionState.value.role != null) ConnectionPhase.DISCONNECTED else ConnectionPhase.IDLE
    updateConnectionState {
      it.copy(
        phase = nextPhase,
        socketConnected = false,
        groupInfo = if (removeGroup) null else it.groupInfo
      )
    }
    appendLog(LogCategory.SESSION, "Disconnected session (removeGroup=$removeGroup)")
  }

  override suspend fun send(message: String): Boolean {
    return transport.sendRawLine(message)
  }

  override fun getConnectionState(): ConnectionState = _connectionState.value

  fun sendShowImage(imageId: ImageId) {
    val state = _connectionState.value
    if (state.role != DeviceRole.CONTROLLER || state.phase != ConnectionPhase.READY) {
      appendLog(LogCategory.ERR, "Ignored sendShowImage($imageId): not in READY controller state")
      return
    }
    sendShowImageInternal(imageId = imageId, attempt = 0)
  }

  private fun sendShowImageInternal(imageId: ImageId, attempt: Int) {
    if (attempt == 0) {
      lastPushedContentMode = DisplayContentMode.IMAGE
      questionHelper.markImagePushed()
    }
    val seq = ++currentSeqCounter
    val messageId = UUID.randomUUID().toString()
    val nowMs = System.currentTimeMillis()
    pendingSentNanoTime = System.nanoTime()

    val cmd =
      ProtocolMessage.ShowImage(
        sessionId = activeControllerSessionId,
        messageId = messageId,
        seq = seq,
        imageId = imageId
      )

    _telemetry.update { prev ->
      prev.copy(
        targetImageId = imageId,
        lastSentSeq = seq,
        lastSentMessageId = messageId,
        lastSentAtMs = nowMs,
        ackStatus = if (attempt == 0) AckStatus.PENDING else AckStatus.RETRYING,
        totalCommandsSent = prev.totalCommandsSent + 1
      )
    }

    ackTimeoutJob?.cancel()
    scope.launch(Dispatchers.IO) {
      val sent = transport.sendMessage(cmd)
      if (!sent) {
        appendLog(LogCategory.ERR, "Failed to send SHOW_IMAGE($imageId, seq=$seq) over socket")
        _telemetry.update { it.copy(ackStatus = AckStatus.FAILED) }
        return@launch
      }
      appendLog(
        LogCategory.PROTO,
        "Sent SHOW_IMAGE image=$imageId seq=$seq msgId=${messageId.take(8)} (attempt=${attempt + 1})"
      )
    }

    ackTimeoutJob =
      scope.launch {
        delay(ProtocolConstants.ACK_TIMEOUT_MS)
        val current = _telemetry.value
        val stillWaiting =
          current.lastSentSeq == seq &&
            (current.ackStatus == AckStatus.PENDING || current.ackStatus == AckStatus.RETRYING)
        if (!stillWaiting) return@launch

        val latestTarget = current.targetImageId
        if (attempt < 2 && latestTarget != null && _connectionState.value.phase == ConnectionPhase.READY) {
          appendLog(
            LogCategory.ERR,
            "ACK timeout (> ${ProtocolConstants.ACK_TIMEOUT_MS}ms) for seq=$seq; retrying latest target=$latestTarget"
          )
          sendShowImageInternal(imageId = latestTarget, attempt = attempt + 1)
        } else {
          appendLog(LogCategory.ERR, "ACK failed after retries for image=${latestTarget ?: imageId}")
          _telemetry.update { it.copy(ackStatus = AckStatus.FAILED) }
        }
      }
  }

  /**
   * Called by the Display UI strictly AFTER the image resource has been bound
   * and composed into the UI frame.
   */
  fun confirmImageDisplayed(command: DisplayedImageCommand) {
    if (_connectionState.value.role != DeviceRole.DISPLAY) return
    if (!ackedMessageIds.add(command.messageId)) return

    val ack =
      ProtocolMessage.Ack(
        sessionId = command.sessionId,
        messageId = command.messageId,
        seq = command.seq,
        imageId = command.imageId,
        status = ProtocolMessage.STATUS_DISPLAYED
      )
    scope.launch(Dispatchers.IO) {
      val sent = transport.sendMessage(ack)
      appendLog(
        LogCategory.PROTO,
        "Sent ACK(image=${command.imageId}, seq=${command.seq}, status=displayed, ok=$sent)"
      )
    }
  }

  fun sendShowQuestion(question: DemoQuestion) {
    val state = _connectionState.value
    if (state.role != DeviceRole.CONTROLLER || state.phase != ConnectionPhase.READY) {
      appendLog(LogCategory.ERR, "Ignored sendShowQuestion(${question.questionId}): not in READY controller state")
      return
    }
    lastPushedContentMode = DisplayContentMode.QUESTION
    questionHelper.sendShowQuestion(
      question = question,
      nextSeq = { ++currentSeqCounter },
      sessionId = activeControllerSessionId,
      ackTimeoutMs = ProtocolConstants.ACK_TIMEOUT_MS,
      isConnected = { _connectionState.value.phase == ConnectionPhase.READY },
      sendLine = transport::sendRawLine,
      onLog = ::appendLog
    )
  }

  fun confirmQuestionDisplayed(command: DisplayedQuestionCommand) {
    if (_connectionState.value.role != DeviceRole.DISPLAY) return
    questionHelper.confirmQuestionRendered(
      command = command,
      sendLine = transport::sendRawLine,
      onLog = ::appendLog
    )
  }

  fun submitAnswer(option: QuestionOption) {
    if (_connectionState.value.role != DeviceRole.DISPLAY) return
    questionHelper.submitAnswer(
      option = option,
      isConnected = { _connectionState.value.phase == ConnectionPhase.READY },
      sendLine = transport::sendRawLine,
      onLog = ::appendLog
    )
  }

  fun submitAnswers(options: List<QuestionOption>) {
    if (_connectionState.value.role != DeviceRole.DISPLAY) return
    questionHelper.submitSelectedOptions(
      options = options,
      isConnected = { _connectionState.value.phase == ConnectionPhase.READY },
      sendLine = transport::sendRawLine,
      onLog = ::appendLog
    )
  }

  fun resetCurrentQuestionAnswer() {
    val state = _connectionState.value
    if (state.role != DeviceRole.CONTROLLER || state.phase != ConnectionPhase.READY) {
      appendLog(LogCategory.ERR, "Ignored resetCurrentQuestionAnswer: not in READY controller state")
      return
    }
    questionHelper.resetCurrentQuestionAnswer(
      sessionId = activeControllerSessionId,
      ackTimeoutMs = ProtocolConstants.ACK_TIMEOUT_MS,
      isConnected = { _connectionState.value.phase == ConnectionPhase.READY },
      sendLine = transport::sendRawLine,
      onLog = ::appendLog
    )
  }

  fun retrySubmitAnswer() {
    if (_connectionState.value.role != DeviceRole.DISPLAY) return
    questionHelper.retrySubmitAnswer(
      isConnected = { _connectionState.value.phase == ConnectionPhase.READY },
      sendLine = transport::sendRawLine,
      onLog = ::appendLog
    )
  }

  fun clearAnswerRecords() {
    questionHelper.clearRecords()
  }

  fun sendShowDrawing(question: DrawingQuestion) {
    val state = _connectionState.value
    if (state.role != DeviceRole.CONTROLLER || state.phase != ConnectionPhase.READY) {
      appendLog(LogCategory.ERR, "Ignored sendShowDrawing(${question.questionId}): not in READY controller state")
      return
    }
    lastPushedContentMode = DisplayContentMode.DRAWING
    drawingHelper.sendShowDrawing(
      question = question,
      nextSeq = { ++currentSeqCounter },
      sessionId = activeControllerSessionId,
      ackTimeoutMs = ProtocolConstants.ACK_TIMEOUT_MS,
      isConnected = { _connectionState.value.phase == ConnectionPhase.READY },
      sendLine = transport::sendRawLine,
      onLog = ::appendLog
    )
  }

  fun confirmDrawingDisplayed(command: DisplayedDrawingCommand) {
    if (_connectionState.value.role != DeviceRole.DISPLAY) return
    drawingHelper.confirmDrawingRendered(
      command = command,
      isConnected = { _connectionState.value.phase == ConnectionPhase.READY },
      sendLine = transport::sendRawLine,
      onLog = ::appendLog
    )
  }

  fun startDrawingStroke(
    point: DrawingPoint,
    colorHex: String,
    strokeWidthNorm: Float,
    pointerType: String
  ): Long? = drawingHelper.startNewStroke(point, colorHex, strokeWidthNorm, pointerType)

  fun appendDrawingPoints(strokeId: Long, points: List<DrawingPoint>) {
    drawingHelper.appendStrokePoints(strokeId, points)
  }

  fun endDrawingStroke(strokeId: Long) {
    drawingHelper.endStroke(strokeId)
  }

  fun undoDrawingStroke() {
    if (_connectionState.value.role != DeviceRole.DISPLAY) return
    drawingHelper.undoLastStroke(
      isConnected = { _connectionState.value.phase == ConnectionPhase.READY },
      sendLine = transport::sendRawLine,
      onLog = ::appendLog
    )
  }

  fun clearDrawingCanvas() {
    if (_connectionState.value.role != DeviceRole.DISPLAY) return
    drawingHelper.clearDisplayCanvas(
      isConnected = { _connectionState.value.phase == ConnectionPhase.READY },
      sendLine = transport::sendRawLine,
      onLog = ::appendLog
    )
  }

  fun setDrawingStylusOnly(stylusOnly: Boolean) {
    drawingHelper.setDisplayStylusOnly(stylusOnly)
  }

  fun recordRejectedDrawingTouch() {
    drawingHelper.recordRejectedTouch()
  }

  fun retrySubmitDrawingFinish() {
    if (_connectionState.value.role != DeviceRole.DISPLAY) return
    drawingHelper.retrySubmitFinishIfPending(
      isConnected = { _connectionState.value.phase == ConnectionPhase.READY },
      sendLine = transport::sendRawLine,
      onLog = ::appendLog
    )
  }

  fun clearSavedDrawings() {
    drawingHelper.clearSavedDrawings()
  }

  fun sendShowVoicePrompt(question: VoiceQuestion) {
    val state = _connectionState.value
    if (state.role != DeviceRole.CONTROLLER || state.phase != ConnectionPhase.READY) {
      appendLog(LogCategory.ERR, "Ignored sendShowVoicePrompt(${question.questionId}): not in READY controller state")
      return
    }
    lastPushedContentMode = DisplayContentMode.VOICE
    voiceHelper.sendShowVoicePrompt(
      question = question,
      nextSeq = { ++currentSeqCounter },
      sessionId = activeControllerSessionId,
      ackTimeoutMs = ProtocolConstants.ACK_TIMEOUT_MS,
      isConnected = { _connectionState.value.phase == ConnectionPhase.READY },
      sendLine = transport::sendRawLine,
      onLog = ::appendLog
    )
  }

  fun gradeAndStopVoiceRecording(isCorrect: Boolean) {
    val state = _connectionState.value
    if (state.role != DeviceRole.CONTROLLER) return
    voiceHelper.gradeAndStopRecording(
      isCorrect = isCorrect,
      sessionId = activeControllerSessionId,
      isConnected = { _connectionState.value.phase == ConnectionPhase.READY },
      sendLine = transport::sendRawLine,
      onLog = ::appendLog
    )
  }

  fun togglePlayVoiceRecording(recordingId: String) {
    if (_connectionState.value.role != DeviceRole.CONTROLLER) return
    voiceHelper.togglePlayRecording(recordingId = recordingId, onLog = ::appendLog)
  }

  fun stopVoicePlayback() {
    voiceHelper.stopControllerPlayback()
  }

  fun clearVoiceRecords() {
    voiceHelper.clearRecords()
  }

  fun refreshVoiceMicPermission() {
    voiceHelper.refreshDisplayMicPermission()
  }

  fun retryVoiceRecordingAfterPermission() {
    if (_connectionState.value.role != DeviceRole.DISPLAY) return
    voiceHelper.retryRecordingAfterPermissionGrant(
      isConnected = { _connectionState.value.phase == ConnectionPhase.READY },
      sendLine = transport::sendRawLine,
      onLog = ::appendLog
    )
  }

  fun sendShowCancellation(question: CancellationQuestion) {
    val state = _connectionState.value
    if (state.role != DeviceRole.CONTROLLER || state.phase != ConnectionPhase.READY) {
      appendLog(LogCategory.ERR, "Ignored sendShowCancellation(${question.questionId}): not in READY controller state")
      return
    }
    lastPushedContentMode = DisplayContentMode.CANCELLATION
    cancellationHelper.sendShowCancellation(
      question = question,
      nextSeq = { ++currentSeqCounter },
      sessionId = activeControllerSessionId,
      ackTimeoutMs = ProtocolConstants.ACK_TIMEOUT_MS,
      isConnected = { _connectionState.value.phase == ConnectionPhase.READY },
      sendLine = transport::sendRawLine,
      onLog = ::appendLog
    )
  }

  fun confirmCancellationDisplayed(command: DisplayedCancellationCommand) {
    if (_connectionState.value.role != DeviceRole.DISPLAY) return
    cancellationHelper.confirmDisplayed(
      command = command,
      isConnected = { _connectionState.value.phase == ConnectionPhase.READY },
      sendLine = transport::sendRawLine,
      onLog = ::appendLog
    )
  }

  fun startCancellationStroke(
    point: DrawingPoint,
    colorHex: String,
    strokeWidthNorm: Float,
    pointerType: String
  ): Long? = cancellationHelper.startStroke(point, colorHex, strokeWidthNorm, pointerType)

  fun appendCancellationPoints(strokeId: Long, points: List<DrawingPoint>) {
    cancellationHelper.appendPoints(strokeId, points)
  }

  fun endCancellationStroke(strokeId: Long) {
    cancellationHelper.endStroke(strokeId)
  }

  fun undoCancellationStroke() {
    if (_connectionState.value.role != DeviceRole.DISPLAY) return
    cancellationHelper.undoLastStroke(sendLine = transport::sendRawLine)
  }

  fun clearCancellationCanvas() {
    if (_connectionState.value.role != DeviceRole.DISPLAY) return
    cancellationHelper.clearCanvas(sendLine = transport::sendRawLine)
  }

  fun setCancellationStylusOnly(stylusOnly: Boolean) {
    cancellationHelper.setStylusOnly(stylusOnly)
  }

  fun recordRejectedCancellationTouch() {
    cancellationHelper.recordRejectedTouch()
  }

  fun retrySubmitCancellationFinish() {
    if (_connectionState.value.role != DeviceRole.DISPLAY) return
    cancellationHelper.retrySubmitFinish(
      isConnected = { _connectionState.value.phase == ConnectionPhase.READY },
      sendLine = transport::sendRawLine,
      onLog = ::appendLog
    )
  }

  fun toggleCancellationTileAdjustment(tileIndex: Int) {
    if (_connectionState.value.role != DeviceRole.CONTROLLER) return
    cancellationHelper.toggleTileAdjustment(tileIndex)
  }

  fun resetCancellationManualAdjustments() {
    if (_connectionState.value.role != DeviceRole.CONTROLLER) return
    cancellationHelper.resetManualAdjustments()
  }

  fun adjustCancellationFinalScore(delta: Int) {
    if (_connectionState.value.role != DeviceRole.CONTROLLER) return
    cancellationHelper.adjustFinalScore(delta)
  }

  fun confirmCancellationFinalGrade() {
    if (_connectionState.value.role != DeviceRole.CONTROLLER) return
    cancellationHelper.confirmFinalGrade(
      sessionId = activeControllerSessionId,
      isConnected = { _connectionState.value.phase == ConnectionPhase.READY },
      sendLine = transport::sendRawLine,
      onLog = ::appendLog
    )
  }

  fun clearCancellationRecords() {
    cancellationHelper.clearRecords()
  }

  fun setDisplayLocked(locked: Boolean) {
    val state = _connectionState.value
    if (state.role != DeviceRole.CONTROLLER || state.phase != ConnectionPhase.READY) {
      appendLog(LogCategory.ERR, "Ignored setDisplayLocked($locked): not in READY controller state")
      return
    }
    lockHelper.sendSetDisplayLock(
      locked = locked,
      nextSeq = { ++currentSeqCounter },
      sessionId = activeControllerSessionId,
      ackTimeoutMs = ProtocolConstants.ACK_TIMEOUT_MS,
      isConnected = { _connectionState.value.phase == ConnectionPhase.READY },
      sendLine = transport::sendRawLine,
      onLog = ::appendLog
    )
  }

  fun toggleDisplayLock() {
    setDisplayLocked(!lockHelper.controllerState.value.desiredLocked)
  }

  fun reportDisplaySystemLockMode(mode: SystemLockMode) {
    if (_connectionState.value.role != DeviceRole.DISPLAY) return
    lockHelper.reportSystemLockMode(
      mode = mode,
      sessionId = sequenceGuard.activeSessionId,
      isConnected = { _connectionState.value.phase == ConnectionPhase.READY },
      sendLine = transport::sendRawLine
    )
  }

  // ---- P2pConnectionCallbacks ----

  override fun onP2pStateChanged(enabled: Boolean) {
    p2pEnabledFlag = enabled
    refreshSupport()
    if (!enabled && _connectionState.value.role != null &&
      _connectionState.value.phase != ConnectionPhase.IDLE
    ) {
      transport.stop()
      handshakeCompleted = false
      updateConnectionState {
        it.copy(
          phase = ConnectionPhase.DISCONNECTED,
          socketConnected = false,
          lastError = "系统 Wi-Fi Direct 不可用或已关闭"
        )
      }
    }
  }

  override fun onPeersBroadcastReceived() {
    if (_connectionState.value.role == DeviceRole.CONTROLLER &&
      _connectionState.value.phase == ConnectionPhase.DISCOVERING
    ) {
      discoveryManager?.requestPeersSnapshot()
    }
  }

  override fun onGroupConnectionUpdated(info: GroupNetworkInfo) {
    val previousGroup = lastGroupInfo
    lastGroupInfo = info
    updateConnectionState { it.copy(groupInfo = info) }

    val currentRole = _connectionState.value.role ?: return
    if (manualDisconnectInProgress) return

    if (info.groupFormed) {
      if (_connectionState.value.phase == ConnectionPhase.READY &&
        _connectionState.value.socketConnected
      ) {
        return
      }
      val needsGoServerStart = info.isGroupOwner && !transport.isServerRunning() && activeServerBindIp != info.groupOwnerAddress
      if (previousGroup?.groupFormed != true ||
        needsGoServerStart ||
        _connectionState.value.phase == ConnectionPhase.CONNECTING ||
        _connectionState.value.phase == ConnectionPhase.WAITING ||
        _connectionState.value.phase == ConnectionPhase.DISCOVERING ||
        _connectionState.value.phase == ConnectionPhase.DISCONNECTED ||
        _connectionState.value.phase == ConnectionPhase.ERROR
      ) {
        connectTimeoutJob?.cancel()
        connectTimeoutJob = null
        displayKeepAliveJob?.cancel()
        discoveryLoopJob?.cancel()
        updateConnectionState {
          it.copy(phase = ConnectionPhase.GROUP_FORMED, lastError = null)
        }
        startSocketForGroup(info)
      }
    } else if (previousGroup?.groupFormed == true) {
      appendLog(LogCategory.P2P, "Wi-Fi Direct group dissolved")
      reconnectJob?.cancel()
      transport.stop()
      handshakeCompleted = false
      activeServerBindIp = null
      val fallbackError =
        if (currentRole == DeviceRole.DISPLAY) {
          "Wi-Fi Direct 连接已中断"
        } else {
          "Wi-Fi Direct 组网已断开，请重新搜索并连接"
        }
      updateConnectionState {
        it.copy(
          phase = ConnectionPhase.DISCONNECTED,
          socketConnected = false,
          lastError = fallbackError
        )
      }
    }
  }

  override fun onThisDeviceUpdated(deviceName: String?) {
    if (!deviceName.isNullOrBlank()) {
      appendLog(LogCategory.P2P, "Local P2P hardware name: $deviceName")
    }
  }

  override fun onConnectRequestAccepted(deviceAddress: String) {
    updateConnectionState {
      it.copy(phase = ConnectionPhase.CONNECTING, peerAddress = deviceAddress)
    }
  }

  override fun onConnectRequestFailed(code: String, message: String) {
    connectTimeoutJob?.cancel()
    connectTimeoutJob = null
    handleOperationalError(code, message)
  }

  override fun onGroupRemoved() {
    lastGroupInfo = null
    activeServerBindIp = null
    updateConnectionState { it.copy(groupInfo = null) }
  }

  // ---- Socket / Transport Callbacks ----

  private fun startSocketForGroup(info: GroupNetworkInfo) {
    reconnectJob?.cancel()
    val goIp = info.groupOwnerAddress
    if (goIp.isNullOrBlank()) {
      handleOperationalError("MISSING_GO_ADDRESS", "Group formed but groupOwnerAddress is null")
      return
    }
    updateConnectionState { it.copy(phase = ConnectionPhase.SOCKET_CONNECTING, lastError = null) }
    val sessionProvider: () -> String = {
      if (_connectionState.value.role == DeviceRole.CONTROLLER) {
        activeControllerSessionId
      } else {
        sequenceGuard.activeSessionId ?: ""
      }
    }

    if (info.isGroupOwner) {
      if (activeServerBindIp == goIp && transport.isServerRunning()) {
        appendLog(LogCategory.SOCK, "TCP ServerSocket already listening on $goIp:${ProtocolConstants.SERVICE_PORT}")
        return
      }
      activeServerBindIp = goIp
      scope.launch(Dispatchers.IO) {
        val bindAddr = runCatching { InetAddress.getByName(goIp) }.getOrNull()
        transport.startServer(bindAddr, ProtocolConstants.SERVICE_PORT, sessionProvider)
      }
    } else {
      activeServerBindIp = null
      transport.connectClient(
        hostAddress = goIp,
        port = ProtocolConstants.SERVICE_PORT,
        sessionIdProvider = sessionProvider
      )
    }
  }

  override fun onSocketConnected(remoteAddress: String) {
    reconnectJob?.cancel()
    handshakeCompleted = false
    updateConnectionState {
      it.copy(
        phase = ConnectionPhase.HANDSHAKING,
        socketConnected = true,
        peerAddress = it.peerAddress ?: remoteAddress.substringBefore(":"),
        lastError = null
      )
    }
    sendHello()
  }

  private fun sendHello() {
    val state = _connectionState.value
    val role = state.role ?: return
    val helloSessionId =
      if (role == DeviceRole.CONTROLLER) {
        activeControllerSessionId
      } else {
        sequenceGuard.activeSessionId ?: "pending-${UUID.randomUUID().toString().take(8)}"
      }
    val hello =
      ProtocolMessage.Hello(
        role = role,
        deviceId = localDeviceId,
        sessionId = helloSessionId,
        deviceName = state.localDeviceName
      )
    scope.launch(Dispatchers.IO) {
      val ok = transport.sendMessage(hello)
      appendLog(
        LogCategory.PROTO,
        "Sent HELLO role=${role.wireValue} session=${helloSessionId.take(8)} ok=$ok"
      )
    }
  }

  override fun onLineReceived(rawLine: String) {
    emitEvent(P2pEvent.MessageReceived(rawLine))
    when (val decoded = ProtocolCodec.decode(rawLine)) {
      is DecodeResult.Failure -> {
        appendLog(LogCategory.ERR, "Rejected invalid frame (${decoded.code}): ${decoded.reason}")
        sendProtocolError(decoded.code, decoded.reason)
      }
      is DecodeResult.Success -> handleProtocolMessage(decoded.message)
    }
  }

  private fun handleProtocolMessage(msg: ProtocolMessage) {
    when (msg) {
      is ProtocolMessage.Hello -> handleHello(msg)
      is ProtocolMessage.ShowImage -> handleShowImage(msg)
      is ProtocolMessage.Ack -> handleAck(msg)
      is ProtocolMessage.ShowQuestion -> {
        if (_connectionState.value.role != DeviceRole.DISPLAY) {
          sendProtocolError("INVALID_ROLE_TARGET", "Only Display accepts SHOW_QUESTION")
          return
        }
        val prevMsgId = questionHelper.displayedQuestion.value?.messageId
        questionHelper.handleShowQuestion(
          msg = msg,
          sequenceGuard = sequenceGuard,
          sendProtocolError = ::sendProtocolError,
          sendLine = transport::sendRawLine,
          onLog = ::appendLog
        )
        if (questionHelper.displayedQuestion.value?.messageId != prevMsgId) {
          _displayContentMode.value = DisplayContentMode.QUESTION
        }
      }
      is ProtocolMessage.QuestionDisplayed -> {
        if (_connectionState.value.role != DeviceRole.CONTROLLER) return
        questionHelper.handleQuestionDisplayed(
          msg = msg,
          activeControllerSessionId = activeControllerSessionId,
          onLog = ::appendLog
        )
      }
      is ProtocolMessage.SubmitAnswer -> {
        if (_connectionState.value.role != DeviceRole.CONTROLLER) return
        questionHelper.handleSubmitAnswer(
          msg = msg,
          activeControllerSessionId = activeControllerSessionId,
          sendLine = transport::sendRawLine,
          onLog = ::appendLog
        )
      }
      is ProtocolMessage.AnswerAck -> {
        if (_connectionState.value.role != DeviceRole.DISPLAY) return
        questionHelper.handleAnswerAck(msg = msg, onLog = ::appendLog)
      }
      is ProtocolMessage.ResetQuestionAnswer -> {
        if (_connectionState.value.role != DeviceRole.DISPLAY) {
          sendProtocolError("INVALID_ROLE_TARGET", "Only Display accepts RESET_QUESTION_ANSWER")
          return
        }
        questionHelper.handleResetQuestionAnswer(
          msg = msg,
          sequenceGuard = sequenceGuard,
          sendProtocolError = ::sendProtocolError,
          sendLine = transport::sendRawLine,
          onLog = ::appendLog
        )
      }
      is ProtocolMessage.ShowDrawing -> {
        if (_connectionState.value.role != DeviceRole.DISPLAY) {
          sendProtocolError("INVALID_ROLE_TARGET", "Only Display accepts SHOW_DRAWING")
          return
        }
        drawingHelper.handleShowDrawing(
          msg = msg,
          sequenceGuard = sequenceGuard,
          sendProtocolError = ::sendProtocolError,
          sendLine = transport::sendRawLine,
          onAccepted = { _displayContentMode.value = DisplayContentMode.DRAWING },
          onLog = ::appendLog
        )
      }
      is ProtocolMessage.DrawingDisplayed -> {
        if (_connectionState.value.role != DeviceRole.CONTROLLER) return
        drawingHelper.handleDrawingDisplayed(msg, activeControllerSessionId, ::appendLog)
      }
      is ProtocolMessage.DrawingStrokeDelta -> {
        if (_connectionState.value.role != DeviceRole.CONTROLLER) return
        drawingHelper.handleStrokeDelta(msg, activeControllerSessionId)
      }
      is ProtocolMessage.DrawingCanvasAction -> {
        if (_connectionState.value.role != DeviceRole.CONTROLLER) return
        drawingHelper.handleCanvasAction(msg, activeControllerSessionId, ::appendLog)
      }
      is ProtocolMessage.DrawingFinish -> {
        if (_connectionState.value.role != DeviceRole.CONTROLLER) return
        drawingHelper.handleDrawingFinish(
          msg = msg,
          activeControllerSessionId = activeControllerSessionId,
          sendLine = transport::sendRawLine,
          onLog = ::appendLog
        )
      }
      is ProtocolMessage.DrawingFinishAck -> {
        if (_connectionState.value.role != DeviceRole.DISPLAY) return
        drawingHelper.handleDrawingFinishAck(msg, ::appendLog)
      }
      is ProtocolMessage.ShowVoicePrompt -> {
        if (_connectionState.value.role != DeviceRole.DISPLAY) {
          sendProtocolError("INVALID_ROLE_TARGET", "Only Display accepts SHOW_VOICE_PROMPT")
          return
        }
        voiceHelper.handleShowVoicePrompt(
          msg = msg,
          sequenceGuard = sequenceGuard,
          isConnected = { _connectionState.value.phase == ConnectionPhase.READY },
          sendProtocolError = ::sendProtocolError,
          sendLine = transport::sendRawLine,
          onAccepted = { _displayContentMode.value = DisplayContentMode.VOICE },
          onLog = ::appendLog
        )
      }
      is ProtocolMessage.VoiceStatusUpdate -> {
        if (_connectionState.value.role != DeviceRole.CONTROLLER) return
        voiceHelper.handleVoiceStatusUpdate(msg, activeControllerSessionId, ::appendLog)
      }
      is ProtocolMessage.VoiceStopAndGrade -> {
        if (_connectionState.value.role != DeviceRole.DISPLAY) {
          sendProtocolError("INVALID_ROLE_TARGET", "Only Display accepts VOICE_STOP_AND_GRADE")
          return
        }
        voiceHelper.handleStopAndGrade(
          msg = msg,
          sequenceGuard = sequenceGuard,
          sendProtocolError = ::sendProtocolError,
          sendLine = transport::sendRawLine,
          onLog = ::appendLog
        )
      }
      is ProtocolMessage.VoiceAudioChunk -> {
        if (_connectionState.value.role != DeviceRole.CONTROLLER) return
        voiceHelper.handleVoiceAudioChunk(
          msg = msg,
          activeControllerSessionId = activeControllerSessionId,
          sendLine = transport::sendRawLine,
          onLog = ::appendLog
        )
      }
      is ProtocolMessage.VoiceRecordingAck -> {
        if (_connectionState.value.role != DeviceRole.DISPLAY) return
        voiceHelper.handleVoiceRecordingAck(msg, ::appendLog)
      }
      is ProtocolMessage.ShowCancellation -> {
        if (_connectionState.value.role != DeviceRole.DISPLAY) {
          sendProtocolError("INVALID_ROLE_TARGET", "Only Display accepts SHOW_CANCELLATION")
          return
        }
        cancellationHelper.handleShowCancellation(
          msg = msg,
          sequenceGuard = sequenceGuard,
          sendProtocolError = ::sendProtocolError,
          sendLine = transport::sendRawLine,
          onAccepted = { _displayContentMode.value = DisplayContentMode.CANCELLATION },
          onLog = ::appendLog
        )
      }
      is ProtocolMessage.CancellationDisplayed -> {
        if (_connectionState.value.role != DeviceRole.CONTROLLER) return
        cancellationHelper.handleCancellationDisplayed(msg, activeControllerSessionId, ::appendLog)
      }
      is ProtocolMessage.CancellationStrokeDelta -> {
        if (_connectionState.value.role != DeviceRole.CONTROLLER) return
        cancellationHelper.handleStrokeDelta(msg, activeControllerSessionId)
      }
      is ProtocolMessage.CancellationCanvasAction -> {
        if (_connectionState.value.role != DeviceRole.CONTROLLER) return
        cancellationHelper.handleCanvasAction(msg, activeControllerSessionId, ::appendLog)
      }
      is ProtocolMessage.CancellationFinish -> {
        if (_connectionState.value.role != DeviceRole.CONTROLLER) return
        cancellationHelper.handleFinish(
          msg = msg,
          activeControllerSessionId = activeControllerSessionId,
          sendLine = transport::sendRawLine,
          onLog = ::appendLog
        )
      }
      is ProtocolMessage.CancellationFinishAck -> {
        if (_connectionState.value.role != DeviceRole.DISPLAY) return
        cancellationHelper.handleFinishAck(msg, ::appendLog)
      }
      is ProtocolMessage.SetDisplayLock -> {
        if (_connectionState.value.role != DeviceRole.DISPLAY) {
          sendProtocolError("INVALID_ROLE_TARGET", "Only Display accepts SET_DISPLAY_LOCK")
          return
        }
        lockHelper.handleSetDisplayLock(
          msg = msg,
          sequenceGuard = sequenceGuard,
          sendProtocolError = ::sendProtocolError,
          sendLine = transport::sendRawLine,
          onLog = ::appendLog
        )
      }
      is ProtocolMessage.DisplayLockStatus -> {
        if (_connectionState.value.role != DeviceRole.CONTROLLER) return
        lockHelper.handleDisplayLockStatus(
          msg = msg,
          activeControllerSessionId = activeControllerSessionId,
          onLog = ::appendLog,
          onUnexpectedDisplayLocked = { setDisplayLocked(false) }
        )
      }
      is ProtocolMessage.Ping -> handlePing(msg)
      is ProtocolMessage.Pong -> {
        // Keep-alive activity already updated in SocketTransport
      }
      is ProtocolMessage.ErrorMsg -> {
        appendLog(LogCategory.ERR, "Remote ERROR [${msg.code}]: ${msg.message}")
        emitEvent(P2pEvent.ErrorOccurred(msg.code, msg.message))
        if (msg.code == "ROLE_CONFLICT" ||
          msg.code == "UNSUPPORTED_VERSION" ||
          msg.code == "INVALID_APP" ||
          msg.code == "SECOND_CLIENT_REJECTED"
        ) {
          updateConnectionState {
            it.copy(phase = ConnectionPhase.ERROR, lastError = "${msg.code}: ${msg.message}")
          }
          transport.stop()
        }
      }
    }
  }

  private fun handleHello(peerHello: ProtocolMessage.Hello) {
    val localRole = _connectionState.value.role ?: return
    val validation =
      HandshakeValidator.validate(
        localRole = localRole,
        localSessionId = activeControllerSessionId,
        peerHello = peerHello,
        alreadyBoundToDifferentPeer = false
      )
    when (validation) {
      is HandshakeValidation.Rejected -> {
        appendLog(LogCategory.ERR, "Handshake rejected [${validation.code}]: ${validation.reason}")
        sendProtocolError(validation.code, validation.reason)
        updateConnectionState {
          it.copy(
            phase = ConnectionPhase.ERROR,
            lastError = "${validation.code}: ${validation.reason}"
          )
        }
        transport.stop()
      }
      is HandshakeValidation.Accepted -> {
        handshakeCompleted = true
        if (localRole == DeviceRole.DISPLAY) {
          sequenceGuard.bindSession(validation.resolvedSessionId)
        }
        val peerLabel = peerHello.deviceName?.takeIf { it.isNotBlank() } ?: peerHello.deviceId
        updateConnectionState {
          it.copy(
            phase = ConnectionPhase.READY,
            peerName = peerLabel,
            sessionId = validation.resolvedSessionId,
            lastError = null
          )
        }
        appendLog(
          LogCategory.PROTO,
          "Handshake READY with $peerLabel (${validation.peerRole.wireValue}) session=${validation.resolvedSessionId.take(8)}"
        )

        // Controller immediately syncs latest valid target (question, drawing, or image) upon reconnect/ready
        if (localRole == DeviceRole.CONTROLLER) {
          val pendingQuestion = questionHelper.questionToResyncOnReconnect()
          val pendingDrawing = drawingHelper.drawingToResyncOnReconnect()
          val pendingTarget = _telemetry.value.targetImageId
          when (lastPushedContentMode) {
            DisplayContentMode.QUESTION -> {
              if (pendingQuestion != null) {
                appendLog(LogCategory.SESSION, "Syncing latest active question=${pendingQuestion.questionId} after reconnect")
                sendShowQuestion(pendingQuestion)
              }
            }
            DisplayContentMode.DRAWING -> {
              if (pendingDrawing != null) {
                appendLog(LogCategory.SESSION, "Syncing active drawing=${pendingDrawing.questionId} after reconnect")
                sendShowDrawing(pendingDrawing)
              }
            }
            DisplayContentMode.IMAGE -> {
              if (pendingTarget != null) {
                appendLog(LogCategory.SESSION, "Syncing latest target image=$pendingTarget after reconnect")
                sendShowImageInternal(pendingTarget, attempt = 0)
              }
            }
            DisplayContentMode.VOICE -> {
              val pendingVoice = voiceHelper.voiceToResyncOnReconnect()
              if (pendingVoice != null) {
                appendLog(LogCategory.SESSION, "Syncing voice prompt=${pendingVoice.questionId} after reconnect")
                sendShowVoicePrompt(pendingVoice)
              }
            }
            DisplayContentMode.CANCELLATION -> {
              val pendingCancel = cancellationHelper.cancellationToResyncOnReconnect()
              if (pendingCancel != null) {
                appendLog(LogCategory.SESSION, "Syncing cancellation=${pendingCancel.questionId} after reconnect")
                sendShowCancellation(pendingCancel)
              }
            }
            DisplayContentMode.NONE -> Unit
          }
          lockHelper.lockToResyncOnReconnect()?.let { targetLocked ->
            appendLog(LogCategory.SESSION, "Syncing Display lock=$targetLocked after reconnect")
            setDisplayLocked(targetLocked)
          }
        } else if (localRole == DeviceRole.DISPLAY) {
          questionHelper.retrySubmitAnswer(
            isConnected = { _connectionState.value.phase == ConnectionPhase.READY },
            sendLine = transport::sendRawLine,
            onLog = ::appendLog
          )
          drawingHelper.retrySubmitFinishIfPending(
            isConnected = { _connectionState.value.phase == ConnectionPhase.READY },
            sendLine = transport::sendRawLine,
            onLog = ::appendLog
          )
          cancellationHelper.retrySubmitFinish(
            isConnected = { _connectionState.value.phase == ConnectionPhase.READY },
            sendLine = transport::sendRawLine,
            onLog = ::appendLog
          )
          lockHelper.resyncStatusOnHello(
            sessionId = validation.resolvedSessionId,
            isConnected = { _connectionState.value.phase == ConnectionPhase.READY },
            sendLine = transport::sendRawLine
          )
        }
      }
    }
  }

  private fun handleShowImage(msg: ProtocolMessage.ShowImage) {
    if (_connectionState.value.role != DeviceRole.DISPLAY) {
      sendProtocolError("INVALID_ROLE_TARGET", "Only Display accepts SHOW_IMAGE")
      return
    }
    when (val check = sequenceGuard.evaluate(msg)) {
      is SequenceCheckResult.AcceptNew -> {
        val cmd =
          DisplayedImageCommand(
            sessionId = msg.sessionId,
            messageId = msg.messageId,
            seq = msg.seq,
            imageId = check.imageId,
            receivedAtMs = System.currentTimeMillis()
          )
        appendLog(
          LogCategory.PROTO,
          "Accepted SHOW_IMAGE image=${check.imageId} seq=${check.seq} -> rendering UI"
        )
        questionHelper.markImageAccepted()
        _displayContentMode.value = DisplayContentMode.IMAGE
        _displayedCommand.value = cmd
        emitEvent(P2pEvent.ImageCommandApplied(cmd))
      }
      is SequenceCheckResult.DuplicateAck -> {
        appendLog(
          LogCategory.PROTO,
          "Duplicate SHOW_IMAGE seq=${check.seq} image=${check.imageId}; resending ACK without image change"
        )
        val current = _displayedCommand.value
        if (current != null && current.imageId == check.imageId) {
          scope.launch(Dispatchers.IO) {
            transport.sendMessage(
              ProtocolMessage.Ack(
                sessionId = msg.sessionId,
                messageId = msg.messageId,
                seq = msg.seq,
                imageId = check.imageId
              )
            )
          }
        }
      }
      is SequenceCheckResult.Reject -> {
        appendLog(LogCategory.ERR, "Rejected SHOW_IMAGE [${check.code}]: ${check.reason}")
        if (check.code == "SESSION_MISMATCH" || check.code == "NO_ACTIVE_SESSION") {
          sendProtocolError(check.code, check.reason)
        }
      }
    }
  }

  private fun handleAck(ack: ProtocolMessage.Ack) {
    if (_connectionState.value.role != DeviceRole.CONTROLLER) return
    if (ack.sessionId != activeControllerSessionId) {
      appendLog(LogCategory.ERR, "Ignored ACK from wrong session ${ack.sessionId}")
      return
    }
    val current = _telemetry.value
    if (ack.seq < current.lastSentSeq) {
      appendLog(
        LogCategory.PROTO,
        "Ignored superseded ACK seq=${ack.seq} (current target seq=${current.lastSentSeq})"
      )
      return
    }
    if (ack.seq == current.lastSentSeq && ack.imageId == current.targetImageId) {
      ackTimeoutJob?.cancel()
      ackTimeoutJob = null
      val rttMs =
        if (pendingSentNanoTime > 0L) {
          ((System.nanoTime() - pendingSentNanoTime) / 1_000_000L).coerceAtLeast(1L)
        } else {
          0L
        }
      appendLog(
        LogCategory.PROTO,
        "Received ACK image=${ack.imageId} seq=${ack.seq} status=${ack.status} RTT=${rttMs}ms"
      )
      _telemetry.update { prev ->
        val nextSamples = (prev.rttSamplesMs + rttMs).takeLast(200)
        prev.copy(
          ackStatus = AckStatus.DISPLAYED,
          lastAckedImageId = ack.imageId,
          lastAckedSeq = ack.seq,
          lastRttMs = rttMs,
          rttSamplesMs = nextSamples,
          totalAcksReceived = prev.totalAcksReceived + 1
        )
      }
    }
  }

  private fun handlePing(ping: ProtocolMessage.Ping) {
    val activeSession =
      if (_connectionState.value.role == DeviceRole.CONTROLLER) {
        activeControllerSessionId
      } else {
        sequenceGuard.activeSessionId ?: ping.sessionId
      }
    if (ping.sessionId != activeSession && activeSession.isNotBlank()) return
    scope.launch(Dispatchers.IO) {
      transport.sendMessage(
        ProtocolMessage.Pong(sessionId = ping.sessionId, messageId = ping.messageId)
      )
    }
  }

  private fun sendProtocolError(code: String, reason: String) {
    val sessionId =
      if (_connectionState.value.role == DeviceRole.CONTROLLER) {
        activeControllerSessionId
      } else {
        sequenceGuard.activeSessionId ?: ""
      }
    scope.launch(Dispatchers.IO) {
      transport.sendMessage(
        ProtocolMessage.ErrorMsg(
          sessionId = sessionId,
          messageId = UUID.randomUUID().toString(),
          code = code,
          message = reason
        )
      )
    }
  }

  override fun onSocketDisconnected(reason: String) {
    appendLog(LogCategory.SOCK, "Socket disconnected: $reason")
    handshakeCompleted = false
    activeServerBindIp = null
    ackTimeoutJob?.cancel()
    questionHelper.cancelTimers()
    drawingHelper.cancelTimers()
    lockHelper.cancelTimers()

    if (manualDisconnectInProgress || _connectionState.value.role == null) return

    val group = lastGroupInfo
    updateConnectionState {
      it.copy(
        phase = ConnectionPhase.DISCONNECTED,
        socketConnected = false,
        lastError = "通道断开: $reason"
      )
    }

    if (group?.groupFormed == true) {
      scheduleSocketReconnect(group)
    }
  }

  private fun scheduleSocketReconnect(group: GroupNetworkInfo) {
    reconnectJob?.cancel()
    reconnectJob =
      scope.launch {
        val backoffs = listOf(1_000L, 2_000L, 4_000L)
        for ((index, delayMs) in backoffs.withIndex()) {
          if (manualDisconnectInProgress || _connectionState.value.role == null) return@launch
          if (lastGroupInfo?.groupFormed != true) return@launch
          if (_connectionState.value.socketConnected) return@launch

          appendLog(
            LogCategory.SOCK,
            "Auto-reconnecting socket (${index + 1}/${backoffs.size}) in ${delayMs}ms..."
          )
          delay(delayMs)
          if (manualDisconnectInProgress || _connectionState.value.socketConnected) return@launch
          val latestGroup = lastGroupInfo ?: return@launch
          if (!latestGroup.groupFormed) return@launch

          startSocketForGroup(latestGroup)
          // Wait long enough for SocketTransport's retry window without cancelling in-flight connect
          var waitedMs = 0L
          while (waitedMs < 7_000L) {
            delay(300L)
            waitedMs += 300L
            if (manualDisconnectInProgress || _connectionState.value.socketConnected) return@launch
          }
        }
        if (!_connectionState.value.socketConnected && !manualDisconnectInProgress) {
          appendLog(LogCategory.ERR, "Socket reconnect exhausted; awaiting manual retry")
          updateConnectionState {
            it.copy(
              phase = ConnectionPhase.DISCONNECTED,
              lastError = "Socket 重连失败，请点击重新连接或重新搜索配对"
            )
          }
        }
      }
  }

  override fun onSocketError(code: String, message: String) {
    if (code == "SERVER_BIND_FAILED") {
      activeServerBindIp = null
    }
    appendLog(LogCategory.ERR, "Socket error [$code]: $message")
    emitEvent(P2pEvent.ErrorOccurred(code, message))
    updateConnectionState { it.copy(lastError = "$code: $message") }
  }

  override fun onLog(category: LogCategory, message: String) {
    appendLog(category, message)
  }

  private fun handleOperationalError(code: String, message: String) {
    appendLog(LogCategory.ERR, "[$code] $message")
    emitEvent(P2pEvent.ErrorOccurred(code, message))
    updateConnectionState {
      it.copy(
        phase = if (it.phase == ConnectionPhase.READY) it.phase else ConnectionPhase.ERROR,
        lastError = message
      )
    }
  }

  private fun updateConnectionState(transform: (ConnectionState) -> ConnectionState) {
    val updated = transform(_connectionState.value)
    _connectionState.value = updated
    emitEvent(P2pEvent.ConnectionStateChanged(updated))
  }

  private fun appendLog(category: LogCategory, message: String) {
    val entry =
      LogEntry(
        id = logCounter.incrementAndGet(),
        timestampMs = System.currentTimeMillis(),
        category = category,
        message = message
      )
    _logs.update { current -> (current + entry).takeLast(250) }
    emitEvent(P2pEvent.LogAppended(entry))
  }

  private fun emitEvent(event: P2pEvent) {
    _events.tryEmit(event)
  }

  private fun buildSupportErrorText(support: SupportInfo): String {
    return when {
      !support.wifiDirectSupported -> "当前设备硬件不支持 Wi-Fi Direct (FEATURE_WIFI_DIRECT)"
      !support.hasRequiredPermissions ->
        "缺少必要权限: ${support.missingPermissions.joinToString { it.substringAfterLast('.') }}"
      !support.wifiEnabled -> "系统 Wi-Fi 未开启，请先开启 Wi-Fi（无需连接路由器）"
      support.p2pEnabled == false -> "系统 Wi-Fi P2P 服务未就绪"
      support.locationRequired && !support.locationEnabled ->
        "Android 12 及以下设备发现附近 Wi-Fi Direct 设备需要开启系统定位开关"
      else -> "系统 P2P 条件尚未就绪"
    }
  }

  private fun defaultDeviceName(): String {
    val model = Build.MODEL?.takeIf { it.isNotBlank() } ?: "AndroidPad"
    return model.take(24)
  }
}
