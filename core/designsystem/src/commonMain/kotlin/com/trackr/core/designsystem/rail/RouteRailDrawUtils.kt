package com.trackr.core.designsystem.rail

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp

/**
 * 实时公交走向条 (RouteRail) 轨道与「车在途中」标记的绘制规范。
 *
 * 轨道是一条连续的线：站与站之间不再各画一段、也不在段中间挖箭头缺口，
 * 只在真正有车跑在 A→B 之间时，才在车的位置画一个指向前进方向的实心箭头。
 */

/** 轨道线宽（横排、竖排共用） */
val RouteRailStrokeWidth = 3.dp

/** 在途车辆位置箭头：沿行进方向的长度 */
val RouteRailMarkerLength = 9.dp

/** 在途车辆位置箭头：垂直方向的半宽 */
val RouteRailMarkerHalfSpread = 5.dp

/** 车辆行进方向（决定位置箭头朝哪边） */
enum class RailDirection { Right, Down }

/**
 * 一条连续轨道线段：从第 [startIndex] 个站到第 [endIndex] 个站（两端都含），整段同一个颜色。
 *
 * 索引是站表下标，不是站序：个别数据源的站序不连续，按站序算会画到线外面。
 */
data class RailTrackRun(val startIndex: Int, val endIndex: Int, val color: Color)

/**
 * 把「相邻两站之间」的逐段颜色合并成尽量少的连续段（相邻同色即合并）。
 *
 * @param segmentColors 每段的颜色，长度 = 站数 - 1；第 i 段是第 i 站到第 i+1 站
 * @return 连续段列表，每段的 [RailTrackRun.startIndex]..[RailTrackRun.endIndex] 是站表下标
 */
fun mergeTrackRuns(segmentColors: List<Color>): List<RailTrackRun> {
    if (segmentColors.isEmpty()) return emptyList()
    val runs = ArrayList<RailTrackRun>(segmentColors.size)
    var runStart = 0
    for (i in 1..segmentColors.size) {
        if (i == segmentColors.size || segmentColors[i] != segmentColors[runStart]) {
            // 第 runStart..i-1 段同色 → 连成「第 runStart 站 → 第 i 站」一条线
            runs.add(RailTrackRun(startIndex = runStart, endIndex = i, color = segmentColors[runStart]))
            runStart = i
        }
    }
    return runs
}

/**
 * 横排走向条：按每站中心的 X 坐标，把合并好的连续段一条条画出来。
 *
 * 段与段之间用平头端帽（[StrokeCap.Butt]）首尾相接，既不叠色也不留缝，
 * 整条轨道看上去就是一根完整的线；两端藏在站点节点下面，看不出端帽。
 *
 * @param stationXs 每站中心的 X 坐标（px），长度 = 站数
 * @param y 轨道中心 Y 坐标（px）
 */
fun DrawScope.drawHorizontalRailTrack(
    runs: List<RailTrackRun>,
    stationXs: List<Float>,
    y: Float,
    strokeWidth: Float? = null
) {
    val width = strokeWidth ?: RouteRailStrokeWidth.toPx()
    runs.forEach { run ->
        val startX = stationXs.getOrNull(run.startIndex) ?: return@forEach
        val endX = stationXs.getOrNull(run.endIndex) ?: return@forEach
        drawLine(
            color = run.color,
            start = Offset(startX, y),
            end = Offset(endX, y),
            strokeWidth = width,
            cap = StrokeCap.Butt
        )
    }
}

/**
 * 竖排走向条：画单段轨道（从 [startY] 到 [endY] 一条线）。
 *
 * 竖排是一站一个 item，没法一次画完整条线，所以靠上下各留一点 overlap 让相邻段接上：
 * 平头端帽 + 重叠，接缝处既不会露出背景也不会出现深浅不一的接头。
 */
fun DrawScope.drawVerticalRailTrack(
    x: Float,
    startY: Float,
    endY: Float,
    color: Color,
    strokeWidth: Float? = null
) {
    drawLine(
        color = color,
        start = Offset(x, startY),
        end = Offset(x, endY),
        strokeWidth = strokeWidth ?: RouteRailStrokeWidth.toPx(),
        cap = StrokeCap.Butt
    )
}

/**
 * 在轨道上标出「车在这里」：一个指向行进方向的实心三角箭头，几何中心落在 [center]。
 *
 * 走向条上不再给每段轨道画装饰箭头，只有真正跑在 A→B 之间的车才画一个——
 * 车标（车牌胶囊）在那个位置的正上方（竖排时在正右方），箭头标出它在线上的准确位置。
 *
 * @param haloColor 描边底色（一般传页面背景色）：先画一圈略大的同形状垫底，
 *   箭头压在任何颜色的轨道上都能看清，不用为深浅主题各配一个色
 */
fun DrawScope.drawRailBusMarker(
    center: Offset,
    direction: RailDirection,
    color: Color,
    haloColor: Color? = null
) {
    if (haloColor != null) {
        drawPath(
            path = railMarkerPath(
                center = center,
                direction = direction,
                halfLength = RouteRailMarkerLength.toPx() / 2f + 1.5.dp.toPx(),
                spread = RouteRailMarkerHalfSpread.toPx() + 1.5.dp.toPx()
            ),
            color = haloColor
        )
    }
    drawPath(
        path = railMarkerPath(
            center = center,
            direction = direction,
            halfLength = RouteRailMarkerLength.toPx() / 2f,
            spread = RouteRailMarkerHalfSpread.toPx()
        ),
        color = color
    )
}

private fun railMarkerPath(
    center: Offset,
    direction: RailDirection,
    halfLength: Float,
    spread: Float
): Path {
    val path = Path()
    when (direction) {
        RailDirection.Right -> {
            path.moveTo(center.x + halfLength, center.y)
            path.lineTo(center.x - halfLength, center.y - spread)
            path.lineTo(center.x - halfLength, center.y + spread)
        }
        RailDirection.Down -> {
            path.moveTo(center.x, center.y + halfLength)
            path.lineTo(center.x - spread, center.y - halfLength)
            path.lineTo(center.x + spread, center.y - halfLength)
        }
    }
    path.close()
    return path
}
