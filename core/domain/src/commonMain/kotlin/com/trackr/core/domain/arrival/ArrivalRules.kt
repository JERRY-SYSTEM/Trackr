package com.trackr.core.domain.arrival

import com.trackr.core.model.BusStop
import com.trackr.core.model.LiveBus
import com.trackr.core.model.TrackingSessionState
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot

/**
 * 到站判定的统一口径（纯函数）。
 *
 * 追踪服务、换乘引擎、常驻通知、小米焦点通知都用这里的判断，避免各写一套区间：
 * - ETA 只认 [IMMINENT_ETA_RANGE]（1..45 秒）；etaSeconds <= 0 表示“无预测/已过站”，不算到站。
 * - segmentProgress 只有在 [LiveBus.hasValidProgress] 时才可信；坐标缺失时上游默认填 1.0，不能当成已到站。
 */
object ArrivalRules {

    /** 视为“即将/已经进站”的 ETA 区间（秒） */
    val IMMINENT_ETA_RANGE: IntRange = 1..45

    /** 站间插值达到该比例视为已停靠 */
    const val STOPPED_PROGRESS_THRESHOLD = 0.98f

    /**
     * 沿线路**越过站台**多少米才算真的停靠过。
     *
     * 到站是一个「越过」事件，不是一个「靠近」状态：车开到站前 40 米和开过站台 40 米，
     * 到站台的直线距离一样，靠直线距离永远分不开（以前用固定半径判，于是车还没到就显示「到站」）。
     * 这里按沿线路的方向算有符号距离：负数 = 还没到，0 附近 = 正停在站台，正数 = 已经开过去。
     *
     * 取 25 米：站台本身长 30–40 米，车头进站时车还在站台中点之前，GPS 抖动 ±15 米；
     * 实测的停靠样本落在 −14..+19 米。
     */
    const val STOPPED_PAST_STOP_METERS = 25.0

    /** 沿线判定时容忍的横向偏移（米）：公交站台离道路中心线一般 10–30 米，加上定位误差留到 80 米 */
    const val ON_ROUTE_TOLERANCE_METERS = 80.0

    private const val METERS_PER_DEGREE = 111_320.0


    /** ETA 是否落在进站区间；<=0 为无预测 */
    fun isEtaImminent(etaSeconds: Int): Boolean = etaSeconds in IMMINENT_ETA_RANGE

    /** 车辆是否已停靠在它正在接近的站（order）：上游到站标志，或可信的站间插值 >= 0.98 */
    fun isBusStopped(bus: LiveBus): Boolean =
        bus.isArrived || (bus.hasValidProgress && bus.segmentProgress >= STOPPED_PROGRESS_THRESHOLD)

    /**
     * 车辆是否到达 [targetOrder]：
     * - 已开过该站（order > targetOrder，两次轮询之间错过了停靠）视为已到达；
     * - 正在接近该站时，需已停靠 或 ETA 在进站区间。
     */
    fun isBusArrivedAtOrder(targetOrder: Int, bus: LiveBus): Boolean {
        if (bus.order > targetOrder) return true
        if (bus.order < targetOrder) return false
        return isBusStopped(bus) || isEtaImminent(bus.etaSeconds)
    }

    /**
     * 车是否**真的停靠了**（或已经开过）[targetOrder]：这才叫「到站了」。
     *
     * 和 [isBusArrivedAtOrder] 的区别只有一条：车走到本站这一格、但 ETA 还在进站区间、还没停靠，
     * 这里返回 false——那是「即将进站」（见 [isBusApproachingStop]）。
     * 上车判定仍然用 [isBusArrivedAtOrder]（宁可早一点提醒，别让人错过车）；
     * **显示**要用这两个分得清的判断，否则「即将进站」会被写成「到站了」。
     */
    fun isBusStoppedAtOrder(targetOrder: Int, bus: LiveBus): Boolean =
        bus.order > targetOrder || (bus.order == targetOrder && isBusStopped(bus))

