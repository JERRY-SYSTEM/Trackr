package com.trackr.feature.bus.home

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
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
import com.trackr.core.designsystem.component.ExpressiveCard
import com.trackr.core.designsystem.component.SegmentedOuterRadius
import com.trackr.core.designsystem.resources.Res
import com.trackr.core.designsystem.resources.action_relocate
import com.trackr.core.designsystem.resources.ic_chevron_right
import com.trackr.core.designsystem.theme.TrackrShape
import com.trackr.core.designsystem.theme.TrackrTheme
import com.trackr.core.designsystem.theme.item
import com.trackr.feature.bus.resources.Res as BusRes
import com.trackr.feature.bus.resources.bus_nearby_empty
import com.trackr.feature.bus.resources.bus_nearby_loading
import com.trackr.feature.bus.resources.bus_nearby_stop_detail
import com.trackr.feature.bus.resources.bus_nearby_title
import com.trackr.ui.components.arrival.LineBadge
import com.trackr.ui.components.arrival.arrivalToneColor
import com.trackr.ui.components.sort.LineSortToggle
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

/** 站与站之间的缝：比组内 2dp 宽，读起来才是两张卡而不是一块板 */
private val NearbyCardGap = 8.dp

/** 站与站各自独立，四角都是外圆角（16dp），和组内「切开」的卡片区分开 */
private val NearbyCardShape = RoundedCornerShape(SegmentedOuterRadius)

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
    ExpressiveCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = dimens.screenPadding)
            .testTag(BusHomeTags.nearbyStop(stop.key)),
        containerColor = TrackrTheme.cardContainer,
        shape = NearbyCardShape,
    ) {
        Column {
            // 站名行：站名 + 距离/线路数，行尾一个浅色圆形箭头
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenStop)
                    .padding(start = dimens.cardPadding, end = dimens.spaceM, top = dimens.spaceL, bottom = dimens.spaceM),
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
            if (stop.lines.isEmpty()) {
                Text(
                    text = stringResource(BusRes.string.bus_nearby_loading),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = dimens.cardPadding, bottom = dimens.spaceL)
                )
            } else {
                stop.lines.forEachIndexed { index, line ->
                    if (index > 0) {
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = dimens.cardPadding),
                            thickness = 1.dp,
                            color = MaterialTheme.colorScheme.outlineVariant
                        )
                    }
                    NearbyLineRow(line = line, onClick = { onOpenLine(line) })
                }
                Spacer(modifier = Modifier.height(dimens.spaceXs))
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
    Column(
        modifier = Modifier
            .fillMaxWidth()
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
