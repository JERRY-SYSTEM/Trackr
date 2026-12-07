package com.trackr.ui.screens.me

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.painter.Painter

/**
 * iOS：App 图标编在 `Assets.car` 里，运行时没有稳定的取法（按 `AppIcon60x60@2x` 这种文件名去 bundle 里碰运气不可靠），
 * 所以返回 null，关于页退回内置的公交图标。真要跟图标一致，得在 iOS 的图标集里也放一份给页面用的图。
 */
@Composable
actual fun rememberAppIconPainter(): Painter? = null
