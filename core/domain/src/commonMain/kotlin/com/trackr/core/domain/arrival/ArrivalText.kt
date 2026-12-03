package com.trackr.core.domain.arrival

import com.trackr.core.domain.arrival.ArrivalRules
import com.trackr.core.model.LineOperatingState
import com.trackr.core.model.LiveBus
import com.trackr.core.model.NearbyStopLineStatus
import com.trackr.core.model.TrackingSessionState
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.math.roundToInt
import kotlin.time.Instant

/**
 * 到站文字的颜色（v3「到站数字怎么上色」）：
 * - [Go] 绿：已到站 / ≤ 1 站 / ≤ 3 分钟
 * - [Normal] 正文色：在路上
 * - [Mute] 灰：车都过了、还没发车、加载中、没网
 * - [Warn] 橙：今天末班已过、停运 / 没数据
 */
enum class ArrivalTone { Go, Normal, Mute, Warn }

/**
 * 到站大字的 8 种状态（v3「到站大字的 8 种状态」）。
 * 首页行、线路页、追踪卡、通知、小组件都用这一套。
 */
sealed interface ArrivalState {

    /** 还没拿到实时数据 */
    data object Loading : ArrivalState

    /**
     * 在路上。
     * @param stopsAway 还有几站；拿不到站序时为 null
     * @param minutes 还有几分钟；没有 ETA 时为 null（不按站数瞎估）
     */
    data class OnTheWay(val stopsAway: Int?, val minutes: Int?) : ArrivalState

    /**
     * 即将进站：车已经走到本站这一格、ETA 在 1..45 秒、**但还没停靠**。
     *
     * 和 [Arriving]（到站了）分开，是因为数据源分得清、用户也分得清：
     * 掌上公交的「小于1分钟」、车来了的「还剩 0 站 + 30 秒」都是这一档，
     * 以前一律写成「到站了」，人跑下楼才发现车还在等红灯。
     * 文字上不再拆「X 分钟 · 还有 Y 站」，统一合并成一句「即将进站」（见 [ArrivalText.format]）。
     *
     * @param nextBusMinutes 后面那辆车还有几分钟
     * @param nextBusStops 后面那辆车还有几站（没有分钟时用）
     */
    data class Imminent(val nextBusMinutes: Int? = null, val nextBusStops: Int? = null) : ArrivalState

    /**
     * 到站了：车已经停靠本站，或两次轮询之间已经开过去（按 [ArrivalRules.isBusStoppedAtOrder]）。
     * @param nextBusMinutes 后面那辆车还有几分钟
     * @param nextBusStops 后面那辆车还有几站（没有分钟时用）
     */
    data class Arriving(val nextBusMinutes: Int? = null, val nextBusStops: Int? = null) : ArrivalState

    /**
     * 车都过了，今天还有车。只给下一班始发发车时间，不估到站。
     * @param nextDeparture 下一班从始发站发车的时间（HH:mm）；拿不到为 null
     */
    data class AllPassed(
        val nextDeparture: String?,
        val startStop: String,
        val lastTime: String
    ) : ArrivalState

    /** 还没发车（首班前） */
    data class NotStarted(
        val firstTime: String,
        val nextDeparture: String?,
        val startStop: String
    ) : ArrivalState

    /** 今天末班已过 */
    data class Ended(val firstTime: String, val lastTime: String) : ArrivalState

    /**
     * 停运 / 无数据。
     * @param headline 大字（如「暂停运营」「暂无在途车辆」「未开通实时」）
     * @param detail 小字；空串表示不显示
     */
    data class NoService(val headline: String, val detail: String = "") : ArrivalState

    /**
     * 没网。
     * @param lastMinutes 上次拿到的分钟数；没有为 null
     * @param ageMinutes 上次数据是几分钟前的；不知道为 null
     */
    data class Offline(val lastMinutes: Int? = null, val ageMinutes: Int? = null) : ArrivalState
}

/**
 * 一条到站文字。
 *
 * @param value 大字的主体（「8」「到站了」「下一班 07:20」）
 * @param unit 大字后面的小单位（「分钟」「站」）；没有为 null
 * @param detail 大字下面的小字
 * @param short 放进一行的短文字（徽标、小组件、通知正文）
 * @param tone 大字颜色
 * @param detailIsWarning 小字是否要用 warn 色（没网时）
 * @param spoken 读给我听的整句
 */
