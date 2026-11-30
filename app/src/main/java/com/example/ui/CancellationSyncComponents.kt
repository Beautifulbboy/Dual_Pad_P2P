package com.example.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.ScatterPlot
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.p2p.model.CancellationEvaluation
import com.example.p2p.model.CancellationLayoutMode
import com.example.p2p.model.CancellationQuestion
import com.example.p2p.model.CancellationRecordItem
import com.example.p2p.model.CancellationSymbol
import com.example.p2p.model.CancellationSyncStatus
import com.example.p2p.model.ControllerCancellationTelemetry
import com.example.p2p.model.DemoCancellationBank
import com.example.p2p.model.DisplayCancellationState
import com.example.p2p.model.DrawingPoint
import com.example.p2p.model.DrawingStroke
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

@Composable
fun CancellationTargetBadge(
  symbol: CancellationSymbol,
  compact: Boolean = false,
  modifier: Modifier = Modifier
) {
  Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 6.dp),
    modifier =
      modifier
        .clip(RoundedCornerShape(if (compact) 8.dp else 10.dp))
        .background(Color.White)
        .border(1.dp, LabCyan.copy(alpha = 0.65f), RoundedCornerShape(if (compact) 8.dp else 10.dp))
        .padding(horizontal = if (compact) 6.dp else 8.dp, vertical = if (compact) 3.dp else 4.dp)
  ) {
    CancellationSymbolGraphic(
      symbol = symbol,
      modifier = Modifier.size(if (compact) 20.dp else 26.dp)
    )
    Text(
      text = symbol.labelZh,
      style = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium,
      color = Color(0xFF0F172A),
      fontWeight = FontWeight.Bold
    )
  }
}

/**
 * Renders either:
 * - Display mode (`isDisplayMode = true`): borderless pure white canvas with NO picture borders,
 *   NO interactive highlights, and NO hover dot — showing ONLY the pictures and drawn strokes.
 * - Controller review mode (`isDisplayMode = false`): live board with subtle placement guides,
 *   post-pause green check / red cross / missed masks, and tap-to-toggle adjustment.
 */
