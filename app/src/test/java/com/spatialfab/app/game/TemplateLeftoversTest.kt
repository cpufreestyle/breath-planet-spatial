package com.spatialfab.app.game

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TemplateLeftoversTest {
    @Test
    fun blender_default_cube_is_hidden() {
        // room.glb 根节点里的 Blender 默认立方体：2×2×2 米浅灰方板，
        // 会盖住真实地板。必须列入隐藏名单。
        assertTrue("默认立方体必须隐藏", "Cube" in TemplateLeftovers.NODES)
    }

    @Test
    fun room_nodes_are_never_treated_as_leftovers() {
        // 壳体分组里的节点是作品内容，不能被"隐藏默认体"误伤
        val overlap = TemplateLeftovers.NODES.intersect(RoomShellNodes.SHELL + RoomShellNodes.OPAQUE)
        assertTrue("默认体名单不能与房间节点重叠: $overlap", overlap.isEmpty())
    }

    @Test
    fun leftovers_are_not_relic_or_furniture() {
        val all = TemplateLeftovers.NODES
        assertFalse("不应包含 item: 节点", all.any { it.startsWith("item:") })
        assertFalse("不应包含 furniture: 节点", all.any { it.startsWith("furniture:") })
    }
}
