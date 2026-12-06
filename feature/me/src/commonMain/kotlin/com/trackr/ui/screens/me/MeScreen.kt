@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.trackr.ui.screens.me

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.SelectableDropdownMenuItem
import com.trackr.core.designsystem.component.TrackrMenuTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberBottomSheetState
import com.trackr.ui.bottombar.LocalBottomBarHeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import com.trackr.core.designsystem.component.LocalSegmentedShape
import com.trackr.core.designsystem.component.SegmentedGroup
import com.trackr.core.designsystem.component.SegmentedGroupScope
import com.trackr.core.designsystem.component.TrackrSwitch
import com.trackr.core.designsystem.component.clipContentTo
import com.trackr.core.designsystem.resources.Res
import com.trackr.core.designsystem.resources.ic_arrow_drop_down
import com.trackr.core.designsystem.resources.ic_chevron_right
import com.trackr.core.designsystem.resources.ic_clock
import com.trackr.core.designsystem.resources.transit_code
import com.trackr.core.designsystem.theme.TrackrShape
import com.trackr.core.designsystem.theme.TrackrTheme
import com.trackr.core.designsystem.theme.kicker
import com.trackr.core.domain.math.NearbyLocationPolicy
import com.trackr.core.model.EngineMode
import com.trackr.core.model.RailMode
import com.trackr.core.model.ThemeMode
import com.trackr.feature.me.resources.theme_title
import com.trackr.feature.me.resources.me_theme_system
import com.trackr.feature.me.resources.me_theme_light
import com.trackr.feature.me.resources.me_theme_dark
import com.trackr.core.model.ScheduledReminder
import com.trackr.core.model.TransitCodeProvider
import com.trackr.ui.icons.TrackrIcons
import com.trackr.feature.me.resources.Res as MeRes
import com.trackr.feature.me.resources.me_about_app
import com.trackr.feature.me.resources.me_about_title
import com.trackr.feature.me.resources.me_amap_title
import com.trackr.feature.me.resources.me_arrival_alert
import com.trackr.feature.me.resources.me_arrival_alert_desc
import com.trackr.feature.me.resources.me_auto_stop_after_boarding
import com.trackr.feature.me.resources.me_auto_stop_after_boarding_desc
import com.trackr.feature.me.resources.me_auto_refresh_location
import com.trackr.feature.me.resources.me_auto_refresh_location_desc
import com.trackr.feature.me.resources.me_location_accuracy
import com.trackr.feature.me.resources.me_location_accuracy_desc
import com.trackr.feature.me.resources.me_background_location
import com.trackr.feature.me.resources.me_background_location_desc_off
import com.trackr.feature.me.resources.me_background_location_desc_on
import com.trackr.feature.me.resources.me_export_boarding_trace
import com.trackr.feature.me.resources.me_export_boarding_trace_desc
import com.trackr.feature.me.resources.me_voice_alerts
import com.trackr.feature.me.resources.me_voice_alerts_desc
import com.trackr.feature.me.resources.me_data_source
import com.trackr.feature.me.resources.me_data_source_desc
import com.trackr.feature.me.resources.me_elder_mode
import com.trackr.feature.me.resources.me_elder_mode_desc
import com.trackr.feature.me.resources.me_group_display
import com.trackr.feature.me.resources.me_rail_mode
import com.trackr.feature.me.resources.me_rail_mode_desc
import com.trackr.feature.me.resources.me_group_map
import com.trackr.feature.me.resources.me_group_notify
import com.trackr.feature.me.resources.me_group_travel
import com.trackr.feature.me.resources.me_live_notify
import com.trackr.feature.me.resources.me_live_notify_desc
import com.trackr.feature.me.resources.me_lockscreen
import com.trackr.feature.me.resources.me_lockscreen_full
import com.trackr.feature.me.resources.me_lockscreen_hidden
import com.trackr.feature.me.resources.me_notify_broken
import com.trackr.feature.me.resources.me_notify_broken_channel
import com.trackr.feature.me.resources.me_notify_broken_live
import com.trackr.feature.me.resources.me_notify_broken_permission
import com.trackr.feature.me.resources.me_notify_fix
import com.trackr.feature.me.resources.me_reminders
import com.trackr.feature.me.resources.me_reminders_count
import com.trackr.feature.me.resources.me_reminders_empty
import com.trackr.feature.me.resources.me_reminders_empty_hint
import com.trackr.feature.me.resources.me_reminders_none
import com.trackr.feature.me.resources.me_live_update_desc
import com.trackr.feature.me.resources.me_live_update_name
import com.trackr.feature.me.resources.me_status_chip_off
import com.trackr.feature.me.resources.me_status_chip_on
import com.trackr.feature.me.resources.me_status_chip_settings
import com.trackr.feature.me.resources.me_status_chip_unsupported
import com.trackr.feature.me.resources.me_title
import com.trackr.feature.me.resources.me_transit_code_button
import com.trackr.feature.me.resources.me_transit_code_button_desc
import com.trackr.feature.me.resources.me_version
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

