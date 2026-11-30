package com.example.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.p2p.model.ControllerDrawingTelemetry
import com.example.p2p.model.DemoDrawingBank
import com.example.p2p.model.DisplayDrawingState
import com.example.p2p.model.DrawingPoint
import com.example.p2p.model.DrawingQuestion
import com.example.p2p.model.DrawingStroke
import com.example.p2p.model.DrawingSyncStatus
import com.example.p2p.model.SavedDrawingRecord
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
import java.io.File
import java.util.Locale

private val PaperBackground = Color(0xFFF8FAFC)
private val InkColors = listOf("#0F172A" to "黑", "#2563EB" to "蓝", "#DC2626" to "红")

@Composable
fun DrawingPaperCanvas(
  strokes: List<DrawingStroke>,
  modifier: Modifier = Modifier,
  hoverNormalized: DrawingPoint? = null
) {
  Canvas(
    modifier =
      modifier
        .aspectRatio(1.5f)
        .clip(RoundedCornerShape(14.dp))
        .background(PaperBackground)
        .border(1.5.dp, Color(0xFFCBD5E1), RoundedCornerShape(14.dp))
  ) {
    strokes.forEach { stroke ->
      if (stroke.points.isEmpty()) return@forEach
      val strokeColor =
        runCatching { Color(android.graphics.Color.parseColor(stroke.colorHex)) }
          .getOrDefault(Color(0xFF0F172A))
      val baseWidth = (stroke.strokeWidthNorm * size.width).coerceIn(2.5f, 22f)
      if (stroke.points.size == 1) {
        val pt = stroke.points.first()
        drawCircle(
          color = strokeColor,
          radius = baseWidth * 0.55f,
          center = Offset(pt.x * size.width, pt.y * size.height)
        )
      } else {
        val avgP = stroke.points.map { it.p }.average().toFloat().coerceIn(0.2f, 1.2f)
        val widthPx = (baseWidth * (0.7f + 0.5f * avgP)).coerceIn(2f, 26f)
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
          style = Stroke(width = widthPx, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
      }
    }

    hoverNormalized?.let { hover ->
      val center = Offset(hover.x * size.width, hover.y * size.height)
      drawCircle(
        color = LabCyan.copy(alpha = 0.7f),
        radius = 10f,
        center = center,
        style = Stroke(width = 2.5f)
      )
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SharedDrawingControlPanel(
  isReady: Boolean,
  drawingTelemetry: ControllerDrawingTelemetry,
  onSendDrawing: (DrawingQuestion) -> Unit,
  onClearSavedDrawings: () -> Unit,
  modifier: Modifier = Modifier
) {
  var selectedPresetIdx by rememberSaveable { mutableStateOf(0) }
  var stylusOnly by rememberSaveable { mutableStateOf(true) }
  var customPrompt by rememberSaveable { mutableStateOf("") }
  var useCustom by rememberSaveable { mutableStateOf(false) }
  var showCustomDialog by rememberSaveable { mutableStateOf(false) }
  var previewSavedRecord by remember { mutableStateOf<SavedDrawingRecord?>(null) }

  val baseQuestion =
    if (useCustom && customPrompt.isNotBlank()) {
      DrawingQuestion(
        questionId = "D-CUSTOM",
        title = "自定义画图题 (15秒)",
        prompt = customPrompt,
        durationSeconds = 15,
        stylusOnly = stylusOnly
      )
    } else {
      DemoDrawingBank.presets.getOrElse(selectedPresetIdx) { DemoDrawingBank.presets.first() }
        .copy(stylusOnly = stylusOnly)
    }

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
            text = "15秒主动笔画图作答",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface
          )
          Text(
            text = if (isReady) "通道就绪 · 实时同步" else "未建立业务连接（已锁定）",
            style = MaterialTheme.typography.labelSmall,
            color = if (isReady) LabEmerald else LabAmber
          )
        }

        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          DemoDrawingBank.presets.forEachIndexed { idx, preset ->
            val selected = !useCustom && selectedPresetIdx == idx
            FilterChip(
              selected = selected,
              onClick = {
                useCustom = false
                selectedPresetIdx = idx
              },
              label = { Text(preset.title) },
              colors =
                FilterChipDefaults.filterChipColors(
                  selectedContainerColor = LabCyan.copy(alpha = 0.2f),
                  selectedLabelColor = LabCyan
                ),
              modifier = Modifier.minimumInteractiveComponentSize().testTag("preset_drawing_${preset.questionId.lowercase()}")
            )
          }
          OutlinedButton(
            onClick = { showCustomDialog = true },
            modifier = Modifier.minimumInteractiveComponentSize().testTag("custom_drawing_button")
          ) {
            Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text(if (useCustom) "编辑自定义" else "自定义画图题")
          }
        }

        Row(
          modifier =
            Modifier
              .fillMaxWidth()
              .clip(RoundedCornerShape(12.dp))
              .background(LabSurfaceElevated)
              .padding(horizontal = 12.dp, vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(text = "仅限主动笔作画 (Stylus-Only)", style = MaterialTheme.typography.labelLarge)
            Text(
              text = "开启后自动屏蔽手掌/手指误触；关闭可兼容手指调试",
              style = MaterialTheme.typography.labelSmall,
              color = LabTextSecondary
            )
          }
          Switch(checked = stylusOnly, onCheckedChange = { stylusOnly = it })
        }

        Text(
          text = baseQuestion.prompt,
          style = MaterialTheme.typography.bodyMedium,
          color = LabTextSecondary
        )

        Button(
          onClick = { onSendDrawing(baseQuestion) },
          enabled = isReady,
          modifier =
            Modifier.fillMaxWidth().minimumInteractiveComponentSize().testTag("push_drawing_button")
        ) {
          Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(8.dp))
          Text("下发画图题目 (15秒主动笔)", style = MaterialTheme.typography.titleMedium)
        }
      }
    }

    // Live Synced Canvas on Controller
    ControllerLiveDrawingCard(drawingTelemetry = drawingTelemetry)

    // Saved Final Drawings List
    SavedDrawingsHistoryCard(
      records = drawingTelemetry.savedDrawings,
      onInspect = { previewSavedRecord = it },
      onClear = onClearSavedDrawings
    )
  }

  if (showCustomDialog) {
    var input by rememberSaveable { mutableStateOf(customPrompt.ifBlank { "请在15秒内用主动笔画出五角星。" }) }
    AlertDialog(
      onDismissRequest = { showCustomDialog = false },
      containerColor = LabSurface,
      title = { Text("自定义 15 秒画图题") },
      text = {
        OutlinedTextField(
          value = input,
          onValueChange = { input = it },
          label = { Text("作画指导语") },
          modifier = Modifier.fillMaxWidth()
        )
      },
      confirmButton = {
        Button(
          onClick = {
            customPrompt = input.trim().ifBlank { "请在15秒内用主动笔自由绘制图形。" }
            useCustom = true
            showCustomDialog = false
          },
          modifier = Modifier.minimumInteractiveComponentSize()
        ) { Text("确定") }
      },
      dismissButton = {
        TextButton(onClick = { showCustomDialog = false }, modifier = Modifier.minimumInteractiveComponentSize()) {
          Text("取消")
        }
      }
    )
  }

  previewSavedRecord?.let { rec ->
    AlertDialog(
      onDismissRequest = { previewSavedRecord = null },
      containerColor = LabSurface,
      title = { Text("#${rec.seq} ${rec.title}") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          DrawingPaperCanvas(strokes = rec.strokes, modifier = Modifier.fillMaxWidth())
          Text(
            text = "笔画 ${rec.strokeCount} · 采样点 ${rec.pointCount} (主动笔 ${rec.stylusPointCount}) · 用时 ${(rec.durationMs / 1000.0).let { String.format(Locale.US, "%.1fs", it) }}",
            style = MaterialTheme.typography.labelSmall,
            color = LabCyan
          )
          rec.savedFilePath?.let { path ->
            Text(
              text = "已保存文件: ${File(path).name}",
              style = MaterialTheme.typography.labelSmall,
              color = LabEmerald
            )
          }
        }
      },
      confirmButton = {
        TextButton(onClick = { previewSavedRecord = null }, modifier = Modifier.minimumInteractiveComponentSize()) {
          Text("关闭")
        }
      }
    )
  }
}

