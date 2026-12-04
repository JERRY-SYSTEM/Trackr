package com.trackr.ui.screens.stopdetail

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.ui.platform.testTag
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.trackr.core.designsystem.resources.Res
import com.trackr.core.designsystem.resources.action_back
import com.trackr.core.designsystem.resources.action_boarded
import com.trackr.core.designsystem.resources.action_end
import com.trackr.core.designsystem.resources.action_favorite
import com.trackr.core.designsystem.resources.action_retry
import com.trackr.core.designsystem.resources.action_unfavorite
import com.trackr.core.designsystem.resources.transit_code
import com.trackr.core.designsystem.component.TrackrPullToRefreshIndicator
import com.trackr.core.designsystem.component.LocalSegmentedShape
import com.trackr.core.designsystem.component.SegmentedGap
import com.trackr.core.designsystem.component.segmentedShape
import com.trackr.core.designsystem.component.TopBarIconButton
import com.trackr.core.designsystem.component.clipContentTo
import com.trackr.core.designsystem.component.TrackrPillButton
import com.trackr.core.designsystem.theme.TrackrShape
import com.trackr.core.designsystem.theme.TrackrTheme
import com.trackr.core.designsystem.theme.eta
import com.trackr.core.domain.arrival.ArrivalDisplay
import com.trackr.core.domain.arrival.ArrivalTone
import com.trackr.feature.stop.resources.Res as StopRes
import com.trackr.feature.stop.resources.stop_add_line
import com.trackr.feature.stop.resources.stop_boarded_kicker
import com.trackr.feature.stop.resources.stop_exit_select
import com.trackr.feature.stop.resources.stop_favorite_station
import com.trackr.feature.stop.resources.stop_flip_direction
import com.trackr.feature.stop.resources.stop_unfavorite_station
import com.trackr.feature.stop.resources.stop_first_arrives
import com.trackr.feature.stop.resources.stop_loading
import com.trackr.feature.stop.resources.stop_navigate_to_station
import com.trackr.feature.stop.resources.stop_no_lines
import com.trackr.feature.stop.resources.stop_pick_lines
import com.trackr.feature.stop.resources.stop_select_hint
import com.trackr.feature.stop.resources.stop_selected_count
import com.trackr.feature.stop.resources.stop_watch_count
import com.trackr.feature.stop.resources.stop_watch_hint
import com.trackr.feature.stop.resources.stop_watch_these
import com.trackr.ui.components.sort.LineSortToggle
import com.trackr.ui.components.transitcode.TransitCodeChooserSheet
import com.trackr.ui.icons.TrackrIcons
import org.jetbrains.compose.resources.stringResource

/**
 * 列表里「一块内容」之间的间距（工具栏 / 线路组 / 提示卡片）。
 *
 * 线路组内部的行间距是 [SegmentedGap]（2dp），比块间距小得多，两者不能共用一个
 * `LazyColumn` 的 `verticalArrangement`——线路行拆成独立 item 之后，间距只能由每个 item
 * 自己带，见 [lineItems]。
 */
private val BlockGap = 8.dp