@Composable
fun SharedCancellationBoardView(
  question: CancellationQuestion,
  strokes: List<DrawingStroke>,
  markedTileIndices: Set<Int> = emptySet(),
  evaluation: CancellationEvaluation? = null,
  showEvaluationMasks: Boolean = false,
  isDisplayMode: Boolean = false,
  onTileClick: ((Int) -> Unit)? = null,
  boardModifier: Modifier = Modifier
) {
  val aspect = question.boardAspectRatio.coerceIn(1.0f, 2.5f)
  val items = question.effectiveItems

  val containerModifier =
    if (isDisplayMode) {
      boardModifier
        .aspectRatio(aspect)
        .background(Color.White)
    } else {
      boardModifier
        .aspectRatio(aspect)
        .clip(RoundedCornerShape(14.dp))
        .background(Color.White)
        .border(1.5.dp, Color(0xFFCBD5E1), RoundedCornerShape(14.dp))
    }

  BoxWithConstraints(modifier = containerModifier) {
    val boardW = maxWidth
    val boardH = maxHeight

    // 1. Positioned Pictures (Ordered Grid or Unordered Scattered)
    items.forEach { item ->
      val idx = item.index
      val symbol = CancellationSymbol.fromId(item.symbolId) ?: CancellationSymbol.STAR
      val itemW = boardW * item.wNorm
      val itemH = boardH * item.hNorm
      val leftDp = (boardW * item.cx - itemW / 2f).coerceIn(0.dp, (boardW - itemW).coerceAtLeast(0.dp))
      val topDp = (boardH * item.cy - itemH / 2f).coerceIn(0.dp, (boardH - itemH).coerceAtLeast(0.dp))

      if (isDisplayMode) {
        // Display side: NO border, NO card background, NO live highlight, ONLY the symbol art
        Box(
          contentAlignment = Alignment.Center,
          modifier =
            Modifier
              .offset(x = leftDp, y = topDp)
              .size(width = itemW, height = itemH)
              .testTag("cancellation_tile_$idx")
        ) {
          CancellationSymbolGraphic(
            symbol = symbol,
            modifier =
              Modifier
                .fillMaxSize()
                .graphicsLayer { rotationZ = item.rotationDeg }
          )
        }
      } else {
        val isCorrect = showEvaluationMasks && evaluation != null && idx in evaluation.correctIndices
        val isWrong = showEvaluationMasks && evaluation != null && idx in evaluation.wrongIndices
        val isMissed = showEvaluationMasks && evaluation != null && idx in evaluation.missedIndices
        val isMarkedLive = !showEvaluationMasks && idx in markedTileIndices

        val itemShape =
          if (question.layoutMode == CancellationLayoutMode.GRID) RoundedCornerShape(8.dp) else CircleShape
        val borderColor =
          when {
            isCorrect -> Color(0xFF16A34A)
            isWrong -> Color(0xFFDC2626)
            isMissed -> Color(0xFFD97706)
            isMarkedLive -> LabCyan
            else -> Color(0xFFE2E8F0)
          }
        val borderWidth = if (isCorrect || isWrong || isMissed || isMarkedLive) 2.5.dp else 1.dp
        val clickMod = if (onTileClick != null) Modifier.clickable { onTileClick(idx) } else Modifier

        Box(
          contentAlignment = Alignment.Center,
          modifier =
            Modifier
              .offset(x = leftDp, y = topDp)
              .size(width = itemW, height = itemH)
              .clip(itemShape)
              .border(borderWidth, borderColor, itemShape)
              .then(clickMod)
              .testTag("cancellation_tile_$idx")
        ) {
          CancellationSymbolGraphic(
            symbol = symbol,
            modifier =
              Modifier
                .fillMaxSize(0.90f)
                .graphicsLayer { rotationZ = item.rotationDeg }
          )

          if (isMarkedLive) {
            Box(modifier = Modifier.fillMaxSize().background(LabCyan.copy(alpha = 0.14f)))
          }

          if (isCorrect) {
            Box(
              modifier = Modifier.fillMaxSize().background(Color(0xFF22C55E).copy(alpha = 0.25f))
            ) {
              Box(
                contentAlignment = Alignment.Center,
                modifier =
                  Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF16A34A))
                    .align(Alignment.TopEnd)
                    .padding(2.dp)
              ) {
                Icon(
                  imageVector = Icons.Default.Check,
                  contentDescription = "正确",
                  tint = Color.White,
                  modifier = Modifier.size(14.dp)
                )
              }
            }
          } else if (isWrong) {
            Box(
              modifier = Modifier.fillMaxSize().background(Color(0xFFEF4444).copy(alpha = 0.26f))
            ) {
              Box(
                contentAlignment = Alignment.Center,
                modifier =
                  Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFDC2626))
                    .align(Alignment.TopEnd)
                    .padding(2.dp)
              ) {
                Icon(
                  imageVector = Icons.Default.Close,
                  contentDescription = "错误",
                  tint = Color.White,
                  modifier = Modifier.size(14.dp)
                )
              }
            }
          } else if (isMissed) {
            Box(
              modifier = Modifier.fillMaxSize().background(Color(0xFFF59E0B).copy(alpha = 0.16f))
            ) {
              Text(
                text = "漏",
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                modifier =
                  Modifier
                    .align(Alignment.TopEnd)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color(0xFFD97706))
                    .padding(horizontal = 3.dp, vertical = 0.dp)
              )
            }
          }
        }
      }
    }

    // 2. Stylus Ink Strokes Overlay (only ink strokes are shown)
    Canvas(modifier = Modifier.fillMaxSize()) {
      strokes.forEach { stroke ->
        if (stroke.points.isEmpty()) return@forEach
        val strokeColor =
          runCatching { Color(android.graphics.Color.parseColor(stroke.colorHex)) }
            .getOrDefault(Color(0xFFDC2626))
        val baseWidth = (stroke.strokeWidthNorm * size.width).coerceIn(3f, 20f)
        if (stroke.points.size == 1) {
          val pt = stroke.points.first()
          drawCircle(
            color = strokeColor,
            radius = baseWidth * 0.55f,
            center = Offset(pt.x * size.width, pt.y * size.height)
          )
        } else {
          val path = Path()
          val first = stroke.points.first()
          var prevX = first.x * size.width
          var prevY = first.y * size.height
          path.moveTo(prevX, prevY)
          for (i in 1 until stroke.points.size) {
            val cur = stroke.points[i]
            val curX = cur.x * size.width
            val curY = cur.y * size.height
            path.quadraticTo(prevX, prevY, (prevX + curX) * 0.5f, (prevY + curY) * 0.5f)
            prevX = curX
            prevY = curY
          }
          path.lineTo(prevX, prevY)
          drawPath(
            path = path,
            color = strokeColor,
            style = Stroke(width = baseWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
          )
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SharedCancellationControlPanel(
  isReady: Boolean,
  telemetry: ControllerCancellationTelemetry,
  onStartCancellation: (CancellationQuestion) -> Unit,
  onToggleTileAdjustment: (Int) -> Unit,
  onResetManualAdjustments: () -> Unit,
  onAdjustFinalScore: (Int) -> Unit,
  onConfirmFinalGrade: () -> Unit,
  onClearRecords: () -> Unit,
  modifier: Modifier = Modifier
) {
  var selectedQuestion by remember { mutableStateOf(DemoCancellationBank.presets.first()) }
  var layoutMode by remember { mutableStateOf(CancellationLayoutMode.SCATTERED) }
  var pictureCount by remember { mutableStateOf(40) }
  var targetCountSetting by remember { mutableStateOf(3) }

  Column(
    modifier = modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(12.dp)
  ) {
    // 1. Big Question Setup & Start Card
    Surface(
      color = LabSurface,
      shape = RoundedCornerShape(16.dp),
      modifier = Modifier.fillMaxWidth().border(1.dp, LabOutline, RoundedCornerShape(16.dp))
    ) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        Column(modifier = Modifier.fillMaxWidth()) {
          Text(
            text = "45秒 找图划消大题",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface
          )
          Text(
            text =
              if (isReady) "支持无序散落（大小/间距不规则）与顺序网格，图量支持 36～48 张；展示端无边框纯净作答，45s 自动暂停后主控核对判分"
              else "请先与展示端建立连接后再点击开始",
            style = MaterialTheme.typography.labelSmall,
            color = if (isReady) LabEmerald else LabAmber
          )
        }

        // Presets Row
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
          DemoCancellationBank.presets.forEach { preset ->
            val selected = selectedQuestion.questionId == preset.questionId
            FilterChip(
              selected = selected,
              onClick = {
                selectedQuestion = preset
                layoutMode = preset.layoutMode
                pictureCount = preset.effectiveItems.size
                targetCountSetting = preset.targetSymbolIds.size
              },
              label = { Text("${preset.questionId} (${preset.layoutMode.labelZh}·${preset.effectiveItems.size}图)") },
              colors =
                FilterChipDefaults.filterChipColors(
                  selectedContainerColor = LabCyan.copy(alpha = 0.2f),
                  selectedLabelColor = LabCyan
                ),
              modifier = Modifier.testTag("cancel_preset_${preset.questionId.lowercase()}")
            )
          }
        }

        // Layout Mode + Picture Count + Target Count + Reshuffle
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
          CancellationLayoutMode.entries.forEach { mode ->
            FilterChip(
              selected = layoutMode == mode,
              onClick = {
                layoutMode = mode
                selectedQuestion =
                  DemoCancellationBank.createShuffledQuestion(
                    questionId = selectedQuestion.questionId,
                    targetSymbols = selectedQuestion.targetSymbols,
                    layoutMode = mode,
                    totalCount = pictureCount
                  )
              },
              leadingIcon = {
                Icon(
                  imageVector = if (mode == CancellationLayoutMode.SCATTERED) Icons.Default.ScatterPlot else Icons.Default.GridView,
                  contentDescription = null,
                  modifier = Modifier.size(16.dp)
                )
              },
              label = { Text(mode.labelZh) },
              colors =
                FilterChipDefaults.filterChipColors(
                  selectedContainerColor = LabEmerald.copy(alpha = 0.2f),
                  selectedLabelColor = LabEmerald
                ),
              modifier = Modifier.testTag("cancel_layout_${mode.wireValue}")
            )
          }

          listOf(36, 40, 48).forEach { cnt ->
            FilterChip(
              selected = pictureCount == cnt,
              onClick = {
                pictureCount = cnt
                selectedQuestion =
                  DemoCancellationBank.createShuffledQuestion(
                    questionId = selectedQuestion.questionId,
                    targetSymbols = selectedQuestion.targetSymbols,
                    layoutMode = layoutMode,
                    totalCount = cnt
                  )
              },
              label = { Text("${cnt}图") },
              colors =
                FilterChipDefaults.filterChipColors(
                  selectedContainerColor = LabCyan.copy(alpha = 0.2f),
                  selectedLabelColor = LabCyan
                ),
              modifier = Modifier.testTag("cancel_count_$cnt")
            )
          }
        }

        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
          listOf(2, 3, 4).forEach { cnt ->
            OutlinedButton(
              onClick = {
                targetCountSetting = cnt
                selectedQuestion =
                  DemoCancellationBank.createRandomQuestion(
                    targetTypeCount = cnt,
                    layoutMode = layoutMode,
                    totalCount = pictureCount
                  )
              },
              modifier = Modifier.minimumInteractiveComponentSize().testTag("cancel_random_$cnt")
            ) {
              Icon(Icons.Default.Casino, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(4.dp))
              Text("随机${cnt}种")
            }
          }
          OutlinedButton(
            onClick = {
              selectedQuestion =
                DemoCancellationBank.createShuffledQuestion(
                  questionId = selectedQuestion.questionId,
                  targetSymbols = selectedQuestion.targetSymbols,
                  layoutMode = layoutMode,
                  totalCount = pictureCount
                )
            },
            modifier = Modifier.minimumInteractiveComponentSize().testTag("cancel_shuffle_button")
          ) {
            Icon(Icons.Default.Shuffle, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("重新乱序排布")
          }
        }

        // Target symbols legend preview
        Column(
          modifier =
            Modifier
              .fillMaxWidth()
              .clip(RoundedCornerShape(12.dp))
              .background(LabSurfaceElevated)
              .padding(10.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          Text(
            text = "${selectedQuestion.title} · 共 ${selectedQuestion.effectiveItems.size} 张图（含目标 ${selectedQuestion.targetCountInBoard} 个）",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface
          )
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
          ) {
            selectedQuestion.targetSymbols.forEach { sym ->
              CancellationTargetBadge(symbol = sym)
            }
          }
        }

        val isRunning =
          telemetry.status == CancellationSyncStatus.PENDING ||
            telemetry.status == CancellationSyncStatus.RETRYING ||
            telemetry.status == CancellationSyncStatus.ACTIVE
        Button(
          onClick = { onStartCancellation(selectedQuestion) },
          enabled = isReady && !isRunning,
          modifier =
            Modifier
              .fillMaxWidth()
              .minimumInteractiveComponentSize()
              .testTag("cancel_start_button")
        ) {
          Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
          Spacer(Modifier.width(6.dp))
          Text(
            text =
              if (telemetry.status == CancellationSyncStatus.PAUSED || telemetry.status == CancellationSyncStatus.GRADED) {
                "重新开始新一轮 45s 找图大题"
              } else {
                "点击开始（展示端显示并计时 45s）"
              },
            fontWeight = FontWeight.Bold
          )
        }
      }
    }

    // 2. Live Board + Post-Pause Overlay + Manual Adjustment & Final Scoring
    val activeQ = telemetry.activeQuestion
    if (activeQ != null) {
      val canReview =
        telemetry.status == CancellationSyncStatus.PAUSED ||
          telemetry.status == CancellationSyncStatus.GRADED
      val statusColor =
        when (telemetry.status) {
          CancellationSyncStatus.ACTIVE -> LabCyan
          CancellationSyncStatus.PAUSED -> LabAmber
          CancellationSyncStatus.GRADED -> LabEmerald
          CancellationSyncStatus.FAILED -> LabCoral
          else -> LabTextSecondary
        }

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
                text = "展示端作答同步与判分看板 (${activeQ.questionId}#${telemetry.activeSeq})",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
              )
              Text(
                text = telemetry.status.labelZh,
                style = MaterialTheme.typography.labelLarge,
                color = statusColor,
                fontWeight = FontWeight.Bold
              )
            }
            val secLeft = (telemetry.remainingMs / 1000f)
            Surface(
              color = if (telemetry.remainingMs <= 10_000L && telemetry.status == CancellationSyncStatus.ACTIVE) LabCoralContainer else LabSurfaceElevated,
              shape = RoundedCornerShape(10.dp)
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
              ) {
                Icon(Icons.Default.Timer, contentDescription = null, tint = statusColor, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(
                  text = String.format(Locale.US, "%.1fs", secLeft),
                  style = MaterialTheme.typography.titleSmall,
                  color = statusColor,
                  fontWeight = FontWeight.Bold
                )
              }
            }
          }

          if (telemetry.status == CancellationSyncStatus.ACTIVE) {
            val totalMs = (activeQ.durationSeconds * 1000f).coerceAtLeast(1f)
            LinearProgressIndicator(
              progress = { (telemetry.remainingMs / totalMs).coerceIn(0f, 1f) },
              color = LabCyan,
              trackColor = LabSurfaceElevated,
              modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp))
            )
          }

          // Evaluation Overlay Board (Green Check / Red Cross after Pause; clickable to adjust!)
          SharedCancellationBoardView(
            question = activeQ,
            strokes = telemetry.liveStrokes,
            markedTileIndices = telemetry.evaluation.effectiveMarkedIndices,
            evaluation = telemetry.evaluation,
            showEvaluationMasks = canReview,
            isDisplayMode = false,
            onTileClick = if (canReview) onToggleTileAdjustment else null,
            boardModifier = Modifier.fillMaxWidth()
          )

          if (canReview) {
            Text(
              text = "提示：绿色对勾(✓)为正确找出的目标，红色叉叉(✕)为误划图案，橙色「漏」为未找出目标。点击任意图案可手动调整是否计入已作答。",
              style = MaterialTheme.typography.labelSmall,
              color = LabCyan
            )
          }

          // Auto / Adjusted Counts Row
          val eval = telemetry.evaluation
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            CancellationStatBox(
              label = "正确个数",
              value = "${eval.finalCorrectCount} / ${eval.totalTargets}",
              valueColor = LabEmerald,
              modifier = Modifier.weight(1f).testTag("cancel_correct_count")
            )
            CancellationStatBox(
              label = "错误个数",
              value = "${eval.finalWrongCount}",
              valueColor = LabCoral,
              modifier = Modifier.weight(1f).testTag("cancel_wrong_count")
            )
            CancellationStatBox(
              label = "漏选个数",
              value = "${eval.finalMissedCount}",
              valueColor = LabAmber,
              modifier = Modifier.weight(1f).testTag("cancel_missed_count")
            )
          }

          if (canReview) {
            // Manual Adjustment & Final Score Controls
            Surface(
              color = LabSurfaceElevated,
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier.fillMaxWidth().border(1.dp, LabOutline, RoundedCornerShape(12.dp))
            ) {
              Column(
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically
                ) {
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = "最终判分（系统建议 ${eval.suggestedScore} / 满分 ${eval.maxScore}）",
                      style = MaterialTheme.typography.titleSmall,
                      color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                      text =
                        if (eval.wasManuallyAdjusted || telemetry.manualFinalScore != eval.suggestedScore) {
                          "已手动微调（原始自动：对 ${eval.autoCorrectCount} / 错 ${eval.autoWrongCount}）"
                        } else {
                          "自动计算：正确×${activeQ.pointsPerCorrect}分 - 错误×${activeQ.penaltyPerWrong}分"
                        },
                      style = MaterialTheme.typography.labelSmall,
                      color = LabTextSecondary
                    )
                  }
                  if (eval.wasManuallyAdjusted || telemetry.manualFinalScore != eval.suggestedScore) {
                    OutlinedButton(
                      onClick = onResetManualAdjustments,
                      modifier = Modifier.minimumInteractiveComponentSize().testTag("cancel_reset_adjust_button")
                    ) {
                      Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                      Spacer(Modifier.width(4.dp))
                      Text("恢复自动")
                    }
                  }
                }

                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.spacedBy(10.dp),
                  verticalAlignment = Alignment.CenterVertically
                ) {
                  OutlinedButton(
                    onClick = { onAdjustFinalScore(-1) },
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("cancel_score_minus")
                  ) {
                    Icon(Icons.Default.Remove, contentDescription = "减1分")
                  }
                  Text(
                    text = "${telemetry.manualFinalScore} 分",
                    style = MaterialTheme.typography.headlineSmall,
                    color = LabCyan,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.testTag("cancel_final_score_text")
                  )
                  OutlinedButton(
                    onClick = { onAdjustFinalScore(1) },
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("cancel_score_plus")
                  ) {
                    Icon(Icons.Default.Add, contentDescription = "加1分")
                  }
                  Spacer(Modifier.weight(1f))
                  Button(
                    onClick = onConfirmFinalGrade,
                    colors = ButtonDefaults.buttonColors(containerColor = LabEmerald, contentColor = Color(0xFF062315)),
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("cancel_confirm_grade_button")
                  ) {
                    Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                      text = if (telemetry.status == CancellationSyncStatus.GRADED) "更新最终判分" else "确认最终判分",
                      fontWeight = FontWeight.Bold
                    )
                  }
                }
              }
            }
          }
        }
      }
    }

    // 3. Saved Cancellation History Card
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
            text = "划消大题判分记录 (${telemetry.records.size})",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
          )
          if (telemetry.records.isNotEmpty()) {
            IconButton(
              onClick = onClearRecords,
              modifier = Modifier.minimumInteractiveComponentSize().testTag("cancel_clear_records_button")
            ) {
              Icon(Icons.Default.DeleteSweep, contentDescription = "清空划消记录", tint = LabTextSecondary)
            }
          }
        }

        if (telemetry.records.isEmpty()) {
          Text(
            text = "暂无已确认的找图划消判分记录。",
            style = MaterialTheme.typography.bodySmall,
            color = LabTextMuted
          )
        } else {
          telemetry.records.forEach { rec ->
            CancellationRecordRow(rec = rec)
          }
        }
      }
    }
  }
}

