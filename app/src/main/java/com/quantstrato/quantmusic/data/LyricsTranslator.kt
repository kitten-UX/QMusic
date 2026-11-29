package com.quantstrato.quantmusic.data

import com.quantstrato.quantmusic.model.LyricLine

/**
 * 歌词翻译识别：从英文歌词常见的「原文 (翻译: 译文)」写法里拆出译文。
 * 同时支持全角/半角括号与冒号，例如：
 *   Hello, world (翻译: 你好，世界)
 *   Hello, world（翻译：你好，世界）
 */
object LyricsTranslator {

    private val PATTERN = Regex("""[\(（]\s*翻译\s*[:：]\s*([^\)）]*)[\)）]""")

    fun apply(lines: List<LyricLine>): List<LyricLine> = lines.map { line ->
        val match = PATTERN.find(line.text) ?: return@map line
        val translation = match.groupValues[1].trim()
        if (translation.isEmpty()) return@map line
        val original = line.text.removeRange(match.range).trim()
        line.copy(text = original.ifEmpty { line.text }, translation = translation)
    }

    /** 关闭识别时，仅去掉括号里的翻译标记，保留原文。 */
    fun strip(lines: List<LyricLine>): List<LyricLine> = lines.map { line ->
        val match = PATTERN.find(line.text) ?: return@map line
        val original = line.text.removeRange(match.range).trim()
        line.copy(text = original.ifEmpty { line.text }, translation = null)
    }
}
