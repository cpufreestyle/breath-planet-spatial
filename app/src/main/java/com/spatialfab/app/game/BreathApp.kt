package com.spatialfab.app.game

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * 跨容器共享的整理状态（HUD 在 planar 窗口，3D 场景在 Stage，两棵 Compose 树共用这份单例）。
 *
 * [scene] 由 [com.spatialfab.app.content.BreathSpace] 在建场景后 bind，
 * 拿起/落箱的场景侧动作（搬运、落箱动画）从这里直接驱动。
 */
object BreathApp {
    var state by mutableStateOf(SortState())
        private set

    /**
     * 每件遗物的去向：下标 → [SortBox.ordinal]。
     *
     * 故意放在进程级单例而不是 [SortState]：手账体积窗是独立 Activity，
     * 只读这份真相源即可列出「他的衬衫 → 留下」，不需要另一个容器里的场景对象。
     * 纯函数状态机保持原样，9 个单测不受影响。
     */
    private var placementMap by mutableStateOf<Map<Int, Int>>(emptyMap())
    val placements: Map<Int, Int> get() = placementMap

    /** Stage 里的空间音频；planar 容器下为 null，音效退回 [audio]。 */
    var spatial by mutableStateOf<SpatialAudioBus?>(null)
        private set

    val audio = AudioBus()

    var scene: SortScene? = null
        private set

    /** 呼吸节拍。只在回合进行时推进，不写入 [SortState]。 */
    private val breath = BreathMetronome()
    private val search = MrSearch()
    var mrMode by mutableStateOf(false)
        private set
    var mrSurface by mutableStateOf<String?>(null)
        private set
    internal var foundMrTarget by mutableStateOf<Int?>(null)
        private set

    internal fun setMrMode(enabled: Boolean) {
        val target = scene ?: return
        if (target.relicCount() == 0 || state.isSorting || mrMode == enabled) return
        mrMode = enabled
        mrSurface = target.setMrMode(enabled)
        update(SortState(total = state.total, muted = state.muted))
        placementMap = emptyMap()
        target.syncInteraction(state)
        android.util.Log.i("BREATH_", "MR_MODE enabled=$enabled table=$mrSurface")
    }

    internal fun observeMrFocus(index: Int) {
        if (!mrMode || state.carried != null || !search.markFound(index)) return
        foundMrTarget = index
        spatial?.stopSearchCue()
        android.util.Log.i("BREATH_", "MR_FOUND target=$index")
    }

    private fun selectMrTarget(index: Int?) {
        spatial?.stopSearchCue()
        foundMrTarget = null
        search.select(index)
        scene?.showMrTarget(index)
        if (index != null) android.util.Log.i("BREATH_", "MR_TARGET target=$index sorted=${state.sortedCount}")
    }

    /** Stage 销毁时置 null，避免残留引用持有已销毁的实体。 */
    fun bindScene(target: SortScene?) {
        scene = target
        mrMode = false
        mrSurface = null
        search.select(null)
        foundMrTarget = null
        target?.let { update(state.copy(total = it.relicCount())) }
    }

    /** 场景实际挂上的遗物数可能与清单失配（GLB 节点缺失、水晶失败），以场景为准。 */
    fun syncTotal(count: Int) {
        if (state.total != count) update(state.copy(total = count))
        scene?.syncInteraction(state)
    }

    fun bindSpatial(bus: SpatialAudioBus) {
        bus.muted = state.muted
        spatial = bus
    }

    fun unbindSpatial() {
        spatial?.release()
        spatial = null
    }

    private fun update(next: SortState) {
        val before = state
        state = next
        audio.muted = next.muted
        spatial?.muted = next.muted
        logTransition(before, next)
    }

    fun tick(dt: Float) {
        update(state.tickSort(dt))
        driveBreath(dt)
    }

    fun start() {
        // 房间 GLB 还没挂上时遗物数为 0：先不进回合，避免 0/0 空转（模拟器上解析要几十秒）
        if ((scene?.relicCount() ?: 0) == 0) return
        val fresh = state.startSort()
        update(fresh)
        placementMap = emptyMap()
        if (mrMode) {
            mrSurface = scene?.setMrMode(true)
            selectMrTarget(null)
            selectMrTarget(scene?.nextUnsorted(fresh.sortedSet))
        } else scene?.reset()
        scene?.syncInteraction(state)
        breath.reset()
        spatial?.startPad()
        if (spatial?.playRoundStart() != true) audio.playRoundStart()
    }

    fun toggleMute() {
        update(state.toggleMute())
        if (state.muted) spatial?.stopSearchCue()
    }

