package com.quantstrato.quantmusic.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.quantstrato.quantmusic.ui.components.AlbumArt
import com.quantstrato.quantmusic.ui.components.LyricsView
import com.quantstrato.quantmusic.ui.components.PlayerBackdrop
import com.quantstrato.quantmusic.ui.theme.QDimens

/**
 * 歌词页：顶部是封面 / 歌名（可点进详情）/ 艺人，下面是占满剩余高度的歌词。
 * 背景使用不透明的 PlayerBackdrop，切页时不会再透出底下的曲库。
 */
@Composable
fun LyricsScreen(
    state: PlayerUiState,
    onBack: () -> Unit,
    onOpenDetail: () -> Unit,
    onSeek: (Long) -> Unit
) {
    val colors = MaterialTheme.colorScheme

    PlayerBackdrop {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 8.dp, end = QDimens.Gutter, top = 8.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "返回",
                        tint = colors.onSurface
                    )
                }
                Spacer(Modifier.width(4.dp))
                AlbumArt(
                    track = state.track,
                    modifier = Modifier.size(52.dp),
                    shape = RoundedCornerShape(QDimens.ArtRadiusSmall),
                    iconSize = 22.dp,
                    targetPx = 192
                )
                Spacer(Modifier.width(12.dp))
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onOpenDetail)
                        .padding(vertical = 4.dp, horizontal = 4.dp)
                ) {
                    AnimatedContent(
                        targetState = state.displayTitle,
                        transitionSpec = {
                            (fadeIn(tween(260)) + slideInVertically(tween(320, easing = FastOutSlowInEasing)) { it / 3 }) togetherWith
                                fadeOut(tween(140))
                        },
                        label = "lyricsTitle"
                    ) { value ->
                        Text(
                            text = value,
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = state.displayArtist,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = QDimens.Gutter),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "歌词",
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.onSurfaceVariant
                )
                Spacer(Modifier.width(6.dp))
                state.lyrics.source?.let { source ->
                    Text(
                        text = "· $source",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant.copy(alpha = 0.65f)
                    )
                }
                Spacer(Modifier.weight(1f))
                Text(
                    text = "滑动预览 · 自动回到当前句",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant.copy(alpha = 0.55f)
                )
            }

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                LyricsView(
                    lyrics = state.lyrics,
                    positionMs = state.positionMs,
                    isLoading = state.lyricsLoading,
                    onSeek = onSeek,
                    modifier = Modifier.fillMaxSize(),
                    horizontalPadding = QDimens.Gutter,
                    edgeFade = 80.dp
                )
            }
        }
    }
}
