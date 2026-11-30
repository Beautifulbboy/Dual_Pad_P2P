package com.example.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.p2p.model.ControllerQuestionTelemetry
import com.example.p2p.model.DemoQuestion
import com.example.p2p.model.DemoQuestionBank
import com.example.p2p.model.DisplayedQuestionCommand
import com.example.p2p.model.QuestionAnswerRecord
import com.example.p2p.model.QuestionDisplayAckStatus
import com.example.p2p.model.QuestionOption
import com.example.p2p.model.SubmittedAnswerState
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
import kotlinx.coroutines.delay

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SharedQuestionControlPanel(
  isReady: Boolean,
  questionTelemetry: ControllerQuestionTelemetry,
  onSendQuestion: (DemoQuestion) -> Unit,
  onResetQuestionAnswer: () -> Unit,
  onClearRecords: () -> Unit,
  modifier: Modifier = Modifier
) {
  var selectedPresetIndex by rememberSaveable { mutableStateOf(0) }
  var customQuestion by remember { mutableStateOf<DemoQuestion?>(null) }
  var useCustom by rememberSaveable { mutableStateOf(false) }
  var showCustomDialog by rememberSaveable { mutableStateOf(false) }

  val currentQuestion =
    if (useCustom && customQuestion != null) {
      customQuestion!!
    } else {
      DemoQuestionBank.presets.getOrElse(selectedPresetIndex) { DemoQuestionBank.presets.first() }
    }

  val canResetCurrent =
    isReady &&
      questionTelemetry.activeQuestion != null &&
      questionTelemetry.activeSeq > 0L &&
      questionTelemetry.status != QuestionDisplayAckStatus.NONE

  Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
            text = "双向题目下发与作答回收",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface
          )
          Text(
            text = if (isReady) "通道就绪 · 可下发题目" else "未建立业务连接（已锁定）",
            style = MaterialTheme.typography.labelSmall,
            color = if (isReady) LabEmerald else LabAmber
          )
        }

        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          DemoQuestionBank.presets.forEachIndexed { idx, preset ->
            val selected = !useCustom && selectedPresetIndex == idx
            val chipTag =
              if (preset.isVisualQuestion) {
                if (preset.allowMultiple) "${preset.questionId}: 看图多选" else "${preset.questionId}: 看图单选"
              } else {
                "${preset.questionId}: ${preset.title.substringAfter("· ").trim()}"
              }
            FilterChip(
              selected = selected,
              onClick = {
                useCustom = false
                selectedPresetIndex = idx
              },
              label = { Text(chipTag) },
              colors =
                FilterChipDefaults.filterChipColors(
                  selectedContainerColor = LabCyan.copy(alpha = 0.2f),
                  selectedLabelColor = LabCyan
                ),
              modifier =
                Modifier.minimumInteractiveComponentSize()
                  .testTag("preset_question_${preset.questionId.lowercase()}")
            )
          }
          OutlinedButton(
            onClick = { showCustomDialog = true },
            modifier = Modifier.minimumInteractiveComponentSize().testTag("custom_question_button")
          ) {
            Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text(if (useCustom) "编辑自定义题" else "自定义题目")
          }
        }

        // Preview of selected question
        Column(
          modifier =
            Modifier
              .fillMaxWidth()
              .clip(RoundedCornerShape(12.dp))
              .background(LabSurfaceElevated)
              .border(1.dp, LabOutline, RoundedCornerShape(12.dp))
              .padding(12.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Text(
              text = "${currentQuestion.questionId} · ${currentQuestion.title}",
              style = MaterialTheme.typography.titleMedium,
              color = LabCyan,
              modifier = Modifier.weight(1f)
            )
            Text(
              text =
                when {
                  currentQuestion.allowMultiple && currentQuestion.isVisualQuestion -> "看图多选"
                  currentQuestion.allowMultiple -> "多选题"
                  currentQuestion.isVisualQuestion -> "看图单选"
                  else -> "单选题"
                },
              style = MaterialTheme.typography.labelSmall,
              color = if (currentQuestion.allowMultiple) LabAmber else LabCyan,
              modifier =
                Modifier
                  .clip(RoundedCornerShape(6.dp))
                  .background(
                    if (currentQuestion.allowMultiple) LabAmberContainer else LabCyan.copy(alpha = 0.16f)
                  )
                  .padding(horizontal = 8.dp, vertical = 3.dp)
            )
          }

          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth()
          ) {
            Text(
              text = currentQuestion.prompt,
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurface,
              modifier = Modifier.weight(1f)
            )
            currentQuestion.promptShapeKey?.let { shape ->
              ShapeGraphicBox(shapeKey = shape, modifier = Modifier.size(58.dp))
            }
          }

          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
          ) {
            val expectedSet = currentQuestion.resolvedCorrectIds.map { it.uppercase() }.toSet()
            currentQuestion.options.forEach { opt ->
              val isRefCorrect = opt.id.uppercase() in expectedSet
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier =
                  Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(LabSurface)
                    .padding(horizontal = 8.dp, vertical = 5.dp)
              ) {
                opt.shapeKey?.let { key ->
                  ShapeGraphicBox(shapeKey = key, modifier = Modifier.size(28.dp))
                }
                Text(
                  text = "${opt.id}. ${opt.label}" + if (isRefCorrect) " [参考]" else "",
                  style = MaterialTheme.typography.labelSmall,
                  color = if (isRefCorrect) LabEmerald else LabTextSecondary
                )
              }
            }
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          Button(
            onClick = { onSendQuestion(currentQuestion) },
            enabled = isReady,
            modifier =
              Modifier.weight(1.35f).minimumInteractiveComponentSize().testTag("push_question_button")
          ) {
            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("下发题目到展示端", style = MaterialTheme.typography.titleMedium)
          }

          OutlinedButton(
            onClick = onResetQuestionAnswer,
            enabled = canResetCurrent,
            modifier =
              Modifier
                .weight(1f)
                .minimumInteractiveComponentSize()
                .testTag("reset_question_answer_button")
          ) {
            Icon(Icons.Default.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(4.dp))
            Text(
              text =
                if (questionTelemetry.resetEpoch > 0) {
                  "重置回答(${questionTelemetry.resetEpoch})"
                } else {
                  "重置当题回答"
                },
              maxLines = 1,
              overflow = TextOverflow.Ellipsis
            )
          }
        }

        // Question Status + Latest Answer Highlight
        QuestionTelemetryBanner(questionTelemetry = questionTelemetry)
      }
    }

    AnswerRecordsCard(
      records = questionTelemetry.answerRecords,
      onClearRecords = onClearRecords
    )
  }

  if (showCustomDialog) {
    CustomQuestionDialog(
      initial = customQuestion ?: currentQuestion,
      onDismiss = { showCustomDialog = false },
      onConfirm = { created ->
        customQuestion = created
        useCustom = true
        showCustomDialog = false
      }
    )
  }
}