@Composable
private fun CancellationRecordRow(rec: CancellationRecordItem) {
  Column(
    modifier =
      Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(12.dp))
        .background(LabSurfaceElevated)
        .border(1.dp, LabOutline, RoundedCornerShape(12.dp))
        .padding(10.dp),
    verticalArrangement = Arrangement.spacedBy(4.dp)
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically
    ) {
      Text(
        text = "#${rec.seq} ${rec.title}",
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f)
      )
      Text(
        text = "${rec.finalScore} / ${rec.maxScore} 分",
        style = MaterialTheme.typography.labelLarge,
        color = LabEmerald,
        fontWeight = FontWeight.Bold
      )
    }
    Text(
      text =
        "最终：对 ${rec.finalCorrectCount}/${rec.totalTargets} · 错 ${rec.finalWrongCount} · 漏 ${rec.missedCount}" +
          (if (rec.wasManuallyAdjusted) "（已手动调整）" else "（自动判分）") +
          " · ${formatTimeMs(rec.savedAtMs)}",
      style = MaterialTheme.typography.labelSmall,
      color = LabTextSecondary
    )
  }
}

@Composable
private fun CancellationStatBox(
  label: String,
  value: String,
  valueColor: Color,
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
      style = MaterialTheme.typography.titleMedium,
      color = valueColor,
      fontWeight = FontWeight.Bold,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis
    )
  }
}

