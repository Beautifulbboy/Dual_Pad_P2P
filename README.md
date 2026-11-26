# Dual Pad P2P Demo（双 Pad 本地通信测试 PoC）

## 1. 项目目标与三条独立通信路线

本项目用于验证两台 Android 平板在 **无互联网、无普通无线路由器、无手机热点、无 Google Play 服务** 环境下进行一对一低延迟控制与显示同步（主控端点击图片 A / B / C，展示端全屏等比显示本地内置图片并回传确认 ACK）。

系统内提供 **三种互斥传输模式**（切换前主动清理上一通道监听、Socket、USB 连接与重连任务，**有线模式下严禁回退 Wi-Fi/蓝牙/蜂窝网络**）：

| 模式 | 传输路线 | 发现 / 建链方式 | 定位 |
|---|---|---|---|
| **Wi-Fi Direct** | `WifiP2pManager` + TCP (`8988`) | DNS-SD (`_dualpad._tcp`) + P2P 备用扫描 | 已真机验证通过的无线基线 |
| **有线 Ethernet** | USB-C/OTG 转 RJ45 网卡 + TCP (`8988`) | `ConnectivityManager(TRANSPORT_ETHERNET)` + 手动 IP（基线）+ 可选 NSD (`_dualpadwired._tcp`) | **优先验收的可靠有线基线** |
| **USB 数据线直连（实验）** | 单根支持数据传输的 USB-C 线 | 可行性探测 + AOSP AOA 1.0 (`51/52/53` + Bulk/Accessory FD) | 单线直连专项兼容性验证 |

> **工具链与交付边界说明**：本工作区为原生 Android Gradle 工程（`app/build.gradle.kts`），可在本环境直接编译并产出可安装 APK（`app/build/outputs/apk/debug/app-debug.apk`）。同时在根目录额外导出了兼容传统 uni-app（Vue 3 + TS）的 `services/transport/Transport.ts` 与 UTS 原生插件骨架 `uni_modules/km-wired-transport/`（由于云端容器未安装 HBuilderX / DCloud UTS 编译器，`.uts` 插件层需随宿主 uni-app 工程在 HBuilderX 中执行自定义基座打包）。

---

## 2. 目录结构与模块边界

```text
dual-pad-demo/
├── app/src/main/java/com/example/
│   ├── MainActivity.kt                      # 权限、USB_ACCESSORY_ATTACHED Intent 与多模式路由
│   ├── p2p/
│   │   ├── DemoSession.kt                   # 原 Wi-Fi Direct 会话（保持完整未破坏）
│   │   ├── model/P2pModels.kt               # TransportMode, DeviceRole, ControllerTelemetry(p50/p95/max)
│   │   ├── protocol/DemoProtocol.kt         # v1 LF-JSON 编解码（支持 ACK ackFor/messageId 兼容）、HELLO/seq 守卫
│   │   ├── transport/
│   │   │   ├── DualPadTransport.kt          # 统一 Transport 契约（TransportOptions/ConnectionTarget/Event）
│   │   │   └── LineFrameReader.kt           # 字节流 \n 分帧（半包/粘包/跨包中文 UTF-8/16 KiB 限制）
│   │   └── wired/
│   │       ├── WiredModels.kt               # 10 个统一状态、EthernetLinkSnapshot、UsbProbeReport、AoaStage
│   │       ├── WiredSession.kt              # 有线会话状态机（2s ACK 重试、1s/2s/4s/8s 退避重连、状态同步）
│   │       ├── ethernet/
│   │       │   ├── EthernetNetworkMonitor.kt # TRANSPORT_ETHERNET 监听（不要求 INTERNET/VALIDATED）
│   │       │   ├── EthernetNsdHelper.kt     # API 33+ 绑定网卡的 _dualpadwired._tcp NSD 注册与发现
│   │       │   └── EthernetTcpTransport.kt  # Socket 绑定 Ethernet Network/IPv4 + 路由防回退校验
│   │       └── aoa/
│   │           ├── AoaConstants.kt          # AOA 1.0 VID/PID、Identity、Android 12+/14+ PendingIntent
│   │           ├── UsbDirectProbe.kt        # USB Host/Accessory Feature 与设备/端点/权限探测
│   │           ├── AoaHostTransport.kt      # Host 控制传输 51/52/53、真实重枚举、Bulk IN/OUT 字节流
│   │           └── AoaAccessoryTransport.kt # openAccessory + ParcelFileDescriptor 字节流读写
│   └── ui/
│       ├── HomeScreen.kt                    # 互斥模式切换 + 对应链路/硬件就绪检查 + 角色入口
│       ├── MainViewModel.kt                 # 协调 DemoSession 与 WiredSession 生命周期
│       ├── ControllerScreen.kt / DisplayScreen.kt           # 原 Wi-Fi Direct 页面
│       ├── WiredControllerScreen.kt / WiredDisplayScreen.kt # 有线 Ethernet & USB AOA 主控/展示页
│       └── SharedComponents.kt              # 公共图片面板、p50/p95/max 统计卡、一键复制日志面板
├── services/transport/Transport.ts          # 供传统 uni-app Vue 3 业务层调用的统一接口定义
└── uni_modules/km-wired-transport/          # 独立 UTS 插件（package.json, interface.uts, app-android/*）
```

