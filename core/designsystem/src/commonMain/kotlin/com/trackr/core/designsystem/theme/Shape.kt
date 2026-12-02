package com.trackr.core.designsystem.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/**
 * M3 Expressive 圆角阶梯（m3.material.io/styles/shape）：
 * extraSmall 8 / small 12 / medium 20 / large 28 / extraLarge 32。
 * 比经典 MD3 整体大一档——大圆角是 Expressive 最直接的识别点。
 */
internal val StandardShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

/**
 * 组件级形状。M3 的 `Shapes` 只有五档，这里补几个语义化形状：
 * 徽标（线路号）、Hero 卡、底部弹层、以及「按压时收一点角」的中间态。
 */
object TrackrShape {
    /** 胶囊：按钮、chip、排序开关、到站状态。 */
    val pill: Shape = CircleShape

    /** 线路号徽标：胶囊但保留一点方感，和圆角卡片拉开对比（Expressive 的「形状张力」）。 */
    val badge: Shape = RoundedCornerShape(10.dp)

    /** 区块卡片（收藏、附近站）：M3 large。 */
    val card: Shape = RoundedCornerShape(28.dp)

    /** Hero 卡（追踪中、最先到）：extraLarge。 */
    val hero: Shape = RoundedCornerShape(32.dp)

    /** 卡片按下时的形变目标：比 [card] 收 6dp，配合 0.98 缩放做出「压下去」的手感。 */
    val cardPressed: Shape = RoundedCornerShape(22.dp)

    /** Hero 卡按下时的形变目标。 */
    val heroPressed: Shape = RoundedCornerShape(26.dp)

    /** 底部弹层：只圆上面两个角。 */
    val sheet: Shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)

    /**
     * 下拉菜单容器：M3 默认的 extraLarge（28dp）。
     *
     * 我们的阶梯整体放大过一档（extraLarge = 32），但菜单是「浮起来的纸片」，
     * 32 会显得过圆、和 KernelSU 对不上，所以菜单这一处单独取回 28。
     * 类型是 `RoundedCornerShape`：`MaterialTheme.shapes.copy(extraLarge = …)` 只收 CornerBasedShape。
     */
    val menu: RoundedCornerShape = RoundedCornerShape(28.dp)
}
