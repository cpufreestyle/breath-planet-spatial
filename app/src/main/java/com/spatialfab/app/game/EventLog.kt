package com.spatialfab.app.game

import android.util.Log

/**
 * 真机排查用的统一事件日志。
 *
 * 《清空 · MR》整理链路的关键事件：
 *
 *   BREATH_XR_READY    空间平台就绪 / 是否 FullSpace / SpatialView 是否交出回调
 *   BREATH_SORT_START  开始整理（遗物总数）
 *   BREATH_ITEM_LISTED 场景实际挂上的遗物数（与总数不符说明有 GLB 节点没找到）
 *   BREATH_ITEM_PICKED 一次拿起
 *   BREATH_ITEM_SORTED 一次装箱（箱子、累计数）
 *   BREATH_SORT_END    全部装完结算（用时）
 *   BREATH_SORT_REPLAY 重开
 *
 * 现场抓法: adb logcat -v threadtime | grep BREATH_
 */
object EventLog {

    private const val TAG = "BREATH_"

    /** 空间平台是否可用，以及 3D 场景是否真的挂上了。 */
    fun xrReady(
        isSpatial: Boolean,
        entities: Int,
        hasScene: Boolean,
        pointerLabel: String,
        pointerHasPose: Boolean,
        rawSample: String = "n/a",
    ) {
        Log.i(
            TAG,
            "XR_READY spatial=$isSpatial entities=$entities sceneAttached=$hasScene " +
                "input=$pointerLabel poseAvailable=$pointerHasPose raw=[$rawSample]",
        )
    }

    fun sortStart(total: Int) {
        Log.i(TAG, "SORT_START at=${System.currentTimeMillis()} total=$total")
    }

    fun sortReplay(total: Int) {
        Log.i(TAG, "SORT_REPLAY total=$total clean=true")
    }

    /** 场景实际可拾取的遗物数；少于总数说明 GLB 节点没找到或水晶载入失败。 */
    fun itemListed(count: Int) {
        Log.i(TAG, "ITEM_LISTED count=$count")
    }

    fun itemPicked(index: Int, name: String, source: String) {
        Log.i(TAG, "ITEM_PICKED index=$index name=$name source=$source")
    }

    fun itemSorted(index: Int, name: String, box: String, sorted: Int, total: Int, source: String) {
        Log.i(TAG, "ITEM_SORTED index=$index name=$name box=$box sorted=$sorted/$total source=$source")
    }

    fun sortEnd(sorted: Int, total: Int, elapsedSec: Int) {
        Log.i(TAG, "SORT_END sorted=$sorted/$total elapsedSec=$elapsedSec")
    }

    /** 清单里的遗物在房间 GLB 里没找到：名字对不上或节点结构变了。 */
    fun itemMissing(name: String) {
        Log.w(TAG, "ITEM_MISSING name=$name")
    }

    /** 输入链路异常：例如射线可用但始终没命中任何东西。 */
    fun inputAnomaly(detail: String) {
        Log.w(TAG, "INPUT_ANOMALY $detail")
    }

    /** 空间音频链路：ready=false 时应用会退回平面音效。 */
    fun spatialAudio(ready: Boolean, sources: Int, error: String? = null, via: String? = null) {
        val suffix = if (error == null) "" else " error=$error"
        val channel = if (via == null) "" else " via=$via"
        Log.i(TAG, "SPATIAL_AUDIO ready=$ready sources=$sources$channel$suffix")
    }

    /** 一次真实的空间播放：playing/duration 直接来自空间运行时的控制器状态。 */
    fun spatialPlay(name: String, playing: Boolean, durationMs: Long) {
        Log.i(TAG, "SPATIAL_PLAY name=$name playing=$playing durationMs=$durationMs")
    }

    /** 请求打开 Stage 容器的结果：allowed / not_allowed / error(code) reason。 */
    fun stageOpen(result: String) {
        Log.i(TAG, "STAGE_OPEN $result")
    }

    /** 打开第二/第三态窗口（遗物手账体积窗）——多窗口链路的现场证据。 */
    fun windowOpened(id: String) {
        Log.i(TAG, "WINDOW_OPEN id=$id")
    }

