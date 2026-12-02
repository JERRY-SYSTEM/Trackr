package com.trackr.core.designsystem.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * M3 Typography 之外的字号（M3 的 Typography 不能加字段，所以单独一组，
 * 通过 `MaterialTheme.typography.eta` / `.item` / `.numeral` / `.kicker` 读取）。
 *
 * Expressive 的排版靠三件事：字号拉大、字重加粗、字距收紧（大字负字距、小字正字距）。
 * 到站分钟数、站名这类「信息主角」都用这套额外字号。
 */
@Immutable
data class TrackrTypography(
    /** 追踪卡、线路页的主数字：52sp ExtraBold，等宽数字，负字距。 */
    val eta: TextStyle,
    /** 列表主行：15sp SemiBold。 */
    val item: TextStyle,
    /** 行尾到站数字（比 [eta] 小一档）：26sp Bold，等宽数字。 */
    val numeral: TextStyle = TextStyle(
        fontSize = 26.sp,
        lineHeight = 30.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.6).sp,
        fontFeatureSettings = "tnum",
    ),
    /** 小标签 / 分组名：11sp Bold，正字距，全大写感。 */
    val kicker: TextStyle = TextStyle(
        fontSize = 11.sp,
        lineHeight = 14.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.8.sp,
    ),
)

internal val StandardTrackrTypography = TrackrTypography(
    eta = TextStyle(
        fontSize = 52.sp,
        lineHeight = 56.sp,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = (-1.5).sp,
        fontFeatureSettings = "tnum",
    ),
    item = TextStyle(
        fontSize = 15.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold,
    ),
)

/**
 * M3 Expressive 字阶：大字更紧、更重，小字略放宽字距。
 * 只覆盖有调整的档位，其余沿用 M3 默认。
 */
internal val StandardTypography: Typography = Typography().let { base ->
    base.copy(
        displayLarge = base.displayLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
        displayMedium = base.displayMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp),
        displaySmall = base.displaySmall.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
        headlineLarge = base.headlineLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.25).sp),
        headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.2).sp),
        headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.1).sp),
        titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp),
        titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        titleSmall = base.titleSmall.copy(fontWeight = FontWeight.SemiBold),
        bodyLarge = base.bodyLarge.copy(letterSpacing = 0.15.sp),
        bodyMedium = base.bodyMedium.copy(letterSpacing = 0.15.sp),
        bodySmall = base.bodySmall.copy(letterSpacing = 0.2.sp),
        labelLarge = base.labelLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.1.sp),
        labelMedium = base.labelMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.2.sp),
        labelSmall = base.labelSmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.3.sp),
    )
}

val LocalTrackrTypography = staticCompositionLocalOf { StandardTrackrTypography }

/** 大数字（到站分钟数等）。 */
val Typography.eta: TextStyle
    @Composable
    @ReadOnlyComposable
    get() = LocalTrackrTypography.current.eta

/** 列表主行。 */
val Typography.item: TextStyle
    @Composable
    @ReadOnlyComposable
    get() = LocalTrackrTypography.current.item

/** 行尾到站数字。 */
val Typography.numeral: TextStyle
    @Composable
    @ReadOnlyComposable
    get() = LocalTrackrTypography.current.numeral

/** 小标签 / 分组名。 */
val Typography.kicker: TextStyle
    @Composable
    @ReadOnlyComposable
    get() = LocalTrackrTypography.current.kicker
