package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
import com.example.p2p.model.DiscoveredDevice
import com.example.p2p.model.DiscoverySource
import com.example.p2p.model.DrawingQuestion
import com.example.p2p.model.ImageId
import com.example.p2p.model.LogEntry
import com.example.p2p.model.SupportInfo
import com.example.p2p.model.VoiceQuestion
import com.example.ui.theme.LabAmber
import com.example.ui.theme.LabBackground
import com.example.ui.theme.LabCoral
import com.example.ui.theme.LabCyan
import com.example.ui.theme.LabEmerald
import com.example.ui.theme.LabOutline
import com.example.ui.theme.LabSurface
import com.example.ui.theme.LabSurfaceElevated
import com.example.ui.theme.LabTextMuted
import com.example.ui.theme.LabTextSecondary
import com.example.ui.theme.StimulusBlue
import com.example.ui.theme.StimulusGreen
import com.example.ui.theme.StimulusRed

@Composable
fun ControllerScreen(
  connectionState: ConnectionState,
  supportInfo: SupportInfo,
  peers: List<DiscoveredDevice>,
  telemetry: ControllerTelemetry,
  questionTelemetry: ControllerQuestionTelemetry,
  drawingTelemetry: ControllerDrawingTelemetry,
  voiceTelemetry: ControllerVoiceTelemetry,
  cancellationTelemetry: ControllerCancellationTelemetry,
  displayLockState: ControllerDisplayLockState,
  logs: List<LogEntry>,
  onBack: () -> Unit,
  onStartDnsSdDiscovery: () -> Unit,
  onStartFallbackPeerDiscovery: () -> Unit,
  onStopDiscovery: () -> Unit,
  onConnectPeer: (String) -> Unit,
  onCancelConnect: () -> Unit,
  onDisconnect: () -> Unit,
  onReconnect: () -> Unit,
  onResetP2p: () -> Unit,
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
  onClearLogs: () -> Unit,
  onRequestPermissions: () -> Unit,
  onOpenWifiSettings: () -> Unit,
  onOpenLocationSettings: () -> Unit,
  onRefreshSupport: () -> Unit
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
      // Top Bar
      ControllerTopBar(
        connectionState = connectionState,
        displayLockState = displayLockState,
        onToggleDisplayLock = onToggleDisplayLock,
        onBack = onBack,
        onDisconnect = onDisconnect,
        onReconnect = onReconnect,
        onResetP2p = onResetP2p
      )

      ControllerDisplayLockBanner(lockState = displayLockState)

      if (!supportInfo.isReadyForP2p || !supportInfo.locationEnabled) {
        SystemReadinessCard(
          supportInfo = supportInfo,
          onRequestPermissions = onRequestPermissions,
          onOpenWifiSettings = onOpenWifiSettings,
          onOpenLocationSettings = onOpenLocationSettings,
          onRefresh = onRefreshSupport
        )
      }

      connectionState.lastError?.let { err ->
        WarningBanner(text = err, isError = connectionState.phase == ConnectionPhase.ERROR)
      }

      // Responsive Landscape Split View
      BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isWide = maxWidth >= 760.dp
        if (isWide) {
          Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
          ) {
            Column(
              modifier = Modifier.weight(1.05f).fillMaxHeight(),
              verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
              DiscoveryAndPeersPanel(
                connectionState = connectionState,
                peers = peers,
                onStartDnsSdDiscovery = onStartDnsSdDiscovery,
                onStartFallbackPeerDiscovery = onStartFallbackPeerDiscovery,
                onStopDiscovery = onStopDiscovery,
                onConnectPeer = onConnectPeer,
                onCancelConnect = onCancelConnect,
                modifier = Modifier.weight(1f)
              )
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
                    isReady = connectionState.phase == ConnectionPhase.READY,
                    questionTelemetry = questionTelemetry,
                    onSendQuestion = onSendQuestion,
                    onResetQuestionAnswer = onResetQuestionAnswer,
                    onClearRecords = onClearAnswerRecords
                  )
                }
                1 -> {
                  SharedDrawingControlPanel(
                    isReady = connectionState.phase == ConnectionPhase.READY,
                    drawingTelemetry = drawingTelemetry,
                    onSendDrawing = onSendDrawing,
                    onClearSavedDrawings = onClearSavedDrawings
                  )
                }
                2 -> {
                  SharedCancellationControlPanel(
                    isReady = connectionState.phase == ConnectionPhase.READY,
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
                    isReady = connectionState.phase == ConnectionPhase.READY,
                    voiceTelemetry = voiceTelemetry,
                    onSendVoicePrompt = onSendVoicePrompt,
                    onGradeAndStop = onGradeVoice,
                    onTogglePlayRecording = onTogglePlayVoiceRecording,
                    onClearRecords = onClearVoiceRecords
                  )
                }
                else -> {
                  StimulusControlPanel(
                    isReady = connectionState.phase == ConnectionPhase.READY,
                    telemetry = telemetry,
                    onSendImage = onSendImage
                  )
                  TelemetrySummaryCard(connectionState = connectionState, telemetry = telemetry)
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
                  isReady = connectionState.phase == ConnectionPhase.READY,
                  questionTelemetry = questionTelemetry,
                  onSendQuestion = onSendQuestion,
                  onResetQuestionAnswer = onResetQuestionAnswer,
                  onClearRecords = onClearAnswerRecords
                )
              }
              1 -> {
                SharedDrawingControlPanel(
                  isReady = connectionState.phase == ConnectionPhase.READY,
                  drawingTelemetry = drawingTelemetry,
                  onSendDrawing = onSendDrawing,
                  onClearSavedDrawings = onClearSavedDrawings
                )
              }
              2 -> {
                SharedCancellationControlPanel(
                  isReady = connectionState.phase == ConnectionPhase.READY,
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
                  isReady = connectionState.phase == ConnectionPhase.READY,
                  voiceTelemetry = voiceTelemetry,
                  onSendVoicePrompt = onSendVoicePrompt,
                  onGradeAndStop = onGradeVoice,
                  onTogglePlayRecording = onTogglePlayVoiceRecording,
                  onClearRecords = onClearVoiceRecords
                )
              }
              else -> {
                StimulusControlPanel(
                  isReady = connectionState.phase == ConnectionPhase.READY,
                  telemetry = telemetry,
                  onSendImage = onSendImage
                )
                TelemetrySummaryCard(connectionState = connectionState, telemetry = telemetry)
              }
            }
            DiscoveryAndPeersPanel(
              connectionState = connectionState,
              peers = peers,
              onStartDnsSdDiscovery = onStartDnsSdDiscovery,
              onStartFallbackPeerDiscovery = onStartFallbackPeerDiscovery,
              onStopDiscovery = onStopDiscovery,
              onConnectPeer = onConnectPeer,
              onCancelConnect = onCancelConnect,
              modifier = Modifier.heightIn(min = 240.dp, max = 380.dp)
            )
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
private fun ControllerTopBar(
  connectionState: ConnectionState,
  displayLockState: ControllerDisplayLockState,
  onToggleDisplayLock: () -> Unit,
  onBack: () -> Unit,
  onDisconnect: () -> Unit,
  onReconnect: () -> Unit,
  onResetP2p: () -> Unit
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
        modifier = Modifier.minimumInteractiveComponentSize().testTag("controller_back_button")
      ) {
        Icon(
          imageVector = Icons.AutoMirrored.Filled.ArrowBack,
          contentDescription = "返回角色选择",
          tint = MaterialTheme.colorScheme.onSurface
        )
      }

      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = "主控端 · ${connectionState.localDeviceName}",
          style = MaterialTheme.typography.titleLarge,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
        val groupLabel =
          connectionState.groupInfo?.let { g ->
            if (g.groupFormed) {
              val netRole = if (g.isGroupOwner) "Group Owner (TCP服务端)" else "Client (TCP客户端)"
              "$netRole · GO ${g.groupOwnerAddress ?: "-"}"
            } else {
              "未组网"
            }
          } ?: "未组网"
        Text(
          text =
            "${connectionState.peerName?.let { "对端: $it · " } ?: ""}$groupLabel",
          style = MaterialTheme.typography.labelSmall,
          color = LabTextSecondary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
      }

      ConnectionStatusPill(phase = connectionState.phase)

      DisplayLockControlButton(
        lockState = displayLockState,
        isConnected = connectionState.phase == ConnectionPhase.READY,
        onToggleLock = onToggleDisplayLock
      )

      if (connectionState.phase == ConnectionPhase.DISCONNECTED ||
        connectionState.phase == ConnectionPhase.ERROR
      ) {
        OutlinedButton(
          onClick = onReconnect,
          modifier = Modifier.minimumInteractiveComponentSize().testTag("reconnect_button")
        ) {
          Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.width(4.dp))
          Text("重连")
        }
      }

      OutlinedButton(
        onClick = onResetP2p,
        modifier = Modifier.minimumInteractiveComponentSize().testTag("reset_p2p_button")
      ) {
        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(4.dp))
        Text("重置 P2P")
      }

      if (connectionState.phase != ConnectionPhase.IDLE) {
        DisconnectButton(onClick = onDisconnect)
      }
    }
  }
}