@Composable
private fun QuestionTelemetryBanner(questionTelemetry: ControllerQuestionTelemetry) {
  val statusColor =
    when (questionTelemetry.status) {
      QuestionDisplayAckStatus.ANSWERED -> LabEmerald
      QuestionDisplayAckStatus.DISPLAYED -> LabCyan
      QuestionDisplayAckStatus.PENDING, QuestionDisplayAckStatus.RETRYING -> LabAmber
      QuestionDisplayAckStatus.FAILED -> LabCoral
      QuestionDisplayAckStatus.NONE -> LabTextSecondary
    }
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
        text = "当前状态: ${questionTelemetry.status.labelZh}",
        style = MaterialTheme.typography.labelLarge,
        color = statusColor
      )
      val meta =
        buildString {
          if (questionTelemetry.activeSeq > 0) append("#${questionTelemetry.activeSeq}")
          if (questionTelemetry.resetEpoch > 0) append(" · 第${questionTelemetry.resetEpoch + 1}次作答")
          questionTelemetry.displayRttMs?.let { append(" · 呈现确认 ${it}ms") }
        }
      if (meta.isNotBlank()) {
        Text(text = meta, style = MaterialTheme.typography.labelSmall, color = LabTextSecondary)
      }
    }

    if (questionTelemetry.resetEpoch > 0 && questionTelemetry.latestAnswer == null) {
      Text(
        text = "已向展示端下发重置指令（第 ${questionTelemetry.resetEpoch + 1} 次作答），等待受试者重新选择并提交…",
        style = MaterialTheme.typography.labelSmall,
        color = LabAmber
      )
    }

    questionTelemetry.latestAnswer?.let { latest ->
      val isWrong = latest.isCorrect == false
      val bg = if (isWrong) LabCoralContainer.copy(alpha = 0.65f) else LabEmeraldContainer.copy(alpha = 0.7f)
      val fg = if (isWrong) LabCoral else LabEmerald
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier =
          Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .border(1.dp, fg.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
            .padding(10.dp)
      ) {
        Icon(Icons.Default.CheckCircle, contentDescription = null, tint = fg, modifier = Modifier.size(20.dp))
        Column(modifier = Modifier.weight(1f)) {
          val attemptTag =
            if (latest.attemptNumber > 1) "第${latest.attemptNumber}次·最终答案" else "第1次答案"
          Text(
            text = "最新回传 ($attemptTag): ${latest.selectedOptionId}. ${latest.selectedOptionLabel}",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
          )
          Text(
            text =
              "${if (latest.attemptNumber > 1) "最终" else ""}作答耗时: ${latest.responseTimeMs} ms" +
                (latest.roundTripFromPushMs?.let { " · 含网络: ${it} ms" } ?: "") +
                when (latest.isCorrect) {
                  true -> " · 判别: 正确"
                  false -> " · 判别: 错误（可点重置让展示端重选）"
                  null -> ""
                },
            style = MaterialTheme.typography.labelSmall,
            color = fg
          )
        }
      }
    }
  }
}

