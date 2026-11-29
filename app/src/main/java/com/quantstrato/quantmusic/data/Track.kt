package com.quantstrato.quantmusic.data

import android.net.Uri

/**
 * 曲目。所有元数据以音频文件本身为准，MediaStore 中的记录只作为索引与快速展示。
 */
data class Track(
    val id: String,
    val uri: Uri,
    val title: String,
    val artist: String? = null,
    val album: String? = null,
    val albumId: Long = 0L,
    val durationMs: Long = 0L,
    val mimeType: String? = null,
    val displayName: String? = null,
    val filePath: String? = null,
    val sizeBytes: Long = 0L,
    val isVideoContainer: Boolean = false,
    val imported: Boolean = false
) {
    /** 从文件名推断的容器格式，例如 MP4 / M4A / MP3 / FLAC。 */
    val containerLabel: String
        get() {
            val ext = displayName?.substringAfterLast('.', "")?.uppercase().orEmpty()
            if (ext.length in 2..5) return ext
            return when {
                mimeType == null -> ""
                mimeType.contains("mpeg") -> "MP3"
                mimeType.contains("mp4") -> "MP4"
                mimeType.contains("flac") -> "FLAC"
                mimeType.contains("ogg") -> "OGG"
                else -> ""
            }
        }
}
