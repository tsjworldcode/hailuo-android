# Phase 0 WebView 能力实测报告

| 项目 | 内容 |
|---|---|
| 日期 | 2026-12-24 |
| 环境 | Windows 11 Pro · JDK 21.0.13.1 · Gradle 8.14.3 · AGP 8.13.2 · Kotlin 2.3.21 |
| Android 配置 | compileSdk 36 / targetSdk 36 / minSdk 29（Android 10） |
| 工程 | `hailuome-android`（包名 `io.github.tsjworldcode.hailuome`） |
| 测试节点 | `https://hailuo-web-5da477-67d8947e7678d16c63786f498d09.pages.dev`（HTTP 200，`/deploy-env.json` 200，`/auth/login-params` 200） |
| 测试方式 | 纯软件：Android Emulator（AVD），无真机 |
| 本版更新 | 2026-12-24 续测：使用确认后的测试凭证完成站主登录与登录后核心页面/写操作/退出流程验证 |

> 本报告不记录测试账号密码；截图保存在本机临时目录，不提交仓库。

## 1. 本机工具链与模拟器

- 工具链目录：`E:\android-toolchain`（JDK 21、Android SDK cmdline-tools、Gradle 8.14.3、AVD）。
- 模拟器加速：`emulator -accel-check` 返回 `WHPX(10.0.26300) is installed and usable.`，可用硬件加速。
- AVD：
  - `hailuo_api36`：Android 16（API 36），1080×2400，系统 WebView `133.0.6943.137`。
  - `hailuo_api29`：Android 10（API 29），1080×2220，系统 WebView `74.0.3729.185`（镜像自带旧版本）。
- 工程验证：`.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug` 成功；单元测试 9/9 通过；debug APK 可安装并在两个模拟器启动。

## 2. 测试结果矩阵

| 能力 | 结果 | 结论 / 证据 |
|---|---|---|
| 首页初始 UI（节点输入、最近节点、隐私说明） | ✅ 通过 | Compose 页面渲染正常；修正了 Android 15+ 强制 edge-to-edge 导致的 WebView 与状态栏重叠（改为 `safeDrawing` insets padding） |
| 真实节点登录页加载 | ✅ 通过（API 36） | WebView 133 正常渲染节点登录门禁（HailuoMe 登录卡、部署状态栏、语言切换）；无 console 致命错误 |
| 节点地址无协议自动补 `https://`、仅 HTTPS、规范化根 origin | ✅ 通过 | 纯 Kotlin 单元测试 9/9（含拒绝 `http://`、内嵌账号密码、忽略路径等） |
| 文件选择 `<input type=file accept="image/*,video/*" multiple>` | ✅ 通过 | 打开系统 Photo Picker；取消后可再次打开；选中测试图片后页面收到 `image/png`、147284 bytes |
| localStorage / sessionStorage / IndexedDB | ✅ 通过 | 测试页实测三者读写成功（`IndexedDB=ok`） |
| 同源导航与返回键 | ✅ 通过 | 同源第二页留在 WebView 内；系统返回键回到上一页；已登录根页面返回改为触发网页「退出」入口（v1.0.4 后调整，见 §13） |
| 外部链接 | ✅ 通过 | `target="_blank"` 外链被 `shouldOverrideUrlLoading` 拦截并交给系统 Chrome；App 内 WebView 不加载外域 |
| 麦克风运行时权限 / `onPermissionRequest` | ✅ 权限链路通过 | `getUserMedia({audio:true})` 触发系统「允许海螺录音」权限弹窗；授权后到达音频采集阶段 |
| `getUserMedia` 实际采音 / 语音通话 | ⚠️ 模拟器不可验证 | 权限链路正常，但模拟器返回 `NotReadableError: Could not start audio source`（无可用宿主音频输入；带/不带 `-no-audio` 均如此）；需真机验证真实采音与通话质量 |
| Blob 下载（`a[download]`） | ❌ 按预期失败 | 点击触发后无保存/分享弹窗，`/sdcard/Download` 无文件 → 证实必须在 Phase 3 做 W3 Blob 保存桥（原生保存/分享） |
| 节点站主登录 | ✅ 通过 | 使用确认后的测试凭证登录成功（过程约 20–30s，页面显示 `Logging in...`，期间完成 PBKDF2 + vault/DM 初始化）；首次误用旧凭证的失败已由用户更正凭证后排除 |
| Android 10（API 29）自带 WebView 74 | ❌ 不兼容 → 已加防护 | WebView 74 报 `Uncaught SyntaxError: Unexpected token .` / `?.`，登录门禁无法水合，只剩静态壳；已新增 `WebViewVersionPolicy`（要求 WebView 主版本 ≥ 100），在 API 29 模拟器实测显示「系统 WebView 版本过旧」提示页并阻止连接 |

## 3. 登录后实测（2026-12-24 续测）

> 模拟器为 Android 16 / WebView 133；每条路由首次打开约需等待 10–12 秒（首次登录约 20–30 秒）。所有写操作测试帖均已删除，测试节点无遗留测试数据。

