package com.example.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.LocationOn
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.p2p.model.ConnectionPhase
import com.example.p2p.model.ImageId
import com.example.p2p.model.LogCategory
import com.example.p2p.model.LogEntry
import com.example.p2p.model.SupportInfo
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
        if (expanded && logs.isNotEmpty()) {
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
