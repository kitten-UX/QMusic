package com.quantstrato.quantmusic.ui

import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.quantstrato.quantmusic.data.FolderMode
import com.quantstrato.quantmusic.data.FolderRule
import com.quantstrato.quantmusic.data.ScanSettings
import com.quantstrato.quantmusic.data.SettingsStore
import com.quantstrato.quantmusic.ui.theme.BackgroundPresets
import com.quantstrato.quantmusic.ui.theme.QDimens
import com.quantstrato.quantmusic.ui.theme.ThemePresets
import com.quantstrato.quantmusic.ui.theme.ThemeSettings

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: ScanSettings,
    djEnabled: Boolean,
    translationEnabled: Boolean,
    themeSettings: ThemeSettings,
    onBack: () -> Unit,
    onToggleFormat: (String) -> Unit,
    onFolderMode: (FolderMode) -> Unit,
    onAddFolder: (Uri) -> Unit,
    onRemoveFolder: (String) -> Unit,
    onToggleDj: (Boolean) -> Unit,
    onToggleTranslation: (Boolean) -> Unit,
    onSeedColor: (Long) -> Unit,
    onBackgroundColor: (Long?) -> Unit,
    onDynamicColor: (Boolean) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri -> if (uri != null) onAddFolder(uri) }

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
                text = "设置",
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
            // ------------------------------------------------ 外观
            SectionLabel("外观")
            ThemePreview()

            Spacer(Modifier.height(12.dp))
            Text(
                text = "主题色",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurface
            )
            Spacer(Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ThemePresets.forEach { preset ->
                    ColorSwatch(
                        color = Color(preset.argb),
                        selected = themeSettings.seedArgb == preset.argb,
                        label = preset.name
                    ) { onSeedColor(preset.argb) }
                }
            }

            Spacer(Modifier.height(10.dp))
            HueSlider(current = themeSettings.seed, onPick = onSeedColor)

            Spacer(Modifier.height(16.dp))
            Text(
                text = "背景色",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurface
            )
            Spacer(Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                BackgroundPresets.forEach { preset ->
                    BackgroundChip(
                        name = preset.name,
                        color = preset.argb?.let { Color(it) },
                        selected = themeSettings.backgroundArgb == preset.argb
                    ) { onBackgroundColor(preset.argb) }
                }
            }

            Spacer(Modifier.height(12.dp))
            SettingSwitch(
                title = "动态取色",
                subtitle = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    "跟随系统壁纸生成整套配色（Monet），开启后忽略上面的主题色与背景色"
                } else {
                    "需要 Android 12 及以上系统"
                },
                checked = themeSettings.dynamicColor,
                enabled = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S,
                onCheckedChange = onDynamicColor
            )

            Spacer(Modifier.height(18.dp))

            // ------------------------------------------------ 歌词
            SectionLabel("歌词")
            SettingSwitch(
                title = "歌词翻译识别",
                subtitle = "自动识别“原文 (翻译: 译文)”格式，译文以浅色显示在原句下方",
                checked = translationEnabled,
                onCheckedChange = onToggleTranslation
            )

            Spacer(Modifier.height(18.dp))

            // ------------------------------------------------ 播放
            SectionLabel("播放")
            SettingSwitch(
                title = "DJ 过渡",
                subtitle = "分析下一首的节拍与入点，双解码器交叉混音；当前曲目无法解析节拍时自动置灰",
                checked = djEnabled,
                onCheckedChange = onToggleDj
            )

            Spacer(Modifier.height(18.dp))

            // ------------------------------------------------ 格式
            SectionLabel("排除音频格式")
            Text(
                text = "被选中的格式不会出现在曲库中",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(0.dp)
            ) {
                SettingsStore.ALL_FORMATS.forEach { format ->
                    val excluded = format in settings.excludedFormats
                    FilterChip(
                        selected = excluded,
                        onClick = { onToggleFormat(format) },
                        label = { Text(format) }
                    )
                }
            }

            Spacer(Modifier.height(18.dp))

            // ------------------------------------------------ 文件夹
            SectionLabel("扫描范围")
            Text(
                text = "可选择只扫描指定文件夹，或排除某些文件夹",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FolderModeChip("全部", settings.folderMode == FolderMode.ALL) {
                    onFolderMode(FolderMode.ALL)
                }
                FolderModeChip("仅扫描", settings.folderMode == FolderMode.INCLUDE_ONLY) {
                    onFolderMode(FolderMode.INCLUDE_ONLY)
                }
                FolderModeChip("排除", settings.folderMode == FolderMode.EXCLUDE) {
                    onFolderMode(FolderMode.EXCLUDE)
                }
            }

            Spacer(Modifier.height(10.dp))
            if (settings.folders.isEmpty()) {
                Text(
                    text = "还没有添加文件夹",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant.copy(alpha = 0.7f)
                )
            } else {
                settings.folders.forEach { rule ->
                    FolderRow(rule = rule, onRemove = { onRemoveFolder(rule.treeUri) })
                }
            }

            Spacer(Modifier.height(10.dp))
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = colors.primaryContainer.copy(alpha = 0.7f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { folderPicker.launch(null) }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        tint = colors.onPrimaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "添加文件夹",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.onPrimaryContainer
                    )
                }
            }

            Spacer(Modifier.height(28.dp))
            Text(
                text = "QuantMusic 0.15beta",
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** 实时预览：直接取当前 MaterialTheme 的配色画一个小播放卡。 */
@Composable
private fun ThemePreview() {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = colors.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        listOf(
                            colors.primaryContainer.copy(alpha = 0.85f),
                            colors.surface,
                            colors.secondaryContainer.copy(alpha = 0.8f)
                        )
                    )
                )
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.primary),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "♪",
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.onPrimary
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "主题预览",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.onSurface
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "标题 / 正文 / 强调色同步变化",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(colors.surfaceVariant)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.42f)
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(colors.primary)
                    )
                }
            }
        }
    }
}