| 场景 | 结果 | 说明 |
|---|---|---|
| 首页时间线 | ✅ | 登录后进入 Home：左侧导航、顶部 tab、发帖框、Feed 内容、链接预览与新闻配图（Worker B 媒体）正常渲染 |
| 个人主页 | ✅ | 头像、昵称、handle、关注数、加入时间、邮箱、节点地址、QR 入口与本人帖子列表（Edit/Delete 按钮）正常 |
| 关注管理 | ✅ | Following management、好友请求、添加关注表单、扫码入口（Scan image QR / Scan screen QR / Open camera scan）正常渲染 |
| 记录（私有记录） | ✅ | Notes 列表、附件提示、输入框渲染正常；历史一条记录内容显示为 `?`（见问题 2） |
| 消息（私信） | ✅ | Messages 好友列表（海螺二号 / 美国海螺）、添加好友入口渲染；历史消息预览出现 `??` 且控制台反复报解密失败（见问题 2） |
| 群聊 | ✅ | Groups 1 total、创建/加入/退出/解散按钮、群条目 `rrr` 渲染正常 |
| 通知 | ✅ | 通知列表含好友请求接受/拒绝按钮、首次接触警示徽标、Mark all read 正常 |
| 注册中心登记 | ✅ | 显示 `Registry enrollment complete`，registry 列表持续加载（未等完整列表） |
| 设置 | ✅ | Account & Security 分组、密码/TOTP 区、外观等 tab 正常加载；窄屏下 tab 横向被截断（见问题 3） |
| 文字发帖 | ✅ | 首页发帖框输入 ASCII 文本并 Post，Feed 立即出现新帖（`now`）；随后在个人主页删除成功（确认弹窗） |
| 图片发帖 | ✅ | 通过 Photo Picker 选择本地图片 → 预览 → 填写文字 → Post；上传成功后 Feed 与个人主页显示配图；随后删除成功 |
| 个人主页删除帖子 | ✅ | 点击 Delete 弹出确认框（显示 post ID），确认后帖子移除 |
| 切后台再回来 | ✅ | Home 键回桌面再打开 App，仍停留在原页面（Profile）并保持登录态 |
| 退出登录 | ✅ | 点击 Log out 弹出确认框；确认后回到登录门禁，用户名保留预填；无崩溃 |
| 强杀进程后重开 | ⚠️ 预期行为 | `am force-stop` 后重新启动回到节点输入页（最近节点保留），再次进入节点回到登录页；证明 `sessionStorage` 登录态不耐进程被杀 → 需要 Phase 2 W2「保持登录」桥接 |
| 路由内状态刷新 | ℹ️ 现有网页行为 | 发帖后个人主页首次打开显示旧列表，返回再进/刷新后出现新帖（SPA 岛状态缓存）；非 WebView 专属问题，Phase 3 移动端体验时一并确认 |

### 续测发现的体验/环境问题

1. **加载速度偏慢**：首次进入节点到登录页约 5–10 秒，登录约 20–30 秒，各路由首次切换约 10–12 秒。需在正常网络/真机上复测，区分模拟器（无 KVM 之外仍有 SwiftShader/网络延迟）与网页自身耗时；若是普遍现象，Phase 3 要做性能排查。
2. **历史加密数据解密失败**：登录后控制台每约 30 秒重复输出 `[dm] inbox/outbox decrypt failed ... reason=OperationError`，笔记页显示 `?`、部分私信预览显示 `??`。原因推测是测试节点经过多次重置/凭证变更，旧 DM 身份/保险箱密钥与当前登录身份不匹配（网页端已知有「重新生成并备份私信身份」恢复路径）。需在桌面浏览器用同一账号对照确认；若浏览器同样报错则不是 App 问题。私信/群聊加密发送需在重新生成/对齐身份后另测。
3. **窄屏设置页 tab 截断**：411dp 宽度下 Setting 顶部 tab（Account & Security / Appearance / Content…）右侧超出屏幕；属于既有网页移动端布局问题，可纳入 Phase 3 的 W4 小修。
4. **登录后 DOM 区域导航确认**：系统返回键在同源页面历史栈内生效；灯箱/抽屉等 DOM 覆盖层的返回行为待测（Phase 3 清单）。
5. **Blob 导出未变**：仍未实现原生桥；设置页数据导出/私信备份等场景需等 Phase 3 W3 后再验。

## 4. 关键发现

1. **Android 10 系统版本本身没问题，但老 WebView 是实际门槛**：`minSdk 29` 正确；然而个别 Android 10 老镜像/老设备自带 WebView 74 这类 2019 年版本，无法解析现代 JS。必须在启动时检查 WebView 版本（已实现，最低主版本 100），并引导用户更新 Android System WebView / Chrome。
2. **Blob 下载确实不可用**：WebView 点击 `<a download href=blob:...>` 无任何反应，下载目录为空；Phase 3 的网页 `saveBlob` 统一入口 + 原生保存/分享桥是必需项。
3. **文件选择与权限链路打通**：系统 Photo Picker 与运行时麦克风权限都能从 WebView 正常唤起；`accept` 过滤已生效（测试页请求 image/video 时打开的是照片选择器）；真实图片发帖上传成功。
4. **模拟器音频是测试盲区**：语音通话/语音条的真实采音必须在真机验证；模拟器只能验证权限与调用链。
5. **edge-to-edge 需要显式处理**：Android 15+ 下 WebView 内容会画到状态栏下面，必须加系统栏 insets；已在 `WebScreen` 与首屏修复。
6. **保持登录必须做 W2**：强杀进程后登录态丢失已实测确认；热切后台正常。

## 5. Phase 0 结论与遗留项

- **已完成**：工具链安装、工程骨架、模拟器双版本（Android 16 / Android 10）跑通、WebView 核心能力实测、insets 修复、WebView 版本门槛与提示页、9 个单元测试、登录成功与登录后核心页面/文字与图片发帖/删帖/退出冒烟、Phase 1 初始外壳。
- **待补**：
  - 真机补验：语音/麦克风真实采集、通话音频路由、扫码（模拟器虚拟相机不适合真实二维码）、国产 ROM WebView 差异、真实性能。
  - Phase 2：按 W1/W2 修改 `hailuo-node-cf/web`（自动填充登录、JWT 桥接），并完成原生首屏三输入 + 保持登录 + 多节点。
  - Phase 3：W3 Blob 保存桥；私信加密数据在桌面浏览器对照；设置页窄屏 tab 等 W4 小修。
  - 相机拍照直出（FileProvider）与系统文件选择器完整性（目前走系统文件选择器/Photo Picker；下一步可加「拍照」入口）。

