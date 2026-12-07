@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.trackr.ui.screens.me

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.trackr.core.designsystem.component.ColorPickerDialog
import com.trackr.core.designsystem.component.SegmentedCard
import com.trackr.core.designsystem.component.SegmentedOuterRadius
import com.trackr.core.designsystem.component.TopBarIconButton
import com.trackr.core.designsystem.component.TrackrSwitch
import com.trackr.core.designsystem.component.parseRgbHex
import com.trackr.core.designsystem.component.rgbHex
import com.trackr.core.designsystem.resources.Res as DsRes
import com.trackr.core.designsystem.resources.action_back
import com.trackr.core.designsystem.resources.color_picker_pick_color
import com.trackr.core.designsystem.resources.ic_back
import com.trackr.core.designsystem.resources.ic_check
import com.trackr.core.designsystem.resources.ic_qr_code
import com.trackr.core.designsystem.resources.transit_code
import com.trackr.core.designsystem.theme.*
import com.trackr.core.domain.arrival.ArrivalTone
import com.trackr.core.model.*
import com.trackr.feature.me.resources.*
import com.trackr.ui.components.arrival.ArrivalTrailing
import com.trackr.ui.components.arrival.ArrivalUi
import com.trackr.ui.components.arrival.LineBadge
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

/**
 * 「主题与颜色」：和「设置」页同一套语言——小号主色组标题、切开的卡片组（组内 2dp、
 * 首尾外圆角）、右侧值套胶囊、选中态统一 `secondaryContainer`。
 *
 * 没有描边、没有 Tab、没有 OutlinedCard：选项一律是「胶囊 + 容器色」，
 * 点一下就生效（仓库即真相，这里只有颜色草稿和弹窗开关是本地状态）。
 */
