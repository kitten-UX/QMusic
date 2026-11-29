package com.quantstrato.quantmusic.model

/**
 * 一行歌词。[timeMs] 为相对歌曲开始的时间戳，非同步歌词统一使用 -1。
 * [translation] 由「歌词翻译识别」从原文括号中拆出，可为空。
 */
data class LyricLine(
    val timeMs: Long,
    val text: String,
    val translation: String? = null
)

/**
 * 歌词集合。[synced] 为 true 表示带时间轴，可随播放高亮 / 跳转。
 * [source] 记录歌词来自音频文件中的哪个标签，便于在 UI 上展示来源。
 */
data class Lyrics(
    val lines: List<LyricLine> = emptyList(),
    val synced: Boolean = false,
    val source: String? = null
) {
    val isEmpty: Boolean get() = lines.isEmpty()

    /** 二分查找当前时间对应的歌词行下标，找不到返回 -1。 */
    fun indexAt(timeMs: Long): Int {
        if (!synced || lines.isEmpty()) return -1
        var low = 0
        var high = lines.size - 1
        var ans = -1
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (lines[mid].timeMs <= timeMs) {
                ans = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return ans
    }

    companion object {
        val Empty = Lyrics()
    }
}
