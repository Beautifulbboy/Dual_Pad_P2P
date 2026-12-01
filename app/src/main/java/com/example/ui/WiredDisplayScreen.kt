package com.example.ui

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SettingsEthernet
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.runtime.withFrameNanos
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
import com.example.p2p.model.LogEntry
import com.example.p2p.model.QuestionOption
import com.example.p2p.model.SubmittedAnswerState
import com.example.p2p.model.TransportMode
import com.example.p2p.model.VoiceSessionPhase
import com.example.p2p.wired.UnifiedTransportState
import com.example.p2p.wired.WiredConnectionState
import com.example.ui.theme.LabBackground
import com.example.ui.theme.LabCyan
import com.example.ui.theme.LabEmerald
import com.example.ui.theme.LabOutline
import com.example.ui.theme.LabSurface
import com.example.ui.theme.LabSurfaceElevated
import com.example.ui.theme.LabTextMuted
import com.example.ui.theme.LabTextSecondary

@Composable
fun WiredDisplayScreen(
  wiredState: WiredConnectionState,
  displayedCommand: DisplayedImageCommand?,
  displayedQuestion: DisplayedQuestionCommand?,
  submittedAnswer: SubmittedAnswerState?,
  displayDrawingState: DisplayDrawingState,
  displayVoiceState: DisplayVoiceState,
  displayCancellationState: DisplayCancellationState,
  displayLockState: DisplayLockState,
  displayContentMode: DisplayContentMode,
  logs: List<LogEntry>,
  onExit: () -> Unit,
  onRetry: () -> Unit,
  onDisconnect: () -> Unit,
  onRefreshEthernetLink: () -> Unit,
  onRefreshUsbProbe: () -> Unit,
  onConnectUsbHost: (String) -> Unit,
  onOpenUsbAccessory: (String) -> Unit,
  onImageRendered: (DisplayedImageCommand) -> Unit,
  onQuestionRendered: (DisplayedQuestionCommand) -> Unit,
  onSubmitAnswerOptions: (List<QuestionOption>) -> Unit,
  onRetrySubmitAnswer: () -> Unit,
  onDrawingRendered: (DisplayedDrawingCommand) -> Unit,
  onStartDrawingStroke: (DrawingPoint, String, Float, String) -> Long?,
  onAppendDrawingPoints: (Long, List<DrawingPoint>) -> Unit,
  onEndDrawingStroke: (Long) -> Unit,
  onUndoDrawing: () -> Unit,
  onClearDrawing: () -> Unit,
  onToggleDrawingStylusOnly: (Boolean) -> Unit,
  onRejectedDrawingTouch: () -> Unit,
  onRetrySubmitDrawingFinish: () -> Unit,
  onVoiceMicPermissionUpdated: () -> Unit,
  onCancellationRendered: (DisplayedCancellationCommand) -> Unit,
  onStartCancellationStroke: (DrawingPoint, String, Float, String) -> Long?,
  onAppendCancellationPoints: (Long, List<DrawingPoint>) -> Unit,
  onEndCancellationStroke: (Long) -> Unit,
  onUndoCancellation: () -> Unit,
  onClearCancellation: () -> Unit,
  onToggleCancellationStylusOnly: (Boolean) -> Unit,
  onRejectedCancellationTouch: () -> Unit,
  onRetrySubmitCancellationFinish: () -> Unit,
  onClearLogs: () -> Unit
) {
  BackHandler(enabled = true) {
    if (!displayLockState.isLocked) {
      onExit()
    }
  }
  KeepScreenOnEffect()

  var showLogs by rememberSaveable { mutableStateOf(false) }
  var autoRequestedMicSeq by rememberSaveable { mutableStateOf(-1L) }

  LaunchedEffect(displayLockState.isLocked) {
    if (displayLockState.isLocked) {
      showLogs = false
    }
  }

  val voiceMicPermissionLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.RequestPermission()
    ) {
      onVoiceMicPermissionUpdated()
    }

  LaunchedEffect(displayVoiceState.phase, displayVoiceState.seq) {
    if (displayVoiceState.phase == VoiceSessionPhase.PERMISSION_REQUIRED &&
      !displayVoiceState.hasMicPermission &&
      autoRequestedMicSeq != displayVoiceState.seq
    ) {
      autoRequestedMicSeq = displayVoiceState.seq
      voiceMicPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }
  }

  LaunchedEffect(displayedCommand?.messageId) {
    val cmd = displayedCommand ?: return@LaunchedEffect
    withFrameNanos { }
    onImageRendered(cmd)
  }

  LaunchedEffect(displayedQuestion?.messageId, displayedQuestion?.resetEpoch) {
    val qCmd = displayedQuestion ?: return@LaunchedEffect
    withFrameNanos { }
    onQuestionRendered(qCmd)
  }

  LaunchedEffect(displayDrawingState.command?.messageId) {
    val dCmd = displayDrawingState.command ?: return@LaunchedEffect
    withFrameNanos { }
    onDrawingRendered(dCmd)
  }

  LaunchedEffect(displayCancellationState.command?.messageId) {
    val cCmd = displayCancellationState.command ?: return@LaunchedEffect
    withFrameNanos { }
    onCancellationRendered(cCmd)
  }

  val isCancellationActive =
    displayContentMode == DisplayContentMode.CANCELLATION && displayCancellationState.command != null

  Scaffold(
    containerColor = Color.Black,
    contentWindowInsets =
      if (displayLockState.isLocked) WindowInsets.displayCutout else WindowInsets.safeDrawing
  ) { innerPadding ->
    Column(
      modifier =
        Modifier
          .fillMaxSize()
          .background(LabBackground)
          .padding(innerPadding)
          .padding(if (isCancellationActive) 4.dp else 12.dp),
      verticalArrangement = Arrangement.spacedBy(if (isCancellationActive) 4.dp else 10.dp)
    ) {
      // Compact Top Bar
      Surface(
        color = LabSurface,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().border(1.dp, LabOutline, RoundedCornerShape(14.dp))
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
          if (!displayLockState.isLocked) {
            IconButton(
              onClick = onExit,
              modifier = Modifier.minimumInteractiveComponentSize().testTag("wired_display_exit_button")
            ) {
              Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "退出展示端",
                tint = MaterialTheme.colorScheme.onSurface
              )
            }
          }

          Column(modifier = Modifier.weight(1f)) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
              Text(
                text = "展示端 · ${wiredState.localDeviceName}",
                style = MaterialTheme.typography.titleMedium,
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
            val detail =
              buildString {
                wiredState.peerName?.let { append("主控端: $it · ") }
                append(wiredState.transportRoleLabel)
                if (wiredState.mode == TransportMode.ETHERNET) {
                  append(" · NSD: ${wiredState.nsdStatus}")
                }
                when {
                  displayContentMode == DisplayContentMode.CANCELLATION && displayCancellationState.command != null ->
                    append(" · 找图划消 ${displayCancellationState.command.question.questionId} #${displayCancellationState.command.seq}")
                  displayContentMode == DisplayContentMode.VOICE && displayVoiceState.question != null ->
                    append(" · 语音播报 ${displayVoiceState.question.questionId} #${displayVoiceState.seq}")
                  displayContentMode == DisplayContentMode.DRAWING && displayDrawingState.command != null ->
                    append(" · 画图 ${displayDrawingState.command.question.questionId} #${displayDrawingState.command.seq}")
                  displayContentMode == DisplayContentMode.QUESTION && displayedQuestion != null ->
                    append(" · 题目 ${displayedQuestion.question.questionId} #${displayedQuestion.seq}")
                  else ->
                    displayedCommand?.let { append(" · 图片 ${it.imageId.code} #${it.seq}") }
                }
              }
            Text(
              text = detail,
              style = MaterialTheme.typography.labelSmall,
              color = LabTextSecondary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis
            )
          }

          UnifiedStatusPill(state = wiredState.state)

          if (displayLockState.isLocked) {
            DisplayLockedStatusPill(systemLockMode = displayLockState.systemLockMode)
          } else {
            OutlinedButton(
              onClick = { showLogs = !showLogs },
              modifier =
                Modifier.minimumInteractiveComponentSize().testTag("wired_display_toggle_logs_button")
            ) {
              Icon(Icons.Default.Terminal, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(4.dp))
              Text(if (showLogs) "隐藏日志" else "日志")
            }

            if (wiredState.state == UnifiedTransportState.DISCONNECTED ||
              wiredState.state == UnifiedTransportState.ERROR ||
              wiredState.state == UnifiedTransportState.PERMISSION_REQUIRED ||
              wiredState.state == UnifiedTransportState.IDLE
            ) {
              Button(
                onClick = onRetry,
                modifier = Modifier.minimumInteractiveComponentSize().testTag("wired_display_retry_button")
              ) {
                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("重试监听")
              }
            } else {
              DisconnectButton(onClick = onDisconnect)
            }
          }
        }
      }

      // Error / Disconnect warning while retaining last displayed content
      if (wiredState.state == UnifiedTransportState.DISCONNECTED ||
        wiredState.state == UnifiedTransportState.ERROR ||
        wiredState.state == UnifiedTransportState.UNSUPPORTED
      ) {
        val bannerText =
          when {
            displayContentMode == DisplayContentMode.CANCELLATION && displayCancellationState.command != null ->
              "有线连接已中断（保留当前找图题 ${displayCancellationState.command.question.questionId}）：${wiredState.lastError ?: "请重插网线/USB线并重试"}"
            displayContentMode == DisplayContentMode.VOICE && displayVoiceState.question != null ->
              "有线连接已中断（保留当前语音题 ${displayVoiceState.question.questionId}）：${wiredState.lastError ?: "请重插网线/USB线并重试"}"
            displayContentMode == DisplayContentMode.DRAWING && displayDrawingState.command != null ->
              "有线连接已中断（保留当前画图题 ${displayDrawingState.command.question.questionId}）：${wiredState.lastError ?: "请重插网线/USB线并重试"}"
            displayContentMode == DisplayContentMode.QUESTION && displayedQuestion != null ->
              "有线连接已中断（保留当前题目 ${displayedQuestion.question.questionId}）：${wiredState.lastError ?: "请重插网线/USB线并重试"}"
            displayedCommand != null ->
              "有线连接已中断（保留最后显示的图片 ${displayedCommand.imageId.code}）：${wiredState.lastError ?: "请重插网线/USB线并重试"}"
            else ->
              "有线连接异常/中断：${wiredState.lastError ?: "请检查链路后重试"}"
          }
        WarningBanner(text = bannerText, isError = true)
      }

      // Before CONNECTED, surface local IP / USB AOA probe controls cleanly (hidden when locked)
      if (!displayLockState.isLocked && wiredState.state != UnifiedTransportState.CONNECTED) {
        if (wiredState.mode == TransportMode.ETHERNET) {
          EthernetDisplayDiagnosticBar(
            wiredState = wiredState,
            onRefreshLink = onRefreshEthernetLink
          )
        } else if (wiredState.mode == TransportMode.USB_AOA) {
          Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            UsbAoaChannelPanel(
              wiredState = wiredState,
              onRefreshProbe = onRefreshUsbProbe,
              onConnectHost = onConnectUsbHost,
              onOpenAccessory = onOpenUsbAccessory
            )
          }
        }
      }

      // Central Viewport: Cancellation, Voice, Interactive Drawing, Interactive Question OR ContentScale.Fit Image
      val isInteractiveMode =
        (displayContentMode == DisplayContentMode.CANCELLATION && displayCancellationState.command != null) ||
          (displayContentMode == DisplayContentMode.VOICE && displayVoiceState.question != null) ||
          (displayContentMode == DisplayContentMode.DRAWING && displayDrawingState.command != null) ||
          (displayContentMode == DisplayContentMode.QUESTION && displayedQuestion != null)
      Box(
        contentAlignment = Alignment.Center,
        modifier =
          Modifier
            .fillMaxWidth()
            .weight(1f)
            .clip(RoundedCornerShape(if (isCancellationActive) 10.dp else 18.dp))
            .background(
              when {
                isCancellationActive -> Color.White
                isInteractiveMode -> LabBackground
                else -> Color.Black
              }
            )
            .then(
              if (isCancellationActive) Modifier
              else Modifier.border(1.dp, LabOutline, RoundedCornerShape(18.dp))
            )
            .testTag("wired_display_image_viewport")
      ) {
        if (displayContentMode == DisplayContentMode.CANCELLATION && displayCancellationState.command != null) {
          SharedDisplayCancellationViewport(
            displayState = displayCancellationState,
            isConnected = wiredState.state == UnifiedTransportState.CONNECTED,
            onStartStroke = onStartCancellationStroke,
            onAppendPoints = onAppendCancellationPoints,
            onEndStroke = onEndCancellationStroke,
            onUndo = onUndoCancellation,
            onClear = onClearCancellation,
            onToggleStylusOnly = onToggleCancellationStylusOnly,
            onRejectedTouch = onRejectedCancellationTouch,
            onRetrySubmitFinish = onRetrySubmitCancellationFinish
          )
        } else if (displayContentMode == DisplayContentMode.VOICE && displayVoiceState.question != null) {
          SharedDisplayVoiceViewport(
            displayVoiceState = displayVoiceState,
            isConnected = wiredState.state == UnifiedTransportState.CONNECTED,
            onGrantMicPermission = {
              voiceMicPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
          )
        } else if (displayContentMode == DisplayContentMode.DRAWING && displayDrawingState.command != null) {
          SharedDisplayDrawingViewport(
            displayState = displayDrawingState,
            isConnected = wiredState.state == UnifiedTransportState.CONNECTED,
            onStartStroke = onStartDrawingStroke,
            onAppendPoints = onAppendDrawingPoints,
            onEndStroke = onEndDrawingStroke,
            onUndo = onUndoDrawing,
            onClear = onClearDrawing,
            onToggleStylusOnly = onToggleDrawingStylusOnly,
            onRejectedTouch = onRejectedDrawingTouch,
            onRetrySubmitFinish = onRetrySubmitDrawingFinish
          )
        } else if (displayContentMode == DisplayContentMode.QUESTION && displayedQuestion != null) {
          SharedDisplayQuestionViewport(
            command = displayedQuestion,
            submittedAnswer = submittedAnswer,
            isConnected = wiredState.state == UnifiedTransportState.CONNECTED,
            onSubmitOptions = onSubmitAnswerOptions,
            onRetrySubmitAnswer = onRetrySubmitAnswer
          )
        } else if (displayedCommand != null) {
          Image(
            painter = painterResource(id = imageDrawableRes(displayedCommand.imageId)),
            contentDescription = "展示图片 ${displayedCommand.imageId.code}",
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize().padding(8.dp)
          )
        } else {
          Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(24.dp)
          ) {
            Box(
              contentAlignment = Alignment.Center,
              modifier =
                Modifier
                  .size(72.dp)
                  .clip(RoundedCornerShape(20.dp))
                  .background(LabSurfaceElevated)
                  .border(1.dp, LabCyan.copy(alpha = 0.4f), RoundedCornerShape(20.dp))
            ) {
              Icon(
                imageVector =
                  if (wiredState.mode == TransportMode.USB_AOA) {
                    Icons.Default.Usb
                  } else {
                    Icons.Default.HourglassTop
                  },
                contentDescription = null,
                tint = LabCyan,
                modifier = Modifier.size(36.dp)
              )
            }
            Text(
              text = "等待主控端有线连接与下发指令",
              style = MaterialTheme.typography.headlineMedium,
              color = MaterialTheme.colorScheme.onBackground
            )
            Text(
              text =
                if (wiredState.mode == TransportMode.ETHERNET) {
                  "监听本机以太网 IPv4 端口 ${wiredState.targetPort}（已禁用 Wi-Fi 回退），支持题目互动与图片同步"
                } else {
                  "USB AOA 模式：完成 USB 授权/通道并完成 HELLO 握手后即可实时接收题目作答与图片指令"
                },
              style = MaterialTheme.typography.bodyLarge,
              color = LabTextMuted
            )
          }
        }
      }

      if (!displayLockState.isLocked && showLogs) {
        DebugLogPanel(
          logs = logs,
          expanded = true,
          onToggleExpand = { showLogs = false },
          onClearLogs = onClearLogs
        )
      }
    }
  }
}