@Composable
private fun AnswerRecordsCard(
  records: List<QuestionAnswerRecord>,
  onClearRecords: () -> Unit
) {
  val context = LocalContext.current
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
        verticalAlignment = Alignment.CenterVertically
      ) {
        Icon(Icons.Default.Timer, contentDescription = null, tint = LabCyan, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(
          text = "作答记录与耗时统计 (${records.size})",
          style = MaterialTheme.typography.titleMedium,
          modifier = Modifier.weight(1f)
        )
        if (records.isNotEmpty()) {
          IconButton(
            onClick = {
              val text =
                records.joinToString("\n") { r ->
                  val judge =
                    when (r.isCorrect) {
                      true -> "正确"
                      false -> "错误"
                      null -> "-"
                    }
                  val stateTag = if (r.wasReset) "已重置" else "最终作答"
                  "#${r.seq} [第${r.attemptNumber}次·$stateTag] [${r.questionId}] 选择=${r.selectedOptionId}(${r.selectedOptionLabel}) 判别=$judge 作答时间=${r.responseTimeMs}ms 时间=${formatTimeMs(r.answeredAtMs)}"
                }
              val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
              cb?.setPrimaryClip(ClipData.newPlainText("DualPadAnswers", text))
              Toast.makeText(context, "已复制 ${records.size} 条作答记录", Toast.LENGTH_SHORT).show()
            },
            modifier = Modifier.minimumInteractiveComponentSize().testTag("copy_answer_records_button")
          ) {
            Icon(Icons.Default.ContentCopy, contentDescription = "复制作答记录", tint = LabCyan)
          }
          IconButton(
            onClick = onClearRecords,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("clear_answer_records_button")
          ) {
            Icon(Icons.Default.DeleteSweep, contentDescription = "清空作答记录", tint = LabTextSecondary)
          }
        }
      }

      if (records.isEmpty()) {
        Text(
          text = "暂无回传作答记录；下发题目并在展示端选择提交后，将在此自动记录答案、重置次数与最终作答耗时。",
          style = MaterialTheme.typography.labelSmall,
          color = LabTextMuted
        )
      } else {
        Column(
          modifier =
            Modifier
              .fillMaxWidth()
              .heightIn(max = 260.dp)
              .verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
          records.forEach { rec ->
            val judgeColor =
              when {
                rec.wasReset -> LabTextMuted
                rec.isCorrect == true -> LabEmerald
                rec.isCorrect == false -> LabCoral
                else -> LabCyan
              }
            val judgeText =
              when {
                rec.wasReset -> "已重置"
                rec.isCorrect == true -> "正确(最终)"
                rec.isCorrect == false -> "错误(最终)"
                else -> "最终作答"
              }
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              modifier =
                Modifier
                  .fillMaxWidth()
                  .clip(RoundedCornerShape(10.dp))
                  .background(LabSurfaceElevated)
                  .padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
              Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                  text = "#${rec.seq} [第${rec.attemptNumber}次] ${rec.questionTitle}",
                  style = MaterialTheme.typography.labelMedium,
                  color = if (rec.wasReset) LabTextSecondary else MaterialTheme.colorScheme.onSurface,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis
                )
                Text(
                  text = "选择 ${rec.selectedOptionId}. ${rec.selectedOptionLabel} · ${formatTimeMs(rec.answeredAtMs)}",
                  style = MaterialTheme.typography.labelSmall,
                  color = LabTextSecondary,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis
                )
              }
              Column(horizontalAlignment = Alignment.End) {
                Text(
                  text = "${rec.responseTimeMs} ms",
                  style = MaterialTheme.typography.titleMedium,
                  color = if (rec.wasReset) LabTextSecondary else LabCyan,
                  fontWeight = FontWeight.Bold
                )
                Text(
                  text = judgeText,
                  style = MaterialTheme.typography.labelSmall,
                  color = judgeColor
                )
              }
            }
          }
        }
      }
    }
  }
}

