package com.example.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.p2p.model.ControllerVoiceTelemetry
import com.example.p2p.model.DemoVoiceBank
import com.example.p2p.model.DisplayVoiceState
import com.example.p2p.model.VoiceQuestion
import com.example.p2p.model.VoiceRecordItem
import com.example.p2p.model.VoiceSessionPhase
import com.example.ui.theme.LabAmber
import com.example.ui.theme.LabAmberContainer
import com.example.ui.theme.LabCoral
import com.example.ui.theme.LabCoralContainer
import com.example.ui.theme.LabCyan
import com.example.ui.theme.LabEmerald
import com.example.ui.theme.LabEmeraldContainer
import com.example.ui.theme.LabOutline
import com.example.ui.theme.LabSurface
import com.example.ui.theme.LabSurfaceElevated
import com.example.ui.theme.LabTextMuted
import com.example.ui.theme.LabTextSecondary
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SharedVoiceControlPanel(
  isReady: Boolean,
  voiceTelemetry: ControllerVoiceTelemetry,
  onSendVoicePrompt: (VoiceQuestion) -> Unit,
  onGradeAndStop: (Boolean) -> Unit,
  onTogglePlayRecording: (String) -> Unit,
  onClearRecords: () -> Unit,
  modifier: Modifier = Modifier
) {
  var selectedQuestion by remember { mutableStateOf(DemoVoiceBank.presets.first()) }
  var showCustomDialog by rememberSaveable { mutableStateOf(false) }

  Column(
    modifier = modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(12.dp)
  ) {
    Surface(
      color = LabSurface,
      shape = RoundedCornerShape(16.dp),
      modifier = Modifier.fillMaxWidth().border(1.dp, LabOutline, RoundedCornerShape(16.dp))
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
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "语音数字播报与复述评分",
              style = MaterialTheme.typography.titleLarge,
              color = MaterialTheme.colorScheme.onSurface
            )
            Text(
              text =
                if (isReady) "点击播报后，展示端语音播报数字并自动开启录音，录音仅在主控端播放"
                else "请先建立连接再下发语音题",
              style = MaterialTheme.typography.labelSmall,
              color = if (isReady) LabEmerald else LabAmber
            )
          }
          Surface(
            color = LabCyan.copy(alpha = 0.16f),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.border(1.dp, LabCyan.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
          ) {
            Text(
              text = "累计得分: ${voiceTelemetry.totalScore} / ${voiceTelemetry.maxTotalScore}",
              style = MaterialTheme.typography.labelLarge,
              color = LabCyan,
              fontWeight = FontWeight.Bold,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp).testTag("voice_total_score_badge")
            )
          }
        }

        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
          DemoVoiceBank.presets.forEach { preset ->
            val selected = selectedQuestion.questionId == preset.questionId
            FilterChip(
              selected = selected,
              onClick = { selectedQuestion = preset },
              label = { Text("${preset.questionId} (${preset.digits.size}位 · ${preset.points}分)") },
              colors =
                FilterChipDefaults.filterChipColors(
                  selectedContainerColor = LabCyan.copy(alpha = 0.2f),
                  selectedLabelColor = LabCyan
                ),
              modifier = Modifier.testTag("voice_preset_${preset.questionId.lowercase()}")
            )
          }
          OutlinedButton(
            onClick = {
              selectedQuestion = DemoVoiceBank.randomQuestion(length = selectedQuestion.digits.size)
            },
            modifier = Modifier.minimumInteractiveComponentSize().testTag("voice_random_digits_button")
          ) {
            Icon(Icons.Default.Casino, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("随机数字")
          }
          OutlinedButton(
            onClick = { showCustomDialog = true },
            modifier = Modifier.minimumInteractiveComponentSize().testTag("voice_custom_button")
          ) {
            Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("自定义")
          }
        }

        // Selected digits preview (visible ONLY on Controller)
        Column(
          modifier =
            Modifier
              .fillMaxWidth()
              .clip(RoundedCornerShape(12.dp))
              .background(LabSurfaceElevated)
              .padding(12.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Text(
              text = "${selectedQuestion.title} · 满分 ${selectedQuestion.points} 分",
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.onSurface
            )
            Text(
              text = "间隔 ${selectedQuestion.digitIntervalMs}ms",
              style = MaterialTheme.typography.labelSmall,
              color = LabTextMuted
            )
          }
          Text(
            text = "播报数字序列（仅主控端可见）：${selectedQuestion.digitsDisplayText}",
            style = MaterialTheme.typography.titleMedium,
            color = LabCyan,
            fontWeight = FontWeight.Bold
          )
        }

        val broadcastBusy =
          voiceTelemetry.phase == VoiceSessionPhase.SENDING ||
            voiceTelemetry.phase == VoiceSessionPhase.SPEAKING ||
            voiceTelemetry.phase == VoiceSessionPhase.STOPPING
        Button(
          onClick = { onSendVoicePrompt(selectedQuestion) },
          enabled = isReady && !broadcastBusy,
          modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().testTag("voice_broadcast_button")
        ) {
          Icon(Icons.Default.Campaign, contentDescription = null, modifier = Modifier.size(20.dp))
          Spacer(Modifier.width(8.dp))
          Text(
            text =
              if (voiceTelemetry.phase == VoiceSessionPhase.RECORDING) {
                "重新下发并播报新一轮数字"
              } else {
                "点击播报数字（展示端播完自动录音）"
              },
            fontWeight = FontWeight.Bold
          )
        }
      }
    }

    // Live Recording Status + Manual Grading (Correct / Wrong + Stop Recording)
    VoiceLiveMonitorAndGradingCard(
      isReady = isReady,
      telemetry = voiceTelemetry,
      onGradeAndStop = onGradeAndStop
    )

    // Controller-Only Recording & Score History List
    VoiceRecordHistoryCard(
      telemetry = voiceTelemetry,
      onTogglePlay = onTogglePlayRecording,
      onClear = onClearRecords
    )
  }

  if (showCustomDialog) {
    CustomVoiceQuestionDialog(
      initial = selectedQuestion,
      onDismiss = { showCustomDialog = false },
      onConfirm = { custom ->
        selectedQuestion = custom
        showCustomDialog = false
        if (isReady) onSendVoicePrompt(custom)
      }
    )
  }
}

