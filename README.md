# Dual Pad P2P Demo（双 Pad 本地通信测试 PoC）

## 1. 项目目标与技术选型

本项目用于验证两台 Android 平板在 **无互联网、无 Wi-Fi 路由器、无手机热点、无 Google Play 服务** 的环境下，能否仅依靠 **Wi-Fi Direct（Wi-Fi P2P）+ 原生 TCP Socket** 完成设备发现、组网连接和实时图片指令同步（主控端点击 A/B/C，展示端立即显示对应内置测试图并回传显示确认）。

### 技术选型理由
- **原生 Kotlin + Jetpack Compose**：当前工作区为纯 Android Gradle 工程（无 uni-app HBuilderX / 离线打包工具链）。按照 PoC 架构要求，先使用原生 Kotlin 完成真实硬件链路验证，并将所有通信逻辑严格封装在独立包 `com.example.p2p` 中，UI 层不直接调用 `WifiP2pManager` 或 `Socket`。
- **组网与发现**：使用 Android 系统原生 `WifiP2pManager`，优先通过 **DNS-SD 服务发现**（`_dualpad._tcp` + TXT 记录 `role/version/name/instanceId`）识别运行本 App 的展示端；同时内置 **普通 P2P 扫描（`discoverPeers()`）作为诊断备用**，连接后由应用层 `HELLO` 握手验证协议标识与互补角色。
- **数据通道**：使用原生 `ServerSocket` / `Socket`（端口 `8988`），UTF-8 单行 JSON 按 `\n` 分帧，支持半包、粘包及 16 KiB 单帧上限校验。Group Owner（GO）启动 TCP 服务端并尽量绑定至 P2P 接口地址，非 GO 端动态读取 `WifiP2pInfo.groupOwnerAddress` 发起连接（不硬编码 `192.168.49.1`），实现业务角色与网络角色解耦。
- **测试图片**：内置三张 `1280×800` PNG 测试图（`img_test_a.png` 红底白字 A、`img_test_b.png` 绿底白字 B、`img_test_c.png` 蓝底白字 C），均放置于 `res/drawable-nodpi/`。

---

## 2. 目录结构与模块边界

```text
app/src/main/java/com/example/
├── MainActivity.kt                  # 权限请求、生命周期刷新、角色路由
├── p2p/                             # 独立通信核心模块（零 UI/Activity 依赖）
│   ├── DualPadBridge.kt             # 对齐 uni-app UTS 接口的桥接契约
│   ├── DemoSession.kt               # 会话状态机、重连退避、3s ACK 超时重试、RTT 统计
│   ├── model/P2pModels.kt           # ConnectionState, SupportInfo, P2pEvent, Telemetry 等
│   ├── protocol/DemoProtocol.kt     # v1 JSON 编解码、HELLO 角色校验、seq 单调去重守卫
│   ├── transport/
│   │   ├── LineFrameReader.kt       # 字节流 \n 分帧器（处理半包/粘包/16 KiB 限制）
│   │   └── SocketTransport.kt       # TCP Server/Client、P2P 接口绑定、2s 心跳/6s 超时
│   └── wifi/
│       ├── P2pSystemChecker.kt      # 硬件特性、Wi-Fi、权限、定位开关检查
│       ├── P2pDiscoveryManager.kt   # DNS-SD 注册/发现 + 普通 P2P 备用扫描
│       └── P2pConnectionManager.kt  # WifiP2pManager + BroadcastReceiver + Group 管理
└── ui/                              # Compose 横屏平板优先界面
    ├── MainViewModel.kt
    ├── HomeScreen.kt
    ├── ControllerScreen.kt
    ├── DisplayScreen.kt
    ├── SharedComponents.kt
    └── theme/
```

---

## 3. 环境依赖与构建命令

### 开发环境要求
- **JDK**：Java 11 或更高版本（项目配置 `sourceCompatibility = JavaVersion.VERSION_11`）
- **Android SDK**：`compileSdk 36`、`targetSdk 36`、`minSdk 24`
- **Gradle / AGP**：AGP 9.1.1、Kotlin 2.4.21

### 构建 Debug APK

- **Windows CMD（单行）**：
  ```cmd
  gradlew.bat assembleDebug
  ```
- **Windows PowerShell（单行）**：
  ```powershell
  .\gradlew.bat assembleDebug
  ```
