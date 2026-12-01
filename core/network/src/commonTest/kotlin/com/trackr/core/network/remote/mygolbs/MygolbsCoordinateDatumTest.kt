package com.trackr.core.network.remote.mygolbs

import com.trackr.core.domain.math.GeoDatum
import com.trackr.core.domain.math.NearbyLocationPolicy
import com.trackr.core.domain.math.RouteProjectionMath
import com.trackr.core.network.testing.mockHttpClient
import com.trackr.core.network.testing.mockResponse
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * 掌上公交坐标系回归：上游一律 GCJ-02，进领域模型前必须换成 WGS-84。
 *
 * 基准点用玉林北站——上游返回 (22.72158845, 110.24810832) 是 GCJ-02，
 * OpenStreetMap 上同一车站的 WGS-84 是 (22.7257122, 110.2447426)。
 * 不转换的话，附近站点距离会系统性偏大 574 米（换乘站越多的地方偏得越多）。
 */
class MygolbsCoordinateDatumTest {

    /** 上游原样返回的 GCJ-02 */
    private val gcjLat = 22.72158845
    private val gcjLng = 110.24810832

    /** 同一地点的真实 WGS-84 */
    private val wgsLat = 22.7257122
    private val wgsLng = 110.2447426

    private fun distanceToReal(lat: Double, lng: Double): Int =
        assertNotNull(RouteProjectionMath.calculateDistanceMeters(lat, lng, wgsLat, wgsLng))

    @Test
    fun rawUpstreamCoordinate_isHundredsOfMetersOff() {
        // 先钉死「不转换就是错的」，避免以后有人把转换当成多余代码删掉
        assertTrue(
            distanceToReal(gcjLat, gcjLng) > 500,
            "GCJ-02 当 WGS-84 用，偏差应远超 500 米"
        )
    }

    @Test
    fun searchStops_convertsUpstreamGcjToWgs84() = runBlocking {
        val client = client(
            stopsJson = """{"status":1,"busstations":[
                {"stationName":"玉林北站","station_lat":$gcjLat,"station_lon":$gcjLng}
            ]}"""
        )

        val stop = client.searchStops("玉林市", "玉林北站").single()

        assertTrue(
            distanceToReal(stop.wgsLat, stop.wgsLng) < 300,
            "转换后应落在真实站点 300 米内，实际 ${distanceToReal(stop.wgsLat, stop.wgsLng)} 米"
        )
    }

    @Test
    fun nearbyStops_sendsGcjCoordinatesUpstream() = runBlocking {
        var captured = ""
        val client = MygolbsApiClient(
            mockHttpClient { request ->
                if (request.body.contains("CMD=106")) captured = request.body
                mockResponse(request, """{"status":1,"data":[]}""")
            }
        )

        client.getNearbyStops("玉林市", wgsLat, wgsLng, limit = 4)

        // 出网坐标 = 先按 NearbyLocationPolicy 收敛到百米网格，再换成上游要求的 GCJ-02。
        // 上游按 GCJ-02 解释入参，发 WGS-84 过去会让它自己的 dis 也算错。
        val (gridLat, gridLng) = NearbyLocationPolicy.NEIGHBORHOOD.converge(wgsLat, wgsLng)
        val (expectLat, expectLng) = GeoDatum.GCJ02.fromWgs84(gridLat, gridLng)
        assertTrue(captured.contains("LAT=$expectLat"), "实际请求体：$captured")
        assertTrue(captured.contains("LNG=$expectLng"), "实际请求体：$captured")
        // 精确坐标不能出现在请求里
        assertTrue(!captured.contains("LAT=$wgsLat"), "精确纬度泄露了：$captured")
    }

    @Test
    fun nearbyStops_convertsStationCoordinatesAndIgnoresServerDistance() = runBlocking {
        val client = MygolbsApiClient(
            mockHttpClient { request ->
                when {
                    request.body.contains("CMD=106") -> mockResponse(
                        request,
                        """{"status":1,"data":[
                            {"name":"玉林北站","lat":$gcjLat,"lon":$gcjLng,"dis":999}
                        ]}"""
                    )
                    else -> mockResponse(request, """{"status":1,"data":[]}""")
                }
            }
        )

        val stop = client.getNearbyStops("玉林市", wgsLat, wgsLng, limit = 4).single()

        assertTrue(
            distanceToReal(stop.wgsLat, stop.wgsLng) < 300,
            "站点坐标应已换回 WGS-84，实际 ${distanceToReal(stop.wgsLat, stop.wgsLng)} 米"
        )
        // 服务端 dis 用的是它自己的坐标系和算法，必须被本地 Haversine 覆盖
        val local = assertNotNull(
            RouteProjectionMath.calculateDistanceMeters(stop.wgsLat, stop.wgsLng, wgsLat, wgsLng)
        )
        assertEquals(local, stop.distanceMeters)
        assertTrue(stop.distanceMeters != 999, "不能直接采用服务端 dis")
    }

    private fun client(stopsJson: String) = MygolbsApiClient(
        mockHttpClient { request ->
            when {
                request.body.contains("CMD=110") -> mockResponse(request, stopsJson)
                else -> mockResponse(request, """{"status":1,"data":[]}""")
            }
        }
    )
}
