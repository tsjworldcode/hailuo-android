package io.github.tsjworldcode.hailuome

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import io.github.tsjworldcode.hailuome.data.LoginCredentials
import io.github.tsjworldcode.hailuome.data.NodeStore
import io.github.tsjworldcode.hailuome.data.SessionVault
import io.github.tsjworldcode.hailuome.ui.setup.NodeSetupScreen
import io.github.tsjworldcode.hailuome.ui.web.WebScreen
import kotlinx.coroutines.launch

@Composable
fun HailuoApp() {
    val context = LocalContext.current
    val store = remember { NodeStore(context.applicationContext) }
    val sessionVault = remember { SessionVault(context.applicationContext) }
    val scope = rememberCoroutineScope()
    val recentNodes by store.recentNodes.collectAsState(initial = emptyList())

    var activeOrigin by rememberSaveable { mutableStateOf<String?>(null) }
    // 非敏感偏好可跨进程恢复；密码/凭据只放内存，不参与 SavedState。
    var rememberLogin by rememberSaveable { mutableStateOf(true) }
    var pendingCredentials by remember { mutableStateOf<LoginCredentials?>(null) }
    var bootReady by remember { mutableStateOf(false) }

    // 冷启动：若上次使用的节点有「保持登录」加密会话，直接打开该节点并让网页桥接恢复登录。
    LaunchedEffect(Unit) {
        if (activeOrigin == null) {
            val resumeOrigin = store.getResumeOrigin()
            if (resumeOrigin != null && sessionVault.has(resumeOrigin)) {
                rememberLogin = true
                activeOrigin = resumeOrigin
            }
        }
        bootReady = true
    }

    if (!bootReady) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
        return
    }

    val origin = activeOrigin
    if (origin == null) {
        NodeSetupScreen(
            recentNodes = recentNodes,
            onConnect = { request ->
                scope.launch {
                    store.addRecent(request.origin, request.username)
                    store.setResumeOrigin(request.origin)
                }
                rememberLogin = request.rememberLogin
                pendingCredentials = LoginCredentials(request.username, request.password)
                activeOrigin = request.origin
            },
            onRemoveRecent = { target ->
                scope.launch { store.removeRecent(target) }
            },
        )
    } else {
        key(origin) {
            WebScreen(
                origin = origin,
                initialLogin = pendingCredentials,
                rememberLogin = rememberLogin,
                sessionVault = sessionVault,
                onCredentialsConsumed = { pendingCredentials = null },
                onSwitchNode = {
                    pendingCredentials = null
                    // 用户主动切换节点：下次冷启动不再自动回到该节点
                    scope.launch { store.setResumeOrigin(null) }
                    activeOrigin = null
                },
            )
        }
    }
}