@Composable
private fun VoiceLiveMonitorAndGradingCard(
  isReady: Boolean,
  telemetry: ControllerVoiceTelemetry,
  onGradeAndStop: (Boolean) -> Unit
) {
  val phaseColor =
    when (telemetry.phase) {
      VoiceSessionPhase.SPEAKING -> LabCyan
      VoiceSessionPhase.RECORDING -> LabCoral
      VoiceSessionPhase.GRADED -> LabEmerald
      VoiceSessionPhase.SENDING, VoiceSessionPhase.STOPPING -> LabAmber
      VoiceSessionPhase.PERMISSION_REQUIRED, VoiceSessionPhase.FAILED -> LabCoral
      VoiceSessionPhase.IDLE -> LabTextSecondary
    }
  val canGrade =
    telemetry.activeQuestion != null &&
      telemetry.activeSeq > 0L &&
      telemetry.pendingGradeIsCorrect == null &&
      (telemetry.phase == VoiceSessionPhase.SPEAKING ||
        telemetry.phase == VoiceSessionPhase.RECORDING ||
        telemetry.phase == VoiceSessionPhase.PERMISSION_REQUIRED ||
        telemetry.phase == VoiceSessionPhase.SENDING)

  Surface(
    color = LabSurface,
    shape = RoundedCornerShape(16.dp),
    modifier = Modifier.fillMaxWidth().border(1.dp, LabOutline, RoundedCornerShape(16.dp))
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
        Text(
          text = "展示端语音/录音状态与评分",
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface
        )
        Text(
          text = telemetry.phase.labelZh,
          style = MaterialTheme.typography.labelLarge,
          color = phaseColor,
          fontWeight = FontWeight.Bold
        )
      }

      telemetry.errorMessage?.let { err ->
        WarningBanner(text = err, isError = true)
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        VoiceMetricBox(
          label = "当前播报数字",
          value = telemetry.activeQuestion?.digitsDisplayText ?: "-",
          modifier = Modifier.weight(1.3f)
        )
        VoiceMetricBox(
          label = "录音时长",
          value = formatDurationSec(telemetry.recordingDurationMs),
          modifier = Modifier.weight(1f)
        )
        VoiceMetricBox(
          label = "已接收音频",
          value =
            if (telemetry.receivedAudioBytes > 0) "${telemetry.receivedAudioBytes / 1024} KB"
            else "0 KB",
          modifier = Modifier.weight(1f)
        )
      }

      // Live audio level meter during recording
      if (telemetry.phase == VoiceSessionPhase.RECORDING || telemetry.latestAudioLevel > 0f) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
          ) {
            Text(
              text = "展示端实时麦克风电平",
              style = MaterialTheme.typography.labelSmall,
              color = LabTextSecondary
            )
            Text(
              text = "${(telemetry.latestAudioLevel * 100).toInt()}%",
              style = MaterialTheme.typography.labelSmall,
              color = LabCoral
            )
          }
          LinearProgressIndicator(
            progress = { telemetry.latestAudioLevel.coerceIn(0f, 1f) },
            color = LabCoral,
            trackColor = LabSurfaceElevated,
            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp))
          )
        }
      }

      val pts = telemetry.activeQuestion?.points ?: 1
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        Button(
          onClick = { onGradeAndStop(true) },
          enabled = canGrade && isReady,
          colors =
            ButtonDefaults.buttonColors(
              containerColor = LabEmerald,
              contentColor = Color(0xFF062315)
            ),
          modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("voice_grade_correct_button")
        ) {
          Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(6.dp))
          Text("正确 · 暂停录音 (+${pts}分)", fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }

        Button(
          onClick = { onGradeAndStop(false) },
          enabled = canGrade && isReady,
          colors =
            ButtonDefaults.buttonColors(
              containerColor = LabCoral,
              contentColor = Color.White
            ),
          modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("voice_grade_wrong_button")
        ) {
          Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(6.dp))
          Text("错误 · 暂停录音 (0分)", fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
      }
    }
  }
}

