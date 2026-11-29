package com.quantstrato.quantmusic.ui

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.quantstrato.quantmusic.analysis.TrackAnalyzer
import com.quantstrato.quantmusic.data.AudioFileMetadata
import com.quantstrato.quantmusic.data.FolderMode
import com.quantstrato.quantmusic.data.FolderRule
import com.quantstrato.quantmusic.data.ImportStore
import com.quantstrato.quantmusic.data.LyricsRepository
import com.quantstrato.quantmusic.data.LyricsTranslator
import com.quantstrato.quantmusic.data.MediaStoreRepository
import com.quantstrato.quantmusic.data.MetadataReader
import com.quantstrato.quantmusic.data.ScanSettings
import com.quantstrato.quantmusic.data.SettingsStore
import com.quantstrato.quantmusic.data.Track
import com.quantstrato.quantmusic.data.allows
import com.quantstrato.quantmusic.model.Lyrics
import com.quantstrato.quantmusic.model.RepeatMode
import com.quantstrato.quantmusic.playback.PlaybackService
import com.quantstrato.quantmusic.ui.theme.ThemeSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class PlayerUiState(
    val track: Track? = null,
    val metadata: AudioFileMetadata? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val lyrics: Lyrics = Lyrics.Empty,
    val lyricsLoading: Boolean = false,
    val shuffle: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val queueIndex: Int = -1,
    val queueSize: Int = 0,
    /** DJ 自动混音是否可用（当前曲目能否被算法切分节拍）。 */
    val djAvailable: Boolean = false,
    val djAnalyzing: Boolean = false,
    val error: String? = null
) {
    val displayTitle: String get() = metadata?.title ?: track?.title ?: "未在播放"
    val displayArtist: String
        get() = metadata?.artist ?: track?.artist ?: track?.album ?: "未知艺人"
}

sealed interface LibraryUiState {
    data object Loading : LibraryUiState
    data object Empty : LibraryUiState
    data class Ready(val tracks: List<Track>) : LibraryUiState
}

/**
 * 通过 MediaController 连接 MediaSessionService，UI 与播放内核解耦。
 */
class PlayerViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val settings = SettingsStore(appContext)
    private val repository = MediaStoreRepository(appContext)
    private val metadataReader = MetadataReader(appContext)
    private val lyricsRepository = LyricsRepository(appContext)
    private val importStore = ImportStore(appContext)

    val scanSettings: StateFlow<ScanSettings> = settings.scan
    val djEnabled: StateFlow<Boolean> = settings.djEnabled
    val translationEnabled: StateFlow<Boolean> = settings.translationEnabled
    val themeSettings: StateFlow<ThemeSettings> = settings.theme

    private val _player = MutableStateFlow(PlayerUiState())
    val player: StateFlow<PlayerUiState> = _player.asStateFlow()

    private val _library = MutableStateFlow<LibraryUiState>(LibraryUiState.Loading)
    val library: StateFlow<LibraryUiState> = _library.asStateFlow()

    private val _openPlayer = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val openPlayerEvents: SharedFlow<Unit> = _openPlayer.asSharedFlow()

    private val tracksById = mutableMapOf<String, Track>()

    private var controller: MediaController? = null
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var pendingAction: (() -> Unit)? = null

    private var tickerJob: Job? = null
    private var metadataJob: Job? = null
    private var lyricsJob: Job? = null
    private var djJob: Job? = null
    private var currentTrackId: String? = null
    private var rawLyrics: Lyrics = Lyrics.Empty

    init {
        connectService()
        observeSettings()
    }

    // ------------------------------------------------------------- 设置

    private fun observeSettings() {
        viewModelScope.launch {
            settings.translationEnabled.collect { enabled ->
                _player.update { it.copy(lyrics = decorate(rawLyrics, enabled)) }
            }
        }
        viewModelScope.launch {
            settings.scan.collect { loadLibrary(force = true) }
        }
    }

    fun toggleFormat(format: String) = settings.toggleFormat(format)

    fun setFolderMode(mode: FolderMode) = settings.setFolderMode(mode)

    fun removeFolder(treeUri: String) = settings.removeFolder(treeUri)

    fun setDjEnabled(enabled: Boolean) = settings.setDjEnabled(enabled)

    fun setTranslationEnabled(enabled: Boolean) = settings.setTranslationEnabled(enabled)

    fun setSeedColor(argb: Long) = settings.setSeedColor(argb)

    fun setBackgroundColor(argb: Long?) = settings.setBackgroundColor(argb)

    fun setDynamicColor(enabled: Boolean) = settings.setDynamicColor(enabled)

    /** SAF 选择文件夹后登记规则，并把 tree URI 的授权持久化。 */
    fun addFolderTree(uri: Uri) {
        runCatching {
            appContext.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
        val documentId = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull()
        val label = documentId?.substringAfter(':', "")?.takeIf { it.isNotBlank() }
            ?: uri.lastPathSegment
            ?: "文件夹"
        val prefix = documentId?.let { id ->
            val parts = id.split(":", limit = 2)
            if (parts.size == 2 && parts[1].isNotBlank()) {
                val root = if (parts[0].equals("primary", true)) {
                    "/storage/emulated/0"
                } else {
                    "/storage/${parts[0]}"
                }
                "$root/${parts[1]}".trimEnd('/')
            } else {
                null
            }
        }
        settings.addFolder(FolderRule(treeUri = uri.toString(), label = label, pathPrefix = prefix))
    }

    // ------------------------------------------------------------- 连接服务

    private fun connectService() {
        val token = SessionToken(appContext, ComponentName(appContext, PlaybackService::class.java))
        val future = MediaController.Builder(appContext, token).buildAsync()
        controllerFuture = future
        future.addListener({
            val mediaController = runCatching { future.get() }.getOrNull()
            if (mediaController == null) {
                _player.update { it.copy(error = "播放服务连接失败") }
                return@addListener
            }
            controller = mediaController
            mediaController.addListener(controllerListener)
            syncFromController()
            pendingAction?.let { it() }
            pendingAction = null
        }, ContextCompat.getMainExecutor(appContext))
    }

    private val controllerListener = object : Player.Listener {

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            syncFromController()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _player.update { it.copy(isPlaying = isPlaying) }
            if (isPlaying) {
                startTicker()
            } else {
                stopTicker()
                updatePosition()
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            _player.update { it.copy(isBuffering = playbackState == Player.STATE_BUFFERING) }
            if (playbackState == Player.STATE_READY) updatePosition()
        }

        override fun onPlayerError(error: PlaybackException) {
            _player.update { state ->
                state.copy(error = error.message?.takeIf { it.isNotBlank() } ?: error.errorCodeName)
            }
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            _player.update { it.copy(shuffle = shuffleModeEnabled) }
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            _player.update { it.copy(repeatMode = repeatMode.toUiRepeatMode()) }
        }
    }

    private fun syncFromController() {
        val mediaController = controller ?: return
        val mediaItem = mediaController.currentMediaItem
        val trackId = mediaItem?.mediaId
        val track = trackOf(mediaItem)

        val position = runCatching { mediaController.currentPosition }.getOrDefault(0L)
        val duration = runCatching { mediaController.duration }.getOrDefault(0L)
        val playbackState = runCatching { mediaController.playbackState }.getOrDefault(Player.STATE_IDLE)

        _player.update { state ->
            state.copy(
                track = track ?: state.track,
                isPlaying = mediaController.isPlaying,
                isBuffering = playbackState == Player.STATE_BUFFERING,
                positionMs = position.coerceAtLeast(0L),
                durationMs = if (duration > 0) duration else state.durationMs,
                shuffle = mediaController.shuffleModeEnabled,
                repeatMode = mediaController.repeatMode.toUiRepeatMode(),
                queueIndex = mediaController.currentMediaItemIndex,
                queueSize = mediaController.mediaItemCount
            )
        }

        if (!trackId.isNullOrBlank() && trackId != currentTrackId) {
            onTrackChanged(trackId, track)
        }
    }

    /**
     * 从 MediaItem 反推 Track。曲库索引里没有时（例如外部打开、或列表还没加载完）
     * 也要能用 MediaMetadata 拼一个出来 —— 否则切歌时封面 / 标题会一直停在上一首。
     */
    private fun trackOf(mediaItem: MediaItem?): Track? {
        if (mediaItem == null) return null
        tracksById[mediaItem.mediaId]?.let { return it }
        val uri = mediaItem.localConfiguration?.uri ?: return null
        val metadata = mediaItem.mediaMetadata
        return Track(
            id = mediaItem.mediaId,
            uri = uri,
            title = metadata.title?.toString()?.takeIf { it.isNotBlank() }
                ?: uri.lastPathSegment.orEmpty(),
            artist = metadata.artist?.toString(),
            album = metadata.albumTitle?.toString()
        )
    }

    private fun onTrackChanged(trackId: String, resolved: Track?) {
        currentTrackId = trackId
        val track = resolved ?: tracksById[trackId] ?: return
        tracksById[trackId] = track
        rawLyrics = Lyrics.Empty

        _player.update { state ->
            state.copy(
                track = track,
                metadata = metadataReader.cached(trackId),
                lyrics = Lyrics.Empty,
                lyricsLoading = true
            )
        }

        refreshDjAvailability(track)

        metadataJob?.cancel()
        metadataJob = viewModelScope.launch {
            val metadata = metadataReader.read(track)
            _player.update { state ->
                if (state.track?.id != trackId) {
                    state
                } else {
                    state.copy(
                        metadata = metadata,
                        durationMs = if (state.durationMs > 0) state.durationMs else metadata.durationMs
                    )
                }
            }
        }

        lyricsJob?.cancel()
        lyricsJob = viewModelScope.launch {
            val lyrics = lyricsRepository.load(track)
            val decorated = decorate(lyrics, settings.translationEnabled.value)
            _player.update { state ->
                if (state.track?.id != trackId) state else state.copy(lyrics = decorated, lyricsLoading = false)
            }
            if (_player.value.track?.id == trackId) rawLyrics = lyrics
        }
    }

    /** 分析当前曲目能否被 DJ 算法切分；不支持时按钮置灰。 */
    private fun refreshDjAvailability(track: Track) {
        djJob?.cancel()
        TrackAnalyzer.cached(track.id)?.let { cached ->
            _player.update { it.copy(djAvailable = cached.supported, djAnalyzing = false) }
            return
        }
        _player.update { it.copy(djAvailable = false, djAnalyzing = true) }
        djJob = viewModelScope.launch {
            val result = TrackAnalyzer.analyze(appContext, track.id, track.uri, track.durationMs)
            _player.update { state ->
                if (state.track?.id != track.id) {
                    state
                } else {
                    state.copy(djAvailable = result.supported, djAnalyzing = false)
                }
            }
        }
    }

    private fun decorate(raw: Lyrics, enabled: Boolean): Lyrics = when {
        raw.isEmpty -> raw
        enabled -> raw.copy(lines = LyricsTranslator.apply(raw.lines))
        else -> raw.copy(lines = LyricsTranslator.strip(raw.lines))
    }

    // ------------------------------------------------------------- 播放控制

    fun playQueue(tracks: List<Track>, startIndex: Int) {
        if (tracks.isEmpty()) return
        tracks.forEach { tracksById[it.id] = it }
        playQueueInternal(tracks, startIndex)
    }

    private fun playQueueInternal(tracks: List<Track>, startIndex: Int) {
        val mediaController = controller
        if (mediaController == null) {
            pendingAction = { playQueueInternal(tracks, startIndex) }
            return
        }

        val items = tracks.map { it.toMediaItem() }
        val index = startIndex.coerceIn(0, items.lastIndex)
        mediaController.setMediaItems(items, index, 0L)
        mediaController.prepare()
        mediaController.play()

        _player.update { it.copy(queueSize = items.size, queueIndex = index) }
    }

    fun togglePlayPause() {
        val mediaController = controller ?: return
        if (mediaController.isPlaying) {
            mediaController.pause()
        } else {
            if (mediaController.playbackState == Player.STATE_IDLE) {
                mediaController.prepare()
            }
            mediaController.play()
        }
    }

    fun next() {
        val mediaController = controller ?: return
        if (mediaController.hasNextMediaItem()) {
            mediaController.seekToNextMediaItem()
        } else if (mediaController.repeatMode != Player.REPEAT_MODE_OFF) {
            mediaController.seekToDefaultPosition(0)
        }
        mediaController.play()
    }

    fun previous() {
        val mediaController = controller ?: return
        if (mediaController.currentPosition > 3_000L) {
            mediaController.seekTo(0L)
            return
        }
        if (mediaController.hasPreviousMediaItem()) {
            mediaController.seekToPreviousMediaItem()
        } else {
            mediaController.seekTo(0L)
        }
    }

    fun seekTo(positionMs: Long) {
        val value = positionMs.coerceAtLeast(0L)
        controller?.seekTo(value)
        _player.update { it.copy(positionMs = value) }
    }

    fun seekToFraction(fraction: Float) {
        val duration = _player.value.durationMs
        if (duration > 0) seekTo((duration * fraction.coerceIn(0f, 1f)).toLong())
    }

    fun toggleShuffle() {
        val mediaController = controller ?: return
        mediaController.shuffleModeEnabled = !mediaController.shuffleModeEnabled
    }

    fun cycleRepeatMode() {
        val mediaController = controller ?: return
        mediaController.repeatMode = when (mediaController.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    fun clearError() {
        _player.update { it.copy(error = null) }
    }

    // ------------------------------------------------------------- 曲库

    fun refreshLibrary() = loadLibrary(force = true)

    private fun loadLibrary(force: Boolean = false) {
        viewModelScope.launch {
            if (!force && _library.value is LibraryUiState.Ready) return@launch
            if (_library.value !is LibraryUiState.Ready) _library.value = LibraryUiState.Loading

            val currentSettings = settings.scan.value
            val tracks = withContext(Dispatchers.IO) {
                runCatching { repository.loadLibrary(currentSettings) }.getOrDefault(emptyList())
            }
            tracks.forEach { tracksById[it.id] = it }
            _library.value = if (tracks.isEmpty()) LibraryUiState.Empty else LibraryUiState.Ready(tracks)
        }
    }

    fun importUri(uri: Uri) {
        importStore.add(uri)
        viewModelScope.launch {
            val track = repository.trackFromUri(uri) ?: return@launch
            val merged = tracksById.values.toMutableList()
            tracksById[track.id] = track
            if (merged.none { it.id == track.id }) merged.add(track)
            playQueue(merged.filter { settings.scan.value.allows(it) }, merged.indexOfFirst { it.id == track.id }.coerceAtLeast(0))
            loadLibrary(force = true)
            _openPlayer.tryEmit(Unit)
        }
    }

    fun openExternal(uri: Uri) {
        viewModelScope.launch {
            val track = repository.trackFromUri(uri) ?: return@launch
            tracksById[track.id] = track
            playQueue(listOf(track), 0)
            _openPlayer.tryEmit(Unit)
        }
    }

    // ------------------------------------------------------------- 进度

    private fun startTicker() {
        if (tickerJob?.isActive == true) return
        tickerJob = viewModelScope.launch {
            while (isActive) {
                updatePosition()
                delay(120L)
            }
        }
    }

    private fun stopTicker() {
        tickerJob?.cancel()
        tickerJob = null
    }

    private fun updatePosition() {
        val mediaController = controller ?: return
        val position = runCatching { mediaController.currentPosition }.getOrDefault(0L)
        val duration = runCatching { mediaController.duration }.getOrDefault(0L)
        _player.update { state ->
            state.copy(
                positionMs = position.coerceAtLeast(0L),
                durationMs = if (duration > 0) duration else state.durationMs
            )
        }
    }

    override fun onCleared() {
        stopTicker()
        metadataJob?.cancel()
        lyricsJob?.cancel()
        djJob?.cancel()
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        controller = null
        super.onCleared()
    }
}

private fun Int.toUiRepeatMode(): RepeatMode = when (this) {
    Player.REPEAT_MODE_ONE -> RepeatMode.ONE
    Player.REPEAT_MODE_ALL -> RepeatMode.ALL
    else -> RepeatMode.OFF
}

private fun Track.toMediaItem(): MediaItem = MediaItem.Builder()
    .setMediaId(id)
    .setUri(uri)
    .setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist ?: album ?: "未知艺术家")
            .setAlbumTitle(album)
            .build()
    )
    .build()
