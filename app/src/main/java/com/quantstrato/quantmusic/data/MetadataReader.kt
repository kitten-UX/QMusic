package com.quantstrato.quantmusic.data

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 直接从音频文件读取标题 / 艺术家 / 专辑 / 时长 / 编码信息，
 * 并结合容器头解析位深，判定是否为 hi res 无损与杜比全景声。
 */
class MetadataReader(private val context: Context) {

    private val cache = object : LruCache<String, AudioFileMetadata>(32) {}

    fun cached(trackId: String): AudioFileMetadata? = cache.get(trackId)

    fun forget(trackId: String) {
        cache.remove(trackId)
    }

    suspend fun read(track: Track): AudioFileMetadata = withContext(Dispatchers.IO) {
        cache.get(track.id) ?: extract(track).also { cache.put(track.id, it) }
    }

    private fun extract(track: Track): AudioFileMetadata {
        var title: String? = null
        var artist: String? = null
        var album: String? = null
        var duration = 0L
        var hasArtwork = false

        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, track.uri)
            title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
            artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)
            album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
            duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            hasArtwork = runCatching {
                retriever.embeddedPicture?.isNotEmpty() == true
            }.getOrDefault(false)
        } catch (_: Exception) {
            // 部分容器不支持 MediaMetadataRetriever，交给下面的兜底
        } finally {
            runCatching { retriever.release() }
        }

        var mime: String? = null
        var channels = 0
        var sampleRate = 0
        var bitrate = 0
        var codecs: String? = null

        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, track.uri, null)
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val trackMime = format.stringOr(MediaFormat.KEY_MIME) ?: continue
                if (trackMime.startsWith("audio/")) {
                    mime = trackMime
                    channels = format.intOr(MediaFormat.KEY_CHANNEL_COUNT)
                    sampleRate = format.intOr(MediaFormat.KEY_SAMPLE_RATE)
                    bitrate = format.intOr(MediaFormat.KEY_BIT_RATE)
                    codecs = format.stringOr("codecs-string")
                    break
                }
            }
        } catch (_: Exception) {
            // 忽略
        } finally {
            runCatching { extractor.release() }
        }

        var bitDepth = 0
        val spec = runCatching { HiResInspector.inspect(context.contentResolver, track.uri) }
            .getOrDefault(HiResInspector.Spec())
        if (spec.sampleRateHz > 0) sampleRate = spec.sampleRateHz
        if (spec.channelCount > 0) channels = spec.channelCount
        if (spec.bitDepth > 0) bitDepth = spec.bitDepth

        val lossless = mime in AudioFileMetadata.LOSSLESS_MIME ||
            track.containerLabel.uppercase() in setOf("FLAC", "WAV", "AIFF", "ALAC", "DSF", "APE")

        return AudioFileMetadata(
            title = title?.trim()?.takeIf { it.isNotEmpty() },
            artist = artist?.trim()?.takeIf { it.isNotEmpty() },
            album = album?.trim()?.takeIf { it.isNotEmpty() },
            durationMs = if (duration > 0) duration else track.durationMs,
            formatLabel = formatLabel(mime),
            containerLabel = track.containerLabel.takeIf { it.isNotEmpty() },
            mimeType = mime,
            isDolbyAtmos = isDolbyAtmos(mime, channels, codecs),
            channelCount = channels,
            sampleRateHz = sampleRate,
            bitDepth = bitDepth,
            bitrateBps = bitrate,
            isLossless = lossless,
            hasArtwork = hasArtwork,
            filePath = track.filePath,
            sizeBytes = track.sizeBytes,
            uri = track.uri.toString()
        )
    }

    private fun formatLabel(mime: String?): String? = when (mime) {
        "audio/mpeg" -> "MP3"
        "audio/mp4a-latm" -> "AAC"
        "audio/flac", "audio/x-flac" -> "FLAC"
        "audio/vorbis" -> "Vorbis"
        "audio/opus" -> "Opus"
        "audio/ac3" -> "AC-3"
        "audio/eac3" -> "E-AC-3"
        "audio/alac" -> "ALAC"
        "audio/raw", "audio/pcm", "audio/x-wav", "audio/wav" -> "PCM"
        "audio/amr-wb", "audio/3gpp" -> "AMR"
        "audio/x-ms-wma" -> "WMA"
        "audio/true-hd" -> "TrueHD"
        "audio/ac4" -> "AC-4"
        "audio/vnd.dts", "audio/dts" -> "DTS"
        else -> mime?.substringAfter('/')?.uppercase()
    }

    private fun isDolbyAtmos(mime: String?, channels: Int, codecs: String?): Boolean {
        val codec = codecs?.lowercase().orEmpty()
        if (codec.contains("joc")) return true
        return when (mime) {
            "audio/eac3" -> channels >= 6
            "audio/true-hd", "audio/ac4" -> true
            else -> false
        }
    }
}

private fun MediaFormat.intOr(key: String, default: Int = 0): Int =
    if (containsKey(key)) runCatching { getInteger(key) }.getOrDefault(default) else default

private fun MediaFormat.stringOr(key: String): String? =
    if (containsKey(key)) runCatching { getString(key) }.getOrNull() else null
