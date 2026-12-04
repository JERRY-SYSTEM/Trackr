package com.trackr.core.network.remote.mygolbs

import com.trackr.core.network.testing.MockReply
import com.trackr.core.network.testing.mockHttpClient
import io.ktor.http.decodeURLPart
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 「几个同名站台」和「换向」的回归线。坐标全部取自厦门真实站表。
 *
 * 1. 对向站台可以贴得很近：「火车站（BRT）」11.5 米、「鸿山公园·元翔站点」15.6 米、
 *    「曾山站」17.3 米、「石亭路口站」50.9 米。聚类半径取 60 / 25 米都会把它们并成一个站台，
 *    首页不写「N 个同名站台」、站点页也没有「换向」。同一站台各线给的坐标完全一致，半径只该容忍几米。
 * 2. 一个站名可能有 3 个站台：「火车站南广场站」下行 1 个 + 上行 2 个（上行那两个相距 34.7 米），
 *    只采 4 条线会漏掉第三个。
 * 3. 首页只采 2 条线，这 2 条恰好都只走一个方向时（「市政府站」抽到的 955 路快线、842 路都只有下行），
 *    不能就此认定是单站台。
 */
class MygolbsPlatformClusterTest {

    /** 厦门「石亭路口站」：两个对向站台相距 50.9 米 */
    private val shitingA = 24.4799299 to 118.09305271
    private val shitingB = 24.48023199 to 118.0934348

    /** 厦门「火车站（BRT）」：两个对向站台只隔 11.5 米 */
    private val brtA = 24.46948663 to 118.11546388
    private val brtB = 24.46956961 to 118.11539686

    /** 厦门「火车站南广场站」：3 个站台，上行两个相距 34.7 米 */
    private val southA1 = 24.46745302 to 118.11752531
    private val southA2 = 24.46777702 to 118.11748930
    private val southB = 24.46800706 to 118.11772035

    /**
     * @param plans 线路名 -> (站台序号 -> 这条线在这个站台走哪个方向)。没列到的站台表示不停
     * @param platforms 站台坐标，顺序即站台序号
     * @param lineNames CMD=105 返回的线路顺序，决定首页先采到哪几条
     * @param probedLines 探过站表的线路名，用来确认「采样不够时会继续加」（测试用）
     */
    private fun client(
        plans: Map<String, Map<Int, String>>,
        platforms: List<Pair<Double, Double>>,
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
                    """{"status":"1","data":[{"name":"$STATION","lat":${platforms[0].first},""" +
                        """"lon":${platforms[0].second},"dis":80}]}"""
                )

                "105" -> {
                    // 和真实接口一样：整站并集，只按传入坐标决定「最近的那个站台」的方向
                    val lat = form["MYLAT"].orEmpty().toDoubleOrNull()
                    val lng = form["MYLNG"].orEmpty().toDoubleOrNull()
                    val near = if (lat == null || lng == null) 0 else nearestPlatform(platforms, lat to lng)
                    val items = lineNames.joinToString(",") { line ->
                        val dirs = plans.getValue(line)
                        val serving = dirs.keys.minByOrNull { kotlin.math.abs(it - near) } ?: 0
                        val dir = dirs.getValue(serving)
                        """{"lineName":"$line","upperOrDown":"$dir","stationID":"2","neartext":"3站"}"""
                    }
                    MockReply("""{"status":"1","data":[$items]}""")
                }