    /** 拿起一件遗物。场景侧的搬运在 [SortScene.onCarried] 里跟随射线/锚点。 */
    fun pick(index: Int, source: String): Boolean {
        if (mrMode && (search.target != index || !search.found)) return false
        val entity = scene?.relicEntity(index) ?: return false
        val next = state.pick(index)
        if (next.carried == state.carried && next.phase == state.phase) return false
        update(next)
        scene?.onCarried(index)
        scene?.syncInteraction(state)
        if (spatial?.playPick(entity) != true) audio.playPick()
        EventLog.itemPicked(index = index, name = scene?.relicName(index) ?: "?", source = source)
        return true
    }

    /** 自动模式用：拿起第一件还没装箱的遗物。 */
    fun pickFirstUnsorted(source: String): Boolean {
        for (i in 0 until SortState.TOTAL_RELICS) {
            if (!state.sortedSet.contains(i) && state.carried == null && pick(i, source)) return true
        }
        return false
    }

    /** 把手里的遗物放进某个分类箱。 */
    fun sortInto(box: Int, source: String): Boolean {
        val item = state.carried ?: return false
        val next = state.sortInto(box)
        if (next.lastSorted == state.lastSorted) return false
        update(next)
        placementMap = placementMap + (item to box)
        if (spatial?.playSort(box) != true) audio.playSort()
        EventLog.itemSorted(
            index = item,
            name = scene?.relicName(item) ?: "?",
            box = SortBox.values()[box].label,
            sorted = next.sortedCount,
            total = next.total,
            source = source,
        )
        scene?.dropInto(item, box)
        if (mrMode) selectMrTarget(if (next.isSorting) scene?.nextUnsorted(next.sortedSet) else null)
        scene?.syncInteraction(state)
        // 空间随进度变暗：让 32 次装箱每一次都有环境反馈，而不是只在结尾突变
        scene?.applyProgress(next.sortedCount, next.total)
        // 底噪同步退场：屋子越空越安静，声音和光走同一个节奏
        spatial?.setRoomToneLevel(next.sortedCount, next.total)
        return true
    }

    fun putDown(source: String): Boolean {
        val index = state.carried ?: return false
        val next = state.putDown()
        if (next === state || scene?.putDown(index) != true) return false
        update(next)
        scene?.syncInteraction(next)
        android.util.Log.i("BREATH_", "ITEM_PUT_DOWN index=$index source=$source")
        return true
    }

    /** HUD / 测试入口的一次「确认」：空手=拿下一件，手里有=放进轮换的箱子。 */
    fun confirm(source: String) {
        when (state.phase) {
            Phase.Idle, Phase.Ended -> start()
            Phase.Sorting ->
                if (state.carried == null) {
                    if (!pickFirstUnsorted(source)) {
                        EventLog.inputAnomaly("confirm in Sorting found no unsorted relic")
                    }
                } else {
                    sortInto(state.sortedCount % SortBox.values().size, source)
                }
        }
    }

    /**
     * 回合中的呼吸。件数来自已经算完的状态，这里只驱动光、墙和 breath_pad 速率。
     * 不在整理中就回到基准，自动一轮的确认节奏不受影响。
     */
    private fun driveBreath(dt: Float) {
        if (state.phase != Phase.Sorting) {
            if (breath.active) {
                breath.reset()
                scene?.releaseBreath()
            }
            return
        }
        if (breath.noteSorted(state.sortedCount)) {
            val speed = breath.playbackSpeed()
            spatial?.setPadSpeed(speed)
            EventLog.breathMetro(breath.sorted, breath.periodSec(), speed)
        }
        val lift = breath.advance(dt)
        spatial?.updatePadSpeed(dt)
        if (mrMode && state.carried == null) {
            search.cue(breath.beganCycle, state.muted)?.let { spatial?.playSearchCue(it) }
        }
        scene?.applyBreath(
            envLift = BreathMetronome.envLift(breath.sorted, lift),
            alphaLift = BreathMetronome.alphaLift(breath.sorted, lift),
        )
    }

    private fun logTransition(before: SortState, after: SortState) {
        if (before.phase == after.phase) return
        when {
            after.phase == Phase.Sorting && before.phase == Phase.Idle ->
                EventLog.sortStart(after.total)
            after.phase == Phase.Sorting && before.phase == Phase.Ended ->
                EventLog.sortReplay(after.total)
            after.phase == Phase.Ended -> {
                EventLog.sortEnd(
                    sorted = after.sortedCount,
                    total = after.total,
                    elapsedSec = after.elapsed.toInt(),
                )
                scene?.startEnding()
                spatial?.stopPad()
                if (spatial?.playRoundEnd() != true) audio.playRoundEnd()
            }
            else -> {}
        }
    }
}
