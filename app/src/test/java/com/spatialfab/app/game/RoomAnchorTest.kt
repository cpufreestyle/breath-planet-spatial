package com.spatialfab.app.game

import com.pico.spatial.sense.base.SemanticLabelType
import com.pico.spatial.sense.plane.PlaneOrientation
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [RoomAnchor] 的纯逻辑测试。
 *
 * 平面扫描本身只能真机验证（官方样例注明空间感知仅真机可用），
 * 所以这里只守住「哪一块平面能当地板」这条判定规则——
 * 写错了会导致房间被贴到天花板上或者贴在桌子上。
 */
class RoomAnchorTest {

    @Test
    fun `朝上的地板平面可用`() {
        assertTrue(
            RoomAnchor.isUsableFloor(
                SemanticLabelType.FLOOR,
                PlaneOrientation.HORIZONTAL_UPWARD,
            ),
        )
    }

    @Test
    fun `语义未知但朝上的平面也可用`() {
        // PICO 的语义识别不总能给出 FLOOR 标签，朝上的大平面照样是地板
        assertTrue(
            RoomAnchor.isUsableFloor(
                SemanticLabelType.UNKNOWN,
                PlaneOrientation.HORIZONTAL_UPWARD,
            ),
        )
    }

    @Test
    fun `天花板不能用`() {
        assertFalse(
            RoomAnchor.isUsableFloor(
                SemanticLabelType.CEILING,
                PlaneOrientation.HORIZONTAL_UPWARD,
            ),
        )
    }

    @Test
    fun `朝下的平面不能用`() {
        assertFalse(
            RoomAnchor.isUsableFloor(
                SemanticLabelType.FLOOR,
                PlaneOrientation.HORIZONTAL_DOWNWARD,
            ),
        )
    }

    @Test
    fun `桌面不能当地板`() {
        assertFalse(
            RoomAnchor.isUsableFloor(
                SemanticLabelType.TABLE,
                PlaneOrientation.HORIZONTAL_UPWARD,
            ),
        )
    }

    @Test
    fun `墙面不能当地板`() {
        assertFalse(
            RoomAnchor.isUsableFloor(
                SemanticLabelType.WALL,
                PlaneOrientation.VERTICAL,
            ),
        )
    }

    @Test
    fun `朝向未知的平面不能用`() {
        assertFalse(
            RoomAnchor.isUsableFloor(
                SemanticLabelType.FLOOR,
                PlaneOrientation.UNKNOWN_ORIENTATION,
            ),
        )
    }
}
