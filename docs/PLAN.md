# 海螺安卓客户端（hailuome-android）落地开发计划

| 项目 | 内容 |
|---|---|
| 文档版本 | v1.0 |
| 日期 | 2026-12-24 |
| 状态 | 基本完成（App v1.0.11）：Phase 0–4 已完成（签名 release APK + R8 构建与模拟器回归通过；测试节点私信身份已对齐并验证双向加密私信收发；原生首屏统一为品牌加载页同源样式，带节点地址输入并直接进入网页登录；登录流程为原生仅填节点网址 + 节点网页登录一次，网页登录页保持登录 24 小时开关与窄屏样式打磨，App 不保存密码；帖子图片灯箱支持双指缩放与上下/左右平移，灯箱打开时让出原下拉刷新手势）；剩余真机补验语音/扫码与 TOTP 真实账号回归 |
| 目标平台 | Android（首版只做 Android） |
| 关联仓库 | 本仓库 `E:\project\hailuo-android`（新建；GitHub 仓库 2027-01-01 更名为 `hailuome-android`，本地目录名暂保留）；网页端 `E:\project\hailuo-node-cf\web`（只做少量适配） |
| 不修改 | Worker A / Worker B 的运行时代码与接口契约（首版） |

---

## 1. 结论与可行性

**能做，而且可以做到“界面和后续操作与网页端一致”。**

原因不是要重写一套 UI，而是海螺每个节点已经自带一套完整网页端（Astro + Preact，部署在 Cloudflare Pages / 自定义域名）：

- 网页端本身有整站登录门禁（`SiteAuthGate`）：未登录只显示登录页，登录后才是 Feed、导航、侧栏。
- 网页端登录页只输入用户名 + 密码（以及可能的 TOTP 第二步）；节点 API 入口由该网页端自己的部署配置注入，用户不需要在登录页填节点 API 地址。
- 网页端已做响应式布局（窄栏图标导航、移动端顶栏）并带 `manifest.json` / `sw.js`。
- 读写链路都在网页端内部闭环：站主写层走 Pages Functions / Owner Gateway 同源代理到 Worker A，公开读走 Worker B；浏览器/WebView 不直连 Worker A。

因此推荐方案是：**做一个原生 Android 外壳 App，在系统 WebView 里加载用户输入的“节点网页端地址”**。登录后看到的就是同一个网页端；网页端以后更新，App 内立即同步，不需要重新发版。

但要把“能用”做到“好用且安全”，原生外壳必须补齐 WebView 本身不擅长的部分，并诚实处理两个现状差异：

1. **站主登录态目前存 `sessionStorage`（JWT 24h TTL）**：App 切到后台一般能保持；但进程被系统杀掉后重开可能需要重新登录。计划在 Phase 2 增加 App 安全存储 + 网页端桥接来“保持登录”（24h 内免输密码；不保存明文密码）。
2. **网页端部分功能依赖浏览器能力**：Blob 下载（数据导出、私信备份、私有笔记附件等）、文件选择、麦克风/摄像头（语音通话、扫码）、系统返回键。WebView 不会自动全部可用，需要在 Phase 0 用真机实测，并在 Phase 1–3 做原生桥接/权限处理。后台推送（Web Push / FCM）首版明确不做，放后续单独立项。

---

## 2. 产品目标与用户流程

### 2.1 目标用户流程（完整形态）

1. 首次打开 App → 显示原生「连接海螺节点」页：
   - 节点网址（必填，提示“请填写节点网页地址，比如 `https://hailuo-web-xxx.workers.dev`、旧节点 `https://你的节点.pages.dev` 或自定义域名”）
   - 用户名（必填）
   - 密码（必填，可切换显示/隐藏）
   - 「保持登录」开关（默认开启；说明“仅在本机加密保存登录凭证，不保存密码”）
2. 点击「登录」→ App 校验网址（只允许 HTTPS、规范化 origin）→ 在 WebView 中加载节点网页端 → 自动把用户名/密码交给该节点登录页完成登录（登录仍由网页端自己执行 PBKDF2 和登录请求）。
3. 如果该站主账号开启了两步验证（TOTP）或登录失败：在页面内继续输入 TOTP / 查看错误提示，和网页端完全一致。
4. 登录成功 → 直接进入该节点网页端首页（与网页端一致）。之后所有操作都在 WebView 里的网页端完成。
5. 再次打开 App：
   - 若“保持登录”且会话仍在 24h 有效期内 → 直接回到节点首页；
   - 否则 → 回到节点登录页，用户名预填，输入密码即可；
   - 节点地址和用户名保留在本机最近节点列表里。
6. 在网页端退出登录 / 切换账号 → 同步清除 App 为本节点保存的登录态；如需清除本机该节点全部数据（含本地私信密钥等），原生提供独立确认入口。
7. 在 WebView 已登录根页面按系统返回键 → 触发网页自带「退出」入口（退出确认 → 清登录态/本地缓存 → 回登录页）；加载中 / 加载失败 / 网页登录页回退原生退出到节点输入页；页面内返回则先走网页历史栈。

### 2.2 网页端哪些页面/功能要跑通

页面清单（来自当前 `web/src/pages/`）：首页时间线、发帖、个人主页、关注、好友、群聊、消息、通知、书签、私有记录、注册中心登记、认证、设置、条款页。核心验证功能：

- 时间线加载/滚动、发帖（文字、图片多张、视频 ≤25MB/60s）、个人主页编辑/删帖
- 关注/取关、好友请求、通知、搜索/推荐
- 私信（文字/图片/语音/1:1 语音通话）、群聊
- 设置（主题、语言、数据导出、密码修改、私信备份）、二维码扫码加关注/加好友
- 站主退出登录

---

## 3. 方案选型

| 方案 | 说明 | 优点 | 缺点 | 结论 |
|---|---|---|---|---|
| **A. 原生 Kotlin 外壳 + 系统 WebView（推荐）** | Compose 做节点输入/管理/错误页，WebView 加载节点网页端 | 100% 复用网页端 UI 与更新；WebView 行为完全可控；包体小；安全策略可控；最贴合“与网页端一样” | 需要处理文件选择、权限、Blob 下载等原生桥接；WebRTC/扫码兼容要真机验证 | ✅ 首版采用 |
| B. Capacitor 混合壳 | 同样基于 WebView，通过 Capacitor 插件封装原生能力 | 插件生态成熟；未来更容易做 iOS | 加载“任意远程节点网址”与现有构建期注入模型不完全匹配；多节点、动态切换仍需自定义；底层仍要解决相同 WebView 问题，多一层框架 | 备选（若确定同时做 iOS 再评估） |
| C. TWA（Trusted Web Activity） | 用 Chrome 自定义标签包装 PWA | 实现极简 | 需要每个节点做 Digital Asset Links 验证；一个通用 App 服务任意节点不可行；登录门禁/权限/离线不可控 | ❌ 不采用 |
| D. 原生 Compose 重写全部界面 | 重新实现 Feed/私信/群聊/E2EE 等 | 原生体验最好 | 工程量巨大；界面与网页端永远不同步；私信端到端加密、vault 等要重写，风险极高 | ❌ 不做 |
| E. PWA 安装到桌面 | 浏览器“添加到主屏幕” | 零开发 | 不是独立 APK，无原生首屏三输入、权限/下载/分发不受控 | 只能算免开发的替代体验 |

**决策：采用方案 A。** 网页端是唯一 UI 事实源，App 只做“连接 + 安全容器 + 原生能力补全 + 登录体验”。

---

## 4. 范围边界

### 首版（Phase 0–4）必须包含

- 原生首屏：节点网址 + 用户名 + 密码 + 保持登录开关
- 节点地址校验、规范化、最近节点列表、错误提示页
- WebView 完整配置与安全策略
- 登录自动填充（依赖网页端少量适配；旧节点自动降级为网页登录页）
- 登录态保持（安全存储，24h TTL 内免重登；退登清除）+ 进程被杀后恢复
- 文件选择/拍照（图片、视频）、运行时权限、返回键、外链拦截、剪贴板
- Blob 下载/保存/分享（数据导出、私信备份、附件等）
- 真机回归（核心页面 + 私信/群聊/通话/扫码）
- 签名 release APK + 构建 CI + 安装/发布说明

### 首版明确不做（可后续单独立项）

- ❌ 后台推送通知（FCM / Web Push / 自建推送）。首版只在 App 前台可用；WebView 退到后台后页面轮询可能被系统限制，收消息延迟。需要推送时另做「设备 token 管理 + 发送端 + 隐私评审」，涉及 Worker A/B 新接口。
- ❌ 后台常驻保活、自启动/电池白名单引导（不强制，避免违反商店政策与耗电）
- ❌ 官方账号体系、云端同步节点列表
- ❌ 除 Android 外的平台（iOS/桌面）
- ❌ 在 App 内加入广告、统计、设备指纹、第三方 SDK
- ❌ 绕过 HTTPS 证书错误、允许自签证书或明文 HTTP（仅 debug 构建允许 `localhost`/`10.0.2.2` 本地联调）

