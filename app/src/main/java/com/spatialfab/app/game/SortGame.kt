package com.spatialfab.app.game

enum class Phase { Idle, Sorting, Ended }

/** 四个分类箱，名字与《清空》网页版一致；下标即 [ordinal]。 */
enum class SortBox(val label: String) {
    KEEP("留下"),
    DONATE("捐赠"),
    RECYCLE("回收"),
    DISCARD("丢弃"),
}

/**
 * 《清空 · MR》整理状态。
 *
 * 核心循环与网页版同构：拿起遗物 → 放进四个分类箱之一（由玩家自己判断，不分对错），
 * 全部装完进入 [Phase.Ended]，场景把灯一盏盏关掉。
 * 没有回合倒计时——整理一件是一件，演示节奏由玩家控制。
 */
data class SortState(
    val phase: Phase = Phase.Idle,
    /** 本局已进行的秒数（浮点），结算展示用时。 */
    val elapsed: Float = 0f,
    /** 遗物总数；场景把 GLB 里的遗物全部挂上后以实际数量为准。 */
    val total: Int = TOTAL_RELICS,
    /** 正拿在手里的遗物下标；null = 空手。 */
    val carried: Int? = null,
    /** 已装箱的遗物下标集合，防重复拾取。 */
    val sortedSet: Set<Int> = emptySet(),
    /** 每个箱子的件数，下标即 [SortBox.ordinal]。 */
    val boxCounts: List<Int> = List(SortBox.values().size) { 0 },
    /** 刚装箱的 (遗物下标, 箱子下标)，供场景做落箱动画，消费后清 null。 */
    val lastSorted: Pair<Int, Int>? = null,
    val muted: Boolean = false,
) {
    val sortedCount: Int get() = sortedSet.size
    val progress: Float get() = if (total <= 0) 1f else sortedCount.toFloat() / total
    val isSorting: Boolean get() = phase == Phase.Sorting
    val isFinished: Boolean get() = phase == Phase.Ended

    companion object {
        /** 场景实际能挂上的遗物数（29 件 GLB 遗物 + 3 颗水晶），失配时以 [total] 为准。 */
        const val TOTAL_RELICS = 32
    }
}

/** 纯函数式推进，update 循环里每帧调用。 */
fun SortState.tickSort(dt: Float): SortState =
    if (phase != Phase.Sorting) this else copy(elapsed = elapsed + dt)

fun SortState.startSort(): SortState = SortState(
    phase = Phase.Sorting,
    elapsed = 0f,
    total = total,
    carried = null,
    sortedSet = emptySet(),
    boxCounts = List(SortBox.values().size) { 0 },
    lastSorted = null,
    muted = muted,
)

/** 拿起一件遗物：空手、处于整理中、且目标还没装箱才有效。 */
fun SortState.pick(index: Int): SortState {
    if (phase != Phase.Sorting) return this
    if (carried != null) return this
    if (index < 0 || index >= SortState.TOTAL_RELICS) return this
    if (sortedSet.contains(index)) return this
    return copy(carried = index)
}

internal fun SortState.putDown(): SortState =
    if (isSorting && carried != null) copy(carried = null) else this

/** 把手里的遗物放进某个分类箱；装完最后一件自动结算。 */
fun SortState.sortInto(box: Int): SortState {
    if (phase != Phase.Sorting) return this
    val item = carried ?: return this
    if (box < 0 || box >= SortBox.values().size) return this
    val next = sortedSet + item
    val counts = boxCounts.toMutableList().also { it[box] += 1 }
    return copy(
        carried = null,
        sortedSet = next,
        boxCounts = counts,
        lastSorted = item to box,
        phase = if (next.size >= total) Phase.Ended else Phase.Sorting,
    )
}

/** 静音开关：HUD 常驻入口，随状态跨容器共享。 */
fun SortState.toggleMute(): SortState = copy(muted = !muted)

/** 落箱动画/音效只应触发一次，消费后清掉事件。 */
fun SortState.consumeLastSorted(): SortState =
    if (lastSorted == null) this else copy(lastSorted = null)