data class ArrivalDisplay(
    val value: String,
    val unit: String?,
    val detail: String,
    val short: String,
    val tone: ArrivalTone,
    val detailIsWarning: Boolean = false,
    val spoken: String
) {
    /** 大字整句：「8 分钟」「到站了」 */
    val headline: String get() = if (unit == null) value else "$value $unit"
}

/**
 * 到站文字统一入口（纯函数，只依赖 kotlinx-datetime 和 kotlin 标准库，第 7 步原样搬进 :core:domain）。
 *
 * 两步：[stateFor] 由实时数据判出状态，[format] 把状态变成文字。
 * 「快到 / 已到」只认 [ArrivalRules]：ETA 1..45 秒，坐标缺失时不信站间插值。
 */
object ArrivalText {

    /** ≤ 这么多分钟用绿色 */
    const val GO_MINUTES = 3

    /** ≤ 这么多站用绿色 */
    const val GO_STOPS = 1

    /** ETA 秒数换成分钟（四舍五入，至少 1 分钟）；没有 ETA（<= 0）返回 null */
    fun minutesOf(etaSeconds: Int): Int? =
        if (etaSeconds > 0) (etaSeconds / 60.0).roundToInt().coerceAtLeast(1) else null

    /** 「8 分钟」；没有 ETA 返回 null */
    fun minutesText(etaSeconds: Int): String? = minutesOf(etaSeconds)?.let { "$it 分钟" }

    /** 选出离 [targetOrder] 最近、还没开过去的车（按 order + segmentProgress，和各页面口径一致） */
    fun nearestBus(targetOrder: Int, buses: List<LiveBus>): LiveBus? =
        buses.filter { it.order <= targetOrder }.maxByOrNull { it.order + it.segmentProgress }

    /** 只有站数时按一站约 2 分钟估，用来和有分钟数的线排先后 */
    const val STOP_SECONDS_ESTIMATE = 120

    /** [arrivalRank] 里有车但既没分钟也没站数 */
    const val RANK_UNKNOWN = Int.MAX_VALUE - 1

    /** [arrivalRank] 里没车 */
    const val RANK_NO_BUS = Int.MAX_VALUE

    /**
     * 站上几条线按到站先后排用的值（越小越先到）：到站了是 0，其次按分钟（换成秒），没有分钟按站数估，
     * 有车但都没有是 [RANK_UNKNOWN]。选车和到站文字一样用 [nearestBus]（issue #56）。
     *
     * 没车时看数据源的状态文字 [statusText]（掌上公交的站点接口只给文字，见 [statusTextRank]）；
     * 文字也看不出先后（「等待发车」「末班已过」）是 [RANK_NO_BUS]。
     */
    fun arrivalRank(targetOrder: Int, buses: List<LiveBus>, statusText: String = ""): Int {
        val bus = nearestBus(targetOrder, buses) ?: buses.firstOrNull()
            ?: return statusTextRank(statusText) ?: RANK_NO_BUS
        return when (val state = stateForBus(targetOrder, bus)) {
            // 「到站了」和「即将进站」都排最前，两者之间不再细分
            is ArrivalState.Arriving -> 0
            is ArrivalState.Imminent -> 0
            is ArrivalState.OnTheWay -> state.minutes?.let { it * 60 }
                ?: state.stopsAway?.let { it * STOP_SECONDS_ESTIMATE }
                ?: RANK_UNKNOWN
            else -> RANK_UNKNOWN
        }
    }

    private val STOPS_TEXT = Regex("""^(\d+)\s*站""")
    private val MINUTES_TEXT = Regex("""(\d+)\s*分钟""")

