package com.spatialfab.app.game

import com.pico.spatial.core.math.Vector3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MrSearchTest {
    @Test fun cueRepeatsOnBreathUntilTheCurrentTargetIsFound() {
        val search = MrSearch()
        assertNull(search.cue(onBreath = true, muted = false))
        search.select(0)
        assertNull(search.cue(onBreath = false, muted = true))
        assertEquals(0, search.cue(onBreath = false, muted = false))
        assertNull(search.cue(onBreath = false, muted = false))
        assertEquals(0, search.cue(onBreath = true, muted = false))
        assertFalse(search.markFound(1))
        assertTrue(search.markFound(0))
        assertFalse(search.markFound(0))
        assertNull(search.cue(onBreath = true, muted = false))
    }

    @Test fun nextTargetRearmsAndClearingStopsCues() {
        val search = MrSearch()
        search.select(0)
        search.markFound(0)
        search.select(1)
        assertFalse(search.found)
        assertEquals(1, search.cue(onBreath = false, muted = false))
        search.select(null)
        assertFalse(search.markFound(1))
        assertNull(search.cue(onBreath = true, muted = false))
    }

    @Test fun cyclesThroughTableAndThreeDistinctDirections() {
        val table = Vector3(0.10f, 0.74f, -1.3f)
        assertEquals(table, mrSearchSpot(0, table))
        val left = mrSearchSpot(1, table)
        val right = mrSearchSpot(2, table)
        val side = mrSearchSpot(3, table)
        assertTrue(left.x < 0f && left.z < 0f)
        assertTrue(right.x > 0f && right.z < 0f)
        assertTrue(side.x > 0f && side.z >= 0f)
        assertEquals(0f, side.y, 0f)
        assertEquals(table, mrSearchSpot(4, table))
    }
}
