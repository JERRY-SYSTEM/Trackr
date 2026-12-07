package com.trackr.ui.screens.me

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.painter.Painter

/**
 * 关于页顶部的应用图标：直接读**系统的桌面图标**，不另存一份图。
 *
 * 这样换 app icon（mipmap / 自适应图标 / 各平台图标集）时，关于页跟着变，不用再同步一张图。
 * 读不到时返回 null，页面退回内置的公交图标（iOS 的图标编进 Assets.car，运行时取不出来，就是这种情况）。
 */
@Composable
expect fun rememberAppIconPainter(): Painter?