@Composable
private fun DiscoveryAndPeersPanel(
  connectionState: ConnectionState,
  peers: List<DiscoveredDevice>,
  onStartDnsSdDiscovery: () -> Unit,
  onStartFallbackPeerDiscovery: () -> Unit,
  onStopDiscovery: () -> Unit,
  onConnectPeer: (String) -> Unit,
  onCancelConnect: () -> Unit,
  modifier: Modifier = Modifier
) {
  Surface(
    color = LabSurface,
    shape = RoundedCornerShape(16.dp),
    modifier = modifier.fillMaxWidth().border(1.dp, LabOutline, RoundedCornerShape(16.dp))
  ) {
    Column(
      modifier = Modifier.fillMaxSize().padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
      Text(
        text = "附近展示端设备发现",
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface
      )

      if (connectionState.phase == ConnectionPhase.CONNECTING) {
        Surface(
          color = LabAmber.copy(alpha = 0.14f),
          shape = RoundedCornerShape(12.dp),
          modifier =
            Modifier.fillMaxWidth().border(1.dp, LabAmber.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth().padding(12.dp)
          ) {
            CircularProgressIndicator(
              modifier = Modifier.size(20.dp),
              color = LabAmber,
              strokeWidth = 2.5.dp
            )
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "正在连接 ${connectionState.peerName ?: connectionState.peerAddress ?: "对端设备"}…",
                style = MaterialTheme.typography.titleMedium,
                color = LabAmber
              )
              Text(
                text = "若展示端弹出系统 Wi-Fi Direct 邀请确认框，请点击「接受/允许」",
                style = MaterialTheme.typography.labelSmall,
                color = LabTextSecondary
              )
            }
            OutlinedButton(
              onClick = onCancelConnect,
              modifier = Modifier.minimumInteractiveComponentSize().testTag("cancel_connect_button")
            ) {
              Text("取消")
            }
          }
        }
      }

      Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
      ) {
        Button(
          onClick = onStartDnsSdDiscovery,
          modifier =
            Modifier.weight(1f).minimumInteractiveComponentSize().testTag("search_devices_button")
        ) {
          Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(6.dp))
          Text("搜索设备")
        }

        OutlinedButton(
          onClick = onStartFallbackPeerDiscovery,
          modifier =
            Modifier.minimumInteractiveComponentSize().testTag("fallback_peer_scan_button")
        ) {
          Text("P2P备用扫描")
        }

        if (connectionState.phase == ConnectionPhase.DISCOVERING) {
          OutlinedButton(
            onClick = onStopDiscovery,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("stop_discovery_button")
          ) {
            Icon(Icons.Default.Stop, contentDescription = "停止搜索", modifier = Modifier.size(18.dp))
          }
        }
      }

      if (peers.isEmpty()) {
        Box(
          contentAlignment = Alignment.Center,
          modifier =
            Modifier
              .fillMaxWidth()
              .weight(1f, fill = true)
              .clip(RoundedCornerShape(12.dp))
              .background(LabSurfaceElevated.copy(alpha = 0.5f))
              .padding(20.dp)
        ) {
          Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
          ) {
            Icon(
              imageVector = Icons.Default.Devices,
              contentDescription = null,
              tint = LabTextMuted,
              modifier = Modifier.size(32.dp)
            )
            Text(
              text =
                if (connectionState.phase == ConnectionPhase.DISCOVERING) {
                  "正在搜索 _dualpad._tcp 服务…"
                } else {
                  "尚未发现设备，请先在另一台平板打开「展示端」后点击「搜索设备」"
                },
              style = MaterialTheme.typography.bodyMedium,
              color = LabTextSecondary
            )
          }
        }
      } else {
        LazyColumn(
          modifier = Modifier.fillMaxWidth().weight(1f, fill = true),
          verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          items(peers, key = { it.deviceAddress }) { peer ->
            PeerRowCard(
              peer = peer,
              isConnectingThis =
                connectionState.phase == ConnectionPhase.CONNECTING &&
                  connectionState.peerAddress == peer.deviceAddress,
              connectEnabled =
                connectionState.phase != ConnectionPhase.CONNECTING &&
                  connectionState.phase != ConnectionPhase.READY,
              onConnect = { onConnectPeer(peer.deviceAddress) }
            )
          }
        }
      }
    }
  }
}

