# 测试与验证报告（Test Report）

## 1. 构建与编译验证（已执行）

- **执行环境**：云端 Linux Android Gradle 构建环境（无实体平板 / 无 ADB / 无 HBuilderX CLI）
- **应用配置**：`compileSdk = 36`、`targetSdk = 36`、`minSdk = 24`、`applicationId = com.aistudio.dualpadp2p.kqzvrm`
- **APK 构建命令**：`gradle :app:testDebugUnitTest --tests com.example.DemoProtocolTest --tests com.example.LineFrameReaderTest --tests com.example.ExampleUnitTest --tests com.example.WiredProtocolAndTelemetryTest :app:assembleDebug`
- **构建结果**：`BUILD SUCCESSFUL in 3s`
- **APK 产物**：`app/build/outputs/apk/debug/app-debug.apk`（大小：`19M`）
- **限制说明**：
  - `ExampleRobolectricTest` 在当前离线容器中因 Robolectric 拉取 Android SDK 36 Maven 依赖受限未纳入本次无网纯 JVM 命令；全部 **16 个纯 JVM 协议/分帧/遥测/AOA 常量单元测试** 已实际运行通过。
  - `uni_modules/km-wired-transport/` 与 `services/transport/Transport.ts` 已按 DCloud 规范提供完整 UTS 源码与配置，但当前容器不含 HBuilderX/UTS 编译器，尚未执行 HBuilderX 自定义基座编译。

---

## 2. 纯 JVM 单元测试结果（已执行：16 / 16 通过）

| 测试类 | 用例数量 | 结果 | 覆盖内容 |
|---|---|---|---|
| `DemoProtocolTest` | 7 | PASS | `HELLO` / `SHOW_IMAGE` / `ACK` / `PING` / `PONG` / `ERROR` 编解码、非法版本/App/imageId 拦截、角色冲突与第二客户端拒绝、`SessionSequenceGuard` 单调去重、RTT 均值与 P95 |
| `LineFrameReaderTest` | 3 | PASS | 半包与中文 UTF-8 分片、粘包与 `\r\n` 处理、超限帧拦截恢复 |
| `WiredProtocolAndTelemetryTest` | 5 | PASS | `ACK` `ackFor` 兼容解码、p50/p95/max RTT 统计、`AoaConstants` 身份字符串一致性、16 KiB 超长帧拦截与中文分片、10 个 `UnifiedTransportState` 与 3 个 `TransportMode` 协议值校验 |
| `ExampleUnitTest` | 1 | PASS | 基础测试运行框架校验 |

---

## 3. 各传输路线实际完成度评估

| 传输路线 | 当前阶段 | 详细说明 |
|---|---|---|
| **Wi-Fi Direct (`WIFI_DIRECT`)** | 代码已回归保留（此前版本真机已验证，新版 APK 待复测 `T10`） | 保留原 `DemoSession` / `P2p*` 与页面，新增模式互斥切换清理逻辑 |
| **路线一：USB Ethernet + TCP (`ETHERNET`)** | **代码与 APK 构建完成；双平板真机尚未测试** | 已实现 `TRANSPORT_ETHERNET` 监听（免 `INTERNET`/`VALIDATED`）、Socket 严格绑定网卡及路由校验、`8988` 监听、手动 IP 连接与可选 `_dualpadwired._tcp` NSD、2s ACK 重试与退避重连 |
| **路线二：USB 数据线直连 / AOA 1.0 (`USB_AOA`)** | **探测与 AOA 1.0 通道代码及 APK 构建完成；双平板真机尚未测试** | 已实现 `UsbDirectProbe`、Host AOA `51/52/53` + 重枚举 + Bulk 读写、Accessory `openAccessory` + `ParcelFileDescriptor` 读写；真实双平板硬件兼容性需真机实测验证 |

---

## 4. 双平板真机验收矩阵（T01–T10 — 尚未执行）

> **诚实性声明**：当前环境无两台实体平板、USB 网卡、OTG/USB-C 数据线及 ADB 设备。**以下有线及新包回归用例（T01–T10）均标注为「未测试」**，须安装 `app/build/outputs/apk/debug/app-debug.apk` 至两台真机后实测填报，严禁以编译通过或界面渲染替代硬件真机结论。

### 现场设备与线材信息（待填写）
- **平板 A（主控端初始机）**：品牌/型号：____ ｜ Android 版本：____ ｜ USB 角色支持：____
- **平板 B（展示端初始机）**：品牌/型号：____ ｜ Android 版本：____ ｜ USB 角色支持：____
- **USB 网卡型号 & 网线/交换机拓扑**：____
- **USB-C 数据线规格**：____
- **无线隔离核对**：[ ] Wi-Fi（含 Wi-Fi Direct）已关 ｜ [ ] 蓝牙已关 ｜ [ ] 移动数据已关 ｜ [ ] 无互联网

| 编号 | 验收场景 | 状态 | 实测记录 / 错误码 / 备注 |
|---|---|---|---|
| **T01** | 同一 APK 分别进入主控/展示端 | **未测试** | |
| **T02** | 关闭无线与外网，Ethernet 直连/离线交换机完成 TCP + HELLO | **未测试** | 拓扑/本机与对端 IP：____ |
| **T03** | 关闭无线与外网，单根 USB-C 数据线完成 AOA 探测与 HELLO | **未测试** | 若失败须填写精确停滞阶段（探测/授权/51/52/53/重枚举/Bulk/Accessory FD）：____ |
| **T04** | 连续点击 A/B/C 各 10 次并等待 ACK | **未测试** | |
| **T05** | 快速交替点击 100 次 | **未测试** | 验证无崩溃、无旧图覆盖新图、最终画面与最新 seq 一致 |
| **T06** | 连接中拔线/重插（重复 5 次） | **未测试** | 验证断线禁用发送、重插恢复与最新图片自动同步，不回退 Wi-Fi |
| **T07** | 对调主控/展示角色 | **未测试** | 验证业务角色独立于 TCP Server/Client 与 USB Host/Accessory |
| **T08** | 异常注入（拒接 USB 授权、拔网卡、错 IP、仅充电线、无对端） | **未测试** | 验证明确提示、无死锁、无假连接/假 ACK |
| **T09** | 连续运行 30 分钟及前后台切换 | **未测试** | |
| **T10** | 重新切回 Wi-Fi Direct 模式 | **未测试** | 验证与旧版一致可用、无资源串扰 |

---

## 5. 性能基线记录表（待真机实测填写）

> 本代码使用主控端本地单调时钟 `System.nanoTime()` 统计 `SHOW_IMAGE` 发送到对应 `ACK(displayed)` 回包的往返 RTT（目标观察值：`p95 <= 200 ms`，实际以真机日志与统计卡为准）。

| 模式 | 成功率 (ACK / Sent) | p50 RTT (ms) | p95 RTT (ms) | max RTT (ms) | 拔线重连耗时 (s) | 结论 |
|---|---|---|---|---|---|---|
| 有线 Ethernet (`ETHERNET`) | ____ | ____ | ____ | ____ | ____ | 未测试 |
| USB 直连 AOA (`USB_AOA`) | ____ | ____ | ____ | ____ | ____ | 未测试 |
| Wi-Fi Direct (`WIFI_DIRECT`) | ____ | ____ | ____ | ____ | ____ | 新包待回归 |
