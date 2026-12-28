package io.github.tsjworldcode.hailuome

import android.app.Activity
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
import androidx.compose.ui.platform.LocalContext
import io.github.tsjworldcode.hailuome.data.NodeStore
import io.github.tsjworldcode.hailuome.data.SessionVault
import io.github.tsjworldcode.hailuome.ui.setup.NodeSetupScreen
import io.github.tsjworldcode.hailuome.ui.web.NodeLoadingOverlay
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
    var bootReady by remember { mutableStateOf(false) }

    // 冷启动：若上次使用的节点有「保持登录 24 小时」加密会话，直接打开该节点并让网页桥接恢复登录。
    LaunchedEffect(Unit) {
        try {
            if (activeOrigin == null) {
                val resumeOrigin = store.getResumeOrigin()
                val hasSession = resumeOrigin != null &&
                    runCatching { sessionVault.has(resumeOrigin) }.getOrDefault(false)
                if (resumeOrigin != null && hasSession) {
                    activeOrigin = resumeOrigin
                }
            }
        } catch (_: Exception) {
            // 本地偏好/Keystore 读取异常不能卡在启动页；回退到节点地址输入页。
        } finally {
            bootReady = true
        }
    }

    if (!bootReady) {
        // 启动阶段也显示品牌加载页，避免冷启动/退出重开时出现空白白屏。
        NodeLoadingOverlay(
            progress = 0,
            loggingIn = false,
            onExit = { (context as? Activity)?.finish() },
        )
        return
    }

    val origin = activeOrigin
    if (origin == null) {
        NodeSetupScreen(
            recentNodes = recentNodes,
            onOpenNode = { originToOpen ->
                scope.launch {
                    store.addRecent(originToOpen)
                    store.setResumeOrigin(originToOpen)
                }
                activeOrigin = originToOpen
            },
            onRemoveRecent = { target ->
                scope.launch { store.removeRecent(target) }
            },
        )
    } else {
        key(origin) {
            WebScreen(
                origin = origin,
                sessionVault = sessionVault,
                onSwitchNode = {
                    // 用户主动返回节点页/退出登录页：下次冷启动不再自动回到该节点
                    scope.launch { store.setResumeOrigin(null) }
                    activeOrigin = null
                },
            )
        }
    }
}
