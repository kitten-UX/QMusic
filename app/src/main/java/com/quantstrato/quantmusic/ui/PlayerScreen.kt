package com.quantstrato.quantmusic.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.quantstrato.quantmusic.data.AudioFileMetadata
import com.quantstrato.quantmusic.model.RepeatMode
import com.quantstrato.quantmusic.ui.components.AlbumArt
import com.quantstrato.quantmusic.ui.components.HiResLogo
import com.quantstrato.quantmusic.ui.components.LyricsView
import com.quantstrato.quantmusic.ui.components.PlayerBackdrop
import com.quantstrato.quantmusic.ui.components.WavePillButton
import com.quantstrato.quantmusic.ui.components.WavyProgressBar
import com.quantstrato.quantmusic.ui.theme.PHI
import com.quantstrato.quantmusic.ui.theme.QDimens
import com.quantstrato.quantmusic.util.formatTime
import kotlinx.coroutines.launch

@Composable
fun PlayerScreen(
    state: PlayerUiState,
    isLandscape: Boolean,
    miniPlayerBounds: Rect,
    djEnabled: Boolean,
    djAvailable: Boolean,
    djAnalyzing: Boolean,
    onDismiss: () -> Unit,
    onOpenLyrics: () -> Unit,
    onOpenDetail: () -> Unit,
    onToggleDj: () -> Unit,
    onSeekFraction: (Float) -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onTogglePlay: () -> Unit,
    onShuffle: () -> Unit,
    onRepeat: () -> Unit
) {
    if (isLandscape) {
        LandscapePlayer(
            state = state,
            djEnabled = djEnabled,
            djAvailable = djAvailable,
            djAnalyzing = djAnalyzing,
            onDismiss = onDismiss,
            onOpenDetail = onOpenDetail,
            onToggleDj = onToggleDj,
            onSeekFraction = onSeekFraction,
            onPrev = onPrev,
            onNext = onNext,
            onTogglePlay = onTogglePlay,
            onOpenLyrics = onOpenLyrics
        )
    } else {
        PortraitPlayer(
            state = state,
            miniPlayerBounds = miniPlayerBounds,
            djEnabled = djEnabled,
            djAvailable = djAvailable,
            djAnalyzing = djAnalyzing,
            onDismiss = onDismiss,
            onOpenLyrics = onOpenLyrics,
            onOpenDetail = onOpenDetail,
            onToggleDj = onToggleDj,
            onSeekFraction = onSeekFraction,
            onPrev = onPrev,
            onNext = onNext,
            onTogglePlay = onTogglePlay,
            onShuffle = onShuffle,
            onRepeat = onRepeat
        )
    }
}

// ------------------------------------------------------------------ 竖屏