- **Linux / macOS（若已安装系统 gradle）**：
  ```bash
  gradle :app:assembleDebug
  ```
  > 注：本容器环境已预置 `gradle` 命令；如需在 Windows 本地使用 `gradlew.bat`，请在 Android Studio 中同步或生成 Gradle Wrapper 脚本。

### 输出 APK 路径
```text
app/build/outputs/apk/debug/app-debug.apk
```

### 运行单元测试与 Robolectric 测试
```bash
gradle :app:testDebugUnitTest
```

---

## 4. 两台平板安装与实操步骤

### 4.1 通过 ADB 安装到两台平板
1. 查看已连接设备序列号：
   ```bash
   adb devices
   ```
2. 分别向两台平板安装同一个 Debug APK：
   ```bash
   adb -s <平板A序列号> install -r app/build/outputs/apk/debug/app-debug.apk
   adb -s <平板B序列号> install -r app/build/outputs/apk/debug/app-debug.apk
   ```

### 4.2 离线验证前准备
- 两台平板均 **关闭移动数据**、**断开普通 Wi-Fi 路由器**、**关闭手机/平板热点**。
- 保持 **系统 Wi-Fi 无线开关开启**。
- 若设备为 Android 12（API 32）及以下，确保 **系统定位开关已开启**。

### 4.3 操作流程
1. **平板 B（展示端）**：
   - 启动 **Dual Pad P2P Demo**，可编辑本机名称（如 `Pad-B`）。
   - 确认顶部「设备与系统通道就绪检查」均为绿色；如提示缺少权限，点击「授予 P2P 权限」。
   - 点击 **「进入展示端」**。
   - 页面自动广播 `_dualpad._tcp` 服务并显示 **「等待主控端选择图片」**。
2. **平板 A（主控端）**：
   - 启动 **Dual Pad P2P Demo**，可编辑本机名称（如 `Pad-A`）。
   - 点击 **「进入主控端」**。
   - 点击 **「搜索设备」**（优先 DNS-SD；若目标机型 DNS-SD 无响应，可点击 **「P2P备用扫描」**）。
   - 在列表中找到 `Pad-B`，点击 **「连接」**。
   - 若系统弹出 Wi-Fi Direct 邀请确认框（通常在展示端），点击 **允许/接受**。
   - 双方状态栏转为 **「已连接 (READY)」** 后，主控端 A/B/C 按钮自动解锁。
3. **验证同步与重连**：
   - 依次或快速连续点击 **「显示图片 A」**、**「显示图片 B」**、**「显示图片 C」**，观察展示端全屏等比显示变化，以及主控端显示的 `seq`、`ACK 状态` 与 `RTT (ms)`。
   - 断开重连测试：关闭一端 Wi-Fi 再重新开启，点击重连或重新搜索连接，确认连接恢复后主控端自动将最近一次选中的图片同步至展示端。

---

## 5. 权限说明

| 权限 / 特性 | 用途 | 版本范围 |
|---|---|---|
| `android.hardware.wifi.direct` (`required="false"`) | 运行时检测硬件是否支持 Wi-Fi Direct，不支持时给出明确提示 | 全版本 |
| `ACCESS_WIFI_STATE` / `CHANGE_WIFI_STATE` / `ACCESS_NETWORK_STATE` | 查询与控制 Wi-Fi Direct 状态及组网发现 | 全版本 |
| `INTERNET` | 仅用于原生本地 TCP Socket 通信，不访问互联网 | 全版本 |
| `NEARBY_WIFI_DEVICES` (`neverForLocation`) | Wi-Fi Direct 设备发现与连接，不推导地理位置 | Android 13+ (API 33+) |
| `ACCESS_FINE_LOCATION` / `ACCESS_COARSE_LOCATION` | Android 12 及以下系统调用 `WifiP2pManager` 的强制要求 | Android 12 及以下 (`maxSdkVersion="32"`) |

---

## 6. `DualPadBridge` 契约与接入 uni-app 方法

通信核心通过 `com.example.p2p.DualPadBridge` 与 UI 完全解耦，可直接作为后续 **uni-app Android UTS 插件** 或 **Android 原生语言插件** 的底层桥接层。

