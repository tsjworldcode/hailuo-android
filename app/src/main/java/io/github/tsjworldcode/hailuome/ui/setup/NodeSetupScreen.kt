package io.github.tsjworldcode.hailuome.ui.setup

import android.app.Activity
import android.content.pm.ApplicationInfo
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.tsjworldcode.hailuome.R
import io.github.tsjworldcode.hailuome.data.NodeConnectRequest
import io.github.tsjworldcode.hailuome.data.NodeUrlResult
import io.github.tsjworldcode.hailuome.data.RecentNode
import io.github.tsjworldcode.hailuome.data.WebOrigin
import io.github.tsjworldcode.hailuome.web.WebViewVersionPolicy

/**
 * 首屏：节点网址 + 用户名 + 密码 + 保持登录开关。
 * 密码只存在当前界面内存（remember，不参与进程重建保存），点击后交给 WebView 页面自动登录。
 */
@Composable
fun NodeSetupScreen(
    recentNodes: List<RecentNode>,
    onConnect: (NodeConnectRequest) -> Unit,
    onRemoveRecent: (String) -> Unit,
) {
    val context = LocalContext.current
    val allowLocalHttp = remember(context) {
        (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
    }
    var input by rememberSaveable { mutableStateOf("") }
    var username by rememberSaveable { mutableStateOf("") }
    // 密码不写入 rememberSaveable：进程被杀后必须重新输入
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var rememberLogin by rememberSaveable { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    val webViewInfo = remember(context) { WebViewVersionPolicy.current(context) }
    val webViewSupported = remember(webViewInfo) { WebViewVersionPolicy.isSupported(webViewInfo) }

    fun submit() {
        if (!webViewSupported) {
            error = "系统 WebView 版本过旧，请先更新后再连接节点"
            return
        }
        val node = when (val result = WebOrigin.parse(input, allowLocalHttp)) {
            is NodeUrlResult.Ok -> result.node
            is NodeUrlResult.Error -> {
                error = result.message
                return
            }
        }
        val cleanUsername = username.trim()
        if (cleanUsername.isEmpty()) {
            error = "请输入用户名"
            return
        }
        if (password.isEmpty()) {
            error = "请输入密码"
            return
        }
        error = null
        onConnect(
            NodeConnectRequest(
                origin = node.origin,
                username = cleanUsername,
                password = password,
                rememberLogin = rememberLogin,
            ),
        )
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = MaterialTheme.colorScheme.primary,
        unfocusedBorderColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f),
        focusedLabelColor = MaterialTheme.colorScheme.primary,
        unfocusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
        cursorColor = MaterialTheme.colorScheme.primary,
        focusedContainerColor = MaterialTheme.colorScheme.surface,
        unfocusedContainerColor = MaterialTheme.colorScheme.surface,
    )

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 10.dp),
        ) {
            // 顶栏：品牌标识 + 退出（首屏无系统返回栈时仍可主动关闭 App）
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_hailuo_logo),
                    contentDescription = null,
                    modifier = Modifier.size(38.dp),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "海螺",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { (context as? Activity)?.finish() }) {
                    Text("退出")
                }
            }

            Spacer(Modifier.height(14.dp))
            Text(
                text = "登录你的海螺节点",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "输入节点网址和站主账号，自动完成登录并进入你的去中心化时间线。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(18.dp))

            if (!webViewSupported) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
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
                Spacer(Modifier.height(20.dp))
            } else {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surface,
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
                            placeholder = { Text("https://你的节点.pages.dev") },
                            supportingText = { Text("节点网页端地址，仅支持 HTTPS") },
                            isError = error != null,
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            colors = fieldColors,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Uri,
                                imeAction = ImeAction.Next,
                            ),
                        )
                        Spacer(Modifier.height(4.dp))
                        OutlinedTextField(
                            value = username,
                            onValueChange = {
                                username = it
                                error = null
                            },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("用户名") },
                            placeholder = { Text("站主登录名") },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            colors = fieldColors,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Text,
                                imeAction = ImeAction.Next,
                            ),
                        )
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(
                            value = password,
                            onValueChange = {
                                password = it
                                error = null
                            },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("密码") },
                            placeholder = { Text("站主密码") },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            colors = fieldColors,
                            visualTransformation = if (passwordVisible) {
                                VisualTransformation.None
                            } else {
                                PasswordVisualTransformation()
                            },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                imeAction = ImeAction.Done,
                            ),
                            keyboardActions = KeyboardActions(onDone = { submit() }),
                            trailingIcon = {
                                TextButton(onClick = { passwordVisible = !passwordVisible }) {
                                    Text(if (passwordVisible) "隐藏" else "显示")
                                }
                            },
                        )
                        Spacer(Modifier.height(12.dp))
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.06f),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "保持登录",
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.Medium,
                                    )
                                    Text(
                                        text = "本机加密保存登录状态（最长 24 小时），不保存密码",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Spacer(Modifier.width(10.dp))
                                Switch(
                                    checked = rememberLogin,
                                    onCheckedChange = { rememberLogin = it },
                                )
                            }
                        }
                        error?.let { message ->
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = message,
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        Spacer(Modifier.height(14.dp))
                        Button(
                            onClick = { submit() },
                            enabled = input.isNotBlank() && username.isNotBlank() && password.isNotEmpty(),
                            modifier = Modifier.fillMaxWidth().height(54.dp),
                            shape = RoundedCornerShape(28.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                        ) {
                            Text(
                                text = "登录并打开",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }

                if (recentNodes.isNotEmpty()) {
                    Spacer(Modifier.height(20.dp))
                    Text(
                        text = "最近使用",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(8.dp))
                    recentNodes.forEach { recent ->
                        Surface(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            tonalElevation = 1.dp,
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        input = recent.origin
                                        if (recent.username.isNotBlank()) username = recent.username
                                        error = null
                                    }
                                    .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = recent.origin.removePrefix("https://").removePrefix("http://"),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.bodyLarge,
                                    )
                                    if (recent.username.isNotBlank()) {
                                        Text(
                                            text = "上次登录：${recent.username}",
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                Spacer(Modifier.width(4.dp))
                                TextButton(onClick = { onRemoveRecent(recent.origin) }) {
                                    Text("移除")
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(18.dp))
            Text(
                text = "登录凭据只在当前页面内存中交给你的节点登录页，不保存密码；开启保持登录后仅在本机 Keystore 加密保存登录凭证。App 不会上传节点地址或密码到第三方，也不会收集设备信息。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
        }
    }
}
