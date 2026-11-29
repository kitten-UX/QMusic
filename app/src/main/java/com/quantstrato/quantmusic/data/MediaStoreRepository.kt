package com.quantstrato.quantmusic.data

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.database.Cursor
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.MediaStore
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 曲库读取：MediaStore 音频 + 被系统归类为视频的 MP4 容器 + 用户手动导入的文件，
 * 并按设置里的「格式排除 / 文件夹范围」过滤。
 */
class MediaStoreRepository(private val context: Context) {

    private val importStore = ImportStore(context)
    private val resolver: ContentResolver get() = context.contentResolver

    suspend fun loadLibrary(settings: ScanSettings): List<Track> = withContext(Dispatchers.IO) {
        val result = LinkedHashMap<String, Track>()
        runCatching { queryAudio() }.getOrDefault(emptyList()).forEach { result[it.id] = it }
        runCatching { queryMp4Containers() }.getOrDefault(emptyList()).forEach { result.putIfAbsent(it.id, it) }
        runCatching { queryImported() }.getOrDefault(emptyList()).forEach { result[it.id] = it }
        result.values
            .filter { settings.allows(it) }
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
    }

    /** 通过 SAF / ACTION_VIEW 传入的 Uri 构建曲目。 */
    suspend fun trackFromUri(uri: Uri): Track? = withContext(Dispatchers.IO) {
        runCatching { buildTrack(uri) }.getOrNull()
    }

    // ---------------------------------------------------------------- queries

    private fun queryAudio(): List<Track> {
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.DATA
        )
        val selection = "${MediaStore.Audio.Media.DURATION} > 5000"
        val out = mutableListOf<Track>()
        resolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            projection,
            selection,
            null,
            null
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                val id = cursor.long(MediaStore.Audio.Media._ID)
                if (id <= 0L) continue
                val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
                out += Track(
                    id = "audio:$id",
                    uri = uri,
                    title = cursor.str(MediaStore.Audio.Media.TITLE)?.trim()
                        ?.takeIf { it.isNotEmpty() && it != MediaStore.UNKNOWN_STRING }
                        ?: cursor.str(MediaStore.Audio.Media.DISPLAY_NAME)
                        ?: "未知曲目",
                    artist = cursor.str(MediaStore.Audio.Media.ARTIST).cleanUnknown(),
                    album = cursor.str(MediaStore.Audio.Media.ALBUM).cleanUnknown(),
                    albumId = cursor.long(MediaStore.Audio.Media.ALBUM_ID),
                    durationMs = cursor.long(MediaStore.Audio.Media.DURATION),
                    mimeType = cursor.str(MediaStore.Audio.Media.MIME_TYPE),
                    displayName = cursor.str(MediaStore.Audio.Media.DISPLAY_NAME),
                    filePath = cursor.str(MediaStore.Audio.Media.DATA),
                    sizeBytes = cursor.long(MediaStore.Audio.Media.SIZE)
                )
            }
        }
        return out
    }

    /**
     * 很多杜比全景声样片是 .mp4 容器（带视频轨或纯音频），会被系统索引到视频库，
     * 因此这里补一次 MP4 容器的查询。
     */
    private fun queryMp4Containers(): List<Track> {
        val projection = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.TITLE,
            MediaStore.Video.Media.ARTIST,
            MediaStore.Video.Media.ALBUM,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.MIME_TYPE,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.DATA
        )
        val selection = "${MediaStore.Video.Media.MIME_TYPE} IN ('video/mp4','audio/mp4','application/mp4')" +
            " OR ${MediaStore.Video.Media.DISPLAY_NAME} LIKE '%.mp4'"
        val out = mutableListOf<Track>()
        resolver.query(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            projection,
            selection,
            null,
            null
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                val id = cursor.long(MediaStore.Video.Media._ID)
                if (id <= 0L) continue
                val uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
                out += Track(
                    id = "video:$id",
                    uri = uri,
                    title = cursor.str(MediaStore.Video.Media.TITLE)?.trim()
                        ?.takeIf { it.isNotEmpty() && it != MediaStore.UNKNOWN_STRING }
                        ?: cursor.str(MediaStore.Video.Media.DISPLAY_NAME)
                        ?: "未知曲目",
                    artist = cursor.str(MediaStore.Video.Media.ARTIST).cleanUnknown(),
                    album = cursor.str(MediaStore.Video.Media.ALBUM).cleanUnknown(),
                    durationMs = cursor.long(MediaStore.Video.Media.DURATION),
                    mimeType = cursor.str(MediaStore.Video.Media.MIME_TYPE),
                    displayName = cursor.str(MediaStore.Video.Media.DISPLAY_NAME),
                    filePath = cursor.str(MediaStore.Video.Media.DATA),
                    sizeBytes = cursor.long(MediaStore.Video.Media.SIZE),
                    isVideoContainer = true
                )
            }
        }
        return out
    }

    private fun queryImported(): List<Track> = importStore.uris().mapNotNull { uri ->
        runCatching { buildTrack(uri) }.getOrNull()
    }

    private fun buildTrack(uri: Uri): Track {
        var displayName: String? = null
        var size = 0L
        runCatching {
            resolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    displayName = cursor.str(OpenableColumns.DISPLAY_NAME)
                    size = cursor.long(OpenableColumns.SIZE)
                }
            }
        }
        val mime = runCatching { resolver.getType(uri) }.getOrNull()

        var title: String? = null
        var artist: String? = null
        var album: String? = null
        var duration = 0L
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
            artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)
            album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
            duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
        } catch (_: Exception) {
            // 无法解析时用文件名兜底
        } finally {
            runCatching { retriever.release() }
        }

        val fallbackName = displayName?.substringBeforeLast('.')?.takeIf { it.isNotBlank() }
        return Track(
            id = "uri:$uri",
            uri = uri,
            title = title?.trim()?.takeIf { it.isNotEmpty() } ?: fallbackName ?: "未知曲目",
            artist = artist.cleanUnknown(),
            album = album.cleanUnknown(),
            durationMs = duration,
            mimeType = mime,
            displayName = displayName ?: uri.lastPathSegment,
            sizeBytes = size,
            imported = true
        )
    }
}

// ------------------------------------------------------------------ helpers

private fun Cursor.str(column: String): String? {
    val index = getColumnIndex(column)
    if (index < 0 || isNull(index)) return null
    return getString(index)
}

private fun Cursor.long(column: String, default: Long = 0L): Long {
    val index = getColumnIndex(column)
    if (index < 0 || isNull(index)) return default
    return getLong(index)
}

private fun String?.cleanUnknown(): String? = this
    ?.trim()
    ?.takeIf { it.isNotEmpty() && it != MediaStore.UNKNOWN_STRING && it != "unknown" }
