# uni-app 双 Pad 有线通信 PoC — 开发 Agent 提示词

版本：V1.0 | 目标平台：Android | 延续已验证的 Wi-Fi Direct PoC

## 1. 任务背景与目标

你是一名熟悉传统 uni-app、UTS、Kotlin、Android USB 和本地网络通信的开发工程师。现有双 Pad Wi-Fi Direct 图片同步 PoC 已经在实际设备上验证成功。本次在此基础上验证有线通信方式，最终技术成果应能独立移植到韦五主试助手项目。

两台安卓平板安装同一个 APK，分别选择主控端与展示端。建立真实的有线双向通道后，主控端点击 A/B/C 图片按钮，展示端立即显示对应的 APK 内置图片并返回确认。本次只验证连接及消息传输，不传输图片文件，不涉及真实量表或正式施测。

请直接实现代码，完成可行的构建、安装及测试，不要只给出设计或伪代码。优先读取现有 Wi-Fi Direct 项目的目录、通信协议、UI、插件接口与构建配置；在新分支或独立 Demo 中增量开发，不覆盖、删除或破坏已验证成功的功能。如果当前工作区没有旧项目，建立兼容的独立 uni-app Demo，并明确哪些部分未能复用。

## 2. 有线方案与执行优先级

有线通信分为两条独立路线。不得将两者混为一谈，也不得把 Wi-Fi、蓝牙或云服务器作为有线模式的隐藏备用通道。

| 路线 | 连接方式 | 数据传输 | 定位 |
|---|---|---|---|
| USB Ethernet | 每台 Pad 一个 USB-C/OTG 转 RJ45 网卡，通过网线直连；或接同一无外网的交换机 | TCP Socket + JSON | 优先完成的可靠有线基线，最大程度复用已有 TCP 模块 |
| USB Direct / AOA | 两台 Pad 使用一根支持数据传输的 USB-C 线（或适当的 OTG 数据线组合） | Android Open Accessory 1.0，USB bulk / 文件描述符字节流 + JSON | 单线直连专项验证，设备兼容性未知 |

如果现场只有 USB-C 数据线，先做第 7 节的 USB Direct 可行性探测，不必等待网卡。两条路线都要在交付报告中说明支持情况；有条件时实现两种 Transport，分别验收。若一条路线被硬件/系统权限限制阻塞，保留诊断信息并继续另一条路线；不能把另一条路线的成功算作被阻塞路线成功。

**重要限制：** 普通 USB-C 数据线不会自动让两台 Android 获得可互通的 IP 地址；USB Host 和 USB peripheral/accessory 是非对称角色。两台设备均支持 OTG 也不能证明 Android-to-Android AOA 一定可行。USB 网卡同样需要 Android 系统已有驱动及 IP 配置能力。普通应用不能假定有权配置 USB gadget、强制切换 USB 数据角色、设置系统以太网静态 IP 或启动 USB 网络共享。禁止以 root、ADB 提权、隐藏 API 或改系统固件作为必需条件。

USB tethering（USB 网络共享）仅作为可选的人工诊断路径：只有系统设置支持、一端可创建共享网络且另一端支持相应 USB 网络设备驱动、双方实测取得可互通 IP 时才可采用；不作为默认实现，不要求共享互联网，不将其与 AOA 混淆。

## 3. 强制技术约束与项目结构

- 保留传统 uni-app（非 uni-app x）与现有 Vue 版本；新建项目推荐 Vue 3 + TypeScript，目标 Android APP-PLUS。
- 原生扩展使用独立 UTS 插件 `uni_modules/km-wired-transport`；允许在 Android 平台目录内混编 Kotlin/Java。禁止改为独立原生 Android App、Native.js 或 H5 替代交付。
- 保留原 `km-wifi-direct` 插件及原有页面/协议，不将图片路径、角色逻辑写入新插件。复用已有协议、日志、图片资源和页面；必要的公共通信抽象应向后兼容。
- 优先使用原来已成功的 HBuilderX、UTS、SDK、JDK、Gradle 与打包配置。涉及原生权限、组件或资源变更时重新构建自定义基座/安装包，不能仅依赖热更新。构建可以联网，App 实际运行不需要互联网。
- 不需要 Google Play 服务、服务端、账号、数据库、文件分享或生产级认证加密；仅使用无敏感信息的测试图片。不能直接投入儿童测评数据生产环境。
- 使用后台线程或协程执行阻塞 I/O，串行写入同一连接；回调通过 UTS 桥安全返回业务层，UI 在主线程更新。遵循实际 UTS 编译器支持的类型及混编规则。

