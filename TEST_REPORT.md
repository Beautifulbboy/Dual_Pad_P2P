# 测试与验证记录（Test Report）

## 1. 构建与编译验证（已执行）

- **执行环境**：云端 Linux Android 构建环境（无实体设备 / 无 ADB）
- **配置版本**：`compileSdk = 36`、`targetSdk = 36`、`minSdk = 24`、`applicationId = com.aistudio.dualpadp2p.kqzvrm`
- **执行命令**：`gradle :app:testDebugUnitTest :app:assembleDebug`
- **构建结果**：`BUILD SUCCESSFUL in 27s`
- **产物路径**：`app/build/outputs/apk/debug/app-debug.apk`（大小：18 MB）

---

## 2. 单元测试与 Robolectric 测试（已执行：14 / 14 通过）

| 测试类 | 用例名称 | 结果 | 说明 |
|---|---|---|---|
| `DemoProtocolTest` | `encode and decode HELLO message` | PASS | 校验 `HELLO` JSON 编解码与字段完整性 |
| `DemoProtocolTest` | `encode and decode SHOW_IMAGE and ACK messages` | PASS | 校验 `SHOW_IMAGE` 与 `ACK` 编解码 |
| `DemoProtocolTest` | `encode and decode PING PONG and ERROR messages` | PASS | 校验心跳与错误消息编解码 |
| `DemoProtocolTest` | `reject invalid JSON, wrong version, wrong app, and illegal imageId` | PASS | 校验非法 JSON、版本不匹配、App 标识错误及非法 `imageId` 拒绝 |
| `DemoProtocolTest` | `handshake enforces complementary roles and single active client` | PASS | 校验互补角色接受、同角色 `ROLE_CONFLICT` 拒绝与第二客户端拒绝 |
| `DemoProtocolTest` | `sequence guard enforces session matching, monotonic seq, and duplicate idempotency` | PASS | 校验会话校验、单调序号防回退、重复消息幂等确认 |
| `DemoProtocolTest` | `telemetry computes average and p95 RTT accurately` | PASS | 校验平均与 P95 RTT 计算 |
| `LineFrameReaderTest` | `handles partial reads and split multi-byte UTF-8 characters` | PASS | 校验半包与跨分片 UTF-8 中文解码 |
| `LineFrameReaderTest` | `handles sticky packets with multiple JSON lines and CRLF` | PASS | 校验粘包与 `\r\n` / `\n` 边界 |
| `LineFrameReaderTest` | `rejects oversized frame and recovers cleanly on next newline` | PASS | 校验超限帧拦截及后续消息流恢复 |
| `ExampleRobolectricTest` | `read app name from context` | PASS | 校验 `app_name` 资源为 `Dual Pad P2P Demo` |
| `ExampleRobolectricTest` | `verify P2P required permissions by Android SDK version` | PASS | 校验 API 33+ 与 API <= 32 权限选择逻辑 |
| `ExampleRobolectricTest` | `verify bundled test stimulus drawables exist` | PASS | 校验内置 `img_test_a/b/c` 资源可用 |
| `ExampleUnitTest` | `addition_isCorrect` | PASS | 基础测试框架验证 |

---

## 3. 双平板真机验收记录（待验证 — 尚未执行）

> **重要声明**：当前执行环境中没有两台实体 Android 平板，也不存在可用的 ADB / 真实 Wi-Fi Direct 射频硬件。**以下 T01–T10 真机验收项目尚未完成**，需在两台实体平板安装 `app/build/outputs/apk/debug/app-debug.apk` 后按实际表现填写，不得使用模拟器结果替代。

### 真机记录元数据（待现场填写）
- **平板 A（主控端）**：品牌 / 型号：____ ｜ Android 版本：____ ｜ targetSdk：36
- **平板 B（展示端）**：品牌 / 型号：____ ｜ Android 版本：____ ｜ targetSdk：36
- **网络隔离确认**：[ ] 移动数据已关 ｜ [ ] 普通 Wi-Fi 已断开 ｜ [ ] 热点已关 ｜ [ ] Wi-Fi 开关开启 ｜ [ ] 定位开启（若 API <= 32）

| ID | 验收项目 | 状态 | 实测记录 / 耗时 / 错误码 |
|---|---|---|---|
| T01 | 安装及角色 | **待验证** | 两台平板安装同一 APK，分别进入主控端与展示端 |
| T02 | 无外网发现 | **待验证** | 记录 DNS-SD 发现耗时；若使用 P2P 备用扫描请注明 DNS-SD 失败码 |
| T03 | 本地组网 | **待验证** | 记录哪一端成为 Group Owner、GO IP 与 TCP Socket 连接耗时 |
| T04 | 图片同步 | **待验证** | 依次切换 A/B/C，确认展示端显示与主控端 ACK |
| T05 | 快速切换 | **待验证** | 连续切换 30 次，核对最终画面与最后一次选择一致且无回退 |
| T06 | 响应时间 | **待验证** | 逐次切换 20 次，记录 RTT P95（建议 ≤ 500 ms） |
| T07 | 断线恢复 | **待验证** | 关闭一端 Wi-Fi 后恢复，确认重连后自动同步最新图片状态 |
| T08 | 连续运行 | **待验证** | 双端前台运行 15 分钟并间歇切换，观察稳定性 |
| T09 | 权限/失败 | **待验证** | 拒绝权限/拒接邀请/关 Wi-Fi 提示与恢复重试 |
| T10 | 角色独立 | **待验证** | 记录实际观察到的 GO 分配组合；未观察到的组合不得宣称通过 |