---

## 5. 技术架构

```
┌─────────────────────────────────────────────────────────────┐
│ 原生层（Kotlin + Jetpack Compose）                            │
│  NodeSetupScreen（网址/用户名/密码）   NodeListScreen         │
│  WebScreen（全屏 WebView + 错误覆盖层 + 权限解释弹窗）          │
│  NodeStore（节点/用户名/偏好）  SessionVault（Keystore 加密）   │
├─────────────────────────────────────────────────────────────┤
│ Android System WebView（唯一 UI 渲染层）                      │
│  ├─ 加载 https://<节点网页地址>/（Astro/Preact 网页端）        │
│  ├─ WebViewClient：origin 约束、外链拦截、错误处理              │
│  ├─ WebChromeClient：文件选择、JS 对话框、权限、全屏视频        │
│  └─ AppBridge（仅当前节点 origin，能力探测 + 版本号）            │
│       ├─ 登录/会话桥接（自动填充、存/取/清 JWT）                 │
│       ├─ Blob 保存/分享桥接                                    │
│       └─ 未来：推送、原生分享                                   │
├─────────────────────────────────────────────────────────────┤
│ 现有网页端（不重写 UI）                                        │
│  SiteAuthGate / LoginScreen / Timeline / Messages / ...      │
│  同源请求：Pages Functions / Owner Gateway → Worker A         │
│  公开读：按现有网页契约访问 Worker B（经页面既有链路/代理）       │
└─────────────────────────────────────────────────────────────┘
```

**关键原则：**

- App 不直连 Worker A，也不把 Worker A 地址写进 App；节点网页端地址是唯一输入。
- App 不实现另一套业务接口；所有读写走页面同源请求。
- App 原生与网页端通过**能力探测 + 版本化桥接**通信；网页端未升级时 App 自动降级，不白屏、不阻断基础使用。
- 登录必须由页面上下文执行（PBKDF2 在浏览器端、`loginOwner` 还负责 vault/私信密钥初始化）；App 不自己调 `/auth/login` 拿 JWT，避免破坏私信/保险箱初始化。

---

## 6. 核心专项设计

### 6.1 节点地址校验

- 输入含义：**节点网页端地址**（如 `https://hailuo-web-xxx.workers.dev`、旧节点 `https://xxx.pages.dev`、`https://your-domain.example`），不是 Worker A/B 地址。首屏和错误页用清晰中文说明并给出示例。
- 规范化：去首尾空白；缺协议时自动补 `https://`；规范化大小写域名；去掉末尾 `/`；拒绝带用户名密码的 URL；含路径/query/hash 时提示并规范到站点根 origin（首版只支持站点根，避免路径型反代带来 origin 判断歧义）。
- 仅允许 `https://`；debug 构建可额外允许 `http://localhost` / `10.0.2.2` 供本地联调，release 构建关闭。
- 可达性预检：短超时（约 5s）GET 节点首页或公开部署信息（如 `/deploy-env.json`，Phase 0 实测确认）；禁止跟随跨域重定向；非 2xx / 超时 / TLS 错误给出中文提示（“无法访问该节点”“地址可能是 Worker 地址，请填写节点网页地址”等）。不做用户名枚举探测；最终仍以网页端登录页呈现为准。
- 最近节点列表存本机（DataStore），只存 origin、显示用 host、最近用户名；不存密码。

### 6.2 登录流程

1. 首屏收集节点网址、用户名、密码、保持登录。密码只保存在内存中的 ViewModel 状态，**不写 DataStore、不写日志、不进 Intent extras、不参与进程重建恢复**。进程被杀后重开要求重新输入密码（或已保存的有效 JWT 免密）。
2. 加载节点网页端；网页端 `SiteAuthGate` 显示登录页。
3. App 通过受控注入把登录凭据交给网页端登录页：网页端新增一个仅在检测到 App 桥接能力时才启用的入口（例如 `window.__hailuoApp.receiveLogin({ username, password })`，Phase 2 定稿），由网页端自己调用现有 `handleSubmit` / `loginOwner`（PBKDF2、vault、DM hydrate 等原流程全部保留）；接收后立即清空内存中的密码字段。
4. 不依赖外部 DOM 选择器硬编码；不直接 `document.querySelector('input[type=password]')` 填值（网页改版易碎）。
5. TOTP：网页端检测到 `TOTP_REQUIRED` 时仍显示页面内 TOTP / 恢复码输入，用户继续在 WebView 操作。App 不需要理解 TOTP 协议。
6. 错误（密码错误、锁定 `LOGIN_LOCKED` 等）：显示网页端原有错误提示；App 不重复解释。
7. 旧节点网页端（没有 App 桥接）：自动降级——仅加载节点登录页，由用户在页面内输入凭据；App 可提示“当前节点网页端版本较旧，请在页面内登录”。是否强制最低网页端版本由 Phase 2 决定。
8. 登录成功后清理内存里的密码，并在用户开启「保持登录」时把 JWT 交给原生安全存储（见 6.3）。

### 6.3 登录态保持

- **现状事实**：站主 JWT 存 `sessionStorage`，TTL 24h；`tryRestoreOwnerSession` 会向节点校验 `getMe`，401 则清掉。网页端切页/刷新保留，关闭标签会话丢失；WebView 进程被杀后也会丢失。
- **目标体验**：开启「保持登录」时，在 JWT 有效期内（最长 24h）重开 App 无需再输密码；退出登录立即清除。
- **设计**：
  - 登录成功后，网页端通过 App 桥接把 JWT 写入原生 `SessionVault`（Android Keystore 生成 AES-GCM 密钥，密文存 SharedPreferences / DataStore；按节点 origin 分 key）。JWT 属短时凭证，不是密码。
  - App 启动加载节点时，通过 `addDocumentStartJavaScript` 或网页端启动时通过桥接 `session.getOwnerJwt` 获取存储的 token（二选一，Phase 2 定稿），写入网页端 `sessionStorage`，再走现有 `tryRestoreOwnerSession` 校验；401 则清原生存储并回到登录页。
  - 网页端退出登录时调用桥接清除原生存储；App 原生“退出并清除本机数据”同时清 WebView 站点数据。
  - **不保存密码**；若后续产品要“超过 24h 免登录”，需要另行设计 Worker A 的会话续期 / refresh token 方案，属于独立安全评审任务，不纳入首版默认范围。
- **热启动/后台**：Activity 在后台不销毁 WebView（配置变化通过 ViewModel + 单 Activity 处理），切回即可继续操作。
- **进程被杀**：恢复节点 origin + 已登录 JWT（若未过期），重新加载网页；不可恢复的页面内状态（未提交草稿、打开的弹窗）按网页端既有本地存储能力处理。

### 6.4 文件选择与上传

- `WebChromeClient.onShowFileChooser` 接管 `<input type=file>`：
  - 支持单文件/多文件（由 `MODE_OPEN_MULTIPLE` / 网页属性决定）、`accept` MIME 过滤（当前网页有 `accept="image/*"`，视频发帖同样走文件选择，Phase 0 确认视频 accept 属性）。
  - 采用系统 Photo Picker（Android 13+ 照片选择器，低版本用兼容库）或 `OpenDocument` 选择图片/视频/任意文件；提供底部选择器「相册/文件/拍照」。
  - 拍照走系统相机 + `FileProvider` 输出到应用缓存目录，返回 content URI。注意：如果 Manifest 声明了 `CAMERA` 权限，调系统相机也需要该权限；不声明则用系统相机 Intent 通常不需此权限（Phase 0 真机确认后二选一，优先不额外声明）。
  - 取消选择必须回调 `filePathCallback.onReceiveValue(null)`，否则 WebView 后续无法再打开文件选择。
- 25MB 视频上传：用 fetch/XHR multipart 由网页端完成；真机测内存与超时，不在 WebView 层拦截。
- 来自网页的 `<input type=file capture>`：按 accept 类型提供拍照/录像入口（可选，首版至少图片）。

### 6.5 Blob 下载、导出与附件

- **现状问题**：网页端有多处 `URL.createObjectURL(blob)` + `<a download>`（数据导出、私信备份 `DmBackupPanel`、私有笔记附件与导出 `PrivateNotes`、节点搬迁导出 `NodeMigratePanel` 等）。WebView 原生不处理 `a[download]` 的 Blob，点击无反应。
- **方案**：网页端统一一个保存助手（如 `saveBlob(fileName, mime, blob)`）：
  - 普通浏览器：沿用现有 `a[download]`；
  - App 环境（检测到桥接能力）：把 Blob 分块（Base64，单块约 256KB，避免 WebMessage 过大）发给原生桥；原生拼装临时文件后弹出系统「保存到… / 分享」面板（SAF `ACTION_CREATE_DOCUMENT` 或 `FileProvider` + `ACTION_SEND`），不需要存储权限。
  - 先枚举全部下载点（Phase 2/3 用窄查询确认），避免漏改；保留现有文件名与类型。
