package com.trackr.ui.components.sort

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.trackr.core.designsystem.resources.Res
import com.trackr.core.designsystem.resources.ic_arrow_drop_down
import com.trackr.core.designsystem.theme.TrackrShape
import com.trackr.core.ui.resources.Res as UiRes
import com.trackr.core.ui.resources.ui_sort_default
import com.trackr.core.ui.resources.ui_sort_line_name
import com.trackr.ui.icons.TrackrIcons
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
    Box(modifier = modifier) {
        Surface(
            onClick = { expanded = true },
            shape = TrackrShape.pill,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag(LineSortToggleTags.TRIGGER),
        ) {
            Row(
                modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = if (sortByArrival) defaultLabel else lineNameLabel,
                    style = MaterialTheme.typography.labelLarge,
                )
                Icon(
                    imageVector = vectorResource(Res.drawable.ic_arrow_drop_down),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            shape = MaterialTheme.shapes.medium,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            SortOption(defaultLabel, selected = sortByArrival, tag = LineSortToggleTags.DEFAULT) {
                expanded = false
                if (!sortByArrival) onChange(true)
            }
            SortOption(lineNameLabel, selected = !sortByArrival, tag = LineSortToggleTags.LINE_NAME) {
                expanded = false
                if (sortByArrival) onChange(false)
            }
        }
    }
}

@Composable
private fun SortOption(label: String, selected: Boolean, tag: String, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(label, style = MaterialTheme.typography.bodyLarge) },
        onClick = onClick,
        trailingIcon = if (selected) {
            { Icon(TrackrIcons.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }
        } else {
            null
        },
        modifier = Modifier.testTag(tag)
    )
}
