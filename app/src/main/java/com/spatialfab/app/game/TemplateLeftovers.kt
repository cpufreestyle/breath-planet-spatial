package com.spatialfab.app.game

/**
 * 建模工具在场景根节点留下的默认体——与作品内容无关，必须隐藏。
 *
 * room.glb 的场景根节点里混着一个 Blender 默认立方体 `Cube`：2×2×2 米、浅灰、无贴图。
 * 它不在 `room` 子树里，所以 [RoomShell] 的壳体透光改造覆盖不到它；它也不属于任何
 * `furniture:` / `item:` 节点，于是既没有被改造、也没有被纳入碰撞体，
 * 只会作为一整块灰白方板压在真实地板上，还挡住收纳箱。
 */
internal object TemplateLeftovers {
    val NODES: Set<String> = setOf("Cube")
}
