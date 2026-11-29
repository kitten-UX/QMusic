package com.quantstrato.quantmusic.data.lyrics

/**
 * MP4 / M4A 的歌词标签：moov.udta.meta.ilst.©lyr
 * 少数文件会放在 moov.udta.©lyr，这里用递归查找兼容两种情况。
 */
internal object Mp4LyricsParser {

    private const val MAX_MOOV_BYTES = 32 * 1024 * 1024

    private val CONTAINERS = setOf(
        "moov", "trak", "mdia", "minf", "stbl", "edts", "dinf", "udta", "meta", "ilst"
    )

    private class Box(val type: String, val start: Int, val end: Int)

    fun parse(source: SeekableSource): String? {
        val moov = findTopLevelBox(source, "moov") ?: return null
        val length = minOf(moov.second.toLong(), MAX_MOOV_BYTES.toLong()).toInt()
        if (length <= 16) return null
        val data = source.read(moov.first, length) ?: return null
        return findLyrics(data, 0, data.size, 0)
    }

    private fun findTopLevelBox(source: SeekableSource, type: String): Pair<Long, Int>? {
        var offset = 0L
        var guard = 0
        val fileSize = source.size
        while (guard++ < 4096) {
            val header = source.read(offset, 8) ?: return null
            if (header.size < 8) return null
            var size = header.int32BE(0).toLong() and 0xFFFFFFFFL
            val boxType = header.ascii(4, 4)
            var headerSize = 8L
            if (size == 1L) {
                val large = source.read(offset + 8, 8) ?: return null
                size = readUInt64(large, 0)
                headerSize = 16L
            } else if (size == 0L) {
                size = (fileSize - offset).coerceAtLeast(0L)
            }
            if (size < headerSize || size > Int.MAX_VALUE) return null
            if (boxType == type) return (offset + headerSize) to (size - headerSize).toInt()
            offset += size
            if (offset >= fileSize) return null
        }
        return null
    }

    private fun findLyrics(data: ByteArray, start: Int, end: Int, depth: Int): String? {
        if (depth > 6) return null
        for (box in children(data, start, end)) {
            if (box.type == "©lyr" || box.type == "lyr ") {
                readDataText(data, box.start, box.end)?.let { return it }
            }
            if (box.type in CONTAINERS) {
                val childStart = if (box.type == "meta") box.start + 4 else box.start
                if (childStart < box.end) {
                    findLyrics(data, childStart, box.end, depth + 1)?.let { return it }
                }
            }
        }
        return null
    }

    private fun readDataText(data: ByteArray, start: Int, end: Int): String? {
        for (box in children(data, start, end)) {
            if (box.type != "data") continue
            if (box.start + 8 > box.end) continue
            val typeIndicator = data.int32BE(box.start)
            val payloadStart = box.start + 8
            if (payloadStart >= box.end) return null
            val bytes = data.copyOfRange(payloadStart, box.end)
            val text = if (typeIndicator == 2) {
                String(bytes, Charsets.UTF_16BE)
            } else {
                String(bytes, Charsets.UTF_8)
            }
            return text.trim().ifEmpty { null }
        }
        return null
    }

    private fun children(data: ByteArray, start: Int, end: Int): List<Box> {
        val out = ArrayList<Box>()
        var position = start
        var guard = 0
        while (position + 8 <= end && guard++ < 2048) {
            var size = data.int32BE(position).toLong() and 0xFFFFFFFFL
            val type = data.ascii(position + 4, 4)
            var headerSize = 8
            if (size == 1L) {
                if (position + 16 > end) break
                size = readUInt64(data, position + 8)
                headerSize = 16
            } else if (size == 0L) {
                size = (end - position).toLong()
            }
            if (size < headerSize || position + size > end) break
            out += Box(type, position + headerSize, (position + size).toInt())
            position += size.toInt()
        }
        return out
    }

    private fun readUInt64(data: ByteArray, offset: Int): Long {
        if (offset + 8 > data.size) return 0L
        val high = data.int32BE(offset).toLong() and 0xFFFFFFFFL
        val low = data.int32BE(offset + 4).toLong() and 0xFFFFFFFFL
        return (high shl 32) or low
    }
}
