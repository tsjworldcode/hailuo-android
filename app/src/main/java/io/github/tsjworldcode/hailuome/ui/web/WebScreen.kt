package io.github.tsjworldcode.hailuome.ui.web

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.os.SystemClock
import android.webkit.PermissionRequest
import android.webkit.SslErrorHandler
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import io.github.tsjworldcode.hailuome.data.SessionVault
import io.github.tsjworldcode.hailuome.web.FileChooserSupport
import io.github.tsjworldcode.hailuome.web.HailuoAppBridge
import io.github.tsjworldcode.hailuome.web.HailuoWebViewFactory
import io.github.tsjworldcode.hailuome.web.OriginPolicy

private class WebViewHolder {
    var webView: WebView? = null
    var appBridge: HailuoAppBridge? = null
}

private data class PendingWebPermission(
    val request: PermissionRequest,
    /** WebView 资源名 → Android 运行时权限名。 */
    val resourcePermissions: Map<String, String>,
)

/**
 * WebView 容器：
 * - 只允许当前节点 origin 留在 WebView 内，其他链接交给系统浏览器
 * - 文件选择、麦克风/摄像头权限通过原生权限流程处理
 * - HTTPS 证书错误一律拒绝
 * - 已登录根页面返回键触发网页自带的「退出登录」入口；网页登录页的「退出」/返回键直接退出 App
 * - 通过 HailuoAppBridge 向当前节点页面提供 Keystore 登录态（W2 保持登录 / W3 Blob 保存）
 * - 新版登录流程：首屏只填节点网址；用户名/密码/TOTP 只在节点网页端登录页输入一次
 */