@Composable
private fun PortraitPlayer(
    state: PlayerUiState,
    miniPlayerBounds: Rect,
    djEnabled: Boolean,
    djAvailable: Boolean,
    djAnalyzing: Boolean,
    onDismiss: () -> Unit,
    onOpenLyrics: () -> Unit,
    onOpenDetail: () -> Unit,
    onToggleDj: () -> Unit,
    onSeekFraction: (Float) -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onTogglePlay: () -> Unit,
    onShuffle: () -> Unit,
    onRepeat: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var artBounds by remember { mutableStateOf(Rect.Zero) }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val heightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)

        // 手势位移走普通状态（不经过协程，跟手无延迟），松手后再用 Animatable 收尾。
        var dragPx by remember { mutableFloatStateOf(0f) }
        var settling by remember { mutableStateOf(false) }
        val settleOffset = remember { Animatable(0f) }

        val currentPx = if (settling) settleOffset.value else dragPx
        val progress = (currentPx / heightPx).coerceIn(0f, 1f)
        val contentAlpha = if (progress < 0.7f) 1f else ((1f - progress) / 0.3f).coerceIn(0f, 1f)
        val contentScale = 1f - progress * 0.04f

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(heightPx) {
                    detectVerticalDragGestures(
                        onDragEnd = {
                            scope.launch {
                                settleOffset.snapTo(dragPx)
                                settling = true
                                if (dragPx > heightPx * 0.14f) {
                                    settleOffset.animateTo(
                                        heightPx,
                                        tween(240, easing = FastOutSlowInEasing)
                                    )
                                    onDismiss()
                                    settling = false
                                    dragPx = 0f
                                    settleOffset.snapTo(0f)
                                } else {
                                    settleOffset.animateTo(
                                        0f,
                                        spring(
                                            dampingRatio = Spring.DampingRatioNoBouncy,
                                            stiffness = Spring.StiffnessMediumLow
                                        )
                                    )
                                    settling = false
                                    dragPx = 0f
                                }
                            }
                        },
                        onVerticalDrag = { _, dragAmount ->
                            dragPx = (dragPx + dragAmount).coerceIn(0f, heightPx)
                        }
                    )
                }
        ) {
            PlayerBackdrop(alpha = 1f - progress * 0.9f) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(WindowInsets.safeDrawing)
                        .graphicsLayer {
                            alpha = contentAlpha
                            scaleX = contentScale
                            scaleY = contentScale
                        }
                ) {
                    PlayerHeader(
                        djEnabled = djEnabled,
                        djAvailable = djAvailable,
                        djAnalyzing = djAnalyzing,
                        onDismiss = onDismiss,
                        onToggleDj = onToggleDj
                    )

                    // 封面：上滑时缩小并飞向底部迷你播放器
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .padding(horizontal = QDimens.Gutter, vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        val side = minOf(maxWidth, maxHeight)
                        AlbumArt(
                            track = state.track,
                            modifier = Modifier
                                .size(side)
                                .onGloballyPositioned { artBounds = it.boundsInRoot() }
                                .graphicsLayer {
                                    if (progress > 0.001f && artBounds.width > 0f && miniPlayerBounds.width > 0f) {
                                        val scale = lerp(1f, miniPlayerBounds.width / artBounds.width, progress)
                                        scaleX = scale
                                        scaleY = scale
                                        translationX = (miniPlayerBounds.center.x - artBounds.center.x) * progress
                                        translationY = (miniPlayerBounds.center.y - artBounds.center.y) * progress
                                    }
                                },
                            shape = RoundedCornerShape(QDimens.ArtRadius),
                            iconSize = 56.dp
                        )
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = QDimens.Gutter)
                    ) {
                        TrackTitle(
                            title = state.displayTitle,
                            artist = state.displayArtist,
                            style = MaterialTheme.typography.headlineSmall,
                            artistStyle = MaterialTheme.typography.bodyMedium
                        )
                        Spacer(Modifier.height(10.dp))
                        MetaRow(
                            metadata = state.metadata,
                            containerFallback = state.track?.containerLabel.orEmpty(),
                            onOpenDetail = onOpenDetail
                        )
                    }

                    Spacer(Modifier.height(16.dp))

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = QDimens.Gutter)
                    ) {
                        WavyProgressBar(
                            progress = if (state.durationMs > 0) {
                                state.positionMs.toFloat() / state.durationMs
                            } else {
                                0f
                            },
                            onSeek = onSeekFraction,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = formatTime(state.positionMs),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = formatTime(state.durationMs),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Spacer(Modifier.height(6.dp))

                    TransportRow(
                        isPlaying = state.isPlaying,
                        shuffle = state.shuffle,
                        repeatMode = state.repeatMode,
                        onPrev = onPrev,
                        onNext = onNext,
                        onTogglePlay = onTogglePlay,
                        onShuffle = onShuffle,
                        onRepeat = onRepeat,
                        compact = false,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(Modifier.height(10.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = QDimens.Gutter),
                        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)
                    ) {
                        WavePillButton(
                            text = "歌词",
                            onClick = onOpenLyrics,
                            icon = Icons.AutoMirrored.Rounded.QueueMusic
                        )
                        DjPill(
                            enabled = djEnabled,
                            available = djAvailable,
                            analyzing = djAnalyzing,
                            onClick = onToggleDj
                        )
                    }

                    Spacer(Modifier.height(20.dp))
                }
            }
        }
    }
}

/**
 * 歌名 / 艺人：切歌时淡出淡入 + 轻微上下位移，而不是瞬间换字。
 */