@Composable
private fun VoiceRecordHistoryCard(
  telemetry: ControllerVoiceTelemetry,
  onTogglePlay: (String) -> Unit,
  onClear: () -> Unit
) {
  Surface(
    color = LabSurface,
    shape = RoundedCornerShape(16.dp),
    modifier = Modifier.fillMaxWidth().border(1.dp, LabOutline, RoundedCornerShape(16.dp))
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Text(
          text = "评分与录音记录（仅主控端播放 · ${telemetry.records.size}条）",
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface
        )
        if (telemetry.records.isNotEmpty()) {
          IconButton(
            onClick = onClear,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("voice_clear_records_button")
          ) {
            Icon(Icons.Default.DeleteSweep, contentDescription = "清空语音记录", tint = LabTextSecondary)
          }
        }
      }

      if (telemetry.records.isEmpty()) {
        Text(
          text = "暂无语音作答记录。点击上方「点击播报数字」后，展示端播完自动录音，主控端点击正确或错误即可保存分数与录音。",
          style = MaterialTheme.typography.bodySmall,
          color = LabTextMuted
        )
      } else {
        telemetry.records.forEach { rec ->
          VoiceRecordRow(
            record = rec,
            isPlaying = telemetry.playingRecordId == rec.recordingId,
            playbackPositionMs = if (telemetry.playingRecordId == rec.recordingId) telemetry.playbackPositionMs else 0L,
            playbackDurationMs = if (telemetry.playingRecordId == rec.recordingId) telemetry.playbackDurationMs else rec.audioDurationMs,
            onTogglePlay = { onTogglePlay(rec.recordingId) }
          )
        }
      }
    }
  }
}

