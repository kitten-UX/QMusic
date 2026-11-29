package com.quantstrato.quantmusic.analysis

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * 曲目结构分析：为 DJ 无缝混音提供「从哪一拍进来」。
 *
 * 做法（全部本地离线，不联网）：
 * 1. 用 MediaExtractor + MediaCodec 把曲目开头最多 45 秒解成 PCM，降成单声道，
 *    按 20ms 一帧算 RMS，得到能量包络；
 * 2. 包络转 dB 后做正向差分得到「起音强度」（onset strength）；
 * 3. 对起音强度做自相关，取 60–200 BPM 范围内的峰值得到 BPM 与置信度；
 * 4. 从头部的起音里挑第一个明显抬升的位置作为**入点**（下一首从这里进），
 *    并把淡入淡出长度对齐到整拍（8 拍），使两首歌的拍点尽量贴合。
 *
 * 只有连音频流都解不出来（加密流、纯 DSD 等）才判定为「不支持自动混音」，
 * UI 上 DJ 按钮相应置灰。节拍不清晰的曲目（纯人声、古典、环境音）
 * 依然支持混音，只是退化成不对拍的 5 秒等功率交叉。
 */
object TrackAnalyzer {

    data class Result(
        val trackId: String,
        val supported: Boolean,
        val bpm: Float = 0f,
        val entryMs: Long = 0L,
        val fadeMs: Long = DEFAULT_FADE_MS,
        val confidence: Float = 0f,
        val reason: String? = null
    )

    private const val MIN_DURATION_MS = 40_000L
    private const val HEAD_LIMIT_MS = 45_000L
    private const val HOP_MS = 20
    private const val DEFAULT_FADE_MS = 6_000L
    private const val MIN_BPM = 60f
    private const val MAX_BPM = 200f
    private const val MIN_CONFIDENCE = 0.12f

    private val cache = object : LruCache<String, Result>(48) {}

    fun cached(trackId: String): Result? = cache.get(trackId)

    fun seed(result: Result) {
        cache.put(result.trackId, result)
    }

    fun invalidate(trackId: String) {
        cache.remove(trackId)
    }

    suspend fun analyze(
        context: Context,
        trackId: String,
        uri: Uri,
        durationHintMs: Long
    ): Result = withContext(Dispatchers.IO) {
        cached(trackId)?.let { return@withContext it }
        val result = runCatching { compute(context, trackId, uri, durationHintMs) }
            .getOrElse { failure ->
                Result(
                    trackId = trackId,
                    supported = false,
                    reason = "音频解析失败：${failure.javaClass.simpleName}"
                )
            }
        cache.put(trackId, result)
        result
    }

    // ------------------------------------------------------------- 主流程

    private fun compute(
        context: Context,
        trackId: String,
        uri: Uri,
        durationHintMs: Long
    ): Result {
        val decodeWindow = if (durationHintMs > 0) min(durationHintMs, HEAD_LIMIT_MS) else HEAD_LIMIT_MS
        val envelope = decodeEnvelope(context, uri, 0L, decodeWindow)
            ?: return Result(trackId, false, reason = "无法解码音频流")

        val coveredMs = envelope.size.toLong() * HOP_MS
        if (coveredMs < 15_000L) {
            return Result(trackId, false, reason = "可分析片段过短")
        }
        val durationMs = if (durationHintMs > 0) durationHintMs else coveredMs
        if (durationMs < MIN_DURATION_MS) {
            return Result(trackId, false, reason = "曲目过短（少于 40 秒）")
        }

        val peak = envelope.maxOrNull() ?: 0f
        if (peak < 1e-4f) {
            return Result(trackId, false, reason = "音频近乎静音，无法对拍")
        }

        val tempo = estimateTempo(envelope)
        val entry = firstAttackMs(envelope)

        // 节拍清晰时按整拍算交叉长度；节拍弱（纯人声 / 古典 / 环境音）退化成
        // 默认 5 秒等功率交叉，仍然可以做无缝重叠，只是不对拍而已。
        val beatAligned = tempo.bpm in MIN_BPM..MAX_BPM && tempo.confidence >= MIN_CONFIDENCE
        val fade = if (beatAligned) {
            (60_000f / tempo.bpm * 8f).toLong().coerceIn(2_500L, 10_000L)
        } else {
            5_000L
        }

        return Result(
            trackId = trackId,
            supported = true,
            bpm = if (beatAligned) tempo.bpm else 0f,
            entryMs = entry,
            fadeMs = fade,
            confidence = tempo.confidence,
            reason = null
        )
    }