建议目录（以现有项目为准）：

```text
dual-pad-demo/
├── pages/                        # 复用主控、展示页面
├── static/images/               # A/B/C 本地资源
├── services/transport/          # 业务层统一 Transport 接口与会话协议
├── uni_modules/
│   ├── km-wifi-direct/           # 原有模块，保留
│   └── km-wired-transport/
│       ├── package.json
│       └── utssdk/
│           ├── interface.uts
│           └── app-android/
│               ├── index.uts
│               ├── config.json
│               ├── AndroidManifest.xml
│               └── ...          # Kotlin 混编文件、必要的 USB 匹配资源
├── manifest.json
└── pages.json
```

实际 UTS 插件目录、原生资源打包路径按当前 DCloud 官方文档实现，并以最终 APK 合并 Manifest 和资源检查为准。

## 4. 应用交互

首页保留原有 Wi-Fi Direct 模式，新增「有线 Ethernet」「USB 数据线直连（实验）」两种模式。模式选择后再选择主控/展示角色。各模式互斥，切换前主动关闭上一通道、释放旧监听/连接和定时任务。不得自动切到 Wi-Fi Direct 使有线测试假成功。

主控端：连接状态、目标设备信息、连接/断开/重试按钮、A/B/C 图片按钮、当前图片 ID、序号、ACK 状态、ACK 往返耗时、调试日志。未完成业务握手前禁用图片按钮。

展示端：等待连接、连接状态、当前图片与断开提示；收到有效指令自动展示，按原图比例适配横屏，不裁切。断开时保留最后有效图片并标记连接已断开。重新连接后由主控同步最近一次有效图片。

Ethernet 页面显示网卡/接口、IPv4 地址、目标 IP、端口、发现的设备列表，提供手动输入 IP 的诊断入口。USB Direct 页面显示实际 USB Host/Accessory 角色、设备枚举、授权、AOA 握手阶段和错误原因；提供重新探测入口，并提示可能需要系统 USB 授权或更换线缆方向/数据角色。

业务角色（主控/展示）与传输角色（TCP Server/Client、USB Host/Accessory）互相独立。主控拥有图片切换权；连接角色反转不能改变业务控制权。

## 5. 公共传输接口和协议

优先兼容原项目已跑通的消息格式与方法命名；下列是统一接口建议，不是 uni-app 内置 API。可适当调整具体签名，须在 README 中记录映射。

```ts
interface Transport {
  checkSupport(): Promise<SupportInfo>
  start(options: TransportOptions): Promise<void>
  connect(target: ConnectionTarget): Promise<void>
  sendMessage(message: string): Promise<void>
  disconnect(): Promise<void>
  getState(): ConnectionState
  onEvent(callback: (event: TransportEvent) => void): () => void
  dispose(): void
}
```

`TransportOptions` 至少包含 mode、业务角色、设备显示名、协议版本；Ethernet 增加 IP/port，USB 增加探测参数。具体 UTS 导出可用函数和回调，不要求强行照搬 TypeScript interface 或 Promise 声明。`sendMessage()` 成功仅表示本地发送操作完成，不表示对端显示成功。

统一状态：`idle`、`detecting`、`permission_required`、`connecting`、`handshaking`、`connected`、`reconnecting`、`disconnected`、`unsupported`、`error`。只有物理链路、双向通道及应用 HELLO 全部成功后才显示 connected。

### 5.1 消息格式

复用原协议；如需新建，采用 UTF-8 JSON + LF（换行）分帧，两条有线 Transport 使用相同应用协议。USB bulk 包边界不是应用消息边界，TCP 也没有消息边界。读取任意长度字节块，缓存到完整 LF 后再解码 JSON，处理半包、粘包、中文跨字节、非法消息与超长帧。建议单帧上限 16 KiB，超限终止/重置连接并记录原因。写入需处理部分写入及超时，不允许多个线程交叉写同一帧。

