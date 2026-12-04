package com.trackr.core.network.remote.chelaile

import com.trackr.core.domain.arrival.ArrivalState
import com.trackr.core.domain.arrival.ArrivalText
import com.trackr.core.network.testing.MockReply
import com.trackr.core.network.testing.mockHttpClient
import kotlinx.coroutines.runBlocking
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 「到站了」不能取决于「当前选中哪一站」，站点接口和线路接口也不能各说一套。
 *
 * 两个线上问题：
 * 1. 线路页选中 A 站、车实际停在 B 站时，走向条的箭头和车牌还挂在 B 站之前——
 *    因为线路接口只在 `order == targetOrder` 时才算到站，要切到 B 站才「到站」。
 * 2. 线路页写「到站了」，首页 / 站点页写「下一站 · 暂无到站时间」——
 *    上游对停在站上的车只回一条占位记录（value / travelTime 全 -1、distanceToDest 给 0），
 *    站点接口把它当成「停在站上但没有到站时间」的车，线路接口对同一辆车给的是「已到站」。
 *
 * 这里用合成响应把两边的口径钉住（录好的真实响应里没有在途车辆，覆盖不到这些情况）。
 */
class ChelaileArrivalConsistencyTest {

    // ---------------------------------------------------------------- 夹具

    /** 站 1..6 沿经度排开，每站相距约 290 米（比「停靠」阈值 60 米宽得多，半路和停靠才分得开） */
    private val stopLat = 31.2300
    private fun stopLng(order: Int): Double = 121.4700 + (order - 1) * 0.003

    private fun stationsJson(): String = (1..6).joinToString(",", "[", "]") { o ->
        """{"order":$o,"sId":"s$o","sn":"测试站$o","wgsLat":$stopLat,"wgsLng":${stopLng(o)}}"""
    }

    private fun lineDetailJson(
        targetOrder: Int,
        busesJson: String
    ): String = """
        {
          "line":{"lineId":"L1","lineNo":"71","name":"71","direction":0,
                  "startSn":"起点","endSn":"终点","firstTime":"05:00","lastTime":"23:00","price":"2"},
          "targetOrder":$targetOrder,
          "depDesc":"",
          "stations":${stationsJson()},
          "buses":$busesJson
        }
    """.trimIndent()

    private fun busJson(
        busId: String,
        order: Int,
        lat: Double,
        lng: Double,
        licence: String
    ): String = """{"busId":"$busId","order":$order,"lat":$lat,"lng":$lng,"speed":0.0,"licence":"$licence"}"""

