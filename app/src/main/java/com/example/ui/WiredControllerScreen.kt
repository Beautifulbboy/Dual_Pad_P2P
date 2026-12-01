package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Cable
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SettingsEthernet
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.p2p.model.CancellationQuestion
import com.example.p2p.model.ControllerCancellationTelemetry
import com.example.p2p.model.ControllerDisplayLockState
import com.example.p2p.model.ControllerDrawingTelemetry
import com.example.p2p.model.ControllerQuestionTelemetry
import com.example.p2p.model.ControllerTelemetry
import com.example.p2p.model.ControllerVoiceTelemetry
import com.example.p2p.model.DemoQuestion
import com.example.p2p.model.DrawingQuestion
import com.example.p2p.model.ImageId
import com.example.p2p.model.LogEntry
import com.example.p2p.model.TransportMode
import com.example.p2p.model.VoiceQuestion
import com.example.p2p.wired.EthernetPeer
import com.example.p2p.wired.ProbedUsbAccessory
import com.example.p2p.wired.ProbedUsbDevice
import com.example.p2p.wired.UnifiedTransportState
import com.example.p2p.wired.WiredConnectionState
import com.example.ui.theme.LabAmber
import com.example.ui.theme.LabAmberContainer
import com.example.ui.theme.LabBackground
import com.example.ui.theme.LabCoral
import com.example.ui.theme.LabCyan
import com.example.ui.theme.LabEmerald
import com.example.ui.theme.LabEmeraldContainer
import com.example.ui.theme.LabOutline
import com.example.ui.theme.LabSurface
import com.example.ui.theme.LabSurfaceElevated
import com.example.ui.theme.LabTextMuted
import com.example.ui.theme.LabTextSecondary