## 6. 复现步骤（PowerShell）

```powershell
$env:JAVA_HOME = 'E:\android-toolchain\jdk\jdk-21.0.13.1+2'
$env:ANDROID_HOME = 'E:\android-toolchain\sdk'
$env:ANDROID_AVD_HOME = 'E:\android-toolchain\avd'
$env:Path = "$env:JAVA_HOME\bin;$env:ANDROID_HOME\platform-tools;$env:ANDROID_HOME\emulator;$env:Path"

# 构建 + 单元测试
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug --console=plain

# 启动 Android 16 模拟器（后台运行）
emulator.exe -avd hailuo_api36 -no-window -no-audio -no-snapshot -no-boot-anim -gpu swiftshader_indirect

# 安装与启动
adb.exe install -r app\build\outputs\apk\debug\app-debug.apk
adb.exe shell am start -n io.github.tsjworldcode.hailuome/.MainActivity
```

> 说明：`-no-audio` 用于无宿主音频设备的无头环境；语音采音验证时需要去掉该参数并使用有音频设备的真机/环境。

## 7. Phase 2/3 原生桥接实测（2026-12-25）

> 网页端适配已提交 `hailuo-node-cf` 仓库 `431e9c21` 并部署到测试节点 Pages（`site-version` `1.1.26122423.17` → `1.1.26122423.41`，未改 Worker A/B）；安卓端提交见本仓最新 commit。

### 7.1 桥接协议（W1/W2/W3）

- 原生通过 `WebViewCompat.addWebMessageListener` 注册 `window.hailuoAndroidBridge`（仅当前节点 origin 主 frame）；所有消息再校验 `sourceOrigin` / `isMainFrame`，不打印消息内容与凭据日志。
- W1：`consumeInitialLogin` / `discardInitialLogin`。首屏密码只在内存中交付一次，交付后原生立即清空并通知上层清掉 state；网页端 `appAutoFillAttempted` 保证自动提交只做一次。
- W2：登录成功后网页 `saveSession(token)` 交原生 Keystore（AES-GCM，按 origin 隔离）保存（尊重「保持登录」开关）；冷启动原生在 document start 将 JWT 写入 `sessionStorage`（并移除登出后的旧注入），网页恢复会话时仍走 `getMe` 校验，401/登出调 `sessionClear` 清原生存储。
- W3：网页 `saveBlobAsFile()` 在 App 内把 Blob 按 128KB 分块（Base64）发给原生，原生后台线程写入临时文件并落地到系统「下载/Hailuo」；单文件上限 50MB。浏览器保持 `a[download]`。
- 网页端 4 个组件共 5 处下载入口统一改走 `saveBlobAsFile`：`DmBackupPanel`、`LocalDataPanel`、`PrivateNotes`（附件下载 + 导出）、`NodeMigratePanel`。网页契约 `test-site-auth-gate-logic` 39/0、`test:m7-18` 13/0、web typecheck 0 error、build 成功。

### 7.2 安卓模拟器回归结果（Android 16 / WebView 133）

| 场景 | 结果 | 说明 |
|---|---|---|
| 首屏三输入自动登录（保持登录开） | ✅ | 输入节点/用户名/密码点「登录并打开」后直接进入首页，未停留在登录页；约 30 秒（模拟器 PBKDF2/初始化耗时）|
| 强杀进程后冷启动免密恢复 | ✅ | `am force-stop` 后重开直接回到节点首页；发帖框正常可用（见下方时序修复）；无「会话失效」提示 |
| 登录态恢复时序修复 | ✅ | 首版仅靠异步桥接回填时有「门禁已登录但 InlineComposer 显示会话失效」；改为 document-start 注入 JWT 后复测正常 |
| 错误密码 | ✅ | 自动提交一次后在网页登录页显示 `Incorrect username or password...`；无循环重试、无崩溃 |
| 退出登录 | ✅ | 确认弹窗 → 回登录页；强杀后再开回到首屏（原生会话与自动恢复已清）|
| 关闭「保持登录」 | ✅ | 登录成功但强杀重开回到首屏（未保存 JWT）|
| 旧页面降级（无桥接调用） | ✅ | 加载仅含普通页面的本地测试站正常渲染、不崩溃；无自动登录副作用 |
| W3 原生保存文件协议 | ✅ | 测试页 `getCapabilities`（含 `fileSave`）→ `fileSaveBegin/Chunk/Commit` 全部成功；`/sdcard/Download/Hailuo/hailuo-bridge-test.txt` 写入 54 字节且内容一致；系统 Toast「已保存到 下载/Hailuo/…」 |
| TOTP 真实账号自动填充 | ⏳ 未测 | 测试账号未开启 2FA；逻辑沿用原 TOTP 第二步（自动提交收到 `TOTP_REQUIRED` 后页面显示验证码输入，密码保留在内存中供二次提交）|
| 设置页真实导出按钮 UI 点击 | ✅ 通过（release/R8 包） | 路径：Settings → Advanced → Expand → Export JSON；系统提示「已保存到 下载/Hailuo/hailuo-local-data-20261225-0917.json」（665 字节），页面同时显示绿色导出成功提示 |
| 设置页顶部 Tab | ℹ️ 非缺陷 | `SettingsCategoryNav` 移动端为 `overflow-x-auto` 横向滑动 chip，不是截断；可后续视体验优化 |
| 桌面浏览器对照私信解密报错 | ✅ 已对照（非 App 问题） | Windows Chrome headless 同账号登录成功；首页 35s 无 DM 报错；打开 `/messages/` 后同样出现 `[dm] inbox/outbox decrypt failed … reason=OperationError`（约 38s 内 177 条）且预览显示 `??`。确认是测试节点历史私信/DM 身份不匹配（疑似凭证重置后遗留），不是 WebView/App 专属问题 |
| 测试节点私信身份对齐与加密私信收发回归 | ✅ 通过（2026-12-25） | 在测试节点 `5da477`（本地站主）与对端 `04c0c5`（美国海螺 `@hailuo-1c124205`）的「设置 → 内容与隐私 → 私信与隐私」分别执行「重新生成并备份私信身份」：本地 `dm_pubkey` `ff9daa2d…`→`4f4ef022…`，对端 → `44977cbe…`；两节点 `dm_wrapped_identity.public_key_hex` 均与 `users.dm_pubkey` 一致（对端原 `legacy_pending` 消失；对端登录凭证先重置为 v2 校验并验证可登录，不记录密码）。两个独立 Chrome 会话登录后双向收发：本地发送 `验收-A2B-20261225041207`，对端 inbox 解密显示明文并入库；对端回复 `验收-B2A-20261225041207`，本地 inbox 解密显示明文并入库（本地 D1：出站 epoch 4 / 入站 epoch 5）。双方列表预览更新为新消息，无「私信身份密钥不可用」与「收到的消息无法解密」提示；新消息无 `[dm]` 解密警告。本地 3 条旧 epoch 1 历史消息与对端旧消息仍按 E2EE 设计不可恢复，仅余非阻断 console 警告 |