    /**
     * 数据源状态文字换成 [arrivalRank] 的值：「已到站」0，「即将到站」1，「8分钟」按分钟，「7站」按站数估；
     * 「预计 07:31 到达」看得出有车但这里没有「现在」，记 [RANK_UNKNOWN]；其余看不出先后，返回 null。
     */
    fun statusTextRank(statusText: String): Int? {
        val text = statusText.trim()
        if (text.isEmpty()) return null
        if (text.startsWith("已到站") || text == "到站") return 0
        if (text.startsWith("即将到站") || text.startsWith("即将进站")) return 1
        MINUTES_TEXT.find(text)?.let { return it.groupValues[1].toInt() * 60 }
        STOPS_TEXT.find(text)?.let { return it.groupValues[1].toInt() * STOP_SECONDS_ESTIMATE }
        if (text.startsWith("预计") && text.endsWith("到达")) return RANK_UNKNOWN
        return null
    }

    /**
     * 由一辆最近的车判状态（首页、站点页的行只有这一辆）。
     * 拿不到站序（[targetOrder] 或车的 order <= 0）时只看到站标志和 ETA。
     *
     * 三档要分清：已停靠/已开过 → [ArrivalState.Arriving]（到站了）；
     * 走到本站但还没停、ETA 在进站区间 → [ArrivalState.Imminent]（即将进站）；其余 → [ArrivalState.OnTheWay]。
     */
    fun stateForBus(targetOrder: Int, bus: LiveBus): ArrivalState {
        if (targetOrder <= 0 || bus.order <= 0) {
            return when {
                ArrivalRules.isBusStopped(bus) -> ArrivalState.Arriving()
                ArrivalRules.isEtaImminent(bus.etaSeconds) -> ArrivalState.Imminent()
                else -> ArrivalState.OnTheWay(stopsAway = null, minutes = minutesOf(bus.etaSeconds))
            }
        }
        // 已开过目标站（两次轮询之间错过停靠）也算到站，由 ArrivalRules 判
        return when {
            ArrivalRules.isBusStoppedAtOrder(targetOrder, bus) -> ArrivalState.Arriving()
            ArrivalRules.isBusApproachingStop(targetOrder, bus) -> ArrivalState.Imminent()
            else -> ArrivalState.OnTheWay(stopsAway = targetOrder - bus.order, minutes = minutesOf(bus.etaSeconds))
        }
    }

    /**
     * 由追踪会话判状态（通知、追踪卡）：还没选到车为 [ArrivalState.Loading]，
     * 到站按 [ArrivalRules.isSessionArrived]；只是 ETA 进了进站区间、车还没停靠则是 [ArrivalState.Imminent]。
     */
    fun stateForSession(session: TrackingSessionState): ArrivalState = when {
        session.stopsRemaining < 0 -> ArrivalState.Loading
        ArrivalRules.isSessionArrived(session) ->
            if (session.isBusArrivedAtStop) ArrivalState.Arriving() else ArrivalState.Imminent()
        else -> ArrivalState.OnTheWay(stopsAway = session.stopsRemaining, minutes = minutesOf(session.etaSeconds))
    }

    /**
     * 由整条线的实时数据判状态（线路页、小组件）。
     *
     * @param now 现在的本地时刻；给了才会在「车都过了、没有下一班、已过末班」时判成 [ArrivalState.Ended]
     */
    fun stateFor(
        targetOrder: Int,
        buses: List<LiveBus>,
        operatingState: LineOperatingState = LineOperatingState.RUNNING,
        startStop: String = "",
        firstTime: String = "",
        lastTime: String = "",
        nextDeparture: String? = null,
        statusDescription: String = "",
        now: LocalTime? = null
    ): ArrivalState {
        val next = nextDeparture?.takeIf { it.isNotBlank() }
        val nearest = nearestBus(targetOrder, buses)
        if (nearest != null) {
            val state = stateForBus(targetOrder, nearest)
            // 「到站了」和「即将进站」都要补一句后面那辆车还有多久
            if (state !is ArrivalState.Arriving && state !is ArrivalState.Imminent) return state
            val following = nearestBus(targetOrder, buses - nearest)
            val nextMinutes = following?.let { minutesOf(it.etaSeconds) }
            val nextStops = following?.let { next ->
                (targetOrder - next.order).takeIf { targetOrder > 0 && next.order > 0 }
            }
            return when (state) {
                is ArrivalState.Arriving -> state.copy(nextBusMinutes = nextMinutes, nextBusStops = nextStops)
                is ArrivalState.Imminent -> state.copy(nextBusMinutes = nextMinutes, nextBusStops = nextStops)
                else -> state
            }
        }
        return when (operatingState) {
            LineOperatingState.ENDED -> ArrivalState.Ended(firstTime, lastTime)
            LineOperatingState.WAITING -> ArrivalState.NotStarted(firstTime, next, startStop)
            LineOperatingState.SUSPENDED ->
                ArrivalState.NoService("暂停运营", statusDescription.ifBlank { "暂无发车计划" })
            LineOperatingState.NO_REALTIME ->
                ArrivalState.NoService("未开通实时", operatingHoursText(firstTime, lastTime))
            LineOperatingState.RUNNING -> when {
                next != null -> ArrivalState.AllPassed(next, startStop, lastTime)
                buses.isNotEmpty() ->
                    if (isPastLastBus(now, firstTime, lastTime)) {
                        ArrivalState.Ended(firstTime, lastTime)
                    } else {
                        ArrivalState.AllPassed(null, startStop, lastTime)
                    }
                else -> ArrivalState.NoService("暂无在途车辆", operatingHoursText(firstTime, lastTime))
            }
        }
    }

