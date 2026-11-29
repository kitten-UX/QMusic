package com.quantstrato.quantmusic.data.lyrics

import com.quantstrato.quantmusic.model.LyricLine
import java.io.ByteArrayOutputStream

/**
 * ID3v2 歌词解析：
 * - USLT（非同步歌词，多数播放器会把 LRC 文本塞在这里）
 * - SYLT（同步歌词，带毫秒时间戳）
 */
internal object Id3v2Parser {

    data class Result(
        val unsynced: String? = null,
        val synced: List<LyricLine> = emptyList()
    )

    private const val MAX_TAG_SIZE = 8 * 1024 * 1024

    fun parse(source: SeekableSource): Result? {
        val header = source.read(0, 10) ?: return null
        if (header.size < 10) return null
        if (header.u8(0) != 'I'.code || header.u8(1) != 'D'.code || header.u8(2) != '3'.code) return null

        val major = header.u8(3)
        val flags = header.u8(5)
        val declaredSize = header.syncSafeInt(6)
        if (declaredSize <= 0) return null

        val body = source.read(10, minOf(declaredSize, MAX_TAG_SIZE)) ?: return null
        val data = if (flags and 0x80 != 0) deUnsynchronise(body) else body

        var unsynced: String? = null
        var synced: List<LyricLine> = emptyList()

        var position = 0
        var guard = 0
        while (position < data.size && guard++ < 4096) {
            if (major == 2) {
                if (position + 6 > data.size) break
                val id = data.ascii(position, 3)
                if (id[0] == '\u0000') break
                val size = (data.u8(position + 3) shl 16) or
                    (data.u8(position + 4) shl 8) or
                    data.u8(position + 5)
                position += 6
                if (size <= 0 || position + size > data.size) break
                val payload = data.copyOfRange(position, position + size)
                position += size
                when (id) {
                    "ULT" -> unsynced = parseUslt(payload) ?: unsynced
                    "SLT" -> parseSylt(payload).takeIf { it.isNotEmpty() }?.let { synced = it }
                }
            } else {
                if (position + 10 > data.size) break
                val id = data.ascii(position, 4)
                if (id[0] == '\u0000') break
                val size = if (major >= 4) data.syncSafeInt(position + 4) else data.int32BE(position + 4)
                val frameFlags = (data.u8(position + 8) shl 8) or data.u8(position + 9)
                position += 10
                if (size <= 0 || position + size > data.size) break
                val payload = data.copyOfRange(position, position + size)
                position += size

                // 压缩 / 加密帧无法直接解析，跳过
                val unreadable = if (major == 3) {
                    frameFlags and 0x00C0 != 0
                } else {
                    frameFlags and 0x000C != 0
                }
                if (unreadable) continue

                when (id) {
                    "USLT" -> unsynced = parseUslt(payload) ?: unsynced
                    "SYLT" -> parseSylt(payload).takeIf { it.isNotEmpty() }?.let { synced = it }
                }
            }
            if (synced.isNotEmpty() && !unsynced.isNullOrBlank()) break
        }

        if (unsynced.isNullOrBlank() && synced.isEmpty()) return null
        return Result(unsynced, synced)
    }

    // ------------------------------------------------------------- frames

    private fun parseUslt(payload: ByteArray): String? {
        if (payload.size < 5) return null
        val encoding = payload.u8(0)
        var position = 4 // encoding + 3 字节语言码
        position = skipDescriptor(payload, position, encoding)
        if (position >= payload.size) return null
        return decode(payload, position, payload.size, encoding).trim().ifEmpty { null }
    }

    private fun parseSylt(payload: ByteArray): List<LyricLine> {
        if (payload.size < 8) return emptyList()
        val encoding = payload.u8(0)
        val timeFormat = payload.u8(4) // 1 = MPEG 帧, 2 = 毫秒
        var position = skipDescriptor(payload, 6, encoding)
        val out = mutableListOf<LyricLine>()
        var guard = 0
        while (position < payload.size && guard++ < 8192) {
            val (text, afterText) = readTerminated(payload, position, encoding)
            position = afterText
            if (position + 4 > payload.size) break
            val timestamp = payload.int32BE(position)
            position += 4
            if (timeFormat == 2 && text.isNotBlank()) {
                out += LyricLine(timestamp.toLong().coerceAtLeast(0L), text.trim())
            }
        }
        return out
    }

    // ------------------------------------------------------------- text

    private fun skipDescriptor(data: ByteArray, start: Int, encoding: Int): Int =
        readTerminated(data, start, encoding).second

    private fun readTerminated(data: ByteArray, start: Int, encoding: Int): Pair<String, Int> {
        var i = start
        if (encoding == 1 || encoding == 2) {
            while (i + 1 < data.size) {
                if (data[i] == 0.toByte() && data[i + 1] == 0.toByte()) {
                    return decode(data, start, i, encoding) to (i + 2)
                }
                i += 2
            }
            return decode(data, start, data.size, encoding) to data.size
        }
        while (i < data.size) {
            if (data[i] == 0.toByte()) return decode(data, start, i, encoding) to (i + 1)
            i++
        }
        return decode(data, start, data.size, encoding) to data.size
    }

    private fun decode(data: ByteArray, start: Int, end: Int, encoding: Int): String {
        if (start >= end) return ""
        val slice = data.copyOfRange(start, end.coerceAtMost(data.size))
        return when (encoding) {
            0 -> String(slice, Charsets.ISO_8859_1)
            1 -> decodeUtf16(slice)
            2 -> String(slice, Charsets.UTF_16BE)
            else -> String(slice, Charsets.UTF_8)
        }
    }

    private fun decodeUtf16(bytes: ByteArray): String {
        if (bytes.size >= 2) {
            if (bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
                return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
            }
            if (bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
                return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
            }
        }
        return String(bytes, Charsets.UTF_16LE)
    }

    private fun deUnsynchronise(data: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(data.size)
        var i = 0
        while (i < data.size) {
            val b = data[i]
            out.write(b.toInt())
            if (b.u8 == 0xFF && i + 1 < data.size && data[i + 1] == 0.toByte()) {
                i += 2
            } else {
                i++
            }
        }
        return out.toByteArray()
    }
}

private val Byte.u8: Int get() = toInt() and 0xFF
