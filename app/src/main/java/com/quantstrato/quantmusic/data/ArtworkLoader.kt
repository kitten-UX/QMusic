package com.quantstrato.quantmusic.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 专辑封面读取：直接从音频文件的内嵌图片（ID3 APIC / MP4 covr / FLAC PICTURE）解码。
 */
object ArtworkLoader {

    private const val MAX_CACHE_BYTES = 24 * 1024 * 1024

    private val cache = object : LruCache<String, Bitmap>(MAX_CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    fun cached(trackId: String, targetPx: Int = 768): Bitmap? = cache.get(cacheKey(trackId, targetPx))

    suspend fun load(context: Context, track: Track, targetPx: Int = 768): Bitmap? =
        withContext(Dispatchers.IO) {
            val key = cacheKey(track.id, targetPx)
            cache.get(key) ?: decode(context, track, targetPx)?.also { cache.put(key, it) }
        }

    /** 列表缩略图与播放页大图分开缓存，避免大图被小尺寸解码结果污染。 */
    private fun cacheKey(trackId: String, targetPx: Int): String =
        trackId + if (targetPx >= 512) "#L" else "#S"

    private fun decode(context: Context, track: Track, target: Int): Bitmap? {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, track.uri)
            val bytes = runCatching { retriever.embeddedPicture }.getOrNull()
            if (bytes != null && bytes.isNotEmpty()) {
                decodeSampled(bytes, target)?.let { return it }
            }
        } catch (_: Exception) {
            // 无封面或容器不支持
        } finally {
            runCatching { retriever.release() }
        }
        return null
    }

    private fun decodeSampled(bytes: ByteArray, target: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sample = 1
        val maxDimension = maxOf(bounds.outWidth, bounds.outHeight)
        while (maxDimension / sample > target * 2) {
            sample *= 2
        }

        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) }.getOrNull()
    }
}