@Composable
fun SharedDisplayQuestionViewport(
  command: DisplayedQuestionCommand,
  submittedAnswer: SubmittedAnswerState?,
  isConnected: Boolean,
  onSubmitOptions: (List<QuestionOption>) -> Unit,
  onRetrySubmitAnswer: () -> Unit,
  modifier: Modifier = Modifier
) {
  val attemptNumber = command.resetEpoch + 1
  var liveElapsedMs by remember(command.messageId, command.resetEpoch) { mutableLongStateOf(0L) }
  var pendingSelectedIds by remember(command.messageId, command.resetEpoch) {
    mutableStateOf(emptySet<String>())
  }

  val activeSubmitted =
    submittedAnswer?.takeIf {
      it.seq == command.seq &&
        it.questionId == command.question.questionId &&
        it.attemptNumber == attemptNumber
    }

  LaunchedEffect(command.messageId, command.resetEpoch, activeSubmitted != null) {
    if (activeSubmitted != null) {
      liveElapsedMs = activeSubmitted.responseTimeMs
      return@LaunchedEffect
    }
    val startNanos = System.nanoTime()
    while (true) {
      liveElapsedMs = ((System.nanoTime() - startNanos) / 1_000_000L).coerceAtLeast(0L)
      delay(60L)
    }
  }

  val orderedPendingOptions =
    command.question.options.filter { it.id in pendingSelectedIds }

  Column(
    modifier =
      modifier
        .fillMaxSize()
        .padding(16.dp)
        .verticalScroll(rememberScrollState()),
    verticalArrangement = Arrangement.spacedBy(14.dp)
  ) {
    // Question Header + Mode Badge + Monotonic Timer
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.weight(1f)
      ) {
        Text(
          text = "题目 #${command.seq} · ${command.question.title}",
          style = MaterialTheme.typography.titleMedium,
          color = LabCyan,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
        Text(
          text = if (command.question.allowMultiple) "多选题" else "单选题",
          style = MaterialTheme.typography.labelSmall,
          color = if (command.question.allowMultiple) LabAmber else LabCyan,
          modifier =
            Modifier
              .clip(RoundedCornerShape(6.dp))
              .background(if (command.question.allowMultiple) LabAmberContainer else LabCyan.copy(alpha = 0.16f))
              .padding(horizontal = 8.dp, vertical = 2.dp)
        )
      }
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier =
          Modifier
            .clip(RoundedCornerShape(50))
            .background(if (activeSubmitted != null) LabEmeraldContainer else LabSurfaceElevated)
            .border(
              1.dp,
              if (activeSubmitted != null) LabEmerald else LabCyan.copy(alpha = 0.5f),
              RoundedCornerShape(50)
            )
            .padding(horizontal = 12.dp, vertical = 6.dp)
      ) {
        Icon(
          imageVector = Icons.Default.Timer,
          contentDescription = null,
          tint = if (activeSubmitted != null) LabEmerald else LabCyan,
          modifier = Modifier.size(16.dp)
        )
        Text(
          text =
            if (activeSubmitted != null) {
              "${if (attemptNumber > 1) "最终" else "作答"}耗时 ${activeSubmitted.responseTimeMs} ms"
            } else {
              "${if (attemptNumber > 1) "第${attemptNumber}次计时" else "计时"} ${liveElapsedMs} ms"
            },
          style = MaterialTheme.typography.labelLarge,
          color = if (activeSubmitted != null) LabEmerald else LabCyan
        )
      }
    }

    if (command.resetEpoch > 0 && activeSubmitted == null) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier =
          Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(LabAmberContainer)
            .border(1.dp, LabAmber.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag("question_reset_notice")
      ) {
        Icon(Icons.Default.RestartAlt, contentDescription = null, tint = LabAmber, modifier = Modifier.size(18.dp))
        Text(
          text = "主控端已重置本题回答，请重新选择图形并提交（第 $attemptNumber 次作答）",
          style = MaterialTheme.typography.labelLarge,
          color = LabAmber
        )
      }
    }

    // Prompt Card (with optional target graphic stimulus)
    Surface(
      color = LabSurface,
      shape = RoundedCornerShape(16.dp),
      modifier = Modifier.fillMaxWidth().border(1.dp, LabOutline, RoundedCornerShape(16.dp))
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxWidth().padding(18.dp)
      ) {
        Text(
          text = command.question.prompt,
          style = MaterialTheme.typography.headlineSmall,
          color = MaterialTheme.colorScheme.onSurface,
          modifier = Modifier.weight(1f)
        )
        command.question.promptShapeKey?.let { shape ->
          Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
          ) {
            ShapeGraphicBox(
              shapeKey = shape,
              modifier = Modifier.size(104.dp).testTag("question_prompt_shape")
            )
            Text(
              text = "参考图形",
              style = MaterialTheme.typography.labelSmall,
              color = LabCyan
            )
          }
        }
      }
    }

    val isOptionSelected: (QuestionOption) -> Boolean = { opt ->
      if (activeSubmitted != null) {
        opt.id in activeSubmitted.selectedOptionIds
      } else {
        opt.id in pendingSelectedIds
      }
    }

    val onOptionClick: (QuestionOption) -> Unit = { opt ->
      if (activeSubmitted == null) {
        if (command.question.needsExplicitSubmit) {
          pendingSelectedIds =
            if (command.question.allowMultiple) {
              if (opt.id in pendingSelectedIds) pendingSelectedIds - opt.id else pendingSelectedIds + opt.id
            } else {
              setOf(opt.id)
            }
        } else {
          onSubmitOptions(listOf(opt))
        }
      }
    }

    // Option Grid (2x2 on wide screen, single column on narrow screen)
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
      val useTwoColumns = maxWidth >= 560.dp && command.question.options.size >= 4
      if (useTwoColumns) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
          command.question.options.chunked(2).forEach { rowOpts ->
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
              rowOpts.forEach { opt ->
                DisplayAnswerOptionCard(
                  option = opt,
                  isMultiple = command.question.allowMultiple,
                  isSelected = isOptionSelected(opt),
                  isLockedSubmitted = activeSubmitted != null,
                  onClick = { onOptionClick(opt) },
                  modifier = Modifier.weight(1f)
                )
              }
              if (rowOpts.size == 1) {
                Spacer(Modifier.weight(1f))
              }
            }
          }
        }
      } else {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          command.question.options.forEach { opt ->
            DisplayAnswerOptionCard(
              option = opt,
              isMultiple = command.question.allowMultiple,
              isSelected = isOptionSelected(opt),
              isLockedSubmitted = activeSubmitted != null,
              onClick = { onOptionClick(opt) },
              modifier = Modifier.fillMaxWidth()
            )
          }
        }
      }
    }

    // Explicit Submit Button for Visual / Multi-Choice Questions
    if (command.question.needsExplicitSubmit && activeSubmitted == null) {
      Button(
        onClick = {
          if (orderedPendingOptions.isNotEmpty()) {
            onSubmitOptions(orderedPendingOptions)
          }
        },
        enabled = orderedPendingOptions.isNotEmpty(),
        shape = RoundedCornerShape(14.dp),
        modifier =
          Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .minimumInteractiveComponentSize()
            .testTag("submit_answer_button")
      ) {
        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(
          text =
            if (orderedPendingOptions.isEmpty()) {
              if (command.question.allowMultiple) "请选择至少一个图形后点击提交" else "请选择一个图形后点击提交"
            } else {
              "提交答案（已选 ${orderedPendingOptions.joinToString(", ") { it.id }}）"
            },
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold
        )
      }
    }

    // Submission Ack Status Strip
    if (activeSubmitted != null) {
      val acked = activeSubmitted.acknowledgedByController
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier =
          Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (acked) LabEmeraldContainer else LabAmberContainer)
            .border(1.dp, if (acked) LabEmerald else LabAmber, RoundedCornerShape(12.dp))
            .padding(12.dp)
      ) {
        Icon(
          imageVector = Icons.Default.CheckCircle,
          contentDescription = null,
          tint = if (acked) LabEmerald else LabAmber,
          modifier = Modifier.size(20.dp)
        )
        Text(
          text =
            if (acked) {
              "已提交 [${activeSubmitted.selectedOptionId}] ${activeSubmitted.selectedOptionLabel} · 主控端已确认记录 (${activeSubmitted.responseTimeMs} ms)"
            } else {
              "已提交 [${activeSubmitted.selectedOptionId}] ${activeSubmitted.selectedOptionLabel} · 正在回传主控端…"
            },
          style = MaterialTheme.typography.bodyMedium,
          color = if (acked) LabEmerald else LabAmber,
          modifier = Modifier.weight(1f)
        )
        if (!acked) {
          OutlinedButton(
            onClick = onRetrySubmitAnswer,
            enabled = isConnected,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("retry_submit_answer_button")
          ) {
            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("重发")
          }
        }
      }
    }
  }
}