    // ------------------------------------------------------------- 节拍

    private class Tempo(val bpm: Float, val confidence: Float)

    private fun estimateTempo(envelope: FloatArray): Tempo {
        if (envelope.size < 64) return Tempo(0f, 0f)

        val db = FloatArray(envelope.size) { 20f * log10(envelope[it].coerceAtLeast(1e-5f)) }
        val flux = FloatArray(envelope.size)
        for (i in 1 until envelope.size) {
            flux[i] = (db[i] - db[i - 1]).coerceAtLeast(0f)
        }
        val mean = flux.average().toFloat()
        val centered = FloatArray(flux.size) { flux[it] - mean }

        val minLag = ((60_000f / MAX_BPM) / HOP_MS).toInt().coerceAtLeast(2)
        val maxLag = ((60_000f / MIN_BPM) / HOP_MS).toInt().coerceAtLeast(minLag + 1)

        var best = 0f
        var bestLag = 0
        var total = 0f
        var count = 0
        for (lag in minLag..maxLag) {
            if (lag >= centered.size) break
            var acc = 0f
            for (i in lag until centered.size) {
                acc += centered[i] * centered[i - lag]
            }
            acc /= (centered.size - lag).toFloat()
            total += acc
            count++
            if (acc > best) {
                best = acc
                bestLag = lag
            }
        }

        if (bestLag == 0 || count == 0) return Tempo(0f, 0f)
        val average = total / count
        if (average <= 0f || best <= 0f) return Tempo(0f, 0f)

        val periodMs = bestLag * HOP_MS.toFloat()
        val bpm = 60_000f / periodMs
        val confidence = (best / average - 1f).coerceIn(0f, 1f)
        return Tempo(bpm, confidence)
    }

    /** 第一个明显的起音位置（往前留 90ms 预卷，避免把音头削掉）。 */
    private fun firstAttackMs(envelope: FloatArray): Long {
        if (envelope.size < 4) return 0L
        val peak = envelope.maxOrNull() ?: return 0L
        if (peak <= 0f) return 0L
        val floor = peak * 0.10f
        for (i in 1 until envelope.size) {
            val rising = envelope[i] > envelope[i - 1] * 1.6f
            if (envelope[i] > floor && rising) {
                return (i.toLong() * HOP_MS - 90L).coerceAtLeast(0L)
            }
        }
        return 0L
    }

    // ------------------------------------------------------------- 解码