    /**
     * 车是否**即将进站**：已经走到本站这一格、还没停靠，ETA 落在 [IMMINENT_ETA_RANGE]。
     *
     * 各数据源落到这里的形态不同，但都收敛到这一条：
     * - 掌上公交：`busToStationTime = 0`（「小于1分钟」，`busToStationCount` 为 0 或 1，上游把 order 归到本站）
     * - 车来了：`value = 0`（还剩 0 站）且 `travelTime` 在 45 秒内、`state != 1`
     * - 站牌只有文字时：「即将到站」「即将进站」（由 [com.trackr.core.domain.arrival.ArrivalText.forStatus] 兜）
     */
    fun isBusApproachingStop(targetOrder: Int, bus: LiveBus): Boolean =
        bus.order == targetOrder && !isBusStopped(bus) && isEtaImminent(bus.etaSeconds)

    /** 会话层面的到站：剩 0 站且（已停靠 或 ETA 在进站区间） */
    fun isSessionArrived(state: TrackingSessionState): Boolean =
        state.stopsRemaining == 0 && (state.isBusArrivedAtStop || isEtaImminent(state.etaSeconds))

    /**
     * 车辆**沿线路**还有多少米才越过站台（[stop]）：负数 = 还没到，约 0 = 正停在站台，正数 = 已经开过去。
     *
     * 这是到站判定的几何依据，替代「车到站台直线距离 ≤ 半径」那种对称判断——那个判据
     * 分不开「站前 40 米」和「站后 40 米」，于是车还没到就显示到了。
     *
     * 做法：把车正交投影到「上一站 → 本站」这一段上，取投影点沿段方向的里程减去段长。
     * `segmentProgress` 本来就是同一个投影的比例（`t`），所以 `(t - 1) × 段长` 就是这个值。
     *
     * 以下情况返回 null（交给上游标志判断，不猜）：坐标缺失、上一站缺失或与本站重合、
     * 车明显不在这条线上（横向偏离 > [ON_ROUTE_TOLERANCE_METERS]）。
     *
     * @param stop 车自己正在开往的那一站（[LiveBus.order] 对应的站），不是用户选中的站
     * @param previous 它的上一站（order - 1）
     */
    fun metersPastStop(bus: LiveBus, stop: BusStop?, previous: BusStop?): Double? {
        if (bus.wgsLat == 0.0 || bus.wgsLng == 0.0) return null
        if (stop == null || previous == null) return null
        if (stop.wgsLat == 0.0 || stop.wgsLng == 0.0) return null
        if (previous.wgsLat == 0.0 || previous.wgsLng == 0.0) return null
        val k = cos(stop.wgsLat * PI / 180.0) * METERS_PER_DEGREE
        val ax = previous.wgsLng * k
        val ay = previous.wgsLat * METERS_PER_DEGREE
        val bx = stop.wgsLng * k
        val by = stop.wgsLat * METERS_PER_DEGREE
        val dx = bx - ax
        val dy = by - ay
        val segmentLength = hypot(dx, dy)
        if (segmentLength < 1.0) return null
        val px = bus.wgsLng * k - ax
        val py = bus.wgsLat * METERS_PER_DEGREE - ay
        val t = (px * dx + py * dy) / (dx * dx + dy * dy)
        val perpendicular = hypot(px - t * dx, py - t * dy)
        if (perpendicular > ON_ROUTE_TOLERANCE_METERS) return null
        return (t - 1.0) * segmentLength
    }

    /**
     * 车是不是**已经越过**自己那一站的站台。[metersPastStop] 为 null（判不了）时返回 null，
     * 调用方保留上游标志，不要当成 false。
     */
    fun isPastStopPlatform(bus: LiveBus, stop: BusStop?, previous: BusStop?): Boolean? {
        val past = metersPastStop(bus, stop, previous) ?: return null
        return past >= -STOPPED_PAST_STOP_METERS
    }
}
