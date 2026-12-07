package com.spatialfab.app.game

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Log

/**
 * 平面音效（HUD/未进空间时的兜底）：程序生成 PCM，零素材依赖。
 *
 * 空间版在 [SpatialAudioBus]；任何一条空间链路失败都退回这里，游戏不会没声音。
 */
class AudioBus {

    private var audioTrack: AudioTrack? = null

    var muted: Boolean = false
        set(value) {
            if (field != value) Log.i(TAG, "AudioBus.muted=$value")
            field = value
            if (value) stopNow()
        }

    /** 拿起遗物：短促上滑。 */
    fun playPick() {
        play(buildTone(startHz = 440f, endHz = 660f, seconds = 0.15f, peak = 0.8f))
    }

    fun playContact() {
        play(buildTone(startHz = 230f, endHz = 145f, seconds = 0.09f, peak = 0.35f))
    }

    /** 装入箱子：落地感，频率下滑收尾。 */
    fun playSort() {
        play(buildTone(startHz = 700f, endHz = 392f, seconds = 0.22f, peak = 0.85f))
    }

    /** 回合开始提示音：低一点、长一点。 */
    fun playRoundStart() {
        play(buildTone(startHz = 330f, endHz = 440f, seconds = 0.30f, peak = 0.6f))
    }

    /** 回合结算提示音：更长、更高。 */
    fun playRoundEnd() {
        play(buildTone(startHz = 523f, endHz = 1047f, seconds = 0.60f, peak = 0.7f))
    }

    private fun play(pcm: ShortArray) {
        if (muted) return
        stopNow()
        if (pcm.isEmpty()) return
        val bytes = pcm.size * 2
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
            )
            .setBufferSizeInBytes(bytes)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()
        track.write(pcm, 0, pcm.size)
        track.setVolume(AudioTrack.getMaxVolume())
        track.play()
        audioTrack = track
        Log.i(TAG, "AudioBus: playing ${pcm.size} samples")
    }

    private fun stopNow() {
        try {
            audioTrack?.pause()
            audioTrack?.flush()
            audioTrack?.release()
        } catch (_: IllegalStateException) {
        } finally {
            audioTrack = null
        }
    }

    /** 立刻停止并释放（DisposableEffect 用）。 */
    fun release() {
        stopNow()
    }

    companion object {
        private const val TAG = "BREATH_"
        // 与空间音频素材一致的 48kHz：避免 44.1k 在设备/模拟器上被重采样引入锯齿。
        private const val SAMPLE_RATE = 48000

        /** 频率从 startHz 线性滑到 endHz 的正弦，叠加 exp 衰减包络。 */
        private fun buildTone(
            startHz: Float,
            endHz: Float,
            seconds: Float,
            peak: Float,
        ): ShortArray {
            val n = (SAMPLE_RATE * seconds).toInt().coerceAtLeast(1)
            val out = ShortArray(n)
            var phase = 0.0
            for (i in 0 until n) {
                val progress = i.toFloat() / n
                val freq = startHz + (endHz - startHz) * progress
                phase += 2.0 * Math.PI * freq / SAMPLE_RATE
                val envelope = Math.exp(-5.0 * progress).toFloat()
                val v = (Math.sin(phase) * envelope * peak).toFloat()
                out[i] = (v * Short.MAX_VALUE).toInt().toShort()
            }
            return out
        }
    }
}