    /** 状态文字里出现这些词就算不在运营（「末班已过」「暂停运营」「未开通实时」等） */
    private val OUT_OF_SERVICE_WORDS = listOf("末班已过", "停运", "不在运营", "未开通", "暂停")

    /**
     * 站点行（首页「附近」、收藏的站、站点详情页）一条线此刻的到站文字。
     *
     * 首页和站点页以前各写一套：首页有车时按车算，站点页却**先看状态文字**，
     * 于是掌上公交在两边显示不一样（首页「8 分钟 · 还有 2 站」，站点页只剩「2站」）。
     * 现在两边都走这里，口径只有一个：
     *
     * 1. 有车 → 最近那辆（[stateForBus]），分钟数和站数都从车上算
     * 2. 没车但有下一班始发时间（收藏走线路详情接口）→「下一班 07:20 · 从 X 发车」
     * 3. 数据源给了状态文字 → 照写；「即将到站」「已到站」本身是到站状态，按 [ArrivalState.Arriving] 显示
     * 4. 都没有 →「暂无在途车辆」
     *
     * @param nextDepartureIsFromStart [NearbyStopLineStatus.preArrivalTime] 是不是始发站的下一班发车时间
     * @param lineName / stopName / towards 只用于朗读
     */
    fun forStatus(
        status: NearbyStopLineStatus,
        nextDepartureIsFromStart: Boolean = false,
        lineName: String = "",
        stopName: String = "",
        towards: String = ""
    ): ArrivalDisplay {
        fun format(state: ArrivalState) = format(state, lineName = lineName, stopName = stopName, towards = towards)
        // 不能直接拿列表第一条：收藏走的是线路详情接口，车是按出场顺序给的，第一辆可能是刚出场的头班车
        // （还有几十站，算出「89 分钟」），和线路页「最近那辆」的 7 分钟对不上（issue #33）。
        // 这里和线路页 / 小组件用同一个口径：开到本站之前的车里「站序 + 站间进度」最大的那辆。
        val bus = nearestBus(status.targetOrder, status.approachingBuses)
            ?: status.approachingBuses.firstOrNull()
        if (bus != null) {
            return format(stateForBus(status.targetOrder, bus))
        }
        val next = status.preArrivalTime?.takeIf { nextDepartureIsFromStart && parseClock(it) != null }
        if (next != null && !isEndedText(status.statusText)) {
            return format(
                ArrivalState.AllPassed(nextDeparture = next, startStop = status.line.startStop, lastTime = status.line.lastTime)
            )
        }
        val text = status.statusText.trim()
        if (text.isNotEmpty()) {
            // 「即将到站」是车还没停，「已到站」才是真到了，两档文字不一样
            if (isImminentText(text)) return format(ArrivalState.Imminent())
            if (isArrivedText(text)) return format(ArrivalState.Arriving())
            val tone = if (isEndedText(text)) ArrivalTone.Warn else ArrivalTone.Mute
            // 数据源的状态字照写照读
            return ArrivalDisplay(
                value = text,
                unit = null,
                detail = "",
                short = text,
                tone = tone,
                spoken = format(ArrivalState.NoService(text)).spoken
            )
        }
        return format(ArrivalState.NoService("暂无在途车辆"))
    }