@Composable
fun WiredControllerScreen(
  wiredState: WiredConnectionState,
  ethernetPeers: List<EthernetPeer>,
  telemetry: ControllerTelemetry,
  questionTelemetry: ControllerQuestionTelemetry,
  drawingTelemetry: ControllerDrawingTelemetry,
  voiceTelemetry: ControllerVoiceTelemetry,
  cancellationTelemetry: ControllerCancellationTelemetry,
  displayLockState: ControllerDisplayLockState,
  logs: List<LogEntry>,
  onBack: () -> Unit,
  onRefreshEthernetLink: () -> Unit,
  onStartEthernetNsd: () -> Unit,
  onConnectEthernetManual: (String, Int) -> Unit,
  onConnectEthernetPeer: (EthernetPeer) -> Unit,
  onRefreshUsbProbe: () -> Unit,
  onConnectUsbHost: (String) -> Unit,
  onOpenUsbAccessory: (String) -> Unit,
  onRetry: () -> Unit,
  onDisconnect: () -> Unit,
  onSendImage: (ImageId) -> Unit,
  onSendQuestion: (DemoQuestion) -> Unit,
  onResetQuestionAnswer: () -> Unit,
  onClearAnswerRecords: () -> Unit,
  onSendDrawing: (DrawingQuestion) -> Unit,
  onClearSavedDrawings: () -> Unit,
  onSendVoicePrompt: (VoiceQuestion) -> Unit,
  onGradeVoice: (Boolean) -> Unit,
  onTogglePlayVoiceRecording: (String) -> Unit,
  onClearVoiceRecords: () -> Unit,
  onStartCancellation: (CancellationQuestion) -> Unit,
  onToggleCancellationTileAdjustment: (Int) -> Unit,
  onResetCancellationManualAdjustments: () -> Unit,
  onAdjustCancellationFinalScore: (Int) -> Unit,
  onConfirmCancellationFinalGrade: () -> Unit,
  onClearCancellationRecords: () -> Unit,
  onToggleDisplayLock: () -> Unit,
  onClearLogs: () -> Unit
) {
  BackHandler { onBack() }
  KeepScreenOnEffect()

  var logsExpanded by rememberSaveable { mutableStateOf(true) }
  var controlTab by rememberSaveable { mutableStateOf(0) }

  Scaffold(
    containerColor = LabBackground,
    contentWindowInsets = WindowInsets.safeDrawing
  ) { innerPadding ->
    Column(
      modifier = Modifier.fillMaxSize().padding(innerPadding).padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
      WiredControllerTopBar(
        wiredState = wiredState,
        displayLockState = displayLockState,
        onToggleDisplayLock = onToggleDisplayLock,
        onBack = onBack,
        onRetry = onRetry,
        onDisconnect = onDisconnect
      )

      ControllerDisplayLockBanner(lockState = displayLockState)

      if (wiredState.state == UnifiedTransportState.RECONNECTING) {
        WarningBanner(
          text = "有线通道正在自动重连（第 ${wiredState.reconnectAttempt}/4 次），已锁定图片发送，禁止回退 Wi-Fi",
          isError = false
        )
      } else {
        wiredState.lastError?.let { err ->
          WarningBanner(
            text = err,
            isError =
              wiredState.state == UnifiedTransportState.ERROR ||
                wiredState.state == UnifiedTransportState.UNSUPPORTED ||
                wiredState.state == UnifiedTransportState.DISCONNECTED
          )
        }
      }

      BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isWide = maxWidth >= 760.dp
        if (isWide) {
          Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
          ) {
            Column(
              modifier = Modifier.weight(1.05f).fillMaxHeight().verticalScroll(rememberScrollState()),
              verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
              if (wiredState.mode == TransportMode.ETHERNET) {
                EthernetControllerPanel(
                  wiredState = wiredState,
                  ethernetPeers = ethernetPeers,
                  onRefreshLink = onRefreshEthernetLink,
                  onStartNsd = onStartEthernetNsd,
                  onConnectManual = onConnectEthernetManual,
                  onConnectPeer = onConnectEthernetPeer
                )
              } else {
                UsbAoaChannelPanel(
                  wiredState = wiredState,
                  onRefreshProbe = onRefreshUsbProbe,
                  onConnectHost = onConnectUsbHost,
                  onOpenAccessory = onOpenUsbAccessory
                )
              }
              DebugLogPanel(
                logs = logs,
                expanded = logsExpanded,
                onToggleExpand = { logsExpanded = !logsExpanded },
                onClearLogs = onClearLogs
              )
            }

            Column(
              modifier = Modifier.weight(0.95f).fillMaxHeight().verticalScroll(rememberScrollState()),
              verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
              ControllerInteractionTabs(
                selectedTab = controlTab,
                onSelectTab = { controlTab = it }
              )
              when (controlTab) {
                0 -> {
                  SharedQuestionControlPanel(
                    isReady = wiredState.state == UnifiedTransportState.CONNECTED,
                    questionTelemetry = questionTelemetry,
                    onSendQuestion = onSendQuestion,
                    onResetQuestionAnswer = onResetQuestionAnswer,
                    onClearRecords = onClearAnswerRecords
                  )
                }
                1 -> {
                  SharedDrawingControlPanel(
                    isReady = wiredState.state == UnifiedTransportState.CONNECTED,
                    drawingTelemetry = drawingTelemetry,
                    onSendDrawing = onSendDrawing,
                    onClearSavedDrawings = onClearSavedDrawings
                  )
                }
                2 -> {
                  SharedCancellationControlPanel(
                    isReady = wiredState.state == UnifiedTransportState.CONNECTED,
                    telemetry = cancellationTelemetry,
                    onStartCancellation = onStartCancellation,
                    onToggleTileAdjustment = onToggleCancellationTileAdjustment,
                    onResetManualAdjustments = onResetCancellationManualAdjustments,
                    onAdjustFinalScore = onAdjustCancellationFinalScore,
                    onConfirmFinalGrade = onConfirmCancellationFinalGrade,
                    onClearRecords = onClearCancellationRecords
                  )
                }
                3 -> {
                  SharedVoiceControlPanel(
                    isReady = wiredState.state == UnifiedTransportState.CONNECTED,
                    voiceTelemetry = voiceTelemetry,
                    onSendVoicePrompt = onSendVoicePrompt,
                    onGradeAndStop = onGradeVoice,
                    onTogglePlayRecording = onTogglePlayVoiceRecording,
                    onClearRecords = onClearVoiceRecords
                  )
                }
                else -> {
                  SharedStimulusControlPanel(
                    isReady = wiredState.state == UnifiedTransportState.CONNECTED,
                    telemetry = telemetry,
                    onSendImage = onSendImage
                  )
                  SharedTelemetrySummaryCard(
                    sessionId = wiredState.sessionId,
                    telemetry = telemetry
                  )
                }
              }
            }
          }
        } else {
          Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
          ) {
            ControllerInteractionTabs(
              selectedTab = controlTab,
              onSelectTab = { controlTab = it }
            )
            when (controlTab) {
              0 -> {
                SharedQuestionControlPanel(
                  isReady = wiredState.state == UnifiedTransportState.CONNECTED,
                  questionTelemetry = questionTelemetry,
                  onSendQuestion = onSendQuestion,
                  onResetQuestionAnswer = onResetQuestionAnswer,
                  onClearRecords = onClearAnswerRecords
                )
              }
              1 -> {
                SharedDrawingControlPanel(
                  isReady = wiredState.state == UnifiedTransportState.CONNECTED,
                  drawingTelemetry = drawingTelemetry,
                  onSendDrawing = onSendDrawing,
                  onClearSavedDrawings = onClearSavedDrawings
                )
              }
              2 -> {
                SharedCancellationControlPanel(
                  isReady = wiredState.state == UnifiedTransportState.CONNECTED,
                  telemetry = cancellationTelemetry,
                  onStartCancellation = onStartCancellation,
                  onToggleTileAdjustment = onToggleCancellationTileAdjustment,
                  onResetManualAdjustments = onResetCancellationManualAdjustments,
                  onAdjustFinalScore = onAdjustCancellationFinalScore,
                  onConfirmFinalGrade = onConfirmCancellationFinalGrade,
                  onClearRecords = onClearCancellationRecords
                )
              }
              3 -> {
                SharedVoiceControlPanel(
                  isReady = wiredState.state == UnifiedTransportState.CONNECTED,
                  voiceTelemetry = voiceTelemetry,
                  onSendVoicePrompt = onSendVoicePrompt,
                  onGradeAndStop = onGradeVoice,
                  onTogglePlayRecording = onTogglePlayVoiceRecording,
                  onClearRecords = onClearVoiceRecords
                )
              }
              else -> {
                SharedStimulusControlPanel(
                  isReady = wiredState.state == UnifiedTransportState.CONNECTED,
                  telemetry = telemetry,
                  onSendImage = onSendImage
                )
                SharedTelemetrySummaryCard(
                  sessionId = wiredState.sessionId,
                  telemetry = telemetry
                )
              }
            }
            if (wiredState.mode == TransportMode.ETHERNET) {
              EthernetControllerPanel(
                wiredState = wiredState,
                ethernetPeers = ethernetPeers,
                onRefreshLink = onRefreshEthernetLink,
                onStartNsd = onStartEthernetNsd,
                onConnectManual = onConnectEthernetManual,
                onConnectPeer = onConnectEthernetPeer
              )
            } else {
              UsbAoaChannelPanel(
                wiredState = wiredState,
                onRefreshProbe = onRefreshUsbProbe,
                onConnectHost = onConnectUsbHost,
                onOpenAccessory = onOpenUsbAccessory
              )
            }
            DebugLogPanel(
              logs = logs,
              expanded = logsExpanded,
              onToggleExpand = { logsExpanded = !logsExpanded },
              onClearLogs = onClearLogs
            )
          }
        }
      }
    }
  }
}