- 普通 HTTP URL 下载：`DownloadListener` 交给系统浏览器/DownloadManager（首版可选；有 Blob 桥后覆盖核心导出场景）。
- 提供原生「清除缓存」只清 HTTP 缓存；不误清 DOM Storage / IndexedDB（里面有私信密钥、保险箱、草稿等本地状态）。如需“清除站点数据”，需强提示并确认。

### 6.6 外链、返回键与系统交互

- **外链**：`shouldOverrideUrlLoading` 判断是否与当前节点同 origin：
  - 同 origin → WebView 内加载；
  - 其他 `https` 外域 → 用 Custom Tabs（不可用则系统浏览器）打开，**不在 WebView 内加载**；
  - `javascript:` / `file:` / `content:` / `intent:` 等 scheme 一律拒绝（`mailto:` / `tel:` 可走系统 Intent，需解析校验）；
  - `target=_blank` / `window.open`：`onCreateWindow` 拦截，同 origin 在主 WebView 打开，外域交给 Custom Tabs。
- **返回键/手势**：`OnBackPressedDispatcher`：
  - 在同源页面历史栈内 → `goBack()`；
  - 在 WebView 已登录根页面 → 触发网页自带「退出」入口（与点击网页右上角「退出」一致：退出确认弹窗 → 清 JWT、原生保持登录会话与本地缓存 → 回登录页）；退出确认弹窗已打开时返回等同取消；
  - 加载中 / 加载失败根页面 → 回节点输入页（与原生「退出 / 返回节点页」一致）；网页登录页点「退出」或按返回直接关闭 App（v1.0.6）；网页无退出入口时同样直接关闭 App；
  - 节点输入页按返回退出 App。
  - 网页内弹窗/灯箱若使用 DOM 覆盖层而非历史栈，返回键可能直接触发根页逻辑；Phase 3 真机逐项验证图片灯箱、群成员抽屉、确认对话框的返回行为。
- **键盘/安全区/深色**：edge-to-edge 适配状态栏/导航栏/IME insets；网页已有暗色模式 `hailuo:theme` 与三态主题，App 原生界面跟随系统深浅色；WebView 背景色与页面 `theme-color` 对齐避免闪白。
- **剪贴板**：测试 `navigator.clipboard.writeText`；不可用时通过桥接兜底（或提示长按复制）。
- **多窗口/全屏视频**：`onShowCustomView` / `onHideCustomView` 处理视频全屏；横屏行为在 Phase 3 真机确认。
- **下拉刷新**：已登录页面在顶部下拉由原生 `SwipeRefreshLayout` 拦截；优先派发 `hailuo:pull-refresh` 让新版网页只重新 `loadFeed` 当前时间线 tab（不整页重载，完成后经 `pullRefreshDone` 收起指示），旧节点/非时间线页面未接管时回退 `webView.reload()`。通过注入 JS 监听 `main.hailuo-main-scroll`、文档与内嵌滚动容器的滚动/触摸位置并上报桥接，页面不在顶部时下拉只滚页面、不误刷新；未登录/加载中/加载失败不启用。

### 6.7 权限与 WebRTC / 扫码

- 权限清单最小化：`INTERNET` 必需；`CAMERA`、`RECORD_AUDIO` 按 Phase 0 实测后决定（仅当 WebView 的 `getUserMedia` / 拍照需要时声明）；不申请存储、通讯录、定位、电话状态、通知（首版不做推送）。
- `WebChromeClient.onPermissionRequest`：仅当请求来源是当前节点 origin 且资源为摄像头/麦克风（或受保护媒体）时响应；先展示原生中文说明，用户同意后调用 `request.grant(resources)`，否则 `request.deny()`。
- 首次权限申请用 Android 运行时权限；被永久拒绝时引导去系统设置；拒绝后页面应能正常收到 denied（网页端已有错误提示）。
- **高风险验证（Phase 0 必须做）**：`getUserMedia` 麦克风在 WebView 是否可采集；WebRTC 1:1 语音通话（信令走现有 DM，ICE/TURN 走现有链路）是否可通；`@zxing/browser` 扫码取摄像头是否可用。若某项不通过：首版降级隐藏/提示“请在浏览器使用”，不要拖垮整个 App 上线。
- 通话音频路由/蓝牙/扬声器/音频焦点：至少验证默认听筒/扬声器切换可用；高级路由放后续。

### 6.8 多节点管理

- 支持保存多个最近节点（origin + 最近用户名），首屏下拉/列表选择；可删除节点记录（仅删 App 记录还是同时清除 WebView 站点数据需明确确认）。
- 同源隔离由 WebView / 浏览器存储按 origin 天然完成（localStorage、IndexedDB、sessionStorage 均按 origin 隔离）；不同节点的会话互不串用。
- 一个时刻只保留一个活动 WebView；切换节点时销毁旧 WebView 或重新加载新 origin，避免页面残留。JWT 只按节点 origin 存取。

---

## 7. 网页端配合改动清单（`hailuo-node-cf/web`）

原则：**普通浏览器行为零变化**；所有 App 适配仅在检测到 App 桥接能力时生效；必须向后兼容旧节点；每项都按 `hailuo-node-cf` 自身规则走契约测试、typecheck、build、部署与进度同步。

| 编号 | 改动 | 目的 | 优先级 | 能否 App 端单独绕开 |
|---|---|---|---|---|
| W1 | `SiteAuthGate`/`LoginScreen` 增加 App 自动填充入口（接收用户名+密码并走现有 `handleSubmit`；登录后清内存） | 实现“原生首屏三输入 → 自动登录” | P0（Phase 2） | 可用 DOM 注入临时替代，但脆弱，不推荐 |
| W2 | `auth.ts` 会话桥接：保持登录时把 JWT 交原生存储、启动时从桥读取并写回 `sessionStorage`、退出时清原生存储 | 进程被杀后免重登（24h 内） | P1（Phase 2） | 难；需网页端参与 |
| W3 | 统一 Blob 保存助手（浏览器 `a[download]` / App 桥接保存或分享），覆盖导出、备份、附件等全部入口 | 让导出/备份在 App 内可用 | P0（Phase 3） | 可在 App 注入脚本拦截，不稳定；推荐网页改 |
| W4 | 手机真机小修（键盘/安全区/灯箱返回/窄屏布局等，按 Phase 3 实测清单） | 保证移动端体验 | 按实测 | 部分可 App 侧调 |
| W5 | 可选：网页内展示“App 能力版本”用于兼容诊断 | 排障 | P2 | 可选 |

不需要改的：Worker A/B 接口与 D1 schema、Owner Gateway 白名单；登录 PBKDF2、vault、DM E2EE 全部逻辑保持原样。App 桥接不得引入新的写层地址暴露面。

---

## 8. 安全与隐私红线

1. **传输**：release 只允许 HTTPS；`network_security_config` 禁明文；`onReceivedSslError` 一律 `cancel()`（含用户证书、过期、主机名不匹配），不提供“继续访问”。
2. **来源约束**：
   - WebView 只加载当前节点 origin + 同源页面；外域只能用系统 Custom Tabs/浏览器。
   - 桥接优先用 `WebViewCompat.addWebMessageListener`（带允许 origin 列表，且校验 `isMainFrame`），不依赖不加校验的 `addJavascriptInterface`；桥接方法必须再次校验当前页面 origin 是否属于当前节点。
   - 关闭 `setAllowFileAccess(false)`、`setAllowFileAccessFromFileURLs(false)`、`setAllowUniversalAccessFromFileURLs(false)`、`setMixedContentMode(MIXED_CONTENT_NEVER_ALLOW)`；release 关闭 `WebContentsDebuggingEnabled`；开启 Safe Browsing（设备支持时）。
3. **桥接最小能力**：只暴露保存文件（文件名/MIME/字节，限制单文件大小与总大小）、会话存取（仅当前节点）、能力查询；**不提供任意 URL 请求、任意路径读写、任意 Intent、读取其它 App 数据、读取剪贴板内容**等能力。文件名做安全清洗（拒绝 `../`、路径分隔符）。
4. **密码**：原生不落盘、不打日志、不进崩溃报告、不进 Intent extras、不随备份导出；登录后立即清内存。原生输入框使用密码键盘类型并禁用自动备份/输入法学习（`importantForAutofill` / `IME_FLAG_NO_PERSONALIZED_LEARNING` 可行时启用）。
5. **日志与崩溃**：release 不输出 WebView URL query、token、密码；不集成第三方统计/崩溃 SDK；若要本地日志默认关闭且脱敏；不读取 ANDROID_ID、IMEI、MAC、序列号等设备标识。
6. **备份**：`android:allowBackup="false"`（或显式排除 WebView 数据与安全存储），防止站点数据/会话进云备份。
7. **防身份关联**：App 不带账号、不上报节点地址与使用数据；不接入广告/分析 SDK；如需自定义 UA，采用统一通用串（如 `HailuoAndroid/<version>`）而不是“机型+唯一 ID”；默认不主动请求手机号/通讯录/定位。权限按需申请，拒绝权限不影响浏览。
8. **应用分发**：签名密钥由项目持有者保管，不入库；release 包开启 R8 时保留桥接相关的 JS 接口/注解规则并实测；APK 发布提供 SHA-256 校验值。
9. **多节点数据**：站点数据按 origin 隔离；切换/删除节点时向用户明确说明会删除哪些本机数据；退出登录同时清原生保存的 JWT。