@Composable
private fun EthernetDisplayDiagnosticBar(
  wiredState: WiredConnectionState,
  onRefreshLink: () -> Unit
) {
  val snap = wiredState.ethernetLink
  Surface(
    color = LabSurface,
    shape = RoundedCornerShape(14.dp),
    modifier = Modifier.fillMaxWidth().border(1.dp, LabOutline, RoundedCornerShape(14.dp))
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
      modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
      Icon(Icons.Default.SettingsEthernet, contentDescription = null, tint = LabCyan)
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text =
            if (snap.hasUsableIpv4) {
              "主控端可连接地址: ${snap.primaryIpv4}:${wiredState.targetPort} (接口 ${snap.interfaceName ?: "eth"})"
            } else {
              "尚未检测到有效以太网 IPv4（请在系统以太网设置配置如 192.168.77.11/24）"
            },
          style = MaterialTheme.typography.titleMedium,
          color = if (snap.hasUsableIpv4) LabEmerald else LabTextSecondary,
          fontWeight = FontWeight.SemiBold
        )
        Text(
          text = "NSD 服务广播: ${wiredState.nsdStatus} · 路由: ${snap.routesSummary ?: "-"}",
          style = MaterialTheme.typography.labelSmall,
          color = LabTextSecondary
        )
      }
      OutlinedButton(
        onClick = onRefreshLink,
        modifier = Modifier.minimumInteractiveComponentSize().testTag("display_refresh_eth_button")
      ) {
        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(4.dp))
        Text("刷新")
      }
    }
  }
}
