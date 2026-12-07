package com.spatialfab.app.content

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.Divider
import com.pico.spatial.ui.design.Switch
import com.pico.spatial.ui.design.Text
import com.spatialfab.app.game.BreathApp
import com.spatialfab.app.game.Phase
import com.spatialfab.app.game.SortBox
import com.spatialfab.app.game.SortState

private val CardBg = Color(0xFF18202F)
private val ChipBg = Color(0xFF233044)
private val Cyan = Color(0xFF7FD8FF)
private val Gold = Color(0xFFFFD27F)
private val Dim = Color(0xFF9AA6B8)
private val BoxColors = listOf(Color(0xFFFFD27F), Color(0xFF7FD8FF), Color(0xFF73D580), Color(0xFF9AA6B8))

/**
 * 《清空 · MR》主界面：Idle / 整理中 / 结算三个状态 + 常驻静音开关。
 * 状态是 [SortState]，跨 planar HUD 与 Stage 3D 两棵 Compose 树共享。
 */
@Composable
fun BreathGameScreen(
    state: SortState,
    onStart: () -> Unit,
    onToggleMute: () -> Unit,
    onPointerTap: () -> Unit,
    onAimTurn: (dyaw: Double, dpitch: Double) -> Unit,
    modifier: Modifier = Modifier,
    audioMode: String = "平面音效",
    stageHud: Boolean = false,
    stageResult: String? = null,
    onEnterSpace: (() -> Unit)? = null,
    onOpenAlbum: (() -> Unit)? = null,
    onPutDown: (() -> Unit)? = null,
    contactHint: String? = null,
    mrMode: Boolean = false,
    mrSurface: String? = null,
    onMrModeChange: ((Boolean) -> Unit)? = null,
) {
    Hud(
        state = state,
        onStart = onStart,
        onToggleMute = onToggleMute,
        onPointerTap = onPointerTap,
        onAimTurn = onAimTurn,
        modifier = modifier,
        audioMode = audioMode,
        stageHud = stageHud,
        stageResult = stageResult,
        onEnterSpace = onEnterSpace,
        onOpenAlbum = onOpenAlbum,
        onPutDown = onPutDown,
        contactHint = contactHint,
        mrMode = mrMode,
        mrSurface = mrSurface,
        onMrModeChange = onMrModeChange,
    )
}

