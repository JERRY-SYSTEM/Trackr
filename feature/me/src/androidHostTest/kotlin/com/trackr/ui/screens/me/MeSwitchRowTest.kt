package com.trackr.ui.screens.me

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.trackr.core.designsystem.theme.TrackrTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 开关行的整行点击。
 *
 * 行底色用 `background` 而不是 `Surface`（非等角圆角下 Surface 会吃掉点击），
 * 水波纹改由只裁绘制的 `clipContentTo` 裁进圆角——这两步都不能顺手换成 `clip`，
 * 否则命中区域会被一起裁掉，整行就点不动了。这个测试守住这条。
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h1600dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MeSwitchRowTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun tappingSwitchRow_togglesElderMode() {
        val events = mutableListOf<MeEvent>()
        composeTestRule.setContent {
            TrackrTheme {
                MeScreen(state = MeUiState(), onEvent = { events += it })
            }
        }

        composeTestRule.onNodeWithText("长辈版").performClick()

        assertEquals(listOf<MeEvent>(MeEvent.SetElderMode(true)), events)
    }
}
