package com.spatialfab.app.game

import com.pico.spatial.core.math.Vector3

internal class MrSearch {
    var target: Int? = null
        private set
    var found = false
        private set
    private var initialCue = false

    fun select(index: Int?) {
        if (target == index) return
        target = index
        found = false
        initialCue = index != null
    }

    fun markFound(index: Int): Boolean {
        if (target != index || found) return false
        found = true
        return true
    }

    fun cue(onBreath: Boolean, muted: Boolean): Int? {
        if (found || muted || (!initialCue && !onBreath)) return null
        initialCue = false
        return target
    }
}

internal fun mrSearchSpot(index: Int, table: Vector3): Vector3 = when (index % 4) {
    0 -> table
    1 -> Vector3(-1.30f, 0f, -1.55f)
    2 -> Vector3(1.30f, 0f, -1.55f)
    else -> Vector3(1.65f, 0f, 0.12f)
}