@Composable
private fun Hud(
    state: SortState,
    onStart: () -> Unit,
    onToggleMute: () -> Unit,
    onPointerTap: () -> Unit,
    onAimTurn: (dyaw: Double, dpitch: Double) -> Unit,
    audioMode: String,
    stageHud: Boolean,
    stageResult: String?,
    onEnterSpace: (() -> Unit)?,
    onOpenAlbum: (() -> Unit)?,
    onPutDown: (() -> Unit)?,
    contactHint: String?,
    mrMode: Boolean,
    mrSurface: String?,
    onMrModeChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .width(760.dp)
            .background(CardBg, RoundedCornerShape(24.dp))
            .padding(horizontal = 28.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onMrModeChange != null) {
                val enabled = !state.isSorting && state.total > 0
                Row(
                    modifier = Modifier.height(56.dp)
                        .background(ChipBg, RoundedCornerShape(20.dp))
                        .toggleable(mrMode, enabled = enabled, role = Role.Switch, onValueChange = onMrModeChange)
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("MR 寻物", color = if (mrMode) Gold else Dim, fontSize = 16.sp)
                    Spacer(Modifier.width(8.dp))
                    Switch(checked = mrMode, onCheckedChange = null, enabled = enabled)
                }
                Spacer(Modifier.weight(1f))
            }
            Row(
                modifier = Modifier
                    .height(56.dp)
                    .background(ChipBg, RoundedCornerShape(20.dp))
                    .clickable { onToggleMute() }
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(14.dp)
                        .background(
                            if (state.muted) Color(0xFFFF9A9A) else Cyan,
                            RoundedCornerShape(7.dp),
                        ),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    if (state.muted) "已静音 · 点击恢复" else "有声 · 点击静音",
                    color = if (state.muted) Color(0xFFFF9A9A) else Cyan,
                    fontSize = 16.sp,
                )
            }
        }
        Spacer(Modifier.height(8.dp))

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
            Text(
                "$audioMode · ${when {
                    mrMode && mrSurface == "tracked" -> "MR 寻物 · 已识别桌面"
                    mrMode -> "MR 寻物 · 未识别桌面，使用地面布局"
                    stageHud -> "房间模式"
                    else -> "平面窗口"
                }}",
                color = Dim,
                fontSize = 14.sp,
            )
        }
        // 系统没把应用切进 FullSpace 时（模拟器上尤其如此），Stage 只能自己开
        if (onEnterSpace != null) {
            Spacer(Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .background(Color(0xFF2A3F5C), RoundedCornerShape(12.dp))
                    .clickable(onClick = onEnterSpace),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "打开空间舞台（老房间 3D）" + (stageResult?.let { " · $it" } ?: ""),
                    color = Cyan,
                    fontSize = 16.sp,
                )
            }
        }
        if (onOpenAlbum != null) {
            Spacer(Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .background(Color(0xFF3A2F1C), RoundedCornerShape(12.dp))
                    .clickable(onClick = onOpenAlbum),
                contentAlignment = Alignment.Center,
            ) {
                Text("▣ 遗物手账（多窗口 · 3D 玻璃箱）", color = Gold, fontSize = 16.sp)
            }
        }
        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("清空 · MR", color = Cyan, fontSize = 30.sp)
            Spacer(Modifier.weight(1f))
            if (state.phase == Phase.Sorting) {
                Text("${state.sortedCount}", color = Gold, fontSize = 26.sp)
                Text(" / ${state.total}", color = Dim, fontSize = 20.sp)
            }
        }
        Spacer(Modifier.height(14.dp))
        Divider(color = Color(0xFF2A3648), thickness = 2.dp)
        Spacer(Modifier.height(16.dp))

        when (state.phase) {
            Phase.Idle -> StartCard(onStart = onStart, onPointerTap = onPointerTap, onAimTurn = onAimTurn, mrMode = mrMode, stageHud = stageHud)
            Phase.Sorting -> SortingCard(state, onPointerTap, onAimTurn, onPutDown, contactHint)
            Phase.Ended -> EndCard(state = state, onStart = onStart, onPointerTap = onPointerTap, onAimTurn = onAimTurn)
        }
        if (!state.isSorting && contactHint != null) {
            Text(contactHint, color = Gold, fontSize = 14.sp)
        }
    }
}

@Composable
private fun StartCard(onStart: () -> Unit, onPointerTap: () -> Unit, onAimTurn: (Double, Double) -> Unit, mrMode: Boolean, stageHud: Boolean) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        val sortingHint = if (stageHud) "把遗物移到箱口，亮起金色轮廓后松手。" else "看向箱子，高亮后捏合放入。"
        Text(
            if (mrMode) "听提示音，转头寻找遗物。\n注视到暖金双环后捏合拾取。\n$sortingHint"
            else "看向遗物，等它高亮后捏合拿起。\n$sortingHint\n全部装完，灯会一盏一盏熄灭。",
            color = Color.White,
            fontSize = 20.sp,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Button(onClick = { onStart() }) {
                Text("开始", color = Color.White, fontSize = 22.sp)
            }
        }
        // 房间 GLB 没挂上时「开始」不会有反应（BreathApp.start 会拦下），给个加载提示
        if ((BreathApp.scene?.relicCount() ?: 0) == 0) {
            Spacer(Modifier.height(10.dp))
            Text("房间模型加载中，稍候再开始…", color = Dim, fontSize = 15.sp)
        }
        Spacer(Modifier.height(12.dp))
        TapStrip(onPointerTap, onAimTurn)
    }
}

