package com.spatialfab.app.game

import com.pico.spatial.core.math.Vector3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SortBoxLayoutTest {
    private val boxes = SortBox.entries.indices.map(SortBoxLayout::bounds)
    private val itemExtent = Vector3(0.04f, 0.04f, 0.04f)

    @Test fun boxesHaveClearanceFromFloorAndEachOther() {
        boxes.forEach { box -> assertEquals(0.002f, box.min.y, 0.0001f) }
        boxes.zipWithNext().forEach { (left, right) ->
            assertFalse(left.overlaps(right))
            assertEquals(0.18f, right.min.x - left.max.x, 0.0001f)
        }
    }

    @Test fun heldItemCannotPassThroughWallButCanEnterOpenTop() {
        val collision = FurnitureCollision(boxes.indices.flatMap { SortBoxLayout.solids(it) })
        val center = SortBoxLayout.center(0)
        val result = collision.move(center + Vector3(0f, 0f, 0.5f), center - Vector3(0f, 0f, 0.5f), -itemExtent, itemExtent)
        assertEquals(boxes.first().name, result.contact?.name)
        assertEquals(boxes.first().max.z + itemExtent.z + 0.002f, result.position.z, 0.0001f)
        val above = center + Vector3(0f, 0.35f, 0f)
        val inside = collision.move(above, above - Vector3(0f, 1f, 0f), -itemExtent, itemExtent)
        assertEquals(SortBoxLayout.baseY(center) + itemExtent.y + 0.002f, inside.position.y, 0.0001f)
        assertTrue(SortBoxLayout.acceptsDrop(center, inside.position, -itemExtent, itemExtent))
        assertNull(collision.placement(above, -itemExtent, itemExtent))
    }

    @Test fun allOpeningsAcceptCenteredDropsInBothModes() {
        for (offset in listOf(Vector3.ZERO, Vector3(0f, 0f, 0.40f))) {
            val centers = boxes.indices.map { SortBoxLayout.center(it) + offset }
            centers.forEachIndexed { index, center ->
                val above = Vector3(center.x, SortBoxLayout.rimY(center) + 0.10f, center.z)
                val hits = centers.indices.filter {
                    SortBoxLayout.acceptsDrop(centers[it], above, -itemExtent, itemExtent)
                }
                assertEquals(listOf(index), hits)
            }
        }
    }

    @Test fun releaseOverWallTooHighOrUnderBaseIsNotAnEntry() {
        val center = SortBoxLayout.center(1)
        val rim = Vector3(center.x, SortBoxLayout.rimY(center) + 0.10f, center.z)
        val wall = rim + Vector3((SortBoxLayout.opening + SortBoxLayout.SIZE) * 0.25f, 0f, 0f)
        assertFalse(SortBoxLayout.acceptsDrop(center, wall, -itemExtent, itemExtent))
        assertFalse(SortBoxLayout.acceptsDrop(center, rim + Vector3(0f, 0.50f, 0f), -itemExtent, itemExtent))
        assertFalse(SortBoxLayout.acceptsDrop(center, Vector3(center.x, 0f, center.z), -itemExtent, itemExtent))
    }

    @Test fun releaseUsesVisualCenterInsteadOfRelicPivot() {
        val center = SortBoxLayout.center(1)
        val overOpening = Vector3(center.x, SortBoxLayout.rimY(center) + 0.10f, center.z)
        val offset = Vector3(0.24f, 0f, 0f)
        assertTrue(SortBoxLayout.acceptsDrop(center, overOpening - offset, offset - itemExtent, offset + itemExtent))
        assertFalse(SortBoxLayout.acceptsDrop(center, overOpening, offset - itemExtent, offset + itemExtent))
    }
}