### 7.3 仍需后续处理

- 真机补验：语音采音/通话音频路由、摄像头扫码、国产 ROM WebView（当前无真机）。
- TOTP 真实账号自动填充回归（测试账号未开启 2FA）。
- 测试节点私信身份已对齐并完成双向加密收发回归（见 7.2）；旧身份时期的历史消息因旧私钥丢失按 E2EE 设计不可恢复，保留不删；如需清理历史会话可在网页端「删除聊天记录」由用户显式操作。

## 8. Phase 4 发布工程化与 release/R8 实测（2026-12-25）

- **签名**：已生成 release keystore（RSA 4096 / SHA256withRSA / PKCS12，证书 `CN=Hailuo, OU=Hailuo, O=Hailuo, C=CN`，SHA-256 `c8873bf01d21214b99e6e9b2525839ee889a384a4b95d76d14b1299e6aab88cf`），存放在仓库外 `E:\android-toolchain\keys\`，不入库；`keystore.properties` 已 `.gitignore`。`app/build.gradle.kts` 支持本机 `keystore.properties` 与 CI 环境变量注入签名。
- **R8 / 资源压缩**：release 开启 `isMinifyEnabled = true` + `isShrinkResources = true`；`app/proguard-rules.pro` 保留 `HailuoAppBridge` 及其内部回调。release 构建成功：`app-release.apk` 约 2.35 MB，`apksigner verify` 显示 `Verifies`、v2 签名通过；APK SHA-256 `35cf1e0a914ff9f3ea9130e20d9202ec5328ea73396ac6da736f7e15fcce0451`（本机构建快照）。
- **Lint / 单测**：`:app:lintDebug` 成功；`:app:testDebugUnitTest` 9/9。
- **release APK 模拟器实测（Android 16）**：卸载 debug 后安装签名 release 包 → 首屏三输入自动登录成功进入 Home；`am force-stop` 后冷启动直接恢复 Home 且发帖框正常（证明 R8 下 W1/W2 桥接正常）；进入 Settings → Advanced → Export JSON 成功保存到 `下载/Hailuo`（证明 R8 下 W3 正常）；日志无 FATAL / 未捕获异常。
- **CI / 文档**：新增 `.github/workflows/android.yml`（push/PR 跑单测+lint+debug APK；`v*` tag 解码 Secrets 构建签名 release、生成 `.sha256` 与 `mapping.txt` 并发布 GitHub Release）；新增 `docs/release.md`、`docs/PRIVACY.md`；README/PLAN 同步。本仓库目前尚未配置 GitHub remote，工作流需推送后才实际运行。
- **仍未完成**：真机语音/扫码/国产 ROM 验证；TOTP 真实账号回归；Phase 4 之后如要上架应用商店另评估合规材料。（测试节点私信身份已对齐并完成双向加密私信收发回归，见 §7.2。）

## 9. 真机反馈修复（App v1.0.1，2026-12-25）

真机测试反馈三项问题，均已修复并在 Android 16 模拟器 release 包与 360×760 窄屏浏览器核验：

1. **App 图标改为网站同款**
   - 重写 `res/drawable/ic_launcher_foreground.xml`（使用网页端 `/icon-512.svg` 同源白色海螺螺旋路径），新增 `res/drawable/ic_launcher_background.xml`（`#3B5BDB → #2F4AC9` 蓝紫渐变）与 `res/drawable/ic_hailuo_logo.xml`（品牌加载页图标）。
   - `mipmap-anydpi-v26/ic_launcher.xml`、`ic_launcher_round.xml` 改用渐变背景；模拟器应用列表截图确认蓝底白色海螺图标替换原图标。