@Composable
private fun PeerRowCard(
  peer: DiscoveredDevice,
  isConnectingThis: Boolean,
  connectEnabled: Boolean,
  onConnect: () -> Unit
) {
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
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
          Text(
            text = peer.displayName,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
          )
          val sourceBg =
            if (peer.source == DiscoverySource.DNS_SD) LabCyan.copy(alpha = 0.16f)
            else LabAmber.copy(alpha = 0.16f)
          val sourceFg =
            if (peer.source == DiscoverySource.DNS_SD) LabCyan else LabAmber
          Text(
            text = peer.source.label,
            style = MaterialTheme.typography.labelSmall,
            color = sourceFg,
            modifier =
              Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(sourceBg)
                .padding(horizontal = 6.dp, vertical = 2.dp)
          )
        }
        val statusText = com.example.p2p.wifi.P2pDiscoveryManager.p2pDeviceStatusLabel(peer.p2pStatus)
        val subtitleText =
          if (peer.source == DiscoverySource.PEER_FALLBACK) {
            "系统设备名(非App自定名) · 状态: $statusText · ${peer.deviceAddress} · 握手后显示App名"
          } else {
            "状态: $statusText · ${peer.deviceAddress}" +
              (peer.role?.let { " · role=$it" } ?: "") +
              (peer.version?.let { " · v=$it" } ?: "")
          }
        Text(
          text = subtitleText,
          style = MaterialTheme.typography.labelSmall,
          color = LabTextSecondary
        )
      }

      Button(
        onClick = onConnect,
        enabled = connectEnabled,
        modifier =
          Modifier.minimumInteractiveComponentSize().testTag("connect_peer_${peer.deviceAddress}")
      ) {
        Icon(Icons.Default.Link, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(4.dp))
        Text(if (isConnectingThis) "连接中" else "连接")
      }
    }
  }
}