/**
 * 站点详情（第 21 步，v3）：无状态，只读 [state]、只发 [StopDetailEvent]。三种样子：
 * 普通（线路列表 +「选几条一起等」）、选线（勾线 +「收藏 / 一起等这 N 条」）、本站一起等进行中。
 *
 * 一起等进行中**不替换线路列表**：只是在上方多一张「最先到」的小卡片（第 36 步）。
 * 之前整页换成追踪视图，同时追好几条线时这个站的其他线路就都点不进去了。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StopDetailScreen(
    state: StopDetailUiState,
    onEvent: (StopDetailEvent) -> Unit,
    modifier: Modifier = Modifier,
    /** 一次性提示（`StopDetailRoute` 传 `UserMessageHost`） */
    messageHost: @Composable () -> Unit = {}
) {
    val watch = state.watch.takeIf { !state.selecting }

    // 选线模式里系统返回 = 退出选线
    NavigationBackHandler(
        state = rememberNavigationEventState(NavigationEventInfo.None),
        isBackEnabled = state.selecting,
        onBackCompleted = { onEvent(StopDetailEvent.CancelSelecting) }
    )

    Scaffold(
        modifier = modifier,
        topBar = { StopDetailTopBar(state = state, watch = watch, onEvent = onEvent) },
        bottomBar = { StopDetailBottomBar(state = state, watch = watch, onEvent = onEvent) },
        snackbarHost = messageHost
    ) { innerPadding ->
        val layoutDirection = LocalLayoutDirection.current
        val contentPadding = PaddingValues(
            start = innerPadding.calculateStartPadding(layoutDirection) + 16.dp,
            end = innerPadding.calculateEndPadding(layoutDirection) + 16.dp,
            top = innerPadding.calculateTopPadding() + 8.dp,
            bottom = innerPadding.calculateBottomPadding() + 16.dp
        )
        val pullState = rememberPullToRefreshState()
        when {
            state.isLoading && state.stops.isEmpty() -> CenterMessage(contentPadding) {
                CircularProgressIndicator()
                Spacer(Modifier.height(16.dp))
                Text(
                    stringResource(StopRes.string.stop_loading),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            state.errorMessage != null && state.stops.isEmpty() -> CenterMessage(contentPadding) {
                Text(state.errorMessage, style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.height(16.dp))
                Button(onClick = { onEvent(StopDetailEvent.Retry) }) { Text(stringResource(Res.string.action_retry)) }
            }

            else -> PullToRefreshBox(
                isRefreshing = state.isPullRefreshing,
                onRefresh = { onEvent(StopDetailEvent.PullRefresh) },
                state = pullState,
                modifier = Modifier.fillMaxSize(),
                indicator = {
                    // 和首页一样把指示器让到顶栏下面。
                    // 原来只写了 align(TopCenter)：Scaffold 的内容区是从屏幕顶部开始铺的，
                    // 顶栏盖在上面——指示器一直藏在顶栏背后。于是下拉时看不到任何反馈，
                    // 拉过阈值之后列表不再跟手、指示器又看不见，手感就是「拉到一半拉不下来了」。
                    TrackrPullToRefreshIndicator(
                        state = pullState,
                        isRefreshing = state.isPullRefreshing,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = innerPadding.calculateTopPadding()),
                    )
                }
            ) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = contentPadding,
                    // 块间距自己给（[BlockGap] 8dp / 行间距 [SegmentedGap] 2dp）：
                    // 线路行必须拆成独立 item 才能只组合看得见的那几行，
                    // 统一定间距会让每行之间都变成 8dp
                    verticalArrangement = Arrangement.Top
                ) {
                    // 一起等只多一张「最先到」的小卡片，下面的线路列表照常显示、照常能点进线路页
                    if (watch != null) watchHeader(watch, onEvent)
                    lineItems(state, onEvent)
                }
            }
        }
    }

    // 「上了哪辆？」是导航弹层（ScreenKey.ChooseBoardedBus），由 StopDetailRoute 打开，不在这里画
    if (state.isTransitCodeSheetOpen) {
        TransitCodeChooserSheet(
            onDismiss = { onEvent(StopDetailEvent.DismissTransitCodeSheet) },
            onSelect = { provider, save -> onEvent(StopDetailEvent.PickTransitCode(provider, save)) }
        )
    }

    // 「导航到此站」装了两家以上地图：先选一家再跳
    val mapApps = state.mapChooserApps
    if (mapApps != null) {
        MapChooserSheet(
            apps = mapApps,
            onDismiss = { onEvent(StopDetailEvent.DismissMapChooser) },
            onSelect = { app -> onEvent(StopDetailEvent.PickExternalMap(app)) }
        )
    }
}

