# 发布说明草稿：海螺节点 Web 入口迁移到 Workers Static Assets

> 状态：草稿（对应 `hailuo-node-cf` P2W M5/M6 迁移；**尚未发布**，待 M6 单节点灰度与 Android 回归确认后定稿）
> 日期：2026-12-27

## 对 Android 用户的影响

- 节点网页端地址格式从 `https://<hailuo-web-…>.pages.dev` 迁移为 `https://<hailuo-web-…>.<account-subdomain>.workers.dev`（或节点自定义域名）。
- **旧 `*.pages.dev` 地址保留作回滚**，迁移期仍可访问；若站主切换了地址，请在 App 设置中更新「节点网址」并重新登录。
- App 的节点地址校验逻辑不变：只接受 HTTPS 站点根地址，不直连 Worker A / Worker B，登录仍在页面上下文完成（PBKDF2 / vault / 私信密钥初始化不受影响）。
- 本版本仅同步占位文案/文档示例（`https://你的节点.workers.dev`，并保留旧 `pages.dev` 兼容示例）；`WebOrigin.parse` 行为无变化。

## 验收提醒

- 待 M6/M7 灰度完成后，使用新 Web Worker 地址在 Android 模拟器复验：节点地址校验 → 页面登录 → 发帖/读 Feed/图片/私信 → 下拉刷新 → 返回键/退出登录。
- 若新地址在部分网络不可达，可暂时切回旧 `*.pages.dev` 节点地址（回滚预案见 `hailuo-node-cf/docs/pages-to-workers-static-assets-migration-report.md`）。

## 未变更

- 无接口/DTO 变化；无 Worker A 公网地址暴露；不新增权限。
