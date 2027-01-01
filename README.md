# 海螺安卓客户端（hailuome-android）

[![License: AGPL-3.0-only](https://img.shields.io/badge/license-AGPL--3.0--only-blue.svg)](./LICENSE)
[![Latest Release](https://img.shields.io/github/v/release/tsjworldcode/hailuome-android?label=release&color=green)](https://github.com/tsjworldcode/hailuome-android/releases/latest)
[![APK Download](https://img.shields.io/badge/APK-download-brightgreen.svg)](https://github.com/tsjworldcode/hailuome-android/releases/latest)

面向 Android 的海螺节点客户端：一个通用 App，打开后输入自己的海螺节点网页地址即可进入节点网页登录页（用户名、密码、TOTP 只在网页端输入，App 不保存凭据）；登录后由 Android 系统 WebView 加载该节点的网页端，界面与后续操作与网页端保持一致。

- **下载安装**：[GitHub Releases](https://github.com/tsjworldcode/hailuome-android/releases/latest) 下载最新签名 APK（当前最新 `v1.0.11`；v1.0.12 起新附件命名为 `hailuome-android-v<版本>.apk`，v1.0.11 及以前仍为 `hailuo-android-v<版本>.apk`）
- **包名（applicationId）**：`io.github.tsjworldcode.hailuome`（已定；显示名「海螺」）
- **最低 Android 版本**：Android 10（`minSdk 29`，覆盖约 94% 活跃设备）
- **当前阶段**：Phase 0–4 已完成（v1.0.11：App 内点开帖子图片的灯箱支持双指放大缩小与上下/左右拖动平移——注入样式给灯箱补 `touch-action:none`，老节点也生效；灯箱打开时暂时让出下拉刷新，避免上下移动图片被刷新拦截；网页端灯箱同步改为平移跨手势累积并按裁剪框限位；v1.0.10：网页登录页的「返回节点页」按钮/返回键改回节点地址输入页，不再直接退出 App；WebView 渲染进程异常退出时自动重建并重新加载，退出时取消页面探测轮询，冷启动使用品牌加载页，修复退出后重开白屏；v1.0.9：修复 App 内视频卡片无法播放——WebView 仅拦截主框架外链，YouTube/Vimeo/Bilibili iframe 留在 App 内加载，并允许点击后媒体自动播放；v1.0.8：下拉刷新优先走网页页内刷新事件 `hailuo:pull-refresh`，只重新拉取当前时间线 tab 不整页重载，旧节点回退整页 reload；v1.0.7：新增原生下拉刷新，登录后在时间线顶部向下拉可刷新当前页重新拉取时间线；未在顶部或内嵌列表滚动时不误触发；v1.0.6：网页登录页的「退出」按钮与系统返回键直接关闭 App，不再多一步回到节点输入页；v1.0.5：登录后根页面按系统返回键改为与网页右上角「退出」一致的退出登录流程，移除「海螺节点」原生菜单；v1.0.4 首屏界面统一：原生首屏改用与登录加载页同源的品牌化布局，加上节点地址输入与「进入节点登录」，去掉独立白卡样式；v1.0.3 已实现原生只填节点网址、网页端一次登录、网页登录页保持登录 24 小时开关与窄屏样式打磨，App 不保存密码；测试节点 `5da477` 与对端 `04c0c5` 已对齐私信身份并验证双向加密私信收发）；剩余真机补验语音/扫码与 TOTP 真实账号回归
- **签名与发布**：release 签名密钥在仓库外 `E:\android-toolchain\keys\`（不入库，需离线备份）；签名 APK 位于 `app/build/outputs/apk/release/app-release.apk`；详见 [docs/release.md](docs/release.md)、[docs/PRIVACY.md](docs/PRIVACY.md)
- **桥接协议**：`window.hailuoAndroidBridge`（W1 新版已停用/保留旧网页兼容空响应、W2 保持登录 24 小时 + 网页登录页开关、W3 文件保存）；测试节点 Pages 版本 `1.1.26122515.22`
- **远程仓库**：公开仓库 [hailuome-android](https://github.com/tsjworldcode/hailuome-android)（2026-12-26 已公开，2027-01-01 由 `hailuo-android` 更名）；Actions 4 个签名 Secrets 已配置，推送 `v*` tag 自动出签名包与 Release（旧仓库地址由 GitHub 自动重定向）
- **已知待办**：真机补验语音采音/通话与扫码；TOTP 真实账号回归
- **技术栈**：Kotlin 2.3.21 + Jetpack Compose + AGP 8.13.2 / Gradle 8.14.3；compileSdk/targetSdk 36，minSdk 29
- **测试方式**：先使用 Android 模拟器（`hailuo_api36` / `hailuo_api29`），无真机；实测报告见 [docs/WEBVIEW-CAPABILITY-REPORT.md](docs/WEBVIEW-CAPABILITY-REPORT.md)
- **本机构建**：JDK 21 / Android SDK / AVD 安装在 `E:\android-toolchain`，构建命令 `.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug`
- **推荐路线**：Kotlin + Jetpack Compose 原生外壳 + Android System WebView 加载节点网页端
- **完整落地计划**：[docs/PLAN.md](docs/PLAN.md)
- **与现有仓库的关系**：不修改 Worker A / Worker B；网页端（`hailuo-node-cf/web`）只做少量向后兼容的 App 适配（自动填充、Blob 下载、登录态桥接），普通浏览器行为不变

## 核心事实

1. 海螺每个节点本身就有独立的网页端（Cloudflare Pages 站点或自定义域名），登录页已经知道如何去连本节点的接口。
2. App 里输入的“节点网址”应当是**节点网页端地址**（例如 `https://hailuo-web-xxx.workers.dev`、旧节点 `https://xxx.pages.dev` 或自定义域名），不是 Worker A / Worker B 地址。
3. 登录、发帖、私信、群聊等核心逻辑都在网页端；App 不做第二套 UI，因此网页端更新后 App 内自动同步。

## 首版建议交付顺序

| 阶段 | 目标 | 预计 |
|---|---|---|
| Phase 0 | 环境搭建 + 真机 WebView 能力验证 | 1–2 人天 |
| Phase 1 | 可安装的 MVP 外壳（节点输入、WebView、文件选择、返回键、权限） | 4–6 人天 |
| Phase 2 | 原生三框登录 + 网页自动填充 + 保持登录 | 3–5 人天 |
| Phase 3 | Blob 下载、通话/扫码、移动端真机回归 | 5–8 人天 |
| Phase 4 | 签名 release APK、CI、发布说明 | 2–3 人天 |

> 详细任务、验收标准、风险与待确认事项见 [docs/PLAN.md](docs/PLAN.md)。

## 许可

本项目以 **AGPL-3.0-only** 开源，全文见 [LICENSE](./LICENSE) 与 [NOTICE](./NOTICE)。

- 个人安装、修改、商用都可以，但必须遵守 AGPL。
- 把修改版作为网络服务提供时，要向该服务的用户提供对应源码（AGPL §13）。
- 闭源分发、闭源托管服务或嵌入闭源商业产品，需要单独取得[商业授权](./COMMERCIAL_LICENSE.md)。