```json
{"v":1,"type":"HELLO","deviceId":"ephemeral-id","role":"controller","sessionId":"demo-01"}
{"v":1,"type":"SHOW_IMAGE","sessionId":"demo-01","messageId":"demo-01-12","seq":12,"imageId":"B"}
{"v":1,"type":"ACK","sessionId":"demo-01","ackFor":"demo-01-12","seq":12,"status":"displayed","imageId":"B"}
```

每次连接进行 HELLO，验证同一应用协议、版本、双方互补角色、会话匹配，再允许业务消息。图片 ID 仅接受 A/B/C 白名单，不把对端数据作为文件路径。展示端实际完成图片状态更新（有条件时等图片组件 load 回调）后发送 ACK；加载失败返回 error，不发虚假 displayed。主控只接受当前会话和匹配消息 ID 的 ACK。序号单调增加；重复消息返回已有确认而不重复执行，过期消息不得覆盖新图片。重新连接同步最近有效图片（新同步序号/消息 ID），旧连接的迟到回调不得影响新会话。

建议心跳 2 秒、连续 3 次未响应视为断线，ACK 超时 2 秒，连接超时 8 秒，重连退避 1/2/4 秒，封顶 8 秒；这些均为 PoC 初始参数，可根据真机调整。重连前清理旧通道；拔线时立即或经超时进入断线状态。主动断开不应自动重连。计时使用本地单调时钟，不用两设备系统时间计算单向延迟。

## 6. 路线一：USB Ethernet + TCP

### 6.1 硬件与组网

优先使用两台现有 Pad、两个经验证兼容 Android 的 USB-C/OTG Ethernet 转接器、一根网线；若直连未协商成功，可使用一台通电的离线交换机及两根网线。现代网卡通常支持自动 MDI-X，但仍须真机确认。交换机本身不提供 DHCP。

```text
主控 Pad -- USB-C 网卡 -- RJ45 网线 -- USB-C 网卡 -- 展示 Pad
```

如果设备均能在系统设置中配置以太网静态 IPv4，测试示例：

| 设备 | IPv4 | 子网前缀 |
|---|---|---|
| Pad A | 192.168.77.10 | /24 |
| Pad B | 192.168.77.11 | /24 |

网关、DNS 无需配置（若 OEM 界面强制要求，按实际限制记录可用配置，不宣称存在外网）。不得与现场其他网段冲突。如果不支持静态设置，可使用具备 DHCP 功能且 WAN 未接入的离线设备给两台 Pad 分配地址；此为额外硬件备用，不是直连成功。无有效 IP 时先解决组网问题，不硬编码假地址或假定一定支持 IPv4 link-local。

### 6.2 Android 网络实现

- 使用 `ConnectivityManager` 和 `NetworkCapabilities.TRANSPORT_ETHERNET` 识别系统识别出的有线网络；通过 `LinkProperties` 获取接口名称、IP、前缀和路由。
- 使用 `NetworkCallback` 监听有线网络出现、变化、丢失；观察时不要以 `NET_CAPABILITY_VALIDATED` 或 `NET_CAPABILITY_INTERNET` 作为本地连接前提。需要时构建匹配无外网 Ethernet 的 `NetworkRequest`，不能保留默认互联网条件而导致无外网网络被过滤。
- 用原有 TCP I/O 代码，客户端优先 `Network.getSocketFactory()` 创建 Socket，或连接前 `Network.bindSocket(socket)`；服务端绑定实际 Ethernet 本地 IP（例如端口 8988），不随意监听所有接口。校验本地地址、实际接口及对端地址，避免意外经过 Wi-Fi。不要把整个进程绑定到有线网络，以免影响未来业务的外网 API。
- 基线阶段：展示端监听，主控输入目标 IP 连接；连接后执行 HELLO。先通过手动 IP 真机通信，再增加 App 内自动发现，避免把发现故障误判为有线传输失败。
- 自动发现：可用 `NsdManager`（DNS-SD/mDNS，例如 `_dualpadwired._tcp`），按系统 API 支持情况限定所选 Ethernet Network；广播设备名、角色、版本和临时实例 ID，不广播个人信息。也可使用绑定 Ethernet 的 UDP 广播/单播发现，但应测试无外网条件下的行为。发现的地址必须经过当前 Ethernet 网络校验；失败时保留手动 IP 入口。
- Manifest 声明 `INTERNET`、`ACCESS_NETWORK_STATE` 等实际所需权限；只有对应调用确实需要时才声明 `CHANGE_NETWORK_STATE` 等。若 targetSdk >= 37 且运行 Android 17 或以上，按官方本地网络权限文档实现 `ACCESS_LOCAL_NETWORK` 或合规的系统选择器流程；不得降低 targetSdk 规避权限。按实际 API 处理系统和运行时授权。
- 不直接 claim 被 Android Ethernet 驱动管理的 USB 网卡接口。网卡不被系统识别、IP 无法分配、网线链路失败时分别提示，禁止通过 Wi-Fi 绕过。

