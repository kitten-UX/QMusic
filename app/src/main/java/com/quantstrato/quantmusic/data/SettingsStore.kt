package com.quantstrato.quantmusic.data

import android.content.Context
import com.quantstrato.quantmusic.ui.theme.DEFAULT_SEED
import com.quantstrato.quantmusic.ui.theme.ThemeSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 文件夹扫描策略。 */
enum class FolderMode { ALL, INCLUDE_ONLY, EXCLUDE }

/** 用户选择的一个文件夹（SAF 树 URI + 推导出的绝对路径前缀）。 */
data class FolderRule(
    val treeUri: String,
    val label: String,
    val pathPrefix: String?
)

data class ScanSettings(
    val excludedFormats: Set<String> = emptySet(),
    val folderMode: FolderMode = FolderMode.ALL,
    val folders: List<FolderRule> = emptyList()
)

/**
 * 全局设置：扫描过滤、DJ 过渡、歌词翻译识别。
 * 播放服务与 UI 同进程，服务直接监听这里的值即可。
 */
class SettingsStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("quant_settings", Context.MODE_PRIVATE)

    private val _scan = MutableStateFlow(readScan())
    val scan: StateFlow<ScanSettings> = _scan.asStateFlow()

    private val _djEnabled = MutableStateFlow(prefs.getBoolean(KEY_DJ, false))
    val djEnabled: StateFlow<Boolean> = _djEnabled.asStateFlow()

    private val _translationEnabled = MutableStateFlow(prefs.getBoolean(KEY_TRANSLATION, true))
    val translationEnabled: StateFlow<Boolean> = _translationEnabled.asStateFlow()

    private val _theme = MutableStateFlow(readTheme())
    val theme: StateFlow<ThemeSettings> = _theme.asStateFlow()

    // ------------------------------------------------------------- 外观

    fun setSeedColor(argb: Long) {
        _theme.value = _theme.value.copy(seedArgb = argb)
        persistTheme()
    }

    fun setBackgroundColor(argb: Long?) {
        _theme.value = _theme.value.copy(backgroundArgb = argb)
        persistTheme()
    }

    fun setDynamicColor(enabled: Boolean) {
        _theme.value = _theme.value.copy(dynamicColor = enabled)
        persistTheme()
    }

    private fun persistTheme() {
        val current = _theme.value
        prefs.edit()
            .putLong(KEY_SEED, current.seedArgb)
            .putLong(KEY_BACKGROUND, current.backgroundArgb ?: NO_COLOR)
            .putBoolean(KEY_DYNAMIC, current.dynamicColor)
            .apply()
    }

    private fun readTheme(): ThemeSettings {
        val background = prefs.getLong(KEY_BACKGROUND, NO_COLOR)
        return ThemeSettings(
            seedArgb = prefs.getLong(KEY_SEED, DEFAULT_SEED),
            backgroundArgb = if (background == NO_COLOR) null else background,
            dynamicColor = prefs.getBoolean(KEY_DYNAMIC, false)
        )
    }

    // ------------------------------------------------------------- 扫描

    fun toggleFormat(format: String) {
        val current = _scan.value
        val next = if (format in current.excludedFormats) {
            current.excludedFormats - format
        } else {
            current.excludedFormats + format
        }
        update(current.copy(excludedFormats = next))
    }

    fun setFolderMode(mode: FolderMode) {
        update(_scan.value.copy(folderMode = mode))
    }

    fun addFolder(rule: FolderRule) {
        val current = _scan.value
        if (current.folders.any { it.treeUri == rule.treeUri }) return
        update(current.copy(folders = current.folders + rule))
    }

    fun removeFolder(treeUri: String) {
        val current = _scan.value
        update(current.copy(folders = current.folders.filterNot { it.treeUri == treeUri }))
    }

    // ------------------------------------------------------------- 播放

    fun setDjEnabled(enabled: Boolean) {
        _djEnabled.value = enabled
        prefs.edit().putBoolean(KEY_DJ, enabled).apply()
    }

    /** 播放服务侧读取当前值（服务与 UI 各持有一个实例，直接读持久化值最稳）。 */
    fun djEnabledNow(): Boolean = prefs.getBoolean(KEY_DJ, false)

    fun setTranslationEnabled(enabled: Boolean) {
        _translationEnabled.value = enabled
        prefs.edit().putBoolean(KEY_TRANSLATION, enabled).apply()
    }

    // ------------------------------------------------------------- 存取

    private fun update(settings: ScanSettings) {
        _scan.value = settings
        prefs.edit()
            .putString(KEY_FORMATS, settings.excludedFormats.joinToString(","))
            .putString(KEY_FOLDER_MODE, settings.folderMode.name)
            .putString(KEY_FOLDERS, settings.folders.joinToString("\n") { rule ->
                listOf(rule.treeUri, rule.label.replace("|", "/"), rule.pathPrefix.orEmpty()).joinToString("|")
            })
            .apply()
    }

    private fun readScan(): ScanSettings {
        val formats = prefs.getString(KEY_FORMATS, "").orEmpty()
            .split(",")
            .filter { it.isNotBlank() }
            .toSet()
        val mode = runCatching {
            FolderMode.valueOf(prefs.getString(KEY_FOLDER_MODE, FolderMode.ALL.name)!!)
        }.getOrDefault(FolderMode.ALL)
        val folders = prefs.getString(KEY_FOLDERS, "").orEmpty()
            .lines()
            .filter { it.isNotBlank() }
            .mapNotNull { line ->
                val parts = line.split("|")
                if (parts.size < 3) return@mapNotNull null
                FolderRule(
                    treeUri = parts[0],
                    label = parts[1],
                    pathPrefix = parts[2].takeIf { it.isNotBlank() }
                )
            }
        return ScanSettings(formats, mode, folders)
    }

    companion object {
        private const val KEY_FORMATS = "excluded_formats"
        private const val KEY_FOLDER_MODE = "folder_mode"
        private const val KEY_FOLDERS = "folder_rules"
        private const val KEY_DJ = "dj_enabled"
        private const val KEY_TRANSLATION = "translation_enabled"
        private const val KEY_SEED = "theme_seed"
        private const val KEY_BACKGROUND = "theme_background"
        private const val KEY_DYNAMIC = "theme_dynamic"

        /** 用 0 作为「未设置底色」的哨兵值。 */
        private const val NO_COLOR = 0L

        /** 设置页展示的格式列表。 */
        val ALL_FORMATS = listOf(
            "MP3", "FLAC", "M4A", "AAC", "WAV", "OGG", "OPUS", "MP4", "AMR", "AIFF", "WMA", "APE", "DSF"
        )
    }
}

/** 当前扫描设置是否允许这首曲目进入曲库。 */
fun ScanSettings.allows(track: Track): Boolean {
    val format = track.containerLabel.uppercase()
    if (format.isNotBlank() && format in excludedFormats) return false

    if (folderMode == FolderMode.ALL || folders.isEmpty()) return true

    val matched = folders.any { rule ->
        val path = track.filePath
        if (!path.isNullOrBlank() && !rule.pathPrefix.isNullOrBlank()) {
            path.startsWith(rule.pathPrefix, ignoreCase = true)
        } else {
            track.uri.toString().startsWith(rule.treeUri)
        }
    }
    return when (folderMode) {
        FolderMode.INCLUDE_ONLY -> matched
        FolderMode.EXCLUDE -> !matched
        FolderMode.ALL -> true
    }
}