---

## 9. 工程结构与关键模块

> 版本策略：用安装时 Android Studio 稳定版模板生成工程，锁定模板自带的 AGP / Gradle / Kotlin / Compose 版本并提交 Gradle Wrapper 与 version catalog；不手工猜版本。`minSdk 29`（Android 10，已定，理由见 10.1）、`targetSdk` 取模板当前最新稳定值；**包名（applicationId）已定为 `io.github.tsjworldcode.hailuome`**，应用显示名「海螺」。
>
> **包名（applicationId）说明**：包名是 Android 系统识别 App 的唯一技术标识（惯例为反写域名），影响安装/覆盖升级、数据目录与未来的商店身份；用户看到的名称是 `app_name`「海螺」，与包名无关。本项目没有自有域名，采用**基于 GitHub 账号的命名空间** `io.github.tsjworldcode.hailuome`：`tsjworldcode` 是项目实际控制的 GitHub 身份，`io.github.<用户名>.*` 是开源 Java/Android 项目常用写法，归属清晰且无需买域名。候选 `com.hailuome-node.android` **不合法**（Android 包名每一段必须是合法标识符，不能含连字符 `-`）；去掉连字符的 `com.hailuome.node.android` 虽合法，但不代表自有域名，故不采用。首次发布后再改 `applicationId`，系统会把它当成另一个 App，无法覆盖升级、旧数据无法沿用；因此本次已锁定。

```
hailuome-android/
├─ README.md
├─ docs/
│  ├─ PLAN.md                         # 本文件
│  ├─ webview-capability-report.md    # Phase 0 产出：真机能力实测记录
│  ├─ web-app-bridge.md               # Phase 2 定稿：桥接协议（原生 ↔ 网页）
│  └─ release.md                      # Phase 4 产出：签名/构建/发布说明
├─ gradle/libs.versions.toml
├─ settings.gradle.kts / build.gradle.kts
├─ gradlew / gradlew.bat / gradle/wrapper/
└─ app/
   ├─ build.gradle.kts
   └─ src/main/
      ├─ AndroidManifest.xml
      ├─ java/io/github/tsjworldcode/hailuome/
      │  ├─ MainActivity.kt
      │  ├─ HailuoApp.kt
      │  ├─ ui/setup/NodeSetupScreen.kt / NodeSetupViewModel.kt
      │  ├─ ui/nodes/NodeListScreen.kt
      │  ├─ ui/web/WebScreen.kt / WebViewModel.kt
      │  ├─ ui/theme/Theme.kt
      │  ├─ data/NodeStore.kt           # 最近节点、用户名、偏好（DataStore）
      │  ├─ data/SessionVault.kt        # Keystore AES-GCM 加密存 JWT
      │  ├─ data/WebOrigin.kt           # URL 校验/规范化
      │  ├─ web/HailuoWebViewFactory.kt
      │  ├─ web/OriginPolicy.kt
      │  ├─ web/HailuoWebViewClient.kt
      │  ├─ web/HailuoWebChromeClient.kt
      │  ├─ web/FileChooserHandler.kt
      │  ├─ web/MediaPermissionHandler.kt
      │  ├─ web/WebAppBridge.kt         # WebMessageListener、能力握手、分块传输
      │  ├─ web/BlobDownloadHandler.kt
      │  └─ web/ExternalLinks.kt
      └─ res/ (图标、network_security_config、FileProvider 路径、strings 中文)
```

- 单 Activity + Compose Navigation（节点输入 → Web → 节点列表），WebView 由 `AndroidView` 承载并在 ViewModel 层管理生命周期。
- 原生界面只承担：节点输入、节点列表、加载/错误覆盖层、权限说明弹窗、根返回菜单、关于/缓存清理。**不复制网页的导航/侧栏/设置。**
- 依赖尽量少：Compose、androidx.webkit、DataStore、OkHttp 或内置 `HttpURLConnection` 做预检；不引入 Hilt 等重框架；无需第三方统计/崩溃库。

---

## 10. 开发与测试环境

### 本机探测结果（2026-12-24）

| 项 | 现状 | 需要做 |
|---|---|---|
| Java（JDK） | 未安装 | 安装 Android Studio（自带 JDK）或 JDK 17+ 并配置 `JAVA_HOME` |
| Android SDK | `ANDROID_HOME` / `ANDROID_SDK_ROOT` 为空 | 通过 Android Studio SDK Manager 安装 Platform Tools、Build-Tools、Platform（按模板目标 API） |
| `adb` / 模拟器 | 未安装 | 安装 Platform Tools；创建 AVD 或使用真机 USB 调试 |
| Gradle | 未安装 | 使用 Android Studio 或生成 Gradle Wrapper，不依赖全局 gradle |
| Node / npm | v20.19.5 / 10.8.2（已有） | 用于辅助脚本/校验，不影响 Android 构建 |
| 本机硬件 | Windows 11 Pro；i7-12700K 20 线程；31.7 GB 内存；C 盘剩余约 65 GB；已检测到 `HypervisorPresent=True` | 满足 Android Studio + 模拟器运行条件；Phase 0 确认并开启 Windows Hypervisor Platform（WHPX） |
| 测试节点 | ✅ 已提供：`https://hailuo-web-5da477-67d8947e7678d16c63786f498d09.pages.dev`（2026-12-24 本机访问 HTTP 200，含海螺页面标记） | 还需要测试站主账号（用户名/密码；建议专用测试账号，勿用生产主账号） |
| 真机 | 暂无 | Phase 0–3 先用 Android Studio 模拟器完成软件测试；发布前建议补至少 1 台真机做最终验收 |

### 10.1 最低 Android 版本（已定）：Android 10（minSdk 29）

- **目标**：覆盖当前绝大多数在用安卓手机，同时保证 WebView 仍能收到安全更新（本 App 的整个界面依赖系统 WebView 渲染）。
- **覆盖率**：Google Android Studio 活跃设备分发数据（2026-10，经 heise 汇总）：Android 10 及以上约 **94%**（其中 Android 11 及以上约 88.2%、Android 10 约 5.7%），Android 9 及以下约 **6%**（其中 Android 9 约 3.1%、Android 8.x 约 2.0%、更老约 0.9%）。StatCounter 网页流量口径下新版本占比更高。
- **关键约束**：Chrome / Android System WebView 从 Chrome 139（2025-08）起最低要求 Android 10；Android 8/9 的 WebView 停留在 Chrome 138，不再获得新功能与安全更新。把一个纯 WebView 应用放到停止安全更新的 WebView 上不划算。
- **结论（已确认采用）**：`minSdk 29`（Android 10 及以上）。如确需覆盖 Android 8/9（额外约 6% 极旧设备），可降到 `minSdk 26` 并在首次启动检测 WebView 版本、对过旧 WebView 给出提示；但需接受这些设备无安全更新，默认不推荐。
- **实测补充（2026-12-24）**：Android 10 系统镜像自带 WebView `74.0.3729.185`（2019）无法解析现代 JS，登录页报 `SyntaxError` 不渲染；因此 App 增加 WebView 版本门槛 **主版本 ≥ 100**（`WebViewVersionPolicy`），低于门槛时展示升级提示并阻止连接。Android 10 真机/模拟器需使用更新过的 Android System WebView / Chrome。详见 `docs/WEBVIEW-CAPABILITY-REPORT.md`。
- **例外**：纯血鸿蒙 HarmonyOS NEXT 不再兼容 Android APK，不在本 Android App 覆盖范围内（HarmonyOS 4 及更早的华为设备如基于 Android 10+ 则可正常覆盖）。

### 10.2 无真机时的软件测试方案（Android 模拟器优先）

- **结论**：没有真机也可以开工和完成主体验证。用 Android Studio 自带的 Android Emulator（AVD）即可模拟完整 Android 系统与系统 WebView。
- **模拟器镜像**：
  - 必测下限：Android 10（API 29）——验证 minSdk 边界。
  - 主流测试：Android 15/16（API 35/36，按当时可用镜像）——验证当前大多数新机行为。
  - 镜像选带 Google APIs / Google Play 的系统镜像（WebView 可独立更新，更接近真实手机）。
