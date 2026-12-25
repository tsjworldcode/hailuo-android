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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.AlertDialog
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
import io.github.tsjworldcode.hailuome.data.LoginCredentials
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
 * - HTTPS 证书错误一律拒绝；根页面返回键弹出原生菜单
 * - 通过 HailuoAppBridge 向当前节点页面提供首屏登录凭据与 Keystore 登录态（W1/W2）
 */
@Composable
fun WebScreen(
    origin: String,
    initialLogin: LoginCredentials?,
    rememberLogin: Boolean,
    sessionVault: SessionVault,
    onCredentialsConsumed: () -> Unit,
    onSwitchNode: () -> Unit,
) {
    val context = LocalContext.current
    val holder = remember { WebViewHolder() }
    var progress by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    // WebView 首次加载完成不等于已有可见内容（远程 JS/登录页初始化期间会白板）；
    // 轮询到可见登录页/导航才隐藏原生品牌加载页。
    var pageReady by remember { mutableStateOf(false) }
    var paintPollToken by remember { mutableIntStateOf(0) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var showRootMenu by remember { mutableStateOf(false) }
    val loginFlow = remember { initialLogin != null }

    fun pollForPaintedContent(view: WebView, token: Int) {
        if (token != paintPollToken) return
        view.evaluateJavascript(PAINT_PROBE_JS) { result ->
            if (token != paintPollToken) return@evaluateJavascript
            if (result == "\"1\"" || result == "1") {
                pageReady = true
            } else if (loadError == null && holder.webView === view) {
                view.postDelayed({ pollForPaintedContent(view, token) }, 200)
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

    BackHandler(enabled = true) {
        val webView = holder.webView
        if (webView != null && webView.canGoBack()) {
            webView.goBack()
        } else {
            showRootMenu = true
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
                            pollForPaintedContent(view, paintPollToken)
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
                        rememberLogin = rememberLogin,
                        initialCredentials = initialLogin,
                        sessionVault = sessionVault,
                        onCredentialsConsumed = onCredentialsConsumed,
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
                loggingIn = loginFlow,
                modifier = Modifier.fillMaxSize(),
            )
        } else if (loading) {
            LinearProgressIndicator(
                progress = { if (progress in 0..100) progress / 100f else 0f },
                modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter),
            )
        }
    }

    if (showRootMenu) {
        AlertDialog(
            onDismissRequest = { showRootMenu = false },
            title = { Text("海螺节点") },
            text = { Text(origin) },
            confirmButton = {
                TextButton(onClick = {
                    showRootMenu = false
                    holder.webView?.reload()
                }) {
                    Text("刷新页面")
                }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        showRootMenu = false
                        onSwitchNode()
                    }) {
                        Text("切换节点")
                    }
                    TextButton(onClick = { showRootMenu = false }) {
                        Text("取消")
                    }
                }
            },
        )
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

/** 判断 WebView 是否已经绘制出可见内容（登录表单，或顶栏/侧栏导航）。 */
private const val PAINT_PROBE_JS = "(function(){try{" +
    "var u=document.querySelector('#gate-username');if(u&&u.getClientRects().length>0)return '1';" +
    "var n=document.querySelector('nav[aria-label=\"移动端顶栏\"],nav[aria-label=\"主导航\"]');" +
    "if(n&&n.getClientRects().length>0)return '1';" +
    "var b=document.body;return b&&(b.innerText||'').trim().length>12?'1':'0';" +
    "}catch(e){return '0';}})()"

private fun errorMessage(code: Int): String = when (code) {
    WebViewClient.ERROR_HOST_LOOKUP -> "无法解析节点域名，请检查节点网址是否正确。"
    WebViewClient.ERROR_TIMEOUT -> "连接节点超时，请检查网络后重试。"
    WebViewClient.ERROR_CONNECT -> "无法连接到节点，请检查网络后重试。"
    WebViewClient.ERROR_BAD_URL -> "节点网址格式不正确。"
    else -> "加载节点失败，请检查网络或节点状态后重试。"
}
