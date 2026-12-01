package com.example.p2p.wired

import android.content.Context
import android.hardware.usb.UsbAccessory
import android.os.Build
import com.example.p2p.CancellationSessionHelper
import com.example.p2p.DisplayLockSessionHelper
import com.example.p2p.DrawingSessionHelper
import com.example.p2p.QuestionSessionHelper
import com.example.p2p.VoiceSessionHelper
import com.example.p2p.model.AckStatus
import com.example.p2p.model.CancellationQuestion
import com.example.p2p.model.ControllerCancellationTelemetry
import com.example.p2p.model.ControllerDisplayLockState
import com.example.p2p.model.ControllerDrawingTelemetry
import com.example.p2p.model.ControllerQuestionTelemetry
import com.example.p2p.model.ControllerTelemetry
import com.example.p2p.model.ControllerVoiceTelemetry
import com.example.p2p.model.DemoQuestion
import com.example.p2p.model.DeviceRole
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
import com.example.p2p.model.LogCategory
import com.example.p2p.model.LogEntry
import com.example.p2p.model.QuestionOption
import com.example.p2p.model.SubmittedAnswerState
import com.example.p2p.model.SystemLockMode
import com.example.p2p.model.TransportMode
import com.example.p2p.model.VoiceQuestion
import com.example.p2p.protocol.DecodeResult
import com.example.p2p.protocol.HandshakeValidation
import com.example.p2p.protocol.HandshakeValidator
import com.example.p2p.protocol.ProtocolCodec
import com.example.p2p.protocol.ProtocolConstants
import com.example.p2p.protocol.ProtocolMessage
import com.example.p2p.protocol.SequenceCheckResult
import com.example.p2p.protocol.SessionSequenceGuard
import com.example.p2p.transport.ConnectionTarget
import com.example.p2p.transport.DualPadTransport
import com.example.p2p.transport.TransportEvent
import com.example.p2p.transport.TransportOptions
import com.example.p2p.wired.aoa.AoaAccessoryTransport
import com.example.p2p.wired.aoa.AoaHostTransport
import com.example.p2p.wired.aoa.AoaTransportCallbacks
import com.example.p2p.wired.aoa.UsbDirectProbe
import com.example.p2p.wired.ethernet.EthernetNetworkMonitor
import com.example.p2p.wired.ethernet.EthernetNsdHelper
import com.example.p2p.wired.ethernet.EthernetTcpTransport
import com.example.p2p.wired.ethernet.EthernetTransportCallbacks
import java.util.Collections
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
 * Coordinates Route 1 (USB Ethernet + TCP + optional NSD) and Route 2 (USB Direct / AOA 1.0)
 * using the shared DualPad protocol, completely isolated from Wi-Fi Direct and UI.
 */