- **模拟器可覆盖**：App 安装/启动、节点网址输入与校验、网页登录、自动填充（Phase 2 后）、页面渲染与路由、发帖（文字/图片/视频上传；用 `adb push` 或拖拽把素材放进模拟器相册）、文件选择、Blob 保存/分享（SAF 系统面板）、权限弹窗（虚拟摄像头/麦克风）、返回键/手势、深色模式、键盘与安全区、外链跳 Custom Tabs、杀进程重开保持登录（`adb shell am force-stop`）、弱网/断网、多窗口、清缓存；多账号/私信互动可同时开两个模拟器（本机 32GB 内存足够），或一个模拟器 + 桌面浏览器。
- **模拟器覆盖弱、需要真机补验的项**：
  - 语音通话真实音频质量、回声/降噪、蓝牙/听筒切换（模拟器只能验证流程与权限，不验证真实声学与网络）。
  - 扫码（`@zxing/browser` 摄像头实时识别；模拟器虚拟相机不方便呈现指定二维码，可先用“从图片识别”路径验证逻辑，实时扫码待真机）。
  - 国产 ROM（小米/华为/OPPO/vivo 等）上的厂商 WebView 差异、后台杀进程策略、性能/发热/耗电。
  - 系统相机/相册 App 的具体交互差异。
- **不阻塞开工**：Phase 0–3 用模拟器 + 桌面浏览器辅助完成；Phase 4 发布前若能拿到一台真机，用第 12 节清单做一次最终真机冒烟（可后补）。
- **模拟器运行前提**：需要开启硬件虚拟化加速（Windows Hypervisor Platform / WHPX）；本机已检测到 Hypervisor 存在，Phase 0 安装 SDK 时确认并开启，若企业策略/BIOS 限制则改用真机或云端真机。
- **测试素材**：准备测试站主账号；测试图片 2–3 张、≤25MB/60s 的 MP4 短视频；两个测试账号用于私信/群聊；可清空的测试节点（或测试完成后清理测试帖）。

### 安装与验收命令（装完工具链后执行）

```powershell
java -version
adb devices
# 在 Android Studio 中 Sync + 运行，或：
.\gradlew.bat :app:assembleDebug
.\gradlew.bat :app:testDebugUnitTest
```

- 真机（发布前建议补）：至少 1 台物理 Android 手机（条件允许再补 1 台国产 ROM 中端机），开启开发者模式 + USB 调试；记录 Android 版本与 Android System WebView 版本。没有真机时按 10.2 用模拟器先测。
- 测试账号：不要用生产主账号；测试节点最好可随时重部署，测试数据可清。
- 签名：Phase 4 生成 upload/release keystore，由用户保管，不入库；本机与 CI 通过环境变量/CI Secrets 注入。

---

## 11. 分阶段实施计划

> 估算按单人投入、含自测，不含等待外部配合；实际以真机兼容结果浮动。每阶段结束产出一个可安装 APK + 对应验收记录。

### 实施进展（2026-12-24 / 2026-12-25 更新）

- **Phase 0 已完成（2026-12-24）**：工具链（JDK 21 / Gradle 8.14.3 / AGP 8.13.2 / Android SDK 36 / AVD API 36 与 29）已装好；工程骨架可构建，单元测试 9/9；能力与登录后实测见 `docs/WEBVIEW-CAPABILITY-REPORT.md`。
- **Phase 1 初始外壳已验收**：节点输入（HTTPS 校验/规范化/最近节点）、WebView 安全配置与同源/外链拦截、文件选择、麦克风/摄像头权限链路、错误覆盖页、根返回菜单、WebView 版本门槛；Android 16 模拟器完成真实站主登录、核心页面冒烟、文字/图片发帖与删帖、切后台恢复、退出登录。
- **Phase 2 已完成（2026-12-25）**：原生首屏「节点网址 + 用户名 + 密码 + 保持登录」；网页端 `hailuo-node-cf` 提交 `431e9c21`（W1 自动填充 `SiteAuthGate` 一次性消费首屏凭据、W2 `ownerSession`/`auth` 与 Keystore 会话读写清理、W3 `saveBlobAsFile` 统一下载）；原生 `SessionVault`（Android Keystore AES-GCM，按 origin 隔离）、`HailuoAppBridge`（WebMessageListener + 文档开始注入 JWT）、冷启动自动恢复上次节点（`resume_origin` + vault 存在判断）；模拟器验证自动登录、强杀重开免密、错误密码单次报错、退出清会话、关闭保持登录不回灌、旧页面降级。
- **Phase 3 核心已完成（2026-12-25）**：W3 Blob 原生分块保存（128KB/base64，50MB 上限，写入系统 `下载/Hailuo`，后台执行，Toast 提示）实测保存 54 字节测试文件成功；`DmBackupPanel` / `LocalDataPanel` / `PrivateNotes` / `NodeMigratePanel` 5 处全部接入；设置页顶部 Tab 为可横向滚动 chip（非截断缺陷）。
- **Phase 4 已完成（2026-12-25）**：生成仓库外 release keystore（RSA 4096，CN=Hailuo，证书 SHA-256 `c8873b…88cf`，不入库）；`app/build.gradle.kts` 接入签名配置与本机/CI 注入，release 开启 R8 + 资源压缩，`proguard-rules.pro` 保留 `HailuoAppBridge`；签名 release APK `1.0.0 (1)` 约 2.35 MB，`apksigner verify` 通过 v2 签名；Android 16 模拟器安装 release 包实测自动登录、强杀冷启动恢复、设置页「Export JSON」保存到 `下载/Hailuo` 均通过；`:app:lintDebug` 成功、单测 9/9；新增 `.github/workflows/android.yml`（tag 自动签名出包 + `.sha256` + mapping + GitHub Release）与 `docs/release.md`、`docs/PRIVACY.md`。
- **桌面浏览器对照与身份对齐（2026-12-25）**：Windows Chrome headless 同账号在首页 35s 无 DM 报错，进入 `/messages/` 后同样复现 `[dm] … OperationError`（约 38s 177 条）与 `??` 预览 → 确认为测试节点历史私信/DM 身份不匹配，不是 App/WebView 问题；随后在测试节点 `5da477` 与对端 `04c0c5` 分别重新生成私信身份并完成双浏览器双向加密私信收发验收（见 `docs/WEBVIEW-CAPABILITY-REPORT.md` §7.2），历史旧消息按 E2EE 设计不可恢复。
- **待补/转入后续**：真机补验语音采音/通话音频路由、扫码、国产 ROM WebView（暂无真机）；TOTP 真实账号自动填充回归（测试账号未开启 2FA）；如需上架应用商店另行准备合规材料。GitHub 远程仓库（2026-12-26 已设为公开）与 `v1.0.0` tag 出包已完成（见 `docs/release.md`）。

### Phase 0 — 环境与可行性验证（1–2 人天）

**任务**
1. 安装 Android Studio + SDK + 真机/模拟器；跑通模板工程。
2. 创建工程骨架（Compose、单 Activity、空 WebView）。
3. 真机加载真实节点网页（本地调试可临时允许 `http://10.0.2.2` / `localhost`，release 关闭）。
4. 能力探测：官方登录页呈现、登录（含 TOTP 若可用）、核心页面渲染与路由、文件选择、Blob 下载（确认失败现状）、麦克风/摄像头权限与 `getUserMedia`、WebRTC 通话、扫码、剪贴板、返回键、深色模式、时间线滚动、Service Worker 影响。
5. 输出 `docs/webview-capability-report.md`：设备型号/Android 版本/WebView 版本、每项结果、截图或录屏结论、需要原生桥接的清单。

**退出标准**：真机可加载并登录测试节点；Clear 列出浏览器能力在 WebView 的支持情况；确认没有阻塞性架构风险。

### Phase 1 — MVP 可用外壳（4–6 人天）

**任务**
1. 节点输入页：网址校验/规范化、可达性预检、最近节点列表、错误提示。
2. WebView 容器：JS/DOM Storage、Cookie、缩放与字体设置（不缩放系统字体破坏布局需验证）、edge-to-edge/IME、深色背景、加载进度/错误覆盖层（仅主 frame 错误）、重试。
3. 基础交互：返回键/手势、外链拦截（Custom Tabs/系统浏览器）、目标 `_blank`、剪贴板、文件选择（相册/文件/拍照；图片与视频）。
4. 权限处理：CAMERA / RECORD_AUDIO 按 Phase 0 结果声明与按需申请；`onPermissionRequest` 仅当前节点 origin。
5. 应用外壳：名称「海螺」、自适应图标、启动页、原生设置/节点列表、关于页（版本、隐私说明）。
6. `assembleDebug` 出包，按第 12 节基础用例真机自测。

**退出标准**：真机输入节点网址 → 网页登录 → 时间线/发帖/个人页可用；可上传图片；返回键合理；外链不跑进 WebView；无崩溃。**此阶段结束即可给用户内测。**

### Phase 2 — 原生三输入登录 + 登录态 + 多节点（3–5 人天）