@Composable
private fun WiredControllerTopBar(
  wiredState: WiredConnectionState,
  displayLockState: ControllerDisplayLockState,
  onToggleDisplayLock: () -> Unit,
  onBack: () -> Unit,
  onRetry: () -> Unit,
  onDisconnect: () -> Unit
) {
  Surface(
    color = LabSurface,
    shape = RoundedCornerShape(14.dp),
    modifier = Modifier.fillMaxWidth().border(1.dp, LabOutline, RoundedCornerShape(14.dp))
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
      modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
      IconButton(
        onClick = onBack,
        modifier = Modifier.minimumInteractiveComponentSize().testTag("wired_controller_back_button")
      ) {
        Icon(
          imageVector = Icons.AutoMirrored.Filled.ArrowBack,
          contentDescription = "返回首页",
          tint = MaterialTheme.colorScheme.onSurface
        )
      }

      Column(modifier = Modifier.weight(1f)) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          Text(
            text = "主控端 · ${wiredState.localDeviceName}",
            style = MaterialTheme.typography.titleLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
          )
          Text(
            text = wiredState.mode.labelZh,
            style = MaterialTheme.typography.labelSmall,
            color = LabCyan,
            modifier =
              Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(LabCyan.copy(alpha = 0.16f))
                .padding(horizontal = 8.dp, vertical = 2.dp)
          )
        }
        Text(
          text =
            buildString {
              wiredState.peerName?.let { append("对端: $it · ") }
              append(wiredState.transportRoleLabel)
              wiredState.remoteEndpointLabel?.let { append(" -> $it") }
            },
          style = MaterialTheme.typography.labelSmall,
          color = LabTextSecondary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
      }

      UnifiedStatusPill(state = wiredState.state)

      DisplayLockControlButton(
        lockState = displayLockState,
        isConnected = wiredState.state == UnifiedTransportState.CONNECTED,
        onToggleLock = onToggleDisplayLock
      )

      if (wiredState.state == UnifiedTransportState.DISCONNECTED ||
        wiredState.state == UnifiedTransportState.ERROR ||
        wiredState.state == UnifiedTransportState.PERMISSION_REQUIRED
      ) {
        OutlinedButton(
          onClick = onRetry,
          modifier = Modifier.minimumInteractiveComponentSize().testTag("wired_retry_button")
        ) {
          Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.width(4.dp))
          Text("重试")
        }
      }

      if (wiredState.linkConnected ||
        wiredState.state == UnifiedTransportState.CONNECTED ||
        wiredState.state == UnifiedTransportState.CONNECTING ||
        wiredState.state == UnifiedTransportState.HANDSHAKING ||
        wiredState.state == UnifiedTransportState.RECONNECTING
      ) {
        DisconnectButton(onClick = onDisconnect)
      }
    }
  }
}