@Composable
private fun DisplayAnswerOptionCard(
  option: QuestionOption,
  isMultiple: Boolean,
  isSelected: Boolean,
  isLockedSubmitted: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier
) {
  val activeAccent = if (isLockedSubmitted) LabEmerald else LabCyan
  val borderColor = if (isSelected) activeAccent else LabOutline
  val containerColor =
    when {
      isSelected && isLockedSubmitted -> LabEmeraldContainer
      isSelected -> LabCyan.copy(alpha = 0.14f)
      else -> LabSurfaceElevated
    }
  val selectorIcon =
    when {
      isMultiple && isSelected -> Icons.Default.CheckBox
      isMultiple -> Icons.Default.CheckBoxOutlineBlank
      isSelected -> Icons.Default.RadioButtonChecked
      else -> Icons.Default.RadioButtonUnchecked
    }

  Button(
    onClick = onClick,
    enabled = !isLockedSubmitted,
    shape = RoundedCornerShape(16.dp),
    colors =
      ButtonDefaults.buttonColors(
        containerColor = containerColor,
        contentColor = MaterialTheme.colorScheme.onSurface,
        disabledContainerColor = if (isSelected) LabEmeraldContainer else LabSurfaceElevated.copy(alpha = 0.55f),
        disabledContentColor = if (isSelected) LabEmerald else LabTextMuted
      ),
    modifier =
      modifier
        .minimumInteractiveComponentSize()
        .heightIn(min = if (option.shapeKey != null) 142.dp else 76.dp)
        .border(if (isSelected) 2.5.dp else 1.dp, borderColor, RoundedCornerShape(16.dp))
        .testTag("answer_option_${option.id.lowercase()}_button")
  ) {
    if (option.shapeKey != null) {
      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp, horizontal = 4.dp)
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
          modifier = Modifier.fillMaxWidth()
        ) {
          Box(
            contentAlignment = Alignment.Center,
            modifier =
              Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(if (isSelected) activeAccent else LabCyan.copy(alpha = 0.2f))
          ) {
            Text(
              text = option.id,
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.Bold,
              color = if (isSelected) Color.Black else LabCyan
            )
          }
          Icon(
            imageVector = selectorIcon,
            contentDescription = if (isSelected) "已选择" else "未选择",
            tint = if (isSelected) activeAccent else LabTextSecondary
          )
        }
        ShapeGraphicBox(shapeKey = option.shapeKey, modifier = Modifier.size(88.dp))
        Text(
          text = option.label,
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.SemiBold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
      }
    } else {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp, horizontal = 4.dp)
      ) {
        Box(
          contentAlignment = Alignment.Center,
          modifier =
            Modifier
              .size(38.dp)
              .clip(CircleShape)
              .background(if (isSelected) activeAccent else LabCyan.copy(alpha = 0.2f))
        ) {
          Text(
            text = option.id,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = if (isSelected) Color.Black else LabCyan
          )
        }
        Text(
          text = option.label,
          style = MaterialTheme.typography.titleLarge,
          modifier = Modifier.weight(1f)
        )
        if (isSelected) {
          Icon(Icons.Default.CheckCircle, contentDescription = "已选", tint = activeAccent)
        }
      }
    }
  }
}

