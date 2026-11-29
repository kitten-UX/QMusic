package com.quantstrato.quantmusic.ui

import androidx.compose.foundation.background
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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.quantstrato.quantmusic.data.AudioFileMetadata
import com.quantstrato.quantmusic.ui.components.AlbumArt
import com.quantstrato.quantmusic.ui.components.HiResLogo
import com.quantstrato.quantmusic.ui.components.PlayerBackdrop
import com.quantstrato.quantmusic.ui.theme.QDimens
import com.quantstrato.quantmusic.util.formatTime
import java.util.Locale

/**
 * 歌曲详细信息：文件路径、容器与编码规格、hi res 判定等。
 */
@Composable
fun DetailScreen(
    state: PlayerUiState,
    onBack: () -> Unit
) {
    PlayerBackdrop {
        DetailContent(state = state, onBack = onBack)
    }
}

@Composable
private fun DetailContent(
    state: PlayerUiState,
    onBack: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val metadata = state.metadata

    Column(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 4.dp),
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
            Text(
                text = "歌曲信息",
                style = MaterialTheme.typography.titleMedium,
                color = colors.onSurface
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = QDimens.Gutter)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AlbumArt(
                    track = state.track,
                    modifier = Modifier.size(72.dp),
                    shape = RoundedCornerShape(18.dp),
                    iconSize = 28.dp,
                    targetPx = 256
                )
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.displayTitle,
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = state.displayArtist,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (metadata?.isHiRes == true) {
                            HiResLogo()
                        } else {
                            Text(
                                text = if (metadata?.isLossless == true) "无损" else "有损",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.onSurfaceVariant
                            )
                        }
                        if (metadata?.isDolbyAtmos == true) {
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Dolby Atmos",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.onTertiaryContainer,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(colors.tertiaryContainer)
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(20.dp))

            SectionTitle("文件路径")
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = colors.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                SelectionContainer {
                    Text(
                        text = metadata?.filePath ?: metadata?.uri ?: state.track?.uri?.toString() ?: "—",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            Spacer(Modifier.height(18.dp))

            SectionTitle("音频信息")
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = colors.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(vertical = 6.dp)) {
                    InfoRow("容器格式", metadata?.containerLabel ?: state.track?.containerLabel ?: "—")
                    InfoRow("编码", metadata?.formatLabel ?: "—")
                    InfoRow("MIME", metadata?.mimeType ?: "—")
                    InfoRow("采样率", AudioFileMetadata.formatSampleRate(metadata?.sampleRateHz ?: 0))
                    InfoRow(
                        "位深",
                        metadata?.bitDepth?.takeIf { it > 0 }?.let { "$it bit" } ?: "未知"
                    )
                    InfoRow(
                        "声道",
                        metadata?.channelCount?.takeIf { it > 0 }?.let { "$it" } ?: "—"
                    )
                    InfoRow(
                        "码率",
                        metadata?.bitrateBps?.takeIf { it > 0 }?.let { "${it / 1000} kbps" } ?: "—"
                    )
                    InfoRow("时长", formatTime(metadata?.durationMs ?: state.durationMs))
                    InfoRow("文件大小", formatSize(metadata?.sizeBytes ?: state.track?.sizeBytes ?: 0L))
                    InfoRow(
                        "音质等级",
                        when {
                            metadata?.isHiRes == true -> "hi res 无损"
                            metadata?.isLossless == true -> "无损"
                            else -> "标准"
                        }
                    )
                    InfoRow("歌词来源", state.lyrics.source ?: "无内嵌歌词")
                }
            }

            Spacer(Modifier.height(28.dp))
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(bottom = 8.dp)
    )
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.width(16.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun formatSize(bytes: Long): String {
    if (bytes <= 0) return "—"
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1) String.format(Locale.US, "%.1f MB", mb) else "${bytes / 1024} KB"
}
