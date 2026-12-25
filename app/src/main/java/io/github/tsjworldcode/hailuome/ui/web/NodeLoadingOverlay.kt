package io.github.tsjworldcode.hailuome.ui.web

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.tsjworldcode.hailuome.R

/**
 * 登录 / 打开节点期间的原生品牌加载页（参考 Twitter 登录过程）：
 * WebView 首次绘制前不再露出白板，展示海螺图标、当前阶段说明与时间线骨架占位。
 */
@Composable
fun NodeLoadingOverlay(
    progress: Int,
    loggingIn: Boolean,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(modifier = modifier.fillMaxSize(), color = colorScheme.background) {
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
                    .padding(horizontal = 24.dp, vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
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
                    text = if (loggingIn) "正在登录你的节点" else "正在打开你的节点",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = colorScheme.onBackground,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = if (loggingIn) {
                        "正在安全验证账号并加载内容，请稍候…"
                    } else {
                        "正在连接节点并加载页面，请稍候…"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(24.dp))
                if (progress in 1..99) {
                    LinearProgressIndicator(
                        progress = { progress / 100f },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                Spacer(Modifier.height(28.dp))
                LoadingFeedSkeleton()
            }
            Text(
                text = "登录凭据只交给当前节点登录页\nApp 不会上传节点地址、密码或设备信息",
                style = MaterialTheme.typography.bodySmall,
                color = colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 24.dp, vertical = 18.dp),
            )
            TextButton(
                onClick = onExit,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 4.dp, end = 4.dp),
            ) {
                Text("退出")
            }
        }
    }
}

/** 淡色时间线骨架，让等待阶段有内容而不是空白页。 */
@Composable
private fun LoadingFeedSkeleton() {
    val colorScheme = MaterialTheme.colorScheme
    val lineColor = colorScheme.onSurface.copy(alpha = 0.10f)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = colorScheme.surface,
        tonalElevation = 1.dp,
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            repeat(2) { index ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(colorScheme.primary.copy(alpha = 0.16f)),
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(if (index == 0) 0.42f else 0.55f)
                                .height(10.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .background(lineColor),
                        )
                        Spacer(Modifier.height(8.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.72f)
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(lineColor.copy(alpha = 0.7f)),
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(lineColor),
                )
                Spacer(Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.86f)
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(lineColor),
                )
                if (index == 0) Spacer(Modifier.height(16.dp))
            }
        }
    }
}
