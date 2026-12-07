package com.spatialfab.app.content

import android.util.Log
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.PhysicallyBasedMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.ui.foundation.content.SpatialView

/**
 * 最小复现：SpatialView 的 ECS 变更能否反映到画面。
 *
 * 完全照官方文档 `document/spatial-sdk/add-3d-content` 的 SpatialView 示例写：
 * `initial` 里 `content.addEntity`，`update` 里改 `TransformComponent`。
 * 没有任何本项目业务代码（无 GLB、无音频、无状态机、无容器冲突）。
 *
 * 画面构成：
 *  - 左侧方块：静止，作为参照物（如果它也没了，说明整个场景都没渲染）
 *  - 右侧方块：每帧左右摆动 + 自转，肉眼即可判断画面是否在更新
 *
 * 判定标准：
 *  - 右侧方块在动 → SpatialView 正常，之前的冻帧是本项目的问题
 *  - 两个方块都不动 → SpatialView 在本机模拟器上不提交新帧，与业务代码无关
 *
 * 日志 tag `MINIMAL_`，每 60 次 update 打一次位置。
 */
@Composable
fun MinimalSpatialTest() {
    // 官方约定：update 只在 SpatialView 内部 Compose state 变化时调用。
    // 这里复用同一个心跳写法，保证回调持续（不给 SDK 的调度方式留口实）。
    var pulse by remember { mutableFloatStateOf(0f) }
    val mover = remember { arrayOfNulls<Entity>(1) }
    val frame = remember { intArrayOf(0) }

    SpatialView(
        modifier = Modifier.fillMaxSize(),
        initial = { content, _ ->
            val matStill = PhysicallyBasedMaterial.create().apply {
                setBaseColor(Color4(0.95f, 0.35f, 0.30f, 1f))
                setEmissiveColor(Color4(0.30f, 0.10f, 0.08f, 1f))
                setRoughness(0.5f)
                setMetallic(0f)
            }
            val matMover = PhysicallyBasedMaterial.create().apply {
                setBaseColor(Color4(0.30f, 0.85f, 0.95f, 1f))
                setEmissiveColor(Color4(0.10f, 0.30f, 0.35f, 1f))
                setRoughness(0.5f)
                setMetallic(0f)
            }

            val still = Entity().apply {
                setName("MinimalStill")
                // 坐标必须用 SpatialView 自己的量级（官方样例 0.3 / 0.38），
                // 不是米制：放 z=-1 会被整个 cull 掉，画面只剩环境。
                components.set(TransformComponent().apply { position = Vector3(-0.15f, 0f, -0.3f) })
                components.set(ModelComponent(MeshResource.createBox(Vector3(0.08f, 0.08f, 0.08f), 0.01f), matStill))
            }
            content.addEntity(still)

            val moving = Entity().apply {
                setName("MinimalMover")
                components.set(TransformComponent().apply { position = Vector3(0.15f, 0f, -0.3f) })
                components.set(ModelComponent(MeshResource.createBox(Vector3(0.08f, 0.08f, 0.08f), 0.01f), matMover))
            }
            content.addEntity(moving)
            mover[0] = moving

            Log.i("MINIMAL_", "INIT still=(-0.15,0,-0.3) mover=(0.15,0,-0.3) scale=view-units")
        },
        update = { _, _ ->
            pulse += 1f
            val f = frame[0]++
            mover[0]?.components?.get<TransformComponent>()?.let { t ->
                // 左右摆动（±0.15，视图量级）+ 自转：正对画面也一眼看得出在动
                val x = 0.15f * kotlin.math.sin(f * 0.05f)
                t.position = Vector3(x, 0f, -0.3f)
                t.setEulerAngles(EulerAngles(0f, f * 0.05f, 0f))
            }
            if (f % 60 == 0) {
                Log.i("MINIMAL_", "TICK frame=$f moverX=${0.15f * kotlin.math.sin(f * 0.05f)}")
            }
        },
    )
}
