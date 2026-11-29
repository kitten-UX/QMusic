package com.quantstrato.quantmusic.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode as AnimRepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.quantstrato.quantmusic.data.Track
import com.quantstrato.quantmusic.ui.components.AlbumArt
import com.quantstrato.quantmusic.ui.theme.QDimens
import com.quantstrato.quantmusic.util.formatTime

@Composable
fun LibraryScreen(
    libraryState: LibraryUiState,
    playerState: PlayerUiState,
    onPlay: (List<Track>, Int) -> Unit,
    onOpenPlayer: () -> Unit,
    onOpenSettings: () -> Unit,
    onRefresh: () -> Unit,
    onImported: (Uri) -> Unit,
    onTogglePlay: () -> Unit,
    onMiniPlayerBounds: (Rect) -> Unit
) {
    val context = LocalContext.current
    var hasPermission by remember { mutableStateOf(hasMediaPermission(context)) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        hasPermission = hasMediaPermission(context)
        if (hasPermission) onRefresh()
    }

    LaunchedEffect(Unit) {
        if (!hasPermission) permissionLauncher.launch(requiredPermissions())
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            onImported(uri)
        }
    }

    val trackCount = (libraryState as? LibraryUiState.Ready)?.tracks?.size ?: 0
    val pickFile = { importLauncher.launch(arrayOf("audio/*", "video/mp4", "application/mp4")) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        LibraryHeader(
            count = trackCount,
            onOpenSettings = onOpenSettings,
            onRefresh = onRefresh,
            onImport = pickFile
        )

        when {
            !hasPermission -> PermissionCard(
                onRequest = { permissionLauncher.launch(requiredPermissions()) },
                modifier = Modifier.weight(1f)
            )

            libraryState is LibraryUiState.Loading -> LoadingBox(Modifier.weight(1f))

            libraryState is LibraryUiState.Empty -> EmptyLibrary(
                onImport = pickFile,
                modifier = Modifier.weight(1f)
            )

            libraryState is LibraryUiState.Ready -> LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 8.dp)
            ) {
                itemsIndexed(libraryState.tracks, key = { _, track -> track.id }) { index, track ->
                    TrackRow(
                        track = track,
                        current = playerState.track?.id == track.id,
                        playing = playerState.isPlaying && playerState.track?.id == track.id,
                        onClick = { onPlay(libraryState.tracks, index) }
                    )
                }
            }
        }

        val currentTrack = playerState.track
        if (currentTrack != null) {
            MiniPlayer(
                track = currentTrack,
                state = playerState,
                onOpenPlayer = onOpenPlayer,
                onTogglePlay = onTogglePlay,
                onBounds = onMiniPlayerBounds
            )
        }
    }
}

@Composable
private fun LibraryHeader(
    count: Int,
    onOpenSettings: () -> Unit,
    onRefresh: () -> Unit,
    onImport: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = QDimens.Gutter, end = 8.dp, top = 16.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BrandLogo(onClick = onOpenSettings)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "QuantMusic",
                style = MaterialTheme.typography.headlineSmall,
                color = colors.onSurface
            )
            Spacer(Modifier.height(1.dp))
            Text(
                text = if (count > 0) "本地音乐 · $count 首" else "本地音乐",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant
            )
        }
        IconButton(onClick = onImport) {
            Icon(Icons.Rounded.Add, contentDescription = "导入音频文件", tint = colors.onSurface)
        }
        IconButton(onClick = onRefresh) {
            Icon(Icons.Rounded.Refresh, contentDescription = "刷新曲库", tint = colors.onSurfaceVariant)
        }
    }
}

/** 左上角 Logo：点击进入设置。 */
@Composable
private fun BrandLogo(onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(colors.primaryContainer)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(24.dp)) {
            val s = size.minDimension
            val stroke = s * 0.11f
            drawCircle(
                color = colors.primary,
                radius = s * 0.32f,
                center = Offset(s * 0.46f, s * 0.46f),
                style = Stroke(width = stroke)
            )
            drawLine(
                color = colors.primary,
                start = Offset(s * 0.62f, s * 0.62f),
                end = Offset(s * 0.86f, s * 0.88f),
                strokeWidth = stroke,
                cap = StrokeCap.Round
            )
        }
    }
}

