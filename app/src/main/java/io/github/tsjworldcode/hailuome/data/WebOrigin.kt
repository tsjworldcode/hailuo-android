package io.github.tsjworldcode.hailuome.data

import java.net.URI

/** 规范化后的节点网页端根地址（例如 https://hailuo-web-xxx.workers.dev；旧节点也兼容 https://xxx.pages.dev）。 */
data class NodeOrigin(
    val origin: String,
    val host: String,
    /** 是否忽略了输入的路径、查询参数或片段（App 只使用站点根地址）。 */
    val ignoredPathOrQuery: Boolean,
)

sealed interface NodeUrlResult {
    data class Ok(val node: NodeOrigin) : NodeUrlResult
    data class Error(val message: String) : NodeUrlResult
}

/**
 * 节点网页地址解析与规范化。
 *
 * 规则：仅 HTTPS；debug 构建可额外允许本机联调地址的明文 HTTP；
 * 拒绝网址内嵌账号密码；统一转为小写域名并去掉默认端口；只保留 origin。
 */
object WebOrigin {
    private val localHttpHosts = setOf("localhost", "127.0.0.1", "10.0.2.2")

    fun parse(raw: String, allowLocalHttp: Boolean = false): NodeUrlResult {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return NodeUrlResult.Error("请输入节点网址")
        if (trimmed.any { it.isWhitespace() }) return NodeUrlResult.Error("网址不能包含空格")

        val candidate = if (trimmed.contains("://")) trimmed else "https://$trimmed"
        val uri: URI = try {
            URI(candidate)
        } catch (_: Exception) {
            return NodeUrlResult.Error("网址格式不正确")
        }

        val scheme = uri.scheme?.lowercase() ?: return NodeUrlResult.Error("网址格式不正确")
        val host = uri.host?.lowercase()?.takeIf { it.isNotBlank() }
            ?: return NodeUrlResult.Error("网址格式不正确")

        val isAllowedLocalHttp = allowLocalHttp && scheme == "http" && host in localHttpHosts
        if (scheme != "https" && !isAllowedLocalHttp) {
            return NodeUrlResult.Error("仅支持 HTTPS 节点网址")
        }
        if (uri.rawUserInfo != null || uri.rawAuthority?.contains('@') == true) {
            return NodeUrlResult.Error("网址不能包含账号或密码")
        }

        val port = uri.port
        if (port == 0 || port < -1 || port > 65535) {
            return NodeUrlResult.Error("网址端口不正确")
        }
        val defaultPort = if (isAllowedLocalHttp) 80 else 443
        val effectivePort = if (port == -1) defaultPort else port

        val origin = buildString {
            append(scheme)
            append("://")
            append(host)
            if (effectivePort != defaultPort) {
                append(':')
                append(effectivePort)
            }
        }
        val path = uri.rawPath.orEmpty()
        val ignoredPathOrQuery =
            (path.isNotEmpty() && path != "/") || uri.rawQuery != null || uri.rawFragment != null

        return NodeUrlResult.Ok(NodeOrigin(origin = origin, host = host, ignoredPathOrQuery = ignoredPathOrQuery))
    }
}