@Composable
private fun CustomQuestionDialog(
  initial: DemoQuestion,
  onDismiss: () -> Unit,
  onConfirm: (DemoQuestion) -> Unit
) {
  var title by rememberSaveable { mutableStateOf("自定义题目") }
  var prompt by rememberSaveable { mutableStateOf(initial.prompt) }
  var allowMultiple by rememberSaveable { mutableStateOf(initial.allowMultiple) }
  var optA by rememberSaveable { mutableStateOf(initial.options.getOrNull(0)?.label ?: "选项 A") }
  var optB by rememberSaveable { mutableStateOf(initial.options.getOrNull(1)?.label ?: "选项 B") }
  var optC by rememberSaveable { mutableStateOf(initial.options.getOrNull(2)?.label ?: "选项 C") }
  var optD by rememberSaveable { mutableStateOf(initial.options.getOrNull(3)?.label ?: "选项 D") }

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = LabSurface,
    title = { Text("编辑自定义题目") },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
          modifier = Modifier.fillMaxWidth()
        ) {
          Text(text = "多选模式（需点提交）", style = MaterialTheme.typography.labelLarge)
          Switch(checked = allowMultiple, onCheckedChange = { allowMultiple = it })
        }
        OutlinedTextField(
          value = title,
          onValueChange = { title = it },
          label = { Text("题目标题") },
          singleLine = true,
          colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = LabCyan, unfocusedBorderColor = LabOutline),
          modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
          value = prompt,
          onValueChange = { prompt = it },
          label = { Text("题干内容") },
          colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = LabCyan, unfocusedBorderColor = LabOutline),
          modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
          value = optA,
          onValueChange = { optA = it },
          label = { Text("选项 A") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
          value = optB,
          onValueChange = { optB = it },
          label = { Text("选项 B") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
          value = optC,
          onValueChange = { optC = it },
          label = { Text("选项 C（留空则省略）") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
          value = optD,
          onValueChange = { optD = it },
          label = { Text("选项 D（留空则省略）") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth()
        )
      }
    },
    confirmButton = {
      Button(
        onClick = {
          val options =
            buildList {
              add(QuestionOption("A", optA.trim().ifBlank { "选项 A" }))
              add(QuestionOption("B", optB.trim().ifBlank { "选项 B" }))
              if (optC.isNotBlank()) add(QuestionOption("C", optC.trim()))
              if (optD.isNotBlank()) add(QuestionOption("D", optD.trim()))
            }
          onConfirm(
            DemoQuestion(
              questionId = "CUSTOM-${System.currentTimeMillis() % 1000}",
              title = title.trim().ifBlank { "自定义题目" },
              prompt = prompt.trim().ifBlank { "请选择最符合的一项：" },
              options = options,
              correctOptionId = null,
              allowMultiple = allowMultiple,
              requiresSubmitButton = allowMultiple
            )
          )
        },
        modifier = Modifier.minimumInteractiveComponentSize().testTag("confirm_custom_question_button")
      ) {
        Text("应用题目")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss, modifier = Modifier.minimumInteractiveComponentSize()) {
        Text("取消")
      }
    }
  )
}
