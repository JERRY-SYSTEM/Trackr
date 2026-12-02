package com.trackr.core.designsystem.component

import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.trackr.core.designsystem.theme.TrackrTheme

/**
 * 下拉刷新指示器：用 M3 Expressive 的 `LoadingIndicator`（形状会随进度形变的那颗），
 * 替掉默认的小转圈——下拉时它从圆点长成水滴再弹回，和整页的弹性手感是一套。
 *
 * 三处下拉刷新（首页 / 线路 / 站点）共用，颜色跟着主题走。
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
        containerColor = TrackrTheme.cardContainer,
        color = MaterialTheme.colorScheme.primary,
    )
}
