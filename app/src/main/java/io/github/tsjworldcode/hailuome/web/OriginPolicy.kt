package io.github.tsjworldcode.hailuome.web

import android.net.Uri

/** 节点 origin 判定：只允许当前节点的同源页面留在 WebView 中。 */
object OriginPolicy {
    fun sameOrigin(baseOrigin: String, url: String): Boolean {
        val base = Uri.parse(baseOrigin)
        val target = Uri.parse(url)
        if (base.scheme.isNullOrBlank() || target.scheme.isNullOrBlank()) return false
        if (!base.scheme.equals(target.scheme, ignoreCase = true)) return false
        val baseHost = base.host?.lowercase() ?: return false
        val targetHost = target.host?.lowercase() ?: return false
        if (baseHost != targetHost) return false
        return effectivePort(base) == effectivePort(target)
    }

    private fun effectivePort(uri: Uri): Int {
        if (uri.port != -1) return uri.port
        return when (uri.scheme?.lowercase()) {
            "https" -> 443
            "http" -> 80
            else -> -1
        }
    }
}
