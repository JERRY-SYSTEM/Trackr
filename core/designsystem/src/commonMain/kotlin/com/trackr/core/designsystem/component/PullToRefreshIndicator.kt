package com.trackr.core.designsystem.component

import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * 下拉刷新指示器：用 M3 Expressive 的 `LoadingIndicator`（形状会随进度形变的那颗），
 * 替掉默认的小转圈——下拉时它从圆点长成水滴再弹回，和整页的弹性手感是一套。
 *
 * 三处下拉刷新（首页 / 线路 / 站点）共用。
 *
 * 外面那颗圆取 `secondaryContainer`——就是底栏高亮当前页签的那块底色，
 * 「正在刷新」和「当前在哪一页」用同一个强调色，整页只有一种「选中 / 进行中」的颜色。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TrackrPullToRefreshIndicator(
    state: PullToRefreshState,
    isRefreshing: Boolean,
    modifier: Modifier = Modifier,
) {
    PullToRefreshDefaults.LoadingIndicator(
        state = state,
        isRefreshing = isRefreshing,
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.secondaryContainer,
        color = MaterialTheme.colorScheme.primary,
    )
}
