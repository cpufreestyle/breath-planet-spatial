package com.spatialfab.app.game

import kotlin.math.cos

/**
 * 呼吸节拍：清空是「把东西放下」，呼吸是「把自己放下」，同一动作的两面。
 *
 * 不是第二套玩法，也不读 [SortState]。调用方在回合进行中每帧喂已装箱件数，
 * 这里只回答「这一拍有多慢、环境该抬起多少」。
 *
 * 周期 4.0s 起（吸 2s / 呼 2s），每放下一件慢 0.4s。32 件时 16.8s，
 * 播放速率与起伏幅度都按 4/周期 收，接近静止。
 * 包络与 `breath_pad` 相同：`(1 - cos(2π phase)) / 2`，呼气结束回到 0。
 */
class BreathMetronome {
    var active: Boolean = false
        private set

    var sorted: Int = 0
        private set

    private var elapsed = 0f
    private var synced = -1
    internal var beganCycle = false
        private set

    fun reset() {
        active = false
        sorted = 0
        elapsed = 0f
        synced = -1
        beganCycle = false
    }

    fun periodSec(count: Int = sorted): Float =
        BASE_PERIOD_SEC + STEP_SEC * count.coerceAtLeast(0)

    /** `breath_pad` 相对 4 秒原速的播放速率。0 件为 1，32 件约为 0.24。 */
    fun playbackSpeed(count: Int = sorted): Float {
        val period = periodSec(count)
        return if (period <= 0f) 1f else BASE_PERIOD_SEC / period
    }

    /**
     * 件数变了就把已经走过的相位按新周期拉开，吸到一半不会被切一刀。
     * 返回 true 表示这一拍要换速率。
     */
    fun noteSorted(count: Int): Boolean {
        val next = count.coerceAtLeast(0)
        if (next == synced) return false
        val oldPeriod = periodSec(if (synced < 0) 0 else sorted)
        sorted = next
        synced = next
        val newPeriod = periodSec(next)
        if (oldPeriod > 0f && newPeriod > 0f) {
            elapsed = (elapsed / oldPeriod * newPeriod).coerceIn(0f, newPeriod)
        }
        active = true
        return true
    }

    /** 推进 dt 秒，返回本帧包络 0..1。0 = 呼气落点，1 = 吸满。 */
    fun advance(dt: Float): Float {
        val period = periodSec()
        elapsed += dt.coerceAtLeast(0f)
        beganCycle = elapsed >= period
        if (period > 0f) elapsed %= period
        val phase = if (period <= 0f) 0f else elapsed / period
        active = true
        return envelope(phase)
    }

    companion object {
        const val BASE_PERIOD_SEC = 4f
        const val STEP_SEC = 0.4f

        /** 环境光在进度基线上最多抬这么多（乘在 scale 上的增量）。 */
        const val ENV_LIFT = 0.05f

        /** 墙透明度在广播设定的基准上最多抬这么多。 */
        const val ALPHA_LIFT = 0.04f

        fun envelope(phase: Float): Float {
            val p = ((phase % 1f) + 1f) % 1f
            return ((1.0 - cos(2.0 * Math.PI * p)) * 0.5).toFloat()
        }

        fun envLift(sorted: Int, envelope: Float): Float =
            ENV_LIFT * (BASE_PERIOD_SEC / (BASE_PERIOD_SEC + STEP_SEC * sorted.coerceAtLeast(0))) * envelope

        fun alphaLift(sorted: Int, envelope: Float): Float =
            ALPHA_LIFT * (BASE_PERIOD_SEC / (BASE_PERIOD_SEC + STEP_SEC * sorted.coerceAtLeast(0))) * envelope
    }
}
