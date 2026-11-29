package com.quantstrato.quantmusic.data.lyrics

/**
 * FLAC 的 Vorbis Comment（metadata block type 4）歌词：
 * 常见字段为 LYRICS / UNSYNCEDLYRICS / SYNCEDLYRICS。
 */
internal object FlacLyricsParser {

    private const val MAX_BLOCK = 8 * 1024 * 1024
    private val KEYS = setOf("LYRICS", "UNSYNCEDLYRICS", "SYNCEDLYRICS", "LYRIC", "UNSYNCED LYRICS")

    fun parse(source: SeekableSource): String? {
        val head = source.read(0, 4)
        var offset: Long
        if (head != null && head.size == 4 && head.ascii(0, 4) == "fLaC") {
            offset = 0L
        } else {
            val id3 = source.read(0, 10) ?: return null
            if (id3.size < 10) return null
            if (id3.u8(0) != 'I'.code || id3.u8(1) != 'D'.code || id3.u8(2) != '3'.code) return null
            offset = 10L + id3.syncSafeInt(6)
        }

        val magic = source.read(offset, 4) ?: return null
        if (magic.size < 4 || magic.ascii(0, 4) != "fLaC") return null

        var position = offset + 4
        var guard = 0
        while (guard++ < 128) {
            val header = source.read(position, 4) ?: return null
            if (header.size < 4) return null
            val isLast = header.u8(0) and 0x80 != 0
            val type = header.u8(0) and 0x7F
            val length = (header.u8(1) shl 16) or (header.u8(2) shl 8) or header.u8(3)
            position += 4
            if (type == 4) {
                val data = source.read(position, minOf(length, MAX_BLOCK)) ?: return null
                return parseVorbisComment(data)
            }
            position += length
            if (isLast) break
        }
        return null
    }

    private fun parseVorbisComment(data: ByteArray): String? {
        var position = 0
        if (position + 4 > data.size) return null
        val vendorLength = data.uint32LE(position)
        position += 4
        if (vendorLength < 0 || position + vendorLength + 4 > data.size) return null
        position += vendorLength

        val count = data.uint32LE(position)
        position += 4
        if (count < 0) return null

        var index = 0
        while (index < count && position + 4 <= data.size) {
            val length = data.uint32LE(position)
            position += 4
            if (length < 0 || position + length > data.size) break
            val entry = String(data, position, length, Charsets.UTF_8)
            position += length
            index++

            val separator = entry.indexOf('=')
            if (separator <= 0) continue
            val key = entry.substring(0, separator).trim().uppercase()
            if (key in KEYS) {
                val value = entry.substring(separator + 1).trim()
                if (value.isNotEmpty()) return value
            }
        }
        return null
    }
}