@Composable
private fun ControllerLiveDrawingCard(drawingTelemetry: ControllerDrawingTelemetry) {
  val statusColor =
    when (drawingTelemetry.status) {
      DrawingSyncStatus.COMPLETED_SAVED -> LabEmerald
      DrawingSyncStatus.DRAWING -> LabCyan
      DrawingSyncStatus.PENDING, DrawingSyncStatus.RETRYING -> LabAmber
      DrawingSyncStatus.FAILED -> LabCoral
      DrawingSyncStatus.NONE -> LabTextSecondary
    }
  val totalPts = drawingTelemetry.liveStrokes.sumOf { it.points.size }
  val stylusPts = drawingTelemetry.liveStrokes.filter { it.pointerType == "stylus" }.sumOf { it.points.size }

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
          text = "主控端实时画板同步",
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface
        )
        Text(
          text =
            if (drawingTelemetry.status == DrawingSyncStatus.DRAWING) {
              "剩余 ${String.format(Locale.US, "%.1fs", drawingTelemetry.remainingMs / 1000.0)}"
            } else {
              drawingTelemetry.status.labelZh
            },
          style = MaterialTheme.typography.labelLarge,
          color = statusColor
        )
      }

      DrawingPaperCanvas(
        strokes = drawingTelemetry.liveStrokes,
        modifier = Modifier.fillMaxWidth().testTag("controller_live_drawing_canvas")
      )

      Text(
        text =
          "状态: ${drawingTelemetry.status.labelZh} · 笔画 ${drawingTelemetry.liveStrokes.size} · 点数 $totalPts (主动笔 $stylusPts)" +
            (drawingTelemetry.displayRttMs?.let { " · 呈现 ${it}ms" } ?: ""),
        style = MaterialTheme.typography.labelSmall,
        color = LabTextSecondary
      )
    }
  }
}