## 7. 路线二：单根 USB 数据线直连（Android Open Accessory）

### 7.1 必须先执行可行性探测

```text
Pad A（USB Host） <-- USB-C 数据线 --> Pad B（USB peripheral/accessory）
```

使用支持数据传输的合规 USB-C to USB-C 线（不是仅充电线），如需 OTG 转接则按设备规格选型，不使用非标准双 Host 线缆。Host 端必须能提供 USB 总线所需供电且枚举对端；另一端必须可进入 Android accessory mode。观察充电、USB 数据角色及稳定性，但充电成功不是数据链路成功。不要假定哪台 Pad 一定是 Host。

双方分别检查 `PackageManager.FEATURE_USB_HOST` 和 `FEATURE_USB_ACCESSORY`、系统 USB 状态；通过 `UsbManager.getDeviceList()` / `getAccessoryList()` 记录设备发现、接口类别、端点、VID/PID、授权状态。默认 USB 充电或 MTP 模式未必允许应用访问，允许用户在系统设置中按设备支持情况选择合法的数据角色。必要时交换两 Pad 的 USB 角色或使用合规 OTG 组合复测。不得强制切换角色或开启 USB 调试作为日常使用前提。

探测通过条件：Host 侧能枚举并经用户授权访问目标 Android 设备；能够发起 AOA 探测且对端实际支持；进入 AOA 后 Host 可打开 bulk 端点、Accessory 侧应用可获得 `UsbAccessory` 并打开文件描述符。任一阶段失败都要记录具体错误，标注尚未验证或当前组合不支持，不能仅据硬件 feature 断言成功。

### 7.2 AOA Host 侧实现（在 Android UTS 插件内）

按 AOSP Android Open Accessory 1.0 规范使用 Android USB Host API：

1. `UsbManager` 枚举设备，确认目标，使用 `requestPermission()` 获得用户许可，处理拒绝。使用 `openDevice()` 建立 `UsbDeviceConnection`。
2. 如果设备未处于 accessory 模式，按 AOA 规范发送 vendor control transfer：GET_PROTOCOL（request 51，IN，读取 2 字节小端版本）；确认支持版本后发送 SEND_STRING（request 52，OUT，按 index 0–5 写入 UTF-8/NUL 结尾的身份字符串）；发送 START（request 53，OUT）。核对 requestType、value、index、长度、返回值和超时，严格遵循官方协议，不把探测指令发给任意 USB 外设。
3. 以真实 USB detach/attach 和重新枚举为准，关闭旧设备连接；识别 AOA VID/PID（如 `0x18D1:0x2D00`，复合接口以规范和实测为准），重新检查/申请权限。不要依赖固定延时或固定设备路径。
4. 枚举并选取 accessory 数据接口和 bulk IN/OUT 端点，`claimInterface()` 后用 `bulkTransfer()` 或符合 API 要求的 USB request 读写；根据 API 版本正确处理缓冲区长度、短读/短写、超时和负值返回，按公共协议分帧。
5. 断开、拔线、角色变化或退出时，取消 I/O，释放 interface、关闭 connection、注销监听。不能接管已由系统其他功能使用且不属于本 Demo 的接口。

建议 AOA 身份：manufacturer `KingMayDemo`、model `DualPadWired`、description `Dual Pad local test`、version `1.0`；URI/serial 仅使用无敏感信息的合法值。与 accessory 端匹配 XML 保持一致，不需要 AOA 2.0 的 HID 或音频能力。

