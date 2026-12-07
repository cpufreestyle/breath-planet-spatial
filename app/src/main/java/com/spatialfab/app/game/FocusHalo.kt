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
import kotlin.math.cos
import kotlin.math.sin

internal class FocusHalo(private val root: Entity) {
    private var target: Entity? = null
    private var visibleSince = 0L
    private var nextQuery = 0L
    private var visual: Entity? = null
    private var heldVisual: Entity? = null
    private lateinit var gold: UnlitMaterial
    private lateinit var ember: UnlitMaterial
    private lateinit var heldGold: UnlitMaterial
    private var radius = 0f
    private var center = Vector3.ZERO

    fun update(scene: SortScene, ray: AimRay?, now: Long, canFind: Boolean) {
        updateHeld(scene, now)
        if (!BreathApp.state.isSorting) {
            clear()
            return
        }
        if (now >= nextQuery) {
            nextQuery = now + 45L
            val hit = ray?.let { RayDispatch.focusTarget(scene, it) }
            if (canFind && hit != null) BreathApp.observeMrFocus(scene.relicIndexAt(hit))
            val found = BreathApp.foundMrTarget?.takeIf { BreathApp.state.carried == null }
            val next = found?.let(scene::relicEntity) ?: hit
            if (next != target) {
                clear()
                if (next != null) {
                    val bounds = next.getVisualBounds(root)
                    if (!bounds.isEmpty()) {
                        center = Vector3(bounds.center.x, bounds.min.y + 0.014f, bounds.center.z)
                        radius = bounds.boundingSphereRadius + 0.018f
                        val halo = visual ?: createVisual().also { visual = it }
                        target = next
                        visibleSince = now
                        halo.enabled = true
                        Log.i("BREATH_", "FOCUS_HALO target=${next.getName()}")
                    }
                }
            }
        }
        val halo = visual ?: return
        if (target == null) return
        val elapsed = (now - visibleSince) / 1000f
        val fade = (elapsed / 0.17f).coerceIn(0f, 1f)
        val breath = (1f - cos(elapsed * 2f)) * 0.5f
        val size = radius * (1f + 0.055f * breath)
        halo.components.get<TransformComponent>()?.apply {
            position = center
            scaleVector = Vector3(size, size, size)
        }
        gold.setOpacity(fade * (0.64f + 0.16f * breath))
        ember.setOpacity(fade * (0.22f + 0.12f * breath))
    }

    fun clear() {
        target = null
        visual?.enabled = false
    }

    /**
     * 手里那件东西的「选中」样式：暖金双环，跟注视高亮同一套语言。
     *
     * 之前用系统的 HoverEffectComponent 做选中反馈，出来的是一圈死白的框，
     * 跟暖金色的场景完全不对路；现在白框全部去掉，只留金环。
     */
    private fun updateHeld(scene: SortScene, now: Long) {
        val index = BreathApp.state.carried
        val entity = index?.let { scene.relicEntity(it) }
        if (entity == null) {
            heldVisual?.enabled = false
            return
        }
        val bounds = entity.getVisualBounds(root)
        if (bounds.isEmpty()) {
            heldVisual?.enabled = false
            return
        }
        val ring = heldVisual ?: createHeldVisual().also { heldVisual = it }
        val beat = (now % 1800L) / 1000f
        val swell = sin(beat * 3.4f)
        val size = (bounds.boundingSphereRadius + 0.026f) * (1f + 0.05f * swell)
        ring.components.get<TransformComponent>()?.apply {
            position = Vector3(bounds.center.x, bounds.min.y + 0.010f, bounds.center.z)
            scaleVector = Vector3(size, size, size)
        }
        heldGold.setOpacity(0.46f + 0.16f * swell)
        ring.enabled = true
    }

    private fun createVisual(): Entity {
        fun material(color: Color4) = UnlitMaterial.create().apply {
            setBaseColor(color)
            setBlendingMode(BlendingMode.TRANSPARENT)
            setDepthWrite(false)
            setApplyToneMapping(false)
            setOpacity(0f)
        }
        gold = material(Color4(1f, 0.60f, 0.22f, 1f))
        ember = material(Color4(1f, 0.37f, 0.13f, 1f))
        return Entity().apply {
            setName("BreathFocusHalo")
            addChild(Entity().apply {
                components.set(ModelComponent(MeshResource.createTorus(1f, 0.976f), gold))
            })
            addChild(Entity().apply {
                components.set(ModelComponent(MeshResource.createTorus(1.10f, 1.086f), ember))
            })
            root.addChild(this)
        }
    }

    private fun createHeldVisual(): Entity {
        heldGold = UnlitMaterial.create().apply {
            setBaseColor(Color4(1f, 0.72f, 0.34f, 1f))
            setBlendingMode(BlendingMode.TRANSPARENT)
            setDepthWrite(false)
            setApplyToneMapping(false)
            setOpacity(0f)
        }
        return Entity().apply {
            setName("BreathHeldHalo")
            addChild(Entity().apply {
                components.set(ModelComponent(MeshResource.createTorus(1f, 0.972f), heldGold))
            })
            addChild(Entity().apply {
                components.set(ModelComponent(MeshResource.createTorus(1.12f, 1.086f), heldGold))
            })
            root.addChild(this)
        }
    }
}