**任务**
1. 定稿桥接协议 `docs/web-app-bridge.md`：能力握手、版本号、origin 校验、消息格式、分块上限、错误码、降级规则。
2. 网页端（`hailuo-node-cf/web`）W1：App 自动填充登录；W2：JWT 桥接读取/保存/清除；对应契约测试与 typecheck/build；按该仓五步流程部署。
3. App 侧：首屏三输入 + 保持登录开关；密码仅内存；登录后清密码；TOTP/错误在页面继续；旧节点自动降级。
4. `SessionVault`（Keystore）+ 启动恢复：进程被杀后 24h 内自动回到首页（JWT 有效时）；401 自动回登录页；退出登录清 JWT。
5. 多节点列表/切换/删除；节点数据清理的确认文案。
6. 真机回归：错误密码、锁定提示、TOTP、杀进程重开、退出登录、切节点。

**退出标准**：首屏三输入自动登录成功（新版节点）；旧节点不白屏；杀进程后有效期内免密进入；退出登录后重开必须重新输入；密码不落盘（检查存储/日志）。

### Phase 3 — 完整功能对齐与原生桥接补全（5–8 人天）

**任务**
1. 网页端 W3：统一 Blob 保存助手并替换全部下载点；App 侧分块接收、保存/分享（系统面板），限制大小、校验文件名。
2. 真机全功能回归：私信（文字/图片/语音/语音通话）、群聊、好友请求、通知、关注/扫码、书签、私有记录、设置（主题/语言/数据导出/改密/私信备份）、注册中心登记。
3. 修复 Phase 0/1 暴露的问题：WebRTC/扫码/全屏视频/灯箱返回/键盘遮挡/窄屏布局/长列表滚动/横屏或锁定竖屏决策；如涉及网页端 W4 小修，按 `hailuo-node-cf` 契约测试与部署流程走。
4. 性能与稳定性：首屏加载、长列表、切后台返回、低内存（开发者选项“不保留活动”）恢复、弱网/断网错误提示、清除缓存不影响登录/私信密钥。
5. 安全自测：明文拒绝、证书错误拒绝、外链拦截、桥接 origin 校验、release 关调试、备份排除、日志无敏感信息；整理安全自查记录。

**退出标准**：第 12 节全量验收清单通过（或经用户确认的例外项）；核心功能与网页端一致；无 P0/P1 缺陷。

### Phase 4 — 发布工程化与交付（2–3 人天）

**任务**
1. release 构建：签名配置（keystore 不入库）、R8/混淆规则、资源裁剪、network security config；`assembleRelease` 出包。
2. GitHub Actions：macOS/Linux runner 上 `test` + `lint` + `assembleDebug`；打 tag 时构建签名 release 并上传 GitHub Release（Secrets 注入 keystore 与密码）。
3. 文档：`docs/release.md`（如何构建、签名保管、版本号规则、发布流程、SHA-256）、隐私说明（数据仅本机、无统计 SDK、权限用途）。
4. 真机安装/覆盖升级/卸载测试；把签名 APK 交给用户验收；收集问题清单。
5. 如确需上架应用商店，另评估软著/隐私合规/备案与商店素材，不在本次工期承诺内。

**退出标准**：用户可安装签名 release APK；覆盖升级不丢本地数据；发布说明与隐私说明齐全；GitHub Release 可复现构建。

### Phase 5 — 可选增强（另立项，不纳入首版）

- 后台推送通知：FCM/自建/系统轮询方案对比 → 设备 token 存哪、节点如何发、防追踪与注销机制 → 安全/隐私评审后实施。
- 超过 24h 的持久登录（Worker A 会话续期 / refresh token 设计）。
- 生物识别锁、多账号快速切换、离子分享/桌面快捷方式、离线缓存增强、iOS 客户端。

### 工期汇总

| 阶段 | 估算 | 交付物 |
|---|---|---|
| Phase 0 | 1–2 人天 | 能力验证报告 + 工程骨架 |
| Phase 1 | 4–6 人天 | MVP 可安装 APK |
| Phase 2 | 3–5 人天 | 三输入登录 + 保持登录 + 多节点 |
| Phase 3 | 5–8 人天 | 全功能对齐 + Blob 下载 + 真机回归 |
| Phase 4 | 2–3 人天 | 签名 release APK + CI + 发布文档 |
| **合计** | **15–24 人天** | 首版可发布 |

最小可用内测包在 Phase 0+1 后（约 5–8 人天）即可提供；网页端配合改动（W1–W3）需要与 `hailuo-node-cf` 的测试/部署节奏对齐，可与 App 开发部分并行。

---

## 12. 验收清单

### A. 连接与首屏

- [ ] 合法 HTTPS 节点可正常进入；输入带尾部 `/`、缺协议、大小写域名可规范化
- [ ] `http://`、Worker A/B 风格地址、带账号密码的 URL、带路径/查询的 URL 给出明确中文提示
- [ ] 无法访问/超时/TLS 错误/404 有可重试错误页，不白屏
- [ ] 最近节点可再次进入；删除节点后不再出现在列表
- [ ] 键盘弹出不遮挡输入框；输入框支持密码显示/隐藏；密码不持久化

### B. 登录与登录态

- [ ] 正确用户名/密码自动登录进入首页；错误密码显示页面原有错误
- [ ] 账号锁定（`LOGIN_LOCKED`）提示正常；不绕过频控
- [ ] TOTP 账号：自动填表后页面显示 TOTP 输入，继续后登录成功
- [ ] 开启保持登录：热切后台再回来保持；杀进程重开在 JWT 有效期内自动进入；过期/401 回登录页且清除存储
- [ ] 关闭保持登录：杀进程重开需要重新输入
- [ ] 网页内退出登录后，原生存储的 JWT 被清除；重开必须登录
- [ ] 检查 SharedPreferences/DataStore/日志：无明文密码；JWT 仅密文存储

### C. 核心页面与功能（逐项与网页端对照）

- [ ] 首页时间线加载、滚动加载更多、切换 Tab、深色模式
- [ ] 发帖：文字、保留首行缩进、多图选择/上传/预览/删除、视频选择与上传（≤25MB/60s）
- [ ] 个人主页：本人帖子、编辑/删除、头像/简介修改
- [ ] 关注/黑名单/好友请求/扫码关注
- [ ] 通知页、未读角标（前台轮询）
- [ ] 私信：文字、图片、语音、语音通话（按 Phase 0 结论验收）、备份导出
- [ ] 群聊：列表、消息、图片、成员抽屉、退出群聊
- [ ] 书签、私有记录（附件下载/导出）、搜索/推荐、设置（主题/语言/数据导出/改密）
- [ ] 注册中心登记/认证、条款页
- [ ] 外链（注册中心、外部网站）用系统 Custom Tabs/浏览器打开；不留在 WebView

### D. 系统交互与稳定性

- [ ] 返回键：页面内返回上一页；根页面弹原生菜单；不误退 App
- [ ] 文件选择取消后不会卡死 WebView；重复选择正常
- [ ] 相机拍照、相册/文件选择 multipart 上传正常
- [ ] 全屏视频可进入/退出；横竖屏（若支持）不丢登录态
- [ ] 图片灯箱、确认对话框打开时返回键行为正确
- [ ] 弱网/断网/恢复网络有合理提示与重试
- [ ] 切后台 10 分钟回来页面状态保持；开发者选项“不保留活动”下可正确恢复登录
- [ ] 清除 HTTP 缓存后已登录状态、私信密钥、草稿不丢失（除非用户显式清除站点数据）

### E. 安全与隐私

- [ ] 明文 HTTP（release）不可用；自签/过期/主机不匹配证书直接拒绝且无“继续”入口
- [ ] 外部站点无法调用原生桥接；`javascript:`/`file:`/`intent:` 导航被拒
- [ ] 桥接分块/文件名校验通过，无路径穿越；超大下载被拒有提示
- [ ] release 包 WebView 调试关闭；日志/崩溃输出无 token/密码/敏感 query
- [ ] `allowBackup=false` 生效；Manifest 权限仅 INTERNET + 按需 CAMERA/RECORD_AUDIO
- [ ] 无第三方统计/广告/设备标识读取

### F. 发布与回归

- [ ] `assembleRelease` 签名包可安装、可覆盖升级、卸载重装干净
- [ ] 若改动 `hailuo-node-cf/web`：`npm run typecheck --workspace=web`、`npm run build --workspace=web` 与相关契约测试全绿，部署后普通浏览器回归无变化
- [ ] 至少 2 台真机（不同 Android 版本/ROM）完成 A–E 冒烟

---

## 13. 风险与应对

