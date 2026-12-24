# Phase 0 WebView 能力实测报告

| 项目 | 内容 |
|---|---|
| 日期 | 2026-12-24 |
| 环境 | Windows 11 Pro · JDK 21.0.13.1 · Gradle 8.14.3 · AGP 8.13.2 · Kotlin 2.3.21 |
| Android 配置 | compileSdk 36 / targetSdk 36 / minSdk 29（Android 10） |
| 工程 | `hailuo-android`（包名 `io.github.tsjworldcode.hailuome`） |
| 测试节点 | `https://hailuo-web-5da477-67d8947e7678d16c63786f498d09.pages.dev`（HTTP 200，`/deploy-env.json` 200，`/auth/login-params` 200） |
| 测试方式 | 纯软件：Android Emulator（AVD），无真机 |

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
| 同源导航与返回键 | ✅ 通过 | 同源第二页留在 WebView 内；系统返回键回到上一页；根页面返回键弹出原生「切换节点 / 刷新页面」菜单 |
| 外部链接 | ✅ 通过 | `target="_blank"` 外链被 `shouldOverrideUrlLoading` 拦截并交给系统 Chrome；App 内 WebView 不加载外域 |
| 麦克风运行时权限 / `onPermissionRequest` | ✅ 权限链路通过 | `getUserMedia({audio:true})` 触发系统「允许海螺录音」权限弹窗；授权后到达音频采集阶段 |
| `getUserMedia` 实际采音 / 语音通话 | ⚠️ 模拟器不可验证 | 权限链路正常，但模拟器返回 `NotReadableError: Could not start audio source`（无可用宿主音频输入；带/不带 `-no-audio` 均如此）；需真机验证真实采音与通话质量 |
| Blob 下载（`a[download]`） | ❌ 按预期失败 | 点击触发后无保存/分享弹窗，`/sdcard/Download` 无文件 → 证实必须在 Phase 3 做 W3 Blob 保存桥（原生保存/分享） |
| 节点站主登录 | ⚠️ 被凭证阻塞 | 页面正确提交并回显 `Incorrect username or password...`（`AUTH_INVALID`）。使用用户提供的测试账号出现 1 次失败（节点 15 分钟窗口上限 5 次失败），需确认/重置测试凭证后再验证登录后的页面 |
| Android 10（API 29）自带 WebView 74 | ❌ 不兼容 → 已加防护 | WebView 74 报 `Uncaught SyntaxError: Unexpected token .` / `?.`，登录门禁无法水合，只剩静态壳；已新增 `WebViewVersionPolicy`（要求 WebView 主版本 ≥ 100），在 API 29 模拟器实测显示「系统 WebView 版本过旧」提示页并阻止连接 |

## 3. 关键发现

1. **Android 10 系统版本本身没问题，但老 WebView 是实际门槛**：`minSdk 29` 正确；然而个别 Android 10 老镜像/老设备自带 WebView 74 这类 2019 年版本，无法解析现代 JS。必须在启动时检查 WebView 版本（已实现，最低主版本 100），并引导用户更新 Android System WebView / Chrome。
2. **Blob 下载确实不可用**：WebView 点击 `<a download href=blob:...>` 无任何反应，下载目录为空；Phase 3 的网页 `saveBlob` 统一入口 + 原生保存/分享桥是必需项。
3. **文件选择与权限链路打通**：系统 Photo Picker 与运行时麦克风权限都能从 WebView 正常唤起；`accept` 过滤已生效（测试页请求 image/video 时打开的是照片选择器）。
4. **模拟器音频是测试盲区**：语音通话/语音条的真实采音必须在真机验证；模拟器只能验证权限与调用链。
5. **edge-to-edge 需要显式处理**：Android 15+ 下 WebView 内容会画到状态栏下面，必须加系统栏 insets；已在 `WebScreen` 与首屏修复。
6. **测试凭证阻塞登录后验证**：阶段 0 目前能证明登录页加载与错误回显正常，但无法进入已登录的首页/发帖/私信等页面；需要确认测试节点站主账号的密码（或重置测试站主凭证）后继续。

## 4. Phase 0 结论与遗留项

- **已完成**：工具链安装、工程骨架、模拟器双版本（Android 16 / Android 10）跑通、WebView 核心能力实测、入边缘 insets 修复、WebView 版本门槛与提示页、9 个单元测试、Phase 1 初始外壳（节点输入/最近节点/WebView 配置/外链拦截/文件选择/权限/错误页/根菜单）。
- **待补**：
  - 确认测试账号密码 → 在 API 36 模拟器完成站主登录，验证首页、发帖、私信、群聊、设置等页面（Phase 0 收尾 + Phase 1 验收）。
  - 真机补验：语音/麦克风真实采集、通话音频路由、扫码（模拟器虚拟相机不适合真实二维码）、国产 ROM WebView 差异。
  - Phase 2 开始前：按 W1/W2 修改 `hailuo-node-cf/web`（自动填充登录、JWT 桥接）。
  - 相机拍照直出（FileProvider）与系统文件选择器完整性（目前走系统文件选择器/Photo Picker；下一步可加「拍照」入口）。

## 5. 复现步骤（PowerShell）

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