// ------------------------------------------------------------------ 顶栏 / 底栏

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StopDetailTopBar(state: StopDetailUiState, watch: WatchTogetherUi?, onEvent: (StopDetailEvent) -> Unit) {
    val (title, subtitle) = when {
        state.selecting -> stringResource(StopRes.string.stop_selected_count, state.selectedLineKeys.size) to
            listOf(state.stopName, state.selectedPlatformLabel).filter { it.isNotBlank() }.joinToString(" · ")
        watch != null -> state.stopName to stringResource(StopRes.string.stop_watch_count, watch.lineCount)
        else -> state.stopName to state.subtitle
    }
    // Expressive 顶栏：标题 + 副标题是 M3 的官方「两行标题」形态，比在标题里套 Column 更稳
    TopAppBar(
        title = {
            Column {
                Text(
                    title,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (subtitle.isNotBlank()) {
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.background,
            scrolledContainerColor = MaterialTheme.colorScheme.background,
        ),
        navigationIcon = {
            if (state.selecting) {
                TopBarIconButton(
                    icon = TrackrIcons.Close,
                    contentDescription = stringResource(StopRes.string.stop_exit_select),
                    onClick = { onEvent(StopDetailEvent.CancelSelecting) },
                )
            } else {
                TopBarIconButton(
                    icon = TrackrIcons.Back,
                    contentDescription = stringResource(Res.string.action_back),
                    onClick = { onEvent(StopDetailEvent.Back) },
                )
            }
        },
        actions = {
            // 顶栏 ☆ = 收藏整个站（issue #47）；每一行的 ☆ 仍是收藏那条线。选线模式里不放，免得和底部「收藏」混
            if (!state.selecting && state.stops.isNotEmpty()) {
                StationFavoriteButton(isFavorite = state.isStationFavorite, onClick = { onEvent(StopDetailEvent.ToggleStationFavorite) })
            }
            // 「导航到此站」：跳外部地图 App；选线模式里不放（和收藏星标同一条规则）
            if (!state.selecting && state.stops.isNotEmpty()) {
                TopBarIconButton(
                    icon = TrackrIcons.Navigation,
                    contentDescription = stringResource(StopRes.string.stop_navigate_to_station),
                    onClick = { onEvent(StopDetailEvent.OpenExternalMap) },
                    modifier = Modifier.testTag(StopDetailTags.NAVIGATE),
                )
            }
        }
    )
}

/** 顶栏 ☆：收藏 / 取消收藏整个站（长辈版站点页按它的设计不放收藏星标） */
@Composable
internal fun StationFavoriteButton(isFavorite: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    TopBarIconButton(
        icon = if (isFavorite) TrackrIcons.StarFilled else TrackrIcons.Star,
        contentDescription = stringResource(
            if (isFavorite) StopRes.string.stop_unfavorite_station else StopRes.string.stop_favorite_station
        ),
        onClick = onClick,
        modifier = modifier.testTag(StopDetailTags.STATION_FAVORITE),
    )
}

/** 站点页的测试 tag */
object StopDetailTags {
    const val STATION_FAVORITE = "stop_station_favorite"

    /** 列表左上角「换向」 */
    const val FLIP_PLATFORM = "stop_flip_platform"
    const val NAVIGATE = "stop_navigate"
}

@Composable
private fun StopDetailBottomBar(state: StopDetailUiState, watch: WatchTogetherUi?, onEvent: (StopDetailEvent) -> Unit) {
    // 没有站点数据时不放按钮（选线、一起等都没得选）
    if (state.stops.isEmpty() && watch == null) return
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            when {
                state.selecting -> {
                    val count = state.selectedLineKeys.size
                    OutlinedButton(
                        onClick = { onEvent(StopDetailEvent.SaveSelectionAsRoute) },
                        enabled = count > 0,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Icon(TrackrIcons.Star, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(Res.string.action_favorite))
                    }
                    Button(
                        onClick = { onEvent(StopDetailEvent.StartWatching) },
                        enabled = count > 0,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) {
                        Icon(TrackrIcons.Play, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(StopRes.string.stop_watch_these, count))
                    }
                }

                watch != null -> {
                    if (!watch.isOnBoard) {
                        Button(
                            onClick = { onEvent(StopDetailEvent.ConfirmBoarded) },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        ) {
                            Icon(TrackrIcons.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(Res.string.action_boarded))
                        }
                    }
                    TextButton(
                        onClick = { onEvent(StopDetailEvent.StopWatching) },
                        modifier = Modifier
                            .then(if (watch.isOnBoard) Modifier.weight(1f) else Modifier)
                            .heightIn(min = 48.dp)
                    ) {
                        Text(stringResource(Res.string.action_end), color = MaterialTheme.colorScheme.error)
                    }
                    if (state.showTransitCodeButton) TransitCodeButton(onEvent)
                }

                else -> {
                    OutlinedButton(
                        onClick = { onEvent(StopDetailEvent.StartSelecting) },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) {
                        Icon(TrackrIcons.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(StopRes.string.stop_pick_lines))
                    }
                    if (state.showTransitCodeButton) TransitCodeButton(onEvent)
                }
            }
        }
    }
}

/** 乘车码：一点就开（默认平台直接打开，「每次询问」才弹选择），不藏、不用长按 */
@Composable
private fun TransitCodeButton(onEvent: (StopDetailEvent) -> Unit) {
    FilledTonalIconButton(
        onClick = { onEvent(StopDetailEvent.OpenTransitCode) },
        modifier = Modifier.size(48.dp)
    ) {
        Icon(TrackrIcons.Qr, contentDescription = stringResource(Res.string.transit_code))
    }
}

// ------------------------------------------------------------------ 普通 / 选线：线路列表

private fun LazyListScope.lineItems(state: StopDetailUiState, onEvent: (StopDetailEvent) -> Unit) {
    // 左上角「换向」+ 右上角排序，同一行：同名站台有两个以上才画换向，两条以上线才有得排
    val canFlip = state.stops.size > 1
    if (canFlip || state.rows.size > 1) {
        item(key = "toolbar", contentType = "toolbar") {
            Box(Modifier.padding(bottom = BlockGap)) {
                StopDetailToolbar(state = state, canFlip = canFlip, onEvent = onEvent)
            }
        }
    }
    if (state.rows.isEmpty()) {
        item(key = "empty", contentType = "empty") {
            Box(Modifier.padding(bottom = BlockGap)) {
                Text(
                    stringResource(StopRes.string.stop_no_lines),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 40.dp)
                )
            }
        }
    } else {
        /* 一条线一个 item。以前整组塞进一个 item：`SegmentedGroup` 内部是普通 `Column`，没有虚拟化，
           于是这个站所有线路要在**同一帧**里全部组合出来——30 条线就是几十个节点、上百次中文文本测量，
           正好落在「页面滑入 / 列表出现」那一帧，越大的站越卡。
           圆角仍按组内位置算（首尾 16dp、中间 4dp），缝隙 2dp 由每行自己的 bottom padding 给，
           观感和 `SegmentedGroup` 完全一致。 */
        val rows = state.rows
        itemsIndexed(
            items = rows,
            // 按下标做 key：上游站表偶尔有重复线路，用 row.key 有崩 LazyColumn 的风险
            key = { index, _ -> "row_$index" },
            contentType = { _, _ -> "line_row" }
        ) { index, row ->
            CompositionLocalProvider(LocalSegmentedShape provides segmentedShape(index, rows.size)) {
                Box(Modifier.padding(bottom = if (index == rows.lastIndex) BlockGap else SegmentedGap)) {
                    StopLineRow(
                        row = row,
                        selecting = state.selecting,
                        checked = row.key in state.selectedLineKeys,
                        onEvent = onEvent
                    )
                }
            }
        }
    }
    if (state.selecting) {
        item(key = "select_hint", contentType = "hint") {
            Box(Modifier.padding(bottom = BlockGap)) {
                Hint(stringResource(StopRes.string.stop_select_hint))
            }
        }
    } else {
        state.transferText?.let { text ->
            item(key = "transfer", contentType = "hint") {
                Box(Modifier.padding(bottom = BlockGap)) { Hint(text) }
            }
        }
    }
}