    /**
     * 解出 [fromMs, toMs) 区间的单声道 RMS 包络，每 [HOP_MS] 一个点。
     * 任何异常都返回 null，由上层判定为「不支持」。
     */
    private fun decodeEnvelope(
        context: Context,
        uri: Uri,
        fromMs: Long,
        toMs: Long
    ): FloatArray? {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(context, uri, null)

            var audioTrack = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val candidate = extractor.getTrackFormat(i)
                val mime = candidate.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    audioTrack = i
                    format = candidate
                    break
                }
            }
            if (audioTrack < 0 || format == null) return null
            val mediaFormat: MediaFormat = format ?: return null

            val mime = mediaFormat.getString(MediaFormat.KEY_MIME) ?: return null
            extractor.selectTrack(audioTrack)
            if (fromMs > 0) {
                extractor.seekTo(fromMs * 1_000L, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            }

            val decoder = MediaCodec.createDecoderByType(mime)
            // 先登记再启动：configure / start 任一失败时 finally 也能 release，不会泄漏
            codec = decoder
            decoder.configure(mediaFormat, null, null, 0)
            decoder.start()

            var sampleRate = mediaFormat.getIntOr(MediaFormat.KEY_SAMPLE_RATE, 44_100)
            var channels = mediaFormat.getIntOr(MediaFormat.KEY_CHANNEL_COUNT, 2).coerceAtLeast(1)
            var pcmEncoding =
                mediaFormat.getIntOr(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
            var hopFrames = max(1, sampleRate * HOP_MS / 1_000)

            val values = ArrayList<Float>(2_048)
            var hopSum = 0.0
            var hopCount = 0

            fun flushHop() {
                if (hopCount > 0) {
                    values.add(sqrt(hopSum / hopCount).toFloat())
                    hopSum = 0.0
                    hopCount = 0
                }
            }

            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            val deadline = System.currentTimeMillis() + 20_000L

            while (!outputDone && System.currentTimeMillis() < deadline) {
                if (!inputDone) {
                    val inIndex = decoder.dequeueInputBuffer(5_000L)
                    if (inIndex >= 0) {
                        val buffer = decoder.getInputBuffer(inIndex)
                        val size = if (buffer != null) extractor.readSampleData(buffer, 0) else -1
                        if (size < 0) {
                            decoder.queueInputBuffer(
                                inIndex, 0, 0, 0,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM
                            )
                            inputDone = true
                        } else {
                            decoder.queueInputBuffer(inIndex, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }

                val outIndex = decoder.dequeueOutputBuffer(info, 5_000L)
                if (outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val output = decoder.outputFormat
                    sampleRate = output.getIntOr(MediaFormat.KEY_SAMPLE_RATE, sampleRate)
                    channels = output.getIntOr(MediaFormat.KEY_CHANNEL_COUNT, channels).coerceAtLeast(1)
                    pcmEncoding = output.getIntOr(MediaFormat.KEY_PCM_ENCODING, pcmEncoding)
                    hopFrames = max(1, sampleRate * HOP_MS / 1_000)
                } else if (outIndex >= 0) {
                    val buffer = decoder.getOutputBuffer(outIndex)
                    if (buffer != null && info.size > 0) {
                        buffer.position(info.offset)
                        buffer.limit(info.offset + info.size)
                        if (pcmEncoding == AudioFormat.ENCODING_PCM_FLOAT) {
                            val samples = FloatArray(info.size / 4)
                            buffer.asFloatBuffer().get(samples)
                            var i = 0
                            while (i + channels <= samples.size) {
                                var acc = 0f
                                for (c in 0 until channels) acc += samples[i + c]
                                val mono = acc / channels
                                hopSum += (mono * mono).toDouble()
                                hopCount++
                                if (hopCount >= hopFrames) flushHop()
                                i += channels
                            }
                        } else {
                            val samples = ShortArray(info.size / 2)
                            buffer.asShortBuffer().get(samples)
                            var i = 0
                            while (i + channels <= samples.size) {
                                var acc = 0f
                                for (c in 0 until channels) acc += samples[i + c] / 32_768f
                                val mono = acc / channels
                                hopSum += (mono * mono).toDouble()
                                hopCount++
                                if (hopCount >= hopFrames) flushHop()
                                i += channels
                            }
                        }
                    }
                    decoder.releaseOutputBuffer(outIndex, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                        outputDone = true
                    } else if (toMs > 0 && info.presentationTimeUs > toMs * 1_000L) {
                        outputDone = true
                    }
                }
            }

            flushHop()
            // 少于 1 秒的包络没有分析意义
            return if (values.size >= 50) values.toFloatArray() else null
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun MediaFormat.getIntOr(key: String, fallback: Int): Int =
        runCatching { if (containsKey(key)) getInteger(key) else fallback }.getOrDefault(fallback)
}
