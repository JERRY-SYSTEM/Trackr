package com.trackr.core.domain.arrival

import com.trackr.core.model.BusStop
import com.trackr.core.model.LiveBus
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 到站是「越过站台」，不是「靠近站台」。
 *
 * 车在站台前 40 米和站台后 40 米，到站台的直线距离完全一样，靠半径判会把「还没到」
 * 说成「到站了」——用户在线路图上看到的就是这个：车还在 B 站之前，箭头和车牌已经挂到
 * B 站上，把高亮切到 B 站才变回「还没到」。这里把方向钉住。
 */
class ArrivalRulesPastStopTest {

    /** 站 2 在站 1 以北约 200 米（纬度方向，方便按米数摆车） */
    private val baseLat = 31.2300
    private val baseLng = 121.4700

    private fun stop(order: Int): BusStop = BusStop(
        stopId = "s$order",
        name = "站$order",
        order = order,
        wgsLat = baseLat + (order - 1) * 0.0018, // 1 度纬度 ≈ 111320 m，0.0018 ≈ 200 m
        wgsLng = baseLng
    )

    /** 车在站 1 → 站 2 这一段上，距离站 2 还有 [metersBeforeStop] 米（负数表示已经开过去） */
    private fun busOnSegment(metersBeforeStop: Double): LiveBus {
        val stop2Lat = stop(2).wgsLat
        val lat = stop2Lat - metersBeforeStop / 111_320.0
        return LiveBus(
            busId = "b1",
            plateOrFleetNo = "沪A00001",
            order = 2,
            wgsLat = lat,
            wgsLng = baseLng
        )
    }

    @Test
    fun busBeforeStop_hasNegativeMetersPast() {
        val past = ArrivalRules.metersPastStop(busOnSegment(80.0), stop(2), stop(1))
        assertEquals(-80.0, past!!, 3.0)
    }

    @Test
    fun busAtStop_hasZeroMetersPast() {
        val past = ArrivalRules.metersPastStop(busOnSegment(0.0), stop(2), stop(1))
        assertEquals(0.0, past!!, 3.0)
    }

    @Test
    fun busAfterStop_hasPositiveMetersPast() {
        val past = ArrivalRules.metersPastStop(busOnSegment(-40.0), stop(2), stop(1))
        assertEquals(40.0, past!!, 3.0)
    }

    @Test
    fun fortyMetersBefore_isNotPast_givenSameStraightLineDistanceAsFortyMetersAfter() {
        // 这两辆车到站台的直线距离都是 40 米——对称判据分不开，方向判据必须分开
        val before = busOnSegment(40.0)
        val after = busOnSegment(-40.0)
        val dBefore = abs(before.wgsLat - stop(2).wgsLat) * 111_320.0
        val dAfter = abs(after.wgsLat - stop(2).wgsLat) * 111_320.0
        assertEquals(dBefore, dAfter, 5.0)

        assertFalse(
            ArrivalRules.isPastStopPlatform(before, stop(2), stop(1))!!,
            "站前 40 米，还没进站台，不能算到站"
        )
        assertTrue(
            ArrivalRules.isPastStopPlatform(after, stop(2), stop(1))!!,
            "越过站台 40 米，已经到过站"
        )
    }

    @Test
    fun missingCoordinates_returnsNull_notFalse() {
        assertNull(ArrivalRules.metersPastStop(busOnSegment(10.0).copy(wgsLat = 0.0), stop(2), stop(1)))
        assertNull(ArrivalRules.metersPastStop(busOnSegment(10.0), null, stop(1)))
        assertNull(ArrivalRules.metersPastStop(busOnSegment(10.0), stop(2), null))
        assertNull(ArrivalRules.metersPastStop(busOnSegment(10.0), stop(2), stop(2).copy(wgsLat = 0.0)))
    }

    @Test
    fun busFarOffRoute_returnsNull() {
        // 车横向偏离线路 500 米（比如在平行的另一条路上）：判不了，交给上游标志，不硬算
        val kx = 111_320.0 * kotlin.math.cos(baseLat * kotlin.math.PI / 180.0)
        val off = busOnSegment(50.0).copy(wgsLng = baseLng + 500.0 / kx)
        assertNull(ArrivalRules.metersPastStop(off, stop(2), stop(1)))
    }
}