@Composable
fun ThemeSettingsScreen(
    state: ThemeSettingsUiState,
    onEvent: (ThemeSettingsEvent) -> Unit,
    modifier: Modifier = Modifier,
    systemColors: SystemThemeColors? = rememberSystemThemeColors(),
) {
    val dimens = TrackrTheme.dimens
    val colors = state.colors
    val nativeSystem = colors.source == ThemeColorSource.System && colors.followSystem && systemColors != null
    val seed = themeSeedColor(colors, systemColors)
    val enabled = !state.elderMode
    val styleName = stringResource(styleLabel(colors.style))
    val seedName = when (colors.source) {
        ThemeColorSource.System -> stringResource(if (nativeSystem) Res.string.theme_follow else systemSeedLabel(colors.systemSeed))
        ThemeColorSource.Preset -> stringResource(seedLabel(colors.preset))
        ThemeColorSource.Custom -> stringResource(Res.string.theme_custom)
    }

    Scaffold(
        modifier = modifier,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(Res.string.theme_title),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    TopBarIconButton(
                        icon = vectorResource(DsRes.drawable.ic_back),
                        contentDescription = stringResource(DsRes.string.action_back),
                        onClick = { onEvent(ThemeSettingsEvent.Back) },
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                .testTag("theme_settings"),
            contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            item("preview") {
                ThemePreview(seedName = seedName, styleName = styleName, nativeSystem = nativeSystem)
            }

            item("group_mode") {
                SettingsGroup(title = stringResource(Res.string.theme_mode)) {
                    item {
                        // 明暗模式在长辈版里也能改（长辈版锁的是配色，不是明暗），所以这里不跟 [enabled]
                        ChoicePills(
                            options = ThemeMode.entries,
                            selected = state.mode,
                            label = { stringResource(modeLabel(it)) },
                            enabled = true,
                            tag = { "theme_mode_${it.name}" },
                            onSelect = { onEvent(ThemeSettingsEvent.SetMode(it)) },
                        )
                    }
                }
            }

            if (state.elderMode) item("elder_notice") {
                Text(
                    text = stringResource(Res.string.theme_elder),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )
            }

            item("group_colors") {
                SettingsGroup(
                    title = stringResource(Res.string.theme_colors),
                    value = if (nativeSystem) null else rgbHex(seed.toArgb() and 0xFFFFFF),
                ) {
                    item {
                        ChoicePills(
                            options = ThemeColorSource.entries,
                            selected = colors.source,
                            label = { stringResource(sourceLabel(it)) },
                            enabled = enabled,
                            tag = { "theme_source_${it.name}" },
                            onSelect = { onEvent(ThemeSettingsEvent.SetSource(it)) },
                        )
                    }
                    when (colors.source) {
                        ThemeColorSource.Preset -> item {
                            SeedChoices(
                                choices = ThemeSeed.entries.toList(),
                                color = { Color(0xFF000000L or it.rgb.toLong()) },
                                label = { stringResource(seedLabel(it)) },
                                isSelected = { it == colors.preset },
                                enabled = enabled,
                                onSelect = { onEvent(ThemeSettingsEvent.SetPreset(it)) },
                            )
                        }

                        ThemeColorSource.System -> if (systemColors == null) {
                            item {
                                Text(
                                    text = stringResource(Res.string.theme_system_unavailable),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp)
                                )
                            }
                        } else {
                            item {
                                // 开关行：整行可点，和设置页的 SwitchRow 一样
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 18.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = stringResource(Res.string.theme_follow),
                                            style = MaterialTheme.typography.bodyLarge
                                        )
                                        Text(
                                            text = stringResource(Res.string.theme_follow_desc),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(top = 2.dp)
                                        )
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    TrackrSwitch(
                                        checked = colors.followSystem,
                                        onCheckedChange = { if (enabled) onEvent(ThemeSettingsEvent.FollowSystem) },
                                        enabled = enabled,
                                    )
                                }
                            }
                            item {
                                Column {
                                    Text(
                                        text = stringResource(Res.string.theme_system_pick),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 16.dp)
                                    )
                                    SeedChoices(
                                        choices = SystemThemeSeed.entries.toList(),
                                        color = systemColors::seed,
                                        label = { stringResource(systemSeedLabel(it)) },
                                        isSelected = { !colors.followSystem && it == colors.systemSeed },
                                        enabled = enabled,
                                        onSelect = { onEvent(ThemeSettingsEvent.SetSystemSeed(it)) },
                                    )
                                }
                            }
                        }

                        ThemeColorSource.Custom -> item {
                            CustomColorField(colors.customRgb, enabled) {
                                onEvent(ThemeSettingsEvent.SetCustomColor(it))
                            }
                        }
                    }
                }
            }

            if (nativeSystem) item("system_style") {
                // 跟随系统时风格由系统决定：给一张说明卡，而不是一组点了没用的选项
                Surface(
                    shape = RoundedCornerShape(SegmentedOuterRadius),
                    color = TrackrTheme.cardContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("theme_system_managed"),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = stringResource(Res.string.theme_style_managed),
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = stringResource(Res.string.theme_style_managed_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else item("group_style") {
                SettingsGroup(
                    title = stringResource(Res.string.theme_style),
                    value = styleName,
                ) {
                    item {
                        StyleChoices(
                            seed = seed,
                            selected = colors.style,
                            enabled = enabled,
                            compact = state.elderMode,
                            onSelect = { onEvent(ThemeSettingsEvent.SetStyle(it)) },
                        )
                    }
                    item {
                        Text(
                            text = stringResource(styleDescription(colors.style)),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp)
                        )
                    }
                }
            }

            item("saved") {
                Text(
                    text = stringResource(Res.string.theme_saved),
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/**
 * 一排胶囊选项（模式 / 颜色来源）。
 *
 * 选中态用 `secondaryContainer`——和收藏栏的「全部」chip、设置行右侧的值、排序切换完全同一套取色，
 * 整页只有一种「选中」的颜色，不用再靠描边或下划线区分。
 */
@Composable
private fun <T> ChoicePills(
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    enabled: Boolean,
    tag: (T) -> String,
    onSelect: (T) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 14.dp)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEach { option ->
            val isSelected = option == selected
            val name = label(option)
            Surface(
                onClick = { if (!isSelected) onSelect(option) },
                enabled = enabled,
                shape = TrackrShape.pill,
                color = if (isSelected) {
                    MaterialTheme.colorScheme.secondaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
                contentColor = if (isSelected) {
                    MaterialTheme.colorScheme.onSecondaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier
                    .weight(1f)
                    .testTag(tag(option))
                    .semantics {
                        this.selected = isSelected
                        role = Role.RadioButton
                    },
            ) {
                Box(
                    modifier = Modifier.padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(text = name, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
            }
        }
    }
}

/** 色板：色块 + 名称，选中的那格套一层 `secondaryContainer` 底 */
@Composable
private fun <T> SeedChoices(
    choices: List<T>,
    color: (T) -> Color,
    label: @Composable (T) -> String,
    isSelected: (T) -> Boolean,
    enabled: Boolean,
    onSelect: (T) -> Unit,
) {
    val dimens = TrackrTheme.dimens
    val cellShape = MaterialTheme.shapes.medium
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = (maxWidth / dimens.minTouchTarget).toInt().coerceIn(1, choices.size)
        Column(
            modifier = Modifier
                .padding(horizontal = 12.dp, vertical = 14.dp)
                .selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(dimens.spaceS)
        ) {
            choices.chunked(columns).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(dimens.spaceS)) {
                    row.forEach { choice ->
                        val selected = isSelected(choice)
                        val swatch = color(choice)
                        val name = label(choice)
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                // 圆角裁一层：按压水波纹跟着格子的形状走，不会画成方角
                                .clip(cellShape)
                                .clickable(enabled = enabled) { onSelect(choice) }
                                .testTag("theme_seed_$choice")
                                .semantics {
                                    this.selected = selected
                                    role = Role.RadioButton
                                    contentDescription = name
                                }
                                .padding(vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            // 选中光环：比色块大一圈的**圆**，而不是整格的圆角矩形底。
                            // 原来那层 secondaryContainer 底是整格宽，比色块宽一大截，看着像溢出色块。
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .background(
                                        color = if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                                        shape = CircleShape,
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .background(swatch, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (selected) {
                                        Icon(
                                            imageVector = vectorResource(DsRes.drawable.ic_check),
                                            contentDescription = null,
                                            tint = if (swatch.luminance() > 0.4f) Color.Black else Color.White,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                            Text(
                                text = name,
                                style = MaterialTheme.typography.labelSmall,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(top = 6.dp)
                            )
                        }
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

/** 风格网格：每格一块迷你配色样张 + 名称，选中的那格换成 `secondaryContainer` 底 */
@Composable
private fun StyleChoices(
    seed: Color,
    selected: ThemeColorStyle,
    enabled: Boolean,
    compact: Boolean,
    onSelect: (ThemeColorStyle) -> Unit,
) {
    val dimens = TrackrTheme.dimens
    val dark = TrackrTheme.isDark
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = if (maxWidth >= 300.dp && !compact) 3 else 2
        val styles = ThemeColorStyle.entries.toList()
        Column(
            modifier = Modifier
                .padding(horizontal = 12.dp, vertical = 14.dp)
                .selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(dimens.spaceS)
        ) {
            styles.chunked(columns).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(dimens.spaceS)) {
                    row.forEach { style ->
                        StyleChoice(
                            style = style,
                            seed = seed,
                            selected = style == selected,
                            enabled = enabled,
                            dark = dark,
                            modifier = Modifier.weight(1f),
                            onClick = { onSelect(style) },
                        )
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun StyleChoice(
    style: ThemeColorStyle,
    seed: Color,
    selected: Boolean,
    enabled: Boolean,
    dark: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val scheme = remember(seed, style, dark) { generatedThemeColorScheme(seed, style, dark) }
    val shape = MaterialTheme.shapes.medium
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = shape,
        color = if (selected) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        modifier = modifier
            .testTag("theme_style_${style.name}")
            .semantics {
                this.selected = selected
                role = Role.RadioButton
            },
    ) {
        Column(
            modifier = Modifier.padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // 迷你配色样张：没有现成组件能表达「一整套生成的配色」，这块是示意
            Surface(color = scheme.surface, shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth()) {
                Box(Modifier.height(48.dp).padding(6.dp)) {
                    Surface(color = scheme.secondaryContainer, shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxSize()) {
                        Column(Modifier.padding(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Box(Modifier.fillMaxWidth(0.5f).height(4.dp).background(scheme.onSecondaryContainer, MaterialTheme.shapes.small))
                            Box(Modifier.width(24.dp).height(10.dp).background(scheme.primary, MaterialTheme.shapes.small))
                        }
                    }
                    Box(Modifier.align(Alignment.BottomEnd).padding(4.dp).size(14.dp).background(scheme.tertiary, MaterialTheme.shapes.small))
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(styleLabel(style)),
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    modifier = Modifier.weight(1f)
                )
                if (selected) {
                    Icon(
                        imageVector = vectorResource(DsRes.drawable.ic_check),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

/**
 * 效果预览：一张真卡片，用当前配色画一条线路行 + 两个按钮。
 * 底色跟其他卡一样是 `cardContainer`，里面那块用 `surfaceContainerLow`，看得出层次。
 */
@Composable
private fun ThemePreview(seedName: String, styleName: String, nativeSystem: Boolean) {
    val dims = TrackrTheme.dimens
    val scheme = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(dims.spaceS)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(Res.string.theme_preview),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = if (nativeSystem) seedName else "$seedName · $styleName",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
        SegmentedCard {
            Column(
                modifier = Modifier.padding(dims.cardPadding),
                verticalArrangement = Arrangement.spacedBy(dims.spaceM)
            ) {
                Surface(
                    shape = TrackrShape.pill,
                    color = scheme.secondaryContainer,
                    contentColor = scheme.onSecondaryContainer,
                ) {
                    Text(
                        text = stringResource(Res.string.theme_preview_favorites),
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = scheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(dims.spaceM),
                        verticalArrangement = Arrangement.spacedBy(dims.spaceS)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            LineBadge("M204")
                            Spacer(Modifier.width(dims.spaceS))
                            Text(
                                text = stringResource(Res.string.theme_preview_towards),
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f)
                            )
                            ArrivalTrailing(
                                ArrivalUi(
                                    stringResource(Res.string.theme_preview_arriving),
                                    stringResource(Res.string.theme_preview_distance),
                                    ArrivalTone.Go
                                )
                            )
                        }
                        Row(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = stringResource(Res.string.theme_preview_other),
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = stringResource(Res.string.theme_preview_last),
                                style = MaterialTheme.typography.bodySmall,
                                color = TrackrTheme.colors.warn
                            )
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(dims.spaceS)) {
                    Button(
                        onClick = {},
                        enabled = false,
                        shape = TrackrShape.pill,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            disabledContainerColor = scheme.primary,
                            disabledContentColor = scheme.onPrimary
                        )
                    ) {
                        Text(stringResource(Res.string.theme_preview_track))
                    }
                    FilledTonalButton(
                        onClick = {},
                        enabled = false,
                        shape = TrackrShape.pill,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            disabledContainerColor = scheme.tertiaryContainer,
                            disabledContentColor = scheme.onTertiaryContainer
                        )
                    ) {
                        Icon(vectorResource(DsRes.drawable.ic_qr_code), null, Modifier.size(16.dp))
                        Spacer(Modifier.width(dims.spaceXs))
                        Text(stringResource(DsRes.string.transit_code))
                    }
                }
            }
        }
    }
}

@Composable
private fun CustomColorField(rgb: Int, enabled: Boolean, onColor: (Int) -> Unit) {
    var text by rememberSaveable { mutableStateOf(rgbHex(rgb)) }
    var picker by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(rgb) { if (parseRgbHex(text) != rgb) text = rgbHex(rgb) }
    val pickColorLabel = stringResource(DsRes.string.color_picker_pick_color)
    Column(
        modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(TrackrTheme.dimens.spaceM)
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(TrackrTheme.dimens.spaceM),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                onClick = { picker = true },
                enabled = enabled,
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .size(56.dp)
                    .testTag("theme_pick_color")
                    .semantics { contentDescription = pickColorLabel },
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Box(
                        Modifier
                            .size(30.dp)
                            .background(Color(0xFF000000L or rgb.toLong()), CircleShape)
                    )
                }
            }
            OutlinedTextField(
                value = text,
                onValueChange = { value -> text = value; parseRgbHex(value)?.let(onColor) },
                enabled = enabled,
                singleLine = true,
                modifier = Modifier.weight(1f).testTag("theme_hex"),
                label = { Text(stringResource(Res.string.theme_hex)) },
                shape = MaterialTheme.shapes.medium,
                isError = parseRgbHex(text) == null,
            )
        }
        if (parseRgbHex(text) == null) {
            Text(
                text = stringResource(Res.string.theme_hex_error),
                modifier = Modifier.testTag("theme_hex_error"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }
    }
    if (picker) {
        ColorPickerDialog(rgb, onDismiss = { picker = false }, onColor = { onColor(it); picker = false })
    }
}

private fun modeLabel(mode: ThemeMode): StringResource = when (mode) {
    ThemeMode.System -> Res.string.me_theme_system
    ThemeMode.Light -> Res.string.me_theme_light
    ThemeMode.Dark -> Res.string.me_theme_dark
}

private fun sourceLabel(source: ThemeColorSource): StringResource = when (source) {
    ThemeColorSource.System -> Res.string.theme_system
    ThemeColorSource.Preset -> Res.string.theme_preset
    ThemeColorSource.Custom -> Res.string.theme_custom
}

private fun seedLabel(seed: ThemeSeed): StringResource = when (seed) {
    ThemeSeed.Blue -> Res.string.theme_blue
    ThemeSeed.Teal -> Res.string.theme_teal
    ThemeSeed.Purple -> Res.string.theme_purple
    ThemeSeed.Rose -> Res.string.theme_rose
    ThemeSeed.Orange -> Res.string.theme_orange
    ThemeSeed.Gray -> Res.string.theme_gray
}

private fun systemSeedLabel(seed: SystemThemeSeed): StringResource = when (seed) {
    SystemThemeSeed.Primary -> Res.string.theme_primary
    SystemThemeSeed.Secondary -> Res.string.theme_secondary
    SystemThemeSeed.Tertiary -> Res.string.theme_tertiary
}

private fun styleLabel(style: ThemeColorStyle): StringResource = when (style) {
    ThemeColorStyle.TonalSpot -> Res.string.theme_tonal
    ThemeColorStyle.Neutral -> Res.string.theme_neutral
    ThemeColorStyle.Vibrant -> Res.string.theme_vibrant
    ThemeColorStyle.Expressive -> Res.string.theme_expressive
    ThemeColorStyle.Fidelity -> Res.string.theme_fidelity
    ThemeColorStyle.Content -> Res.string.theme_content
    ThemeColorStyle.Monochrome -> Res.string.theme_monochrome
    ThemeColorStyle.Rainbow -> Res.string.theme_rainbow
    ThemeColorStyle.FruitSalad -> Res.string.theme_fruit
}

private fun styleDescription(style: ThemeColorStyle): StringResource = when (style) {
    ThemeColorStyle.TonalSpot -> Res.string.theme_tonal_desc
    ThemeColorStyle.Neutral -> Res.string.theme_neutral_desc
    ThemeColorStyle.Vibrant -> Res.string.theme_vibrant_desc
    ThemeColorStyle.Expressive -> Res.string.theme_expressive_desc
    ThemeColorStyle.Fidelity -> Res.string.theme_fidelity_desc
    ThemeColorStyle.Content -> Res.string.theme_content_desc
    ThemeColorStyle.Monochrome -> Res.string.theme_monochrome_desc
    ThemeColorStyle.Rainbow -> Res.string.theme_rainbow_desc
    ThemeColorStyle.FruitSalad -> Res.string.theme_fruit_desc
}