/**
 * 「设置」页（v3）：分组「显示」（长辈版开关）「出行」「通知」「地图」「关于」。
 * 无状态，只有提醒 Sheet 和实时活动说明弹窗开着是本地状态；选项类设置都就地弹下拉菜单。
 */
@Composable
fun MeScreen(
    state: MeUiState,
    onEvent: (MeEvent) -> Unit,
    modifier: Modifier = Modifier
) {
    var showRemindersSheet by rememberSaveable { mutableStateOf(false) }
    // 状态栏胶囊「去开启」的说明弹窗：只有用户自己点进来时才出现，开始追踪时不弹（issue #29）
    var showLiveUpdateGuide by rememberSaveable { mutableStateOf(false) }


    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val layoutDirection = LocalLayoutDirection.current
    val themeModeLabels = mapOf(
        ThemeMode.System to stringResource(MeRes.string.me_theme_system),
        ThemeMode.Light to stringResource(MeRes.string.me_theme_light),
        ThemeMode.Dark to stringResource(MeRes.string.me_theme_dark)
    )

    Scaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { MeMessageHost(state.userMessages, Modifier.padding(bottom = LocalBottomBarHeight.current)) { onEvent(MeEvent.MessageShown(it)) } },
        topBar = {
            LargeTopAppBar(
                title = {
                    Text(
                        text = stringResource(MeRes.string.me_title),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold
                    )
                },
                expandedHeight = 132.dp,
                scrollBehavior = scrollBehavior,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    scrolledContainerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .consumeWindowInsets(innerPadding),
            contentPadding = PaddingValues(
                start = innerPadding.calculateStartPadding(layoutDirection) + 16.dp,
                top = innerPadding.calculateTopPadding() + 8.dp,
                end = innerPadding.calculateEndPadding(layoutDirection) + 16.dp,
                bottom = innerPadding.calculateBottomPadding() + LocalBottomBarHeight.current + 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // 长辈版开关（SettingsRepository.uiMode）
            item(key = "group_display", contentType = "settings_group") {
                SettingsGroup(title = stringResource(MeRes.string.me_group_display)) {
                    item {
                        SwitchRow(
                            title = stringResource(MeRes.string.me_elder_mode),
                            subtitle = stringResource(MeRes.string.me_elder_mode_desc),
                            checked = state.elderMode,
                            onCheckedChange = { onEvent(MeEvent.SetElderMode(it)) }
                        )
                    }
                    item {
                        DropdownSettingRow(
                            title = stringResource(MeRes.string.me_rail_mode),
                            subtitle = stringResource(MeRes.string.me_rail_mode_desc),
                            value = railModeLabel(state.railMode),
                            options = RailMode.entries,
                            selected = state.railMode,
                            label = ::railModeLabel,
                            onSelect = { onEvent(MeEvent.SetRailMode(it)) }
                        )
                    }
                    item {
                        SettingRow(
                            title = stringResource(MeRes.string.theme_title),
                            value = themeModeLabels.getValue(state.themeMode),
                            onClick = { onEvent(MeEvent.OpenThemeSettings) }
                        )
                    }
                }
            }

            item(key = "group_trip", contentType = "settings_group") {
                SettingsGroup(title = stringResource(MeRes.string.me_group_travel)) {
                    // 默认数据源排在「出行」分组第一条
                    item {
                        DropdownSettingRow(
                            title = stringResource(MeRes.string.me_data_source),
                            subtitle = stringResource(MeRes.string.me_data_source_desc),
                            value = engineModeLabel(state.engineMode),
                            options = ENGINE_MODE_CHOICES,
                            selected = state.engineMode,
                            label = ::engineModeLabel,
                            onSelect = { onEvent(MeEvent.SetEngineMode(it)) }
                        )
                    }
                    // 定位相关（issue #71）：先给「要不要自动刷新」，再给「刷新时发多准的坐标」
                    item {
                        SwitchRow(
                            title = stringResource(MeRes.string.me_auto_refresh_location),
                            subtitle = stringResource(MeRes.string.me_auto_refresh_location_desc),
                            checked = state.autoRefreshLocation,
                            onCheckedChange = { onEvent(MeEvent.SetAutoRefreshLocation(it)) }
                        )
                    }
                    item {
                        DropdownSettingRow(
                            title = stringResource(MeRes.string.me_location_accuracy),
                            subtitle = stringResource(MeRes.string.me_location_accuracy_desc),
                            value = nearbyLocationPolicyLabel(state.nearbyLocationPolicy),
                            options = LOCATION_POLICY_CHOICES,
                            selected = state.nearbyLocationPolicy,
                            label = ::nearbyLocationPolicyLabel,
                            onSelect = { onEvent(MeEvent.SetNearbyLocationPolicy(it)) }
                        )
                    }
                    item {
                        SwitchRow(
                            title = stringResource(MeRes.string.me_transit_code_button),
                            subtitle = stringResource(MeRes.string.me_transit_code_button_desc),
                            checked = state.showTransitCodeButton,
                            onCheckedChange = { onEvent(MeEvent.SetShowTransitCodeButton(it)) }
                        )
                    }
                    item {
                        DropdownSettingRow(
                            title = stringResource(Res.string.transit_code),
                            value = transitCodeLabel(state.preferredTransitCode),
                            options = TransitCodeProvider.entries,
                            selected = state.preferredTransitCode,
                            label = ::transitCodeLabel,
                            onSelect = { onEvent(MeEvent.SetTransitCode(it)) }
                        )
                    }
                    item {
                        DropdownSettingRow(
                            title = stringResource(MeRes.string.me_arrival_alert),
                            subtitle = stringResource(MeRes.string.me_arrival_alert_desc),
                            value = alertThresholdLabel(state.alertThresholdStops),
                            options = ALERT_THRESHOLD_CHOICES,
                            selected = state.alertThresholdStops,
                            label = ::alertThresholdLabel,
                            onSelect = { onEvent(MeEvent.SetAlertThresholdStops(it)) }
                        )
                    }
                    item {
                        SwitchRow(
                            title = stringResource(MeRes.string.me_auto_stop_after_boarding),
                            subtitle = stringResource(MeRes.string.me_auto_stop_after_boarding_desc),
                            checked = state.autoStopAfterBoarding,
                            onCheckedChange = { onEvent(MeEvent.SetAutoStopAfterBoarding(it)) }
                        )
                    }
                    item(visible = state.backgroundLocationGranted != null) {
                        state.backgroundLocationGranted?.let { granted ->
                            SettingRow(
                                title = stringResource(MeRes.string.me_background_location),
                                subtitle = stringResource(
                                    if (granted) MeRes.string.me_background_location_desc_on
                                    else MeRes.string.me_background_location_desc_off
                                ),
                                value = stringResource(
                                    if (granted) MeRes.string.me_status_chip_on else MeRes.string.me_notify_fix
                                ),
                                valueColor = if (granted) null else TrackrTheme.colors.warn,
                                onClick = { if (!granted) onEvent(MeEvent.RequestBackgroundLocation) }
                            )
                        }
                    }
                    item(visible = state.canExportBoardingTrace) {
                        SettingRow(
                            title = stringResource(MeRes.string.me_export_boarding_trace),
                            subtitle = stringResource(MeRes.string.me_export_boarding_trace_desc),
                            onClick = { onEvent(MeEvent.ExportBoardingTrace) }
                        )
                    }
                    item {
                        SwitchRow(
                            title = stringResource(MeRes.string.me_voice_alerts),
                            subtitle = stringResource(MeRes.string.me_voice_alerts_desc),
                            checked = state.voiceAlerts,
                            onCheckedChange = { onEvent(MeEvent.SetVoiceAlerts(it)) }
                        )
                    }
                    item {
                        SettingRow(
                            title = stringResource(MeRes.string.me_reminders),
                            subtitle = state.remindersSubtitle,
                            value = if (state.reminders.isEmpty()) stringResource(MeRes.string.me_reminders_none) else stringResource(MeRes.string.me_reminders_count, state.reminders.size),
                            onClick = { showRemindersSheet = true }
                        )
                    }
                }
            }

            item(key = "group_notification", contentType = "settings_group") {
                SettingsGroup(title = stringResource(MeRes.string.me_group_notify)) {
                    item {
                        SwitchRow(
                            title = stringResource(MeRes.string.me_live_notify),
                            subtitle = stringResource(MeRes.string.me_live_notify_desc),
                            checked = state.isLiveNotificationEnabled,
                            onCheckedChange = { onEvent(MeEvent.SetLiveNotificationEnabled(it)) }
                        )
                    }
                    item {
                        SwitchRow(
                            title = stringResource(MeRes.string.me_lockscreen),
                            subtitle = if (state.showOnLockScreen) {
                                stringResource(MeRes.string.me_lockscreen_full)
                            } else {
                                stringResource(MeRes.string.me_lockscreen_hidden)
                            },
                            checked = state.showOnLockScreen,
                            onCheckedChange = { onEvent(MeEvent.SetShowOnLockScreen(it)) }
                        )
                    }
                    // 系统那边把提醒关了 / 降级了：说清楚是哪一项，点一下直达对应设置页
                    item(visible = state.notificationHealth != null) {
                        state.notificationHealth?.let { health ->
                            SettingRow(
                                title = stringResource(MeRes.string.me_notify_broken),
                                subtitle = when {
                                    !health.notificationsEnabled ->
                                        stringResource(MeRes.string.me_notify_broken_permission)
                                    !health.alertChannelAudible ->
                                        stringResource(MeRes.string.me_notify_broken_channel)
                                    else -> stringResource(MeRes.string.me_notify_broken_live)
                                },
                                value = stringResource(MeRes.string.me_notify_fix),
                                valueColor = TrackrTheme.colors.warn,
                                onClick = { onEvent(MeEvent.OpenAlertChannelSettings) }
                            )
                        }
                    }
                    item(visible = state.liveUpdate != null) {
                        state.liveUpdate?.let { liveUpdate ->
                            SettingRow(
                                title = stringResource(MeRes.string.me_live_update_name),
                                subtitle = if (liveUpdate.supported) {
                                    stringResource(MeRes.string.me_live_update_desc)
                                } else {
                                    stringResource(MeRes.string.me_status_chip_unsupported)
                                },
                                value = when {
                                    !liveUpdate.supported -> stringResource(MeRes.string.me_status_chip_settings)
                                    liveUpdate.allowed -> stringResource(MeRes.string.me_status_chip_on)
                                    else -> stringResource(MeRes.string.me_status_chip_off)
                                },
                                valueColor = if (liveUpdate.supported && !liveUpdate.allowed) {
                                    TrackrTheme.colors.warn
                                } else {
                                    null
                                },
                                // 支持但没开：先说明开了有什么用，再去系统设置；已开 / 不支持直接跳设置
                                onClick = {
                                    if (liveUpdate.supported && !liveUpdate.allowed) {
                                        showLiveUpdateGuide = true
                                    } else {
                                        onEvent(MeEvent.OpenLiveUpdateSettings)
                                    }
                                }
                            )
                        }
                    }
                }
            }

            item(key = "group_map", contentType = "settings_group") {
                SettingsGroup(title = stringResource(MeRes.string.me_group_map)) {
                    item {
                        SettingRow(
                            title = stringResource(MeRes.string.me_amap_title),
                            subtitle = state.amapKeyStatus,
                            onClick = { onEvent(MeEvent.OpenAmapKey) },
                            modifier = Modifier.testTag("row_amap_key"),
                            subtitleModifier = Modifier.testTag("text_amap_key_status")
                        )
                    }
                }
            }

            item(key = "group_about", contentType = "settings_group") {
                SettingsGroup(title = stringResource(MeRes.string.me_about_title)) {
                    item {
                        SettingRow(
                            title = stringResource(MeRes.string.me_about_app),
                            value = state.versionName?.let { stringResource(MeRes.string.me_version, it) },
                            onClick = { onEvent(MeEvent.OpenAbout) }
                        )
                    }
                }
            }
        }
    }

    val liveUpdateStatus = state.liveUpdate
    if (showLiveUpdateGuide && liveUpdateStatus != null) {
        LiveUpdateGuideDialog(
            onDismissRequest = { showLiveUpdateGuide = false },
            onGoToSettings = {
                showLiveUpdateGuide = false
                onEvent(MeEvent.OpenLiveUpdateSettings)
            }
        )
    }

    if (showRemindersSheet) {
        RemindersSheet(
            reminders = state.reminders,
            onDismiss = { showRemindersSheet = false },
            onToggle = { id, enabled -> onEvent(MeEvent.ToggleReminder(id, enabled)) },
            onOpen = { id ->
                showRemindersSheet = false
                onEvent(MeEvent.OpenReminder(id))
            }
        )
    }
}

private fun transitCodeLabel(provider: TransitCodeProvider): String = when (provider) {
    TransitCodeProvider.ASK_ALWAYS -> "每次询问"
    TransitCodeProvider.ALIPAY -> "支付宝"
    TransitCodeProvider.UNIONPAY -> "云闪付"
}

private fun alertThresholdLabel(stops: Int): String = "提前 $stops 站"

private fun railModeLabel(mode: RailMode): String = when (mode) {
    RailMode.Horizontal -> "横排"
    RailMode.Vertical -> "竖排"
}

/**
 * 附近站出网坐标的精度档位（issue #71）。文案和 `NearbyLocationPolicy` 的注释对齐：
 * 说的是**发出去**的坐标，不是本地用的那份。
 */
private fun nearbyLocationPolicyLabel(policy: NearbyLocationPolicy): String = when (policy) {
    NearbyLocationPolicy.PRECISE -> "精确"
    NearbyLocationPolicy.NEIGHBORHOOD -> "模糊"
    NearbyLocationPolicy.CITY_CENTER -> "仅城市中心"
}

/**
 * 设置里能选的档位。`CITY_CENTER` 不在里面：它要城市中心点，而 ApiClient 这一层只拿得到城市 id / 名字，
 * 拿不到中心坐标，放出来就成了「写着仅城市中心、实际还是百米网格」的假选项。等中心点接通再放。
 */
private val LOCATION_POLICY_CHOICES = listOf(
    NearbyLocationPolicy.PRECISE,
    NearbyLocationPolicy.NEIGHBORHOOD
)

private fun engineModeLabel(mode: EngineMode): String = mode.displayName

/**
 * 「默认数据源」下拉的选项顺序：恭交数据在最前（它同时也是默认值），来乐数据其次，初心最后。
 * 不用 `EngineMode.entries`——枚举本身是 来乐 / 恭交 / 初心，摆进菜单里读着不顺。
 */
private val ENGINE_MODE_CHOICES = listOf(
    EngineMode.MYGOLBS,
    EngineMode.CHELAILE,
    EngineMode.LENZ
)

/**
 * 一组设置：小号主色组标题 + 一组「切开的卡片」。
 * 组内每项之间只有 2dp、首尾外圆角、中间内圆角（见 [SegmentedGroup]），
 * 读完是一整块板子，而不是一叠各自独立的白卡。
 *
 * @param value 组标题右侧的当前值，套一圈 `secondaryContainer` 胶囊——和行右侧的值同一套取色
 */
@Composable
internal fun SettingsGroup(
    title: String,
    value: String? = null,
    content: SegmentedGroupScope.() -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 8.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f)
            )
            if (value != null) {
                Surface(
                    shape = TrackrShape.pill,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ) {
                    Text(
                        text = value,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                    )
                }
            }
        }
        SegmentedGroup(content = content)
    }
}

