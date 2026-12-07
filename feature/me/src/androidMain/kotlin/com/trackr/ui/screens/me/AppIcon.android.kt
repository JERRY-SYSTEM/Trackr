package com.trackr.ui.screens.me

import android.graphics.drawable.Drawable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.drawable.toBitmap

/** 自适应图标的画布尺寸（108dp）。 */
private const val ICON_CANVAS_DP = 108

/**
 * Android：取系统里那个桌面图标 —— 自适应图标（API 26+）、老式 PNG 都走这一个入口，
 * 换了 mipmap / 图标集，这里自动跟着变，不用另存一份图。
 *
 * 优先 `applicationInfo.loadIcon`：它按 manifest 里的 `android:icon` 资源 id 加载，
 * 连 Robolectric 这种 `PackageManager.getApplicationIcon(String)` 返回 null 的环境也能拿到（截图测试要用）。
 *
 * **整张 108dp 画布铺满，不裁。** 桌面图标画的也是整个 108dp 画布（桌面再套自己的蒙版），
 * 前景层里的图案正好占画布 71%，套上 80dp 的方块就是设计稿里的比例。
 * 曾经试过「只取中间 72dp 可见区」——那是错的：`AdaptiveIconDrawable` 的 intrinsic 是 72dp，
 * 用 108dp 当 bounds 画时它内部会再放大 1.5 倍，图案实际已经占到画布 71%，
 * 再按 72/108 裁一刀就把图案切到边上了。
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
            BitmapPainter(drawable.toBitmap(canvasPx, canvasPx).asImageBitmap())
        }.getOrNull()
    }
}
