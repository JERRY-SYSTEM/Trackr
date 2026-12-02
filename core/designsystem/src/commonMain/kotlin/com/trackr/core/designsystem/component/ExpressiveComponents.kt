package com.trackr.core.designsystem.component

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.trackr.core.designsystem.theme.TrackrShape
import com.trackr.core.designsystem.theme.TrackrTheme
import com.trackr.core.designsystem.theme.eta
import com.trackr.core.designsystem.theme.kicker

/**
 * Expressive 卡片：M3 的「形状会随交互变化」。
 *
 * 按下时圆角收 6dp、整体缩到 0.98，用弹性物理回弹——这是 M3 Expressive 最有辨识度的细节：
 * 卡片不是死的圆角矩形，它对手指有反应。整卡可点时传 [onClick]，纯展示就不传。
 *
 * @param cornerRadius 静止圆角，默认 28（M3 large）
 * @param pressedCornerRadius 按下圆角，默认 22
 */
@Composable
fun ExpressiveCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    containerColor: Color = TrackrTheme.cardContainer,
    contentColor: Color = contentColorFor(containerColor),
    cornerRadius: Dp = 28.dp,
    pressedCornerRadius: Dp = 22.dp,
    shape: Shape? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val radius by animateDpAsState(
        targetValue = if (pressed) pressedCornerRadius else cornerRadius,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "expressiveCardRadius",
    )
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.98f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "expressiveCardScale",
    )
    // 传了 shape 就固定用它（分段卡片的圆角由位置决定，不做按压变形）
    val cardShape = shape ?: RoundedCornerShape(radius)
    val scaledModifier = modifier.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }

    if (onClick != null) {
        Surface(
            onClick = onClick,
            modifier = scaledModifier,
            shape = cardShape,
            color = containerColor,
            contentColor = contentColor,
            interactionSource = interactionSource,
        ) {
            Column(content = content)
        }
    } else {
        Surface(
            modifier = scaledModifier,
            shape = cardShape,
            color = containerColor,
            contentColor = contentColor,
        ) {
            Column(content = content)
        }
    }
}

/**
 * 区块标题：M3 Expressive 的排版主角。22sp 粗体 + 可选数量胶囊 + 行尾操作。
 * 首页「收藏」「附近」「本城线路」和设置页分组共用。
 */
@Composable
fun SectionTitle(
    title: String,
    modifier: Modifier = Modifier,
    count: String? = null,
    trailing: @Composable (RowScope.() -> Unit)? = null,
) {
    Row(
        modifier = modifier.padding(start = 4.dp, end = 0.dp, top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (!count.isNullOrBlank()) {
            Spacer(Modifier.width(8.dp))
            CountPill(count)
        }
        Spacer(Modifier.weight(1f))
        trailing?.invoke(this)
    }
}

/** 数量小胶囊：`surfaceContainerHigh` 底 + 粗体数字，替掉原来拼在标题里的「 · 12 条」。 */
@Composable
fun CountPill(count: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = TrackrShape.pill,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    ) {
        Text(
            text = count,
            style = MaterialTheme.typography.kicker,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

/**
 * 状态胶囊：一小段带色底的标签（「到站了」「末班已过」「还有 1 站」）。
 * 用 container 色打底、content 色写字，比纯文字更有 Expressive 的「块面感」。
 */
@Composable
fun StatusPill(
    text: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = TrackrShape.pill,
        color = containerColor,
        contentColor = contentColor,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

/**
 * 带底色的图标容器：Expressive 常用「色块 + 图标」代替裸图标，
 * 让列表行有节奏感（设置页、空状态、区块入口）。
 */
@Composable
fun TonalIconBox(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    size: Dp = 40.dp,
    shape: Shape = RoundedCornerShape(size / 3),
    contentDescription: String? = null,
) {
    Box(
        modifier = modifier
            .size(size)
            .background(containerColor, shape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = contentColor,
            modifier = Modifier.size(size * 0.5f),
        )
    }
}

/**
 * Hero 数字：把「2 分钟」拆成 52sp 的「2」+ 16sp 的「分钟」，基线对齐。
 * 「到站了」「下一班 07:20」这类不是「数字 + 单位」的文案整体按 [fallbackStyle] 排，不拆。
 */
@Composable
fun HeroNumeral(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    numberStyle: TextStyle = MaterialTheme.typography.eta,
    unitStyle: TextStyle = MaterialTheme.typography.titleMedium,
    fallbackStyle: TextStyle = MaterialTheme.typography.headlineMedium,
) {
    val split = splitNumeral(text)
    if (split == null) {
        Text(
            text = text,
            style = fallbackStyle,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = modifier,
        )
    } else {
        Row(modifier = modifier, verticalAlignment = Alignment.Bottom) {
            Text(
                text = split.first,
                style = numberStyle,
                color = color,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = split.second,
                style = unitStyle,
                color = color,
                modifier = Modifier.padding(bottom = 8.dp),
                maxLines = 1,
            )
        }
    }
}

/**
 * 「2 分钟」→ ("2", "分钟")；「12 分钟」→ ("12", "分钟")。
 * 只在前半是纯数字、后半不超过 4 个字时拆，其余（「到站了」「下一班 07:20」）不拆。
 */
internal fun splitNumeral(text: String): Pair<String, String>? {
    val index = text.indexOf(' ')
    if (index <= 0 || index == text.lastIndex) return null
    val number = text.substring(0, index)
    val unit = text.substring(index + 1)
    if (number.length > 4 || !number.all { it.isDigit() || it == '.' }) return null
    if (unit.length > 4 || unit.any { it.isWhitespace() }) return null
    return number to unit
}

/**
 * 小标题行（带色块图标 + 标题 + 副标题）：设置页、关于页的入口行样式。
 */
@Composable
fun IconTitleBlock(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    containerColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onSecondaryContainer,
) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        TonalIconBox(icon = icon, containerColor = containerColor, contentColor = contentColor)
        Spacer(Modifier.width(TrackrTheme.dimens.spaceM))
        Column(verticalArrangement = Arrangement.Center) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = LocalContentColor.current)
            if (!subtitle.isNullOrBlank()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** 供自定义内容沿用卡片内边距，避免每处手写 18dp。 */
@Composable
fun CardContent(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier = modifier.padding(TrackrTheme.dimens.cardPadding), content = content)
}
