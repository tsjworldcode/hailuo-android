package io.github.tsjworldcode.hailuome.ui.setup

import android.content.pm.ApplicationInfo
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.tsjworldcode.hailuome.data.NodeUrlResult
import io.github.tsjworldcode.hailuome.data.WebOrigin
import io.github.tsjworldcode.hailuome.web.WebViewVersionPolicy

/** 首屏：输入节点网页地址；最近使用的节点保存在本机。 */
@Composable
fun NodeSetupScreen(
    recentNodes: List<String>,
    onConnect: (String) -> Unit,
    onRemoveRecent: (String) -> Unit,
) {
    val context = LocalContext.current
    val allowLocalHttp = remember(context) {
        (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
    }
    var input by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val webViewInfo = remember(context) { WebViewVersionPolicy.current(context) }
    val webViewSupported = remember(webViewInfo) { WebViewVersionPolicy.isSupported(webViewInfo) }

    fun submit() {
        if (!webViewSupported) {
            error = "系统 WebView 版本过旧，请先更新后再连接节点"
            return
        }
        when (val result = WebOrigin.parse(input, allowLocalHttp)) {
            is NodeUrlResult.Ok -> {
                error = null
                onConnect(result.node.origin)
            }
            is NodeUrlResult.Error -> error = result.message
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 24.dp),
        ) {
            Text(
                text = "海螺",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "连接你的海螺节点",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "输入节点网页端地址，打开后使用站主用户名和密码登录。登录后的界面和操作与网页端一致。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(24.dp))

            if (!webViewSupported) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "系统 WebView 版本过旧",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        Spacer(Modifier.height(6.dp))
                        val detected = webViewInfo.versionName ?: "未检测到"
                        Text(
                            text = "检测到 WebView 版本：$detected。海螺网页端至少需要 WebView 主版本 ${WebViewVersionPolicy.MIN_MAJOR_VERSION}。请到应用商店或系统更新里更新 Android System WebView / Chrome 后重新打开 App。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                }
                Spacer(Modifier.height(24.dp))
            } else {
            OutlinedTextField(
                value = input,
                onValueChange = {
                    input = it
                    error = null
                },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("节点网址") },
                placeholder = { Text("https://你的节点.pages.dev") },
                supportingText = { Text("请填写节点网页端地址（不是 Worker A/B 地址），仅支持 HTTPS。") },
                isError = error != null,
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Go,
                ),
                keyboardActions = KeyboardActions(onGo = { submit() }),
            )
            error?.let { message ->
                Text(
                    text = message,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = { submit() },
                enabled = input.isNotBlank(),
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) {
                Text("打开节点", style = MaterialTheme.typography.titleMedium)
            }

            if (recentNodes.isNotEmpty()) {
                Spacer(Modifier.height(32.dp))
                Text(
                    text = "最近使用",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(8.dp))
                recentNodes.forEach { origin ->
                    Surface(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 1.dp,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onConnect(origin) }
                                .padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = origin.removePrefix("https://").removePrefix("http://"),
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodyLarge,
                            )
                            Spacer(Modifier.width(4.dp))
                            TextButton(onClick = { onRemoveRecent(origin) }) {
                                Text("移除")
                            }
                        }
                    }
                }
            }
            }

            Spacer(Modifier.height(32.dp))
            Text(
                text = "登录态与节点数据仅保存在本机与你的节点。App 不会上传你的节点地址或密码到第三方，也不会在后台收集设备信息。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
