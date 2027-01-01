# 海螺安卓客户端（hailuome-android）发布手册

本文覆盖 release 签名、R8 混淆、构建校验、GitHub Actions 出包与发布检查清单。密钥与密码**绝不入库**。

## 1. 当前发布信息（v1.0.11）

| 项 | 值 |
|---|---|
| 包名 / 显示名 | `io.github.tsjworldcode.hailuome` / 海螺 |
| versionName / versionCode | `1.0.11` / `12` |
| minSdk / targetSdk / compileSdk | 29（Android 10）/ 36 / 36 |
| 签名方案 | APK Signature Scheme v2（RSA 4096，SHA256withRSA，有效期 10000 天） |
| 签名证书 DN | `CN=Hailuo, OU=Hailuo, O=Hailuo, C=CN`（无个人身份信息） |
| 签名证书 SHA-256 | `c8873bf01d21214b99e6e9b2525839ee889a384a4b95d76d14b1299e6aab88cf` |
| 本机构建产物 | `app/build/outputs/apk/release/app-release.apk`（2,457,769 字节，约 2.34 MB） |
| 本机构建 APK SHA-256 | `a99e96478a9f322dea7b0f18e8f487b7eee3d4f873be3254c02f035fafea9f47`（v1.0.11 本机构建快照；GitHub Actions 重建会变化） |
| v1.0.2 变更 | 二次真机反馈修复：自动登录期间保持品牌加载页直至进入首页，不再闪出网页登录页；原生首屏重做；首屏/加载页/网页登录兜底页均补退出入口 |
| v1.0.3 变更 | 登录流程重构：原生首屏只填节点网址 + 节点网页登录页一次登录；网页登录页新增「保持登录 24 小时」开关与窄屏样式打磨；App 不保存密码，停用新版 W1 自动填充 |
| v1.0.4 变更 | 首屏界面统一：原生首屏改用与登录加载页同源的品牌化渐变/大图标/卡片布局，并加入节点地址输入与「进入节点登录」按钮，去掉旧白卡样式 |
| v1.0.5 变更 | 根页面返回键改为退出登录：登录后首页按系统返回键触发网页自带「退出」入口（复用退出确认弹窗、清 JWT/保持登录会话/本地缓存并回登录页），移除「海螺节点」原生菜单；登录页/加载中/加载失败按返回回节点输入页 |
| v1.0.6 变更 | 网页登录页直接退出 App：登录页左上角原生「退出」按钮与系统返回键改为 `Activity.finish()` 直接关闭 App，不再先回节点输入页；加载中/加载失败仍回节点输入页 |
| v1.0.7 变更 | 新增原生下拉刷新：已登录页面在顶部下拉用 `SwipeRefreshLayout` 刷新当前页（reload 重新拉取时间线）；注入 JS 上报滚动位置，页面未在顶部或内嵌列表滚动中下拉只滚页面不误刷新；非已登录/加载中禁用 |
| v1.0.8 变更 | 下拉刷新优先走网页页内刷新：向页面派发 `hailuo:pull-refresh`，新版网页只重新 `loadFeed` 当前 tab（不整页重载），完成后经桥接 `pullRefreshDone` 收起指示；旧节点/非时间线页面未接管事件时回退 `webView.reload()` |
| v1.0.9 变更 | 修复 App 内视频卡片无法播放：WebView `shouldOverrideUrlLoading` 仅拦截主框架外链，YouTube/Vimeo/Bilibili iframe 子框架留在 WebView 内加载；允许用户点击卡片后媒体自动播放（`mediaPlaybackRequiresUserGesture = false`） |
| v1.0.10 变更 | 网页登录页的「返回节点页」按钮与系统返回键改为回到节点地址输入页，不再直接退出 App；WebView 渲染进程异常退出时通过 `onRenderProcessGone` 重建并重新加载，退出时取消页面探测轮询并清理桥接，冷启动显示品牌加载页，修复退出后重开白屏 |
| v1.0.11 变更 | 修复 App 内帖子图片灯箱无法缩放/上下平移：注入脚本给灯箱补 `touch-action:none`（兼容未带该标记的老节点），灯箱打开时上报 `pageScrollTop=false` 让原生下拉刷新让出手势，双指缩放与上下/左右拖动平移不再被 `SwipeRefreshLayout` 拦截或触发整页刷新；同时网页端灯箱改为平移跨手势累积并按裁剪框限位（网页端改动另见 `hailuo-node-cf` 仓库） |
| R8 映射 | `app/build/outputs/mapping/release/mapping.txt`（每次发布随包归档，用于崩溃还原） |
| 远程仓库 | 公开仓库 `https://github.com/tsjworldcode/hailuome-android`（2026-12-26 已公开；2027-01-01 由 `hailuo-android` 更名，旧地址由 GitHub 自动重定向） |
| Actions 实跑（v1.0.0） | 工作流运行成功（run `51705330873`）；Release：<https://github.com/tsjworldcode/hailuome-android/releases/tag/v1.0.0> |
| Actions 出包 APK（v1.0.0） | `hailuo-android-v1.0.0.apk`（2,459,136 字节，SHA-256 `4662dff5fc9bef13353925513b55aade28ba87dec1c6f7b5f9942c53aad8983e`）；`apksigner` 验证通过，证书 SHA-256 与本机一致 |
| v1.0.1 变更 | 真机反馈修复：App 图标改为网页端同款海螺图标；新增原生品牌登录加载页（`NodeLoadingOverlay`）；网页端窄屏恢复顶部 NavBar + 底部 MobileBottomNav，时间线全宽 |
| Actions 实跑（v1.0.1） | 工作流运行成功（run `51740885531`）；Release：<https://github.com/tsjworldcode/hailuome-android/releases/tag/v1.0.1>；附件 `hailuo-android-v1.0.1.apk`（2,477,224 字节，SHA-256 `ff4902ff137f1bef9c1ae8eadb118a3b19eeb1ef401cd6e1a4f7cead54faef4b`）、`.sha256`、`mapping-v1.0.1.txt`；下载后 `apksigner` 验证通过，证书 SHA-256 与本机一致 |
| Actions 实跑（v1.0.2） | 工作流运行成功（run `51747276033`）；Release：<https://github.com/tsjworldcode/hailuome-android/releases/tag/v1.0.2>；附件 `hailuo-android-v1.0.2.apk`（2,477,224 字节，SHA-256 `a5a47e2cf2d298f4cf2a5abf5c619202fde15cbdc32e17870f56b0cbf40ca2cc`）、`.sha256`、`mapping-v1.0.2.txt` |
| Actions 实跑（v1.0.3） | 工作流运行成功（run `51751730328`）；Release：<https://github.com/tsjworldcode/hailuome-android/releases/tag/v1.0.3>；附件 `hailuo-android-v1.0.3.apk`（2,460,840 字节，SHA-256 `e14e1b49fc6d85e5829e901c0dd2b3f01a2158ac0587250895445a8ce7c15ec6`）、`.sha256`、`mapping-v1.0.3.txt` |
| Actions 实跑（v1.0.4） | 工作流运行成功（run `51889734945`）；Release：<https://github.com/tsjworldcode/hailuome-android/releases/tag/v1.0.4>；附件 `hailuo-android-v1.0.4.apk`（2,460,840 字节，SHA-256 `720a668fe7848f75eef6327bf1a5dc4ef255ba59cf38ca7fff3183fc744a8607`）、`.sha256`、`mapping-v1.0.4.txt` |
| Actions 实跑（v1.0.5） | 工作流运行成功（run `51956963619`）；Release：<https://github.com/tsjworldcode/hailuome-android/releases/tag/v1.0.5>；附件 `hailuo-android-v1.0.5.apk`（2,441,080 字节，SHA-256 `2772d2d98abc54b8442737fcfeaf8cc976cc6ffc5b0ed1ea7c9048d955542444`）、`.sha256`、`mapping-v1.0.5.txt`；下载后 `apksigner` 验证通过，证书 SHA-256 与本机一致 |
| Actions 实跑（v1.0.6） | 工作流运行成功（run `51959691579`）；Release：<https://github.com/tsjworldcode/hailuome-android/releases/tag/v1.0.6>；附件 `hailuo-android-v1.0.6.apk`（2,441,080 字节，SHA-256 `fa6d5f6cbba46028f2ee1eccc0343f7e4339101463a38de82411ece9bfd5e566`）、`.sha256`、`mapping-v1.0.6.txt`；下载后 `apksigner` 验证通过，证书 SHA-256 与本机一致 |
| Actions 实跑（v1.0.7） | 工作流运行成功（run `52053467833`）；Release：<https://github.com/tsjworldcode/hailuome-android/releases/tag/v1.0.7>；附件 `hailuo-android-v1.0.7.apk`（2,457,765 字节，SHA-256 `be7b4a35ab7bd34e3c7d18de89ca98893955d6450b43f1ea8d1f39c38dc11d4a`）、`.sha256`、`mapping-v1.0.7.txt`；下载后 `apksigner` 验证通过，证书 SHA-256 与本机一致 |
| Actions 实跑（v1.0.8） | 工作流运行成功（run `52055840289`）；Release：<https://github.com/tsjworldcode/hailuome-android/releases/tag/v1.0.8>；附件 `hailuo-android-v1.0.8.apk`（2,457,761 字节，SHA-256 `e64a8a8f9abba6f3861331a1230e11295e8bb1b241d68322b0e8c3a1d85ab613`）、`.sha256`、`mapping-v1.0.8.txt`；下载后 `apksigner` 验证通过，证书 SHA-256 与本机一致 |
| Actions 实跑（v1.0.9） | 工作流运行成功（run `52130681852`）；Release：<https://github.com/tsjworldcode/hailuome-android/releases/tag/v1.0.9>；附件 `hailuo-android-v1.0.9.apk`（2,457,761 字节，SHA-256 `74f2e44f1a6312d34ef1cb54d022c7b46ef1ba03782f144c4c7034042dc74708`）、`.sha256`、`mapping-v1.0.9.txt` |
| Actions 实跑（v1.0.10） | 工作流运行成功（run `52193153969`）；Release：<https://github.com/tsjworldcode/hailuome-android/releases/tag/v1.0.10>；附件 `hailuo-android-v1.0.10.apk`（2,457,765 字节，SHA-256 `889b31254c9ce6a632a392c8a0a5c089a9d216a34435b65aef3062469dbf08d0`）、`.sha256`、`mapping-v1.0.10.txt` |

