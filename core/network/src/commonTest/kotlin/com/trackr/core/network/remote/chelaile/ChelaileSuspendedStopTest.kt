package com.trackr.core.network.remote.chelaile

import com.trackr.core.model.BusStop
import com.trackr.core.network.testing.mockHttpClient
import com.trackr.core.network.testing.mockResponse
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 「暂时不停靠」的站（车来了给它写的站序是哨兵 999）不能原样透传：
 * 一趟线里会有好几个站 order 都是 999，走向条的选中态按 order 比较 → 点一个全亮，
 * 主卡右上角还会显示「第 999 站」。
 */
class ChelaileSuspendedStopTest {

    /** 厦门 722 路的真实形状：中间连续四站暂时不停靠，上游给的都是 999 */
    private fun lineDetailBody(): String = """
        {
          "jsonr": {
            "data": {
              "line": {
                "lineId": "722_0",
                "name": "722路",
                "lineNo": "722",
                "direction": 0,
                "startSn": "大嵙公交场站",
                "endSn": "翔安投资大厦"
              },
              "stations": [
                {"sId": "s1", "sn": "大嵙公交场站", "order": 1},
                {"sId": "s2", "sn": "大嵙码头", "order": 2},
                {"sId": "s3", "sn": "北门", "order": 999},
                {"sId": "s4", "sn": "大嵙东路口", "order": 999},
                {"sId": "s5", "sn": "战地旅游园", "order": 999},
                {"sId": "s6", "sn": "大嵙海鲜城", "order": 999},
                {"sId": "s7", "sn": "双沪", "order": 7},
                {"sId": "s8", "sn": "翔安投资大厦", "order": 8}
              ],
              "buses": []
            }
          }
        }
    """.trimIndent()

    private fun client() = ChelaileApiClient(
        mockHttpClient { request -> mockResponse(request, lineDetailBody()) }
    )

    @Test
    fun skippedStops_getSequentialOrders_soSelectionIsUnique() = runBlocking {
        val stops = client().getLineDetail(cityId = "035", lineId = "722_0").stops

        assertEquals(
            listOf("大嵙公交场站", "大嵙码头", "北门", "大嵙东路口", "战地旅游园", "大嵙海鲜城", "双沪", "翔安投资大厦"),
            stops.map { it.name }
        )
        // 站序唯一且连续：走向条按 order 判选中，重复就会「点一个全亮」
        assertEquals((1..8).toList(), stops.map { it.order })
        assertEquals(stops.size, stops.map { it.order }.toSet().size)
    }

    @Test
    fun skippedStops_areMarkedSuspended() = runBlocking {
        val stops = client().getLineDetail(cityId = "035", lineId = "722_0").stops

        assertEquals(
            listOf(false, false, true, true, true, true, false, false),
            stops.map { it.isSuspended }
        )
        stops.filter { it.isSuspended }.forEach {
            assertEquals(BusStop.SUSPENDED_NOTE, it.statusNote)
        }
        // 正常停靠的站不要顺手打上附注
        assertFalse(stops.first().isSuspended)
        assertTrue(stops[2].statusNote != null)
    }

    @Test
    fun normalStopList_isNotTouched() = runBlocking {
        val body = """
            {
              "jsonr": {
                "data": {
                  "line": {"lineId": "l1", "name": "1路", "lineNo": "1", "direction": 0},
                  "stations": [
                    {"sId": "a", "sn": "起点站", "order": 1},
                    {"sId": "b", "sn": "人民路", "order": 2},
                    {"sId": "c", "sn": "终点站", "order": 3}
                  ],
                  "buses": []
                }
              }
            }
        """.trimIndent()
        val client = ChelaileApiClient(mockHttpClient { request -> mockResponse(request, body) })

        val stops = client.getLineDetail(cityId = "035", lineId = "l1").stops

        assertEquals(listOf(1, 2, 3), stops.map { it.order })
        assertTrue(stops.none { it.isSuspended })
    }
}
