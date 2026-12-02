package com.trackr.ui.screens.me

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.trackr.core.designsystem.theme.TrackrTheme
import com.trackr.core.model.RailMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 设置页的选项行改成了下拉菜单：点行弹出、选中即写回、选当前项不发事件。
 * （弹窗是独立窗口，语义坐标量不到屏幕位置，这里只测交互。）
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h1600dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MeDropdownMenuTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun render(events: MutableList<MeEvent>) {
        composeTestRule.setContent {
            TrackrTheme {
                MeScreen(state = MeUiState(), onEvent = { events += it })
            }
        }
        composeTestRule.onNode(hasScrollAction()).performScrollToNode(hasText("走向条样式"))
    }

    @Test
    fun tappingRowOpensMenu_andSelectingWritesSetting() {
        val events = mutableListOf<MeEvent>()
        render(events)

        composeTestRule.onNodeWithText("横排").performClick()
        composeTestRule.onNodeWithText("竖排").assertIsDisplayed()

        composeTestRule.onNodeWithText("竖排").performClick()
        assertEquals(listOf(MeEvent.SetRailMode(RailMode.Vertical)), events)
    }

    @Test
    fun selectingCurrentOption_sendsNoEvent() {
        val events = mutableListOf<MeEvent>()
        render(events)

        composeTestRule.onNodeWithText("横排").performClick()
        // 菜单里的「横排」和行上的值同名，取最后一个（菜单项）点
        composeTestRule.onAllNodesWithText("横排").onLast().performClick()
        assertTrue("选当前项不该发事件", events.isEmpty())
    }
}
