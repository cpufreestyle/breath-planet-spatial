package com.spatialfab.app.game

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.util.Log
import com.pico.spatial.core.ecs.simulation.CollisionCastHitMode
import com.pico.spatial.core.ecs.simulation.CollisionCastHitResults
import com.pico.spatial.core.ecs.simulation.CollisionGroup
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * adb broadcast 遥控：Windows 模拟器上 `input tap` 进不了空间浮动窗口（点 HUD 无效），
 * 也没有 pico-cli 能注入真实眼手位姿，所以用广播代替：
 *  - STAGE/START/MUTE/STEP 是"点按钮"级别；
 *  - AIM/TAP/SCAN 是"虚拟头显"——AIM 设 yaw/pitch 等效转头，TAP 等效捏合，
 *    走 rayCast 链路（source=ray），SCAN 打印每件遗物/箱子的方位角。
 *
 * am broadcast -a com.spatialfab.app.STAGE                     # 打开 3D 舞台
 * am broadcast -a com.spatialfab.app.START                     # 开始一轮
 * am broadcast -a com.spatialfab.app.STEP                      # 交替「拿起 → 装箱」一次
 * am broadcast -a com.spatialfab.app.MUTE                      # 切静音
 * am broadcast -a com.spatialfab.app.SCAN                      # logcat 打印 AIM_SCAN 方位角
 * am broadcast -a com.spatialfab.app.AIM --ef yaw -5 --ef pitch -10
 * am broadcast -a com.spatialfab.app.TAP                       # 对准的东西拿起/装箱
 * am broadcast -a com.spatialfab.app.LIGHT --ef boost 2        # 灯光整体调亮 N 倍
 * am broadcast -a com.spatialfab.app.ALBUM                     # 打开遗物手账体积窗（多窗口）
 * am broadcast -a com.spatialfab.app.SHELL --ef alpha 0.2     # 墙透明度 0..1（1=全不透明）
 * am broadcast -a com.spatialfab.app.SHELL --ez restore true  # 恢复不透明，做 A/B 对照
 * am broadcast -a com.spatialfab.app.ANCHOR                    # 打印地面锚定状态
 * am broadcast -a com.spatialfab.app.ANCHOR --ez rescan true  # 重启平面扫描
 * am broadcast -a com.spatialfab.app.ANCHOR --ez reset true   # 房间放回原点（A/B 对照）
 */
object RemoteCommands {
    const val ACTION_STAGE = "com.spatialfab.app.STAGE"
    const val ACTION_START = "com.spatialfab.app.START"
    const val ACTION_STEP = "com.spatialfab.app.STEP"
    const val ACTION_MUTE = "com.spatialfab.app.MUTE"
    const val ACTION_SCAN = "com.spatialfab.app.SCAN"
    const val ACTION_AIM = "com.spatialfab.app.AIM"
    const val ACTION_TAP = "com.spatialfab.app.TAP"
    const val ACTION_LIGHT = "com.spatialfab.app.LIGHT"
    const val ACTION_ALBUM = "com.spatialfab.app.ALBUM"
    const val ACTION_SHELL = "com.spatialfab.app.SHELL"
    const val ACTION_ANCHOR = "com.spatialfab.app.ANCHOR"
    private const val ACTION_MR = "com.spatialfab.app.MR"

    private val mainScope = CoroutineScope(Dispatchers.Main.immediate)