### 7.3 AOA Accessory 侧实现

- 使用 `android.hardware.usb.accessory` feature（非必需安装条件），Manifest 按官方文档声明需要的 `USB_ACCESSORY_ATTACHED` 接收组件/Activity 及 `res/xml` accessory filter；必要时可主动调用 `getAccessoryList()`，避免只依赖启动 Intent。匹配 manufacturer/model；提供 version 时确保 Host 发送相应字段。不要为接收 USB 事件替换现有 uni-app 业务页面为原生 Activity；确有需要可使用插件内轻量中转组件，按系统导出/启动限制实现。
- 经用户授权后调用 `UsbManager.openAccessory()`，从 `ParcelFileDescriptor` 建立输入/输出流；后台读写并复用公共 JSON/LF 协议。该通道不是 TCP，不能调用 `Socket` 连接虚构 USB IP。
- 正确处理 USB 权限 `PendingIntent` flags、动态广播 receiver 注册/导出限制、Android 版本差异、权限回调与拔线事件；不接受任意应用伪造的授权结果，重新通过 `hasPermission()` 确认。
- AOA 模式启动后应能在同一 APK 中选择主控或展示角色，UI 由 HELLO 识别；USB 物理角色不决定业务角色。
- 处理 accessory detach、文件描述符关闭、读写异常和阻塞线程取消。若系统不支持取消阻塞读，采用关闭通道等经实测可用的方式，确保退出不死锁、不会无限等待。

### 7.4 AOA 阻塞处理原则

Android 官方定义的是外部 USB Host 硬件与 Android accessory mode 的通信，不保证另一台普通 Android 平板一定能充当满足条件的 Host。若实际设备不允许应用访问对端 USB interface、AOA 握手不被支持、角色无法协商、供电不稳定或系统策略阻止重新枚举，保留日志并输出兼容性结论；不得开发模拟界面、假 ACK 或在后台改用 Wi-Fi 冒充单线通信成功。可以交付诊断模块及未完成项，继续 Ethernet 路线。若后续有硬件需求，应另行评估，不擅自采购或增加硬件作为本次单线验收条件。

## 8. 调试、权限与安全边界

日志区分物理链路、授权、IP/USB 枚举、发现、传输握手、应用 HELLO、图片发送、ACK、断线和恢复。输出时间、模式、业务角色、传输角色、连接编号、错误类型及必要诊断信息。建议支持复制日志，不收集儿童数据、设备真实序列号或其他不必要标识。

USB 设备访问权限由 UsbManager 及系统授权流程管理，不存在可替代这些步骤的通用 USB 运行时权限。Android feature 检测只是能力声明，不是实测结论。所有 USB/以太网功能声明应避免因可选硬件特性使同一 APK 无法安装于另一角色设备。

PoC 可不实现生产级加密，但禁止绑定到公网、访问外网或传输真实测评资料；限制为一对一会话、应用协议校验和图片白名单。有线不等于可信，正式接入须另行评估身份认证、加密、数据保护与业务恢复。

## 9. 开发顺序与测试验收

1. 检查旧项目、工具链、两台设备型号/Android 版本/targetSdk、可用线材与网卡；保留已成功版本的构建和测试基线。
2. 抽取/复用公共消息协议和图片页面；新增模式选择、Transport 事件及诊断界面。
3. Ethernet：先验证物理链路和 IP，再手动 IP TCP + HELLO + A/B/C + ACK，最后实现自动发现。
4. USB Direct：先做 USB 角色/枚举/AOA 探测，再尝试双向字节流、应用协议和图片切换。硬件只有数据线时可先执行此步骤。
5. 实现拔线、重插、重连、清理和同步；回归原 Wi-Fi Direct 功能。
6. 打包同一 APK 安装至两台 Pad，真实测试，记录阻塞项和后续建议。