@Composable
private fun StimulusControlPanel(
  isReady: Boolean,
  telemetry: ControllerTelemetry,
  onSendImage: (ImageId) -> Unit
) {
  Surface(
    color = LabSurface,
    shape = RoundedCornerShape(16.dp),
    modifier = Modifier.fillMaxWidth().border(1.dp, LabOutline, RoundedCornerShape(16.dp))
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Text(
          text = "展示端图片切换控制",
          style = MaterialTheme.typography.titleLarge,
          color = MaterialTheme.colorScheme.onSurface
        )
        Text(
          text = if (isReady) "通道就绪 · 可实时切换" else "未建立业务连接（按钮已锁定）",
          style = MaterialTheme.typography.labelSmall,
          color = if (isReady) LabEmerald else LabAmber
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
      ) {
        StimulusButton(
          imageId = ImageId.A,
          label = "显示图片 A",
          accentColor = StimulusRed,
          enabled = isReady,
          selected = telemetry.targetImageId == ImageId.A,
          onClick = { onSendImage(ImageId.A) },
          modifier = Modifier.weight(1f)
        )
        StimulusButton(
          imageId = ImageId.B,
          label = "显示图片 B",
          accentColor = StimulusGreen,
          enabled = isReady,
          selected = telemetry.targetImageId == ImageId.B,
          onClick = { onSendImage(ImageId.B) },
          modifier = Modifier.weight(1f)
        )
        StimulusButton(
          imageId = ImageId.C,
          label = "显示图片 C",
          accentColor = StimulusBlue,
          enabled = isReady,
          selected = telemetry.targetImageId == ImageId.C,
          onClick = { onSendImage(ImageId.C) },
          modifier = Modifier.weight(1f)
        )
      }
    }
  }
}

