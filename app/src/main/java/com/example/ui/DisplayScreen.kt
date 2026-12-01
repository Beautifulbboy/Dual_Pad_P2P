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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Terminal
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.p2p.model.ConnectionPhase
import com.example.p2p.model.ConnectionState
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
import com.example.p2p.model.SupportInfo
import com.example.p2p.model.VoiceSessionPhase
import com.example.ui.theme.LabBackground
import com.example.ui.theme.LabCyan
import com.example.ui.theme.LabOutline
import com.example.ui.theme.LabSurface
import com.example.ui.theme.LabSurfaceElevated
import com.example.ui.theme.LabTextMuted
import com.example.ui.theme.LabTextSecondary

@Composable
fun DisplayScreen(
  connectionState: ConnectionState,
  supportInfo: SupportInfo,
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
  onDisconnect: () -> Unit,
  onRestartWaiting: () -> Unit,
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
  onClearLogs: () -> Unit,
  onRequestPermissions: () -> Unit,
  onOpenWifiSettings: () -> Unit,
  onOpenLocationSettings: () -> Unit,
  onRefreshSupport: () -> Unit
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

  // Wait until Compose applies and renders the frame with the updated image before sending ACK
  LaunchedEffect(displayedCommand?.messageId) {
    val cmd = displayedCommand ?: return@LaunchedEffect
    withFrameNanos { }
    onImageRendered(cmd)
  }

  // Wait until Compose renders the new question frame (or reset epoch) before starting response timer & sending QUESTION_DISPLAYED
  LaunchedEffect(displayedQuestion?.messageId, displayedQuestion?.resetEpoch) {
    val qCmd = displayedQuestion ?: return@LaunchedEffect
    withFrameNanos { }
    onQuestionRendered(qCmd)
  }

  // Wait until Compose renders the drawing canvas frame before starting 15s countdown & sending DRAWING_DISPLAYED
  LaunchedEffect(displayDrawingState.command?.messageId) {
    val dCmd = displayDrawingState.command ?: return@LaunchedEffect
    withFrameNanos { }
    onDrawingRendered(dCmd)
  }

  // Wait until Compose renders the shuffled cancellation board before starting 45s countdown & sending CANCELLATION_DISPLAYED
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
      // Compact Top Status Bar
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
              modifier = Modifier.minimumInteractiveComponentSize().testTag("display_exit_button")
            ) {
              Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "退出展示端",
                tint = MaterialTheme.colorScheme.onSurface
              )
            }
          }

          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "展示端 · ${connectionState.localDeviceName}",
              style = MaterialTheme.typography.titleMedium,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis
            )
            val netDetail =
              buildString {
                connectionState.peerName?.let { append("主控端: $it · ") }
                val g = connectionState.groupInfo
                if (g?.groupFormed == true) {
                  append(if (g.isGroupOwner) "GO服务端" else "P2P客户端")
                  g.groupOwnerAddress?.let { append(" ($it)") }
                } else {
                  append("广播服务 _dualpad._tcp")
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
              text = netDetail,
              style = MaterialTheme.typography.labelSmall,
              color = LabTextSecondary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis
            )
          }

          ConnectionStatusPill(phase = connectionState.phase)

          if (displayLockState.isLocked) {
            DisplayLockedStatusPill(systemLockMode = displayLockState.systemLockMode)
          } else {
            OutlinedButton(
              onClick = { showLogs = !showLogs },
              modifier = Modifier.minimumInteractiveComponentSize().testTag("display_toggle_logs_button")
            ) {
              Icon(Icons.Default.Terminal, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(4.dp))
              Text(if (showLogs) "隐藏日志" else "日志")
            }

            if (connectionState.phase == ConnectionPhase.DISCONNECTED ||
              connectionState.phase == ConnectionPhase.ERROR ||
              connectionState.phase == ConnectionPhase.IDLE
            ) {
              Button(
                onClick = onRestartWaiting,
                modifier = Modifier.minimumInteractiveComponentSize().testTag("display_rewait_button")
              ) {
                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("重新等待连接")
              }
            } else {
              OutlinedButton(
                onClick = onRestartWaiting,
                modifier = Modifier.minimumInteractiveComponentSize().testTag("display_reset_p2p_button")
              ) {
                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("重置广播")
              }
              DisconnectButton(onClick = onDisconnect)
            }
          }
        }
      }

      if (!displayLockState.isLocked && (!supportInfo.isReadyForP2p || !supportInfo.locationEnabled)) {
        SystemReadinessCard(
          supportInfo = supportInfo,
          onRequestPermissions = onRequestPermissions,
          onOpenWifiSettings = onOpenWifiSettings,
          onOpenLocationSettings = onOpenLocationSettings,
          onRefresh = onRefreshSupport
        )
      }

      if (connectionState.phase == ConnectionPhase.DISCONNECTED ||
        connectionState.phase == ConnectionPhase.ERROR
      ) {
        val bannerText =
          when {
            displayContentMode == DisplayContentMode.CANCELLATION && displayCancellationState.command != null ->
              "连接已中断（保留当前找图题 ${displayCancellationState.command.question.questionId}）：${connectionState.lastError ?: "请重新等待连接"}"
            displayContentMode == DisplayContentMode.VOICE && displayVoiceState.question != null ->
              "连接已中断（保留当前语音题 ${displayVoiceState.question.questionId}）：${connectionState.lastError ?: "请重新等待连接"}"
            displayContentMode == DisplayContentMode.DRAWING && displayDrawingState.command != null ->
              "连接已中断（保留当前画图题 ${displayDrawingState.command.question.questionId}）：${connectionState.lastError ?: "请重新等待连接"}"
            displayContentMode == DisplayContentMode.QUESTION && displayedQuestion != null ->
              "连接已中断（保留当前题目 ${displayedQuestion.question.questionId}）：${connectionState.lastError ?: "请重新等待连接"}"
            displayedCommand != null ->
              "连接已中断（保留最后显示的图片 ${displayedCommand.imageId.code}）：${connectionState.lastError ?: "请重新等待连接"}"
            else ->
              "连接已中断：${connectionState.lastError ?: "请点击重新等待连接"}"
          }
        WarningBanner(text = bannerText, isError = true)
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
            .testTag("display_image_viewport")
      ) {
        if (displayContentMode == DisplayContentMode.CANCELLATION && displayCancellationState.command != null) {
          SharedDisplayCancellationViewport(
            displayState = displayCancellationState,
            isConnected = connectionState.phase == ConnectionPhase.READY,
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
            isConnected = connectionState.phase == ConnectionPhase.READY,
            onGrantMicPermission = {
              voiceMicPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
          )
        } else if (displayContentMode == DisplayContentMode.DRAWING && displayDrawingState.command != null) {
          SharedDisplayDrawingViewport(
            displayState = displayDrawingState,
            isConnected = connectionState.phase == ConnectionPhase.READY,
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
            isConnected = connectionState.phase == ConnectionPhase.READY,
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
                imageVector = Icons.Default.HourglassTop,
                contentDescription = null,
                tint = LabCyan,
                modifier = Modifier.size(36.dp)
              )
            }
            Text(
              text = "等待主控端下发题目或图片",
              style = MaterialTheme.typography.headlineMedium,
              color = MaterialTheme.colorScheme.onBackground
            )
            Text(
              text = "本机正在等待主控端发起 Wi-Fi Direct 连接；收到题目后可直接点击选项作答并自动回传",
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