@Composable
fun WebScreen(
    origin: String,
    sessionVault: SessionVault,
    onSwitchNode: () -> Unit,
) {
    val context = LocalContext.current
    val holder = remember { WebViewHolder() }
    val hasStoredSession = remember { sessionVault.has(origin) }
    var progress by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    // WebView 首次加载完成不等于已有可见内容（远程 JS/登录页初始化期间会白板）；
    // 轮询到可见登录页/导航才隐藏原生品牌加载页。
    var pageReady by remember { mutableStateOf(false) }
    var paintPollToken by remember { mutableIntStateOf(0) }
    var loadError by remember { mutableStateOf<String?>(null) }
    // 当前是否已进入已登录主页；未进入主页时在网页登录页左上角显示原生退出入口。
    var authCompleted by remember { mutableStateOf(false) }

    fun pollForAuthCompleted(view: WebView, token: Int) {
        if (token != paintPollToken || authCompleted) return
        view.evaluateJavascript(AUTH_PROBE_JS) { raw ->
            if (token != paintPollToken) return@evaluateJavascript
            val state = raw?.trim()?.removeSurrounding("\"") ?: ""
            if (state == "authed") {
                authCompleted = true
            } else if (loadError == null && holder.webView === view) {
                view.postDelayed({ pollForAuthCompleted(view, token) }, 500)
            }
        }
    }

    fun pollForPaintedContent(view: WebView, token: Int, startedAtMs: Long) {
        if (token != paintPollToken) return
        view.evaluateJavascript(PAINT_PROBE_JS) { raw ->
            if (token != paintPollToken) return@evaluateJavascript
            val state = raw?.trim()?.removeSurrounding("\"") ?: ""
            val elapsed = SystemClock.elapsedRealtime() - startedAtMs
            val ready = when (state) {
                // 已登录主页 / 网页登录页（含 TOTP、错误提示）都已有可见内容
                "authed", "manual", "login-idle" -> true
                // 旧节点没有 auth-phase 标记：稍等 SSR/hydration 后回退到可见内容判断
                "legacy:1" -> elapsed >= 1200
                else -> false
            }
            if (ready) {
                pageReady = true
                if (state == "authed") {
                    authCompleted = true
                } else {
                    pollForAuthCompleted(view, token)
                }
            } else if (loadError == null && holder.webView === view) {
                view.postDelayed({ pollForPaintedContent(view, token, startedAtMs) }, 200)
            }
        }
    }

    var pendingFileCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    var pendingPermission by remember { mutableStateOf<PendingWebPermission?>(null) }

    val fileChooserLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val callback = pendingFileCallback
        pendingFileCallback = null
        callback?.onReceiveValue(FileChooserSupport.extractUris(result.resultCode, result.data))
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        val pending = pendingPermission
        pendingPermission = null
        if (pending != null) {
            val grantedResources = pending.resourcePermissions
                .filterValues { grants[it] == true }
                .keys
                .toTypedArray()
            if (grantedResources.isEmpty()) pending.request.deny() else pending.request.grant(grantedResources)
        }
    }

    fun exitApp() {
        (context as? Activity)?.finish()
    }

    BackHandler(enabled = true) {
        val webView = holder.webView
        when {
            webView == null -> exitApp()
            // 同源页面/弹窗历史：先交给 WebView 后退
            webView.canGoBack() -> webView.goBack()
            // 加载中、加载失败：与页面上的原生「返回节点页 / 退出」一致，回节点输入页
            !pageReady || loadError != null -> onSwitchNode()
            // 已登录根页面：与网页右上角「退出」一致，复用网页退出确认 → 清本机登录态/缓存 → 回登录页；
            // 网页登录页等没有退出入口的页面：直接退出 App，不再多一步回到节点输入页
            else -> webView.evaluateJavascript(TRIGGER_WEB_LOGOUT_JS) { raw ->
                val result = raw?.trim()?.removeSurrounding("\"") ?: ""
                if (result != "clicked" && result != "dismissed") exitApp()
            }
        }
    }

    // Android 15+ 强制 edge-to-edge：给 WebView 留出系统栏/输入法安全区，避免网页内容与状态栏重叠。
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { viewContext ->
                HailuoWebViewFactory.create(viewContext).apply {
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                            handleNavigation(viewContext, origin, request.url)

                        override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                            loading = true
                            loadError = null
                            paintPollToken += 1
                        }

                        override fun onPageFinished(view: WebView, url: String?) {
                            loading = false
                            if (!pageReady) {
                                pollForPaintedContent(view, paintPollToken, SystemClock.elapsedRealtime())
                            } else {
                                // 整页刷新（例如退出登录回到登录门禁）后重新同步认证态，决定是否显示退出入口
                                authCompleted = false
                                pollForAuthCompleted(view, paintPollToken)
                            }
                        }

                        override fun onReceivedError(
                            view: WebView,
                            request: WebResourceRequest,
                            error: WebResourceError,
                        ) {
                            if (!request.isForMainFrame) return
                            loading = false
                            paintPollToken += 1
                            loadError = errorMessage(error.errorCode)
                        }

                        override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
                            handler.cancel()
                            loading = false
                            paintPollToken += 1
                            loadError = "节点 HTTPS 证书校验失败，已停止加载。"
                        }
                    }

                    webChromeClient = object : WebChromeClient() {
                        override fun onProgressChanged(view: WebView, newProgress: Int) {
                            progress = newProgress
                            if (newProgress >= 100) loading = false
                        }

                        override fun onShowFileChooser(
                            webView: WebView,
                            filePathCallback: ValueCallback<Array<Uri>>,
                            fileChooserParams: FileChooserParams,
                        ): Boolean {
                            pendingFileCallback?.onReceiveValue(null)
                            pendingFileCallback = filePathCallback
                            return try {
                                fileChooserLauncher.launch(
                                    FileChooserSupport.createPickerIntent(fileChooserParams),
                                )
                                true
                            } catch (_: Exception) {
                                pendingFileCallback = null
                                filePathCallback.onReceiveValue(null)
                                false
                            }
                        }

                        override fun onPermissionRequest(request: PermissionRequest) {
                            val requestOrigin = request.origin?.toString()
                            if (requestOrigin == null || !OriginPolicy.sameOrigin(origin, requestOrigin)) {
                                request.deny()
                                return
                            }
                            val resourcePermissions = request.resources.mapNotNull { resource ->
                                val permission = when (resource) {
                                    PermissionRequest.RESOURCE_AUDIO_CAPTURE -> Manifest.permission.RECORD_AUDIO
                                    PermissionRequest.RESOURCE_VIDEO_CAPTURE -> Manifest.permission.CAMERA
                                    else -> null
                                } ?: return@mapNotNull null
                                resource to permission
                            }.toMap()
                            if (resourcePermissions.isEmpty()) {
                                request.deny()
                                return
                            }
                            val missing = resourcePermissions.values
                                .distinct()
                                .filter {
                                    ContextCompat.checkSelfPermission(viewContext, it) != PackageManager.PERMISSION_GRANTED
                                }
                            if (missing.isEmpty()) {
                                request.grant(resourcePermissions.keys.toTypedArray())
                            } else {
                                pendingPermission?.request?.deny()
                                pendingPermission = PendingWebPermission(request, resourcePermissions)
                                permissionLauncher.launch(missing.toTypedArray())
                            }
                        }
                    }

                    holder.webView = this
                    val bridge = HailuoAppBridge(
                        context = viewContext.applicationContext,
                        origin = origin,
                        sessionVault = sessionVault,
                    )
                    holder.appBridge = bridge
                    // 冷启动/重进节点：若本机 Keystore 有该节点 JWT，则在文档开始时注入 sessionStorage
                    bridge.attach(this, sessionVault.get(origin))
                    loadUrl(origin)
                }
            },
            onRelease = { view ->
                holder.webView = null
                holder.appBridge?.close()
                holder.appBridge = null
                pendingFileCallback?.onReceiveValue(null)
                pendingFileCallback = null
                pendingPermission?.request?.deny()
                pendingPermission = null
                view.stopLoading()
                view.destroy()
            },
        )

        val error = loadError
        if (error != null) {
            Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = "无法打开节点",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = error,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(24.dp))
                    Button(onClick = {
                        loadError = null
                        pageReady = false
                        authCompleted = false
                        paintPollToken += 1
                        loading = true
                        holder.webView?.loadUrl(origin)
                    }) {
                        Text("重试")
                    }
                    Spacer(Modifier.height(4.dp))
                    TextButton(onClick = onSwitchNode) {
                        Text("返回节点页")
                    }
                }
            }
        } else if (!pageReady) {
            NodeLoadingOverlay(
                progress = progress,
                loggingIn = hasStoredSession,
                onExit = onSwitchNode,
                modifier = Modifier.fillMaxSize(),
            )
        } else if (loading) {
            LinearProgressIndicator(
                progress = { if (progress in 0..100) progress / 100f else 0f },
                modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter),
            )
        }

        // 网页登录页（首次登录或保持登录失效）时，左上角提供原生退出/返回节点页入口。
        if (loadError == null && pageReady && !authCompleted) {
            Surface(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 12.dp, top = 12.dp),
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                tonalElevation = 2.dp,
                shadowElevation = 2.dp,
            ) {
                TextButton(onClick = { exitApp() }) {
                    Text("退出")
                }
            }
        }
    }

}

