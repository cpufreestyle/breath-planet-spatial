package com.spatialfab.app.game

import android.util.Log
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector3

internal data class PlacementFootprint(val center: Vector3, val width: Float, val depth: Float) {
    companion object {
        fun at(pivot: Vector3, lower: Vector3, upper: Vector3) = PlacementFootprint(
            center = Vector3(pivot.x + (lower.x + upper.x) * 0.5f,
                pivot.y + lower.y + 0.002f, pivot.z + (lower.z + upper.z) * 0.5f),
            width = (upper.x - lower.x).coerceAtLeast(0.01f),
            depth = (upper.z - lower.z).coerceAtLeast(0.01f),
        )
    }
}

internal class PlacementPreview(private val parent: Entity) {
    private var outline: Entity? = null
    private lateinit var edges: List<TransformComponent>
    private var shown: PlacementFootprint? = null

    fun update(footprint: PlacementFootprint?) {
        if (footprint == shown) return
        val wasVisible = shown != null
        shown = footprint
        if (footprint == null) {
            outline?.enabled = false
            return
        }
        val marker = outline ?: createOutline().also { outline = it }
        marker.components.get<TransformComponent>()?.position = footprint.center
        val halfWidth = footprint.width * 0.5f
        val halfDepth = footprint.depth * 0.5f
        edges.forEachIndexed { index, edge ->
            val sign = if (index % 2 == 0) -1f else 1f
            if (index < 2) {
                edge.position = Vector3(0f, 0f, sign * halfDepth)
                edge.scaleVector = Vector3(footprint.width + LINE_WIDTH, LINE_HEIGHT, LINE_WIDTH)
            } else {
                edge.position = Vector3(sign * halfWidth, 0f, 0f)
                edge.scaleVector = Vector3(LINE_WIDTH, LINE_HEIGHT, (footprint.depth - LINE_WIDTH).coerceAtLeast(LINE_WIDTH))
            }
        }
        if (!wasVisible) {
            marker.enabled = true
            Log.i("BREATH_", "PLACEMENT_PREVIEW state=shown")
        }
    }

    private fun createOutline(): Entity {
        val material = UnlitMaterial.create().apply {
            setBaseColor(Color4(1f, 0.80f, 0.47f, 1f))
            setBlendingMode(BlendingMode.TRANSPARENT)
            setOpacity(0.30f)
            setDepthWrite(false)
            setApplyToneMapping(false)
        }
        val mesh = MeshResource.createBox(Vector3(1f, 1f, 1f))
        return Entity().apply {
            setName("BreathPlacementPreview")
            components.set(TransformComponent())
            edges = List(4) {
                val edge = TransformComponent()
                addChild(Entity().apply {
                    components.set(edge)
                    components.set(ModelComponent(mesh, material))
                })
                edge
            }
            parent.addChild(this)
        }
    }

    private companion object {
        const val LINE_WIDTH = 0.003f
        const val LINE_HEIGHT = 0.002f
    }
}
