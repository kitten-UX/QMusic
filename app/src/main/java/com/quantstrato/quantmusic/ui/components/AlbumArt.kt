package com.quantstrato.quantmusic.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.quantstrato.quantmusic.data.ArtworkLoader
import com.quantstrato.quantmusic.data.Track

/**
 * 专辑封面：直接解码音频文件内嵌图片，无封面时显示渐变占位。
 *
 * 关键点：**换歌时必须重新解码**。之前用 produceState + `if (value == null)` 判断，
 * 切歌后 value 里还是上一首的 Bitmap，于是永远不再加载 —— 表现就是「封面不跟着变」。
 * 这里改成以 trackId 为 key 的 LaunchedEffect + Crossfade，旧图交叉淡出、新图淡入。
 */
@Composable
fun AlbumArt(
    track: Track?,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(24.dp),
    iconSize: Dp = 40.dp,
    targetPx: Int = 768
) {
    val context = LocalContext.current
    val trackId = track?.id
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(trackId, targetPx) {
        if (trackId == null) {
            bitmap = null
            return@LaunchedEffect
        }
        val cached = ArtworkLoader.cached(trackId, targetPx)
        bitmap = cached ?: ArtworkLoader.load(context, track, targetPx)
    }

    val colors = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(colors.primaryContainer, colors.secondaryContainer, colors.surfaceVariant)
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Crossfade(
            targetState = bitmap,
            animationSpec = tween(durationMillis = 320),
            label = "artwork"
        ) { current ->
            if (current != null) {
                Image(
                    bitmap = current.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.MusicNote,
                    contentDescription = null,
                    tint = colors.onPrimaryContainer.copy(alpha = 0.55f),
                    modifier = Modifier.size(iconSize)
                )
            }
        }
    }
}
