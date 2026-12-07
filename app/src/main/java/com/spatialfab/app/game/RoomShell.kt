package com.spatialfab.app.game

import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.Material
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.resource.PhysicallyBasedMaterial
import com.pico.spatial.core.ecs.resource.UnlitMaterial

/**
 * 房间壳体透光——把《清空 · MR》的虚拟房间从「不透明盒子」变成「嵌在真房间里的房间」。
 *
 * ## 为什么必须改
 *
 * room.glb 的墙板 / 天花板 / 门窗框全是 OPAQUE。原模型会遮住窗口之外的真实房间——
 * 那和纯 VR 没有区别，"为什么必须是 MR"这个问题会被评委当场问住。
 *
 * ## 改法
 *
 * 壳体节点的材质改成 `BlendingMode.TRANSPARENT` + 可调 opacity，真房间就从墙后透进来。
 * 零厚度的窗外景片与墙上的平面挂画直接隐藏（墙透明后它们若还在，就是"悬在真实房间里的画"；
 * 而这扇旧窗户本该通向的是你家真房间，不该挂一张假的室外布景）。
 * 从窗顶延伸到地板以下的三片烘焙光束也隐藏，不随壳体恢复。
 * 地板 / 里屋地面同样改半透明：它们是一整块没贴图的灰板，不透明的话会把玩家
 * 真实的地板整片盖住，"嵌在真房间里"就变成了"盖住真房间"。地毯与小摆件保持原样。
 *
 * 节点分组由 `scripts/glb_shell_groups.py` 从 room.glb 推导，见 [RoomShellNodes]。
 */
class RoomShell {

    /** 墙 / 天花板透明度：0 = 完全不透明，1 = 完全透明。 */
    @Volatile
    var alpha: Float = DEFAULT_ALPHA
        private set

    private val transparentMaterials = ArrayList<Material>()
    private val hiddenEntities = ArrayList<Entity>()

    /**
     * 扫一遍房间树并处理壳体节点。
     *
     * @param root 房间模型根实体（通常是 [SortScene] 里挂 GLB 的那个 holder）
     * @param alpha 壳体透明度 0..1
     * @return 被处理的节点数（GLB 结构变了会变少，日志里能看出来）
     */
    fun apply(root: Entity, alpha: Float): Int {
        this.alpha = clamp(alpha)
        transparentMaterials.clear()
        hiddenEntities.clear()

        var touched = 0
        var bakedBeams = 0
        walk(root) { entity ->
            val name = entity.getName()
            when {
                name in RoomShellNodes.TRANSPARENT -> {
                    val materials = entity.components.get<ModelComponent>()?.materials
                    if (materials != null) {
                        for (m in materials) {
                            applyTransparent(m)
                            transparentMaterials.add(m)
                        }
                        touched++
                    }
                }
                name in RoomShellNodes.HIDE -> {
                    entity.enabled = false
                    hiddenEntities.add(entity)
                    touched++
                }
                name in RoomShellNodes.BAKED_BEAMS -> {
                    entity.enabled = false
                    bakedBeams++
                    touched++
                }
            }
        }
        EventLog.shellApplied(
            nodes = touched,
            materials = transparentMaterials.size,
            hidden = hiddenEntities.size + bakedBeams,
            alpha = this.alpha,
        )
        return touched
    }

    /**
     * 只改透明度，不重新扫描——真机上用广播实时调，一秒见效，不用重打包。
     * 写下来的是呼吸起伏的基准，节拍每帧在它上下浮动，不会把基准冲掉。
     */
    fun setAlpha(value: Float) {
        alpha = clamp(value)
        for (m in transparentMaterials) applyTransparent(m)
        EventLog.shellAlpha(alpha)
    }

    /**
     * 呼吸节拍用：在 [alpha] 基准上加一个小偏移，不改基准、不打日志。
     * 呼气落点传 0，墙回到广播设定的透明度。
     */
    fun pulseAroundBase(delta: Float) {
        if (transparentMaterials.isEmpty()) return
        val v = clamp(alpha + delta)
        for (m in transparentMaterials) setOpacity(m, v)
    }

    /** 恢复不透明（真机上做 A/B 对照用）。 */
    fun restore() {
        alpha = 1f
        for (m in transparentMaterials) {
            setOpacity(m, 1f)
            setBlending(m, BlendingMode.OPAQUE)
            setDepthWrite(m, true)
        }
        for (e in hiddenEntities) e.enabled = true
        EventLog.shellAlpha(alpha)
    }

    private fun applyTransparent(m: Material) {
        setOpacity(m, alpha)
        setBlending(m, BlendingMode.TRANSPARENT)
        // 墙是从屋里往外看的实体盒子，双面渲染才不会只在某些角度"消失"
        setCulling(m, MaterialCullingMode.NONE)
        // 半透明表面不写深度，墙后的真房间才能正确透出来
        setDepthWrite(m, false)
    }

    private fun setOpacity(m: Material, v: Float) {
        when (m) {
            is PhysicallyBasedMaterial -> m.setOpacity(v)
            is UnlitMaterial -> m.setOpacity(v)
        }
    }

    private fun setBlending(m: Material, mode: BlendingMode) {
        when (m) {
            is PhysicallyBasedMaterial -> m.setBlendingMode(mode)
            is UnlitMaterial -> m.setBlendingMode(mode)
        }
    }

    private fun setCulling(m: Material, mode: MaterialCullingMode) {
        when (m) {
            is PhysicallyBasedMaterial -> m.setCullingMode(mode)
            is UnlitMaterial -> m.setCullingMode(mode)
        }
    }

    private fun setDepthWrite(m: Material, on: Boolean) {
        when (m) {
            is PhysicallyBasedMaterial -> m.setDepthWrite(on)
            is UnlitMaterial -> m.setDepthWrite(on)
        }
    }

    private fun walk(entity: Entity, action: (Entity) -> Unit) {
        action(entity)
        for (child in entity.getChildren()) walk(child, action)
    }

    companion object {
        /**
         * 默认透明度。
         *
         * 0.28 的取法：墙要"看得出是墙"（有花纹、有踢脚线、有门框），但要能一眼看穿到
         * 你家的真房间。0.2~0.35 是可用区间，真机上用广播实时微调，见 [RemoteCommands]。
         */
        const val DEFAULT_ALPHA = 0.28f

        /** 透明度钳制到 0..1。 */
        fun clamp(v: Float): Float = v.coerceIn(0f, 1f)
    }
}
