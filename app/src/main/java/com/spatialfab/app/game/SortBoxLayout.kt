package com.spatialfab.app.game

import com.pico.spatial.core.math.Vector3
import kotlin.math.abs

internal object SortBoxLayout {
    const val SIZE = 0.44f
    private const val FLOOR_CLEARANCE = 0.002f
    private const val WALL = 0.018f
    private const val BASE = 0.024f
    private const val DROP_REACH = 0.24f
    val halfExtent = Vector3(SIZE / 2f, SIZE / 2f, SIZE / 2f)
    val opening = SIZE - 2f * WALL

    private val wallHeight = SIZE - BASE
    private val wallY = BASE / 2f
    private val wallEdge = (SIZE - WALL) / 2f

    data class Part(val offset: Vector3, val size: Vector3)

    val parts = listOf(
        Part(Vector3(0f, (BASE - SIZE) / 2f, 0f), Vector3(SIZE, BASE, SIZE)),
        Part(Vector3(-wallEdge, wallY, 0f), Vector3(WALL, wallHeight, SIZE)),
        Part(Vector3(wallEdge, wallY, 0f), Vector3(WALL, wallHeight, SIZE)),
        Part(Vector3(0f, wallY, -wallEdge), Vector3(opening, wallHeight, WALL)),
        Part(Vector3(0f, wallY, wallEdge), Vector3(opening, wallHeight, WALL)),
    )

    fun center(index: Int) = Vector3((index - 1.5f) * 0.62f, halfExtent.y + FLOOR_CLEARANCE, -0.95f)

    fun bounds(index: Int): FurnitureVolume {
        val center = center(index)
        return FurnitureVolume("${SortBox.entries[index].label}箱", center - halfExtent, center + halfExtent)
    }

    fun solids(index: Int, center: Vector3 = center(index)): List<FurnitureVolume> {
        val name = "${SortBox.entries[index].label}箱"
        return parts.map { part ->
            val midpoint = center + part.offset
            FurnitureVolume(name, midpoint - part.size * 0.5f, midpoint + part.size * 0.5f)
        }
    }

    fun rimY(center: Vector3) = center.y + halfExtent.y

    fun baseY(center: Vector3) = center.y - halfExtent.y + BASE

    fun acceptsDrop(center: Vector3, pivot: Vector3, lower: Vector3, upper: Vector3): Boolean {
        val midpoint = pivot + (lower + upper) * 0.5f
        val bottom = pivot.y + lower.y
        return abs(midpoint.x - center.x) < opening * 0.5f &&
            abs(midpoint.z - center.z) < opening * 0.5f &&
            bottom >= baseY(center) && bottom <= rimY(center) + DROP_REACH
    }
}
