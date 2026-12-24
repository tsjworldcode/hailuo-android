package io.github.tsjworldcode.hailuome.web

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Base64
import android.webkit.WebView
import android.widget.Toast
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.ScriptHandler
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import io.github.tsjworldcode.hailuome.data.LoginCredentials
import io.github.tsjworldcode.hailuome.data.SessionVault
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Executors

/**
 * 原生 ↔ 网页桥接（W1 自动填充登录 / W2 保持登录 / W3 Blob 保存）。
 *
 * - 使用 WebViewCompat.addWebMessageListener（非反射式 addJavascriptInterface），
 *   只对当前节点 origin 的主 frame 注入 `window.hailuoAndroidBridge`。
 * - 回调中再次校验 sourceOrigin / isMainFrame；消息与回复绝不写日志。
 * - 首屏密码只存在内存：被网页领取一次后立即清除，并通知上层清空状态。
 * - W3：网页把 Blob 分块（Base64）发来，后台线程写入临时文件，提交时写入
 *   系统「下载/Hailuo」，不依赖 WebView 失效的 a[download]。
 */
class HailuoAppBridge(
    private val context: Context,
    private val origin: String,
    private val rememberLogin: Boolean,
    initialCredentials: LoginCredentials?,
    private val sessionVault: SessionVault,
    private val onCredentialsConsumed: () -> Unit,
) {
    private var pendingCredentials: LoginCredentials? = initialCredentials
    private var tokenStartScript: ScriptHandler? = null

    private val ioExecutor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    // 以下下载会话字段只在 ioExecutor 单线程内读写
    private var downloadOut: FileOutputStream? = null
    private var downloadTemp: File? = null
    private var downloadName: String = ""
    private var downloadMime: String = "application/octet-stream"
    private var downloadDeclaredSize: Long = 0L
    private var downloadReceived: Long = 0L

    /**
     * 注册桥接；如原生存储里已有该节点的登录 JWT，则在 document start 注入到
     * sessionStorage，保证网页所有 island（如 InlineComposer）首次读取就能看到登录态，
     * 不会出现「门禁已登录但子组件仍显示会话失效」的时序问题。
     */
    fun attach(webView: WebView, storedSessionToken: String?): Boolean {
        var listenerAttached = false
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            listenerAttached = try {
                WebViewCompat.addWebMessageListener(
                    webView,
                    JS_OBJECT_NAME,
                    setOf(origin),
                    WebViewCompat.WebMessageListener { _, message, sourceOrigin, isMainFrame, replyProxy ->
                        handleMessage(message, sourceOrigin, isMainFrame, replyProxy)
                    },
                )
                true
            } catch (_: Exception) {
                false
            }
        }
        if (!storedSessionToken.isNullOrBlank() &&
            WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)
        ) {
            try {
                val script = "try { window.sessionStorage.setItem(" +
                    JSONObject.quote(OWNER_JWT_SESSION_KEY) + ", " +
                    JSONObject.quote(storedSessionToken) + "); } catch (e) {}"
                tokenStartScript = WebViewCompat.addDocumentStartJavaScript(webView, script, setOf(origin))
            } catch (_: Exception) {
                tokenStartScript = null
            }
        }
        return listenerAttached
    }

    /** 释放后台线程与未完成下载；在 WebView 销毁时调用。 */
    fun close() {
        ioExecutor.execute { abortDownloadLocked() }
        ioExecutor.shutdown()
        tokenStartScript?.let { runCatching { it.remove() } }
        tokenStartScript = null
    }

    /** 登出 / 401 / 写入新会话后移除旧 token 的 document-start 注入，避免 reload 时回灌旧登录态。 */
    private fun removeTokenStartScript() {
        runCatching { tokenStartScript?.remove() }
        tokenStartScript = null
    }

    private fun handleMessage(
        message: WebMessageCompat,
        sourceOrigin: Uri,
        isMainFrame: Boolean,
        replyProxy: JavaScriptReplyProxy,
    ) {
        if (message.type != WebMessageCompat.TYPE_STRING) return
        if (!isMainFrame) return
        if (!OriginPolicy.sameOrigin(origin, sourceOrigin.toString())) return

        val raw = message.data ?: return
        val request = runCatching { JSONObject(raw) }.getOrNull() ?: return
        val id = request.optString("id", "")
        val type = request.optString("type", "")
        if (id.isEmpty()) return
        val payload = request.optJSONObject("payload")

        if (type == "fileSaveBegin" || type == "fileSaveChunk" || type == "fileSaveCommit" || type == "fileSaveAbort") {
            ioExecutor.execute {
                val response = try {
                    handleFileMessage(id, type, payload)
                } catch (_: Exception) {
                    abortDownloadLocked()
                    failure(id, "FILE_IO_ERROR")
                }
                mainHandler.post { runCatching { replyProxy.postMessage(response.toString()) } }
            }
            return
        }

        val response = try {
            when (type) {
                "getCapabilities" -> success(
                    id,
                    JSONObject()
                        .put("platform", "android")
                        .put("bridgeVersion", BRIDGE_VERSION)
                        .put("features", JSONArray().put("autofillLogin").put("sessionVault").put("fileSave"))
                        .put("rememberLogin", rememberLogin),
                )

                "consumeInitialLogin" -> {
                    val credentials = pendingCredentials
                    pendingCredentials = null
                    if (credentials != null) {
                        onCredentialsConsumed()
                        success(
                            id,
                            JSONObject()
                                .put("username", credentials.username)
                                .put("password", credentials.password),
                        )
                    } else {
                        success(id, JSONObject.NULL)
                    }
                }

                "discardInitialLogin" -> {
                    if (pendingCredentials != null) {
                        pendingCredentials = null
                        onCredentialsConsumed()
                    }
                    success(id, JSONObject.NULL)
                }

                "sessionGet" -> {
                    val token = sessionVault.get(origin)
                    success(id, if (token != null) JSONObject().put("token", token) else JSONObject.NULL)
                }

                "sessionSet" -> {
                    val token = payload?.optString("token", "").orEmpty()
                    // 新会话写入后不再需要旧的启动注入脚本（sessionStorage 已同步持有新 JWT）
                    removeTokenStartScript()
                    // 「保持登录」关闭时：清掉旧 token，不保存新的；
                    // 开启时：按 origin 写入 Keystore 加密存储。
                    val stored = if (rememberLogin && token.isNotBlank()) {
                        sessionVault.put(origin, token)
                    } else {
                        sessionVault.clear(origin)
                        false
                    }
                    success(id, JSONObject().put("stored", stored))
                }

                "sessionClear" -> {
                    removeTokenStartScript()
                    sessionVault.clear(origin)
                    success(id, JSONObject.NULL)
                }

                else -> failure(id, "UNSUPPORTED")
            }
        } catch (_: Exception) {
            failure(id, "INTERNAL_ERROR")
        }
        runCatching { replyProxy.postMessage(response.toString()) }
    }

    private fun handleFileMessage(id: String, type: String, payload: JSONObject?): JSONObject {
        return when (type) {
            "fileSaveBegin" -> beginDownloadLocked(id, payload)
            "fileSaveChunk" -> appendDownloadChunkLocked(id, payload)
            "fileSaveCommit" -> commitDownloadLocked(id)
            "fileSaveAbort" -> {
                abortDownloadLocked()
                success(id, JSONObject().put("aborted", true))
            }
            else -> failure(id, "UNSUPPORTED")
        }
    }

    private fun beginDownloadLocked(id: String, payload: JSONObject?): JSONObject {
        abortDownloadLocked()
        val name = sanitizeFileName(payload?.optString("name", "").orEmpty())
        if (name.isEmpty()) return failure(id, "BAD_NAME")
        val mime = payload?.optString("mime", "").orEmpty().ifBlank { "application/octet-stream" }.take(120)
        val size = payload?.optLong("size", -1L) ?: -1L
        if (size < 0L || size > MAX_DOWNLOAD_BYTES) return failure(id, "TOO_LARGE")
        return try {
            val dir = File(context.cacheDir, "hailuo_downloads").apply { mkdirs() }
            val temp = File(dir, "pending_${System.currentTimeMillis()}.bin")
            downloadOut = FileOutputStream(temp)
            downloadTemp = temp
            downloadName = name
            downloadMime = mime
            downloadDeclaredSize = size
            downloadReceived = 0L
            success(id, JSONObject().put("started", true))
        } catch (_: Exception) {
            abortDownloadLocked()
            failure(id, "FILE_IO_ERROR")
        }
    }

    private fun appendDownloadChunkLocked(id: String, payload: JSONObject?): JSONObject {
        val out = downloadOut ?: return failure(id, "NO_ACTIVE_SAVE")
        val encoded = payload?.optString("data", "").orEmpty()
        val bytes = try {
            Base64.decode(encoded, Base64.DEFAULT)
        } catch (_: Exception) {
            abortDownloadLocked()
            return failure(id, "BAD_CHUNK")
        }
        if (downloadReceived + bytes.size > downloadDeclaredSize || downloadReceived + bytes.size > MAX_DOWNLOAD_BYTES) {
            abortDownloadLocked()
            return failure(id, "TOO_LARGE")
        }
        return try {
            out.write(bytes)
            downloadReceived += bytes.size
            success(id, JSONObject().put("received", downloadReceived))
        } catch (_: Exception) {
            abortDownloadLocked()
            failure(id, "FILE_IO_ERROR")
        }
    }

    private fun commitDownloadLocked(id: String): JSONObject {
        val out = downloadOut ?: return failure(id, "NO_ACTIVE_SAVE")
        if (downloadReceived != downloadDeclaredSize) {
            abortDownloadLocked()
            return failure(id, "SIZE_MISMATCH")
        }
        val temp = downloadTemp
        val name = downloadName
        val mime = downloadMime
        try {
            out.flush()
            out.close()
            downloadOut = null
        } catch (_: Exception) {
            abortDownloadLocked()
            return failure(id, "FILE_IO_ERROR")
        }
        if (temp == null) {
            abortDownloadLocked()
            return failure(id, "NO_ACTIVE_SAVE")
        }
        val saved = saveToDownloads(temp, name, mime)
        temp.delete()
        resetDownloadStateLocked()
        if (!saved) return failure(id, "SAVE_FAILED")
        mainHandler.post {
            runCatching {
                Toast.makeText(context, "已保存到 下载/Hailuo/$name", Toast.LENGTH_LONG).show()
            }
        }
        return success(id, JSONObject().put("saved", true).put("name", name))
    }

    /** 写入 MediaStore Downloads（API 29+ 无需存储权限），返回 content URI 字符串。 */
    private fun saveToDownloads(temp: File, name: String, mime: String): Boolean {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.MIME_TYPE, mime)
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Hailuo")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = try {
            resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
        } catch (_: Exception) {
            null
        } ?: return false
        return try {
            resolver.openOutputStream(uri)?.use { output ->
                temp.inputStream().use { input -> input.copyTo(output) }
            } ?: error("no output stream")
            val done = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
            resolver.update(uri, done, null, null)
            true
        } catch (_: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            false
        }
    }

    private fun abortDownloadLocked() {
        runCatching { downloadOut?.close() }
        downloadOut = null
        runCatching { downloadTemp?.delete() }
        resetDownloadStateLocked()
    }

    private fun resetDownloadStateLocked() {
        downloadOut = null
        downloadTemp = null
        downloadName = ""
        downloadMime = "application/octet-stream"
        downloadDeclaredSize = 0L
        downloadReceived = 0L
    }

    private fun sanitizeFileName(raw: String): String {
        val base = raw.substringAfterLast('/').substringAfterLast('\\').trim()
        if (base.isEmpty() || base == "." || base == "..") return ""
        val cleaned = base
            .replace(Regex("[\\x00-\\x1f<>:\"/\\\\|?*]"), "_")
            .trim()
            .take(120)
        return cleaned.takeIf { it.isNotEmpty() && it != "." && it != ".." } ?: ""
    }

    private fun success(id: String, data: Any?): JSONObject =
        JSONObject().put("id", id).put("ok", true).put("data", data ?: JSONObject.NULL)

    private fun failure(id: String, error: String): JSONObject =
        JSONObject().put("id", id).put("ok", false).put("error", error)

    companion object {
        const val JS_OBJECT_NAME = "hailuoAndroidBridge"
        const val BRIDGE_VERSION = 1

        /** 与网页端 web/src/lib/auth.ts 的 SK.OWNER_JWT 保持一致（sessionStorage key）。 */
        private const val OWNER_JWT_SESSION_KEY = "hailuo:owner-jwt"
        private const val MAX_DOWNLOAD_BYTES = 50L * 1024 * 1024
    }
}
