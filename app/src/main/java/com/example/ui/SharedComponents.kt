package com.example.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.ClipData
import android.content.ClipboardManager
import android.view.WindowManager
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.p2p.model.AckStatus
import com.example.p2p.model.ConnectionPhase
import com.example.p2p.model.ControllerDisplayLockState
import com.example.p2p.model.ControllerTelemetry
import com.example.p2p.model.ImageId
import com.example.p2p.model.LockSyncStatus
import com.example.p2p.model.LogCategory
import com.example.p2p.model.LogEntry
import com.example.p2p.model.SupportInfo
import com.example.p2p.model.SystemLockMode
import com.example.p2p.wired.UnifiedTransportState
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
import com.example.ui.theme.StimulusBlue
import com.example.ui.theme.StimulusGreen
import com.example.ui.theme.StimulusRed
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun imageDrawableRes(imageId: ImageId): Int =
  when (imageId) {
    ImageId.A -> R.drawable.img_test_a
    ImageId.B -> R.drawable.img_test_b
    ImageId.C -> R.drawable.img_test_c
  }

fun formatTimeMs(ms: Long): String {
  val fmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
  return fmt.format(Date(ms))
}

@Composable
fun KeepScreenOnEffect() {
  val context = LocalContext.current
  DisposableEffect(context) {
    val activity = context.findActivity()
    activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    onDispose {
      activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
  }
}

private tailrec fun Context.findActivity(): Activity? =
  when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
  }

