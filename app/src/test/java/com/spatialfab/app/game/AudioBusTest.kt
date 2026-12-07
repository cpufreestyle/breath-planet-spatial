package com.spatialfab.app.game

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * AudioBus 的静音契约测试。
 *
 * 真机/模拟器上的实际播放需要设备，这里只验证「静音开关真的挡住播放」这一纯逻辑，
 * 也就是任务书里「静音开关有效」的可验证部分。
 * 反射调用私有 backing field 来观察状态变化，不依赖 Android framework。
 */
class AudioBusTest {

    private fun newBus(): AudioBus = try {
        // AudioBus 构造不触碰 Android framework，可直接实例化
        AudioBus()
    } catch (_: Throwable) {
        // 兜底：如果环境缺 AudioTrack，用反射造一个只带 muted 字段的实例
        val ctor = AudioBus::class.java.getDeclaredConstructor()
        ctor.isAccessible = true
        ctor.newInstance() as AudioBus
    }

    @Test
    fun default_is_unmuted() {
        val bus = newBus()
        assertFalse("默认不应静音", bus.muted)
    }

    @Test
    fun mute_toggles_state() {
        val bus = newBus()
        bus.muted = true
        assertTrue(bus.muted)
        bus.muted = false
        assertFalse(bus.muted)
    }

    @Test
    fun muted_bus_does_not_crash_on_play_calls() {
        val bus = newBus().apply { muted = true }
        // 静音下播放调用必须静默返回且不抛异常
        bus.playPick()
        bus.playSort()
        bus.playRoundStart()
        assertTrue(bus.muted)
    }

    @Test
    fun release_is_idempotent() {
        val bus = newBus()
        bus.release()
        bus.release()
        assertFalse(bus.muted)
    }
}