@Composable
private fun EthernetControllerPanel(
  wiredState: WiredConnectionState,
  ethernetPeers: List<EthernetPeer>,
  onRefreshLink: () -> Unit,
  onStartNsd: () -> Unit,
  onConnectManual: (String, Int) -> Unit,
  onConnectPeer: (EthernetPeer) -> Unit
) {
  var ipInput by rememberSaveable { mutableStateOf(wiredState.targetIp.ifBlank { "192.168.77.11" }) }
  var portInput by rememberSaveable { mutableStateOf(wiredState.targetPort.toString()) }
  var inputError by rememberSaveable { mutableStateOf<String?>(null) }

  LaunchedEffect(wiredState.targetIp) {
    if (wiredState.targetIp.isNotBlank() && wiredState.targetIp != ipInput) {
      ipInput = wiredState.targetIp
    }
  }

  val snap = wiredState.ethernetLink

  Surface(
    color = LabSurface,
    shape = RoundedCornerShape(16.dp),
    modifier = Modifier.fillMaxWidth().border(1.dp, LabOutline, RoundedCornerShape(16.dp))
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          Icon(Icons.Default.SettingsEthernet, contentDescription = null, tint = LabCyan)
          Text(
            text = "路线一：USB Ethernet 链路与连接",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
          )
        }
        OutlinedButton(
          onClick = onRefreshLink,
          modifier = Modifier.minimumInteractiveComponentSize().testTag("refresh_eth_link_button")
        ) {
          Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.width(4.dp))
          Text("刷新网卡")
        }
      }

      // Local Ethernet Link Info
      Column(
        modifier =
          Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(LabSurfaceElevated)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
      ) {
        Text(
          text =
            if (snap.available) {
              "网卡接口: ${snap.interfaceName ?: "ethernet"} · 本机 IPv4: ${snap.ipv4Addresses.joinToString { it.cidr }.ifBlank { "未分配 IPv4" }}"
            } else {
              "未检测到系统 TRANSPORT_ETHERNET 网络（请连接 USB-C/OTG 转 RJ45 网卡与网线）"
            },
          style = MaterialTheme.typography.bodyMedium,
          color = if (snap.hasUsableIpv4) LabEmerald else LabAmber
        )
        Text(
          text =
            "路由: ${snap.routesSummary ?: "-"} · 互联网能力: ${if (snap.hasInternetCapability) "有(仅作记录)" else "无外网(预期离线链路)"} · 禁止回退 Wi-Fi",
          style = MaterialTheme.typography.labelSmall,
          color = LabTextSecondary
        )
      }

      // Manual IP Baseline
      Text(
        text = "手动 IP 直连（基线推荐先测）",
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurface
      )
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
      ) {
        OutlinedTextField(
          value = ipInput,
          onValueChange = {
            ipInput = it
            inputError = null
          },
          label = { Text("展示端 IPv4") },
          placeholder = { Text("192.168.77.11") },
          singleLine = true,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
          colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = LabCyan, unfocusedBorderColor = LabOutline),
          modifier = Modifier.weight(1.7f).testTag("ethernet_target_ip_input")
        )
        OutlinedTextField(
          value = portInput,
          onValueChange = {
            portInput = it.filter { ch -> ch.isDigit() }
            inputError = null
          },
          label = { Text("端口") },
          singleLine = true,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
          colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = LabCyan, unfocusedBorderColor = LabOutline),
          modifier = Modifier.weight(0.8f).testTag("ethernet_target_port_input")
        )
        Button(
          onClick = {
            val cleanIp = ipInput.trim()
            val port = portInput.toIntOrNull()
            when {
              cleanIp.isBlank() || !isValidIpv4Format(cleanIp) ->
                inputError = "请输入合法的 IPv4 地址（例如 192.168.77.11）"
              port == null || port !in 1..65535 ->
                inputError = "端口范围需为 1..65535"
              else -> onConnectManual(cleanIp, port)
            }
          },
          enabled = snap.hasUsableIpv4,
          modifier = Modifier.minimumInteractiveComponentSize().testTag("ethernet_manual_connect_button")
        ) {
          Icon(Icons.Default.Link, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.width(4.dp))
          Text("连接")
        }
      }
      inputError?.let {
        Text(text = it, style = MaterialTheme.typography.labelSmall, color = LabCoral)
      }

      // Optional NSD Discovery
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "可选 NSD 自动发现 (_dualpadwired._tcp)",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface
          )
          Text(
            text = "状态: ${wiredState.nsdStatus}",
            style = MaterialTheme.typography.labelSmall,
            color = LabTextSecondary
          )
        }
        OutlinedButton(
          onClick = onStartNsd,
          enabled = snap.hasUsableIpv4,
          modifier = Modifier.minimumInteractiveComponentSize().testTag("ethernet_nsd_scan_button")
        ) {
          Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.width(4.dp))
          Text("NSD 扫描")
        }
      }

      if (ethernetPeers.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          ethernetPeers.forEach { peer ->
            Surface(
              color = LabSurfaceElevated,
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier.fillMaxWidth().border(1.dp, LabOutline, RoundedCornerShape(12.dp))
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth().padding(12.dp)
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  Text(text = peer.displayName, style = MaterialTheme.typography.titleMedium)
                  Text(
                    text = "${peer.hostIp}:${peer.port} · role=${peer.role ?: "-"} · v=${peer.version ?: 1}",
                    style = MaterialTheme.typography.labelSmall,
                    color = LabTextSecondary
                  )
                }
                Button(
                  onClick = { onConnectPeer(peer) },
                  modifier = Modifier.minimumInteractiveComponentSize().testTag("connect_eth_peer_${peer.hostIp}")
                ) {
                  Text("连接")
                }
              }
            }
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UsbAoaChannelPanel(
  wiredState: WiredConnectionState,
  onRefreshProbe: () -> Unit,
  onConnectHost: (String) -> Unit,
  onOpenAccessory: (String) -> Unit,
  modifier: Modifier = Modifier
) {
  val probe = wiredState.usbProbeReport
  Surface(
    color = LabSurface,
    shape = RoundedCornerShape(16.dp),
    modifier = modifier.fillMaxWidth().border(1.dp, LabOutline, RoundedCornerShape(16.dp))
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          Icon(Icons.Default.Usb, contentDescription = null, tint = LabCyan)
          Text(
            text = "路线二：USB 数据线直连探测 / AOA 1.0",
            style = MaterialTheme.typography.titleMedium
          )
        }
        OutlinedButton(
          onClick = onRefreshProbe,
          modifier = Modifier.minimumInteractiveComponentSize().testTag("refresh_usb_probe_button")
        ) {
          Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.width(4.dp))
          Text("重新探测 USB")
        }
      }

      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        UsbStatusBadge(
          label = if (probe.hasUsbHostFeature) "支持 USB_HOST" else "无 USB_HOST",
          ok = probe.hasUsbHostFeature
        )
        UsbStatusBadge(
          label = if (probe.hasUsbAccessoryFeature) "支持 USB_ACCESSORY" else "无 USB_ACCESSORY",
          ok = probe.hasUsbAccessoryFeature
        )
        UsbStatusBadge(
          label = "物理角色: ${wiredState.usbPhysicalRole.labelZh}",
          ok = wiredState.usbPhysicalRole != com.example.p2p.wired.UsbPhysicalRole.NONE
        )
      }

      Text(
        text = "AOA 阶段: ${wiredState.aoaStage.labelZh}",
        style = MaterialTheme.typography.bodyMedium,
        color = LabCyan,
        fontWeight = FontWeight.SemiBold
      )

      Text(
        text = "提示：请用支持数据传输的 USB-C 线连接两台平板，系统可能弹出 USB 授权或需在系统 USB 设置切换传输角色/对调线缆方向；业务主控/展示身份由 HELLO 决定，与 USB 主从无关。",
        style = MaterialTheme.typography.labelSmall,
        color = LabTextSecondary
      )

      // USB Host Devices
      Text(
        text = "Host 枚举到的 USB 设备 (${probe.devices.size})",
        style = MaterialTheme.typography.labelLarge
      )
      if (probe.devices.isEmpty()) {
        Text(
          text = "未枚举到 USB 外设（若本机应为 Accessory 端，请看下方 Accessory 列表或对调 USB 方向）",
          style = MaterialTheme.typography.labelSmall,
          color = LabTextMuted
        )
      } else {
        probe.devices.forEach { dev ->
          UsbDeviceRowCard(device = dev, onConnectHost = { onConnectHost(dev.deviceName) })
        }
      }

      // USB Accessories
      Text(
        text = "本机检测到的 USB Accessory (${probe.accessories.size})",
        style = MaterialTheme.typography.labelLarge
      )
      if (probe.accessories.isEmpty()) {
        Text(
          text = "未检测到 UsbAccessory（等待对端 Host 发起 AOA START(53) 后将自动或手动触发）",
          style = MaterialTheme.typography.labelSmall,
          color = LabTextMuted
        )
      } else {
        probe.accessories.forEach { acc ->
          UsbAccessoryRowCard(accessory = acc, onOpenAccessory = { onOpenAccessory(acc.key) })
        }
      }
    }
  }
}