2. **登录过程不再白板**
   - `WebScreen.kt` 新增 `pageReady` 与 `PAINT_PROBE_JS` 轮询：`onPageFinished` 后检测 WebView 是否已出现可见登录表单/顶栏/侧栏，首次绘制前显示 `NodeLoadingOverlay`。
   - 加载页参考 Twitter 登录过程：品牌图标、`海螺`、`正在登录你的节点`/`正在打开你的节点`、进度条、时间线骨架与隐私说明；避免出现仅有白底 + 顶部细进度条的空屏。
   - 模拟器实测：点击登录后 0.3s/2s 显示品牌加载页，约 8s 显示网页登录页品牌卡片与 `Logging in...`，约 25s 进入首页；无白板、无崩溃。
3. **窄屏改为顶部 + 底部导航，时间线加宽**
   - 网页端 `LeftNav.astro` 改为 `hidden md:flex`（仅桌面显示）；`Layout.astro` 重新在 `SiteAuthGate` 内渲染 `MobileBottomNav`，窄屏顶部保留 `NavBar`（品牌 logo + 退出），底部为 8 个页面 Tab（首页/发帖/个人主页/关注/消息/群聊/记录/设置）。
   - `MobileBottomNav.astro` 改为 body flex 子项流式布局（`shrink-0`，不再 fixed 覆盖内容），并移除底部重复退出按钮；`Messages.tsx` / `GroupsChat.tsx` 根容器改 `h-full` 适配上下栏高度。
   - 部署测试节点 Pages `1.1.26122515.22`；Playwright 360×760 实测：左侧栏 `display:none`、主栏宽度 360/360、顶栏 57px、底栏 56px；消息页聊天输入框位于底栏上方未被遮挡；Android 模拟器 release 包登录后首页时间线占满屏宽并显示底部导航。
   - 验证：`npm run typecheck --workspace=web` 0 error、`npm run build --workspace=web` 成功；更新时间线/布局相关契约测试通过；Android `:app:testDebugUnitTest`、`:app:assembleDebug`、`:app:assembleRelease` 成功。

## 10. 二次真机反馈修复（App v1.0.2，2026-12-25）

用户反馈：原生首屏已输入用户名密码后仍进入网页登录页「登录中…」、该页与原生首屏都没有退出按钮、原生首屏观感不佳。

1. **为什么还会看到网页登录页（根因与修复）**
   - `SiteAuthGate` 原先在 SSR/首帧临时返回 `authed`（等待客户端 bootstrap 复验），且 App 首次探测在 hydration 前走旧节点兜底；导致 `WebScreen` 提前把 `pageReady=true` 揭开网页登录表单（此时 web 正在 PBKDF2 自动提交，显示「登录中…」）。
   - 网页端新增 `data-hailuo-auth-phase` / `data-hailuo-login-pending` / `data-hailuo-login-step` / `data-hailuo-login-error` 状态标记；`authBootstrapping` 在异步复验期间统一对外报告 `checking`，只有真正 `authed` 才报告 `authed`。
   - `WebScreen.kt` 自动登录流程改为：加载页保持到 `authed`；只有登录失败显示错误或进入 TOTP 步需要人工操作时才揭示网页登录页；旧节点（无状态标记）保留 10s 回退兼容。模拟器实测：点击登录后 1.5s / 7s / 14s 持续显示原生品牌加载页，约 30s 直接进入首页，全程不闪网页登录页。
2. **退出入口补齐**
   - 原生首屏 `NodeSetupScreen` 顶栏右侧新增「退出」按钮（`Activity.finish()` 关闭 App）。
   - `NodeLoadingOverlay` 右上角新增「退出」按钮，加载中可返回原生首屏。
   - 自动登录失败/TOTP 进入网页登录页时，`WebScreen` 左上角显示原生「退出」胶囊（直到认证完成自动消失）；错误密码实测显示网页错误提示 + 左上角退出胶囊。
3. **原生首屏重做**
   - `NodeSetupScreen.kt` 重构为品牌图标 + 标题 + 卡片式圆角输入框 + 柔和「保持登录」区 + 圆角主按钮 + 最近使用卡片的布局；移除冗长说明，保留 HTTPS 提示与底部隐私小字；顶部保留退出按钮。
   - 模拟器验收：首屏截图视觉正常；登录加载页、错误页退出入口均可见。

> 开发过程中排查发现 `authProbeReady` 仍不足够：首次 `bootstrapSession({ silent: shellVisible })` 会因 SSR `authed` 走静默分支，故新增 `authBootstrapping` 并在 `finally` 复位，确保探测期间始终是 `checking`。

## 12. 首屏与加载页统一（App v1.0.4，2026-12-26）

用户反馈 v1.0.3 的原生节点首屏（白底卡片 + 紫色输入框）不好看，希望直接使用登录加载页（`NodeLoadingOverlay`）的视觉作为首屏，并在上面加入节点地址，点击进入。

- `NodeSetupScreen.kt` 重构为与 `NodeLoadingOverlay` 同源布局：蓝紫渐变背景、居中大号海螺图标、「海螺」品牌标题、「打开你的海螺节点」副标题、品牌圆角卡片；卡片内为节点网址输入框与「进入节点登录」主按钮，下方为最近使用节点（可点击填入/移除），右上角保留「退出」。
- 首屏点击后进入加载页时背景/Logo/标题一致，再从加载页切换到节点网页登录页，不再出现风格割裂的独立白卡页面。
- 模拟器实测首屏截图确认与加载页风格统一；节点地址输入、最近节点、退出按钮正常。
- 验证：Android `:app:testDebugUnitTest`、`:app:lintDebug`、`:app:assembleRelease` 成功；发布 v1.0.4（versionCode 5）。

## 11. 登录流程重构：原生仅填节点网址 + 网页登录一次（App v1.0.3，2026-12-25）

