package com.trackr.ui.screens.me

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

/**
 * Android：取系统里那个桌面图标 —— 自适应图标（API 26+）、圆形图标、老式 PNG 都走这一个入口，
 * 换了 mipmap / 图标集，这里自动跟着变，不用另存一份图。
 *
 * 优先 `applicationInfo.loadIcon`：它按 manifest 里的 `android:icon` 资源 id 加载，
 * 连 Robolectric 这种 `PackageManager.getApplicationIcon(String)` 返回 null 的环境也能拿到（截图测试要用）。
 *
 * 尺寸对齐 ColorOS 桌面图标（按截图量的）：图块 80dp、圆角 = 边长 25%，图案占图块 64% × 59%。
 * 我们的前景矢量里图案正好占画布 108dp 的约 64%，所以**整张画布铺满方块**就得到同样的比例，
 * 既不用裁也不用加留白。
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
