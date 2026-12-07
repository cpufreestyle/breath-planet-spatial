package com.spatialfab.app

import android.app.Activity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.foundation.dsl.DefaultStage
import com.pico.spatial.ui.foundation.dsl.Form
import com.pico.spatial.ui.foundation.dsl.SpatialAppScope
import com.pico.spatial.ui.foundation.dsl.WindowContainer
import com.pico.spatial.ui.foundation.dsl.WindowContainerSize
import com.pico.spatial.ui.foundation.dsl.WorldScale
import com.pico.spatial.ui.platform.resize.ContainerResizeType
import com.spatialfab.app.content.BreathSpace
import com.spatialfab.app.content.HomePage
import com.spatialfab.app.content.MinimalSpatialTest
import com.spatialfab.app.content.RelicAlbum
import com.spatialfab.app.platform.shouldEnterBreathSpace

/**
 * 临时开关：设为 true 时 Stage 里只跑「官方文档示例级别」的最小 SpatialView 复现，
 * 用于判定 3D 冻帧是模拟器/驱动问题还是本项目代码问题（2026-12-04 已实测：
 * ECS 每帧更新但屏幕 0 像素变化，SPR 持续 skip blit，确认是模拟器侧问题）。
 * 正常交付保持 false。
 */
private const val USE_MINIMAL_TEST = false

/** Stage id，跨容器通信和现场排查都用它；与 manifest 的 pico.spatial.stage.id 一致。 */
const val STAGE_BREATH_ID = "BreathPlanetStage"

const val HOME_WINDOW_ID = "breath_home"

/** 遗物手账体积窗 id；与 HUD 按钮 / ALBUM 广播共用。 */
const val ALBUM_WINDOW_ID = "breath_album"

/**
 * 默认 Stage 绑定 LaunchActivity；平面 HUD 和体积手账只从回退路径打开。
 */
fun mainApp(scope: SpatialAppScope) =
    with(scope) {
        WindowContainer(id = HOME_WINDOW_ID, form = Form.Planar) {
            PicoTheme { HomePage(launchArgs = bundle) }
        }

        WindowContainer(
            id = ALBUM_WINDOW_ID,
            form = Form.Volumetric,
            defaultSize = WindowContainerSize(width = 1100.dp, height = 1300.dp, depth = 260.dp),
            resizeType = ContainerResizeType.ContentSize,
            worldScale = WorldScale.Dynamic,
            enableMaterialBackground = false,
        ) {
            PicoTheme { RelicAlbum() }
        }

        DefaultStage {
            val launchIntent = (LocalContext.current as? Activity)?.intent
            if (bundle == null && launchIntent?.shouldEnterBreathSpace() == false) return@DefaultStage
            PicoTheme {
                if (USE_MINIMAL_TEST) MinimalSpatialTest() else BreathSpace(bundle ?: launchIntent?.extras)
            }
        }
    }
