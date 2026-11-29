package com.quantstrato.quantmusic.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp

/**
 * 应用统一背景：由当前配色方案算出的**不透明**渐变。
 *
 * 这里所有颜色都是实色（不是带 alpha 的半透明），否则叠在 Window 上会透出
 * 下层页面 —— 之前播放页 / 歌词页「背景变透明」正是这个原因。
 */
@Composable
fun QMusicBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(appBackgroundBrush()),
        content = content
    )
}

/**
 * 播放相关页面（播放页 / 歌词页 / 歌曲信息）的专用背景：
 * 比主界面多一点主题色，但仍然完全不透明，保证页面之间切换不会互相透出。
 */
@Composable
fun PlayerBackdrop(
    modifier: Modifier = Modifier,
    alpha: Float = 1f,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer { this.alpha = alpha }
            .background(playerBackdropBrush()),
        content = content
    )
}

@Composable
private fun appBackgroundBrush(): Brush {
    val colors = MaterialTheme.colorScheme
    val top = lerp(colors.surface, colors.primaryContainer, 0.42f)
    val middle = colors.surface
    val bottom = lerp(colors.surface, colors.secondaryContainer, 0.40f)
    return Brush.verticalGradient(
        0f to top,
        0.34f to middle,
        0.72f to middle,
        1f to bottom
    )
}

@Composable
private fun playerBackdropBrush(): Brush {
    val colors = MaterialTheme.colorScheme
    val top = lerp(colors.surface, colors.primaryContainer, 0.70f)
    val middle = lerp(colors.surface, colors.primaryContainer, 0.12f)
    val bottom = lerp(colors.surface, colors.secondaryContainer, 0.55f)
    return Brush.verticalGradient(
        0f to top,
        0.40f to middle,
        0.78f to colors.surface,
        1f to bottom
    )
}

@Composable
fun PlayerTopBar(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {}
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(56.dp)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "返回",
                tint = MaterialTheme.colorScheme.onSurface
            )
        }
        Spacer(Modifier.width(4.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.weight(1f))
        actions()
    }
}

/** 便于给渐变蒙层取一个「完全透明」的占位色，避免各处硬编码 Color.Transparent。 */
internal val FullyTransparent: Color = Color.Transparent
