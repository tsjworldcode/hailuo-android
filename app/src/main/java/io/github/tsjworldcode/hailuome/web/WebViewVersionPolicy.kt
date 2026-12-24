package io.github.tsjworldcode.hailuome.web

import android.content.Context
import android.content.pm.PackageInfo
import androidx.webkit.WebViewCompat

/**
 * 系统 WebView 版本门槛。
 *
 * 海螺网页端由 Astro/Preact 构建，使用了可选链、空值合并等现代 JS 语法；
 * 实测 Android 10 镜像自带的 WebView 74（2019）会直接 SyntaxError 导致登录页不渲染。
 * 因此启动时检查 WebView 主版本，过低时给出明确升级提示，避免用户面对空白壳页面。
 */
object WebViewVersionPolicy {
    const val MIN_MAJOR_VERSION = 100

    data class Info(
        val packageName: String?,
        val versionName: String?,
        val majorVersion: Int?,
    )

    fun current(context: Context): Info {
        val pkg: PackageInfo? = WebViewCompat.getCurrentWebViewPackage(context)
        return Info(
            packageName = pkg?.packageName,
            versionName = pkg?.versionName,
            majorVersion = parseMajor(pkg?.versionName),
        )
    }

    fun parseMajor(versionName: String?): Int? =
        versionName?.trim()?.substringBefore('.')?.toIntOrNull()

    fun isSupported(info: Info): Boolean =
        (info.majorVersion ?: 0) >= MIN_MAJOR_VERSION
}
