package com.trackr.core.network.remote.chelaile

import com.trackr.core.domain.math.NearbyLocationPolicy
import com.trackr.core.network.remote.common.NearbyLocationGate
import com.trackr.core.network.testing.mockHttpClient
import com.trackr.core.network.testing.mockResponse
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 附近站请求的坐标收敛（issue #71）：发给车来了的经纬度必须落在百米网格上，
 * 而不是用户的精确 GPS。
 */
class ChelaileNearbyPrivacyTest {

    private val preciseLat = 22.6365123
    private val preciseLng = 110.1723456

    @Test
    fun nearbyStops_sendsGridCoordinatesUpstream() = runBlocking {
        var queryLat: String? = null
        var queryLng: String? = null
        var queryGeoLat: String? = null

        val client = ChelaileApiClient(
            mockHttpClient { request ->
                if (request.encodedPath.contains("encryptedHomePage")) {
                    queryLat = request.queryParameter("lat")
                    queryLng = request.queryParameter("lng")
                    queryGeoLat = request.queryParameter("geo_lat")
                }
                mockResponse(request, """{"nearSts":[]}""")
            }
        )

        client.getNearbyStops("450900", preciseLat, preciseLng, limit = 6)

        val (gridLat, gridLng) = NearbyLocationPolicy.NEIGHBORHOOD.converge(preciseLat, preciseLng)
        assertEquals(gridLat.toString(), queryLat)
        assertEquals(gridLng.toString(), queryLng)
        // 车来了同时读 lat/lng 和 geo_lat/geo_lng，两处都不能带精确值
        assertEquals(gridLat.toString(), queryGeoLat)
        assertTrue(queryLat != preciseLat.toString(), "精确纬度泄露了")
    }

    /**
     * 设置里改成「精确」之后，**下一次请求**就要按精确值发（不用重建客户端）；
     * 再改回「仅城市中心」也一样。这是 [com.trackr.core.network.remote.common.NearbyLocationGate] 的存在意义。
     */
    @Test
    fun policyChange_takesEffectOnNextRequest() = runBlocking {
        var queryLat: String? = null
        val gate = NearbyLocationGate()
        val client = ChelaileApiClient(
            mockHttpClient { request ->
                if (request.encodedPath.contains("encryptedHomePage")) {
                    queryLat = request.queryParameter("lat")
                }
                mockResponse(request, """{"nearSts":[]}""")
            },
            nearbyLocationGate = gate
        )

        client.getNearbyStops("450900", preciseLat, preciseLng, limit = 6)
        assertEquals(NearbyLocationPolicy.snapToGrid(preciseLat, preciseLng).first.toString(), queryLat)

        gate.update(NearbyLocationPolicy.PRECISE)
        client.getNearbyStops("450900", preciseLat, preciseLng, limit = 6)
        assertEquals(preciseLat.toString(), queryLat, "改成精确后还在发网格坐标")
    }
}