/**
 * 列表上方那一行：左边「换向」，右边排序切换，两颗胶囊同高同取色（`secondaryContainer`，
 * 和收藏栏「全部」chip 一致），读起来是同一族操作。
 *
 * 换向以前是一排「往 X」胶囊（每个同名站台一个），线多的时候挤成横向滚动条，
 * 而且每条线的起点终点都不一样，胶囊名只能按出现最多的终点猜，看着像方向，其实不是。
 * 现在只留一颗「⇄ 换向」：点一下切到下一个同名站台。
 */
@Composable
private fun StopDetailToolbar(state: StopDetailUiState, canFlip: Boolean, onEvent: (StopDetailEvent) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (canFlip) {
            TrackrPillButton(
                text = stringResource(StopRes.string.stop_flip_direction),
                onClick = { onEvent(StopDetailEvent.FlipPlatform) },
                modifier = Modifier.testTag(StopDetailTags.FLIP_PLATFORM),
                leading = {
                    Icon(
                        imageVector = TrackrIcons.Swap,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                }
            )
        }
        // 没有换向时这颗弹簧把排序推到右边，和以前一样右对齐
        Spacer(Modifier.weight(1f))
        if (state.rows.size > 1) {
            LineSortToggle(
                sortByArrival = state.sortByArrival,
                onChange = { onEvent(StopDetailEvent.SetSortByArrival(it)) }
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun StopLineRow(
    row: StopLineRowUi,
    selecting: Boolean,
    checked: Boolean,
    onEvent: (StopDetailEvent) -> Unit
) {
    // 能点开线路页只看 lineId（掌上公交的站点行不带站序）；勾进「一起等」仍然要有站序
    val onClick: (() -> Unit)? = when {
        selecting -> if (row.selectable) ({ onEvent(StopDetailEvent.ToggleLine(row.key)) }) else null
        row.lineId.isNotBlank() -> ({ onEvent(StopDetailEvent.OpenLine(row)) })
        else -> null
    }
    // 长按一条线 = 快捷进「选几条一起等」，并把这条勾上
    val onLongClick: (() -> Unit)? = if (selecting) {
        null
    } else {
        ({ onEvent(StopDetailEvent.StartSelectingWith(row.key)) })
    }
    /* 圆角由「在组里的位置」决定（首尾外圆角、中间内圆角），见 SegmentedGroup。
       底色用 background 而不是 Surface：Surface 会在里面套一层 clip，
       圆角一变成非等角（16/4）就会把行内 combinedClickable 和右侧 ☆ 的点击一起吃掉。
       水波纹也得裁进圆角（否则按压时方角会从圆角外溢），所以外面再套一层只负责裁切的 Box：
       裁的是父节点，行自己的点击不受影响。 */
    val shape = LocalSegmentedShape.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(TrackrTheme.cardContainer, shape)
            .clipContentTo(shape)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (onClick != null || onLongClick != null) {
                        Modifier.combinedClickable(
                            onClick = { onClick?.invoke() },
                            onLongClickLabel = stringResource(StopRes.string.stop_pick_lines),
                            onLongClick = onLongClick
                        )
                    } else {
                        Modifier
                    }
                )
                .heightIn(min = 64.dp)
                .padding(start = 12.dp, end = if (selecting) 14.dp else 4.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (selecting) {
                Checkbox(
                    checked = checked,
                    onCheckedChange = if (row.selectable) ({ onEvent(StopDetailEvent.ToggleLine(row.key)) }) else null,
                    enabled = row.selectable
                )
                Spacer(Modifier.width(4.dp))
            }
            /* 上下两行：第一行线路号 + 终点，第二行运营时间 + 到站。
               线路名可能很长（如「盘龙大观园河西旅游专线」），到站也可能是整句状态文字（掌上公交），
               挤在一行里会把中间压成 0 宽、时间竖着排。第一行只放名字和线路，
               名字过长时在自己的格子里省略，不再把终点挤走；文字都限一行。 */
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LineBadge(row.lineName, modifier = Modifier.widthIn(max = 200.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (row.endStop.isNotBlank()) "→ ${row.endStop}" else row.lineName,
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    if (row.hours.isNotBlank() && !selecting) {
                        Text(
                            text = row.hours,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                    Spacer(Modifier.width(8.dp))
                    ArrivalColumn(row.arrival, modifier = Modifier.widthIn(max = 176.dp))
                }
            }
            if (!selecting) {
                IconButton(
                    onClick = { onEvent(StopDetailEvent.ToggleFavorite(row.key)) },
                    enabled = row.lineId.isNotBlank()
                ) {
                    Icon(
                        imageVector = if (row.isFavorite) TrackrIcons.StarFilled else TrackrIcons.Star,
                        contentDescription = if (row.isFavorite) stringResource(Res.string.action_unfavorite) else stringResource(Res.string.action_favorite),
                        tint = if (row.isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

// ------------------------------------------------------------------ 一起等进行中

private fun LazyListScope.watchHeader(watch: WatchTogetherUi, onEvent: (StopDetailEvent) -> Unit) {
    if (watch.isOnBoard) {
        item(key = "watch_boarded", contentType = "watch_hero") {
            Box(Modifier.padding(bottom = BlockGap)) {
                HeroCard(
                    kicker = stringResource(StopRes.string.stop_boarded_kicker),
                    big = watch.boardedTitle,
                    unit = null,
                    detail = watch.boardedDetail
                )
            }
        }
        return
    }
    val first = watch.lines.firstOrNull()
    if (first != null) {
        item(key = "watch_hero", contentType = "watch_hero") {
            Box(Modifier.padding(bottom = BlockGap)) {
                HeroCard(
                    kicker = stringResource(StopRes.string.stop_first_arrives, first.lineName),
                    big = first.arrival.value,
                    unit = first.arrival.unit,
                    detail = first.detail.ifBlank { first.arrival.detail }
                )
            }
        }
    }
    item(key = "watch_add", contentType = "watch_add") {
        Box(Modifier.padding(bottom = BlockGap)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onEvent(StopDetailEvent.AddLine) }
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(TrackrIcons.Plus, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(12.dp))
                Text(
                    stringResource(StopRes.string.stop_add_line),
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.bodyLarge
                )
            }
        }
    }
}

@Composable
private fun HeroCard(kicker: String, big: String, unit: String?, detail: String) {
    Surface(
        shape = RoundedCornerShape(32.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Box {
            // 装饰：右上角探出的大圆
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 56.dp, y = (-64).dp)
                    .size(160.dp)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f), CircleShape)
            )
            Column(modifier = Modifier.padding(20.dp)) {
                Text(kicker, style = MaterialTheme.typography.titleSmall)
                Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(top = 4.dp)) {
                    Text(big, style = MaterialTheme.typography.eta)
                    if (unit != null) {
                        Spacer(Modifier.width(6.dp))
                        Text(unit, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 10.dp))
                    }
                }
                if (detail.isNotBlank()) {
                    Text(detail, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
internal fun LineBadge(name: String, modifier: Modifier = Modifier) {
    if (name.isBlank()) return
    Surface(
        shape = TrackrShape.pill,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = modifier
    ) {
        Text(
            text = name,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(min = 44.dp).padding(horizontal = 10.dp, vertical = 4.dp),
            textAlign = TextAlign.Center,
        )
    }
}

/** 右侧到站大字：数字 + 小单位，下面一行小字；颜色按 [ArrivalTone]。宽度由调用方限制，超了省略 */
@Composable
private fun ArrivalColumn(arrival: ArrivalDisplay, modifier: Modifier = Modifier) {
    val color = toneColor(arrival.tone)
    Column(modifier = modifier, horizontalAlignment = Alignment.End) {
        Row(verticalAlignment = Alignment.Bottom) {
            val numeric = arrival.unit != null
            Text(
                text = arrival.value,
                color = color,
                style = if (numeric) {
                    MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold)
                } else {
                    MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val unit = arrival.unit
            if (unit != null) {
                Spacer(Modifier.width(2.dp))
                Text(unit, color = color, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(bottom = 3.dp))
            }
        }
        if (arrival.detail.isNotBlank()) {
            Text(
                arrival.detail,
                style = MaterialTheme.typography.bodySmall,
                color = if (arrival.detailIsWarning) TrackrTheme.colors.warn else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun toneColor(tone: ArrivalTone): Color = when (tone) {
    ArrivalTone.Go -> TrackrTheme.colors.go
    ArrivalTone.Warn -> TrackrTheme.colors.warn
    ArrivalTone.Mute -> MaterialTheme.colorScheme.onSurfaceVariant
    ArrivalTone.Normal -> MaterialTheme.colorScheme.onSurface
}

@Composable
private fun Hint(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp)
    )
}

@Composable
private fun CenterMessage(padding: PaddingValues, content: @Composable () -> Unit) {
    Box(modifier = Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) { content() }
    }
}