| 风险 | 可能性 | 影响 | 应对 |
|---|---|---|---|
| 登录态存 `sessionStorage`，杀进程后丢登录 | 高 | 中 | Phase 2 安全存储 + 网页桥接；24h TTL 内免密；更长会话另立项 |
| Blob 下载在 WebView 中失效（导出/备份/附件） | 高 | 中 | W3 统一保存助手 + 原生保存/分享；Phase 0 先确认失败点 |
| WebRTC 语音通话/麦克风、扫码在部分 WebView 不兼容 | 中 | 高 | Phase 0 用真机优先验证；不通过则该入口降级提示用浏览器，不阻断其它功能上线 |
| 国产 ROM/旧 WebView 版本碎片化 | 中 | 中 | `minSdk 29`（Android 10，覆盖约 94% 活跃设备）；检测 WebView 版本与特性；Phase 0–3 用多版本模拟器，发布前条件允许时补真机；Phase 0 记录最低可用版本 |
| 手机端网页布局/键盘/灯箱返回问题 | 中 | 中 | Phase 3 真机逐页清单回归；W4 最小修复并走 web 契约测试 |
| 旧节点网页端没有 App 桥接 | 中 | 中 | 桥接能力探测 + 降级到页面登录；文档说明 App 自动填充依赖较新网页端 |
| 桥接暴露面被恶意页面利用 | 低 | 高 | WebMessageListener + origin allowlist + 最小能力 + 无任意文件/URL/Intent 接口；安全自查 |
| 用户误以为有后台消息推送 | 中 | 中 | 首版发布说明/首次引导明确“仅前台可用”；P2 再评估推送 |
| 手机丢失/共用设备泄露登录 | 中 | 中 | 不存密码；JWT 用 Keystore 加密；退出清数据；可选后续生物识别 |
| 应用分发/商店合规成本 | 低 | 中 | 首版 GitHub Release 直装 APK；上架另议 |
| 测试账号风险 | 低 | 中 | 准备专用测试节点/账号；勿用生产主账号 |

---

## 14. 决策记录（已确认 + 待确认）

| # | 决策 | 当前决定 | 状态 |
|---|---|---|---|
| 1 | 项目名 / 包名 / 显示名 | `hailuome-android`（2027-01-01 由 `hailuo-android` 更名）/ `io.github.tsjworldcode.hailuome` / 「海螺」；`com.hailuome-node.android` 含连字符不合法，不采用 | ✅ 已定（采用推荐） |
| 2 | 是否只做 Android | 首版只做 Android | 待确认（按默认执行） |
| 3 | 最低 Android 版本 | Android 10（minSdk 29），覆盖约 94% 活跃设备 | ✅ 已定 |
| 4 | 是否允许改 `hailuo-node-cf/web` 做 W1–W3 | 允许（少量、向后兼容改动）；不允许则自动填充/持久登录/Blob 下载只能降级 | ✅ 已确认允许 |
| 5 | 登录态保持时长 | 24h 内有效（不存密码）；更长需另立项 | 待确认（按默认执行） |
| 6 | 后台推送是否首版必须 | 否，放 Phase 5 | 待确认（按默认执行） |
| 7 | 分发方式 | GitHub Release APK 直装 | 待确认（按默认执行） |
| 8 | 首屏是否必须“三输入自动登录” | 是（Phase 2 完成；Phase 1 先出网页登录内测包） | 待确认（按默认执行） |
| 9 | 测试节点与真机 | 测试节点 `https://hailuo-web-5da477-67d8947e7678d16c63786f498d09.pages.dev` 可达且登录/写操作/退出实测通过；暂无真机，Phase 0–3 用 Android 模拟器，发布前条件允许再补真机 | ✅ 已解决（凭证已确认；模拟器实测通过） |

---

## 15. 事实依据（已核对，2026-12-24）

- `hailuo-node-cf/web/src/components/SiteAuthGate.tsx`：整站登录门禁；登录页仅用户名 + 密码（第二步支持 TOTP）；登录成功后进入网页端主体。
- `hailuo-node-cf/web/src/lib/ownerSession.ts`：`loginOwner` 在页面内执行 `buildLoginPasswordHash`（PBKDF2 参数来自节点 `/auth/login-params?username=`）、`ensureVault`、私信/私有记录密钥 hydrate；`tryRestoreOwnerSession` 用当前 JWT 调 `getMe` 校验，401 清 JWT。
- `hailuo-node-cf/web/src/lib/auth.ts`：站主 JWT 存 `sessionStorage`（键 `hailuo:owner-jwt`），配合 Worker A 24h TTL；粉丝 Token 默认 `sessionStorage`，可选记住 24h。
- `hailuo-node-cf/web/src/lib/ownerPassword.ts`：`GET /auth/login-params?username=`、`GET /auth/password-params`；PBKDF2 在浏览器端。
- `hailuo-node-cf/web/public/manifest.json`：PWA manifest（name「海螺节点」、standalone、theme_color `#3b5bdb`）；`sw.js`：同源静态缓存、离线页、按 origin/Authorization 绕过缓存。
- `hailuo-node-cf/web/src/components/DmBackupPanel.tsx`、`PrivateNotes.tsx`、`NodeMigratePanel.tsx` 等：存在 `URL.createObjectURL(blob)` + `a.download` 的 Blob 下载点（Phase 3 将穷举）。
- `hailuo-node-cf/web/src/components/`：文件选择 `accept="image/*"`（发帖、私信、群聊、头像、扫码选图）；`QrScannerPanel` 使用 `@zxing/browser`；消息/群聊含语音与通话能力。
- `hailuo-node-cf/web/src/pages/` 页面清单：`index`、`composer`、`profile`、`follows`、`friends`、`groups`、`messages`、`notifications`、`bookmarks`、`notes`、`register`、`certify`、`settings`、`terms`。
- `hailuo-node-cf/web/AGENTS.md`：写层经 Pages Functions / Owner Gateway 同源代理到 Worker A，浏览器不直连 Worker A；公开读走 Worker B；密码 PBKDF2 在浏览器端。
- 本机环境探测（2026-12-24）：`java`、`gradle`、`adb` 不存在；`ANDROID_HOME`、`ANDROID_SDK_ROOT` 为空；`Android Studio` 未安装；Node v20.19.5 / npm 10.8.2；Windows 11 Pro、i7-12700K（20 线程）、31.7 GB 内存、C 盘剩余约 65 GB、`HypervisorPresent=True`；`dl.google.com` 与 `services.gradle.org` 可达（HTTP 200）。
- 测试节点探测（2026-12-24）：`https://hailuo-web-5da477-67d8947e7678d16c63786f498d09.pages.dev/` 返回 HTTP 200（HTML，含海螺页面标记）。P2W 迁移后 Web 入口将改为 Web Worker（`*.workers.dev` 或自定义域名），待 M6 灰度后补新地址探测记录；旧 `*.pages.dev` 保留回滚，见 `docs/RELEASE-NOTES-web-worker-migration-draft.md`。
- Android 版本份额（2026-10 Android Studio 活跃设备，heise 汇总）与 Chrome/WebView 支持底线（Chrome 139 起要求 Android 10+，Chrome 138 为 Android 8/9 最后版本，2025-08 公告）：用于支撑 10.1 的 `minSdk 29` 决定。
- 实施期实测（2026-12-24）：JDK 21.0.13.1 / Gradle 8.14.3 / AGP 8.13.2 / compileSdk 36 / build-tools 36.0.0 构建通过；`hailuo_api36`（Android 16，WebView 133.0.6943.137）加载节点登录页成功；`hailuo_api29`（Android 10，WebView 74.0.3729.185）因 `SyntaxError: Unexpected token .` 无法水合，已加 WebView ≥ 100 门槛；详见 `docs/WEBVIEW-CAPABILITY-REPORT.md`。

---

## 16. 变更记录

