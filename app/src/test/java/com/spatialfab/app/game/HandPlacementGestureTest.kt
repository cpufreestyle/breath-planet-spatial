package com.spatialfab.app.game

import com.pico.spatial.core.math.Vector3
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HandPlacementGestureTest {
    private val gesture = HandPlacementGesture()
    private val start = Vector3.ZERO
    private val moved = Vector3(0.08f, -0.05f, 0.02f)

    @Test fun releasesOnceAfterIntentionalMovement() {
        assertFalse(gesture.update(0.1f, start))
        assertFalse(gesture.update(0.8f, start))
        assertFalse(gesture.update(0.6f, moved))
        assertTrue(gesture.update(0.15f, moved))
        assertFalse(gesture.update(0.1f, moved))
    }

    @Test fun pickupPinchDoesNotImmediatelyPlaceTheItem() {
        assertFalse(gesture.update(0.9f, start))
        assertFalse(gesture.update(0.9f, moved))
        assertFalse(gesture.update(0.1f, moved))
    }

    @Test fun shortPinchDoesNotPlaceTheItem() {
        gesture.update(0.1f, start)
        gesture.update(0.9f, start)
        gesture.update(0.8f, Vector3(0.01f, 0.01f, 0f))
        assertFalse(gesture.update(0.1f, start))
    }

    @Test fun trackingLossCancelsWithoutReleasing() {
        gesture.update(0.1f, start)
        gesture.update(0.9f, start)
        gesture.update(0.9f, moved)
        assertFalse(gesture.update(null, null))
        assertFalse(gesture.update(0.9f, moved))
        assertFalse(gesture.update(0.9f, start))
        assertFalse(gesture.update(0.1f, start))
    }

    @Test fun grabHandsOverPlacementToTheHandThatPickedItUp() {
        // 左手拿起 → 移动过 → 左手松开就放下，不用再捏一次
        gesture.beginGrab(start)
        assertFalse(gesture.update(0.9f, start))
        assertFalse(gesture.update(0.9f, moved))
        assertTrue(gesture.update(0.15f, moved))
    }

    @Test fun grabWithoutMovementDoesNotDropTheItem() {
        gesture.beginGrab(start)
        assertFalse(gesture.update(0.9f, start))
        assertFalse(gesture.update(0.15f, start))
    }
}