@Composable
private fun VoiceRecordRow(
  record: VoiceRecordItem,
  isPlaying: Boolean,
  playbackPositionMs: Long,
  playbackDurationMs: Long,
  onTogglePlay: () -> Unit
) {
  val statusBg = if (record.isCorrect) LabEmeraldContainer else LabCoralContainer
  val statusFg = if (record.isCorrect) LabEmerald else LabCoral
  Column(
    modifier =
      Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(12.dp))
        .background(LabSurfaceElevated)
        .border(1.dp, if (isPlaying) LabCyan else LabOutline, RoundedCornerShape(12.dp))
        .padding(10.dp),
    verticalArrangement = Arrangement.spacedBy(6.dp)
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          text = "#${record.seq} ${record.title} · 数字：${record.digitsText}",
          style = MaterialTheme.typography.labelLarge,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
        Text(
          text =
            "录音 ${formatDurationSec(record.audioDurationMs)} · ${record.audioBytes / 1024} KB · ${formatTimeMs(record.recordedAtMs)}",
          style = MaterialTheme.typography.labelSmall,
          color = LabTextSecondary
        )
      }

      Text(
        text = if (record.isCorrect) "正确 +${record.scoreAwarded}分" else "错误 0分",
        style = MaterialTheme.typography.labelMedium,
        color = statusFg,
        fontWeight = FontWeight.Bold,
        modifier =
          Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(statusBg)
            .padding(horizontal = 8.dp, vertical = 4.dp)
      )

      Button(
        onClick = onTogglePlay,
        enabled = !record.wavFilePath.isNullOrBlank(),
        colors =
          ButtonDefaults.buttonColors(
            containerColor = if (isPlaying) LabAmber else LabCyan,
            contentColor = Color(0xFF061622)
          ),
        modifier = Modifier.minimumInteractiveComponentSize().testTag("voice_play_${record.recordingId}")
      ) {
        Icon(
          imageVector = if (isPlaying) Icons.Default.Stop else Icons.Default.PlayArrow,
          contentDescription = if (isPlaying) "停止播放录音" else "播放录音",
          modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(4.dp))
        Text(if (isPlaying) "停止" else "播放", fontWeight = FontWeight.Bold)
      }
    }

    if (isPlaying && playbackDurationMs > 0L) {
      LinearProgressIndicator(
        progress = { (playbackPositionMs.toFloat() / playbackDurationMs.toFloat()).coerceIn(0f, 1f) },
        color = LabCyan,
        trackColor = LabSurface,
        modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp))
      )
    }
  }
}