    /** 车来了的信封：`**YGKJ{"jsonr":{"data":{"encryptResult":"..."}}}` */
    private fun envelope(plain: String): String {
        val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(ChelaileCrypto.AES_KEY_WX.toByteArray(), "AES"))
        val b64 = Base64.getEncoder().encodeToString(cipher.doFinal(plain.toByteArray(Charsets.UTF_8)))
        return """**YGKJ{"jsonr":{"status":"0","data":{"encryptResult":"$b64"}}}"""
    }

    private fun client(lineDetail: String, busDetail: String = """{"buses":[]}""") = ChelaileApiClient(
        mockHttpClient { request ->
            val body = when {
                request.encodedPath.endsWith("line!encryptedLineDetail.action") -> envelope(lineDetail)
                request.encodedPath.endsWith("line!encryptedBusDetail.action") -> envelope(busDetail)
                request.encodedPath.endsWith("stop!encryptedPhyStnDetail.action") -> envelope(stopDetailJson)
                else -> error("unexpected ${request.url}")
            }
            MockReply(body)
        }
    )

    // ---------------------------------------------------------------- 1. 车停在自己那一站

    @Test
    fun busStoppedAtItsOwnStop_isArrived_evenWhenAnotherStopIsSelected() = runBlocking {
        // 选中第 5 站，车实际停在第 2 站
        val detail = client(
            lineDetailJson(targetOrder = 5, busesJson = "[${busJson("bus-at-2", 2, stopLat, stopLng(2), "沪A00001")}]")
        ).getLineDetail("034", "L1", targetOrder = 5)

        val bus = detail.buses.single()
        assertEquals(2, bus.order)
        assertTrue(bus.isArrived, "车就停在 2 号站，到站不该取决于当前选中的是 5 号站")
        assertEquals(1.0f, bus.segmentProgress)

        // 但对「选中的 5 号站」来说，这辆车还有 3 站——主卡不能写成「到站了」
        val selectedState = ArrivalText.stateFor(5, detail.buses)
        assertTrue(selectedState is ArrivalState.OnTheWay, "实际是 $selectedState")
        assertEquals(3, (selectedState as ArrivalState.OnTheWay).stopsAway)
    }

    @Test
    fun busBetweenStops_isNotArrived() = runBlocking {
        // 车在 4 号站和 5 号站中间，选中 5 号站
        val midLng = (stopLng(4) + stopLng(5)) / 2
        val detail = client(
            lineDetailJson(targetOrder = 5, busesJson = "[${busJson("bus-mid", 5, stopLat, midLng, "沪A00002")}]")
        ).getLineDetail("034", "L1", targetOrder = 5)

        val bus = detail.buses.single()
        assertFalse(bus.isArrived, "半路上的车不能算到站")
        assertTrue(abs(bus.segmentProgress - 0.5f) < 0.05f, "站间进度应约 0.5，实际 ${bus.segmentProgress}")
        val state = ArrivalText.stateFor(5, detail.buses)
        assertTrue(state is ArrivalState.OnTheWay, "实际是 $state")
    }

    @Test
    fun busSeventyMetersBeforeItsOwnStop_isNotArrived() = runBlocking {
        // 0.0007 度经度在这个纬度约 67 米，已经越过 60 米的停靠阈值
        val farLng = stopLng(5) - 0.0007
        val detail = client(
            lineDetailJson(targetOrder = 2, busesJson = "[${busJson("bus-far", 5, stopLat, farLng, "沪A00003")}]")
        ).getLineDetail("034", "L1", targetOrder = 2)

        assertFalse(detail.buses.single().isArrived, "离站约 67 米，还没进站")
    }

    @Test
    fun busJustBeforeItsOwnStop_isNotArrived() = runBlocking {
        // 车在 5 号站**前面** 40 米，还没进站台。
        // 到站台的直线距离 40 米——以前按「≤ 60 米」的半径判，这里会误报「到站了」，
        // 用户实测到的就是这个：车还没到 B 站，线路图已经显示到站，切到 B 站才变回没到。
        // 到站是「越过站台」，不是「靠近站台」，所以必须看方向。
        val beforeLng = stopLng(5) - 0.00042  // 约 40 米
        val detail = client(
            lineDetailJson(targetOrder = 2, busesJson = "[${busJson("bus-before", 5, stopLat, beforeLng, "沪A00004")}]")
        ).getLineDetail("034", "L1", targetOrder = 2)

        val bus = detail.buses.single()
        assertFalse(bus.isArrived, "车还在 5 号站站前 40 米，没有越过站台，不能算到站")
        // 把 5 号站选作候车站时，说的是「在途」而不是「到站了」
        val state = ArrivalText.stateForBus(5, bus)
        assertTrue(state is ArrivalState.OnTheWay, "实际是 $state")
    }

    @Test
    fun busJustAfterItsOwnStop_isArrived() = runBlocking {
        // 车刚开过 5 号站站台 10 米：这才是「到过站」
        val afterLng = stopLng(5) + 0.00011  // 约 10 米
        val detail = client(
            lineDetailJson(targetOrder = 2, busesJson = "[${busJson("bus-after", 5, stopLat, afterLng, "沪A00005")}]")
        ).getLineDetail("034", "L1", targetOrder = 2)

        assertTrue(detail.buses.single().isArrived, "车已经越过 5 号站站台")
    }

    // ---------------------------------------------------------------- 2. 站点接口的占位车

    /** 站点接口：一条线，stnStates 是上游对「已停在站上」的车回的占位记录 */
    private val stopDetailJson = """
        {
          "stationList":[
            {
              "sId":"st1","sn":"测试站2","lat":$stopLat,"lng":${stopLng(2)},"distance":80,
              "lines":[
                {
                  "line":{"lineId":"L1","lineNo":"71","name":"71","direction":0,
                          "startSn":"起点","endSn":"终点","firstTime":"05:00","lastTime":"23:00"},
                  "targetStation":{"order":2,"sId":"s2","sn":"测试站2"},
                  "stnStates":[
                    {"busId":"bus-at-2","value":-1,"travelTime":-1,"state":0,"distanceToDest":0}
                  ],
                  "shortDesc":""
                }
              ]
            }
          ]
        }
    """.trimIndent()

    @Test
    fun placeholderStnState_meansTheBusIsAtTheStop() = runBlocking {
        val stations = client(lineDetailJson(2, "[]")).getStopDetail("034", physicalStId = "p1")

        val status = stations.single().lines.single()
        val bus = status.approachingBuses.single()
        assertTrue(
            bus.isArrived,
            "上游对停在站上的车只回 value/travelTime=-1、distanceToDest=0 的占位记录，" +
                "以前把它当成「停在站上但没有到站时间」，首页就写「下一站 · 暂无到站时间」"
        )
        // 和线路页同一个说法
        val state = ArrivalText.stateForBus(status.targetOrder, bus)
        assertTrue(state is ArrivalState.Arriving, "实际是 $state")
        assertEquals("到站了", ArrivalText.format(state).value)
    }

    @Test
    fun busWithPredictionAndZeroStopsLeft_isNotArrived() = runBlocking {
        // 实测样本：还剩 0 站、但离站 302 米 / 58 秒——这是「进了最后一站区间」，不是到站
        val detailJson = stopDetailJson.replace(
            """{"busId":"bus-at-2","value":-1,"travelTime":-1,"state":0,"distanceToDest":0}""",
            """{"busId":"bus-far","value":0,"travelTime":58,"state":0,"distanceToDest":302}"""
        )
        val stations = ChelaileApiClient(
            mockHttpClient { MockReply(envelope(detailJson)) }
        ).getStopDetail("034", physicalStId = "p1")

        val bus = stations.single().lines.single().approachingBuses.single()
        assertFalse(bus.isArrived, "有预测（58 秒）的「还剩 0 站」只是进了最后一站区间")
        assertEquals(58, bus.etaSeconds)
        // 还剩 0 站、但还有 1 分钟：照实写「1 分钟 · 下一站就到」，不能写成「到站了」
        val state = ArrivalText.stateForBus(2, bus)
        assertTrue(state is ArrivalState.OnTheWay, "实际是 $state")
        assertEquals(0, (state as ArrivalState.OnTheWay).stopsAway)
    }
}