/**
 * Full-fit, zero-scroll Display viewport:
 * - Compact single-strip target header + timer + stylus controls so 100% of the board fits on screen.
 * - Board maximizes available width/height tightly hugging picture bounds.
 * - Zero picture borders, zero hover markers, and zero non-stroke interactive styling on Display.
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalComposeUiApi::class)
@Composable
fun SharedDisplayCancellationViewport(
  displayState: DisplayCancellationState,
  isConnected: Boolean,
  onStartStroke: (DrawingPoint, String, Float, String) -> Long?,
  onAppendPoints: (Long, List<DrawingPoint>) -> Unit,
  onEndStroke: (Long) -> Unit,
  onUndo: () -> Unit,
  onClear: () -> Unit,
  onToggleStylusOnly: (Boolean) -> Unit,
  onRejectedTouch: () -> Unit,
  onRetrySubmitFinish: () -> Unit,
  modifier: Modifier = Modifier
) {
  val cmd = displayState.command ?: return
  val q = cmd.question
  val currentStylusOnly by rememberUpdatedState(displayState.stylusOnly)
  val currentPaused by rememberUpdatedState(displayState.isPaused)
  var activeStrokeId by remember(cmd.messageId) { mutableStateOf<Long?>(null) }

  Column(
    modifier =
      modifier
        .fillMaxSize()
        .background(Color.White)
        .padding(horizontal = 6.dp, vertical = 4.dp),
    verticalArrangement = Arrangement.spacedBy(4.dp),
    horizontalAlignment = Alignment.CenterHorizontally
  ) {
    // 1. Ultra-compact single-bar header (targets + 45s timer + stylus tools)
    Surface(
      color = Color(0xFFF8FAFC),
      shape = RoundedCornerShape(10.dp),
      modifier = Modifier.fillMaxWidth()
    ) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
      ) {
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
          modifier = Modifier.weight(1f)
        ) {
          Text(
            text = "请划出:",
            style = MaterialTheme.typography.labelLarge,
            color = Color(0xFF0F172A),
            fontWeight = FontWeight.Bold,
            modifier = Modifier.align(Alignment.CenterVertically)
          )
          q.targetSymbols.forEach { sym ->
            CancellationTargetBadge(symbol = sym, compact = true)
          }
        }

        // Stylus-only toggle + Undo + Clear
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
          Text(
            text = "仅主动笔",
            style = MaterialTheme.typography.labelSmall,
            color = Color(0xFF475569)
          )
          Switch(
            checked = displayState.stylusOnly,
            onCheckedChange = onToggleStylusOnly,
            enabled = !displayState.isPaused,
            modifier = Modifier.testTag("display_cancellation_stylus_switch")
          )
          OutlinedButton(
            onClick = onUndo,
            enabled = !displayState.isPaused && displayState.strokes.isNotEmpty(),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
            modifier = Modifier.minimumInteractiveComponentSize().testTag("display_cancellation_undo")
          ) {
            Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "撤销", modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(2.dp))
            Text("撤销", style = MaterialTheme.typography.labelSmall)
          }
          OutlinedButton(
            onClick = onClear,
            enabled = !displayState.isPaused && displayState.strokes.isNotEmpty(),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
            modifier = Modifier.minimumInteractiveComponentSize().testTag("display_cancellation_clear")
          ) {
            Icon(Icons.Default.DeleteSweep, contentDescription = "清空", modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(2.dp))
            Text("清空", style = MaterialTheme.typography.labelSmall)
          }

          val secLeft = displayState.remainingMs / 1000f
          val timerColor =
            when {
              displayState.isPaused -> LabAmber
              displayState.remainingMs <= 10_000L -> LabCoral
              else -> Color(0xFF059669)
            }
          Surface(
            color = timerColor.copy(alpha = 0.14f),
            shape = RoundedCornerShape(8.dp)
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
              Icon(
                imageVector = if (displayState.isPaused) Icons.Default.Lock else Icons.Default.Timer,
                contentDescription = null,
                tint = timerColor,
                modifier = Modifier.size(16.dp)
              )
              Spacer(Modifier.width(4.dp))
              Text(
                text =
                  if (displayState.isPaused) "已暂停"
                  else String.format(Locale.US, "%.1fs", secLeft),
                style = MaterialTheme.typography.titleSmall,
                color = timerColor,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.testTag("display_cancellation_timer")
              )
            }
          }
        }
      }
    }

    // 2. Full-fit Canvas Board (fits 100% inside available height & width, tight margins, NO tile borders)
    val stylusModifier =
      Modifier.pointerInput(cmd.messageId) {
        awaitPointerEventScope {
          while (true) {
            val event = awaitPointerEvent()
            if (currentPaused) {
              activeStrokeId = null
              continue
            }
            val change = event.changes.firstOrNull() ?: continue
            val isStylus =
              change.type == PointerType.Stylus || change.type == PointerType.Eraser
            if (currentStylusOnly && !isStylus) {
              if (event.type == PointerEventType.Press) {
                onRejectedTouch()
              }
              continue
            }
            val w = size.width.toFloat().coerceAtLeast(1f)
            val h = size.height.toFloat().coerceAtLeast(1f)
            val normPt =
              DrawingPoint(
                x = (change.position.x / w).coerceIn(0f, 1f),
                y = (change.position.y / h).coerceIn(0f, 1f),
                p = change.pressure.coerceIn(0.1f, 1f)
              )
            val pointerStr = if (isStylus) "stylus" else "touch"

            when (event.type) {
              PointerEventType.Move -> {
                if (change.pressed) {
                  val sid = activeStrokeId
                  if (sid != null) {
                    val hist = change.historical.map {
                      DrawingPoint(
                        x = (it.position.x / w).coerceIn(0f, 1f),
                        y = (it.position.y / h).coerceIn(0f, 1f),
                        p = change.pressure.coerceIn(0.1f, 1f)
                      )
                    }
                    onAppendPoints(sid, hist + normPt)
                  }
                  change.consume()
                }
              }
              PointerEventType.Press -> {
                activeStrokeId = onStartStroke(normPt, "#DC2626", 0.0065f, pointerStr)
                change.consume()
              }
              PointerEventType.Release, PointerEventType.Exit -> {
                val sid = activeStrokeId
                if (sid != null) {
                  onEndStroke(sid)
                  activeStrokeId = null
                }
                change.consume()
              }
              else -> Unit
            }
          }
        }
      }

    BoxWithConstraints(
      contentAlignment = Alignment.Center,
      modifier = Modifier.fillMaxWidth().weight(1f)
    ) {
      val aspect = q.boardAspectRatio.coerceIn(1.0f, 2.5f)
      val availW = maxWidth
      val availH = maxHeight
      val fitByHeightW = availH * aspect
      val fittedModifier =
        if (fitByHeightW <= availW) {
          Modifier.size(width = fitByHeightW, height = availH)
        } else {
          Modifier.size(width = availW, height = availW / aspect)
        }

      SharedCancellationBoardView(
        question = q,
        strokes = displayState.strokes,
        markedTileIndices = emptySet(),
        evaluation = null,
        showEvaluationMasks = false,
        isDisplayMode = true,
        onTileClick = null,
        boardModifier =
          fittedModifier
            .then(stylusModifier)
            .testTag("display_cancellation_board")
      )
    }

    // 3. Slim Paused / Graded Footer Banner (shown only after timer pauses)
    if (displayState.isPaused) {
      Surface(
        color = if (displayState.isGraded) LabEmeraldContainer else LabAmberContainer,
        shape = RoundedCornerShape(10.dp),
        modifier =
          Modifier
            .fillMaxWidth()
            .border(
              1.dp,
              if (displayState.isGraded) LabEmerald else LabAmber,
              RoundedCornerShape(10.dp)
            )
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f)
          ) {
            Icon(
              imageVector = if (displayState.isGraded) Icons.Default.CheckCircle else Icons.Default.Lock,
              contentDescription = null,
              tint = if (displayState.isGraded) LabEmerald else LabAmber,
              modifier = Modifier.size(18.dp)
            )
            Text(
              text =
                when {
                  displayState.isGraded ->
                    "45秒已暂停 · 主控端已确认判分：正确 ${displayState.finalCorrectCount ?: 0} 个，错误 ${displayState.finalWrongCount ?: 0} 个，得分 ${displayState.finalScore ?: 0} 分"
                  displayState.acknowledgedByController ->
                    "45秒计时结束 · 已自动暂停并同步至主控端核对判分"
                  isConnected ->
                    "45秒计时结束 · 已暂停，正在回传最终作答结果…"
                  else ->
                    "45秒已暂停 · 连接断开，请重连后补传作答结果"
                },
              style = MaterialTheme.typography.labelMedium,
              color = if (displayState.isGraded) LabEmerald else LabAmber,
              fontWeight = FontWeight.Bold
            )
          }
          if (!displayState.acknowledgedByController && isConnected) {
            OutlinedButton(
              onClick = onRetrySubmitFinish,
              contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
              modifier = Modifier.minimumInteractiveComponentSize().testTag("display_cancellation_retry_finish")
            ) {
              Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(4.dp))
              Text("重传结果")
            }
          }
        }
      }
    }
  }
}
