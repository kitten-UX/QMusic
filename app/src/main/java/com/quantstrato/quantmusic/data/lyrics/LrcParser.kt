package com.quantstrato.quantmusic.data.lyrics

import com.quantstrato.quantmusic.model.LyricLine

/**
 * LRC 文本解析，支持：
 * - 一行多个时间标签 [00:12.00][01:20.50]
 * - 毫秒位数 1~3 位、[mm:ss] 无小数
 * - [offset:±ms] 全局偏移
 * - 逐字标签 <00:12.34>
 */
object LrcParser {

    private val TIME_TAG = Regex("""\[(\d{1,4}):(\d{1,2})(?:[.:](\d{1,3}))?]""")
    private val WORD_TAG = Regex("""<\d{1,4}:\d{1,2}(?:[.:]\d{1,3})?>""")
    private val OFFSET_TAG = Regex("""\[offset:\s*([+-]?\d+)]""", RegexOption.IGNORE_CASE)
    private val META_TAG = Regex("""^\[(ti|ar|al|by|au|re|ve|length|offset):.*]$""", RegexOption.IGNORE_CASE)

    fun looksLikeSynced(text: String): Boolean = TIME_TAG.containsMatchIn(text)

    fun parse(text: String): List<LyricLine> {
        val offset = OFFSET_TAG.find(text)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        val result = ArrayList<LyricLine>()
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            val matches = TIME_TAG.findAll(line).toList()
            if (matches.isEmpty()) continue
            val content = WORD_TAG.replace(TIME_TAG.replace(line, ""), "").trim()
            if (content.isEmpty()) continue
            for (match in matches) {
                val minutes = match.groupValues[1].toLongOrNull() ?: continue
                val seconds = match.groupValues[2].toLongOrNull() ?: continue
                val fractionRaw = match.groupValues[3]
                val fraction = when (fractionRaw.length) {
                    0 -> 0L
                    1 -> (fractionRaw.toLongOrNull() ?: 0L) * 100
                    2 -> (fractionRaw.toLongOrNull() ?: 0L) * 10
                    else -> fractionRaw.take(3).toLongOrNull() ?: 0L
                }
                val time = minutes * 60_000L + seconds * 1000L + fraction - offset
                result += LyricLine(time.coerceAtLeast(0L), content)
            }
        }
        return result.sortedBy { it.timeMs }
    }

    /** 无时间轴的纯文本歌词。 */
    fun parsePlain(text: String): List<LyricLine> = text.lineSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() && !META_TAG.matches(it) }
        .map { LyricLine(UNSYNCED_TIME, it) }
        .toList()

    const val UNSYNCED_TIME = -1L
}