按用户确认方案实施，App 不保存密码：

1. **原生首屏只填节点网址**
   - `NodeSetupScreen.kt` 移除用户名、密码、「保持登录」开关，只保留节点网址输入、最近节点、品牌说明与顶部退出按钮。
   - `HailuoApp.kt` / `NodeStore.kt` / `LoginModels.kt` 移除首屏凭据收集与 `pendingCredentials`，最近节点只保存 origin（旧 username 字段仅兼容读取、不展示）。
2. **停用新版 W1 自动填充**
   - `HailuoAppBridge.kt` 移除首屏凭据与构造期 `rememberLogin`；`consumeInitialLogin` / `discardInitialLogin` 保留空响应兼容旧网页，旧节点/旧 App 组合可安全降级到网页登录页。
   - 用户名/密码/TOTP 只在节点网页端 `LoginScreen` 输入一次；原生 `WebScreen` 不再触碰登录凭据。
3. **网页登录页「保持登录 24 小时」开关**
   - `appBridge.ts` 新增 `setRememberLogin`；`LoginScreen.tsx` 在 App 内（原生 `getCapabilities` 声明 `rememberLoginChoice`）显示开关，默认值为原生持久化偏好；普通浏览器与旧版原生不显示/不生效。
   - `HailuoAppBridge.kt` 使用 SharedPreferences `hailuo_bridge.remember_login` 持久化开关；`sessionSet` 开启时把 JWT 写入 Android Keystore，关闭时清除/不保存。
   - `SiteAuthGate` 的认证阶段标记继续用于原生加载页与退出胶囊；网页登录页显示原生左上角「退出」，认证完成后自动隐藏。
4. **窄屏登录页样式打磨**
   - 卡片间距收紧、圆角主按钮、移动端隐藏部署状态面板（`hidden sm:block`）、新增保持登录开关行；中英文 i18n 新增 `loginRememberLogin` / `loginRememberHint` 并更新 snapshot。
5. **实测（Android 16 模拟器 + 测试节点 Pages `1.1.26122515.22`）**
   - 首屏仅节点网址 → 点击进入节点登录页（品牌卡片 + 保持登录开关 + 原生退出按钮）→ 输入用户名密码一次进入首页。
   - 保持登录开启：强杀重开自动恢复首页（Keystore JWT 生效）。
   - 保持登录关闭：强杀重开回到原生首屏（不保存 JWT；下次进入网页登录页用户名由网页预填）。
   - 退出登录后回到网页登录页，用户名自动预填、保持登录开关保留上次选择。
   - 验证：Android `:app:testDebugUnitTest`、`:app:lintDebug`、`:app:assembleDebug`、`:app:assembleRelease` 成功；web `typecheck` 0 error、build 成功、`test-site-auth-gate-logic` 39/0、`test-i18n-key-parity` 62/0。

## 13. 根页面返回键改为退出登录（2026-12-26）

用户反馈：登录后的首页按手机系统返回键弹出「海螺节点」原生菜单（切换节点 / 取消 / 刷新页面）不合理，应与 App 内「退出」一致，执行退出操作。确认口径为与网页右上角「退出」一致（退出登录）。

- `WebScreen.kt` 移除根页面返回键触发的「海螺节点」原生菜单与 `showRootMenu` 状态。
- `BackHandler` 新顺序：
  1. WebView 可后退 → `goBack()`（同源历史/弹窗历史优先）；
  2. 未绘制完成或加载失败 → `onSwitchNode()` 回节点输入页（与加载页「退出」/错误页「返回节点页」一致）；
  3. 已登录根页面 → `evaluateJavascript` 点击网页自带退出按钮（移动端顶栏 `nav[aria-label="移动端顶栏"] button`，桌面侧栏 `aside[aria-label="主导航"] button[aria-label]`），复用网页同一套 `LogoutConfirmDialog` → `logoutOwnerAndReload()`：清 JWT、经桥接 `sessionClear` 清 Keystore 保持登录会话、清本地库并回登录页。
  4. 退出确认弹窗已打开时再按返回 → 向网页派发 `Escape` 取消弹窗；找不到退出按钮（网页登录页/旧节点无导航）→ 直接退出 App（v1.0.6 调整，见 §14）。
- 不改网页端、不新增桥接协议；兼容已部署测试节点 Pages `1.1.26122515.22`。注意：该方案依赖网页退出按钮所在导航容器的 `aria-label` 结构，网页端若重构 `NavBar.astro` / `LeftNav.astro` 需同步选择器。
- 验证：`:app:testDebugUnitTest`、`:app:assembleDebug` 通过（本机 JDK 21 + Android SDK）；本次未启动模拟器做真机/模拟器点击回归。

## 14. 网页登录页退出直接关闭 App（v1.0.6，2026-12-26）

用户反馈：在网页登录页点左上角原生「退出」会回到节点输入页，还要再按一次退出才能关 App，退出需要好几步；要求在登录页点「退出」直接关闭 App，不再回节点输入页。

