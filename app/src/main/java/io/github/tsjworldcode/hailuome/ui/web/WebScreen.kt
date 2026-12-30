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
import android.view.ViewGroup
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import io.github.tsjworldcode.hailuome.data.SessionVault
import io.github.tsjworldcode.hailuome.web.FileChooserSupport
import io.github.tsjworldcode.hailuome.web.HailuoAppBridge
import io.github.tsjworldcode.hailuome.web.HailuoWebViewFactory
import io.github.tsjworldcode.hailuome.web.OriginPolicy

private class WebViewHolder {
    var webView: WebView? = null
    var appBridge: HailuoAppBridge? = null
    var refreshLayout: SwipeRefreshLayout? = null
    var refreshTimeout: Runnable? = null

    /** 网页时间线是否停在顶部；由注入 JS 的滚动/触摸上报更新，供 SwipeRefreshLayout 判断能否下拉刷新。 */
    @Volatile
    var pageAtTop: Boolean = true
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
 * - 已登录根页面返回键触发网页自带的「退出登录」入口；网页登录页的「返回」/返回键回到节点地址输入页
 * - WebView 渲染进程异常退出时重建 WebView 并重新加载，避免白屏
 * - 已登录页面在顶部下拉刷新：原生 SwipeRefreshLayout 优先请求网页页内刷新时间线，旧节点回退 reload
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
    // WebView 渲染进程崩溃/被回收后递增，强制重建 AndroidView，避免残留白屏。
    var webViewGeneration by remember { mutableIntStateOf(0) }
    val backgroundColor = MaterialTheme.colorScheme.background.toArgb()

