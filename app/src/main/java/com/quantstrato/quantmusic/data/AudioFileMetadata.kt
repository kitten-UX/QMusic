package com.quantstrato.quantmusic.data

/**
 * 直接从音频文件解析出的元信息（MediaMetadataRetriever + MediaExtractor + 容器头解析）。
 */
data class AudioFileMetadata(
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val durationMs: Long = 0L,
    val formatLabel: String? = null,
    val containerLabel: String? = null,
    val mimeType: String? = null,
    val isDolbyAtmos: Boolean = false,
    val channelCount: Int = 0,
    val sampleRateHz: Int = 0,
    val bitDepth: Int = 0,
    val bitrateBps: Int = 0,
    val isLossless: Boolean = false,
    val hasArtwork: Boolean = false,
    val filePath: String? = null,
    val sizeBytes: Long = 0L,
    val uri: String? = null
) {
    /** 例：FLAC · 6ch · 48 kHz · 3200 kbps */
    val detailLabel: String
        get() {
            val parts = mutableListOf<String>()
            formatLabel?.let(parts::add)
            if (channelCount > 2) parts.add("${channelCount}ch")
            if (sampleRateHz > 0) parts.add(formatSampleRate(sampleRateHz))
            if (bitDepth > 0) parts.add("${bitDepth}bit")
            if (bitrateBps > 0) parts.add("${bitrateBps / 1000} kbps")
            return parts.joinToString(" · ")
        }

    /** Hi-Res 无损判定：无损编码且位深 > 16bit 或采样率 > 48kHz。 */
    val isHiRes: Boolean
        get() = isLossless && (bitDepth > 16 || sampleRateHz > 48_000)

    /** 供详细页展示的短规格，例：24bit / 96 kHz。 */
    val specLabel: String
        get() = buildList {
            if (bitDepth > 0) add("${bitDepth}bit")
            if (sampleRateHz > 0) add(formatSampleRate(sampleRateHz))
        }.joinToString(" / ")

    companion object {
        fun formatSampleRate(hz: Int): String {
            if (hz <= 0) return "—"
            val khz = hz / 1000.0
            return if (khz % 1.0 == 0.0) "${khz.toInt()} kHz" else String.format("%.1f kHz", khz)
        }

        val LOSSLESS_MIME = setOf(
            "audio/flac", "audio/x-flac", "audio/alac", "audio/raw", "audio/pcm",
            "audio/x-wav", "audio/wav", "audio/vnd.wave"
        )
    }
}