---

## 3. 构建与安装步骤

- **构建配置**：`compileSdk 36`、`targetSdk 36`、`minSdk 24`、`Java 11`、`applicationId = com.aistudio.dualpadp2p.kqzvrm`
- **构建命令**：
  ```bash
  gradle :app:assembleDebug
  ```
  （Windows 本地工程可使用 `gradlew.bat assembleDebug`）
- **输出 APK**：`app/build/outputs/apk/debug/app-debug.apk`
- **ADB 安装到两台平板**：
  ```bash
  adb -s <平板A序列号> install -r app/build/outputs/apk/debug/app-debug.apk
  adb -s <平板B序列号> install -r app/build/outputs/apk/debug/app-debug.apk
  ```
- **纯 JVM 单元测试**：
  ```bash
  gradle :app:testDebugUnitTest --tests com.example.DemoProtocolTest --tests com.example.LineFrameReaderTest --tests com.example.ExampleUnitTest --tests com.example.WiredProtocolAndTelemetryTest
  ```

---

## 4. 两种有线接法与实操指南

### 4.1 路线一：USB Ethernet + TCP（优先基线）

#### 硬件接法
- **方式 A（直连）**：`平板 A` — USB-C/OTG 转 RJ45 网卡 — `网线` — USB-C/OTG 转 RJ45 网卡 — `平板 B`。
- **方式 B（离线交换机）**：若直连未自动协商网口，可将两张 USB-C 网卡通过两根网线接入同一台 **未接外网（WAN 空置）的通电离线交换机**（注：仅用纯二层交换机不提供 DHCP 时仍需配置静态 IP；仅在系统无法配静态 IP 时才可用离线路由器 DHCP 备用）。

#### 平板系统 IP 设置建议（关闭 Wi-Fi、蓝牙、移动数据后执行）
- 在系统「设置 -> 网络和互联网 -> 以太网 -> IP 设置」选择 **静态 IP**：
  - **平板 A**：IPv4 `192.168.77.10`，子网前缀 `/24`（掩码 `255.255.255.0`），网关/DNS 留空（若 OEM 系统必填，可填同网段占位 `192.168.77.1`，无外网不影响本地 TCP）。
  - **平板 B**：IPv4 `192.168.77.11`，子网前缀 `/24`（掩码 `255.255.255.0`）。

#### App 操作流程
1. 两台平板均关闭 Wi-Fi、蓝牙、移动数据；首页选择 **「有线 Ethernet」**，确认就绪卡已识别接口与 IPv4。
2. **平板 B** 点击 **「进入展示端」**，页面自动绑定本机 Ethernet IPv4 端口 `8988` 监听，并注册 `_dualpadwired._tcp`。
3. **平板 A** 点击 **「进入主控端」**：
   - **基线步骤**：直接输入展示端卡片显示的 IPv4（如 `192.168.77.11`）和端口 `8988`，点击 **「连接」**。
   - **可选自动发现**：点击 **「NSD 扫描」** 发现 `_dualpadwired._tcp` 对端后点击连接（发现的地址会经过当前 Ethernet 网段校验）。
4. 状态转为 **「已连接 (connected)」** 后点击 A/B/C 验证同步、RTT 统计及拔插网线重连同步。

---

### 4.2 路线二：单根 USB 数据线直连（Android Open Accessory 1.0）

