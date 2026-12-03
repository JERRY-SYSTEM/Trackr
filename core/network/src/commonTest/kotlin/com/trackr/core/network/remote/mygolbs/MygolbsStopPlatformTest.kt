package com.trackr.core.network.remote.mygolbs

import com.trackr.core.network.testing.MockReply
import com.trackr.core.network.testing.mockHttpClient
import io.ktor.http.decodeURLPart
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * 掌上公交的「同名站台」：一个站名可能对应马路两侧两个物理站台。
 *
 * 上游没有站台 id，但 CMD=103 站表里每个站都带坐标，同一条线上下行在对向站台给的是
 * 两个不同的点；CMD=105 的 `upperOrDown` 又会跟着传入坐标（MYLAT/MYLNG）走。
 * 这两条合起来就能把站台拆出来，站点页的「换向」靠它。
 *
 * 反过来，**拆不出来的时候绝不能硬拆**——厦门「新店山前站」4 条线（790/751/722 上行 +
 * 738 下行）本来就只有一个站台，曾经按 `upperOrDown` 分组拆成 3+1 是 bug。
 */
class MygolbsStopPlatformTest {

    /** 马路两侧的两个站台坐标（取自厦门「岳阳小区站」实测值） */
    private val platformA = 24.48951052 to 118.10024144
    private val platformB = 24.48942019 to 118.09872908

    /** 每条线在两个站台上分别是哪个方向：站台 A 给 dirA，站台 B 给 dirB */
    private data class LinePlan(val dirA: String, val dirB: String)

    private fun cmd105(plans: Map<String, LinePlan>, side: String): String {
        val items = plans.entries.joinToString(",") { (line, plan) ->
            val dir = if (side == "A") plan.dirA else plan.dirB
            """{"lineName":"$line","upperOrDown":"$dir","stationID":"2","neartext":"3站"}"""
        }
        return """{"status":"1","data":[$items]}"""
    }

    /** CMD=103：站表里这个站名落在哪个坐标 */
    private fun cmd103(station: String, coord: Pair<Double, Double>): String {
        val items = listOf("起点站", station, "终点站").withIndex().joinToString(",") { (i, name) ->
            val (lat, lng) = if (name == station) coord else 24.48000000 to 118.09000000
            """{"stationName":"$name","stationOrder":${i + 1},"station_lat":$lat,"station_lon":$lng}"""
        }
        return """{"status":"1","data":[$items]}"""
    }

    private fun coordOf(plans: Map<String, LinePlan>, line: String, direction: String): Pair<Double, Double> {
        val plan = plans.getValue(line)
        return if (direction == plan.dirA) platformA else platformB
    }

    /**
     * @param plans 每条线的方向安排
     * @param samePlatform 所有方向都落在同一个坐标（单站台场景）
     */
    private fun client(plans: Map<String, LinePlan>, samePlatform: Boolean = false) = MygolbsApiClient(
        mockHttpClient { request ->
            // 请求体是表单编码，站名/线路名里的中文要先解码
            val form = request.body.split("&").mapNotNull { part ->
                val at = part.indexOf('=')
                if (at < 0) null else part.take(at) to part.substring(at + 1).decodeURLPart()
            }.toMap()
            when (val cmd = form["CMD"]) {
                "105" -> {
                    // 不带坐标时上游随便挑一侧；这里按「A」给，和真实接口一样不会因为没坐标就报错
                    val lat = form["MYLAT"].orEmpty().toDoubleOrNull()
                    val lng = form["MYLNG"].orEmpty().toDoubleOrNull()
                    val side = if (lat == null || lng == null) {
                        "A"
                    } else {
                        val da = sq(lat - platformA.first) + sq(lng - platformA.second)
                        val db = sq(lat - platformB.first) + sq(lng - platformB.second)
                        if (da <= db) "A" else "B"
                    }
                    MockReply(cmd105(plans, side))
                }

                "103" -> {
                    val lineName = form["LINENAME"].orEmpty()
                    val direction = form["DIRECTION"].orEmpty()
                    val coord = if (samePlatform) platformA else coordOf(plans, lineName, direction)
                    MockReply(cmd103(STATION, coord))
                }

                else -> error("unexpected CMD=$cmd")
            }
        }
    )

