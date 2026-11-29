package com.quantstrato.quantmusic.playback

import android.app.PendingIntent
import android.content.Intent
import android.os.Handler
import android.os.Looper
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.quantstrato.quantmusic.MainActivity
import com.quantstrato.quantmusic.analysis.TrackAnalyzer
import com.quantstrato.quantmusic.data.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 后台播放服务（MediaSessionService）。
 *
 * DJ 过渡不再是「一首歌自己淡出、下一首从头硬进」，而是**双解码器交叉混音**：
 *
 * ```
 *        ┌────────── A（会话主播放器）──────────┐
 * 曲目1  │ ... 主歌 ... 尾奏 ▓▓▓▓▓ 淡出          │ 结束（列表自动前进）
 *        └──────────────────────────────────┘
 *        ┌────────── B（混音副播放器）──────────┐
 * 曲目2  │            入点 ▓▓▓▓▓ 淡入 ... 继续   │
 *        └──────────────────────────────────┘
 * ```
 *
 * 流程：
 * 1. `TrackAnalyzer` 提前把**下一首**解成能量包络，算出 BPM、进入点、8 拍长度的交叉时长；
 * 2. 距离曲尾 `fade + 2s` 时把 B 预加载到等待状态（clipping 起点 = 算法算出的入点）；
 * 3. 到点后 B 开始播放，A 走 cos、B 走 sin 的等功率曲线，两首歌真正重叠；
 * 4. A 自然播完后自动前进到下一首（此时 B 已经在放它了），把 A 静音 seek 到 B 的进度、
 *    再用 300ms 把 A 淡入、B 淡出——两路是同一段音频，交接听不出来；
 * 5. 任何异常（分析不支持 / 解码失败 / 用户暂停或切歌）都回滚成单播放器正常播放。
 */
class PlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null
    private lateinit var player: ExoPlayer
    private var auxPlayer: ExoPlayer? = null
    private lateinit var settings: SettingsStore

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private val handler = Handler(Looper.getMainLooper())

    private enum class MixState { Idle, Prepared, Fading, Handoff }

    private var mixState = MixState.Idle
    private var fadeJob: Job? = null
    private var plan: MixPlan? = null
    private var plannedFor: String? = null

    private data class MixPlan(val nextItemId: String, val entryMs: Long, val fadeMs: Long)

    private val ticker = object : Runnable {
        override fun run() {
            runCatching { tick() }
            handler.postDelayed(this, TICK_MS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        settings = SettingsStore(this)
        player = buildPlayer()

        val sessionActivity = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                action = Intent.ACTION_MAIN
                addCategory(Intent.CATEGORY_LAUNCHER)
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(sessionActivity)
            .build()

        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                val mixing = mixState == MixState.Fading || mixState == MixState.Handoff
                if (mixing) {
                    handoff()
                } else {
                    abortMix()
                    refreshPlan()
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (!isPlaying) abortMix()
            }
        })

        refreshPlan()
        handler.postDelayed(ticker, TICK_MS)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val sessionPlayer = mediaSession?.player
        if (sessionPlayer == null || !sessionPlayer.playWhenReady || sessionPlayer.mediaItemCount == 0) {
            stopSelf()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        handler.removeCallbacks(ticker)
        fadeJob?.cancel()
        scope.cancel()
        runCatching { auxPlayer?.release() }
        auxPlayer = null
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        super.onDestroy()
    }

    // ------------------------------------------------------------- 混音调度

    private fun tick() {
        if (!settings.djEnabledNow()) {
            abortMix()
            return
        }
        val p = player
        if (!p.isPlaying || p.playbackState != Player.STATE_READY) {
            if (mixState == MixState.Fading || mixState == MixState.Handoff) return
            abortMix()
            return
        }
        if (p.repeatMode == Player.REPEAT_MODE_ONE) {
            abortMix()
            return
        }

        val duration = runCatching { p.duration }.getOrDefault(0L)
        if (duration <= 0L) return
        val remaining = duration - p.currentPosition
        val current = plan ?: return

        when (mixState) {
            MixState.Idle -> {
                if (remaining in 1..(current.fadeMs + PRELOAD_LEAD_MS)) {
                    preload(current)
                }
            }

            MixState.Prepared -> {
                if (remaining <= current.fadeMs + 120L) {
                    startFade(current)
                } else if (remaining > current.fadeMs + PRELOAD_LEAD_MS + 8_000L) {
                    // 用户往回拖了，计划作废
                    abortMix()
                }
            }

            else -> Unit
        }
    }

    /** 提前分析「下一首」：算出 BPM、入点、交叉时长。 */
    private fun refreshPlan() {
        val p = player
        if (p.mediaItemCount == 0) {
            plan = null
            return
        }
        val nextIndex = runCatching { p.nextMediaItemIndex }.getOrDefault(C.INDEX_UNSET)
        if (nextIndex == C.INDEX_UNSET) {
            plan = null
            return
        }
        val item = runCatching { p.getMediaItemAt(nextIndex) }.getOrNull() ?: return
        val id = item.mediaId
        if (plannedFor == id) return

        plannedFor = id
        plan = null

        val cached = TrackAnalyzer.cached(id)
        if (cached != null) {
            if (cached.supported) plan = MixPlan(id, cached.entryMs, cached.fadeMs)
            return
        }

        val uri = item.localConfiguration?.uri ?: return
        scope.launch {
            val result = TrackAnalyzer.analyze(this@PlaybackService, id, uri, 0L)
            if (plannedFor == id && result.supported) {
                plan = MixPlan(id, result.entryMs, result.fadeMs)
            }
        }
    }

    private fun preload(current: MixPlan) {
        val p = player
        val nextIndex = runCatching { p.nextMediaItemIndex }.getOrDefault(C.INDEX_UNSET)
        if (nextIndex == C.INDEX_UNSET) return
        val item = runCatching { p.getMediaItemAt(nextIndex) }.getOrNull() ?: return

        val prepared = runCatching {
            val b = ensureAux()
            b.stop()
            b.clearMediaItems()
            b.setMediaItem(
                item.buildUpon()
                    .setClippingConfiguration(
                        MediaItem.ClippingConfiguration.Builder()
                            .setStartPositionMs(current.entryMs)
                            .build()
                    )
                    .build()
            )
            b.volume = 0f
            b.prepare()
        }
        if (prepared.isFailure) {
            abortMix()
            return
        }
        mixState = MixState.Prepared
    }

    private fun startFade(current: MixPlan) {
        val b = auxPlayer ?: return
        if (b.playbackState != Player.STATE_READY) return

        mixState = MixState.Fading
        player.volume = 1f
        b.volume = 0f
        runCatching { b.play() }

        val fade = current.fadeMs.coerceIn(1_500L, 12_000L)
        fadeJob?.cancel()
        fadeJob = scope.launch {
            val steps = (fade / 40L).toInt().coerceIn(12, 300)
            val stepMs = fade / steps
            for (i in 1..steps) {
                val t = i.toFloat() / steps
                player.volume = cos(t * PI.toFloat() / 2f).coerceIn(0f, 1f)
                b.volume = sin(t * PI.toFloat() / 2f).coerceIn(0f, 1f)
                delay(stepMs)
            }
            player.volume = 0f
            b.volume = 1f
        }
    }

    /**
     * A 播完、列表自动前进到下一首时调用：此刻 B 已经在这首歌的中段了，
     * 把 A 静音 seek 到同一进度，再用 300ms 把声音从 B 交还给 A。
     */
    private fun handoff() {
        val b = auxPlayer ?: run {
            abortMix()
            return
        }
        mixState = MixState.Handoff
        fadeJob?.cancel()
        player.volume = 0f

        val position = runCatching { b.currentPosition }.getOrDefault(0L)
        val maxPosition = runCatching { player.duration - 1_000L }.getOrDefault(-1L)
        val target = if (maxPosition > 0L) position.coerceAtMost(maxPosition) else position
        runCatching { player.seekTo(target) }

        scope.launch {
            delay(HANDOFF_SETTLE_MS)
            val steps = 12
            for (i in 1..steps) {
                val t = i.toFloat() / steps
                player.volume = sin(t * PI.toFloat() / 2f).coerceIn(0f, 1f)
                b.volume = cos(t * PI.toFloat() / 2f).coerceIn(0f, 1f)
                delay(24)
            }
            player.volume = 1f
            b.volume = 0f
            runCatching {
                b.stop()
                b.clearMediaItems()
            }
            mixState = MixState.Idle
            refreshPlan()
        }
    }

    private fun abortMix() {
        fadeJob?.cancel()
        fadeJob = null
        if (player.volume != 1f) player.volume = 1f
        if (mixState != MixState.Idle) {
            auxPlayer?.let { b ->
                b.volume = 0f
                runCatching {
                    b.stop()
                    b.clearMediaItems()
                }
            }
            mixState = MixState.Idle
        }
    }

    // ------------------------------------------------------------- 播放器

    private fun ensureAux(): ExoPlayer {
        auxPlayer?.let { return it }
        val created = ExoPlayer.Builder(this, buildRenderers())
            .setTrackSelector(buildTrackSelector())
            // 副播放器不参与音频焦点竞争，否则两路播放会互相打断
            .setAudioAttributes(buildAudioAttributes(), /* handleAudioFocus = */ false)
            .build()
        auxPlayer = created
        return created
    }

    private fun buildPlayer(): ExoPlayer = ExoPlayer.Builder(this, buildRenderers())
        .setTrackSelector(buildTrackSelector())
        .setAudioAttributes(buildAudioAttributes(), /* handleAudioFocus = */ true)
        .setHandleAudioBecomingNoisy(true)
        .setWakeMode(C.WAKE_MODE_LOCAL)
        .build()

    private fun buildRenderers(): DefaultRenderersFactory = DefaultRenderersFactory(this)
        .setEnableDecoderFallback(true)
        .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)
        // 允许浮点 PCM 输出，避免高解析度音源被强制转成 16bit
        .setEnableAudioFloatOutput(true)

    private fun buildAudioAttributes(): AudioAttributes = AudioAttributes.Builder()
        .setUsage(C.USAGE_MEDIA)
        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
        .setSpatializationBehavior(C.SPATIALIZATION_BEHAVIOR_AUTO)
        .build()

    private fun buildTrackSelector(): DefaultTrackSelector = DefaultTrackSelector(this).apply {
        setParameters(
            buildUponParameters()
                .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true)
                .setMaxAudioChannelCount(8)
                .setMaxAudioBitrate(Int.MAX_VALUE)
                // 不要把多声道下混成设备默认声道数，保留全景声底床
                .setConstrainAudioChannelCountToDeviceCapabilities(false)
        )
    }

    private companion object {
        const val TICK_MS = 250L
        const val PRELOAD_LEAD_MS = 2_500L
        const val HANDOFF_SETTLE_MS = 280L
    }
}