#### 硬件与系统准备
- 使用一根明确 **支持数据传输** 的 USB-C to USB-C 数据线（非仅充电线），或合规 USB-C OTG 转接组合。
- **重要硬件边界**：Android 官方 AOA 设计面向「外部 USB Host 硬件 <-> Android Accessory」。两台普通 Android 平板互连时，物理 USB 供电/Host 角色与系统 USB 控制策略因机型而异，**不保证所有双平板组合均可成功进入 AOA**。

#### 操作流程
1. 关闭双端 Wi-Fi、蓝牙、移动数据；首页选择 **「USB 数据线直连」**，查看 `FEATURE_USB_HOST` / `FEATURE_USB_ACCESSORY` 探测结果。
2. 分别进入 **「主控端」** 与 **「展示端」**（业务主控/展示身份独立于 USB Host/Accessory 物理角色）。
3. 点击 **「重新探测 USB」**：
   - 若一端枚举到对端 Android 设备：点击 **「作为 Host 连接」** -> 确认系统 USB 权限弹窗 -> 发送 AOA `51 (GET_PROTOCOL)`、`52 (SEND_STRING: KingMayDemo / DualPadWired / Dual Pad local test / 1.0)`、`53 (START)` -> 等待真实重枚举 (`0x18D1:0x2D00..0x2D05`) 并建立 Bulk IN/OUT 通道。
   - 若另一端收到 `USB_ACCESSORY_ATTACHED` 或列表中出现匹配的 `UsbAccessory`：点击 **「打开 Accessory」**（或由 Intent 自动触发）并授权后通过 `ParcelFileDescriptor` 建流。
4. 若某阶段停滞或失败，可直接观察页面「AOA 阶段」状态文字与「调试日志」，点击右上角 **复制日志** 留存硬件兼容性诊断证据；**本 App 不会伪造连接或切换 Wi-Fi 冒充成功**。

---

## 5. 接入「韦五主试助手」uni-app 项目指南

1. **拷贝原生模块与接口**：
   - 将 `uni_modules/km-wired-transport/` 复制到 `韦五主试助手/uni_modules/km-wired-transport/`。
   - 将 `app/src/main/java/com/example/p2p/` 下的协议与有线包打包为 `.aar`（或直接放入插件 `utssdk/app-android/src/` 中），保留原 `km-wifi-direct/` 不变。
   - 业务层统一引入 `services/transport/Transport.ts` 中定义的 `Transport`、`TransportMode`、`UnifiedTransportState` 与 `TransportEvent`。
2. **接口映射关系**：
   - `Transport.checkSupport()` <-> `km-wired-transport`: `checkWiredSupport()`
   - `Transport.start(options)` <-> `startWiredTransport(options)`
   - `Transport.connect(target)` <-> `connectWiredTarget(target)`
   - `Transport.sendMessage(line)` <-> `sendWiredMessage(line)`
   - `Transport.disconnect()` <-> `disconnectWiredTransport()`
   - `Transport.getState()` <-> `getWiredState()`
   - `Transport.onEvent(cb)` <-> `onWiredEvent(cb)`
   - `Transport.dispose()` <-> `disposeWiredTransport()`
3. **打包注意事项**：新增 USB Feature/Accessory Filter 与 `CHANGE_NETWORK_STATE` 后，必须重新构建 uni-app 自定义基座或正式 Android 包，不可仅用热更新。

---

## 6. 故障排查

- **Ethernet 识别不到接口或提示无 IPv4**：确认 USB 网卡受 Android 内核驱动支持（常见 RTL8152/RTL8153/AX88179 芯片免驱），并在系统以太网设置中配置静态 IPv4；不要勾选系统 Wi-Fi。
- **`NON_ETHERNET_ROUTE` 错误**：客户端实际路由落在了非有线本地 IP 上，App 主动阻断该连接以防走 Wi-Fi 造成假通过，请检查双端是否处于同一静态子网（如 `192.168.77.x/24`）并关闭 Wi-Fi。
- **USB 设备列表为空**：部分平板默认处于纯充电模式，或需对调 USB-C 线两端方向、在系统 USB 偏好设置切换为“本机控制连接的设备 / 传输文件”。
- **AOA `GET_PROTOCOL (51)` 返回错误或超时**：说明当前线材仅供电、系统未开放对应 USB 接口或对端不支持进入 Accessory 模式，请记录具体报错阶段并在 `TEST_REPORT.md` 标记兼容性受限。
