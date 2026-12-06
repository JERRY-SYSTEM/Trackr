package com.trackr.core.network.remote.mygolbs

import com.trackr.core.network.testing.mockHttpClient
import com.trackr.core.network.testing.mockResponse
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 掌上公交源的车辆速度。
 *
 * 上游 `list` 里**没有** speed 字段，速度在顶层 `speedlist`：
 * `[{"co":"green","speed":811.0}, ...]`，按站序一段一个（长度 = 站数 - 1）。
 *
 * `speed` 的单位是**米/分钟**：811 m/min ≈ 48.7 km/h，是厦门快2路（BRT）实测的巡航速度；
 * 若按 km/h 直读会得到 811 km/h，比高铁还快。
 *
 * 取速度的下标是车辆的 `list[i].index`（站序），因为这个 `index` 就是「车正走的那一段」的起点站。
 * 实测：`speedlist[index]` 与车辆真实位移速度的相关性在 offset=0 时最高（r=0.40），
 * 偏移 -2/-1/+1/+2 都更差，说明下标对齐关系成立。
 */
class MygolbsSegmentSpeedTest {

    private val lineStaticJson = """
    {
      "status": 1,
      "firstLast": [{"first": "05:50", "last": "20:30"}],
      "data": [
        {"stationName": "同安枢纽站", "stationOrder": 1, "stationsStatus": 1},
        {"stationName": "城南站", "stationOrder": 2, "stationsStatus": 1},
        {"stationName": "工业集中区站", "stationOrder": 3, "stationsStatus": 1},
        {"stationName": "官浔站", "stationOrder": 4, "stationsStatus": 1},
        {"stationName": "第一码头站", "stationOrder": 5, "stationsStatus": 1}
      ]
    }
    """.trimIndent()

    private fun realtime(vararg buses: String, speedlist: String) = """
    {
      "status": 1, "runState": 0, "hasReal": 1,
      "list": [${buses.joinToString(",")}],
      "speedlist": $speedlist,
      "routeOnStationRTimeInfoList": []
    }
    """.trimIndent()

    private fun client(realtimeJson: String) = MygolbsApiClient(
        mockHttpClient { request ->
            when {
                request.body.contains("CMD=103") -> mockResponse(request, lineStaticJson)
                request.body.contains("CMD=104") -> mockResponse(request, realtimeJson)
                else -> mockResponse(request, """{"status":1,"data":[]}""")
            }
        }
    )

    @Test
    fun metersPerMinute_isConvertedToKmh() = runBlocking {
        // 811 米/分钟 = 48.66 km/h
        val json = realtime(
            """{"busNumber":"闽D09223D","index":0,"statusType":"1","stationName":"城南站"}""",
            speedlist = """[{"co":"green","speed":811.0},{"co":"green","speed":868.0}]"""
        )

        val bus = client(json).getLineDetail("mg:350200:厦门市:快2路:1", targetOrder = 5).buses.single()

        assertEquals(48.66, bus.speedKmh, 0.01, "811 米/分钟要换算成 48.66 km/h，不是 811")
        assertTrue(bus.speedKmh < 200.0, "公交速度不该超过 200 km/h —— 说明写成了按 km/h 直读")
    }

    @Test
    fun busTakesSpeedOfItsOwnSegment() = runBlocking {
        // 两辆车在不同段：index=0 → 第 1 段(811)，index=2 → 第 3 段(838)
        val json = realtime(
            """{"busNumber":"闽A11111","index":0,"statusType":"1","stationName":"城南站"}""",
            """{"busNumber":"闽B22222","index":2,"statusType":"1","stationName":"官浔站"}""",
            speedlist = """[{"co":"green","speed":811.0},{"co":"green","speed":868.0},{"co":"green","speed":838.0}]"""
        )

        val buses = client(json).getLineDetail("mg:350200:厦门市:快2路:1", targetOrder = 5).buses
            .associateBy { it.busId }

        assertEquals(48.66, buses.getValue("闽A11111").speedKmh, 0.01, "index=0 取第 1 段")
        assertEquals(50.28, buses.getValue("闽B22222").speedKmh, 0.01, "index=2 取第 3 段")
    }

