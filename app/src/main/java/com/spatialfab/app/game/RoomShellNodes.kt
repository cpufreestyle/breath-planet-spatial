package com.spatialfab.app.game

/**
 * 房间壳体的节点分组——由 `scripts/glb_shell_groups.py` 从 `room.glb` 推导生成，**勿手改**。
 *
 * 生成命令：`python scripts/glb_shell_groups.py --write`
 * 校验命令：`python scripts/glb_shell_groups.py --check`
 *
 * 为什么要分组：room.glb 里墙板 / 天花板 / 窗框 / 踢脚线 / 窗外景片 与挂在墙上的
 * 小摆件都在 `room` 节点下。壳体透光改造只让「壳体」半透明，小摆件必须保持不透明，
 * 否则那些小物件会变成一团鬼影。
 *
 * - TRANSPARENT：墙体系 + 天花板 + 门窗框 → 改半透明，真房间从墙后透进来
 * - HIDE：窗外景片、墙上的平面挂画 → 隐藏，避免透视中出现悬浮的布景片。
 * - BAKED_BEAMS：三片烘焙光束 → 始终隐藏，改用窗边实时布光。
 * - OPAQUE：地毯 / 墙上的小摆件 → 不动
 */
internal object RoomShellNodes {

    /** 墙体系 + 天花板 + 门窗框 + 地板——要改半透明。 */
    val TRANSPARENT: Set<String> = setOf(
        "Mesh_1", "Mesh_10", "Mesh_11", "Mesh_12", "Mesh_13",
        "Mesh_14", "Mesh_15", "Mesh_16", "Mesh_17", "Mesh_18",
        "Mesh_19", "Mesh_2", "Mesh_20", "Mesh_21", "Mesh_23",
        "Mesh_24", "Mesh_25", "Mesh_26", "Mesh_27", "Mesh_28",
        "Mesh_29", "Mesh_3", "Mesh_30", "Mesh_31", "Mesh_32",
        "Mesh_33", "Mesh_34", "Mesh_35", "Mesh_4", "Mesh_40",
        "Mesh_41", "Mesh_42", "Mesh_5", "Mesh_6", "Mesh_7",
        "Mesh_8", "Mesh_9", "floor",
    )

    /** 零厚度平面装饰。 */
    val HIDE: Set<String> = setOf(
        "Mesh_36", "Mesh_37", "Mesh_38", "Mesh_39", "Mesh_43",
        "Mesh_44", "Mesh_45", "Mesh_46",
    )

    /** 从窗边穿到地板以下的旧光束片。 */
    val BAKED_BEAMS: Set<String> = setOf(
        "Mesh_55", "Mesh_56", "Mesh_57",
    )

    /** 保持不透明。 */
    val OPAQUE: Set<String> = setOf(
        "Mesh_22", "Mesh_47", "Mesh_48", "Mesh_49", "Mesh_50",
        "Mesh_51", "Mesh_52", "rug",
    )

    /** 全部需要处理的壳体节点。 */
    val SHELL: Set<String> = TRANSPARENT + HIDE + BAKED_BEAMS
}
