package com.spatialfab.app.game

import com.pico.spatial.core.math.Vector3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class FurnitureCollisionTest {
    private val table = FurnitureVolume("桌子", Vector3(-1f, 0.735f, -2f), Vector3(0f, 0.77f, -1f), true)
    private val bed = FurnitureVolume("床", Vector3(0.3f, 0.25f, -2f), Vector3(1.6f, 0.62f, -1f), true)
    private val lower = Vector3(-0.03f, -0.02f, -0.03f)
    private val upper = Vector3(0.03f, 0.04f, 0.03f)
    private val room = FurnitureCollision(listOf(table, bed))

    @Test fun blocksCupCrossingTableInOneFrame() {
        val motion = room.move(Vector3(-0.5f, 1f, -1.5f), Vector3(-0.5f, 0.4f, -1.5f), lower, upper)
        assertEquals("桌子", motion.contact?.name)
        assertEquals(0.772f, motion.position.y + lower.y, 0.0001f)
    }

    @Test fun blocksBedSideAndSlidesAlongIt() {
        val motion = room.move(Vector3(0.2f, 0.5f, -1.8f), Vector3(0.9f, 0.5f, -1.2f), lower, upper)
        assertEquals("床", motion.contact?.name)
        assertEquals(0.268f, motion.position.x, 0.0001f)
        assertEquals(-1.2f, motion.position.z, 0.0001f)
    }

    @Test fun recoversAnOverlappingCupWithoutStickingToTheTable() {
        val embedded = Vector3(-0.5f, 0.78f, -1.5f)
        val corrected = room.move(embedded, embedded, lower, upper)
        assertEquals("桌子", corrected.contact?.name)
        assertEquals(0.792f, corrected.position.y, 0.0001f)
        val raised = Vector3(-0.5f, 1f, -1.5f)
        assertEquals(raised, room.move(corrected.position, raised, lower, upper).position)
    }

    @Test fun reportsFastHandContactAndStopsReportingWhenHandLeaves() {
        val outside = Vector3(1.7f, 0.5f, -1.5f)
        val inside = Vector3(0.7f, 0.5f, -1.5f)
        assertEquals("床", room.touch(Vector3(0.2f, 0.5f, -1.5f), outside, 0.015f)?.name)
        assertEquals("床", room.touch(null, inside, 0.015f)?.name)
        assertNull(room.touch(inside, outside, 0.015f))
        assertFalse(room.inside(outside))
    }

    @Test fun placesOnTableAndBedAtTheObjectsBase() {
        val onTable = room.placement(Vector3(-0.5f, 0.95f, -1.5f), lower, upper)
        val onBed = room.placement(Vector3(0.7f, 0.642f, -1.5f), lower, upper)
        assertEquals(Vector3(-0.5f, 0.792f, -1.5f).y, onTable!!.y, 0.0001f)
        assertEquals(0.642f, onBed!!.y, 0.0001f)
        assertNull(room.placement(Vector3(0.18f, 0.64f, -1.5f), lower, upper))
    }

    @Test fun dropsFromHandHeightOntoTheSurfaceBelow() {
        // 手里的东西离桌面还有半米时，「就地放下」以前永远失败（只接受面上方 30cm）
        assertEquals(0.792f, room.placement(Vector3(-0.5f, 1.1f, -1.5f), lower, upper)!!.y, 0.0001f)
        assertEquals(0.642f, room.placement(Vector3(0.7f, 1.1f, -1.5f), lower, upper)!!.y, 0.0001f)
    }

    @Test fun placesWithTheObjectCenterAtTheSurfaceEdge() {
        // 半个身子探出桌沿也要放得下：只按中心点判定，不要求整个包围盒落在面内
        assertEquals(0.792f, room.placement(Vector3(-0.02f, 0.95f, -1.5f), lower, upper)!!.y, 0.0001f)
    }

    @Test fun refusesToPlaceAboveTheHeldHeight() {
        // 手在桌面以下时不能凭空往上放
        assertNull(room.placement(Vector3(-0.5f, 0.6f, -1.5f), lower, upper))
    }

    @Test fun placementCannotSkipThroughAnObstacleToReachTheFloor() {
        val floor = FurnitureVolume("地板", Vector3(-1f, -0.005f, -2f), Vector3(1f, 0f, 0f), true)
        val chairRail = FurnitureVolume("椅子", Vector3(-0.2f, 0.08f, -1.2f), Vector3(0.2f, 0.12f, -0.8f))
        val collision = FurnitureCollision(listOf(floor, chairRail))
        assertNull(collision.placement(Vector3(0f, 0.25f, -1f), lower, upper))
        assertEquals(0.022f, collision.placement(Vector3(0.5f, 0.25f, -1f), lower, upper)!!.y, 0.0001f)
    }

    @Test fun previewMatchesBaseOfAsymmetricObjectAtPlacement() {
        val offsetUpper = Vector3(0.15f, 0.04f, 0.09f)
        val rest = room.placement(Vector3(-0.5f, 0.95f, -1.5f), lower, offsetUpper)!!
        val footprint = PlacementFootprint.at(rest, lower, offsetUpper)
        assertEquals(-0.44f, footprint.center.x, 0.0001f)
        assertEquals(0.774f, footprint.center.y, 0.0001f)
        assertEquals(-1.47f, footprint.center.z, 0.0001f)
        assertEquals(0.18f, footprint.width, 0.0001f)
        assertEquals(0.12f, footprint.depth, 0.0001f)
    }
}
