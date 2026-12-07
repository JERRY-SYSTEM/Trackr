package com.trackr.feature.bus.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.trackr.core.designsystem.component.LocalSegmentedShape
import com.trackr.core.designsystem.component.SegmentedGroup
import com.trackr.core.designsystem.component.clipContentTo
import com.trackr.core.designsystem.resources.Res
import com.trackr.core.designsystem.resources.action_relocate
import com.trackr.core.designsystem.resources.action_retry
import com.trackr.core.designsystem.resources.ic_chevron_right
import com.trackr.core.designsystem.theme.TrackrShape
import com.trackr.core.designsystem.theme.TrackrTheme
import com.trackr.core.designsystem.theme.item
import com.trackr.feature.bus.resources.Res as BusRes
import com.trackr.feature.bus.resources.bus_nearby_empty
import com.trackr.feature.bus.resources.bus_nearby_stop_detail
import com.trackr.feature.bus.resources.bus_nearby_title
import com.trackr.ui.components.arrival.LineBadge
import com.trackr.ui.components.arrival.arrivalToneColor
import com.trackr.ui.components.sort.LineSortToggle
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

/** 站与站之间的缝：比组内 2dp 宽，读起来才是两组卡而不是一整块板 */
private val NearbyCardGap = 8.dp

/**
 * 「附近」：固定 6 个站，每个站一张卡，站名一行点进站点页，下面每条线一行点进线路页。
 * 卡里的线不多，用 Column 不用 Lazy（§4.3）。
 */
internal fun LazyListScope.nearbySection(state: BusHomeUiState, onEvent: (BusHomeEvent) -> Unit) {
    item(key = "nearby_header", contentType = "section_header") {
        SectionHeader(
            title = stringResource(BusRes.string.bus_nearby_title),
            modifier = Modifier.testTag(BusHomeTags.NEARBY_HEADER),
            trailing = if (state.nearbyCards.isNotEmpty()) {
                {
                    LineSortToggle(
                        sortByArrival = state.sortNearbyByArrival,
                        onChange = { onEvent(BusHomeEvent.SetNearbySortByArrival(it)) }
                    )
                }
            } else {
                null
            }
        )
    }

    when {
        state.nearbyCards.isEmpty() && state.isBusy -> item(key = "nearby_loading", contentType = "loading") {
            LoadingPlaceholder()
        }

        // 加载失败且一个站都没有：把原因说出来（不然静默显示「附近暂无站点」，像附近真的没站）
        state.nearbyCards.isEmpty() && state.nearbyError != null ->
            item(key = "nearby_error", contentType = "empty_hint") {
                EmptyHint(text = state.nearbyError) {
                    TextButton(onClick = { onEvent(BusHomeEvent.Refresh) }) {
                        Text(stringResource(Res.string.action_retry))
                    }
                }
            }

        state.nearbyCards.isEmpty() -> item(key = "nearby_empty", contentType = "empty_hint") {
            EmptyHint(text = stringResource(BusRes.string.bus_nearby_empty)) {
                TextButton(onClick = { onEvent(BusHomeEvent.RetryLocation) }) {
                    Text(stringResource(Res.string.action_relocate))
                }
            }
        }

        // 每个站是一张独立的卡：站与站之间本来就没关系，不该读成一整块被切开的板子
        else -> item(key = "nearby_list", contentType = "nearby_list") {
            Column(verticalArrangement = Arrangement.spacedBy(NearbyCardGap)) {
                state.nearbyCards.forEach { stop ->
                    NearbyStopCard(
                        stop = stop,
                        onOpenStop = { onEvent(BusHomeEvent.OpenStop(stop.open)) },
                        onOpenLine = { line -> onEvent(BusHomeEvent.OpenLine(line.open)) }
                    )
                }
            }
        }
    }
}

/** 加载占位：M3 Expressive 的形状形变 LoadingIndicator（比转圈更有性格） */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun LoadingPlaceholder(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = TrackrTheme.dimens.space2xl),
        contentAlignment = Alignment.Center
    ) {
        LoadingIndicator(
            modifier = Modifier.size(40.dp),
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun NearbyStopCard(
    stop: NearbyStopUi,
    onOpenStop: () -> Unit,
    onOpenLine: (NearbyLineUi) -> Unit
) {
    val dimens = TrackrTheme.dimens
    // 一个站就是一组「切开的卡片」：站名一行是组内第一张，下面每条线各占一张。
    // 组内 2dp 缝、首尾 16dp 外圆角、中间 4dp 内圆角——和设置页完全同一套语言。
    // 不再用 1dp 分割线：线是「同一张卡里的两段」，而这里每行都能单独点进线路页，
    // 是并列的几项，切开才读得对。
    SegmentedGroup(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = dimens.screenPadding)
            .testTag(BusHomeTags.nearbyStop(stop.key)),
    ) {
        item {
            NearbyStopHeaderRow(stop = stop, onClick = onOpenStop)
        }
        stop.lines.forEach { line ->
            item {
                NearbyLineRow(line = line, onClick = { onOpenLine(line) })
            }
        }
    }
}

/**
 * 站名行：站名 + 距离/线路数，行尾一个浅色圆形箭头。
 *
 * 底色走 `background` 而不是 `Surface`：`Surface` 会套一层 clip，圆角一变成非等角
 * （首尾 16dp、中间 4dp）行内就点不动了；`background` 自己不裁水波纹，
 * 所以补一层只裁绘制、不裁命中的 [clipContentTo]。
 */
@Composable
private fun NearbyStopHeaderRow(stop: NearbyStopUi, onClick: () -> Unit) {
    val dimens = TrackrTheme.dimens
    val shape = LocalSegmentedShape.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(TrackrTheme.cardContainer, shape)
            .clipContentTo(shape)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = dimens.cardPadding,
                    end = dimens.spaceM,
                    top = dimens.spaceL,
                    // 下面没有线路行时，这一行自己就是整张卡，底部留白要够
                    bottom = if (stop.lines.isEmpty()) dimens.spaceM else dimens.spaceS
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stop.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (stop.meta.isNotBlank()) {
                    Text(
                        text = stop.meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Surface(
                shape = TrackrShape.pill,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(32.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = vectorResource(Res.drawable.ic_chevron_right),
                        contentDescription = stringResource(BusRes.string.bus_nearby_stop_detail),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

/** 上下两行：「325 → 科技园」一行，「4 分钟 · 2 站」一行（右对齐）。
 *  线路名可能很长（如「盘龙大观园河西旅游专线」），挤一行会把终点方向压没；
 *  名字在自己的格子里省略，终点和到站信息都留得住。 */
@Composable
private fun NearbyLineRow(line: NearbyLineUi, onClick: () -> Unit) {
    val dimens = TrackrTheme.dimens
    val shape = LocalSegmentedShape.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(TrackrTheme.cardContainer, shape)
            .clipContentTo(shape)
            .clickable(onClick = onClick)
            .padding(horizontal = dimens.cardPadding, vertical = dimens.spaceM)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            LineBadge(name = line.lineName, modifier = Modifier.widthIn(max = 200.dp))
            Spacer(modifier = Modifier.width(dimens.spaceM))
            Text(
                text = line.direction,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(modifier = Modifier.height(dimens.spaceS))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = line.arrival.big,
                style = MaterialTheme.typography.item,
                color = arrivalToneColor(line.arrival.tone),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (line.arrival.small.isNotBlank()) {
                Spacer(modifier = Modifier.width(dimens.spaceS))
                Text(
                    text = line.arrival.small,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