> APK 的 SHA-256 每次重新构建都会变化（取决于构建环境/时间戳等）；GitHub Actions 发布时会重新生成 `.sha256` 文件，以 Release 附件里的 `.sha256` 为准。
>
> 仓库更名说明（2027-01-01）：v1.0.11 及以前的 Release 附件仍保留当时上传的文件名 `hailuo-android-v<版本>.apk` / `.sha256`；v1.0.12 起新附件统一使用 `hailuome-android-v<版本>.apk` / `.sha256`。

## 2. 签名密钥与保管

- **本机密钥位置（仓库外，不入库）**：`E:\android-toolchain\keys\hailuo-release.p12`，别名 `hailuo`；密码保存在 `E:\android-toolchain\keys\keystore.properties` 与项目根 `keystore.properties`（均在 `.gitignore` 中）。
- **必须离线备份**：keystore 文件 + 密码。丢失后无法再发布可覆盖升级已安装用户的版本（只能换包名，会被系统当成新 App）。
- **不得提交**：`*.p12` / `*.jks` / `*.keystore` / `keystore.properties` 已被 `.gitignore` 忽略；不要把密码写进 README、Issue、Release notes 或工作流。
- 如需轮换证书：只能作为新应用发布（新包名+新 applicationId），不建议。

## 3. 本地构建 release APK

