package com.trackr.ui.screens.linedetail

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.performScrollTo
import com.trackr.core.designsystem.theme.TrackrTheme
import com.trackr.core.model.BusLineDirection
import com.trackr.core.model.BusStop
import com.trackr.core.model.LiveBus
import com.trackr.core.model.TrackingSessionState
import com.trackr.core.model.RailMode
import androidx.compose.ui.text.TextLayoutResult
import com.trackr.ui.components.HorizontalRailTags
import com.trackr.ui.screens.linedetail.components.StationArrivalTags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 从某个站点点进线路详情：整页列表（含走向条）直接跳到那一站，不是从第 1 站开始。
 * 没有带站序的入口（搜索、收藏等）保持从顶部开始。
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LineDetailEntryScrollTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val stops = (1..30).map { order ->
        BusStop(stopId = "s$order", name = "S" + order.toString().padStart(2, '0'), order = order)
    }

    private val line = BusLineDirection(
        lineId = "line_1",
        name = "1路",
        startStop = "起点站",
        endStop = "终点站",
        firstTime = "06:00",
        lastTime = "22:00"
    )

    private fun stateOf(entryStopOrder: Int?): LineDetailUiState = LineDetailUiState(
        lineNameHint = line.name,
        isLoading = false,
        static = LineStatic(line = line, reverseDirection = null, stops = stops),
        selectedStop = stops.firstOrNull { it.order == entryStopOrder } ?: stops.first(),
        entryStopOrder = entryStopOrder
    )

    private fun show(state: LineDetailUiState) {
        composeTestRule.setContent {
            TrackrTheme {
                LineDetailScreen(state = state, onEvent = {})
            }
        }
    }

    @Test
    fun openedFromStation_jumpsHorizontalRailToThatStation() {
        show(stateOf(entryStopOrder = 20))

        // 默认横排：横条滚到第 20 站，第 1 站被滚出视野
        composeTestRule.onNodeWithContentDescription("S20").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("S01").assertIsNotDisplayed()
    }

    @Test
    fun openedFromStation_keepsCardVisibleWhileRailJumps() {
        show(stateOf(entryStopOrder = 20))

        // 走向条跳到第 20 站，主卡仍在顶上显示这一站的候车信息
        composeTestRule.onNodeWithText("S20").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("S20").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("S01").assertIsNotDisplayed()
    }

    @Test
    fun openedWithoutStation_startsFromTop() {
        show(stateOf(entryStopOrder = null))

        composeTestRule.onNodeWithContentDescription("S01").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("S20").assertIsNotDisplayed()
    }

    @Test
    fun longDirectionNames_scrollInsteadOfEllipsis() {
        // 顶上的「始发 → 终点」站名太长时不打省略号，交给跑马灯滚
        val longLine = line.copy(
            startStop = "人民东路学海路（南汇大学城）",
            endStop = "申昆路公交枢纽站（西区）"
        )
        val state = stateOf(entryStopOrder = null)
        show(state.copy(static = LineStatic(longLine, null, stops)))

        val text = "人民东路学海路（南汇大学城） → 申昆路公交枢纽站（西区）"
        val results = mutableListOf<TextLayoutResult>()
        composeTestRule.onNodeWithText(text, useUnmergedTree = true)
            .fetchSemanticsNode()
            .config.getOrNull(SemanticsActions.GetTextLayoutResult)
            ?.action
            ?.invoke(results)

        val layout = results.single()
        assertEquals(1, layout.lineCount)
        assertFalse("方向行被截成省略号", layout.isLineEllipsized(0))
    }

    @Test
    fun verticalMode_jumpsListToEntryStation() {
        // 走向条样式来自「我的」设置，线路页没有切换按钮
        show(stateOf(entryStopOrder = 20).copy(railMode = RailMode.Vertical))

        // 竖排走向条滚到第 20 站：主卡胶囊和走向条各出现一次「S20」，第 1 站没被组合出来
        composeTestRule.onAllNodesWithText("S20").assertCountEquals(2)
        composeTestRule.onNodeWithText("S01").assertDoesNotExist()
    }

    // ------------------------------------------------ 返回追踪站点时把那一站居中

    /** 这条线正在追 [trackedOrder]、但页面当前选中 [selectedOrder] 的状态 */
    private fun trackingElsewhereState(trackedOrder: Int, selectedOrder: Int): LineDetailUiState =
        stateOf(entryStopOrder = selectedOrder).copy(
            trackingSession = TrackingSessionState(
                isActive = true,
                lineId = line.lineId,
                lineName = line.name,
                targetOrder = trackedOrder,
                targetStopName = "S" + trackedOrder.toString().padStart(2, '0')
            )
        )

    @Test
    fun returnToTrackedStop_switchesSelectionAndBringsTheStopIntoView() {
        // 页面现在停在 S20，追的是 S02：点「返回追踪站点」后要回到 S02，
        // 并且把走向条滚到 S02 —— 而不是留在 S20 附近
        var state by mutableStateOf(trackingElsewhereState(trackedOrder = 2, selectedOrder = 20))
        composeTestRule.setContent {
            TrackrTheme {
                LineDetailScreen(
                    state = state,
                    onEvent = { event ->
                        if (event is LineDetailEvent.SelectStop) {
                            state = state.copy(selectedStop = event.stop)
                        }
                    }
                )
            }
        }

        composeTestRule.onNodeWithContentDescription("S20").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("S01").assertIsNotDisplayed()

        composeTestRule.onNodeWithText("返回追踪站点").performClick()
        composeTestRule.waitForIdle()

        // 选中切回 S02，走向条也滚过去了
        val tracked = composeTestRule.onNodeWithContentDescription("S02").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("S20").assertIsNotDisplayed()

        // 而且落在中间：S02 两侧都还看得到邻近站（说明没被顶到最边上）
        composeTestRule.onNodeWithContentDescription("S03").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("S05").assertIsDisplayed()
        tracked.assertIsDisplayed()
    }
    
    @Test
    fun returnToTrackedStop_centersItNotJustScrollsToIt() {
        // 「滚过去」和「滚到中间」的区别：如果只是 scrollToItem，S02 会贴在最左边，
        // 左侧没有站、右侧能看到一大串。这里断言左侧也看得到站，说明它真的在中间。
        var state by mutableStateOf(trackingElsewhereState(trackedOrder = 15, selectedOrder = 2))
        composeTestRule.setContent {
            TrackrTheme {
                LineDetailScreen(
                    state = state,
                    onEvent = { event ->
                        if (event is LineDetailEvent.SelectStop) {
                            state = state.copy(selectedStop = event.stop)
                        }
                    }
                )
            }
        }

        composeTestRule.onNodeWithText("返回追踪站点").performClick()
        composeTestRule.waitForIdle()

        // S15 落在正中：360dp 视口约放得下 7 列，实际可见 S12..S18，
        // 左右各 3 个邻居 —— 说明它在中间，不是被顶到最左边
        composeTestRule.onNodeWithContentDescription("S15").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("S12").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("S18").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("S11").assertIsNotDisplayed()
        composeTestRule.onNodeWithContentDescription("S19").assertIsNotDisplayed()
    }

    @Test
    fun returnToTrackedStop_inVerticalMode_scrollsListToThatStop() {
        var state by mutableStateOf(
            trackingElsewhereState(trackedOrder = 2, selectedOrder = 20)
                .copy(railMode = RailMode.Vertical)
        )
        composeTestRule.setContent {
            TrackrTheme {
                LineDetailScreen(
                    state = state,
                    onEvent = { event ->
                        if (event is LineDetailEvent.SelectStop) {
                            state = state.copy(selectedStop = event.stop)
                        }
                    }
                )
            }
        }

        composeTestRule.onNodeWithText("返回追踪站点").performClick()
        composeTestRule.waitForIdle()

        // 竖排：回到 S02（站表开头），S20 不在视口里。
        // 开头那一站没法再往上滚，所以这里只能验证「滚到了」，居中排在下面的用例里验证。
        composeTestRule.onAllNodesWithText("S02").assertCountEquals(2)
        composeTestRule.onNodeWithText("S20").assertDoesNotExist()
    }

    @Test
    fun returnToTrackedStop_inVerticalMode_putsItNearTheMiddle() {
        // 竖排每一行高度不固定，居中靠 LazyListState 量出来的偏移算。
        // 选中间那一站，前后都该留得出空间：不是被顶在列表最上面。
        var state by mutableStateOf(
            trackingElsewhereState(trackedOrder = 15, selectedOrder = 2)
                .copy(railMode = RailMode.Vertical)
        )
        composeTestRule.setContent {
            TrackrTheme {
                LineDetailScreen(
                    state = state,
                    onEvent = { event ->
                        if (event is LineDetailEvent.SelectStop) {
                            state = state.copy(selectedStop = event.stop)
                        }
                    }
                )
            }
        }

        composeTestRule.onNodeWithText("返回追踪站点").performClick()
        composeTestRule.waitForIdle()

        // 主卡胶囊和走向条都会写 S15，所以按「可见的站」来数，而不是要求唯一
        fun isVisible(order: Int) =
            composeTestRule.onAllNodesWithText("S$order").fetchSemanticsNodes().isNotEmpty()

        val above = (5..14).count(::isVisible)
        val below = (16..25).count(::isVisible)
        // 没居中时 S15 会贴在列表顶部（above = 0）；居中后上下各有若干站
        // 没居中时 S15 会贴在列表顶部（above = 0）。
        // 上下都看得到站就说明它在中间；卡片高度变化会改变能塞下几站，所以不比具体数字，
        // 而是要求「上下都有」且上方不太少（≥2 说明不是贴顶）。
        assertTrue("S15 上方应看得到站（实际 $above），贴顶时是 0", above >= 2)
        assertTrue("S15 下方也应看得到站（实际 $below）", below >= 2)
    }

    // ------------------------------------------------ 间隔线下方的「定位到当前站」按钮

    @Test
    fun locateButton_scrollsRailBackToSelectedStop() {
        // 从第 20 站进来（走向条已停在 S20），再把横条滑到最左端，
        // 然后点主卡间隔线下方的定位圆钮：应当滚回 S20 并让它在中间。
        show(stateOf(entryStopOrder = 20))
        composeTestRule.onNodeWithContentDescription("S20").assertIsDisplayed()

        // 滑到最左：S20 离开视野
        composeTestRule.onNodeWithTag(HorizontalRailTags.ROOT).performTouchInput {
            swipeRight(startX = centerX, endX = width * 4f)
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithContentDescription("S20").assertIsNotDisplayed()

        composeTestRule.onNodeWithContentDescription("定位到当前站点").performClick()
        composeTestRule.waitForIdle()

        // 定位回来了，而且居中：左右都看得到邻居
        composeTestRule.onNodeWithContentDescription("S20").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("S17").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("S23").assertIsDisplayed()
    }

    @Test
    fun locateButton_isShownInBottomBar() {
        // 原先放在主卡分隔线下方，会挤占「下一辆 … 分钟」那一行；挪到底栏「追踪这班车」左边
        show(stateOf(entryStopOrder = 20))

        composeTestRule.onNodeWithContentDescription("定位到当前站点").assertIsDisplayed()
    }

    @Test
    // 真的用 320dp 跑（类上是 360dp）：底栏多了一个圆钮，最窄屏要确认没被挤掉
    @Config(qualifiers = "w320dp-h800dp")
    fun bottomBar_withLocateButton_stillFitsOn320dp() {
        // 底栏现在有四个东西：定位圆钮 + 主按钮 + 换向 + 乘车码。
        // 320dp 小屏最窄，主按钮被 weight(1f) 压缩，文字要还能显示、按钮不能被挤出屏幕。
        composeTestRule.setContent {
            TrackrTheme {
                LineDetailScreen(state = stateOf(entryStopOrder = 20), onEvent = {})
            }
        }

        val root = composeTestRule.onRoot().fetchSemanticsNode().boundsInRoot
        // 这条线没有反向方向，底栏只有「定位 + 主按钮」；重点是定位钮不能被挤出屏幕
        val locate = composeTestRule.onNodeWithContentDescription("定位到当前站点")
            .fetchSemanticsNode().boundsInRoot
        assertTrue("定位钮被挤出屏幕", locate.left >= root.left - 0.5f && locate.right <= root.right + 0.5f)
        // 主按钮仍在（被 weight 压缩但不能消失）
        composeTestRule.onNodeWithText("追踪这班车").assertExists()
    }

    // ------------------------------------------------ 分隔线下方那一段的留白

    @Test
    fun sectionBelowDivider_hasEqualCompactGapAboveAndBelow() {
        // 分隔线以下只剩一行文字 + 一个按钮，内容很轻，原来上下各 16dp 显得空、卡片偏高。
        // 现在上下各 10dp，而且两边必须相等（否则又会出现「贴着分隔线、离底边很远」的观感）。
        // 直接量像素：上 = 文字行顶 − 分隔线底；下 = 卡片底 − 文字行底。
        show(stateOf(entryStopOrder = 23))

        val divider = composeTestRule.onNodeWithTag(StationArrivalTags.DIVIDER)
            .fetchSemanticsNode().boundsInRoot
        // 量「整行」而不是里面的文字/按钮：后者自带内边距，量出来会偏
        val row = composeTestRule.onNodeWithTag(StationArrivalTags.NEXT_BUS_ROW)
            .fetchSemanticsNode().boundsInRoot

        val above = row.top - divider.bottom

        // 卡片底边：真的量出来，不是拿 10dp 反推（那样等于没验）
        val card = composeTestRule.onNodeWithTag("line_hero_card")
            .fetchSemanticsNode().boundsInRoot
        val below = card.bottom - row.bottom

        assertEquals("分隔线到这一行应留 10dp（实测 $above）", 10f, above, 0.5f)
        assertEquals("上下留白要一样（上 $above / 下 $below）", above, below, 0.5f)
        assertTrue("卡片底边应包住这一行（card=${card.bottom} row=${row.bottom}）", card.bottom > row.bottom)
    }

    @Test
    fun busListMode_stillShowsBusRowsInFixedCard() {
        // 主卡固定 + 最多六成高：车辆列表在卡内显示，不被裁掉
        val state = stateOf(entryStopOrder = 20).copy(
            panelMode = PanelMode.BUS_LIST,
            live = LineLive(
                buses = listOf(LiveBus(busId = "b1", plateOrFleetNo = "沪A1234", order = 21, etaSeconds = 120))
            )
        )
        show(state)

        composeTestRule.onNodeWithText("沪A1234").assertIsDisplayed()
    }

    @Test
    fun horizontalMode_tallCardScrollsWholePageDownToRail() {
        // 横排整页一起滚、主卡不限高：30 辆车把主卡撑高，走向条被推到首屏之外
        val buses = (1..30).map { index ->
            LiveBus(busId = "b$index", plateOrFleetNo = "沪A" + index.toString().padStart(4, '0'), order = index)
        }
        show(
            stateOf(entryStopOrder = 20).copy(
                panelMode = PanelMode.BUS_LIST,
                live = LineLive(buses = buses)
            )
        )

        composeTestRule.onNodeWithContentDescription("S20").assertIsNotDisplayed()

        // 滚下去能看到横条：主卡没被限高裁成卡内滚动
        // （先滚横条整体；横条自己的横向滚动带不动纵向位置）
        composeTestRule.onNodeWithTag(HorizontalRailTags.ROOT).performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("S20").assertIsDisplayed()
    }

    @Test
    fun collapseButton_shrinksCardToSingleRowAndExpandsBack() {
        show(stateOf(entryStopOrder = 20))

        // 展开态：详细内容都在
        composeTestRule.onNodeWithText("第 20 站").assertIsDisplayed()

        composeTestRule.onNodeWithContentDescription("收起卡片").performClick()

        // 收起：详细内容消失，只剩候车站、到站和展开按钮
        composeTestRule.onNodeWithText("第 20 站").assertDoesNotExist()
        composeTestRule.onNodeWithText("S20").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("展开卡片").assertIsDisplayed()

        composeTestRule.onNodeWithContentDescription("展开卡片").performClick()

        // 再展开：详细内容回来
        composeTestRule.onNodeWithText("第 20 站").assertIsDisplayed()
    }
}