/** true 表示由 App 拦截并处理，WebView 不再加载该地址。 */
private fun handleNavigation(context: Context, origin: String, uri: Uri?): Boolean {
    if (uri == null) return true
    val scheme = uri.scheme?.lowercase()
    if (scheme == "about" && uri.toString() == "about:blank") return false
    if (scheme != "http" && scheme != "https") {
        if (scheme == "mailto" || scheme == "tel") openExternally(context, uri)
        return true
    }
    if (OriginPolicy.sameOrigin(origin, uri.toString())) return false
    openExternally(context, uri)
    return true
}

private fun openExternally(context: Context, uri: Uri) {
    try {
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        // 没有可处理该链接的应用：留在当前页面，不崩溃。
    }
}

/**
 * 已登录根页面按系统返回键时，点击网页自带的「退出」按钮（移动端顶栏 / 桌面侧栏），
 * 复用网页同一套退出确认弹窗与退出清理（清 JWT、原生保持登录会话、本地库后回登录页）。
 * - 退出确认弹窗已打开：再按返回等同取消（网页弹窗监听 Escape），只关闭弹窗；
 * - 加载中 / 加载失败：与页面上的原生「退出 / 返回节点页」一致，回节点输入页；
 * - 找不到退出按钮（网页登录页/旧节点无导航）：直接退出 App（Activity.finish），不再多一步回节点输入页。
 */
