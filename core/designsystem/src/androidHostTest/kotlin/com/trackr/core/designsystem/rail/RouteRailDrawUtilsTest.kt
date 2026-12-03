package com.trackr.core.designsystem.rail

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class RouteRailDrawUtilsTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun testConstants_unifyValues() {
        assertEquals(3.dp, RouteRailStrokeWidth)
        assertEquals(9.dp, RouteRailMarkerLength)
        assertEquals(5.dp, RouteRailMarkerHalfSpread)
    }

    @Test
    fun mergeTrackRuns_emptyInput_isEmpty() {
        assertEquals(emptyList<RailTrackRun>(), mergeTrackRuns(emptyList()))
    }

    @Test
    fun mergeTrackRuns_singleColor_isOneRunAcrossWholeLine() {
        val green = Color.Green
        // 4 段同色 → 首站到末站一条线
        assertEquals(
            listOf(RailTrackRun(startIndex = 0, endIndex = 4, color = green)),
            mergeTrackRuns(List(4) { green })
        )
    }

    @Test
    fun mergeTrackRuns_mergesAdjacentSameColor_andSplitsOnlyOnColorChange() {
        val gray = Color.Gray
        val green = Color.Green
        // 1→2、2→3 已过站灰；3→4、4→5 乘车区间绿
        assertEquals(
            listOf(
                RailTrackRun(startIndex = 0, endIndex = 2, color = gray),
                RailTrackRun(startIndex = 2, endIndex = 4, color = green)
            ),
            mergeTrackRuns(listOf(gray, gray, green, green))
        )
    }

    @Test
    fun mergeTrackRuns_alternatingColors_keepsEverySegment() {
        val gray = Color.Gray
        val green = Color.Green
        assertEquals(
            listOf(
                RailTrackRun(0, 1, green),
                RailTrackRun(1, 2, gray),
                RailTrackRun(2, 3, green)
            ),
            mergeTrackRuns(listOf(green, gray, green))
        )
    }

    @Test
    fun mergeTrackRuns_coversWholeLineWithoutGap() {
        val runs = mergeTrackRuns(listOf(Color.Green, Color.Gray, Color.Gray, Color.Green))
        // 首段从 0 站开始，末段到最后一站结束，中间首尾相接：整条线一笔不断
        assertEquals(0, runs.first().startIndex)
        assertEquals(4, runs.last().endIndex)
        runs.zipWithNext().forEach { (a, b) -> assertEquals(a.endIndex, b.startIndex) }
    }

    @Test
    fun testDrawHelpers_executeWithoutCrash() {
        composeTestRule.setContent {
            Canvas(modifier = Modifier.size(200.dp, 200.dp)) {
                drawHorizontalRailTrack(
                    runs = mergeTrackRuns(listOf(Color.Green, Color.Gray)),
                    stationXs = listOf(0f, 100f, 200f),
                    y = 20f
                )
                drawVerticalRailTrack(
                    x = 20f,
                    startY = 0f,
                    endY = 200f,
                    color = Color.Gray
                )
                drawRailBusMarker(
                    center = Offset(100f, 20f),
                    direction = RailDirection.Right,
                    color = Color.Green,
                    haloColor = Color.White
                )
                drawRailBusMarker(
                    center = Offset(20f, 100f),
                    direction = RailDirection.Down,
                    color = Color.Green
                )
            }
        }
        composeTestRule.waitForIdle()
    }
}