/** 行的左边：标题 + 可选副标题 */
@Composable
internal fun RowTexts(
    title: String,
    subtitle: String?,
    modifier: Modifier = Modifier,
    subtitleModifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
        if (subtitle != null) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = subtitleModifier.padding(top = 2.dp)
            )
        }
    }
}

/** 可点的行：标题、副标题，右边值 + 箭头（[trailing] 给了就整块换掉右侧内容） */
@Composable
internal fun SettingRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    value: String? = null,
    valueColor: Color? = null,
    subtitleModifier: Modifier = Modifier,
    dropdown: Boolean = false,
    trailing: (@Composable () -> Unit)? = null
) {
    Surface(
        onClick = onClick,
        shape = LocalSegmentedShape.current,
        color = TrackrTheme.cardContainer,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RowTexts(
                title = title,
                subtitle = subtitle,
                modifier = Modifier.weight(1f),
                subtitleModifier = subtitleModifier
            )
            if (trailing != null) {
                Spacer(Modifier.width(12.dp))
                trailing()
            } else {
                if (value != null) {
                    Spacer(Modifier.width(12.dp))
                    // 值套一圈胶囊：和收藏栏「全部」chip 同一套取色（secondaryContainer），
                    // 一眼能看出「这里是个可选的值」，也不再是一行飘着的蓝字
                    Surface(
                        shape = TrackrShape.pill,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = valueColor ?: MaterialTheme.colorScheme.onSecondaryContainer,
                    ) {
                        Text(
                            text = value,
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.End,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                        )
                    }
                }
                // 下拉行不画箭头：值本身就是「这里可以点」，和 KernelSU 一致；只有跳页的行才留 >
                if (!dropdown) {
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        imageVector = vectorResource(Res.drawable.ic_chevron_right),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

/**
 * 选项行 + 就地下拉菜单：点行弹出，选中即写回并关闭，当前项打勾。
 * 菜单的锚点跟着手指走：按下那一刻的位置就是菜单左上角，而不是固定在行尾或屏幕某个角落。
 */
@Composable
private fun <T> DropdownSettingRow(
    title: String,
    value: String,
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null
) {
    var expanded by remember { mutableStateOf(false) }
    var tap by remember { mutableStateOf(Offset.Zero) }
    Box(
        modifier = modifier
            .fillMaxWidth()
            // 只「看」不「吃」指针事件：Initial 阶段记下按下的位置，行本身的点击照常触发
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull()
                            ?: continue
                        if (change.pressed && !change.previousPressed) tap = change.position
                    }
                }
            }
    ) {
        SettingRow(
            title = title,
            subtitle = subtitle,
            value = value,
            dropdown = true,
            onClick = { expanded = true }
        )
        // 零尺寸盒子放在点击处当锚点，菜单就从手指下面弹出
        Box(modifier = Modifier.offset { IntOffset(tap.x.roundToInt(), tap.y.roundToInt()) }) {
            // 菜单三处圆角压回 M3 默认（容器 16 / 选中项 12 / 未选中项 4）= KernelSU 的取值。
            // 我们的形状阶梯整体放大过一档，直接套会比 KernelSU 圆一大圈，所以只在这里覆盖。
            TrackrMenuTheme {
                // 照 KernelSU 的结构：Popup 本身不画底（没有描边、没有内边距），
                // 容器交给 DropdownMenuGroup，选项的圆角跟容器共用同一套 MenuDefaults 形状，
                // 所以第一项/最后一项的选中色块正好贴着菜单的上下圆角，不会「糊在一起」。
                DropdownMenuPopup(
                    expanded = expanded,
                    onDismissRequest = { expanded = false },
                ) {
                    DropdownMenuGroup(
                        shapes = MenuDefaults.groupShape(index = 0, count = 1),
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                    ) {
                        options.forEachIndexed { index, option ->
                            val isSelected = option == selected
                            SelectableDropdownMenuItem(
                                selected = isSelected,
                                onClick = {
                                    expanded = false
                                    if (!isSelected) onSelect(option)
                                },
                                text = { Text(text = label(option)) },
                                shapes = MenuDefaults.itemShape(index = index, count = options.size),
                                // 选中底色用 secondaryContainer（跟首页 chip、开关选中态同一套），
                                // 不用默认的 tertiaryContainer——蓝种子下那是粉紫，跟整页不搭
                                colors = MenuDefaults.selectableItemColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    selectedLeadingIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                ),
                                // 只有选中项前面有勾：没选中的文字和勾的左沿对齐，和 KernelSU 一致
                                selectedLeadingIcon = {
                                    Icon(
                                        imageVector = TrackrIcons.Check,
                                        contentDescription = null,
                                        modifier = Modifier.size(MenuDefaults.LeadingIconSize),
                                    )
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 开关行：整行可点 */
@Composable
private fun SwitchRow(
    title: String,
    subtitle: String?,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    // 底色用 background 而不是 Surface：Surface 会套一层 clip，
    // 圆角一变成非等角（首尾 16dp、中间 4dp）行内的 toggleable 就收不到点击了。
    // 但 background 自己不裁水波纹，必须补一层「只裁绘制、不裁命中」的裁剪，否则涟漪会从圆角外溢。
    val shape = LocalSegmentedShape.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(TrackrTheme.cardContainer, shape)
            .clipContentTo(shape)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .heightIn(min = 56.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RowTexts(title = title, subtitle = subtitle, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(12.dp))
        TrackrSwitch(checked = checked, onCheckedChange = null)
    }
}

/** 定时提醒列表：开关在这里，改和删在编辑页 */
@Composable
private fun RemindersSheet(
    reminders: List<ScheduledReminder>,
    onDismiss: () -> Unit,
    onToggle: (id: String, enabled: Boolean) -> Unit,
    onOpen: (id: String) -> Unit
) {
    // 跳过半展开：锚点只有收起 / 完全展开
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(MeRes.string.me_reminders),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = stringResource(MeRes.string.me_reminders_count, reminders.size),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (reminders.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = vectorResource(Res.drawable.ic_clock),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(40.dp)
                )
                Text(
                    text = stringResource(MeRes.string.me_reminders_empty),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(top = 12.dp)
                )
                Text(
                    text = stringResource(MeRes.string.me_reminders_empty_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp)
            ) {
                items(
                    items = reminders,
                    key = { it.id },
                    contentType = { "reminder" }
                ) { reminder ->
                    ReminderItem(
                        reminder = reminder,
                        onToggle = { onToggle(reminder.id, it) },
                        onClick = { onOpen(reminder.id) }
                    )
                }
            }
        }
    }
}

/** 一条提醒：时间、重复标签、线路、上车站；关着的变淡 */
@Composable
private fun ReminderItem(
    reminder: ScheduledReminder,
    onToggle: (Boolean) -> Unit,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("reminder_${reminder.id}")
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .alpha(if (reminder.enabled) 1f else 0.5f)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = reminder.formatTime(),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.width(8.dp))
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = shortRepeatText(reminder.daysOfWeek),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
            Text(
                text = if (reminder.isRouteReminder) {
                    if (reminder.endStopName.isNotBlank() && !reminder.lineName.contains(reminder.endStopName)) {
                        "${reminder.lineName} · ${reminder.endStopName}"
                    } else {
                        reminder.lineName
                    }
                } else {
                    "${reminder.lineName} → ${reminder.endStopName}"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(top = 2.dp)
            )
            Text(
                text = buildString {
                    if (reminder.targetStopName.isNotBlank()) {
                        append(if (reminder.isRouteReminder) "${reminder.targetStopName} 候车" else "${reminder.targetStopName} 上车")
                    }
                    if (reminder.autoStartLiveTracking) {
                        if (isNotEmpty()) append(" · ")
                        append("到点自动追踪")
                    }
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.width(12.dp))
        TrackrSwitch(checked = reminder.enabled, onCheckedChange = onToggle)
    }
}
