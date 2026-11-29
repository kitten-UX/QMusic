package com.quantstrato.quantmusic.data

import android.content.Context
import com.quantstrato.quantmusic.data.lyrics.EmbeddedLyricsReader
import com.quantstrato.quantmusic.data.lyrics.LrcParser
import com.quantstrato.quantmusic.model.Lyrics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 歌词来源优先级：音频内嵌标签 > 同名 .lrc 文件。
 * 返回的是「原文歌词」，翻译识别由上层按设置开关决定。
 */
class LyricsRepository(private val context: Context) {

    suspend fun load(track: Track): Lyrics = withContext(Dispatchers.IO) {
        val embedded = runCatching {
            EmbeddedLyricsReader.read(context.contentResolver, track.uri)
        }.getOrNull()
        if (embedded != null && !embedded.isEmpty) return@withContext embedded

        readSidecar(track) ?: Lyrics.Empty
    }

    private fun readSidecar(track: Track): Lyrics? {
        val path = track.filePath ?: return null
        val lrcFile = File(path.substringBeforeLast('.', path) + ".lrc")
        if (!lrcFile.exists() || !lrcFile.canRead()) return null
        return runCatching {
            val text = readLrcText(lrcFile)
            if (LrcParser.looksLikeSynced(text)) {
                val lines = LrcParser.parse(text)
                if (lines.isEmpty()) null else Lyrics(lines, synced = true, source = "LRC 文件")
            } else {
                val lines = LrcParser.parsePlain(text)
                if (lines.isEmpty()) null else Lyrics(lines, synced = false, source = "LRC 文件")
            }
        }.getOrNull()
    }

    /** 中文 LRC 常见 GBK 编码，先按 UTF-8 解码，出现替换字符再回退。 */
    private fun readLrcText(file: File): String {
        val bytes = file.readBytes()
        val utf8 = String(bytes, Charsets.UTF_8)
        if (!utf8.contains('\uFFFD')) return utf8
        return runCatching { String(bytes, charset("GBK")) }.getOrDefault(utf8)
    }
}