@Composable
fun SharedDisplayVoiceViewport(
  displayVoiceState: DisplayVoiceState,
  isConnected: Boolean,
  onGrantMicPermission: () -> Unit,
  modifier: Modifier = Modifier
) {
  val question = displayVoiceState.question ?: return
  val infiniteTransition = rememberInfiniteTransition(label = "voice_pulse")
  val pulse by infiniteTransition.animateFloat(
    initialValue = 0.94f,
    targetValue = 1.08f,
    animationSpec = infiniteRepeatable(animation = tween(700), repeatMode = RepeatMode.Reverse),
    label = "pulse_scale"
  )

  Column(
    modifier =
      modifier
        .fillMaxSize()
        .padding(20.dp)
        .verticalScroll(rememberScrollState()),
    verticalArrangement = Arrangement.spacedBy(16.dp),
    horizontalAlignment = Alignment.CenterHorizontally
  ) {
    // Top prompt card (NEVER prints raw digits so auditory memory isn't spoiled)
    Surface(
      color = LabSurface,
      shape = RoundedCornerShape(16.dp),
      modifier = Modifier.fillMaxWidth().border(1.dp, LabOutline, RoundedCornerShape(16.dp))
    ) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Text(
            text = "${question.title}（共 ${question.digits.size} 个数字）",
            style = MaterialTheme.typography.titleLarge,
            color = LabCyan,
            fontWeight = FontWeight.Bold
          )
          Text(
            text = displayVoiceState.phase.labelZh,
            style = MaterialTheme.typography.labelLarge,
            color =
              when (displayVoiceState.phase) {
                VoiceSessionPhase.SPEAKING -> LabCyan
                VoiceSessionPhase.RECORDING -> LabCoral
                VoiceSessionPhase.GRADED -> LabEmerald
                else -> LabAmber
              },
            fontWeight = FontWeight.Bold
          )
        }
        Text(
          text = question.prompt,
          style = MaterialTheme.typography.headlineSmall,
          color = MaterialTheme.colorScheme.onSurface
        )
      }
    }

    // Center Stage: Speaking / Recording / Permission Prompt / Graded Result (NO playback on Display!)
    Surface(
      color = LabSurfaceElevated,
      shape = RoundedCornerShape(20.dp),
      modifier = Modifier.fillMaxWidth().weight(1f).border(1.dp, LabOutline, RoundedCornerShape(20.dp))
    ) {
      Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
      ) {
        when (displayVoiceState.phase) {
          VoiceSessionPhase.SPEAKING -> {
            Box(
              contentAlignment = Alignment.Center,
              modifier =
                Modifier
                  .size(112.dp)
                  .scale(pulse)
                  .clip(CircleShape)
                  .background(LabCyan.copy(alpha = 0.18f))
                  .border(2.dp, LabCyan, CircleShape)
            ) {
              Icon(
                imageVector = Icons.Default.VolumeUp,
                contentDescription = "正在语音播报数字",
                tint = LabCyan,
                modifier = Modifier.size(54.dp)
              )
            }
            Spacer(Modifier.height(18.dp))
            val spokenIdx = (displayVoiceState.currentDigitIndex + 1).coerceIn(1, question.digits.size)
            Text(
              text = "正在语音播报第 $spokenIdx / ${question.digits.size} 个数字…",
              style = MaterialTheme.typography.headlineMedium,
              color = MaterialTheme.colorScheme.onSurface,
              fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(8.dp))
            Text(
              text = "请认真聆听，播报结束后将自动开始录音",
              style = MaterialTheme.typography.bodyLarge,
              color = LabTextSecondary
            )
          }

          VoiceSessionPhase.RECORDING -> {
            Box(
              contentAlignment = Alignment.Center,
              modifier =
                Modifier
                  .size(116.dp)
                  .scale(pulse)
                  .clip(CircleShape)
                  .background(LabCoral.copy(alpha = 0.2f))
                  .border(2.5.dp, LabCoral, CircleShape)
            ) {
              Icon(
                imageVector = Icons.Default.Mic,
                contentDescription = "正在录音",
                tint = LabCoral,
                modifier = Modifier.size(56.dp)
              )
            }
            Spacer(Modifier.height(16.dp))
            Text(
              text = "正在录音 · ${formatDurationSec(displayVoiceState.recordingElapsedMs)}",
              style = MaterialTheme.typography.headlineMedium,
              color = LabCoral,
              fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(8.dp))
            Text(
              text = "请大声复述刚才听到的数字，等待主控端判定并暂停录音",
              style = MaterialTheme.typography.bodyLarge,
              color = LabTextSecondary
            )
            Spacer(Modifier.height(18.dp))
            LinearProgressIndicator(
              progress = { displayVoiceState.micLevel.coerceIn(0.05f, 1f) },
              color = LabCoral,
              trackColor = LabSurface,
              modifier = Modifier.fillMaxWidth(0.7f).height(10.dp).clip(RoundedCornerShape(5.dp))
            )
          }

          VoiceSessionPhase.PERMISSION_REQUIRED -> {
            Box(
              contentAlignment = Alignment.Center,
              modifier =
                Modifier
                  .size(96.dp)
                  .clip(CircleShape)
                  .background(LabAmberContainer)
                  .border(2.dp, LabAmber, CircleShape)
            ) {
              Icon(
                imageVector = Icons.Default.MicOff,
                contentDescription = "缺少麦克风权限",
                tint = LabAmber,
                modifier = Modifier.size(44.dp)
              )
            }
            Spacer(Modifier.height(14.dp))
            Text(
              text = "展示端需要麦克风权限才能开始录音",
              style = MaterialTheme.typography.titleLarge,
              color = LabAmber,
              fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(12.dp))
            Button(
              onClick = onGrantMicPermission,
              modifier = Modifier.minimumInteractiveComponentSize().testTag("display_grant_mic_button")
            ) {
              Icon(Icons.Default.Mic, contentDescription = null)
              Spacer(Modifier.width(8.dp))
              Text("授予录音权限并开始录音")
            }
          }

          VoiceSessionPhase.GRADED -> {
            val isCorrect = displayVoiceState.lastGradeIsCorrect == true
            val score = displayVoiceState.lastScoreAwarded ?: 0
            Box(
              contentAlignment = Alignment.Center,
              modifier =
                Modifier
                  .size(100.dp)
                  .clip(CircleShape)
                  .background(if (isCorrect) LabEmeraldContainer else LabCoralContainer)
                  .border(2.dp, if (isCorrect) LabEmerald else LabCoral, CircleShape)
            ) {
              Icon(
                imageVector = if (isCorrect) Icons.Default.CheckCircle else Icons.Default.GraphicEq,
                contentDescription = "已暂停录音并完成评分",
                tint = if (isCorrect) LabEmerald else LabCoral,
                modifier = Modifier.size(48.dp)
              )
            }
            Spacer(Modifier.height(14.dp))
            Text(
              text =
                if (isCorrect) "已暂停录音 · 主控端判定：正确（+$score 分）"
                else "已暂停录音 · 主控端判定：错误（0 分）",
              style = MaterialTheme.typography.headlineSmall,
              color = if (isCorrect) LabEmerald else LabCoral,
              fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(8.dp))
            Text(
              text =
                if (displayVoiceState.acknowledgedByController) {
                  "录音已回传并仅在主控端保存与播放"
                } else if (isConnected) {
                  "正在将录音回传至主控端（本端不提供播放）…"
                } else {
                  "连接中断，待恢复后继续回传"
                },
              style = MaterialTheme.typography.bodyMedium,
              color = LabTextSecondary
            )
          }

          else -> {
            Text(
              text = displayVoiceState.statusMessage ?: "准备就绪…",
              style = MaterialTheme.typography.titleLarge,
              color = LabTextSecondary
            )
          }
        }
      }
    }
  }
}

