@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.trackr.ui.components.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.trackr.core.designsystem.component.TrackrMenuTheme
import com.trackr.core.designsystem.theme.MenuShape
import com.trackr.ui.icons.TrackrIcons

/**
 * 单选下拉菜单：设置页每一行的下拉、线路列表的「排序方式」都走这一份，样式只有一处。
 *
 * 容器和选项的圆角都压回 M3 默认（16 / 12 / 4，见 [TrackrMenuTheme]）——我们的形状阶梯整体
 * 放大过一档，直接套会比 KernelSU 圆一大圈，所以只在菜单里覆盖。
 * 选中项是「secondaryContainer 底色 + 左侧勾」，跟首页 chip、开关选中态同一套取色，
 * 不用 M3 默认的 tertiaryContainer（蓝种子下那是粉紫，跟整页不搭）。
 *
 * 用普通 [DropdownMenuItem] 手画选中态，不用 `SelectableDropdownMenuItem`：后者带不了
 * 可靠的 `itemModifier`（测试标签点了不触发），设置页和排序菜单也就没法共用一份实现。
 *
 * @param itemModifier 每个选项的附加修饰（测试标签之类），按选项值给
 */
@Composable
fun <T> TrackrSelectMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    itemModifier: (T) -> Modifier = { Modifier },
) {
    TrackrMenuTheme {
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = onDismissRequest,
            shape = MenuShape.container,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            DropdownMenuGroup(
                shapes = MenuDefaults.groupShape(index = 0, count = 1),
                modifier = modifier,
            ) {
                options.forEachIndexed { index, option ->
                    val isSelected = option == selected
                    // 选中项：底色 secondaryContainer + 左侧勾，跟设置页原来的下拉一致；
                    // 这里不用 SelectableDropdownMenuItem——它的 itemModifier（测试标签）
                    // 在 Robolectric 里点不动，换成普通项 + 手画选中态，两边表现一致。
                    DropdownMenuItem(
                        onClick = {
                            onDismissRequest()
                            if (!isSelected) onSelect(option)
                        },
                        text = { Text(text = label(option)) },
                        leadingIcon = if (isSelected) {
                            {
                                Icon(
                                    imageVector = TrackrIcons.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(MenuDefaults.LeadingIconSize),
                                )
                            }
                        } else {
                            null
                        },
                        colors = MenuDefaults.itemColors(
                            textColor = if (isSelected) {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            leadingIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        ),
                        modifier = itemModifier(option).background(
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.secondaryContainer
                            } else {
                                Color.Transparent
                            },
                            shape = MenuDefaults.itemShape(index = index, count = options.size).selectedShape,
                        ),
                    )
                }
            }
        }
    }
}