前置：JDK 21、Android SDK（本机在 `E:\android-toolchain`）。`keystore.properties` 格式：

```properties
storeFile=E\:\\android-toolchain\\keys\\hailuo-release.p12
storePassword=***
keyAlias=hailuo
keyPassword=***
```

Windows PowerShell：

```powershell
$env:JAVA_HOME = 'E:\android-toolchain\jdk\jdk-21.0.13.1+2'
$env:ANDROID_HOME = 'E:\android-toolchain\sdk'
$env:Path = "$env:JAVA_HOME\bin;$env:ANDROID_HOME\platform-tools;$env:Path"

# 单测 + 签名 release（默认开启 R8 + 资源压缩）
.\gradlew.bat :app:testDebugUnitTest :app:assembleRelease --console=plain

# 校验签名与证书
& "$env:ANDROID_HOME\build-tools\36.0.0\apksigner.bat" verify --verbose --print-certs app\build\outputs\apk\release\app-release.apk

# 生成 SHA-256 校验文件
$apk = 'app\build\outputs\apk\release\app-release.apk'
$hash = (Get-FileHash $apk -Algorithm SHA256).Hash.ToLower()
Set-Content 'app\build\outputs\apk\release\app-release.apk.sha256' "$hash  app-release.apk" -Encoding ASCII
```