- `WebScreen.kt` 新增 `exitApp()` → `(context as? Activity)?.finish()`。
- 网页登录页左上角原生「退出」胶囊 `onClick` 由 `onSwitchNode` 改为 `exitApp()`。
- 系统返回键在已登录根页面/网页登录页均先执行 `TRIGGER_WEB_LOGOUT_JS`：已登录页命中退出按钮（弹确认框），网页登录页等找不到退出入口的页面直接 `exitApp()`；加载中/加载失败仍回节点输入页。
- 保留已登录根页面「返回 = 退出登录确认」不变（v1.0.5 口径）；退出登录回到登录页后，再按返回或点「退出」即直接关闭 App。
- 验证：`:app:testDebugUnitTest`、`:app:lintDebug`、`:app:assembleRelease` 通过（本机 JDK 21 + Android SDK）；release 包 2,441,080 字节、`apksigner` 验证通过；未在模拟器做点击回归。
- 同期测试节点 `5da477` 登录页显示「节点尚未初始化站主凭证」的原因不是本 App 或海螺节点代码回归：该节点账号 UTC 当日 D1 rowsRead 已达 5,290,476（超 Free 5,000,000/天），`isOwnerCredentialsEmpty` 在 D1 读取失败时按空表处理返回 `NO_CREDENTIALS`；当天 00:00–11:00 UTC 读到约 5M 后限流，图形展示从 11:00 UTC 起骤降；v1.0.6 发布时该节点刚部署 D1-READ-WASTE-1 修复（13:30 UTC），14:00 UTC 仅 132 行读，待 UTC 00:00 额度重置后恢复，若仍异常再查 Worker A 绑定与 D1。

## 15. 原生下拉刷新时间线（v1.0.7，2026-12-27）

用户反馈：登录后在手机端时间线向下拉没有反应，正常 App 下拉时间线应刷新时间线。

- 依赖：新增 `androidx.swiperefreshlayout:swiperefreshlayout:1.1.0`（`libs.versions.toml` / `app/build.gradle.kts`）。
- `WebScreen.kt`：`AndroidView` 根由 WebView 改为 `SwipeRefreshLayout` 包裹 WebView；`onRelease` 先销毁内部 WebView 再 `removeAllViews()`。
- 刷新触发：`setOnRefreshListener` 在已登录且页面就绪时 `webView.reload()` 重新拉取时间线；`onPageFinished` / error / SSL error 收起刷新指示，15s 超时兜底；不修改 `sessionStorage`，重载后保持登录态。
- 是否允许手势：`setOnChildScrollUpCallback` 仅在 `pageReady && !loading && loadError == null && authCompleted && holder.pageAtTop` 时允许下拉刷新；加载中/登录页/错误页/已滚下均不拦截。
- 顶部判定不改网页端：`onPageFinished` 注入 `PAGE_SCROLL_TRACKER_JS`，捕获阶段监听 `scroll`、`touchstart`（落点可滚动祖先）与 `astro:after-swap` / `astro:page-load`，经既有 `window.hailuoAndroidBridge.postMessage` 单向上报 `{ type: "pageScrollTop", payload: { atTop } }`。
- `HailuoAppBridge.kt`：构造函数新增 `onPageScrollTop` 回调；`handleMessage` 在 id 校验前处理 `pageScrollTop`（仍经过 main frame + 同 origin 校验，不带 id 不回执，不影响 W1/W2/W3 请求响应协议）。
- 兼容旧节点：跟踪脚本由 App 注入，无需网页端发版；test 节点 `5da477` 当日上午已恢复（`/auth/login-params` 200）。
- 验证：`:app:testDebugUnitTest`、`:app:lintDebug`、`:app:assembleRelease` 通过（本机 JDK 21 + Android SDK）；release 包 2,457,765 字节、`apksigner` 验证通过；未在模拟器做手势点击回归。

## 18. 登录页返回节点页 + 修复退出重开白屏（v1.0.10，2026-12-28）
用户反馈：① 网页登录页点「退出」会直接关闭 App，应回到节点地址输入页；② App 刚退出再次打开出现白屏。
- `WebScreen.kt`：登录页原生左上角按钮改为「返回节点页」并调用 `onSwitchNode()`；系统返回键在 `!authCompleted`（网页登录页）时也回节点输入页，已登录根页面仍触发网页退出确认；找不到网页退出入口时回节点输入页而不是 `finish()`。
- `WebScreen.kt`：新增 `onRenderProcessGone` 处理，渲染进程崩溃/被回收时重置加载状态并递增 `webViewGeneration` 重建 WebView、重新加载节点；WebView 与 `SwipeRefreshLayout` 使用主题背景色，`loadUrl(origin)` 延后到 `post` 附着后执行。
- `WebScreen.kt`：`onRelease` 递增 `paintPollToken` 取消页面探测/认证轮询并对 `WebView` 与桥接做命中校验，避免退出时对已销毁 WebView 调用 `evaluateJavascript` 触发渲染进程异常；`HailuoApp.kt` 冷启动异常兜底并展示品牌加载页，避免空白白屏。
- 模拟器实测（Android 16 `hailuo_api36`，debug 包）：登录页点「返回节点页」与系统返回键均回到节点地址输入页且 App 保持前台；退出再打开显示节点页/品牌加载页；用 DevTools `Page.crash` 模拟渲染进程崩溃后 WebView 自动重建并恢复登录页；logcat 未再出现退出时 `evaluateJavascript` 导致的渲染进程崩溃。
- 验证：`:app:testDebugUnitTest`、`:app:lintDebug`、`:app:assembleRelease` 通过；release 包 2,457,765 字节、`apksigner` 验证通过；发布 v1.0.10（`versionCode 11`）并推 `v1.0.10` tag 触发 Actions 出包。