    /** 状态文字是「车马上进站」：即将到站 / 即将进站 */
    private fun isImminentText(text: String): Boolean = text.startsWith("即将")

    /** 状态文字是「车已经到站」：已到站 / 到站 */
    private fun isArrivedText(text: String): Boolean = text.startsWith("已到站") || text == "到站"

    private fun isEndedText(text: String): Boolean = OUT_OF_SERVICE_WORDS.any { text.contains(it) }

    /**
     * 「读给我听」的整句（长辈版设计稿「朗读的句子」）：和屏幕大字同一套状态，时刻读成「7点20分」，
     * 线路号补「路」、站名补「站」，如「325路，开往科技园，还有 2 站，大约 4 分钟到科技园站」。
     *
     * @param lineName 线路名
     * @param stopName 候车站名
     * @param towards 开往哪里（终点站，和车身牌子一样）；空串不读
     */
    fun spoken(state: ArrivalState, lineName: String = "", stopName: String = "", towards: String = ""): String =
        format(state, lineName = lineName, stopName = stopName, towards = towards).spoken

    /**
     * 状态变成文字。
     * @param lineName 线路名（只用于朗读）
     * @param stopName 候车站名（只用于朗读）
     * @param towards 开往哪里（只用于朗读）
     */
    fun format(state: ArrivalState, lineName: String = "", stopName: String = "", towards: String = ""): ArrivalDisplay {
        val who = listOfNotNull(
            lineName.trim().takeIf { it.isNotEmpty() }?.let(::spokenLine),
            towards.trim().takeIf { it.isNotEmpty() }?.let { "开往$it" }
        ).joinToString("") { "$it，" }
        val toStop = stopName.trim().takeIf { it.isNotEmpty() }?.let { "到${spokenStop(it)}" }.orEmpty()
        return when (state) {
            ArrivalState.Loading -> ArrivalDisplay(
                value = "—",
                unit = "分钟",
                detail = "正在查车…",
                short = "正在查车…",
                tone = ArrivalTone.Mute,
                spoken = "${who}正在查车"
            )

            is ArrivalState.OnTheWay -> formatOnTheWay(state, who, toStop)

            is ArrivalState.Imminent -> {
                /* 「即将进站」只给这一句，不再拆「2 分钟 · 还有 1 站」：
                   车就在眼前，报分钟数没有意义，也没地方放两个数字。
                   后面那辆车还有多久仍然写在下面一行（那是另一辆车的信息，不是这一辆的）。 */
                val nextPart = state.nextBusMinutes?.let { "下一辆 $it 分钟" }
                    ?: state.nextBusStops?.let { "下一辆还有 $it 站" }
                ArrivalDisplay(
                    value = "即将进站",
                    unit = null,
                    detail = nextPart.orEmpty(),
                    short = listOfNotNull("即将进站", nextPart).joinToString(" · "),
                    tone = ArrivalTone.Go,
                    spoken = "${who}车即将进站" + (nextPart?.let { "，$it" } ?: "")
                )
            }

            is ArrivalState.Arriving -> {
                val nextPart = state.nextBusMinutes?.let { "下一辆 $it 分钟" }
                    ?: state.nextBusStops?.let { "下一辆还有 $it 站" }
                ArrivalDisplay(
                    value = "到站了",
                    unit = null,
                    detail = listOfNotNull("快去上车", nextPart).joinToString(" · "),
                    short = listOfNotNull("到站了", nextPart).joinToString(" · "),
                    tone = ArrivalTone.Go,
                    spoken = "${who}车${toStop.ifEmpty { "到站" }}了，快去上车" +
                        (nextPart?.let { "，$it" } ?: "")
                )
            }

            is ArrivalState.AllPassed -> {
                val next = state.nextDeparture?.let(::clockText)
                val from = fromStartText(state.startStop)
                if (next != null) {
                    ArrivalDisplay(
                        value = "下一班 $next",
                        unit = null,
                        detail = from,
                        short = "下一班 $next $from",
                        tone = ArrivalTone.Mute,
                        spoken = "${who}车都过了，下一班 ${spokenClock(state.nextDeparture)} $from"
                    )
                } else {
                    val last = state.lastTime.takeIf { it.isNotBlank() }?.let(::clockText)
                    val detail = listOfNotNull("暂无下一班发车时间", last?.let { "末班 $it" }).joinToString(" · ")
                    ArrivalDisplay(
                        value = "车都过了",
                        unit = null,
                        detail = detail,
                        short = listOfNotNull("车都过了", last?.let { "末班 $it" }).joinToString(" · "),
                        tone = ArrivalTone.Mute,
                        spoken = "${who}车都过了，暂无下一班发车时间" +
                            (state.lastTime.takeIf { it.isNotBlank() }?.let { "，末班 ${spokenClock(it)}" } ?: "")
                    )
                }
            }

            is ArrivalState.NotStarted -> {
                val next = state.nextDeparture?.let(::clockText)
                val first = state.firstTime.takeIf { it.isNotBlank() }?.let(::clockText)
                val value = when {
                    next != null -> "下一班 $next"
                    first != null -> "首班 $first"
                    else -> "还没发车"
                }
                val from = if (next != null || first != null) fromStartText(state.startStop) else "暂无发车时间"
                val spokenValue = when {
                    next != null -> "下一班 ${spokenClock(state.nextDeparture)}"
                    first != null -> "首班 ${spokenClock(state.firstTime)}"
                    else -> "还没发车"
                }
                ArrivalDisplay(
                    value = value,
                    unit = null,
                    detail = from,
                    short = "$value $from",
                    tone = ArrivalTone.Mute,
                    spoken = if (spokenValue == "还没发车") "${who}还没发车，$from" else "${who}还没发车，$spokenValue $from"
                )
            }

            is ArrivalState.Ended -> {
                val first = state.firstTime.takeIf { it.isNotBlank() }?.let(::clockText)
                val last = state.lastTime.takeIf { it.isNotBlank() }?.let(::clockText)
                val detail = when {
                    first != null -> "明天首班 $first"
                    last != null -> "末班 $last 已过"
                    else -> "末班已过"
                }
                val spokenDetail = when {
                    first != null -> "明天首班 ${spokenClock(state.firstTime)}"
                    last != null -> "末班 ${spokenClock(state.lastTime)} 已过"
                    else -> "末班已过"
                }
                ArrivalDisplay(
                    value = "今天没车了",
                    unit = null,
                    detail = detail,
                    short = "今天没车了 · $detail",
                    tone = ArrivalTone.Warn,
                    spoken = "${who}今天没车了，$spokenDetail"
                )
            }

            is ArrivalState.NoService -> ArrivalDisplay(
                value = state.headline,
                unit = null,
                detail = state.detail,
                short = listOf(state.headline, state.detail).filter { it.isNotBlank() }.joinToString(" · "),
                tone = ArrivalTone.Warn,
                spoken = "$who${state.headline}"
            )

            is ArrivalState.Offline -> {
                val detail = state.ageMinutes?.let { "没网，显示的是 ${it.coerceAtLeast(1)} 分钟前" } ?: "没网，连上后自动刷新"
                ArrivalDisplay(
                    value = state.lastMinutes?.toString() ?: "—",
                    unit = "分钟",
                    detail = detail,
                    short = state.lastMinutes?.let { "$it 分钟 · $detail" } ?: detail,
                    tone = ArrivalTone.Mute,
                    detailIsWarning = true,
                    spoken = state.lastMinutes?.let { "${who}没网，上次查到大约 $it 分钟${toStop.ifEmpty { "到站" }}" }
                        ?: "${who}没网，查不到车"
                )
            }
        }
    }