    @Test
    fun missingSpeedlist_leavesSpeedUnknown_notFabricated() = runBlocking {
        // 上游没给 speedlist（例如非运营时间、名单为空）：宁可 0（UI 不显示），也不编一个数
        val json = """
        {
          "status": 1, "runState": 0, "hasReal": 1,
          "list": [{"busNumber":"闽A11111","index":0,"statusType":"1","stationName":"城南站"}],
          "routeOnStationRTimeInfoList": []
        }
        """.trimIndent()

        val bus = client(json).getLineDetail("mg:350200:厦门市:快2路:1", targetOrder = 5).buses.single()

        assertEquals(0.0, bus.speedKmh, 0.0, "没有数据就不显示，不能编造")
    }

    @Test
    fun busOnLastStop_hasNoSegment_getsZero() = runBlocking {
        // 最后一站没有「下一段」，speedlist 比站数少 1；这里不能越界，也不能拿到别人的速度
        val json = realtime(
            """{"busNumber":"闽A11111","index":4,"statusType":"0","stationName":"第一码头站"}""",
            speedlist = """[{"co":"green","speed":811.0},{"co":"green","speed":868.0},{"co":"green","speed":838.0},{"co":"green","speed":825.0}]"""
        )

        val bus = client(json).getLineDetail("mg:350200:厦门市:快2路:1", targetOrder = 5).buses.single()

        assertEquals(0.0, bus.speedKmh, 0.0, "末站没有下一段，给 0")
    }

    @Test
    fun stoppedBus_hidesSpeed_insteadOfShowingSegmentSpeed() = runBlocking {
        // speedlist 是「这一段路的通行速度」，不是这辆车的瞬时速度。
        // 实测厦门快2路有 8 辆车停在站台 6~46 米内（statusType=0、实际速度≈0），
        // 却拿到了 39~52 km/h —— 停站的车显示 48 km/h 会误导用户。
        // 所以只有**真正在途**的车才带速度。
        val json = realtime(
            // 第 1 辆已到站（statusType=0），第 2 辆在途（statusType=1），同一段
            """{"busNumber":"闽A11111","index":1,"statusType":"0","stationName":"城南站"}""",
            """{"busNumber":"闽B22222","index":1,"statusType":"1","stationName":"工业集中区站"}""",
            speedlist = """[{"co":"green","speed":811.0},{"co":"green","speed":868.0}]"""
        )

        val buses: List<com.trackr.core.model.LiveBus> =
            client(json).getLineDetail("mg:350200:厦门市:快2路:1", targetOrder = 5).buses

        val stopped = buses.single { it.busId == "闽A11111" }
        val moving = buses.single { it.busId == "闽B22222" }

        assertEquals(true, stopped.isArrived, "这辆应判为已到站")
        assertEquals(0.0, stopped.speedKmh, 0.0, "停站的车不显示速度")

        assertEquals(false, moving.isArrived, "这辆在途")
        assertEquals(52.08, moving.speedKmh, 0.01, "在途的车显示它所在路段的速度")
    }

    @Test
    fun twoMovingBusesOnSameSegment_shareSpeed() = runBlocking {
        // 在途车之间仍是路段级数据：同一段的两辆在途车会显示同一个值（源粒度如此）
        val json = realtime(
            """{"busNumber":"闽A11111","index":1,"statusType":"1","stationName":"城南站"}""",
            """{"busNumber":"闽B22222","index":1,"statusType":"1","stationName":"城南站"}""",
            speedlist = """[{"co":"green","speed":811.0},{"co":"green","speed":868.0}]"""
        )

        val buses: List<com.trackr.core.model.LiveBus> =
            client(json).getLineDetail("mg:350200:厦门市:快2路:1", targetOrder = 5).buses

        assertEquals(2, buses.size)
        buses.forEach { bus ->
            assertEquals(52.08, bus.speedKmh, 0.01, "${bus.busId} 应取所在路段速度")
        }
    }
    @Test
    fun zeroSpeedInList_isTreatedAsUnknown() = runBlocking {
        // 上游偶尔给 speed=0（车停着/数据缺失），不能变成 0 km/h 的「有效」值
        val json = realtime(
            """{"busNumber":"闽A11111","index":1,"statusType":"1","stationName":"工业集中区站"}""",
            speedlist = """[{"co":"green","speed":811.0},{"co":"green","speed":0.0}]"""
        )

        val bus = client(json).getLineDetail("mg:350200:厦门市:快2路:1", targetOrder = 5).buses.single()

        assertEquals(0.0, bus.speedKmh, 0.0, "0 视为未知")
    }
}
