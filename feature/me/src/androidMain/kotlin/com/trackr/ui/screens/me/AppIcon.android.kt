package com.trackr.ui.screens.me

import android.graphics.Bitmap
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.drawable.toBitmap

/** 位图边长：关于页显示 72dp，三倍屏 216px 足够，再大只是浪费内存 */
private const val ICON_BITMAP_PX = 216

/** 自适应图标画布 108dp，可见区域是中间 72dp（外层 18dp 是留给厂商蒙版的出血） */
private const val ADAPTIVE_VISIBLE_RATIO = 72f / 108f

/**
 * Android：取系统里那个桌面图标 —— 自适应图标（API 26+）、圆形图标、老式 PNG 都走这一个入口，
 * 换了 mipmap / 图标集，这里自动跟着变，不用另存一份图。
 *
 * 优先 `applicationInfo.loadIcon`：它按 manifest 里的 `android:icon` 资源 id 加载，
 * 连 Robolectric 这种 `PackageManager.getApplicationIcon(String)` 返回 null 的环境也能拿到（截图测试要用）。
 *
 * 自适应图标会画成 108dp 的方图（含出血），这里把中间 72dp 的可见区域裁出来，
 * 否则放进 72dp 的圆角框里会显得四周空一圈、图案偏小。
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
            val bitmap = drawable.toBitmap(ICON_BITMAP_PX, ICON_BITMAP_PX)
            val visible = if (drawable is AdaptiveIconDrawable) cropCenter(bitmap) else bitmap
            BitmapPainter(visible.asImageBitmap())
        }.getOrNull()
    }
}

/** 居中裁出可见区域 */
private fun cropCenter(bitmap: Bitmap): Bitmap {
    val size = (bitmap.width * ADAPTIVE_VISIBLE_RATIO).toInt().coerceAtLeast(1)
    val left = (bitmap.width - size) / 2
    val top = (bitmap.height - size) / 2
    return Bitmap.createBitmap(bitmap, left, top, size, size)
}