@Composable
fun ConnectionStatusPill(
  phase: ConnectionPhase,
  modifier: Modifier = Modifier
) {
  val (dotColor, bgColor, textColor) =
    when (phase) {
      ConnectionPhase.READY -> Triple(LabEmerald, LabEmeraldContainer, LabEmerald)
      ConnectionPhase.CONNECTING,
      ConnectionPhase.GROUP_FORMED,
      ConnectionPhase.SOCKET_CONNECTING,
      ConnectionPhase.HANDSHAKING,
      ConnectionPhase.DISCOVERING,
      ConnectionPhase.WAITING -> Triple(LabAmber, LabAmberContainer, LabAmber)
      ConnectionPhase.DISCONNECTED,
      ConnectionPhase.ERROR -> Triple(LabCoral, LabCoralContainer, LabCoral)
      ConnectionPhase.IDLE -> Triple(LabTextMuted, LabSurfaceElevated, LabTextSecondary)
    }

  Row(
    verticalAlignment = Alignment.CenterVertically,
    modifier =
      modifier
        .clip(RoundedCornerShape(50))
        .background(bgColor)
        .border(1.dp, dotColor.copy(alpha = 0.45f), RoundedCornerShape(50))
        .padding(horizontal = 12.dp, vertical = 6.dp)
  ) {
    Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(dotColor))
    Spacer(Modifier.width(8.dp))
    Text(
      text = phase.labelZh,
      style = MaterialTheme.typography.labelLarge,
      color = textColor,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis
    )
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SystemReadinessCard(
  supportInfo: SupportInfo,
  onRequestPermissions: () -> Unit,
  onOpenWifiSettings: () -> Unit,
  onOpenLocationSettings: () -> Unit,
  onRefresh: () -> Unit,
  modifier: Modifier = Modifier
) {
  Surface(
    color = LabSurface,
    shape = RoundedCornerShape(16.dp),
    modifier = modifier.fillMaxWidth().border(1.dp, LabOutline, RoundedCornerShape(16.dp))
  ) {
    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Column {
          Text(
            text = "设备与系统通道就绪检查",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
          )
          Text(
            text =
              "Android ${supportInfo.sdkInt} · targetSdk ${supportInfo.targetSdk} · 无需路由器或互联网",
            style = MaterialTheme.typography.labelSmall,
            color = LabTextSecondary
          )
        }
        IconButton(
          onClick = onRefresh,
          modifier = Modifier.minimumInteractiveComponentSize().testTag("refresh_support_button")
        ) {
          Icon(
            imageVector = Icons.Default.Refresh,
            contentDescription = "刷新系统状态",
            tint = LabCyan
          )
        }
      }

      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        ReadinessChip(
          icon = Icons.Default.Wifi,
          label = if (supportInfo.wifiDirectSupported) "硬件支持 Wi-Fi Direct" else "不支持 Wi-Fi Direct",
          ok = supportInfo.wifiDirectSupported
        )
        ReadinessChip(
          icon = Icons.Default.Wifi,
          label = if (supportInfo.wifiEnabled) "Wi-Fi 已开启" else "Wi-Fi 未开启",
          ok = supportInfo.wifiEnabled
        )
        ReadinessChip(
          icon = Icons.Default.Security,
          label =
            if (supportInfo.hasRequiredPermissions) {
              "P2P 权限已授予"
            } else {
              "缺少 ${supportInfo.missingPermissions.joinToString { it.substringAfterLast('.') }}"
            },
          ok = supportInfo.hasRequiredPermissions
        )
        if (supportInfo.locationRequired) {
          ReadinessChip(
            icon = Icons.Default.LocationOn,
            label = if (supportInfo.locationEnabled) "系统定位已开启" else "系统定位未开启",
            ok = supportInfo.locationEnabled
          )
        } else {
          ReadinessChip(
            icon = Icons.Default.LocationOn,
            label =
              if (supportInfo.locationEnabled) {
                "系统定位已开启"
              } else {
                "系统定位关闭(部分平板 P2P 需开启)"
              },
            ok = supportInfo.locationEnabled,
            warnOnly = true
          )
        }
      }

      if (!supportInfo.wifiDirectSupported) {
        WarningBanner(
          text = "当前设备硬件未声明 FEATURE_WIFI_DIRECT，无法运行真实的无线直连组网。请在支持 Wi-Fi Direct 的安卓平板上运行。",
          isError = true
        )
      } else if (!supportInfo.isReadyForP2p || (!supportInfo.locationRequired && !supportInfo.locationEnabled)) {
        Row(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically
        ) {
          if (!supportInfo.hasRequiredPermissions) {
            Button(
              onClick = onRequestPermissions,
              modifier = Modifier.minimumInteractiveComponentSize().testTag("grant_permissions_button")
            ) {
              Text("授予 P2P 权限")
            }
          }
          if (!supportInfo.wifiEnabled) {
            OutlinedButton(
              onClick = onOpenWifiSettings,
              modifier = Modifier.minimumInteractiveComponentSize().testTag("open_wifi_settings_button")
            ) {
              Text("打开 Wi-Fi 设置")
            }
          }
          if (!supportInfo.locationEnabled) {
            OutlinedButton(
              onClick = onOpenLocationSettings,
              modifier = Modifier.minimumInteractiveComponentSize().testTag("open_location_settings_button")
            ) {
              Text("打开定位设置")
            }
          }
        }
      }
    }
  }
}

