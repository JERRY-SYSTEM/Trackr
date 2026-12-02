package com.trackr.app.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationItemIconPosition
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.dropUnlessResumed
import com.trackr.app.bottomTabIcon
import com.trackr.app.bottomTabLabel
import com.trackr.core.navigation.ScreenKey

/**
 * 底栏（M3 Expressive）：`ShortNavigationBar` —— 悬浮的圆角条，选中项是「图标 + 文字」的胶囊，
 * 未选中项只有图标文字并排、无底色。比经典 `NavigationBar` 更矮更紧凑，也更有 Expressive 的块面感。
 *
 * 页签文字始终渲染（不随选中隐藏），无障碍和自动化测试都靠它定位。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
internal class MaterialAppTabBar : AppTabBar {
    override val collapsesOnScroll = true
    override val initialContentHeight = 80.dp

    @Composable
    override fun Content(tabs: List<ScreenKey>, selected: ScreenKey, onSelect: (ScreenKey) -> Unit, modifier: Modifier) {
        // 外层 Box 负责撑满宽度并留边；底栏自己不能带 fillMaxWidth。
        // ShortNavigationBar 内部用 `constraints.constrain(fixed(itemWidth))` 算每个 item 的宽，
        // 外层一旦把 minWidth 撑满，每个 item 都会被顶成整条宽，页签就会互相挤出去。
        Box(
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .navigationBarsPadding(),
        ) {
            ShortNavigationBar(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurface,
                windowInsets = WindowInsets(0, 0, 0, 0),
            ) {
                tabs.forEach { key ->
                    val label = bottomTabLabel(key)
                    ShortNavigationBarItem(
                        selected = selected == key,
                        onClick = dropUnlessResumed { onSelect(key) },
                        icon = { Icon(bottomTabIcon(key), contentDescription = null) },
                        label = { Text(label) },
                        iconPosition = NavigationItemIconPosition.Start,
                    )
                }
            }
        }
    }
}