    fun pollForAuthCompleted(view: WebView, token: Int) {
        if (token != paintPollToken || authCompleted || holder.webView !== view) return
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
        if (token != paintPollToken || holder.webView !== view) return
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

    fun stopPullRefresh() {
        holder.refreshTimeout?.let { holder.refreshLayout?.removeCallbacks(it) }
        holder.refreshTimeout = null
        holder.refreshLayout?.isRefreshing = false
    }

    BackHandler(enabled = true) {
        val webView = holder.webView
        when {
            webView == null -> onSwitchNode()
            // 同源页面/弹窗历史：先交给 WebView 后退
            webView.canGoBack() -> webView.goBack()
            // 加载中、加载失败、网页登录页：回到节点地址输入页
            !pageReady || loadError != null || !authCompleted -> onSwitchNode()
            // 已登录根页面：与网页右上角「退出」一致，复用网页退出确认 → 清本机登录态/缓存 → 回登录页；
            // 找不到退出入口时也回到节点输入页，而不是直接关闭 App。
            else -> webView.evaluateJavascript(TRIGGER_WEB_LOGOUT_JS) { raw ->
                val result = raw?.trim()?.removeSurrounding("\"") ?: ""
                if (result != "clicked" && result != "dismissed") onSwitchNode()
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
        key(webViewGeneration) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { viewContext ->
                    val webView = HailuoWebViewFactory.create(viewContext).apply {
                        setBackgroundColor(backgroundColor)
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                // 只拦截主框架外链；iframe 子框架（YouTube/Vimeo/Bilibili 视频播放器）必须留在 WebView 内加载
                                if (!request.isForMainFrame) return false
                                return handleNavigation(viewContext, origin, request.url)
                            }

                            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                                if (holder.webView !== view) return
                                loading = true
                                loadError = null
                                holder.pageAtTop = true
                                paintPollToken += 1
                            }

                            override fun onPageFinished(view: WebView, url: String?) {
                                if (holder.webView !== view) return
                                loading = false
                                stopPullRefresh()
                                // 注入滚动/触摸位置跟踪，供原生判断「是否在顶部」才允许下拉刷新
                                view.evaluateJavascript(PAGE_SCROLL_TRACKER_JS) {}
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
                                if (!request.isForMainFrame || holder.webView !== view) return
                                loading = false
                                stopPullRefresh()
                                paintPollToken += 1
                                loadError = errorMessage(error.errorCode)
                            }

                            override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
                                handler.cancel()
                                if (holder.webView !== view) return
                                loading = false
                                stopPullRefresh()
                                paintPollToken += 1
                                loadError = "节点 HTTPS 证书校验失败，已停止加载。"
                            }

                            override fun onRenderProcessGone(
                                view: WebView,
                                detail: RenderProcessGoneDetail,
                            ): Boolean {
                                if (holder.webView !== view) return true
                                // 退出重开或内存回收后渲染进程可能已崩溃：旧 WebView 会一直白屏，必须重建并重新加载。
                                paintPollToken += 1
                                pageReady = false
                                authCompleted = false
                                loadError = null
                                loading = true
                                progress = 0
                                webViewGeneration += 1
                                return true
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
                        onPageScrollTop = { atTop -> holder.pageAtTop = atTop },
                        onPullRefreshDone = { stopPullRefresh() },
                    )
                    holder.appBridge = bridge
                    tag = bridge
                    // 冷启动/重进节点：若本机 Keystore 有该节点 JWT，则在文档开始时注入 sessionStorage
                    bridge.attach(this, sessionVault.get(origin))
                    // 等 WebView 挂到窗口后再 loadUrl，避免退出后立即重开时在未附着状态加载成白屏
                    post {
                        if (holder.webView === this && holder.appBridge === bridge) {
                            loadUrl(origin)
                        }
                    }
                }

                // 原生下拉刷新：已登录且网页滚到顶部才拦截下拉，reload 当前页刷新时间线
                val refreshLayout = SwipeRefreshLayout(viewContext)
                refreshLayout.setBackgroundColor(backgroundColor)
                refreshLayout.setOnChildScrollUpCallback { _, _ ->
                    !pageReady || loading || loadError != null || !authCompleted || !holder.pageAtTop
                }
                refreshLayout.setOnRefreshListener {
                    val current = holder.webView
                    if (current != null && pageReady && !loading && loadError == null) {
                        holder.pageAtTop = true
                        holder.refreshTimeout?.let { refreshLayout.removeCallbacks(it) }
                        val timeout = Runnable {
                            if (holder.refreshLayout === refreshLayout) refreshLayout.isRefreshing = false
                        }
                        holder.refreshTimeout = timeout
                        refreshLayout.postDelayed(timeout, PULL_REFRESH_TIMEOUT_MS)
                        // 优先请求新版网页页内刷新（只重新 loadFeed，不整页重载）；
                        // 网页未取消事件（旧节点/非时间线页面）时回退整页 reload。
                        current.evaluateJavascript(TRIGGER_WEB_PULL_REFRESH_JS) { raw ->
                            val result = raw?.trim()?.removeSurrounding("\"") ?: ""
                            if (result != "handled" && holder.webView === current) current.reload()
                        }
                    } else {
                        refreshLayout.isRefreshing = false
                    }
                }
                refreshLayout.addView(
                    webView,
                    ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
                )
                holder.refreshLayout = refreshLayout
                refreshLayout
            },
                onRelease = { view ->
                    val releasedWebView = (view as? ViewGroup)?.getChildAt(0) as? WebView
                    val releasedBridge = releasedWebView?.tag as? HailuoAppBridge
                    if (releasedWebView != null && holder.webView === releasedWebView) {
                        // 取消还在排队的页面探测/认证轮询，避免退出时对已销毁的 WebView 调 evaluateJavascript。
                        paintPollToken += 1
                        holder.webView = null
                        holder.refreshTimeout?.let { holder.refreshLayout?.removeCallbacks(it) }
                        holder.refreshTimeout = null
                        holder.refreshLayout = null
                        if (holder.appBridge === releasedBridge) holder.appBridge = null
                    }
                    releasedBridge?.close()
                    pendingFileCallback?.onReceiveValue(null)
                    pendingFileCallback = null
                    pendingPermission?.request?.deny()
                    pendingPermission = null
                    releasedWebView?.stopLoading()
                    releasedWebView?.destroy()
                    (view as? ViewGroup)?.removeAllViews()
                },
            )
        }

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

        // 网页登录页（首次登录或保持登录失效）时，左上角提供原生返回节点地址输入页入口。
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
                TextButton(onClick = onSwitchNode) {
                    Text("返回节点页")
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

/** 下拉刷新等待页面加载/网页页内刷新完成的兜底时长：超时仍未结束就收起刷新指示。 */
private const val PULL_REFRESH_TIMEOUT_MS = 15_000L

/**
 * 优先请求新版网页页内刷新时间线（只重新 loadFeed，不整页重载）：
 * 网页监听 window `hailuo:pull-refresh` 并同步 preventDefault 表示接管，完成后经既有桥接上报
 * `pullRefreshDone`；未接管（旧节点或非时间线页面）返回 unsupported，由原生回退 webView.reload()。
 */
private val TRIGGER_WEB_PULL_REFRESH_JS = """
(function(){
  try {
    var event = new CustomEvent('hailuo:pull-refresh', { cancelable: true });
    var notHandled = window.dispatchEvent(event);
    return notHandled ? 'unsupported' : 'handled';
  } catch (e) { return 'error'; }
})()
""".trimIndent()

/**
 * 下拉刷新滚动位置跟踪 + 图片灯箱手势保护（由 App 在 onPageFinished 注入；不改网页端、不新增依赖）：
 * - 监听任意滚动容器（捕获阶段 scroll，覆盖 main.hailuo-main-scroll 与消息/群聊内嵌滚动列表）
 *   及 touchstart 落点所在可滚动祖先，滚动后/换页后通过既有 WebMessageListener 单向上报 atTop；
 * - 原生 SwipeRefreshLayout 用该状态决定「在顶部下拉才刷新、滚动中下拉只滚页面」；
 * - 图片灯箱打开时：给灯箱补 touch-action:none（兼容未带该样式的老节点，避免 WebView 把双指缩放/拖动
 *   当成浏览器手势取消 pointer 事件），并上报 atTop=false 让原生下拉刷新暂时让出手势，防止上下移动图片被刷新拦截；
 * - 兼容 Astro ViewTransitions（astro:after-swap / astro:page-load 后重新上报）。
 */
private val PAGE_SCROLL_TRACKER_JS = """
(function(){
  try {
    var bridge = window.hailuoAndroidBridge;
    if (!bridge || typeof bridge.postMessage !== 'function') return 'no-bridge';
    // 图片灯箱手势锁：新版网页自带 data-hailuo-image-lightbox + touch-action:none；老节点由下面按结构补标记
    var styleId = 'hailuo-app-gesture-style';
    if (!document.getElementById(styleId)) {
      var style = document.createElement('style');
      style.id = styleId;
      style.textContent = '[data-hailuo-image-lightbox],[data-hailuo-app-gesture-lock="true"]{touch-action:none!important;}';
      (document.head || document.documentElement).appendChild(style);
    }
    function isImageLightbox(el) {
      if (!el || el.nodeType !== 1) return false;
      if (el.hasAttribute('data-hailuo-image-lightbox')) return true;
      // 老节点 ImageLightbox 结构：全屏 fixed 的 role=dialog[aria-modal=true] 且内含图片
      if (el.getAttribute('role') !== 'dialog' || el.getAttribute('aria-modal') !== 'true') return false;
      if (!el.querySelector('img')) return false;
      try {
        var style = getComputedStyle(el);
        return style.position === 'fixed' && style.display !== 'none' && style.visibility !== 'hidden';
      } catch (e) { return false; }
    }
    function markImageLightboxes() {
      try {
        var list = document.querySelectorAll('[data-hailuo-image-lightbox],[role="dialog"][aria-modal="true"]');
        for (var i = 0; i < list.length; i++) {
          if (isImageLightbox(list[i])) list[i].setAttribute('data-hailuo-app-gesture-lock', 'true');
        }
      } catch (e) {}
    }
    function hasOpenImageLightbox() {
      try {
        var list = document.querySelectorAll('[data-hailuo-image-lightbox],[data-hailuo-app-gesture-lock="true"]');
        for (var i = 0; i < list.length; i++) {
          if (isImageLightbox(list[i]) && list[i].getClientRects().length > 0) return true;
        }
      } catch (e) {}
      return false;
    }
    markImageLightboxes();
    if (window.__hailuoScrollTopBound) return 'bound';
    window.__hailuoScrollTopBound = true;
    var last = null;
    function isVertScrollable(el) {
      if (!el || el.nodeType !== 1) return false;
      var style = getComputedStyle(el);
      if (!/(auto|scroll|overlay)/.test(style.overflowY)) return false;
      return el.scrollHeight > el.clientHeight + 1;
    }
    function chainScrolled(el) {
      var node = el;
      while (node && node.nodeType === 1 && node !== document.body && node !== document.documentElement) {
        if (isVertScrollable(node) && node.scrollTop > 1) return true;
        node = node.parentElement;
      }
      return false;
    }
    function docScrolled() {
      var root = document.scrollingElement || document.documentElement;
      return window.scrollY > 1 || (root && root.scrollTop > 1);
    }
    function computeAtTop(el) {
      try {
        if (docScrolled()) return false;
        var main = document.querySelector('main.hailuo-main-scroll');
        if (main && isVertScrollable(main) && main.scrollTop > 1) return false;
        if (el && el.nodeType === 1 && chainScrolled(el)) return false;
        return true;
      } catch (e) { return true; }
    }
    function emit(atTop) {
      atTop = !!atTop;
      if (atTop === last) return;
      last = atTop;
      try {
        bridge.postMessage(JSON.stringify({ type: 'pageScrollTop', payload: { atTop: atTop } }));
      } catch (e) {}
    }
    function report(el) {
      markImageLightboxes();
      // 灯箱打开时视同「不可下拉刷新」，把手势留给灯箱缩放/平移
      emit(!hasOpenImageLightbox() && computeAtTop(el));
    }
    document.addEventListener('scroll', function (event) {
      var target = event.target;
      report(target && target.nodeType === 1 ? target : null);
    }, true);
    document.addEventListener('touchstart', function (event) {
      var touch = event.touches && event.touches[0];
      if (!touch || (event.touches && event.touches.length !== 1)) return;
      var el = null;
      try { el = document.elementFromPoint(touch.clientX, touch.clientY); } catch (e) {}
      report(el);
    }, { capture: true, passive: true });
    document.addEventListener('astro:after-swap', function () {
      last = null;
      markImageLightboxes();
      setTimeout(function () { report(null); }, 0);
    });
    document.addEventListener('astro:page-load', function () {
      setTimeout(function () { report(null); }, 0);
    });
    // 灯箱/弹层挂载或关闭时重新上报（只关心 dialog/灯箱节点变化，避免普通 DOM 更新反复上报）
    var observerScheduled = false;
    function scheduleOverlayReport() {
      if (observerScheduled) return;
      observerScheduled = true;
      setTimeout(function () {
        observerScheduled = false;
        report(null);
      }, 0);
    }
    function nodeHasOverlay(node) {
      if (!node || node.nodeType !== 1) return false;
      if (node.matches && node.matches('[data-hailuo-image-lightbox],[role="dialog"][aria-modal="true"]')) return true;
      return !!(node.querySelector && node.querySelector('[data-hailuo-image-lightbox],[role="dialog"][aria-modal="true"]'));
    }
    if (window.MutationObserver && document.documentElement) {
      var observer = new MutationObserver(function (mutations) {
        for (var m = 0; m < mutations.length; m++) {
          var record = mutations[m];
          var groups = [record.addedNodes, record.removedNodes];
          for (var g = 0; g < groups.length; g++) {
            var nodes = groups[g];
            for (var i = 0; i < nodes.length; i++) {
              if (nodeHasOverlay(nodes[i])) {
                scheduleOverlayReport();
                return;
              }
            }
          }
        }
      });
      observer.observe(document.documentElement, { childList: true, subtree: true });
    }
    last = null;
    report(null);
    return 'bound';
  } catch (e) { return 'error'; }
})()
""".trimIndent()

/**
 * 已登录根页面按系统返回键时，点击网页自带的「退出」按钮（移动端顶栏 / 桌面侧栏），
 * 复用网页同一套退出确认弹窗与退出清理（清 JWT、原生保持登录会话、本地库后回登录页）。
 * - 退出确认弹窗已打开：再按返回等同取消（网页弹窗监听 Escape），只关闭弹窗；
 * - 加载中 / 加载失败 / 网页登录页 / 旧节点无导航：回到节点地址输入页。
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