@Composable
private fun TrackTitle(
    title: String,
    artist: String,
    style: androidx.compose.ui.text.TextStyle,
    artistStyle: androidx.compose.ui.text.TextStyle
) {
    val colors = MaterialTheme.colorScheme
    AnimatedContent(
        targetState = title,
        transitionSpec = {
            (fadeIn(tween(280)) + slideInVertically(tween(340, easing = FastOutSlowInEasing)) { it / 3 }) togetherWith
                (fadeOut(tween(140)) + slideOutVertically(tween(220)) { -it / 3 })
        },
        label = "title"
    ) { value ->
        Text(
            text = value,
            style = style,
            color = colors.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
    Spacer(Modifier.height(4.dp))
    AnimatedContent(
        targetState = artist,
        transitionSpec = {
            (fadeIn(tween(320)) + slideInVertically(tween(380, easing = FastOutSlowInEasing)) { it / 4 }) togetherWith
                fadeOut(tween(140))
        },
        label = "artist"
    ) { value ->
        Text(
            text = value,
            style = artistStyle,
            color = colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun PlayerHeader(
    djEnabled: Boolean,
    djAvailable: Boolean,
    djAnalyzing: Boolean,
    onDismiss: () -> Unit,
    onToggleDj: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onDismiss) {
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowDown,
                contentDescription = "收起播放页",
                tint = colors.onSurface
            )
        }
        Spacer(Modifier.weight(1f))
        Text(
            text = "正在播放",
            style = MaterialTheme.typography.labelLarge,
            color = colors.onSurfaceVariant
        )
        Spacer(Modifier.weight(1f))
        IconButton(onClick = onToggleDj, enabled = djAvailable || djEnabled) {
            Icon(
                imageVector = Icons.Rounded.Tune,
                contentDescription = "DJ 过渡",
                tint = when {
                    !djAvailable && !djEnabled -> colors.onSurface.copy(alpha = 0.3f)
                    djEnabled -> colors.primary
                    djAnalyzing -> colors.onSurfaceVariant.copy(alpha = 0.55f)
                    else -> colors.onSurfaceVariant
                }
            )
        }
    }
}

/** DJ 按钮：不可用时置灰并说明原因，符合「算法判断不支持就不让点」的要求。 */
@Composable
private fun DjPill(
    enabled: Boolean,
    available: Boolean,
    analyzing: Boolean,
    onClick: () -> Unit
) {
    val label = when {
        analyzing && !enabled -> "DJ 分析中"
        !available && !enabled -> "DJ 不可用"
        enabled -> "DJ 过渡 开"
        else -> "DJ 过渡"
    }
    WavePillButton(
        text = label,
        onClick = onClick,
        icon = Icons.Rounded.Tune,
        selected = enabled,
        enabled = available || enabled
    )
}

// ------------------------------------------------------------------ 横屏

/**
 * 横屏：**整屏**布局，左右按黄金比例 0.382 : 0.618 分割。
 *
 * 左栏（歌区）内的封面 / 歌名 / 进度 / 控件统一收进一个 `side` 宽的块里并整体居中，
 * 于是四者的左右边缘严格对齐；`side` 由可用高度反推，保证在横屏有限的竖向空间里
 * 封面拿到最大值，而不是被压成小方块。
 */
@Composable
private fun LandscapePlayer(
    state: PlayerUiState,
    djEnabled: Boolean,
    djAvailable: Boolean,
    djAnalyzing: Boolean,
    onDismiss: () -> Unit,
    onOpenDetail: () -> Unit,
    onToggleDj: () -> Unit,
    onSeekFraction: (Float) -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onTogglePlay: () -> Unit,
    onOpenLyrics: () -> Unit
) {
    val colors = MaterialTheme.colorScheme

    Box(Modifier.fillMaxSize()) {
        PlayerBackdrop {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
            ) {
                // 左：歌区，1 / (1 + φ) ≈ 0.382
                BoxWithConstraints(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(start = 20.dp, end = 10.dp, top = 10.dp, bottom = 12.dp)
                ) {
                    // 封面下方固定占用的高度（歌名 / 艺人 / 进度 / 时间 / 控件 / 间距）
                    val chrome = 158.dp
                    val side = minOf(maxWidth, (maxHeight - chrome).coerceAtLeast(88.dp))

                    Column(
                        modifier = Modifier
                            .width(side)
                            .align(Alignment.Center)
                    ) {
                        AlbumArt(
                            track = state.track,
                            modifier = Modifier
                                .size(side)
                                .clickable(onClick = onOpenDetail),
                            shape = RoundedCornerShape(20.dp),
                            iconSize = 44.dp
                        )
                        Spacer(Modifier.height(10.dp))
                        AnimatedContent(
                            targetState = state.displayTitle,
                            transitionSpec = {
                                (fadeIn(tween(260)) + slideInVertically(tween(320, easing = FastOutSlowInEasing)) { it / 3 }) togetherWith
                                    (fadeOut(tween(140)) + slideOutVertically(tween(220)) { -it / 3 })
                            },
                            label = "landTitle"
                        ) { value ->
                            Text(
                                text = value,
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        Text(
                            text = state.displayArtist,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                        WavyProgressBar(
                            progress = if (state.durationMs > 0) {
                                state.positionMs.toFloat() / state.durationMs
                            } else {
                                0f
                            },
                            onSeek = onSeekFraction,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = formatTime(state.positionMs),
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.onSurfaceVariant
                            )
                            Text(
                                text = formatTime(state.durationMs),
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        TransportRow(
                            isPlaying = state.isPlaying,
                            shuffle = state.shuffle,
                            repeatMode = state.repeatMode,
                            onPrev = onPrev,
                            onNext = onNext,
                            onTogglePlay = onTogglePlay,
                            onShuffle = {},
                            onRepeat = {},
                            compact = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                // 右：歌词区，φ / (1 + φ) ≈ 0.618
                Box(
                    modifier = Modifier
                        .weight(PHI)
                        .fillMaxHeight()
                        .padding(start = 6.dp, end = 20.dp, top = 56.dp, bottom = 8.dp)
                ) {
                    LyricsView(
                        lyrics = state.lyrics,
                        positionMs = state.positionMs,
                        isLoading = state.lyricsLoading,
                        onSeek = { position ->
                            if (state.durationMs > 0) onSeekFraction(position.toFloat() / state.durationMs)
                        },
                        modifier = Modifier.fillMaxSize(),
                        horizontalPadding = 4.dp,
                        edgeFade = 56.dp
                    )
                }
            }
        }

        // 顶部右侧悬浮控制，避免占用歌区的竖向空间
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(end = 14.dp, top = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (state.metadata?.isHiRes == true) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.primaryContainer.copy(alpha = 0.85f))
                        .clickable(onClick = onOpenDetail)
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    HiResLogo()
                }
                Spacer(Modifier.width(8.dp))
            }
            DjPill(
                enabled = djEnabled,
                available = djAvailable,
                analyzing = djAnalyzing,
                onClick = onToggleDj
            )
            Spacer(Modifier.width(6.dp))
            IconButton(onClick = onOpenLyrics, modifier = Modifier.size(40.dp)) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                    contentDescription = "歌词页",
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
            IconButton(onClick = onDismiss, modifier = Modifier.size(40.dp)) {
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = "收起",
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

// ------------------------------------------------------------------ 共用

@Composable
private fun MetaRow(
    metadata: AudioFileMetadata?,
    containerFallback: String,
    onOpenDetail: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (metadata?.isHiRes == true) {
            HiResLogo()
        }
        if (metadata?.isDolbyAtmos == true) {
            Text(
                text = "Dolby Atmos",
                style = MaterialTheme.typography.labelSmall,
                color = colors.onTertiaryContainer,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.tertiaryContainer)
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            )
        }
        val detail = metadata?.detailLabel?.takeIf { it.isNotBlank() } ?: containerFallback
        if (detail.isNotBlank()) {
            Text(
                text = detail,
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.secondaryContainer.copy(alpha = 0.7f))
                    .clickable(onClick = onOpenDetail)
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            )
        }
    }
}

@Composable
private fun TransportRow(
    isPlaying: Boolean,
    shuffle: Boolean,
    repeatMode: RepeatMode,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onTogglePlay: () -> Unit,
    onShuffle: () -> Unit,
    onRepeat: () -> Unit,
    compact: Boolean,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (!compact) {
            IconButton(onClick = onShuffle, modifier = Modifier.size(QDimens.TouchTarget)) {
                Icon(
                    imageVector = Icons.Rounded.Shuffle,
                    contentDescription = "随机播放",
                    tint = if (shuffle) colors.primary else colors.onSurfaceVariant,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(Modifier.width(4.dp))
        }

        IconButton(onClick = onPrev, modifier = Modifier.size(if (compact) 48.dp else 56.dp)) {
            Icon(
                imageVector = Icons.Rounded.SkipPrevious,
                contentDescription = "上一曲",
                tint = colors.onSurface,
                modifier = Modifier.size(if (compact) 24.dp else QDimens.TransportIcon)
            )
        }

        Spacer(Modifier.width(if (compact) 8.dp else 16.dp))

        FilledIconButton(
            onClick = onTogglePlay,
            modifier = Modifier.size(if (compact) 52.dp else QDimens.PlayButton),
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = colors.primary,
                contentColor = colors.onPrimary
            )
        ) {
            Icon(
                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = if (isPlaying) "暂停" else "播放",
                modifier = Modifier.size(if (compact) 24.dp else 30.dp)
            )
        }

        Spacer(Modifier.width(if (compact) 8.dp else 16.dp))

        IconButton(onClick = onNext, modifier = Modifier.size(if (compact) 48.dp else 56.dp)) {
            Icon(
                imageVector = Icons.Rounded.SkipNext,
                contentDescription = "下一曲",
                tint = colors.onSurface,
                modifier = Modifier.size(if (compact) 24.dp else QDimens.TransportIcon)
            )
        }

        if (!compact) {
            Spacer(Modifier.width(4.dp))
            IconButton(onClick = onRepeat, modifier = Modifier.size(QDimens.TouchTarget)) {
                Icon(
                    imageVector = when (repeatMode) {
                        RepeatMode.ONE -> Icons.Rounded.RepeatOne
                        else -> Icons.Rounded.Repeat
                    },
                    contentDescription = "循环模式",
                    tint = if (repeatMode == RepeatMode.OFF) colors.onSurfaceVariant else colors.primary,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}