### 核心数据结构定义（与第 8 节 TypeScript 接口语义一致）
- **`SupportInfo`**：`wifiDirectSupported`、`wifiEnabled`、`p2pEnabled`、`hasRequiredPermissions`、`missingPermissions`、`locationRequired`、`locationEnabled`、`sdkInt`、`targetSdk`。
- **`ConnectionState`**：`phase`（`IDLE / DISCOVERING / WAITING / CONNECTING / GROUP_FORMED / SOCKET_CONNECTING / HANDSHAKING / READY / DISCONNECTED / ERROR`）、`role`、`localDeviceName`、`peerName`、`peerAddress`、`sessionId`、`groupInfo`、`socketConnected`、`lastError`。
- **`P2pEvent`**：
  - `PeersUpdated(peers)`：发现列表变更
  - `ConnectionStateChanged(state)`：连接状态机流转
  - `MessageReceived(rawJson)`：收到原始 JSON 行消息
  - `ImageCommandApplied(command)`：展示端收到有效指令
  - `ErrorOccurred(code, message)`：传输或协议错误
  - `LogAppended(entry)`：结构化调试日志

### 接入 uni-app UTS 插件建议步骤
1. 将 `com.example.p2p` 包代码打包为 Android AAR 或直接放入 uni-app UTS 插件的 `utssdk/app-android/src/` 目录。
2. 在 UTS 插件入口（`index.uts`）持有单例 `DemoSession(UTSAndroid.getAppContext()!, CoroutineScope(SupervisorJob() + Dispatchers.Main))`。
3. 导出 `checkSupport()`、`startWaiting()`、`startDiscovery()`、`stopDiscovery()`、`connect(deviceId)`、`disconnect()`、`send(message)`、`getConnectionState()` 方法，并将 `session.events`（`SharedFlow<P2pEvent>`）转发给注册的 `onEvent(callback)` JS 回调。
4. 在 `AndroidManifest.xml`（UTS 插件目录）声明上述 Wi-Fi Direct 权限与 `uses-feature`。
5. 注意：Promise `resolve` 仅表示原生调用已被接受；业务页面必须监听 `ConnectionStateChanged` 中的 `phase == "READY"` 才开放控制指令发送。

---

## 7. 故障排查

- **DNS-SD 搜索不到设备**：部分国内厂商 ROM 对 `WifiP2pManager.discoverServices()` 的后台广播或休眠策略较严。请确保展示端处于亮屏前台且已进入「展示端」界面，随后在主控端尝试点击 **「P2P备用扫描」**（`discoverPeers()`），选中目标后由协议层 `HELLO` 握手核对角色。
- **提示缺少定位权限或定位未开启**：Android 12（API 32）及以下系统即使不做定位也必须开启系统「位置信息」开关并授予精确定位权限，否则 `discoverServices` / `discoverPeers` 会返回 `BUSY` 或 `ERROR`。
- **`connect()` 成功但一直停留在组网中**：检查展示端是否弹出了系统 Wi-Fi Direct 连接确认弹窗；部分设备需要在展示端手动点击「接受」。
- **端口 `8988` 占用或 Socket 连接超时**：点击双方界面右上角的「断开」以清理旧的 P2P Group 与 Socket，等待 1-2 秒后重新等待/连接。
- **角色冲突提示 `ROLE_CONFLICT`**：两台平板都选择了「主控端」或都选择了「展示端」，请将其中一台退出并切换为互补角色。

---

## 8. 仍存在的兼容性风险与后续生产化建议

### 已知兼容性风险
1. **厂商 ROM 差异**：部分厂商（如 MIUI、ColorOS、HarmonyOS/EMUI）在首次 Wi-Fi Direct 配对时会弹出系统级确认框，或存在历史残留 P2P Group 导致首次 `discoverServices` 返回 `BUSY`。
2. **GO 角色随机性**：Wi-Fi Direct 协议默认由系统协商 Group Owner（本 PoC 未强制 `groupOwnerIntent`）。在某些设备上可能长期由同一端担任 GO，另一端能否担任 GO 需要在目标机型的真实配对组合中进一步实测。
3. **Android 14/15+ 后台与广播限制**：本 PoC 要求双端保持前台亮屏测试；切到后台或息屏后部分设备会回收 Socket 或暂停 P2P 扫描。

### 后续生产化需补充的能力（本次故意未实现）
- 业务级加密通道（TLS / 设备配对码校验 / 会话密钥认证），防止同频段无关设备接入。
- 正式测评任务状态机、断点续传、审计日志落盘与数据安全合规脱敏。
- Android 前台服务（`connectedDevice` 类型）保活、低电量与异常网络切换自愈机制。
- 自动化重连与更精细的射频信道冲突退避策略。
