package com.trackr.core.designsystem.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * 语义色（业务专用，M3 的 ColorScheme 放不下）。
 * 只有 5 个有意思的颜色：蓝 = 可点 / 品牌（`colorScheme.primary`）；绿 [go] = 车快到了；
 * 橙 [warn] = 今天坐不上了；红（`colorScheme.error`）= 结束和删除；灰 [walk] = 已过站、步行。
 * 通过 `TrackrTheme.colors` 读取，随深浅色切换。
 */
@Immutable
data class TrackrColors(
    /** 已到站 / ≤ 1 站 / ≤ 3 分钟。 */
    val go: Color,
    val goContainer: Color,
    /** 末班已过 / 停运 / 没数据。 */
    val warn: Color,
    val warnContainer: Color,
    /** 已过站、步行段、次要说明。 */
    val walk: Color,
)

val LocalTrackrColors = staticCompositionLocalOf { LightTrackrColors }

internal val LightTrackrColors = TrackrColors(
    go = Color(0xFF0B8A4E),            // --go
    goContainer = Color(0xFFCFF5DF),   // --go-c
    warn = Color(0xFFA85A00),          // --warn
    warnContainer = Color(0xFFFFE7C2), // --warn-c
    walk = Color(0xFF8A93A3),          // --text3
)

internal val DarkTrackrColors = TrackrColors(
    go = Color(0xFF52D98C),
    goContainer = Color(0xFF0F3520),
    warn = Color(0xFFFFB868),
    warnContainer = Color(0xFF3D2A00),
    walk = Color(0xFF77808F),
)

/**
 * 标准版配色 —— M3 Expressive 色板。
 *
 * 三色结构：主色蓝（品牌 / 可点）、次色紫罗兰（选中态、chip、导航指示器）、第三色青绿（点缀 / 装饰）。
 * 面（surface）按 `surfaceContainer*` 分成五级，页面用低一级、卡片用 `lowest`，靠层级而不是描边分层；
 * 大圆角 + 大面积色块才有 Expressive 的份量感。
 *
 * 不用系统动态取色（设置里可以自己选种子色，见 ThemeColorScheme）。
 */
internal val LightColorScheme: ColorScheme = lightColorScheme(
    primary = Color(0xFF2B5BE3),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDCE4FF),
    onPrimaryContainer = Color(0xFF00174B),
    inversePrimary = Color(0xFFB4C5FF),
    secondary = Color(0xFF5A4FD1),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE5E0FF),
    onSecondaryContainer = Color(0xFF1A0F63),
    tertiary = Color(0xFF00696E),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFB4ECEF),
    onTertiaryContainer = Color(0xFF002022),
    background = Color(0xFFEDEDF5),
    onBackground = Color(0xFF151A22),
    surface = Color(0xFFF7F8FC),
    onSurface = Color(0xFF151A22),
    surfaceVariant = Color(0xFFE6EAF4),
    onSurfaceVariant = Color(0xFF586072),
    surfaceTint = Color(0xFF2B5BE3),
    inverseSurface = Color(0xFF2B2F38),
    inverseOnSurface = Color(0xFFF1F2F7),
    error = Color(0xFFC62828),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    outline = Color(0xFFC9CFDD),
    outlineVariant = Color(0xFFE3E7F2),
    // 卡片 = surfaceContainerLowest（纯白），页面 = surfaceContainer（灰一档）。
    // 这两个语义位由 ColorScheme.withCardSurfaces 绑定，别处不要再改 surfaceBright/background。
    surfaceBright = Color(0xFFFFFFFF),
    surfaceDim = Color(0xFFDFE2EC),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF4F5FB),
    surfaceContainer = Color(0xFFEDEDF5),
    surfaceContainerHigh = Color(0xFFE9EBF4),
    surfaceContainerHighest = Color(0xFFE2E5F0),
)

/** 标准版配色，深色。 */
internal val DarkColorScheme: ColorScheme = darkColorScheme(
    primary = Color(0xFFB7C4FF),
    onPrimary = Color(0xFF00227A),
    primaryContainer = Color(0xFF1B3FA8),
    onPrimaryContainer = Color(0xFFDCE4FF),
    inversePrimary = Color(0xFF2B5BE3),
    secondary = Color(0xFFC8C2FF),
    onSecondary = Color(0xFF2B1F86),
    secondaryContainer = Color(0xFF3E3699),
    onSecondaryContainer = Color(0xFFE5E0FF),
    tertiary = Color(0xFF83D6DC),
    onTertiary = Color(0xFF00363A),
    tertiaryContainer = Color(0xFF00505A),
    onTertiaryContainer = Color(0xFFB4ECEF),
    background = Color(0xFF0B0D12),
    onBackground = Color(0xFFE6E8F0),
    surface = Color(0xFF12151D),
    onSurface = Color(0xFFE6E8F0),
    surfaceVariant = Color(0xFF262B37),
    onSurfaceVariant = Color(0xFFA6ADBE),
    surfaceTint = Color(0xFFB7C4FF),
    inverseSurface = Color(0xFFE6E8F0),
    inverseOnSurface = Color(0xFF12151D),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    outline = Color(0xFF3A4050),
    outlineVariant = Color(0xFF262B37),
    // 深色反过来：页面用最暗的 surfaceContainerLowest，卡片用亮一档的 surfaceContainer
    surfaceBright = Color(0xFF232A36),
    surfaceDim = Color(0xFF0B0D12),
    surfaceContainerLowest = Color(0xFF0B0D12),
    surfaceContainerLow = Color(0xFF171B24),
    surfaceContainer = Color(0xFF232A36),
    surfaceContainerHigh = Color(0xFF2A3240),
    surfaceContainerHighest = Color(0xFF333C4B),
)

/**
 * 数据源标识专属色彩体系
 * 来乐数据（绿色调）、恭交数据（橙色调）、初心数据（蓝色调）
 */
val DataSourceChelaileContainer = Color(0xFFE8F5E9)
val DataSourceChelaileContent = Color(0xFF2E7D32)
val DataSourceMygolbsContainer = Color(0xFFFFF3E0)
val DataSourceMygolbsContent = Color(0xFFE65100)
val DataSourceLenzContainer = Color(0xFFE3F2FD)
val DataSourceLenzContent = Color(0xFF1565C0)
