package com.spatialfab.app.game

import com.pico.spatial.core.math.Vector3

internal class HandPlacementGesture {
    private var sawOpenHand = false
    private var pressOrigin: Vector3? = null
    private var moved = false

    fun reset() {
        sawOpenHand = false
        pressOrigin = null
        moved = false
    }

    /**
     * 刚用这只手捏起东西：把「按住」的起点定在捏住的那一点。
     *
     * 这样拿起之后不用再捏一次——手移动过再松开就放下；
     * 没移动就松开（只是调整了一下姿势）不会误放。
     */
    fun beginGrab(position: Vector3?) {
        if (position == null || !position.isFinite()) {
            reset()
            return
        }
        sawOpenHand = true
        pressOrigin = position
        moved = false
    }

    fun update(strength: Float?, position: Vector3?): Boolean {
        if (strength == null || !strength.isFinite() || position == null || !position.isFinite()) {
            reset()
            return false
        }
        val origin = pressOrigin
        if (strength <= OPEN_THRESHOLD) {
            val shouldPlace = origin != null && moved
            reset()
            sawOpenHand = true
            return shouldPlace
        }
        if (origin == null) {
            if (sawOpenHand && strength >= PINCH_THRESHOLD) pressOrigin = position
        } else if (!moved) {
            val delta = position - origin
            moved = delta.x * delta.x + delta.y * delta.y + delta.z * delta.z >= MIN_MOVE * MIN_MOVE
        }
        return false
    }

    private companion object {
        const val OPEN_THRESHOLD = 0.25f
        const val PINCH_THRESHOLD = 0.75f
        const val MIN_MOVE = 0.04f
    }
}
