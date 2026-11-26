package com.example.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Monitor
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SettingsEthernet
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.p2p.model.DeviceRole
import com.example.p2p.model.SupportInfo
import com.example.p2p.model.TransportMode
import com.example.p2p.wired.WiredConnectionState
import com.example.ui.theme.LabAmber
import com.example.ui.theme.LabAmberContainer
import com.example.ui.theme.LabBackground
import com.example.ui.theme.LabCyan
import com.example.ui.theme.LabEmerald
import com.example.ui.theme.LabEmeraldContainer
import com.example.ui.theme.LabOutline
import com.example.ui.theme.LabSurface
import com.example.ui.theme.LabSurfaceElevated
import com.example.ui.theme.LabTextSecondary

@Composable
fun HomeScreen(
  selectedMode: TransportMode,
  onSelectMode: (TransportMode) -> Unit,
  deviceName: String,
  onDeviceNameChange: (String) -> Unit,
  supportInfo: SupportInfo,
  wiredState: WiredConnectionState,
  onSelectRole: (DeviceRole) -> Unit,
  onRequestPermissions: () -> Unit,
  onOpenWifiSettings: () -> Unit,
  onOpenLocationSettings: () -> Unit,
  onRefreshSupport: () -> Unit,
  onRefreshEthernetLink: () -> Unit,
  onRefreshUsbProbe: () -> Unit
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
        verticalArrangement = Arrangement.spacedBy(18.dp)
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
              text = "双 Pad 本地通信测试 · Wi-Fi Direct / 有线 Ethernet / USB AOA PoC",
              style = MaterialTheme.typography.bodyLarge,
              color = LabTextSecondary
            )
          }
        }

        // Mode Selector (Mutually Exclusive)
        TransportModeSelectorCard(
          selectedMode = selectedMode,
          onSelectMode = onSelectMode
        )

        // Device Alias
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
                text = "将随服务发现与 HELLO 握手发送给对端平板",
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

        // Mode-Specific Readiness Card
        when (selectedMode) {
          TransportMode.WIFI_DIRECT -> {
            SystemReadinessCard(
              supportInfo = supportInfo,
              onRequestPermissions = onRequestPermissions,
              onOpenWifiSettings = onOpenWifiSettings,
              onOpenLocationSettings = onOpenLocationSettings,
              onRefresh = onRefreshSupport
            )
          }
          TransportMode.ETHERNET -> {
            EthernetReadinessCard(
              wiredState = wiredState,
              onRefresh = onRefreshEthernetLink
            )
          }
          TransportMode.USB_AOA -> {
            UsbDirectReadinessCard(
              wiredState = wiredState,
              onRefresh = onRefreshUsbProbe
            )
          }
        }

        // Role Selection Cards
        Text(
          text = "选择本机在本次测试中的角色（${selectedMode.labelZh}）",
          style = MaterialTheme.typography.titleLarge,
          color = MaterialTheme.colorScheme.onBackground
        )

        val (controllerDesc, displayDesc) =
          when (selectedMode) {
            TransportMode.WIFI_DIRECT ->
              "搜索附近展示端设备，建立 Wi-Fi Direct 本地通道，触发图片 A / B / C 切换并查看 RTT 确认耗时。" to
                "广播 _dualpad._tcp 本地服务等待连接，收到指令后自动全屏等比渲染测试图片并回传显示确认。"
            TransportMode.ETHERNET ->
              "通过 USB-C/OTG 转 RJ45 有线网卡直连展示端 IP（支持可选 NSD 发现），严禁回退 Wi-Fi，统计 p50/p95/max RTT。" to
                "在系统以太网 IPv4 端口 8988 启动 TCP 监听并广播 _dualpadwired._tcp，收到指令后等比展示并回传 ACK。"
            TransportMode.USB_AOA ->
              "单根 USB-C 数据线直连实验：执行 USB 角色探测与 AOA 1.0 握手，通道就绪后控制展示端 A / B / C。" to
                "单根 USB-C 数据线直连实验：支持作为 USB Host 或 Accessory 建链，业务角色仍由 HELLO 独立确定。"
          }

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
                description = controllerDesc,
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
                description = displayDesc,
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
                description = controllerDesc,
                accentColor = LabCyan,
                icon = Icons.Default.TouchApp,
                buttonLabel = "进入主控端",
                testTag = "enter_controller_button",
                onClick = { onSelectRole(DeviceRole.CONTROLLER) }
              )
              RoleSelectionCard(
                title = "展示端",
                subtitle = "Display",
                description = displayDesc,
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
private fun TransportModeSelectorCard(
  selectedMode: TransportMode,
  onSelectMode: (TransportMode) -> Unit
) {
  Surface(
    color = LabSurface,
    shape = RoundedCornerShape(16.dp),
    modifier = Modifier.fillMaxWidth().border(1.dp, LabOutline, RoundedCornerShape(16.dp))
  ) {
    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Text(
        text = "通信传输模式（各模式互斥，切换将清理上一通道）",
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface
      )
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        ModeOptionChip(
          title = "Wi-Fi Direct",
          subtitle = "已验证无线直连",
          icon = Icons.Default.Wifi,
          selected = selectedMode == TransportMode.WIFI_DIRECT,
          testTag = "mode_wifi_direct_button",
          onClick = { onSelectMode(TransportMode.WIFI_DIRECT) },
          modifier = Modifier.weight(1f)
        )
        ModeOptionChip(
          title = "有线 Ethernet",
          subtitle = "USB 网卡 + TCP (基线)",
          icon = Icons.Default.SettingsEthernet,
          selected = selectedMode == TransportMode.ETHERNET,
          testTag = "mode_ethernet_button",
          onClick = { onSelectMode(TransportMode.ETHERNET) },
          modifier = Modifier.weight(1f)
        )
        ModeOptionChip(
          title = "USB 数据线直连",
          subtitle = "AOA 1.0 (实验)",
          icon = Icons.Default.Usb,
          selected = selectedMode == TransportMode.USB_AOA,
          testTag = "mode_usb_aoa_button",
          onClick = { onSelectMode(TransportMode.USB_AOA) },
          modifier = Modifier.weight(1f)
        )
      }
    }
  }
}

