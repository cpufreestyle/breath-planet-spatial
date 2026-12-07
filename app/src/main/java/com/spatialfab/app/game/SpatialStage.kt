package com.spatialfab.app.game

import android.content.Context
import android.os.Bundle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.pico.spatial.ui.platform.containers.OpenStageResult
import com.pico.spatial.ui.platform.containers.StageStyle
import com.pico.spatial.ui.platform.containers.openStage
import com.spatialfab.app.STAGE_BREATH_ID
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Stage 打开兜底。
 *
 * 冷启动由 DefaultStage 接管；平面回退页和调试广播可以手动打开同一个 Stage。
 */
object SpatialStage {

    /** 上一次请求的结果，HUD 直接显示，现场排障不用连 logcat。 */
    var lastResult by mutableStateOf<String?>(null)
        private set

    /** Stage 里的 SpatialView 是否真的建起来了（[com.spatialfab.app.content.BreathSpace] 回调时置位）。 */
    var alive by mutableStateOf(false)
        private set

    fun markAlive() {
        alive = true
    }

    fun markDead() {
        alive = false
    }

    suspend fun open(context: Context, launchArgs: Bundle? = null) {
        lastResult = "requesting"
        EventLog.stageOpen("request name=$STAGE_BREATH_ID")
        // 系统不回调时协程会一直挂着，加个超时把「没结果」也变成可见证据
        val result = withTimeoutOrNull(8000L) {
            context.openStage(STAGE_BREATH_ID, StageStyle.Mixed, launchArgs, null)
        }
        lastResult = when (result) {
            null -> "timeout"
            is OpenStageResult.Allowed -> "allowed"
            is OpenStageResult.NotAllowed -> "not_allowed"
            is OpenStageResult.Error -> "error(${result.code}) ${result.reason}"
        }
        EventLog.stageOpen(lastResult ?: "unknown")
    }
}