@Composable
private fun ColorSwatch(
    color: Color,
    selected: Boolean,
    label: String,
    onClick: () -> Unit
) {
    val outline = MaterialTheme.colorScheme.onSurface
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(color)
                .then(
                    if (selected) Modifier.border(2.dp, outline, CircleShape) else Modifier
                )
                .clickable(onClick = onClick)
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun BackgroundChip(
    name: String,
    color: Color?,
    selected: Boolean,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val container = if (selected) colors.primary else colors.surfaceContainerHigh
    val content = if (selected) colors.onPrimary else colors.onSurfaceVariant
    Surface(shape = RoundedCornerShape(50), color = container) {
        Row(
            modifier = Modifier
                .clickable(onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(14.dp)
                    .clip(CircleShape)
                    .then(
                        if (color != null) {
                            Modifier.background(color)
                        } else {
                            Modifier.background(
                                Brush.linearGradient(
                                    listOf(colors.primaryContainer, colors.secondaryContainer)
                                )
                            )
                        }
                    )
                    .border(1.dp, content.copy(alpha = 0.35f), CircleShape)
            )
            Spacer(Modifier.width(6.dp))
            Text(text = name, style = MaterialTheme.typography.labelLarge, color = content)
        }
    }
}

@Composable
private fun HueSlider(current: Color, onPick: (Long) -> Unit) {
    var hue by remember { mutableFloatStateOf(current.hue()) }
    Slider(
        value = hue,
        onValueChange = { value ->
            hue = value
            val picked = Color.hsv(value, 0.42f, 0.46f)
            onPick((picked.toArgb().toLong() and 0xFFFFFFFFL))
        },
        valueRange = 0f..360f,
        modifier = Modifier.fillMaxWidth()
    )
}

private fun Color.hue(): Float {
    val maxC = maxOf(red, green, blue)
    val minC = minOf(red, green, blue)
    val d = maxC - minC
    if (d == 0f) return 0f
    val h = when (maxC) {
        red -> ((green - blue) / d) % 6f
        green -> (blue - red) / d + 2f
        else -> (red - green) / d + 4f
    } * 60f
    return if (h < 0f) h + 360f else h
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(bottom = 6.dp)
    )
}

@Composable
private fun SettingSwitch(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colors.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = enabled) { onCheckedChange(!checked) }
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (enabled) colors.onSurface else colors.onSurface.copy(alpha = 0.4f)
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant.copy(alpha = if (enabled) 1f else 0.5f)
                )
            }
            Spacer(Modifier.width(12.dp))
            Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
        }
    }
}

@Composable
private fun FolderModeChip(text: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(selected = selected, onClick = onClick, label = { Text(text) })
}

@Composable
private fun FolderRow(rule: FolderRule, onRemove: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(colors.surfaceContainerLow)
            .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = rule.label,
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        IconButton(onClick = onRemove, modifier = Modifier.size(36.dp)) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "移除",
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