@Composable
private fun ModeOptionChip(
  title: String,
  subtitle: String,
  icon: ImageVector,
  selected: Boolean,
  testTag: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier
) {
  val borderColor = if (selected) LabCyan else LabOutline
  val bgColor = if (selected) LabCyan.copy(alpha = 0.14f) else LabSurfaceElevated
  Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(10.dp),
    modifier =
      modifier
        .clip(RoundedCornerShape(12.dp))
        .background(bgColor)
        .border(if (selected) 2.dp else 1.dp, borderColor, RoundedCornerShape(12.dp))
        .clickable(onClick = onClick)
        .minimumInteractiveComponentSize()
        .padding(horizontal = 12.dp, vertical = 10.dp)
        .testTag(testTag)
  ) {
    Icon(
      imageVector = icon,
      contentDescription = null,
      tint = if (selected) LabCyan else LabTextSecondary,
      modifier = Modifier.size(22.dp)
    )
    Column {
      Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        color = if (selected) LabCyan else MaterialTheme.colorScheme.onSurface
      )
      Text(
        text = subtitle,
        style = MaterialTheme.typography.labelSmall,
        color = LabTextSecondary
      )
    }
  }
}

@Composable
private fun EthernetReadinessCard(
  wiredState: WiredConnectionState,
  onRefresh: () -> Unit
) {
  val snap = wiredState.ethernetLink
  Surface(
    color = LabSurface,
    shape = RoundedCornerShape(16.dp),
    modifier = Modifier.fillMaxWidth().border(1.dp, LabOutline, RoundedCornerShape(16.dp))
  ) {
    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Column {
          Text(
            text = "路线一：USB Ethernet 有线网卡就绪检查",
            style = MaterialTheme.typography.titleMedium
          )
          Text(
            text =
              if (snap.hasUsableIpv4) {
                "已检测到接口 ${snap.interfaceName} · IPv4 ${snap.primaryIpv4}"
              } else {
                "当前未检测到可用 Ethernet IPv4（建议系统配置静态 IP：192.168.77.10/24 与 .11/24）"
              },
            style = MaterialTheme.typography.bodyMedium,
            color = if (snap.hasUsableIpv4) LabEmerald else LabAmber
          )
        }
        IconButton(
          onClick = onRefresh,
          modifier = Modifier.minimumInteractiveComponentSize().testTag("home_refresh_eth_button")
        ) {
          Icon(Icons.Default.Refresh, contentDescription = "刷新有线网卡状态", tint = LabCyan)
        }
      }
      Text(
        text = "说明：仅使用 ConnectivityManager(TRANSPORT_ETHERNET) 绑定有线接口，即使关闭 Wi-Fi/移动数据也能工作，绝不回退无线网络。",
        style = MaterialTheme.typography.labelSmall,
        color = LabTextSecondary
      )
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UsbDirectReadinessCard(
  wiredState: WiredConnectionState,
  onRefresh: () -> Unit
) {
  val probe = wiredState.usbProbeReport
  Surface(
    color = LabSurface,
    shape = RoundedCornerShape(16.dp),
    modifier = Modifier.fillMaxWidth().border(1.dp, LabOutline, RoundedCornerShape(16.dp))
  ) {
    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Column {
          Text(
            text = "路线二：USB 数据线直连（AOA 1.0）硬件探测",
            style = MaterialTheme.typography.titleMedium
          )
          Text(
            text = "仅 Feature 声明不能保证双平板 AOA 成功，需进入角色后实测设备枚举与控制传输",
            style = MaterialTheme.typography.labelSmall,
            color = LabTextSecondary
          )
        }
        IconButton(
          onClick = onRefresh,
          modifier = Modifier.minimumInteractiveComponentSize().testTag("home_refresh_usb_button")
        ) {
          Icon(Icons.Default.Refresh, contentDescription = "刷新 USB 探测", tint = LabCyan)
        }
      }
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        HomeProbeBadge(
          label = if (probe.hasUsbHostFeature) "FEATURE_USB_HOST ✓" else "不支持 USB_HOST",
          ok = probe.hasUsbHostFeature
        )
        HomeProbeBadge(
          label = if (probe.hasUsbAccessoryFeature) "FEATURE_USB_ACCESSORY ✓" else "不支持 USB_ACCESSORY",
          ok = probe.hasUsbAccessoryFeature
        )
        HomeProbeBadge(
          label = "已枚举设备 ${probe.devices.size} · Accessory ${probe.accessories.size}",
          ok = probe.devices.isNotEmpty() || probe.accessories.isNotEmpty()
        )
      }
    }
  }
}

@Composable
private fun HomeProbeBadge(label: String, ok: Boolean) {
  val color = if (ok) LabEmerald else LabAmber
  val bg = if (ok) LabEmeraldContainer else LabAmberContainer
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
      imageVector = if (ok) Icons.Default.CheckCircle else Icons.Default.Warning,
      contentDescription = null,
      tint = color,
      modifier = Modifier.size(16.dp)
    )
    Spacer(Modifier.width(6.dp))
    Text(text = label, style = MaterialTheme.typography.bodyMedium, color = color)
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
