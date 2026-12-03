package com.trackr.core.domain.arrival

import com.trackr.core.model.LiveBus
import com.trackr.core.model.TrackingSessionState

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
}
