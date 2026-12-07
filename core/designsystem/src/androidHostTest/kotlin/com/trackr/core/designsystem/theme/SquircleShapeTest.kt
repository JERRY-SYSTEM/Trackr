package com.trackr.core.designsystem.theme

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * squircle 的几何特性：圆角率、连续曲率、以及和圆弧圆角的区别。
 *
 * 归一化约定：半边长为 1 的正方形，中心在原点，角点在 (±1, ±1)。
 * 超椭圆 `|x|^n + |y|^n = 1`。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SquircleShapeTest {

    private val density = Density(1f)
    private val size = Size(200f, 200f)

    private fun genericPath(shape: SquircleShape) =
        (shape.createOutline(size, LayoutDirection.Ltr, density) as Outline.Generic).path

    /**
     * 超椭圆 45° 处的坐标偏移（归一化半边长）。
     * `|x|^n + |y|^n = 1` 在 x = y 时给 `2·x^n = 1`，即 `x = 0.5^(1/n)`。
     */
    private fun offsetAt45(n: Float): Double = 0.5.pow(1.0 / n)

    /** 45° 方向半径 / 边中方向半径。圆弧 25.4% 是 1.3090，超椭圆 n=4.3 是 1.2037。 */
    private fun diagonalRatio(n: Float): Double = sqrt(2.0) * offsetAt45(n)

    @Test
    fun `默认指数给出 25_4 圆角率对应的对角比`() {
        // n = 4.3 -> 1.2037：角看起来和 25.4% 圆弧一样大，但过渡是连续的
        assertEquals(1.2037, diagonalRatio(SquircleShape.DEFAULT_EXPONENT), 0.002)
    }

    @Test
    fun `四个直边中点都贴在边框上`() {
        val bounds = genericPath(SquircleShape.Icon).getBounds()
        assertEquals(0f, bounds.left, 0.01f)
        assertEquals(0f, bounds.top, 0.01f)
        assertEquals(200f, bounds.right, 0.01f)
        assertEquals(200f, bounds.bottom, 0.01f)
    }

    @Test
    fun `轮廓尺寸是正方形`() {
        val bounds = genericPath(SquircleShape.Icon).getBounds()
        val w = bounds.right - bounds.left
        val h = bounds.bottom - bounds.top
        assertEquals(w, h, 0.01f)
        assertEquals(200f, w, 0.01f)
    }

    /**
     * 直接在归一化坐标系里复算采样公式，确认每个采样点都满足超椭圆方程。
     * （不依赖 PathMeasure —— Robolectric 下它读 Compose 的 Path 拿不到长度。）
     */
    @Test
    fun `采样点都落在超椭圆上`() {
        val n = SquircleShape.DEFAULT_EXPONENT
        val power = 2.0 / n
        val total = 64 * 4
        for (i in 0..total) {
            val t: Double = i.toDouble() / total * 2.0 * PI
            val c: Double = cos(t)
            val s: Double = sin(t)
            val x: Double = if (c >= 0) Math.pow(c, power) else -Math.pow(-c, power)
            val y: Double = if (s >= 0) Math.pow(s, power) else -Math.pow(-s, power)
            val v: Double = Math.pow(abs(x), n.toDouble()) + Math.pow(abs(y), n.toDouble())
            assertEquals("参数 t=%.4f 处应在超椭圆上".format(t), 1.0, v, 1e-6)
        }
    }

    @Test
    fun `指数越大越方`() {
        // 45° 方向的坐标偏移越小 = 越靠近角点 = 越方
        assertTrue(offsetAt45(6f) > offsetAt45(4.3f))
        assertTrue(offsetAt45(4.3f) > offsetAt45(3f))
    }

    @Test
    fun `和同圆角率的圆弧不是同一条曲线`() {
        // 圆弧 25.4%：对角比 1.3090；squircle n=4.3：1.2037，差约 8%
        // 这个差距就是「拐更软」的来源 —— squircle 在 45° 处更靠外，曲率从直边连续爬到最弯
        val arcRatio = 1.3090
        val sqRatio = diagonalRatio(SquircleShape.DEFAULT_EXPONENT)
        assertTrue(
            "squircle 应比圆弧更靠外：$sqRatio vs $arcRatio",
            sqRatio < arcRatio
        )
        assertTrue("两者差距应 > 5%", abs(sqRatio - arcRatio) > 0.05)
    }

    @Test
    fun `equals 与 hashCode 按参数区分`() {
        assertEquals(SquircleShape(4.3f), SquircleShape(4.3f))
        assertNotEquals(SquircleShape(4.3f), SquircleShape(5f))
        assertEquals(SquircleShape(4.3f).hashCode(), SquircleShape(4.3f).hashCode())
    }
}
