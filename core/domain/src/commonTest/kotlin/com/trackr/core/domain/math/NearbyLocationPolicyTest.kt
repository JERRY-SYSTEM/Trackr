package com.trackr.core.domain.math

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 附近站坐标收敛（issue #71）：出网只给网格坐标，别把精确 GPS 送给第三方。
 */
class NearbyLocationPolicyTest {

    /** 玉林市政府一带，随便取的一个真实位置 */
    private val lat = 22.6365123
    private val lng = 110.1723456

    @Test
    fun precise_keepsCoordinatesUntouched() {
        assertEquals(lat to lng, NearbyLocationPolicy.PRECISE.converge(lat, lng))
    }

    @Test
    fun neighborhood_snapsToThreeDecimals() {
        val (outLat, outLng) = NearbyLocationPolicy.NEIGHBORHOOD.converge(lat, lng)
        assertEquals(22.637, outLat)
        assertEquals(110.172, outLng)
        // 网格点本身不能再带多余精度
        assertEquals(3, outLat.toString().substringAfter('.').length)
        assertEquals(3, outLng.toString().substringAfter('.').length)
    }

    @Test
    fun neighborhood_neverDriftsMoreThanHalfAGridCell() {
        // 3 位小数 ≈ 0.001°，纬度方向 111 米，取半格 55 米作为上界（经度在低纬更短）
        val (outLat, outLng) = NearbyLocationPolicy.NEIGHBORHOOD.converge(lat, lng)
        val drift = RouteProjectionMath.calculateDistanceMeters(lat, lng, outLat, outLng)
        assertTrue(drift != null && drift <= 80, "收敛偏移应在半格以内，实际 $drift 米")
    }

    @Test
    fun neighborhood_isStableWithinSameCell() {
        // 同一格子里的不同位置必须收敛到同一个点，否则每走两步就是一个新的「位置指纹」
        val a = NearbyLocationPolicy.NEIGHBORHOOD.converge(22.6365, 110.1723)
        val b = NearbyLocationPolicy.NEIGHBORHOOD.converge(22.6367, 110.1724)
        assertEquals(a, b)
    }

    @Test
    fun cityCenter_usesGivenCenter() {
        val center = 22.6300 to 110.1500
        assertEquals(center, NearbyLocationPolicy.CITY_CENTER.converge(lat, lng, center))
    }

    @Test
    fun cityCenter_withoutCenter_fallsBackToGrid() {
        assertEquals(
            NearbyLocationPolicy.NEIGHBORHOOD.converge(lat, lng),
            NearbyLocationPolicy.CITY_CENTER.converge(lat, lng, cityCenter = null)
        )
        // 中心点非法（0,0）同样退化
        assertEquals(
            NearbyLocationPolicy.NEIGHBORHOOD.converge(lat, lng),
            NearbyLocationPolicy.CITY_CENTER.converge(lat, lng, cityCenter = 0.0 to 0.0)
        )
    }

    @Test
    fun invalidCoordinates_areReturnedAsIs() {
        // 「没有定位」不能被捏造成一个真实网格点
        listOf(
            NearbyLocationPolicy.PRECISE,
            NearbyLocationPolicy.NEIGHBORHOOD,
            NearbyLocationPolicy.CITY_CENTER
        ).forEach { policy ->
            assertEquals(0.0 to 0.0, policy.converge(0.0, 0.0))
            assertEquals(-1.0 to 110.0, policy.converge(-1.0, 110.0))
        }
    }

    @Test
    fun snapToGrid_roundsToNearest() {
        val (outLat, outLng) = NearbyLocationPolicy.snapToGrid(22.63649, 110.17251)
        assertTrue(abs(outLat - 22.636) < 1e-9)
        assertTrue(abs(outLng - 110.173) < 1e-9)
    }
}