@Composable
private fun TrackRow(
    track: Track,
    current: Boolean,
    playing: Boolean,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(18.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 2.dp, vertical = 2.dp)
            .clip(shape)
            .background(
                if (current) colors.primaryContainer.copy(alpha = 0.65f) else Color.Transparent
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AlbumArt(
            track = track,
            modifier = Modifier.size(50.dp),
            shape = RoundedCornerShape(13.dp),
            iconSize = 22.dp,
            targetPx = 192
        )
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = buildSubtitle(track),
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(8.dp))
        if (current && playing) {
            PlayingIndicator()
        } else {
            Text(
                text = formatTime(track.durationMs),
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun PlayingIndicator(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary
) {
    val transition = rememberInfiniteTransition(label = "playing")
    val bars = listOf(0.45f, 1f, 0.65f).mapIndexed { index, base ->
        transition.animateFloat(
            initialValue = base,
            targetValue = base * 0.3f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 420 + index * 110, easing = LinearEasing),
                repeatMode = AnimRepeatMode.Reverse
            ),
            label = "bar$index"
        )
    }
    Row(
        modifier = modifier.height(16.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        bars.forEach { bar ->
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .fillMaxHeight(bar.value.coerceIn(0.15f, 1f))
                    .background(color, RoundedCornerShape(1.5.dp))
            )
        }
    }
}

private fun buildSubtitle(track: Track): String {
    val parts = mutableListOf<String>()
    track.artist?.let { parts.add(it) }
    track.containerLabel.takeIf { it.isNotBlank() }?.let { parts.add(it) }
    if (track.isVideoContainer) parts.add("MP4 容器")
    return if (parts.isEmpty()) "未知艺术家" else parts.joinToString(" · ")
}

@Composable
private fun MiniPlayer(
    track: Track,
    state: PlayerUiState,
    onOpenPlayer: () -> Unit,
    onTogglePlay: () -> Unit,
    onBounds: (Rect) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(22.dp)
    Surface(
        color = colors.surfaceContainerHigh,
        contentColor = colors.onSurface,
        shape = shape,
        tonalElevation = 3.dp,
        shadowElevation = 8.dp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .clickable(onClick = onOpenPlayer)
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AlbumArt(
                track = track,
                modifier = Modifier
                    .size(42.dp)
                    .onGloballyPositioned { onBounds(it.boundsInRoot()) },
                shape = RoundedCornerShape(12.dp),
                iconSize = 20.dp,
                targetPx = 160
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = state.displayTitle,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = state.displayArtist,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onTogglePlay) {
                Icon(
                    imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (state.isPlaying) "暂停" else "播放",
                    tint = colors.primary
                )
            }
        }
    }
}

@Composable
private fun PermissionCard(onRequest: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = colors.surfaceContainerLow,
            tonalElevation = 2.dp
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Rounded.MusicNote,
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier.size(32.dp)
                )
                Spacer(Modifier.height(12.dp))
                Text("需要读取本地音频", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "授权后 QuantMusic 才能读取歌曲信息、内嵌封面与歌词。",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(18.dp))
                Button(onClick = onRequest) { Text("授予权限") }
            }
        }
    }
}

@Composable
private fun EmptyLibrary(onImport: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = Icons.Rounded.MusicNote,
            contentDescription = null,
            tint = colors.onSurfaceVariant.copy(alpha = 0.4f),
            modifier = Modifier.size(36.dp)
        )
        Spacer(Modifier.height(12.dp))
        Text("未找到音乐文件", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(6.dp))
        Text(
            text = "把音频放进手机存储，或在设置里调整扫描范围、手动选择一个文件。",
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(18.dp))
        FilledTonalButton(onClick = onImport) { Text("选择文件") }
    }
}

@Composable
private fun LoadingBox(modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(
            modifier = Modifier.size(26.dp),
            strokeWidth = 2.dp,
            color = MaterialTheme.colorScheme.primary
        )
    }
}

// ------------------------------------------------------------------ 权限

private fun requiredPermissions(): Array<String> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
    arrayOf(
        Manifest.permission.READ_MEDIA_AUDIO,
        Manifest.permission.READ_MEDIA_VIDEO,
        Manifest.permission.POST_NOTIFICATIONS
    )
} else {
    arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
}

private fun hasMediaPermission(context: Context): Boolean {
    val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }
    return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
}
