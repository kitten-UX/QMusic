package com.quantstrato.quantmusic.data.lyrics

import android.content.ContentResolver
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.Closeable
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/**
 * 基于文件描述符的随机读取，用于解析 ID3 / MP4 / FLAC 的标签结构。
 */
internal class SeekableSource private constructor(
    private val pfd: ParcelFileDescriptor,
    private val stream: FileInputStream,
    private val channel: FileChannel
) : Closeable {

    val size: Long get() = runCatching { channel.size() }.getOrDefault(0L)

    fun read(offset: Long, length: Int): ByteArray? {
        if (offset < 0 || length <= 0) return null
        return runCatching {
            val buffer = ByteBuffer.allocate(length)
            channel.position(offset)
            while (buffer.hasRemaining()) {
                val read = channel.read(buffer)
                if (read <= 0) break
            }
            if (buffer.position() == 0) null else buffer.array().copyOf(buffer.position())
        }.getOrNull()
    }

    override fun close() {
        runCatching { channel.close() }
        runCatching { stream.close() }
        runCatching { pfd.close() }
    }

    companion object {
        fun open(resolver: ContentResolver, uri: Uri): SeekableSource? = runCatching {
            val pfd = resolver.openFileDescriptor(uri, "r") ?: return null
            val stream = FileInputStream(pfd.fileDescriptor)
            SeekableSource(pfd, stream, stream.channel)
        }.getOrNull()
    }
}