    fun register(context: Context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, intent: Intent) {
                when (intent.action) {
                    ACTION_STAGE -> if (!SpatialStage.alive) mainScope.launch { SpatialStage.open(ctx) }
                    ACTION_START -> BreathApp.start()
                    ACTION_MR -> if ((ctx.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
                        BreathApp.setMrMode(intent.getBooleanExtra("enabled", true))
                    }
                    ACTION_STEP -> BreathApp.confirm("remote_step")
                    ACTION_MUTE -> BreathApp.toggleMute()
                    ACTION_SCAN -> BreathApp.scene?.aimScan()?.forEach { Log.i("BREATH_", it) }
                    ACTION_AIM -> {
                        VirtualAim.aim(
                            intent.getFloatExtra("yaw", 0f).toDouble(),
                            intent.getFloatExtra("pitch", 0f).toDouble(),
                        )
                        Log.i("BREATH_", "REMOTE aim yaw=${intent.getFloatExtra("yaw", 0f)} pitch=${intent.getFloatExtra("pitch", 0f)}")
                    }
                    ACTION_TAP -> {
                        val scene = BreathApp.scene
                        val ray = VirtualAim.ray
                        if (scene == null || ray == null) {
                            VirtualAim.requestTap()
                            Log.i("BREATH_", "REMOTE tap queued (scene/ray not ready)")
                        } else if (!RayDispatch.fire(scene, ray)) {
                            VirtualAim.requestTap()
                        }
                    }
                    ACTION_LIGHT -> {
                        val boost = intent.getFloatExtra("boost", 2f)
                        BreathApp.scene?.setLightBoost(boost)
                        Log.i("BREATH_", "REMOTE light boost=$boost scene=${BreathApp.scene != null}")
                    }
                    ACTION_SHELL -> {
                        // 墙透明度实时调：真机窗口只有 7 天，现场调比重编译值钱
                        val scene = BreathApp.scene
                        if (scene == null) {
                            Log.i("BREATH_", "REMOTE shell ignored (scene not ready)")
                        } else if (intent.getBooleanExtra("restore", false)) {
                            scene.shell.restore()
                        } else {
                            val alpha = intent.getFloatExtra("alpha", RoomShell.DEFAULT_ALPHA)
                            scene.shell.setAlpha(alpha)
                        }
                    }
                    ACTION_ANCHOR -> {
                        // 地面锚定：真机上现场看扫描状态 / 重扫 / 复位，做 A/B 对照
                        val scene = BreathApp.scene
                        if (scene == null) {
                            Log.i("BREATH_", "REMOTE anchor ignored (scene not ready)")
                        } else if (intent.getBooleanExtra("reset", false)) {
                            scene.resetAnchor()
                            Log.i("BREATH_", "REMOTE anchor reset to origin")
                        } else if (intent.getBooleanExtra("rescan", false)) {
                            scene.rescanAnchors()
                            Log.i("BREATH_", "REMOTE anchor rescan requested")
                        } else {
                            val f = scene.anchor.floor
                            Log.i(
                                "BREATH_",
                                "REMOTE anchor state=${scene.anchor.trackingState} anchored=${scene.anchoredToFloor} " +
                                    "floor=${f?.position?.x},${f?.position?.y},${f?.position?.z} " +
                                    "yaw=${f?.yawDegrees} size=${f?.sizeMeters}",
                            )
                        }
                    }
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(ACTION_STAGE)
            addAction(ACTION_START)
            addAction(ACTION_STEP)
            addAction(ACTION_MUTE)
            addAction(ACTION_SCAN)
            addAction(ACTION_AIM)
            addAction(ACTION_TAP)
            addAction(ACTION_LIGHT)
            addAction(ACTION_SHELL)
            addAction(ACTION_ANCHOR)
            addAction(ACTION_MR)
        }
        context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
    }
}

/**
 * 虚拟 AIM/TAP 的射线拾取分发；真机手势确认以系统空间点击为准。
 * 模拟器的 SpatialView update 会被运行时间歇性停摆（帧回调停掉、广播收不到消费），
 * 所以广播 TAP 在接收器线程直接查询，不等帧循环；update 只兜底消费残余 tap。
 */
object RayDispatch {
    private const val MAX_DISTANCE = 10f
    private val collisionGroup = CollisionGroup(CollisionGroup.COLLISION_GROUP_DEFAULT)

    private fun cast(scene: SortScene, ray: AimRay) = scene.root.scene?.rayCast(
        ray.position,
        ray.direction,
        MAX_DISTANCE,
        CollisionCastHitMode.ALL,
        collisionGroup,
        scene.root,
    )

    private fun selectHit(scene: SortScene, hits: CollisionCastHitResults) = hits.results.asSequence()
        .filter { scene.canSelect(it.entity, BreathApp.state) }
        .minByOrNull { it.distance }

    internal fun focusTarget(scene: SortScene, ray: AimRay) =
        cast(scene, ray)?.let { selectHit(scene, it) }?.entity

    fun fire(scene: SortScene, ray: AimRay): Boolean {
        val hits = try {
            cast(scene, ray) ?: return false
        } catch (t: Throwable) {
            EventLog.inputAnomaly("rayCast threw: $t")
            return true
        }
        Log.i(
            "BREATH_",
            "RAY_FIRED from=(${ray.position.x},${ray.position.y},${ray.position.z}) " +
                "dir=(${ray.direction.x},${ray.direction.y},${ray.direction.z}) hits=${hits.results.size}",
        )
        val hit = selectHit(scene, hits)
        when {
            hit == null -> EventLog.inputAnomaly("rayCast found no selectable target")
            scene.relicIndexAt(hit.entity) >= 0 -> {
                if (BreathApp.pick(scene.relicIndexAt(hit.entity), "ray")) {
                    scene.updateCarry(ray.position + ray.direction * 0.5f)
                }
            }
            else -> {
                if (BreathApp.sortInto(scene.boxIndexAt(hit.entity), "ray")) scene.settleDropInstant()
            }
        }
        return true
    }
}
