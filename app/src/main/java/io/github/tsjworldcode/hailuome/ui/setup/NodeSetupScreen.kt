package io.github.tsjworldcode.hailuome.ui.setup

import android.app.Activity
import android.content.pm.ApplicationInfo
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.tsjworldcode.hailuome.R
import io.github.tsjworldcode.hailuome.data.NodeUrlResult
import io.github.tsjworldcode.hailuome.data.RecentNode
import io.github.tsjworldcode.hailuome.data.WebOrigin
import io.github.tsjworldcode.hailuome.web.WebViewVersionPolicy

/**
 * 首屏：与登录加载页同源的品牌化入口页面。
 * 只填写节点网页端地址；点击进入节点网页登录页，用户名/密码/TOTP 只在网页端输入一次。
 * App 不收集、不保存密码，仅通过 Android Keystore 保存「保持登录 24 小时」的 JWT。
 */
@Composable
fun NodeSetupScreen(
    recentNodes: List<RecentNode>,
    onOpenNode: (String) -> Unit,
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
                onOpenNode(result.node.origin)
            }
            is NodeUrlResult.Error -> error = result.message
        }
    }

    val colorScheme = MaterialTheme.colorScheme
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = colorScheme.primary,
        unfocusedBorderColor = colorScheme.onSurface.copy(alpha = 0.18f),
        focusedLabelColor = colorScheme.primary,
        unfocusedLabelColor = colorScheme.onSurfaceVariant,
        cursorColor = colorScheme.primary,
        focusedContainerColor = colorScheme.surface,
        unfocusedContainerColor = colorScheme.surface,
    )

    Surface(modifier = Modifier.fillMaxSize(), color = colorScheme.background) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            colorScheme.background,
                            colorScheme.primary.copy(alpha = 0.07f),
                            colorScheme.background,
                        ),
                    ),
                ),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = { (context as? Activity)?.finish() }) {
                        Text("退出")
                    }
                }

                Spacer(Modifier.height(18.dp))
                Image(
                    painter = painterResource(R.drawable.ic_hailuo_logo),
                    contentDescription = "海螺",
                    modifier = Modifier.size(86.dp),
                )
                Spacer(Modifier.height(18.dp))
                Text(
                    text = "海螺",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.primary,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "打开你的海螺节点",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = colorScheme.onBackground,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "输入节点地址，进入节点自己的登录页完成登录",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(24.dp))

                if (!webViewSupported) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        color = colorScheme.errorContainer,
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                text = "系统 WebView 版本过旧",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = colorScheme.onErrorContainer,
                            )
                            Spacer(Modifier.height(6.dp))
                            val detected = webViewInfo.versionName ?: "未检测到"
                            Text(
                                text = "检测到 WebView 版本：$detected。海螺网页端至少需要 WebView 主版本 ${WebViewVersionPolicy.MIN_MAJOR_VERSION}。请到应用商店或系统更新里更新 Android System WebView / Chrome 后重新打开 App。",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colorScheme.onErrorContainer,
                            )
                        }
                    }
                } else {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(24.dp),
                        color = colorScheme.surface,
                        tonalElevation = 1.dp,
                        shadowElevation = 2.dp,
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            OutlinedTextField(
                                value = input,
                                onValueChange = {
                                    input = it
                                    error = null
                                },
                                modifier = Modifier.fillMaxWidth(),
                                label = { Text("节点网址") },
                                placeholder = { Text("https://你的节点.workers.dev") },
                                supportingText = { Text("节点网页端地址，仅支持 HTTPS") },
                                isError = error != null,
                                singleLine = true,
                                shape = RoundedCornerShape(16.dp),
                                colors = fieldColors,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Uri,
                                    imeAction = ImeAction.Go,
                                ),
                                keyboardActions = KeyboardActions(onGo = { submit() }),
                            )
                            error?.let { message ->
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = message,
                                    color = colorScheme.error,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            Button(
                                onClick = { submit() },
                                enabled = input.isNotBlank(),
                                modifier = Modifier.fillMaxWidth().height(52.dp),
                                shape = RoundedCornerShape(26.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colorScheme.primary,
                                    contentColor = colorScheme.onPrimary,
                                ),
                            ) {
                                Text(
                                    text = "进入节点登录",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }

                    if (recentNodes.isNotEmpty()) {
                        Spacer(Modifier.height(18.dp))
                        Text(
                            text = "最近使用",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = colorScheme.onSurfaceVariant,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(8.dp))
                        recentNodes.forEach { recent ->
                            Surface(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                                shape = RoundedCornerShape(16.dp),
                                color = colorScheme.surface.copy(alpha = 0.9f),
                                tonalElevation = 1.dp,
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            input = recent.origin
                                            error = null
                                        }
                                        .padding(start = 16.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = recent.origin.removePrefix("https://").removePrefix("http://"),
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    TextButton(onClick = { onRemoveRecent(recent.origin) }) {
                                        Text("移除")
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(22.dp))
                Text(
                    text = "登录凭据只在节点网页内输入并直接提交给节点\nApp 不保存密码，也不会上传节点地址或设备信息",
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}