- 未配置 `keystore.properties` 且没有 CI 环境变量时，`assembleRelease` 仍可执行但产物为未签名（`app-release-unsigned.apk` / 无签名），不能直接分发。
- CI 通过环境变量注入签名（优先于 `keystore.properties` 未提供时）：
  - `ANDROID_KEYSTORE_PATH`（工作流里解码后的 `.p12` 路径）
  - `ANDROID_KEYSTORE_PASSWORD`、`ANDROID_KEY_ALIAS`、`ANDROID_KEY_PASSWORD`
- `app/proguard-rules.pro` 保留了 `HailuoAppBridge`（WebView 原生桥接 W1/W2/W3）相关类与内部匿名回调；开启 R8 后已实测自动登录、冷启动恢复、设置页导出到「下载/Hailuo」均正常。
- **每次发布**：把 `mapping.txt` 与对应版本 APK、SHA-256 一起归档（或上传到 GitHub Release / 内部制品库），否则 release 崩溃栈无法还原。

## 4. GitHub Actions 出包

工作流：`.github/workflows/android.yml`

- **push / PR / 手动触发**：运行单测、`lintDebug`、`assembleDebug`，上传 debug APK 制品（保留 14 天）。
- **推送 `v*` tag**：额外构建**签名 release APK**，产出 `hailuome-android-<tag>.apk`、`.sha256`、`mapping-<tag>.txt`，并自动创建/更新 GitHub Release。
- 首次使用前需在 GitHub 仓库 Settings → Secrets and variables → Actions 配置：

| Secret | 说明 |
|---|---|
| `ANDROID_KEYSTORE_BASE64` | keystore 文件的 base64（单行；Windows：`[Convert]::ToBase64String([IO.File]::ReadAllBytes('...\hailuo-release.p12'))`） |
| `ANDROID_KEYSTORE_PASSWORD` | keystore 密码 |
| `ANDROID_KEY_ALIAS` | `hailuo` |
| `ANDROID_KEY_PASSWORD` | 密钥密码（PKCS12 通常同 keystore 密码） |

发布流程：

```bash
# 1) 更新 app/build.gradle.kts 的 versionCode +1、versionName
# 2) 回归（本地或 CI）
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
# 3) 提交并打 tag
git tag v1.0.0
git push origin main --tags
# 4) 等 GitHub Actions 完成，在 Releases 下载 APK 与 .sha256 做真机验收
```

> 远程仓库已设为**公开**仓库 `https://github.com/tsjworldcode/hailuome-android`（2027-01-01 由 `hailuo-android` 更名，旧地址自动重定向），4 个签名 Secrets 已配置；推送 `v*` tag 即触发自动出包与 Release。已确认 README、docs 与 Release 中不含密钥、密码或测试账号信息，后续发版继续保持此检查。

## 5. 发布前检查清单

- [ ] `versionCode` 比上一版 +1，`versionName` 更新
- [ ] 单测通过、`lintDebug` 通过、`assembleRelease` 成功
- [ ] `apksigner verify --verbose --print-certs` 显示 `Verifies` 且证书 SHA-256 与本文件一致
- [ ] release 包实测：首屏三输入自动登录、强杀重开免密恢复、退出后回登录页、设置页「Export JSON」保存到 `下载/Hailuo`
- [ ] 测试数据清理（不在节点留下测试帖/备份）
- [ ] 生成并公布 `.sha256`；归档 `mapping.txt`
- [ ] GitHub Release 说明附安装方式、SHA-256、隐私说明链接
- [ ] 真机补验（如暂无真机需在发布说明中注明）：语音采音/通话、扫码、国产 ROM WebView
- [ ] 未把 keystore / 密码 / 测试账号写进仓库或 Release

## 6. 回滚策略

- App 侧：发现问题时不要删除旧 Release；把最新 Release 标为 pre-release 或重新发布上一版说明。Android 不支持降级安装同 versionCode，需下载上一版本并先卸载（会清本地 App 数据，需提前提示）。
- 网页端（`hailuo-node-cf/web`）的 App 适配全部向后兼容，旧节点网页端可继续使用（自动填充/保持登录/Blob 原生保存降级为网页原有行为），因此回滚网页端不会让已安装 App 崩溃。

## 7. 隐私与合规

- 隐私说明见 [`PRIVACY.md`](PRIVACY.md)，随 Release / 仓库公开。
- 不集成统计、广告、崩溃上报 SDK；不读取设备标识；不连接开发者服务器；所有网络请求仅发往用户填写的节点。
- 权限仅 `INTERNET`（必需）、`CAMERA` / `RECORD_AUDIO`（当网页需要扫码、拍照、语音通话时运行时申请）；不申请存储/定位/通讯录权限。