| 版本 | 日期 | 变更 |
|---|---|---|
| v1.0 | 2026-12-24 | 首版规划：可行性结论、路线选型、架构、专项设计、网页端配合清单、安全红线、工程结构、环境、五阶段计划与估算、验收清单、风险、待拍板项 |
| v1.1 | 2026-12-24 | 补充包名（applicationId）含义与命名建议；最低版本建议由 Android 8.0（minSdk 26）改为 Android 10（minSdk 29），并写入版本份额与 WebView 支持依据（§10.1） |
| v1.2 | 2026-12-24 | 锁定包名 `io.github.tsjworldcode.hailuome`（说明 `com.hailuome-node.android` 连字符不合法）；确认 minSdk 29；登记测试节点并验证可达；新增 §10.2 无真机时的模拟器软件测试方案；本机硬件/虚拟化探测结果入档 |
| v1.3 | 2026-12-24 | 开工记录：工具链与工程骨架落地、模拟器能力实测报告入档（`docs/WEBVIEW-CAPABILITY-REPORT.md`）；新增 WebView 主版本 ≥ 100 门槛；确认允许修改 `hailuo-node-cf/web`；记录测试账号登录返回 AUTH_INVALID 与模拟器音频限制 |
| v1.4 | 2026-12-24 | 登录后续测：确认凭证后登录成功；完成首页/个人主页/关注/记录/消息/群聊/通知/注册/设置冒烟及文字与图片发帖、删帖、切后台恢复、退出登录；记录历史私信解密失败、模拟器加载较慢、设置页窄屏 tab 截断；Phase 0 完成、Phase 1 初始外壳验收 |
| v1.5 | 2026-12-25 | Phase 2/3 落地：原生首屏三输入 + 保持登录、Keystore 会话库、`HailuoAppBridge`（W1/W2/W3）、冷启动免密恢复与 document-start JWT 注入；网页端 `431e9c21` 并部署测试节点；Blob 原生分块保存接入 4 组件 5 入口并实测写入 `下载/Hailuo`；模拟器回归通过；设置页 tab 更正为横向可滚动 |
| v1.6 | 2026-12-25 | Phase 4 完成：release 签名密钥（仓库外）、R8 + 资源压缩与桥接保留规则、`1.0.0 (1)` 签名包与 `apksigner` 验证、R8 下模拟器自动登录/冷启动恢复/设置页真实导出通过；GitHub Actions 工作流与 `docs/release.md`、`docs/PRIVACY.md`；桌面 Chrome 对照确认历史私信解密报错为测试节点旧 DM 身份问题，非 App 问题 |
| v1.7 | 2026-12-25 | 测试节点私信身份对齐与加密收发回归：本地 `5da477` 与对端 `04c0c5` 重新生成并备份私信身份（`dm_pubkey` 轮换且服务端包装公钥/资料公钥一致）；两个独立浏览器会话双向发送新消息均以明文收发成功，无 legacy/入站解密警告，列表预览恢复正常；历史旧身份消息按 E2EE 设计不可恢复 |
| v1.8 | 2026-12-25 | 真机反馈修复（App v1.0.1 / `2`）：① App 图标改为与网页端 `/icon-512.svg` 同源的蓝紫渐变圆底 + 白色海螺螺旋；② 新增 `NodeLoadingOverlay`，WebView 绘制出可见登录页/导航前展示品牌加载页（图标、阶段文案、进度、时间线骨架），消除登录白板；③ 网页端窄屏隐藏 LeftNav，恢复顶部 NavBar + 底部 MobileBottomNav（8 个 Tab 流式布局），时间线全宽；已部署测试节点 Pages `1.1.26122514.13` 并在 360×760 Playwright 与 Android 16 模拟器 release 包实测 |
| v1.9 | 2026-12-25 | 二次真机反馈修复（App v1.0.2 / `3`）：① 网页端 `SiteAuthGate` 暴露 `data-hailuo-auth-phase` / `data-hailuo-login-pending`，bootstrap 期间统一报告 `checking`，修复 SSR 初始 `authed` 导致 App 加载页提前揭开网页登录页的问题；② `WebScreen` 自动登录流程保持 `NodeLoadingOverlay` 直至 `authed`（仅错误/TOTP 才揭示网页登录页并显示左上角原生退出胶囊），旧节点 10s 回退兼容；③ 重做 `NodeSetupScreen`（品牌图标、卡片式输入、主按钮、顶部退出）并在加载页/自动登录网页页补齐退出入口；测试节点 Pages `1.1.26122515.22`，模拟器 release/debug 实测通过 |
| v2.0 | 2026-12-25 | 登录流程重构（App v1.0.3 / `4`）：① 原生首屏只保留节点网址 + 最近节点 + 退出；用户名/密码/TOTP 只在节点网页登录页输入一次；App 不保存密码；② 停用新版 W1 自动填充（旧网页 W1 调用返回 null 兼容降级）；③ 网页登录页新增 App 内「保持登录 24 小时」开关（`rememberLoginChoice` 特性），`HailuoAppBridge` 用 SharedPreferences 持久化偏好并决定是否写入 Keystore JWT；④ 网页登录页窄屏品牌卡片打磨（隐藏移动端部署状态、圆角主按钮、紧凑间距）并在网页登录页左上角提供原生退出胶囊；测试节点 Pages `1.1.26122515.22`，模拟器实测登录一次 / 强杀恢复 / 关闭保持登录回首屏 |
| v2.1 | 2026-12-26 | 首屏界面统一（App v1.0.4 / `5`）：按用户反馈去掉独立白卡首屏，`NodeSetupScreen` 改用与 `NodeLoadingOverlay` 同源的蓝紫渐变 + 大号海螺图标 + 居中标题 + 品牌卡片布局，卡片内放节点地址输入与「进入节点登录」按钮，保留最近节点与右上角退出；加载页与首屏无缝衔接，模拟器验证通过 |
| v2.2 | 2026-12-26 | 根页面返回键改为退出登录：登录后首页按系统返回键不再弹「海螺节点」原生菜单，而是触发网页自带「退出」入口（复用退出确认弹窗、清 JWT/保持登录会话/本地缓存并回登录页）；退出确认弹窗已打开时再按返回等同取消；加载中/加载失败/网页登录页按返回回节点输入页；`:app:testDebugUnitTest` 与 `:app:assembleDebug` 通过 |
| v2.3 | 2026-12-26 | 仓库公开与生态互链：`tsjworldcode/hailuo-android` 由私有改为公开（公开前已确认仓库无签名密钥/Token/密码入库）；`hailuome` 中英文 README 首部增加官方安卓客户端 `hailuo-android` 链接；本仓库 README/PLAN 同步公开状态 |
| v2.4 | 2026-12-26 | 开源许可与仓库展示：新增 `LICENSE`（AGPL-3.0-only，与 `hailuome` / `hailuo-node-cf` 一致）并在 README 增加「许可」说明；GitHub 仓库补全项目简介与 Topics（`android`、`kotlin`、`jetpack-compose`、`webview`、`hailuo` 等） |
| v2.5 | 2026-12-26 | 双授权与下载入口：参照 `hailuome` 新增 `COMMERCIAL_LICENSE.md` 与 `NOTICE`，README 许可章节明确 AGPL-3.0-only + 商业授权双授权；README 顶部增加 License / Latest Release / APK Download 徽章与最新 Release APK 下载入口 |
| v2.6 | 2026-12-26 | 发布 App v1.0.5（`versionCode 6`）：包含根页面返回键改为退出登录；本机 `:app:testDebugUnitTest`、`:app:lintDebug`、`:app:assembleRelease` 通过，release 包 2,441,080 字节、`apksigner` 验证通过；推送 `v1.0.5` tag 触发 Actions 出包 |
| v2.7 | 2026-12-26 | 发布 App v1.0.6（`versionCode 7`）：网页登录页的原生「退出」按钮与系统返回键改为直接关闭 App（不再回节点输入页）；本机单测、lint、release 构建通过（2,441,080 字节）；推送 `v1.0.6` tag 触发 Actions 出包 |
| v2.8 | 2026-12-27 | 发布 App v1.0.7（`versionCode 8`）：新增原生下拉刷新（`SwipeRefreshLayout` + 注入 JS 滚动位置跟踪 + 桥接 `pageScrollTop` 单向上报），登录后在时间线顶部下拉 reload 刷新时间线，未在顶部不误触发；本机单测、lint、release 构建通过（2,457,765 字节）；推送 `v1.0.7` tag 触发 Actions 出包 |
| v2.9 | 2026-12-27 | 发布 App v1.0.8（`versionCode 9`）：下拉刷新优先走网页页内刷新事件 `hailuo:pull-refresh`（网页只重新 `loadFeed` 当前 tab，完成经 `pullRefreshDone` 通知原生收起指示），旧节点/非时间线页面回退 `webView.reload()`；本机单测、lint、release 构建通过（2,457,761 字节）；推送 `v1.0.8` tag 触发 Actions 出包 |
| v2.10 | 2026-12-27 | 发布 App v1.0.9（`versionCode 10`）：修复 App 内视频卡片无法播放——WebView 仅拦截主框架外链，iframe 子框架留在 App 内加载，并允许点击后媒体自动播放；本机单测、lint、release 构建通过（2,457,761 字节）；推送 `v1.0.9` tag 触发 Actions 出包 |
| v2.11 | 2026-12-28 | 发布 App v1.0.10（`versionCode 11`）：网页登录页返回改为回到节点地址输入页；修复退出后重开白屏（渲染进程崩溃自动重建 WebView、退出取消轮询、冷启动品牌加载页）；本机单测、lint、release 构建通过（2,457,765 字节）；推送 `v1.0.10` tag 触发 Actions 出包 |
| v2.12 | 2026-12-30 | 准备 App v1.0.11（`versionCode 12`）：App 内帖子图片灯箱支持双指放大缩小与上下/左右平移——注入样式补 `touch-action:none`（老节点按结构识别补标记），灯箱打开时上报 `pageScrollTop=false` 让原生下拉刷新让出手势；网页端灯箱同步改为跨手势累积平移并按裁剪框限位；本机单测、lint、release 构建通过（2,457,769 字节），Android 16 模拟器验证拖动/双指/下拉刷新回归，未推送 tag |
| v2.13 | 2027-01-01 | 仓库更名：GitHub 仓库 `tsjworldcode/hailuo-android` 更名为 `tsjworldcode/hailuome-android`（与包名 `io.github.tsjworldcode.hailuome` 及 `hailuome` 仓库命名对齐，旧地址由 GitHub 自动重定向）；同步更新本地 `origin`、README/PLAN/NOTICE/docs 链接、`settings.gradle.kts` 的 `rootProject.name` 及 Actions 制品/附件前缀（v1.0.12 起为 `hailuome-android-<tag>.apk`，历史 Release 附件保持原名）；本地目录 `E:\project\hailuo-android` 暂不改名 |