    /**
     * HUD 是否真的挂进 3D 场景。
     *
     * 现场最要紧的一条：真机 Full Space 下 planar 窗口可能不显示，
     * HUD 全靠 AttachmentPanel。这条日志证明挂载代码跑到了、实体加进场景了。
     * 如果 raw 里 hud=missing，说明 attachments.entity(HUD_ID) 返回 null —— 
     * AttachmentPanel 没生成对应实体，HUD 在真机上就是黑的。
     */
    fun hudMounted(id: String, entityFound: Boolean, position: String) {
        val state = if (entityFound) "attached" else "missing"
        Log.i(TAG, "HUD_MOUNT id=$id state=$state pos=$position")
    }

    /** Stage 内的自动一轮兜底：不依赖 planar 容器的按钮/参数逻辑。 */
    fun stageAutoRound(reason: String) {
        Log.i(TAG, "STAGE_AUTO_ROUND reason=$reason")
    }

    /** GLB 载入成功：耗时是现场最关心的数，同步载入会直接卡住首帧。 */
    fun modelLoaded(path: String, elapsedMs: Long) {
        Log.i(TAG, "MODEL_LOADED path=$path elapsedMs=$elapsedMs")
    }

    fun modelFailed(path: String, error: String) {
        Log.w(TAG, "MODEL_FAILED path=$path error=$error")
    }

    /** 模型挂上后实际遍历到的材质数量；为 0 说明树还没建完或材质不在 ModelComponent 上。 */
    fun modelMaterials(name: String, materials: Int) {
        Log.i(TAG, "MODEL_MATERIALS name=$name materials=$materials")
    }

    /**
     * 壳体透光已应用：处理了多少节点 / 材质 / 隐藏节点，当前透明度。
     *
     * nodes 明显少于预期（TRANSPARENT 36 + HIDE 8 = 44）说明 GLB 结构变了，
     * 或者房间模型没挂上——真机上先看这一条。
     */
    fun shellApplied(nodes: Int, materials: Int, hidden: Int, alpha: Float) {
        Log.i(TAG, "SHELL_APPLIED nodes=$nodes materials=$materials hidden=$hidden alpha=$alpha")
    }

    /** 壳体透明度被实时调整（真机上用广播调参）。 */
    fun shellAlpha(alpha: Float) {
        Log.i(TAG, "SHELL_ALPHA alpha=$alpha")
    }

    /** 呼吸节拍换档：每放下一件慢一档，速率是 breath_pad 相对 4 秒原速的播放速度。 */
    fun breathMetro(sorted: Int, periodSec: Float, speed: Float) {
        Log.i(
            TAG,
            "BREATH_METRO sorted=$sorted period=${"%.2f".format(periodSec)} speed=${"%.3f".format(speed)}",
        )
    }

    /** 空间感知（平面扫描）的状态。模拟器上会是 START_FAILED 或一直无地面，属正常。 */
    fun anchorState(action: String, state: String, planes: Int) {
        Log.i(TAG, "ANCHOR_STATE action=$action state=$state planes=$planes")
    }

    /** 锁定了真实地板：位置 / 朝向 / 尺寸，以及当前平面总数。 */
    fun anchorFloor(x: Float, y: Float, z: Float, yaw: Float, size: Float, planes: Int) {
        Log.i(
            TAG,
            "ANCHOR_FLOOR x=${"%.2f".format(x)} y=${"%.2f".format(y)} z=${"%.2f".format(z)} " +
                "yaw=${"%.1f".format(yaw)} size=${"%.2f".format(size)} planes=$planes",
        )
    }

    /** 房间已落到真实地板上。 */
    fun anchorApplied(x: Float, y: Float, z: Float, yaw: Float) {
        Log.i(
            TAG,
            "ANCHOR_APPLIED x=${"%.2f".format(x)} y=${"%.2f".format(y)} z=${"%.2f".format(z)} yaw=${"%.1f".format(yaw)}",
        )
    }

    /** 空间感知失败：模拟器 / 缺权限 / 设备不支持。真机上看到这条要查 manifest 权限。 */
    fun anchorFailed(reason: String) {
        Log.w(TAG, "ANCHOR_FAILED reason=$reason")
    }
}
