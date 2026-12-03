package com.trackr.ui.components.sort

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.trackr.core.designsystem.component.TrackrPillButton
import com.trackr.core.designsystem.resources.Res
import com.trackr.core.designsystem.resources.ic_arrow_drop_down
import com.trackr.core.ui.resources.Res as UiRes
import com.trackr.core.ui.resources.ui_sort_default
import com.trackr.core.ui.resources.ui_sort_line_name
import com.trackr.ui.components.common.TrackrSelectMenu
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

/** 测试用 tag */
object LineSortToggleTags {
    const val TRIGGER = "line_sort_trigger"

    /** 默认顺序：按到站先后（现在是默认档） */
    const val DEFAULT = "line_sort_default"

    /** 线路名大小顺序：按线路名排（2路 在 10路 前） */
    const val LINE_NAME = "line_sort_line_name"
}

/**
 * 线路排序切换（issue #56）：一颗小胶囊「默认顺序 ▾」，点开下拉菜单选「默认顺序」/「线路名大小顺序」，当前项打勾。
 * 「默认顺序」按到站先后（越快到站越靠前），「线路名大小顺序」按线路名从小到大排。
 *
 * 站点页线路列表上方和首页「附近」标题旁共用；开关存在 `SettingsRepository.sortLinesByArrival`，两处切的是同一个。
 *
 * 菜单用 [TrackrSelectMenu]，和「我的」里那些下拉行是同一套样式（容器 16 / 项 12·4、
 * 选中底色 secondaryContainer、勾在左），两处菜单不再各画各的。
 */
@Composable
fun LineSortToggle(
    sortByArrival: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    val defaultLabel = stringResource(UiRes.string.ui_sort_default)
    val lineNameLabel = stringResource(UiRes.string.ui_sort_line_name)
    // true = 默认顺序（按到站先后），false = 线路名大小顺序
    val options = remember { listOf(true, false) }
    Box(modifier = modifier) {
        // 取色跟收藏栏「全部」chip 一致（secondaryContainer + onSecondaryContainer），
        // 标题右边这一排操作读起来是同一族，而不是一个胶囊配一个纯文字
        TrackrPillButton(
            text = if (sortByArrival) defaultLabel else lineNameLabel,
            onClick = { expanded = true },
            modifier = Modifier.testTag(LineSortToggleTags.TRIGGER),
            trailing = {
                Icon(
                    imageVector = vectorResource(Res.drawable.ic_arrow_drop_down),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
            },
        )
        TrackrSelectMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            options = options,
            selected = sortByArrival,
            label = { if (it) defaultLabel else lineNameLabel },
            onSelect = onChange,
            itemModifier = { option ->
                Modifier.testTag(
                    if (option) LineSortToggleTags.DEFAULT else LineSortToggleTags.LINE_NAME
                )
            },
        )
    }
}
