package com.spatialfab.app.game

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.resource.MaterialTextureParameter
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.PhysicallyBasedMaterial
import com.pico.spatial.core.ecs.resource.Resource
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3

internal class SortBoxVisuals : AutoCloseable {
    private val resources = mutableListOf<Resource>()
    private val meshes = SortBoxLayout.parts.map { it.size }.distinct().associateWith {
        own(MeshResource.createBox(it))
    }
    private val labelMesh = own(MeshResource.createPlane(0.20f, 0.075f))

    fun attach(box: Entity, label: String, color: Color4) {
        val material = own(PhysicallyBasedMaterial.create()).apply {
            setBaseColor(color)
            setEmissiveColor(color * 0.14f)
            setRoughness(0.72f)
            setMetallic(0f)
        }
        SortBoxLayout.parts.forEach { part ->
            box.addChild(Entity().apply {
                components.set(TransformComponent().apply { position = part.offset })
                components.set(ModelComponent(meshes.getValue(part.size), material))
            })
        }
        val labelTexture = createLabelTexture(label)
        val labelMaterial = own(UnlitMaterial.create()).apply {
            setBaseColor(Color4.WHITE)
            setBaseColorTextureParameter(MaterialTextureParameter(labelTexture))
            setApplyToneMapping(false)
            setCullingMode(MaterialCullingMode.NONE)
        }
        box.addChild(Entity().apply {
            setName("SortBoxLabel_$label")
            components.set(TransformComponent().apply {
                position = Vector3(0f, SortBoxLayout.halfExtent.y - 0.063f, SortBoxLayout.halfExtent.z + 0.029f)
                setEulerAngles(EulerAngles(-40f, 0f, 0f))
            })
            components.set(ModelComponent(labelMesh, labelMaterial))
        })
    }

    private fun createLabelTexture(label: String): TextureResource {
        val bitmap = Bitmap.createBitmap(320, 120, Bitmap.Config.ARGB_8888)
        return try {
            bitmap.eraseColor(0xFF232522.toInt())
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFFFFE6AE.toInt()
                textSize = 76f
                textAlign = Paint.Align.CENTER
                typeface = Typeface.create("sans-serif", Typeface.BOLD)
            }
            val baseline = bitmap.height * 0.5f - (paint.ascent() + paint.descent()) * 0.5f
            Canvas(bitmap).drawText(label, bitmap.width * 0.5f, baseline, paint)
            own(TextureResource.create(bitmap))
        } finally {
            bitmap.recycle()
        }
    }

    private fun <T : Resource> own(resource: T): T = resource.also {
        it.toGlobal()
        resources.add(it)
    }

    override fun close() {
        resources.asReversed().forEach { it.close() }
        resources.clear()
    }
}