class WiredSession(
  context: Context,
  private val scope: CoroutineScope
) : DualPadTransport, EthernetTransportCallbacks, AoaTransportCallbacks {

  private val appContext = context.applicationContext
  private val localDeviceId = UUID.randomUUID().toString().take(8)
  private val logCounter = AtomicLong(0L)
  private val ackedMessageIds: MutableSet<String> = Collections.synchronizedSet(HashSet())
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

  private val _events = MutableSharedFlow<TransportEvent>(extraBufferCapacity = 64)
  override val events: SharedFlow<TransportEvent> = _events.asSharedFlow()

  private val _connectionState =
    MutableStateFlow(
      WiredConnectionState(
        mode = TransportMode.ETHERNET,
        state = UnifiedTransportState.IDLE,
        localDeviceName = defaultDeviceName()
      )
    )
  val connectionState: StateFlow<WiredConnectionState> = _connectionState.asStateFlow()

  private val _ethernetPeers = MutableStateFlow<List<EthernetPeer>>(emptyList())
  val ethernetPeers: StateFlow<List<EthernetPeer>> = _ethernetPeers.asStateFlow()

  private val _telemetry = MutableStateFlow(ControllerTelemetry())
  val telemetry: StateFlow<ControllerTelemetry> = _telemetry.asStateFlow()

  private val _displayedCommand = MutableStateFlow<DisplayedImageCommand?>(null)
  val displayedCommand: StateFlow<DisplayedImageCommand?> = _displayedCommand.asStateFlow()

  private val _logs = MutableStateFlow<List<LogEntry>>(emptyList())
  val logs: StateFlow<List<LogEntry>> = _logs.asStateFlow()

  override val mode: TransportMode
    get() = _connectionState.value.mode

  private val ethernetMonitor = EthernetNetworkMonitor(appContext) { cat, msg -> appendLog(cat, msg) }
  private val ethernetNsd =
    EthernetNsdHelper(
      context = appContext,
      onPeersChanged = { peers -> _ethernetPeers.value = peers },
      onStatusChanged = { status -> updateState { it.copy(nsdStatus = status) } },
      onLog = { cat, msg -> appendLog(cat, msg) }
    )
  private val ethernetTransport = EthernetTcpTransport(scope, this)
  private val aoaHostTransport = AoaHostTransport(appContext, scope, this)
  private val aoaAccessoryTransport = AoaAccessoryTransport(appContext, scope, this)

  @Volatile private var ethernetMonitorCollectJob: Job? = null
  @Volatile private var ackTimeoutJob: Job? = null
  @Volatile private var reconnectJob: Job? = null
  @Volatile private var exitJob: Job? = null
  @Volatile private var manualDisconnectInProgress = false
  @Volatile private var activeControllerSessionId: String = UUID.randomUUID().toString()
  @Volatile private var currentSeqCounter: Long = 0L
  @Volatile private var pendingSentNanoTime: Long = 0L
  @Volatile private var lastEthernetEndpoint: ConnectionTarget.EthernetEndpoint? = null
  @Volatile private var lastActiveServerIp: String? = null

  fun setLocalDeviceName(name: String) {
    val clean = name.trim().ifBlank { defaultDeviceName() }.take(32)
    updateState { it.copy(localDeviceName = clean) }
  }

  fun setTargetIp(ip: String) {
    updateState { it.copy(targetIp = ip.trim()) }
  }

  fun clearLogs() {
    _logs.value = emptyList()
  }

  fun probeHomeReadiness(mode: TransportMode) {
    when (mode) {
      TransportMode.ETHERNET -> {
        aoaHostTransport.unregisterReceiver()
        aoaAccessoryTransport.unregisterReceiver()
        updateState { it.copy(mode = TransportMode.ETHERNET, lastError = null) }
        ethernetMonitor.start()
        ethernetMonitorCollectJob?.cancel()
        ethernetMonitorCollectJob =
          scope.launch {
            ethernetMonitor.linkSnapshot.collect { snap ->
              updateState { it.copy(ethernetLink = snap) }
            }
          }
        ethernetMonitor.refreshSnapshot()
      }
      TransportMode.USB_AOA -> {
        ethernetMonitorCollectJob?.cancel()
        ethernetMonitorCollectJob = null
        ethernetMonitor.stop()
        updateState { it.copy(mode = TransportMode.USB_AOA, lastError = null) }
        refreshUsbProbe()
      }
      TransportMode.WIFI_DIRECT -> {
        exitRole()
      }
    }
  }

  fun enterSession(mode: TransportMode, role: DeviceRole, deviceName: String) {
    require(mode == TransportMode.ETHERNET || mode == TransportMode.USB_AOA) {
      "WiredSession only handles ETHERNET or USB_AOA"
    }
    exitJob?.cancel()
    exitJob = null
    stopAllInternal(clearDisplayed = true, preserveRole = false)
    manualDisconnectInProgress = false
    setLocalDeviceName(deviceName)
    activeControllerSessionId = UUID.randomUUID().toString()
    currentSeqCounter = 0L
    sequenceGuard.reset()
    ackedMessageIds.clear()
    _telemetry.value = ControllerTelemetry()
    _displayedCommand.value = null
    _ethernetPeers.value = emptyList()
    lastPushedContentMode = DisplayContentMode.NONE
    _displayContentMode.value = DisplayContentMode.NONE
    questionHelper.resetAll(preserveDisplayContent = false)
    drawingHelper.resetAll(preserveDisplayContent = false)
    voiceHelper.resetAll(preserveDisplayContent = false)
    cancellationHelper.resetAll(preserveDisplayContent = false)
    lockHelper.resetAll(preserveLockState = false)

    updateState {
      WiredConnectionState(
        mode = mode,
        state = UnifiedTransportState.DETECTING,
        role = role,
        localDeviceName = it.localDeviceName,
        sessionId = if (role == DeviceRole.CONTROLLER) activeControllerSessionId else null,
        targetIp = it.targetIp,
        targetPort = ProtocolConstants.SERVICE_PORT
      )
    }

    appendLog(
      LogCategory.SESSION,
      "Entered wired mode=${mode.wireValue}, role=${role.wireValue}, session=${activeControllerSessionId.take(8)}"
    )

    scope.launch {
      start(
        TransportOptions(
          mode = mode,
          role = role,
          deviceName = _connectionState.value.localDeviceName,
          listenPort = ProtocolConstants.SERVICE_PORT
        )
      )
    }
  }

  override suspend fun start(options: TransportOptions) {
    manualDisconnectInProgress = false
    when (options.mode) {
      TransportMode.ETHERNET -> startEthernetMode(options)
      TransportMode.USB_AOA -> startUsbAoaMode(options)
      TransportMode.WIFI_DIRECT -> Unit
    }
  }

  private fun startEthernetMode(options: TransportOptions) {
    aoaHostTransport.unregisterReceiver()
    aoaAccessoryTransport.unregisterReceiver()
    ethernetMonitor.start()

    ethernetMonitorCollectJob?.cancel()
    ethernetMonitorCollectJob =
      scope.launch {
        ethernetMonitor.linkSnapshot.collect { snap ->
          val prevSnap = _connectionState.value.ethernetLink
          updateState { it.copy(ethernetLink = snap) }
          onEthernetSnapshotUpdated(prevSnap, snap, options.role, options.listenPort)
        }
      }
    ethernetMonitor.refreshSnapshot()
  }

  private fun onEthernetSnapshotUpdated(
    prev: EthernetLinkSnapshot,
    snap: EthernetLinkSnapshot,
    role: DeviceRole,
    listenPort: Int
  ) {
    if (_connectionState.value.mode != TransportMode.ETHERNET || _connectionState.value.role == null) {
      return
    }
    if (manualDisconnectInProgress) return

    if (!snap.available) {
      lastActiveServerIp = null
      if (ethernetTransport.isSocketConnected() || ethernetTransport.isServerRunning()) {
        ethernetTransport.stop()
      }
      ethernetNsd.stopDiscovery()
      ethernetNsd.unregisterService()
      updateState {
        it.copy(
          state = UnifiedTransportState.DETECTING,
          linkConnected = false,
          transportRoleLabel = "等待 USB 网卡/网线连接",
          lastError = if (prev.available) "检测到以太网物理链路已断开（拔线或网卡移除）" else it.lastError
        )
      }
      if (role == DeviceRole.CONTROLLER && prev.available && lastEthernetEndpoint != null) {
        scheduleWiredReconnect()
      }
      return
    }

    if (!snap.hasUsableIpv4) {
      lastActiveServerIp = null
      ethernetTransport.stop()
      updateState {
        it.copy(
          state = UnifiedTransportState.ERROR,
          linkConnected = false,
          transportRoleLabel = "接口 ${snap.interfaceName ?: "?"} 无 IPv4",
          lastError = "已识别接口 ${snap.interfaceName ?: "Ethernet"}，但未分配 IPv4 地址；请在系统以太网设置配置静态 IP（如 192.168.77.10/24）"
        )
      }
      return
    }

    val localIp = snap.primaryIpv4!!
    if (role == DeviceRole.DISPLAY) {
      if (lastActiveServerIp != localIp || !ethernetTransport.isServerRunning()) {
        lastActiveServerIp = localIp
        updateState {
          it.copy(
            state = UnifiedTransportState.CONNECTING,
            transportRoleLabel = "TCP 服务端 ($localIp:$listenPort)",
            lastError = null
          )
        }
        ethernetTransport.startServer(localIp, listenPort) {
          sequenceGuard.activeSessionId ?: ""
        }
        ethernetNsd.registerDisplayService(
          localName = _connectionState.value.localDeviceName,
          instanceId = localDeviceId,
          port = listenPort,
          ethernetNetwork = ethernetMonitor.activeNetwork,
          localIpv4 = localIp
        )
      }
    } else {
      if (!_connectionState.value.linkConnected) {
        updateState {
          it.copy(
            state = UnifiedTransportState.IDLE,
            transportRoleLabel = "TCP 客户端 (本机 $localIp)",
            lastError = null
          )
        }
      }
    }
  }

  fun startEthernetNsdDiscovery() {
    if (_connectionState.value.mode != TransportMode.ETHERNET) return
    val snap = _connectionState.value.ethernetLink
    if (!snap.hasUsableIpv4) {
      appendLog(LogCategory.ERR, "Cannot start NSD discovery without Ethernet IPv4")
      updateState { it.copy(nsdStatus = "请先确保有线网卡已获取 IPv4") }
      return
    }
    ethernetNsd.startDiscovery(ethernetMonitor.activeNetwork, snap.primaryIpv4)
  }

  fun refreshEthernetLink() {
    if (_connectionState.value.mode == TransportMode.ETHERNET) {
      ethernetMonitor.refreshSnapshot()
    }
  }

  private fun startUsbAoaMode(options: TransportOptions) {
    ethernetMonitorCollectJob?.cancel()
    ethernetMonitor.stop()
    ethernetNsd.stopDiscovery()
    ethernetNsd.unregisterService()
    ethernetTransport.stop()

    aoaHostTransport.registerReceiver()
    aoaAccessoryTransport.registerReceiver()
    refreshUsbProbe()

    val report = _connectionState.value.usbProbeReport
    if (!report.hasUsbHostFeature && !report.hasUsbAccessoryFeature) {
      updateState {
        it.copy(
          state = UnifiedTransportState.UNSUPPORTED,
          aoaStage = AoaStage.FAILED,
          lastError = "当前设备既不支持 FEATURE_USB_HOST 也不支持 FEATURE_USB_ACCESSORY"
        )
      }
      return
    }

    updateState {
      it.copy(
        state = UnifiedTransportState.DETECTING,
        aoaStage = AoaStage.PROBING,
        transportRoleLabel = "USB 探测中 (${if (options.role == DeviceRole.CONTROLLER) "主控" else "展示"})",
        lastError = null
      )
    }

    // If an AOA Accessory matching our filter is already attached, highlight it in logs
    val matchingAcc = report.accessories.firstOrNull { it.matchesAppFilter } ?: report.accessories.firstOrNull()
    if (matchingAcc != null) {
      appendLog(
        LogCategory.DISC,
        "Detected attached UsbAccessory: ${matchingAcc.manufacturer}/${matchingAcc.model} (perm=${matchingAcc.hasPermission})"
      )
    }
  }

  fun refreshUsbProbe(): UsbProbeReport {
    val report = UsbDirectProbe.inspect(appContext)
    updateState { it.copy(usbProbeReport = report) }
    appendLog(
      LogCategory.DISC,
      "USB Probe: hostFeature=${report.hasUsbHostFeature}, accFeature=${report.hasUsbAccessoryFeature}, devices=${report.devices.size}, accessories=${report.accessories.size}"
    )
    return report
  }

  fun onUsbAccessoryAttachedFromIntent(accessory: UsbAccessory) {
    appendLog(
      LogCategory.P2P,
      "Intent USB_ACCESSORY_ATTACHED: ${accessory.manufacturer}/${accessory.model}"
    )
    refreshUsbProbe()
    if (_connectionState.value.mode == TransportMode.USB_AOA &&
      _connectionState.value.role != null &&
      !aoaAccessoryTransport.isStreamActive() &&
      !aoaHostTransport.isStreamActive()
    ) {
      scope.launch {
        connect(ConnectionTarget.UsbAccessoryTarget(UsbDirectProbe.accessoryKey(accessory)))
      }
    }
  }

  override suspend fun connect(target: ConnectionTarget) {
    manualDisconnectInProgress = false
    reconnectJob?.cancel()
    reconnectJob = null

    when (target) {
      is ConnectionTarget.EthernetEndpoint -> {
        if (_connectionState.value.mode != TransportMode.ETHERNET) return
        val host = target.host.trim()
        if (host.isBlank()) {
          handleOperationalError("INVALID_TARGET_IP", "请输入目标平板的 Ethernet IPv4 地址")
          return
        }
        val net = ethernetMonitor.activeNetwork
        val snap = _connectionState.value.ethernetLink
        if (net == null || !snap.hasUsableIpv4) {
          handleOperationalError(
            "NO_ETHERNET_LINK",
            "当前本机未检测到可用的有线 Ethernet IPv4，无法发起有线连接（禁止回退 Wi-Fi）"
          )
          return
        }
        lastEthernetEndpoint = target
        updateState {
          it.copy(
            state = UnifiedTransportState.CONNECTING,
            targetIp = host,
            targetPort = target.port,
            remoteEndpointLabel = "$host:${target.port}",
            lastError = null
          )
        }
        ethernetTransport.connectClient(
          network = net,
          expectedLocalIp = snap.primaryIpv4,
          targetHost = host,
          port = target.port
        ) {
          if (_connectionState.value.role == DeviceRole.CONTROLLER) {
            activeControllerSessionId
          } else {
            sequenceGuard.activeSessionId ?: ""
          }
        }
      }

      is ConnectionTarget.UsbHostDevice -> {
        if (_connectionState.value.mode != TransportMode.USB_AOA) return
        aoaAccessoryTransport.stop()
        updateState {
          it.copy(
            state = UnifiedTransportState.CONNECTING,
            usbPhysicalRole = UsbPhysicalRole.HOST,
            aoaStage = AoaStage.PROBING,
            remoteEndpointLabel = target.deviceName,
            lastError = null
          )
        }
        aoaHostTransport.connectAsHost(target.deviceName) {
          if (_connectionState.value.role == DeviceRole.CONTROLLER) {
            activeControllerSessionId
          } else {
            sequenceGuard.activeSessionId ?: ""
          }
        }
      }

      is ConnectionTarget.UsbAccessoryTarget -> {
        if (_connectionState.value.mode != TransportMode.USB_AOA) return
        aoaHostTransport.stop()
        updateState {
          it.copy(
            state = UnifiedTransportState.CONNECTING,
            usbPhysicalRole = UsbPhysicalRole.ACCESSORY,
            aoaStage = AoaStage.PROBING,
            remoteEndpointLabel = target.key,
            lastError = null
          )
        }
        aoaAccessoryTransport.openAccessory(null) {
          if (_connectionState.value.role == DeviceRole.CONTROLLER) {
            activeControllerSessionId
          } else {
            sequenceGuard.activeSessionId ?: ""
          }
        }
      }
    }
  }

  fun retryConnection() {
    val cur = _connectionState.value
    when (cur.mode) {
      TransportMode.ETHERNET -> {
        if (cur.role == DeviceRole.DISPLAY) {
          ethernetMonitor.refreshSnapshot()
          val ip = cur.ethernetLink.primaryIpv4
          if (!ip.isNullOrBlank()) {
            ethernetTransport.startServer(ip, cur.targetPort) {
              sequenceGuard.activeSessionId ?: ""
            }
          }
        } else {
          val ep =
            lastEthernetEndpoint
              ?: cur.targetIp.takeIf { it.isNotBlank() }?.let {
                ConnectionTarget.EthernetEndpoint(it, cur.targetPort)
              }
          if (ep != null) {
            scope.launch { connect(ep) }
          }
        }
      }
      TransportMode.USB_AOA -> {
        val report = refreshUsbProbe()
        val aoaDev = report.devices.firstOrNull { it.isAoaDevice } ?: report.devices.firstOrNull()
        val acc = report.accessories.firstOrNull { it.matchesAppFilter } ?: report.accessories.firstOrNull()
        scope.launch {
          when {
            cur.usbPhysicalRole == UsbPhysicalRole.ACCESSORY && acc != null ->
              connect(ConnectionTarget.UsbAccessoryTarget(acc.key))
            aoaDev != null ->
              connect(ConnectionTarget.UsbHostDevice(aoaDev.deviceName))
            acc != null ->
              connect(ConnectionTarget.UsbAccessoryTarget(acc.key))
            else ->
              handleOperationalError("NO_USB_PEER", "未探测到可用的 USB 对端设备或 Accessory")
          }
        }
      }
      TransportMode.WIFI_DIRECT -> Unit
    }
  }

  override suspend fun sendMessage(message: String): Boolean {
    return when (_connectionState.value.mode) {
      TransportMode.ETHERNET -> ethernetTransport.sendRawLine(message)
      TransportMode.USB_AOA ->
        when (_connectionState.value.usbPhysicalRole) {
          UsbPhysicalRole.HOST -> aoaHostTransport.sendRawLine(message)
          UsbPhysicalRole.ACCESSORY -> aoaAccessoryTransport.sendRawLine(message)
          UsbPhysicalRole.NONE -> false
        }
      TransportMode.WIFI_DIRECT -> false
    }
  }

  fun sendShowImage(imageId: ImageId) {
    val state = _connectionState.value
    if (state.role != DeviceRole.CONTROLLER || state.state != UnifiedTransportState.CONNECTED) {
      appendLog(LogCategory.ERR, "Ignored sendShowImage($imageId): wired channel not CONNECTED")
      return
    }
    sendShowImageInternal(imageId, attempt = 0)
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
      val sent = sendMessage(ProtocolCodec.encodeLine(cmd))
      if (!sent) {
        appendLog(LogCategory.ERR, "Failed to send wired SHOW_IMAGE($imageId, seq=$seq)")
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
        delay(ProtocolConstants.WIRED_ACK_TIMEOUT_MS)
        val current = _telemetry.value
        val stillWaiting =
          current.lastSentSeq == seq &&
            (current.ackStatus == AckStatus.PENDING || current.ackStatus == AckStatus.RETRYING)
        if (!stillWaiting) return@launch

        val latestTarget = current.targetImageId
        if (attempt < 2 &&
          latestTarget != null &&
          _connectionState.value.state == UnifiedTransportState.CONNECTED
        ) {
          appendLog(
            LogCategory.ERR,
            "Wired ACK timeout (>${ProtocolConstants.WIRED_ACK_TIMEOUT_MS}ms) for seq=$seq; retrying latest=$latestTarget"
          )
          sendShowImageInternal(latestTarget, attempt = attempt + 1)
        } else {
          appendLog(LogCategory.ERR, "Wired ACK failed after retries for ${latestTarget ?: imageId}")
          _telemetry.update { it.copy(ackStatus = AckStatus.FAILED) }
        }
      }
  }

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
      val sent = sendMessage(ProtocolCodec.encodeLine(ack))
      appendLog(
        LogCategory.PROTO,
        "Sent wired ACK(image=${command.imageId}, seq=${command.seq}, ok=$sent)"
      )
    }
  }

  fun sendShowQuestion(question: DemoQuestion) {
    val state = _connectionState.value
    if (state.role != DeviceRole.CONTROLLER || state.state != UnifiedTransportState.CONNECTED) {
      appendLog(LogCategory.ERR, "Ignored wired sendShowQuestion(${question.questionId}): not CONNECTED")
      return
    }
    lastPushedContentMode = DisplayContentMode.QUESTION
    questionHelper.sendShowQuestion(
      question = question,
      nextSeq = { ++currentSeqCounter },
      sessionId = activeControllerSessionId,
      ackTimeoutMs = ProtocolConstants.WIRED_ACK_TIMEOUT_MS,
      isConnected = { _connectionState.value.state == UnifiedTransportState.CONNECTED },
      sendLine = ::sendMessage,
      onLog = ::appendLog
    )
  }

  fun confirmQuestionDisplayed(command: DisplayedQuestionCommand) {
    if (_connectionState.value.role != DeviceRole.DISPLAY) return
    questionHelper.confirmQuestionRendered(
      command = command,
      sendLine = ::sendMessage,
      onLog = ::appendLog
    )
  }

  fun submitAnswer(option: QuestionOption) {
    if (_connectionState.value.role != DeviceRole.DISPLAY) return
    questionHelper.submitAnswer(
      option = option,
      isConnected = { _connectionState.value.state == UnifiedTransportState.CONNECTED },
      sendLine = ::sendMessage,
      onLog = ::appendLog
    )
  }

  fun submitAnswers(options: List<QuestionOption>) {
    if (_connectionState.value.role != DeviceRole.DISPLAY) return
    questionHelper.submitSelectedOptions(
      options = options,
      isConnected = { _connectionState.value.state == UnifiedTransportState.CONNECTED },
      sendLine = ::sendMessage,
      onLog = ::appendLog
    )
  }

  fun resetCurrentQuestionAnswer() {
    val state = _connectionState.value
    if (state.role != DeviceRole.CONTROLLER || state.state != UnifiedTransportState.CONNECTED) {
      appendLog(LogCategory.ERR, "Ignored wired resetCurrentQuestionAnswer: not CONNECTED")
      return
    }
    questionHelper.resetCurrentQuestionAnswer(
      sessionId = activeControllerSessionId,
      ackTimeoutMs = ProtocolConstants.WIRED_ACK_TIMEOUT_MS,
      isConnected = { _connectionState.value.state == UnifiedTransportState.CONNECTED },
      sendLine = ::sendMessage,
      onLog = ::appendLog
    )
  }

  fun retrySubmitAnswer() {
    if (_connectionState.value.role != DeviceRole.DISPLAY) return
    questionHelper.retrySubmitAnswer(
      isConnected = { _connectionState.value.state == UnifiedTransportState.CONNECTED },
      sendLine = ::sendMessage,
      onLog = ::appendLog
    )
  }

  fun clearAnswerRecords() {
    questionHelper.clearRecords()
  }

  fun sendShowDrawing(question: DrawingQuestion) {
    val state = _connectionState.value
    if (state.role != DeviceRole.CONTROLLER || state.state != UnifiedTransportState.CONNECTED) {
      appendLog(LogCategory.ERR, "Ignored wired sendShowDrawing(${question.questionId}): not CONNECTED")
      return
    }
    lastPushedContentMode = DisplayContentMode.DRAWING
    drawingHelper.sendShowDrawing(
      question = question,
      nextSeq = { ++currentSeqCounter },
      sessionId = activeControllerSessionId,
      ackTimeoutMs = ProtocolConstants.WIRED_ACK_TIMEOUT_MS,
      isConnected = { _connectionState.value.state == UnifiedTransportState.CONNECTED },
      sendLine = ::sendMessage,
      onLog = ::appendLog
    )
  }

  fun confirmDrawingDisplayed(command: DisplayedDrawingCommand) {
    if (_connectionState.value.role != DeviceRole.DISPLAY) return
    drawingHelper.confirmDrawingRendered(
      command = command,
      isConnected = { _connectionState.value.state == UnifiedTransportState.CONNECTED },
      sendLine = ::sendMessage,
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
      isConnected = { _connectionState.value.state == UnifiedTransportState.CONNECTED },
      sendLine = ::sendMessage,
      onLog = ::appendLog
    )
  }

  fun clearDrawingCanvas() {
    if (_connectionState.value.role != DeviceRole.DISPLAY) return
    drawingHelper.clearDisplayCanvas(
      isConnected = { _connectionState.value.state == UnifiedTransportState.CONNECTED },
      sendLine = ::sendMessage,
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
      isConnected = { _connectionState.value.state == UnifiedTransportState.CONNECTED },
      sendLine = ::sendMessage,
      onLog = ::appendLog
    )
  }

  fun clearSavedDrawings() {
    drawingHelper.clearSavedDrawings()
  }

  fun sendShowVoicePrompt(question: VoiceQuestion) {
    val state = _connectionState.value
    if (state.role != DeviceRole.CONTROLLER || state.state != UnifiedTransportState.CONNECTED) {
      appendLog(LogCategory.ERR, "Ignored wired sendShowVoicePrompt(${question.questionId}): not CONNECTED")
      return
    }
    lastPushedContentMode = DisplayContentMode.VOICE
    voiceHelper.sendShowVoicePrompt(
      question = question,
      nextSeq = { ++currentSeqCounter },
      sessionId = activeControllerSessionId,
      ackTimeoutMs = ProtocolConstants.WIRED_ACK_TIMEOUT_MS,
      isConnected = { _connectionState.value.state == UnifiedTransportState.CONNECTED },
      sendLine = ::sendMessage,
      onLog = ::appendLog
    )
  }

  fun gradeAndStopVoiceRecording(isCorrect: Boolean) {
    if (_connectionState.value.role != DeviceRole.CONTROLLER) return
    voiceHelper.gradeAndStopRecording(
      isCorrect = isCorrect,
      sessionId = activeControllerSessionId,
      isConnected = { _connectionState.value.state == UnifiedTransportState.CONNECTED },
      sendLine = ::sendMessage,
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
      isConnected = { _connectionState.value.state == UnifiedTransportState.CONNECTED },
      sendLine = ::sendMessage,
      onLog = ::appendLog
    )
  }

  fun sendShowCancellation(question: CancellationQuestion) {
    val state = _connectionState.value
    if (state.role != DeviceRole.CONTROLLER || state.state != UnifiedTransportState.CONNECTED) {
      appendLog(LogCategory.ERR, "Ignored wired sendShowCancellation(${question.questionId}): not CONNECTED")
      return
    }
    lastPushedContentMode = DisplayContentMode.CANCELLATION
    cancellationHelper.sendShowCancellation(
      question = question,
      nextSeq = { ++currentSeqCounter },
      sessionId = activeControllerSessionId,
      ackTimeoutMs = ProtocolConstants.WIRED_ACK_TIMEOUT_MS,
      isConnected = { _connectionState.value.state == UnifiedTransportState.CONNECTED },
      sendLine = ::sendMessage,
      onLog = ::appendLog
    )
  }

  fun confirmCancellationDisplayed(command: DisplayedCancellationCommand) {
    if (_connectionState.value.role != DeviceRole.DISPLAY) return
    cancellationHelper.confirmDisplayed(
      command = command,
      isConnected = { _connectionState.value.state == UnifiedTransportState.CONNECTED },
      sendLine = ::sendMessage,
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
    cancellationHelper.undoLastStroke(sendLine = ::sendMessage)
  }

  fun clearCancellationCanvas() {
    if (_connectionState.value.role != DeviceRole.DISPLAY) return
    cancellationHelper.clearCanvas(sendLine = ::sendMessage)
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
      isConnected = { _connectionState.value.state == UnifiedTransportState.CONNECTED },
      sendLine = ::sendMessage,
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
      isConnected = { _connectionState.value.state == UnifiedTransportState.CONNECTED },
      sendLine = ::sendMessage,
      onLog = ::appendLog
    )
  }

  fun clearCancellationRecords() {
    cancellationHelper.clearRecords()
  }

  fun setDisplayLocked(locked: Boolean) {
    val state = _connectionState.value
    if (state.role != DeviceRole.CONTROLLER || state.state != UnifiedTransportState.CONNECTED) {
      appendLog(LogCategory.ERR, "Ignored wired setDisplayLocked($locked): not CONNECTED")
      return
    }
    lockHelper.sendSetDisplayLock(
      locked = locked,
      nextSeq = { ++currentSeqCounter },
      sessionId = activeControllerSessionId,
      ackTimeoutMs = ProtocolConstants.WIRED_ACK_TIMEOUT_MS,
      isConnected = { _connectionState.value.state == UnifiedTransportState.CONNECTED },
      sendLine = ::sendMessage,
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
      isConnected = { _connectionState.value.state == UnifiedTransportState.CONNECTED },
      sendLine = ::sendMessage
    )
  }

  override suspend fun disconnect() {
    if (_connectionState.value.role == DeviceRole.CONTROLLER) {
      lockHelper.unlockBeforeControllerDisconnect(
        nextSeq = { ++currentSeqCounter },
        sessionId = activeControllerSessionId,
        isConnected = { _connectionState.value.state == UnifiedTransportState.CONNECTED },
        sendLine = ::sendMessage,
        onLog = ::appendLog
      )
    }
    manualDisconnectInProgress = true
    stopAllInternal(clearDisplayed = false, preserveRole = true)
    updateState {
      it.copy(
        state = UnifiedTransportState.DISCONNECTED,
        linkConnected = false,
        lastError = null
      )
    }
    appendLog(LogCategory.SESSION, "Manually disconnected wired session (auto-reconnect disabled)")
  }

  fun exitRole() {
    val wasController = _connectionState.value.role == DeviceRole.CONTROLLER
    val wasConnected = _connectionState.value.state == UnifiedTransportState.CONNECTED
    val sessionIdSnapshot = activeControllerSessionId
    val shouldUnlockBeforeClose = wasController && wasConnected && lockHelper.hasActiveOrDesiredLock()

    manualDisconnectInProgress = true
    _ethernetPeers.value = emptyList()
    _telemetry.value = ControllerTelemetry()
    _displayedCommand.value = null
    updateState {
      WiredConnectionState(
        mode = it.mode,
        state = UnifiedTransportState.IDLE,
        role = null,
        localDeviceName = it.localDeviceName,
        targetIp = it.targetIp
      )
    }
    exitJob?.cancel()
    if (shouldUnlockBeforeClose) {
      exitJob =
        scope.launch {
          lockHelper.unlockBeforeControllerDisconnect(
            nextSeq = { ++currentSeqCounter },
            sessionId = sessionIdSnapshot,
            isConnected = { true },
            sendLine = ::sendMessage,
            onLog = ::appendLog,
            timeoutMs = 250L
          )
          stopAllInternal(clearDisplayed = true, preserveRole = false)
          appendLog(LogCategory.SESSION, "Exited wired role (Display unlocked)")
        }
    } else {
      exitJob = null
      stopAllInternal(clearDisplayed = true, preserveRole = false)
      appendLog(LogCategory.SESSION, "Exited wired role")
    }
  }

  override fun getState(): UnifiedTransportState = _connectionState.value.state

  override fun dispose() {
    manualDisconnectInProgress = true
    exitJob?.cancel()
    exitJob = null
    stopAllInternal(clearDisplayed = true, preserveRole = false)
    voiceHelper.dispose()
    cancellationHelper.cancelTimers()
    lockHelper.cancelTimers()
    ethernetNsd.dispose()
  }

  private fun stopAllInternal(clearDisplayed: Boolean, preserveRole: Boolean) {
    ackTimeoutJob?.cancel()
    ackTimeoutJob = null
    reconnectJob?.cancel()
    reconnectJob = null
    ethernetMonitorCollectJob?.cancel()
    ethernetMonitorCollectJob = null
    lastActiveServerIp = null

    ethernetNsd.stopDiscovery()
    ethernetNsd.unregisterService()
    ethernetTransport.stop()
    if (!preserveRole) {
      ethernetMonitor.stop()
    }
    aoaHostTransport.stop()
    aoaAccessoryTransport.stop()
    if (!preserveRole) {
      aoaHostTransport.unregisterReceiver()
      aoaAccessoryTransport.unregisterReceiver()
    }

    if (clearDisplayed) {
      _displayedCommand.value = null
      sequenceGuard.reset()
      ackedMessageIds.clear()
      lastPushedContentMode = DisplayContentMode.NONE
      _displayContentMode.value = DisplayContentMode.NONE
    }
    questionHelper.resetAll(preserveDisplayContent = !clearDisplayed)
    drawingHelper.resetAll(preserveDisplayContent = !clearDisplayed)
    voiceHelper.resetAll(preserveDisplayContent = !clearDisplayed)
    cancellationHelper.resetAll(preserveDisplayContent = !clearDisplayed)
    lockHelper.resetAll(
      preserveLockState = !clearDisplayed && _connectionState.value.role == DeviceRole.DISPLAY
    )
  }

  // ---- Ethernet Callbacks ----

  override fun onEthernetSocketConnected(localEndpoint: String, remoteEndpoint: String) {
    reconnectJob?.cancel()
    reconnectJob = null
    val roleLabel =
      if (_connectionState.value.role == DeviceRole.DISPLAY) {
        "TCP 服务端 ($localEndpoint)"
      } else {
        "TCP 客户端 ($localEndpoint)"
      }
    updateState {
      it.copy(
        state = UnifiedTransportState.HANDSHAKING,
        linkConnected = true,
        transportRoleLabel = roleLabel,
        remoteEndpointLabel = remoteEndpoint,
        reconnectAttempt = 0,
        lastError = null
      )
    }
    sendHello()
  }

  override fun onEthernetLineReceived(rawLine: String) = handleInboundLine(rawLine)

  override fun onEthernetSocketDisconnected(reason: String) = handleLinkDisconnected(reason)

  override fun onEthernetSocketError(code: String, message: String) =
    handleOperationalError(code, message)

  override fun onEthernetLog(category: LogCategory, message: String) = appendLog(category, message)

  // ---- AOA Callbacks ----

  override fun onAoaStageChanged(stage: AoaStage, physicalRole: UsbPhysicalRole) {
    val mappedState =
      when (stage) {
        AoaStage.IDLE -> UnifiedTransportState.IDLE
        AoaStage.PROBING -> UnifiedTransportState.DETECTING
        AoaStage.WAITING_PERMISSION -> UnifiedTransportState.PERMISSION_REQUIRED
        AoaStage.PERMISSION_DENIED -> UnifiedTransportState.PERMISSION_REQUIRED
        AoaStage.CHECKING_AOA_PROTOCOL,
        AoaStage.SENDING_AOA_IDENTITY,
        AoaStage.WAITING_REENUMERATION,
        AoaStage.OPENING_CHANNEL -> UnifiedTransportState.CONNECTING
        AoaStage.STREAM_READY -> UnifiedTransportState.HANDSHAKING
        AoaStage.FAILED -> UnifiedTransportState.ERROR
      }
    updateState {
      it.copy(
        aoaStage = stage,
        usbPhysicalRole = if (physicalRole != UsbPhysicalRole.NONE) physicalRole else it.usbPhysicalRole,
        state = if (it.state == UnifiedTransportState.CONNECTED && stage != AoaStage.FAILED) it.state else mappedState,
        transportRoleLabel =
          if (physicalRole != UsbPhysicalRole.NONE) physicalRole.labelZh else it.transportRoleLabel
      )
    }
  }

  override fun onAoaStreamConnected(physicalRole: UsbPhysicalRole, detail: String) {
    reconnectJob?.cancel()
    reconnectJob = null
    updateState {
      it.copy(
        state = UnifiedTransportState.HANDSHAKING,
        usbPhysicalRole = physicalRole,
        aoaStage = AoaStage.STREAM_READY,
        linkConnected = true,
        transportRoleLabel = detail,
        remoteEndpointLabel = detail,
        reconnectAttempt = 0,
        lastError = null
      )
    }
    sendHello()
  }

  override fun onAoaLineReceived(rawLine: String) = handleInboundLine(rawLine)

  override fun onAoaDisconnected(reason: String) {
    updateState { it.copy(aoaStage = AoaStage.IDLE) }
    handleLinkDisconnected(reason)
  }

  override fun onAoaError(code: String, message: String) = handleOperationalError(code, message)

  override fun onAoaProbeRefreshRequested() {
    if (_connectionState.value.mode == TransportMode.USB_AOA) {
      scope.launch { refreshUsbProbe() }
    }
  }

  override fun onAoaLog(category: LogCategory, message: String) = appendLog(category, message)

  // ---- Shared Protocol Handling ----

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
      val ok = sendMessage(ProtocolCodec.encodeLine(hello))
      appendLog(
        LogCategory.PROTO,
        "Sent wired HELLO role=${role.wireValue} session=${helloSessionId.take(8)} ok=$ok"
      )
    }
  }

  private fun handleInboundLine(rawLine: String) {
    _events.tryEmit(TransportEvent.LineReceived(rawLine))
    when (val decoded = ProtocolCodec.decode(rawLine)) {
      is DecodeResult.Failure -> {
        appendLog(LogCategory.ERR, "Rejected wired frame (${decoded.code}): ${decoded.reason}")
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
          sendLine = ::sendMessage,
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
          sendLine = ::sendMessage,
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
          sendLine = ::sendMessage,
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
          sendLine = ::sendMessage,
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
          sendLine = ::sendMessage,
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
          isConnected = { _connectionState.value.state == UnifiedTransportState.CONNECTED },
          sendProtocolError = ::sendProtocolError,
          sendLine = ::sendMessage,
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
          sendLine = ::sendMessage,
          onLog = ::appendLog
        )
      }
      is ProtocolMessage.VoiceAudioChunk -> {
        if (_connectionState.value.role != DeviceRole.CONTROLLER) return
        voiceHelper.handleVoiceAudioChunk(
          msg = msg,
          activeControllerSessionId = activeControllerSessionId,
          sendLine = ::sendMessage,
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
          sendLine = ::sendMessage,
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
          sendLine = ::sendMessage,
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
          sendLine = ::sendMessage,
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
      is ProtocolMessage.Pong -> Unit
      is ProtocolMessage.ErrorMsg -> {
        appendLog(LogCategory.ERR, "Remote wired ERROR [${msg.code}]: ${msg.message}")
        _events.tryEmit(TransportEvent.ErrorOccurred(msg.code, msg.message))
        if (msg.code == "ROLE_CONFLICT" ||
          msg.code == "UNSUPPORTED_VERSION" ||
          msg.code == "INVALID_APP" ||
          msg.code == "SECOND_CLIENT_REJECTED"
        ) {
          manualDisconnectInProgress = true
          updateState {
            it.copy(
              state = UnifiedTransportState.ERROR,
              linkConnected = false,
              lastError = "${msg.code}: ${msg.message}"
            )
          }
          ethernetTransport.stop()
          aoaHostTransport.stop()
          aoaAccessoryTransport.stop()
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
        appendLog(LogCategory.ERR, "Wired handshake rejected [${validation.code}]: ${validation.reason}")
        sendProtocolError(validation.code, validation.reason)
        manualDisconnectInProgress = true
        updateState {
          it.copy(
            state = UnifiedTransportState.ERROR,
            linkConnected = false,
            lastError = "${validation.code}: ${validation.reason}"
          )
        }
        ethernetTransport.stop()
        aoaHostTransport.stop()
        aoaAccessoryTransport.stop()
      }
      is HandshakeValidation.Accepted -> {
        if (localRole == DeviceRole.DISPLAY) {
          sequenceGuard.bindSession(validation.resolvedSessionId)
        }
        val peerLabel = peerHello.deviceName?.takeIf { it.isNotBlank() } ?: peerHello.deviceId
        updateState {
          it.copy(
            state = UnifiedTransportState.CONNECTED,
            peerName = peerLabel,
            sessionId = validation.resolvedSessionId,
            lastError = null
          )
        }
        appendLog(
          LogCategory.PROTO,
          "Wired HELLO CONNECTED with $peerLabel (${validation.peerRole.wireValue}) session=${validation.resolvedSessionId.take(8)}"
        )

        if (localRole == DeviceRole.CONTROLLER) {
          val pendingQuestion = questionHelper.questionToResyncOnReconnect()
          val pendingDrawing = drawingHelper.drawingToResyncOnReconnect()
          val pendingTarget = _telemetry.value.targetImageId
          when (lastPushedContentMode) {
            DisplayContentMode.QUESTION -> {
              if (pendingQuestion != null) {
                appendLog(LogCategory.SESSION, "Syncing latest active question=${pendingQuestion.questionId} after wired reconnect")
                sendShowQuestion(pendingQuestion)
              }
            }
            DisplayContentMode.DRAWING -> {
              if (pendingDrawing != null) {
                appendLog(LogCategory.SESSION, "Syncing active drawing=${pendingDrawing.questionId} after wired reconnect")
                sendShowDrawing(pendingDrawing)
              }
            }
            DisplayContentMode.IMAGE -> {
              if (pendingTarget != null) {
                appendLog(LogCategory.SESSION, "Syncing latest target image=$pendingTarget after wired reconnect")
                sendShowImageInternal(pendingTarget, attempt = 0)
              }
            }
            DisplayContentMode.VOICE -> {
              val pendingVoice = voiceHelper.voiceToResyncOnReconnect()
              if (pendingVoice != null) {
                appendLog(LogCategory.SESSION, "Syncing voice prompt=${pendingVoice.questionId} after wired reconnect")
                sendShowVoicePrompt(pendingVoice)
              }
            }
            DisplayContentMode.CANCELLATION -> {
              val pendingCancel = cancellationHelper.cancellationToResyncOnReconnect()
              if (pendingCancel != null) {
                appendLog(LogCategory.SESSION, "Syncing cancellation=${pendingCancel.questionId} after wired reconnect")
                sendShowCancellation(pendingCancel)
              }
            }
            DisplayContentMode.NONE -> Unit
          }
          lockHelper.lockToResyncOnReconnect()?.let { targetLocked ->
            appendLog(LogCategory.SESSION, "Syncing Display lock=$targetLocked after wired reconnect")
            setDisplayLocked(targetLocked)
          }
        } else if (localRole == DeviceRole.DISPLAY) {
          questionHelper.retrySubmitAnswer(
            isConnected = { _connectionState.value.state == UnifiedTransportState.CONNECTED },
            sendLine = ::sendMessage,
            onLog = ::appendLog
          )
          drawingHelper.retrySubmitFinishIfPending(
            isConnected = { _connectionState.value.state == UnifiedTransportState.CONNECTED },
            sendLine = ::sendMessage,
            onLog = ::appendLog
          )
          cancellationHelper.retrySubmitFinish(
            isConnected = { _connectionState.value.state == UnifiedTransportState.CONNECTED },
            sendLine = ::sendMessage,
            onLog = ::appendLog
          )
          lockHelper.resyncStatusOnHello(
            sessionId = validation.resolvedSessionId,
            isConnected = { _connectionState.value.state == UnifiedTransportState.CONNECTED },
            sendLine = ::sendMessage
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
          "Accepted wired SHOW_IMAGE image=${check.imageId} seq=${check.seq}"
        )
        questionHelper.markImageAccepted()
        _displayContentMode.value = DisplayContentMode.IMAGE
        _displayedCommand.value = cmd
      }
      is SequenceCheckResult.DuplicateAck -> {
        appendLog(
          LogCategory.PROTO,
          "Duplicate wired SHOW_IMAGE seq=${check.seq}; resending ACK"
        )
        val current = _displayedCommand.value
        if (current != null && current.imageId == check.imageId) {
          scope.launch(Dispatchers.IO) {
            sendMessage(
              ProtocolCodec.encodeLine(
                ProtocolMessage.Ack(
                  sessionId = msg.sessionId,
                  messageId = msg.messageId,
                  seq = msg.seq,
                  imageId = check.imageId
                )
              )
            )
          }
        }
      }
      is SequenceCheckResult.Reject -> {
        appendLog(LogCategory.ERR, "Rejected wired SHOW_IMAGE [${check.code}]: ${check.reason}")
        if (check.code == "SESSION_MISMATCH" || check.code == "NO_ACTIVE_SESSION") {
          sendProtocolError(check.code, check.reason)
        }
      }
    }
  }

  private fun handleAck(ack: ProtocolMessage.Ack) {
    if (_connectionState.value.role != DeviceRole.CONTROLLER) return
    if (ack.sessionId != activeControllerSessionId) {
      appendLog(LogCategory.ERR, "Ignored wired ACK from wrong session ${ack.sessionId}")
      return
    }
    val current = _telemetry.value
    if (ack.seq < current.lastSentSeq) {
      appendLog(
        LogCategory.PROTO,
        "Ignored superseded wired ACK seq=${ack.seq} (target seq=${current.lastSentSeq})"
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
        "Received wired ACK image=${ack.imageId} seq=${ack.seq} RTT=${rttMs}ms"
      )
      _telemetry.update { prev ->
        val nextSamples = (prev.rttSamplesMs + rttMs).takeLast(500)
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
      sendMessage(
        ProtocolCodec.encodeLine(
          ProtocolMessage.Pong(sessionId = ping.sessionId, messageId = ping.messageId)
        )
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
      sendMessage(
        ProtocolCodec.encodeLine(
          ProtocolMessage.ErrorMsg(
            sessionId = sessionId,
            messageId = UUID.randomUUID().toString(),
            code = code,
            message = reason
          )
        )
      )
    }
  }

  private fun handleLinkDisconnected(reason: String) {
    appendLog(LogCategory.SOCK, "Wired link disconnected: $reason")
    ackTimeoutJob?.cancel()
    questionHelper.cancelTimers()
    drawingHelper.cancelTimers()
    lockHelper.cancelTimers()
    if (manualDisconnectInProgress || _connectionState.value.role == null) return

    updateState {
      it.copy(
        state = UnifiedTransportState.DISCONNECTED,
        linkConnected = false,
        lastError = "有线通道已断开: $reason"
      )
    }

    if (_connectionState.value.mode == TransportMode.ETHERNET &&
      _connectionState.value.role == DeviceRole.CONTROLLER &&
      lastEthernetEndpoint != null
    ) {
      scheduleWiredReconnect()
    }
  }

  private fun scheduleWiredReconnect() {
    if (reconnectJob?.isActive == true) return
    reconnectJob =
      scope.launch {
        val backoffs = listOf(1_000L, 2_000L, 4_000L, 8_000L)
        for ((idx, delayMs) in backoffs.withIndex()) {
          if (manualDisconnectInProgress || _connectionState.value.role != DeviceRole.CONTROLLER) {
            return@launch
          }
          if (_connectionState.value.mode != TransportMode.ETHERNET) return@launch
          if (_connectionState.value.linkConnected) return@launch

          updateState {
            it.copy(
              state = UnifiedTransportState.RECONNECTING,
              reconnectAttempt = idx + 1
            )
          }
          appendLog(
            LogCategory.SOCK,
            "Ethernet auto-reconnect (${idx + 1}/${backoffs.size}) in ${delayMs}ms..."
          )
          delay(delayMs)
          if (manualDisconnectInProgress || _connectionState.value.linkConnected) return@launch

          val snap = _connectionState.value.ethernetLink
          val ep = lastEthernetEndpoint
          if (snap.hasUsableIpv4 && ep != null) {
            connect(ep)
            delay(2_500L)
            if (_connectionState.value.linkConnected) return@launch
          }
        }
        if (!_connectionState.value.linkConnected && !manualDisconnectInProgress) {
          updateState {
            it.copy(
              state = UnifiedTransportState.DISCONNECTED,
              reconnectAttempt = 0,
              lastError = "Ethernet 自动重连已达上限，请确认网线/IP 后点击重试"
            )
          }
        }
      }
  }

  private fun handleOperationalError(code: String, message: String) {
    appendLog(LogCategory.ERR, "[$code] $message")
    _events.tryEmit(TransportEvent.ErrorOccurred(code, message))
    updateState {
      it.copy(
        state = if (it.state == UnifiedTransportState.CONNECTED) it.state else UnifiedTransportState.ERROR,
        lastError = message
      )
    }
  }

  private fun updateState(transform: (WiredConnectionState) -> WiredConnectionState) {
    val updated = transform(_connectionState.value)
    _connectionState.value = updated
    _events.tryEmit(TransportEvent.StateChanged(updated.state, updated.lastError))
  }

  private fun appendLog(category: LogCategory, message: String) {
    val entry =
      LogEntry(
        id = logCounter.incrementAndGet(),
        timestampMs = System.currentTimeMillis(),
        category = category,
        message = message
      )
    _logs.update { current -> (current + entry).takeLast(300) }
    _events.tryEmit(TransportEvent.LogAppended(entry))
  }

  private fun defaultDeviceName(): String {
    val model = Build.MODEL?.takeIf { it.isNotBlank() } ?: "AndroidPad"
    return model.take(24)
  }
}
