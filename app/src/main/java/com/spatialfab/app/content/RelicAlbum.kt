package com.spatialfab.app.content

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.Divider
import com.pico.spatial.ui.design.Text
import com.spatialfab.app.game.BreathApp
import com.spatialfab.app.game.Phase
import com.spatialfab.app.game.RELIC_NAMES
import com.spatialfab.app.game.SortBox

private val AlbumBg = Color(0xFF121A28)
private val Ink = Color(0xFFE9EFF7)
private val Dim = Color(0xFF93A1B5)
private val Gold = Color(0xFFFFD27F)
private val Cyan = Color(0xFF7FD8FF)
private val BoxColors = listOf(
    Color(0xFFFFD27F),
    Color(0xFF7FD8FF),
    Color(0xFF73D580),
    Color(0xFF9AA6B8),
)

/**
 * 遗物手账 · 3D 体积窗（多窗口三态的第三态）。
 *
 * 独立 Activity，只读 [BreathApp] 进程级单例——不依赖 Stage 的 SortScene，
 * 所以模拟器上 3D 舞台帧冻结时，这个窗口照样能打开、能翻、能读到实时进度。
 * 每个 WindowContainer 都声明在 [com.spatialfab.app.mainApp]，由 HUD 按钮或
 * `am broadcast -a com.spatialfab.app.ALBUM` 打开。
 */
@Composable
fun RelicAlbum() {
    val state = BreathApp.state
    val placements = BreathApp.placements

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AlbumBg, RoundedCornerShape(28.dp))
            .padding(horizontal = 32.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("遗物手账", color = Gold, fontSize = 34.sp, textAlign = TextAlign.Center)
        Spacer(Modifier.height(4.dp))
        Text(
            "周秀兰 · 1943—2026　一间屋子的四十七年",
            color = Dim,
            fontSize = 17.sp,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(14.dp))
        Divider(color = Color(0xFF2A3648), thickness = 2.dp)
        Spacer(Modifier.height(12.dp))

        // 四箱计数：和 HUD 同源，实时跟着 Stage 里的操作走
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SortBox.values().forEachIndexed { i, box ->
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .background(Color(0xFF1D2839), RoundedCornerShape(16.dp))
                        .padding(vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.size(14.dp).background(BoxColors[i], RoundedCornerShape(7.dp)))
                    Spacer(Modifier.height(6.dp))
                    Text(box.label, color = Ink, fontSize = 17.sp)
                    Text("${state.boxCounts.getOrElse(i) { 0 }} 件", color = BoxColors[i], fontSize = 22.sp)
                }
            }
        }
        Spacer(Modifier.height(12.dp))

        val headline = when (state.phase) {
            Phase.Idle -> "尚未开始整理 · 全书 ${RELIC_NAMES.size} 件"
            Phase.Sorting -> "整理中 · 已装箱 ${state.sortedCount}/${state.total}"
            Phase.Ended -> "整理完毕 · ${state.sortedCount} 件各归其所 · 用时 ${state.elapsed.toInt()} 秒"
        }
        Text(headline, color = if (state.phase == Phase.Ended) Gold else Cyan, fontSize = 19.sp)
        Spacer(Modifier.height(10.dp))
        Divider(color = Color(0xFF2A3648), thickness = 2.dp)
        Spacer(Modifier.height(8.dp))

        // 32 件遗物逐条列出：已装箱显示去向，未装箱留白——这就是砍掉的手账叙事的空间化版本
        LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
            itemsIndexed(RELIC_NAMES) { index, name ->
                val box = placements[index]
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 5.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        String.format("%02d", index + 1),
                        color = Dim,
                        fontSize = 15.sp,
                        modifier = Modifier.width(34.dp),
                    )
                    Text(
                        name,
                        color = if (box == null) Dim else Ink,
                        fontSize = 17.sp,
                        modifier = Modifier.weight(1f),
                    )
                    if (box != null && box in BoxColors.indices) {
                        Text(
                            "→ ${SortBox.values()[box].label}",
                            color = BoxColors[box],
                            fontSize = 16.sp,
                        )
                    } else {
                        Text("·", color = Dim, fontSize = 16.sp)
                    }
                }
            }
        }
    }
}
