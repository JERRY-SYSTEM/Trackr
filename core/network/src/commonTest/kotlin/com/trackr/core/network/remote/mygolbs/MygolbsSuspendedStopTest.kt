package com.trackr.core.network.remote.mygolbs

import com.trackr.core.model.BusStop
import com.trackr.core.network.testing.mockHttpClient
import com.trackr.core.network.testing.mockResponse
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 掌上公交 `stationsStatus` 的「暂时不停靠」（0）要落成 [BusStop.isSuspended]：
 * 走向条得单独标出来，不能和「响应式停靠」这类条件停靠混成一个样式。
 */
class MygolbsSuspendedStopTest {

    private val lineStaticJson = """
    {
      "status": 1,
      "routeId": 17,
      "firstLast": [{"first": "05:50", "last": "20:30"}],
      "commonts": "票价1元",
      "data": [
        {"stationName": "大嵙公交场站", "stationOrder": 1, "stationsStatus": 1},
        {"stationName": "北门", "stationOrder": 2, "stationsStatus": 0},
        {"stationName": "战地旅游园", "stationOrder": 3, "stationsStatus": 5},
        {"stationName": "翔安投资大厦", "stationOrder": 4, "stationsStatus": 1}
      ]
    }
    """.trimIndent()

    private val lineRealtimeJson =
        """{"status": 1, "runState": 0, "hasReal": 1, "list": [], "routeOnStationRTimeInfoList": []}"""

    private fun client() = MygolbsApiClient(
        mockHttpClient { request ->
            val body = request.body
            when {
                body.contains("CMD=103") -> mockResponse(request, lineStaticJson)
                body.contains("CMD=104") -> mockResponse(request, lineRealtimeJson)
                else -> mockResponse(request, """{"status":1,"data":[]}""")
            }
        }
    )

    @Test
    fun stationsStatus0_marksStopSuspended() = runBlocking {
        val stops = client().getLineDetail("mg:350200:厦门市:722路:1", targetOrder = 1).stops

        val suspended = stops.single { it.name == "北门" }
        assertTrue(suspended.isSuspended)
        assertEquals(BusStop.SUSPENDED_NOTE, suspended.statusNote)
    }

    @Test
    fun conditionalStops_stayOutOfSuspendedBucket() = runBlocking {
        val stops = client().getLineDetail("mg:350200:厦门市:722路:1", targetOrder = 1).stops

        // 响应式停靠（5）是「可能要招呼一下」，不是「这站不停」
        val conditional = stops.single { it.name == "战地旅游园" }
        assertFalse(conditional.isSuspended)
        assertEquals("响应式停靠", conditional.statusNote)

        val normal = stops.single { it.name == "大嵙公交场站" }
        assertFalse(normal.isSuspended)
        assertNull(normal.statusNote)
    }

    @Test
    fun stationOrders_stayAsUpstreamGaveThem() = runBlocking {
        val stops = client().getLineDetail("mg:350200:厦门市:722路:1", targetOrder = 1).stops

        assertEquals(listOf(1, 2, 3, 4), stops.map { it.order })
    }
}
