package com.trackr.app.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.dropUnlessResumed
import com.trackr.app.bottomTabIcon
import com.trackr.app.bottomTabLabel
import com.trackr.core.designsystem.theme.TrackrTheme
import com.trackr.core.navigation.ScreenKey

/**
 * 底栏（M3 Expressive）：`ShortNavigationBar`，贴着屏幕底部通铺，图标在文字上方，
 * 选中项是图标 + 文字的胶囊。不额外加内边距——底栏是「贴着底边的一条」，不是悬浮卡片。
 *
 * 页签文字始终渲染（不随选中隐藏），无障碍和自动化测试都靠它定位。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
internal class MaterialAppTabBar : AppTabBar {
    override val collapsesOnScroll = true
    override val initialContentHeight = 80.dp

    @Composable
    override fun Content(tabs: List<ScreenKey>, selected: ScreenKey, onSelect: (ScreenKey) -> Unit, modifier: Modifier) {
        // 外层 Box 只负责撑满宽度；底栏自己不能带 fillMaxWidth。
        // ShortNavigationBar 内部用 `constraints.constrain(fixed(itemWidth))` 算每个 item 的宽，
        // 外层一旦把 minWidth 撑满，每个 item 都会被顶成整条宽，页签就会互相挤出去。
        Box(modifier = modifier.fillMaxWidth()) {
            // 底色用卡片色（surfaceBright）而不是默认的 surfaceContainer：
            // 我们的背景被压深成灰蓝，surfaceContainer 跟背景几乎同色，底栏会「消失」。
            // 白底通铺在灰背景上，跟卡片是同一套语言。
            ShortNavigationBar(
                containerColor = TrackrTheme.cardContainer,
                contentColor = MaterialTheme.colorScheme.onSurface,
                windowInsets = WindowInsets.navigationBars.only(WindowInsetsSides.Bottom),
            ) {
                tabs.forEach { key ->
                    ShortNavigationBarItem(
                        selected = selected == key,
                        onClick = dropUnlessResumed { onSelect(key) },
                        icon = { Icon(bottomTabIcon(key), contentDescription = null) },
                        label = {
                            Text(
                                text = bottomTabLabel(key),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                    )
                }
            }
        }
    }
}
