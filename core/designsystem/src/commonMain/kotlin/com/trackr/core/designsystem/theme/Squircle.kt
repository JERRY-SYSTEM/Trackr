package com.trackr.core.designsystem.theme

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/**
 * 连续曲率圆角（squircle）。
 *
 * `RoundedCornerShape` 画的是四段**圆弧**：弧上曲率恒为 1/R，但从直边（曲率 0）进到弧（曲率 1/R）
 * 的一瞬间曲率是跳变的，所以那道「拐」在视觉上留一道折痕。iOS / ColorOS 的桌面图标用的是
 * **超椭圆**，曲率沿边连续变化——边中点最平，45° 方向最弯，从直到弯没有突变，「拐」是软的。
 *
 * 曲线取超椭圆 `|x/a|^n + |y/b|^n = 1`，按参数方程采样：
 * ```
 * x = a + a · sgn(cos t) · |cos t|^(2/n)
 * y = b + b · sgn(sin t) · |sin t|^(2/n)
 * ```
 * n = 2 退化成圆（圆角率 50%），n 越大越方。
 *
 * [exponent] 默认 4.3 是这么定的：ColorOS 桌面图标的圆角半径量出来是边长的 25.4%，
 * 让超椭圆在 45° 处的**对角线内缩深度**等于同半径圆弧（= 21.05% 半边），解出 n ≈ 4.3。
 * 这样角看起来和 25.4% 圆弧一样大，但过渡是连续的。
 *
 * 采样点用折线连（每象限 [segmentsPerQuadrant] 段），80dp 上单段弦高远小于 0.05dp，
 * 栅格化之后看不出棱。只给「要像系统图标」的方块用，不进 M3 的形状阶梯。
 */
class SquircleShape(
    private val exponent: Float = DEFAULT_EXPONENT,
    private val segmentsPerQuadrant: Int = 64,
) : Shape {

    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline = Outline.Generic(path(size))

    /** 供测试直接取路径（比对采样点是否落在超椭圆上）。 */
    fun path(size: Size): Path {
        val a = size.width / 2f
        val b = size.height / 2f
        val power = 2f / exponent
        val total = segmentsPerQuadrant * 4
        val path = Path()
        for (i in 0..total) {
            val t = i.toFloat() / total * 2f * PI.toFloat()
            val c = cos(t)
            val s = sin(t)
            val x = a + a * sign(c) * abs(c).pow(power)
            val y = b + b * sign(s) * abs(s).pow(power)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        return path
    }

    override fun equals(other: Any?): Boolean =
        other is SquircleShape &&
            other.exponent == exponent &&
            other.segmentsPerQuadrant == segmentsPerQuadrant

    override fun hashCode(): Int = 31 * exponent.hashCode() + segmentsPerQuadrant

    override fun toString(): String = "SquircleShape(exponent=$exponent)"

    companion object {
        /** 见类注释：25.4% 圆弧圆角对应的超椭圆指数。 */
        const val DEFAULT_EXPONENT = 4.3f

        /** 圆角率 = 边长的 25.4%（ColorOS 桌面图标量出来的值）。 */
        val Icon: SquircleShape = SquircleShape()
    }
}

/** `Float.sign`：-1 / 0 / 1（kotlin.math.sign 在 commonMain 有，单独提出来省一个 import 冲突）。 */
private fun sign(value: Float): Float = when {
    value > 0f -> 1f
    value < 0f -> -1f
    else -> 0f
}