    private fun formatOnTheWay(state: ArrivalState.OnTheWay, who: String, toStop: String): ArrivalDisplay {
        val stops = state.stopsAway
        val minutes = state.minutes
        val stopsText = when {
            stops == null -> null
            stops <= 0 -> "下一站就到"
            else -> "还有 $stops 站"
        }
        val isGo = (stops != null && stops <= GO_STOPS) || (minutes != null && minutes <= GO_MINUTES)
        val tone = if (isGo) ArrivalTone.Go else ArrivalTone.Normal
        val spokenStops = stopsText?.let { "$it，" }.orEmpty()
        return when {
            minutes != null -> ArrivalDisplay(
                value = minutes.toString(),
                unit = "分钟",
                detail = stopsText.orEmpty(),
                short = listOfNotNull("$minutes 分钟", stopsText).joinToString(" · "),
                tone = tone,
                spoken = "$who${spokenStops}大约 $minutes 分钟${toStop.ifEmpty { "到站" }}"
            )
            stops != null && stops > 0 -> ArrivalDisplay(
                value = stops.toString(),
                unit = "站",
                detail = "暂无到站时间",
                short = "还有 $stops 站 · 暂无到站时间",
                tone = tone,
                spoken = "${who}还有 $stops 站${toStop.ifEmpty { "到站" }}"
            )
            stops != null -> ArrivalDisplay(
                value = "下一站",
                unit = null,
                detail = "暂无到站时间",
                short = "下一站就到",
                tone = tone,
                spoken = "${who}下一站就${toStop.ifEmpty { "到" }}"
            )
            else -> ArrivalDisplay(
                value = "在路上",
                unit = null,
                detail = "暂无到站时间",
                short = "在路上 · 暂无到站时间",
                tone = tone,
                spoken = "${who}车在路上，暂无到站时间"
            )
        }
    }

