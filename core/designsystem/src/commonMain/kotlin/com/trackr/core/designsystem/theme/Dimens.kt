package com.trackr.core.designsystem.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 间距与尺寸，通过 `TrackrTheme.dimens` 读取。长辈版换一套值，字段名不变。
 *
 * Expressive 的版式比经典 MD3 更「松」：页面留白 16dp、卡片内边距 18dp、区块之间 24dp，
 * 给大圆角和粗字重留出呼吸空间。
 */
@Immutable
data class TrackrDimens(
    /** 间距阶梯 4 / 8 / 12 / 16 / 24 / 32。 */
    val spaceXs: Dp,
    val spaceS: Dp,
    val spaceM: Dp,
    val spaceL: Dp,
    val spaceXl: Dp,
    val space2xl: Dp = 32.dp,
    /** 页面左右留白。 */
    val screenPadding: Dp,
    /** 卡片内边距。 */
    val cardPadding: Dp,
    /** 最小触控尺寸，同时提供给 M3 的 LocalMinimumInteractiveComponentSize。 */
    val minTouchTarget: Dp,
)

internal val StandardDimens = TrackrDimens(
    spaceXs = 4.dp,
    spaceS = 8.dp,
    spaceM = 12.dp,
    spaceL = 16.dp,
    spaceXl = 24.dp,
    space2xl = 32.dp,
    screenPadding = 16.dp,
    cardPadding = 18.dp,
    minTouchTarget = 48.dp,
)

val LocalTrackrDimens = staticCompositionLocalOf { StandardDimens }