@Composable
private fun UsbDeviceRowCard(device: ProbedUsbDevice, onConnectHost: () -> Unit) {
  Surface(
    color = LabSurfaceElevated,
    shape = RoundedCornerShape(12.dp),
    modifier = Modifier.fillMaxWidth().border(1.dp, LabOutline, RoundedCornerShape(12.dp))
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
      modifier = Modifier.fillMaxWidth().padding(12.dp)
    ) {
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          text =
            (device.productName ?: device.manufacturerName ?: "USB Device") +
              if (device.isAoaDevice) " [AOA]" else "",
          style = MaterialTheme.typography.titleMedium
        )
        Text(
          text =
            "${device.vidPidHex} · ${device.deviceName} · ifaces=${device.interfaceCount} · bulk=${device.hasBulkEndpoints} · perm=${device.hasPermission}",
          style = MaterialTheme.typography.labelSmall,
          color = LabTextSecondary
        )
      }
      Button(
        onClick = onConnectHost,
        modifier = Modifier.minimumInteractiveComponentSize().testTag("usb_host_connect_button")
      ) {
        Icon(Icons.Default.Cable, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(4.dp))
        Text("作为 Host 连接")
      }
    }
  }
}

@Composable
private fun UsbAccessoryRowCard(accessory: ProbedUsbAccessory, onOpenAccessory: () -> Unit) {
  Surface(
    color = LabSurfaceElevated,
    shape = RoundedCornerShape(12.dp),
    modifier = Modifier.fillMaxWidth().border(1.dp, LabOutline, RoundedCornerShape(12.dp))
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
      modifier = Modifier.fillMaxWidth().padding(12.dp)
    ) {
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          text =
            "${accessory.manufacturer ?: "?"} / ${accessory.model ?: "?"}" +
              if (accessory.matchesAppFilter) " [匹配]" else "",
          style = MaterialTheme.typography.titleMedium
        )
        Text(
          text = "ver=${accessory.version ?: "-"} · perm=${accessory.hasPermission}",
          style = MaterialTheme.typography.labelSmall,
          color = LabTextSecondary
        )
      }
      Button(
        onClick = onOpenAccessory,
        modifier = Modifier.minimumInteractiveComponentSize().testTag("usb_accessory_open_button")
      ) {
        Text("打开 Accessory")
      }
    }
  }
}

@Composable
private fun UsbStatusBadge(label: String, ok: Boolean) {
  val fg = if (ok) LabEmerald else LabAmber
  val bg = if (ok) LabEmeraldContainer else LabAmberContainer
  Text(
    text = label,
    style = MaterialTheme.typography.labelSmall,
    color = fg,
    modifier =
      Modifier
        .clip(RoundedCornerShape(8.dp))
        .background(bg)
        .border(1.dp, fg.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
        .padding(horizontal = 8.dp, vertical = 4.dp)
  )
}

private fun isValidIpv4Format(ip: String): Boolean {
  val parts = ip.split('.')
  if (parts.size != 4) return false
  return parts.all { part ->
    val num = part.toIntOrNull() ?: return@all false
    num in 0..255 && part == num.toString()
  }
}