    /** 朗读用的线路名：数字结尾的补「路」（「325」读成「325路」，「M194」读成「M194路」，「地铁1号线」不动） */
    private fun spokenLine(name: String): String = if (name.last().isDigit()) "${name}路" else name

    /** 朗读用的站名：不以「站」结尾就补上（「科技园」读成「科技园站」） */
    private fun spokenStop(name: String): String = if (name.endsWith("站")) name else "${name}站"

    /** 朗读用的时刻：「07:20」读成「7点20分」，整点「7点」；认不出原样返回 */
    fun spokenClock(raw: String): String {
        val time = parseClock(raw) ?: return raw.trim()
        return if (time.minute == 0) "${time.hour}点" else "${time.hour}点${time.minute}分"
    }

    private fun fromStartText(startStop: String): String =
        startStop.trim().takeIf { it.isNotEmpty() }?.let { "从 $it 发车" } ?: "从始发站发车"

    private fun operatingHoursText(firstTime: String, lastTime: String): String {
        val first = firstTime.takeIf { it.isNotBlank() }?.let(::clockText)
        val last = lastTime.takeIf { it.isNotBlank() }?.let(::clockText)
        return if (first != null && last != null) "运营 $first–$last" else ""
    }

    /** 「5:30」「05:30:00」统一成「05:30」；认不出原样返回 */
    fun clockText(raw: String): String {
        val time = parseClock(raw) ?: return raw.trim()
        return "${time.hour.toString().padStart(2, '0')}:${time.minute.toString().padStart(2, '0')}"
    }

    /** 解析「H:mm」「HH:mm」「HH:mm:ss」；认不出返回 null */
    fun parseClock(raw: String): LocalTime? {
        val parts = raw.trim().split(':')
        if (parts.size !in 2..3) return null
        val hour = parts[0].toIntOrNull() ?: return null
        val minute = parts[1].toIntOrNull() ?: return null
        if (hour !in 0..23 || minute !in 0..59) return null
        return LocalTime(hour, minute)
    }

    /**
     * 是否已过末班：[now] 晚于末班时刻。
     * 末班早于首班（跨午夜的线）或时间认不出时不判，返回 false。
     */
    fun isPastLastBus(now: LocalTime?, firstTime: String, lastTime: String): Boolean {
        if (now == null) return false
        val last = parseClock(lastTime) ?: return false
        val first = parseClock(firstTime)
        if (first != null && last < first) return false
        return now > last
    }

    /** 毫秒时间戳换成本地时刻 */
    fun localTimeOf(epochMillis: Long, zone: TimeZone = TimeZone.currentSystemDefault()): LocalTime =
        Instant.fromEpochMilliseconds(epochMillis).toLocalDateTime(zone).time
}