@Composable
private fun SavedDrawingsHistoryCard(
  records: List<SavedDrawingRecord>,
  onInspect: (SavedDrawingRecord) -> Unit,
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
      Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Default.Brush, contentDescription = null, tint = LabEmerald, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(
          text = "已保存最终画作 (${records.size})",
          style = MaterialTheme.typography.titleMedium,
          modifier = Modifier.weight(1f)
        )
        if (records.isNotEmpty()) {
          IconButton(
            onClick = onClear,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("clear_saved_drawings_button")
          ) {
            Icon(Icons.Default.DeleteSweep, contentDescription = "清空已保存画作", tint = LabTextSecondary)
          }
        }
      }

      if (records.isEmpty()) {
        Text(
          text = "15 秒画图倒计时结束后，最终图画将自动保存于此并导出 PNG 到应用目录。",
          style = MaterialTheme.typography.labelSmall,
          color = LabTextMuted
        )
      } else {
        Column(
          modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp).verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          records.forEach { rec ->
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(10.dp),
              modifier =
                Modifier
                  .fillMaxWidth()
                  .clip(RoundedCornerShape(12.dp))
                  .background(LabSurfaceElevated)
                  .clickable { onInspect(rec) }
                  .padding(10.dp)
            ) {
              DrawingPaperCanvas(strokes = rec.strokes, modifier = Modifier.width(84.dp))
              Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                  text = "#${rec.seq} ${rec.title}",
                  style = MaterialTheme.typography.titleSmall,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis
                )
                Text(
                  text = "笔画 ${rec.strokeCount} · 点 ${rec.pointCount} (笔 ${rec.stylusPointCount}) · ${formatTimeMs(rec.savedAtMs)}",
                  style = MaterialTheme.typography.labelSmall,
                  color = LabTextSecondary,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis
                )
                Text(
                  text = rec.savedFilePath?.let { "PNG: ${File(it).name} (点击放大)" } ?: "内存已保存 (点击放大)",
                  style = MaterialTheme.typography.labelSmall,
                  color = LabEmerald,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis
                )
              }
            }
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun SharedDisplayDrawingViewport(
  displayState: DisplayDrawingState,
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
  var selectedColorHex by rememberSaveable(cmd.messageId) { mutableStateOf(InkColors.first().first) }
  var hoverPoint by remember(cmd.messageId) { mutableStateOf<DrawingPoint?>(null) }

  val currentIsFinished by rememberUpdatedState(displayState.isFinished)
  val currentStylusOnly by rememberUpdatedState(displayState.stylusOnly)
  val currentColor by rememberUpdatedState(selectedColorHex)

  val remSec = displayState.remainingMs / 1000.0
  val timerColor =
    when {
      displayState.isFinished -> LabEmerald
      displayState.remainingMs <= 3_000L -> LabCoral
      displayState.remainingMs <= 6_000L -> LabAmber
      else -> LabCyan
    }

  Column(
    modifier = modifier.fillMaxSize().padding(12.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp)
  ) {
    // Top Header: Prompt + 15s Countdown + Stylus Controls
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
      verticalAlignment = Alignment.CenterVertically
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = "画图作答 #${cmd.seq} · ${cmd.question.title}",
          style = MaterialTheme.typography.titleMedium,
          color = LabCyan,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
        Text(
          text = cmd.question.prompt,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis
        )
      }

      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier =
          Modifier
            .clip(RoundedCornerShape(50))
            .background(if (displayState.isFinished) LabEmeraldContainer else LabSurfaceElevated)
            .border(1.5.dp, timerColor, RoundedCornerShape(50))
            .padding(horizontal = 14.dp, vertical = 8.dp)
            .testTag("display_drawing_timer")
      ) {
        Icon(
          imageVector = if (displayState.isFinished) Icons.Default.Lock else Icons.Default.Timer,
          contentDescription = null,
          tint = timerColor,
          modifier = Modifier.size(18.dp)
        )
        Text(
          text =
            if (displayState.isFinished) "时间到 · 已锁定"
            else "剩余 ${String.format(Locale.US, "%.1f s", remSec)}",
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
          color = timerColor
        )
      }
    }

    // Toolbar: Stylus mode chip, ink colors, undo & clear
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically
    ) {
      FilterChip(
        selected = displayState.stylusOnly,
        onClick = { onToggleStylusOnly(!displayState.stylusOnly) },
        enabled = !displayState.isFinished,
        label = {
          Text(
            if (displayState.stylusOnly) {
              "仅主动笔(防误触)" + if (displayState.rejectedTouchCount > 0) " 已拦截${displayState.rejectedTouchCount}" else ""
            } else {
              "笔+触控兼容"
            }
          )
        },
        colors =
          FilterChipDefaults.filterChipColors(
            selectedContainerColor = LabCyan.copy(alpha = 0.2f),
            selectedLabelColor = LabCyan
          ),
        modifier = Modifier.minimumInteractiveComponentSize().testTag("toggle_stylus_only_chip")
      )

      Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        InkColors.forEach { (hex, _) ->
          val color = Color(android.graphics.Color.parseColor(hex))
          val selected = selectedColorHex == hex
          Box(
            modifier =
              Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(color)
                .border(if (selected) 3.dp else 1.dp, if (selected) LabCyan else LabOutline, CircleShape)
                .clickable(enabled = !displayState.isFinished) { selectedColorHex = hex }
          )
        }
      }

      Spacer(Modifier.weight(1f))

      OutlinedButton(
        onClick = onUndo,
        enabled = !displayState.isFinished && displayState.strokes.isNotEmpty(),
        modifier = Modifier.minimumInteractiveComponentSize().testTag("drawing_undo_button")
      ) {
        Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(4.dp))
        Text("撤销")
      }
      OutlinedButton(
        onClick = onClear,
        enabled = !displayState.isFinished && displayState.strokes.isNotEmpty(),
        modifier = Modifier.minimumInteractiveComponentSize().testTag("drawing_clear_button")
      ) {
        Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(4.dp))
        Text("清空")
      }
    }

    // Center 3:2 Interactive Drawing Canvas
    Box(
      contentAlignment = Alignment.Center,
      modifier = Modifier.fillMaxWidth().weight(1f)
    ) {
      DrawingPaperCanvas(
        strokes = displayState.strokes,
        hoverNormalized = if (displayState.isFinished) null else hoverPoint,
        modifier =
          Modifier
            .fillMaxSize()
            .testTag("display_drawing_canvas")
            .pointerInput(cmd.messageId) {
              var activePointerId: Long? = null
              var activeStrokeId: Long? = null
              awaitPointerEventScope {
                while (true) {
                  val event = awaitPointerEvent()
                  if (currentIsFinished) {
                    hoverPoint = null
                    activePointerId = null
                    activeStrokeId = null
                    continue
                  }

                  val w = size.width.toFloat().coerceAtLeast(1f)
                  val h = size.height.toFloat().coerceAtLeast(1f)
                  fun toNorm(pos: Offset, pressure: Float) =
                    DrawingPoint(
                      x = (pos.x / w).coerceIn(0f, 1f),
                      y = (pos.y / h).coerceIn(0f, 1f),
                      p = pressure.coerceIn(0.1f, 1.0f)
                    )

                  if (event.type == PointerEventType.Exit) {
                    hoverPoint = null
                  }

                  if (activePointerId == null) {
                    val hovered = event.changes.firstOrNull { !it.pressed && it.type == PointerType.Stylus }
                    hoverPoint = hovered?.let { toNorm(it.position, it.pressure) }

                    val down = event.changes.firstOrNull { it.pressed }
                    if (down != null) {
                      val isStylus = down.type == PointerType.Stylus
                      val allowed = isStylus || (!currentStylusOnly && (down.type == PointerType.Touch || down.type == PointerType.Mouse))
                      if (!allowed) {
                        if (down.type == PointerType.Touch && !down.previousPressed) {
                          onRejectedTouch()
                        }
                        continue
                      }
                      hoverPoint = null
                      activePointerId = down.id.value
                      val ptrLabel = if (isStylus) "stylus" else "touch"
                      val pt = toNorm(down.position, down.pressure)
                      activeStrokeId = onStartStroke(pt, currentColor, 0.0055f, ptrLabel)
                      down.consume()
                    }
                  } else {
                    val change = event.changes.firstOrNull { it.id.value == activePointerId }
                    if (change == null || !change.pressed) {
                      activeStrokeId?.let { onEndStroke(it) }
                      activePointerId = null
                      activeStrokeId = null
                    } else {
                      val pts =
                        buildList {
                          change.historical.forEach { hc ->
                            add(toNorm(hc.position, change.pressure))
                          }
                          add(toNorm(change.position, change.pressure))
                        }
                      activeStrokeId?.let { onAppendPoints(it, pts) }
                      change.consume()
                    }
                  }
                }
              }
            }
      )
    }

    // Bottom Sync Status Strip
    if (displayState.isFinished) {
      val acked = displayState.acknowledgedByController
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier =
          Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (acked) LabEmeraldContainer else LabAmberContainer)
            .border(1.dp, if (acked) LabEmerald else LabAmber, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp)
      ) {
        Icon(
          imageVector = Icons.Default.CheckCircle,
          contentDescription = null,
          tint = if (acked) LabEmerald else LabAmber,
          modifier = Modifier.size(20.dp)
        )
        Text(
          text =
            if (acked) "15秒作答结束 · 最终画作已保存至主控端 ✓"
            else "15秒作答结束 · 正在确认主控端保存最终画作…",
          style = MaterialTheme.typography.bodyMedium,
          color = if (acked) LabEmerald else LabAmber,
          modifier = Modifier.weight(1f)
        )
        if (!acked) {
          OutlinedButton(
            onClick = onRetrySubmitFinish,
            enabled = isConnected,
            modifier = Modifier.minimumInteractiveComponentSize()
          ) {
            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("重发确认")
          }
        }
      }
    }
  }
}
