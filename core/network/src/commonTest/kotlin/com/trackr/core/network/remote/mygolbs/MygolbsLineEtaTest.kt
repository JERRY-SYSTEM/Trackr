package com.trackr.core.network.remote.mygolbs

import com.trackr.core.domain.arrival.ArrivalRules
import com.trackr.core.domain.arrival.ArrivalState
import com.trackr.core.domain.arrival.ArrivalText
import com.trackr.core.network.testing.mockHttpClient
import com.trackr.core.network.testing.mockResponse
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/**
 * 线路详情页的「即将进站」：上游 `busToStationTime = 0` 是「小于 1 分钟」，
 * 不是没有预测。以前线路页会算成「下一站 · 暂无到站时间」，
 * 而同一辆车在首页是「到站了」——同一个状态两个页面说法不一样。
 */
class MygolbsLineEtaTest {

    private val lineStaticJson = """
    {
      "status": 1,
      "firstLast": [{"first": "05:50", "last": "20:30"}],
      "data": [
        {"stationName": "起点站", "stationOrder": 1, "stationsStatus": 1},
        {"stationName": "中间站", "stationOrder": 2, "stationsStatus": 1},
        {"stationName": "测试站", "stationOrder": 3, "stationsStatus": 1}
      ]
    }
    """.trimIndent()

    /** 一辆车正开往第 3 站（本站），上游说「小于 1 分钟」 */
    private val lineRealtimeJson = """
    {
      "status": 1, "runState": 0, "hasReal": 1,
      "list": [{"busNumber": "闽D12790D", "index": 2, "statusType": "1", "stationName": "测试站"}],
      "routeOnStationRTimeInfoList": [
        {"busNumber": "闽D12790D", "busToStationCount": 1, "busToStationTime": 0.0, "busToStationDistance": 150}
      ]
    }
    """.trimIndent()

    private fun client(realtime: String = lineRealtimeJson) = MygolbsApiClient(
        mockHttpClient { request ->
            when {
                request.body.contains("CMD=103") -> mockResponse(request, lineStaticJson)
                request.body.contains("CMD=104") -> mockResponse(request, realtime)
                else -> mockResponse(request, """{"status":1,"data":[]}""")
            }
        }
    )

    @Test
    fun lessThanOneMinute_isImminent_notArrived() = runBlocking {
        val detail = client().getLineDetail("mg:350200:厦门市:722路:1", targetOrder = 3)

        val bus = detail.buses.single()
        assertEquals(3, bus.order, "车在最后一站区间里，位置就是本站")
        assertIs<Int>(bus.etaSeconds)
        assertEquals(
            true,
            ArrivalRules.isEtaImminent(bus.etaSeconds),
            "0 分钟要落进「即将进站」区间，不能当成无预测"
        )

        val state = ArrivalText.stateFor(
            targetOrder = 3,
            buses = detail.buses,
            startStop = "起点站",
            firstTime = "05:50",
            lastTime = "20:30"
        )
        // 「小于1分钟」= 车还没停靠：显示「即将进站」，以前错写成「到站了」
        assertEquals(ArrivalState.Imminent(), state, "「小于1分钟」是即将进站，不是到站了")
        assertEquals("即将进站", ArrivalText.format(state).value)
    }

    @Test
    fun missingMinutesField_isNotTreatedAsArriving() = runBlocking {
        // 缺字段（不是 0）时不能瞎判成即将进站
        val realtime = """
        {
          "status": 1, "runState": 0, "hasReal": 1,
          "list": [{"busNumber": "闽D12790D", "index": 0, "statusType": "1", "stationName": "中间站"}],
          "routeOnStationRTimeInfoList": [{"busNumber": "闽D12790D", "busToStationCount": 3}]
        }
        """.trimIndent()

        val detail = client(realtime).getLineDetail("mg:350200:厦门市:722路:1", targetOrder = 3)

        val bus = detail.buses.single()
        assertEquals(-1, bus.etaSeconds, "缺 busToStationTime 就是没有预测")
    }
}
