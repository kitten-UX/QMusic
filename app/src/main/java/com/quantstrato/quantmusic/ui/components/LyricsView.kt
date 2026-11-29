package com.quantstrato.quantmusic.ui.components

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quantstrato.quantmusic.model.Lyrics
import kotlinx.coroutines.delay
import kotlin.math.abs

/**
 * 时间轴歌词。
 *
 * 三条硬规则（对应这一轮反馈）：
 * 1. 当前句**永远停在视口正中**：播放推进时平滑滚动；用户手动滑动松手 0.9s 后自动回中；
 * 2. 每句切换都有过渡：缩放 + 淡入 + 轻微上浮，而不是生硬地跳字号；
 * 3. 布局高度恒定：高亮只改绘制层（graphicsLayer），不改 fontSize，
 *    这样滚动目标不会随高亮行变化而漂移（旧版抖动就是字号 15↔19 造成的）。
 */
@Composable
fun LyricsView(
    lyrics: Lyrics,
    positionMs: Long,
    isLoading: Boolean,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
    horizontalPadding: Dp = 24.dp,
    autoFollow: Boolean = true,
    edgeFade: Dp = 72.dp
) {
    when {
        isLoading -> LyricsLoading(modifier)
        lyrics.lines.isEmpty() -> LyricsPlaceholder(modifier)
        else -> LyricsList(
            lyrics = lyrics,
            positionMs = positionMs,
            onSeek = onSeek,
            modifier = modifier,
            horizontalPadding = horizontalPadding,
            autoFollow = autoFollow,
            edgeFade = edgeFade
        )
    }
}

@Composable
private fun LyricsList(
    lyrics: Lyrics,
    positionMs: Long,
    onSeek: (Long) -> Unit,
    modifier: Modifier,
    horizontalPadding: Dp,
    autoFollow: Boolean,
    edgeFade: Dp
) {
    val lines = lyrics.lines
    val currentIndex = remember(lyrics, positionMs) {
        if (lyrics.synced) lyrics.indexAt(positionMs) else -1
    }

    BoxWithConstraints(modifier = modifier) {
        val viewportPx = with(LocalDensity.current) { maxHeight.roundToPx() }.coerceAtLeast(1)
        val halfViewport = maxHeight / 2
        val listState = rememberLazyListState()
        var userScrolling by remember { mutableStateOf(false) }
        var settleToken by remember { mutableIntStateOf(0) }

        // 手滑松开后自动回中：不打断拖动，也不让它一直停在别处
        LaunchedEffect(listState) {
            snapshotFlow { listState.isScrollInProgress }.collect { scrolling ->
                if (scrolling) {
                    userScrolling = true
                } else if (userScrolling) {
                    userScrolling = false
                    delay(900)
                    if (!listState.isScrollInProgress) settleToken++
                }
            }
        }

        LaunchedEffect(currentIndex, viewportPx, settleToken, autoFollow) {
            if (!autoFollow || !lyrics.synced || currentIndex < 0) return@LaunchedEffect
            if (listState.isScrollInProgress) return@LaunchedEffect
            centerOn(listState, currentIndex, viewportPx)
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .fadeVerticalEdges(edgeFade),
            contentPadding = if (lyrics.synced) {
                PaddingValues(
                    start = horizontalPadding,
                    end = horizontalPadding,
                    top = halfViewport,
                    bottom = halfViewport
                )
            } else {
                PaddingValues(horizontal = horizontalPadding, vertical = 12.dp)
            },
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            itemsIndexed(lines, key = { index, _ -> index }) { index, line ->
                LyricLineItem(
                    text = line.text,
                    translation = line.translation,
                    active = lyrics.synced && index == currentIndex,
                    clickable = lyrics.synced,
                    onClick = { onSeek(line.timeMs) }
                )
            }
        }
    }
}

@Composable
private fun LyricLineItem(
    text: String,
    translation: String?,
    active: Boolean,
    clickable: Boolean,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val progress by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = tween(durationMillis = 340, easing = FastOutSlowInEasing),
        label = "lineProgress"
    )
    val tint = lerp(colors.onSurfaceVariant, colors.primary, progress)
    val alpha = 0.40f + 0.60f * progress
    val scale = 0.93f + 0.11f * progress

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = clickable, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = text,
            color = tint,
            fontSize = 16.sp,
            lineHeight = 24.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            modifier = Modifier.graphicsLayer {
                scaleX = scale
                scaleY = scale
                this.alpha = alpha
                translationY = (1f - progress) * 4.dp.toPx()
            }
        )
        if (!translation.isNullOrBlank()) {
            Spacer(Modifier.height(3.dp))
            Text(
                text = translation,
                color = lerp(colors.onSurfaceVariant.copy(alpha = 0.62f), colors.primary.copy(alpha = 0.78f), progress),
                fontSize = 12.sp,
                lineHeight = 17.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.graphicsLayer {
                    this.alpha = alpha
                    translationY = (1f - progress) * 4.dp.toPx()
                }
            )
        }
    }
}

@Composable
private fun LyricsLoading(modifier: Modifier) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(
            modifier = Modifier.size(22.dp),
            strokeWidth = 2.dp,
            color = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
private fun LyricsPlaceholder(modifier: Modifier) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
            modifier = Modifier.size(26.dp)
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = "暂无歌词",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "支持内嵌 SYLT / USLT / MP4 ©lyr / FLAC Vorbis 及同名 LRC",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            textAlign = TextAlign.Center
        )
    }
}

/**
 * 把目标行滚到视口正中间。animateScrollBy 之后可能还有残余误差（行高取整、
 * 布局未稳定），所以再做两次静默修正，保证「正中」是像素级的。
 */
private suspend fun centerOn(state: LazyListState, index: Int, viewportPx: Int) {
    repeat(3) { attempt ->
        val info = state.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
        if (info == null) {
            state.scrollToItem(index)
            withFrameNanos { }
            return@repeat
        }
        val delta = (info.offset + info.size / 2f) - viewportPx / 2f
        if (abs(delta) <= 0.5f) return
        if (attempt == 0) {
            val animated = runCatching {
                state.animateScrollBy(
                    delta,
                    tween(durationMillis = 460, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f))
                )
            }
            if (animated.isFailure) return
            withFrameNanos { }
        } else {
            state.scrollBy(delta)
            withFrameNanos { }
        }
    }
}

/** 上下边缘淡出，视觉上更像「唱片内页」，也避免文字被硬生生切断。 */
private fun Modifier.fadeVerticalEdges(edge: Dp): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val h = edge.toPx().coerceAtMost(size.height / 2f)
        if (h <= 0.5f) return@drawWithContent
        drawRect(
            brush = Brush.verticalGradient(
                0f to Color.Transparent,
                1f to Color.Black,
                startY = 0f,
                endY = h
            ),
            blendMode = BlendMode.DstIn
        )
        drawRect(
            brush = Brush.verticalGradient(
                0f to Color.Black,
                1f to Color.Transparent,
                startY = size.height - h,
                endY = size.height
            ),
            blendMode = BlendMode.DstIn
        )
    }
