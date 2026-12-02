package com.trackr.core.designsystem.component

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import com.trackr.core.designsystem.theme.MenuShape

/**
 * 把菜单三档圆角临时压回 M3 默认值（= KernelSU 的取值），只作用于 [content] 里的菜单。
 *
 * M3 的 `MenuDefaults.groupShape` / `itemShape` 是**从 `MaterialTheme.shapes` 取**的
 * （`large` 给容器、`medium` 给选中项、`extraSmall` 给未选中项）。我们的形状阶梯整体放大过一档，
 * 直接套会得到 28 / 20 / 8，比 KernelSU 圆一大圈；这里在菜单处覆盖回 16 / 12 / 4，别处不受影响。
 *
 * 用法：
 * ```
 * TrackrMenuTheme {
 *     DropdownMenuPopup(expanded, onDismissRequest) {
 *         DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, 1)) { … }
 *     }
 * }
 * ```
 */
@Composable
fun TrackrMenuTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        shapes = MaterialTheme.shapes.copy(
            extraSmall = MenuShape.itemInactive,
            medium = MenuShape.item,
            large = MenuShape.container,
        ),
        content = content,
    )
}