@Composable
private fun SortingCard(
    state: SortState,
    onPointerTap: () -> Unit,
    onAimTurn: (Double, Double) -> Unit,
    onPutDown: (() -> Unit)?,
    contactHint: String?,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text("已用 ", color = Dim, fontSize = 18.sp)
            Text("${state.elapsed.toInt()}", color = Cyan, fontSize = 44.sp)
            Text(" 秒", color = Dim, fontSize = 18.sp)
        }
        Spacer(Modifier.height(10.dp))
        Text(
            carriedText(state, onPutDown != null),
            color = if (state.carried != null) Gold else Dim,
            fontSize = 20.sp,
        )
        Spacer(Modifier.height(14.dp))
        BoxLegend(state)
        if (state.carried != null && onPutDown != null) {
            Spacer(Modifier.height(8.dp))
            Button(onClick = onPutDown) { Text("就地放下", color = Color.White) }
        }
        if (onPutDown != null) {
            val tip = if (state.carried != null) "箱口亮起后松手装箱，也可在淡金色落点放下"
                else "注视高亮的遗物，捏合拿起"
            Text(contactHint ?: tip, color = if (contactHint == null) Dim else Gold, fontSize = 14.sp)
        }
        Spacer(Modifier.height(16.dp))
        TapStrip(onPointerTap, onAimTurn)
    }
}

@Composable
private fun EndCard(state: SortState, onStart: () -> Unit, onPointerTap: () -> Unit, onAimTurn: (Double, Double) -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text("屋子清空了", color = Color.White, fontSize = 28.sp)
        Spacer(Modifier.height(8.dp))
        Text(
            "${state.elapsed.toInt()} 秒整理 ${state.total} 件遗物",
            color = Gold,
            fontSize = 22.sp,
        )
        Spacer(Modifier.height(10.dp))
        BoxLegend(state)
        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Button(onClick = { onStart() }) {
                Text("再来一轮", color = Color.White, fontSize = 22.sp)
            }
        }
        Spacer(Modifier.height(12.dp))
        TapStrip(onPointerTap, onAimTurn)
    }
}

/** 四个箱子的图例与已装件数。 */
@Composable
private fun BoxLegend(state: SortState) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SortBox.values().forEachIndexed { i, box ->
            Row(
                modifier = Modifier
                    .weight(1f)
                    .background(ChipBg, RoundedCornerShape(12.dp))
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .background(BoxColors[i], RoundedCornerShape(6.dp)),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    "${box.label} ${state.boxCounts.getOrElse(i) { 0 }}",
                    color = Color.White,
                    fontSize = 15.sp,
                )
            }
        }
    }
}

/** 手里有什么 / 下一步怎么做。 */
private fun carriedText(state: SortState, supportsHandRelease: Boolean): String = when (val item = state.carried) {
    null -> "空手 · 看向遗物，高亮后捏合拿起"
    else -> {
        val name = BreathApp.scene?.relicName(item) ?: "遗物"
        if (supportsHandRelease) "手里：$name" else "手里：$name · 看向箱子，高亮后捏合放入"
    }
}

/**
 * 显式的「模拟器 / 键鼠」测试入口：
 *  - 方向按钮 ±5° 转动虚拟视线（模拟器手柄射线不可用，广播 AIM 同源的 VirtualAim 射线接管）；
 *  - 确认条点击 = 对 VirtualAim 射线做 rayCast（拿起 / 装箱），场景没准备好时退回自动拿。
 * 真机上由手柄 / 手势射线接管，这套按钮是备选输入。
 */
@Composable
private fun TapStrip(onPointerTap: () -> Unit, onAimTurn: (Double, Double) -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AimButton("⟲ 左转", Modifier.weight(1f)) { onAimTurn(-5.0, 0.0) }
            AimButton("↑ 抬头", Modifier.weight(1f)) { onAimTurn(0.0, 5.0) }
            AimButton("↓ 低头", Modifier.weight(1f)) { onAimTurn(0.0, -5.0) }
            AimButton("右转 ⟳", Modifier.weight(1f)) { onAimTurn(5.0, 0.0) }
        }
        Spacer(Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .background(ChipBg, RoundedCornerShape(14.dp))
                .clickable { onPointerTap() },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                "确认：拿起 / 装箱（对准的遗物）",
                color = Cyan,
                fontSize = 16.sp,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun AimButton(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier
            .height(52.dp)
            .background(ChipBg, RoundedCornerShape(12.dp))
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = Cyan, fontSize = 15.sp)
    }
}