@Composable
private fun StimulusButton(
  imageId: ImageId,
  label: String,
  accentColor: Color,
  enabled: Boolean,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier
) {
  val borderColor =
    when {
      !enabled -> LabOutline.copy(alpha = 0.5f)
      selected -> Color.White
      else -> accentColor.copy(alpha = 0.7f)
    }
  Button(
    onClick = onClick,
    enabled = enabled,
    shape = RoundedCornerShape(16.dp),
    colors =
      ButtonDefaults.buttonColors(
        containerColor = LabSurfaceElevated,
        contentColor = MaterialTheme.colorScheme.onSurface,
        disabledContainerColor = LabSurfaceElevated.copy(alpha = 0.45f),
        disabledContentColor = LabTextMuted
      ),
    modifier =
      modifier
        .minimumInteractiveComponentSize()
        .border(if (selected) 2.5.dp else 1.dp, borderColor, RoundedCornerShape(16.dp))
        .testTag("show_image_${imageId.code.lowercase()}_button")
  ) {
    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(8.dp),
      modifier = Modifier.padding(vertical = 8.dp)
    ) {
      Image(
        painter = painterResource(id = imageDrawableRes(imageId)),
        contentDescription = "图片 ${imageId.code} 缩略图",
        contentScale = ContentScale.Fit,
        modifier =
          Modifier
            .fillMaxWidth()
            .height(72.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(accentColor.copy(alpha = if (enabled) 1f else 0.35f))
      )
      Text(
        text = label,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold
      )
    }
  }
}

@Composable
private fun TelemetrySummaryCard(
  connectionState: ConnectionState,
  telemetry: ControllerTelemetry
) {
  val ackColor =
    when (telemetry.ackStatus) {
      AckStatus.DISPLAYED -> LabEmerald
      AckStatus.PENDING, AckStatus.RETRYING -> LabAmber
      AckStatus.FAILED -> LabCoral
      AckStatus.NONE -> LabTextSecondary
    }
  Surface(
    color = LabSurface,
    shape = RoundedCornerShape(16.dp),
    modifier = Modifier.fillMaxWidth().border(1.dp, LabOutline, RoundedCornerShape(16.dp))
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
      Text(
        text = "指令与往返确认 (ACK / RTT)",
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface
      )

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        TelemetryMetricCell(
          label = "当前目标选择",
          value = telemetry.targetImageId?.let { "图片 ${it.code}" } ?: "-",
          modifier = Modifier.weight(1f)
        )
        TelemetryMetricCell(
          label = "消息序号 (seq)",
          value = if (telemetry.lastSentSeq > 0) "#${telemetry.lastSentSeq}" else "-",
          modifier = Modifier.weight(1f)
        )
        TelemetryMetricCell(
          label = "发送时间",
          value = telemetry.lastSentAtMs?.let { formatTimeMs(it) } ?: "-",
          modifier = Modifier.weight(1.3f)
        )
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        TelemetryMetricCell(
          label = "ACK 状态",
          value =
            telemetry.ackStatus.labelZh +
              (telemetry.lastAckedImageId?.let { " (${it.code} #${telemetry.lastAckedSeq})" } ?: ""),
          valueColor = ackColor,
          modifier = Modifier.weight(1.3f)
        )
        TelemetryMetricCell(
          label = "最近 RTT",
          value = telemetry.lastRttMs?.let { "$it ms" } ?: "-",
          valueColor = LabCyan,
          modifier = Modifier.weight(1f)
        )
        TelemetryMetricCell(
          label = "平均 / P95 RTT",
          value =
            if (telemetry.rttSamplesMs.isNotEmpty()) {
              "${telemetry.averageRttMs} / ${telemetry.p95RttMs} ms"
            } else {
              "-"
            },
          modifier = Modifier.weight(1.2f)
        )
      }

      Text(
        text =
          "会话 ID: ${connectionState.sessionId?.take(12) ?: "-"} · 已发 ${telemetry.totalCommandsSent} / 已确认 ${telemetry.totalAcksReceived}",
        style = MaterialTheme.typography.labelSmall,
        color = LabTextMuted
      )
    }
  }
}

@Composable
private fun TelemetryMetricCell(
  label: String,
  value: String,
  modifier: Modifier = Modifier,
  valueColor: Color = MaterialTheme.colorScheme.onSurface
) {
  Column(
    modifier =
      modifier
        .clip(RoundedCornerShape(10.dp))
        .background(LabSurfaceElevated)
        .padding(horizontal = 10.dp, vertical = 8.dp),
    verticalArrangement = Arrangement.spacedBy(2.dp)
  ) {
    Text(text = label, style = MaterialTheme.typography.labelSmall, color = LabTextSecondary)
    Text(
      text = value,
      style = MaterialTheme.typography.labelMedium,
      color = valueColor,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis
    )
  }
}
