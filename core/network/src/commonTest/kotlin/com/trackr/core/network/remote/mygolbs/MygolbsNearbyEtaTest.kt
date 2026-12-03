package com.trackr.core.network.remote.mygolbs

import com.trackr.core.domain.arrival.ArrivalRules
import com.trackr.core.domain.arrival.ArrivalText
import com.trackr.core.domain.arrival.ArrivalTone
import com.trackr.core.domain.platform.MonotonicClock
import com.trackr.core.domain.platform.ProcessMonotonicClock
import com.trackr.core.network.testing.MockReply
import com.trackr.core.network.testing.mockHttpClient
import io.ktor.http.decodeURLPart
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 首页附近站卡片要和车来了一个样：**预计几分钟 + 还有几站 + 几个同名站台**。
 *
 * 掌上公交的 CMD=105 只给「2站」这种文字，分钟数在上游的 CMD=104
 * （`routeOnStationRTimeInfoList` 同时给 `busToStationCount` 和 `busToStationTime`）。
 * 这里守住「补上来了」「补不到不炸」「站台数从站表坐标算」三件事。
 */
class MygolbsNearbyEtaTest {

    private val platformA = 24.48951052 to 118.10024144
    private val platformB = 24.48942019 to 118.09872908

    private fun cmd106(vararg names: String): String {
        val items = names.withIndex().joinToString(",") { (i, name) ->
            """{"name":"$name","lat":${platformA.first},"lon":${platformA.second},"dis":${80 + i * 50}}"""
        }
        return """{"status":"1","data":[$items]}"""
    }

    /** CMD=105：一条线，`neartext` 给「2站」，stationID 推出来的站序是 5 */
    private fun cmd105(lineName: String = "1路"): String =
        """{"status":"1","data":[{"lineName":"$lineName","upperOrDown":"1","from":"起点站","to":"终点站","neartext":"2站 [开往 终点站]","stationID":"4"}]}"""

    /** 站表：本站排在**第 5 站**，和 CMD=105 的 `stationID=4` 对得上（核对站序不会把站序改掉） */
    private fun cmd103(station: String, coord: Pair<Double, Double>, bothDirectionsSame: Boolean): String {
        val names = listOf("起点站", "第2站", "第3站", "第4站", station, "终点站")
        val items = names.withIndex().joinToString(",") { (i, name) ->
            val (lat, lng) = if (name == station) coord else 24.48000000 to 118.09000000
            """{"stationName":"$name","stationOrder":${i + 1},"station_lat":$lat,"station_lon":$lng}"""
        }
        return """{"status":"1","data":[$items]}"""
    }

    private fun cmd104(
        count: Int = 2,
        minutes: Double = 7.0,
        hasReal: Int = 1
    ): String =
        """{"status":"1","hasReal":$hasReal,"routeOnStationRTimeInfoList":[
            {"busNumber":"闽D09608D","busToStationCount":$count,"busToStationTime":$minutes}
        ]}"""

    private fun client(
        lineName: String = "1路",
        cmd104Reply: () -> MockReply = { MockReply(cmd104()) },
        twoPlatforms: Boolean = false,
        clock: MonotonicClock = ProcessMonotonicClock
    ) = MygolbsApiClient(
        mockHttpClient { request ->
            val form = request.body.split("&").mapNotNull { part ->
                val at = part.indexOf('=')
                if (at < 0) null else part.take(at) to part.substring(at + 1).decodeURLPart()
            }.toMap()
            when (val cmd = form["CMD"]) {
                "106" -> MockReply(cmd106(STATION))
                "105" -> MockReply(cmd105(lineName))
                "103" -> {
                    val direction = form["DIRECTION"].orEmpty()
                    val coord = if (twoPlatforms && direction == "2") platformB else platformA
                    MockReply(cmd103(STATION, coord, bothDirectionsSame = !twoPlatforms))
                }
                "104" -> cmd104Reply()
                else -> error("unexpected CMD=$cmd")
            }
        },
        clock = clock
    )

    @Test
    fun nearby_linesGetStopsAndMinutesFromCmd104() = runBlocking {
        val stops = client().getNearbyStops("厦门市", platformA.first, platformA.second, limit = 1)

        val status = stops.single().lines.single()
        val bus = status.approachingBuses.single()
        // 站序 5、还有 2 站 → 车现在在第 3 站；7 分钟 → 420 秒
        assertEquals(3, bus.order, "车辆位置要按「站序 - 还有几站」还原")
        assertEquals(420, bus.etaSeconds, "分钟数要换成秒，和车来了同一口径")
        assertEquals("2站", status.statusText, "原来的状态文字要留着，补不到时间时还能显示")
    }

    @Test
    fun nearby_platformCountComesFromStationTable() = runBlocking {
        val one = client(twoPlatforms = false).getNearbyStops("厦门市", platformA.first, platformA.second, limit = 1)
        assertEquals(1, one.single().platformCount, "两个方向坐标一样就是单站台")

        val two = client(twoPlatforms = true).getNearbyStops("厦门市", platformA.first, platformA.second, limit = 1)
        assertEquals(2, two.single().platformCount, "上下行落在两个坐标点就是两个同名站台")
    }