private const val TRIGGER_WEB_LOGOUT_JS = "(function(){try{" +
    "var openDialog=document.getElementById('logout-confirm-title');" +
    "if(openDialog){window.dispatchEvent(new KeyboardEvent('keydown',{key:'Escape',bubbles:true}));return 'dismissed';}" +
    "var btn=document.querySelector('nav[aria-label=\"移动端顶栏\"] button')" +
    "||document.querySelector('aside[aria-label=\"主导航\"] button[aria-label]');" +
    "if(!btn||btn.disabled)return 'not-found';" +
    "btn.click();return 'clicked';" +
    "}catch(e){return 'error';}})()"

/**
 * 判断 WebView 的登录/首屏阶段：
 * - 新版网页端由 SiteAuthGate 暴露 data-hailuo-auth-phase（authed/login/checking）；
 * - 初始化/恢复登录（checking）保持原生品牌加载页，直到进入主页或出现网页登录页；
 * - 旧节点无 data 标记时回退到 legacy:可见内容 判断。
 */
private const val PAINT_PROBE_JS = "(function(){try{" +
    "var d=document.documentElement.dataset||{};" +
    "var visible='0';" +
    "var u=document.querySelector('#gate-username');if(u&&u.getClientRects().length>0)visible='1';" +
    "var n=document.querySelector('nav[aria-label=\"移动端顶栏\"],nav[aria-label=\"主导航\"]');" +
    "if(n&&n.getClientRects().length>0)visible='1';" +
    "if(visible==='0'){var b=document.body;if(b&&(b.innerText||'').trim().length>12)visible='1';}" +
    "if(!d.hailuoAuthPhase)return 'legacy:'+visible;" +
    "if(d.hailuoAuthPhase==='authed')return 'authed';" +
    "if(d.hailuoAuthPhase==='login'){" +
    "if(d.hailuoLoginPending==='1')return 'pending';" +
    "if(d.hailuoLoginError==='1'||d.hailuoLoginStep==='totp')return 'manual';" +
    "return 'login-idle';}" +
    "return 'pending';" +
    "}catch(e){return 'pending';}})()"

/** 判断是否已真正进入已登录主页（用于隐藏登录页上的原生退出胶囊）。 */
private const val AUTH_PROBE_JS = "(function(){try{" +
    "var d=document.documentElement.dataset||{};" +
    "if(d.hailuoAuthPhase)return d.hailuoAuthPhase==='authed'?'authed':'login';" +
    "var u=document.querySelector('#gate-username,#gate-totp');if(u)return 'login';" +
    "var n=document.querySelector('nav[aria-label=\"移动端顶栏\"],nav[aria-label=\"主导航\"]');" +
    "return n&&n.getClientRects().length>0?'authed':'login';" +
    "}catch(e){return 'login';}})()"

private fun errorMessage(code: Int): String = when (code) {
    WebViewClient.ERROR_HOST_LOOKUP -> "无法解析节点域名，请检查节点网址是否正确。"
    WebViewClient.ERROR_TIMEOUT -> "连接节点超时，请检查网络后重试。"
    WebViewClient.ERROR_CONNECT -> "无法连接到节点，请检查网络后重试。"
    WebViewClient.ERROR_BAD_URL -> "节点网址格式不正确。"
    else -> "加载节点失败，请检查网络或节点状态后重试。"
}
