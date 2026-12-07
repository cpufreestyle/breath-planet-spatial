package com.spatialfab.app.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 呼吸节拍的纯时间。不碰 [SortState]，自动一轮的状态机不受影响。
 */
class BreathMetronomeTest {

    @Test
    fun period_slows_one_step_per_relic() {
        val m = BreathMetronome()
        assertEquals(4.0f, m.periodSec(0), 1e-4f)
        assertEquals(4.4f, m.periodSec(1), 1e-4f)
        assertEquals(4.8f, m.periodSec(2), 1e-4f)
        assertEquals(16.8f, m.periodSec(32), 1e-3f)
    }

    @Test
    fun playback_speed_matches_pad_and_approaches_still() {
        val m = BreathMetronome()
        assertEquals(1f, m.playbackSpeed(0), 1e-4f)
        assertEquals(4f / 4.4f, m.playbackSpeed(1), 1e-4f)
        val atEnd = m.playbackSpeed(32)
        assertEquals(4f / 16.8f, atEnd, 1e-4f)
        assertTrue("32 件时应接近静止，实际速率 $atEnd", atEnd < 0.25f)
    }

    @Test
    fun inhale_peaks_at_half_period_and_exhale_lands_at_zero() {
        val m = BreathMetronome()
        m.noteSorted(0)
        assertEquals(0.5f, m.advance(1f), 0.02f)
        assertEquals(1f, m.advance(1f), 0.02f)
        assertEquals(0.5f, m.advance(1f), 0.02f)
        assertEquals(0f, m.advance(1f), 0.02f)
    }

    @Test
    fun cycle_boundary_is_signalled_once_after_period_stretches() {
        val metronome = BreathMetronome()
        metronome.noteSorted(0)
        metronome.advance(2f)
        metronome.noteSorted(1)
        metronome.advance(2.19f)
        assertFalse(metronome.beganCycle)
        metronome.advance(0.02f)
        assertTrue(metronome.beganCycle)
        metronome.advance(0.01f)
        assertFalse(metronome.beganCycle)
    }

    @Test
    fun placing_an_item_stretches_the_current_breath() {
        val m = BreathMetronome()
        m.noteSorted(0)
        m.advance(2f)
        assertTrue(m.noteSorted(1))
        assertFalse(m.noteSorted(1))
        assertEquals(4.4f, m.periodSec(), 1e-4f)
        // 吸满时放下：相位留在半周期，不把这一口气切掉
        assertEquals(1f, m.advance(0f), 0.02f)
    }

    @Test
    fun lifts_are_slight_and_fade_as_the_room_empties() {
        val full = BreathMetronome.envLift(0, 1f)
        val last = BreathMetronome.envLift(32, 1f)
        assertEquals(BreathMetronome.ENV_LIFT, full, 1e-4f)
        assertTrue(full < 0.08f)
        assertTrue(last < full * 0.3f)
        assertEquals(BreathMetronome.ALPHA_LIFT, BreathMetronome.alphaLift(0, 1f), 1e-4f)
        assertEquals(0f, BreathMetronome.alphaLift(0, 0f), 1e-4f)
        assertTrue(BreathMetronome.alphaLift(32, 1f) < 0.012f)
    }
}
