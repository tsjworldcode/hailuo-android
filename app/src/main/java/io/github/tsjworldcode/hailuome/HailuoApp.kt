package io.github.tsjworldcode.hailuome

import androidx.compose.runtime.Composable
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
import io.github.tsjworldcode.hailuome.ui.setup.NodeSetupScreen
import io.github.tsjworldcode.hailuome.ui.web.WebScreen
import kotlinx.coroutines.launch

@Composable
fun HailuoApp() {
    val context = LocalContext.current
    val store = remember { NodeStore(context.applicationContext) }
    val scope = rememberCoroutineScope()
    val recentNodes by store.recentNodes.collectAsState(initial = emptyList())
    var activeOrigin by rememberSaveable { mutableStateOf<String?>(null) }

    val origin = activeOrigin
    if (origin == null) {
        NodeSetupScreen(
            recentNodes = recentNodes,
            onConnect = { nodeOrigin ->
                scope.launch { store.addRecent(nodeOrigin) }
                activeOrigin = nodeOrigin
            },
            onRemoveRecent = { target ->
                scope.launch { store.removeRecent(target) }
            },
        )
    } else {
        key(origin) {
            WebScreen(
                origin = origin,
                onSwitchNode = { activeOrigin = null },
            )
        }
    }
}