@Composable
private fun ReadinessChip(
  icon: ImageVector,
  label: String,
  ok: Boolean,
  warnOnly: Boolean = false
) {
  val color =
    when {
      ok -> LabEmerald
      warnOnly -> LabAmber
      else -> LabCoral
    }
  val bg =
    when {
      ok -> LabEmeraldContainer
      warnOnly -> LabAmberContainer
      else -> LabCoralContainer
    }
  Row(
    verticalAlignment = Alignment.CenterVertically,
    modifier =
      Modifier
        .clip(RoundedCornerShape(10.dp))
        .background(bg)
        .border(1.dp, color.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
        .padding(horizontal = 10.dp, vertical = 6.dp)
  ) {
    Icon(
      imageVector =
        when {
          ok -> Icons.Default.CheckCircle
          warnOnly -> Icons.Default.Warning
          else -> Icons.Default.Error
        },
      contentDescription = null,
      tint = color,
      modifier = Modifier.size(16.dp)
    )
    Spacer(Modifier.width(6.dp))
    Text(text = label, style = MaterialTheme.typography.bodyMedium, color = color)
  }
}

@Composable
fun WarningBanner(text: String, isError: Boolean, modifier: Modifier = Modifier) {
  val color = if (isError) LabCoral else LabAmber
  val bg = if (isError) LabCoralContainer else LabAmberContainer
  Row(
    verticalAlignment = Alignment.CenterVertically,
    modifier =
      modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(12.dp))
        .background(bg)
        .border(1.dp, color.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
        .padding(12.dp)
  ) {
    Icon(
      imageVector = Icons.Default.Warning,
      contentDescription = null,
      tint = color,
      modifier = Modifier.size(20.dp)
    )
    Spacer(Modifier.width(10.dp))
    Text(text = text, style = MaterialTheme.typography.bodyMedium, color = color)
  }
}

@Composable
fun DebugLogPanel(
  logs: List<LogEntry>,
  expanded: Boolean,
  onToggleExpand: () -> Unit,
  onClearLogs: () -> Unit,
  modifier: Modifier = Modifier
) {
  Surface(
    color = LabSurface,
    shape = RoundedCornerShape(14.dp),
    modifier = modifier.fillMaxWidth().border(1.dp, LabOutline, RoundedCornerShape(14.dp))
  ) {
    Column {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
          Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggleExpand)
            .minimumInteractiveComponentSize()
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .testTag("toggle_debug_log_button")
      ) {
        Icon(
          imageVector = Icons.Default.Terminal,
          contentDescription = null,
          tint = LabCyan,
          modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(
          text = "调试日志 (${logs.size})",
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface,
          modifier = Modifier.weight(1f)
        )
        val context = LocalContext.current
        if (expanded && logs.isNotEmpty()) {
          IconButton(
            onClick = {
              val text =
                logs.joinToString("\n") {
                  "${formatTimeMs(it.timestampMs)} [${it.category.tag}] ${it.message}"
                }
              val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
              cb?.setPrimaryClip(ClipData.newPlainText("DualPadLogs", text))
              Toast.makeText(context, "已复制 ${logs.size} 条日志", Toast.LENGTH_SHORT).show()
            },
            modifier = Modifier.minimumInteractiveComponentSize().testTag("copy_logs_button")
          ) {
            Icon(
              imageVector = Icons.Default.ContentCopy,
              contentDescription = "复制日志",
              tint = LabCyan
            )
          }
          IconButton(
            onClick = onClearLogs,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("clear_logs_button")
          ) {
            Icon(
              imageVector = Icons.Default.DeleteSweep,
              contentDescription = "清空日志",
              tint = LabTextSecondary
            )
          }
        }
        Icon(
          imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
          contentDescription = if (expanded) "收起日志" else "展开日志",
          tint = LabTextSecondary
        )
      }

      AnimatedVisibility(visible = expanded) {
        val recent = logs.asReversed()
        if (recent.isEmpty()) {
          Text(
            text = "暂无日志事件",
            style = MaterialTheme.typography.labelSmall,
            color = LabTextMuted,
            modifier = Modifier.padding(14.dp)
          )
        } else {
          LazyColumn(
            modifier =
              Modifier
                .fillMaxWidth()
                .heightIn(min = 120.dp, max = 240.dp)
                .background(Color(0xFF070D17))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
          ) {
            items(recent, key = { it.id }) { entry ->
              val catColor =
                when (entry.category) {
                  LogCategory.ERR -> LabCoral
                  LogCategory.PROTO -> LabEmerald
                  LogCategory.SOCK -> LabCyan
                  LogCategory.P2P -> LabAmber
                  LogCategory.DISC -> Color(0xFF38BDF8)
                  LogCategory.SESSION -> Color(0xFFA78BFA)
                }
              Row(modifier = Modifier.fillMaxWidth()) {
                Text(
                  text = "${formatTimeMs(entry.timestampMs)} [${entry.category.tag}] ",
                  style = MaterialTheme.typography.labelSmall,
                  color = catColor,
                  fontWeight = FontWeight.SemiBold
                )
                Text(
                  text = entry.message,
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.9f)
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
fun UnifiedStatusPill(
  state: UnifiedTransportState,
  modifier: Modifier = Modifier
) {
  val (dotColor, bgColor, textColor) =
    when (state) {
      UnifiedTransportState.CONNECTED -> Triple(LabEmerald, LabEmeraldContainer, LabEmerald)
      UnifiedTransportState.DETECTING,
      UnifiedTransportState.PERMISSION_REQUIRED,
      UnifiedTransportState.CONNECTING,
      UnifiedTransportState.HANDSHAKING,
      UnifiedTransportState.RECONNECTING -> Triple(LabAmber, LabAmberContainer, LabAmber)
      UnifiedTransportState.DISCONNECTED,
      UnifiedTransportState.UNSUPPORTED,
      UnifiedTransportState.ERROR -> Triple(LabCoral, LabCoralContainer, LabCoral)
      UnifiedTransportState.IDLE -> Triple(LabTextMuted, LabSurfaceElevated, LabTextSecondary)
    }

  Row(
    verticalAlignment = Alignment.CenterVertically,
    modifier =
      modifier
        .clip(RoundedCornerShape(50))
        .background(bgColor)
        .border(1.dp, dotColor.copy(alpha = 0.45f), RoundedCornerShape(50))
        .padding(horizontal = 12.dp, vertical = 6.dp)
  ) {
    Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(dotColor))
    Spacer(Modifier.width(8.dp))
    Text(
      text = "${state.labelZh} (${state.wireValue})",
      style = MaterialTheme.typography.labelLarge,
      color = textColor,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis
    )
  }
}

@Composable
fun SharedStimulusControlPanel(
  isReady: Boolean,
  telemetry: ControllerTelemetry,
  onSendImage: (ImageId) -> Unit,
  modifier: Modifier = Modifier
) {
  Surface(
    color = LabSurface,
    shape = RoundedCornerShape(16.dp),
    modifier = modifier.fillMaxWidth().border(1.dp, LabOutline, RoundedCornerShape(16.dp))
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
          text = if (isReady) "通道就绪 · 可实时切换" else "未完成 HELLO 握手（按钮已锁定）",
          style = MaterialTheme.typography.labelSmall,
          color = if (isReady) LabEmerald else LabAmber
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
      ) {
        SharedStimulusButton(
          imageId = ImageId.A,
          label = "显示图片 A",
          accentColor = StimulusRed,
          enabled = isReady,
          selected = telemetry.targetImageId == ImageId.A,
          onClick = { onSendImage(ImageId.A) },
          modifier = Modifier.weight(1f)
        )
        SharedStimulusButton(
          imageId = ImageId.B,
          label = "显示图片 B",
          accentColor = StimulusGreen,
          enabled = isReady,
          selected = telemetry.targetImageId == ImageId.B,
          onClick = { onSendImage(ImageId.B) },
          modifier = Modifier.weight(1f)
        )
        SharedStimulusButton(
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
private fun SharedStimulusButton(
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
        .testTag("wired_show_image_${imageId.code.lowercase()}_button")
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
            .height(68.dp)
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
fun SharedTelemetrySummaryCard(
  sessionId: String?,
  telemetry: ControllerTelemetry,
  modifier: Modifier = Modifier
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
    modifier = modifier.fillMaxWidth().border(1.dp, LabOutline, RoundedCornerShape(16.dp))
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
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        SharedMetricCell(
          label = "当前目标",
          value = telemetry.targetImageId?.let { "图片 ${it.code}" } ?: "-",
          modifier = Modifier.weight(1f)
        )
        SharedMetricCell(
          label = "序号 (seq)",
          value = if (telemetry.lastSentSeq > 0) "#${telemetry.lastSentSeq}" else "-",
          modifier = Modifier.weight(1f)
        )
        SharedMetricCell(
          label = "ACK 状态",
          value =
            telemetry.ackStatus.labelZh +
              (telemetry.lastAckedImageId?.let { " (${it.code}#${telemetry.lastAckedSeq})" } ?: ""),
          valueColor = ackColor,
          modifier = Modifier.weight(1.4f)
        )
      }
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        SharedMetricCell(
          label = "最近 RTT",
          value = telemetry.lastRttMs?.let { "$it ms" } ?: "-",
          valueColor = LabCyan,
          modifier = Modifier.weight(1f)
        )
        SharedMetricCell(
          label = "p50 / p95 / max",
          value =
            if (telemetry.rttSamplesMs.isNotEmpty()) {
              "${telemetry.medianRttMs}/${telemetry.p95RttMs}/${telemetry.maxRttMs} ms"
            } else {
              "-"
            },
          modifier = Modifier.weight(1.5f)
        )
        SharedMetricCell(
          label = "发送 / 确认",
          value = "${telemetry.totalCommandsSent} / ${telemetry.totalAcksReceived}",
          modifier = Modifier.weight(1f)
        )
      }
      Text(
        text = "会话 ID: ${sessionId?.take(12) ?: "-"} · 本地单调时钟统计",
        style = MaterialTheme.typography.labelSmall,
        color = LabTextMuted
      )
    }
  }
}

@Composable
private fun SharedMetricCell(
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

@Composable
fun DisconnectButton(
  onClick: () -> Unit,
  label: String = "断开",
  modifier: Modifier = Modifier
) {
  OutlinedButton(
    onClick = onClick,
    colors = ButtonDefaults.outlinedButtonColors(contentColor = LabCoral),
    modifier = modifier.minimumInteractiveComponentSize().testTag("disconnect_button")
  ) {
    Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(16.dp))
    Spacer(Modifier.width(4.dp))
    Text(label)
  }
}

@Composable
fun ControllerInteractionTabs(
  selectedTab: Int,
  onSelectTab: (Int) -> Unit,
  modifier: Modifier = Modifier
) {
  Surface(
    color = LabSurface,
    shape = RoundedCornerShape(14.dp),
    modifier = modifier.fillMaxWidth().border(1.dp, LabOutline, RoundedCornerShape(14.dp))
  ) {
    val tabs =
      listOf(
        "题目作答" to "tab_question_mode",
        "画图 15s" to "tab_drawing_mode",
        "找图 45s" to "tab_cancellation_mode",
        "语音播报" to "tab_voice_mode",
        "图片 A/B/C" to "tab_image_mode"
      )
    BoxWithConstraints(modifier = Modifier.fillMaxWidth().padding(6.dp)) {
      val useEqualWeight = maxWidth >= 480.dp
      val rowMod =
        if (useEqualWeight) {
          Modifier.fillMaxWidth()
        } else {
          Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
        }
      Row(
        modifier = rowMod,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
      ) {
        tabs.forEachIndexed { idx, (label, tag) ->
          val selected = selectedTab == idx
          val btnMod =
            if (useEqualWeight) Modifier.weight(1f) else Modifier.widthIn(min = 92.dp)
          Button(
            onClick = { onSelectTab(idx) },
            shape = RoundedCornerShape(10.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 8.dp),
            colors =
              ButtonDefaults.buttonColors(
                containerColor = if (selected) LabCyan.copy(alpha = 0.22f) else LabSurfaceElevated,
                contentColor = if (selected) LabCyan else LabTextSecondary
              ),
            modifier =
              btnMod
                .minimumInteractiveComponentSize()
                .border(
                  1.dp,
                  if (selected) LabCyan.copy(alpha = 0.6f) else Color.Transparent,
                  RoundedCornerShape(10.dp)
                )
                .testTag(tag)
          ) {
            Text(
              text = label,
              style = MaterialTheme.typography.labelLarge,
              fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis
            )
          }
        }
      }
    }
  }
}

@Composable
fun DisplayLockControlButton(
  lockState: ControllerDisplayLockState,
  isConnected: Boolean,
  onToggleLock: () -> Unit,
  modifier: Modifier = Modifier
) {
  val isLockedOrLocking = lockState.desiredLocked
  val isBusy =
    lockState.status == LockSyncStatus.LOCKING || lockState.status == LockSyncStatus.UNLOCKING
  val label =
    when {
      lockState.status == LockSyncStatus.LOCKING -> "锁定中…"
      lockState.status == LockSyncStatus.UNLOCKING -> "解锁中…"
      isLockedOrLocking -> "解除锁定"
      else -> "锁定展示端"
    }
  val containerColor =
    if (isLockedOrLocking) LabCoral else LabAmber
  Button(
    onClick = onToggleLock,
    enabled = isConnected && !isBusy,
    shape = RoundedCornerShape(10.dp),
    colors =
      ButtonDefaults.buttonColors(
        containerColor = containerColor,
        contentColor = Color(0xFF0A101B),
        disabledContainerColor = LabSurfaceElevated,
        disabledContentColor = LabTextMuted
      ),
    modifier = modifier.minimumInteractiveComponentSize().testTag("toggle_display_lock_button")
  ) {
    Icon(
      imageVector = if (isLockedOrLocking) Icons.Default.LockOpen else Icons.Default.Lock,
      contentDescription = label,
      modifier = Modifier.size(16.dp)
    )
    Spacer(Modifier.width(6.dp))
    Text(
      text = label,
      style = MaterialTheme.typography.labelLarge,
      fontWeight = FontWeight.Bold,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis
    )
  }
}

@Composable
fun ControllerDisplayLockBanner(
  lockState: ControllerDisplayLockState,
  modifier: Modifier = Modifier
) {
  val (accent, bg, text) =
    when (lockState.status) {
      LockSyncStatus.UNLOCKED -> return
      LockSyncStatus.LOCKING ->
        Triple(LabAmber, LabAmberContainer, "正在通知展示端开启锁定模式…")
      LockSyncStatus.UNLOCKING ->
        Triple(LabCyan, LabSurfaceElevated, "正在解除展示端锁定，恢复正常操作…")
      LockSyncStatus.LOCKED_SYSTEM ->
        Triple(
          LabEmerald,
          LabEmeraldContainer,
          "展示端已处于系统级锁定（${lockState.systemLockMode.labelZh}）：已屏蔽返回键、状态栏/导航栏及退出操作，仅可在本软件内作答。点击右上角「解除锁定」可远程解锁。"
        )
      LockSyncStatus.LOCKED_APP_ONLY ->
        Triple(
          LabAmber,
          LabAmberContainer,
          "展示端已开启软件内锁定（${lockState.systemLockMode.labelZh}）：已屏蔽退出/返回/日志/设置按钮，系统“固定屏幕”弹窗待确认或设备未开启屏幕固定。点击右上角「解除锁定」可恢复。"
        )
      LockSyncStatus.FAILED ->
        Triple(
          LabCoral,
          LabCoralContainer,
          "锁定状态同步失败：请检查双端连接后重试「${if (lockState.desiredLocked) "锁定展示端" else "解除锁定"}」。"
        )
    }

  Row(
    verticalAlignment = Alignment.CenterVertically,
    modifier =
      modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(12.dp))
        .background(bg)
        .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
        .padding(horizontal = 12.dp, vertical = 10.dp)
        .testTag("controller_display_lock_banner")
  ) {
    Icon(
      imageVector = Icons.Default.Lock,
      contentDescription = null,
      tint = accent,
      modifier = Modifier.size(18.dp)
    )
    Spacer(Modifier.width(10.dp))
    Text(
      text = text,
      style = MaterialTheme.typography.bodyMedium,
      color = accent
    )
  }
}

@Composable
fun DisplayLockedStatusPill(
  systemLockMode: SystemLockMode,
  modifier: Modifier = Modifier
) {
  val label =
    when (systemLockMode) {
      SystemLockMode.LOCKED,
      SystemLockMode.PINNED -> "已锁定 · 禁止退出软件"
      SystemLockMode.APP_ONLY,
      SystemLockMode.NONE -> "已锁定 · 仅限操作本软件"
    }
  Row(
    verticalAlignment = Alignment.CenterVertically,
    modifier =
      modifier
        .clip(RoundedCornerShape(50))
        .background(LabAmberContainer)
        .border(1.dp, LabAmber.copy(alpha = 0.6f), RoundedCornerShape(50))
        .padding(horizontal = 12.dp, vertical = 6.dp)
        .testTag("display_locked_status_pill")
  ) {
    Icon(
      imageVector = Icons.Default.Lock,
      contentDescription = label,
      tint = LabAmber,
      modifier = Modifier.size(15.dp)
    )
    Spacer(Modifier.width(6.dp))
    Text(
      text = label,
      style = MaterialTheme.typography.labelLarge,
      fontWeight = FontWeight.Bold,
      color = LabAmber,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis
    )
  }
}