| 编号 | 验收场景 | 预期 |
|---|---|---|
| T01 | 同一 APK，分别选主控/展示 | 角色互补，可正常进入对应页面 |
| T02 | 关闭 Wi-Fi（包括 Wi-Fi Direct）、蓝牙、移动数据，无互联网；Ethernet 直连/离线交换机 | 仅通过真实 Ethernet IP 完成 TCP 与 HELLO；记录拓扑 |
| T03 | 同样关闭所有无线网络，单根 USB-C 数据线连接 | 仅通过真实 AOA 通道完成 HELLO；失败须记录精确阶段，不以 T02 替代 |
| T04 | 连续点击 A/B/C 各 10 次，逐次等待 ACK | 展示与指令一致，确认真实显示，无丢失或重复错误 |
| T05 | 快速交替点击 100 次 | 不崩溃、不出现旧图片覆盖新图片，最终图片与最新指令一致；记录 ACK/合并策略 |
| T06 | 在正常连接时拔线，重插，必要时重新授权/发现，重复 5 次 | 能识别断开，禁用发送，恢复后同步当前图片；不回退无线 |
| T07 | 对调主控/展示角色 | 业务角色互换正常，USB 物理角色不必改变 |
| T08 | 拒绝 USB 权限、拔掉网卡、错误 IP、只充电线、无对端等 | 明确错误，无死锁、假连接或假 ACK |
| T09 | 连续运行 30 分钟、退到后台再回前台 | 记录稳定性、断连原因与恢复行为；不要求后台常驻 |
| T10 | 重新切换至 Wi-Fi Direct 模式 | 旧成功功能不受影响，连接状态和资源不串扰 |

性能记录：对每种实际成功的模式独立统计发送到有效 ACK 的本地单调时钟耗时（p50/p95/max）、成功率、重连耗时。建议局域有线稳定状态 p95 <= 200 ms，作为 PoC 观察目标而非未经验证的产品承诺；实际不达标记录原因。用应用日志、接口/USB 端点状态和无线关闭证据证明使用有线通道。不得仅凭截图、模拟器 UI 或编译成功宣称双 Pad 真机通过。

## 10. 交付要求

- 完整传统 uni-app 项目源码及独立 `km-wired-transport` UTS 插件；保留既有 Wi-Fi Direct 插件。
- 可安装 APK（若构建条件不足，明确阻塞，不虚构 APK），提供 HBuilderX/SDK/UTS 版本、构建方式、签名及安装步骤。
- README：两种有线接法、设备设置、权限授权、模式操作、诊断与排障，说明插件 API 如何接入现有主试助手。
- 测试报告：设备品牌/型号、系统版本、线材、网卡型号、USB 数据角色、IP 配置、实际连接模式、各验收结果（通过/失败/未测试）、性能与原 Wi-Fi Direct 回归结果。
- 明确每种路线实际完成程度：仅探测、物理链路可用、双向通道可用、图片同步真机通过，分别记录。若只能拿到一台设备，必须将双 Pad 真机验收标为未测试。
- 最后说明改动的文件、构建结果、仍存在的硬件/权限限制以及下一步复用建议；不额外实现正式测评、报告 API 或云功能。

## 11. 官方技术参考

- DCloud UTS 插件：https://uniapp.dcloud.net.cn/plugin/uts-plugin.html
- DCloud UTS Android：https://uniapp.dcloud.net.cn/plugin/uts-for-android.html
- DCloud UTS 原生混编：https://uniapp.dcloud.net.cn/plugin/uts-plugin-hybrid.html
- Android USB Host/Accessory 概述：https://developer.android.com/develop/connectivity/usb
- Android USB Host：https://developer.android.com/develop/connectivity/usb/host
- Android USB Accessory：https://developer.android.com/develop/connectivity/usb/accessory
- AOSP AOA 1.0（握手、端点、控制传输规范）：https://source.android.com/docs/core/interaction/accessories/aoa
- Android ConnectivityManager：https://developer.android.com/reference/android/net/ConnectivityManager
- Android Network：https://developer.android.com/reference/android/net/Network
- Android NSD：https://developer.android.com/develop/connectivity/wifi/use-nsd
- Android 本地网络权限：https://developer.android.com/privacy-and-security/local-network-permission

以上实现细节以项目实际 targetSdk、系统版本、工具链和官方 API 为准。未确认目标平板硬件及 OEM 系统，因此本提示词不承诺两种有线连接均可成功；其目的正是通过实际开发与真机测试验证可行性。
