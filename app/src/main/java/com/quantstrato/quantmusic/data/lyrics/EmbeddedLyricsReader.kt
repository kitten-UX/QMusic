package com.quantstrato.quantmusic.data.lyrics

import android.content.ContentResolver
import android.net.Uri
import com.quantstrato.quantmusic.model.Lyrics

/**
 * 依次尝试从音频文件内嵌标签中提取歌词：
 * ID3(SYLT/USLT) -> MP4(©lyr) -> FLAC(Vorbis Comment)
 */
object EmbeddedLyricsReader {

    fun read(resolver: ContentResolver, uri: Uri): Lyrics? {
        val source = SeekableSource.open(resolver, uri) ?: return null
        source.use { seekable ->
            val id3 = runCatching { Id3v2Parser.parse(seekable) }.getOrNull()
            if (id3 != null) {
                if (id3.synced.isNotEmpty()) {
                    return Lyrics(id3.synced.sortedBy { it.timeMs }, synced = true, source = "ID3 SYLT")
                }
                id3.unsynced?.let { text ->
                    fromText(text, "ID3 USLT")?.let { return it }
                }
            }
            val mp4 = runCatching { Mp4LyricsParser.parse(seekable) }.getOrNull()
            if (!mp4.isNullOrBlank()) {
                fromText(mp4, "MP4 ©lyr")?.let { return it }
            }
            val flac = runCatching { FlacLyricsParser.parse(seekable) }.getOrNull()
            if (!flac.isNullOrBlank()) {
                fromText(flac, "Vorbis LYRICS")?.let { return it }
            }
        }
        return null
    }

    private fun fromText(text: String, source: String): Lyrics? {
        val normalized = text.replace("\r\n", "\n").replace('\r', '\n')
        if (normalized.isBlank()) return null
        return if (LrcParser.looksLikeSynced(normalized)) {
            val lines = LrcParser.parse(normalized)
            if (lines.isEmpty()) null else Lyrics(lines, synced = true, source = source)
        } else {
            val lines = LrcParser.parsePlain(normalized)
            if (lines.isEmpty()) null else Lyrics(lines, synced = false, source = source)
        }
    }
}