                "103" -> {
                    val line = form["LINENAME"].orEmpty()
                    val direction = form["DIRECTION"].orEmpty()
                    probedLines += line
                    val dirs = plans.getValue(line)
                    // 这条线这个方向不经过本站：站表里没有这一站，真实接口就是这样
                    val idx = dirs.entries.firstOrNull { it.value == direction }?.key
                    val names = if (idx != null) listOf("起点站", STATION, "终点站") else listOf("起点站", "终点站")
                    val coord = if (idx != null) platforms[idx] else platforms[0]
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

    private fun nearestPlatform(platforms: List<Pair<Double, Double>>, p: Pair<Double, Double>): Int =
        platforms.indices.minByOrNull { i ->
            val dLat = platforms[i].first - p.first
            val dLng = platforms[i].second - p.second
            dLat * dLat + dLng * dLng
        } ?: 0

    @Test
    fun platformsElevenMetersApart_areStillTwoPlatforms() = runBlocking {
        // 火车站（BRT）：4 条快线都是上行落 A 点、下行落 B 点，两点只隔 11.5 米
        val plans = mapOf(
            "快1路" to mapOf(0 to "1", 1 to "2"),
            "快2路" to mapOf(0 to "1", 1 to "2")
        )

        val platforms = client(plans, listOf(brtA, brtB)).getStopPlatforms("厦门市", STATION)

        assertEquals(2, platforms.size, "隔 11.5 米的两个对向站台不能并成一个")
        assertEquals(2, platforms[0].platformCount)
        assertEquals(2, platforms[1].platformCount)
    }

    @Test
    fun threePlatforms_allShowUp() = runBlocking {
        // 火车站南广场站：130 路下行在 A1，1 路上行在 A2，两条线下行都在 B
        val plans = mapOf(
            "130路" to mapOf(0 to "1", 2 to "2"),
            "1路" to mapOf(1 to "1", 2 to "2"),
            "52路" to mapOf(0 to "1", 2 to "2")
        )
        val platforms = listOf(southA1, southA2, southB)

        val nearby = client(plans, platforms)
            .getNearbyStops("厦门市", southA1.first, southA1.second, limit = 1)
        assertEquals(3, nearby.single().platformCount, "3 个站台要数成 3，不能停在 2")

        val detail = client(plans, platforms).getStopPlatforms("厦门市", STATION)
        assertEquals(3, detail.size, "站点页要能换到第 3 个站台")
        assertEquals(3, detail.mapNotNull { it.physicalStId }.toSet().size, "每个站台的 id 必须不同")
    }

    @Test
    fun platformsFiftyMetersApart_areStillTwoPlatforms() = runBlocking {
        val plans = mapOf(
            "1路" to mapOf(0 to "1", 1 to "2"),
            "3路" to mapOf(0 to "1")
        )

        val platforms = client(plans, listOf(shitingA, shitingB)).getStopPlatforms("厦门市", STATION)

        assertEquals(2, platforms.size, "隔 50.9 米的两个对向站台不能并成一个")
        assertEquals(2, platforms[0].platformCount)
        assertEquals(2, platforms[1].platformCount)
    }

    @Test
    fun linesAreAssignedToTheNearestPlatform_notToEverythingWithin120Meters() = runBlocking {
        // 3 路两个方向都落在 A 侧：只能出现在 A 站台，不能因为「在 120 米内」也贴到 B 站台
        val plans = mapOf(
            "1路" to mapOf(0 to "1", 1 to "2"),
            "3路" to mapOf(0 to "1")
        )

        val platforms = client(plans, listOf(shitingA, shitingB)).getStopPlatforms("厦门市", STATION)
        // 站台按坐标排序：纬度小的（A 侧）在前
        val (sideA, sideB) = platforms

        assertTrue(sideA.lines.any { it.line.name == "3路" }, "3 路停在 A 侧，A 站台要有它")
        assertTrue(sideB.lines.none { it.line.name == "3路" }, "3 路不停 B 侧，B 站台不能带上它")
    }

    @Test
    fun homeProbeWithSingleDirectionLines_doesNotHideTheSecondPlatform() = runBlocking {
        // 前两条线都只有下行（市政府站的真实情况），第三条才跨两侧
        val plans = linkedMapOf(
            "955路快线" to mapOf(0 to "2"),
            "842路" to mapOf(0 to "2"),
            "1路" to mapOf(0 to "1", 1 to "2")
        )
        val probed = mutableSetOf<String>()
        val api = client(plans, listOf(shitingA, shitingB), probedLines = probed)

        val nearby = api.getNearbyStops("厦门市", shitingA.first, shitingA.second, limit = 1)
        assertEquals(2, nearby.single().platformCount, "首页不能因为先采到两条单方向的线就说只有一个站台")
        assertTrue("1路" in probed, "前两条线都只有下行时要继续加采样，不能停在 2 条")

        val platforms = api.getStopPlatforms("厦门市", STATION)
        assertEquals(2, platforms.size, "详情页要能看到第二个站台，否则没有「换向」")
    }

    private companion object {
        const val STATION = "测试站"
    }
}