## 17. 修复 App 内视频卡片无法播放（v1.0.9，2026-12-27）
用户反馈网页端视频卡片在 App 内无法播放；检查发现 `WebScreen.shouldOverrideUrlLoading` 把 iframe 子框架也按外链交给系统浏览器，导致 `youtube-nocookie.com` / `vimeo.com` / `player.bilibili.com` 无法在卡片内加载。
- `WebScreen.kt`：`shouldOverrideUrlLoading` 仅对 `request.isForMainFrame` 走外链拦截，iframe 子框架返回 `false` 由 WebView 继续加载。
- `HailuoWebViewFactory.kt`：`mediaPlaybackRequiresUserGesture = false`，点击卡片挂载 `<video autoplay>` 后允许播放。
- 验证：`:app:testDebugUnitTest`、`:app:lintDebug`、`:app:assembleRelease` 通过；release 包 2,457,761 字节、`apksigner` 验证通过；发布 v1.0.9（`versionCode 10`）并推 `v1.0.9` tag 触发 Actions 出包。

## 16. 下拉刷新优先走网页页内刷新（v1.0.8，2026-12-27）

用户接受建议：整页 reload 偏慢，改为网页端给时间线提供页内刷新事件、App 优先走事件，老节点继续回退 `reload()`。

- 网页端（`hailuo-node-cf`）：
  - `web/src/components/Timeline.tsx` 监听 `window` 的 `hailuo:pull-refresh`：同步 `event.preventDefault()` 接管；只对当前 feed tab 调 `loadFeed({ cursorParam: null, append: false, soft: true })` 重新拉首屏，保留旧列表直到新数据返回；`pullRefreshInFlight` 串行化防重复；已有首屏/翻页加载中则不并发重拉；完成/失败均通知原生收起刷新指示。
  - `web/src/lib/appBridge.ts` 新增 `notifyPullRefreshDone()`（单向 `postMessage({ type: 'pullRefreshDone' })`，无桥接时空操作，不写日志/不读 localStorage）。
  - 新增契约测试 `web/scripts/test-timeline-pull-refresh.mjs`（11/0）并注册 `npm run test:timeline-pull-refresh`；`typecheck` 0 error、`web build` 成功。
- App 端（`hailuome-android`）：
  - `WebScreen.kt` 下拉监听改为先 `evaluateJavascript(TRIGGER_WEB_PULL_REFRESH_JS)` 派发 `new CustomEvent('hailuo:pull-refresh', { cancelable: true })`：被网页 `preventDefault()`（返回 `handled`）时等待 `pullRefreshDone`；未接管（旧节点/非时间线页面）或异常时回退 `webView.reload()`。
  - `HailuoAppBridge.kt` 新增 `onPullRefreshDone` 构造回调，在 id 校验前处理单向 `pullRefreshDone` 消息（仍经 main frame + 同 origin 校验，不回执）。
  - 15 秒超时兜底保持不变；`onPageFinished` 收起刷新指示的逻辑继续覆盖旧节点 reload 路径。
- 验证：Android `:app:testDebugUnitTest`、`:app:lintDebug`、`:app:assembleRelease` 通过（release 包 2,457,761 字节、`apksigner` 通过）；网页契约测试与构建通过；未做模拟器手势回归。

## 19. 帖子图片灯箱支持缩放与上下平移（v1.0.11，2026-12-30）
用户反馈：海螺节点 App 内点开帖子的图片时，需要支持放大缩小和上下移动。
- 根因：网页端 `ImageLightbox` 已有 pointer 手势，但 App 的 `SwipeRefreshLayout` 在页面顶部且灯箱打开时仍会拦截纵向拖动（上下移动图片会被当成下拉刷新并取消 pointer 事件）；旧节点灯箱也未声明 `touch-action:none`，WebView 会把双指缩放/拖动当浏览器手势而发 `pointercancel`。
- `WebScreen.kt` 注入的 `PAGE_SCROLL_TRACKER_JS` 扩展：① 注入样式 `[data-hailuo-image-lightbox],[data-hailuo-app-gesture-lock="true"]{touch-action:none!important;}`，并按结构识别老节点灯箱（全屏 `fixed`、`role=dialog[aria-modal=true]` 且内含 `img`）补 `data-hailuo-app-gesture-lock="true"`；② `MutationObserver` 监听灯箱挂载/卸载，灯箱打开时上报 `pageScrollTop=false`（视同不可下拉刷新），关闭后恢复真实滚动位置；③ 桥接消息协议不变，仍经 main frame + 同 origin 校验。
- 网页端 `ImageLightbox.tsx`（`hailuo-node-cf`）：灯箱根节点加 `data-hailuo-image-lightbox="true"` 与 `touchAction: 'none'`；平移改为按拖动起点位移累加并夹在图片裁剪框边界内（`clampPan` / `commitPan`），缩回 1x 自动归位，避免再次拖动回弹或把图片拖出屏幕；同步更新 UX-APPLE 契约测试。
- 模拟器实测（Android 16 `hailuo_api36`，debug 包，本地灯箱模拟页）：灯箱打开后根节点自动补 `data-hailuo-app-gesture-lock=true` 且 `touch-action:none`；缩放 1.5x 后真实 `adb input swipe` 向下/向上拖动均更新 `translateY`（`+152px` / `-72px`），`pointercancel=0`、页面未刷新；CDP 双指事件将 scale 从 1 变 2 且 `pointercancel=0`；关闭灯箱后同样下拉可正常触发原生刷新（`window.__loadedAt` 变化），证明灯箱内下拉让出刷新、灯箱外下拉刷新保持正常。
- 验证：`:app:testDebugUnitTest`、`:app:lintDebug`、`:app:assembleRelease` 通过；release 包 2,457,769 字节、`apksigner` 验证通过（证书 SHA-256 一致）；网页端 `npm run typecheck --workspace=web` 0 error、`test-ux-apple-9-image-lightbox` 58/58、`test-ux-apple-10-touch-gestures` 42/42、`test-ux-apple-10b-gesture-hardening` 17/17。版本号 v1.0.11（`versionCode 12`）；尚未推送 tag。