    @Test
    fun nearby_cmd104Unavailable_keepsStatusTextOnly() = runBlocking {
        val stops = client(cmd104Reply = { MockReply("""{"status":"0","msg":"error"}""") })
            .getNearbyStops("厦门市", platformA.first, platformA.second, limit = 1)

        val status = stops.single().lines.single()
        assertTrue(status.approachingBuses.isEmpty(), "补不到预测时不能编数据")
        assertEquals("2站", status.statusText, "退回只显示「2站」")
    }

    @Test
    fun nearby_noRealTimeLine_isNotQueried() = runBlocking {
        // hasReal=0（未开通实时）：不查 CMD=104，也不该出现车辆
        val stops = client(cmd104Reply = { MockReply(cmd104(hasReal = 0)) })
            .getNearbyStops("厦门市", platformA.first, platformA.second, limit = 1)

        assertTrue(stops.single().lines.single().approachingBuses.isEmpty())
    }

    @Test
    fun nearby_lessThanOneMinute_isImminent_notArrived() = runBlocking {
        // 上游 busToStationTime = 0 表示「小于1分钟」（busToStationTimeTips = "小于1分钟"），
        // 车已经在最后一站区间里。以前当成「无预测」，页面退成「1站 · 暂无到站时间」；
        // 后来又错写成「到站了」——车还没停靠，正确说法是「即将进站」。
        val stops = client(cmd104Reply = { MockReply(cmd104(count = 1, minutes = 0.0)) })
            .getNearbyStops("厦门市", platformA.first, platformA.second, limit = 1)

        val status = stops.single().lines.single()
        val bus = status.approachingBuses.single()
        assertEquals(status.targetOrder, bus.order, "车就在本站区间里，位置按本站算")
        assertTrue(ArrivalRules.isEtaImminent(bus.etaSeconds), "0 分钟要落进「即将进站」区间")

        val display = ArrivalText.format(ArrivalText.stateForBus(status.targetOrder, bus))
        assertEquals("即将进站", display.value, "车还没停靠，是即将进站，不是到站了")
        assertEquals(ArrivalTone.Go, display.tone, "即将进站要用绿色")
        assertEquals("", display.detail, "分钟数和站数都并进「即将进站」，不再单独写")
    }

    @Test
    fun stopDetail_alsoGetsEta_soBothPagesLookTheSame() = runBlocking {
        // 站点详情页走 getStopPlatforms，和首页同一套补时间逻辑
        val platforms = client().getStopPlatforms("厦门市", STATION)

        val bus = platforms.single().lines.single().approachingBuses.single()
        assertEquals(420, bus.etaSeconds, "站点页也要有预计到达时间")
    }

    /**
     * 缓存过期那一轮如果 CMD=104 请求失败，不能把分钟数抹掉退回「6站」——
     * 首页每 5 秒刷一次，抹掉再补回来就是肉眼可见的跳动。
     */
    @Test
    fun nearby_transientFailure_keepsLastKnownEta() = runBlocking {
        val clock = TestClock()
        var failing = false
        val api = client(
            cmd104Reply = {
                if (failing) MockReply("", code = 500) else MockReply(cmd104())
            },
            clock = clock
        )

        val first = api.getNearbyStops("厦门市", platformA.first, platformA.second, limit = 1)
        assertEquals(420, first.single().lines.single().approachingBuses.single().etaSeconds)

        failing = true
        clock.now += 60_000L // 45 秒短缓存过期，这一轮会真的去请求
        val second = api.getNearbyStops("厦门市", platformA.first, platformA.second, limit = 1)

        assertEquals(
            420,
            second.single().lines.single().approachingBuses.singleOrNull()?.etaSeconds,
            "请求失败要沿用上一次的分钟数，不能退回只显示站数"
        )
    }

    /**
     * 从首页点进详情页时，直接用首页刚算好的那一份（含分钟数），不再等一轮请求。
     * 页面第一帧就有内容，不会先转圈几秒再把列表「啪」地弹出来。
     */
    @Test
    fun stopDetail_firstOpen_reusesHomeSnapshot() = runBlocking {
        var cmd105Calls = 0
        val api = MygolbsApiClient(
            mockHttpClient { request ->
                val form = request.body.split("&").mapNotNull { part ->
                    val at = part.indexOf('=')
                    if (at < 0) null else part.take(at) to part.substring(at + 1).decodeURLPart()
                }.toMap()
                when (val cmd = form["CMD"]) {
                    "106" -> MockReply(cmd106(STATION))
                    "105" -> {
                        cmd105Calls++
                        MockReply(cmd105())
                    }
                    "103" -> MockReply(cmd103(STATION, platformA, bothDirectionsSame = true))
                    "104" -> MockReply(cmd104())
                    else -> error("unexpected CMD=$cmd")
                }
            }
        )

        api.getNearbyStops("厦门市", platformA.first, platformA.second, limit = 1)
        val callsAfterHome = cmd105Calls

        val platforms = api.getStopPlatforms("厦门市", STATION)
        assertEquals(callsAfterHome, cmd105Calls, "详情页先用首页那份，不该再打一次 CMD=105")
        assertEquals(420, platforms.single().lines.single().approachingBuses.single().etaSeconds, "分钟数也一起带过来")

        // 只用一次：下一次（站点页 3 秒轮询）走真正的请求
        api.getStopPlatforms("厦门市", STATION)
        assertTrue(cmd105Calls > callsAfterHome, "第二次要真的去查，核对站序不能省")
    }

    private class TestClock(var now: Long = 0L) : MonotonicClock {
        override fun elapsedMillis(): Long = now
    }

    private companion object {
        const val STATION = "测试站"
    }
}
