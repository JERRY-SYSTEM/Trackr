package com.trackr.ui.screens.me

import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.drawable.toBitmap

/** 自适应图标的画布尺寸 */
private const val ICON_CANVAS_DP = 108

/** 关于页那张方形图标的边长：和 KernelSU 关于页一样是 80dp */
private const val TILE_DP = 80

/**
 * Android：取系统里那个桌面图标 —— 自适应图标（API 26+）、圆形图标、老式 PNG 都走这一个入口，
 * 换了 mipmap / 图标集，这里自动跟着变，不用另存一份图。
 *
 * 优先 `applicationInfo.loadIcon`：它按 manifest 里的 `android:icon` 资源 id 加载，
 * 连 Robolectric 这种 `PackageManager.getApplicationIcon(String)` 返回 null 的环境也能拿到（截图测试要用）。
 *
 * 画法照抄 KernelSU 关于页：图标按 **108dp 原始尺寸** 画进 80dp 的方块里，多出来的边被方块裁掉
 * （`contentScale = FixedScale(1f)` 的效果 = 取中间 80/108）。图案占满方块、四周只留一点边，
 * 看起来就是桌面上那个图标；「整张画布缩进框里」的做法留白太多，反而显得小。
 */
@Composable
actual fun rememberAppIconPainter(): Painter? {
    val context = LocalContext.current
    return remember(context) {
        val drawable: Drawable? = runCatching {
            context.applicationInfo.loadIcon(context.packageManager)
        }.getOrNull() ?: runCatching {
            context.packageManager.getApplicationIcon(context.packageName)
        }.getOrNull()
        if (drawable == null) return@remember null
        runCatching {
            val density = context.resources.displayMetrics.density
            val canvasPx = (ICON_CANVAS_DP * density).toInt().coerceAtLeast(1)
            val full = drawable.toBitmap(canvasPx, canvasPx)
            // 中间 80dp：和 FixedScale(1f) 在 80dp 框里被裁掉的效果一致
            val tilePx = (TILE_DP * density).toInt().coerceIn(1, canvasPx)
            val cropped = if (tilePx < canvasPx) {
                val offset = (canvasPx - tilePx) / 2
                Bitmap.createBitmap(full, offset, offset, tilePx, tilePx)
            } else {
                full
            }
            BitmapPainter(cropped.asImageBitmap())
        }.getOrNull()
    }
}
