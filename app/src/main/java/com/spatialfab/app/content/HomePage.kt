package com.spatialfab.app.content

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator
import com.spatialfab.app.ALBUM_WINDOW_ID
import com.spatialfab.app.game.BreathApp
import com.spatialfab.app.game.EventLog
import com.spatialfab.app.game.RemoteCommands
import com.spatialfab.app.game.RayDispatch
import com.spatialfab.app.game.SpatialStage
import com.spatialfab.app.game.VirtualAim
import kotlinx.coroutines.launch

/** 带上这个 extra 启动 = 开舞台后自动跑完整一轮整理（开始 → 拿起 → 装箱 → 结算）。 */
const val EXTRA_AUTO_ROUND = "breath_auto_round"

/** 带上这个 extra 启动 = 房间就绪后把灯光整体调亮 N 倍（--ef breath_light 2），首帧即生效。 */
const val EXTRA_LIGHT = "breath_light"

/**
 * 带上这个 extra 启动 = 墙透明度（--ef breath_shell_alpha 0.2，0..1）。
 * 1 = 完全不透明（原始的"不透明盒子"），0 = 全透明。
 */
const val EXTRA_SHELL_ALPHA = "breath_shell_alpha"

/** 带上这个 extra 启动 = 直接打开遗物手账体积窗（多窗口取证用）。 */
const val EXTRA_OPEN_ALBUM = "breath_open_album"

/**
 * planar 容器里的 HUD：显示 + 瞄准盘 + 自动化入口。
 *
 * 3D 场景在 [BreathSpace]（DefaultStage），状态走 [BreathApp] 单例。
 * planar 窗口在模拟器上还有副产物：它是应用的帧管线起搏器——SPR 冻结时
 * Stage 的帧回调会停，planar 窗口活着 Choreographer 就持续驱动两棵树的 update。
 */
@Composable
fun HomePage(launchArgs: Bundle?) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val navigator = LocalSpatialNavigator.current
    val enterSpace: (() -> Unit)? = if (SpatialStage.alive) null else {
        { scope.launch { SpatialStage.open(context, launchArgs) } }
    }
    // 多窗口入口：打开遗物手账体积窗（独立 Activity，只读 BreathApp 单例）
    val openAlbum = {
        navigator.openWindowContainer(id = ALBUM_WINDOW_ID, tag = null, bundle = null)
        EventLog.windowOpened(ALBUM_WINDOW_ID)
        Unit
    }
    // 自动化取证：启动参数直接打开手账（广播在 FullSpace 下 planar 接收器可能已销毁）
    LaunchedEffect(Unit) {
        EventLog.windowOpened("HomePage_composed")
        if (launchArgs?.getBoolean(EXTRA_OPEN_ALBUM, false) == true) {
            openAlbum()
        }
    }
    // adb 遥控打开手账：navigator 是 CompositionLocal，只能在这里读
    DisposableEffect(context, openAlbum) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, intent: Intent) {
                if (intent.action == RemoteCommands.ACTION_ALBUM) openAlbum()
            }
        }
        context.registerReceiver(
            receiver,
            IntentFilter(RemoteCommands.ACTION_ALBUM),
            Context.RECEIVER_EXPORTED,
        )
        onDispose { context.unregisterReceiver(receiver) }
    }
    DisposableEffect(Unit) {
        // 只回收平面音效；空间音频的生命周期跟着 Stage（BreathSpace）走
        onDispose { BreathApp.audio.release() }
    }

    PicoTheme {
        BreathGameScreen(
            state = BreathApp.state,
            onStart = { BreathApp.start() },
            onToggleMute = { BreathApp.toggleMute() },
            // 确认：优先对 VirtualAim 射线做 rayCast（模拟器可玩的真实拾取链路），
            // 场景还没准备好（scene/ray 为 null 或 root 失效）时退回自动拿
            onPointerTap = {
                val scene = BreathApp.scene
                val ray = VirtualAim.ray
                if (scene == null || ray == null || !RayDispatch.fire(scene, ray)) {
                    BreathApp.confirm("hud_tap")
                }
            },
            onAimTurn = { dyaw, dpitch -> VirtualAim.turn(dyaw, dpitch) },
            audioMode = if (BreathApp.spatial?.ready == true) "空间音频" else "平面音效",
            stageResult = SpatialStage.lastResult,
            onEnterSpace = enterSpace,
            onOpenAlbum = openAlbum,
        )
    }
}
