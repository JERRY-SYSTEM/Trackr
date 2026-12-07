package com.trackr.ui.screens.me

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

/**
 * Android：取系统里那个桌面图标 —— 自适应图标（API 26+）、圆形图标、老式 PNG 都走这一个入口，
 * 换了 mipmap / 图标集，这里自动跟着变，不用另存一份图。
 *
 * 优先 `applicationInfo.loadIcon`：它按 manifest 里的 `android:icon` 资源 id 加载，
 * 连 Robolectric 这种 `PackageManager.getApplicationIcon(String)` 返回 null 的环境也能拿到（截图测试要用）。
 *
 * **整张画布原样画出来，不裁**：自适应图标的前景层是 108dp 画布，桌面启动器只显示中间 72dp，
 * 但这套图标的图案本身就占了画布约 68% 的宽（蓝色圆点压在左边缘），按 72/108 裁会把左右两头的圆点切掉。
 * 整张缩进 72dp 框里，图案约 49dp、四周留白，和「设置 → 应用信息」里看到的图标一致。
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
            BitmapPainter(drawable.toBitmap(ICON_BITMAP_PX, ICON_BITMAP_PX).asImageBitmap())
        }.getOrNull()
    }
}
