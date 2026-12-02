package com.trackr.core.designsystem.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamicColorScheme
import com.materialkolor.dynamiccolor.ColorSpec
import com.trackr.core.model.SystemThemeSeed
import com.trackr.core.model.ThemeColorSource
import com.trackr.core.model.ThemeColorStyle
import com.trackr.core.model.ThemeColors

@Immutable
data class SystemThemeColors(
    val light: ColorScheme,
    val dark: ColorScheme,
    val primarySeed: Color,
    val secondarySeed: Color,
    val tertiarySeed: Color,
) {
    fun seed(choice: SystemThemeSeed): Color = when (choice) {
        SystemThemeSeed.Primary -> primarySeed
        SystemThemeSeed.Secondary -> secondarySeed
        SystemThemeSeed.Tertiary -> tertiarySeed
    }
}

/** Null on platforms without Android system palettes. Reads configuration so overlay changes refresh it. */
@Composable
expect fun rememberSystemThemeColors(): SystemThemeColors?

fun themeSeedColor(colors: ThemeColors, system: SystemThemeColors?): Color = when (colors.source) {
    ThemeColorSource.System -> system?.seed(colors.systemSeed) ?: Color(0xFF000000L or colors.preset.rgb.toLong())
    ThemeColorSource.Preset -> Color(0xFF000000L or colors.preset.rgb.toLong())
    ThemeColorSource.Custom -> Color(0xFF000000L or colors.normalized().customRgb.toLong())
}

/** The same MCU spec as the approved mockup; all nine styles use the actual palette algorithm. */
fun generatedThemeColorScheme(seed: Color, style: ThemeColorStyle, dark: Boolean): ColorScheme =
    dynamicColorScheme(
        seedColor = seed,
        isDark = dark,
        style = PaletteStyle.valueOf(style.name),
        specVersion = ColorSpec.SpecVersion.SPEC_2021,
    ).withCardSurfaces(dark)

/**
 * 把「页面」和「卡片」重新绑到容器色阶上。
 *
 * MCU（materialkolor 生成、以及系统动态取色）给出的 `background`、`surface`、`surfaceBright`
 * 是同一个近白色（蓝种子下都是 #FAF8FF），卡片压上去等于隐形；深色下 `surfaceDim` 又和
 * `background` 同色。所以这里不按那三个语义位取色，而是固定成容器色阶的两端：
 *
 * - 浅色：页面 = `surfaceContainer`（灰一档）、卡片 = `surfaceContainerLowest`（纯白）
 * - 深色：页面 = `surfaceContainerLowest`（最暗）、卡片 = `surfaceContainer`（亮一档）
 *
 * 只覆盖这两个位置，其余 Token 保持算法原样，换任何种子 / 风格都不会再「卡片消失」。
 */
fun ColorScheme.withCardSurfaces(dark: Boolean): ColorScheme = if (dark) {
    copy(background = surfaceContainerLowest, surfaceBright = surfaceContainer)
} else {
    copy(background = surfaceContainer, surfaceBright = surfaceContainerLowest)
}

@Composable
fun rememberThemeColorScheme(
    colors: ThemeColors,
    dark: Boolean,
    system: SystemThemeColors? = rememberSystemThemeColors(),
): ColorScheme {
    val seed = themeSeedColor(colors, system)
    return remember(colors, dark, system, seed) {
        if (colors.source == ThemeColorSource.System && colors.followSystem && system != null) {
            // 系统动态取色同样是「三个近白」，一样要重新绑页面/卡片
            (if (dark) system.dark else system.light).withCardSurfaces(dark)
        } else {
            generatedThemeColorScheme(seed, colors.style, dark)
        }
    }
}