    @Test
    fun stopPlatforms_twoSides_areSplitIntoTwoPlatforms() = runBlocking {
        val plans = mapOf(
            "1路" to LinePlan(dirA = "1", dirB = "2"),
            "2路" to LinePlan(dirA = "2", dirB = "1")
        )

        val platforms = client(plans).getStopPlatforms("厦门市", STATION)
        assertEquals(2, platforms.size, "马路两侧各一个站台")
        assertNotEquals(platforms[0].wgsLat, platforms[1].wgsLat, "两个站台坐标必须不同")
        assertEquals(2, platforms[0].platformCount)
        assertEquals(2, platforms[1].platformCount)
        // 每个站台都同时服务 1 路和 2 路，只是方向相反
        platforms.forEach { stop ->
            assertEquals(setOf("1路", "2路"), stop.lines.map { it.line.name }.toSet())
        }
        // 站台按坐标排序：纬度小的（B 侧）在前
        val (sideB, sideA) = platforms
        assertEquals(0, sideA.lines.first { it.line.name == "1路" }.line.direction, "A 侧 1 路走 1 方向")
        assertEquals(1, sideB.lines.first { it.line.name == "1路" }.line.direction, "B 侧 1 路走 2 方向")
        assertEquals(1, sideA.lines.first { it.line.name == "2路" }.line.direction, "A 侧 2 路走 2 方向")
        assertEquals(0, sideB.lines.first { it.line.name == "2路" }.line.direction, "B 侧 2 路走 1 方向")
    }

    @Test
    fun stopPlatforms_sameCoordinateForBothDirections_isNotSplit() = runBlocking {
        // 厦门「新店山前站」：4 条线里 3 条上行、1 条下行，但站表坐标只有一个点
        val plans = mapOf(
            "790路" to LinePlan(dirA = "1", dirB = "1"),
            "751路" to LinePlan(dirA = "1", dirB = "1"),
            "722路" to LinePlan(dirA = "1", dirB = "1"),
            "738路" to LinePlan(dirA = "2", dirB = "2")
        )

        val platforms = client(plans, samePlatform = true).getStopPlatforms("厦门市", STATION)

        assertEquals(1, platforms.size, "同一个站台不能按方向拆开")
        assertEquals(4, platforms.single().lines.size)
        assertEquals(1, platforms.single().platformCount)
    }

    @Test
    fun stopPlatforms_lineOnlyServingOppositeSide_isDroppedFromThisPlatform() = runBlocking {
        val plans = mapOf(
            "1路" to LinePlan(dirA = "1", dirB = "2"),
            "2路" to LinePlan(dirA = "2", dirB = "1"),
            // 3 路只在 A 侧停：两个方向都落在 A，B 侧请求时上游仍会把它列出来
            "3路" to LinePlan(dirA = "1", dirB = "1")
        )

        val platforms = client(plans).getStopPlatforms("厦门市", STATION)
        assertEquals(2, platforms.size)

        // 站台按坐标排序：纬度小的（B 侧）在前
        val (sideB, sideA) = platforms
        assertTrue(
            sideA.lines.any { it.line.name == "3路" },
            "3 路停 A 侧，A 站台要有它"
        )
        assertTrue(
            sideB.lines.none { it.line.name == "3路" },
            "3 路不停 B 侧，B 站台不能带上它"
        )
    }

    @Test
    fun stopPlatforms_platformIdsAreDistinctAndNameResolves() = runBlocking {
        val plans = mapOf(
            "1路" to LinePlan(dirA = "1", dirB = "2"),
            "2路" to LinePlan(dirA = "2", dirB = "1")
        )

        val platforms = client(plans).getStopPlatforms("厦门市", STATION)
        val ids = platforms.mapNotNull { it.physicalStId }

        assertEquals(2, ids.toSet().size, "两个站台的 physicalStId 必须不同")
        ids.forEach { id ->
            assertEquals(STATION, MygolbsIds.stopNameOf(id), "站台 id 要能取回站名")
        }
    }

    private fun sq(v: Double): Double = v * v

    private companion object {
        const val STATION = "测试站"
    }
}
