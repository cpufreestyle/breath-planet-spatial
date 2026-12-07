package com.spatialfab.app.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 《清空 · MR》核心循环的纯逻辑测试：拿起 → 装箱 → 结算。 */
class SortGameTest {

    private val started = SortState().startSort().copy(total = 32)

    @Test
    fun start_resets_round() {
        val s = started
        assertEquals(Phase.Sorting, s.phase)
        assertEquals(0, s.sortedCount)
        assertNull(s.carried)
        assertTrue(s.boxCounts.all { it == 0 })
    }

    @Test
    fun pick_then_sort_rotates() {
        val picked = started.pick(0)
        assertEquals(0, picked.carried)
        val boxed = picked.sortInto(2)
        assertNull(boxed.carried)
        assertEquals(1, boxed.sortedCount)
        assertEquals(0 to 2, boxed.lastSorted)
        assertEquals(listOf(0, 0, 1, 0), boxed.boxCounts)
    }

    @Test
    fun cannot_pick_while_carrying() {
        val s = started.pick(0).pick(1)
        assertEquals(0, s.carried)
    }

    @Test
    fun put_down_preserves_counts_and_allows_repick() {
        val placed = started.pick(0).sortInto(1).pick(2).putDown()
        assertNull(placed.carried)
        assertEquals(1, placed.sortedCount)
        assertEquals(listOf(0, 1, 0, 0), placed.boxCounts)
        assertEquals(2, placed.pick(2).carried)
    }

    @Test
    fun cannot_pick_sorted_item() {
        val s = started.pick(0).sortInto(1).pick(0)
        assertNull(s.carried)
    }

    @Test
    fun sparse_scene_uses_relic_slots_not_loaded_count_as_index_limit() {
        val partial = started.copy(total = 1)
        assertEquals(31, partial.pick(31).carried)
        assertEquals(Phase.Ended, partial.pick(31).sortInto(0).phase)
        assertNull(partial.pick(32).carried)
    }

    @Test
    fun ends_when_all_sorted() {
        var s = started
        repeat(32) { i ->
            s = s.pick(i).sortInto(i % SortBox.values().size)
        }
        assertEquals(Phase.Ended, s.phase)
        assertEquals(32, s.sortedCount)
        assertEquals(8, s.boxCounts[0])
    }

    @Test
    fun ended_round_does_not_accept_picks() {
        val ended = started.copy(phase = Phase.Ended)
        assertEquals(ended, ended.pick(0))
    }

    @Test
    fun muted_survives_restart() {
        val s = started.copy(muted = true).startSort()
        assertTrue(s.muted)
    }

    @Test
    fun tick_only_advances_while_sorting() {
        assertEquals(0f, started.copy(phase = Phase.Idle).tickSort(5f).elapsed, 1e-6f)
        assertEquals(5f, started.tickSort(5f).elapsed, 1e-6f)
    }

    @Test
    fun consume_last_sorted_clears_event() {
        val s = started.pick(3).sortInto(1).consumeLastSorted()
        assertNull(s.lastSorted)
        assertFalse(s.isFinished)
    }
}
