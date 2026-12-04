package com.trackr.core.network.remote.mygolbs

import com.trackr.core.network.testing.MockReply
import com.trackr.core.network.testing.mockHttpClient
import io.ktor.http.decodeURLPart
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 「几个同名站台」和「换向」的两条回归线：
 *
 * 1. 对向站台只隔 50 米时不能被并成一个站台。厦门「石亭路口站」实测两个站台相距 **50.9 米**
 *    （15 条线的坐标聚在 A 点、11 条聚在 B 点），以前聚类半径取 60 米，直接并成一个：
 *    首页不写「2 个同名站台」，站点页也没有「换向」。
 * 2. 首页只采 2 条线，这 2 条恰好都只走一个方向时（厦门「市政府站」抽到的 955 路快线、842 路
 *    都只有下行），不能就此认定是单站台 —— 站点页要能看到第二个站台。
 */
class MygolbsPlatformClusterTest {

    /** 厦门「石亭路口站」实测坐标，两点相距 50.9 米 */
    private val platformA = 24.4799299 to 118.09305271
    private val platformB = 24.48023199 to 118.0934348

    /**
     * @param plans 线路名 -> (A 侧方向, B 侧方向)。两侧相同表示这条线只在这个站台停
     * @param lineNames CMD=105 返回的线路顺序，决定首页先采到哪几条
     * @param probedLines 探过站表的线路名，用来确认「采样不够时会继续加」（测试用）
     */
    private fun client(
        plans: Map<String, Pair<String, String>>,
        lineNames: List<String> = plans.keys.toList(),
        probedLines: MutableSet<String> = mutableSetOf()
    ) = MygolbsApiClient(
        mockHttpClient { request ->
            val form = request.body.split("&").mapNotNull { part ->
                val at = part.indexOf('=')
                if (at < 0) null else part.take(at) to part.substring(at + 1).decodeURLPart()
            }.toMap()
            when (val cmd = form["CMD"]) {
                "106" -> MockReply(
                    """{"status":"1","data":[{"name":"$STATION","lat":${platformA.first},""" +
                        """"lon":${platformA.second},"dis":80}]}"""
                )

                "105" -> {
                    // 和真实接口一样：整站并集，只按传入坐标决定每侧的方向
                    val lat = form["MYLAT"].orEmpty().toDoubleOrNull()
                    val lng = form["MYLNG"].orEmpty().toDoubleOrNull()
                    val onA = if (lat == null || lng == null) {
                        true
                    } else {
                        sq(lat - platformA.first) + sq(lng - platformA.second) <=
                            sq(lat - platformB.first) + sq(lng - platformB.second)
                    }
                    val items = lineNames.joinToString(",") { line ->
                        val plan = plans.getValue(line)
                        val dir = if (onA) plan.first else plan.second
                        """{"lineName":"$line","upperOrDown":"$dir","stationID":"2","neartext":"3站"}"""
                    }
                    MockReply("""{"status":"1","data":[$items]}""")
                }

                "103" -> {
                    val line = form["LINENAME"].orEmpty()
                    val direction = form["DIRECTION"].orEmpty()
                    probedLines += line
                    val plan = plans.getValue(line)
                    // 这条线这个方向不经过本站：站表里没有这一站，真实接口就是这样
                    val served = direction == plan.first || direction == plan.second
                    val names = if (served) listOf("起点站", STATION, "终点站") else listOf("起点站", "终点站")
                    val coord = if (direction == plan.first) platformA else platformB
                    val items = names.withIndex().joinToString(",") { (i, name) ->
                        val (lat, lng) = if (name == STATION) coord else 24.48000000 to 118.09000000
                        """{"stationName":"$name","stationOrder":${i + 1},"station_lat":$lat,"station_lon":$lng}"""
                    }
                    MockReply("""{"status":"1","data":[$items]}""")
                }

                "104" -> MockReply("""{"status":"1","hasReal":1,"routeOnStationRTimeInfoList":[]}""")

                else -> error("unexpected CMD=$cmd")
            }
        }
    )

    @Test
    fun platformsFiftyMetersApart_areStillTwoPlatforms() = runBlocking {
        // 一条线两侧各停一次（A 侧上行、B 侧下行），一条线只在 A 侧停
        val plans = mapOf(
            "1路" to ("1" to "2"),
            "3路" to ("1" to "1")
        )

        val platforms = client(plans).getStopPlatforms("厦门市", STATION)

        assertEquals(2, platforms.size, "隔 50.9 米的两个对向站台不能并成一个")
        assertEquals(2, platforms[0].platformCount)
        assertEquals(2, platforms[1].platformCount)
    }

    @Test
    fun linesAreAssignedToTheNearestPlatform_notToEverythingWithin120Meters() = runBlocking {
        // 3 路两个方向都落在 A 侧：只能出现在 A 站台，不能因为「在 120 米内」也贴到 B 站台
        val plans = mapOf(
            "1路" to ("1" to "2"),
            "3路" to ("1" to "1")
        )

        val platforms = client(plans).getStopPlatforms("厦门市", STATION)
        // 站台按坐标排序：纬度小的（A 侧）在前
        val (sideA, sideB) = platforms

        assertTrue(sideA.lines.any { it.line.name == "3路" }, "3 路停在 A 侧，A 站台要有它")
        assertTrue(sideB.lines.none { it.line.name == "3路" }, "3 路不停 B 侧，B 站台不能带上它")
    }

    @Test
    fun homeProbeWithSingleDirectionLines_doesNotHideTheSecondPlatform() = runBlocking {
        // 前两条线都只有下行（市政府站的真实情况），第三条才跨两侧
        val plans = linkedMapOf(
            "955路快线" to ("2" to "2"),
            "842路" to ("2" to "2"),
            "1路" to ("1" to "2")
        )
        val probed = mutableSetOf<String>()
        val api = client(plans, probedLines = probed)

        val nearby = api.getNearbyStops("厦门市", platformA.first, platformA.second, limit = 1)
        assertEquals(2, nearby.single().platformCount, "首页不能因为先采到两条单方向的线就说只有一个站台")
        assertTrue("1路" in probed, "前两条线都只有下行时要继续加采样，不能停在 2 条")

        // 点进详情页：首页那份探测结果不能把「只有一个站台」固定住
        val platforms = api.getStopPlatforms("厦门市", STATION)
        assertEquals(2, platforms.size, "详情页要能看到第二个站台，否则没有「换向」")
    }

    private fun sq(v: Double): Double = v * v

    private companion object {
        const val STATION = "测试站"
    }
}
