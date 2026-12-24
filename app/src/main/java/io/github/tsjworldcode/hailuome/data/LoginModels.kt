package io.github.tsjworldcode.hailuome.data

/** 原生首屏收集的登录凭据：仅保存在内存，不落盘、不参与进程重建恢复。 */
data class LoginCredentials(
    val username: String,
    val password: String,
)

/** 首屏点击「登录并打开」时的完整请求。 */
data class NodeConnectRequest(
    val origin: String,
    val username: String,
    val password: String,
    val rememberLogin: Boolean,
)

/** 最近使用的节点（只保存 origin 与最近用户名，不保存密码）。 */
data class RecentNode(
    val origin: String,
    val username: String = "",
)