@Composable
private fun VoiceMetricBox(
  label: String,
  value: String,
  modifier: Modifier = Modifier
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
      style = MaterialTheme.typography.labelLarge,
      color = MaterialTheme.colorScheme.onSurface,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis
    )
  }
}

@Composable
private fun CustomVoiceQuestionDialog(
  initial: VoiceQuestion,
  onDismiss: () -> Unit,
  onConfirm: (VoiceQuestion) -> Unit
) {
  var title by rememberSaveable { mutableStateOf("自定义 · 数字语音题") }
  var digitsInput by rememberSaveable { mutableStateOf(initial.digits.joinToString("")) }
  var pointsInput by rememberSaveable { mutableStateOf(initial.points.toString()) }

  val parsedDigits =
    digitsInput.filter { it.isDigit() }.map { it.toString() }
  val isValid = parsedDigits.size in 2..12

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("自定义语音数字题") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
          value = title,
          onValueChange = { title = it },
          label = { Text("题目标题") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
          value = digitsInput,
          onValueChange = { digitsInput = it.filter { ch -> ch.isDigit() || ch == ' ' }.take(24) },
          label = { Text("要播报的数字（2~12位，例如 4917）") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
          value = pointsInput,
          onValueChange = { pointsInput = it.filter { ch -> ch.isDigit() }.take(2) },
          label = { Text("答对分值") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth()
        )
      }
    },
    confirmButton = {
      Button(
        onClick = {
          onConfirm(
            VoiceQuestion(
              questionId = "VC_${System.currentTimeMillis() % 10000}",
              title = title.trim().ifBlank { "自定义语音题" },
              prompt = "请仔细聆听展示端播报的数字，播报完成后大声复述。",
              digits = parsedDigits,
              points = (pointsInput.toIntOrNull() ?: 1).coerceIn(1, 20),
              digitIntervalMs = 650L,
              speechRate = 0.9f
            )
          )
        },
        enabled = isValid
      ) {
        Text("下发并播报")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("取消") }
    }
  )
}

private fun formatDurationSec(durationMs: Long): String {
  val totalTenths = (durationMs.coerceAtLeast(0L) / 100L)
  val secs = totalTenths / 10
  val tenths = totalTenths % 10
  return String.format(Locale.US, "%d.%ds", secs, tenths)
}
