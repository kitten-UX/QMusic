package com.quantstrato.quantmusic.data

import android.content.ContentResolver
import android.net.Uri
import com.quantstrato.quantmusic.data.lyrics.SeekableSource
import com.quantstrato.quantmusic.data.lyrics.ascii
import com.quantstrato.quantmusic.data.lyrics.syncSafeInt
import com.quantstrato.quantmusic.data.lyrics.u8
import com.quantstrato.quantmusic.data.lyrics.uint32LE

/**
 * 从容器头里读取采样率 / 位深：
 * - FLAC：STREAMINFO（20bit 采样率 + 5bit 位深）
 * - WAV：fmt chunk（16bit 位深）
 * 这是判定「hi res 无损」的关键依据，MediaExtractor 不提供位深。
 */
internal object HiResInspector {

    data class Spec(
        val sampleRateHz: Int = 0,
        val bitDepth: Int = 0,
        val channelCount: Int = 0
    ) {
        val isValid: Boolean get() = sampleRateHz > 0 || bitDepth > 0
    }

    fun inspect(resolver: ContentResolver, uri: Uri): Spec {
        val source = SeekableSource.open(resolver, uri) ?: return Spec()
        source.use { seekable ->
            flac(seekable)?.takeIf { it.isValid }?.let { return it }
            wav(seekable)?.takeIf { it.isValid }?.let { return it }
        }
        return Spec()
    }

    private fun flac(source: SeekableSource): Spec? {
        var offset = 0L
        val head = source.read(0, 4) ?: return null
        if (head.size != 4 || head.ascii(0, 4) != "fLaC") {
            val id3 = source.read(0, 10) ?: return null
            if (id3.size < 10) return null
            if (id3.u8(0) != 'I'.code || id3.u8(1) != 'D'.code || id3.u8(2) != '3'.code) return null
            offset = 10L + id3.syncSafeInt(6)
        }
        val magic = source.read(offset, 4) ?: return null
        if (magic.size < 4 || magic.ascii(0, 4) != "fLaC") return null

        val header = source.read(offset + 4, 4) ?: return null
        if (header.size < 4) return null
        val type = header.u8(0) and 0x7F
        if (type != 0) return null
        val length = (header.u8(1) shl 16) or (header.u8(2) shl 8) or header.u8(3)
        val info = source.read(offset + 8, minOf(length, 34)) ?: return null
        if (info.size < 18) return null

        val sampleRate = (info.u8(10) shl 12) or (info.u8(11) shl 4) or (info.u8(12) ushr 4)
        val channels = ((info.u8(12) and 0x0E) ushr 1) + 1
        val bitDepth = (((info.u8(12) and 0x01) shl 4) or (info.u8(13) ushr 4)) + 1
        return Spec(sampleRate, bitDepth, channels)
    }

    private fun wav(source: SeekableSource): Spec? {
        val head = source.read(0, 12) ?: return null
        if (head.size < 12) return null
        if (head.ascii(0, 4) != "RIFF" || head.ascii(8, 4) != "WAVE") return null

        var position = 12L
        var guard = 0
        while (guard++ < 32) {
            val chunk = source.read(position, 8) ?: return null
            if (chunk.size < 8) return null
            val id = chunk.ascii(0, 4)
            val size = chunk.uint32LE(4)
            if (id == "fmt ") {
                val fmt = source.read(position + 8, minOf(size, 32)) ?: return null
                if (fmt.size < 16) return null
                val channels = fmt.u8(2) or (fmt.u8(3) shl 8)
                val sampleRate = fmt.uint32LE(4)
                val bitDepth = fmt.u8(14) or (fmt.u8(15) shl 8)
                return Spec(sampleRate, bitDepth, channels)
            }
            position += 8 + size + (size and 1)
        }
        return null
    }
}
