package com.trackr.core.designsystem.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.trackr.core.designsystem.resources.Res
import com.trackr.core.designsystem.resources.ic_check
import com.trackr.core.designsystem.resources.ic_close
import com.trackr.core.designsystem.theme.TrackrShape
import com.trackr.core.designsystem.theme.TrackrTheme
import org.jetbrains.compose.resources.vectorResource

/**
 * 分组卡片（照 KernelSU 的 SegmentedList 取值）。
 *
 * 同一组里的卡片不是各自独立的圆角矩形：**首尾 16dp、中间 4dp、缝隙 2dp**，
 * 视觉上是一整块被切开的板子。比「每张卡都 28dp 大圆角 + 8dp 间距」安静得多，
 * 也更能说明「这几项是一类」。
 */
val SegmentedOuterRadius = 16.dp
val SegmentedInnerRadius = 4.dp
val SegmentedGap = 2.dp

/** 组内第 [index] 张卡（共 [count] 张）的圆角：只有首尾是外圆角。 */
fun segmentedShape(index: Int, count: Int): Shape {
    if (count <= 1) return RoundedCornerShape(SegmentedOuterRadius)
    val top = if (index == 0) SegmentedOuterRadius else SegmentedInnerRadius
    val bottom = if (index == count - 1) SegmentedOuterRadius else SegmentedInnerRadius
    return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
}

/** 当前卡片在组内的圆角，由 [SegmentedGroup] 提供。 */
val LocalSegmentedShape = compositionLocalOf<Shape> { RoundedCornerShape(SegmentedOuterRadius) }

/**
 * 把**画出来的内容**裁进给定形状，包括 `clickable` / `toggleable` 画的按压水波纹。
 *
 * 为什么不用 [androidx.compose.ui.draw.clip]：`clip` 是 `graphicsLayer`，它同时会裁掉命中区域，
 * 非等角圆角（首尾 16、中间 4）的行一裁，行内的 ☆、勾选框就都点不动了。
 * 这里只用绘制阶段裁切，命中测试保持原样。
 *
 * 用 [drawWithCache] 而不是 [drawWithContent]：圆角路径只跟尺寸有关，
 * 按尺寸算一次存下来就行。以前每个绘制帧都新建一个 [Path] 并重新 `createOutline`，
 * 首页滚动、页面滑入动画时一屏幕十几二十行就是每帧十几次对象分配 + 路径构建。
 */
fun Modifier.clipContentTo(shape: Shape): Modifier = this.drawWithCache {
    // 尺寸变了这里会重算一次；绘制帧之间只复用
    val outlinePath = Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawWithCache)) }
    onDrawWithContent {
        clipPath(outlinePath) { this@onDrawWithContent.drawContent() }
    }
}

/** [SegmentedGroup] 的作用域：每调用一次 [item] 就是组内一张卡。 */
class SegmentedGroupScope {
    internal val items = mutableListOf<@Composable () -> Unit>()

    /**
     * @param visible 传 false 时这张卡不参与布局（也不占缝隙），
     *   用于「开关打开才有这一项」的场景，避免留下一条空白卡。
     */
    fun item(visible: Boolean = true, content: @Composable () -> Unit) {
        if (visible) items.add(content)
    }
}

/**
 * 一组卡片：间距 2dp，首尾外圆角、中间内圆角。
 *
 * 用法和 KernelSU 一致——组内每张卡都要包在 [item] 里，因为圆角取决于它在组内的位置：
 * ```
 * SegmentedGroup {
 *     item { SegmentedCard { ... } }
 *     item { SegmentedCard { ... } }
 * }
 * ```
 */
@Composable
fun SegmentedGroup(
    modifier: Modifier = Modifier,
    content: SegmentedGroupScope.() -> Unit,
) {
    val items = SegmentedGroupScope().apply(content).items
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(SegmentedGap)) {
        items.forEachIndexed { index, item ->
            CompositionLocalProvider(LocalSegmentedShape provides segmentedShape(index, items.size)) {
                item()
            }
        }
    }
}

/**
 * 组内的一张卡：底色用 [TrackrTheme.cardContainer]（浅色纯白、深色比背景亮一档），
 * 圆角取 [LocalSegmentedShape]，不在 [SegmentedGroup] 里时是 16dp 四角。
 */
@Composable
fun SegmentedCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    containerColor: androidx.compose.ui.graphics.Color = TrackrTheme.cardContainer,
    contentColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = LocalSegmentedShape.current
    if (onClick != null) {
        Surface(
            onClick = onClick,
            modifier = modifier,
            shape = shape,
            color = containerColor,
            contentColor = contentColor,
        ) {
            Column(content = content)
        }
    } else {
        Surface(
            modifier = modifier,
            shape = shape,
            color = containerColor,
            contentColor = contentColor,
        ) {
            Column(content = content)
        }
    }
}

/**
 * 开关：和 KernelSU 一样在滑块里放图标——开是勾、关是叉。
 * 比纯色圆点多一层「现在是开还是关」的确认，长辈版也更好认。
 */
@Composable
fun TrackrSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        enabled = enabled,
        thumbContent = if (checked || enabled) {
            {
                Icon(
                    imageVector = vectorResource(
                        if (checked) Res.drawable.ic_check else Res.drawable.ic_close
                    ),
                    contentDescription = null,
                    modifier = Modifier.size(SwitchDefaults.IconSize),
                )
            }
        } else {
            null
        },
        colors = SwitchDefaults.colors(
            checkedIconColor = MaterialTheme.colorScheme.primary,
            uncheckedIconColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        ),
    )
}

/**
 * 顶栏上的圆形图标按钮：底色 `surfaceContainerHighest`、图标 `onSurfaceVariant`。
 * 裸图标在浅色背景上边界感太弱，套一个圈之后和标题、卡片形成同一套「块面」语言。
 *
 * @param contentColor 图标色，默认 `onSurfaceVariant`；收藏这种「已选中」状态传主色
 */
@Composable
fun TopBarIconButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    IconButton(
        onClick = onClick,
        modifier = modifier.padding(horizontal = 10.dp),
        enabled = enabled,
        colors = IconButtonDefaults.iconButtonColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            contentColor = contentColor,
        ),
    ) {
        Icon(imageVector = icon, contentDescription = contentDescription)
    }
}

/**
 * 小胶囊按钮：区块标题右侧的「编辑」「默认顺序 ▾」这类轻量操作。
 *
 * 取色和收藏栏的「全部」chip（`FilterChip` 选中态）完全一致——`secondaryContainer` 底 +
 * `onSecondaryContainer` 字，标题右边一排操作读起来是同一族，而不是一个胶囊一个纯文字。
 */
@Composable
fun TrackrPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onSecondaryContainer,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = TrackrShape.pill,
        color = containerColor,
        contentColor = contentColor,
    ) {
        Row(
            modifier = Modifier.padding(
                start = if (leading == null) 12.dp else 10.dp,
                end = if (trailing == null) 12.dp else 4.dp,
                top = 6.dp,
                bottom = 6.dp
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (leading == null) 2.dp else 4.dp),
        ) {
            leading?.invoke()
            Text(text = text, style = MaterialTheme.typography.labelLarge, maxLines = 1)
            trailing?.invoke()
        }
    }
}
