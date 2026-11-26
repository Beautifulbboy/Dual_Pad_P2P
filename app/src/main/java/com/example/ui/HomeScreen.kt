package com.example.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.CastConnected
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Monitor
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.p2p.model.DeviceRole
import com.example.p2p.model.SupportInfo
import com.example.ui.theme.LabBackground
import com.example.ui.theme.LabCyan
import com.example.ui.theme.LabEmerald
import com.example.ui.theme.LabOutline
import com.example.ui.theme.LabSurface
import com.example.ui.theme.LabSurfaceElevated
import com.example.ui.theme.LabTextSecondary

@Composable
fun HomeScreen(
  deviceName: String,
  onDeviceNameChange: (String) -> Unit,
  supportInfo: SupportInfo,
  onSelectRole: (DeviceRole) -> Unit,
  onRequestPermissions: () -> Unit,
  onOpenWifiSettings: () -> Unit,
  onOpenLocationSettings: () -> Unit,
  onRefreshSupport: () -> Unit
) {
  Scaffold(
    containerColor = LabBackground,
    contentWindowInsets = WindowInsets.safeDrawing
  ) { innerPadding ->
    Box(
      modifier =
        Modifier
          .fillMaxSize()
          .background(
            Brush.radialGradient(
              colors = listOf(Color(0xFF15294A), LabBackground),
              radius = 1200f
            )
          )
          .padding(innerPadding)
    ) {
      Column(
        modifier =
          Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 20.dp)
            .widthIn(max = 1080.dp)
            .align(Alignment.TopCenter),
        verticalArrangement = Arrangement.spacedBy(20.dp)
      ) {
        // Header
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(14.dp),
          modifier = Modifier.fillMaxWidth()
        ) {
          Box(
            contentAlignment = Alignment.Center,
            modifier =
              Modifier
                .size(52.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(LabCyan.copy(alpha = 0.16f))
                .border(1.dp, LabCyan.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
          ) {
            Icon(
              imageVector = Icons.Default.CastConnected,
              contentDescription = null,
              tint = LabCyan,
              modifier = Modifier.size(28.dp)
            )
          }
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "Dual Pad P2P Demo",
              style = MaterialTheme.typography.displaySmall,
              color = MaterialTheme.colorScheme.onBackground
            )
            Text(
              text = "双 Pad 本地通信测试 · Wi-Fi Direct + 原生 TCP Socket PoC",
              style = MaterialTheme.typography.bodyLarge,
              color = LabTextSecondary
            )
          }
        }

        // Device Alias & System Readiness
        Surface(
          color = LabSurface,
          shape = RoundedCornerShape(16.dp),
          modifier = Modifier.fillMaxWidth().border(1.dp, LabOutline, RoundedCornerShape(16.dp))
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxWidth().padding(16.dp)
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "本机 App 显示名称",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
              )
              Text(
                text = "将随 DNS-SD 服务 TXT 记录与 HELLO 握手发送给对端平板",
                style = MaterialTheme.typography.bodyMedium,
                color = LabTextSecondary
              )
            }
            OutlinedTextField(
              value = deviceName,
              onValueChange = onDeviceNameChange,
              singleLine = true,
              leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
              placeholder = { Text("例如 Pad-A / Pad-B") },
              colors =
                OutlinedTextFieldDefaults.colors(
                  focusedBorderColor = LabCyan,
                  unfocusedBorderColor = LabOutline
                ),
              modifier = Modifier.widthIn(min = 220.dp, max = 320.dp).testTag("device_name_input")
            )
          }
        }

        SystemReadinessCard(
          supportInfo = supportInfo,
          onRequestPermissions = onRequestPermissions,
          onOpenWifiSettings = onOpenWifiSettings,
          onOpenLocationSettings = onOpenLocationSettings,
          onRefresh = onRefreshSupport
        )

        // Role Selection Cards (Landscape Side-by-Side)
        Text(
          text = "选择本机在本次测试中的角色",
          style = MaterialTheme.typography.titleLarge,
          color = MaterialTheme.colorScheme.onBackground
        )

        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
          val isWide = maxWidth >= 680.dp
          if (isWide) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(18.dp)
            ) {
              RoleSelectionCard(
                title = "主控端",
                subtitle = "Controller",
                description = "搜索附近展示端设备，建立 Wi-Fi Direct 本地通道，触发图片 A / B / C 切换并查看 RTT 确认耗时。",
                accentColor = LabCyan,
                icon = Icons.Default.TouchApp,
                buttonLabel = "进入主控端",
                testTag = "enter_controller_button",
                onClick = { onSelectRole(DeviceRole.CONTROLLER) },
                modifier = Modifier.weight(1f)
              )
              RoleSelectionCard(
                title = "展示端",
                subtitle = "Display",
                description = "广播 _dualpad._tcp 本地服务等待连接，收到指令后自动全屏等比渲染测试图片并回传显示确认。",
                accentColor = LabEmerald,
                icon = Icons.Default.Monitor,
                buttonLabel = "进入展示端",
                testTag = "enter_display_button",
                onClick = { onSelectRole(DeviceRole.DISPLAY) },
                modifier = Modifier.weight(1f)
              )
            }
          } else {
            Column(
              modifier = Modifier.fillMaxWidth(),
              verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
              RoleSelectionCard(
                title = "主控端",
                subtitle = "Controller",
                description = "搜索附近展示端设备，建立 Wi-Fi Direct 本地通道，触发图片 A / B / C 切换并查看 RTT 确认耗时。",
                accentColor = LabCyan,
                icon = Icons.Default.TouchApp,
                buttonLabel = "进入主控端",
                testTag = "enter_controller_button",
                onClick = { onSelectRole(DeviceRole.CONTROLLER) }
              )
              RoleSelectionCard(
                title = "展示端",
                subtitle = "Display",
                description = "广播 _dualpad._tcp 本地服务等待连接，收到指令后自动全屏等比渲染测试图片并回传显示确认。",
                accentColor = LabEmerald,
                icon = Icons.Default.Monitor,
                buttonLabel = "进入展示端",
                testTag = "enter_display_button",
                onClick = { onSelectRole(DeviceRole.DISPLAY) }
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun RoleSelectionCard(
  title: String,
  subtitle: String,
  description: String,
  accentColor: Color,
  icon: ImageVector,
  buttonLabel: String,
  testTag: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier
) {
  Surface(
    color = LabSurfaceElevated,
    shape = RoundedCornerShape(20.dp),
    modifier =
      modifier
        .fillMaxWidth()
        .border(1.dp, accentColor.copy(alpha = 0.4f), RoundedCornerShape(20.dp))
  ) {
    Column(
      modifier = Modifier.padding(22.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
      ) {
        Box(
          contentAlignment = Alignment.Center,
          modifier =
            Modifier
              .size(48.dp)
              .clip(RoundedCornerShape(12.dp))
              .background(accentColor.copy(alpha = 0.16f))
        ) {
          Icon(
            imageVector = icon,
            contentDescription = null,
            tint = accentColor,
            modifier = Modifier.size(26.dp)
          )
        }
        Column {
          Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onSurface
          )
          Text(
            text = subtitle,
            style = MaterialTheme.typography.labelMedium,
            color = accentColor
          )
        }
      }

      Text(
        text = description,
        style = MaterialTheme.typography.bodyLarge,
        color = LabTextSecondary
      )

      Spacer(Modifier.height(4.dp))

      Button(
        onClick = onClick,
        colors =
          ButtonDefaults.buttonColors(
            containerColor = accentColor,
            contentColor = Color(0xFF06131E)
          ),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().testTag(testTag)
      ) {
        Text(text = buttonLabel, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.width(8.dp))
        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null)
      }
    }
  }
}
